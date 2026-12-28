package com.example.backend.branding;

import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.repository.CustomDomainMappingRepository;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Certificat du domaine propre d'une agence (SF-13, EX-MB-005), éteint par défaut.
 *
 * <p>{@code atlas.custom-domains.tls.provider} :
 *
 * <ul>
 *   <li>{@code none} (défaut) : aucun certificat ; un domaine vérifié reste « certificat en attente
 *       ».
 *   <li>{@code cloudflare} : Cloudflare for SaaS émet et renouvelle le certificat ; Atlas y déclare
 *       le domaine dès que l'agence l'a vérifié, et le retire quand elle le retire.
 *   <li>{@code on-demand} : un serveur web placé devant Atlas (Caddy par exemple) émet le
 *       certificat à la première visite, après avoir demandé {@code GET
 *       /api/v1/portal/domaines/tls?domain=}.
 * </ul>
 *
 * <p>Dans les deux derniers cas, le domaine ne passe « actif » qu'une fois ouvert en https avec un
 * certificat valide ({@link CertificateProbe}) : rien n'est jamais déclaré émis sans l'avoir vu. Un
 * domaine actif est revu une fois par jour ; s'il ne répond plus en https, il repasse « en attente
 * ».
 */
@Service
public class DomainCertificates {

    public static final String NONE = "none";
    public static final String CLOUDFLARE = "cloudflare";
    public static final String ON_DEMAND = "on-demand";

    static final String SSL_PENDING = "ssl_pending";
    static final String ACTIVE = "active";

    private static final Logger log = LoggerFactory.getLogger(DomainCertificates.class);

    private final CustomDomainMappingRepository domains;
    private final CloudflareCustomHostnames cloudflare;
    private final CertificateProbe probe;
    private final String provider;

    public DomainCertificates(
            CustomDomainMappingRepository domains,
            CloudflareCustomHostnames cloudflare,
            CertificateProbe probe,
            @Value("${atlas.custom-domains.tls.provider:none}") String provider) {
        this.domains = domains;
        this.cloudflare = cloudflare;
        this.probe = probe;
        String p = provider == null ? NONE : provider.trim().toLowerCase(Locale.ROOT);
        this.provider = p.equals(CLOUDFLARE) || p.equals(ON_DEMAND) ? p : NONE;
        if (!p.isEmpty() && !p.equals(this.provider)) {
            log.warn("atlas.custom-domains.tls.provider inconnu : {}, certificats éteints", p);
        }
    }

    /** Fournisseur réglé : {@code none}, {@code cloudflare} ou {@code on-demand}. */
    public String provider() {
        return provider;
    }

    public boolean enabled() {
        return !NONE.equals(provider);
    }

    /**
     * Domaine que l'agence vient de vérifier : déclaré chez le fournisseur. Un échec est journalisé
     * et repris au prochain passage, la vérification de l'agence reste acquise.
     */
    public void domainVerified(CustomDomainMappingEntity mapping) {
        if (!enabled()) {
            return;
        }
        mapping.setSslProvider(provider);
        register(mapping);
    }

    /** Domaine retiré par l'agence : sa déclaration chez Cloudflare est retirée aussi. */
    public void domainRemoved(CustomDomainMappingEntity mapping) {
        if (!CLOUDFLARE.equals(provider) || mapping.getSslCertificateArn() == null) {
            return;
        }
        try {
            cloudflare.unregister(mapping.getSslCertificateArn());
        } catch (RuntimeException e) {
            log.warn(
                    "Domaine {} retiré d'Atlas mais pas de Cloudflare : {}",
                    mapping.getDomain(),
                    e.getMessage());
        }
    }

    /** Passage régulier sur les domaines vérifiés (toutes agences, la table n'a pas de filtre). */
    @Scheduled(
            fixedDelayString = "${atlas.custom-domains.tls.check-interval-ms:900000}",
            initialDelayString = "${atlas.custom-domains.tls.initial-delay-ms:120000}")
    public void checkAll() {
        if (!enabled()) {
            return;
        }
        LocalDateTime dayAgo = LocalDateTime.now().minusDays(1);
        for (CustomDomainMappingEntity m : domains.findByDnsConfiguredTrue()) {
            boolean due =
                    !ACTIVE.equals(m.getStatus())
                            || m.getLastVerificationAttempt() == null
                            || m.getLastVerificationAttempt().isBefore(dayAgo);
            if (due) {
                try {
                    check(m);
                } catch (RuntimeException e) {
                    log.warn("Certificat de {} non vérifié : {}", m.getDomain(), e.getMessage());
                }
            }
        }
    }

    /** Un domaine vérifié : déclaré au besoin, puis essayé en https. */
    public CustomDomainMappingEntity check(CustomDomainMappingEntity m) {
        if (!enabled() || !Boolean.TRUE.equals(m.getDnsConfigured())) {
            return m;
        }
        m.setSslProvider(provider);
        register(m);
        LocalDateTime now = LocalDateTime.now();
        m.setLastVerificationAttempt(now);
        Optional<LocalDateTime> until = probe.validUntil(m.getDomain());
        if (until.isPresent() && until.get().isAfter(now)) {
            if (!ACTIVE.equals(m.getStatus()) || m.getSslIssuedAt() == null) {
                m.setSslIssuedAt(now);
            }
            m.setSslEnabled(true);
            m.setSslExpiresAt(until.get());
            m.setStatus(ACTIVE);
        } else {
            m.setSslEnabled(false);
            m.setStatus(SSL_PENDING);
        }
        return domains.save(m);
    }

    private void register(CustomDomainMappingEntity m) {
        if (!CLOUDFLARE.equals(provider) || m.getSslCertificateArn() != null) {
            return;
        }
        try {
            m.setSslCertificateArn(cloudflare.register(m.getDomain()));
        } catch (RuntimeException e) {
            log.warn("Domaine {} non déclaré chez Cloudflare : {}", m.getDomain(), e.getMessage());
        }
    }
}
