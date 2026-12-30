package com.example.backend.dto;

import java.util.List;

/**
 * Statut courant d'un dossier et transitions possibles depuis celui-ci (ADR 0004). {@code stage}
 * vaut {@code OPEN}, {@code WON} ou {@code LOST} ; {@code requires} liste ce qu'il faut fournir
 * (ex. {@code lossReason}) ou préparer ({@code appointment}) avant la transition.
 */
public record DossierTransitionsResponse(
        String caseType,
        String statusCode,
        String statusLabel,
        String stage,
        List<Option> transitions,
        List<Step> steps) {

    /**
     * Étape du type de dossier, dans l'ordre du workflow ; « perdu » n'en fait pas partie. {@code
     * reached} : le dossier y est ou y est passé ; une étape sautée ne se montre pas comme faite.
     */
    public record Step(String statusCode, String label, String stage, boolean reached) {}

    /**
     * Une transition possible. {@code reasons} : valeurs acceptées pour la raison exigée ({@code
     * lossReason}), vide sinon. {@code needsApproval} : pour l'utilisateur courant, le passage
     * attendra la validation d'un manager.
     */
    public record Option(
            String statusCode,
            String label,
            String stage,
            List<String> requires,
            List<Reason> reasons,
            boolean needsApproval) {

        public Option(
                String statusCode,
                String label,
                String stage,
                List<String> requires,
                List<Reason> reasons) {
            this(statusCode, label, stage, requires, reasons, false);
        }
    }

    public record Reason(String code, String label) {}
}
