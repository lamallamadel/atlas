# SF-02 Vitrine commerciale : convaincre une agence et obtenir une démo ou un essai

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code)  
> **Source de vérité** : Oui (vitrine, zone `/biz` de l'application)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `fff4f00`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/11_biz_seo_tracking.md` (SEO et mesure d'audience)  
- `docs/atlas-immobilier/02_fonctionnel/08_workflow_b2b_demo.md` (suite donnée à une demande de démo)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (prix affichés)

Remplace `docs/archive/02_fonctionnel/07_site_vitrine_biz_mvp.md` (cible MVP, domaines `atlasia.*` abandonnés).

## 1. En bref

La vitrine présente Atlas Immobilier aux agences et aux promoteurs, affiche les tarifs et transforme une visite en demande de démo. La demande devient un dossier `CRM_LEAD_B2B_DEMO` dans l'organisation de la plateforme, suivi par l'équipe Atlas dans l'espace Pro.

État : livré. L'essai gratuit en libre-service (14 jours) existe mais n'est pas affiché tant que `vitrine.selfServiceTrial` vaut `false` dans `environment.prod.ts`. Toute la vitrine existe en arabe, sauf les pages légales (en français, avec une note en arabe).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Visiteur professionnel | aucun (public) | Lit, compare les paliers, demande une démo, écrit |
| Équipe Atlas | membres de l'organisation de la plateforme | Traite les demandes de démo (pipeline B2B) |

## 3. Périmètre

**Inclus :** accueil, pages agences, promoteurs, fonctions, rôles (directeur, agent), changer d'outil, sécurité, intégrations, nouveautés, tarifs, démo, contact, ressources (aide, formation, cours CRM).  
**Exclu :** inscription en libre-service `/signup` (SF-08 pour l'essai et l'abonnement), portail public (SF-01).

## 4. Exigences

| ID | Exigence | État |
|---|---|---|
| EX-VIT-001 | Chaque page doit mener à « Demander une démo » ; avec l'essai activé, « Essayer 14 jours » mène à `/signup` | Livré (essai masqué) |
| EX-VIT-002 | La demande de démo exige la case de consentement et crée un dossier `CRM_LEAD_B2B_DEMO` dans l'organisation de la plateforme (`atlas.portal.platform-org-id`) | Livré |
| EX-VIT-003 | La page Tarifs doit afficher les mêmes prix que Paramètres, Abonnement (source : `Plan`, SF-08) | Livré |
| EX-VIT-004 | La vitrine ne doit annoncer que des fonctions disponibles au lancement | Livré : « Accès API » retiré de la vitrine (PR #139, 2026-12-14) |
| EX-VIT-005 | Toute la vitrine doit exister en arabe (sauf les pages légales), prix groupés par un point, termes selon `01_cadrage/06_glossaire_arabe.md` | Livré (relecture par une personne de langue maternelle à faire) |
| EX-VIT-006 | Le prix fondateur décidé le 2026-12-14 doit apparaître sur la page Tarifs | Livré (bandeau, prix barré, FAQ ; voir SF-08) |

## 5. Règles métier

| ID | Règle | Où |
|---|---|---|
| R-VIT-01 | Lead B2B et lead d'annonce ne se mélangent pas : la demande de démo va à l'organisation de la plateforme, jamais à une agence | `PublicLeadService` |
| R-VIT-02 | Libellés des fonctions tirés d'une seule liste partagée entre les pages | `pages/vitrine/shared/fonctions.ts` |
| R-VIT-03 | Essai en libre-service piloté par un réglage de build, pas par l'API | `vitrine-trial.ts` |

## 6. Écrans

Routes sous `/biz` : `''`, `agences`, `promoteurs`, `tarifs`, `demo`, `contact`, `fonctions`, `pour/directeur-agence`, `pour/agent`, `changer-d-outil`, `securite`, `nouveautes`, `integrations`, `aide`, `formation`, `cours-crm` (avec `/:slug` pour les articles). Fichier : `frontend/src/app/pages/vitrine/vitrine.routes.ts`.

## 7. Critères d'acceptation et tests

`frontend/src/app/pages/vitrine/vague-2.spec.ts`, `vague-3.spec.ts`, `vitrine-arabe.spec.ts`, `tarifs/tarifs.spec.ts`.

## 8. Questions ouvertes

- Date d'activation de l'essai en libre-service.
- Relecture de l'arabe par une personne de langue maternelle, et traduction des pages légales une fois leur texte validé.
