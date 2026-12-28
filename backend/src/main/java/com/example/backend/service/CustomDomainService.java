package com.example.backend.service;

import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.repository.CustomDomainMappingRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomDomainService {

    private static final Logger logger = LoggerFactory.getLogger(CustomDomainService.class);
    private final CustomDomainMappingRepository domainRepository;
    private final WhiteLabelService whiteLabelService;
    private final com.example.backend.branding.DomainCertificates certificates;

    /** Nom visé par le CNAME de l'agence ; vide tant que le domaine d'Atlas n'est pas réglé. */
    private final String cnameTarget;

    public CustomDomainService(
            CustomDomainMappingRepository domainRepository,
            WhiteLabelService whiteLabelService,
            com.example.backend.branding.DomainCertificates certificates,
            @org.springframework.beans.factory.annotation.Value(
                            "${atlas.custom-domains.cname-target:}")
                    String cnameTarget) {
        this.domainRepository = domainRepository;
        this.whiteLabelService = whiteLabelService;
        this.certificates = certificates;
        this.cnameTarget = cnameTarget == null ? "" : cnameTarget.trim();
    }

    /** Ce que l'écran doit savoir avant l'ajout d'un domaine. */
    public record Availability(boolean available, String cnameTarget, boolean certificates) {}

    /**
     * Le domaine propre est ouvert quand la cible du CNAME est réglée ({@code
     * ATLAS_CUSTOM_DOMAINS_CNAME_TARGET}) ; {@code certificates} dit si un fournisseur de
     * certificats l'est aussi.
     */
    public Availability availability() {
        return new Availability(
                !cnameTarget.isEmpty(),
                cnameTarget.isEmpty() ? null : cnameTarget,
                certificates.enabled());
    }

    /**
     * Domaine servi : l'agence a publié son enregistrement TXT (la plateforme émet alors le
     * certificat à la première visite). Vide pour un domaine inconnu, mal écrit ou non vérifié.
     */
    @Transactional(readOnly = true)
    public Optional<CustomDomainMappingEntity> servedDomain(String host) {
        String name;
        try {
            name = normalize(host);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return domainRepository
                .findByDomain(name)
                .filter(m -> Boolean.TRUE.equals(m.getDnsConfigured()));
    }

    /** Nom de domaine : étiquettes de lettres, chiffres et tirets, au moins un point. */
    private static final java.util.regex.Pattern DOMAIN =
            java.util.regex.Pattern.compile(
                    "^(?=.{4,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$");

    /** Domaine écrit comme on le compare : minuscules, sans espace ni point final. */
    public static String normalize(String domain) {
        if (domain == null) {
            throw new IllegalArgumentException("domain est obligatoire");
        }
        String d = domain.trim().toLowerCase(java.util.Locale.ROOT);
        if (d.endsWith(".")) {
            d = d.substring(0, d.length() - 1);
        }
        if (!DOMAIN.matcher(d).matches()) {
            throw new IllegalArgumentException("Nom de domaine invalide : " + domain);
        }
        return d;
    }

    @Transactional
    public CustomDomainMappingEntity addCustomDomain(
            String orgId, String domain, boolean isPrimary) {
        String name = normalize(domain);
        if (cnameTarget.isEmpty()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "CUSTOM_DOMAINS_UNAVAILABLE: le domaine propre n'est pas encore ouvert sur"
                            + " Atlas.");
        }
        logger.info("Adding custom domain {} for orgId={}", name, orgId);

        if (domainRepository.findByDomain(name).isPresent()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Domaine déjà utilisé : " + name);
        }

        if (isPrimary) {
            domainRepository
                    .findByOrgIdAndIsPrimary(orgId, true)
                    .ifPresent(
                            primary -> {
                                primary.setIsPrimary(false);
                                domainRepository.save(primary);
                            });
        }

        CustomDomainMappingEntity mapping = new CustomDomainMappingEntity();
        mapping.setOrgId(orgId);
        mapping.setDomain(name);
        mapping.setIsPrimary(isPrimary);
        mapping.setStatus("pending_verification");

        mapping.setCnameTarget(cnameTarget);
        mapping.setTxtVerificationCode("atlas-verify-" + UUID.randomUUID().toString());

        return domainRepository.save(mapping);
    }

    /**
     * Domaine de l'agence (la table n'a pas de filtre d'agence) : 404 pour un domaine inconnu ou
     * celui d'une autre agence (lot T4 : lecture, vérification et suppression se faisaient par le
     * seul nom).
     */
    private CustomDomainMappingEntity ownDomain(String orgId, String domain) {
        String name;
        try {
            name = normalize(domain);
        } catch (IllegalArgumentException e) {
            name = domain;
        }
        return domainRepository
                .findByDomain(name)
                .filter(m -> m.getOrgId().equals(orgId))
                .orElseThrow(
                        () ->
                                new jakarta.persistence.EntityNotFoundException(
                                        "Domaine introuvable : " + domain));
    }

    /**
     * Vérifie que l'agence a publié l'enregistrement TXT donné à l'ajout. Le certificat n'est pas
     * émis ici : le domaine passe « ssl_pending » et c'est la plateforme qui le déclare actif (lot
     * T4 : la vérification répondait toujours oui et inventait un certificat).
     */
    @Transactional
    public boolean verifyDnsConfiguration(String orgId, String domain) {
        CustomDomainMappingEntity mapping = ownDomain(orgId, domain);
        logger.info("Verifying DNS configuration for domain: {}", mapping.getDomain());

        mapping.setLastVerificationAttempt(LocalDateTime.now());
        mapping.setVerificationAttempts(mapping.getVerificationAttempts() + 1);

        boolean dnsVerified =
                txtRecordPublished(mapping.getDomain(), mapping.getTxtVerificationCode());
        if (dnsVerified) {
            boolean already = Boolean.TRUE.equals(mapping.getDnsConfigured());
            mapping.setDnsConfigured(true);
            if (!already) {
                mapping.setDnsVerifiedAt(LocalDateTime.now());
            }
            // Un domaine déjà ouvert en https le reste : seul le passage des certificats le revoit.
            if (!"active".equals(mapping.getStatus())) {
                mapping.setStatus("ssl_pending");
            }
            certificates.domainVerified(mapping);
        } else if (Boolean.TRUE.equals(mapping.getDnsConfigured())) {
            // TXT retiré après coup : le domaine reste servi tel quel, rien n'est défait ici.
            logger.info("TXT de {} introuvable, domaine déjà vérifié", mapping.getDomain());
        } else {
            mapping.setStatus("dns_pending");
        }
        domainRepository.save(mapping);
        return dnsVerified;
    }

    /** Vrai si le domaine publie un enregistrement TXT égal au code de vérification. */
    boolean txtRecordPublished(String domain, String code) {
        java.util.Hashtable<String, String> env = new java.util.Hashtable<>();
        env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        env.put("com.sun.jndi.dns.timeout.initial", "2000");
        env.put("com.sun.jndi.dns.timeout.retries", "1");
        try {
            javax.naming.directory.DirContext dns =
                    new javax.naming.directory.InitialDirContext(env);
            try {
                javax.naming.directory.Attribute txt =
                        dns.getAttributes(domain, new String[] {"TXT"}).get("TXT");
                if (txt == null) {
                    return false;
                }
                for (int i = 0; i < txt.size(); i++) {
                    String value = String.valueOf(txt.get(i)).replace("\"", "").trim();
                    if (value.equals(code)) {
                        return true;
                    }
                }
                return false;
            } finally {
                dns.close();
            }
        } catch (javax.naming.NamingException | RuntimeException e) {
            logger.info("Enregistrement TXT illisible pour {} : {}", domain, e.getMessage());
            return false;
        }
    }

    public Optional<CustomDomainMappingEntity> getDomainMapping(String orgId, String domain) {
        try {
            return Optional.of(ownDomain(orgId, domain));
        } catch (jakarta.persistence.EntityNotFoundException e) {
            return Optional.empty();
        }
    }

    public List<CustomDomainMappingEntity> getOrgDomains(String orgId) {
        return domainRepository.findByOrgId(orgId);
    }

    @Transactional
    public void removeDomain(String orgId, String domain) {
        CustomDomainMappingEntity mapping = ownDomain(orgId, domain);
        certificates.domainRemoved(mapping);
        domainRepository.delete(mapping);
        logger.info("Custom domain removed: {}", mapping.getDomain());
    }
}
