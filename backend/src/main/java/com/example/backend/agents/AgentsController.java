package com.example.backend.agents;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Écran Agents IA de l'agence (SF-33, UC-AGT1 et UC-AGT2). L'administrateur et le manager lisent et
 * essaient ; seul l'administrateur écrit. L'agent et le comptable sont refusés (R-AGT-25). Le
 * module de chaque agent IA est vérifié par le service : la lecture demande au moins un module
 * ouvert, l'écriture, l'historique et l'essai celui de l'agent IA visé.
 */
@RestController
@RequestMapping("/api/v1/agents")
public class AgentsController {

    private final AgentsService agents;
    private final AgentPreviewService previews;

    public AgentsController(AgentsService agents, AgentPreviewService previews) {
        this.agents = agents;
        this.previews = previews;
    }

    @org.springframework.beans.factory.annotation.Autowired private AgentTrials trials;

    @PostMapping("/{key}/test-runs")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public java.util.List<AgentTrials.Result> run(@PathVariable String key) {
        if (com.example.backend.util.CurrentUser.hasAnyRole("SUPER_ADMIN"))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "SUPPORT_READ_ONLY");
        return trials.run(
                agents.trialAgent(com.example.backend.util.TenantContext.getOrgId(), key));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public AgentsService.View view() {
        return agents.view();
    }

    @PutMapping("/{key}")
    @PreAuthorize("hasRole('ADMIN')")
    public AgentsService.Card change(
            @PathVariable String key, @RequestBody AgentsService.Change body) {
        return agents.change(key, body);
    }

    @GetMapping("/{key}/history")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public List<AgentsService.HistoryEntry> history(@PathVariable String key) {
        return agents.history(key);
    }

    /** Essai : une lecture faite en POST, rien n'est écrit (EX-AGT-020). */
    @PostMapping("/{key}/preview")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public AgentPreviewService.Preview preview(
            @PathVariable String key, @Valid @RequestBody AgentPreviewService.PreviewRequest body) {
        return previews.preview(key, body);
    }
}
