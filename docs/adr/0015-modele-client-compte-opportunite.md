# ADR 0015 — Client, compte et opportunité : le dossier devient une enveloppe

- Statut : **accepté** le 2026-12-26
- Date : 2026-12-26
- Décideur : Adel
- Origine : modèle de données défini par Adel le 2026-12-26 et audit du schéma à la version V224
- Complète l'ADR 0004 (statut du dossier) et l'ADR 0005 (le bien reste commun au propriétaire et aux agences mandatées)

## Contexte

Le dossier porte aujourd'hui à la fois la personne, l'affaire et son suivi :

- l'identité du client est écrite dans `dossier` (`lead_name`, `lead_phone`, `lead_email`) et dans `partie_prenante`, propre à chaque dossier : une personne avec deux dossiers a deux fiches et deux jeux de consentements ;
- supprimer un dossier efface les lignes de 18 tables, dont `consentement` et `signature_request`, et laisse un `dossier_id` sans parent dans 20 autres, dont `fee_invoice_request` ;
- rien ne représente ce que l'agence gère après la conclusion. La gestion locative (V1.5) en a besoin : l'affaire est conclue, la relation dure des années ;
- la base n'empêche pas de rattacher une ligne d'une agence au dossier d'une autre ; seul le code Java le fait.

## Options

### Option A — Garder le dossier au centre
- Avantages : aucun travail.
- Inconvénients : doublons de personnes, consentements dispersés, pas de place pour la gestion locative.

### Option B — Ajouter seulement un contact
- Avantages : règle les doublons et les consentements à moindre coût.
- Inconvénients : facture, espace client et gestion locative restent liés à une affaire terminée.

### Option C — Séparer personne, client, affaire et compte
- Avantages : chaque objet a sa propre durée de vie ; la gestion locative s'ajoute sans refonte.
- Inconvénients : le plus gros chantier, qui touche le serveur, les écrans et les API.

## Décision

Option C. Adel a confirmé tous les points de cette section le 2026-12-26.

### Les objets

| Objet | Question | Durée |
|---|---|---|
| `campaign` | D'où vient ce lead ? | la campagne |
| `lead` | Qui s'est manifesté, et pour quoi ? | jusqu'à Qualifié ou perdu |
| `contact` | Qui est cette personne ? | permanente |
| `societe` | Quelle entreprise (raison sociale, ICE, RC) ? | permanente |
| `customer` (client) | Avec qui l'agence est-elle en relation ? | permanente |
| `opportunity` | Quelle affaire essaie-t-on de conclure ? | jusqu'à gagné ou perdu |
| `account` (compte) | Que gère l'agence pour ce client ? | de l'ouverture à la clôture |
| bien | De quel logement ou terrain s'agit-il ? | permanente |
| `dossier` | Où se fait le travail ? | celle de l'affaire |

**Client et compte sont deux choses différentes.** M. Alami est un client ; « vente villa » (clos) et « gestion appartement Maârif » (actif) sont deux de ses comptes.

### Les liens

- `campaign` 1 – 0..n `lead` : un lead par campagne, une personne peut donc être lead plusieurs fois. `lead.campaign_id` est facultatif : un appel, un WhatsApp ou une demande du portail n'ont pas de campagne ; la source reste sur le lead.
- `lead.contact_id` : rempli dès que la personne est connue.
- `contact` n – n `campaign`, par `campaign_contact`.
- `contact` n – n `opportunity`, par `contact_opportunity`, qui porte le rôle (acheteur, vendeur, co-acheteur, propriétaire, notaire, banque…). L'historique des rôles est dans `partie_prenante`.
- `contact.societe_id` : une seule société par contact pour commencer.
- `customer` n – n `contact`, par `customer_contact`, avec un rôle : titulaire, cotitulaire, représentant. Un couple forme un seul client. `customer.societe_id` pour une société cliente. Un contact atteint ses comptes par le client.
- `customer` 1 – n `account`.
- `opportunity` 1 – 0..n `account` : une location gérée ouvre le compte du bailleur et celui du locataire ; une vente à honoraires partagés, celui du vendeur et celui de l'acheteur. Aucun compte tant que rien n'est conclu.
- `account` porte `customer_id`, `opportunity_id`, le bien, un type (vente, achat, gestion, location) et un état.

### La conversion se fait en deux temps

1. **À Qualifié** : le lead donne un contact et une opportunité.
2. **À la conclusion** (affaire gagnée ou mandat signé) : le compte s'ouvre, et le client est créé s'il n'existe pas.

Ceci remplace la règle du même jour qui ouvrait le compte à Qualifié : il n'y a alors rien à gérer, et chaque affaire perdue laisserait un compte vide.

Une personne ou un client déjà connu est proposé à l'agent, jamais fusionné automatiquement : un couple partage souvent un téléphone.

### Le cycle de vie du compte

| État | Sens | Passe à |
|---|---|---|
| Ouvert | signé, pas commencé | Actif, Clos |
| Actif | en cours | Suspendu, Clos |
| Suspendu | litige ou impayé | Actif, Clos |
| Clos | terminé, avec date et motif | aucun |

Un compte de vente se clôt une fois les honoraires réglés. Le client n'a pas d'état enregistré : il est actif s'il a au moins un compte non clos.

### Le dossier

- Enveloppe commune aux modules : type obligatoire, statut, workflow, agent. Aucune donnée de personne ni de bien.
- Il s'ouvre dès l'arrivée du lead : messages, tâches et rendez-vous s'y attachent avant la qualification. Il porte `lead_id` ; la conversion garde le même dossier et remplit `opportunity_id`.
- Un seul dossier par opportunité. Le statut reste sur le dossier seul, selon l'ADR 0004 : ni le lead ni l'opportunité n'ont le leur.

### Le mandat et le bien

- Le mandat est une opportunité ; le propriétaire y est un contact avec le rôle propriétaire. `mandate` garde les termes signés.
- Une demande de la bourse ne devient une opportunité qu'à la signature : avant, `mandate_request` et `mandate_proposal` suffisent.
- **Le bien appartient à ses propriétaires, jamais à l'agence.** Il peut en avoir plusieurs, chacun avec son pourcentage. L'agence n'a sur lui que les droits de son mandat.
- `bien_proprietaire` porte le bien, le propriétaire, sa quote-part et ses dates de début et de fin : après une vente, les anciens propriétaires restent dans l'historique. Le total des parts en cours ne dépasse pas 100 %.
- Le bien n'a pas d'`org_id` d'agence. Une colonne à part garde seulement qui a saisi la fiche, sans donner de droit de propriété.
- Avec un mandat Atlas, une agence lit le bien par ce mandat, comme les autres objets partagés de l'ADR 0005. À la fin du mandat, elle garde son annonce et le mandat signé, mais n'a plus accès à la fiche du bien.
- Les contacts restent propres à chaque agence. Chacune relie son contact à la ligne `bien_proprietaire` correspondante, sur l'opportunité mandat : la quote-part n'est écrite qu'une fois, même avec trois agences.
- Un propriétaire sans espace Atlas a aussi sa ligne `bien_proprietaire`. Si deux agences saisissent chacune le bien d'un tel propriétaire, il y a deux fiches : Atlas ne le signale à aucune des deux, pour ne pas révéler le mandat de l'autre. Le propriétaire les réunit s'il ouvre son espace.

### Le bien confié hors d'Atlas, propriétaire anonyme

Cas courant : le propriétaire confie son bien de vive voix, n'utilise pas Atlas et veut rester anonyme. L'agence doit pouvoir travailler sans mandat Atlas et sans le nommer.

- L'agence saisit le bien elle-même. L'opportunité mandat indique comment il a été confié : mandat Atlas, mandat papier ou accord verbal.
- La fiche n'est visible que de cette agence. L'avoir saisie donne le droit de la gérer, pas la propriété. L'agence la garde tant que le bien n'est pas rattaché à l'espace d'un propriétaire.
- Le nom et la quote-part sont facultatifs. La ligne `bien_proprietaire` peut exister sans identité. L'écran de l'agence affiche alors « Confié à l'agence · suivi par <agent> », sans alerte ni champ vide. Le portail, la fiche imprimée et les messages aux acheteurs ne parlent pas du propriétaire, que son nom soit connu ou non.
- Si l'agence enregistre quand même le contact, elle peut le marquer confidentiel : seuls l'agent qui l'a saisi, les managers et l'administrateur voient son nom. Il est exclu des exports, de l'API publique, de l'assistant et de MCP.
- Atlas n'envoie rien à ce propriétaire : ni invitation, ni message, ni espace client.
- L'anonymat s'arrête aux documents qui exigent un nom : le compromis garde « [à compléter] » pour le vendeur, et une facture d'honoraires à son nom demande son identité. Si seul l'acheteur paie, seul le compte de l'acheteur s'ouvre.

### Consentement, facture et espace client

- `consentement` se rattache au contact et garde le lead où il a été donné. Avant la qualification, il n'y a parfois pas de contact : `contact_id` ou `lead_id` est obligatoire, et la conversion remplit `contact_id`.
- Factures d'honoraires sur le compte. `dossier_id` devient facultatif : des honoraires de gestion mensuels n'ont pas de dossier. `billing_party` reste la copie figée du jour de la facture.
- Espace client : accès par contact, pour servir avant la conclusion et pouvoir couper un cotitulaire sans l'autre. Il montre les dossiers en cours et les comptes.

### Règles de base de données

- Chaque nouvelle table d'agence porte `org_id`, le filtre `orgIdFilter` et des clés étrangères composées `(org_id, id)`, dès sa création. Exception : le bien et `bien_proprietaire`, partagés entre organisations, sont lus seulement par un service dédié qui vérifie le mandat, la saisie par l'agence ou la propriété, et inscrits dans `UnfilteredEntities`.
- Un contact, un client ou un compte lié à une facture, un consentement ou un contrat s'archive ; la base refuse sa suppression.

## Hors périmètre

Gestion locative (V1.5) : le contrat de gestion est le détail du compte du bailleur (fait, V235) ; le bail reliera ce compte à celui du locataire et portera loyers, quittances et incidents. Cet ADR leur réserve la place sans les créer.

## Conséquences

- Migration par étapes : ajouter les tables, recopier, basculer le code, puis retirer `lead_*` et `partie_prenante`. Les API v1, v2 et publique gardent leurs réponses pendant la bascule.
- Phase 1, avant le lancement : tables, dossier enveloppe, conversion, comptes et clients, imports, écrans Leads, Contacts et Convertir. Phase 2 : campagnes, autres écrans, retrait des anciennes colonnes.
- Décision d'Adel, le 2026-12-26 : `dossier_id` facultatif sur les consentements et les factures attend la gestion locative (V1.5), rien ne s'en sert avant. Fait ensuite à sa demande (V233) : un accord ou un refus se note sur la fiche contact et reste quand le dossier est supprimé ; un compte de gestion se facture au mois, sans dossier. Le montant est saisi chaque mois : le contrat de gestion (V235, juste après) prépare ensuite la demande de chaque mois : pourcentage d'un loyer saisi, ou forfait. Un message sortant et le lien de confirmation du client demandent toujours un dossier. Le retrait de `lead_*` et de `partie_prenante` se fait dans une PR séparée, après la fusion de la phase 2 (#222).
- Décision d'Adel, le 2026-12-26 : le contact garde les informations d'une personne, `partie_prenante` garde l'historique de son rôle dans une affaire (contact, rôle, début, fin). Elle n'est donc pas supprimée, mais ne porte plus ni nom ni coordonnées. Une personne ajoutée à un dossier devient un contact tout de suite, même avant Qualifié ; le lead lui-même attend Qualifié.
- Ampleur mesurée dans le code au commit `ebd2ccfc`, modifications en cours comprises : 227 fichiers Java, 82 fichiers d'écran et 198 fichiers de tests citent un objet qui change (identité du client, consentement, espace client, honoraires, bien, mandat, « mes dossiers »). C'est un plafond : tous ne seront pas modifiés.
- Effort réestimé le 2026-12-26 : 12 à 25 heures de travail de Claude Code, tests et CI compris, en huit lots, dont 9 à 18 heures avant le lancement. La relecture et les décisions d'Adel s'y ajoutent. Remplace l'estimation de 35 à 51 jours.
- `DossierScope` (« mes dossiers ») doit être étendu aux contacts, clients, opportunités et comptes : sinon un agent restreint verrait ceux des autres.
- Les variables d'apprentissage (ADR 0006) lisent le dossier ; à vérifier au moment de la bascule.
- Le rôle d'un contact n'est écrit que dans `partie_prenante` (V236) ; `contact_opportunity` garde la personne principale et les propriétaires du bien.
- Décision d'Adel, le 2026-12-27 : « supprimer » un dossier l'archive (V237). Il disparaît des écrans avec son contenu, rien n'est effacé, l'administrateur peut le restaurer.

## Reste à trancher

Ce qui glisse, s'il le faut, pour faire la phase 1 avant le lancement.

## Références

ADR 0003, 0004, 0005, 0006 ; `docs/atlas-immobilier/02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md`, `SF-18_import_contacts.md`, `SF-25_comptabilite_agence.md`, `SF-31_qualite_des_donnees.md`
