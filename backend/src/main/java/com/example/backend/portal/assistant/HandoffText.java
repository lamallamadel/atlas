package com.example.backend.portal.assistant;

import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.entity.enums.AnnonceFeature;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.portal.assistant.PortalAssistantService.Criteria;
import com.example.backend.portal.assistant.PortalAssistantService.Step;
import com.example.backend.portal.assistant.PortalAssistantService.StepKind;
import com.example.backend.portal.assistant.PortalAssistantService.Topic;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Texte de passage de main lu par l'agent dans le dossier (SF-33, EX-AGT-037 et 038). Le serveur
 * l'écrit lui-même : une phrase de résumé, les critères de recherche, puis les échanges sur
 * l'annonce choisie.
 *
 * <ul>
 *   <li>Les paroles de l'assistant sont réécrites ici, d'après la fiche publiée ({@link
 *       PublicAnnonceResponse}) : le navigateur n'envoie que le sujet de la question.
 *   <li>Ce que le visiteur a tapé tient sur une ligne, entre guillemets, derrière « Texte saisi par
 *       le visiteur » : il ne peut pas se présenter comme une parole de l'assistant (R-AGT-09).
 *   <li>Une étape qui porte sur une autre annonce est écartée (R-AGT-08).
 * </ul>
 */
final class HandoffText {

    static final String TYPED = "Texte saisi par le visiteur";
    static final String CHOICE = "Choix du visiteur";
    static final String ASSISTANT = "Assistant";

    private HandoffText() {}

    static String write(PublicAnnonceResponse annonce, Criteria criteria, List<Step> steps) {
        StringBuilder head =
                new StringBuilder(
                        "Le visiteur demande à être recontacté après une conversation avec"
                                + " l'assistant du portail (automatique, sans IA)");
        String title = oneLine(annonce.title());
        if (!title.isEmpty()) {
            head.append(", au sujet de l'annonce « ").append(title).append(" »");
        }
        head.append('.');
        String wanted = criteriaText(criteria);
        if (!wanted.isEmpty()) {
            head.append("\nCritères de sa recherche : ").append(wanted).append('.');
        }
        List<String> lines = exchanges(annonce, steps);
        if (lines.isEmpty()) {
            return head.toString();
        }
        String intro = head + "\n\nÉchanges sur cette annonce :\n";
        int room = PortalAssistantService.MESSAGE_MAX - intro.length();
        List<String> kept = new ArrayList<>();
        int used = 0;
        for (int i = lines.size() - 1; i >= 0; i--) {
            int cost = lines.get(i).length() + 1;
            if (used + cost > room - 2) {
                break;
            }
            kept.add(0, lines.get(i));
            used += cost;
        }
        String body = String.join("\n", kept);
        return intro + (kept.size() < lines.size() ? "…\n" + body : body);
    }

    private static List<String> exchanges(PublicAnnonceResponse annonce, List<Step> steps) {
        List<String> lines = new ArrayList<>();
        if (steps == null) {
            return lines;
        }
        for (Step s : steps) {
            if (s == null || s.kind() == null || !annonce.id().equals(s.annonceId())) {
                continue;
            }
            if (s.kind() == StepKind.TEXT) {
                String typed = oneLine(s.text());
                if (!typed.isEmpty()) {
                    lines.add(TYPED + " : « " + typed + " »");
                }
            } else if (s.topic() != null) {
                // Question tapée : ses mots sont déjà dans la ligne « Texte saisi » qui précède.
                if (!Boolean.TRUE.equals(s.typed())) {
                    lines.add(CHOICE + " : " + label(s.topic()));
                }
                String answer = answer(s.topic(), annonce);
                if (answer != null) {
                    lines.add(answer);
                }
            }
        }
        return lines;
    }

    private static String label(Topic topic) {
        return switch (topic) {
            case PRICE -> "Le prix";
            case SURFACE -> "Surface et pièces";
            case DISTRICT -> "Le quartier";
            case FEATURES -> "Les équipements";
            case OTHER -> "Autres informations";
            case ADDRESS -> "L'adresse exacte";
            case NEGOTIATION -> "Le prix est-il négociable ?";
            case VISIT -> "Réserver une visite";
        };
    }

    /**
     * Ligne de réponse, réécrite d'après la fiche publiée : la phrase de l'assistant quand elle
     * tient en une ligne, sinon ce qu'il a fait ; null quand il n'a rien dit de la fiche.
     */
    private static String answer(Topic topic, PublicAnnonceResponse a) {
        return switch (topic) {
            case PRICE -> said(price(a));
            case SURFACE -> said(surface(a));
            case DISTRICT -> said(district(a));
            case FEATURES -> said(features(a));
            case OTHER ->
                    "L'assistant a cité les autres informations de la fiche, quand elle en donne.";
            case ADDRESS ->
                    said(
                            "Je ne donne pas l'adresse exacte. L'annonceur vous la communique, par"
                                    + " exemple pour la visite.");
            case NEGOTIATION ->
                    said(
                            "Je ne parle ni de remise ni de négociation : seul l'annonceur peut"
                                    + " vous répondre sur le prix.");
            case VISIT -> null;
        };
    }

    private static String said(String sentence) {
        return ASSISTANT + " : " + sentence;
    }

    private static String price(PublicAnnonceResponse a) {
        if (a.price() == null || a.price().signum() <= 0) {
            return "La fiche n'indique pas de prix.";
        }
        String currency =
                a.currency() == null || a.currency().isBlank() ? "MAD" : oneLine(a.currency());
        boolean monthly =
                a.type() == AnnonceType.RENT
                        || a.type() == AnnonceType.RENTAL
                        || a.type() == AnnonceType.LEASE;
        return "Prix affiché sur la fiche : "
                + grouped(a.price().setScale(0, RoundingMode.HALF_UP).longValue())
                + " "
                + currency
                + (monthly ? " par mois." : ".");
    }

    private static String surface(PublicAnnonceResponse a) {
        List<String> parts = new ArrayList<>();
        if (a.surface() != null && a.surface() > 0) {
            parts.add(grouped(Math.round(a.surface())) + " m²");
        }
        if (a.rooms() != null && a.rooms() > 0) {
            parts.add(a.rooms() + (a.rooms() > 1 ? " pièces" : " pièce"));
        }
        return parts.isEmpty()
                ? "La fiche n'indique ni la surface ni le nombre de pièces."
                : "D'après la fiche : " + String.join(", ", parts) + ".";
    }

    private static String district(PublicAnnonceResponse a) {
        String district = oneLine(meta(a).get("district") instanceof String s ? s : null);
        String city = oneLine(a.city());
        String where;
        if (!district.isEmpty() && !city.isEmpty()) {
            where = "D'après la fiche, le bien est à " + district + ", " + city + ".";
        } else if (!district.isEmpty()) {
            where = "D'après la fiche, le bien est à " + district + ".";
        } else if (!city.isEmpty()) {
            where = "D'après la fiche, le bien est à " + city + " ; le quartier n'est pas indiqué.";
        } else {
            where = "La fiche n'indique pas le quartier.";
        }
        return where + " L'adresse exacte est donnée par l'annonceur.";
    }

    private static String features(PublicAnnonceResponse a) {
        List<String> codes = new ArrayList<>();
        if (meta(a).get("features") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof String s) {
                    codes.add(s);
                }
            }
        }
        List<String> labels = AnnonceFeature.brainLabels(codes);
        return labels.isEmpty()
                ? "La fiche n'indique pas d'équipements."
                : "Équipements indiqués sur la fiche : " + String.join(", ", labels) + ".";
    }

    private static Map<String, Object> meta(PublicAnnonceResponse a) {
        return a.meta() == null ? Map.of() : a.meta();
    }

    static String criteriaText(Criteria c) {
        if (c == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        if ("SALE".equalsIgnoreCase(c.transaction())) {
            parts.add("achat");
        } else if ("RENT".equalsIgnoreCase(c.transaction())) {
            parts.add("location");
        }
        String district = oneLine(c.district());
        if (!district.isEmpty()) {
            parts.add(district);
        }
        String city = oneLine(c.city());
        if (!city.isEmpty()) {
            parts.add(city);
        }
        if (c.rooms() != null && c.rooms() > 0) {
            parts.add(c.rooms() + " pièces ou plus");
        }
        if (c.budgetMax() != null && c.budgetMax() > 0) {
            parts.add("budget jusqu'à " + grouped(c.budgetMax()) + " MAD");
        }
        return String.join(", ", parts);
    }

    /**
     * Un texte venu du navigateur ou de la fiche tient sur une ligne : aucun retour à la ligne ne
     * peut ouvrir une fausse ligne « Assistant : ».
     */
    static String oneLine(String text) {
        return text == null
                ? ""
                : text.replaceAll("[\\s\\p{Cntrl}\\u0085\\u2028\\u2029]+", " ").strip();
    }

    private static String grouped(long n) {
        return String.format(Locale.ROOT, "%,d", n).replace(',', ' ');
    }
}
