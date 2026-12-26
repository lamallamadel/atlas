package com.example.backend.mcp;

import com.example.backend.assistant.AssistantTools;
import com.example.backend.oauthapps.OAuthScope;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Outils d'un membre d'agence : ceux de l'assistant intégré ({@link AssistantTools}, mêmes droits),
 * réduits aux portées accordées. Coordonnées de clients masquées, même dans un texte libre
 * (EX-MCP-007).
 */
@Component
public class AgencyToolset {

    /** Portée et titre de chaque outil de lecture ; un outil absent d'ici n'est pas offert. */
    record Reading(OAuthScope scope, String title) {}

    static final Map<String, Reading> READINGS = readings();

    private static final Pattern EMAIL =
            Pattern.compile("[\\p{Alnum}._%+-]+@[\\p{Alnum}.-]+\\.\\p{Alpha}{2,}");

    /**
     * Numéro international (« + », « 00 » ou 212 sans rien, comme dans un lien WhatsApp), ou
     * national marocain ou français à dix chiffres.
     */
    private static final Pattern PHONE =
            Pattern.compile(
                    "(?<!\\d)(?:(?:\\+|00)\\d(?:[\\s.()-]{0,3}\\d){7,13}"
                            + "|212[\\s.()-]{0,3}(?:0[\\s.()-]{0,3})?[5-7](?:[\\s.-]{0,3}\\d){8}"
                            + "|0[1-9](?:[\\s.-]{0,3}\\d){8})(?!\\d)");

    private final AssistantTools reads;
    private final AgencyActions actions;
    private final McpAddresses addresses;
    private final ObjectMapper json;

    public AgencyToolset(
            AssistantTools reads,
            AgencyActions actions,
            McpAddresses addresses,
            ObjectMapper json) {
        this.reads = reads;
        this.actions = actions;
        this.addresses = addresses;
        this.json = json;
    }

    private static Map<String, Reading> readings() {
        Map<String, Reading> m = new LinkedHashMap<>();
        m.put("chercher_dossiers", new Reading(OAuthScope.DOSSIERS_READ, "Chercher des dossiers"));
        m.put("lire_dossier", new Reading(OAuthScope.DOSSIERS_READ, "Lire un dossier"));
        m.put("mes_relances", new Reading(OAuthScope.DOSSIERS_READ, "Mes relances"));
        m.put("biens_pour_client", new Reading(OAuthScope.DOSSIERS_READ, "Biens pour un client"));
        m.put("chercher_biens", new Reading(OAuthScope.ANNONCES_READ, "Chercher des annonces"));
        m.put("agenda", new Reading(OAuthScope.APPOINTMENTS_READ, "Agenda"));
        m.put("chiffres_agence", new Reading(OAuthScope.REPORTS_READ, "Chiffres de l'agence"));
        return m;
    }

    /** Outils que le rôle du membre permet, sans regarder les portées. */
    private List<McpTool> allowed() {
        List<McpTool> tools = new ArrayList<>();
        for (var tool : reads.available()) {
            Reading reading = READINGS.get(tool.name());
            if (reading != null) {
                tools.add(
                        new McpTool(
                                tool.name(),
                                reading.title(),
                                tool.description(),
                                tool.inputSchema(),
                                reading.scope(),
                                true));
            }
        }
        tools.addAll(actions.tools());
        return tools;
    }

    /** Portée à redemander quand un appel vise un outil permis au membre mais non accordé. */
    Optional<OAuthScope> missingScope(JsonNode message, Set<OAuthScope> granted) {
        if (message == null || !"tools/call".equals(message.path("method").asText())) {
            return Optional.empty();
        }
        String name = message.path("params").path("name").asText();
        return allowed().stream()
                .filter(t -> t.name().equals(name))
                .map(McpTool::scope)
                .filter(s -> !granted.contains(s))
                .findFirst();
    }

    McpToolset forCaller(Set<OAuthScope> granted, Long grantId, String assistant) {
        return new McpToolset() {
            @Override
            public List<McpTool> list() {
                return allowed().stream().filter(t -> granted.contains(t.scope())).toList();
            }

            @Override
            public McpToolResult call(String name, Map<String, Object> input) {
                if (AgencyActions.TEAM.equals(name)) {
                    // Pas de masquage : un identifiant peut ressembler à un téléphone.
                    return actions.team();
                }
                if (!READINGS.containsKey(name)) {
                    McpToolResult done = actions.run(name, input, grantId, assistant);
                    return new McpToolResult(
                            clean(json.valueToTree(done.content())), done.isError());
                }
                Object found = reads.run(name, input);
                boolean error = found instanceof Map<?, ?> m && m.containsKey("erreur");
                return new McpToolResult(clean(json.valueToTree(found)), error);
            }
        };
    }

    /** Liens absolus, coordonnées masquées, et rien sur les passages de statut. */
    private JsonNode clean(JsonNode node) {
        if (node instanceof ObjectNode object) {
            object.remove("passages_possibles");
            List<String> keys = new ArrayList<>();
            object.fieldNames().forEachRemaining(keys::add);
            keys.forEach(k -> object.set(k, clean(object.get(k))));
            return object;
        }
        if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                array.set(i, clean(array.get(i)));
            }
            return array;
        }
        if (node.isTextual()) {
            String text = node.asText();
            return TextNode.valueOf(
                    text.startsWith("/pro/") ? addresses.appUrl() + text : masked(text));
        }
        return node;
    }

    static String masked(String text) {
        return PHONE.matcher(EMAIL.matcher(text).replaceAll("[e-mail masqué]"))
                .replaceAll("[téléphone masqué]");
    }
}
