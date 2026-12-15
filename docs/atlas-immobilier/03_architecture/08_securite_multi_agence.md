# Sécurité et cloisonnement des agences

- Type : architecture (arc42 §8, concept transverse)
- Statut : en vigueur ; remplace `03_technique/04_security_multi_tenancy.md` (archivé). Les droits fins restent dans `03_technique/10_rbac_permissions.md`
- Source de vérité : `config/SecurityConfig.java`, `config/HibernateFilterInterceptor.java`, `filter/*`, `entitlement/*`, ADR 0003, 0005, 0008
- Dernière vérification : 2026-12-14

Un seul environnement sert de démonstration et de production (décision du 2026-12-14). Les comptes de
démonstration et les vraies agences cohabitent donc dans la même base : le cloisonnement par agence
est ce qui les sépare.

## 1. Qui peut appeler quoi

| Chemins | Qui | Comment l'appelant est reconnu |
|---|---|---|
| `/api/v1/**` (espace Pro) | Membres d'une agence : `ADMIN`, `MANAGER`, `AGENT` (et `PRO`, `USER` hérités) ; `SUPER_ADMIN` | Jeton JWT (Keycloak, ou jeton simulé en mode démo) |
| `/api/v1/owner/**` | Propriétaires (`OWNER`) seulement, et un propriétaire n'a accès qu'à cet espace | Jeton JWT (ADR 0005) |
| `/api/v1/admin/**` | `SUPER_ADMIN` (équipe Atlas) ; `MODERATOR` pour les vérifications et la modération | Jeton JWT |
| `/api/public/v1/**` | Outils de l'agence et portails (Mubawab, Avito) | Clé d'API (`X-API-Key`), stockée hachée |
| `/api/v1/portal/**`, `/api/v1/public/consent/**` | Tout le monde (portail, vitrine) | Aucun compte ; limites de débit par adresse IP |
| `/api/v1/webhooks/**` | Prestataires (Meta, Twilio, Stripe, DocuSign) | Signature du prestataire, vérifiée par `WebhookSignatureFilter` et par chaque contrôleur de webhook |
| `/actuator/health`, `/actuator/prometheus` | Supervision | Aucun compte ; le reste d'`/actuator` est refusé |
| `/swagger-ui`, `/v3/api-docs` | Tout le monde | Description de l'API (voir [référence de l'API](09_reference_api.md)) |

## 2. Authentification (ADR 0008)

- **Keycloak** émet les jetons ; le backend les vérifie (`spring.security.oauth2.resourceserver.jwt.issuer-uri`).
- **Mode simulé** : si l'émetteur est vide ou vaut `mock` **et** `atlas.security.mock-auth-enabled=true`,
  le backend accepte des jetons fictifs (`mock-…`) qui portent le rôle et l'agence. C'est le mode de
  la démonstration et du développement ; la page de connexion propose alors « Mock admin » et
  « Connexion simulée ».
- **Risque** : le mode simulé sur l'environnement unique permet à quiconque de se connecter avec
  n'importe quel rôle. Il doit être coupé avant d'accueillir une vraie agence (risque à suivre au
  registre du pilotage).

## 3. Cloisonnement par agence (ADR 0003)

1. Chaque table métier porte une colonne `org_id` (114 tables sur 134, voir le
   [dictionnaire](10b_dictionnaire_tables.md)).
2. `HibernateFilterInterceptor` active le filtre Hibernate `orgIdFilter` sur chaque requête :
   - avec un jeton, l'agence est le claim `org_id` ; l'en-tête `X-Org-Id` doit lui correspondre
     (403 sinon), sauf pour un `SUPER_ADMIN` ;
   - un jeton sans `org_id` est refusé (403 `ORG_CLAIM_MISSING`) ;
   - avec une clé d'API, l'agence est celle de la clé, jamais l'en-tête ;
   - le portail public cherche dans toutes les agences, sans filtre.
3. Les requêtes écrites à la main (SQL natif) ne passent pas par le filtre : elles doivent filtrer
   `org_id` elles-mêmes. Les tests `TenantIsolationSweepBackendE2ETest` et
   `TenantFilterScopeBackendE2ETest` le vérifient pour les points d'accès connus.

## 4. Modules par agence

Un module coupé répond 403 `FEATURE_DISABLED` (`@RequiresFeature`). Au lancement, **Coop habitat** et
**l'API publique** (lecture des dossiers, webhooks) sont coupés par défaut ; le super-admin les active
agence par agence. Les clés d'API restent disponibles pour les flux Mubawab et Avito. Détail :
`02_fonctionnel/specs/SF-08_modules_paliers.md`.

## 5. Protections transverses

| Protection | Où |
|---|---|
| Limites de débit : par IP sur le portail (plus strictes sur les formulaires et la réservation de lot), par agence ailleurs | `RateLimitFilter`, `PublicApiRateLimitFilter` |
| En-têtes de sécurité : CSP avec nonce, Referrer-Policy, Permissions-Policy | `SecurityConfig`, `CspNonceFilter` |
| Jeton CSRF par cookie pour les formulaires | `CsrfCookieFilter` |
| Journal d'audit des actions sensibles | `@Auditable`, table `audit_event` |
| Ports internes sur `127.0.0.1` seulement ; secrets obligatoires dans `infra/.env` | `infra/docker-compose.yml` (PR #123) |
| Consentements (loi 09-08) | `core.consent`, `/api/v1/public/consent/**` |

## 6. Points ouverts

- Couper le mode simulé avant la première vraie agence, ou séparer les comptes de démonstration.
- Le dépôt est public : à rendre privé (décision du 2026-12-14, réglage à faire sur GitHub).
- Tests d'intrusion : aucun à ce jour.
