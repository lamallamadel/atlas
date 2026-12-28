package com.example.backend.closing;

import com.example.backend.ai.KnownNames;
import com.example.backend.ai.NameMask;
import com.example.backend.brain.BrainClientService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.util.TenantContext;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Conditions particulières du compromis. L'agent écrit les points convenus entre les parties ; le
 * LLM du brain les met en forme ; Atlas signale chaque nombre d'une proposition absent des points
 * (le modèle ne doit rien inventer) ; seules les clauses que l'agent enregistre entrent au projet.
 */
@Service
public class CompromisClauseService {

    public static final int MAX_CLAUSES = 20;
    public static final int MAX_LENGTH = 1500;
    public static final int MAX_POINTS = 4000;

    /** Ce que le LLM écrit quand un point est flou ; devient « [à compléter] » dans le projet. */
    static final String TO_CLARIFY = "[à préciser]";

    private static final Pattern NUMBER = Pattern.compile("\\d(?:[\\d\\u00a0\\u202f .,]*\\d)?");

    private final CompromisClauseRepository clauses;
    private final DossierRepository dossiers;
    private final BrainClientService brain;
    private final PartiePrenanteRepository parties;
    private final AnnonceRepository annonces;
    private final KnownNames knownNames;

    public CompromisClauseService(
            CompromisClauseRepository clauses,
            DossierRepository dossiers,
            BrainClientService brain,
            PartiePrenanteRepository parties,
            AnnonceRepository annonces,
            KnownNames knownNames) {
        this.clauses = clauses;
        this.dossiers = dossiers;
        this.brain = brain;
        this.parties = parties;
        this.annonces = annonces;
        this.knownNames = knownNames;
    }

    /**
     * @param aiDrafted proposée par l'IA puis relue (absent : écrite à la main)
     */
    public record Clause(String text, Boolean aiDrafted) {}

    public record Clauses(List<Clause> clauses, boolean aiAvailable) {}

    public record SuggestBody(String points) {}

    /**
     * @param unsupportedNumbers nombres de la clause qui ne figurent pas dans les points
     */
    public record Suggestion(String text, List<String> unsupportedNumbers) {}

    public record Suggestions(List<Suggestion> suggestions, String engine) {}

    public record SaveBody(List<Clause> clauses) {}

    @Transactional(readOnly = true)
    public Clauses get(Long dossierId) {
        Dossier d = dossier(dossierId);
        return new Clauses(list(d.getId()), brain.clauseDraftingAvailable());
    }

    /** Clauses enregistrées, dans l'ordre (pour le projet de compromis). */
    @Transactional(readOnly = true)
    public List<Clause> list(Long dossierId) {
        return clauses.findByDossierIdOrderByPositionAscIdAsc(dossierId).stream()
                .map(c -> new Clause(c.getText(), c.isAiDrafted()))
                .toList();
    }

    /** Propose des clauses ; n'écrit rien. */
    @Transactional(readOnly = true)
    public Suggestions suggest(Long dossierId, SuggestBody body) {
        String points = body == null || body.points() == null ? "" : body.points().strip();
        if (points.isEmpty()) {
            throw bad("Écrivez les points convenus entre les parties.");
        }
        if (points.length() > MAX_POINTS) {
            throw bad("Les points convenus dépassent " + MAX_POINTS + " caractères.");
        }
        Dossier d = dossier(dossierId);
        NameMask mask = mask(d, points);
        BrainClientService.DraftedClauses drafted =
                brain.draftClauses(mask.mask(points), context(d))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.SERVICE_UNAVAILABLE,
                                                "AI_UNAVAILABLE: la rédaction par l'IA n'est pas"
                                                        + " disponible. Écrivez les clauses vous-même."));
        Set<String> known = numbers(points);
        List<Suggestion> out = new ArrayList<>();
        for (String c : drafted.clauses()) {
            String text = c == null ? "" : mask.unmask(c).strip();
            if (text.isEmpty()) {
                continue;
            }
            out.add(new Suggestion(truncate(text), unsupported(text, known)));
        }
        if (out.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE: aucune clause proposée.");
        }
        return new Suggestions(out, drafted.engine());
    }

    /** Remplace les clauses du dossier par la liste validée par l'agent. */
    @Transactional
    public Clauses save(Long dossierId, SaveBody body) {
        List<Clause> in = body == null || body.clauses() == null ? List.of() : body.clauses();
        if (in.size() > MAX_CLAUSES) {
            throw bad("Pas plus de " + MAX_CLAUSES + " clauses.");
        }
        for (Clause c : in) {
            if (c == null || c.text() == null || c.text().isBlank()) {
                throw bad("Une clause est vide.");
            }
            if (c.text().strip().length() > MAX_LENGTH) {
                throw bad("Une clause dépasse " + MAX_LENGTH + " caractères.");
            }
        }
        Dossier d = dossier(dossierId);
        clauses.deleteAll(clauses.findByDossierIdOrderByPositionAscIdAsc(d.getId()));
        clauses.flush();
        int position = 0;
        for (Clause c : in) {
            CompromisClause e = new CompromisClause();
            e.setOrgId(d.getOrgId());
            e.setDossierId(d.getId());
            e.setPosition(position++);
            e.setText(c.text().strip().replace(TO_CLARIFY, CompromisDraftService.MISSING));
            e.setAiDrafted(Boolean.TRUE.equals(c.aiDrafted()));
            clauses.save(e);
        }
        clauses.flush();
        return new Clauses(list(d.getId()), brain.clauseDraftingAvailable());
    }

    /**
     * Nombres d'un texte, en chiffres seuls : « 200 000 », « 200.000 » et « 200000 » donnent le
     * même ; « 15.01.2027 » donne 15, 01, 2027 et 15012027.
     */
    static Set<String> numbers(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            out.addAll(splitGroups(m.group()));
            out.add(m.group().replaceAll("\\D", ""));
        }
        return out;
    }

    /** Nombres écrits dans la clause (tels qu'écrits) qu'on ne retrouve pas dans les points. */
    static List<String> unsupported(String clause, Set<String> known) {
        List<String> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(clause);
        while (m.find()) {
            String raw = m.group().strip();
            boolean ok =
                    known.contains(raw.replaceAll("\\D", ""))
                            || known.containsAll(splitGroups(raw));
            if (!ok && !out.contains(raw)) {
                out.add(raw);
            }
        }
        return out;
    }

    /**
     * « 2 mois et 3 » donne deux nombres ; mais « 200 000 » un seul. Un séparateur suivi de trois
     * chiffres exactement continue le nombre ; sinon il en commence un autre.
     */
    private static List<String> splitGroups(String raw) {
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        String[] tokens = raw.split("[\\u00a0\\u202f .,]+");
        for (String t : tokens) {
            if (cur.length() > 0 && t.length() != 3) {
                parts.add(cur.toString());
                cur.setLength(0);
            }
            cur.append(t);
        }
        if (cur.length() > 0) {
            parts.add(cur.toString());
        }
        return parts;
    }

    /** Parties et adresse du bien : le modèle rédige avec « [acheteur A] », jamais leur nom. */
    private NameMask mask(Dossier d, String points) {
        NameMask mask = NameMask.lettered();
        for (PartiePrenanteEntity p : parties.findByDossierId(d.getId())) {
            String kind =
                    switch (p.getRole()) {
                        case BUYER, TENANT -> "acheteur";
                        case OWNER, SELLER, LANDLORD -> "vendeur";
                        default -> NameMask.CLIENT;
                    };
            mask.register(p.getName(), kind);
        }
        mask.register(d.getLeadName(), NameMask.CLIENT);
        if (d.getAnnonceId() != null) {
            annonces.findById(d.getAnnonceId())
                    .map(Annonce::getAddress)
                    .ifPresent(a -> mask.register(a, "bien"));
        }
        knownNames.addTo(mask, List.of(points));
        return mask;
    }

    private static String context(Dossier d) {
        return d.getCaseType() == null ? null : "Type de dossier : " + d.getCaseType();
    }

    private static String truncate(String s) {
        return s.length() <= MAX_LENGTH ? s : s.substring(0, MAX_LENGTH);
    }

    private Dossier dossier(Long id) {
        String orgId = TenantContext.getOrgId();
        return dossiers.findById(id)
                .filter(x -> orgId != null && orgId.equals(x.getOrgId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static ResponseStatusException bad(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
