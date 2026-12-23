package com.example.backend.mcp;

import com.example.backend.assistant.AssistantTools;
import com.example.backend.mandate.AgencyVerificationService;
import com.example.backend.mandate.VerificationService;
import com.example.backend.platform.PlatformJournal;
import com.example.backend.platform.PlatformOrganizationService;
import com.example.backend.platform.PlatformTodoService;
import com.example.backend.platform.ReportedListingService;
import com.example.backend.util.CurrentUser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Outils de l'équipe Atlas : les listes de la console, avec les mêmes rôles, sans aucune donnée
 * métier d'agence ni téléphone ou e-mail. Chaque appel est écrit au journal, sans son contenu.
 */
@Component
public class PlatformToolset implements McpToolset {

    static final String JOURNAL_ACTION = "MCP_PLATFORM_READ";

    private static final int PAGE = 20;

    private record Entry(
            McpTool tool, boolean superAdminOnly, Function<Map<String, Object>, Object> read) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final PlatformJournal journal;
    private final McpAddresses addresses;
    private final TransactionTemplate transaction;

    public PlatformToolset(
            PlatformTodoService todo,
            AgencyVerificationService agencies,
            VerificationService properties,
            ReportedListingService reported,
            PlatformOrganizationService organizations,
            PlatformJournal journal,
            McpAddresses addresses,
            PlatformTransactionManager transactions) {
        this.journal = journal;
        this.addresses = addresses;
        this.transaction = new TransactionTemplate(transactions);
        add(
                "a_traiter",
                "À traiter",
                "Ce qui attend une décision de l'équipe Atlas, l'attente la plus ancienne d'abord.",
                Map.of(),
                false,
                in -> todo(todo.todo()));
        add(
                "verifications",
                "Vérifications en attente",
                "Agences et biens de propriétaires qui attendent leur vérification.",
                Map.of(),
                false,
                in -> verifications(agencies, properties));
        add(
                "annonces_signalees",
                "Annonces signalées",
                "Annonces signalées par des visiteurs, avec les motifs.",
                Map.of(
                        "vue",
                        Map.of(
                                "type", "string",
                                "enum", List.of("OPEN", "DISMISSED", "HELD", "ALL"),
                                "description", "OPEN par défaut : à traiter"),
                        "page",
                        page()),
                false,
                in -> {
                    String view = AssistantTools.text(in, "vue");
                    return reported(reported.list(view == null ? "OPEN" : view, pageOf(in)));
                });
        add(
                "agences",
                "Agences",
                "Agences inscrites : nom, ville, vérification, suspension.",
                Map.of(
                        "recherche",
                        textField("Nom ou identifiant (facultatif)"),
                        "suspendues",
                        Map.of("type", "boolean", "description", "Seulement les suspendues"),
                        "page",
                        page()),
                true,
                in ->
                        organizations(
                                organizations.list(
                                        AssistantTools.text(in, "recherche"),
                                        "AGENCY",
                                        Boolean.TRUE.equals(in.get("suspendues")) ? true : null,
                                        pageOf(in))));
        add(
                "journal",
                "Journal",
                "Actions de l'équipe Atlas, les plus récentes d'abord.",
                Map.of(
                        "agence",
                        textField("Identifiant de l'agence (facultatif)"),
                        "action",
                        textField("Code de l'action (facultatif)"),
                        "page",
                        page()),
                true,
                in ->
                        journal(
                                journal.search(
                                        AssistantTools.text(in, "agence"),
                                        AssistantTools.text(in, "action"),
                                        pageOf(in))));
    }

    /** Schéma d'un texte libre. */
    private static Map<String, Object> textField(String description) {
        return Map.of("type", "string", "description", description);
    }

    private void add(
            String name,
            String title,
            String description,
            Map<String, Object> properties,
            boolean superAdminOnly,
            Function<Map<String, Object>, Object> read) {
        entries.put(
                name,
                new Entry(
                        new McpTool(
                                name,
                                title,
                                description,
                                Map.of("type", "object", "properties", properties),
                                null,
                                true),
                        superAdminOnly,
                        read));
    }

    @Override
    public List<McpTool> list() {
        // Vérifié aussi par le filtre : sans rôle de l'équipe, rien ne sort.
        if (!CurrentUser.hasAnyRole("SUPER_ADMIN", "MODERATOR")) {
            return List.of();
        }
        boolean superAdmin = CurrentUser.hasAnyRole("SUPER_ADMIN");
        return entries.values().stream()
                .filter(e -> superAdmin || !e.superAdminOnly())
                .map(Entry::tool)
                .toList();
    }

    @Override
    public McpToolResult call(String name, Map<String, Object> input) {
        if (list().stream().noneMatch(t -> t.name().equals(name))) {
            return McpToolResult.error("Réservé à l'équipe Atlas.");
        }
        // Écrit à part : l'appel reste au journal même si la lecture échoue ensuite.
        transaction.executeWithoutResult(s -> journal.record(JOURNAL_ACTION, null, name, null));
        try {
            return McpToolResult.of(entries.get(name).read().apply(input));
        } catch (org.springframework.web.server.ResponseStatusException e) {
            return McpToolResult.error(e.getReason());
        }
    }

    // ------------------------------------------------------------------ mise en forme

    private Object todo(PlatformTodoService.Todo todo) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (PlatformTodoService.Item i : todo.items()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", i.kind());
            put(m, "agence", i.orgId());
            put(m, "titre", masked(i.title()));
            put(m, "detail", masked(i.detail()));
            put(m, "depuis", i.since());
            put(m, "echeance", i.deadline());
            put(m, "montant_mad", i.amountCents() == null ? null : i.amountCents() / 100.0);
            put(m, "reference", i.reference());
            items.add(m);
        }
        return answer("elements", items, "comptes", todo.counts(), "/plateforme/a-traiter");
    }

    private Object verifications(
            AgencyVerificationService agencies, VerificationService properties) {
        List<Map<String, Object>> a = new ArrayList<>();
        for (AgencyVerificationService.PendingAgency p : agencies.pending()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("agence", p.orgId());
            put(m, "nom", p.name());
            put(m, "rc", p.rc());
            put(m, "ice", p.ice());
            put(m, "villes", p.cities());
            put(m, "demandee_le", p.requestedAt());
            a.add(m);
        }
        List<Map<String, Object>> b = new ArrayList<>();
        for (VerificationService.PendingProperty p : properties.pendingProperties()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.id());
            put(m, "titre", masked(p.title()));
            put(m, "ville", p.city());
            put(m, "proprietaire_verifie", p.ownerVerified());
            put(m, "demandee_le", p.requestedAt());
            b.add(m);
        }
        return answer("agences", a, "biens", b, "/plateforme/moderation");
    }

    private Object reported(Page<ReportedListingService.ReportedListing> page) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ReportedListingService.ReportedListing l : page) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("annonce", l.annonceId());
            put(m, "titre", masked(l.title()));
            put(m, "ville", l.city());
            put(m, "statut", l.status());
            put(m, "annonceur", l.organizationName());
            put(m, "particulier", l.privateOwner());
            put(m, "suspendue_le", l.heldAt());
            List<Map<String, Object>> reports = new ArrayList<>();
            for (ReportedListingService.ReportView r : l.reports()) {
                Map<String, Object> v = new LinkedHashMap<>();
                put(v, "motif", r.reasonCode());
                put(v, "commentaire", masked(r.comment()));
                put(v, "statut", r.status());
                put(v, "recu_le", r.createdAt());
                reports.add(v);
            }
            m.put("signalements", reports);
            items.add(m);
        }
        return answer("annonces", items, "total", page.getTotalElements(), "/plateforme/signalements");
    }

    private Object organizations(Page<PlatformOrganizationService.OrganizationRow> page) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (PlatformOrganizationService.OrganizationRow o : page) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", o.orgId());
            put(m, "nom", o.name());
            put(m, "ville", o.city());
            put(m, "verifiee", o.verified());
            put(m, "inscrite_le", o.createdAt());
            put(m, "suspendue_le", o.suspendedAt());
            items.add(m);
        }
        return answer("agences", items, "total", page.getTotalElements(), "/plateforme/organisations");
    }

    private Object journal(Page<com.example.backend.platform.PlatformJournalEntry> page) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (var e : page) {
            Map<String, Object> m = new LinkedHashMap<>();
            put(m, "le", e.getOccurredAt());
            put(m, "par", e.getActorName());
            put(m, "action", e.getAction());
            put(m, "agence", e.getOrgId());
            put(m, "cible", masked(e.getTarget()));
            put(m, "motif", masked(e.getReason()));
            items.add(m);
        }
        return answer("actions", items, "total", page.getTotalElements(), "/plateforme/journal");
    }

    private Map<String, Object> answer(
            String first, Object items, String second, Object more, String path) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(first, items);
        m.put(second, more);
        m.put("lien", addresses.appUrl() + path);
        return m;
    }

    private static void put(Map<String, Object> m, String key, Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }

    private static String masked(String text) {
        return text == null ? null : AgencyToolset.masked(text);
    }

    private static Map<String, Object> page() {
        return Map.of("type", "integer", "description", "Page de " + PAGE + ", à partir de 0");
    }

    private static PageRequest pageOf(Map<String, Object> in) {
        return PageRequest.of(
                in.get("page") instanceof Number n ? Math.clamp(n.intValue(), 0, 10_000) : 0, PAGE);
    }
}
