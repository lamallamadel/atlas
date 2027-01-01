package com.example.backend.owner;

import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.mandate.MandateMarketplaceService;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.AuditEventService;
import com.example.backend.service.FileStorageStrategy;
import com.example.backend.service.SearchService;
import com.example.backend.util.DbTime;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Suppression de son compte par le propriétaire (R-PROP-14, décision d'Adel du 2026-12-29) : tout
 * de suite après un code reçu par téléphone, et sans retour possible.
 *
 * <p>Tout ce qui appartient à son organisation est effacé : annonces, photos, visiteurs, messages,
 * accords, journaux. Restent les mandats, même terminés, avec leur document signé, leur demande, la
 * proposition acceptée et la fiche du bien ; les dossiers des agences ne sont pas touchés. Un
 * mandat en cours doit d'abord être terminé.
 */
@Service
public class OwnerAccountDeletionService {

    private static final Logger log = LoggerFactory.getLogger(OwnerAccountDeletionService.class);
    private static final String PURPOSE = PhoneVerificationService.PURPOSE_OWNER_ACCOUNT_DELETION;
    static final String CLOSED_NAME = "Compte supprimé";

    /**
     * Tables de l'organisation du propriétaire, dans l'ordre des clés étrangères ; ce qui pend à un
     * dossier part avec lui. Une nouvelle table qui reçoit des lignes d'un propriétaire s'ajoute
     * ici : {@code OwnerSpaceBackendE2ETest} relit toutes les tables portant {@code org_id}.
     */
    private static final List<String> TABLES =
            List.of(
                    "document_workflow",
                    "outbound_message",
                    "dossier",
                    "consentement",
                    "consentement_event",
                    "message",
                    "partie_prenante",
                    "contact_opportunity",
                    "account",
                    "customer_contact",
                    "customer",
                    "opportunity",
                    "client_auth_token",
                    "lead",
                    "contact",
                    "annonce_report",
                    "annonce_media",
                    "annonce",
                    "activity",
                    "notification",
                    "lead_score",
                    "lead_scoring_config",
                    "next_action_signal",
                    "user_preferences",
                    "user_profile",
                    "organization_settings",
                    "audit_event");

    private final OwnerContext ownerContext;
    private final PhoneVerificationService verification;
    private final OwnerDirectory directory;
    private final OrganizationRepository organizations;
    private final MandateRepository mandates;
    private final MandateMarketplaceService marketplace;
    private final LeadConversationService conversations;
    private final FileStorageStrategy storage;
    private final ObjectProvider<SearchService> search;
    private final ObjectProvider<CacheManager> caches;
    private final AuditEventService audit;
    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final TransactionTemplate transaction;

    public OwnerAccountDeletionService(
            OwnerContext ownerContext,
            PhoneVerificationService verification,
            OwnerDirectory directory,
            OrganizationRepository organizations,
            MandateRepository mandates,
            MandateMarketplaceService marketplace,
            LeadConversationService conversations,
            @Qualifier("fileStorageStrategy") FileStorageStrategy storage,
            ObjectProvider<SearchService> search,
            ObjectProvider<CacheManager> caches,
            AuditEventService audit,
            JdbcTemplate jdbc,
            EntityManager em,
            PlatformTransactionManager transactions) {
        this.ownerContext = ownerContext;
        this.verification = verification;
        this.directory = directory;
        this.organizations = organizations;
        this.mandates = mandates;
        this.marketplace = marketplace;
        this.conversations = conversations;
        this.storage = storage;
        this.search = search;
        this.caches = caches;
        this.audit = audit;
        this.jdbc = jdbc;
        this.em = em;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** Étape 1 : envoie le code au téléphone du compte ; renvoie ce numéro, masqué. */
    public String start(String ipAddress) {
        OrganizationEntity org = ownerContext.requireOwnerOrg();
        requireNoLiveMandate(org.getOrgId());
        if (org.getOwnerPhone() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "PHONE_MISSING: ce compte n'a pas de téléphone vérifié.");
        }
        verification.send(org.getOwnerPhone(), PURPOSE, ipAddress);
        return PhoneNumbers.mask(org.getOwnerPhone());
    }

    /**
     * Étape 2 : code, puis effacement. Le code se vérifie hors de la transaction, pour qu'un essai
     * raté reste compté.
     */
    public void complete(String code) {
        OrganizationEntity org = ownerContext.requireOwnerOrg();
        requireNoLiveMandate(org.getOrgId());
        verification.verify(org.getOwnerPhone(), PURPOSE, code);
        transaction.executeWithoutResult(s -> erase(org.getOrgId()));
    }

    private void requireNoLiveMandate(String orgId) {
        boolean live =
                mandates.findByOwnerOrgIdOrderByCreatedAtDesc(orgId).stream()
                        .map(MandateEntity::getStatus)
                        .anyMatch(MandateMarketplaceService.LIVE_MANDATE::contains);
        if (live) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "ACCOUNT_HAS_MANDATE: terminez d'abord vos mandats en cours.");
        }
    }

    private void erase(String orgId) {
        jdbc.queryForList("SELECT id FROM organization WHERE org_id = ? FOR UPDATE", orgId);
        requireNoLiveMandate(orgId);
        OrganizationEntity org = organizations.findByOrgId(orgId).orElseThrow();
        String phone = org.getOwnerPhone();
        String userId = org.getOwnerUserId();

        warnVisitors(orgId);
        warnAgencies(orgId);
        em.flush();

        List<String> files = files(orgId);
        List<Long> listings = ids("SELECT id FROM annonce WHERE org_id = ?", orgId);
        List<Long> dossiers = ids("SELECT id FROM dossier WHERE org_id = ?", orgId);
        for (String table : TABLES) {
            jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", orgId);
        }
        eraseMarketplace(orgId);
        jdbc.update("DELETE FROM phone_verification WHERE phone = ?", phone);
        jdbc.update(
                "UPDATE organization SET display_name = ?, owner_phone = NULL, owner_user_id ="
                        + " NULL, contact_phone = NULL, contact_email = NULL, address_line = NULL,"
                        + " city = NULL, website = NULL, closed_at = ? WHERE org_id = ?",
                CLOSED_NAME,
                DbTime.toDb(LocalDateTime.now()),
                orgId);
        em.clear();
        audit.logEvent(
                "ORGANIZATION", org.getId(), "DELETED", "Compte supprimé par son propriétaire");
        em.flush();

        afterCommit(files, listings, dossiers);
        // En dernier : si l'annuaire refuse, rien n'est effacé et le propriétaire peut réessayer.
        if (userId != null) {
            directory.deleteOwner(userId);
        }
        log.info("Compte propriétaire supprimé : org={}", orgId);
    }

    /** Les visiteurs qui attendaient une visite sont prévenus qu'elle n'aura pas lieu. */
    private void warnVisitors(String orgId) {
        List<Map<String, Object>> visits =
                jdbc.queryForList(
                        "SELECT id, dossier_id FROM appointment WHERE org_id = ? AND start_time > ?"
                                + " AND status IN ("
                                + String.join(
                                        ", ",
                                        AppointmentStatus.PLANNED.stream()
                                                .map(s -> "'" + s.name() + "'")
                                                .toList())
                                + ")",
                        orgId,
                        DbTime.toDb(LocalDateTime.now()));
        for (Map<String, Object> v : visits) {
            conversations.cancelVisit(
                    ((Number) v.get("dossier_id")).longValue(), ((Number) v.get("id")).longValue());
        }
    }

    /**
     * Les agences dont la proposition attendait une réponse savent que la demande est close, aussi
     * quand un mandat simple a déjà été confié à une autre.
     */
    private void warnAgencies(String orgId) {
        for (Map<String, Object> p :
                jdbc.queryForList(
                        "SELECT p.agency_org_id, p.agent_user_id, r.city FROM mandate_proposal p"
                                + " JOIN mandate_request r ON r.id = p.request_id WHERE"
                                + " r.owner_org_id = ? AND p.status IN"
                                + " ('MPROP_SENT', 'MPROP_SHORTLISTED')",
                        orgId)) {
            marketplace.notifyAgency(
                    (String) p.get("agency_org_id"),
                    (String) p.get("agent_user_id"),
                    "Demande close",
                    "La demande du propriétaire à " + p.get("city") + " est close.",
                    "/pro/mandats");
        }
    }

    /** Demandes, propositions et biens sans mandat. Ce qui porte un mandat reste avec lui. */
    private void eraseMarketplace(String orgId) {
        String mine = "(SELECT id FROM mandate_request WHERE owner_org_id = ?)";
        String others =
                "(SELECT p.id FROM mandate_proposal p WHERE p.request_id IN "
                        + mine
                        + " AND p.id NOT IN (SELECT m.proposal_id FROM mandate m WHERE"
                        + " m.owner_org_id = ?))";
        jdbc.update("DELETE FROM marketplace_message WHERE proposal_id IN " + others, orgId, orgId);
        List<Long> proposals =
                ids("SELECT p.id FROM mandate_proposal p WHERE p.id IN " + others, orgId, orgId);
        proposals.forEach(id -> jdbc.update("DELETE FROM mandate_proposal WHERE id = ?", id));
        jdbc.update("DELETE FROM mandate_invitation WHERE request_id IN " + mine, orgId);
        // L'agence garde l'estimation qu'elle a faite du bien, sans lien vers la demande (SF-33,
        // EX-AGT-095) : l'estimation ne porte rien du particulier.
        jdbc.update(
                "UPDATE valuation SET mandate_request_id = NULL WHERE mandate_request_id IN (SELECT"
                        + " id FROM mandate_request WHERE owner_org_id = ? AND id NOT IN (SELECT"
                        + " m.request_id FROM mandate m WHERE m.owner_org_id = ?))",
                orgId,
                orgId);
        jdbc.update(
                "DELETE FROM mandate_request WHERE owner_org_id = ? AND id NOT IN (SELECT"
                        + " m.request_id FROM mandate m WHERE m.owner_org_id = ?)",
                orgId,
                orgId);

        // Un bien qu'une agence suit (mandat, annonce, affaire ou lien de propriétaire) reste.
        for (Long id :
                ids(
                        "SELECT p.id FROM property p WHERE p.owner_org_id = ?"
                                + " AND NOT EXISTS (SELECT 1 FROM mandate m WHERE m.property_id ="
                                + " p.id) AND NOT EXISTS (SELECT 1 FROM annonce a WHERE"
                                + " a.property_id = p.id)"
                                + " AND NOT EXISTS (SELECT 1 FROM opportunity o WHERE o.property_id ="
                                + " p.id) AND NOT EXISTS (SELECT 1 FROM account c WHERE c.property_id"
                                + " = p.id) AND NOT EXISTS (SELECT 1 FROM contact_opportunity l JOIN"
                                + " bien_proprietaire b ON b.id = l.property_owner_id WHERE"
                                + " b.property_id = p.id)",
                        orgId)) {
            jdbc.update("DELETE FROM bien_proprietaire WHERE property_id = ?", id);
            jdbc.update("DELETE FROM property WHERE id = ?", id);
        }
    }

    private List<String> files(String orgId) {
        List<String> paths = new ArrayList<>();
        for (String table : List.of("annonce_media", "document")) {
            paths.addAll(
                    jdbc.queryForList(
                            "SELECT storage_path FROM "
                                    + table
                                    + " WHERE org_id = ? AND storage_path IS NOT NULL",
                            String.class,
                            orgId));
        }
        return paths;
    }

    private List<Long> ids(String sql, Object... args) {
        return jdbc.queryForList(sql, Long.class, args);
    }

    private void afterCommit(List<String> files, List<Long> listings, List<Long> dossiers) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        for (String path : files) {
                            quietly(() -> storage.delete(path), "fichier " + path);
                        }
                        search.ifAvailable(
                                s -> {
                                    listings.forEach(
                                            id ->
                                                    quietly(
                                                            () -> s.deleteAnnonceIndex(id),
                                                            "annonce " + id));
                                    dossiers.forEach(
                                            id ->
                                                    quietly(
                                                            () -> s.deleteDossierIndex(id),
                                                            "dossier " + id));
                                });
                        caches.ifAvailable(
                                c -> {
                                    for (String name : List.of("annonce", "dossier")) {
                                        Cache cache = c.getCache(name);
                                        if (cache != null) {
                                            quietly(cache::clear, "cache " + name);
                                        }
                                    }
                                });
                    }
                });
    }

    private static void quietly(Runnable action, String what) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.warn("Suppression d'un compte propriétaire : {} non retiré", what, e);
        }
    }
}
