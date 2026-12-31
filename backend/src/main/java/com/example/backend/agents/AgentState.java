package com.example.backend.agents;

/** État d'un agent IA pour une agence (SF-33, EX-AGT-002, code {@code AGENT_STATE}). */
public enum AgentState {
    /** Allumé, avec l'IA. */
    ON,
    /** Allumé, sans IA : IA non demandée, annexe IA non acceptée ou quota d'IA du mois atteint. */
    ON_NO_AI,
    /** Éteint par l'agence, ou jamais allumé. */
    OFF,
    /** Allumé par l'administrateur, mais un prérequis manque : il ne fait rien en attendant. */
    WAITING,
    /** À l'arrêt quoi que l'agence ait réglé : forfait, lecture seule ou suspension. */
    BLOCKED;

    /** L'agent IA travaille. */
    public boolean running() {
        return this == ON || this == ON_NO_AI;
    }
}
