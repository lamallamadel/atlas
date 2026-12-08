package com.example.backend.service;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.LeadActivity;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.LeadActivityRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LeadActivityService {

    private final LeadActivityRepository leadActivityRepository;
    private final DossierRepository dossierRepository;

    public LeadActivityService(
            LeadActivityRepository leadActivityRepository, DossierRepository dossierRepository) {
        this.leadActivityRepository = leadActivityRepository;
        this.dossierRepository = dossierRepository;
    }

    @Transactional
    public LeadActivity logActivity(
            Long dossierId, String activityType, String description, Integer scoreImpact) {
        Dossier dossier =
                dossierRepository
                        .findById(dossierId)
                        .orElseThrow(
                                () ->
                                        new org.springframework.web.server.ResponseStatusException(
                                                org.springframework.http.HttpStatus.NOT_FOUND,
                                                "Dossier introuvable"));

        LeadActivity activity = new LeadActivity();
        activity.setDossier(dossier);
        activity.setActivityType(activityType);
        activity.setDescription(description);
        activity.setScoreImpact(scoreImpact);

        activity = leadActivityRepository.save(activity);

        // Update Dossier total score
        if (scoreImpact != null && scoreImpact != 0) {
            int currentScore = dossier.getScore() != null ? dossier.getScore() : 0;
            // Le score d'un lead reste entre 0 et 100 (comme à la création du dossier).
            dossier.setScore(Math.max(0, Math.min(100, currentScore + scoreImpact)));
            dossierRepository.save(dossier);
        }

        return activity;
    }

    @Transactional(readOnly = true)
    public List<LeadActivity> getActivitiesForDossier(Long dossierId) {
        // lead_activity n'a pas de colonne d'agence : le dossier (filtré par agence) fait foi.
        // Avant (lot T4) : n'importe quelle agence lisait les activités de n'importe quel dossier.
        dossierRepository
                .findById(dossierId)
                .orElseThrow(
                        () ->
                                new org.springframework.web.server.ResponseStatusException(
                                        org.springframework.http.HttpStatus.NOT_FOUND,
                                        "Dossier introuvable"));
        return leadActivityRepository.findByDossierIdOrderByCreatedAtDesc(dossierId);
    }
}
