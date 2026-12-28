package com.example.backend.oauthapps;

import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.ApiUsageRepository;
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

    /**
     * Une autorisation. {@code requestsLast30Days} : appels faits avec elle (application et membre,
     * EX-OAU-020). {@code paused} : l'administrateur ne permet plus l'application aux membres, ses
     * jetons sont refusés tant qu'il ne la permet pas de nouveau (EX-OAU-009).
     */
    public record GrantView(
            Long id,
            Long appId,
            String appName,
            String subject,
            List<OAuthAppController.ScopeView> scopes,
            LocalDateTime grantedAt,
            LocalDateTime lastUsedAt,
            long requestsLast30Days,
            boolean paused) {}

    static final int USAGE_DAYS = 30;

    private final OAuthGrantRepository grants;
    private final OAuthAppRepository apps;
    private final WebhookSubscriptionRepository subscriptions;
    private final OAuthClientDirectory directory;
    private final OAuthMemberAccess memberAccess;
    private final ApiUsageRepository usage;

    private Clock clock = Clock.systemDefaultZone();

    public OAuthGrantService(
            OAuthGrantRepository grants,
            OAuthAppRepository apps,
            WebhookSubscriptionRepository subscriptions,
            OAuthClientDirectory directory,
            OAuthMemberAccess memberAccess,
            ApiUsageRepository usage) {
        this.grants = grants;
        this.apps = apps;
        this.subscriptions = subscriptions;
        this.directory = directory;
        this.memberAccess = memberAccess;
        this.usage = usage;
    }

    /** Horloge, remplacée dans les tests (méthode publique : elle traverse le proxy). */
    public void setClock(Clock clock) {
        this.clock = clock;
    }

    /**
     * Les autorisations d'un membre ; {@code admin} : il est administrateur, ses applications ne
     * sont jamais suspendues par la politique de l'agence.
     */
    @Transactional(readOnly = true)
    public List<GrantView> ofMember(String orgId, String subject, boolean admin) {
        return views(
                orgId,
                grants.findByOrgIdAndSubjectAndRevokedAtIsNullOrderByIdAsc(orgId, subject),
                !admin);
    }

    @Transactional(readOnly = true)
    public List<GrantView> ofMember(String orgId, String subject) {
        return ofMember(orgId, subject, false);
    }

    @Transactional(readOnly = true)
    public List<GrantView> ofAgency(String orgId) {
        return views(orgId, grants.findByOrgIdAndRevokedAtIsNullOrderByIdAsc(orgId), false);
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

    @Transactional
    public GrantView allowAgency(String orgId, Long appId) {
        return allowAgency(orgId, appId, null);
    }

    /**
     * Ouvre ou rouvre l'accès d'une application pour l'agence, sans membre (EX-OAU-011), avec les
     * portées que l'administrateur choisit parmi celles de l'application ({@code null} : toutes).
     * Un accès en cours prend les nouvelles portées : ses jetons suivent aussitôt.
     */
    @Transactional
    public GrantView allowAgency(String orgId, Long appId, List<String> scopes) {
        OAuthApp app =
                apps.findByIdAndOrgId(appId, orgId)
                        .filter(a -> a.getStatus() == OAuthAppStatus.ACTIVE)
                        .filter(a -> a.getKind() == OAuthAppKind.SERVER)
                        .orElseThrow(OAuthGrantService::notFound);
        java.util.Set<OAuthScope> chosen =
                scopes == null
                        ? OAuthAppService.agencyScopes(
                                app.scopeSet().stream().map(OAuthScope::value).toList(),
                                app.scopeSet(),
                                false)
                        : OAuthAppService.agencyScopes(scopes, app.scopeSet(), false);
        OAuthGrant grant =
                grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(appId)
                        .filter(OAuthGrant::isActive)
                        .orElseGet(
                                () -> {
                                    OAuthGrant created = new OAuthGrant();
                                    created.setOrgId(orgId);
                                    created.setAppId(appId);
                                    created.setGrantedAt(LocalDateTime.now(clock));
                                    return created;
                                });
        grant.setScopeSet(chosen);
        grant = grants.save(grant);
        String clientId = app.getClientId();
        afterCommit(() -> directory.setAgencyAccess(clientId, true));
        return views(orgId, List.of(grant), false).get(0);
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

    private List<GrantView> views(String orgId, List<OAuthGrant> found, boolean checkPaused) {
        Map<Long, OAuthApp> byId =
                apps
                        .findAllById(found.stream().map(OAuthGrant::getAppId).distinct().toList())
                        .stream()
                        .collect(Collectors.toMap(OAuthApp::getId, Function.identity()));
        Map<String, Long> calls = new java.util.HashMap<>();
        for (Object[] row :
                usage.sumAppRequestsSince(
                        orgId, java.time.LocalDate.now(clock).minusDays(USAGE_DAYS - 1L))) {
            calls.merge(
                    row[0] + "|" + row[1],
                    row[2] == null ? 0L : ((Number) row[2]).longValue(),
                    Long::sum);
        }
        return found.stream()
                .filter(g -> byId.containsKey(g.getAppId()))
                .map(
                        g -> {
                            OAuthApp app = byId.get(g.getAppId());
                            boolean paused =
                                    checkPaused
                                            && g.getSubject() != null
                                            && !memberAccess.membersMayUse(app);
                            return new GrantView(
                                    g.getId(),
                                    g.getAppId(),
                                    app.getName(),
                                    g.getSubject(),
                                    g.scopeSet().stream()
                                            .map(OAuthAppController.ScopeView::of)
                                            .toList(),
                                    g.getGrantedAt(),
                                    g.getLastUsedAt(),
                                    calls.getOrDefault(g.getAppId() + "|" + g.getSubject(), 0L),
                                    paused);
                        })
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
