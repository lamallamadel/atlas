# Archive

Documents conservés pour l’historique. **Ils ne sont pas des spécifications** et peuvent contredire le code. Pour l’état réel, voir `docs/atlas-immobilier/05_roadmap/00_etat_avancement_mvp.md`.

| Emplacement | Contenu | Archivé le | Pourquoi |
|---|---|---|---|
| `implementations/` | 177 résumés d’implémentation rédigés au fil des sessions de développement assistées par IA (2025–2026) | 2026-11-23 | Notes de session, pas des specs |
| `racine/CHANGELOG.md` | Ancien journal des versions à la racine (s’arrête à 0.3.0, janvier 2026) | 2026-12-14 | Remplacé par `docs/atlas-immobilier/CHANGELOG.md` |
| `racine/QUICK_START.md` | Guide « Atlas 2026 » (Java 17, quatre microservices IA) | 2026-12-14 | Pile périmée ; démarrage : `CLAUDE.md` et `docs/ops/runbook.md` |
| `racine/README_MULTI_REGION.md` | Déploiement AWS sur trois régions | 2026-12-14 | Cible jamais déployée ; la production tourne sur un seul serveur |
| `maquettes/AtlasiaPortail/`, `maquettes/AtlasiaVitrine/` | Maquettes HTML statiques de la marque Atlasia | 2026-12-14 | Marque abandonnée pour Atlas Immobilier ; les écrans réels sont dans `frontend/` |
| `02_frontend_test_fixes.md` | Journal de corrections de tests frontend (ancien `04_qa_prod/02_frontend_test_fixes.md`) | 2026-12-14 | Journal ponctuel, doublon de numéro avec la checklist de mise en production |
| `03_technique/02_modele_donnees_advanced.md`, `11_data_dictionary_core.md`, `16_db_mvp_schema.md` | Modèle de données cible et dictionnaire écrits avant le code | 2026-12-14 | Remplacés par `docs/atlas-immobilier/03_architecture/10_modele_donnees.md` et le dictionnaire généré depuis les migrations (`10b_dictionnaire_tables.md`) |
| `03_technique/03_api_contracts.md`, `12_api_pro_crm_b2b_demo.md`, `13_api_pro_listings.md`, `15_api_public_portal_biz.md` | Contrats d'API rédigés à la main (dont `/api/public/v1` du portail, jamais construit sous cette forme) | 2026-12-14 | Remplacés par `03_architecture/09_reference_api.md` et l'index généré depuis les contrôleurs (`09b_index_api.md`) ; la référence exacte reste `/v3/api-docs` |
| `03_technique/04_security_multi_tenancy.md` | Sécurité et isolation des agences, version cible | 2026-12-14 | Remplacé par `03_architecture/08_securite_multi_agence.md` |
| `03_technique/14_repo_layout_deploiement.md` | Arborescence `com.atlasia` et déploiement cible, jamais construits | 2026-12-14 | Remplacé par `03_architecture/07_deploiement.md` et `docs/ops/deploiement.md` |
| `03_technique/17_runbook_dev_deploy_mvp.md` | Runbook de développement et de déploiement MVP | 2026-12-14 | Remplacé par `docs/ops/runbook.md` (exploitation) et `CLAUDE.md` (développement local) |
| `02_fonctionnel/01_user_stories_advanced_crm.md` | User stories du CRM avancé (janvier 2026) | 2026-12-14 | Remplacées par le backlog numéroté `02_fonctionnel/01_exigences.md` |
| `02_fonctionnel/06_portail_annonces_mvp.md` | Portail d'annonces, cible MVP sur `atlasia.ma` | 2026-12-14 | Remplacé par `02_fonctionnel/specs/SF-01_portail_public.md` (décrit le code) |
| `02_fonctionnel/07_site_vitrine_biz_mvp.md` | Site vitrine B2B, cible MVP sur `biz.atlasia.ma` | 2026-12-14 | Remplacé par `02_fonctionnel/specs/SF-02_vitrine_b2b.md` |
| `02_fonctionnel/10_ui_pro_listings_publication.md` | Écrans Pro de publication des annonces, cible MVP | 2026-12-14 | Remplacé par `02_fonctionnel/specs/SF-05_publication_annonces.md` |
| `02_fonctionnel/12_referential_freeze_mvp.md` | Gel des codes et transitions du MVP | 2026-12-14 | Absorbé par `02_fonctionnel/00_nomenclature_codes.md` (aligné sur le code) |
| `guides/frontend/` (83 notes) et `guides/backend/` (56 notes) | Notes de travail de `frontend/docs` et `backend/docs` : résumés d'implémentation, listes de vérification et guides rapides écrits à chaque lot | 2026-12-14 | Non relues depuis ; le code, `CLAUDE.md` et `docs/atlas-immobilier/` font foi. Les 17 notes encore utiles restent dans `frontend/docs` et `backend/docs` |
