package com.example.backend.brain;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceAnalysis;
import com.example.backend.entity.TrustSignals;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seule écriture des résultats d'analyse : la ligne de l'annonce, que l'agent modifie, n'est pas
 * réécrite et garde sa date de modification.
 */
@Service
public class AnnonceAnalysisService {

    private final EntityManager em;

    public AnnonceAnalysisService(EntityManager em) {
        this.em = em;
    }

    /** Sous verrou : deux analyses de la même annonce ne s'effacent pas l'une l'autre. */
    @Transactional
    public void update(Long annonceId, Consumer<AnnonceAnalysis> change) {
        Annonce annonce = em.find(Annonce.class, annonceId);
        if (annonce == null) {
            return;
        }
        AnnonceAnalysis row =
                em.find(AnnonceAnalysis.class, annonceId, LockModeType.PESSIMISTIC_WRITE);
        if (row == null) {
            // Annonce insérée en SQL, sans ligne d'analyse : une seule analyse la crée.
            em.createNativeQuery("SELECT id FROM annonce WHERE id = :id FOR UPDATE")
                    .setParameter("id", annonceId)
                    .getResultList();
            row = em.find(AnnonceAnalysis.class, annonceId, LockModeType.PESSIMISTIC_WRITE);
        }
        if (row == null) {
            row = new AnnonceAnalysis(annonceId);
            em.persist(row);
        }
        change.accept(row);
        row.setToCheck(TrustSignals.toCheck(annonce, row));
        em.flush();
        em.detach(row);
        em.refresh(annonce);
    }
}
