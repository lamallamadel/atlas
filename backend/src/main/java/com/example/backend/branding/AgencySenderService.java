package com.example.backend.branding;

import com.example.backend.entity.EmailProviderConfig;
import com.example.backend.repository.EmailProviderConfigRepository;
import com.example.backend.service.CustomDomainService;
import com.example.backend.service.WebhookTargets;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Expéditeur des e-mails de l'agence (SF-13, EX-MB-006) : l'administrateur relie le serveur
 * d'e-mail de son agence (celui de sa messagerie : Google Workspace, OVH, Zoho…), et les e-mails à
 * ses clients partent de son adresse, signés par son propre serveur. C'est la ligne {@code
 * email_provider_config} de l'agence, que lisent déjà les envois d'e-mails ; sans elle, aucun
 * e-mail client ne part.
 *
 * <p>Le mot de passe est chiffré en base et n'est jamais renvoyé. Le serveur ne peut viser ni le
 * réseau interne ({@link WebhookTargets}) ni un autre port que ceux de l'envoi d'e-mails.
 */
@Service
public class AgencySenderService {

    /** Ports de l'envoi d'e-mails : 25, 465 (SSL), 587 (STARTTLS), 2525. */
    static final Set<Integer> PORTS = Set.of(25, 465, 587, 2525);

    public static final String STARTTLS = "STARTTLS";
    public static final String SSL = "SSL";

    public record SenderView(
            boolean configured,
            String fromName,
            String fromEmail,
            String replyTo,
            String smtpHost,
            Integer smtpPort,
            String security,
            String username,
            boolean passwordSet) {}

    public record SenderRequest(
            String fromName,
            String fromEmail,
            String replyTo,
            String smtpHost,
            Integer smtpPort,
            String security,
            String username,
            String password) {}

    public record TestResult(boolean sent, String to, String message) {}

    private final EmailProviderConfigRepository configs;
    private final SmtpTester tester;

    public AgencySenderService(EmailProviderConfigRepository configs, SmtpTester tester) {
        this.configs = configs;
        this.tester = tester;
    }

    @Transactional(readOnly = true)
    public SenderView get(String orgId) {
        return configs.findByOrgId(orgId).map(AgencySenderService::view).orElse(empty());
    }

    @Transactional
    public SenderView save(String orgId, SenderRequest r) {
        if (r == null) {
            throw new IllegalArgumentException("Corps de la requête manquant");
        }
        String fromEmail = address(r.fromEmail(), "l'adresse d'expédition", true);
        String replyTo = address(r.replyTo(), "l'adresse de réponse", false);
        String host = host(r.smtpHost());
        Integer port = r.smtpPort();
        if (port == null || !PORTS.contains(port)) {
            throw new IllegalArgumentException(
                    "Port du serveur : 587 (STARTTLS) ou 465 (SSL), parfois 25 ou 2525.");
        }
        String security =
                r.security() == null ? STARTTLS : r.security().trim().toUpperCase(Locale.ROOT);
        if (!security.equals(STARTTLS) && !security.equals(SSL)) {
            throw new IllegalArgumentException("Sécurité : STARTTLS ou SSL.");
        }
        String username = trimmed(r.username());
        if (username == null) {
            throw new IllegalArgumentException("L'identifiant du serveur est obligatoire.");
        }
        EmailProviderConfig c = configs.findByOrgId(orgId).orElse(null);
        String password = r.password() == null || r.password().isEmpty() ? null : r.password();
        if (password == null && (c == null || c.getSmtpPasswordEncrypted() == null)) {
            throw new IllegalArgumentException("Le mot de passe du serveur est obligatoire.");
        }
        if (c == null) {
            c = new EmailProviderConfig();
            c.setOrgId(orgId);
        }
        c.setProviderType("SMTP");
        c.setFromName(trimmed(r.fromName()));
        c.setFromEmail(fromEmail);
        c.setReplyToEmail(replyTo);
        c.setSmtpHost(host);
        c.setSmtpPort(port);
        c.setUseSsl(security.equals(SSL));
        c.setUseTls(security.equals(STARTTLS));
        c.setSmtpUsername(username);
        if (password != null) {
            c.setSmtpPasswordEncrypted(password);
        }
        c.setEnabled(true);
        return view(configs.save(c));
    }

    /** Plus d'expéditeur : la ligne et son mot de passe sont effacés, plus aucun e-mail ne part. */
    @Transactional
    public void remove(String orgId) {
        configs.findByOrgId(orgId).ifPresent(configs::delete);
    }

    /** Essai envoyé à l'administrateur (son adresse de connexion), sinon à l'adresse d'envoi. */
    @Transactional(readOnly = true)
    public TestResult test(String orgId, Optional<String> adminEmail) {
        EmailProviderConfig c =
                configs.findByOrgId(orgId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "EMAIL_SENDER_MISSING: enregistrez d'abord"
                                                        + " l'expéditeur."));
        String to = adminEmail.filter(e -> e.contains("@")).orElse(c.getFromEmail());
        Optional<String> refused =
                WebhookTargets.refusal("https://" + c.getSmtpHost() + "/", false);
        if (refused.isPresent()) {
            return new TestResult(
                    false, to, "Le serveur " + c.getSmtpHost() + " est refusé : " + refused.get());
        }
        Optional<String> failure = tester.send(c, to);
        return failure.map(f -> new TestResult(false, to, "Essai non envoyé : " + f))
                .orElseGet(() -> new TestResult(true, to, "Essai envoyé à " + to + "."));
    }

    private static SenderView view(EmailProviderConfig c) {
        return new SenderView(
                true,
                c.getFromName(),
                c.getFromEmail(),
                c.getReplyToEmail(),
                c.getSmtpHost(),
                c.getSmtpPort(),
                Boolean.TRUE.equals(c.getUseSsl()) ? SSL : STARTTLS,
                c.getSmtpUsername(),
                c.getSmtpPasswordEncrypted() != null);
    }

    private static SenderView empty() {
        return new SenderView(false, null, null, null, null, null, STARTTLS, null, false);
    }

    private static String trimmed(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String address(String v, String what, boolean required) {
        String a = trimmed(v);
        if (a == null) {
            if (required) {
                throw new IllegalArgumentException("Indiquez " + what + ".");
            }
            return null;
        }
        try {
            InternetAddress parsed = new InternetAddress(a, true);
            String bare = parsed.getAddress();
            int at = bare.lastIndexOf('@');
            if (at < 1 || parsed.getPersonal() != null) {
                throw new AddressException(a);
            }
            CustomDomainService.normalize(bare.substring(at + 1));
            return bare.toLowerCase(Locale.ROOT);
        } catch (AddressException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Adresse invalide pour " + what + " : " + a);
        }
    }

    private static String host(String v) {
        String h = trimmed(v);
        String name;
        try {
            name = CustomDomainService.normalize(h);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Serveur d'envoi invalide, par exemple smtp.gmail.com ou ssl0.ovh.net.");
        }
        Optional<String> refused = WebhookTargets.refusal("https://" + name + "/", false);
        if (refused.isPresent()) {
            throw new IllegalArgumentException("Serveur d'envoi refusé : " + refused.get());
        }
        return name;
    }
}
