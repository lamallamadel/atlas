package com.example.backend.platform;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.ai.AiCallLog;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.OrgScope;
import com.example.backend.portal.assistant.PortalAssistantAdvertiserDayRepository;
import com.example.backend.portal.assistant.PortalAssistantDays;
import com.example.backend.portal.assistant.PortalAssistantNeutrality;
import com.example.backend.repository.OrganizationRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assistant du portail : ce que l'équipe Atlas lit d'une agence (SF-33, EX-AGT-112). Des volumes et
 * des requêtes d'IA, jamais le contenu d'une conversation, d'un dossier ou d'un plan ; celui-ci ne
 * se lit qu'en accès support, en lecture seule. Rien ne s'écrit ici : l'équipe Atlas n'allume pas
 * l'agent IA d'une agence (EX-AGT-113).
 *
 * <p>Le coût se lit en requêtes d'IA, l'unité des forfaits : aucun tarif en dirhams n'est fixé
 * (D-AGT-15).
 */
@Service
public class PlatformPortalAssistantVolumes {

    /** Au-delà, la table renvoie aux fiches des agences. */
    static final int MAX_AGENCIES = 200;

    static final String ON = "ON";
    static final String ON_NO_AI = "ON_NO_AI";
    static final String OFF = "OFF";

    /**
     * Le portail commun sur la période.
     *
     * @param conversations fenêtres ouvertes sur le portail commun
     * @param handoffs visiteurs transmis depuis le portail commun, tous annonceurs confondus
     * @param refused passages de main refusés sur le portail commun
     */
    public record Common(long conversations, long handoffs, long refused) {}

    /**
     * @param assistant {@code ON}, {@code ON_NO_AI} ou {@code OFF} : l'assistant du portail de
     *     l'agence, tel que son administrateur l'a réglé et que son forfait le permet
     * @param conversations fenêtres ouvertes sur son domaine
     * @param handoffs visiteurs qui lui ont été transmis, d'où qu'ils viennent
     * @param refused passages de main refusés sur le portail commun, pour ses annonces
     * @param aiRequests requêtes d'IA de l'agence, toutes fonctions confondues
     * @param aiFailures requêtes d'IA sans réponse du modèle
     */
    public record Agency(
            String orgId,
            String name,
            String assistant,
            long conversations,
            long handoffs,
            long refused,
            long aiRequests,
            long aiFailures) {}

    /**
     * @param total agences qui ont un assistant allumé ou un chiffre sur la période ; {@code
     *     agencies} n'en rend que les {@value #MAX_AGENCIES} premières
     */
    public record Volumes(int days, Common common, List<Agency> agencies, int total) {}

    private final OrganizationRepository organizations;
    private final PortalAssistantDays days;
    private final PortalAssistantNeutrality neutrality;
    private final AgentsService agents;
    private final AiCallLog calls;
    private final OrgScope orgScope;
    private final String platformOrgId;

    public PlatformPortalAssistantVolumes(
            OrganizationRepository organizations,
            PortalAssistantDays days,
            PortalAssistantNeutrality neutrality,
            AgentsService agents,
            AiCallLog calls,
            OrgScope orgScope,
            @Value("${atlas.portal.platform-org-id:ORG-001}") String platformOrgId) {
        this.organizations = organizations;
        this.days = days;
        this.neutrality = neutrality;
        this.agents = agents;
        this.calls = calls;
        this.orgScope = orgScope;
        this.platformOrgId = platformOrgId;
    }

    @Transactional(readOnly = true)
    public Volumes volumes(int asked) {
        int period = Math.max(1, Math.min(PortalAssistantNeutrality.MAX_DAYS, asked));
        Map<String, PortalAssistantDays.Week> windows = days.period(period);
        Map<String, PortalAssistantAdvertiserDayRepository.Sum> common = neutrality.sums(period);
        Map<String, AiCallLog.Requests> requests = calls.requestsByOrg(period);
        PortalAssistantDays.Week none = new PortalAssistantDays.Week(0, 0);
        AiCallLog.Requests noRequest = new AiCallLog.Requests(0, 0);

        List<Agency> rows =
                organizations.findByOrgType(OrganizationEntity.TYPE_AGENCY).stream()
                        .filter(o -> !platformOrgId.equals(o.getOrgId()))
                        .map(
                                o -> {
                                    String orgId = o.getOrgId();
                                    PortalAssistantDays.Week w = windows.getOrDefault(orgId, none);
                                    var c = common.get(orgId);
                                    AiCallLog.Requests r = requests.getOrDefault(orgId, noRequest);
                                    return new Agency(
                                            orgId,
                                            o.getDisplayName() == null
                                                            || o.getDisplayName().isBlank()
                                                    ? orgId
                                                    : o.getDisplayName(),
                                            assistant(orgId),
                                            w.conversations(),
                                            w.handoffs(),
                                            c == null ? 0 : c.getRefused(),
                                            r.calls(),
                                            r.failures());
                                })
                        .filter(
                                a ->
                                        !OFF.equals(a.assistant())
                                                || a.conversations() > 0
                                                || a.handoffs() > 0
                                                || a.refused() > 0
                                                || a.aiRequests() > 0)
                        .sorted(
                                Comparator.comparing(
                                                (Agency a) -> -(a.conversations() + a.handoffs()))
                                        .thenComparing(a -> -a.aiRequests())
                                        .thenComparing(Agency::name))
                        .toList();
        return new Volumes(
                period,
                new Common(
                        windows.getOrDefault(platformOrgId, none).conversations(),
                        common.values().stream()
                                .mapToLong(PortalAssistantAdvertiserDayRepository.Sum::getHandoffs)
                                .sum(),
                        common.values().stream()
                                .mapToLong(PortalAssistantAdvertiserDayRepository.Sum::getRefused)
                                .sum()),
                rows.stream().limit(MAX_AGENCIES).toList(),
                rows.size());
    }

    /** Lu comme l'agence le lirait : ses réglages, son forfait, sa suspension. */
    private String assistant(String orgId) {
        return orgScope.as(
                orgId,
                () ->
                        !agents.running(orgId, AgentKey.PORTAL)
                                ? OFF
                                : agents.aiAllowed(orgId, AgentKey.PORTAL) ? ON : ON_NO_AI);
    }
}
