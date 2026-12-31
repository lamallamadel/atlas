package com.example.backend.agents;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Écran Agents IA de l'agence (SF-33, UC-AGT1). L'administrateur et le manager lisent ; seul
 * l'administrateur écrit. L'agent et le comptable sont refusés (R-AGT-25). Le module de chaque
 * agent IA est vérifié par le service : la lecture demande au moins un module ouvert, l'écriture
 * celui de l'agent IA visé.
 */
@RestController
@RequestMapping("/api/v1/agents")
public class AgentsController {

    private final AgentsService agents;

    public AgentsController(AgentsService agents) {
        this.agents = agents;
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
}
