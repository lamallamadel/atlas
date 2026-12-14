# SF-13 Marque blanche : l'agence à son nom devant ses clients

> **Type** : AS-IS partiel + TO-BE  
> **Statut** : Partiel. Le logo et la présentation de l'agence sont livrés (lot 4) ; couleurs et domaine propre ont leur écran (Paramètres → Informations) ; certificat à la demande et expéditeur d'e-mail de l'agence restent à faire. **Décision produit du 2026-12-14 : marque blanche complète au lancement, logo, couleurs et domaine propre à l'agence** (« Tout, avec domaine »).  
> **Source de vérité** : Oui (ce que l'agence peut personnaliser)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `ab3cf33`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-01_portail_public.md` (page agence du portail)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (paliers)

## 1. En bref

Aujourd'hui, une agence met son logo et ses coordonnées : ils apparaissent sur sa page du portail (`/agences/<nom>-<clé>`), sur la fiche imprimable d'un bien, sur ses courriers et dans l'en-tête de ses e-mails. Les couleurs restent celles d'Atlas. Le serveur sait aussi stocker des couleurs, une feuille de style, un domaine propre avec certificat et un expéditeur d'e-mail, mais seul le super-admin y accède par l'API, et aucun écran de l'application ne s'en sert.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur d'agence | `ADMIN` | Charge le logo, renseigne l'identité de l'agence, déclare un domaine |
| Équipe Atlas | `SUPER_ADMIN` | Règle couleurs, feuille de style, certificat |
| Client final | aucun | Voit l'agence, pas Atlas, sur les documents et la page agence |

## 3. Exigences

| ID | Exigence | État |
|---|---|---|
| EX-MB-001 | L'agence charge son logo et son identité ; le logo apparaît sur sa page du portail. | Livré |
| EX-MB-002 | La fiche imprimable d'un bien et les courriers portent l'en-tête de l'agence. | Livré |
| EX-MB-003 | Les e-mails envoyés au nom de l'agence utilisent sa mise en page (logo, coordonnées). | Livré |
| EX-MB-004 | L'application et le portail prennent les couleurs de l'agence. | Livré : couleur principale et couleur d'accent dans Paramètres → Informations (`organization.brand_color`, `accent_color`, migration V194), appliquées à l'application en thème clair et à la page de l'agence du portail. Une couleur qui offre moins de 4,5:1 sous un texte blanc est refusée |
| EX-MB-005 | L'agence sert son espace sur son propre domaine, avec certificat. | Livré côté application : l'administrateur ajoute son domaine, voit les enregistrements CNAME et TXT, vérifie ; un domaine vérifié ouvre la page de l'agence (`GET /api/v1/portal/domaines/{host}`). Reste côté serveur web : émettre le certificat à la demande, en demandant d'abord `GET /api/v1/portal/domaines/tls?domain=` (200 = domaine vérifié) |
| EX-MB-006 | Les e-mails partent d'une adresse de l'agence. | Champ stocké (`email_from_*`), envoi à vérifier |
| EX-MB-007 | L'administrateur d'agence règle lui-même sa marque blanche depuis l'application. | Livré : logo, couleurs (administrateur et managers) et domaine propre (administrateur) dans Paramètres → Informations |

## 4. Règles

| ID | Règle |
|---|---|
| R-MB-01 | Un domaine propre n'appartient qu'à une agence (contrainte d'unicité `uk_white_label_custom_domain`). |
| R-MB-02 | Un domaine n'est servi qu'après vérification (`POST /api/v1/custom-domains/{domain}/verify`). |
| R-MB-03 | Les mentions légales d'Atlas restent visibles là où la loi les exige, même en marque blanche. *(à confirmer avec le juriste)* |

## 5. API

| Méthode et chemin | Rôle | Usage |
|---|---|---|
| `/api/v1/organization-settings/{orgId}/branding` | ADMIN (écriture), SUPER_ADMIN | Identité et logo de l'agence |
| `/api/v1/agency/branding`, `/identity/logo` | ADMIN, PRO, MANAGER, SUPER_ADMIN | Lecture de la marque |
| `/api/v1/admin/white-label/{orgId}/**` | SUPER_ADMIN | Couleurs, feuille de style, fonctions, certificat |
| `/api/v1/custom-domains/{domain}` (+ `/verify`) | ADMIN | Domaine propre |

## 6. Décisions et questions ouvertes

- **Décidé le 2026-12-14** : au lancement, logo, couleurs et domaine propre. EX-MB-004, 005 et 007 entrent dans le périmètre de lancement (priorité Should, validée le 2026-12-14) ; EX-MB-006 (expéditeur d'e-mail de l'agence) suit le domaine.
- Reste à faire : écran d'administration de la marque pour l'agence, application des couleurs à l'application et au portail, procédure de domaine (enregistrement DNS chez l'agence, vérification, certificat), test de bout en bout.
- Ouvert : la marque blanche est-elle incluse dans tous les paliers (comme les autres fonctions, SF-08) ? Les mentions légales d'Atlas restent-elles visibles (R-MB-03, avec le juriste) ?
