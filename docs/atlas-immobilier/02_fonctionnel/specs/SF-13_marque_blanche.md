# SF-13 Marque blanche : l'agence à son nom devant ses clients

> **Type** : AS-IS  
> **Statut** : Fait dans le code, domaine propre éteint tant que le serveur n'est pas réglé. Logo, présentation, couleurs, domaine propre avec certificat et expéditeur d'e-mail de l'agence sont livrés (Paramètres → Informations). Le domaine propre s'ouvre quand le domaine d'Atlas est choisi et réglé (§ 7). **Décision produit du 2026-12-14 : marque blanche complète au lancement, logo, couleurs et domaine propre à l'agence** (« Tout, avec domaine »).  
> **Source de vérité** : Oui (ce que l'agence peut personnaliser)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur `master` au commit `47c49a2` (branche `feat/sf13-marque-blanche`)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-01_portail_public.md` (page agence du portail)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (paliers)

## 1. En bref

Une agence met son logo, ses coordonnées et ses couleurs : ils apparaissent sur sa page du portail (`/agences/<nom>-<clé>`), dans l'application, sur la fiche imprimable d'un bien, sur ses courriers et dans l'en-tête de ses e-mails. L'administrateur ajoute aussi son propre domaine (par exemple `immo.mon-agence.ma`) : après la vérification DNS, Atlas fait émettre le certificat et le domaine s'ouvre en https sur la page de l'agence. Enfin, il relie le serveur d'envoi de sa messagerie : les e-mails aux clients partent de l'adresse de l'agence.

Le domaine propre reste fermé tant que le domaine d'Atlas n'est pas choisi : l'écran le dit et ne propose pas l'ajout.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur d'agence | `ADMIN` | Charge le logo, renseigne l'identité de l'agence, déclare un domaine, relie le serveur d'e-mail de l'agence |
| Équipe Atlas | `SUPER_ADMIN`, serveur | Règle la cible du CNAME et le fournisseur des certificats (§ 7) ; feuille de style par l'API |
| Client final | aucun | Voit l'agence, pas Atlas, sur les documents et la page agence |

## 3. Exigences

| ID | Exigence | État |
|---|---|---|
| EX-MB-001 | L'agence charge son logo et son identité ; le logo apparaît sur sa page du portail. | Livré |
| EX-MB-002 | La fiche imprimable d'un bien et les courriers portent l'en-tête de l'agence. | Livré |
| EX-MB-003 | Les e-mails envoyés au nom de l'agence utilisent sa mise en page (logo, coordonnées). | Livré |
| EX-MB-004 | L'application et le portail prennent les couleurs de l'agence. | Livré : couleur principale et couleur d'accent dans Paramètres → Informations (`organization.brand_color`, `accent_color`, migration V198), appliquées à l'application en thème clair et à la page de l'agence du portail. Une couleur qui offre moins de 4,5:1 sous un texte blanc est refusée |
| EX-MB-005 | L'agence sert son espace sur son propre domaine, avec certificat. | Livré, éteint par défaut : l'administrateur ajoute son domaine, voit les enregistrements CNAME et TXT, vérifie ; un domaine vérifié ouvre la page de l'agence (`GET /api/v1/portal/domaines/{host}`). Atlas le déclare chez le fournisseur des certificats (Cloudflare for SaaS) ou laisse le serveur web l'émettre à la demande (`GET /api/v1/portal/domaines/tls?domain=`), puis le voit s'ouvrir en https avant de l'afficher « Actif en https » (`branding/DomainCertificates`, toutes les 15 minutes ; un domaine actif est revu chaque jour). Réglages : § 7 |
| EX-MB-006 | Les e-mails partent d'une adresse de l'agence. | Livré : carte « Expéditeur des e-mails » (administrateur) ; nom affiché, adresse d'expédition, adresse de réponse, serveur d'envoi de la messagerie de l'agence (port 587 STARTTLS ou 465 SSL), identifiant et mot de passe chiffré, jamais réaffiché ; « Envoyer un essai » envoie tout de suite un e-mail à l'administrateur et affiche la réponse du serveur. Les e-mails clients partent de cette adresse ; sans expéditeur, aucun e-mail client ne part (`/api/v1/agency/email-sender`) |
| EX-MB-007 | L'administrateur d'agence règle lui-même sa marque blanche depuis l'application. | Livré : logo, couleurs (administrateur et managers), domaine propre et expéditeur des e-mails (administrateur) dans Paramètres → Informations |

## 4. Règles

| ID | Règle |
|---|---|
| R-MB-01 | Un domaine propre n'appartient qu'à une agence (contrainte d'unicité `uk_white_label_custom_domain`). |
| R-MB-02 | Un domaine n'est servi qu'après vérification (`POST /api/v1/custom-domains/{domain}/verify`). |
| R-MB-04 | Un domaine n'est déclaré « actif » qu'une fois ouvert en https avec un certificat valide, vu par Atlas ; s'il ne répond plus en https ou si son certificat a expiré, il repasse « certificat en attente ». |
| R-MB-05 | Le serveur d'e-mail d'une agence ne vise jamais le réseau interne d'Atlas, et seulement les ports 25, 465, 587 et 2525 ; le mot de passe n'est jamais renvoyé. |
| R-MB-03 | Les mentions légales d'Atlas restent visibles là où la loi les exige, même en marque blanche. *(à confirmer avec le juriste)* |

## 5. API

| Méthode et chemin | Rôle | Usage |
|---|---|---|
| `/api/v1/organization-settings/{orgId}/branding` | ADMIN (écriture), SUPER_ADMIN | Identité et logo de l'agence |
| `/api/v1/agency/branding`, `/identity/logo` | ADMIN, PRO, MANAGER, SUPER_ADMIN | Lecture de la marque |
| `/api/v1/admin/white-label/{orgId}/**` | SUPER_ADMIN | Couleurs, feuille de style, fonctions, certificat |
| `/api/v1/custom-domains`, `/{domain}` (+ `/verify`) | ADMIN | Domaine propre |
| `GET /api/v1/custom-domains/availability` | ADMIN | Domaine propre ouvert sur Atlas, cible du CNAME, certificats réglés |
| `/api/v1/portal/domaines/{host}`, `/tls?domain=` | public | Page servie sur le domaine ; question du serveur web avant un certificat |
| `/api/v1/agency/email-sender` (GET, PUT, DELETE, `POST /test`) | ADMIN | Expéditeur des e-mails de l'agence |

## 6. Décisions et questions ouvertes

- **Décidé le 2026-12-14** : au lancement, logo, couleurs et domaine propre. EX-MB-004, 005 et 007 entrent dans le périmètre de lancement (priorité Should, validée le 2026-12-14) ; EX-MB-006 (expéditeur d'e-mail de l'agence) suit le domaine.
- **Décidé le 2026-12-14 (SF-08)** : la marque blanche reste active dans tous les paliers.
- **Fait le 2026-12-28** : certificat du domaine (Cloudflare for SaaS ou serveur web, au choix du réglage), expéditeur des e-mails de l'agence par son propre serveur d'envoi, test de bout en bout (`CustomDomainCertificateBackendE2ETest`, `AgencySenderBackendE2ETest`).
- Ouvert : les mentions légales d'Atlas restent-elles visibles (R-MB-03, avec le juriste) ?
- Limite connue : Microsoft a annoncé la fin de l'envoi par identifiant et mot de passe sur Microsoft 365 ; une agence sous Microsoft 365 passera par l'envoi de SF-17 (connexion Outlook). Google Workspace demande un mot de passe d'application.

## 7. Mise en service (hors code)

Rien ne s'ouvre sans ces réglages sur le serveur (fichier `.env` de `infra/`) :

1. `ATLAS_CUSTOM_DOMAINS_CNAME_TARGET` : le nom, sur le domaine d'Atlas, que les agences visent par leur CNAME (par exemple `domaines.<domaine d'Atlas>`). Vide : la carte dit que le domaine propre n'est pas encore ouvert.
2. `ATLAS_CUSTOM_DOMAINS_TLS_PROVIDER` :
   - `cloudflare` (conseillé avec l'installation actuelle derrière Cloudflare) : activer Cloudflare for SaaS sur la zone d'Atlas, créer l'enregistrement de la cible ci-dessus (proxifié) et le déclarer comme origine de repli (*fallback origin*) ; puis `ATLAS_CLOUDFLARE_ZONE_ID` et `ATLAS_CLOUDFLARE_API_TOKEN` (jeton limité à la zone, permission « SSL and Certificates : Edit »).
   - `on-demand` : un serveur web devant Nginx (Caddy avec `on_demand_tls`, `ask` vers `/api/v1/portal/domaines/tls`) émet les certificats ; la cible du CNAME ne passe alors pas par le proxy de Cloudflare.
   - `none` (défaut) : aucun certificat, un domaine vérifié reste « certificat en attente ».
3. Expéditeur des e-mails : rien à régler côté Atlas ; chaque agence relie son serveur d'envoi dans Paramètres → Informations.
