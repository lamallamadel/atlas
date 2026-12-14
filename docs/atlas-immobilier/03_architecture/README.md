# Architecture d'Atlas Immobilier

> **Type** : Référence (index)  
> **Statut** : Validé  
> **Source de vérité** : Non (index) ; le code fait foi  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur la branche `docs/vague-2`

Ce dossier décrit l'architecture telle qu'elle est construite, sur le plan arc42 et avec les vues C4. Il remplace les documents cibles de `03_technique/` archivés le 2026-12-14 (voir `docs/archive/README.md`). Les fichiers de `03_technique/` qui restent (machine à états des dossiers, notifications, recherche, droits, audit, données de démo, inventaire des écrans) sont des conceptions détaillées encore valables.

## Correspondance avec arc42

| Section arc42 | Où la lire |
|---|---|
| 1. Introduction et objectifs | Pilotage (hors dépôt) et `01_cadrage/` |
| 2. Contraintes | `docs/adr/` (décisions acceptées) |
| 3. Contexte (C4 niveau 1) | `01_contexte_conteneurs_strategie.md` |
| 4. Stratégie de solution | `01_contexte_conteneurs_strategie.md` |
| 5. Vue en blocs (C4 niveau 2) | `01_contexte_conteneurs_strategie.md` |
| 6. Vue d'exécution | `03_technique/06_workflow_dossier_state_machine.md`, `03_technique/09_notifications.md` |
| 7. Vue de déploiement | `07_deploiement.md`, procédure : `docs/ops/deploiement.md` |
| 8. Concepts transverses : sécurité et isolation des agences | `08_securite_multi_agence.md`, `03_technique/10_rbac_permissions.md` |
| 8. Concepts transverses : API | `09_reference_api.md`, index généré : `09b_index_api.md` |
| 8. Concepts transverses : données | `10_modele_donnees.md`, dictionnaire généré : `10b_dictionnaire_tables.md` |
| 8. Concepts transverses : journalisation | `03_technique/05_audit_logging_design.md` |
| 9. Décisions | `docs/adr/README.md` |
| 10. Qualité | `04_qa_prod/` |
| 11. Risques et dette technique | Registre des risques (pilotage, hors dépôt) |
| 12. Glossaire | `02_fonctionnel/00_nomenclature_codes.md` |

## Exploitation

| Sujet | Document |
|---|---|
| Déployer et migrer la base à la main | `docs/ops/deploiement.md` |
| Incidents courants et vérifications | `docs/ops/runbook.md` |
| Alertes et tableaux de bord | `docs/ops/supervision.md` |
| Sauvegardes et restauration | `docs/ops/sauvegardes-postgres.md` |

## Fichiers générés

`09b_index_api.md` et `10b_dictionnaire_tables.md` se régénèrent depuis le code, à relancer après un ajout de contrôleur ou de migration :

```bash
python3 scripts/docs/generer_index_api.py
python3 scripts/docs/generer_dictionnaire_donnees.py
```
