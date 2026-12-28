# SF-26 Console plateforme : l'équipe Atlas administre les organisations, modère et garde la trace de ses actions

> **Type** : AS-IS (lots 1 à 4 construits)  
> **Statut** : Validé sur le principe par Adel le 2026-12-15 ; les choix marqués « proposé » en section 14 restent à confirmer. Les lots 1 à 4 sont fusionnés sur `master` (package `platform/`, espace `/plateforme`) : les 14 exigences sont faites.  
> **Source de vérité** : Oui (espace `/plateforme`, journal de la plateforme, suspension d'une organisation, rôle `MODERATOR`)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-27, sur `master` au commit `c9013640` (lecture du code et des tests, sans lancer l'application)  
> **Dépendances** :  
- `docs/atlas-immobilier/03_technique/10_rbac_permissions.md` (rôles ; `MODERATOR` y est prévu)  
- `docs/atlas-immobilier/03_technique/19_inventaire_ecrans.md` § 5 (« future console plateforme »)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-01_portail_public.md`, `SF-05`, `SF-06`, `SF-08`, `SF-14` (écrans existants repris)

## 1. En bref

L'équipe Atlas a déjà des écrans (modération, zones, usage, abonnements, parrainages), rangés dans l'espace Pro des agences, et des API sans écran. La console les réunit dans un espace `/plateforme` et ajoute ce qui manque : un journal des actions, la suspension d'une organisation, la création complète d'une agence, le traitement des signalements par Atlas et une file de travail unique.

| Lot | Contenu | Échéance proposée | État |
|---|---|---|---|
| 1 | Espace `/plateforme`, rôle `MODERATOR`, journal, suspension et réactivation | Avant mars 2027 | Livré |
| 2 | Création complète d'une agence, fiche agence, accès support | Avant mars 2027 | Livré |
| 3 | Signalements traités par Atlas | Après le lot 2 | Livré |
| 4 | Accueil « À traiter », réglages réunis | Après le lot 3 | Livré |

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Responsable de la plateforme | `SUPER_ADMIN` | Tout |
| Modérateur Atlas | `MODERATOR` (nouveau) | Vérifie les comptes et les titres, modère les annonces, traite les signalements |
| Agence, propriétaire | `ADMIN`, `MANAGER`, `AGENT`, `OWNER` | Aucun accès ; voient un message clair si leur organisation est suspendue |

## 3. Périmètre

**Inclus :** les quatre lots ci-dessus, dans l'application Angular et le backend existants.

**Exclu :**

- Support par tickets, MRR et churn détaillés, hiérarchie réseau et succursales : à revoir quand le nombre d'agences le justifie.
- Rôles internes Finance, Support et Conformité séparés : deux rôles suffisent au lancement.
- Connexion à la place d'un utilisateur : remplacée par l'accès support du lot 2.
- Conservation des pièces d'identité : elles sont contrôlées, pas stockées (règle déjà appliquée aux propriétaires).

## 4. Exigences

Chaque exigence porte un état : **Fait** (le code fait ce qui est écrit), **Partiel**, **Manquant**, avec le fichier ou le test qui le montre. Chemins sous `backend/src/main/java/com/example/backend/platform/` et `frontend/src/app/`.

| ID | Lot | Exigence | État | Preuve |
|---|---|---|---|---|
| EX-PLT-001 | 1 | Les écrans de l'équipe Atlas doivent se trouver sous `/plateforme` ; les anciennes adresses `/pro/...` doivent rediriger. | Fait | `pages/plateforme/plateforme.routes.ts`, redirections dans `app.routes.ts` |
| EX-PLT-002 | 1 | Un compte `MODERATOR` doit accéder aux vérifications et à la modération, et à rien d'autre sur la plateforme. | Fait | `ModeratorRightsBackendE2ETest` |
| EX-PLT-003 | 1 | Toute écriture réussie de l'administration de la plateforme doit créer une ligne de journal, dans la même transaction. | Fait | `platform/PlatformActionAspect.java`, `PlatformActionBackendE2ETest` |
| EX-PLT-004 | 1 | Le journal doit donner l'auteur, la date, l'action, l'organisation, l'objet et le motif, et se filtrer par organisation et par action. | Fait | `PlatformJournalController`, `PlatformJournalBackendE2ETest` |
| EX-PLT-005 | 1 | `SUPER_ADMIN` doit pouvoir suspendre puis réactiver une agence ou un propriétaire, avec un motif obligatoire. | Fait | `PlatformOrganizationController`, `OrganizationSuspensionBackendE2ETest` |
| EX-PLT-006 | 1 | Une organisation suspendue ne doit plus accéder à Atlas, ni être visible sur le portail, ni envoyer de message ; la réactivation doit tout rétablir sans ressaisie. | Fait | `SuspensionGuard`, `SuspendedOrganizations`, `SuspendedVisibilityBackendE2ETest` |
| EX-PLT-007 | 2 | Créer une agence doit produire l'organisation, ses réglages, son essai et l'invitation de son premier administrateur, ou ne rien produire. | Fait | `AgencyCreationService`, `AgencyCreationBackendE2ETest` |
| EX-PLT-008 | 2 | L'inscription publique d'une agence doit créer une vraie demande. | Fait | `AgencyRequestService`, `AgencyRequestBackendE2ETest` |
| EX-PLT-009 | 2 | Une fiche par agence doit réunir identité, vérification, abonnement, usage, modules, quota de messages, membres et journal. | Fait | `PlatformAgencyController`, page `/plateforme/organisations/:orgId` |
| EX-PLT-010 | 2 | L'équipe Atlas ne doit lire les données d'une agence que par un accès support : motif, lecture seule, 60 minutes, journalisé. | Fait | `SupportAccessService`, `SupportAccessGuard`, `SupportAccessBackendE2ETest` |
| EX-PLT-011 | 3 | Atlas doit voir tous les signalements, et traiter lui-même ceux des annonces de particuliers. | Fait | `ReportedListingService`, `ReportedListingsBackendE2ETest` |
| EX-PLT-012 | 3 | Atlas doit pouvoir suspendre une annonce même si l'agence a écarté le signalement. | Fait | `ReportedListingService`, `ReportedListingsBackendE2ETest` |
| EX-PLT-013 | 4 | L'accueil doit réunir vérifications, annonces, signalements, virements et essais qui expirent, du plus ancien au plus récent. | Fait | `PlatformTodoService`, `PlatformTodoBackendE2ETest`, page `/plateforme/a-traiter` |
| EX-PLT-014 | 4 | Les réglages qui agissent doivent être réunis : ceux d'une agence sur sa fiche, l'état de ceux du serveur sur une page, sans leur valeur. | Fait | `PlatformSettingsStatus`, page `/plateforme/reglages` |

## 5. Règles métier (lot 1)

| ID | Règle |
|---|---|
| R-PLT-01 | Le journal s'écrit et se lit ; aucune route ne modifie ni ne supprime une ligne. |
| R-PLT-02 | Une action refusée ou en erreur ne crée pas de ligne. |
| R-PLT-03 | Le journal ne contient jamais le corps d'une requête : seulement l'organisation, l'objet et le motif désignés par la route. |
| R-PLT-04 | Motif de suspension et de réactivation : 3 à 500 caractères après suppression des espaces. Il est interne et n'est jamais envoyé à l'organisation. |
| R-PLT-10 | Seule une organisation qui a une ligne `organization` apparaît et peut être suspendue. Une agence sans ligne (jamais passée par ses informations, sa vérification ou la création) en aura une avec la création complète du lot 2. |
| R-PLT-05 | Une organisation de type `PLATFORM` et l'organisation de l'auteur ne peuvent pas être suspendues. |
| R-PLT-06 | La suspension ne change pas le statut des annonces, des programmes ni des demandes de mandat : ils sont masqués pendant la suspension, et réapparaissent à la réactivation. Une agence qui a déjà fait une proposition garde la demande. Les filtres et les chiffres agrégés du portail peuvent encore compter ces annonces. |
| R-PLT-07 | Un message en file au moment de son envoi, pour une organisation suspendue, échoue avec `ORG_SUSPENDED`, sans nouvel essai : la réactivation ne déclenche pas d'envoi en retard. |
| R-PLT-08 | La suspension ne touche pas à l'abonnement : arrêter un renouvellement ou rembourser reste une décision séparée. |
| R-PLT-09 | L'espace client déjà ouvert par un acquéreur reste lisible : il n'est pas responsable de la suspension. |

## 6. Modèle de données (lot 1)

Migration `V202__Platform_console.sql`, portable H2 et PostgreSQL. `V200` et `V201` sont déjà pris dans `migration-h2/`.

- `organization` : `suspended_at TIMESTAMP NULL`. Suspendue = colonne remplie.
- `platform_journal` : `id`, `occurred_at`, `actor_id` (255), `actor_name` (255), `action` (64), `org_id` (255, vide possible), `target` (255, vide possible), `reason` (500, vide possible). Index sur `(org_id, occurred_at)` et `(occurred_at)`.

Le journal est une table à part : `audit_event` appartient à l'agence, est visible d'elle, et n'accepte que des identifiants numériques.

## 7. Rôles et droits

| Action | SUPER_ADMIN | MODERATOR | Autres |
|---|---|---|---|
| Vérifier une agence, un propriétaire, un titre foncier | Oui | Oui | Non |
| Modérer les annonces de particuliers | Oui | Oui | Non |
| Traiter les annonces signalées | Oui | Oui | Non |
| Lister, suspendre, réactiver une organisation | Oui | Non | Non |
| Lire le journal | Oui | Non | Non |
| Zones, usage, abonnements, parrainages, modules, quotas, configuration | Oui | Non | Non |

## 8. API (lot 1)

| Méthode | Route | Rôle | Réponses |
|---|---|---|---|
| GET | `/api/v1/admin/organizations?q=&type=&suspended=&page=&size=` | `SUPER_ADMIN` | 200, page |
| POST | `/api/v1/admin/organizations/{orgId}/suspend` `{reason}` | `SUPER_ADMIN` | 200 ; 400 `REASON_REQUIRED` ; 404 `ORG_NOT_FOUND` ; 409 `ALREADY_SUSPENDED`, `ORG_PROTECTED` |
| POST | `/api/v1/admin/organizations/{orgId}/reactivate` `{reason}` | `SUPER_ADMIN` | 200 ; 400 `REASON_REQUIRED` ; 404 `ORG_NOT_FOUND` ; 409 `NOT_SUSPENDED` |
| GET | `/api/v1/admin/journal?orgId=&action=&page=&size=` | `SUPER_ADMIN` | 200, page, plus récent d'abord |

Toute requête d'un membre d'une organisation suspendue reçoit **403 `ORG_SUSPENDED`**, sauf `GET /api/v1/me`. Les clés de l'API publique reçoivent la même réponse.

## 9. Écrans

| Route Angular | Lot | Rôle | Contenu |
|---|---|---|---|
| `/plateforme/moderation` | 1 | Les deux | Écran existant, déplacé |
| `/plateforme/organisations` | 1 | `SUPER_ADMIN` | Liste, recherche, filtre « suspendues », suspendre, réactiver |
| `/plateforme/journal` | 1 | `SUPER_ADMIN` | Tableau, filtres organisation et action |
| `/plateforme/zones`, `usage-agences`, `abonnements`, `parrainages` | 1 | `SUPER_ADMIN` | Écrans existants, déplacés |
| `/plateforme/organisations/:orgId` | 2 | `SUPER_ADMIN` | Fiche agence |
| `/plateforme/signalements` | 3 | Les deux | File des signalements |
| `/plateforme/a-traiter` | 4 | Les deux | Accueil « À traiter » ; `/plateforme` y mène |
| `/plateforme/reglages` | 4 | `SUPER_ADMIN` | Réglages du serveur remplis ou manquants |

Message vu par un membre suspendu : titre « Le compte de votre organisation est suspendu », texte « Vos données sont conservées. Contactez l'équipe Atlas pour en savoir plus. »

## 9 bis. Lot 2 : agences et accès support

**Créer une agence** (`POST /api/v1/admin/agencies`). L'équipe saisit le nom, la ville, les coordonnées et l'administrateur. Le serveur génère l'identifiant, crée l'organisation, ses référentiels, ses réglages et son essai, puis le compte Keycloak `ADMIN`.

| ID | Règle |
|---|---|
| R-PLT-11 | Tout ou rien : si le compte ne peut pas être créé, aucune ligne ne reste ; si la base refuse, le compte est supprimé. |
| R-PLT-12 | L'e-mail d'invitation qui ne part pas n'annule pas la création : l'écran le dit et permet de le renvoyer. |
| R-PLT-13 | L'identifiant est généré (`AG-<nom>-<4 caractères>`), jamais saisi. |

**Demander l'ouverture d'une agence** (`/signup`, `POST /api/v1/portal/agency-requests`). Le visiteur laisse ses coordonnées et son accord, sans mot de passe : son compte naît de l'invitation.

| ID | Règle |
|---|---|
| R-PLT-14 | Une seule demande en attente par adresse e-mail ; la réponse publique est la même dans tous les cas, pour ne rien révéler. |
| R-PLT-15 | Accepter une demande, c'est créer l'agence avec ses données. Une demande déjà décidée ne l'est pas deux fois (409 `REQUEST_ALREADY_DECIDED`). |
| R-PLT-16 | Un refus demande un motif interne. Aucun e-mail automatique : l'équipe répond elle-même. |

**Accès support** (`/api/v1/admin/support-access`).

| ID | Règle |
|---|---|
| R-PLT-17 | Un `SUPER_ADMIN` n'atteint les données d'une autre organisation que par un accès ouvert : sinon 403 `SUPPORT_ACCESS_REQUIRED`. Son organisation est celle de son jeton, à défaut celle de la plateforme. |
| R-PLT-18 | L'accès dure 60 minutes, porte un motif et vise une seule agence ; en ouvrir un autre ferme le précédent. |
| R-PLT-19 | Lecture seule : toute écriture répond 403 `SUPPORT_READ_ONLY`. |
| R-PLT-20 | L'ouverture et la fermeture sont au journal. Les pages lues ne le sont pas. |
| R-PLT-21 | Hors périmètre : les requêtes SQL personnalisées de la plateforme, qui ont leur propre circuit d'approbation. |

| Méthode | Route | Réponses |
|---|---|---|
| POST | `/api/v1/admin/agencies` | 201 ; 400 ; 409 `ACCOUNT_EXISTS`, `REQUEST_ALREADY_DECIDED` ; 503 `DIRECTORY_UNAVAILABLE` |
| GET | `/api/v1/admin/agencies/{orgId}` | 200 fiche ; 404 |
| POST | `/api/v1/admin/agencies/{orgId}/members/{userId}/invitation` | 200 ; 404 ; 502 `INVITATION_FAILED` |
| POST | `/api/v1/portal/agency-requests` (public) | 202 ; 400 |
| GET | `/api/v1/admin/agency-requests?status=&page=` | 200 |
| GET | `/api/v1/admin/agency-requests/{id}` | 200 ; 404 |
| POST | `/api/v1/admin/agency-requests/{id}/reject` `{reason}` | 200 ; 400 ; 404 ; 409 |
| POST | `/api/v1/admin/support-access` `{orgId, reason}` | 201 ; 400 `REASON_REQUIRED` ; 404 |
| GET | `/api/v1/admin/support-access/current` | 200 ; 204 |
| POST | `/api/v1/admin/support-access/close` | 200 ; 409 `NO_SUPPORT_ACCESS` |

Écrans : `/plateforme/agences/nouvelle`, `/plateforme/organisations/:orgId`, `/plateforme/demandes`, `/signup`. Pendant un accès, un bandeau de l'espace Pro nomme l'agence, l'heure de fin et permet de quitter.

Entrer et sortir rechargent la page. Les réponses lues pendant un accès ne passent ni par le cache du service worker, ni par la file hors ligne.

L'ancien circuit `/api/v1/admin/provisioning` reste en place, sans écran : il n'a pas servi de base, car il ne crée ni l'organisation ni le compte de l'administrateur.

Migration `V203__Platform_agencies.sql` : `agency_request`, `platform_support_access`.

## 9 ter. Lot 3 : annonces signalées

La file (`/plateforme/signalements`) réunit les signalements par annonce, la plus ancienne attente d'abord. Quatre vues : à traiter, écartés par l'agence et encore en ligne, suspendues par Atlas, toutes.

| ID | Règle |
|---|---|
| R-PLT-22 | L'agence écarte elle-même les signalements de ses annonces ; Atlas les voit sans les écarter à sa place (409 `AGENCY_DECIDES`). |
| R-PLT-23 | Les signalements d'une annonce de particulier sont traités par Atlas : le propriétaire n'a pas de file de signalements. |
| R-PLT-24 | Atlas peut suspendre toute annonce signalée, même si l'agence a écarté le signalement ou mis l'annonce en pause. L'annonceur ne peut plus la republier. |
| R-PLT-25 | Suspendre demande un message de 3 à 500 caractères, lu par l'annonceur. Écarter et lever demandent un motif interne. |
| R-PLT-26 | Une annonce de particulier suspendue revient par la modération, même si le propriétaire avait déjà une annonce validée ; la validation lève la suspension. |
| R-PLT-27 | Pour une agence, Atlas lève la suspension et l'agence republie : rien n'est publié à sa place. |
| R-PLT-28 | L'annonceur voit « Équipe Atlas », jamais la personne qui a décidé ; le journal la garde. |
| R-PLT-29 | L'adresse IP et le navigateur du visiteur ne sortent pas de la base. |

| Méthode | Route | Réponses |
|---|---|---|
| GET | `/api/v1/admin/reported-listings?view=&page=` | 200 ; 400 `VIEW_INVALID` |
| POST | `/api/v1/admin/reported-listings/{annonceId}/suspend` `{reason}` | 200 ; 400 ; 404 `LISTING_NOT_REPORTED` ; 409 `LISTING_ALREADY_HELD`, `LISTING_ARCHIVED` |
| POST | `/api/v1/admin/reported-listings/{annonceId}/dismiss` `{reason}` | 200 ; 400 ; 404 ; 409 `AGENCY_DECIDES`, `NO_OPEN_REPORT` |
| POST | `/api/v1/admin/reported-listings/{annonceId}/release` `{reason}` | 200 ; 400 ; 404 ; 409 `LISTING_NOT_HELD` |

Migration `V204__Platform_reported_listings.sql` : `annonce.platform_held_at`, `annonce.platform_hold_message`, `annonce_report.closed_by_platform`.

Limite : une agence peut créer une nouvelle annonce du même bien ; l'analyse des doublons et un nouveau signalement restent les garde-fous.

## 9 quater. Lot 4 : à traiter et réglages

**À traiter** (`GET /api/v1/admin/todo`). Rien n'est enregistré : chaque ligne vient de l'écran où elle se traite, et disparaît quand elle y est traitée.

| ID | Règle |
|---|---|
| R-PLT-30 | L'ordre est celui du début de l'attente. Au plus 100 lignes ; les nombres comptent tout. |
| R-PLT-31 | Un signalement de particulier apparaît tout de suite ; celui d'une agence, seulement si elle n'a pas répondu en 3 jours. |
| R-PLT-32 | Un essai apparaît 7 jours avant sa fin et jusqu'à la fin du délai de grâce, sauf si une facture est ouverte ou l'agence suspendue. |
| R-PLT-33 | Un virement apparaît dès l'émission de la facture ; une facture par carte, jamais. |
| R-PLT-34 | Le modérateur ne voit que les vérifications, les annonces et les signalements. Les demandes d'agences, virements et essais sont réservés à `SUPER_ADMIN`. |

**Réglages d'une agence** (sur sa fiche) : modules, compte d'envoi des messages et packs payés, limite de requêtes par minute (`PUT /api/v1/admin/agencies/{orgId}/request-limit`, 30 à 5 000, vide : limite standard).

**Réglages du serveur** (`GET /api/v1/admin/settings-status`) : remplis ou manquants, avec leur nom. Jamais leur valeur ; « rempli » ne veut pas dire « testé ».

**Sans écran, volontairement** : la configuration système (`/api/v1/system/config`, réseau, sécurité, performance). Aucun code ne lit ces valeurs : les modifier ne change rien. À brancher ou à supprimer.

## 10. Notifications

Lot 3 : une suspension et sa levée préviennent l'agence (notification et e-mail aux responsables) ou le propriétaire (WhatsApp ou SMS).

Aucune au lot 1 : l'équipe prévient l'organisation elle-même. Un e-mail automatique sera étudié avec le juriste.

## 11. Conformité et sécurité

- Loi 09-08 : le journal contient des données de l'équipe Atlas et des identifiants d'organisations. Sa durée de conservation est à fixer avec le juriste (Q-PLT-2).
- Les données d'une organisation suspendue sont conservées ; une demande d'accès ou d'export passe par l'équipe Atlas.
- Les comptes `SUPER_ADMIN` et `MODERATOR` doivent utiliser un second facteur dans Keycloak.

## 12. Critères d'acceptation (lot 1)

| ID | Exigence | Critère |
|---|---|---|
| CA-PLT-001-1 | EX-PLT-001 | Quand un super-admin ouvre `/pro/abonnements`, alors il arrive sur `/plateforme/abonnements`. |
| CA-PLT-002-1 | EX-PLT-002 | Quand un modérateur approuve une annonce, alors 204 ; quand il lit les abonnements, alors 403. |
| CA-PLT-003-1 | EX-PLT-003 | Étant donné une route d'écriture de la plateforme sans code de journal, alors la suite de tests échoue. |
| CA-PLT-003-2 | EX-PLT-003 | Quand un virement est validé, alors une ligne `INVOICE_PAID` porte l'agence, la facture et l'auteur. |
| CA-PLT-005-1 | EX-PLT-005 | Quand le motif est vide, alors 400 `REASON_REQUIRED` et l'organisation reste active. |
| CA-PLT-006-1 | EX-PLT-006 | Étant donné une agence suspendue, alors ses membres reçoivent 403 `ORG_SUSPENDED` et son annonce publiée répond 404 sur le portail. |
| CA-PLT-006-2 | EX-PLT-006 | Quand elle est réactivée, alors l'annonce est de nouveau visible, au statut qu'elle avait. |

### Lot 2

| ID | Exigence | Critère |
|---|---|---|
| CA-PLT-007-1 | EX-PLT-007 | Quand une agence est créée, alors elle a ses référentiels, ses réglages, son essai et un compte `ADMIN`, et le journal porte `AGENCY_CREATED`. |
| CA-PLT-007-2 | EX-PLT-007 | Étant donné une adresse qui a déjà un compte, alors 409 `ACCOUNT_EXISTS` et aucune ligne ne reste en base. |
| CA-PLT-008-1 | EX-PLT-008 | Quand la même adresse envoie deux demandes, alors la réponse est identique et une seule demande est en attente. |
| CA-PLT-009-1 | EX-PLT-009 | Quand l'annuaire ne répond pas, alors la fiche s'affiche et dit que la liste des membres peut être incomplète. |
| CA-PLT-010-1 | EX-PLT-010 | Étant donné un super-admin sans accès ouvert, alors chaque lecture d'agence répond 403 `SUPPORT_ACCESS_REQUIRED` (balayage de toutes les routes). |
| CA-PLT-010-2 | EX-PLT-010 | Étant donné un accès ouvert, alors les lectures passent pour cette agence seulement et toute écriture répond 403 `SUPPORT_READ_ONLY`. |

### Lot 3

| ID | Exigence | Critère |
|---|---|---|
| CA-PLT-011-1 | EX-PLT-011 | Quand un particulier est signalé, alors un modérateur voit l'annonce et peut écarter le signalement, qui entre au journal. |
| CA-PLT-012-1 | EX-PLT-012 | Étant donné un signalement écarté par l'agence, quand Atlas suspend, alors l'annonce quitte le portail et l'agence reçoit 400 en la republiant. |
| CA-PLT-012-2 | EX-PLT-012 | Quand Atlas lève la suspension, alors l'annonce reste hors ligne jusqu'à ce que l'agence la republie. |

### Lot 4

| ID | Exigence | Critère |
|---|---|---|
| CA-PLT-013-1 | EX-PLT-013 | Étant donné une vérification, une demande, un signalement, un virement et un essai en attente, alors ils apparaissent du plus ancien au plus récent. |
| CA-PLT-013-2 | EX-PLT-013 | Quand un virement est validé, alors sa ligne disparaît de l'accueil. |
| CA-PLT-014-1 | EX-PLT-014 | Quand l'état des réglages est lu, alors aucune valeur n'est renvoyée. |

## 13. Indicateurs

Délai médian entre une demande de vérification et sa décision ; part des écritures de la plateforme journalisées (100 % attendu).

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-PLT-1 | Nouvel espace ou application séparée ? | Espace `/plateforme` dans la même application Angular : écrans, design system et connexion déjà là. Une application séparée ajouterait un déploiement ; tout laisser dans `/pro` mélange les rôles. | 2026-12-15 | Adel |
| D-PLT-2 | Ordre des lots | Journal et suspension, agence, signalements, accueil | 2026-12-15 | Adel |
| D-PLT-3 | Rôle `MODERATOR` dès le lot 1 | Oui, proposé | | |
| D-PLT-4 | Un modérateur peut-il suspendre une organisation ? | Non, proposé : réservé à `SUPER_ADMIN` | | |
| D-PLT-5 | Le motif est-il montré à l'organisation ? | Non, proposé | | |
| Q-PLT-1 | Que devient l'abonnement payé d'une agence suspendue ? | Ouverte ; R-PLT-08 en attendant | | Juriste |
| Q-PLT-2 | Durée de conservation du journal | Ouverte | | Juriste |
