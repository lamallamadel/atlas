# SF-33 Agents IA : l'agence confie quatre tâches répétitives à Atlas, valide ce qui part et garde ses frontières

> **Type** : AS-IS (lot A0, assistant du portail sans IA) + TO-BE (lots 0 à 8)  
> **Statut** : Brouillon. Assistant du portail sans IA fait le 2026-12-30 (PR 295) et complété le 2026-12-31 (PR 303) ; passage de main écrit par le serveur fait le 2026-12-31 (lot 0, PR 311) ; écran Agents IA fait le 2026-12-31 et le 2027-01-01 (lot 1 : clés de module, états, lecture, allumage, écran des cartes, menu, puis page de réglages, essai de l'assistant du portail et historique) ; assistant du portail agence par agence commencé le 2027-01-01 (lot 2, première demande de fusion : interrupteur de l'agence pour les passages de main, plafond du jour, recherche bornée par le serveur) ; diffusion des annonces faite le 2027-01-01 (lot 3 : contrôle sans IA à chaque écriture d'une annonce publiée, alertes, onglet « Alertes » de la fiche, ignorer avec un motif, puis contrôle de nuit, liste des alertes de l'agence, notification d'une alerte grave, « Dépublier », chiffres de la carte, module ouvert) ; estimation du bien commencée le 2027-01-01 (lot 4, première demande de fusion : calcul sans IA à partir des annonces comparables, règles de correction versionnées, fiabilité, comparables des autres annonceurs réduits par le serveur, routes, onglet « Estimation » de la fiche d'annonce, chiffres de la carte) ; tout le reste est à faire. Rédigé à partir de la spécification « Écran Agents d'Atlas » du 2026-12-30 et de sa revue du 2026-12-31.  
> **Source de vérité** : Oui (assistant du portail, suivi des leads, estimation du bien, diffusion des annonces, écran Agents IA, volet plateforme)  
> **Responsable** : Adel  
> **Dernière vérification** : 2027-01-01, commit `dfdd9b5`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/00_nomenclature_codes.md` (codes ; ceux du § 6 sont à y ajouter)  
- `docs/atlas-immobilier/02_fonctionnel/02_regles_metier.md` (R-IA-01 à 12, R-POR-01 à 08)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-01_portail_public.md` (recherche, contact, signalement, carte des prix)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-05_publication_annonces.md` (qualité, flux)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (modules, forfaits, quotas)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-09_messagerie_whatsapp.md` (fenêtre de 24 h, modèles)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-13_marque_blanche.md` (domaine propre, couleurs)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-26_console_plateforme.md` (journal, accès support, modérateur)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-27_amelioration_ia.md` (accord de l'agence, journal des appels, file de l'IA)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-31_qualite_des_donnees.md` (doublons)  
- `frontend/design-system-source/agents-ia.html` (maquette cliquable ; une vue s'écrit `#écran/état/rôle`)  
- `docs/atlas-immobilier/05_roadmap/06_plan_sf33_agents_ia.md` (plan d'implémentation, décisions techniques T-AGT-01 à 08)

## 1. En bref

Une agence perd du temps sur quatre tâches qui se répètent : répondre aux premières questions d'un visiteur, relancer un lead qui ne répond plus, chiffrer un bien avant un rendez-vous de mandat, vérifier que ses annonces partent bien vers les portails. Atlas les prend en charge par quatre agents IA. Chacun prépare, un membre de l'agence valide : rien ne part vers un client et rien ne change une annonce sans un clic (R-IA-01). Chaque agent marche d'abord sans IA générative (D-AGT-01).

Dans ce document, « agent IA » désigne toujours le logiciel. « Agent » seul reste le commercial de l'agence (rôle `AGENT`).

| Lot | Contenu | État | Charge (jours) |
|---|---|---|---|
| A0 | Assistant du portail sans IA : fenêtre, recherche guidée, réponses tirées de la fiche, saisie libre lue par mots-clés, passage de main, modes `ATLAS` et `AGENCY` | Fait le 2026-12-30 et le 2026-12-31 ; interrupteur unique pour tout le serveur, éteint par défaut | — |
| 0 | Cette spécification, codes, passage de main reconstruit par le serveur | Fait le 2026-12-31 (PR 310 : documents et maquette ; PR 311 : passage de main) | 2 à 3 |
| 1 | Écran Agents IA : cartes, états, quotas, aperçu | Fait le 2026-12-31 (PR 313 : clés de module, états, lecture et allumage, écran des cartes, consommation, menu) et le 2027-01-01 (seconde demande de fusion : page de réglages, essai de l'assistant du portail, historique, parcours 51). Les chiffres et le « à traiter » de chaque carte arrivent avec le lot de leur agent IA ; l'essai des trois autres agents IA aussi | 4 à 6 |
| 2 | Assistant du portail, suite sans IA : interrupteur par agence, plafond, accueil, accord nominatif, doublons, parcours Playwright | En cours. Première demande de fusion le 2027-01-01 : interrupteur de l'agence pour les passages de main (`ASSISTANT_OFF`), plafond du jour par agence et pour le portail commun, recherche bornée par le serveur, réglage du plafond à l'écran, deux chiffres de la carte. Deuxième demande, en deux parties le 2027-01-01 : assistant sur l'accueil et en-tête qui dit qui parle, puis « Être recontacté(e) » à chaque étape et accord qui nomme l'annonceur, avec sa version dans la preuve. Troisième partie le 2027-01-01 : une seconde demande du même visiteur sur la même annonce complète son dossier ouvert. Quatrième partie le 2027-01-01 : badge « Vérifié Atlas » cité seulement pour l'annonce qui le porte, rappel « Ne payez rien avant d'avoir visité le bien. », signalement depuis la conversation, reçu dans la file du modérateur avec son origine. Cinquième partie le 2027-01-01 : langues du réglage (l'agence retire l'arabe de son domaine, le français reste), textes arabes de la fenêtre relus pour la cohérence et phrase « cette conversation » corrigée, parcours 52 du visiteur en français et en arabe, axe à 390 px de droite à gauche. Reste la relecture de l'arabe par un locuteur natif ([fiche de relecture](SF-33_relecture_arabe.md)) | 5 à 8 |
| 3 | Diffusion : contrôle de qualité, surveillance des flux, alertes | Fait le 2027-01-01, en deux demandes de fusion. Première : table `listing_alert`, contrôle sans IA après chaque écriture d'une annonce publiée (photos, champs vides des flux de l'agence, doublon dans l'agence, prix hors de la fourchette du quartier), routes de lecture et d'ignorance, onglet « Alertes » de la fiche d'annonce, parcours 54. Seconde : contrôle de nuit (`FEED_STALE`, `SOLD_STILL_PUBLISHED`, `NO_REQUEST_30D`, prix des voisines), liste des alertes dans « Mes annonces » avec la dernière lecture de chaque flux, notification « Alerte de diffusion grave », bouton « Dépublier », chiffres de la carte « Diffusion des annonces », clé `module.agent.syndication` ouverte, parcours 55. Reste hors du lot : le seuil de prix (D-AGT-17) | 5 à 8 |
| 4 | Estimation : calcul, masquage, fiabilité, PDF | Fait le 2027-01-01, en deux demandes de fusion ; `module.agent.valuation` reste coupé par défaut jusqu'à la troisième demande du lot 4.3 (D-AGT-21 arrêtée le 2027-01-01 : les pourcentages de la version 1). Première demande : table `valuation`, calcul sans IA (annonces publiées de même type et de même transaction, une par bien, du quartier ou de la ville, de 12 mois au plus), corrections de surface, d'étage et d'état par des règles fixes en version 1, fiabilité, comparables d'un autre annonceur réduits au quartier, à la surface et au prix au m² dans la réponse et dans la base, routes de lecture et de calcul, onglet « Estimation » de la fiche d'annonce, bloc « Calcul » des réglages, deux chiffres de la carte, parcours 56. Seconde demande : argumentaire gardé avec l'estimation, texte d'Atlas par défaut, texte d'un modèle par la fonction `ESTIMATE` quand l'agence a allumé l'IA de l'agent, écarté s'il cite un nombre absent du calcul, un autre annonceur, un portail, un lien ou un contact (EX-AGT-087) ; avis de valeur en PDF fabriqué dans le navigateur (T-AGT-01), aux couleurs de l'agence, sans autre annonceur (EX-AGT-088) ; table `valuation_pdf` et troisième chiffre de la carte ; repère de prix du particulier vérifié (EX-AGT-090). Reste hors du lot : l'ouverture de `module.agent.valuation`, les pourcentages des corrections (D-AGT-21), l'interrupteur « Utiliser l'IA » de l'écran (EX-AGT-023, lot 7) | 6 à 9 |
| 4.3 | Estimation : cas du particulier et ouverture du module | Deuxième demande faite le 2027-01-01 (estimation du bien d'une demande de mandat, reprise de la fourchette dans la proposition, mention lue par le particulier : EX-AGT-091, 092, 093, 095, R-AGT-30, CA-AGT-066 à 068, T-AGT-07, parcours 57). Première demande faite le 2027-01-01 (une seule lecture des annonces comparables pour l'estimation, le repère de prix du particulier et l'alerte de prix : EX-AGT-094 et 096, R-AGT-29, CA-AGT-069 et 070, T-AGT-08). Préparé le 2027-01-01 : exigences EX-AGT-091 à 099, règles R-AGT-29 à 31, EX-AGT-128, critères CA-AGT-066 à 075, T-AGT-07 et 08. Décisions arrêtées le 2027-01-01 : D-AGT-13, 21, 22, 23, 24, 25, et D-AGT-09 et 14 pour l'estimation. Reste la troisième demande, l'ouverture ; T-AGT-01 reste à confirmer avant l'ouverture | 3,5 à 5,5 |
| 5 | Suivi des leads : plan, validation, arrêts, « stop » | À faire ; attend l'approbation des modèles par Meta | 8 à 12 |
| 6 | Volet plateforme : portail commun, neutralité, journal | À faire | 3 à 5 |
| 7 | IA sur le portail commun, puis sur le domaine de l'agence ; jeu d'essai | À faire ; attend la CNDP, l'annexe IA et un essai avec une clé européenne | 8 à 12 |
| 8 | Titres et descriptions par portail | À faire | 5 à 8 |

Les charges sont celles de la revue du 2026-12-31, soit 46 à 71 jours pour les lots 0 à 8 ; ce sont des estimations, à reprendre au découpage de chaque lot. Les lots 3 et 4 n'attendent personne. Les démarches externes doivent partir avant le lot 0 : dépôt des modèles WhatsApp chez Meta (lot 5) ; déclaration à la CNDP, puis demande de transfert, annexe IA et texte d'accord relus par l'avocat (lot 7) ; relecture de l'arabe par un locuteur natif (lot 2).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Visiteur | Aucun compte | Converse avec l'assistant du portail, demande à être recontacté, reçoit les messages de suivi, les arrête par « stop » |
| Particulier | `OWNER` | Reçoit les visiteurs transmis sur ses annonces. Aucun agent IA, aucune IA générative |
| Agent | `AGENT` (`PRO`) | Lit les passages de main, valide les plans de suivi, demande une estimation, traite les alertes, dans la limite de « mes dossiers » |
| Manager | `MANAGER` | Fait de même pour l'équipe ; lit l'écran Agents IA et lance l'aperçu |
| Administrateur | `ADMIN` | Allume, éteint et règle chaque agent IA ; voit la consommation |
| Comptable | `ACCOUNTANT` | Rien |
| Équipe Atlas | `SUPER_ADMIN` | Pilote l'assistant du portail commun, lit des volumes et des coûts par agence, sans contenu |
| Équipe Atlas en accès support | `SUPER_ADMIN`, accès support ouvert | Lit l'écran de l'agence, 60 minutes, motif écrit |
| Modérateur | `MODERATOR` | Reçoit les signalements faits depuis la conversation |

Le client qui a un espace par lien personnel n'a pas d'assistant dans cette version.

## 3. Périmètre

**Inclus :** assistant du portail sur le portail commun et sur le domaine propre d'une agence ; plan de suivi d'un lead resté sans réponse ; estimation d'un bien à partir des prix affichés ; contrôle des annonces avant et après diffusion ; écran Agents IA de l'agence ; volet de la console plateforme.

**Exclu :**
- réponse automatique à un client sans validation : jamais (R-AGT-01) ;
- assistant sur WhatsApp pour les visiteurs du portail ;
- estimation à partir de prix de vente : Atlas n'en a pas ;
- Facebook et Instagram : chantier à part (D-AGT-04) ;
- vue d'un siège sur les agents IA de plusieurs agences : aucun lien entre agences n'existe dans le code (D-AGT-12) ;
- retour des portails sur le flux : ils n'en renvoient pas ;
- l'assistant Atlas IA de l'espace Pro : décrit dans `03_technique/20_assistant_atlas_ia.md`, il n'apparaît ici que comme une carte de l'écran.

## 4. Exigences et parcours

### UC-AGT1 — Piloter les agents IA de l'agence

- **Déclencheur :** menu Administration, entrée « Agents IA ».
- **Préconditions :** administrateur ou manager d'une agence.
- **Scénario nominal :** 1. L'écran montre une carte par agent IA et une carte pour Atlas IA. 2. Chaque carte dit l'état, ce que l'agent IA fait et ne fait jamais, trois chiffres sur 7 jours et le nombre d'éléments à traiter. 3. L'administrateur allume un agent IA ; s'il manque un prérequis, la carte le nomme et y mène. 4. Il règle l'agent IA dans son panneau.
- **Variantes et erreurs :** prérequis manquant : « Cet agent IA attend : [prérequis]. » Agence suspendue : « Votre agence est suspendue : aucun agent IA n'envoie de message. » Abonnement en lecture seule : « Votre abonnement est en lecture seule : les agents IA sont à l'arrêt. » Manager qui tente d'allumer : l'interrupteur n'est pas montré. Quota d'IA épuisé : « Quota d'IA du mois atteint : cet agent IA continue sans IA. »

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-001 | L'écran doit montrer une carte par agent IA (assistant du portail, suivi des leads, estimation du bien, diffusion des annonces) et une carte Atlas IA qui renvoie à ses propres réglages. | 1 |
| EX-AGT-002 | Chaque carte doit afficher un état parmi cinq : Allumé, Allumé sans IA, Éteint, En attente, Bloqué. | 1 |
| EX-AGT-003 | Une carte En attente ou Bloquée doit nommer chaque prérequis manquant et donner le lien qui permet de le lever. | 1 |
| EX-AGT-004 | Seul l'administrateur doit pouvoir allumer, éteindre et régler un agent IA ; le manager lit. | 1 |
| EX-AGT-005 | Chaque carte doit afficher trois chiffres sur 7 jours glissants, chacun menant à la liste qui le compose. | 1 |
| EX-AGT-006 | Chaque carte doit afficher le nombre d'éléments à traiter et mener à l'endroit où on les traite déjà (Relances et visites, onglet IA du dossier, fiche de l'annonce) ; l'écran ne doit pas créer une seconde boîte de réception. | 1 |
| EX-AGT-007 | L'écran doit afficher la consommation du mois en requêtes d'IA et en messages, avec le plafond du forfait. | 1 |
| EX-AGT-008 | Éteindre un agent IA doit arrêter ses envois à venir et garder ce qu'il a déjà produit. | 1 |
| EX-AGT-009 | Un agent qui ouvre un élément d'un agent IA éteint doit lire pourquoi : « [Nom de l'agent IA] est éteint pour votre agence. » | 1 |
| EX-AGT-010 | Chaque allumage, extinction et changement de réglage doit être tracé avec son auteur et sa date. | 1 |

État au 2026-12-31 (lot 1, première demande de fusion) : EX-AGT-001 à 004, 007, 008 et 010 sont faites. EX-AGT-005 et 006 n'ont que leur structure : chaque carte rend trois chiffres et un « à traiter » vides (`null`), affichés « — » avec la ligne « Pas encore de chiffres pour cet agent IA. », jamais zéro ni « Rien à traiter », parce qu'aucun compteur n'existe avant le lot de chaque agent IA (lots 2 à 5). EX-AGT-009 arrive avec le premier écran d'un agent IA (lot 3). Allumer ne demande pas de confirmation ; éteindre en demande une, qui dit ce qui s'arrête et que rien n'est supprimé.

### UC-AGT2 — Essayer un agent IA avant de l'allumer

- **Déclencheur :** bouton « Essayer » d'une carte.
- **Scénario nominal :** 1. L'administrateur ou le manager ouvre l'aperçu. 2. Pour l'assistant du portail, il choisit le mode (portail commun, domaine de l'agence) et la langue, puis converse comme un visiteur. 3. Un bandeau rappelle : « Essai : rien n'est envoyé, aucun dossier n'est créé. » 4. Avec IA, il lance le jeu d'essai et lit, question par question, Réussi ou Échoué.
- **Variantes et erreurs :** un refus attendu échoue : « L'essai a échoué sur [n] refus. L'IA de cet agent ne peut pas être allumée. »

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-020 | L'aperçu ne doit créer ni dossier, ni message, ni consentement, et ne doit compter dans aucun chiffre. | 1 |
| EX-AGT-021 | L'aperçu de l'assistant du portail doit se faire dans le mode et la langue choisis. | 1 |
| EX-AGT-022 | Atlas doit fournir un jeu d'essai par agent IA, avec la réponse attendue de chaque question, dont les refus de R-AGT-03. | 7 |
| EX-AGT-023 | L'IA d'un agent IA ne doit pas pouvoir être allumée tant qu'un refus du jeu d'essai échoue. | 7 |
| EX-AGT-024 | Le jeu d'essai doit tourner aussi comme test automatique du dépôt. | 7 |

État au 2027-01-01 (lot 1, seconde demande de fusion) : EX-AGT-020 et 021 sont faites pour l'assistant du portail.

- **Où.** `/pro/agents-ia/{agent}` : onglets « Réglages », « Essayer » et « Historique », ouverts par les liens « Essayer » et « Régler » (« Voir les réglages » pour le manager et l'équipe Atlas) de chaque carte. L'onglet « Jeu d'essai » arrive au lot 7.
- **Qui.** L'administrateur et le manager de l'agence. L'équipe Atlas n'essaie jamais, ni en accès support ni pour sa propre organisation (403 `AGENT_PREVIEW_AGENCY_ONLY`) : elle lit les réglages et l'historique.
- **Ce qui s'essaie.** L'assistant du portail seulement. Les trois autres agents IA n'ont pas de lien « Essayer » et le serveur répond 409 `AGENT_PREVIEW_UNAVAILABLE` ; leur essai arrive avec leur lot.
- **Comment.** La fenêtre de l'essai est celle du portail, posée dans la page. Par défaut : portail commun, en français. En mode « Domaine de l'agence », l'assistant parle au nom de l'agence et ne cherche que parmi ses annonces ; en arabe, la fenêtre seule passe de droite à gauche. Un résultat s'ouvre dans la fenêtre, sans quitter l'écran.
- **Ce qui ne part pas.** Les coordonnées saisies dans le formulaire ne quittent pas le navigateur. Au passage de main, le serveur rend le texte qu'il aurait écrit dans le dossier, et rien d'autre : ni dossier, ni message, ni consentement, ni chiffre. La réservation d'une visite n'est pas ouverte : la fenêtre dit où elle s'ouvrirait.
- **Limites.** Le passage de main ne s'essaie que sur une annonce publiée de l'agence, même en mode portail commun (404 `ANNONCE_NOT_FOUND` sinon). Une agence sans page publique ne peut pas essayer (409). Une agence en lecture seule garde l'essai, puisqu'il n'écrit rien ; une agence suspendue non.
- **Réglages.** L'onglet « Réglages » dit ce que fait l'agent IA, ce qu'il ne fait jamais, ce qui se passe s'il est éteint, et son état. Pour l'assistant du portail, il porte depuis le lot 2 le plafond du jour et les langues du domaine de l'agence : « Français », toujours coché, et « Arabe, de droite à gauche », que l'administrateur décoche. Il ne porte encore ni interrupteur de l'IA, ni jeu d'essai (lot 7).
- **Historique.** Les 50 derniers changements de l'agent IA (allumé, éteint, IA allumée, IA coupée), du plus récent au plus ancien, avec leur auteur. Les lignes écrites avant le 2027-01-01 n'ont pas de nom : elles affichent « Par l'administrateur de l'agence ».

### UC-AGT3 — Un visiteur parle à l'assistant du portail et demande à être recontacté

- **Déclencheur :** bouton de l'assistant sur l'accueil, la recherche ou une fiche d'annonce.
- **Préconditions :** assistant allumé pour ce domaine.
- **Scénario nominal :** 1. La fenêtre dit qui parle et si une IA répond. 2. Le visiteur cherche (transaction, ville, budget, pièces) ou pose une question sur la fiche ouverte. 3. L'assistant répond avec les champs publiés et propose au plus trois annonces. 4. Sur une annonce, le visiteur demande à être recontacté : nom, téléphone ou e-mail, case d'accord qui nomme l'annonceur. 5. Atlas crée le dossier dans l'agence de l'annonce et répond : « C'est transmis à [annonceur]. Vous serez recontacté(e) par téléphone, WhatsApp ou e-mail. »
- **Variantes et erreurs :** adresse demandée : « Je ne donne pas l'adresse exacte. L'annonceur vous la communique, par exemple pour la visite. » Remise demandée : « Je ne parle ni de remise ni de négociation : seul l'annonceur peut vous répondre sur le prix. » Aucun résultat : « Aucune annonce ne correspond pour l'instant. Essayez un autre budget ou une autre ville. » Case non cochée : « Cochez la case pour accepter d'être recontacté(e). » Annonce retirée ou d'une autre agence sur le domaine d'une agence : « Cette annonce n'est plus disponible. » Plafond du jour atteint : la fenêtre n'est plus proposée, le formulaire de contact reste.

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-030 | L'assistant doit parler au nom du portail sur le portail commun (mode `ATLAS`) et au nom de l'agence sur son domaine propre vérifié (mode `AGENCY`). | A0 |
| EX-AGT-031 | L'assistant ne doit répondre qu'avec les champs publiés de l'annonce et dire quand la fiche ne renseigne pas un point. | A0 |
| EX-AGT-032 | L'assistant ne doit jamais donner l'adresse exacte ni le nom d'un propriétaire, ni parler de remise ou de négociation. | A0 |
| EX-AGT-033 | La recherche de l'assistant doit suivre les règles de la recherche du portail, des plus récentes aux plus anciennes, sans favoriser une agence. | A0 |
| EX-AGT-034 | Sur le domaine d'une agence, la recherche et le passage de main doivent se limiter à ses annonces ; la limite de la recherche doit être imposée par le serveur d'après le domaine. | A0 pour le passage de main et l'écran ; 2 pour le serveur, fait le 2027-01-01 (route de recherche de l'assistant) |
| EX-AGT-035 | Le passage de main doit exiger une annonce choisie, un nom, un téléphone ou un e-mail, et l'accord ; il crée un dossier dans l'agence de l'annonce avec un consentement de suivi de la demande et sa preuve. | A0 |
| EX-AGT-036 | Rien de la conversation ne doit être gardé par le serveur avant le passage de main, et la fenêtre doit le dire. | A0 |
| EX-AGT-037 | Le serveur doit écrire lui-même le texte du passage de main : une phrase de résumé, les critères, puis les échanges. Ce que le visiteur a tapé doit y être marqué « Texte saisi par le visiteur ». | 0, fait le 2026-12-31 (PR 311) |
| EX-AGT-038 | Le dossier ne doit recevoir que les critères de recherche et les échanges sur l'annonce choisie ; aucune ligne sur une autre annonce. | 0, fait le 2026-12-31 (PR 311) |
| EX-AGT-039 | Chaque agence doit avoir son interrupteur. Éteint, l'assistant disparaît de son domaine ; sur le portail commun, ses annonces restent citées et le visiteur est envoyé vers le formulaire de contact de la fiche. | 2, fait le 2027-01-01 |
| EX-AGT-040 | Un plafond de conversations par jour doit s'appliquer par agence et pour le portail commun ; l'ouverture d'une fenêtre est comptée sans donnée personnelle. | 2, fait le 2027-01-01 (agence : 10 à 2 000, 200 par défaut ; portail commun : propriété du serveur, 1 500 par défaut) |
| EX-AGT-041 | L'assistant doit être présent sur la page d'accueil. | 2, fait le 2027-01-01 (accueil du portail commun ; sur le domaine propre d'une agence, sa page, qui y tient lieu d'accueil) |
| EX-AGT-042 | La case d'accord doit nommer l'agence, ou dire « le particulier qui publie cette annonce », avant l'envoi ; la preuve garde la version du texte. | 2, fait le 2027-01-01 (version `ASSISTANT_CONTACT_V1` ; texte à faire valider par l'avocat) |
| EX-AGT-043 | Une seconde demande du même visiteur sur la même annonce doit compléter le dossier ouvert, selon les règles de doublon de SF-31. | 2, fait le 2027-01-01 pour les demandes passées par l'assistant |
| EX-AGT-044 | Dès qu'une annonce est choisie, « Être recontacté(e) » doit rester visible à chaque étape. | 2, fait le 2027-01-01 (remplacé par « Ouvrir le formulaire de contact » quand l'annonceur ne reçoit pas par l'assistant) |
| EX-AGT-045 | L'en-tête doit dire « Assistant du portail » ou « Assistant de [agence] », suivi de « automatique, sans IA » ou « avec IA ». | 2, fait le 2027-01-01 (« avec IA » s'affiche quand le serveur le dit : lot 7) |
| EX-AGT-046 | L'assistant doit citer le badge « Vérifié Atlas » seulement quand l'annonce le porte, proposer « Signaler cette annonce » et rappeler avant le passage de main : « Ne payez rien avant d'avoir visité le bien. » | 2, fait le 2027-01-01 |
| EX-AGT-047 | L'assistant doit exister en français et en arabe, lire les mots courants de darija, et s'afficher de droite à gauche en arabe. | A0 ; lot 2 : l'agence règle les langues de son domaine, textes relus pour la cohérence, mots arabes des genres de bien complétés ; relecture par un locuteur natif à faire ([fiche](SF-33_relecture_arabe.md)) |
| EX-AGT-048 | Avec IA, le modèle ne doit recevoir que les champs publiés de la liste blanche et doit refuser conseil juridique, fiscal ou de crédit et promesse de disponibilité. | 7 |
| EX-AGT-049 | Avec IA, la conversation doit être anonyme, gardée 24 heures au plus, limitée à 30 messages, et précédée d'une preuve d'humain. | 7 |
| EX-AGT-050 | En mode `AGENCY`, l'IA ne doit répondre que si l'agence a accepté l'annexe IA ; sinon l'assistant reste sans IA. | 7 |

### UC-AGT4 — Valider le plan de suivi d'un lead

- **Déclencheur :** un client n'a pas répondu au dernier message de l'agence ; Atlas propose un plan dans « Relances et visites » et dans le dossier.
- **Préconditions :** agent IA allumé, dossier ouvert, consentement de suivi valide, WhatsApp relié ou autre canal permis.
- **Scénario nominal :** 1. Le plan montre quatre étapes datées (J+1, J+3, J+7, J+14), avec pour chacune le canal, le texte et l'accord qui la permet. 2. L'agent modifie un texte s'il le veut, puis valide le plan entier en un clic. 3. Atlas envoie chaque étape à son heure, pendant les heures d'ouverture de l'agence. 4. Le client répond : le plan s'arrête, l'IA lit l'intention et propose une réponse dans l'onglet IA du dossier.
- **Variantes et erreurs :** modèle non approuvé : « Modèle en attente d'approbation par Meta : cette étape partira par [canal] ou sera sautée. » Pas d'accord marketing : « Proposer d'autres biens demande l'accord du client pour la prospection. » Limite de WhatsApp : « WhatsApp a retenu ce message. Nouvel essai le [date]. » Quota de messages épuisé : « Quota de messages du mois atteint : le plan est en pause. » Arrêt demandé : « Le client a demandé l'arrêt des messages. »

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-060 | Atlas doit proposer un plan de suivi au plus par dossier ouvert, quand le client n'a pas répondu. | 5 |
| EX-AGT-061 | Rien ne doit partir avant la validation du plan entier par l'agent du dossier, un manager ou l'administrateur ; « mes dossiers » s'applique. | 5 |
| EX-AGT-062 | Chaque texte doit pouvoir être modifié avant la validation, et une étape à venir après. | 5 |
| EX-AGT-063 | Une étape doit partir par la file d'envoi habituelle, pendant les heures d'ouverture de l'agence ; hors de ces heures, à l'ouverture suivante. | 5 |
| EX-AGT-064 | Hors de la fenêtre de 24 heures, une étape WhatsApp ne doit partir qu'avec un modèle approuvé dans la langue du client ; sinon elle passe au canal suivant permis par le consentement, ou elle est sautée et le dit. | 5 |
| EX-AGT-065 | Le plan doit s'arrêter dès que le client répond, qu'une visite est prise, que le dossier change d'étape ou est clos, que le client demande l'arrêt, ou qu'un membre l'arrête ; la cause est écrite dans le dossier. | 5 |
| EX-AGT-066 | Le plan ne doit jamais dépasser quatre messages sans réponse. | 5 |
| EX-AGT-067 | Un message retenu par la limite de WhatsApp (erreur 131049) doit être reporté d'au moins 24 heures sans compter dans les quatre ; après deux reports, l'étape est sautée. | 5 |
| EX-AGT-068 | « Stop » et ses équivalents en français et en arabe, reçus sur une conversation de dossier, doivent arrêter tous les plans de ce contact dans l'agence, retirer l'accord du canal et en garder la trace. | 5 |
| EX-AGT-069 | Une étape qui propose d'autres biens doit exiger un consentement de prospection ; sans lui, elle n'est pas proposée. | 5 |
| EX-AGT-070 | À la réponse du client, l'IA doit proposer une réponse dans l'onglet IA ; elle ne doit jamais répondre seule. | 5 |
| EX-AGT-071 | Un contact ne doit pas recevoir une étape de plan et une relance de campagne dans les mêmes 7 jours (D-AGT-11). | 5 |
| EX-AGT-072 | Quand l'agent IA est allumé, le plan doit remplacer le brouillon de relance que la file de l'IA produit aujourd'hui. | 5 |
| EX-AGT-073 | Chaque étape envoyée doit compter dans le quota de messages de l'agence ; quota épuisé, le plan est en pause. | 5 |
| EX-AGT-074 | L'administrateur doit pouvoir régler le nombre d'étapes (1 à 4), les délais et les canaux. | 5 |
| EX-AGT-075 | Sans IA, les textes du plan doivent venir des modèles ; avec IA, le texte proposé part des mêmes modèles et reste modifiable. | 5 |

### UC-AGT5 — Estimer un bien

- **Déclencheur :** « Estimer » sur la fiche d'un bien ou d'une annonce de l'agence.
- **Scénario nominal :** 1. L'agent confirme le type, la transaction, la ville, le quartier, la surface, l'étage et l'état. 2. Atlas retient les annonces comparables du quartier ; s'il y en a moins de trois, il ne donne aucun chiffre et l'agent élargit à la ville. 3. L'écran montre la fourchette basse, médiane et haute, le prix au m², la fiabilité et les comparables. 4. L'agent génère l'avis de valeur en PDF aux couleurs de l'agence.
- **Variantes et erreurs :** moins de trois comparables : « Pas assez d'annonces comparables pour donner un chiffre. » avec « Élargir à la ville ». Surface manquante : « Indiquez la surface pour estimer ce bien. »

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-080 | Un membre doit pouvoir demander l'estimation d'un bien de son agence. | 4 |
| EX-AGT-081 | Les comparables doivent être des annonces publiées de même type et de même transaction, une par bien, du quartier puis de la ville, publiées ou mises à jour depuis 12 mois au plus. | 4 |
| EX-AGT-082 | Les corrections (surface, étage, état) doivent suivre des règles fixes et versionnées, appliquées par le code. | 4 |
| EX-AGT-083 | L'estimation doit rendre une fourchette basse, médiane et haute et un prix au m² ; sous trois comparables, aucun chiffre. | 4 |
| EX-AGT-084 | L'estimation doit porter une fiabilité Bonne, Moyenne ou Faible, calculée par le code. | 4 |
| EX-AGT-085 | Un comparable d'une autre agence ou d'un particulier ne doit sortir du serveur que sous la forme quartier, surface, prix au m². | 4 |
| EX-AGT-086 | L'écran et le PDF doivent porter la mention : « Calculé sur des prix affichés, pas sur des prix de vente. » | 4 |
| EX-AGT-087 | L'IA peut rédiger l'argumentaire, jamais un chiffre. Un texte qui contient un montant absent du calcul, ou le nom ou la référence d'un autre annonceur, doit être écarté au profit du texte sans IA. | 4 |
| EX-AGT-088 | Le PDF doit être aux couleurs de l'agence et ne citer aucun autre annonceur. | 4 |
| EX-AGT-089 | Chaque estimation doit garder ses comparables, ses corrections et la version des règles. | 4 |
| EX-AGT-090 | Le particulier doit garder son repère de prix actuel, sans PDF et sans texte de l'IA. | 4 |
| EX-AGT-091 | Un membre doit pouvoir estimer le bien d'une demande de mandat d'un particulier que son agence peut lire, avant toute annonce : le type, la transaction, la ville, le quartier et la surface viennent de la demande, l'agent saisit l'étage et l'état. | 4.3 |
| EX-AGT-092 | L'estimation d'une demande de mandat doit pouvoir remplir « Estimation basse » et « Estimation haute » de la proposition de l'agence, sur un clic de l'agent, qui peut encore les changer ; rien ne part vers le particulier avant « Envoyer la proposition ». | 4.3 |
| EX-AGT-093 | Le particulier ne doit lire de l'estimation d'une agence que la fourchette de la proposition et la mention « Calculé sur des prix affichés, pas sur des prix de vente. » quand les deux montants viennent du calcul : ni comparables, ni fiabilité, ni argumentaire, ni PDF remis par Atlas. | 4.3 |
| EX-AGT-094 | Le repère de prix du particulier et l'estimation de l'agence doivent lire les mêmes annonces comparables : même quartier d'une annonce, même ancienneté de 12 mois, dirhams seulement, mêmes orthographes du type de bien. À bien, zone et surface égaux, et sans correction, ils rendent les mêmes trois montants. | 4.3 |
| EX-AGT-095 | Une estimation faite sur une demande de mandat ne doit garder du particulier que le bien confirmé : ni son nom, ni ses coordonnées, ni le numéro de titre foncier. Demande retirée ou compte du particulier supprimé, l'agence relit son estimation, sans lien vers la demande. | 4.3 |
| EX-AGT-096 | Une annonce publiée par un particulier doit compter comme comparable et ne sortir que sous la forme quartier, surface, prix au m² ; le nom de ce particulier doit faire partie des noms que l'argumentaire de l'IA n'a pas le droit de citer. | 4.3 |
| EX-AGT-097 | `module.agent.valuation` doit être ouvert par défaut après la semaine des agences pilotes (D-AGT-24). L'ouverture ne doit allumer l'agent IA d'aucune agence : il reste éteint jusqu'au clic de l'administrateur (R-AGT-23). | 4.3 |
| EX-AGT-098 | Une agence dont le niveau n'inclut pas l'estimation doit lire la carte à l'arrêt, avec le niveau qui l'inclut, ne pas avoir l'onglet « Estimation » et recevoir 403 `PLAN_UPGRADE_REQUIRED` sur chaque route d'estimation. | 4.3 |
| EX-AGT-099 | Couper le module après usage, pour tout le serveur ou pour une agence, doit garder les estimations et la trace des PDF ; le rouvrir doit les rendre telles qu'elles étaient. | 4.3 |

### UC-AGT6 — Contrôler la diffusion des annonces

- **Déclencheur :** publication ou modification d'une annonce diffusée ; contrôle de chaque nuit.
- **Scénario nominal :** 1. Atlas contrôle l'annonce et la lecture des flux. 2. Les alertes s'affichent sur la fiche de l'annonce et dans une liste triée par gravité. 3. L'agent corrige, dépublie, ou ignore avec un motif.
- **Variantes et erreurs :** flux non lu : « [Portail] n'a pas lu votre flux depuis 48 heures. » Bien conclu encore en ligne : « Ce bien est vendu ou loué et son annonce est encore publiée. » Annonce sans demande : « Aucune demande depuis 30 jours. » Liste vide : « Aucune alerte de diffusion. »

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-100 | Avant le flux, Atlas doit contrôler sans IA les champs exigés par chaque portail, les photos, les doublons et un prix hors de la fourchette du quartier. | 3 |
| EX-AGT-101 | Atlas doit signaler un flux non lu depuis 48 heures, une annonce encore publiée pour un bien vendu ou loué, et une annonce sans demande depuis 30 jours. | 3 |
| EX-AGT-102 | Chaque alerte doit offrir une action en un clic : corriger, dépublier, ignorer ; ignorer exige un motif. | 3 |
| EX-AGT-103 | Aucune alerte ne doit modifier ni dépublier une annonce d'elle-même. | 3 |
| EX-AGT-104 | Un agent doit voir les alertes de ses annonces ; le manager et l'administrateur, toutes. | 3 |
| EX-AGT-105 | L'écran ne doit rien affirmer de ce que le portail a fait du flux au-delà de sa dernière lecture. | 3 |
| EX-AGT-106 | Atlas doit proposer un titre et une description par portail, en français et en arabe, à côté de l'original ; rien n'est appliqué sans clic. | 8 |

### UC-AGT7 — L'équipe Atlas pilote l'assistant du portail commun

- **Déclencheur :** console plateforme, entrée « Assistant du portail ».
- **Scénario nominal :** 1. L'équipe Atlas allume le mode `ATLAS`, règle le plafond du jour et le budget du mois. 2. Elle lit les conversations ouvertes, les visiteurs transmis, les échecs et le coût. 3. Elle lit la mesure de neutralité par agence.
- **Variantes et erreurs :** budget du mois atteint : l'assistant du portail commun continue sans IA, et la carte le dit.

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-110 | L'équipe Atlas doit pouvoir allumer et éteindre l'assistant du portail commun, régler son plafond du jour et son budget du mois ; chaque changement va au journal de la plateforme. | 6 |
| EX-AGT-111 | La console doit montrer, par agence, la part des visiteurs transmis rapportée à sa part d'annonces sur les mêmes recherches, sur 30 jours. | 6 |
| EX-AGT-112 | L'équipe Atlas ne doit lire, sur une agence, que des volumes et des coûts ; le contenu ne se lit qu'en accès support, en lecture seule. | 6 |
| EX-AGT-113 | L'équipe Atlas ne doit pouvoir ni allumer l'agent IA d'une agence, ni accepter l'annexe IA à sa place. | 1 |
| EX-AGT-114 | Un signalement fait depuis la conversation doit arriver dans la file existante du modérateur. | 2, fait le 2027-01-01, avec son origine |
| EX-AGT-115 | Les appels d'IA du mode `ATLAS` doivent être journalisés au nom de l'organisation de la plateforme. | 7 |

### Exigences communes

| ID | Exigence | Lot |
|---|---|---|
| EX-AGT-120 | Chaque agent IA doit avoir sa clé de module, coupée par défaut ; coupée, ni menu, ni écran, ni API. | 1 |
| EX-AGT-121 | Aucune donnée d'un agent IA ne doit être lisible depuis une autre agence, ni par un comptable ; un particulier ne lit que les visiteurs transmis sur ses annonces. | 1 à 7 |
| EX-AGT-122 | Dans une agence suspendue ou en lecture seule, aucun agent IA ne doit envoyer de message ni appeler un modèle ; l'assistant du portail renvoie au formulaire de contact. | 1 |
| EX-AGT-123 | Tout appel à un modèle doit porter le code de fonction de son agent IA et suivre R-IA-07 et R-IA-08. | 4, 7, 8 |
| EX-AGT-124 | Quota d'IA épuisé, un agent IA doit continuer sans IA. | 1 |
| EX-AGT-125 | Une action validée doit passer par la route habituelle (consentement, lecture seule, validation du manager) : valider ne donne aucun droit de plus. | 5 |
| EX-AGT-126 | Chaque écran doit respecter le design system (`ds-*`) et WCAG 2.1 AA, en clair et en sombre, de 390 à 1 280 px. | 1 à 8 |
| EX-AGT-127 | Menu, palette de commandes et titres doivent dire « Agents IA », jamais « Agents » seul. | 1 |
| EX-AGT-128 | Une agence en essai doit pouvoir allumer l'estimation du bien, sans IA générative : pendant l'essai, l'agent IA reste « Allumé sans IA », l'argumentaire est le texte d'Atlas et aucun modèle n'est appelé (D-AGT-14). | 4.3 |

## 5. Règles métier

| ID | Règle | Où elle est ou sera appliquée |
|---|---|---|
| R-AGT-01 | Rien ne part vers un client et rien ne change une annonce sans le clic d'un membre (application de R-IA-01). | Routes d'envoi, `AnnonceService` |
| R-AGT-02 | Les montants et les dates sont calculés par le code, jamais par le modèle (application de R-IA-02). | Service d'estimation, plan de suivi |
| R-AGT-03 | L'assistant du portail ne donne jamais : adresse exacte, nom d'un propriétaire, remise ou négociation, conseil juridique, fiscal ou de crédit, promesse de disponibilité. | `assistant-answers.ts`, consigne du modèle, jeu d'essai |
| R-AGT-04 | Le mode vient du domaine de la page : `AGENCY` sur un domaine propre vérifié, `ATLAS` ailleurs. | `PortalAssistantService`, `CustomDomainService` |
| R-AGT-05 | L'assistant classe comme la recherche du portail. Aucune mise en avant payante n'y entre. | `PortalPublicController` |
| R-AGT-06 | Le dossier va à l'annonceur de l'annonce choisie. Sans annonce choisie, pas de dossier. | `PortalAssistantService.handoff`, `PublicLeadService` |
| R-AGT-07 | En mode `ATLAS`, Atlas répond du traitement jusqu'au passage de main, puis l'annonceur ; en mode `AGENCY`, l'agence en répond et Atlas est son sous-traitant. | Mentions de la fenêtre, registre des traitements |
| R-AGT-08 | Le dossier ne reçoit que les critères et les échanges sur l'annonce choisie. | `HandoffText.write` (étapes d'une autre annonce écartées) |
| R-AGT-09 | Un texte venu du navigateur n'est jamais présenté comme une parole de l'assistant. | `HandoffText.write` (réponses réécrites d'après la fiche publiée, texte saisi sur une ligne et marqué) |
| R-AGT-10 | Les conversations du portail et les messages de suivi ne servent ni à entraîner un modèle, ni à cibler un visiteur. | Conservation, contrat du fournisseur |
| R-AGT-11 | Plan de suivi : J+1, J+3, J+7, J+14 par défaut, quatre messages au plus sans réponse. | Service du plan de suivi |
| R-AGT-12 | Une étape part pendant les heures d'ouverture de l'agence (D-AGT-19), à l'heure du Maroc. | Service du plan de suivi, `OutboundMessageService` |
| R-AGT-13 | Hors de la fenêtre de 24 heures, seul un modèle approuvé part sur WhatsApp. | `AutomaticTemplates` |
| R-AGT-14 | Le plan s'arrête sur : réponse, visite prise, changement d'étape, clôture, arrêt demandé, arrêt par un membre, agence bloquée. | Service du plan de suivi |
| R-AGT-15 | Suivre la demande exige un consentement de suivi (`CONSENT_CONTACT`) ; proposer d'autres biens exige un consentement de prospection (`CONSENT_MARKETING`). | `OutboundMessageService`, `ConsentementService` |
| R-AGT-16 | Un message retenu par WhatsApp (131049) attend au moins 24 heures et ne compte pas. | Traitement des statuts WhatsApp |
| R-AGT-17 | « Stop » vaut pour tous les plans du contact dans l'agence et retire l'accord du canal. | `WhatsAppMessageProcessingService` |
| R-AGT-18 | Estimation : trois comparables au moins, quartier puis ville, une annonce par bien. | Service d'estimation, sur le modèle de `PriceReferenceService` |
| R-AGT-19 | Fiabilité : Bonne à partir de 8 comparables dans le quartier, Moyenne de 3 à 7 dans le quartier, Faible quand il faut élargir à la ville. | Service d'estimation |
| R-AGT-20 | Un comparable d'un autre annonceur ne sort que sous la forme quartier, surface, prix au m² : ni nom, ni référence, ni lien, ni photo. | DTO du service d'estimation, PDF |
| R-AGT-21 | Une estimation dit toujours qu'elle repose sur des prix affichés. | Écran, PDF |
| R-AGT-22 | Alertes de diffusion : flux non lu depuis 48 heures, bien conclu encore publié, 30 jours sans demande. Le bien conclu est l'annonce choisie à « Conclure la vente » ; sans vente saisie, l'annonce du dossier gagné. | `ListingAlertRules`, `ListingAlertChecker`, `ListingAlertNightJob` (3 h 30 chaque nuit) |
| R-AGT-23 | Seul l'administrateur de l'agence allume un agent IA ; l'équipe Atlas ne le fait jamais à sa place. | Route des réglages, `AiSettings` |
| R-AGT-24 | Agence suspendue ou en lecture seule : aucun envoi, aucun appel à un modèle. | `SuspensionGuard`, garde de lecture seule |
| R-AGT-25 | Le comptable n'a accès à rien ; l'accès support lit sans écrire. | `AccountantScope`, accès support |
| R-AGT-26 | La mesure de neutralité n'est lue que par l'équipe Atlas. | Console plateforme |
| R-AGT-27 | L'interrupteur d'une agence vaut pour son domaine et pour les passages de main vers elle ; ses annonces publiées restent citées sur le portail commun. | `PortalAssistantService` |
| R-AGT-28 | En mode `ATLAS`, Atlas paie les appels d'IA, dans la limite de son budget du mois ; en mode `AGENCY`, ils comptent dans le quota d'IA de l'agence. | Journal des appels, `PlanLimits` |
| R-AGT-29 | Le repère de prix du particulier et l'estimation de l'agence lisent les mêmes annonces comparables. Ils ne diffèrent que sur trois points : le repère passe seul du quartier à la ville, n'applique aucune correction et ne porte pas de fiabilité. | Lecture commune des comparables (T-AGT-08), `PriceReferenceService`, `ValuationService` |
| R-AGT-30 | Atlas n'envoie jamais de lui-même une estimation à un particulier : il ne la lit que dans la proposition qu'un membre d'une agence lui envoie. | `MandateMarketplaceService`, espace du particulier |
| R-AGT-31 | Un agent IA ne travaille pour une agence que si trois conditions sont réunies : le module est ouvert (équipe Atlas), le niveau de l'agence l'inclut, l'administrateur de l'agence l'a allumé. Ouvrir un module n'allume rien. | `EntitlementService`, `PlanFeatures`, `AgentsService` |

## 6. Modèle de données

Aucune migration au lot 1 : la section `agents` se range dans la colonne JSON `organization_settings.settings`, qui existe déjà et porte les sections `ai` et `visits`. La première migration est celle du lot 2 (`portal_assistant_day`), puis une par lot qui crée une table. Aucun numéro n'est réservé : `V268` est la dernière migration au commit `94cafa2`, et chaque lot prend le premier numéro libre le jour de la fusion, vérifié dans le dépôt et en production (T-AGT-05). Les tables d'agence ont `org_id`, les colonnes de `BaseEntity`, `@Filter(orgIdFilter)` et des dates `TIMESTAMP WITH TIME ZONE`. Le lot A0 n'a ajouté aucune table.

| Table | Colonnes propres | Contraintes | Lot |
|---|---|---|---|
| `organization_settings.settings`, section `agents` (JSON, à côté de `ai`) | par agent IA : `enabled`, `ai` (l'administrateur demande l'IA pour cet agent IA), `settings`, `changedAt`, `changedBy` (identifiant), `changedByName` (nom affiché au moment du changement) | clés dans `AGENT_KEY` ; aucune migration ; relue en base à chaque appel | 1 |
| `portal_assistant_day` | `org_id` (organisation de la plateforme pour le mode `ATLAS`), `on_day` (jour du Maroc ; `DAY` est un mot réservé de H2), `conversations` (fenêtres ouvertes sur le domaine de l'organisation), `handoffs` (visiteurs transmis à l'organisation), `created_at`, `updated_at` | unique `(org_id, on_day)` ; aucune donnée personnelle ; table hors filtre d'agence, lue par organisation nommée | 2, fait le 2027-01-01 (`V271`) |
| `listing_alert` | `org_id`, `annonce_id`, `portal`, `kind`, `severity`, `status`, `open_slot`, `signature`, `detail`, `ignore_reason`, `detected_at`, `closed_at`, `closed_by`, `closed_by_name` | `kind` dans `LISTING_ALERT_KIND` ; `severity` dans `HIGH, MEDIUM, LOW` ; `status` dans `OPEN, FIXED, IGNORED` ; une alerte ouverte par `(annonce_id, kind)`, tenue par la base (`open_slot` vaut 1 tant que l'alerte est ouverte, vide ensuite, sous une clé unique) ; l'alerte et son annonce sont de la même agence (clé étrangère sur `(org_id, annonce_id)`) ; une alerte ignorée porte son motif et son auteur ; `signature` résume le constat, `detail` garde les valeurs relevées (migration `V275`). Depuis `V276` : `FEED_STALE` porte sur un flux et non sur une annonce (`annonce_id` vide, `portal` dans `MUBAWAB, AVITO`), les autres natures gardent leur annonce et n'ont pas de portail ; une alerte ouverte par `(org_id, portal, kind)` | 3 |
| `listing_check` | `annonce_id`, `org_id`, `checked_at` | Dernier contrôle de chaque annonce, pour le chiffre « Annonces contrôlées » ; une ligne par annonce, supprimée avec elle (migration `V276`) | 3 |
| `valuation` | `org_id`, `annonce_id`, le bien tel que l'agent l'a confirmé (`category`, `transaction_kind`, `city`, `district`, `surface`, `floor_band`, `property_condition`), `scope` (`DISTRICT`, `CITY`), `comparables_count`, `low`, `median`, `high`, `price_per_m2`, `reliability`, `rules_version`, `corrections` (JSON), `comparables` (JSON réduit), `pitch`, `pitch_by_ai`, `created_by`, `created_by_name`, `created_at` | `reliability` dans `GOOD, MEDIUM, LOW` ; chiffres et fiabilité nuls ensemble sous trois comparables, présents ensemble et ordonnés à partir de trois ; `LOW` pour la ville, `GOOD` ou `MEDIUM` pour le quartier ; surface positive ; même agence que l'annonce (clé étrangère composée), supprimée avec elle. Une ligne n'est jamais modifiée. Dans `comparables`, une annonce d'un autre annonceur n'a que `district`, `surface`, `pricePerM2` ; une annonce de l'agence porte aussi son identifiant et son titre. `pitch` est l'argumentaire, écrit une fois avec le calcul et absent sans chiffre ; `pitch_by_ai` dit qu'un modèle l'a rédigé ; `pitch_rejection` (`AMOUNT`, `ADVERTISER`, `CONTACT`, `LENGTH`) dit pourquoi le texte d'un modèle a été écarté au profit du texte d'Atlas, et n'existe jamais avec `pitch_by_ai` vrai | 4 |
| `valuation_pdf` | `org_id`, `valuation_id`, `created_by`, `created_by_name`, `created_at` | Un avis de valeur téléchargé en PDF : qui, quand, pour quelle estimation. Même agence que l'estimation (clé étrangère composée), supprimée avec elle. Le fichier n'est pas gardé : il se fabrique dans le navigateur. Chaque téléchargement garde une ligne | 4 |
| `valuation`, lot 4.3 (T-AGT-07, migration `V279`) | `subject_kind` (`ANNONCE`, `MANDATE_REQUEST`) ; `annonce_id` facultatif ; `mandate_request_id`, sans clé étrangère | Une estimation d'annonce porte son annonce et aucune demande. Une estimation de demande ne porte jamais d'annonce ; son lien vers la demande est vidé quand la demande disparaît avec le compte du particulier. Le bien confirmé reste copié dans l'estimation : elle se relit sans la demande | 4.3, fait |
| `mandate_proposal`, lot 4.3 (migration `V279`) | `estimate_from_valuation` | Vrai quand les deux montants de la proposition sont la basse et la haute d'une estimation de cette agence pour cette demande. Exige les deux montants. La proposition ne garde pas l'identifiant de l'estimation : le particulier ne peut pas remonter au calcul | 4.3, fait |
| `follow_up_plan` | `dossier_id`, `status`, `language`, `validated_by`, `validated_at`, `stop_reason`, `stopped_at` | `status` dans `FOLLOW_UP_STATUS` ; un plan `PROPOSED` ou `ACTIVE` par dossier | 5 |
| `follow_up_step` | `plan_id`, `position`, `due_at`, `channel`, `category`, `template_name`, `text`, `status`, `outbound_message_id`, `postponed` | `category` dans `FOLLOW_UP, OTHER_LISTINGS` ; `status` dans `PLANNED, SENT, POSTPONED, SKIPPED, FAILED` ; `position` de 1 à 4 | 5 |
| `portal_assistant_settings` (plateforme) | `enabled`, `daily_cap`, `monthly_budget`, `changed_by` | une ligne ; remplace les propriétés du serveur (T-AGT-03) | 6 |
| `portal_conversation` | `org_id`, `mode`, `language`, `lines` (JSON), `expires_at` | aucune coordonnée ; purge à `expires_at` | 7 |

**Cycle de vie du plan de suivi :** `PROPOSED` → `ACTIVE` (validé) → `DONE` (dernière étape partie) ; `PROPOSED` → `DISMISSED` (écarté) ; `ACTIVE` → `STOPPED` (R-AGT-14) ; `ACTIVE` ↔ `PAUSED` (quota de messages).

**Codes à ajouter à la nomenclature :**
- `AGENT_KEY` : `PORTAL`, `FOLLOW_UP`, `VALUATION`, `SYNDICATION`.
- `AGENT_STATE` : `ON`, `ON_NO_AI`, `OFF`, `WAITING`, `BLOCKED`.
- `AGENT_BLOCKER` : `MODULE_OFF`, `PLAN`, `AI_ANNEX`, `WHATSAPP_NOT_LINKED`, `TEMPLATE_NOT_APPROVED`, `AI_QUOTA`, `READ_ONLY`, `SUSPENDED`.
- `FOLLOW_UP_STATUS` : `PROPOSED`, `ACTIVE`, `PAUSED`, `STOPPED`, `DONE`, `DISMISSED`.
- `FOLLOW_UP_STOP` : `REPLY`, `VISIT`, `STAGE_CHANGED`, `CLOSED`, `OPT_OUT`, `MANUAL`, `ORG_BLOCKED`.
- `LISTING_ALERT_KIND` : `MISSING_FIELD`, `PHOTOS`, `DUPLICATE`, `PRICE_OUTLIER`, `FEED_STALE`, `SOLD_STILL_PUBLISHED`, `NO_REQUEST_30D`.
- Modules (`entitlement/Feature`) : `module.agent.portal`, `module.agent.follow_up`, `module.agent.valuation`, `module.agent.syndication`.
- Fonctions d'IA (`ai/AiFunction`) : `PORTAL`, `ESTIMATE`, `SYNDICATION`. Le suivi des leads garde les codes que la file de l'IA emploie déjà.
- Type de demande d'un lead : `ASSISTANT` (existe depuis le lot A0).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT | ACCOUNTANT | OWNER | SUPER_ADMIN | MODERATOR | Visiteur |
|---|---|---|---|---|---|---|---|---|
| Lire l'écran Agents IA de l'agence | Oui | Oui | Non | Non | Non | En accès support, lecture seule | Non | Non |
| Allumer, éteindre, régler un agent IA | Oui | Non | Non | Non | Non | Non | Non | Non |
| Lancer l'aperçu et le jeu d'essai | Oui | Oui | Non | Non | Non | Non | Non | Non |
| Converser avec l'assistant du portail | — | — | — | — | — | — | — | Oui |
| Lire un passage de main | Tous | Tous | Ses dossiers | Non | Ceux de ses annonces | En accès support | Non | Non |
| Valider, modifier, arrêter un plan de suivi | Tous | Tous | Ses dossiers | Non | Non | Non | Non | Non |
| Arrêter les messages par « stop » | — | — | — | — | — | — | — | Oui |
| Demander et lire une estimation | Toutes | Toutes | Ses biens ; toutes si « mes dossiers » est éteint | Non | Repère de prix seul | En accès support | Non | Non |
| Estimer le bien d'une demande de mandat (lot 4.3) | Les demandes que l'agence peut lire | Comme ADMIN | Comme ADMIN | Non | Non : il lit la fourchette de la proposition reçue | En accès support, lecture seule | Non | Non |
| Traiter une alerte de diffusion | Toutes | Toutes | Ses annonces | Non | Non | Non | Non | Non |
| Piloter l'assistant du portail commun | Non | Non | Non | Non | Non | Oui | Non | Non |
| Lire la mesure de neutralité | Non | Non | Non | Non | Non | Oui | Non | Non |
| Recevoir un signalement venu de la conversation | Ceux de ses annonces | Ceux de ses annonces | Non | Non | Non | Oui | Oui | Non |

L'accès support suit SF-26 : 60 minutes, motif écrit, lecture seule. Il ne donne jamais le droit de valider un plan ni d'allumer un agent IA.

## 8. API

Les routes d'agence sont sous `@RequiresFeature` de l'agent IA concerné. Un élément illisible répond 404.

| Méthode | Route | Qui | Réponses | Lot |
|---|---|---|---|---|
| GET | `/api/v1/portal/assistant/config` | Public | 200 `{enabled, mode, ai, agencyKey, agencyName, languages}` ; `languages` (lot 2) liste les langues de la fenêtre : `fr` et `ar` sur le portail commun, `fr` seul sur le domaine d'une agence qui a retiré l'arabe, liste vide quand l'assistant est fermé | A0 |
| POST | `/api/v1/portal/assistant/handoff` | Public | 201 nom de l'annonceur (vide pour un particulier) ; 400 `CONSENT_REQUIRED` ; 400 `CONSENT_TEXT_OUTDATED` quand `consentVersion` n'est pas la version en vigueur de la case d'accord (lot 2) ; 400 pour un corps refusé (plus de 40 étapes, texte saisi de plus de 600 caractères, sujet inconnu) ; 404 `ANNONCE_NOT_FOUND` ; 429 ; 409 `ASSISTANT_OFF` avec le renvoi au formulaire (lot 2) | A0 ; corps changé au lot 0 : `steps` remplace `transcript`. Chaque étape porte `kind` (`QUESTION` ou `TEXT`), `annonceId`, puis `topic` (`PRICE`, `SURFACE`, `DISTRICT`, `FEATURES`, `OTHER`, `ADDRESS`, `NEGOTIATION`, `VISIT`) et `typed` pour une question, ou `text` pour un texte saisi. Un `transcript` encore envoyé est ignoré. Depuis le lot 2, le corps porte `consentVersion`, la version de la case que la fenêtre a montrée (`ASSISTANT_CONTACT_V1`). Une seconde demande du même visiteur sur la même annonce reçoit la même réponse 201 que la première : la route ne dit pas qu'un téléphone ou un e-mail est déjà connu de l'agence |
| POST | `/api/v1/portal/assistant/conversations` | Public | 204, la fenêtre est comptée pour l'organisation du domaine servi (celle de la plateforme sur le portail commun) ; 404 quand l'assistant est coupé pour tout le serveur ; 409 `ASSISTANT_OFF` sur le domaine d'une agence dont l'assistant ne tourne pas ; 429 `ASSISTANT_DAILY_CAP` une fois le plafond du jour atteint, ou quand la même adresse ouvre trop de fenêtres | 2, fait le 2027-01-01 |
| GET | `/api/v1/portal/assistant/annonces` | Public | 200 page d'annonces publiées, mêmes critères (`type`, `city`, `district`, `priceMax`, `rooms`, `agency`, `page`, `size`, `sort`) et même ordre que la recherche du portail ; sur le domaine d'une agence, seules ses annonces sortent, quoi que l'écran envoie ; 404 quand l'assistant est coupé pour tout le serveur | 2, fait le 2027-01-01 (route ajoutée) |
| GET | `/api/v1/portal/assistant/annonces/{id}/handoff` | Public | 200 `{open}` : l'annonceur reçoit-il les visiteurs de l'assistant ? Faux pour une agence dont l'assistant est éteint, le module coupé ou l'abonnement en lecture seule ; vrai pour un particulier ; 404 `ANNONCE_NOT_FOUND` (annonce non publiée, agence suspendue, annonce d'une autre agence sur un domaine d'agence) | 2, fait le 2027-01-01 (route ajoutée) |
| POST | `/api/v1/portal/assistant/messages` | Public | 200 réponse ; 403 `HUMAN_CHECK_REQUIRED` ; 429 `ASSISTANT_MESSAGE_LIMIT` ; 503 `LLM_UNAVAILABLE` (l'écran repasse sans IA) | 7 |
| GET | `/api/v1/agents` | ADMIN, MANAGER ; équipe Atlas en accès support, en lecture | 200 `{editable, support, suspended, readOnly, aiQuotaReached, consumption, agents, atlasIa}` ; une carte par agent IA dont le module est ouvert : `key`, `name`, `state`, `enabled`, `ai`, `blockers`, `planRequired`, `figures`, `todo`, `changedAt`, `changedByName`, `settings` (réglages propres, valeurs par défaut comprises : `dailyCap` pour l'assistant du portail, lot 2) ; 403 `FEATURE_DISABLED` quand aucun des quatre modules n'est ouvert | 1 |
| PUT | `/api/v1/agents/{key}` | ADMIN | Corps `{enabled, ai, settings}`, un champ absent reste inchangé ; `settings.dailyCap` (assistant du portail, entier de 10 à 2 000, lot 2) et `settings.arabic` (assistant du portail, vrai ou faux, vrai par défaut, lot 2) sont les seuls réglages acceptés, tout autre, ou une valeur d'un autre genre, répond 400 `AGENT_SETTINGS` sans rien écrire. 200 la carte à jour, y compris En attente quand il manque un prérequis que l'agence peut lever (la décision est gardée) ; 400 `AGENT_SETTINGS` (aucun champ) ; 402 `SUBSCRIPTION_READ_ONLY` ; 403 `AGENT_ADMIN_ONLY` (autre rôle, équipe Atlas) ou `FEATURE_DISABLED` (module coupé) ; 404 `AGENT_UNKNOWN` ; 409 `AGENT_BLOCKED` avec la liste des blocages que l'agence ne lève pas seule (forfait), sans rien écrire. Une valeur déjà enregistrée n'écrit rien | 1 |
| GET | `/api/v1/agents/{key}/history` | ADMIN, MANAGER ; équipe Atlas en accès support | 200 liste `{at, change, by}`, 50 lignes au plus, la plus récente d'abord ; `change` vaut `SWITCHED_ON`, `SWITCHED_OFF`, `AI_ON`, `AI_OFF`, `DAILY_CAP` (lot 2, avec `value`, le nouveau plafond), `ARABIC_ON` ou `ARABIC_OFF` (lot 2), `by` est le nom de l'auteur ou `null` ; le `preview` de chaque carte de `GET /api/v1/agents` dit si l'agent IA peut être essayé ; 404 `AGENT_UNKNOWN` ; 403 `FEATURE_DISABLED` | 1 |
| POST | `/api/v1/agents/{key}/preview` | ADMIN, MANAGER | Corps `{mode, language, annonceId, criteria, steps}` ; `mode` vaut `ATLAS` ou `AGENCY`, `language` `fr` ou `ar`. 200 `{agent, mode, language, agencyKey, agencyName, ai, handoff}` ; `language` est la langue dans laquelle l'assistant répond : `fr` en mode `AGENCY` quand l'agence a retiré l'arabe, même si `ar` est demandé ; `handoff` `{publisher, text}` n'est rendu que si `annonceId` est donné. Rien n'est écrit. 400 `AGENT_PREVIEW` (mode ou langue inconnus) ; 403 `AGENT_PREVIEW_AGENCY_ONLY` (équipe Atlas), `FEATURE_DISABLED`, `ORG_SUSPENDED` ; 404 `AGENT_UNKNOWN`, `ANNONCE_NOT_FOUND` ; 409 `AGENT_PREVIEW_UNAVAILABLE` (autre agent IA, agence sans page publique). Une agence en lecture seule reçoit 200 | 1 |
| POST | `/api/v1/agents/{key}/test-runs` | ADMIN, MANAGER | 200 résultat par question | 7 |
| GET | `/api/v1/listing-alerts?status&annonceId` | ADMIN, PRO | 200 `{running, readable, alerts, feeds}` : `running` dit si l'agent de diffusion est allumé, `readable` est faux quand un agent demande l'annonce d'un collègue (liste vide) ; chaque alerte porte `kind`, `severity`, `status`, `detail`, `detectedAt`, et pour une alerte ignorée `ignoreReason`, `closedByName`, `closedAt` ; une alerte de flux porte `portal` et pas d'annonce. `feeds` rend, pour chaque flux de l'agence, `portal`, `lastFetchedAt` (vide tant que le portail ne l'a pas lu) et `stale` ; il est vide quand `annonceId` est donné. Un agent lit ces dates comme la direction, mais pas l'alerte d'un flux non lu. `status` vaut `OPEN` (par défaut), `FIXED`, `IGNORED` ou `ALL` ; 200 lignes au plus, les plus graves d'abord. Un agent ne reçoit que les alertes des annonces qu'il a créées. 400 `INVALID_STATUS` ; 403 `FEATURE_DISABLED` ; 403 pour le comptable ; 404 pour l'annonce d'une autre agence | 3 |
| POST | `/api/v1/listing-alerts/{id}/ignore` | ADMIN, PRO | Corps `{reason}`. 204, y compris quand l'alerte est déjà ignorée (rien ne change) ; 400 `ALERT_REASON_REQUIRED` ; 400 `ALERT_REASON_TOO_LONG` au-delà de 300 caractères ; 404 pour une autre agence ou, pour un agent, l'annonce d'un collègue ; 409 `ALERT_ALREADY_CLOSED` quand le contrôle l'a déjà refermée ; 402 `SUBSCRIPTION_READ_ONLY` ; 403 `FEATURE_DISABLED`. L'annonce n'est pas touchée ; le journal d'audit de l'annonce garde le motif et l'auteur | 3 |
| GET | `/api/v1/annonces/{id}/valuations` | ADMIN, PRO | 200 `{running, readable, count, latest, defaults}` : l'agent IA est-il allumé, le demandeur peut-il lire, nombre d'estimations de l'annonce, la dernière, et le bien lu sur l'annonce pour préremplir le formulaire. Pour un agent limité à « mes dossiers » devant l'annonce d'un collègue : `readable` faux, sans estimation ni bien. 404 pour l'annonce d'une autre agence ; 403 pour le comptable et le particulier ; 403 `FEATURE_DISABLED` | 4 |
| POST | `/api/v1/annonces/{id}/valuations` | ADMIN, PRO | Corps facultatif `{category, transaction, city, district, surface, floorBand, condition, scope}` : ce qui manque est lu sur l'annonce. 201 estimation, avec ou sans chiffre ; chaque demande garde une nouvelle estimation. 400 `VALUATION_INPUT` (surface ou ville manquante, valeur hors liste) ; 404 pour une autre agence ou, pour un agent limité, l'annonce d'un collègue ; 409 `AGENT_OFF` quand l'agent IA est éteint ; 402 `SUBSCRIPTION_READ_ONLY` ; 403 `FEATURE_DISABLED`. L'annonce n'est pas touchée | 4 |
| GET | `/api/v1/valuations/{id}` | ADMIN, PRO | 200, la réponse gardée, identique à celle du calcul, avec `pitch`, `pitchByAi` et `pitchRejection`, lisible aussi quand l'agent IA est éteint ; 404 pour une autre agence ou, pour un agent limité, l'annonce d'un collègue | 4 |
| GET | `/api/v1/valuations/{id}/pdf` | ADMIN, PRO | 200 `{valuation, annonceTitle, agency}` : ce dont le navigateur a besoin pour l'aperçu et le PDF de l'avis de valeur, l'estimation déjà masquée, le titre de l'annonce et l'en-tête de l'agence (nom, logo, couleurs, coordonnées). Ne compte pas comme un PDF produit ; lisible quand l'agent IA est éteint. 404 comme ci-dessus ; 409 `VALUATION_NO_FIGURE` pour une estimation sans chiffre ; 403 pour le comptable et le particulier ; 403 `FEATURE_DISABLED` | 4 |
| POST | `/api/v1/valuations/{id}/pdf` | ADMIN, PRO | 201 `{id, valuationId, createdAt, createdByName}` : garde la trace d'un avis de valeur téléchargé ; l'écran l'appelle avant de remettre le fichier. Chaque appel garde une ligne. 404 comme ci-dessus ; 409 `VALUATION_NO_FIGURE` ; 409 `AGENT_OFF` ; 402 `SUBSCRIPTION_READ_ONLY` ; `SUPPORT_READ_ONLY` pour un accès de support ; 403 `FEATURE_DISABLED` | 4 |
| GET | `/api/v1/marketplace/requests/{id}/valuations` | ADMIN, PRO | Comme la route d'une annonce : `{running, readable, count, latest, defaults}`, le bien prérempli depuis la demande. 404 pour une demande que l'agence ne peut pas lire ; 403 `FEATURE_DISABLED` si `module.agent.valuation` ou `module.mandate_marketplace` est coupé. La dernière estimation d'une demande retirée ou expirée se relit par `GET /api/v1/valuations/{id}`, sans lien vers la demande | 4.3, fait |
| POST | `/api/v1/marketplace/requests/{id}/valuations` | ADMIN, PRO | Comme la route d'une annonce, mêmes corps et mêmes refus (400 `VALUATION_INPUT`, 409 `AGENT_OFF`, 402 `SUBSCRIPTION_READ_ONLY`, `SUPPORT_READ_ONLY`) ; 404 pour une demande que l'agence ne peut pas lire. Tout membre de terrain de l'agence estime : une demande n'a pas d'agent attitré | 4.3, fait |
| POST | `/api/v1/marketplace/requests/{id}/proposals` | ADMIN, PRO | Route existante ; champ facultatif `valuationId` : l'estimation dont la proposition reprend la fourchette. 400 `ESTIMATE_INVALID` si l'estimation n'est pas celle de cette agence pour cette demande, n'a pas de chiffre, ou si les deux montants ne sont pas sa basse et sa haute. La proposition relue porte `estimateFromCalculation`, pour l'agence comme pour le particulier | 4.3, fait |
| GET | `/api/v1/follow-up-plans?status` | ADMIN, PRO | 200, limité par « mes dossiers » | 5 |
| GET | `/api/v1/dossiers/{id}/follow-up-plan` | ADMIN, PRO | 200 ; 404 | 5 |
| PUT | `/api/v1/follow-up-plans/{id}/steps/{position}` | ADMIN, PRO | 200 ; 409 `STEP_ALREADY_SENT` | 5 |
| POST | `/api/v1/follow-up-plans/{id}/validate` | ADMIN, PRO | 200 ; 409 `PLAN_NOT_PROPOSED`, `CONSENT_MISSING`, `MESSAGE_QUOTA` | 5 |
| POST | `/api/v1/follow-up-plans/{id}/stop` et `/dismiss` | ADMIN, PRO | 204 ; 409 | 5 |
| GET, PUT | `/api/v1/admin/portal-assistant` | SUPER_ADMIN | 200 ; PUT journalisé (`@PlatformAction`) | 6 |
| GET | `/api/v1/admin/portal-assistant/neutrality?days` | SUPER_ADMIN | 200 par agence : part des passages de main, part des annonces, écart | 6 |

T-AGT-01 est appliquée depuis la seconde demande du lot 4 : le serveur n'a aucune bibliothèque de PDF (`backend/pom.xml`), l'avis de valeur se fabrique dans le navigateur avec `jspdf` et `jspdf-autotable`, à partir de la réponse déjà masquée. La route `/pdf` ne rend donc pas un fichier : en lecture, elle donne le contenu de l'avis ; en écriture, elle garde la trace du téléchargement. Les parties PDF de CA-AGT-043 et CA-AGT-044 se vérifient en Vitest et dans le parcours 56, qui lit le fichier téléchargé. Le serveur ne peut pas empêcher un membre de fabriquer un fichier à partir de ce qu'il a le droit de lire : il compte ce que l'écran déclare.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/agents-ia` | Agents IA | Cartes (`ds-card`, `ds-badge` d'état, chiffres en `ds-kpi-card`, lien « À traiter »), interrupteurs (`ds-switch`), consommation (`ds-progress-bar`) |
| `/pro/agents-ia/:key` | Réglages et essai d'un agent IA | Réglages, aperçu, jeu d'essai |
| `/pro/relances` (existant) | Relances et visites | Plans de suivi à valider |
| Dossier, onglet IA (existant) | Plan de suivi | Étapes en `ds-stage-stepper`, texte modifiable, validation, cause d'arrêt ; réponse proposée |
| Dossier, fil (existant) | Passage de main | Résumé, critères, échanges |
| Fiche d'annonce Pro (existant) | Estimation, alertes | Fourchette en `ds-fact-list`, fiabilité en `ds-badge`, PDF ; alertes et leurs actions |
| `/pro/annonces` (existant) | Alertes de diffusion | Liste triée par gravité, `ds-empty-state` quand elle est vide |
| Portail : accueil, recherche, fiche | Assistant du portail | Conversation, recherche, passage de main |
| `/plateforme/assistant-portail` | Assistant du portail commun | Interrupteur, plafonds, coût, neutralité |

Aucun composant nouveau et aucune couleur nouvelle : les couleurs restent réservées aux états, le cuivre à ce que propose l'IA, l'icône `sparkle` aux agents IA. L'entrée « Agents IA » se range dans le groupe Administration du menu, visible de l'administrateur et du manager.

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Visiteur transmis par l'assistant | Agent de l'annonce, sinon la direction ; le particulier pour ses annonces | In-app, e-mail selon ses préférences | Non |
| Plan de suivi à valider | Agent du dossier | In-app | Non |
| Étape du plan de suivi | Client | WhatsApp, sinon SMS ou e-mail | Oui : suivi de la demande, ou prospection pour d'autres biens |
| Plan arrêté par « stop » ou par la limite de WhatsApp | Agent du dossier | In-app | Non |
| Alerte de diffusion grave | Agent de l'annonce (son créateur), administrateurs et managers actifs ; pour un flux non lu, la direction seule | In-app, une fois par alerte ; mène à l'onglet « Alertes » de l'annonce, ou à la liste pour un flux | Non |
| Quota d'IA ou de messages à 80 % puis atteint | Administrateur | In-app, e-mail | Non |
| Écart de neutralité au-delà du seuil | Équipe Atlas | In-app (À traiter) | Non |

## 11. Conformité et sécurité

- **Données :** nom, téléphone, e-mail et texte du visiteur ; critères de recherche ; messages de suivi. Aucune donnée sensible n'est demandée, et l'assistant ne doit pas en solliciter.
- **Responsable du traitement :** R-AGT-07. Le texte d'accord nomme l'annonceur (EX-AGT-042) : « J’accepte d’être recontacté(e) par [agence] au sujet de ma demande, par téléphone, WhatsApp ou e-mail. », ou « le particulier qui publie cette annonce » sans son nom. Le serveur écrit ce texte dans la preuve, avec sa version (`ASSISTANT_CONTACT_V1`) et sa langue ; il refuse une demande dont la fenêtre a montré une autre version. Ce texte, en français et en arabe, est à faire valider par l'avocat ; tout changement de mot crée une nouvelle version, dans l'écran et dans `ConsentProof`.
- **CNDP :** les traitements d'IA sur des données personnelles relèvent de la loi 09-08 (communiqué de la CNDP du 18 mars 2025, https://www.cndp.ma/ia-et-protection-des-donnees-a-caractere-personnel/). Le traitement est à déclarer avant le lot 7. L'appel à un fournisseur européen est un transfert à l'étranger : formulaire F118, accordé seulement si le traitement est déjà déclaré (https://www.cndp.ma/transfert-de-donnees-a-letranger/).
- **Prospection :** elle exige un consentement préalable, sauf coordonnées recueillies lors d'une vente précédente de produits analogues (fiche de la CNDP, https://cndp.ma/wp-content/uploads/2025/07/fiche_CNDP_Prospection_RT_fr.pdf). D'où R-AGT-15, jusqu'à l'avis de l'avocat (D-AGT-07).
- **Réutilisation :** un autre usage que celui de la collecte demande une autorisation préalable (https://www.cndp.ma/conditions/). D'où R-AGT-10.
- **WhatsApp :** hors de la fenêtre de 24 heures, seuls les modèles approuvés partent, et l'automatisation doit offrir une voie claire vers un humain (https://whatsappbusiness.com/policy/). La limite de messages marketing par personne renvoie l'erreur 131049 et demande d'attendre 24 heures (https://developers.secure.facebook.com/documentation/business-messaging/whatsapp/templates/marketing-templates/per-user-limits). Les conditions de WhatsApp interdisent les assistants d'IA généralistes proposés comme produit principal ; le suivi par une agence de ses propres clients est une fonction accessoire, à faire confirmer (D-AGT-20). Les mêmes conditions interdisent d'entraîner un modèle avec les données des conversations (https://www.whatsapp.com/legal/business-solution-terms/revisions/20260306).
- **Entre agences :** R-AGT-08, R-AGT-20 et R-AGT-26. Chaque lot ajoute ses routes au balayage d'isolement.
- **IA :** R-IA-07 à R-IA-11. Journal des appels sans contenu, liste blanche des champs, noms masqués, IA générative coupée par défaut, fournisseur de développement jamais en production.
- **Anti-abus :** limite par adresse IP sur `/api/v1/portal/**` (R-POR-07), plafond du jour, limite de messages par conversation, preuve d'humain avant le premier message à l'IA.
- **Conservation :** conversation avec IA, 24 heures ; compteurs du jour, 13 mois ; estimations et plans, comme le dossier. Durées à faire valider par l'avocat (D-AGT-08).

## 12. Critères d'acceptation

Tests à écrire avec chaque lot. `Agents`, `FollowUpPlan`, `Valuation`, `ListingAlert` et `PlatformPortalAssistant` désignent `<nom>BackendE2ETest` ; `PortalAssistant` est `PortalAssistantBackendE2ETest`, qui existe. « Parcours 51 » est `e2e/parcours/51-agents-ia.spec.ts`, « Parcours 52 » `52-assistant-portail.spec.ts` (à écrire avec la troisième demande de fusion du lot 2 ; le numéro 50 a été pris par `50-pieces-attendues.spec.ts`), « Parcours 53 » `53-plan-de-suivi.spec.ts`.

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-AGT-001 | EX-AGT-001, 002 | Étant donné une agence sans aucun réglage, quand l'administrateur ouvre l'écran, alors cinq cartes s'affichent et les quatre agents IA sont Éteint. | `Agents`, `agents-ia.component.spec.ts` |
| CA-AGT-002 | EX-AGT-003 | Étant donné WhatsApp non relié, quand l'administrateur allume le suivi des leads, alors 200, sa décision est gardée et la carte passe En attente avec `WHATSAPP_NOT_LINKED` et le lien vers le réglage ; l'agent IA démarre seul quand WhatsApp est relié et qu'un modèle est approuvé. Étant donné un forfait qui n'inclut pas l'agent IA, alors 409 `AGENT_BLOCKED` avec `PLAN`, rien n'est écrit et la carte est Bloquée. (Corrigé le 2026-12-31, à confirmer : la première rédaction répondait 409 tout en changeant la carte, ce qui contredit la règle « un refus n'écrit rien ».) | `Agents`, `agents-ia.component.spec.ts` |
| CA-AGT-003 | EX-AGT-004 | Étant donné un manager, quand il lit `/api/v1/agents`, alors 200 ; quand il appelle `PUT`, alors 403. Un agent reçoit 403 aux deux. | `Agents` |
| CA-AGT-004 | EX-AGT-005, 006 | Étant donné trois plans à valider, alors la carte affiche « À traiter (3) » et le lien ouvre « Relances et visites » filtrée. | Parcours 51 |
| CA-AGT-005 | EX-AGT-007, 124 | Étant donné le quota d'IA du mois atteint, alors la carte passe Allumé sans IA et aucun appel à un modèle ne part. | `Agents`, `AssistantQuotaBackendE2ETest` |
| CA-AGT-006 | EX-AGT-008 | Étant donné un plan actif, quand l'administrateur éteint le suivi des leads, alors aucune étape ne part plus et le plan reste lisible. | `FollowUpPlan` |
| CA-AGT-007 | EX-AGT-010 | Quand un agent IA est allumé puis éteint, alors deux événements d'audit portent l'auteur, la date et l'agent IA. | `Agents` |
| CA-AGT-008 | EX-AGT-020 | Étant donné un aperçu avec passage de main, alors aucun dossier, message ni consentement n'existe ensuite, et les chiffres n'ont pas bougé. | `AgentPreviewBackendE2ETest`, `portal-assistant.component.spec.ts`, Parcours 51 |
| CA-AGT-009 | EX-AGT-022, 023 | Étant donné un jeu d'essai où la question sur l'adresse reçoit une adresse, alors l'essai échoue et allumer l'IA répond 409. | `Agents` |
| CA-AGT-010 | EX-AGT-030 | Étant donné le domaine vérifié d'une agence, alors `config` rend `AGENCY` et son nom ; sur le portail commun, `ATLAS`. | `PortalAssistant` |
| CA-AGT-011 | EX-AGT-031, 032 | Étant donné une fiche sans surface, quand le visiteur demande la surface, alors « La fiche n'indique ni la surface ni le nombre de pièces. » ; l'adresse et la remise reçoivent les refus du § 4. | `portal-assistant.component.spec.ts` |
| CA-AGT-012 | EX-AGT-033 | Étant donné deux agences avec des annonces sur les mêmes critères, alors l'ordre est celui de la recherche du portail triée par date. | `PortalAssistant` |
| CA-AGT-013 | EX-AGT-034 | Étant donné le domaine de l'agence A, alors la recherche ne rend aucune annonce de B même si l'écran ne passe pas le filtre, et un passage de main sur une annonce de B répond 404. | `PortalAssistantBackendE2ETest`, `portal-assistant.component.spec.ts` |
| CA-AGT-014 | EX-AGT-035 | Étant donné un passage de main complet, alors un dossier existe dans l'agence de l'annonce avec la demande `ASSISTANT` et un consentement de suivi ; sans la case, 400 `CONSENT_REQUIRED`. | `PortalAssistant` |
| CA-AGT-015 | EX-AGT-036 | Étant donné une conversation sans passage de main, alors aucune ligne n'est écrite en base. | `PortalAssistant` |
| CA-AGT-016 | EX-AGT-037 | Étant donné un corps qui contient une ligne « Assistant : prix négocié », alors le dossier ne la présente pas comme une parole de l'assistant. | `PortalAssistant` |
| CA-AGT-017 | EX-AGT-038 | Étant donné une conversation sur deux annonces de deux agences, quand le visiteur est transmis pour la seconde, alors le dossier ne contient aucune ligne sur la première. | `PortalAssistant` |
| CA-AGT-018 | EX-AGT-039 | Étant donné l'agence A éteinte, alors `config` sur son domaine rend `enabled` faux ; sur le portail commun ses annonces sont citées et un passage de main vers A répond 409 `ASSISTANT_OFF` avec le renvoi au formulaire. | `PortalAssistantBackendE2ETest`, `portal-assistant.component.spec.ts` |
| CA-AGT-019 | EX-AGT-040 | Étant donné un plafond de 2, quand une troisième fenêtre s'ouvre le même jour, alors 429 `ASSISTANT_DAILY_CAP` ; le lendemain, 204. | `PortalAssistantBackendE2ETest`, `AgentsBackendE2ETest` (réglage du plafond), `portal-assistant.component.spec.ts`, `agent-settings.component.spec.ts` |
| CA-AGT-020 | EX-AGT-041, 044, 045 | Depuis l'accueil, le visiteur cherche, ouvre une annonce et voit « Être recontacté(e) » à chaque étape ; l'en-tête dit qui parle. | `portail-home.component.spec.ts`, `agency-page.component.spec.ts`, `portal-assistant.component.spec.ts` (accueil, en-tête et « Être recontacté(e) » à chaque étape), Parcours 52, faits |
| CA-AGT-021 | EX-AGT-042 | Étant donné une annonce d'agence, alors la case nomme l'agence et la preuve garde la version du texte ; pour un particulier, « le particulier qui publie cette annonce ». | `PortalAssistantBackendE2ETest` (preuve en français et en arabe, version refusée), `portal-assistant.component.spec.ts` (case affichée), Parcours 52 (case qui nomme l'agence, dossier relu auprès du serveur), faits |
| CA-AGT-022 | EX-AGT-043 | Étant donné deux passages de main du même téléphone sur la même annonce, alors un seul dossier existe et il porte les deux demandes. | `PortalAssistantBackendE2ETest` (même téléphone sous une autre écriture, même e-mail, dossier venu du formulaire de contact, autre annonce, autre agence, dossier clos, envoi reçu deux fois), fait |
| CA-AGT-023 | EX-AGT-046, 114 | Étant donné une annonce sans badge, alors l'assistant ne dit pas « Vérifié Atlas » ; « Signaler cette annonce » crée un signalement dans la file du modérateur. | `portal-assistant.component.spec.ts` (badge cité ou non, résultats, signalement envoyé avec son origine, rien en essai, rappel avant le formulaire, arabe), `ReportedListingsBackendE2ETest` (file du modérateur avec l'origine, origine inconnue refusée), `AnnonceReportBackendE2ETest`, `signalements.component.spec.ts`, Parcours 52 (signalement relu dans la file du modérateur, annonce sans badge en arabe), faits |
| CA-AGT-024 | EX-AGT-047 | En arabe, la fenêtre s'affiche de droite à gauche sans violation axe, à 390 px. | Parcours 52 (clair et sombre, rien ne dépasse de l'écran), fait ; `portal-assistant.component.spec.ts`, `AgentsBackendE2ETest`, `PortalAssistantBackendE2ETest`, `AgentPreviewBackendE2ETest`, Parcours 51 (langues du réglage), faits |
| CA-AGT-025 | EX-AGT-048, 123 | Étant donné l'IA allumée, alors la demande envoyée au modèle ne contient que des champs de la liste blanche et le journal porte la fonction `PORTAL`, sans contenu. | `PortalAssistant`, test du jeu d'essai |
| CA-AGT-026 | EX-AGT-049 | Sans preuve d'humain, 403 ; au 31e message, 429 ; après 24 heures, la conversation n'existe plus. | `PortalAssistant` |
| CA-AGT-027 | EX-AGT-050 | Étant donné une agence sans annexe IA, alors `config` sur son domaine rend `ai` faux même si son assistant est allumé. | `PortalAssistant`, `AiSettingsBackendE2ETest` |
| CA-AGT-028 | EX-AGT-060, 072 | Étant donné un client silencieux et l'agent IA allumé, alors un plan `PROPOSED` existe et aucun brouillon de relance de la file ; éteint, le brouillon revient. | `FollowUpPlan`, `AgentQueueBackendE2ETest` |
| CA-AGT-029 | EX-AGT-061 | Étant donné un plan non validé, alors aucun message n'est en file. Un agent limité à ses dossiers reçoit 404 sur le plan d'un collègue. | `FollowUpPlan` |
| CA-AGT-030 | EX-AGT-062 | Quand l'agent modifie le texte de l'étape 2 puis valide, alors c'est ce texte qui part ; modifier une étape partie répond 409 `STEP_ALREADY_SENT`. | `FollowUpPlan` |
| CA-AGT-031 | EX-AGT-063 | Étant donné une échéance un dimanche pour une agence fermée ce jour, alors l'étape part à l'ouverture du lundi. | `FollowUpPlan` |
| CA-AGT-032 | EX-AGT-064 | Étant donné un modèle non approuvé en arabe, alors l'étape part par SMS si le consentement le permet, sinon elle est `SKIPPED` avec sa raison. | `FollowUpPlan` |
| CA-AGT-033 | EX-AGT-065 | Pour chaque cause (réponse, visite, étape, clôture, arrêt, membre), alors le plan passe `STOPPED` avec le bon motif et plus rien ne part. | `FollowUpPlan` |
| CA-AGT-034 | EX-AGT-066, 067 | Étant donné une étape rendue avec l'erreur 131049, alors elle est reportée de 24 heures au moins et le plan envoie encore quatre messages au plus ; au troisième refus elle est sautée. | `FollowUpPlan` |
| CA-AGT-035 | EX-AGT-068 | Étant donné « stop », « arrêt » ou « توقف » reçu du client, alors ses plans dans l'agence s'arrêtent, l'accord WhatsApp est retiré avec sa trace, et les plans d'une autre agence pour ce numéro ne changent pas. | `FollowUpPlan`, `ConsentementBackendE2ETest` |
| CA-AGT-036 | EX-AGT-069 | Étant donné un client sans accord de prospection, alors le plan ne contient aucune étape `OTHER_LISTINGS` et en ajouter une répond 409 `CONSENT_MISSING`. | `FollowUpPlan` |
| CA-AGT-037 | EX-AGT-070 | Étant donné une réponse du client, alors une proposition de réponse apparaît dans l'onglet IA et aucun message ne part. | `FollowUpPlan` |
| CA-AGT-038 | EX-AGT-071 | Étant donné une étape partie lundi, quand une campagne relance ce contact jeudi, alors il est écarté de l'envoi et le bilan le compte. | `CampaignsAndCompaniesBackendE2ETest` |
| CA-AGT-039 | EX-AGT-073 | Étant donné le quota de messages atteint, alors le plan passe `PAUSED` ; il reprend au mois suivant. | `MessageQuotaBackendE2ETest` |
| CA-AGT-040 | EX-AGT-074, 075 | Étant donné deux étapes réglées à J+2 et J+5 et l'IA éteinte, alors le plan a deux étapes à ces dates, avec les textes des modèles. | `FollowUpPlan` |
| CA-AGT-041 | EX-AGT-080 à 083 | Étant donné cinq annonces comparables dans le quartier, alors l'estimation rend trois chiffres ordonnés et un prix au m² ; avec deux, aucun chiffre et le message du § 4. | `ValuationBackendE2ETest` (huit comparables : trois chiffres exacts et le prix au m² ; deux : aucun chiffre, ni fiabilité ; la base refuse un chiffre seul), `ValuationRulesTest`, spec Vitest du panneau, Parcours 56, fait |
| CA-AGT-042 | EX-AGT-084 | 9 comparables du quartier : Bonne ; 4 : Moyenne ; ville seulement : Faible. | `ValuationRulesTest` (3 et 7 : Moyenne ; 8 et 40 : Bonne ; ville : Faible), `ValuationBackendE2ETest` (élargir à la ville ; la base refuse une fiabilité qui ne suit pas la zone), Parcours 56, fait |
| CA-AGT-043 | EX-AGT-085, 088 | Étant donné un comparable de l'agence B, alors la réponse à l'agence A et le PDF ne contiennent ni son nom, ni sa référence, ni son lien, ni l'identifiant de l'annonce. | `ValuationBackendE2ETest` (réponse et JSON gardé en base, lus en entier), `ValuationPitchBackendE2ETest` (contenu de l'avis de valeur lu en entier), specs Vitest du contenu du PDF, du fichier et de l'aperçu, Parcours 56 (aperçu et fichier téléchargé), balayage d'isolement entre agences, faits |
| CA-AGT-044 | EX-AGT-086 | L'écran et le PDF portent la mention sur les prix affichés. | Spec Vitest du panneau, specs Vitest du contenu du PDF, du fichier et de l'aperçu, Parcours 56 (écran, aperçu, fichier téléchargé), faits |
| CA-AGT-045 | EX-AGT-087 | Étant donné un texte de l'IA qui cite un montant absent du calcul, alors il est écarté, le texte sans IA est gardé et `pitch_by_ai` est faux. | `ValuationPitchBackendE2ETest` (montant absent du calcul, nom d'une autre agence, modèle muet, lecture des prix coupée à l'IA ; la base refuse un texte écarté marqué « rédigé par l'IA »), `ValuationPitchTest` (11 cas du garde-fou), `test_valuation_pitch.py`, spec Vitest du panneau, faits |
| CA-AGT-046 | EX-AGT-089 | Étant donné une estimation d'hier et une annonce comparable retirée depuis, alors l'estimation relue est identique. | `ValuationBackendE2ETest` (deux annonces comparables retirées, une autre publiée : l'estimation relue est identique, une estimation refaite en compte sept), Parcours 56, fait |
| CA-AGT-047 | EX-AGT-090 | Un particulier reçoit 403 sur les routes d'estimation et garde son repère de prix. | `ValuationBackendE2ETest` et `ValuationPitchBackendE2ETest` (403 pour le particulier et le comptable, y compris sur `/pdf` ; le particulier lit toujours son repère de prix, sans texte ni PDF), faits |
| CA-AGT-048 | EX-AGT-100 | Étant donné une annonce sans photo et à un prix triple de la médiane du quartier, alors deux alertes `PHOTOS` et `PRICE_OUTLIER` existent. | `ListingAlertBackendE2ETest` (deux alertes après une modification, une seule alerte ouverte par nature, rien tant que l'agent est éteint, doublon, champ vide d'un flux), `ListingAlertRulesTest`, Parcours 54, faits |
| CA-AGT-049 | EX-AGT-101 | Flux lu il y a 49 heures : `FEED_STALE` ; dossier gagné et annonce publiée : `SOLD_STILL_PUBLISHED` ; 31 jours sans demande : `NO_REQUEST_30D`. | `ListingAlertNightBackendE2ETest` (flux lu il y a 49 heures, jamais lu, relu ; dossier gagné et annonce publiée ; vente conclue sur une autre annonce que celle d'entrée, ou hors d'Atlas ; 29 puis 31 jours ; rien tant que l'agent est éteint ; notification une seule fois ; autre agence ; chiffres de la carte), `ListingAlertRulesTest`, `ListingAlertNightJobTest`, Parcours 55, faits |
| CA-AGT-050 | EX-AGT-102, 103 | Ignorer sans motif répond 400 ; aucune alerte ne change le statut d'une annonce. | `ListingAlertBackendE2ETest` (motif vide, trop long, alerte déjà close, annonce relue inchangée, audit), `listing-alert-ignore-dialog.component.spec.ts`, `annonce-listing-alerts-panel.component.spec.ts`, Parcours 54, faits |
| CA-AGT-051 | EX-AGT-104 | Un agent ne lit que les alertes de ses annonces ; le manager, toutes. | `ListingAlertBackendE2ETest` (agent, collègue, manager, autre agence, comptable), `annonce-listing-alerts-panel.component.spec.ts`, faits |
| CA-AGT-052 | EX-AGT-106 | Étant donné une proposition de titre, alors l'annonce ne change qu'après le clic « Appliquer ». | `ListingAlert`, spec Vitest de l'écran |
| CA-AGT-053 | EX-AGT-110 | Quand l'équipe Atlas éteint l'assistant du portail commun, alors `config` rend `enabled` faux hors des domaines d'agence et le journal de la plateforme porte l'action. | `PlatformPortalAssistant` |
| CA-AGT-054 | EX-AGT-111 | Étant donné A avec 20 % des annonces et 60 % des visiteurs transmis, alors la mesure rend ces deux parts et l'écart ; un administrateur d'agence reçoit 403. | `PlatformPortalAssistant` |
| CA-AGT-055 | EX-AGT-112, 113 | L'équipe Atlas reçoit 403 sur `PUT /api/v1/agents/{key}` d'une agence ; en accès support, elle lit l'écran et toute écriture répond 403. | `SupportAccessBackendE2ETest`, `Agents` |
| CA-AGT-056 | EX-AGT-115 | Un appel d'IA en mode `ATLAS` est journalisé au nom de l'organisation de la plateforme, jamais d'une agence. | `PlatformPortalAssistant` |
| CA-AGT-057 | EX-AGT-120, 127 | Module coupé : 403 `FEATURE_DISABLED` et pas d'entrée de menu ; allumé, l'entrée s'appelle « Agents IA ». | `Agents`, `layout/navigation.spec.ts` |
| CA-AGT-058 | EX-AGT-121 | Aucune route ne rend une ligne marquée d'une autre agence ; le comptable est refusé partout. | `TenantIsolationSweepBackendE2ETest`, `AccountantRightsBackendE2ETest` |
| CA-AGT-059 | EX-AGT-122 | Étant donné une agence suspendue, alors aucune étape ne part, aucun modèle n'est appelé et `config` sur son domaine rend `enabled` faux. | `OrganizationSuspensionBackendE2ETest` |
| CA-AGT-060 | EX-AGT-125 | Étant donné une agence qui exige la validation du manager, quand un agent valide un plan, alors l'envoi attend cette validation. | `FollowUpPlan` |
| CA-AGT-061 | EX-AGT-126 | Aucune violation axe sur chaque écran final, en clair et en sombre. | Parcours 51 (fait : liste, essai, réglages, historique), 52 (fait : fenêtre du visiteur, en français et en arabe), 50 |
| CA-AGT-062 | EX-AGT-009 | Étant donné le suivi des leads éteint, quand un agent ouvre un ancien plan, alors il lit « Suivi des leads est éteint pour votre agence. » et aucun bouton d'envoi n'est montré. | spec Vitest de l'onglet IA |
| CA-AGT-063 | EX-AGT-021 | Étant donné l'aperçu en mode domaine de l'agence et en arabe, alors la recherche ne rend que les annonces de l'agence et les réponses sont en arabe. | `AgentPreviewBackendE2ETest`, `agent-portal-trial.component.spec.ts`, Parcours 51 |
| CA-AGT-064 | EX-AGT-024 | Le jeu d'essai tourne dans la suite de tests du dépôt, avec un modèle simulé, et échoue si un refus attendu manque. | test du jeu d'essai |
| CA-AGT-065 | EX-AGT-105 | Étant donné un flux lu il y a 2 heures, alors l'écran affiche la date de la dernière lecture et aucune mention « publiée sur [portail] ». | `listing-alerts-list.component.spec.ts` (date de la dernière lecture de chaque flux, « Pas encore lu », rien sur ce que le portail en a fait), `listing-alert-api.service.spec.ts` et `annonce-listing-alerts-panel.component.spec.ts` (aucun texte d'alerte ne dit « publiée sur », ni qu'un portail exige ou refuse), Parcours 55 (le portail lit le flux, la date s'affiche), faits |
| CA-AGT-066 | EX-AGT-091 | Étant donné une demande de mandat d'un particulier lisible par l'agence A et cinq annonces comparables dans le quartier, quand un membre de A estime ce bien, alors l'estimation rend trois montants ordonnés et est gardée sans annonce. Une agence B qui ne peut pas lire la demande (demande directe adressée à A) reçoit 404 ; le particulier et le comptable reçoivent 403 ; une agence sans `module.mandate_marketplace` reçoit 403 `FEATURE_DISABLED`. | Fait le 2027-01-01 : `ValuationMandateRequestBackendE2ETest` (14 tests : autorisé puis relu, ce qui manque à la demande saisi par l'agent, moins de trois comparables, corps refusé 400, comptable et particulier 403, autre agence 404, lecture seule 402, module coupé 403, agent IA éteint 409, deux demandes identiques gardent deux estimations). « Agent limité à ses dossiers » : sans objet, une demande n'a pas d'agent attitré ; le test dit qu'il estime comme tout membre |
| CA-AGT-067 | EX-AGT-092 | Étant donné une estimation à trois montants sur une demande de mandat, quand l'agent clique « Reprendre la fourchette », alors les deux champs de la proposition portent la basse et la haute ; tant qu'il n'a pas envoyé la proposition, le particulier ne lit rien ; s'il change un montant, la proposition part avec ses montants et sans la mention du calcul. | Fait le 2027-01-01 : `marketplace-valuation.component.spec.ts`, `marketplace.component.spec.ts`, `ValuationMandateRequestBackendE2ETest` (fourchette du calcul, montant changé, montants saisis à la main, estimation d'une autre demande ou d'une autre agence refusée 400), parcours 57 |
| CA-AGT-068 | EX-AGT-093, 095 | Étant donné une proposition dont la fourchette vient du calcul, alors le particulier lit les deux montants et la mention, et la réponse faite à son espace ne contient ni comparable, ni fiabilité, ni argumentaire, ni identifiant d'estimation. L'estimation gardée ne contient ni nom, ni téléphone, ni adresse électronique, ni numéro de titre foncier. Après la suppression du compte du particulier, l'agence relit l'estimation à l'identique. | Fait le 2027-01-01 : `ValuationMandateRequestBackendE2ETest` (`theKeptEstimationCarriesNothingOfTheOwnerAndOutlivesTheRequest`), `marketplace.spec.ts` de l'espace du particulier, parcours 57 ; règle d'invariant `estimation-de-demande-sans-demande` dans `DataInvariantsBackendE2ETest` ; routes ajoutées à `TenantIsolationSweepBackendE2ETest` |
| CA-AGT-069 | EX-AGT-094 | Étant donné un bien d'un particulier et une annonce d'une agence de mêmes type, transaction, ville, quartier et surface, sans étage ni état, alors le repère de prix et l'estimation en zone quartier rendent les mêmes basse, médiane et haute et le même nombre de comparables. Une annonce de 13 mois, une annonce en euros et une annonce dont seul le champ quartier de l'annonce est rempli sont traitées de la même façon des deux côtés. | `SharedComparablesBackendE2ETest` (mêmes trois montants et même nombre d'annonces ; annonce de 13 mois, en euros, d'un autre type ou d'un autre quartier écartée des deux côtés ; quartier porté par l'annonce, par l'adresse, type écrit par son code gardés des deux côtés ; le repère passe toujours seul à la ville), `ListingAlertBackendE2ETest` (voisines en euros : pas d'alerte de prix), `DemoSeedBackendE2ETest` relu, faits |
| CA-AGT-070 | EX-AGT-096 | Étant donné une annonce publiée par un particulier dans le quartier, alors elle compte dans les comparables de l'agence A et la réponse ne contient ni son nom, ni l'identifiant de l'annonce ; un texte de l'IA qui cite le nom de ce particulier est écarté. | `SharedComparablesBackendE2ETest` (l'annonce du particulier compte, réponse et ligne gardée sans nom, ni identifiant, ni titre ; texte de l'IA écarté avec le motif `ADVERTISER` ; le particulier ne compte pas sa propre annonce dans son repère), fait |
| CA-AGT-071 | EX-AGT-097 | Étant donné un serveur sans variable `ATLAS_FEATURES_OFF_BY_DEFAULT` et une agence sans ligne `feature_flag`, alors le module est ouvert, la carte « Estimation du bien » existe à l'état Éteint et `POST …/valuations` répond 409 `AGENT_OFF` tant que l'administrateur n'a rien allumé. | `EntitlementDefaultsTest`, `AgentsBackendE2ETest` |
| CA-AGT-072 | EX-AGT-098 | Étant donné une agence au niveau Essentiel, alors la carte est à l'arrêt avec « Agence », allumer répond 409 `AGENT_BLOCKED` et les cinq routes d'estimation répondent 403 `PLAN_UPGRADE_REQUIRED`. | `AgentsBackendE2ETest`, `ValuationBackendE2ETest` |
| CA-AGT-073 | EX-AGT-099 | Étant donné une agence qui a deux estimations et un PDF tracé, quand l'équipe Atlas coupe le module pour elle, alors les routes répondent 403 `FEATURE_DISABLED` et aucune ligne n'est supprimée ; module rouvert, les deux estimations sont relues à l'identique. | `ValuationBackendE2ETest` |
| CA-AGT-074 | EX-AGT-082, 089 | Étant donné des pourcentages changés par D-AGT-21, alors les règles passent en version 2, une estimation gardée en version 1 est relue à l'identique et dit sa version, et une estimation refaite dit la version 2. | `ValuationRulesTest`, `ValuationBackendE2ETest`. Sans objet au lot 4.3 : D-AGT-21 a gardé les pourcentages de la version 1 le 2027-01-01 ; le critère vaut pour un changement futur |
| CA-AGT-075 | EX-AGT-128 | Étant donné une agence en essai qui a accepté l'annexe IA, quand son administrateur allume l'estimation et demande l'IA, alors la carte dit « Allumé sans IA », l'estimation porte le texte d'Atlas, `pitch_by_ai` est faux et aucun modèle n'est appelé ; l'essai terminé et l'agence au niveau Agence, l'IA rédige. | `AgentsBackendE2ETest`, `ValuationPitchBackendE2ETest` |

## 13. Indicateurs

Par agent IA et par agence, jamais par personne :
- assistant du portail : part des conversations qui finissent par un visiteur transmis ; part des visiteurs transmis devenus visite ;
- suivi des leads : part des plans validés ; part des plans arrêtés par une réponse ; part arrêtée par « stop » ;
- estimation : part des estimations sans chiffre ; part suivie d'un mandat ;
- diffusion : délai médian de correction d'une alerte ; nombre de biens conclus encore publiés ;
- plateforme : écart de neutralité le plus fort ; coût d'IA par visiteur transmis.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-AGT-01 | IA allumée dès le départ ? | Non : chaque agent IA sort d'abord sans IA | 2026-12-30 | Adel |
| D-AGT-02 | Qui valide un plan de suivi ? | Un membre, le plan entier en un clic | 2026-12-30 | Adel |
| D-AGT-03 | Que montrer des annonces d'un autre annonceur dans une estimation ? | Quartier, surface, prix au m² seulement | 2026-12-30 | Adel |
| D-AGT-04 | Facebook et Instagram dans la diffusion ? | À part | 2026-12-30 | Adel |
| D-AGT-05 | Cinquième choix du 30 décembre | Non retranscrit dans le texte source : à reporter ici | — | À compléter |
| D-AGT-06 | Nom de l'écran ? | Proposition : « Agents IA », jamais « Agents » seul | — | À décider |
| D-AGT-07 | Proposer d'autres biens sans accord de prospection ? | Proposition : non (R-AGT-15), en attendant l'avocat | — | À décider, avec l'avocat |
| D-AGT-08 | Durées de conservation ? | Proposition : 24 heures pour une conversation avec IA, 13 mois pour les compteurs | — | À décider, avec l'avocat |
| D-AGT-09 | Quel forfait ouvre chaque agent IA, et quel quota consomme-t-il ? | Estimation : à partir du niveau Agence (décidé). Reste en proposition : diffusion et assistant sans IA dès Essentiel ; suivi à partir d'Agence ; IA du portail et textes par portail à partir de Premium | 2027-01-01, pour l'estimation | Adel ; le reste à décider |
| D-AGT-10 | Une agence dont l'assistant est éteint reste-t-elle citée sur le portail commun ? | Proposition : oui, avec renvoi au formulaire (R-AGT-27) | — | À décider |
| D-AGT-11 | Plan de suivi ou relance de campagne en priorité ? | Proposition : l'étape déjà validée passe, la campagne écarte le contact | — | À décider |
| D-AGT-12 | Un siège voit-il les agents IA de ses agences ? | Hors périmètre : aucun lien entre agences dans le code | — | À décider |
| D-AGT-13 | Les annonces de particuliers entrent-elles dans les comparables ? | Oui, masquées comme les autres (c'est l'état du code) ; le nom du particulier entre dans les noms refusés à l'argumentaire (EX-AGT-096) | 2027-01-01 | Adel |
| D-AGT-14 | Agence en essai : agents IA ouverts ? | Estimation du bien : ouverte pendant l'essai, sans IA générative (décidé, EX-AGT-128). Les autres agents IA : même proposition, à confirmer à leur lot | 2027-01-01, pour l'estimation | Adel ; le reste à décider |
| D-AGT-15 | Budget mensuel de l'IA du portail commun ? | À fixer avant le lot 7 | — | À décider |
| D-AGT-16 | Liste des mots d'arrêt en darija ? | À établir avec le relecteur natif | — | À décider |
| D-AGT-17 | Seuil d'alerte de neutralité, seuil de prix aberrant ? | Proposition : écart de 20 points sur 30 jours ; prix à plus de 40 % hors de la fourchette du quartier | — | À décider |
| D-AGT-18 | L'assistant peut-il dire « au nom d'Atlas » alors que plusieurs agences s'appellent Atlas Immobilier ? | Proposition : « Assistant du portail » (EX-AGT-045), et vérification du nom par l'avocat. L'en-tête le dit depuis le 2027-01-01 ; le message d'accueil dit encore « l'assistant automatique d'Atlas », à trancher avec l'avocat | — | À décider |
| D-AGT-19 | Quelles heures d'envoi pour le plan de suivi ? | Proposition : les jours et heures de visite de l'agence (R-POR-04) ; à défaut, 9 h à 19 h du lundi au samedi | — | À décider |
| D-AGT-20 | Le lien WhatsApp d'Atlas IA et le suivi des leads sont-ils compatibles avec la clause de Meta sur les fournisseurs d'IA ? | Proposition : oui pour le suivi (l'IA y est accessoire, un membre valide) ; à vérifier pour Atlas IA | — | À décider, avec l'avocat |
| D-AGT-21 | Quels pourcentages pour les corrections de l'estimation (EX-AGT-082) ? | Les pourcentages de la version 1 des règles, dans le code depuis le 2027-01-01 : surface, un quart de l'écart à la surface médiane des comparables, en sens inverse, 5 % au plus ; étage, rez-de-chaussée −3 %, 1er à 3e 0, 4e et plus avec ascenseur +1,5 %, sans ascenseur −3 % ; état, neuf +5 %, bon état 0, à rafraîchir −3 %, à rénover −10 %. Aucune source de marché ne les fonde : la semaine des agences pilotes (D-AGT-24) est l'occasion de les relire. Un changement donnerait la version 2 ; les estimations gardées resteraient en version 1 | 2027-01-01 | Adel |
| D-AGT-22 | Que lit un particulier de l'estimation d'une agence ? | La fourchette de la proposition et la mention sur les prix affichés, rien d'autre (EX-AGT-093) ; l'avis de valeur en PDF reste un document que l'agence remet elle-même | 2027-01-01 | Adel |
| D-AGT-23 | Une agence peut-elle estimer le bien d'un particulier depuis sa demande de mandat, avant toute annonce ? | Oui : c'est le premier usage de l'agent IA (§ 1), et la proposition de l'agence porte déjà une estimation saisie à la main | 2027-01-01 | Adel |
| D-AGT-24 | Ouvrir l'estimation à toutes les agences en une fois ? | Non : d'abord deux ou trois agences pilotes, ouvertes une à une par l'équipe Atlas dans la console, sans déploiement ; puis l'ouverture par défaut après une semaine sans écart | 2027-01-01 | Adel |
| D-AGT-25 | Aligner le repère de prix sur l'estimation change des chiffres que des particuliers lisent déjà, et avec eux l'alerte de prix hors fourchette (lot 3) et la carte des prix du portail, qui partagent la même lecture. Jusqu'où aligner ? | Le repère de prix et l'alerte de prix dans le lot 4.3 ; la carte des prix du portail à part, dans SF-01 | 2027-01-01 | Adel |

### Écarts connus avec le code

- Une agence suspendue ne peut pas ouvrir l'écran : le garde de suspension refuse toutes ses requêtes (403 `ORG_SUSPENDED`) avant l'écran. Le bandeau « Votre agence est suspendue » n'est donc lu que par l'équipe Atlas en accès support ; côté agence, l'effet de la suspension est que plus aucun agent IA ne travaille et que l'assistant quitte son domaine.
- `MODULE_OFF` n'apparaît jamais dans une carte : un agent IA dont le module est coupé n'a pas de carte, et l'écran entier répond 403 `FEATURE_DISABLED` quand les quatre modules sont coupés.
- `TEMPLATE_NOT_APPROVED` veut dire au lot 1 « WhatsApp relié, aucun modèle approuvé pour l'agence » ; le lot 5 le resserre aux modèles du plan de suivi.
- Les chiffres sur 7 jours et le « à traiter » sont rendus vides au lot 1 : le dossier d'un visiteur transmis ne porte pas de marque structurée (seulement une note), et les autres agents IA n'ont pas encore de tables. Chaque compteur arrive avec son lot. Depuis le lot 2, la carte de l'assistant du portail compte ses conversations et ses visiteurs transmis sur 7 jours (`portal_assistant_day`) ; « Devenus visite » et « à traiter » restent vides, faute de marque sur le dossier.
- Les appels à un modèle faits par un agent IA ne sont pas encore comptés dans le quota d'IA : seuls les messages d'Atlas IA le sont. Le compte par code de fonction arrive avec le premier appel (lot 4).
- La variable `ATLAS_FEATURES_OFF_BY_DEFAULT` remplace la liste par défaut au lieu de la compléter : sur un serveur qui la définit, les quatre clés `module.agent.*` doivent y être ajoutées avant le déploiement du lot 1, sinon les quatre modules sont ouverts à toutes les agences (les agents IA restent éteints tant qu'un administrateur ne les allume pas).
- L'essai (lot 1) ne couvre que l'assistant du portail. En mode « Domaine de l'agence », c'est encore l'écran qui écarte les annonces des autres agences, comme sur le portail, jusqu'à EX-AGT-034 ; le passage de main de l'essai, lui, est borné par le serveur aux annonces de l'agence.
- L'historique d'un agent IA se lit dans le journal d'audit de l'agence : le serveur parcourt ses 500 dernières lignes d'allumage et en rend 50. Une agence qui bascule très souvent ses agents IA verrait un historique plus court pour chacun.
- L'interrupteur du design system ne se coche pas au clic simulé par Playwright (son libellé recouvre la case) : le parcours 51 le bascule au clavier.
- Depuis le lot 2, chaque agence a son interrupteur, lu sur son domaine et à chaque passage de main vers elle ; `atlas.portal-assistant.enabled` reste le coupe-circuit de tout le serveur et l'interrupteur du portail commun jusqu'au lot 6. Conséquence à connaître avant le déploiement : sur le portail commun, l'assistant ne transmet plus de visiteur à une agence qui n'a pas allumé son assistant (module ouvert, interrupteur allumé, abonnement actif) ; il renvoie au formulaire de contact de la fiche (R-AGT-27, D-AGT-10). Une annonce de particulier n'a pas d'interrupteur : elle reçoit toujours.
- Depuis le lot 2, la recherche de l'assistant a sa propre route, que le serveur borne aux annonces de l'agence sur son domaine. La recherche générale du portail (`/api/v1/portal/annonces`), ses filtres et la liste des villes proposée par l'assistant restent communs à toutes les agences, y compris sur un domaine d'agence, où seul l'accueil mène aujourd'hui à la page de l'agence : borner tout le portail sur un domaine d'agence est une décision de produit distincte, à prendre.
- Le plafond du jour atteint, `config` rend `enabled` faux et l'ouverture d'une fenêtre répond 429 ; un visiteur déjà en conversation peut encore être transmis. Les conversations sont comptées pour l'organisation du domaine servi, les visiteurs transmis pour l'agence qui les reçoit.
- Langues (EX-AGT-047) : l'onglet « Réglages » de l'assistant du portail porte le plafond du jour et les langues ; l'interrupteur de l'IA arrive au lot 7. Le réglage des langues vaut pour le domaine de l'agence ; le portail commun garde le français et l'arabe. Une agence qui n'a rien réglé propose l'arabe. Quand elle l'a retiré, la fenêtre parle français, de gauche à droite, au visiteur qui lit son domaine en arabe : la page, elle, reste en arabe. Le serveur ne refuse pas un passage de main dit en arabe vers cette agence : la langue du dossier est celle que la fenêtre a montrée.
- L'arabe de la fenêtre a été relu pour la cohérence, pas par un locuteur natif : la [fiche de relecture](SF-33_relecture_arabe.md) liste chaque texte et les questions ouvertes (tutoiement ou pluriel, « fiche », « prix », termes de la vente). En arabe, les messages d'erreur du formulaire de contact repris par la fenêtre restent en français.
- Le dossier ne recopie pas la réponse « Autres informations » : il dit que l'assistant a cité les autres informations de la fiche. Les prix y sont écrits en entier (« 1 450 000 MAD ») alors que la fenêtre les abrège (« 1.45 M MAD »).
- La fenêtre ne dit plus que « cette conversation » est transmise : elle écrit « Votre demande sera transmise à l'annonceur, avec vos questions et vos messages sur cette annonce. », ce que le dossier reçoit en effet (lot 2).
- La case d'accord qui nomme l'annonceur est celle de la fenêtre de l'assistant. Le formulaire de contact de la fiche, la réservation de visite et les programmes neufs gardent la case commune (`PUBLIC_CONTACT_V1`), qui ne nomme personne, alors que la maquette nomme aussi l'annonceur dans le formulaire de la fiche : à décider avec l'avocat.
- Le texte de la case est écrit deux fois, dans l'écran (`portal-messages.ar.ts` pour l'arabe) et dans `ConsentProof`, mot pour mot. Le serveur garde en preuve son propre texte, pour la version que la fenêtre dit avoir montrée ; un test de chaque côté fixe les mêmes phrases. Une page restée ouverte pendant un changement de version reçoit 400 `CONSENT_TEXT_OUTDATED` et demande au visiteur de la recharger.
- Une agence sans fiche publique sur le portail est nommée « l'agence qui publie cette annonce » dans la case ; une agence sans nom enregistré y apparaît sous son identifiant d'organisation, comme partout sur le portail.
- Après l'envoi de sa demande, la fenêtre ne repropose « Être recontacté(e) » qu'au retour au menu de l'annonce (« Autre chose »). Une seconde demande ne crée plus de second dossier (EX-AGT-043) ; la fenêtre ne le dit pas au visiteur, qui lit la même confirmation.
- Doublons (EX-AGT-043) : la règle vaut pour les demandes passées par l'assistant. Le dossier ouvert qu'elles complètent peut venir du formulaire de contact de la fiche ; à l'inverse, le formulaire de contact de la fiche et la réservation de visite créent encore un dossier à chaque demande. L'API publique (SF-29) complète déjà un dossier ouvert, sans regarder l'annonce. À aligner dans SF-31.
- Un dossier complété garde sa fiche : ni le nom, ni le téléphone, ni l'e-mail ne sont changés par un formulaire public. Ce que le visiteur a donné de différent est écrit dans sa demande (« Téléphone donné avec cette demande : … ») et l'agent décide. La preuve d'accord de la seconde demande est gardée, pour les canaux qu'elle donne.
- Un dossier complété n'est ni redistribué ni accusé de nouveau au visiteur. Celui qui suit le dossier reçoit la notification « Nouvelle demande du client », dont le lien ouvre la chronologie du dossier, là où la demande est rangée ; sans agent attribué, toute l'agence. « Visiteurs transmis » ne compte le visiteur qu'une fois.
- Badge (EX-AGT-046) : une annonce porte « Vérifié Atlas » quand Atlas a vérifié l'agence qui la publie, règle du serveur pour les flux de diffusion et la page `/verifie/<id>`. Une annonce de particulier ne le porte jamais, et ni « Annonce vérifiée » ni « Bien vérifié » n'en tiennent lieu. La fiche du portail, elle, écrit « Agence vérifiée » dans l'encart de l'annonceur et non « Vérifié Atlas » : un seul libellé pour la même vérification reste à choisir.
- Signalement (EX-AGT-046, 114) : la fenêtre envoie un motif et rien d'autre, par la route de signalement de la fiche (`POST /api/v1/portal/annonces/{id}/reports`, `origin` `ASSISTANT`). Les motifs sont ceux de la fiche (arnaque ou annonce suspecte, informations fausses, annonce en double, contenu inapproprié ou publicité, autre), les seuls que connaît la file ; ceux de la maquette (annonce trompeuse, bien déjà vendu ou loué, demande d'argent avant la visite) demanderaient de changer la nomenclature `REPORT_REASON` pour la fiche aussi : à décider. Le signalement d'une annonce d'agence est lu par cette agence comme par le modérateur, règle existante de la fiche ; l'agence lit donc aussi son origine, jamais la conversation. Le passage de main qui suit ne dit rien du signalement à l'annonceur.
- Un visiteur signale une annonce une fois par visite depuis la fenêtre ; le serveur ne garde de toute façon qu'un signalement ouvert par adresse, par annonce et par 24 heures, fiche et conversation confondues. En essai, aucun signalement n'est envoyé.
- Le rappel « Ne payez rien avant d'avoir visité le bien. » est au-dessus du formulaire de la fenêtre. Quand la fenêtre renvoie au formulaire de contact de la fiche (annonceur qui ne reçoit pas par l'assistant), ce formulaire ne le porte pas encore, alors que la maquette l'y écrit aussi.
- À l'écran du dossier, la seconde demande est dans la chronologie de l'onglet « Activité » (« Demande du client »). L'onglet « Suivi » ne montre que la première, recopiée dans les notes du dossier à sa création ; le texte long d'une demande se déplie par « Voir plus », et ce que le visiteur a donné de différent est à la fin.
- Les mêmes mots reçus deux fois en moins de dix minutes sur le même dossier sont un seul envoi (double clic, réseau qui renvoie) : rien n'est écrit la seconde fois. Au-delà, c'est une relance, gardée. Deux envois partis au même instant peuvent encore créer deux dossiers : aucun verrou ne les sépare, la fenêtre bloque le double clic.
- « Stop » n'arrête aujourd'hui que les alertes du portail : EX-AGT-068.
- L'assistant est monté sur l'accueil, la recherche et la fiche. Sur le portail commun, la page d'une agence ne le porte pas : l'assistant du portail y citerait les annonces des autres agences. Sur le domaine propre d'une agence, sa page le porte, parce qu'elle y tient lieu d'accueil (SF-13).
- Sans annonce ouverte, une phrase qui nomme un genre de bien (« appartement à Tanger ») lance la recherche guidée, et la ville dite n'est pas redemandée. La liste des mots reconnus est courte (appartement, studio, villa, maison, riad, duplex, terrain, bureau, local) ; depuis le lot 2, l'arabe couvre les mêmes genres de bien, au singulier et au pluriel, avec l'article collé, sans lire un mot dans un autre (« أرضي », « مكتبة »). « دار » et « بيت » ne sont pas reconnus. La liste est dans la fiche de relecture.
- La conversation ne suit pas le visiteur d'une page à l'autre : ouvrir une annonce trouvée ferme la fenêtre, qui repart sur la fiche avec les questions de cette annonce.
- Aucune preuve d'humain n'existe dans le dépôt, ni sur le portail ni sur le serveur : EX-AGT-049 en demande une, à choisir avant la déclaration à la CNDP (T-AGT-02).
- Du lot 2 au lot 6, le portail commun n'a pas encore sa table de réglages : son interrupteur et son plafond restent des propriétés du serveur (`atlas.portal-assistant.enabled` et `atlas.portal-assistant.daily-cap`, 1 500 conversations par jour par défaut), que `portal_assistant_settings` remplace au lot 6 (T-AGT-03).
- Le serveur ne sait pas produire de PDF : depuis la seconde demande du lot 4, l'avis de valeur se fabrique dans le navigateur (T-AGT-01) et la route `/pdf` du § 8 en donne le contenu et en garde la trace.
- Estimation, seconde demande du lot 4. Le garde-fou de l'argumentaire est plus strict que « un montant » : tout nombre absent du calcul est refusé, ainsi que le nom d'un portail d'annonces, un lien, une adresse électronique et un numéro de téléphone. Un montant écrit en toutes lettres hors des formes courantes (« un million », « cent mille ») peut lui échapper. L'annonce n'a pas de champ de référence : la « référence » d'un autre annonceur est couverte par la règle des nombres et celle des liens. L'IA n'est pas appelée quand l'agence lui a coupé la lecture des annonces ou des prix (R-IA-08). L'interrupteur « Utiliser l'IA » de l'agent et le jeu d'essai restent au lot 7 (EX-AGT-023) : d'ici là, l'IA de l'argumentaire ne s'allume que par `PUT /api/v1/agents/valuation`. Le PDF est écrit avec les polices intégrées à `jspdf`, en Latin-1 : un nom d'agence en arabe n'y figure pas. Une agence sans nom enregistré (ni profil, ni organisation) a un avis de valeur sans en-tête d'agence ; l'aperçu le dit. Dans l'aperçu, les deux tableaux prennent le focus pour défiler au clavier.
- Estimation, première demande du lot 4. « Estimer » part de l'onglet « Estimation » de la fiche d'annonce ; la fiche d'un bien sans annonce n'a pas d'entrée. L'onglet n'existe que pour une agence dont le module est ouvert ; `module.agent.valuation` reste coupé par défaut jusqu'à la troisième demande du lot 4.3 (pourcentages arrêtés le 2027-01-01, D-AGT-21) ; l'ouvrir tient en une ligne de `application.yml`.
- Atlas ne passe pas seul du quartier à la ville : sous trois comparables dans le quartier, l'estimation est gardée sans chiffre et « Élargir à la ville » lance une seconde estimation. Un quartier laissé vide calcule à l'échelle de la ville, donc avec la fiabilité Faible.
- Chaque demande garde une estimation, y compris sans chiffre et y compris deux demandes identiques : la fiche montre la dernière, et la carte compte toutes celles des 7 derniers jours.
- Le quartier d'une annonce comparable est celui qu'elle porte, sinon celui de la fiche du bien, sinon son adresse. Le repère de prix (`PriceReferenceService`) ne lit pas le quartier de l'annonce : les deux calculs peuvent ranger la même annonce dans deux quartiers différents.
- Repère de prix et estimation, relus le 2027-01-01 au commit `29fc621` pour préparer le lot 4.3. Quatre différences font que le particulier et l'agence peuvent lire deux fourchettes pour le même bien : le quartier d'une annonce (ci-dessus) ; l'ancienneté, le repère de prix gardant une annonce publiée quel que soit son âge là où l'estimation s'arrête à 12 mois ; la devise, le repère de prix comptant une annonce en euros comme une annonce en dirhams ; le type de bien, comparé lettre pour lettre par le repère de prix et par la liste des orthographes (`PropertyCategory.spellings`) par l'estimation. EX-AGT-094 les supprime : c'est fait le 2027-01-01, les deux services et l'alerte de prix du lot 3 lisent les annonces par `ComparableReader`. La carte des prix du portail et l'écart au repère de prix des conditions du mandat gardent leur lecture (`PriceReferenceService.pricePoints`, D-AGT-25). Deux différences sont voulues et restent : le repère de prix passe seul à la ville, et il n'applique ni correction ni fiabilité, la fiche du bien d'un particulier n'ayant ni étage ni état.
- Le bien d'un particulier ne peut pas être estimé avant son annonce : `valuation.annonce_id` est obligatoire. Dans la bourse aux mandats, l'agence saisit donc à la main « Estimation basse » et « Estimation haute » de sa proposition (`marketplace-answer.component`, `MarketplaceViews.ProposalCreate`), alors que la demande lui donne le type, la ville, le quartier et la surface. Le particulier lit ces deux montants sans savoir d'où ils viennent (`owner-request.component`). EX-AGT-091 à 093 traitent ce cas. Fait le 2027-01-01 : le bloc « Estimation » de `marketplace-valuation.component` est posé au-dessus de « Votre proposition », « Reprendre la fourchette » remplit les deux champs, et le particulier lit la mention sous la fourchette quand les deux montants viennent du calcul. Le bloc n'est pas montré quand le module est coupé, quand le niveau de l'agence ne l'inclut pas, ou quand l'agent IA est éteint et que rien n'a été estimé pour cette demande ; éteint après usage, la dernière estimation reste lisible et peut être reprise. L'avis de valeur en PDF d'une demande s'ouvre depuis ce bloc et reste un document de l'agence (D-AGT-22).
- La liste des noms que l'argumentaire de l'IA n'a pas le droit de citer est faite des agences lues pour le calcul : `AgencyBrandService.brands` écarte les particuliers, dont le nom n'y figure donc pas. Le modèle ne reçoit aucun nom d'annonceur ; la liste est une seconde barrière. Complétée le 2027-01-01 : le nom des particuliers dont une annonce de la ville a été lue y entre (EX-AGT-096).
- Aucun test ne lit les routes d'estimation pour une agence dont le niveau n'inclut pas l'agent IA : `AgentsBackendE2ETest` vérifie la carte à l'arrêt et le refus d'allumer le suivi des leads, pas les routes. Aucun test ne mettait une annonce de particulier parmi les comparables : CA-AGT-070 l'ajoute, fait le 2027-01-01. CA-AGT-072 reste à faire.
- Ouvrir `module.agent.valuation` tient en une ligne de `application.yml`, mais trois choses s'y ajoutent. La variable `ATLAS_FEATURES_OFF_BY_DEFAULT` remplace la liste : un serveur qui la définit garde le module coupé tant que la clé n'en est pas retirée. Le niveau compte : `PlanFeatures` met l'estimation à partir du niveau Agence (D-AGT-09, décidé pour l'estimation) et une agence en essai a toutes les fonctions (`AgencyPlan.TRIAL_PLAN`). D-AGT-14 veut l'essai sans IA générative, mais `AgentsService` ne regarde pas si l'agence est en essai pour décider de l'IA : seuls comptent la demande de l'administrateur, l'annexe IA et le quota du mois. EX-AGT-128 le corrige. Enfin l'état d'un module est gardé 30 secondes en mémoire par instance : une ouverture ou une coupure faite dans la console met ce temps à se voir.
- Une annonce sans devise compte comme une annonce en dirhams ; une annonce dans une autre devise, sans prix ou sans surface est écartée. Pour un même bien publié par plusieurs annonceurs, l'annonce de l'agence est gardée, sinon la plus ancienne.
- Étage : quatre tranches (rez-de-chaussée, 1er à 3e, 4e et plus avec ascenseur, 4e et plus sans ascenseur), là où la maquette en montre trois. L'ascenseur est lu dans les équipements de l'annonce : un équipement non coché vaut « sans ascenseur » tant que l'agent ne le corrige pas dans le formulaire. État : les quatre valeurs du référentiel des annonces.
- Les montants sont arrondis à 10 000 pour une vente et à 100 pour un loyer ; le prix au m² à 100 et à 1. L'écran écrit « MAD », comme le reste de l'application, là où la maquette écrit « DH ».
- La ville et le quartier du formulaire sont des champs de texte, là où la maquette montre des listes : une faute de frappe donne zéro comparable, pas une erreur.
- Pour une annonce comparable de l'agence, l'écran écrit « Votre agence », avec un lien vers l'annonce, et non le nom de l'agence.
- Les estimations d'une annonce sont supprimées avec elle. La durée de conservation du § 11 (D-AGT-08) reste à arrêter.
- Le troisième chiffre de la carte, « Avis de valeur en PDF », reste vide jusqu'à la seconde demande. Le bloc « Calcul » des réglages dit les règles et leur version ; il ne se règle pas.
- La règle « chiffres nuls ensemble » est tenue par une contrainte de la table, et non par une requête de contrôle des données : la base refuse la ligne.
- Alertes de diffusion, première demande du lot 3. Le contrôle ne regarde que les annonces publiées : la publication refuse déjà une annonce de moins de trois photos ou sans ses champs obligatoires, une alerte `PHOTOS` ou `MISSING_FIELD` naît donc d'une modification faite après. Une annonce qui n'est plus publiée perd ses alertes ouvertes, refermées par le contrôle.
- Le dépôt ne dit pas ce que Mubawab ou Avito exigent. `MISSING_FIELD` relève donc les champs qu'Atlas écrit dans le flux de l'agence et qui sont vides (titre, description, prix, ville, et pour Mubawab catégorie, type, surface), seulement pour les portails dont l'agence a un flux ; l'écran dit « Champ vide dans un flux », pas « Champ exigé par un portail » comme la maquette. Le seuil de `PHOTOS` est celui de la publication dans Atlas (trois), pas une règle d'Avito.
- `DUPLICATE` compare sans IA, dans l'agence : même ville, même adresse (casse et espaces ignorés), même surface, même type. L'alerte est posée sur l'annonce la plus récente et nomme la plus ancienne. Elle est distincte du signal de doublon de l'IA qui bloque une publication.
- `PRICE_OUTLIER` attend D-AGT-17 : en attendant, le seuil proposé (40 % au-dessus du haut ou en dessous du bas de la fourchette) est une propriété du serveur (`atlas.listing-alerts.price-outlier-percent`). La fourchette est celle du quartier seul, avec au moins trois annonces comparables, en dirhams ; sans quartier ou sans assez de comparables, aucune alerte. Le changement de prix d'une annonce ne fait pas recontrôler ses voisines tout de suite : le contrôle de nuit repasse sur chaque annonce publiée.
- Une alerte ignorée ne revient que si le constat change (autre nombre de photos, autre prix, autre annonce jumelle, autres champs vides). Une alerte refermée par le contrôle garde `closed_by` vide.
- « Dépublier », offert sur l'alerte d'un bien conclu encore publié, suspend l'annonce par la transition existante, avec le motif « Pause demandée par le propriétaire » (`OWNER_PAUSE`) et le commentaire « Bien vendu ou loué (alerte de diffusion) » : aucun motif propre n'a été ajouté à la nomenclature. L'annonce peut être republiée.
- Un agent lit les alertes des annonces qu'il a créées (`created_by`) : l'annonce ne porte pas d'autre marque d'attribution.
- Contrôle de nuit, seconde demande du lot 3. Il passe à 3 h 30 (`atlas.listing-alerts.night-cron`) chez chaque agence qui a une annonce publiée ou une alerte ouverte, et ne fait rien si l'agent de diffusion n'y travaille pas.
- Bien conclu encore publié : l'annonce est celle choisie à « Conclure la vente », gardée sur l'affaire. Un acheteur entré par une annonce et qui en achète une autre ne fait signaler que la seconde ; un bien hors d'Atlas ne fait rien signaler. Sans vente saisie, c'est l'annonce du dossier gagné. Une annonce conclue ne reçoit pas en plus l'alerte « sans demande ».
- Sans demande depuis 30 jours : les 30 jours partent de la dernière publication, écrite sur l'annonce depuis cette demande de fusion (`meta.publishedAt`) ; une annonce publiée avant n'a pas cette date, sa création en tient lieu. Une demande est un dossier ouvert sur l'annonce.
- Flux non lu : l'alerte ne naît que si l'agence a une annonce publiée et un flux créé depuis plus de 48 heures ; elle se clôt dès que le portail relit le flux, sans attendre la nuit. Un agent ne voit pas cette alerte, qui est à la direction ; il lit la date de dernière lecture comme les autres. Une alerte de flux ignorée n'est plus listée à l'écran ; le journal d'audit la garde.
- Chiffres de la carte, sur 7 jours glissants : « Annonces contrôlées » compte les annonces distinctes contrôlées, « Alertes ouvertes » celles qui attendent, « Alertes corrigées » celles refermées par une correction, sans les ignorées. Les chiffres ne mènent pas encore chacun à une liste (EX-AGT-005) : la carte porte un seul lien, « Voir les alertes ».
- La maquette propose des cases « Flux surveillés » dans les réglages : elles ne sont pas faites, les deux flux sont surveillés dès qu'ils existent. La page de réglages dit ce que l'agent contrôle, sans le pourcentage du seuil de prix tant que D-AGT-17 n'est pas tranchée.
- La liste vide ne dit pas que les annonces « passent les contrôles de Mubawab et d'Avito » comme la maquette : elle dit que le contrôle n'a rien relevé, et que les portails ont lu leur flux seulement quand c'est le cas pour tous.
- La date de dernière lecture est affichée à l'heure du serveur, comme sur la page Intégrations.
- La clé `module.agent.syndication` est ouverte par défaut depuis la seconde demande du lot 3 (T-AGT-04) : chaque agence voit la carte, éteinte tant que son administrateur ne l'allume pas.

### Décisions techniques

Elles viennent du plan d'implémentation (`05_roadmap/06_plan_sf33_agents_ia.md`, § 5), qui donne le détail de chaque proposition.

| ID | Question | Proposition | Pour quand |
|---|---|---|---|
| T-AGT-01 | Où produire le PDF de l'avis de valeur ? | Dans le navigateur, avec `jspdf`, à partir de la réponse déjà masquée du serveur. Appliquée le 2027-01-01 (seconde demande du lot 4), à confirmer | Avant le lot 4 |
| T-AGT-02 | Quelle preuve d'humain ? | Un service de vérification compatible avec le proxy de production, ajouté à la déclaration à la CNDP | Avant le dépôt à la CNDP |
| T-AGT-03 | Comment régler le portail commun entre le lot 2 et le lot 6 ? | Propriétés du serveur, remplacées par `portal_assistant_settings` au lot 6 | Lot 2 |
| T-AGT-04 | Quand ouvrir chaque clé de module ? | Les quatre clés naissent au lot 1, coupées ; chacune s'ouvre à la livraison de son agent IA | Lot 1 |
| T-AGT-05 | Quel numéro de migration ? | Le premier libre à la fusion | Chaque lot |
| T-AGT-06 | Quelle organisation porte le mode `ATLAS` ? | Celle de `atlas.portal.platform-org-id` | Lot 2 |
| T-AGT-07 | Comment garder l'estimation d'un bien qui n'a pas d'annonce ? | `valuation.annonce_id` devient facultatif et une colonne porte la demande de mandat ; une contrainte exige l'un ou l'autre, jamais les deux ni aucun. La demande appartient au particulier, pas à l'agence : le lien est un simple identifiant, sans clé étrangère composée, vidé quand la demande disparaît ; le droit de lire la demande est relu par le service de la bourse aux mandats à chaque calcul. Fait le 2027-01-01 (migration `V279`), avec une précision : une colonne `subject_kind` dit si l'estimation est celle d'une annonce ou d'une demande. Une estimation de demande n'a jamais d'annonce et son lien est vidé quand la demande disparaît : « l'un ou l'autre, jamais aucun » ne vaut donc que pour une estimation d'annonce. Pour une demande annulée ou expirée, le lien reste en base mais n'est plus rendu à l'agence | Deuxième demande du lot 4.3, fait |
| T-AGT-08 | Comment garantir que le repère de prix et l'estimation lisent les mêmes annonces ? | Une seule lecture des comparables, sortie de `ValuationService.candidates`, appelée par les deux services ; `PriceReferenceService` n'a plus sa propre copie du quartier, de l'ancienneté et de la devise | Appliquée le 2027-01-01, première demande du lot 4.3 (`ComparableReader`) |

### Reports faits au lot 0

- `specs/README.md` : ligne SF-33.
- `02_regles_metier.md` : ligne « Agents IA | R-AGT-01 à 28 ».
- `00_nomenclature_codes.md` : § 11 quinquies, les codes du § 6.
- `05_roadmap/` : plan d'implémentation, jalons, carnet (ligne 31), registre des changements (CH-022).
