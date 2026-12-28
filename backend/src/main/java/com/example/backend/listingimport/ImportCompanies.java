package com.example.backend.listingimport;

import com.example.backend.entity.ImportJobEntity;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
import com.example.backend.people.SocieteEntity;
import com.example.backend.people.SocieteRepository;
import java.util.HashMap;
import java.util.Map;

/**
 * Sociétés citées par un fichier de contacts ou de leads (SF-03, EX-CRM-039) : une société déjà
 * connue (même ICE, sinon même nom) est reprise, sinon elle est créée une seule fois pour tout le
 * fichier. Un ICE qui n'a pas 15 chiffres est signalé et la société est rapprochée par son nom.
 */
final class ImportCompanies {

    /** Société décidée pour une ligne : sa fiche (connue ou créée), ou à créer en simulation. */
    record Pick(Long id, String name, boolean created) {}

    private final SocieteRepository companies;
    private final GuidedImport guided;
    private final String orgId;
    private final ImportRun run;
    private final ImportJobEntity job;
    private final Map<String, Pick> inFile = new HashMap<>();
    int createdCount;

    ImportCompanies(
            SocieteRepository companies,
            GuidedImport guided,
            String orgId,
            ImportRun run,
            ImportJobEntity job) {
        this.companies = companies;
        this.guided = guided;
        this.orgId = orgId;
        this.run = run;
        this.job = job;
    }

    /** Société de la ligne, ou {@code null} si la ligne n'en cite pas. */
    Pick pick(int line, String name, String rawIce) {
        String ice = rawIce == null ? null : rawIce.replaceAll("\\s", "");
        if (ice != null && !ice.matches("\\d{15}")) {
            run.warnings.add(
                    new RowMessage(
                            line,
                            "ICE",
                            "ICE non reconnu (15 chiffres) : la société est rapprochée par son"
                                    + " nom."));
            ice = null;
        }
        if (name == null && ice == null) {
            return null;
        }
        String key = ice != null ? "i:" + ice : "n:" + ListingImportField.normalize(name);
        Pick seen = inFile.get(key);
        if (seen == null && ice != null && name != null) {
            seen = inFile.get("n:" + ListingImportField.normalize(name));
        }
        if (seen != null) {
            return seen;
        }
        SocieteEntity known =
                ice == null ? null : companies.findFirstByOrgIdAndIce(orgId, ice).orElse(null);
        if (known == null && name != null) {
            known = companies.findByName(orgId, name).stream().findFirst().orElse(null);
        }
        Pick pick;
        if (known != null) {
            pick = new Pick(known.getId(), known.getName(), false);
        } else if (name == null) {
            run.warnings.add(
                    new RowMessage(
                            line,
                            "Société",
                            "Aucune société connue avec cet ICE, et pas de nom pour la créer."));
            return null;
        } else {
            Long id = null;
            if (run.apply) {
                SocieteEntity s = new SocieteEntity();
                s.setOrgId(orgId);
                s.setName(name.length() > 255 ? name.substring(0, 255) : name);
                s.setIce(ice);
                id = companies.save(s).getId();
                guided.record(job, ImportJobRecordEntity.Type.SOCIETE, id);
            }
            createdCount++;
            pick = new Pick(id, name, true);
        }
        inFile.put(key, pick);
        if (name != null) {
            inFile.putIfAbsent("n:" + ListingImportField.normalize(name), pick);
        }
        return pick;
    }

    /** Ce que la ligne dit de sa société, à ajouter à sa raison. */
    static String note(Pick pick) {
        if (pick == null) {
            return "";
        }
        return pick.created()
                ? " Nouvelle société « " + pick.name() + " »."
                : " Société « " + pick.name() + " » déjà connue.";
    }
}
