package com.example.backend.portal.assistant;

import com.example.backend.ai.AiFunction;
import com.example.backend.brain.BrainClientService;
import com.example.backend.util.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/portal/assistant")
public class PortalMessages {
    private final JdbcTemplate db;
    private final BrainClientService brain;
    private final PortalAssistantService assistant;
    private final PortalAssistantCommonSettings common;
    private final int reserve;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Proof> challenges = new LinkedHashMap<>();

    record Proof(String org, String answer, Instant expires) {}

    public record Challenge(String id, String image) {}

    public record Request(
            String conversation,
            String challenge,
            String answer,
            String language,
            String question) {}

    public record Reply(String conversation, String topic, int remaining) {}

    public PortalMessages(
            JdbcTemplate db,
            BrainClientService brain,
            PortalAssistantService assistant,
            PortalAssistantCommonSettings common,
            @Value("${atlas.portal-assistant.max-call-centimes:0}") int reserve) {
        this.db = db;
        this.brain = brain;
        this.assistant = assistant;
        this.common = common;
        this.reserve = reserve;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE, "LLM_UNAVAILABLE: retour au parcours guidé.");
    }

    @PostMapping("/human-check")
    public Challenge challenge(HttpServletRequest http) throws java.io.IOException {
        String host = http.getServerName();
        if (!assistant.config(host).ai()) throw unavailable();
        String id = UUID.randomUUID().toString();
        var img = new BufferedImage(192, 58, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 192, 58);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 30));
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            String s = String.valueOf(1 + random.nextInt(9));
            value.append(s);
            g.setColor(java.awt.Color.DARK_GRAY);
            g.drawString(s, 9 + 29 * i, 32 + random.nextInt(18));
        }
        g.dispose();
        synchronized (challenges) {
            if (challenges.size() >= 2000) challenges.remove(challenges.keySet().iterator().next());
            challenges.put(
                    id,
                    new Proof(
                            assistant.scope(host),
                            value.toString(),
                            Instant.now().plusSeconds(180)));
        }
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bytes);
        return new Challenge(
                id,
                "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray()));
    }

    @Scheduled(fixedDelay = 60000)
    public void purge() {
        db.update("delete from portal_conversation where expires_at<=CURRENT_TIMESTAMP");
        synchronized (challenges) {
            challenges.values().removeIf(p -> !p.expires().isAfter(Instant.now()));
        }
    }

    private static ResponseStatusException proofRequired() {
        return new ResponseStatusException(
                HttpStatus.FORBIDDEN, "HUMAN_CHECK_REQUIRED: vérification nécessaire.");
    }

    // Jamais de texte libre ni de coordonnées dans la base ou dans le modèle.
    public static String terms(String question) {
        var words =
                Set.of(
                        "prix",
                        "montant",
                        "loyer",
                        "coût",
                        "combien",
                        "surface",
                        "taille",
                        "superficie",
                        "mètres",
                        "carrés",
                        "quartier",
                        "zone",
                        "secteur",
                        "équipements",
                        "garage",
                        "ascenseur",
                        "piscine",
                        "ثمن",
                        "سعر",
                        "مساحة",
                        "الحي",
                        "السعر",
                        "المساحة",
                        "تجهيزات");
        var tokens = Arrays.asList(question.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"));
        if (tokens.stream()
                .anyMatch(
                        t ->
                                t.matches(
                                        "adress.*|propri.*|remis.*|négoci.*|negoci.*|juridi.*|fisc.*|crédit.*|credit.*|disponib.*|impôt.*|عنوان.*|العنوان.*|ائتمان.*|مالك.*|المالك.*|تخفيض.*")))
            return "";
        return tokens.stream()
                .filter(words::contains)
                .distinct()
                .limit(8)
                .collect(java.util.stream.Collectors.joining(" "));
    }

    @PostMapping("/messages")
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Reply message(@RequestBody Request req, HttpServletRequest http) {
        String host = http.getServerName();
        String org = assistant.scope(host);
        var cfg = assistant.config(host);
        if (req.question() == null || req.question().isBlank() || req.question().length() > 600)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "QUESTION_INVALID");
        String lang = "ar".equals(req.language()) ? "ar" : "fr";
        String id = req.conversation();
        if (id == null || id.isBlank()) {
            Proof proof;
            synchronized (challenges) {
                proof = challenges.remove(req.challenge());
            }
            if (proof == null
                    || !proof.org().equals(org)
                    || !proof.expires().isAfter(Instant.now())
                    || !proof.answer().equals(req.answer())) throw proofRequired();
            if (!cfg.ai() || !cfg.languages().contains(lang)) throw unavailable();
            id = UUID.randomUUID().toString();
            db.update(
                    "insert into portal_conversation(id,org_id,mode,language,lines,message_count,expires_at) values(?,?,?,?,?,0,?)",
                    id,
                    org,
                    cfg.mode(),
                    lang,
                    "",
                    java.sql.Timestamp.from(Instant.now().plusSeconds(86400)));
        }
        var counts =
                db.queryForList(
                        "select message_count from portal_conversation where id=? and org_id=? and mode=? and language=? and expires_at>CURRENT_TIMESTAMP for update",
                        Integer.class,
                        id,
                        org,
                        cfg.mode(),
                        lang);
        if (counts.isEmpty()) throw proofRequired();
        if (counts.get(0) >= 30)
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS, "ASSISTANT_MESSAGE_LIMIT");
        if (!cfg.ai()) throw unavailable();
        String terms = terms(req.question());
        String topic = "REFUS";
        if (!terms.isEmpty()) {
            if ("ATLAS".equals(cfg.mode())) {
                // Le verrou sérialise aussi la toute première réservation du mois.
                var budgets =
                        db.queryForList(
                                "select monthly_budget from portal_assistant_settings where enabled=true for update",
                                Integer.class);
                Integer budget = budgets.isEmpty() ? null : budgets.get(0);
                if (reserve <= 0 || budget == null) throw unavailable();
                LocalDate month = LocalDate.now(PortalAssistantDays.MOROCCO).withDayOfMonth(1);
                db.update(
                        "insert into portal_ai_spend(period_start,reserved_centimes) select ?,0 where not exists(select 1 from portal_ai_spend where period_start=?)",
                        month,
                        month);
                if (db.update(
                                "update portal_ai_spend set reserved_centimes=reserved_centimes+? where period_start=? and reserved_centimes+?<=?",
                                reserve,
                                month,
                                reserve,
                                100L * budget)
                        != 1) throw unavailable();
            }
            String previous = TenantContext.getOrgId();
            try {
                TenantContext.setOrgId(org);
                String result =
                        brain.agentText(
                                        AiFunction.PORTAL,
                                        Map.of(
                                                "task",
                                                "intent",
                                                "language",
                                                lang,
                                                "facts",
                                                Map.of("question", terms)))
                                .orElseThrow(PortalMessages::unavailable);
                if (Set.of("prix", "surface", "quartier", "equipements").contains(result))
                    topic = result;
            } finally {
                if (previous == null) TenantContext.clear();
                else TenantContext.setOrgId(previous);
            }
        }
        db.update(
                "update portal_conversation set lines=concat(lines,?),message_count=message_count+1 where id=? and org_id=?",
                " " + topic,
                id,
                org);
        return new Reply(id, topic, 29 - counts.get(0));
    }
}
