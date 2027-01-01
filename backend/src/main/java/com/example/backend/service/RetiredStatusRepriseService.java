package com.example.backend.service;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.DossierStatusHistory;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.DossierStatusHistoryRepository;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reprise des dossiers restés à une étape que le parcours standard de leur type ne porte plus
 * (SF-03, EX-CRM-078 et EX-CRM-079). La migration V273 l'a faite pour les agences au parcours
 * standard ; ce service la fait pour l'agence qui quitte son propre workflow plus tard.
 *
 * <p>Le dossier reçoit l'étape qui remplace la sienne et une ligne d'historique. Ce n'est pas un
 * passage décidé par quelqu'un : ni effet automatique, ni e-mail, ni conversion.
 */
@Service
public class RetiredStatusRepriseService {

    /** Auteur des lignes d'historique écrites par la reprise, migration comprise. */
    public static final String ACTOR = "reprise-parcours";

    public static final String REASON = "Reprise : le mandat de location suit son propre parcours.";

    private final DossierRepository dossiers;
    private final DossierStatusHistoryRepository history;

    public RetiredStatusRepriseService(
            DossierRepository dossiers, DossierStatusHistoryRepository history) {
        this.dossiers = dossiers;
        this.history = history;
    }

    /** Nombre de dossiers de l'agence repris pour ce type. */
    @Transactional
    public int resume(String orgId, String caseType) {
        int moved = 0;
        for (Dossier d : dossiers.findByOrgIdAndCaseType(orgId, caseType)) {
            Optional<String> next = DossierWorkflowCatalog.successor(caseType, d.getStatusCode());
            if (next.isEmpty()) {
                continue;
            }
            DossierStatusHistory line = new DossierStatusHistory();
            line.setOrgId(orgId);
            line.setDossierId(d.getId());
            line.setFromStatus(d.getStatus());
            line.setToStatus(d.getStatus());
            line.setFromCode(d.getStatusCode());
            line.setToCode(next.get());
            line.setUserId(ACTOR);
            line.setReason(REASON);
            line.setCreatedAt(LocalDateTime.now());
            history.save(line);
            d.setStatusCode(next.get());
            dossiers.save(d);
            moved++;
        }
        return moved;
    }
}
