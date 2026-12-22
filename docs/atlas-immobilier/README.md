# Atlas Immobilier — Documentation produit et technique

> **Type** : Référence (index)  
> **Statut** : Validé  
> **Source de vérité** : Non (index)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `bbdb1c8`  
> **Version documentée** : voir `VERSION.txt`  
> **Dépendances** :  
- `05_roadmap/00_etat_avancement_mvp.md` (ce qui existe)  
- `_gabarits/` (modèles et conventions)

Atlas Immobilier est une plateforme CRM immobilière pour le marché marocain : portail d’annonces, vitrine commerciale, espace Pro des agences, espace propriétaire et bourse aux mandats, dans une seule application.

## Par où commencer

| Vous voulez savoir… | Lisez |
|---|---|
| Ce qui existe aujourd’hui dans le code | `05_roadmap/00_etat_avancement_mvp.md` (seul document AS-IS d’ensemble) |
| Ce qui reste à faire, dans l’ordre | `05_roadmap/02_backlog_mvp_execution.md` |
| Les jalons jusqu’au lancement de mars 2027 | `05_roadmap/01_roadmap_jalons.md` |
| Les changements de périmètre décidés, les leçons apprises | `05_roadmap/03_registre_changements.md`, `05_roadmap/05_lecons_apprises.md` |
| Ce qui a changé, version par version | `CHANGELOG.md` |
| Les codes, statuts et référentiels | `02_fonctionnel/00_nomenclature_codes.md` (fait foi) |
| Les exigences et leur priorité pour le lancement | `02_fonctionnel/01_exigences.md` |
| Les spécifications par domaine (portail, annonces, mandat, WhatsApp, IA…) | `02_fonctionnel/specs/README.md` |
| Les règles métier | `02_fonctionnel/02_regles_metier.md` |
| Comment c’est testé, et quel test prouve quel critère | `04_qa_prod/01_plan_qualite_tests.md`, `04_qa_prod/02_criteres_acceptation.md`, `04_qa_prod/03_matrice_tracabilite.md` |
| Ce qui doit être vrai avant de mettre en production | `04_qa_prod/04_checklist_mise_en_production.md` |
| Les obligations légales (loi 09-08, loi 43-20) et les contrôles qui y répondent | `04_qa_prod/05_securite_conformite.md` |
| Le cas d’usage propriétaire et la bourse aux mandats | `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` |
| L’architecture telle qu’elle est construite (arc42, C4) | `03_architecture/README.md` |
| Les décisions d’architecture | `docs/adr/README.md` |
| Déployer, migrer la base, réagir à un incident | `docs/ops/deploiement.md`, `docs/ops/runbook.md`, `docs/ops/supervision.md` |
| L’assistant Atlas IA (écrans, outils, étapes) | `03_technique/20_assistant_atlas_ia.md` |
| Démarrer en local | `CLAUDE.md` à la racine, données de démo : `03_technique/18_donnees_demo.md` |
| Sauvegarder et restaurer la base | `docs/ops/sauvegardes-postgres.md` |
| Écrire un nouveau document | `_gabarits/` |

`docs/archive/` contient l’historique : ce ne sont pas des spécifications.

## Stack réelle (décembre 2026)

Spring Boot 4.0.10 / Java 25 · Angular 21 · services Python `brain/` (FastAPI) et `ml-service/` (Flask) · PostgreSQL 16 (H2 en local et en test), migrations Flyway · Keycloak (mode simulé en local) · API WhatsApp Cloud de Meta, Twilio pour les SMS et la téléphonie · un serveur en docker-compose derrière Nginx et Cloudflare.

## Organisation du dossier

| Dossier | Contenu |
|---|---|
| `01_cadrage/` | Vision, personas et périmètre, glossaire (français et arabe), marque et domaines, gel du périmètre MVP |
| `02_fonctionnel/` | Spécifications fonctionnelles, règles métier, nomenclature, écrans |
| `03_architecture/` | Architecture telle que construite (arc42, C4) : contexte et conteneurs, déploiement, sécurité et isolation des agences, référence API, modèle de données |
| `03_technique/` | Conceptions détaillées encore valables : machine à états des dossiers, notifications, recherche, droits, audit, données de démo, écrans |
| `04_qa_prod/` | Plan qualité et tests, critères d’acceptation, matrice de traçabilité (générée), checklist de mise en production, sécurité et conformité, analyse d’impact de l’isolation des agences |
| `05_roadmap/` | État d’avancement (AS-IS), roadmap par jalons, backlog, registre des changements, plan de communication, leçons apprises |
| `_gabarits/` | Modèles de documents, en-tête standard, identifiants |
| `CHANGELOG.md`, `VERSION.txt` | Journal des versions, version courante |
| `docs/adr/` (hors de ce dossier) | Décisions d’architecture, index dans `README.md` |
| `docs/ops/` (hors de ce dossier) | Déploiement, runbook, supervision, sauvegardes |

Les documents de pilotage du projet (charte, hypothèses et contraintes, journal des décisions, registre des risques) sont tenus en privé, hors de ce dépôt public.

## Sites et domaines

Une seule application Angular sert trois zones : le portail sur `/`, la vitrine sur `/biz`, l’espace Pro sur `/pro`, plus l’espace propriétaire sur `/proprietaire`. Elle est servie aujourd’hui sur `afroware.app`. Le domaine définitif n’est pas choisi ; les domaines `atlasia.*` cités dans les anciennes specs viennent de l’ancienne marque et ne sont pas en service (voir `01_cadrage/04_branding_domains.md`).

## Conventions

- **En-tête standard** (`_gabarits/00_en-tete.md`) : type (AS-IS, TO-BE, référence, guide), statut, source de vérité, responsable, date de dernière vérification face au code.
- **Le code fait foi** (ADR 0004) : quand un document contredit le code, on corrige le document ou on le marque « Périmé ».
- **Un document TO-BE** le dit en tête et indique ce qui est déjà livré.
- **Identifiants** : `EX-` exigences, `CA-` critères d’acceptation, `R-` règles métier, `UC-` cas d’usage, `ADR NNNN` décisions (détail dans `_gabarits/README.md`).
- **Versions** : une entrée de `CHANGELOG.md` par livraison, en tête de fichier ; `VERSION.txt` reprend le titre de la dernière entrée.
- **Rien de confidentiel** : pas de secret, de montant, de donnée client ni de risque juridique dans `docs/`, le dépôt est public.

## Modules livrés hors spécification

Plusieurs modules existent dans le code sans spécification à jour (Coop Habitat sans écrans complets, assistants IA, white label, API publique, portail client, applications mobiles). La liste et leur état sont dans `05_roadmap/00_etat_avancement_mvp.md`, section « Livré hors spec ».
