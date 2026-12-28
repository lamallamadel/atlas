package com.example.backend.branding;

import com.example.backend.service.WebhookTargets;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Le domaine de l'agence s'ouvre-t-il vraiment en https (SF-13, EX-MB-005) ? Appelle {@code
 * https://<domaine>/api/v1/portal/domaines/<domaine>} avec la vérification normale du certificat
 * (chaîne de confiance et nom) : un 200 prouve à la fois le certificat et le chemin jusqu'à Atlas.
 * Renvoie la date de fin du certificat présenté, vide sinon.
 *
 * <p>Le nom est choisi par l'agence : il n'est jamais appelé s'il vise une adresse interne ({@link
 * WebhookTargets}), et les redirections ne sont pas suivies.
 */
@Component
public class CertificateProbe {

    private static final Logger log = LoggerFactory.getLogger(CertificateProbe.class);

    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    public Optional<LocalDateTime> validUntil(String domain) {
        String url =
                "https://"
                        + domain
                        + "/api/v1/portal/domaines/"
                        + URLEncoder.encode(domain, StandardCharsets.UTF_8);
        Optional<String> refused = WebhookTargets.refusal(url, true);
        if (refused.isPresent()) {
            log.info("Domaine {} non vérifié en https : {}", domain, refused.get());
            return Optional.empty();
        }
        try {
            HttpResponse<Void> res =
                    http.send(
                            HttpRequest.newBuilder(URI.create(url))
                                    .timeout(Duration.ofSeconds(10))
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.discarding());
            if (res.statusCode() != 200) {
                log.info("Domaine {} : réponse {} en https", domain, res.statusCode());
                return Optional.empty();
            }
            return res.sslSession().flatMap(CertificateProbe::notAfter);
        } catch (IOException e) {
            log.info("Domaine {} pas encore ouvert en https : {}", domain, e.getMessage());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private static Optional<LocalDateTime> notAfter(SSLSession session) {
        try {
            Certificate[] chain = session.getPeerCertificates();
            if (chain.length > 0 && chain[0] instanceof X509Certificate cert) {
                return Optional.of(
                        LocalDateTime.ofInstant(cert.getNotAfter().toInstant(), ZoneOffset.UTC));
            }
        } catch (SSLPeerUnverifiedException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
