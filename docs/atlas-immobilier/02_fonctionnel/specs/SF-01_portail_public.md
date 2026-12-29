# SF-01 Portail public : trouver un bien et contacter son annonceur

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code)  
> **Source de vérité** : Oui (portail public, zone `/` de l'application)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `7a93ba0`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-05_publication_annonces.md` (ce qui rend une annonce visible)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` (annonces de particuliers, fiche unique par bien)  
- `docs/atlas-immobilier/02_fonctionnel/02_regles_metier.md` § 2 (consentement)

Remplace `docs/archive/02_fonctionnel/06_portail_annonces_mvp.md` (cible MVP de janvier 2026).

## 1. En bref

Le portail montre les annonces publiées de toutes les agences et des particuliers, sans compte. Le visiteur cherche, ouvre une fiche, écrit à l'annonceur ou réserve une visite ; sa demande devient un dossier dans l'agence de l'annonce (ou un contact dans l'espace du propriétaire). Il peut aussi créer une alerte WhatsApp, consulter la carte des prix et vérifier une annonce vue ailleurs.

État : livré. Portail en arabe pour les pages publiques (spec SF-06 § 19). Domaine définitif non choisi (journal des décisions, hors dépôt).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Visiteur | aucun (public) | Cherche, contacte, réserve une visite, crée une alerte, signale |
| Agence | `ADMIN`, `MANAGER`, `AGENT` (espace Pro) | Reçoit les demandes en dossiers, répond |
| Propriétaire | `OWNER` | Reçoit les contacts sur son annonce de particulier |
| Équipe Atlas | `SUPER_ADMIN` | Traite les signalements d'annonces de particuliers |

## 3. Périmètre

**Inclus :** accueil, recherche, fiche annonce, page agence, programmes neufs, contact, réservation de visite, alertes WhatsApp, carte des prix, page « Vérifié Atlas », signalement, pages légales, lien de consentement, conversation sans compte avec un propriétaire.  
**Exclu :** vitrine commerciale `/biz` (SF-02), espace client par lien personnel (SF-12), espace propriétaire (SF-06).

## 4. Exigences

| ID | Exigence | État |
|---|---|---|
| EX-POR-001 | Le portail doit n'afficher que les annonces publiées ; toute autre annonce répond 404 | Livré |
| EX-POR-002 | La recherche doit filtrer en base, avant pagination, par texte, ville, quartier, transaction, type, prix, surface, pièces et agence | Livré |
| EX-POR-003 | Un même bien publié par plusieurs annonceurs doit apparaître sur une seule fiche qui liste les annonceurs (R-PROP-06) | Livré |
| EX-POR-004 | La fiche ne doit jamais montrer l'adresse ni le téléphone d'un particulier | Livré |
| EX-POR-005 | Une demande de contact exige la case « être recontacté » ; elle crée un dossier dans l'agence de l'annonce, de type achat ou location selon l'annonce | Livré |
| EX-POR-006 | Le visiteur doit pouvoir réserver un créneau de visite libre, sans voir le nom de l'agent ; le créneau est revérifié à la réservation | Livré, module `module.visit_booking` |
| EX-POR-007 | Une alerte WhatsApp exige ville, transaction et un consentement explicite dont le texte est conservé ; au plus un message toutes les 20 h, 5 alertes par numéro, arrêt par STOP | Livré |
| EX-POR-008 | La carte des prix doit afficher des prix demandés (jamais « vendus »), une annonce par bien, un quartier à partir de 3 annonces | Livré |
| EX-POR-009 | La page `/verifie/<id>` doit dire ce qu'Atlas a contrôlé et si l'annonce est encore en ligne | Livré |
| EX-POR-010 | Un visiteur doit pouvoir signaler une annonce avec un motif `REPORT_*` ; le signalement va à l'agence, et à Atlas (qui traite ceux des particuliers, SF-26) | Livré |
| EX-POR-011 | La page d'une agence doit montrer ses seules annonces et ce qu'elle a choisi de publier ; une agence inconnue ne montre aucune annonce | Livré |
| EX-POR-012 | Les pages publiques (accueil, recherche, fiche, alertes, prix, vérification) doivent exister en arabe | Livré |

## 5. Règles métier

| ID | Règle | Où |
|---|---|---|
| R-POR-01 | Aucun filtre d'organisation sur `/api/v1/portal/**` : la recherche couvre toutes les agences, en lecture seule | `HibernateFilterInterceptor`, `PortalPublicController` |
| R-POR-02 | Lead depuis une fiche : dossier dans l'agence propriétaire de l'annonce ; depuis la vitrine : organisation de la plateforme (SF-02) | `PublicLeadService` |
| R-POR-03 | IP du visiteur lue derrière Cloudflare (`CF-Connecting-IP`), conservée avec la demande | `PortalPublicController.clientIp` |
| R-POR-04 | Créneaux de visite : jours et heures de visite de l'agence où au moins un agent est libre ; l'agent de l'annonce passe en premier | `VisitBookingService` |
| R-POR-05 | Alertes : seules les annonces publiées après la création de l'alerte déclenchent un message ; WhatsApp seulement, pas de repli SMS ni e-mail | `PortalAlertService` |
| R-POR-06 | Badge « Vérifié Atlas » seulement si l'agence qui publie est vérifiée | `ListingVerificationService` |
| R-POR-07 | Nombre de requêtes limité par adresse IP sur tout `/api/v1/portal/**`, avec des compteurs plus stricts pour les envois (contact, signalement, visite, alerte, inscription propriétaire, réservation de lot) | `RateLimitFilter` |
| R-POR-08 | L'adresse saisie par une agence ne sort sur le portail et dans le flux Mubawab que si l'agent a choisi « position exacte » ; sinon le visiteur voit le quartier et la ville, et reçoit l'adresse avec sa visite | `PublicAnnonceResponse.publicAddress` |

Repère et carte des prix, indice de performance : règles détaillées dans SF-06 §§ 18 et 19.

## 6. Écrans

| Route | Écran |
|---|---|
| `/` | Accueil |
| `/recherche` | Résultats et filtres |
| `/annonces/:id` | Fiche annonce, contact, visite, signalement |
| `/agences/:slug` | Page d'une agence (nom suivi de la clé publique) |
| `/programmes`, `/programmes/:id` | Programmes neufs (module `module.neuf`) |
| `/prix` | Carte des prix |
| `/verifie/:id` | Vérification d'une annonce |
| `/alertes/:token` | Gérer ou arrêter une alerte |
| `/visite/:token` | Suivre ou annuler une visite réservée |
| `/contact/:token` | Conversation sans compte avec un propriétaire |
| `/consentement/:token` | Accorder ou retirer un consentement |
| `/mentions-legales`, `/confidentialite`, `/conditions-utilisation`, `/conditions-abonnement`, `/cookies` | Pages légales |

## 7. API

Contrôleurs sous `/api/v1/portal` (sans compte) : `PortalPublicController`, `VisitBookingController`, `PortalAgencyController`, `PortalAlertController`, `PortalConversationController`, `PortalPricesController`, `PortalProgramController`, `PortalVerificationController`. Liste à jour : `03_architecture/09b_index_api.md`.

## 8. Critères d'acceptation et tests

- Isolation entre agences : `TenantIsolationSweepBackendE2ETest`.
- Portail : `PortalAlertBackendE2ETest`, `PortalOverviewBackendE2ETest` (`backend/src/test/java/com/example/backend/portal/`).
- Parcours de bout en bout : `frontend/e2e/parcours/`.

## 9. Questions ouvertes

- Vérification anti-robot sur le formulaire de contact (Turnstile) : non décidée.
- Domaine définitif du portail.
