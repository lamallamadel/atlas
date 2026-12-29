# SF-12 API publique et espace client : ouvrir les données à l'agence et au client

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code). API publique **prévue au lancement (Should)** depuis la décision du 2026-12-15, pour Zapier et Make ; `addon.public_api` est désormais actif par défaut (SF-20, lot 3.5) et sa documentation publique est en ligne sur `/biz/api`. Espace client disponible.  
> **Source de vérité** : Oui (API publique, flux de diffusion, espace client)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-27, sur `master` au commit `c9013640` (lecture du code, sans lancer l'application)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (`addon.public_api`)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-09_messagerie_whatsapp.md` (envoi de l'invitation)  
- `docs/atlas-immobilier/03_architecture/09_reference_api.md`  
- `docs/atlas-immobilier/03_architecture/08_securite_multi_agence.md`

## 1. En bref

Deux ouvertures distinctes :

- **API publique** (`/api/public/v1`) : l'agence lit ses dossiers et reçoit des webhooks avec une clé d'API. Réservée à l'option `addon.public_api`, active par défaut depuis SF-20 ; une agence peut la couper. La création de leads, les annonces, les rendez-vous et les autres événements sont décrits dans SF-20. Les flux XML de diffusion vers Mubawab et Avito passent par la même entrée mais ne dépendent pas de cette option.
- **Espace client** (`/espace-client/:token`) : le client final suit son dossier depuis un lien personnel, sans compte : messages, demandes de rendez-vous, documents, biens recommandés, questionnaires, consentements. Depuis l'ADR 0015, le lien est rattaché à la personne : il ouvre tous ses dossiers de l'agence, et un cotitulaire a son propre lien.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur d'agence | `ADMIN` | Crée les clés d'API et les webhooks, suit l'usage |
| Logiciel tiers de l'agence | clé d'API | Lit les dossiers, reçoit les webhooks |
| Portails Mubawab, Avito | aucun | Lisent le flux XML des annonces |
| Agent | `PRO` | Invite le client, répond, accepte ou refuse un rendez-vous, révoque le lien |
| Client final | lien (`X-Client-Token`) | Suit son dossier |

## 3. Exigences

### API publique

| ID | Exigence | État |
|---|---|---|
| EX-API-001 | L'administrateur crée, liste et révoque des clés d'API et voit leur usage. | Livré |
| EX-API-002 | Avec une clé valide, un logiciel tiers lit les dossiers de l'agence (liste et détail), et seulement ceux de l'agence. | Livré, soumis à `addon.public_api` |
| EX-API-003 | L'administrateur abonne des webhooks, suit leurs livraisons, les met en pause ou les supprime. | Livré, soumis à `addon.public_api` |
| EX-API-004 | Les flux XML Mubawab et Avito publient les annonces diffusables de l'agence. | Livré, hors option |
| EX-API-005 | Une agence sans `addon.public_api` reçoit 403 sur les dossiers et les webhooks. | Livré (test `EntitlementDefaultsTest`) |
| EX-API-006 | La documentation publique de l'API est publiée pour les développeurs des agences. | Livré : page `/biz/api` (`pages/vitrine/api-doc`), détaillée dans SF-20 (EX-API-016) |

### Espace client

| ID | Exigence | État |
|---|---|---|
| EX-ECL-001 | L'agent invite le client ; le lien part par WhatsApp, SMS ou e-mail et vaut 90 jours (`customer-portal.link-validity-days`). | Livré |
| EX-ECL-002 | L'agent révoque le lien à tout moment. | Livré |
| EX-ECL-003 | Le client et l'agent échangent des messages, marqués lus. | Livré |
| EX-ECL-004 | Le client demande un rendez-vous ou l'annule ; l'agent l'accepte ou le refuse. | Livré |
| EX-ECL-005 | Le client consulte les documents que l'agence lui partage. | Livré |
| EX-ECL-006 | Le client marque son intérêt pour un bien recommandé. | Livré |
| EX-ECL-007 | Le client répond aux questionnaires envoyés par l'agent. | Livré |
| EX-ECL-008 | Le client donne ou retire ses consentements (prospection, suivi). | Livré |
| EX-ECL-009 | Le lien est remis à une personne connue et ouvre tous ses dossiers de l'agence ; retirer l'accès coupe tous ses liens (ADR 0015). | Livré (`clientspace/ClientSpaceLinks.java`) |
| EX-ECL-010 | L'agent invite un cotitulaire du dossier avec son propre lien, et peut le lui retirer. | Livré (`POST` et `DELETE /api/v1/dossiers/{id}/client-space/co-holders/{contactId}/link`) |

## 4. Règles

| ID | Règle |
|---|---|
| R-API-01 | Une clé d'API appartient à une agence ; elle ne voit jamais les données d'une autre (isolation multi-agence, ADR 0003). |
| R-API-02 | Le flux de diffusion ne contient que les annonces publiées et diffusables. |
| R-ECL-01 | Le lien de l'espace client ouvre le dossier qui l'a émis et, quand la personne est connue de l'agence, ses autres dossiers dans cette agence (ADR 0015), jamais ceux d'une autre personne ; un lien expiré ou révoqué ne montre rien. |
| R-ECL-02 | L'espace client est sous `/api/v1/portal/**`, donc soumis aux limites par adresse IP du portail (SF-01, R-POR-07). |

## 5. API

| Méthode et chemin | Rôle | Usage |
|---|---|---|
| `GET /api/public/v1/dossiers`, `/dossiers/{id}` | clé d'API + `addon.public_api` | Lecture des dossiers |
| `POST /api/public/v1/webhooks/test` | clé d'API + `addon.public_api` | Test d'un webhook |
| `GET /api/public/v1/syndication/mubawab`, `/avito` | clé d'API | Flux XML |
| `/api/v1/developer/api-keys/**`, `/usage` | ADMIN, SUPER_ADMIN | Clés d'API et usage |
| `/api/v1/developer/webhooks/**` | ADMIN, SUPER_ADMIN + `addon.public_api` | Webhooks et livraisons |
| `/api/v1/dossiers/{id}/client-space/**` | ADMIN, PRO | Invitation, lien, cotitulaires, messages, rendez-vous, questionnaires |
| `/api/v1/portal/espace-client/**` | `X-Client-Token` | Côté client |

## 6. Questions ouvertes

- ~~À quel palier (ou à quel prix) l'API publique sera-t-elle ouverte ?~~ Réglé par SF-20 (EX-API-017) : `addon.public_api` est actif par défaut pour toutes les agences. Aucune question ouverte.

## 7. Évolution décidée le 2026-12-15

L'API publique passe de *Won't* à *Should* pour que les agences relient Atlas à Zapier et Make (CH-015). Au 2026-12-27, tout ce qui suit est fait sauf les applications Zapier et Make (SF-20). Ce qui manquait pour l'ouvrir, en plus d'EX-API-006 : la création de leads par l'API, des événements sur les leads, les rendez-vous et les annonces (aujourd'hui seulement `dossier.created`, `dossier.updated` et `dossier.status_changed`), des limites par clé, puis l'activation de `addon.public_api` par défaut et le retour d'« Accès API » sur la vitrine. Visée : février à début mars 2027, avec un risque de glisser juste après le lancement. Ces compléments sont spécifiés dans `SF-20_api_publique_zapier_make.md` (EX-API-007 à 017, EX-ZAP-001 à 006).
