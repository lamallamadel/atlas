package com.example.backend.platform;

import com.example.backend.portal.assistant.PortalAssistantCommonSettings;
import com.example.backend.portal.assistant.PortalAssistantNeutrality;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Assistant du portail commun, piloté par l'équipe Atlas (SF-33, EX-AGT-110) : interrupteur,
 * plafond de conversations par jour, budget d'IA du mois. Chaque changement est noté au journal de
 * la plateforme, avec les seules valeurs changées. L'équipe Atlas y lit aussi la mesure de
 * neutralité entre annonceurs (EX-AGT-111) et les volumes par agence (EX-AGT-112).
 *
 * <p>Réservé à {@code SUPER_ADMIN} : un administrateur d'agence, un modérateur, un comptable
 * reçoivent 403. Les agences règlent leur propre assistant dans leur écran Agents IA.
 */
@RestController
@RequestMapping("/api/v1/admin/portal-assistant")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformPortalAssistantController {

    private final PortalAssistantCommonSettings settings;
    private final PortalAssistantNeutrality neutrality;
    private final PlatformPortalAssistantVolumes volumes;

    public PlatformPortalAssistantController(
            PortalAssistantCommonSettings settings,
            PortalAssistantNeutrality neutrality,
            PlatformPortalAssistantVolumes volumes) {
        this.settings = settings;
        this.neutrality = neutrality;
        this.volumes = volumes;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.agents.AgentTrials trials;

    @org.springframework.beans.factory.annotation.Value("${atlas.portal.platform-org-id:ORG-001}")
    private String platformOrg;

    @org.springframework.web.bind.annotation.PostMapping("/test-runs")
    @PlatformAction(value = "PORTAL_ASSISTANT_TEST", org = "'PLATFORM'", target = "'PORTAL'")
    public java.util.List<com.example.backend.agents.AgentTrials.Result> testRun() {
        return trials.platform(platformOrg);
    }

    @GetMapping
    public PortalAssistantCommonSettings.Current current() {
        return settings.current();
    }

    @PutMapping
    @PlatformAction(value = "PORTAL_ASSISTANT_SET", org = "'PLATFORM'", target = "#body?.summary()")
    public PortalAssistantCommonSettings.Current change(
            @RequestBody PortalAssistantCommonSettings.Change body) {
        return settings.change(body);
    }

    /**
     * Neutralité entre annonceurs sur le portail commun (EX-AGT-111) : part des annonces citées,
     * part des visiteurs transmis, écart en points. Lue par l'équipe Atlas seulement.
     */
    @GetMapping("/neutrality")
    public PortalAssistantNeutrality.Measure neutrality(
            @RequestParam(defaultValue = "" + PortalAssistantNeutrality.PERIOD_DAYS) int days) {
        return neutrality.measure(days);
    }

    /**
     * Volumes du portail commun et des agences (EX-AGT-112) : des nombres, jamais un contenu. Ne
     * porte aucune écriture : l'équipe Atlas n'allume pas l'agent IA d'une agence (EX-AGT-113).
     */
    @GetMapping("/volumes")
    public PlatformPortalAssistantVolumes.Volumes volumes(
            @RequestParam(defaultValue = "" + PortalAssistantNeutrality.PERIOD_DAYS) int days) {
        return volumes.volumes(days);
    }
}
