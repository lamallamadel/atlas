package com.example.backend.voice;

import com.example.backend.account.UserProfileRepository;
import com.example.backend.calls.CallLogService;
import com.example.backend.entity.Dossier;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.PhoneNumbers;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Téléphonie de l'agence par Twilio, en appel « pont » : Atlas appelle d'abord le téléphone de
 * l'agent (numéro de son profil) ; quand il décroche, Twilio appelle le client en présentant le
 * numéro de l'agence. À la fin, l'appel est noté dans le dossier (issue, durée) au nom de l'agent.
 * Pas d'enregistrement de la conversation.
 */
@Service
public class VoiceService {

    private static final Logger log = LoggerFactory.getLogger(VoiceService.class);
    private static final Pattern SID = Pattern.compile("AC[0-9a-fA-F]{32}");

    public record ConfigView(
            boolean configured,
            boolean enabled,
            String accountSid,
            String callerNumber,
            String friendlyName,
            LocalDateTime verifiedAt) {}

    public record ConfigUpdate(String accountSid, String authToken, String callerNumber) {}

    public record Availability(boolean enabled, boolean agentPhone, String callerNumber) {}

    public record CallView(
            Long id,
            Long dossierId,
            String status,
            String outcome,
            Integer durationSeconds,
            LocalDateTime createdAt) {}

    private final VoiceProviderConfigRepository configs;
    private final VoiceCallRepository calls;
    private final TwilioVoiceClient twilio;
    private final UserProfileRepository profiles;
    private final DossierRepository dossiers;
    private final CallLogService callLog;
    private final OrgScope orgScope;
    private final String baseUrl;
    private final SecureRandom random = new SecureRandom();

    public VoiceService(
            VoiceProviderConfigRepository configs,
            VoiceCallRepository calls,
            TwilioVoiceClient twilio,
            UserProfileRepository profiles,
            DossierRepository dossiers,
            CallLogService callLog,
            OrgScope orgScope,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String baseUrl) {
        this.configs = configs;
        this.calls = calls;
        this.twilio = twilio;
        this.profiles = profiles;
        this.dossiers = dossiers;
        this.callLog = callLog;
        this.orgScope = orgScope;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    // ── réglage (administrateur) ─────────────────────────────────────────────

    private static void requireAdmin() {
        if (!CurrentUser.hasAnyRole("ADMIN", "SUPER_ADMIN")) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Réservé à l'administrateur de l'agence.");
        }
    }

    @Transactional(readOnly = true)
    public ConfigView config() {
        requireAdmin();
        return view(configs.findByOrgId(TenantContext.getOrgId()).orElse(null));
    }

    /** Enregistré seulement si Twilio accepte le compte et que le numéro lui appartient. */
    @Transactional
    public ConfigView save(ConfigUpdate in) {
        requireAdmin();
        String orgId = TenantContext.getOrgId();
        VoiceProviderConfig c = configs.findByOrgId(orgId).orElse(null);
        String sid = in == null || in.accountSid() == null ? "" : in.accountSid().trim();
        if (!SID.matcher(sid).matches()) {
            throw bad("L'identifiant du compte Twilio commence par AC suivi de 32 caractères.");
        }
        String token =
                in.authToken() == null || in.authToken().isBlank() ? null : in.authToken().trim();
        if (token == null && (c == null || !sid.equals(c.getAccountSid()))) {
            throw bad("Collez le jeton d'authentification (Auth Token) du compte Twilio.");
        }
        String number =
                PhoneNumbers.normalize(in.callerNumber())
                        .orElseThrow(() -> bad("Numéro de l'agence illisible."));
        String tokenToCheck = token != null ? token : c.getAuthToken();
        TwilioVoiceClient.Number n;
        try {
            n =
                    twilio.number(sid, tokenToCheck, number)
                            .orElseThrow(
                                    () -> bad("Ce numéro n'appartient pas à ce compte Twilio."));
        } catch (TwilioVoiceClient.AuthException e) {
            throw bad("Twilio refuse ces identifiants : vérifiez le compte et le jeton.");
        } catch (TwilioVoiceClient.TwilioException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
        if (!n.voice()) {
            throw bad("Ce numéro Twilio ne permet pas les appels.");
        }
        LocalDateTime now = LocalDateTime.now();
        if (c == null) {
            c = new VoiceProviderConfig();
            c.setOrgId(orgId);
            c.setCreatedAt(now);
        }
        c.setAccountSid(sid);
        if (token != null) {
            c.setAuthToken(token);
        }
        c.setCallerNumber(number);
        c.setFriendlyName(n.friendlyName());
        c.setEnabled(true);
        c.setVerifiedAt(now);
        c.setUpdatedAt(now);
        log.info("Téléphonie Twilio enregistrée pour l'agence {}", orgId);
        return view(configs.save(c));
    }

    @Transactional
    public void remove() {
        requireAdmin();
        configs.findByOrgId(TenantContext.getOrgId()).ifPresent(configs::delete);
    }

    private static ConfigView view(VoiceProviderConfig c) {
        if (c == null) {
            return new ConfigView(false, false, null, null, null, null);
        }
        String sid = c.getAccountSid();
        String masked =
                sid.length() > 8
                        ? sid.substring(0, 4) + "…" + sid.substring(sid.length() - 4)
                        : sid;
        return new ConfigView(
                true,
                c.isEnabled(),
                masked,
                c.getCallerNumber(),
                c.getFriendlyName(),
                c.getVerifiedAt());
    }

    // ── appels (agents) ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Availability availability() {
        VoiceProviderConfig c =
                configs.findByOrgId(TenantContext.getOrgId())
                        .filter(VoiceProviderConfig::isEnabled)
                        .orElse(null);
        return new Availability(
                c != null, agentPhone().isPresent(), c == null ? null : c.getCallerNumber());
    }

    private java.util.Optional<String> agentPhone() {
        return CurrentUser.id()
                .flatMap(u -> profiles.findByOrgIdAndUserId(TenantContext.getOrgId(), u))
                .flatMap(p -> PhoneNumbers.normalize(p.getPhone()));
    }

    @Transactional
    public CallView dial(Long dossierId) {
        String orgId = TenantContext.getOrgId();
        Dossier d =
                dossiers.findById(dossierId)
                        .filter(x -> orgId.equals(x.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + dossierId));
        VoiceProviderConfig c =
                configs.findByOrgId(orgId)
                        .filter(VoiceProviderConfig::isEnabled)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "VOICE_NOT_CONFIGURED: l'appel par Atlas n'est pas réglé pour l'agence (Paramètres → Intégrations)."));
        String agentPhone =
                agentPhone()
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "AGENT_PHONE_REQUIRED: indiquez votre numéro dans Paramètres → Profil : c'est lui qui sonne d'abord."));
        PhoneNumbers.normalize(d.getLeadPhone())
                .orElseThrow(() -> bad("Le dossier n'a pas de numéro de téléphone valable."));

        byte[] raw = new byte[24];
        random.nextBytes(raw);
        VoiceCall call = new VoiceCall();
        call.setOrgId(orgId);
        call.setDossierId(d.getId());
        call.setAgentId(CurrentUser.id().orElseThrow());
        call.setToken(Base64.getUrlEncoder().withoutPadding().encodeToString(raw));
        call.setStatus(VoiceCall.RINGING_AGENT);
        LocalDateTime now = LocalDateTime.now();
        call.setCreatedAt(now);
        call.setUpdatedAt(now);
        try {
            call.setProviderCallSid(
                    twilio.call(
                            c.getAccountSid(),
                            c.getAuthToken(),
                            agentPhone,
                            c.getCallerNumber(),
                            webhook(call, "twiml"),
                            webhook(call, "status")));
        } catch (TwilioVoiceClient.AuthException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Twilio refuse les identifiants de l'agence : l'administrateur doit les mettre à jour.");
        } catch (TwilioVoiceClient.TwilioException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "L'appel n'a pas pu être lancé : " + e.getMessage());
        }
        return view(calls.save(call));
    }

    @Transactional(readOnly = true)
    public CallView get(Long id) {
        return calls.findById(id)
                .filter(x -> x.getOrgId().equals(TenantContext.getOrgId()))
                .map(VoiceService::view)
                .orElseThrow(() -> new EntityNotFoundException("Appel introuvable : " + id));
    }

    private static CallView view(VoiceCall c) {
        return new CallView(
                c.getId(),
                c.getDossierId(),
                c.getStatus(),
                c.getOutcome(),
                c.getDurationSeconds(),
                c.getCreatedAt());
    }

    String webhook(VoiceCall call, String what) {
        return baseUrl + "/api/v1/webhooks/twilio/voice/" + call.getToken() + "/" + what;
    }

    // ── rappels de Twilio (signés) ───────────────────────────────────────────

    /**
     * Appel et réglage d'après le jeton de l'adresse, signature vérifiée avec le jeton de l'agence.
     */
    private record Signed(VoiceCall call, VoiceProviderConfig config) {}

    private Signed verify(String token, String what, Map<String, String> params, String signature) {
        VoiceCall call =
                calls.findByToken(token)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        VoiceProviderConfig c =
                orgScope.as(call.getOrgId(), () -> configs.findByOrgId(call.getOrgId()))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        String expected = sign(webhook(call, what), params, c.getAuthToken());
        if (signature == null
                || !MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.UTF_8),
                        signature.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Signature Twilio invalide.");
        }
        return new Signed(call, c);
    }

    static String sign(String url, Map<String, String> params, String token) {
        StringBuilder s = new StringBuilder(url);
        new TreeMap<>(params).forEach((k, v) -> s.append(k).append(v));
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder()
                    .encodeToString(mac.doFinal(s.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** L'agent a décroché : appeler le client en présentant le numéro de l'agence. */
    @Transactional
    public String twiml(String token, Map<String, String> params, String signature) {
        Signed s = verify(token, "twiml", params, signature);
        VoiceCall call = s.call();
        Dossier d =
                orgScope.as(call.getOrgId(), () -> dossiers.findById(call.getDossierId()))
                        .orElse(null);
        String client = d == null ? null : PhoneNumbers.normalize(d.getLeadPhone()).orElse(null);
        if (client == null) {
            call.setStatus(VoiceCall.FAILED);
            call.setUpdatedAt(LocalDateTime.now());
            calls.save(call);
            return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Response><Say language=\"fr-FR\">"
                    + "Le numéro du client est introuvable.</Say><Hangup/></Response>";
        }
        call.setStatus(VoiceCall.CONNECTING);
        call.setUpdatedAt(LocalDateTime.now());
        calls.save(call);
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Response>"
                + "<Say language=\"fr-FR\">Appel du client en cours.</Say>"
                + "<Dial callerId=\""
                + s.config().getCallerNumber()
                + "\" timeout=\"30\" action=\""
                + webhook(call, "dial-status")
                + "\" method=\"POST\"><Number>"
                + client
                + "</Number></Dial>"
                + "</Response>";
    }

    /** Fin de l'appel au client : noté dans le dossier, une seule fois. */
    @Transactional
    public String dialStatus(String token, Map<String, String> params, String signature) {
        Signed s = verify(token, "dial-status", params, signature);
        VoiceCall call = s.call();
        if (call.getActivityId() == null && call.getOutcome() == null) {
            String dial = params.getOrDefault("DialCallStatus", "");
            int seconds = parseInt(params.get("DialCallDuration"));
            String outcome =
                    switch (dial) {
                        case "completed", "answered" -> "ANSWERED";
                        case "busy" -> "BUSY";
                        default -> "NO_ANSWER";
                    };
            call.setOutcome(outcome);
            call.setDurationSeconds("ANSWERED".equals(outcome) ? seconds : null);
            call.setStatus(VoiceCall.ENDED);
            call.setUpdatedAt(LocalDateTime.now());
            Integer minutes = "ANSWERED".equals(outcome) ? (int) Math.ceil(seconds / 60.0) : null;
            CallLogService.CallView logged =
                    orgScope.as(
                            call.getOrgId(),
                            () ->
                                    callLog.logFor(
                                            call.getDossierId(),
                                            new CallLogService.CallRequest(
                                                    outcome,
                                                    "OUTBOUND",
                                                    "PHONE",
                                                    minutes,
                                                    "Appel passé par Atlas (Twilio).",
                                                    null,
                                                    null),
                                            call.getAgentId()));
            call.setActivityId(logged.id());
            calls.save(call);
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Response/>";
    }

    /** État de l'appel vers l'agent : s'il n'a pas décroché, rien n'est noté. */
    @Transactional
    public void status(String token, Map<String, String> params, String signature) {
        Signed s = verify(token, "status", params, signature);
        VoiceCall call = s.call();
        String st = params.getOrDefault("CallStatus", "");
        if (VoiceCall.RINGING_AGENT.equals(call.getStatus())
                && (st.equals("no-answer")
                        || st.equals("busy")
                        || st.equals("failed")
                        || st.equals("canceled"))) {
            call.setStatus(VoiceCall.AGENT_UNREACHED);
            call.setUpdatedAt(LocalDateTime.now());
            calls.save(call);
        } else if (VoiceCall.CONNECTING.equals(call.getStatus())
                && st.equals("completed")
                && call.getOutcome() == null) {
            call.setStatus(VoiceCall.ENDED);
            call.setUpdatedAt(LocalDateTime.now());
            calls.save(call);
        }
    }

    private static int parseInt(String v) {
        try {
            return Math.max(0, Integer.parseInt(v == null ? "0" : v.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static ResponseStatusException bad(String m) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, m);
    }
}
