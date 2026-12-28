package com.example.backend.mandate;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.MandateDocumentEntity;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.MandateSignatureEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.MarketplaceViews.MandateDocument;
import com.example.backend.mandate.MarketplaceViews.MandateSignature;
import com.example.backend.owner.PhoneVerificationService;
import com.example.backend.repository.MandateDocumentRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.MandateSignatureRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.PhoneVerificationRepository;
import com.example.backend.service.DocumentService;
import com.example.backend.util.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Signature en ligne du mandat (spec 13, UC-P7 étape 4, lot B).
 *
 * <p>Méthode fournie : <strong>signature électronique simple</strong> au sens de l'article 2 de la
 * loi n° 43-20. Le propriétaire signe avec un code à usage unique envoyé à son numéro vérifié
 * (WhatsApp, sinon SMS) ; l'agent signe depuis son compte authentifié, en cochant son consentement.
 * Chaque signature enregistre l'empreinte SHA-256 du document approuvé, l'heure, le canal du code,
 * l'adresse IP, le navigateur et le texte du consentement. Les deux parties signent dans l'ordre
 * qu'elles veulent ; à la seconde signature, le document signé (document + annexe des preuves) est
 * versé au dossier de l'agence, le dossier passe « Mandat signé » et le mandat devient actif.
 *
 * <p>Ce n'est pas une signature qualifiée : seule celle-ci est présumée fiable et équivaut à la
 * signature manuscrite. Une signature avancée ou qualifiée passe par un {@link
 * ExternalSignatureProvider}, non branché tant que le prestataire n'est pas choisi.
 *
 * <p>La signature papier déclarée par l'agence ({@link MandateLifecycleService#markSigned}) reste
 * disponible dans tous les cas.
 */
@Service
public class MandateSignatureService {

    public static final String PURPOSE_SIGN = "MANDATE_SIGN";
    public static final String METHOD_OTP = "OTP";
    public static final String METHOD_ACCOUNT = "ACCOUNT";
    public static final String METHOD_PROVIDER = "PROVIDER";
    public static final String LEVEL_SIMPLE = "SIMPLE";
    public static final String DOCUMENT_CATEGORY = "MANDAT_SIGNE";

    public static final String MODE_ONLINE = "ONLINE";
    public static final String MODE_PAPER = "PAPER";

    static final String OWNER_CONSENT =
            "J'ai lu le mandat et je l'approuve. Je signe électroniquement avec le code reçu sur"
                    + " mon téléphone.";
    static final String AGENCY_CONSENT =
            "J'ai lu le mandat et je l'approuve au nom de l'agence. Je signe électroniquement"
                    + " depuis mon compte.";

    private final MandateLifecycleService lifecycle;
    private final MandateDocumentService documentService;
    private final MandateDocumentRepository documents;
    private final MandateSignatureRepository signatures;
    private final MandateRepository mandates;
    private final OrganizationRepository organizations;
    private final PhoneVerificationService phoneVerification;
    private final PhoneVerificationRepository verifications;
    private final EntitlementService entitlements;
    private final DocumentService dossierDocuments;
    private final AgencyDirectoryService agencies;
    private final OrgScope orgScope;
    private final TransactionTemplate transactions;
    private boolean allowUnvalidatedTemplate;
    private final Optional<ExternalSignatureProvider> provider;

    public MandateSignatureService(
            MandateLifecycleService lifecycle,
            MandateDocumentService documentService,
            MandateDocumentRepository documents,
            MandateSignatureRepository signatures,
            MandateRepository mandates,
            OrganizationRepository organizations,
            PhoneVerificationService phoneVerification,
            PhoneVerificationRepository verifications,
            EntitlementService entitlements,
            DocumentService dossierDocuments,
            AgencyDirectoryService agencies,
            OrgScope orgScope,
            TransactionTemplate transactions,
            Optional<ExternalSignatureProvider> provider,
            @Value("${atlas.mandate.signature.allow-unvalidated-template:false}")
                    boolean allowUnvalidatedTemplate) {
        this.lifecycle = lifecycle;
        this.documentService = documentService;
        this.documents = documents;
        this.signatures = signatures;
        this.mandates = mandates;
        this.organizations = organizations;
        this.phoneVerification = phoneVerification;
        this.verifications = verifications;
        this.entitlements = entitlements;
        this.dossierDocuments = dossierDocuments;
        this.agencies = agencies;
        this.orgScope = orgScope;
        this.transactions = transactions;
        this.provider = provider;
        this.allowUnvalidatedTemplate = allowUnvalidatedTemplate;
    }

    // ---------------------------------------------------------------- lecture

    public MandateDocument ownerDocument(Long mandateId) {
        return document(lifecycle.ownerMandateEntity(mandateId));
    }

    public MandateDocument agencyDocument(Long mandateId) {
        return document(lifecycle.agencyMandateEntity(mandateId));
    }

    public MandateSignature ownerStatus(Long mandateId) {
        return status(lifecycle.ownerMandateEntity(mandateId));
    }

    public MandateSignature agencyStatus(Long mandateId) {
        return status(lifecycle.agencyMandateEntity(mandateId));
    }

    /**
     * Document signé s'il existe, sinon le document à signer. L'empreinte renvoyée est toujours
     * celle du document à signer : c'est elle que le signataire renvoie en signant.
     */
    private MandateDocument document(MandateEntity m) {
        MandateDocumentEntity d = documentService.documentFor(m);
        boolean signed = d.getSignedHtml() != null;
        return new MandateDocument(
                signed ? d.getSignedHtml() : d.getContentHtml(),
                d.getContentSha256(),
                d.getTemplateVersion(),
                signed);
    }

    MandateSignature status(MandateEntity m) {
        boolean online = onlineAvailable(m);
        MandateDocumentEntity d = documents.findByMandateId(m.getId()).orElse(null);
        MandateSignatureEntity owner =
                d == null ? null : find(d, MandateSignatureEntity.ROLE_OWNER).orElse(null);
        MandateSignatureEntity agency =
                d == null ? null : find(d, MandateSignatureEntity.ROLE_AGENCY).orElse(null);
        return new MandateSignature(
                online ? MODE_ONLINE : MODE_PAPER,
                online && signable(m),
                onlineBlockedReason(m),
                MandateDocumentService.TEMPLATE_VERSION,
                d != null ? d.isTemplateValidated() : documentService.templateValidated(),
                d == null ? null : d.getContentSha256(),
                owner == null ? null : owner.getSignedAt(),
                agency == null ? null : agency.getSignedAt(),
                agency == null ? null : agency.getSignerName(),
                d != null && d.getCompletedAt() != null,
                d == null ? null : d.getSignedSha256(),
                LEVEL_SIMPLE,
                provider.map(ExternalSignatureProvider::name).orElse(null));
    }

    // ---------------------------------------------------------------- propriétaire

    /** Envoie au propriétaire le code qui signera le mandat ; renvoie le canal utilisé. */
    public String startOwnerSignature(Long mandateId, String ipAddress) {
        MandateEntity m = lifecycle.ownerMandateEntity(mandateId);
        requireSignable(m);
        MandateDocumentEntity d = documentService.documentFor(m);
        requireNotSigned(d, MandateSignatureEntity.ROLE_OWNER);
        return phoneVerification.send(ownerPhone(m), PURPOSE_SIGN, ipAddress);
    }

    /**
     * Vérifie le code (hors transaction : un essai raté compte toujours), puis enregistre la
     * signature du propriétaire sur le document dont l'empreinte est {@code documentSha256}.
     */
    public MandateSignature ownerSign(
            Long mandateId, String code, String documentSha256, String ip, String userAgent) {
        MandateEntity m = lifecycle.ownerMandateEntity(mandateId);
        requireSignable(m);
        MandateDocumentEntity d = documentService.documentFor(m);
        requireSameDocument(d, documentSha256);
        requireNotSigned(d, MandateSignatureEntity.ROLE_OWNER);
        String phone = ownerPhone(m);
        String channel = pendingChannel(phone);
        phoneVerification.verify(phone, PURPOSE_SIGN, code);
        OrganizationEntity owner = organizations.findByOrgId(m.getOwnerOrgId()).orElseThrow();
        return record(
                m.getId(),
                d.getId(),
                s -> {
                    s.setSignerRole(MandateSignatureEntity.ROLE_OWNER);
                    s.setSignerOrgId(m.getOwnerOrgId());
                    s.setSignerUserId(CurrentUser.id().orElse(null));
                    s.setSignerName(owner.getDisplayName());
                    s.setSignerPhoneMasked(maskPhone(phone));
                    s.setMethod(METHOD_OTP);
                    s.setOtpChannel(channel);
                    s.setConsentText(OWNER_CONSENT);
                },
                ip,
                userAgent);
    }

    // ---------------------------------------------------------------- agence

    /** Signature de l'agent assigné (ou d'un responsable de l'agence) depuis son compte. */
    public MandateSignature agencySign(
            Long mandateId, boolean consent, String documentSha256, String ip, String userAgent) {
        MandateEntity m = lifecycle.agencyMandateEntity(mandateId);
        requireSignable(m);
        if (!consent) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "CONSENT_REQUIRED: cochez la case de consentement pour signer.");
        }
        MandateDocumentEntity d = documentService.documentFor(m);
        requireSameDocument(d, documentSha256);
        requireNotSigned(d, MandateSignatureEntity.ROLE_AGENCY);
        String agencyName = agencies.agencyName(m.getAgencyOrgId());
        String signer =
                CurrentUser.displayName().map(n -> n + " pour " + agencyName).orElse(agencyName);
        return record(
                m.getId(),
                d.getId(),
                s -> {
                    s.setSignerRole(MandateSignatureEntity.ROLE_AGENCY);
                    s.setSignerOrgId(m.getAgencyOrgId());
                    s.setSignerUserId(CurrentUser.id().orElse(null));
                    s.setSignerName(signer);
                    s.setMethod(METHOD_ACCOUNT);
                    s.setConsentText(AGENCY_CONSENT);
                },
                ip,
                userAgent);
    }

    // ---------------------------------------------------------------- enregistrement

    private MandateSignature record(
            Long mandateId,
            Long documentId,
            java.util.function.Consumer<MandateSignatureEntity> fill,
            String ip,
            String userAgent) {
        try {
            return transactions.execute(
                    status -> {
                        MandateEntity m = mandates.findById(mandateId).orElseThrow();
                        requireSignable(m);
                        MandateDocumentEntity d = documents.findById(documentId).orElseThrow();
                        MandateSignatureEntity s = new MandateSignatureEntity();
                        s.setDocumentId(d.getId());
                        s.setMandateId(m.getId());
                        s.setSignatureLevel(LEVEL_SIMPLE);
                        s.setDocumentSha256(d.getContentSha256());
                        s.setIpAddress(truncate(ip, 64));
                        s.setUserAgent(truncate(userAgent, 500));
                        s.setSignedAt(LocalDateTime.now());
                        fill.accept(s);
                        signatures.saveAndFlush(s);
                        completeIfBothSigned(m, d);
                        return status(m);
                    });
        } catch (DataIntegrityViolationException alreadySigned) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "ALREADY_SIGNED: cette partie a déjà signé le mandat.");
        }
    }

    private void completeIfBothSigned(MandateEntity m, MandateDocumentEntity d) {
        List<MandateSignatureEntity> all = signatures.findByDocumentIdOrderBySignedAtAsc(d.getId());
        boolean owner =
                all.stream()
                        .anyMatch(s -> MandateSignatureEntity.ROLE_OWNER.equals(s.getSignerRole()));
        boolean agency =
                all.stream()
                        .anyMatch(
                                s -> MandateSignatureEntity.ROLE_AGENCY.equals(s.getSignerRole()));
        if (!owner || !agency || d.getCompletedAt() != null) {
            return;
        }
        String signed = MandateDocumentService.signedHtml(d, all);
        d.setSignedHtml(signed);
        d.setSignedSha256(MandateDocumentService.sha256(signed));
        d.setCompletedAt(LocalDateTime.now());
        documents.save(d);
        if (m.getDossierId() != null) {
            orgScope.run(
                    m.getAgencyOrgId(),
                    () ->
                            dossierDocuments.storeGenerated(
                                    m.getDossierId(),
                                    "mandat-" + m.getId() + "-signe.html",
                                    signed.getBytes(StandardCharsets.UTF_8),
                                    "text/html",
                                    DOCUMENT_CATEGORY));
        }
        lifecycle.completeOnlineSignature(m);
    }

    // ---------------------------------------------------------------- règles

    /** Signature en ligne proposée si l'agence a le module « Signature électronique ». */
    boolean onlineAvailable(MandateEntity m) {
        return entitlements.isEnabled(m.getAgencyOrgId(), Feature.ADDON_ESIGN);
    }

    private boolean signable(MandateEntity m) {
        return onlineBlockedReason(m) == null;
    }

    /** Raison pour laquelle la signature en ligne n'est pas possible, ou {@code null}. */
    String onlineBlockedReason(MandateEntity m) {
        if (!onlineAvailable(m)) {
            return "ESIGN_DISABLED";
        }
        if (!MandateEntity.MANDATE_PENDING_SIGNATURE.equals(m.getStatus())) {
            return "MANDATE_NOT_PENDING";
        }
        boolean validated =
                documents
                        .findByMandateId(m.getId())
                        .map(MandateDocumentEntity::isTemplateValidated)
                        .orElse(documentService.templateValidated());
        if (!validated && !allowUnvalidatedTemplate) {
            return "TEMPLATE_NOT_VALIDATED";
        }
        if (!documentService.agencyIdentified(m) || signedWithoutIdentity(m)) {
            return "AGENCY_IDENTITY_MISSING";
        }
        return null;
    }

    /** Déjà signé par une partie sans RC ni ICE : ce document-là ne se complète plus. */
    private boolean signedWithoutIdentity(MandateEntity m) {
        return documents
                .findByMandateId(m.getId())
                .filter(MandateDocumentService::lacksAgencyIdentity)
                .filter(d -> !signatures.findByDocumentIdOrderBySignedAtAsc(d.getId()).isEmpty())
                .isPresent();
    }

    private void requireSignable(MandateEntity m) {
        String reason = onlineBlockedReason(m);
        if (reason == null) {
            return;
        }
        String message =
                switch (reason) {
                    case "ESIGN_DISABLED" ->
                            "ESIGN_DISABLED: la signature en ligne n'est pas activée pour cette"
                                    + " agence ; le mandat se signe sur papier.";
                    case "MANDATE_NOT_PENDING" ->
                            "MANDATE_NOT_PENDING: ce mandat n'attend pas de signature.";
                    case "AGENCY_IDENTITY_MISSING" ->
                            "AGENCY_IDENTITY_MISSING: le registre de commerce et l'ICE de l'agence"
                                    + " manquent sur le mandat ; elle doit d'abord les indiquer.";
                    default ->
                            "TEMPLATE_NOT_VALIDATED: le modèle de mandat n'est pas encore validé"
                                    + " par un juriste ; le mandat se signe sur papier.";
                };
        throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static void requireSameDocument(MandateDocumentEntity d, String sha256) {
        if (sha256 == null || !sha256.equalsIgnoreCase(d.getContentSha256())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "DOCUMENT_CHANGED: rechargez le mandat avant de le signer.");
        }
    }

    private void requireNotSigned(MandateDocumentEntity d, String role) {
        if (find(d, role).isPresent()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "ALREADY_SIGNED: cette partie a déjà signé le mandat.");
        }
    }

    private Optional<MandateSignatureEntity> find(MandateDocumentEntity d, String role) {
        return signatures.findByDocumentIdAndSignerRole(d.getId(), role);
    }

    private String ownerPhone(MandateEntity m) {
        return organizations
                .findByOrgId(m.getOwnerOrgId())
                .map(OrganizationEntity::getOwnerPhone)
                .filter(p -> !p.isBlank())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "OWNER_PHONE_MISSING: aucun numéro vérifié pour signer."));
    }

    /** Canal (WhatsApp, SMS) du code en attente, lu avant sa consommation. */
    private String pendingChannel(String phone) {
        return verifications
                .findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                        phone, PURPOSE_SIGN)
                .map(v -> truncate(v.getChannel(), 16))
                .orElse(null);
    }

    static String methodLabel(MandateSignatureEntity s) {
        return switch (s.getMethod() == null ? "" : s.getMethod()) {
            case METHOD_OTP ->
                    "Code à usage unique"
                            + (s.getOtpChannel() != null ? " (" + s.getOtpChannel() + ")" : "")
                            + " envoyé au numéro vérifié, consentement : « "
                            + s.getConsentText()
                            + " »";
            case METHOD_ACCOUNT ->
                    "Compte authentifié sur Atlas Immobilier, consentement : « "
                            + s.getConsentText()
                            + " »";
            case METHOD_PROVIDER ->
                    "Prestataire " + s.getProvider() + ", référence " + s.getProviderReference();
            default -> s.getMethod();
        };
    }

    static String maskPhone(String phone) {
        if (phone == null) {
            return null;
        }
        String p = phone.replaceAll("\\s", "");
        if (p.length() <= 6) {
            return "••••";
        }
        return p.substring(0, 4) + "•".repeat(p.length() - 6) + p.substring(p.length() - 2);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
