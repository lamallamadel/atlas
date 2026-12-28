package com.example.backend.listingimport;

import com.example.backend.listingimport.ImportReport.Changed;
import com.example.backend.listingimport.ImportReport.Line;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Déroulé d'un import, commun à la simulation et à l'import réel (SF-31, R-QDD-04) : chaque ligne
 * passe par les mêmes contrôles ; seul {@link #apply} dit si l'on écrit. Ce qui a été décidé pour
 * une ligne plus haut dans le fichier est gardé en mémoire, pour que la simulation annonce ce que
 * l'import fera.
 */
final class ImportRun {

    final String kind;
    final String filename;
    final ImportTable table;
    final boolean apply;
    final DuplicateMode duplicates;

    final List<Line> lines = new ArrayList<>();
    final List<RowMessage> errors = new ArrayList<>();
    final List<RowMessage> warnings = new ArrayList<>();
    private final Map<ImportOutcome, Integer> counts = new EnumMap<>(ImportOutcome.class);

    /** Choix de l'agent pour une ligne en doublon ; à défaut, le choix pour tout le fichier. */
    Map<Integer, DuplicateMode> rowModes = Map.of();

    /** Fiche déjà connue à laquelle correspond une ligne (EX-CRM-041). */
    private final Map<Integer, String> matches = new HashMap<>();

    ImportRun(
            String kind,
            String filename,
            ImportTable table,
            boolean apply,
            DuplicateMode duplicates) {
        this.kind = kind;
        this.filename = filename;
        this.table = table;
        this.apply = apply;
        this.duplicates = duplicates == null ? DuplicateMode.COMPLETE : duplicates;
    }

    void line(int row, ImportOutcome outcome, String reason) {
        lines.add(
                new Line(
                        row,
                        outcome,
                        reason,
                        matches.get(row),
                        outcome == ImportOutcome.REFUSED ? cells(row) : null));
        counts.merge(outcome, 1, Integer::sum);
    }

    /** Ce que l'agent a choisi pour cette ligne, ou pour tout le fichier. */
    DuplicateMode modeFor(int row) {
        return rowModes.getOrDefault(row, duplicates);
    }

    /** La ligne correspond à une fiche déjà connue : l'écran propose de décider pour elle. */
    void match(int row, String what) {
        matches.put(row, what);
    }

    private List<String> cells(int row) {
        int i = row - table.firstDataRow();
        return i < 0 || i >= table.rows().size() ? null : new ArrayList<>(table.rows().get(i));
    }

    /** Ligne refusée : ses erreurs, jointes, font la raison. */
    void refuse(int row, int errorsBefore) {
        List<String> reasons = new ArrayList<>();
        for (int i = errorsBefore; i < errors.size(); i++) {
            RowMessage m = errors.get(i);
            reasons.add(m.column() == null ? m.message() : m.column() + " : " + m.message());
        }
        line(row, ImportOutcome.REFUSED, String.join(" ", reasons));
    }

    /** Avertissements de la ligne, ajoutés à sa raison. */
    String notes(int row, String reason) {
        StringBuilder out = new StringBuilder(reason == null ? "" : reason);
        for (RowMessage w : warnings) {
            if (w.row() == row) {
                if (out.length() > 0) out.append(' ');
                out.append(w.message());
            }
        }
        return out.toString();
    }

    int count(ImportOutcome outcome) {
        return counts.getOrDefault(outcome, 0);
    }

    ImportReport report(
            Map<Integer, ImportOutcome> expected,
            Integer ownersCreated,
            Integer ownersLinked,
            Long importJobId) {
        return report(expected, ownersCreated, ownersLinked, List.of(), importJobId);
    }

    ImportReport report(
            Map<Integer, ImportOutcome> expected,
            Integer ownersCreated,
            Integer ownersLinked,
            List<ImportReport.OwnerProposal> ownerProposals,
            Long importJobId) {
        List<Changed> changed = new ArrayList<>();
        if (expected != null && !expected.isEmpty()) {
            for (Line l : lines) {
                ImportOutcome before = expected.get(l.row());
                if (before != null && before != l.outcome()) {
                    changed.add(new Changed(l.row(), before, l.outcome()));
                }
            }
        }
        return new ImportReport(
                kind,
                filename,
                table.sheet(),
                !apply,
                lines.size(),
                count(ImportOutcome.CREATED),
                count(ImportOutcome.COMPLETED),
                count(ImportOutcome.IGNORED),
                count(ImportOutcome.REFUSED),
                List.copyOf(lines),
                List.copyOf(errors),
                List.copyOf(warnings),
                changed,
                ownersCreated,
                ownersLinked,
                List.copyOf(ownerProposals),
                importJobId);
    }
}
