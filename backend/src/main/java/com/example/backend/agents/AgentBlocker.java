package com.example.backend.agents;

/**
 * Ce qu'un agent IA attend (SF-33, EX-AGT-003, code {@code AGENT_BLOCKER}). Trois familles, dans
 * l'ordre où une carte les nomme :
 *
 * <ul>
 *   <li>l'agent IA est à l'arrêt quoi que l'agence ait réglé ({@link AgentState#BLOCKED}) ;
 *   <li>un prérequis que l'agence peut lever elle-même ({@link AgentState#WAITING}) ;
 *   <li>l'IA seule attend : l'agent IA continue sans IA ({@link AgentState#ON_NO_AI}).
 * </ul>
 */
public enum AgentBlocker {
    /** Module coupé : jamais rendu dans une carte, la carte n'existe pas (403 sur l'écriture). */
    MODULE_OFF(Kind.STOPS),
    SUSPENDED(Kind.STOPS),
    READ_ONLY(Kind.STOPS),
    PLAN(Kind.STOPS),
    WHATSAPP_NOT_LINKED(Kind.WAITS),
    TEMPLATE_NOT_APPROVED(Kind.WAITS),
    AI_ANNEX(Kind.AI_ONLY),
    AI_QUOTA(Kind.AI_ONLY),
    AI_TEST(Kind.AI_ONLY),
    /** Agence en essai : l'estimation du bien s'allume, sans IA générative (EX-AGT-128). */
    AI_TRIAL(Kind.AI_ONLY);

    public enum Kind {
        STOPS,
        WAITS,
        AI_ONLY
    }

    private final Kind kind;

    AgentBlocker(Kind kind) {
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
