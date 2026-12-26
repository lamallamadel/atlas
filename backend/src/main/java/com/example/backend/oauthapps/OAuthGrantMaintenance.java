package com.example.backend.oauthapps;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.mandate.OrgScope;
import com.example.backend.service.TeamDirectoryService;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chaque heure : expiration des autorisations inutilisées depuis 90 jours (R-OAU-05), retrait de
 * celles des membres désactivés hors de l'écran Équipe (EX-OAU-010).
 */
@Component
public class OAuthGrantMaintenance {

    private static final Logger log = LoggerFactory.getLogger(OAuthGrantMaintenance.class);

    /** Au-delà, la liste de l'annuaire peut être tronquée : on ne retire rien. */
    private static final int DIRECTORY_PAGE = 1000;

    private final OAuthGrantService service;
    private final OAuthAppService apps;
    private final OAuthGrantRepository grants;
    private final TeamDirectoryService team;
    private final OrgScope orgScope;

    public OAuthGrantMaintenance(
            OAuthGrantService service,
            OAuthAppService apps,
            OAuthGrantRepository grants,
            TeamDirectoryService team,
            OrgScope orgScope) {
        this.service = service;
        this.apps = apps;
        this.grants = grants;
        this.team = team;
        this.orgScope = orgScope;
    }

    @Scheduled(cron = "${atlas.oauth-apps.maintenance-cron:0 23 * * * *}")
    public void hourly() {
        try {
            orgScope.unfiltered(apps::completeMcpScopes);
        } catch (RuntimeException e) {
            log.warn("Assistants : portées non complétées : {}", e.getMessage());
        }
        try {
            orgScope.unfiltered(service::expireUnused);
        } catch (RuntimeException e) {
            log.warn("Applications : expiration des autorisations en échec : {}", e.getMessage());
        }
        try {
            revokeLeftMembers();
        } catch (RuntimeException e) {
            log.warn("Applications : retrait des membres partis en échec : {}", e.getMessage());
        }
    }

    /**
     * Une agence dont l'annuaire ne répond pas, ou répond une liste vide ou peut-être tronquée, est
     * laissée pour l'heure suivante : on ne retire rien sur une liste incomplète.
     */
    public int revokeLeftMembers() {
        int revoked = 0;
        for (String orgId : orgScope.unfiltered(grants::findOrgIdsWithMemberGrants)) {
            TeamDirectoryService.Team members = team.team(orgId, true);
            if (!members.authoritative()
                    || members.members().isEmpty()
                    || members.members().size() >= DIRECTORY_PAGE) {
                continue;
            }
            Set<String> active =
                    members.members().stream()
                            .filter(TeamMemberResponse::enabled)
                            .map(TeamMemberResponse::userId)
                            .collect(Collectors.toSet());
            for (String subject : orgScope.unfiltered(() -> grants.findMembersWithGrants(orgId))) {
                if (!active.contains(subject)) {
                    revoked += orgScope.unfiltered(() -> service.revokeMember(orgId, subject));
                }
            }
        }
        return revoked;
    }
}
