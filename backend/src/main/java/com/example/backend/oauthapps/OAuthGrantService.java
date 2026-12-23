package com.example.backend.oauthapps;

import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.WebhookSubscriptionRepository;
import com.example.backend.util.CurrentUser;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * Autorisations données aux applications (SF-28, EX-OAU-010, 017 à 019, R-OAU-05) : les voir, les
 * retirer (Atlas refuse aussitôt leurs jetons, Keycloak retire le consentement, leurs abonnements
 * aux événements disparaissent), les faire expirer après 90 jours sans usage.
 */
@Service
public class OAuthGrantService {

    private static final Logger log = LoggerFactory.getLogger(OAuthGrantService.class);

    /** R-OAU-05 : une autorisation inutilisée pendant 90 jours expire. */
    static final int UNUSED_DAYS = 90;

    public static final String BY_MEMBER = "MEMBER";
    public static final String BY_ADMIN = "ADMIN";
    public static final String MEMBER_DISABLED = "MEMBER_DISABLED";
    public static final String EXPIRED = "EXPIRED";

    public record GrantView(
            Long id,
            Long appId,
            String appName,
            String subject,
            List<OAuthAppController.ScopeView> scopes,
            LocalDateTime grantedAt,
            LocalDateTime lastUsedAt) {}

    private final OAuthGrantRepository grants;
    private final OAuthAppRepository apps;
    private final WebhookSubscriptionRepository subscriptions;
    private final OAuthClientDirectory directory;

    private Clock clock = Clock.systemDefaultZone();

    public OAuthGrantService(
            OAuthGrantRepository grants,
            OAuthAppRepository apps,
            WebhookSubscriptionRepository subscriptions,
            OAuthClientDirectory directory) {
        this.grants = grants;
        this.apps = apps;
        this.subscriptions = subscriptions;
        this.directory = directory;
    }

    /** Horloge, remplacée dans les tests (méthode publique : elle traverse le proxy). */
    public void setClock(Clock clock) {
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<GrantView> ofMember(String orgId, String subject) {
        return views(grants.findByOrgIdAndSubjectAndRevokedAtIsNullOrderByIdAsc(orgId, subject));
    }

    @Transactional(readOnly = true)
    public List<GrantView> ofAgency(String orgId) {
        return views(grants.findByOrgIdAndRevokedAtIsNullOrderByIdAsc(orgId));
    }

    /** Retrait par le membre lui-même : seulement ses propres autorisations (404 sinon). */
    @Transactional
    public void revokeOwn(String orgId, String subject, Long id) {
        OAuthGrant grant = active(orgId, id);
        if (!subject.equals(grant.getSubject())) {
            throw notFound();
        }
        revoke(grant, BY_MEMBER);
    }

    /** Retrait par l'administrateur : toute autorisation de l'agence, de membre ou d'agence. */
    @Transactional
    public void revokeByAdmin(String orgId, Long id) {
        revoke(active(orgId, id), BY_ADMIN);
    }

    /** EX-OAU-010 : un membre désactivé ou parti perd toutes ses autorisations. */
    @Transactional
    public int revokeMember(String orgId, String subject) {
        List<OAuthGrant> found =
                grants.findByOrgIdAndSubjectAndRevokedAtIsNullOrderByIdAsc(orgId, subject);
        found.forEach(g -> revoke(g, MEMBER_DISABLED));
        return found.size();
    }

    /** R-OAU-05. Renvoie le nombre d'autorisations expirées. */
    @Transactional
    public int expireUnused() {
        List<OAuthGrant> found =
                grants.findUnusedSince(LocalDateTime.now(clock).minusDays(UNUSED_DAYS));
        found.forEach(g -> revoke(g, EXPIRED));
        return found.size();
    }

    /**
     * Rouvre le mode serveur à serveur d'une application après son retrait : une nouvelle
     * autorisation d'agence, avec les portées de l'application (EX-OAU-011).
     */
    @Transactional
    public GrantView allowAgency(String orgId, Long appId) {
        OAuthApp app =
                apps.findByIdAndOrgId(appId, orgId)
                        .filter(a -> a.getStatus() == OAuthAppStatus.ACTIVE)
                        .filter(a -> a.getKind() == OAuthAppKind.SERVER)
                        .orElseThrow(OAuthGrantService::notFound);
        OAuthGrant grant =
                grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(appId)
                        .filter(OAuthGrant::isActive)
                        .orElseGet(
                                () -> {
                                    OAuthGrant created = new OAuthGrant();
                                    created.setOrgId(orgId);
                                    created.setAppId(appId);
                                    created.setScopeSet(app.scopeSet());
                                    created.setGrantedAt(LocalDateTime.now(clock));
                                    return grants.save(created);
                                });
        String clientId = app.getClientId();
        afterCommit(() -> directory.setAgencyAccess(clientId, true));
        return views(List.of(grant)).get(0);
    }

    private void revoke(OAuthGrant grant, String reason) {
        grant.revoke(LocalDateTime.now(clock), CurrentUser.id().orElse(reason), reason);
        grants.save(grant);
        List<WebhookSubscriptionEntity> made =
                subscriptions.findByOrgIdAndOauthGrantId(grant.getOrgId(), grant.getId());
        subscriptions.deleteAll(made);
        String clientId = apps.findById(grant.getAppId()).map(OAuthApp::getClientId).orElse(null);
        if (clientId == null) {
            return;
        }
        String subject = grant.getSubject();
        afterCommit(
                () -> {
                    if (subject == null) {
                        directory.setAgencyAccess(clientId, false);
                    } else {
                        directory.revokeMember(clientId, subject);
                    }
                });
    }

    private OAuthGrant active(String orgId, Long id) {
        return grants.findByIdAndOrgId(id, orgId)
                .filter(OAuthGrant::isActive)
                .orElseThrow(OAuthGrantService::notFound);
    }

    private List<GrantView> views(List<OAuthGrant> found) {
        Map<Long, OAuthApp> byId =
                apps.findAllById(found.stream().map(OAuthGrant::getAppId).distinct().toList())
                        .stream()
                        .collect(Collectors.toMap(OAuthApp::getId, Function.identity()));
        return found.stream()
                .filter(g -> byId.containsKey(g.getAppId()))
                .map(
                        g ->
                                new GrantView(
                                        g.getId(),
                                        g.getAppId(),
                                        byId.get(g.getAppId()).getName(),
                                        g.getSubject(),
                                        g.scopeSet().stream()
                                                .map(OAuthAppController.ScopeView::of)
                                                .toList(),
                                        g.getGrantedAt(),
                                        g.getLastUsedAt()))
                .toList();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Autorisation introuvable");
    }

    private static void afterCommit(Runnable action) {
        Runnable safe =
                () -> {
                    try {
                        action.run();
                    } catch (RuntimeException e) {
                        log.error("Action différée sur le serveur d'autorisation en échec", e);
                    }
                };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            safe.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        safe.run();
                    }
                });
    }
}
