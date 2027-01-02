package com.example.backend.portal.assistant;

import com.example.backend.util.CurrentUser;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Réglages de l'assistant du portail commun, tenus par l'équipe Atlas (SF-33, EX-AGT-110) :
 * interrupteur, plafond de conversations par jour, budget d'IA du mois.
 *
 * <p>Ils ne valent que pour le portail commun. Sur son domaine, chaque agence garde son propre
 * interrupteur et son propre plafond (écran Agents IA). La propriété {@code
 * atlas.portal-assistant.enabled} reste au-dessus des deux : c'est le coupe-circuit du serveur
 * (T-AGT-09). Coupée, rien n'ouvre nulle part, quoi que dise cette table.
 *
 * <p>Tant que l'équipe Atlas n'a rien enregistré, la table est vide et les propriétés du serveur
 * valent : portail commun allumé sous le coupe-circuit, plafond {@code
 * atlas.portal-assistant.daily-cap}. Le premier enregistrement crée la ligne, qui les remplace.
 */
@Service
public class PortalAssistantCommonSettings {

    public static final int DAILY_CAP_MIN = 100;
    public static final int DAILY_CAP_MAX = 20_000;
    public static final int MONTHLY_BUDGET_MAX = 100_000;

    /**
     * @param enabled l'interrupteur du portail commun
     * @param serverEnabled le coupe-circuit du serveur ; coupé, l'assistant ne travaille nulle part
     * @param monthlyBudget en dirhams ; null tant qu'il n'est pas réglé
     * @param openedToday fenêtres ouvertes aujourd'hui sur le portail commun (jour du Maroc)
     * @param saved faux tant que les valeurs viennent des propriétés du serveur
     */
    public record Current(
            boolean enabled,
            boolean serverEnabled,
            int dailyCap,
            Integer monthlyBudget,
            long reservedCentimes,
            boolean budgetReached,
            int openedToday,
            boolean saved,
            String changedBy,
            LocalDateTime changedAt) {

        /** L'assistant est proposé sur le portail commun, plafond du jour mis à part. */
        @JsonProperty("running")
        public boolean running() {
            return enabled && serverEnabled;
        }
    }

    /** Ce que l'équipe Atlas change ; une valeur absente n'est pas touchée. */
    public record Change(Boolean enabled, Integer dailyCap, Integer monthlyBudget) {

        /**
         * Ce que le journal de la plateforme retient du changement, en clair pour qui le relit : «
         * Éteint », « Plafond : 2000 conversations par jour ; budget du mois : 4000 DH ». Ni secret
         * ni personne.
         */
        public String summary() {
            List<String> parts = new ArrayList<>();
            if (enabled != null) {
                parts.add(enabled ? "allumé" : "éteint");
            }
            if (dailyCap != null) {
                parts.add("plafond : " + dailyCap + " conversations par jour");
            }
            if (monthlyBudget != null) {
                parts.add("budget du mois : " + monthlyBudget + " DH");
            }
            String text = String.join(" ; ", parts);
            return text.isEmpty() ? text : text.substring(0, 1).toUpperCase() + text.substring(1);
        }
    }

    private final PortalAssistantCommonSettingsRepository rows;
    private final PortalAssistantSettings server;
    private final PortalAssistantDayRepository days;
    private final PortalAssistantDays clock;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate spend;

    @Value("${atlas.portal-assistant.max-call-centimes:0}")
    private int maxCall;

    private final String platformOrgId;

    public PortalAssistantCommonSettings(
            PortalAssistantCommonSettingsRepository rows,
            PortalAssistantSettings server,
            PortalAssistantDayRepository days,
            PortalAssistantDays clock,
            @Value("${atlas.portal.platform-org-id:ORG-001}") String platformOrgId) {
        this.rows = rows;
        this.server = server;
        this.days = days;
        this.clock = clock;
        this.platformOrgId = platformOrgId;
    }

    /** L'équipe Atlas laisse l'assistant du portail commun allumé. */
    @Transactional(readOnly = true)
    public boolean enabled() {
        return row().map(PortalAssistantCommonSettingsEntity::isEnabled).orElse(true);
    }

    /** Fenêtres par jour, au plus, sur le portail commun ; 0 = aucune fenêtre. */
    @Transactional(readOnly = true)
    public int dailyCap() {
        return row().map(PortalAssistantCommonSettingsEntity::getDailyCap)
                .orElseGet(server::dailyCap);
    }

    @Transactional(readOnly = true)
    public Current current() {
        Optional<PortalAssistantCommonSettingsEntity> row = row();
        Integer opened = days.conversations(platformOrgId, clock.today());
        long reserved =
                spend.queryForObject(
                        "select coalesce(sum(reserved_centimes),0) from portal_ai_spend where period_start=?",
                        Long.class,
                        clock.today().withDayOfMonth(1));
        Integer budget =
                row.map(PortalAssistantCommonSettingsEntity::getMonthlyBudget).orElse(null);
        return new Current(
                row.map(PortalAssistantCommonSettingsEntity::isEnabled).orElse(true),
                server.enabled(),
                row.map(PortalAssistantCommonSettingsEntity::getDailyCap)
                        .orElseGet(server::dailyCap),
                row.map(PortalAssistantCommonSettingsEntity::getMonthlyBudget).orElse(null),
                reserved,
                budget != null && reserved + Math.max(maxCall, 1) > 100L * budget,
                opened == null ? 0 : opened,
                row.isPresent(),
                row.map(PortalAssistantCommonSettingsEntity::getChangedByName).orElse(null),
                row.map(PortalAssistantCommonSettingsEntity::getUpdatedAt).orElse(null));
    }

    /**
     * Enregistre le changement. 400 {@code PORTAL_ASSISTANT_SETTINGS} et rien n'est écrit : aucune
     * valeur envoyée, plafond hors de {@value #DAILY_CAP_MIN} à {@value #DAILY_CAP_MAX}, budget
     * hors de 0 à {@value #MONTHLY_BUDGET_MAX} DH.
     */
    @Transactional
    public Current change(Change change) {
        if (change == null
                || (change.enabled() == null
                        && change.dailyCap() == null
                        && change.monthlyBudget() == null)) {
            throw invalid("aucun réglage à enregistrer.");
        }
        if (change.dailyCap() != null
                && (change.dailyCap() < DAILY_CAP_MIN || change.dailyCap() > DAILY_CAP_MAX)) {
            throw invalid(
                    "« dailyCap » va de "
                            + DAILY_CAP_MIN
                            + " à "
                            + DAILY_CAP_MAX
                            + " conversations par jour.");
        }
        if (change.monthlyBudget() != null
                && (change.monthlyBudget() < 0 || change.monthlyBudget() > MONTHLY_BUDGET_MAX)) {
            throw invalid("« monthlyBudget » va de 0 à " + MONTHLY_BUDGET_MAX + " DH.");
        }
        PortalAssistantCommonSettingsEntity row =
                row().orElseGet(
                                () ->
                                        new PortalAssistantCommonSettingsEntity(
                                                true, server.dailyCap()));
        row.change(
                change.enabled() != null ? change.enabled() : row.isEnabled(),
                change.dailyCap() != null ? change.dailyCap() : row.getDailyCap(),
                change.monthlyBudget() != null ? change.monthlyBudget() : row.getMonthlyBudget(),
                CurrentUser.id().orElse(null),
                CurrentUser.displayName().orElse(null));
        rows.saveAndFlush(row);
        return current();
    }

    private Optional<PortalAssistantCommonSettingsEntity> row() {
        return rows.findById(PortalAssistantCommonSettingsEntity.SINGLE);
    }

    private static ResponseStatusException invalid(String why) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "PORTAL_ASSISTANT_SETTINGS: " + why);
    }
}
