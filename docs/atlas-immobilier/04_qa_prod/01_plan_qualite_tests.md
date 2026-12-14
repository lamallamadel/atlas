# Plan qualité et tests

> **Type** : Référence (AS-IS pour l'existant, TO-BE pour les objectifs)  
> **Statut** : Validé pour l'existant ; objectifs de couverture à confirmer  
> **Source de vérité** : Oui, pour les niveaux de test, les règles de qualité et ce que la CI vérifie  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `1ceacaea`  
> **Dépendances** :  
- `02_criteres_acceptation.md` (critères reliés à un test), `03_matrice_tracabilite.md` (tests par domaine)  
- `04_checklist_mise_en_production.md` (ce qui doit être vert avant une mise en production)  
- `CLAUDE.md` à la racine (règles détaillées pour écrire un test)

Ce document remplace la « stratégie de tests » de janvier 2026, restée sur Karma et sur trois semaines de code. Il décrit ce qui est testé aujourd'hui, comment, ce que la CI bloque, et les objectifs encore ouverts.

## 1. Objectifs qualité

| Objectif | Mesure | Cible |
|---|---|---|
| Aucune fuite de données entre agences | Balayage d'isolation sur les entités et les routes (`TenantIsolationSweepBackendE2ETest`) | 0 échec, bloquant |
| Aucune donnée incohérente après une action | Invariants SQL après chaque test E2E backend (`DataInvariants`) | 0 ligne en violation, bloquant |
| Toute route d'écriture testée | `scripts/tests/untested_routes.py --check` | 0 route sans test, bloquant |
| Parcours métier critiques rejoués | Parcours Playwright 00 à 18 | Verts sur Chromium, 3 passages consécutifs avant une mise en production |
| Accessibilité | axe sur l'écran final de chaque parcours, thème clair et sombre | 0 violation sérieuse ou critique |
| Couverture backend | JaCoCo | [à compléter] : aucun seuil n'est fixé aujourd'hui |
| Couverture frontend | Vitest, configuration `ci` d'`angular.json` | Seuils actuels : 43 % des instructions et des lignes, 28 % des branches, 35 % des fonctions ; cible [à compléter] |

## 2. Niveaux de test

| Niveau | Outil | Où | Nombre (2026-12-14) | Lancement |
|---|---|---|---|---|
| Unitaires backend | JUnit 5, Mockito | `backend/src/test/java`, classes `*Test` | 230 classes de test au total | `mvn -o test` |
| Bout en bout backend | MockMvc, `@BackendE2ETest`, H2 et PostgreSQL | mêmes dossiers, classes `*BackendE2ETest` | 131 classes | profils `backend-e2e-h2` et `backend-e2e-postgres` |
| Unitaires frontend | Vitest (Angular 21) | `frontend/src/app/**/*.spec.ts` | 244 specs | `npm test -- --watch=false` |
| Parcours | Playwright | `frontend/e2e/parcours/00` à `18` | 19 parcours | `frontend/playwright.parcours.config.ts` |
| Accessibilité et performance | axe, Lighthouse | workflow `accessibility-ci` | — | sur PR |
| Services IA | pytest | `brain/`, `ml-service/` | — | workflows `brain-ci` et `ml-service-ci` |

Le skill `atlas-tests-lancer` donne les commandes exactes, et `atlas-tests-ecrire` les conventions pour écrire un test.

## 3. Règles de qualité propres au projet

- **Invariants de données** : après chaque test E2E backend, `BaseBackendE2ETest` exécute `invariants/DataInvariants`, des requêtes SQL qui ne doivent rendre aucune ligne.
- **Matrice des transitions** : `TransitionMatrixBackendE2ETest` est générée à partir de `DossierWorkflowCatalog` ; une transition ajoutée au catalogue est testée sans écrire de test à la main.
- **Isolation des agences** : le filtre d'agence s'applique aussi au chargement par identifiant ; le balayage d'isolation crée deux agences et vérifie que chacune ne voit rien de l'autre. Une mise à jour en masse qui doit toucher une autre agence (compte de la plateforme) s'écrit en SQL natif, car Hibernate applique aussi le filtre aux mises à jour JPQL.
- **Routes** : `scripts/tests/untested_routes.py` refuse une route d'écriture sans test, et `scripts/tests/routes_sans_ecran.py` liste les routes sans écran.
- **Design system** : `lint:ds-colors` refuse les couleurs en dur dans les styles de l'application.
- **Traductions du portail** : `check:portal-i18n` vérifie que chaque texte du portail a sa traduction arabe.
- **Parcours Playwright** : sélecteurs par rôle ou libellé, pas de test conditionnel, état relu par l'API après chaque action, axe sur l'écran final.
- **Validation avant modification** : un service vérifie toutes les valeurs reçues avant de modifier l'entité, pour qu'un refus ne laisse rien à moitié changé.

## 4. Ce que la CI vérifie

| Workflow | Déclencheur | Ce qu'il bloque |
|---|---|---|
| `ci-cd` | PR, push sur `master` | Tests backend, lint et traductions du frontend, tests frontend ; déploiement seulement sur `master` et si les tests passent |
| `backend-e2e-tests` | PR, push, chaque nuit | Routes sans test, E2E H2 et PostgreSQL, rapport JaCoCo |
| `frontend-e2e-tests` | PR, push, chaque nuit | Parcours Playwright |
| `accessibility-ci` | PR | axe et Lighthouse |
| `security-scan` | PR, chaque semaine | Analyse des dépendances et du code |
| `brain-ci`, `ml-service-ci` | PR, push | Tests Python des services IA |
| `mobile-android`, `mobile-ios` | à la main | Applications mobiles (masquées au lancement) |

## 5. Écarts connus au 2026-12-14

Ces points échouaient déjà sur `master` avant les livraisons du 2026-12-14 :

| Écart | Effet | Correction proposée |
|---|---|---|
| Le job « Frontend Tests » utilise Node 18, qu'Angular 21 refuse | Les 244 specs Vitest ne tournent jamais en CI | Passer les jobs Node à la version 22 |
| `CalendarSyncBackendE2ETest` échoue | Un test E2E rouge en permanence | Corriger ou isoler le test |
| Parcours Playwright, axe et Lighthouse en échec | Les parcours ne protègent plus | Rejouer en local et corriger un par un |
| `jacoco:check` sans règle | Aucun seuil de couverture backend appliqué | Fixer un seuil (voir § 1) |
| Lints du design system absents de la CI | Une couleur en dur passe | Ajouter `lint:ds-colors` au job frontend |

## 6. Critères d'entrée et de sortie

- **Une branche est prête à fusionner** quand ses tests backend (unitaires et E2E H2) passent, que les échecs restants existaient déjà sur `master`, et qu'une migration nouvelle est signalée dans la PR (elle se lance à la main en production, ADR 0007).
- **Une version est prête pour la production** quand la checklist `04_checklist_mise_en_production.md` est cochée.

## 7. Points à trancher

- Seuil de couverture backend voulu, et cible frontend : [à compléter].
- Qui accepte une version avant la production : [à compléter] (voir la checklist).
