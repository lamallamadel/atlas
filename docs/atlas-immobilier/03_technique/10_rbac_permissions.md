# RBAC — Rôles d'agence et droits

> **Statut** : implémenté (étape 6, lots A, B et C)  
> **Dernière vérification** : 2026-11-23  
> **Source of truth** : Oui (rôles, matrice, règles appliquées par le serveur)  
> **Dépendances** :  
- `docs/atlas-immobilier/03_architecture/08_securite_multi_agence.md`  
- `docs/atlas-immobilier/03_architecture/09_reference_api.md`  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md`

## Rôles

Les rôles sont des rôles de realm Keycloak, lus dans `realm_access.roles` du jeton.

| Rôle Keycloak | Rôle d'agence | Rôle |
|---|---|---|
| `ADMIN` | Administrateur | Équipe, réglages, intégrations, tous les droits de l'agence |
| `MANAGER` | Manager | Vision de toute l'agence, réassignation, dérogations, invite des agents |
| `AGENT` | Agent | Traite les dossiers ; voit les siens et ceux à attribuer si l'agence l'a choisi |
| `PRO` | Agent | Ancien nom, lu comme `AGENT` pour les comptes existants |
| `ACCOUNTANT` | Comptable | Comptabilité de l'agence (SF-25) : valide les demandes de facture, émet les avoirs, saisit les règlements, traite la revue. N'est pas membre de terrain |
| `SUPER_ADMIN` | — | Plateforme, au-dessus des agences ; droits d'un administrateur |

Comptable (`ACCOUNTANT`, SF-25 lot 2.0, D-CPT-12) : autorité `ROLE_ACCOUNTANT` seule, jamais `ROLE_PRO`, donc aucun `hasAnyRole('ADMIN','PRO')` ne lui est ouvert. Un comptable sans autre rôle est en plus confiné par `security/AccountantScope` : sur `/api/**`, il n'ouvre que son compte (`/api/v1/me`, `/api/v1/user/preferences`), les modules (`/api/v1/features`), l'état de l'abonnement (`/api/v1/billing/status`) et la comptabilité (`/api/v1/accounting/**`, `/api/v1/fee-requests/**`, `/api/v1/fee-payments/**`, `/api/v1/dossiers/{id}/fee-requests`) ; tout le reste répond 403, même une route qui ne demande qu'une connexion (`AccountantRightsBackendE2ETest` balaie toutes les routes). Pas les notifications : leur liste est celle de toute l'agence. Seul l'administrateur l'invite ou donne ce rôle. Droits fins : `AccessPolicy.canValidateFeeRequest`, `canRecordPayment`, `canHandleAccountingReview` (administrateur et comptable). À l'écran, il ne voit que ses paramètres (profil, préférences, sécurité) tant que les écrans comptables ne sont pas livrés. En production, le rôle doit exister et être autorisé dans le jeton : `keycloak-realm-hardening.sh` le crée.

Choix retenus (décidés le 2026-11-23) :

- `ADMIN` n'est pas renommé en `ADMIN_ORG` : 81 contrôles et les jetons existants l'utilisent.
- `OWNER` (propriétaire) et `MODERATOR` (modération plateforme) sont hors périmètre de l'étape 6 : ils supposent un espace propriétaire et une modération centrale qui n'existent pas. La modération des signalements est faite par l'agence. `OWNER` est spécifié par le cas d'usage n°1 (section ci-dessous, TO-BE).

## Matrice

| Action | Agent | Manager | Admin |
|---|---|---|---|
| Voir les dossiers | Tous ; les siens et ceux à attribuer si le réglage « mes dossiers » est actif | Tous ceux de l'agence | Tous ceux de l'agence |
| Prendre un dossier à attribuer | Oui, pour lui | Oui | Oui |
| Réassigner un dossier | Non | Oui | Oui |
| Changer le statut, écrire au client, RDV, consentements | Oui (sur les dossiers qu'il voit) | Oui | Oui |
| Annonces : créer, modifier, publier, suspendre | Oui | Oui | Oui |
| Déroger à un doublon ou une fraude | Non | Oui | Oui |
| Signalements : écarter, suspendre l'annonce | Oui | Oui | Oui |
| Inviter des utilisateurs | Non | Des agents | Tous les rôles |
| Changer un rôle, désactiver un compte | Non | Non | Oui |
| Réglages, quotas, intégrations (WhatsApp…) | Non | Non | Oui |

## Mise en œuvre

**Lecture des rôles** (`SecurityConfig.toAuthorities`). `AGENT` et `PRO` donnent `ROLE_AGENT` et `ROLE_PRO` ; `MANAGER` donne `ROLE_MANAGER` et `ROLE_PRO`. Les `@PreAuthorize("hasAnyRole('ADMIN','PRO')")` existants signifient donc « membre de l'agence » et restent valables.

**Premier filtre : `@PreAuthorize`.** Il distingue « membre de l'agence » et « admin ».

**Règles fines : `security/AccessPolicy`.** Les services l'appellent :

- `canAssign()` ;
- `canOverrideTrust()` ;
- `canInvite(role)` ;
- `canManageTeam()`.

Un refus renvoie 403 avec un code lisible (`MANAGER_REQUIRED`, `INVITE_FORBIDDEN`, `ADMIN_REQUIRED`).

**Front** (`services/agency-role.ts`). Les mêmes règles servent à masquer les boutons, mais c'est le serveur qui décide.

## Périmètre « mes dossiers »

Réglage d'agence `restrictAgentsToOwnDossiers` (`organization_settings.settings.team`), désactivé par défaut. Seul l'admin le change (`PUT /api/v1/team/settings`) ; tous les membres le lisent (`GET`).

Quand il est actif, il s'applique aux agents seulement, et tout est décidé côté serveur.

Ce qu'un agent voit :

- ses dossiers et ceux à attribuer ;
- tout ce qui se rattache à ces dossiers : messages, RDV, tâches, documents, consentements, parties prenantes, activité, scores, signatures, commentaires, audit.

Le dossier d'un collègue répond 404, comme celui d'une autre agence.

Mécanisme (`security/DossierScope`) :

1. **Filtre Hibernate `dossierScopeFilter`.** `HibernateFilterInterceptor` l'active pour la requête. Il restreint toutes les requêtes JPQL et Criteria :
   - sur `dossier` ;
   - sur les 20 entités qui portent un `dossier_id` ;
   - sur les tables génériques `comment_thread` et `audit_event` (`entity_type = 'DOSSIER'`).
2. **Garde-fou `DossierScopeGuard`.** Ce sont des écouteurs Hibernate `POST_LOAD` et `PRE_INSERT`, car le filtre ne couvre pas `findById`. Un dossier hors périmètre, ou un élément qui s'y rattache, chargé par identifiant ou créé sur un tel dossier, déclenche un 404. Un test vérifie que la liste des entités protégées et celle des entités filtrées restent identiques.
3. **Cas hors JPA :**
   - recherche SQL native : clause ajoutée ;
   - Elasticsearch : non utilisé pour un agent restreint, qui cherche en base ;
   - recherche et mentions de commentaires : clause ajoutée, et filtre d'agence qui manquait ;
   - requêtes personnalisées : refusées (403) ;
   - caches du détail de dossier et du reporting : contournés.

Hors périmètre volontairement :

- les notifications, qui sont adressées à une personne ;
- les réservations de lots, qui forment le stock partagé de l'agence ;
- le portail client.

Les annonces restent partagées par toute l'agence.

Propagation : le réglage est gardé en mémoire 30 secondes par instance.

## Équipe

| Endpoint | Accès | Effet |
|---|---|---|
| `GET /api/v1/team?includeDisabled=` | Membres | Membres de l'agence (attribut Keycloak `orgId`) avec rôle et statut |
| `POST /api/v1/users/invite` | Manager, admin | Crée le compte, lui donne le rôle demandé, envoie l'e-mail de mot de passe |
| `PUT /api/v1/team/{userId}/role` | Admin | Remplace le rôle d'agence (retire `PRO` au passage) |
| `PUT /api/v1/team/{userId}/enabled` | Admin | Désactive ou réactive le compte |

Garde-fous :

- Un compte d'une autre agence renvoie 404, comme entre agences.
- On ne change pas son propre rôle et on ne désactive pas son propre compte.
- L'agence garde toujours au moins un administrateur actif (`LAST_ADMIN`, 409).
- Si l'attribution du rôle échoue à l'invitation, le compte créé est supprimé.
- Le rôle `AGENT` est créé dans le realm s'il manque.
- Keycloak injoignable : 503 `DIRECTORY_UNAVAILABLE`.

Écran : `/pro/team`, visible du manager et de l'admin.

## Traçabilité

- **Réassignation d'un dossier** : ligne dans le fil d'activité, événement d'audit `ASSIGNED`, notification à l'agent.
- **Changement de rôle et désactivation** : journalisés dans les logs applicatifs (auteur, agence, compte). La table d'audit n'accepte que des identifiants numériques, ce qui exclut les comptes Keycloak.

## Propriétaire et bourse aux mandats (cas d'usage n°1)

Spec : `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` § 10 ; modèle : ADR 0005.

Livré (lot A) : `/api/v1/owner/**` exige `ROLE_OWNER` ; toute autre route `/api/**` authentifiée refuse un jeton `OWNER` (403) ; `OwnerContext` vérifie que le claim `org_id` du jeton égale `X-Org-Id` et que l'organisation est de type `OWNER`. La modération des annonces de particuliers (`/api/v1/admin/moderation/owner-annonces`) est réservée à `SUPER_ADMIN`. Bourse aux mandats (lot B, livré) : `/api/v1/marketplace/**` et `/api/v1/agency/marketplace-profile` exigent un membre d'agence (`ADMIN` ou `PRO`) et le module `module.mandate_marketplace` ; la bourse refuse une agence non vérifiée (403 `AGENCY_NOT_VERIFIED`). Un agent ne voit que ses propositions ; un manager ou un administrateur voit celles de l'agence et règle le profil et les zones. Un agent restreint à « mes dossiers » ne voit que les mandats qui lui sont confiés. La vérification d'une agence est réservée à `SUPER_ADMIN`. Lot C (livré) : suivi, fin de mandat et avis (`/api/v1/owner/mandates/{id}`, `/end`, `/review`) limités au propriétaire du mandat (404 sinon) ; fin de mandat par l'agence (`/api/v1/marketplace/mandates/{id}/end`) limitée à l'agence mandatée, et à l'agent assigné quand « mes dossiers » est actif ; offres : transmission et retrait par l'agence mandatée (`/api/v1/marketplace/mandates/{id}/offers`, mêmes règles que la fin de mandat), décision par le seul propriétaire du mandat (`/api/v1/owner/mandates/{id}/offers/{offerId}/decision`) ; vérification des propriétaires et des titres fonciers (`/api/v1/admin/owners/**`, `/api/v1/admin/properties/**`, `/api/v1/admin/verifications/**`) réservée à `SUPER_ADMIN`.

| Rôle Keycloak | Autorités | Portée |
|---|---|---|
| `OWNER` | `ROLE_OWNER` seulement (jamais `ROLE_PRO`) | Son organisation personnelle (`org_type = OWNER`) ; routes `/api/v1/owner/**` |
| `MODERATOR` (équipe Atlas, SF-26) | `ROLE_MODERATOR` seulement | Vérification des agences, des propriétaires et des titres fonciers, modération des annonces de particuliers (`/plateforme/moderation`). Aucun autre écran ni route de la plateforme, aucun espace Pro |

| Action | Propriétaire | Agent | Manager | Admin agence |
|---|---|---|---|---|
| Biens, annonce, leads, visites du propriétaire | Les siens | — | — | — |
| Ouvrir ou annuler une demande d'accompagnement ; accepter ou refuser une proposition | Oui | — | — | — |
| Bourse aux mandats : consulter, proposer, retirer sa proposition | — | Oui | Oui | Oui |
| Voir les propositions de l'agence | — | Les siennes | Toutes | Toutes |
| Lire les coordonnées et l'adresse du propriétaire | — | Si mandat `PENDING_SIGNATURE` ou `ACTIVE` de son agence | Idem | Idem |
| Profil public et zones de l'agence | — | — | Oui | Oui |

Conditions supplémentaires appliquées par le serveur : agence `verifiedPro`, module `module.mandate_marketplace` actif, quota `quota.mandate_proposals_month` non épuisé. Les objets inter-organisations passent par `MandateAccessService` ; aucune autre classe ne lève le filtre `orgIdFilter` pour eux.

## Console de la plateforme (SF-26, lots 1 à 4)

- `/api/v1/admin/**` exige `SUPER_ADMIN`, sauf les vérifications et la modération, ouvertes aussi à `MODERATOR`.
- Toute route d'écriture de la plateforme porte `@PlatformAction` : l'action et sa ligne de `platform_journal` sont validées ou annulées ensemble.
- À traiter (`/api/v1/admin/todo`) : `SUPER_ADMIN` et `MODERATOR`, chacun ne reçoit que ce qu'il peut traiter. État des réglages (`/api/v1/admin/settings-status`) : `SUPER_ADMIN`.
- Annonces signalées (`/api/v1/admin/reported-listings`) : `SUPER_ADMIN` et `MODERATOR`. Une annonce suspendue par Atlas (`annonce.platform_held_at`) ne peut être republiée ni par l'agence, ni par dérogation d'un manager.
- `SUPER_ADMIN` n'atteint une autre organisation que la sienne que par un accès support ouvert (`platform/SupportAccessGuard`) : 403 `SUPPORT_ACCESS_REQUIRED` sinon, 403 `SUPPORT_READ_ONLY` sur toute écriture. L'accès vise une agence, dure 60 minutes et porte un motif gardé au journal. Les routes `/api/v1/admin/**` visent l'organisation de leur adresse et ne sont pas concernées, sauf `/api/v1/admin/organization/settings`.
- Une organisation suspendue (`organization.suspended_at`) est refusée par `platform/SuspensionGuard` : 403 `ORG_SUSPENDED` sur `/api/**`, sauf `GET /api/v1/me`, le portail public et les webhooks. `SUPER_ADMIN` et `MODERATOR` ne sont pas concernés.
