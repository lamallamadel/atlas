# Changelog — menu-demandes-de-demo-2027-01-02

- Espace Pro : le menu ne demande plus le nombre de demandes de démo pour une agence, que le serveur refusait (403) à chaque chargement. `GET /api/v1/me` dit `atlasTeam`, vrai pour l'organisation de l'équipe Atlas seulement. Le refus du serveur est inchangé.

# Changelog — agents-ia-sf33-jeu-d-essai-des-textes-2027-01-02

- Jeu d'essai du suivi des leads, de l'estimation et de la diffusion : l'IA rédige de vrais textes sur des biens et des clients fictifs, avec les mêmes demandes et les mêmes contrôles qu'en service. L'écran montre chaque texte à relire et dit pourquoi un texte est écarté. Le contrôle porte sur les chiffres, les contacts et la langue ; le style reste à juger par l'agence. L'assistant du portail garde ses questions et ses refus.
- Estimation du bien : une IA allumée avant le jeu d'essai continue sans interruption. Un essai manqué la retient ; l'allumer exige un essai réussi.
- Un agent IA s'allume sans IA même après un essai manqué.
- Textes Avito et Mubawab, et réponses proposées au client : un texte qui n'est pas dans la langue demandée est écarté.
- Aucune migration.

# Changelog — agents-ia-sf33-portail-diffusion-corrections-2027-01-02

- Assistant du portail avec IA : plusieurs visiteurs sont servis en même temps. Aucun verrou ne reste posé pendant l'appel au modèle ; huit appels à la fois au plus, au-delà le visiteur suit le parcours guidé.
- Textes Avito et Mubawab : une proposition qui cite un chiffre absent de l'annonce (prix, surface, pièces, chambres) est écartée, et l'écran le dit. Les petits nombres en toutes lettres ne sont pas contrôlés.
- `V285`, pas encore appliquée : dates avec fuseau horaire.

# Changelog — dossiers-par-type-revue-2027-01-02

- Prospect précisé en Achat ou en Location : la fiche relit aussitôt le projet et cherche de nouveau les biens. Le type de transaction des critères suit ce choix. Les biens de l'autre projet quittent les rapprochements du client, sauf ceux que l'agent a écartés, proposés ou fait visiter.
- Rapprochement : un type de transaction écrit dans les critères prime sur le type du dossier, dans les deux sens. Un dossier d'achat dont le client dit chercher une location reçoit de nouveau des locations.
- Mandat conclu hors d'Atlas : la liste, le tableau, l'en-tête et la carte « Bien confié » montrent le prix, le titre et la surface de l'annonce de l'agence (celle en ligne d'abord), et non plus la copie faite le jour où le bien a été confié.
- Rôles : l'ancien rôle d'un client inscrit avant la qualification apparaît sur sa fiche contact ; un ancien rôle dans le même dossier n'empêche plus d'effacer un e-mail ou un téléphone faux.
- SF-03 : EX-CRM-055 et EX-CRM-057 complétées. Nouvel invariant de données `role-avec-personne`. Aucune migration.

# Changelog — agents-ia-sf33-lot-5-1-plan-de-suivi-2027-01-02

- « Suivi des leads » allumé, Atlas ne prépare plus un brouillon de relance isolé pour un acheteur sans nouvelles depuis 3 jours : il propose un plan de suivi, une fois par dossier.
- Le plan compte quatre étapes au plus : J+1 et J+3 sur le suivi de la demande, J+7 pour proposer d'autres biens, J+14 pour le dernier message. L'étape « autres biens » n'existe que si le client a donné son accord de prospection. Le dernier message part par e-mail quand le client l'accepte.
- Chaque étape montre son canal, l'accord du client qui la permet, le modèle et le texte, en français ou en arabe selon la langue du dossier. Les textes viennent de quatre modèles d'Atlas ; aucune IA n'est appelée.
- Le plan se lit dans « Relances et visites », section « Plans de suivi à valider », et en tête de l'onglet « IA » du dossier. « Mes clients » ne montre que les plans de ses dossiers ; un agent limité à ses dossiers ne lit pas le plan d'un collègue.
- Un plan se lit et s'écarte, après confirmation. Écarté, il reste lisible sur le dossier, avec le nom du membre et l'heure. Atlas n'en propose pas d'autre tant que l'agence n'a pas écrit de nouveau au client.
- Rien ne part : la validation, la modification des textes et l'envoi arrivent avec la demande suivante (5.2). D'ici là, ne pas allumer « Suivi des leads » en production : les brouillons de relance seraient remplacés par des plans que personne ne peut valider.
- Sans accord du client pour le suivi de sa demande, sur WhatsApp ou par e-mail, aucun plan n'est proposé.
- Agent IA éteint : les anciens plans restent lisibles, sans bouton, et le brouillon de relance revient.
- Un comptable ne lit aucun plan (403). Une agence en lecture seule lit ses plans et ne peut pas en écarter (402).
- Déploiement : migration `V284` (tables `follow_up_plan` et `follow_up_step`, vides au départ), à passer à la main en production avant le déploiement. Le module `module.agent.follow_up` reste coupé par défaut. Quatre modèles WhatsApp à déposer chez Meta, en français et en arabe : `lead_follow_up_1`, `lead_follow_up_2`, `lead_other_listings`, `lead_follow_up_last`.
- SF-33 : EX-AGT-060 et 072 faites ; EX-AGT-061, 069 et 075 en partie ; CA-AGT-028, 062 ; lot 5 en cours.

# Changelog — agents-ia-sf33-lot-6-2-neutralite-volumes-2027-01-02

- Console de la plateforme, page « Assistant du portail » : trois sections nouvelles, lues par l'équipe Atlas seule.
- « 30 derniers jours » : conversations ouvertes, visiteurs transmis et échecs du portail commun. Un échec est un passage de main refusé. Le portail commun n'a pas encore de coût d'IA : aucune IA n'y répond (lot 7).
- « Neutralité entre annonceurs » : pour chaque annonceur du portail commun, sa part des annonces citées par l'assistant, sa part des visiteurs transmis et l'écart. Le seuil est arrêté à 20 points sur 30 jours (D-AGT-17, 2027-01-02). Les particuliers sont comptés ensemble, sous « Particuliers ».
- Au-delà du seuil, dans un sens ou dans l'autre, la page nomme l'annonceur et une ligne « Écart de neutralité » s'ouvre dans « À traiter ». Elle disparaît quand l'écart repasse sous le seuil. Rien n'est corrigé de lui-même : l'ordre de la recherche est à vérifier.
- Sous 20 visiteurs transmis sur la période, la page montre les parts sans verdict et n'ouvre aucune alerte.
- « Agences : volumes et coûts » : par agence, l'état de son assistant, ses conversations, ses visiteurs transmis, ses échecs et ses requêtes d'IA. Aucun contenu, aucun interrupteur ; le nom de l'agence mène à sa fiche, où s'ouvre l'accès support en lecture seule. Le coût se lit en requêtes d'IA : aucun tarif en dirhams n'est arrêté (D-AGT-15).
- Un administrateur d'agence, un manager, un agent, un modérateur ou un comptable ne lit ni la mesure ni les volumes (403).
- Déploiement : migration `V283` (table `portal_assistant_advertiser_day`, vide au départ), à passer à la main en production avant le déploiement. La mesure commence à zéro : les 30 jours se remplissent à partir du déploiement. Aucune donnée personnelle n'est comptée.
- SF-33 : EX-AGT-111, EX-AGT-112 ; CA-AGT-054, CA-AGT-055 ; D-AGT-17 arrêtée pour la neutralité ; lot 6 fait.

# Changelog — agents-ia-sf33-lot-6-1-reglages-portail-commun-2027-01-02

- Console de la plateforme : nouvelle page « Assistant du portail » (`/plateforme/assistant-portail`), réservée à l'équipe Atlas. Elle allume et éteint l'assistant du portail commun, règle son plafond de conversations par jour (de 100 à 20 000) et garde un budget d'IA du mois (jusqu'à 100 000 DH).
- Éteindre se confirme. Éteint, la fenêtre n'est plus proposée sur le portail commun ; chaque agence garde son assistant sur son domaine, et le formulaire de contact de chaque fiche reste.
- Chaque enregistrement laisse une ligne au journal de la plateforme (« Assistant du portail commun réglé »), avec l'auteur et le changement en clair ; la page montre les dernières.
- Le budget du mois ne limite rien aujourd'hui : aucune IA ne répond encore sur le portail commun (lot 7) et D-AGT-15 n'est pas arrêtée.
- Un administrateur d'agence, un manager, un modérateur ou un comptable n'a ni l'entrée de menu, ni la page, ni la route (403).
- Déploiement : migration `V282` (table `portal_assistant_settings`, vide au départ). Tant que l'équipe Atlas n'a rien enregistré, rien ne change : l'assistant du portail commun suit le serveur et son plafond reste celui de `ATLAS_PORTAL_ASSISTANT_DAILY_CAP`. Après le premier enregistrement, la table l'emporte sur cette variable. `ATLAS_PORTAL_ASSISTANT_ENABLED` reste le coupe-circuit de tout le serveur : coupé, la page le dit et l'interrupteur n'ouvre rien (T-AGT-09, à confirmer).
- SF-33 : EX-AGT-110 ; CA-AGT-053 ; T-AGT-03 appliquée ; règle 1 du plan appliquée (lot 6 avant le lot 5). Correction de la ligne du lot 4.3 : l'ouverture par défaut de l'estimation n'a pas attendu la semaine des agences pilotes, et T-AGT-01 reste à confirmer.

# Changelog — dossiers-par-type-suites-lots-1-9-2027-01-01

- Liste des dossiers, sans type choisi : les puces d'état viennent du serveur et disent le mot de l'étape. « Nouveau », « Qualifié », « Gagné », « Perdu » remplacent « Nouveaux », « Qualifiés », « Gagnés », « Perdus ».
- Tableau des dossiers, sans type choisi : les six colonnes viennent du serveur. Sans réponse, le tableau le dit et propose « Réessayer ».
- Tableau des dossiers : chaque carte porte un bouton « Déplacer ». Au clavier, il ouvre la liste des autres colonnes ; les flèches la parcourent, Entrée choisit, Échap referme. Le passage suit les règles du glisser-déposer, et le focus reste sur la carte.
- Fenêtre « Exporter » : elle s'ouvre sur le type et l'étape que la liste montre. Deux listes, « Type de dossier » et « Étape », permettent d'en changer avant de télécharger.
- Fiche d'un mandat de vente conclu sur papier ou verbalement : la fenêtre « Estimation et honoraires » propose « Honoraires du mandat » (pourcentage du prix ou montant fixe, à la charge de qui). La carte « Prix et positionnement » écrit alors les honoraires et le net vendeur. Sans eux, elle dit : « Honoraires non renseignés : sans eux, le net vendeur ne se calcule pas. »
- Un mandat signé sur Atlas garde les honoraires du mandat : ils ne se saisissent pas dans le dossier.
- Fiche d'un mandat de location : nouvelle carte « Candidat retenu ». L'agent relie le mandat au dossier du locataire que le bailleur retient ; la carte montre ses pièces reçues et celles qui manquent, avec un lien vers son dossier.
- La carte dit ce qu'il en est de l'étape « Dossier complet » : prête quand toutes les pièces sont reçues, à regarder quand le mandat y est passé avec des pièces manquantes ou sans candidat. Elle ne bloque aucun passage.
- Un agent qui n'a pas le droit de lire le dossier du candidat lit seulement qu'un candidat est retenu. L'historique du mandat ne nomme pas le candidat.
- Rapport « Parcours » : la location a ses propres étapes, « Candidature » et « Accord du bailleur », à côté de « Offre » et « Compromis ».
- Accueil, rapports et visite guidée : « Rendez-vous » est écrit en toutes lettres.
- Financement et solvabilité : le module reste fermé tant qu'il n'est pas ouvert exprès, même si la liste des modules coupés par défaut l'oublie sur un serveur.
- Base : V280 (`dossier_mandate_fee`) et V281 (`dossier_retained_candidate`), à passer à la main en production avant le déploiement. Aucune donnée existante n'est modifiée.
- API : `GET /api/v1/learning/journey` rend neuf étapes au lieu de sept ; un client qui lisait les étapes par leur rang doit les lire par leur clé.
# Changelog — agents-ia-sf33-lot-4-3-3-ouverture-par-defaut-2027-01-01

- L'estimation du bien est ouverte à toutes les agences : `module.agent.valuation` sort de la liste des modules coupés par défaut. La fusion est faite le 2027-01-01 à la demande d'Adel, sans attendre la semaine des agences pilotes prévue par D-AGT-24.
- Ce que voit une agence : la carte « Estimation du bien » sur l'écran Agents IA, à l'état Éteint, et l'onglet « Estimation » de la fiche d'annonce, qui dit que l'agent IA est éteint. Au niveau Essentiel, la carte est à l'arrêt avec « Agence » et l'onglet n'existe pas.
- Rien ne s'allume tout seul : tant que l'administrateur de l'agence n'a pas allumé l'agent IA, aucune estimation n'est calculée et aucun modèle n'est appelé (409 `AGENT_OFF`). Le manager, l'agent et l'équipe Atlas ne peuvent pas l'allumer à sa place.
- Une agence en essai l'allume sans IA générative ; l'IA de l'argumentaire vient avec le niveau Agence, une fois l'essai terminé.
- Déploiement : un serveur qui définit `ATLAS_FEATURES_OFF_BY_DEFAULT` garde le module coupé tant que `module.agent.valuation` reste dans sa valeur, car la variable remplace la liste. Retour arrière : remettre la clé dans la variable, ou couper le module pour une agence dans la console ; les estimations et la trace des PDF restent.
- SF-33 : EX-AGT-097 ; CA-AGT-071 ; T-AGT-04 appliquée à l'estimation. Lot 4.3 fait ; T-AGT-01 reste à confirmer.

# Changelog — agents-ia-sf33-lot-4-3-3-essai-sans-ia-2027-01-01

- Agence en essai : l'estimation du bien s'allume, sans IA générative. Même quand l'administrateur a demandé l'IA et accepté l'annexe IA, la carte « Estimation du bien » dit « Allumé sans IA » et « Pendant l’essai, cet agent IA marche sans IA : l’argumentaire est le texte d’Atlas. » L'administrateur a le lien « Voir les forfaits » ; le manager lit la phrase sans le lien.
- Pendant l'essai, l'estimation calcule la fourchette et garde le texte d'Atlas ; aucun modèle n'est appelé. L'essai terminé, au niveau Agence ou au-dessus, l'IA rédige l'argumentaire des estimations suivantes ; celles de l'essai ne sont pas réécrites.
- L'essai ne retient que l'IA de l'estimation du bien. L'IA de l'assistant du portail, du suivi des leads et de la diffusion des annonces ne change pas (D-AGT-14 reste à décider pour eux).
- Vérifié, sans changement de comportement : au niveau Essentiel, la carte est à l'arrêt avec « Agence », allumer est refusé et les sept routes d'estimation répondent 403 `PLAN_UPGRADE_REQUIRED` ; quand l'équipe Atlas coupe le module après usage, les routes répondent 403 `FEATURE_DISABLED`, aucune estimation ni trace de PDF n'est supprimée, et tout est relu à l'identique une fois le module rouvert.
- Serveur : nouvel arrêt `AI_TRIAL` dans la réponse de `GET /api/v1/agents`. Aucune migration, aucune route nouvelle.
- Pas encore là : l'ouverture du module par défaut. Sa demande de fusion reste à l'état de brouillon jusqu'à la fin de la semaine des agences pilotes (D-AGT-24) ; le module reste coupé, sauf pour les agences que l'équipe Atlas ouvre une à une.
- SF-33 : EX-AGT-098, 099, 128 ; CA-AGT-072, 073, 075 ; D-AGT-09 et D-AGT-14 appliquées à l'estimation.

# Changelog — agents-ia-sf33-lot-4-3-2-estimation-demande-mandat-2027-01-01

- Bourse aux mandats, réponse à une demande : nouveau bloc « Estimation », au-dessus de « Votre proposition ». Le type, la transaction, la ville, le quartier et la surface viennent de la demande du particulier ; l'agent choisit « Étage » et « État », puis « Estimer ce bien ». Quand la demande n'a ni quartier ni surface, deux champs les demandent.
- Le bloc rend la fourchette en MAD (basse, médiane, haute), la fiabilité, le nombre d'annonces comparables et la version des règles. Sous trois annonces comparables : « Pas assez d’annonces comparables pour donner un chiffre. », avec « Élargir à la ville ».
- « Reprendre la fourchette » remplit « Estimation basse (MAD) » et « Estimation haute (MAD) » de la proposition. L'agent peut encore les changer. Sous les champs, l'écran dit ce qui partira : « Fourchette reprise du calcul. Le propriétaire lira : « Calculé sur des prix affichés, pas sur des prix de vente. » » ou « Montants modifiés : la proposition partira avec vos montants, sans la mention du calcul. »
- Rien ne part vers le particulier avant « Envoyer la proposition ». Il lit ensuite la fourchette de la proposition et, quand les deux montants viennent du calcul, la mention « Calculé sur des prix affichés, pas sur des prix de vente. », sur la proposition et dans la fenêtre « Confier mon bien à cette agence ». Il ne lit ni les annonces comparables, ni la fiabilité, ni l'argumentaire, ni l'avis de valeur en PDF, qui reste un document que l'agence remet elle-même.
- L'estimation d'une demande ne garde du particulier que le bien : ni nom, ni coordonnées, ni numéro de titre foncier. Demande annulée, expirée ou compte supprimé, l'agence relit son estimation, sans lien vers la demande.
- Le bloc n'est pas montré quand le module est coupé, quand le niveau de l'agence n'inclut pas l'estimation, ou quand l'agent IA est éteint et que rien n'a été estimé pour cette demande. Éteint après usage : « Estimation du bien est éteint pour votre agence. Les estimations déjà faites restent lisibles. »
- Qui estime : l'administrateur, le manager et les agents de l'agence qui peut lire la demande. Le comptable et le particulier reçoivent 403 ; une agence qui ne peut pas lire la demande reçoit 404.
- Serveur : migration `V279` (`valuation.subject_kind`, `valuation.mandate_request_id`, `valuation.annonce_id` facultatif, `mandate_proposal.estimate_from_valuation`) ; routes `GET` et `POST /api/v1/marketplace/requests/{id}/valuations` ; champ `valuationId` de la proposition, refusé par 400 `ESTIMATE_INVALID` quand l'estimation n'est pas celle de cette agence pour cette demande ou que les montants ne sont pas les siens.
- Maquette : nouvel écran « Bourse aux mandats : estimation d'une demande », dix états, vu par l'agent, l'administrateur, le manager, le comptable, le particulier et l'accès support ; état « Agence en essai » sur l'écran Agents IA.
- Pas encore là : l'ouverture du module aux agences et l'essai sans IA générative (troisième demande du lot 4.3).
- SF-33 : EX-AGT-091, 092, 093, 095 ; R-AGT-30 ; CA-AGT-066, 067, 068 ; T-AGT-07 ; D-AGT-22 et 23 appliquées.

# Changelog — agents-ia-sf33-lot-4-3-1-lecture-commune-comparables-2027-01-01

- Le repère de prix du particulier et l'estimation de l'agence lisent désormais les mêmes annonces comparables. Pour un bien de mêmes type, transaction, ville, quartier et surface, sans correction, ils donnent les mêmes trois montants et le même nombre d'annonces.
- Ce qui change pour le repère de prix : une annonce de plus de 12 mois ou affichée dans une autre devise que le dirham n'est plus comptée ; le quartier d'une annonce est celui qu'elle porte, avant celui de la fiche du bien et avant l'adresse ; « Appartement » et « APARTMENT » désignent le même type de bien. Certains repères changent donc de montant.
- Ce qui ne change pas : le repère de prix passe seul du quartier à la ville à partir de trois annonces, n'applique aucune correction et ne porte pas de fiabilité. Aucun texte d'écran ne change.
- L'alerte de prix d'une annonce (agent « Diffusion des annonces ») lit les mêmes annonces comparables : une fourchette de quartier ne se tire plus d'annonces en euros ou de plus de 12 mois.
- La carte des prix du portail et l'écart au repère de prix des conditions du mandat gardent leur propre lecture.
- L'annonce publiée par un particulier compte parmi les comparables d'une agence ; il n'en sort que le quartier, la surface et le prix au m². Le nom de ce particulier fait partie des noms qu'un argumentaire rédigé par l'IA n'a pas le droit de citer : un texte qui le cite est écarté et le texte sans IA est gardé.
- Serveur : nouveau composant `ComparableReader`, appelé par `ValuationService` et `PriceReferenceService`. Aucune migration, aucune route nouvelle.
- Pas encore là : l'estimation du bien d'une demande de mandat et l'ouverture du module aux agences (deux autres demandes du lot 4.3).
- SF-33 : EX-AGT-094, 096 ; R-AGT-29 ; CA-AGT-069, 070 ; T-AGT-08 et D-AGT-25 appliquées.

# Changelog — agents-ia-sf33-lot-4-2-argumentaire-pdf-2027-01-01

- Onglet « Estimation » de la fiche d'annonce, nouvelle carte « Argumentaire ». Une estimation qui a un chiffre porte un texte, écrit une fois avec le calcul et gardé avec lui. Sans chiffre, aucun texte.
- Par défaut, le texte est construit par Atlas à partir du calcul, sans appel à un modèle : la fourchette, la médiane, le prix au m², le nombre de comparables et la zone, les corrections appliquées. La carte le dit : « Texte sans IA ».
- Quand l'agence a allumé l'IA de l'agent d'estimation, un modèle rédige le texte à partir des seuls chiffres du calcul. La carte le dit : « Rédigé par l’IA à partir du calcul », et « L’IA rédige le texte, jamais un chiffre : chaque montant vient du calcul. »
- Le texte d'un modèle est écarté s'il cite un nombre absent du calcul, le nom d'un autre annonceur ou d'un portail d'annonces, un lien, une adresse électronique ou un numéro de téléphone, ou s'il est trop long. Le texte d'Atlas est alors gardé et la carte dit pourquoi : « Le texte de l’IA a été écarté : il citait un montant absent du calcul. Le texte sans IA est gardé. »
- L'IA n'est pas appelée quand l'agence lui a coupé la lecture des annonces ou des prix. Quand le modèle ne répond pas ou ne rend aucun texte, le texte d'Atlas est gardé, sans message d'erreur.
- Nouveau bouton « Aperçu de l’avis de valeur en PDF ». L'aperçu montre ce que le fichier contient : le nom, le logo et la couleur de l'agence, le bien, la fourchette, le texte, les annonces comparables et la mention « Calculé sur des prix affichés, pas sur des prix de vente. », avec la fiabilité et la version des règles.
- Dans l'avis de valeur, une annonce comparable n'a que son quartier, sa surface et son prix au m², y compris une annonce de l'agence : ni nom d'annonceur, ni référence, ni lien.
- « Télécharger le PDF » fabrique le fichier dans le navigateur. Le serveur garde la trace de chaque téléchargement : qui, quand, pour quelle estimation. Regarder l'aperçu ne compte pas.
- Une agence qui n'a pas de nom enregistré le lit dans l'aperçu : « Votre agence n’a pas de nom enregistré : le PDF sort sans en-tête d’agence. » Le fichier sort quand même.
- Dans l'aperçu, les deux tableaux prennent le focus : ils défilent au clavier, sur un écran étroit comme dans la fenêtre.
- Le bouton n'existe pas pour une estimation sans chiffre, quand l'agent d'estimation est éteint, ni pour une agence en lecture seule.
- Agents IA, carte « Estimation du bien » : troisième chiffre, « Avis de valeur en PDF », sur 7 jours.
- Consommation de l'IA : nouvelle ligne « Argumentaire d’estimation ».
- Le particulier garde son repère de prix, sans texte et sans PDF. Le comptable n'a pas accès à l'avis de valeur.
- Serveur : `GET /api/v1/valuations/{id}/pdf` (contenu de l'avis de valeur) et `POST /api/v1/valuations/{id}/pdf` (trace du téléchargement). Migration `V278` : `valuation.pitch_rejection`, table `valuation_pdf`. Service d'IA : `POST /api/match/argumentaire-estimation`.
- Pas encore là : l'ouverture du module aux agences (les pourcentages des corrections restent à arrêter, D-AGT-21) ; l'interrupteur « Utiliser l'IA » de l'agent à l'écran (lot 7).
- SF-33 : EX-AGT-086, 087, 088, 090, 123 ; CA-AGT-043, 044, 045, 047 ; T-AGT-01 appliquée.

# Changelog — agents-ia-sf33-lot-4-estimation-calcul-onglet-2027-01-01

- Fiche d'une annonce, nouvel onglet « Estimation ». Il n'existe que pour une agence dont le module de l'agent d'estimation est ouvert ; ce module reste coupé par défaut.
- L'agent confirme le bien (type, transaction, ville, quartier, surface, étage, état), prérempli depuis l'annonce, puis « Estimer ce bien ». Changer ces valeurs ne modifie pas l'annonce.
- Atlas calcule, sans IA, une fourchette basse, médiane et haute et un prix au m², à partir des annonces publiées de même type et de même transaction dans le quartier, une par bien, de 12 mois au plus.
- Sous trois annonces comparables : « Pas assez d’annonces comparables pour donner un chiffre. », sans fourchette ni fiabilité, et le bouton « Élargir à la ville ».
- Fiabilité : Bonne à partir de 8 comparables dans le quartier, Moyenne de 3 à 7, Faible à l'échelle de la ville.
- « Corrections appliquées » : surface, étage, état, avec leur pourcentage. Ces pourcentages sont ceux de la version 1 des règles, à arrêter (D-AGT-21).
- Tableau « Annonces comparables » : quartier, surface, prix au m². Une annonce de l'agence est marquée « Votre agence » et liée ; d'une annonce d'un autre annonceur, rien d'autre ne sort du serveur, ni nom, ni référence, ni lien, ni identifiant.
- Chaque résultat porte la mention « Calculé sur des prix affichés, pas sur des prix de vente. »
- Une estimation garde ses comparables, ses corrections et la version des règles. Relue plus tard, elle est identique, même si une annonce comparable a été retirée.
- Un agent estime ses annonces ; le manager et l'administrateur, toutes. Devant l'annonce d'un collègue, l'agent lit : « L’estimation de cette annonce est visible par son agent, un manager ou l’administrateur. » Le comptable et le particulier n'y ont pas accès.
- Agent d'estimation éteint : aucune estimation ne peut être demandée, l'onglet le dit, les estimations déjà faites restent lisibles.
- Agents IA, carte « Estimation du bien » : « Estimations » et « Sans chiffre » sur 7 jours. Sa page de réglages a un bloc « Calcul », qui dit les règles et leur version.
- Serveur : `GET` et `POST /api/v1/annonces/{id}/valuations`, `GET /api/v1/valuations/{id}`. Migration `V277` : table `valuation`.
- Pas encore là : l'argumentaire, l'avis de valeur en PDF, le cas du particulier, l'ouverture du module aux agences.
- SF-33 : EX-AGT-080 à 086 et 089 faites pour l'écran ; CA-AGT-041, 042, 043, 044, 046.

# Changelog — agents-ia-sf33-lot-3-controle-nuit-liste-carte-2027-01-01

- « Mes annonces », nouvel onglet « Alertes de diffusion », avec le nombre d'alertes à traiter. Il liste les alertes de l'agence, les plus graves d'abord : le constat, l'annonce, son agent, la nature, et un bouton qui mène à la correction. Un agent y trouve les alertes de ses annonces ; le manager et l'administrateur, toutes.
- En tête de la liste, « Dernière lecture des flux » : la date à laquelle Mubawab et Avito ont lu le flux de l'agence, ou « Pas encore lu ». L'écran ne dit rien d'autre de ce que le portail en a fait.
- Chaque nuit, quand l'agent de diffusion est allumé, Atlas relève trois constats de plus. « [Portail] n’a pas lu votre flux depuis 48 heures. » « Ce bien est vendu ou loué et son annonce est encore publiée. » « Aucune demande depuis 30 jours. » Il repasse aussi sur chaque annonce publiée : un prix devenu hors fourchette parce que ses voisines ont changé est signalé.
- Bien vendu ou loué : l'annonce signalée est celle choisie à « Conclure la vente ». Un acheteur entré par une annonce et qui en achète une autre ne fait signaler que la seconde.
- Nouveau bouton « Dépublier » sur cette alerte, dans la liste et sur la fiche. Il demande confirmation, suspend l'annonce, qui sort du prochain flux vers Mubawab et Avito et peut être republiée. L'alerte se clôt.
- Notification « Alerte de diffusion grave », dans Atlas, une fois par alerte : à l'agent de l'annonce, aux administrateurs et aux managers. Elle mène à l'alerte.
- L'alerte d'un flux non lu se clôt dès que le portail relit le flux.
- Agents IA, carte « Diffusion des annonces » : trois chiffres sur 7 jours (« Annonces contrôlées », « Alertes ouvertes », « Alertes corrigées »), le nombre d'alertes à traiter et le lien « Voir les alertes ». Sa page de réglages dit ce que l'agent contrôle, à chaque enregistrement et chaque nuit.
- Le module de l'agent de diffusion est ouvert à toutes les agences. La carte reste éteinte tant que l'administrateur ne l'allume pas.
- Aucune alerte ne modifie ni ne dépublie une annonce d'elle-même.
- Serveur : `GET /api/v1/listing-alerts` rend aussi `feeds` (dernière lecture de chaque flux) ; contrôle de nuit à 3 h 30. Migration `V276` : alerte de flux sans annonce, table `listing_check`.
- Pas encore là : le seuil de prix arrêté (D-AGT-17), les cases « Flux surveillés » de la maquette, le détail de chaque chiffre de la carte.
- SF-33 : EX-AGT-101 et 105 faites ; CA-AGT-049, 065.

# Changelog — agents-ia-sf33-lot-3-alertes-diffusion-2027-01-01

- Fiche d'une annonce, nouvel onglet « Alertes », avec le nombre d'alertes à traiter. Il n'existe que pour une agence dont le module de l'agent de diffusion est ouvert.
- Quand l'agent de diffusion est allumé, Atlas contrôle une annonce publiée après chaque écriture (création, modification, changement de statut, photo ajoutée ou retirée), sans IA. Quatre constats : « Photos » (moins de trois), « Champ vide dans un flux » (un champ qu'Atlas écrit dans le flux Mubawab ou Avito de l'agence est vide), « Doublon » (même adresse, même surface, même type dans l'agence), « Prix hors fourchette » (plus de 40 % au-dessus du haut ou en dessous du bas de la fourchette du quartier).
- Chaque alerte dit ce qui a été relevé, avec les chiffres, et mène à la correction : « Corriger le prix », « Corriger », « Ajouter des photos », « Comparer ».
- « Ignorer » demande un motif, 300 caractères au plus. L'alerte ignorée reste à l'écran avec son motif, le nom de qui l'a ignorée et la date ; elle ne revient que si le constat change.
- Aucune alerte ne modifie ni ne dépublie une annonce. Une alerte corrigée se referme seule au contrôle suivant ; une annonce qui n'est plus publiée perd ses alertes ouvertes.
- Un agent lit et ignore les alertes de ses annonces ; le manager et l'administrateur, toutes. Devant l'annonce d'un collègue, l'agent lit : « Les alertes de cette annonce sont visibles par son agent, un manager ou l’administrateur. »
- Agent de diffusion éteint : rien n'est contrôlé, l'onglet le dit, les alertes déjà relevées restent lisibles.
- Aucun texte ne dit qu'une annonce est « publiée sur » un portail, ni qu'un portail l'exige ou la refuse : Atlas ne le sait pas.
- Serveur : `GET /api/v1/listing-alerts?status&annonceId`, `POST /api/v1/listing-alerts/{id}/ignore`. Migration `V275` : table `listing_alert`.
- Pas encore là : le contrôle de nuit (flux non lu depuis 48 heures, bien conclu encore publié, 30 jours sans demande), la liste des alertes de l'agence, la notification d'une alerte grave, la carte de l'écran Agents IA, le bouton « Dépublier ». Le module reste coupé par défaut en production jusque-là.
- SF-33 : EX-AGT-100, 102, 103, 104 faites pour les quatre constats ; CA-AGT-048, 050, 051.

# Changelog — agents-ia-sf33-lot-2-langues-arabe-parcours-2027-01-01

- Agents IA, onglet « Réglages » de l'assistant du portail : nouveau bloc « Langues ». « Français » est toujours coché ; l'administrateur décoche « Arabe, de droite à gauche » pour son domaine, et l'enregistre avec le plafond du jour. Le manager et l'équipe Atlas le lisent sans le changer. L'historique écrit « Arabe retiré de votre domaine » ou « Arabe proposé sur votre domaine ».
- Sur le domaine d'une agence qui a retiré l'arabe, la fenêtre de l'assistant parle français, de gauche à droite, même au visiteur qui lit le portail en arabe. Le portail commun garde les deux langues. Sans réglage, une agence propose l'arabe.
- L'essai le montre : en mode « Domaine de l'agence », avec l'arabe demandé, « L’arabe est décoché dans les réglages : sur votre domaine, l’assistant répond en français. »
- La fenêtre ne dit plus que « cette conversation » est transmise. Elle écrit : « Votre demande sera transmise à l'annonceur, avec vos questions et vos messages sur cette annonce. », en français et en arabe.
- Arabe de la fenêtre relu pour la cohérence : cinq textes corrigés. En arabe, une phrase qui nomme un terrain, un bureau, un local ou un duplex lance maintenant la recherche guidée, comme en français ; « شقة للبيع » est lu comme un achat.
- Nouvelle fiche `SF-33_relecture_arabe.md` : tous les textes arabes de la fenêtre, le français d'origine et les questions ouvertes, pour le relecteur.
- Parcours 52 : un visiteur cherche depuis l'accueil, ouvre une annonce, questionne, signale, puis demande à être recontacté par l'agence nommée ; le même chemin en arabe à 390 px, de droite à gauche, sans violation axe en clair et en sombre et sans rien qui dépasse. Le parcours 51 règle aussi les langues.
- Serveur : `PUT /api/v1/agents/portal` accepte `settings.arabic` ; `GET /api/v1/portal/assistant/config` rend `languages` ; `POST /api/v1/agents/portal/preview` rend la langue dans laquelle l'assistant répond. Aucune migration.
- Pas encore là : la relecture de l'arabe par un locuteur natif, qui conditionne l'ouverture de l'assistant en production ; en arabe, les messages d'erreur du formulaire de contact repris par la fenêtre restent en français.

# Changelog — agents-ia-sf33-lot-2-badge-signalement-2027-01-01

- Assistant du portail : après son bonjour, il dit « Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l’annonceur. » quand Atlas a vérifié l'agence qui publie l'annonce. Jamais pour une annonce de particulier ni pour une agence non vérifiée ; « Annonce vérifiée » et « Bien vérifié » ne suffisent pas.
- Dans les résultats d'une recherche faite par l'assistant, « Vérifié Atlas » est écrit sur les annonces qui portent le badge.
- Au-dessus du formulaire « Être recontacté(e) » de la fenêtre : « Ne payez rien avant d’avoir visité le bien. »
- Nouveau choix « Signaler cette annonce » dans le menu de l'annonce. Le visiteur choisit un motif, les mêmes que sur la fiche, et envoie ; « signaler » ou « arnaque » écrits dans la saisie ouvrent le même choix. La fenêtre confirme : « Signalement envoyé à l’équipe de modération d’Atlas. Merci. »
- Le signalement ne porte que le motif : rien de la conversation ne l'accompagne, et l'annonceur n'en lit rien si le visiteur demande ensuite à être recontacté.
- Plateforme, « Annonces signalées » : chaque signalement dit « Venu de la conversation » ou « Venu de la fiche ». L'agence lit la même mention dans l'onglet « Publication » de son annonce.
- En essai depuis l'écran Agents IA, aucun signalement n'est envoyé ; la fenêtre le dit.
- En arabe aussi, de droite à gauche.
- Serveur : `POST /api/v1/portal/annonces/{id}/reports` accepte `origin` (`LISTING` par défaut, `ASSISTANT`) ; une autre valeur est refusée (400 `ORIGIN_INVALID`). Migration `V274` : colonne `annonce_report.origin`.
- Pas encore là : les motifs de la maquette (annonce trompeuse, bien déjà vendu ou loué, demande d'argent avant la visite), qui changeraient la nomenclature pour la fiche aussi ; le rappel « Ne payez rien… » dans le formulaire de contact de la fiche ; les langues du réglage, l'arabe relu et le parcours Playwright (2.3).
- SF-33 : EX-AGT-046 et 114 faites ; CA-AGT-023.
# Changelog — dossiers-par-type-lot-9-parcours-mandat-location-2027-01-01

- Mandat de location : un parcours à lui après les visites. « Candidature reçue », « Dossier complet », « Accord du bailleur », « Bail signé », puis « Gagné » ou « Perdu ». Jusqu'à « Visite effectuée », rien ne change. Le mandat de vente garde « Offre reçue », « Négociation » et « Compromis signé ».
- Les étapes se franchissent une à une. Si le candidat se retire, le dossier revient à « En commercialisation ». « Gagné » ne se propose qu'à « Bail signé ».
- Reprise des mandats de location en cours : « Offre reçue » et « Négociation » deviennent « Candidature reçue », « Compromis signé » devient « Accord du bailleur ». La reprise n'affirme ni dossier complet ni bail signé. L'historique de chaque dossier repris porte la ligne « Reprise : le mandat de location suit son propre parcours. ». Aucun e-mail, aucun webhook, aucune notification.
- Agence qui a publié son propre workflow du mandat de location : elle le garde, avec ses étapes, et peut le republier. Si elle le désactive, ses dossiers sont repris à ce moment-là.
- Bourse aux mandats : une offre transmise au bailleur mène le dossier de location à « Candidature reçue ». Une contre-proposition ne le déplace pas. Une offre suivante ne fait pas reculer un dossier plus avancé.
- Espace du bailleur : « Une candidature a été reçue », « Le dossier du candidat est complet », « Locataire retenu : bail en cours de signature », « Le bail est signé » ; grandes étapes « Candidature » et « Bail ».
- Rapport « Parcours » : les étapes s'appellent « Offre ou candidature » et « Compromis ou accord du bailleur ». Un passage écrit avant la reprise garde sa place.
- Aide : la page « Dossiers » décrit les étapes du mandat de location, en français et en arabe.
- **Changement cassant pour l'API** : sur un mandat de location au parcours standard, `PATCH /api/v1/dossiers/{id}/status` refuse `CRM_OFFER_RECEIVED`, `CRM_NEGOTIATION` et `CRM_COMPROMISE_SIGNED` (400). Les nouveaux codes : `CRM_APPLICATION_RECEIVED`, `CRM_APPLICATION_COMPLETE`, `CRM_LANDLORD_APPROVED`, `CRM_LEASE_SIGNED`.
- Serveur : aucune route nouvelle. Migration V273 : reprise des données, sans table ni colonne. À passer à la main en production juste avant le déploiement (ADR 0007). Script de retour : `backend/src/main/resources/db/retour/U273__Rent_mandate_journey.sql`, à la main, avant de redéployer la version précédente.
- SF-03 : décision D17 (répond à Q5), EX-CRM-076 à 082 faites, R-CRM-23 à 25 tenues, CA-CRM-39 à 43. Parcours 53.
- Pas encore là : « Dossier complet » n'est pas lié aux pièces du candidat, qui vivent dans son propre dossier de location ; la reprise s'écrit dans l'historique des statuts, pas dans le fil d'activité de la fiche ; le rapport « Parcours » ne sépare pas la candidature de l'offre.

# Changelog — agents-ia-sf33-lot-2-doublons-2027-01-01

- Assistant du portail : une seconde demande du même visiteur sur la même annonce complète son dossier ouvert, au lieu d'en créer un autre. Le visiteur est reconnu par son téléphone, sous n'importe quelle écriture (`06…`, `+212…`), sinon par son e-mail, dans l'agence de l'annonce seulement. Un dossier gagné ou perdu n'est pas rouvert : la demande ouvre un nouveau dossier.
- Le dossier complété peut venir du formulaire de contact de la fiche.
- Dans le dossier : la nouvelle demande s'ajoute au fil, avec sa preuve d'accord. La fiche (nom, téléphone, e-mail) n'est pas changée ; un nom, un téléphone ou un e-mail différent est écrit dans la demande, pour que l'agent décide.
- L'agent qui suit le dossier reçoit la notification « Nouvelle demande du client », qui ouvre la chronologie du dossier ; sans agent attribué, toute l'agence la reçoit. Le dossier n'est pas redistribué et le visiteur ne reçoit pas de second accusé de réception.
- Le visiteur lit la même confirmation que la première fois : la fenêtre ne dit à personne qu'un numéro est déjà connu de l'agence.
- Un envoi reçu deux fois (double clic) n'est écrit qu'une fois. Les mêmes mots renvoyés plus de dix minutes après sont gardés comme une relance.
- Carte de l'assistant du portail : « Visiteurs transmis » compte un visiteur une fois, même s'il écrit deux fois.
- Serveur seulement, aucune migration, aucun changement à l'écran.
- Pas encore là : la même règle pour le formulaire de contact de la fiche et la réservation de visite, qui créent encore un dossier à chaque demande ; le badge « Vérifié Atlas » et le signalement depuis la conversation (fin de la demande 2.2) ; les langues, l'arabe relu et le parcours Playwright (2.3).
- SF-33 : EX-AGT-043 faite ; CA-AGT-022.

# Changelog — agents-ia-sf33-lot-2-recontact-accord-2027-01-01

- Assistant du portail : dès qu'une annonce est choisie, « Être recontacté(e) » reste à portée à chaque étape. Le bouton est sous les choix de la recherche guidée (acheter ou louer, ville, budget, pièces) et parmi ceux des résultats ; il ouvre la demande sur l'annonce de la page. Si l'annonceur ne reçoit pas par l'assistant, « Ouvrir le formulaire de contact » prend sa place.
- « Rappelez-moi » écrit au milieu d'une recherche ouvre la demande, au lieu de reposer la question en cours.
- La case d'accord de la fenêtre nomme l'annonceur : « J’accepte d’être recontacté(e) par [agence] au sujet de ma demande, par téléphone, WhatsApp ou e-mail. ». Pour un particulier, elle dit « le particulier qui publie cette annonce », sans son nom. En arabe aussi.
- La preuve d'accord du dossier garde ce texte, écrit par le serveur, avec sa version (`ASSISTANT_CONTACT_V1`) et sa langue. La fenêtre dit quelle version elle a montrée ; si ce n'est pas celle en vigueur, le serveur répond 400 `CONSENT_TEXT_OUTDATED`, ne garde rien, et la fenêtre demande de recharger la page.
- Les autres formulaires (contact de la fiche, réservation de visite, programmes neufs) gardent leur case et sa version `PUBLIC_CONTACT_V1`.
- Corrigé au passage, vu dans un navigateur : en thème sombre, un choix survolé n'avait pas assez de contraste.
- Serveur : `POST /api/v1/portal/assistant/handoff` attend `consentVersion`. Aucune migration.
- À faire avant l'ouverture au public : validation du texte d'accord par l'avocat, en français et en arabe.
- Pas encore là : les doublons, le badge « Vérifié Atlas » et le signalement depuis la conversation (fin de la demande 2.2) ; les langues, l'arabe relu et le parcours Playwright (2.3).
- SF-33 : EX-AGT-042 et 044 faites ; CA-AGT-021, et CA-AGT-020 pour « Être recontacté(e) ».

# Changelog — dossiers-par-type-lot-8-prix-mandat-2027-01-01

- Mandat de vente : carte « Prix et positionnement » sur la fiche du dossier, sous « Diffusion ». Elle montre le prix affiché (celui de l'annonce ; à défaut le prix demandé par le propriétaire), le net vendeur, l'estimation de l'agence, une jauge du prix sur l'estimation haute avec une phrase de lecture, et l'écart au repère de prix.
- Estimation de l'agence : une fourchette saisie dans le dossier (« Renseigner l'estimation », puis « Modifier »). Tant que rien n'est saisi, la carte reprend l'estimation de la proposition que le propriétaire a acceptée et le dit. L'estimation saisie dans le dossier reste à l'agence : le propriétaire ne la lit nulle part.
- Net vendeur : le prix moins la part d'honoraires à la charge du vendeur, hors impôts et frais de notaire, avec le calcul de la bourse aux mandats. Il n'apparaît que pour un mandat signé sur Atlas ; les honoraires d'un mandat papier ou verbal ne sont pas enregistrés.
- Repère de prix : « N % au-dessus du prix au m² des annonces comparables ». C'est le chiffre de la suggestion « Revoir le prix avec le vendeur », même calcul et même seuil de 15 %. Sans trois annonces comparables, la carte n'en dit rien.
- Mandat de location : carte « Conditions de location ». Charges, dépôt de garantie (en mois et en dirhams), durée minimale du bail, date de disponibilité. Ce sont les conditions de l'annonce du bien : la carte les lit et les modifie sur l'annonce, le portail et la fiche imprimable montrent donc la même chose. Sans annonce de location, la carte dit où elles se renseignent.
- Historique du dossier : « … a mis à jour l'estimation de l'agence » ou « … a mis à jour les conditions de location », sans montant.
- Serveur : `GET`, `PUT /api/v1/dossiers/{id}/mandate-terms`, pour les rôles qui voient le dossier. Migration V272 : table `dossier_mandate_estimate`, une ligne au plus par dossier, supprimée avec lui. À passer à la main en production (ADR 0007). Aucune table pour les conditions de location.
- Pas de module : la carte est ouverte à toutes les agences, elle ne porte aucune donnée personnelle. Décision D16 de SF-03.
- Aide : la page « Dossiers » décrit les deux cartes, en français et en arabe.
- SF-03 : EX-CRM-070 à 075 faites, R-CRM-20 à 22 tenues, CA-CRM-33 à 38. Parcours 52, et un contrôle ajouté au parcours 06.
- Pas encore là : montrer l'estimation révisée au propriétaire (décision à prendre) ; le net vendeur d'un mandat papier ou verbal, faute d'honoraires enregistrés ; le workflow propre au mandat de location (question Q5).
# Changelog — agents-ia-sf33-lot-2-accueil-en-tete-2027-01-01

- L'assistant du portail est présent dès l'accueil. Le visiteur y lance une recherche, ouvre une annonce trouvée, et retrouve l'assistant sur la fiche avec « Être recontacté(e) ».
- Sur le domaine propre d'une agence, où sa page tient lieu d'accueil, cette page porte l'assistant de l'agence. Sur le portail commun, la page d'une agence ne le porte pas.
- L'en-tête de la fenêtre dit qui parle : « Assistant du portail », ou « Assistant de [agence] » sur le domaine d'une agence, suivi de « automatique, sans IA ». « avec IA » s'affichera quand le serveur le dira (lot 7). « Assistant Atlas » n'est plus écrit.
- Sans annonce ouverte, une phrase qui nomme un bien (« appartement à Tanger ») lance la recherche, et la ville dite n'est pas redemandée. Avant, l'assistant répondait d'ouvrir une annonce.
- Corrigé au passage, vu dans un navigateur : la fenêtre passait sous le bandeau de l'accueil ; à 390 px, le bouton de l'assistant cachait la dernière ligne du pied de page.
- Aucun changement côté serveur, aucune migration. L'assistant reste éteint tant que `atlas.portal-assistant.enabled` ne l'ouvre pas.
- Pas encore là : « Être recontacté(e) » visible à chaque étape, l'accord qui nomme l'agence, les doublons, le signalement depuis la conversation (suite de la demande 2.2) ; les langues, l'arabe relu et le parcours Playwright (2.3).
- SF-33 : EX-AGT-041 et 045 faites ; CA-AGT-020 pour l'accueil et l'en-tête.

# Changelog — agents-ia-sf33-lot-2-assistant-par-agence-2027-01-01

- Assistant du portail, agence par agence. Sur le portail commun, l'assistant ne transmet un visiteur qu'à une agence qui a allumé son assistant. Sinon, ses annonces restent citées et la fenêtre dit « Pour cette annonce, utilisez le formulaire de contact de la fiche. », avec le bouton « Ouvrir le formulaire de contact » ; aucune coordonnée n'est demandée. Une annonce de particulier reçoit toujours.
- Plafond de conversations par jour : par agence sur son domaine (réglable par l'administrateur, de 10 à 2 000, 200 par défaut) et pour le portail commun (1 500 par défaut). La première ouverture de la fenêtre pendant une visite est comptée, sans adresse ni identifiant de visiteur. Le plafond atteint, la fenêtre n'est plus proposée jusqu'au lendemain (heure du Maroc) ; le formulaire de contact reste.
- Sur le domaine d'une agence, c'est maintenant le serveur qui limite la recherche de l'assistant aux annonces de cette agence, quoi que l'écran envoie.
- Écran « Agents IA » : l'onglet « Réglages » de l'assistant du portail a une section « Sur votre domaine » avec le champ « Conversations par jour, au plus » ; le manager et l'accès support le lisent. L'historique garde chaque changement de plafond. La carte compte les conversations et les visiteurs transmis sur 7 jours.
- Serveur : `POST /api/v1/portal/assistant/conversations` (204, 409 `ASSISTANT_OFF`, 429 `ASSISTANT_DAILY_CAP`), `GET /api/v1/portal/assistant/annonces`, `GET /api/v1/portal/assistant/annonces/{id}/handoff` ; le passage de main répond 409 `ASSISTANT_OFF` quand l'agence de l'annonce est éteinte, en lecture seule ou sans le module ; `PUT /api/v1/agents/portal` accepte `settings.dailyCap`. Migration `V271` : table `portal_assistant_day`, sans donnée personnelle.
- Déploiement : le plafond du portail commun se règle par `ATLAS_PORTAL_ASSISTANT_DAILY_CAP`. Là où l'assistant est déjà ouvert, les agences qui n'ont pas allumé leur assistant ne reçoivent plus de visiteur par lui, seulement par le formulaire de contact.
- Pas encore là : l'assistant sur l'accueil, l'accord qui nomme l'agence, les doublons, le signalement depuis la conversation, les langues, l'arabe relu et le parcours Playwright (suite du lot 2) ; « Devenus visite » et « à traiter » de la carte.
- SF-33 : EX-AGT-034 (serveur), 039 et 040 faites ; CA-AGT-013, 018, 019 et la partie `config` de CA-AGT-059.

# Changelog — agents-ia-sf33-lot-1-reglages-essai-2027-01-01

- Écran « Agents IA » : chaque carte ouvre la page de son agent IA (`/pro/agents-ia/{agent}`), avec trois onglets. « Réglages » : ce que fait l'agent IA, ce qu'il ne fait jamais, ce qui se passe s'il est éteint, son état, et l'interrupteur pour l'administrateur. « Essayer » : l'essai. « Historique » : les 50 derniers allumages et extinctions, avec leur auteur.
- Essai de l'assistant du portail, pour l'administrateur et le manager : la fenêtre du portail est posée dans la page, sous le bandeau « Essai : rien n'est envoyé, aucun dossier n'est créé. ». On choisit le mode (portail commun ou domaine de l'agence) et la langue (français ou arabe), puis on converse comme un visiteur, jusqu'au passage de main.
- L'essai n'écrit rien : ni dossier, ni message, ni consentement, ni chiffre. Les coordonnées saisies ne quittent pas le navigateur ; à la place de l'envoi, la fenêtre affiche le texte que l'agent aurait lu dans le dossier. La réservation d'une visite n'est pas ouverte.
- Le passage de main ne s'essaie que sur une annonce publiée de l'agence. Une agence en lecture seule garde l'essai ; une agence suspendue non. L'équipe Atlas n'essaie pas, même en accès support. Les trois autres agents IA n'ont pas encore d'essai.
- Serveur : `POST /api/v1/agents/{key}/preview` (lecture faite en POST, exemptée du garde de lecture seule) et `GET /api/v1/agents/{key}/history` ; le nom de l'auteur est gardé dans la trace d'audit de chaque allumage. Aucune migration.
- Corrigé au passage : dans les notes de l'écran Agents IA, les liens n'avaient pas assez de contraste en thème sombre.
- Pas encore là : le plafond et les langues de l'assistant (lot 2), l'interrupteur de l'IA et le jeu d'essai (lot 7), les chiffres sur 7 jours et le « à traiter » de chaque carte (lots 2 à 5).
- SF-33 : EX-AGT-020 et 021 faites pour l'assistant du portail ; CA-AGT-008, 061 et 063. Parcours 51.
# Changelog — dossiers-par-type-lot-7-financement-2027-01-01

- Financement de l'acquéreur et solvabilité du locataire, derrière un module coupé par défaut (`module.dossier_finance`) : aucune agence ne les voit tant que le module ne lui est pas ouvert, et il ne s'ouvre qu'après l'avis du juriste (loi 09-08). Décision D15 de SF-03.
- Dossier d'achat : apport, crédit envisagé, accord de principe de la banque. Le serveur calcule la part de l'apport dans le budget du projet et ce qui manque pour le couvrir. Dossier de location : situation professionnelle, profession, revenu mensuel net. Le serveur calcule le taux d'effort (loyer du projet sur revenu net) et dit s'il dépasse le seuil de l'agence. Rien ne bloque une étape.
- Fiche du dossier : carte « Financement » ou « Solvabilité » sous « Son projet ». Les montants sont masqués à l'ouverture ; « Afficher » les montre avec une jauge et une phrase de lecture, « Masquer » les retire. « Modifier » et « Effacer » (avec confirmation) sont sur la carte révélée.
- Accès : l'agent à qui le dossier est attribué, les managers et l'administrateur. Un agent collègue voit que la carte est renseignée, par qui et quand, sans montant (403 `FINANCE_RESTRICTED` à la lecture). Le comptable et l'équipe Atlas n'y ont pas accès.
- Traces : chaque affichage des montants écrit une consultation dans le journal de l'agence. L'historique du dossier dit « … a mis à jour le financement » ou « … a effacé la solvabilité ». Aucune trace ne porte un montant.
- Règles des dossiers : pour le type Location, l'administrateur règle le seuil du taux d'effort, de 10 à 60 %, 33 % par défaut.
- Serveur : `GET /api/v1/dossiers/{id}/finance/state`, `GET`, `PUT`, `DELETE /api/v1/dossiers/{id}/finance`, `GET`, `PUT /api/v1/dossier-finance/settings`. Migration V270 : table `dossier_finance`, une ligne au plus par dossier, supprimée avec lui. Les montants ne figurent ni dans la fiche du dossier, ni dans la liste, ni dans les exports, ni dans l'API publique ; un test échoue si un autre paquet du serveur lit cette table.
- Déploiement : un serveur qui définit `ATLAS_FEATURES_OFF_BY_DEFAULT` doit y ajouter `module.dossier_finance` avant la mise en production, car la variable remplace la liste par défaut ; sinon le module s'ouvre à toutes les agences. La migration V270 se passe à la main, comme les autres (ADR 0007).
- Pas encore là : l'avis du juriste sur la finalité, la durée de conservation et l'effacement à la clôture (question Q6 de SF-03) ; le chiffrement de ces colonnes en base ; le financement dans l'aperçu de la liste, volontairement absent ; le paragraphe du centre d'aide, à écrire quand le module s'ouvrira.
# Changelog — pieces-mandat-signe-en-ligne-2027-01-01

- Correction. La pièce « Mandat signé » n'est plus reçue que si les deux parties ont fini de signer le mandat en ligne sur Atlas. Avant, elle passait à « Reçue » avec la mention « Signé sur Atlas le … » dès que le mandat portait une date de signature, donc aussi quand l'agence déclarait une signature sur papier ou passait le dossier à « Mandat signé », sans document ni mention « Vue sur place » (contraire à R-CRM-15).
- Effet pour l'agence : sur un mandat signé sur papier, la pièce redevient « Attendue » tant que le scan du mandat n'est pas déposé ou que l'agent ne la déclare pas « Vue sur place ». La jauge « Pièces reçues : N sur M » de la fiche et de la liste baisse d'autant. Rien n'est supprimé, aucune étape n'est bloquée (R-CRM-14).
- Serveur : `DossierPieceService` lit `mandate_document.completed_at` au lieu de `mandate.signed_at`. Aucune migration, aucun changement d'API.
- Tests : `DossierPiecesBackendE2ETest` couvre le mandat signé en ligne, la signature papier déclarée et la signature en ligne par une seule partie, sur la fiche et dans le résumé de la liste.

# Changelog — agents-ia-sf33-lot-1-ecran-2026-12-31

- Nouvel écran « Agents IA » (`/pro/agents-ia`, menu Administration, palette de commandes) pour l'administrateur et le manager d'une agence : une carte par agent IA (assistant du portail, suivi des leads, estimation du bien, diffusion des annonces) avec son état, ce qu'il fait et ne fait jamais, ce qu'il attend et le lien pour le lever, plus la consommation du mois (requêtes d'IA, messages) et une carte Atlas IA.
- Cinq états : Allumé, Allumé sans IA, Éteint, En attente, Bloqué. L'administrateur allume et éteint ; éteindre demande une confirmation qui dit ce qui s'arrête. Le manager lit. L'agent et le comptable sont refusés. L'équipe Atlas ne lit qu'en accès support et n'allume jamais à la place de l'agence.
- Allumer un agent IA auquel il manque un prérequis que l'agence peut lever (WhatsApp, modèles approuvés) garde la décision : la carte passe En attente et l'agent IA démarre seul ensuite. Hors forfait, l'allumage est refusé (409 `AGENT_BLOCKED`) sans rien écrire. Proposition appliquée, à confirmer (D-AGT-09) : suivi des leads et estimation à partir du niveau Agence.
- Assistant du portail : sur le domaine d'une agence, la fenêtre n'apparaît plus que si l'administrateur de cette agence a allumé l'agent IA. Avant, la propriété du serveur l'ouvrait à toutes les agences ; elle reste le coupe-circuit général. Agence suspendue ou en lecture seule : l'assistant quitte son domaine.
- Serveur : quatre clés de module `module.agent.portal`, `module.agent.follow_up`, `module.agent.valuation`, `module.agent.syndication`, coupées par défaut ; `GET /api/v1/agents` et `PUT /api/v1/agents/{key}` ; réglages dans la section `agents` de `organization_settings.settings` ; un événement d'audit par allumage et extinction. Aucune migration.
- Déploiement : un serveur qui définit `ATLAS_FEATURES_OFF_BY_DEFAULT` doit y ajouter les quatre clés avant la mise en production, car la variable remplace la liste par défaut.
- Pas encore là : le panneau de réglages, l'essai et l'historique de chaque agent IA (suite du lot 1) ; les trois chiffres sur 7 jours et le « à traiter » de chaque carte, affichés « — » jusqu'au lot de leur agent IA.

# Changelog — dossiers-par-type-lot-6-pieces-2026-12-31

- Pièces attendues par type de dossier. Achat : pièce d'identité, accord de principe de la banque, justificatif d'apport. Location : pièce d'identité, contrat de travail, trois derniers bulletins de paie, attestation de salaire. Mandat : titre foncier, plan cadastral (vente), attestation du syndic, pièce d'identité du propriétaire, mandat signé. Un prospect et une demande de démo n'en ont pas.
- Fiche du dossier : carte « Pièces de l'acquéreur », « Pièces du locataire » ou « Pièces du bien », avec la jauge « Pièces reçues : N sur M », l'état de chaque pièce et sa preuve. Une pièce est reçue par un document rattaché, par la mention « Vue sur place » (nom de l'agent et date, ligne dans l'historique) ou, pour « Mandat signé », par la signature du mandat sur Atlas. Une pièce manquante ne bloque aucune étape.
- Onglet documents : le dépôt propose la pièce attendue ; chaque document de la liste peut être rattaché ou détaché après coup. Rattacher un document ne le partage pas avec le client.
- Liste des dossiers : l'aperçu montre « Pièces reçues : N sur M », lu avec le résumé de la page.
- Règles des dossiers : l'administrateur de l'agence règle les pièces de chaque type (renommer, ajouter, retirer, ordonner) et peut revenir au modèle d'Atlas. Retirer une pièce n'efface ni document ni mention.
- Serveur : `GET /api/v1/dossiers/{id}/pieces`, `PUT` et `DELETE /api/v1/dossiers/{id}/pieces/{code}/seen`, `pieceCode` au dépôt d'un document, `PATCH /api/v1/documents/{id}/piece`, `pieces` dans `GET /api/v1/dossiers/summaries`, `GET`, `PUT`, `DELETE /api/v1/dossier-piece-rules`.
- Migration V269 : colonne `document.piece_code`, tables `dossier_piece_seen` et `dossier_piece_rule`. À passer à la main en production (ADR 0007).
- Corrigé au passage : la barre de progression du design system ne changeait pas de teinte quand son état changeait, et n'avait pas de page Storybook ; la zone de dépôt et la liste des documents avaient un fond blanc en thème sombre.
- Aide : la page « Dossiers » décrit les pièces attendues, en français et en arabe.
- SF-03 : EX-CRM-058 à 063 faites, R-CRM-14 à 16 tenues, CA-CRM-22 à 26. Parcours 50. Restent ouverts : la durée de conservation des justificatifs (Q6) et le dépôt par le client (Q7).

# Changelog — agents-ia-sf33-lot-0-passage-de-main-2026-12-31

- Assistant du portail : le texte que l'agent lit dans le dossier après un passage de main est écrit par le serveur. Une phrase de résumé avec le titre de l'annonce, les critères de la recherche, puis les échanges sur l'annonce transmise.
- Les réponses de l'assistant y sont réécrites d'après la fiche publiée (prix, surface et pièces, quartier, équipements, refus de l'adresse et de la négociation). Le navigateur n'envoie plus aucune phrase de l'assistant : seulement le sujet de chaque question choisie.
- Ce que le visiteur a tapé tient sur une ligne, entre guillemets, derrière « Texte saisi par le visiteur ». Un texte qui imite une réponse (« Assistant : prix négocié ») reste marqué comme saisi.
- Une conversation qui a porté sur plusieurs annonces ne laisse dans le dossier que les échanges sur l'annonce transmise ; rien d'une autre annonce ni d'une autre agence.
- Serveur : `POST /api/v1/portal/assistant/handoff` reçoit `steps` (40 étapes au plus, texte saisi de 600 caractères au plus) à la place de `transcript`, qui est ignoré s'il est encore envoyé. Aucune migration.
- Écran : la fenêtre garde les questions choisies et les textes saisis sur l'annonce ouverte ; les phrases de recherche ne partent pas. Quand le visiteur ouvre une autre annonce, ses questions sont de nouveau proposées.
- SF-33 : EX-AGT-037 et 038 faites, R-AGT-08 et 09 tenues, CA-AGT-016 et 017 écrits. Reste : la fenêtre dit encore « cette conversation » au visiteur (lot 2, avec la relecture de l'arabe).

# Changelog — dossiers-par-type-suites-lot-5-2026-12-31

- Liste et tableau des dossiers : un mandat conclu hors d'Atlas (papier ou accord verbal) montre son bien et son prix, comme sa fiche. Le bien n'est lu que si l'agence l'a saisi elle-même.
- Rapprochement : le type du dossier compte, dans les deux sens. Une annonce de location ne propose plus un dossier d'achat dont les critères ne disent pas « vente » ou « location », et un dossier de location ne reçoit plus de biens à vendre. Un prospect reste ouvert aux deux. Les rapprochements déjà proposés au client ou suivis d'une visite gardent leur historique.
- Prospect précisé en Location : les personnes inscrites comme acquéreurs du dossier en deviennent les locataires ; l'ancien rôle reste dans l'historique. Un locataire inscrit sur un dossier précisé en Achat le reste (locataire en place).
- Aide : la page « Dossiers » dit que le troisième onglet porte le nom du type (« Bail et documents », « Mandat et documents »), en français et en arabe.
- SF-03 : les trois « Reste » des EX-CRM-055 et EX-CRM-057 sont levés. Aucune migration, aucun écran modifié.

# Changelog — agents-ia-sf33-lot-0-documents-2026-12-31

- SF-33 Agents IA entre dans le dépôt : assistant du portail, suivi des leads, estimation du bien, diffusion des annonces, écran Agents IA et volet plateforme. 84 exigences (EX-AGT), 28 règles (R-AGT), 65 critères d'acceptation (CA-AGT), 20 décisions (D-AGT). Statut : brouillon ; seul l'assistant du portail sans IA existe (lot A0), éteint par défaut.
- Six corrections tirées de la lecture du code : aucune migration au lot 1 (les réglages des agents IA vont dans `organization_settings.settings`) ; aucun numéro de migration réservé ; le test du menu est `layout/navigation.spec.ts` ; la route du PDF attend une décision (T-AGT-01) ; aucune preuve d'humain n'existe encore (T-AGT-02) ; du lot 2 au lot 6, le portail commun se règle par des propriétés du serveur (T-AGT-03).
- Plan d'implémentation : `05_roadmap/06_plan_sf33_agents_ia.md`, neuf lots, 21 demandes de fusion, 46 à 71 jours, avec la correspondance entre chaque vue de la maquette et le code à écrire.
- Maquette cliquable : `frontend/design-system-source/agents-ia.html` (9 écrans, 59 états, 11 rôles, clair et sombre, français et arabe), avec son entrée dans l'index et le menu des maquettes. Elle n'envoie et n'enregistre rien.
- Reports : ligne SF-33 dans `specs/README.md`, R-AGT-01 à 28 dans `02_regles_metier.md`, § 11 quinquies de la nomenclature, entrée « Après le lancement » des jalons, ligne 31 du carnet, CH-022 au registre (proposé, dates à décider).
- Aucun code d'application, aucune migration. Le passage de main écrit par le serveur (EX-AGT-037 et 038) reste à faire dans la seconde demande de fusion du lot 0.

# Changelog — dossiers-par-type-lot-5-2026-12-31

- Fiche du dossier, en-tête : le rôle du client dans une pastille, le chiffre clé du type à droite du titre (budget, loyer, prix affiché, loyer demandé) et trois liens directs, « Appeler », « WhatsApp » et « E-mail ». Une origine inconnue n'est plus écrite.
- L'onglet documents porte le nom du type : « Compromis et documents », « Bail et documents », « Mandat et documents ». Les liens existants l'ouvrent toujours.
- Une seule carte « Prochaine action » : la prochaine échéance planifiée d'abord (tâche à marquer comme faite, rendez-vous avec son lieu et ses notes), les suggestions ensuite. Sans rien de prévu, elle le dit et propose une tâche ou un rendez-vous ; la tâche créée d'ici est rattachée au dossier. Les cartes « Prochain rendez-vous » et « À faire maintenant » sont retirées.
- Fiche d'un mandat : cartes « Bien confié », « Mandat » (type, durée, échéance, honoraires, titre foncier) et « Diffusion » (annonces, visites planifiées, offres reçues), et à droite les acquéreurs ou les locataires de l'agence pour ce bien. Sans annonce en ligne, la carte dit de publier d'abord l'annonce. Un bien confié sur papier ou par accord verbal dit son origine, sans conditions inventées.
- Prospect : la carte « Projet à préciser » le range en Achat ou en Location, à la même étape et sous le même numéro, avec une ligne dans l'historique ; l'affaire déjà ouverte suit. Le choix se confirme, il ne se défait pas depuis l'écran. Un bien confié reste un nouveau dossier de mandat.
- Serveur : `POST /api/v1/dossiers/{id}/case-type` (prospect ouvert vers Achat ou Location seulement) et `GET /api/v1/dossiers/{id}/mandate-sheet` (bien, mandat, annonces, visites, offres ; adresse et titre foncier seulement tant que le mandat signé sur Atlas est en cours). Aucune migration.
- La boîte « Nouvelle tâche » porte son titre comme nom pour les lecteurs d'écran ; dans une colonne étroite, les boutons de la liste des acquéreurs passent à la ligne au lieu d'être coupés.
- SF-03 : EX-CRM-053 à 057 faites, R-CRM-12 et 13 tenues ; le palier décidé (D9) est codé. Parcours 23 et 06.

# Changelog — dossiers-cartes-du-tableau-2026-12-31

- Tableau des dossiers : chaque carte dit ce que dit la ligne de la liste. Pour un acquéreur ou un locataire, sa recherche et ses secteurs ; pour un vendeur ou un bailleur, le bien confié et son quartier ; le chiffre clé du type (budget maximum, loyer maximum, prix affiché, loyer demandé) ; la prochaine action, en rouge et « En retard » quand son échéance est passée, sinon « Aucune action prévue » ou « Dossier clôturé ».
- Tous types mêlés, la carte dit son type et ce que mesure le montant (« Budget », « Loyer demandé, par mois ») ; avec un type choisi, elle ne les répète pas. Un lecteur d'écran entend le nom du chiffre avant le montant.
- La prochaine action remplace la date de dernière modification, qui se lisait comme une échéance. Le téléphone et l'annonce laissent la place à la recherche ou au bien ; ils restent sur la carte d'un dossier dont le résumé n'a pas pu être lu.
- Le tableau lit le résumé de ses cartes en même temps qu'elles (une demande par centaine de cartes), et le relit après un dépôt et après « Voir plus ».
- Design system (`ds-kanban-column`) : la carte accepte une précision sous le sous-titre, un chiffre mis en avant avec son nom et sa note, et une échéance en toutes lettres ; le sous-titre tient sur deux lignes. Histoire Storybook « DetailedCards ».
- Aucun changement côté serveur, aucune migration.
- SF-03 : EX-CRM-051 et EX-CRM-052 complétées (la carte du tableau n'est plus dans ce qui reste). Parcours 48.

# Changelog — dossiers-par-type-lot-4-2026-12-31

- Tableau des dossiers : avec un type choisi, une colonne par étape de ce type, dans l'ordre du workflow de l'agence et avec ses libellés (dix colonnes pour un mandat de vente). Sans type, les six colonnes communes restent. Une ligne au-dessus du tableau dit ce que sont les colonnes.
- Déposer une carte suit les règles de la fiche, lues sur le serveur au moment du dépôt : un passage non permis est refusé, la carte revient et le message dit les étapes possibles ; « Gagné » et une perte avec raison ouvrent le dossier pour conclure ; un passage soumis à accord laisse la carte en place et part chez le manager. La liste de passages écrite dans l'écran est retirée.
- Une carte tenue près d'un bord fait défiler le tableau jusqu'aux étapes hors de vue, quelle que soit la colonne survolée, quatre fois plus vite qu'avant.
- Design system (`ds-kanban-column`) : la poignée d'une carte n'a plus de nom sans rôle (défaut d'accessibilité), l'étiquette d'une carte est lisible en thème sombre.
- Aucun changement côté serveur, aucune migration.
- SF-03 : EX-CRM-052 faite. Parcours 49, 46 et 13. Corrigé dans la spec : l'état de EX-CRM-051 (lot 3) était rangé dans la ligne du lot.

# Changelog — dossiers-par-type-lot-3-2026-12-31

- Liste des dossiers : chaque ligne dit la recherche d'un acquéreur ou d'un locataire, ou le bien confié par un vendeur ou un bailleur, le montant qui compte pour ce type (budget maximum, loyer maximum, prix affiché, loyer demandé) et la prochaine action, « En retard » quand son échéance est passée. L'étape affichée est l'étape exacte, dans les mots de l'agence.
- Avec un type choisi, les en-têtes des colonnes parlent de ce type ; tous types mêlés, chaque montant dit ce qu'il mesure. La liste se range en colonnes, en quatre colonnes ou en trois lignes par dossier selon la place que lui laisse l'aperçu.
- Aperçu : le chiffre clé du type en tête, la recherche ou le bien, puis un encadré « Prochaine action ». Sur téléphone, la carte dit la même chose en toutes lettres.
- Serveur : `GET /api/v1/dossiers/summaries?ids=` rend le résumé d'une page de dossiers (cent au plus) en un nombre constant de requêtes, pour les seuls dossiers que l'utilisateur a le droit de voir. La réponse de la liste ne change pas. Aucune migration.
- SF-03 : EX-CRM-051 faite. Parcours 48.

# Changelog — dossiers-par-type-lot-2-2026-12-31

- Liste des dossiers : une puce par type (Achat, Location, Mandat de vente, Mandat de location, Prospect) avec le nombre de dossiers, et « Tous les types ». Le tableau suit le type choisi.
- Avec un type choisi, le filtre d'étape propose les étapes de ce type, dans l'ordre du workflow publié par l'agence (sinon du modèle système), avec leur nombre de dossiers. « Offre reçue » ne montre plus les mandats en négociation, que « Rendez-vous » confondait. Sans type, les six états communs restent, avec leur nombre.
- Le type et l'étape restent dans l'adresse : on les retrouve au retour d'un dossier, par le bouton Précédent du navigateur comme par le lien « Dossiers » de la fiche.
- Un filtre actif a toujours sa puce : quand les étapes du type remplacent les états communs, l'état commun encore choisi est retiré et la liste rechargée ; une étape choisie que le serveur ne liste pas garde sa puce.
- Serveur : `GET /api/v1/dossiers/facets` compte par type et par étape en une requête, sur les dossiers que l'utilisateur a le droit de voir ; `GET /api/v1/dossiers` accepte `statusCode` (étape exacte). Aucune migration.
- SF-03 : EX-CRM-049 et 050 faites. Parcours 47.

# Changelog — assistant-portail-saisie-libre-2026-12-31

- Assistant du portail : les choix sont dans la conversation, sous le dernier message, qui défile seule ; la zone de saisie reste visible et libre à chaque étape, formulaire de contact compris.
- Un texte tapé est lu par mots connus, en français et en arabe, sans IA (`assistant-understanding.ts`) : sujet de la fiche, achat ou location, ville du portail, budget, pièces, visite, contact. Non compris, l'assistant le dit.
- Corrigé : titre illisible, « 2 pièces ou plus » alors que la recherche est exacte, « Voir tous les résultats » sans résultat, nombre de pièces perdu en ouvrant la recherche (`?pieces=`), montants à l'envers en arabe.
- Pile locale : `ATLAS_PORTAL_ASSISTANT_ENABLED` passe par `infra/.env` ; éteint par défaut.

# Changelog — dossiers-par-type-lot-1-2026-12-31

- Dossiers : chaque dossier porte le repère de son type (marine pour qui cherche un bien, cuivre pour qui confie un bien) et son libellé dans la liste, l'aperçu, le tableau, la carte mobile et le titre de la fiche. La fiche écrit aussi le rôle : « Acquéreur », « Locataire », « Vendeur », « Bailleur ».
- Un mandat de location se lit « Mandat de location » et non plus « Location » ; un dossier sans projet précisé se lit « Prospect ».
- Les étapes portent partout le libellé du référentiel de l'agence : « En commercialisation » et « Visite effectuée » dans le journal d'activité, le tableau et la page d'aide ; « Rendez-vous » dans le filtre de la liste.
- Design system : nouvelle primitive `ds-type-mark` (trois tons, trois tailles, thème sombre), avec ses stories.
- Écran seul : aucun changement côté serveur, aucune migration. SF-03 : EX-CRM-047 et 048 faites.

# Changelog — dossiers-par-type-spec-2026-12-31

- SF-03, nouveau § 4.9 « Expérience par type » : ce que la liste, le tableau et la fiche d'un dossier montrent pour un acquéreur, un locataire, un vendeur ou un bailleur. Onze exigences (EX-CRM-047 à 057) en cinq lots, sans nouvelle donnée à enregistrer.
- SF-03, § 6.2 : libellés relus sur le référentiel du serveur (« Prospect », « En commercialisation », « Visite effectuée »).
- Décisions du 2026-12-31 au § 14 : périmètre avant le lancement (D9), libellé « Prospect » (D10), libellés d'étapes du référentiel de l'agence (D11), une seule carte « Prochaine action » (D12), changement de type limité à Prospect vers Achat ou Location (D13). Deux questions ouvertes pour l'après-lancement (Q4, Q5).
- Documentation seule : aucun code, aucune migration.

# Changelog — dependances-ecrans-2026-12-30

- Écrans : mises à jour mineures de l'agenda (FullCalendar), des graphiques (Chart.js, D3), des alertes en direct (STOMP) et de zone.js.
- Outils de test et de mesure : Playwright, Lighthouse 13 et Lighthouse CI. Rien de neuf dans le site livré.

# Changelog — kanban-cartes-2026-12-30

- Tableau des dossiers : dans une colonne pleine, les cartes gardent leur taille et la colonne défile. Elles se tassaient jusqu'à n'être plus qu'un trait. Parcours 46.

# Changelog — modeles-whatsapp-2026-12-30

**Le module des modèles WhatsApp est refait, de la base à l'écran.**

- Nouvelle page *Paramètres → Agence → Modèles WhatsApp* (administrateur et managers) : écrire en français ou en arabe avec des parties choisies dans une liste, voir le message tel que le client le lira, l'envoyer à Meta, suivre sa réponse. Les anciennes adresses y mènent. *Règles et modèles* devient *Règles des dossiers*.
- Les modèles partent chez Meta avec le compte WhatsApp de l'agence. Avant, sans compte, Atlas les notait « en attente » alors que rien n'était parti. La réponse de Meta arrive par le webhook signé, une relecture chaque heure ou « Actualiser » ; l'administrateur et les managers sont prévenus.
- Bibliothèque de modèles d'Atlas : relance, proposition de bien, avis après visite, salutation, suivi, demande de documents, confirmation et rappel de rendez-vous…
- Dossier : une seule entrée, « Modèle », avec tous les modèles de l'agence et la raison quand l'un ne peut pas partir. Les quatre textes écrits en dur disparaissent. Hors des 24 h, la zone de saisie laisse place à la raison et au choix d'un modèle. « Accord WhatsApp : Accordé » devient « Le client accepte d'être contacté ».
- Envois automatiques : WhatsApp seulement si le modèle est approuvé, sinon le canal suivant. Le rappel de rendez-vous part enfin avec sa langue et ses variables.
- L'heure d'un message envoyé est de nouveau lisible dans la conversation.
- Migration V266 : colonnes de `whatsapp_template` ; `template_variable` et `whatsapp_template_version` supprimées. Un modèle « actif » ou « en attente » jamais reçu par Meta redevient brouillon.

# Changelog — planifier-documents-agent-2026-12-30

- Rendez-vous et réunions : « Planifier » dit ce qui manque, juste au-dessus du bouton ; avant, il restait grisé sans raison ou affichait son refus hors de l'écran.
- Documents d'un dossier : « Sélectionner des fichiers » ouvre le choix de fichier, et les fichiers choisis ou déposés s'affichent et s'envoient.
- Suivi du dossier : « Je prends ce dossier » ne dépasse plus de sa colonne.

# Changelog — proprietaire-apres-vente-2026-12-30

- Page du bien, côté propriétaire : après une vente ou une location conclue par un mandat, elle le dit et n'invite plus à republier ni à rédiger l'annonce. Aucune migration.

# Changelog — trois-details-2026-12-30

- Ligne des étapes d'un dossier : une étape sautée se lit « non faite », plus « passée » (`steps[].reached`, lu dans l'historique).
- Démo : « Démo réalisée » est refusée avant l'heure du rendez-vous (EX-DEM-013, exigence `startedAppointment`).
- Import de sociétés : un doublon propose « Autre société : créer une fiche ».
- Aucune migration.

# Changelog — atlas-ia-noms-partiels-2026-12-30

**Atlas IA retrouve un client dont le nom est tapé en partie ou à l'envers.**

- « Fatima Zahra » pour « Fatima Zahra Bennani », « El Amrani », « Amrani Karim » : le nom masqué donne un seul repère, donc une recherche juste. Avant, le nom complet revenait deux fois et rien n'était trouvé.
- Un morceau porté par deux clients reste cherché tel qu'il est tapé.
- C'était la cause des échecs au premier essai des parcours 26 et 32. Aucune migration.

# Changelog — six-defauts-parcours-2026-12-30

**Corrections trouvées en jouant à l'écran les imports, le mandat et le parrainage.**

- Import de leads et de contacts : à côté d'une colonne « Prénom », « Nom » est lu comme nom de famille ; un prénom donné à part n'est jamais perdu.
- Parrainage : une agence créée depuis une démo recommandée est rattachée à son parrain dès sa création, avec l'essai de 30 jours (R-PAR-11).
- Mandat terminé : une offre ne se retire plus (409 `MANDATE_ENDED`). Le suivi affiche la dernière offre, plus une contre-proposition dépassée.
- Changement d'étape refusé : un seul message, en français.
- « Gagné » d'un mandat sans annonce en cours : le bien confié est proposé et déjà choisi.
- Aucune migration.

# Changelog — defauts-vus-a-l-ecran-2026-12-30

**Corrections trouvées en jouant les écrans un par un.**

- *Tâches* : créer avec une échéance, modifier, retirer l'échéance (`clearDueDate`) et choisir un membre marchent ; une case de la vue Semaine ouvre une nouvelle tâche au jour choisi. Un refus se lit dans la fenêtre.
- Message d'un visiteur du portail : gardé dans l'onglet Activité (« Demande du client »), sans pouvoir être modifié ni supprimé, même quand l'agent réécrit les notes. Même chose dans l'historique pour un lead reçu par l'API.
- *Bourse aux mandats* : une agence dont la vérification est retirée garde ses mandats en cours et leurs offres ; la bourse, les propositions et la signature restent aux agences vérifiées.
- Atlas IA ne masque plus les mots courants (« tâche », « agent », « essai ») portés par le nom d'un client ; les noms restent masqués.
- La visite guidée ne revient plus à chaque connexion : la progression du serveur est lue avant d'être écrite.
- *Préférences* : raccourcis gardés et appliqués (touches comprises), catégories enregistrées l'une après l'autre, dirham et heure du Maroc par défaut. Ctrl+K ouvre la palette, remplie dès l'ouverture.
- *Envois et statuts* du dossier : cause de l'échec en français et bouton « Renvoyer ».
- Plus de codes à l'écran (`OTP_INVALID`, `APARTMENT`, `IN_APP`, `CONFIG_ERROR`, raison hors liste) ; un rendez-vous annulé d'avance n'est plus sous « Passés » ; heure du serveur pour un import annulé.
- Parcours 44. Aucune migration.

# Changelog — grille-par-utilisateur-2026-12-30

**Le prix d'Atlas se compte par utilisateur, en quatre niveaux** (SF-08, SF-02 ; décision du 2026-12-29).

- Essentiel 119, Agence 189, Premium 249, Réseau 299 MAD HT par utilisateur et par mois ; −20 % en annuel. Page Tarifs (français et arabe), centre d'aide, CGV et Paramètres → Abonnement (nombre d'utilisateurs à choisir) suivent.
- Quotas par utilisateur (`PlanLimits`) : messages WhatsApp, demandes à l'IA et débit de l'API appliqués ; les autres écrits, pas encore appliqués.
- Modules réservés à un niveau (`PlanFeatures`) : 403 `PLAN_UPGRADE_REQUIRED` hors niveau. L'essai ouvre tout, avec les quotas Agence pour 3 utilisateurs.
- Assistant IA : modèle avancé (Sonnet) en Premium et Réseau, dans la limite de la part avancée ; en-tête `X-LLM-Tier` vers le cerveau, niveau noté dans `ai_call_log.tier`.
- Prix fondateur réservé aux 20 premières agences (compteur `founder_offer`).
- Migration V265 : `seats` sur l'abonnement et la facture (aucune agence abonnée à convertir), table `founder_offer`, colonne `ai_call_log.tier`. À jouer avant de démarrer le serveur.

# Changelog — suppression-compte-proprietaire-2026-12-29

**Un propriétaire peut supprimer son compte** (SF-06, R-PROP-14).

- Espace propriétaire, « Supprimer mon compte » : ce qui part et ce qui reste, puis un code reçu par téléphone. Effacement immédiat et définitif ; le numéro peut resservir à une inscription.
- Refusé (409 `ACCOUNT_HAS_MANDATE`) tant qu'un mandat est à signer ou en cours. Les mandats terminés, leur document, la fiche du bien et les dossiers des agences restent.
- Les visiteurs qui avaient une visite et les agences dont la proposition attendait une réponse sont prévenus.
- Routes `POST /api/v1/owner/account/deletion/start` et `POST /api/v1/owner/account/deletion`. Migration V264 (`organization.closed_at`), à jouer avant de démarrer le serveur.
- SF-15, R-INT-07 : le texte décrit les synchronisations telles qu'elles marchent. Aucun changement de code.
- Portail (SF-01, R-POR-08) : l'adresse d'une annonce d'agence n'est publiée qu'avec « position exacte » ; sinon le quartier. Même règle pour le flux Mubawab.
- Proposition de mandat (R-PROP-08) : les coordonnées écrites dans son texte sont masquées au propriétaire jusqu'à l'accord.

# Changelog — regles-des-specifications-2026-12-29

**Atlas suit mieux les règles écrites dans les spécifications** (SF-01, 03, 06, 14, 20, 28, 31 ; essai règle par règle du 2026-12-29).

- Un nom, un téléphone ou un e-mail corrigé sur la fiche du contact se lit sur ses dossiers, et inversement.
- Un accord noté par un membre est toujours signé de l'agent ; l'historique d'un accord garde qui l'a changé.
- Demande de mandat : « commission » et « disponibilités » masquent les coordonnées, comme le message.
- Une application reçoit les événements de ce qu'elle peut lire : `/api/public/v1/webhooks` répond 403 `OAUTH_SCOPE_REQUIRED` sinon.
- L'historique des envois d'un webhook s'affiche même quand un envoi attend ; un lead reçu par l'API porte le nom de la clé.
- Terminer un mandat sans motif répond 400. La réservation d'un lot en ligne garde l'adresse du visiteur.
- Partenaires : l'ICE (15 chiffres) est exigé aussi quand l'équipe Atlas saisit la candidature.
- Écran d'accord d'une application : le refus annoncé ne vise plus l'administrateur.
- Textes remis à jour : « Gagné », lien de l'espace client, actions d'Atlas IA. Aucune migration.

# Changelog — email-sf17-lot1-2026-12-29

**Les e-mails échangés avec un client rejoignent son dossier** (SF-17 lot 1, 10 exigences sur 16 ; coupé tant que `ATLAS_MAIL_ENABLED` n'est pas à `true`, rien d'essayé contre les vrais Google et Microsoft, leurs clients OAuth ne sont pas créés).

- Paramètres → Intégrations : Gmail et Outlook se relient comme l'agenda. Atlas lit les 90 derniers jours, puis les nouveaux e-mails toutes les 5 minutes ; la carte montre l'avancement.
- Un e-mail est gardé seulement s'il est échangé avec le client ou une partie prenante d'un dossier ouvert de l'agence, ou s'il répond dans une conversation déjà rattachée. Il va dans chacun de ses dossiers ouverts. Le reste de la boîte n'est pas gardé, et Atlas n'écrit rien chez Google ou Microsoft.
- Adresses et domaines privés (médecin, famille, banque) : aucun e-mail où ils figurent n'est rattaché.
- Dossier, échanges, vue « E-mails » : expéditeur, objet, aperçu, texte entier, pièces jointes listées. « Rattacher un e-mail » cherche dans sa propre boîte et rattache toute la conversation ; « Retirer du dossier » l'en sort pour de bon.
- L'agent qui suit le dossier est prévenu d'un nouvel e-mail du client.
- À la déconnexion, les e-mails restent dans les dossiers, sauf « Les effacer aussi ».
- La lecture Gmail est en accès anticipé, réservée aux testeurs inscrits, jusqu'à la vérification Google et l'audit CASA.
- Un e-mail est gardé une fois ; ses dossiers sont dans la table de liaison `message_dossier` (choix d'Adel).
- Un e-mail n'a plus de dossier propre (`message.dossier_id` vide) : effacer un dossier n'efface que ses rattachements, l'e-mail reste. Retiré de son dernier dossier, il reste aussi, sans dossier.
- Migration `V263__Mail_from_gmail_and_outlook.sql`.

# Changelog — atlas-meeting-disponibilites-2026-12-29

**Atlas Meeting prévient mieux des créneaux déjà pris** (SF-32, module `module.meeting`).

- *Planifier* une réunion répétée signale un collègue absent ou occupé une seule des semaines, avec la date.
- L'hôte est prévenu quand un invité accepte après avoir décliné.
- Accepter une invitation alors qu'on a déjà un engagement ou une absence à cette heure demande une confirmation.
- Aucune migration.

# Changelog — agenda-sf16-2026-12-29

**Google Agenda et Outlook vont dans les deux sens, avec Meet ou Teams pour les rendez-vous à distance** (SF-16, 11/11 ; rien d'essayé contre les vrais Google et Microsoft, leurs clients OAuth ne sont pas créés).

- Le manager relie son agenda comme les autres membres.
- « À distance » dans le formulaire de rendez-vous : lien Google Meet ou Microsoft Teams créé avec l'événement, affiché sur le rendez-vous et dans le dossier, donné pour lieu dans le rappel. Un compte Outlook personnel n'a pas Teams : l'agent tape son lien.
- « Inviter le client », décoché par défaut et grisé sans e-mail : Google ou Microsoft envoie l'invitation, sans les notes de l'agent.
- Un événement déplacé dans l'agenda déplace le rendez-vous si les règles de l'agenda l'acceptent ; sinon l'agent est prévenu et l'événement reprend le créneau Atlas. Supprimé dans l'agenda, le rendez-vous reste « À confirmer ». Changé des deux côtés, Atlas garde sa version.
- Paramètres → Agenda : choix de l'agenda où écrire, état de la connexion, déconnexion qui garde ce qu'Atlas a ajouté sauf « Les effacer aussi ».
- Migration `V261__Agenda_remote_and_calendar_return.sql`.

# Changelog — atlas-meeting-lot6-2026-12-29

**Le point d'équipe se planifie pour plusieurs semaines et part dans Google Agenda ou Outlook** (SF-32, lot 6 ; module `module.meeting` coupé par défaut).

- « Répétition » dans *Planifier* : de 2 à 12 semaines, dans la limite de 3 mois. Chacun est prévenu une seule fois ; chaque semaine se modifie et s'annule seule.
- L'agenda relié de chaque participant reçoit la réunion : titre et lien vers Atlas, rien d'autre. Elle en sort s'il décline, si elle est annulée ou si le module est coupé.
- Démo : une réunion passée, une à venir et une absence par agence.
- Migration `V260__Meeting_series_and_calendar.sql`. Parcours 42 de bout en bout, avec un faux serveur de visio.

# Changelog — atlas-meeting-lot4-2026-12-29

**L'équipe se réunit en visio dans Atlas** (SF-32, lot 4 ; module `module.meeting` coupé par défaut, serveur de visio à commander).

- **Avant d'entrer :** aperçu de sa caméra, micro et caméra coupés à l'arrivée ; un refus du navigateur est expliqué et n'empêche pas d'entrer. « Réunion instantanée » et « Rejoindre avec un code » ouvrent cette page.
- **Dans la salle :** micro, caméra, main levée, partage d'écran après avertissement, un seul partage ou une seule présentation à la fois. Une annonce ou un dossier présenté se lit avec les droits de chacun.
- **À côté de l'image :** ordre du jour, décisions et actions vus par tous sans recharger ; participants ; discussion, jamais conservée.
- **Sortie :** « Quitter » ne fait sortir que soi ; « Terminer pour tous » est réservé à l'hôte et à la direction. Coupure, second onglet, retrait et fin sont dits à l'écran.
- Aucune migration ; bibliothèque `livekit-client` 2.26.3 (Apache-2.0), chargée seulement en entrant.

# Changelog — atlas-meeting-lot3-2026-12-28

**Atlas sait ouvrir une salle de visio et relever les présences ; l'écran de la salle vient au lot 4** (SF-32, lot 3 ; module `module.meeting` coupé par défaut).

- Serveur LiveKit prêt à installer sur sa propre machine (`infra/livekit`, mode d'emploi compris). Trois réglages côté Atlas (`LIVEKIT_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`), suivis dans *Plateforme → Réglages* ; vides, rien ne change.
- Un invité reçoit un accès personnel de 5 minutes, pour une seule salle, de 10 minutes avant le début jusqu'à la fin.
- Présents, excusés et absents viennent des entrées dans la salle, annoncées par des messages signés ; un message perdu est rattrapé toutes les 5 minutes. Si le serveur de visio ne répond plus, une réunion en cours finit une heure après l'heure prévue.
- L'hôte et la direction coupent un micro, retirent quelqu'un ou terminent pour tous ; une panne de visio n'empêche pas de terminer.
- Une réunion commencée ne se déplace plus et ne s'annule plus : on la prolonge ou on la termine.

# Changelog — atlas-meeting-lot5-2026-12-28

**Une réunion garde ses décisions, et ses actions deviennent des tâches** (SF-32, lot 5 ; module `module.meeting` coupé par défaut).

- *Compte rendu* (`/pro/reunions/:id/compte-rendu`), ouvert depuis « Passées » ou la réunion dès qu'elle a commencé : décisions, actions, points traités, présences (« Présences non relevées » sans visio).
- L'hôte et la direction notent et corrigent, même après la fin ; un participant présent note pendant la réunion ; les autres invités lisent.
- « Ajouter aux tâches » crée une tâche par action, une seule fois ; une action envoyée ne se retire plus du compte rendu.
- **Corrigé :** une agence en lecture seule pouvait encore écrire des réunions et des messages (`/api/v1/me` ouvrait aussi `/api/v1/meetings` et `/api/v1/messages`) ; elle reçoit maintenant 402.

# Changelog — atlas-meeting-lot2-2026-12-28

**L'équipe planifie ses réunions et déclare ses absences dans Atlas, et l'agenda en tient compte** (SF-32, lot 2 ; module `module.meeting` coupé par défaut).

- Menu *Atlas Meeting* (`/pro/reunions`) : réunions à venir et passées, absences ; planifier, modifier, annuler, accepter, décliner.
- Une réunion non déclinée ou une absence occupe le créneau : ni rendez-vous, ni créneau personnel, ni visite en ligne. Module coupé, rien n'est bloqué.
- Agenda : la réunion par son titre pour qui peut la lire, « Occupé » pour les autres ; « Absent » en journée entière, sans motif.
- Un manager non invité à une réunion de l'administrateur ne l'ouvre plus : il lit « Occupé » (D-MTG-09).
- Sans serveur de visio : ni salle, ni code, ni réunion instantanée à l'écran. Compte rendu au lot 5.

# Changelog — atlas-meeting-conception-2026-12-28

**Atlas Meeting est conçu ; seul son premier lot est construit** (SF-32, ADR 0016).

- Maquette cliquable des six écrans et composants du design system pour la salle (`ds-call-stage`, `ds-participant-tile`, `ds-call-control`), avec leurs stories.
- Lot 1 : absences des membres et réunions d'équipe côté serveur (tables V259, routes `/api/v1/absences` et `/api/v1/meetings`), sans écran ; module `module.meeting` coupé par défaut.
- Spécification SF-32, choix d'un serveur LiveKit hébergé par nous, plan d'implémentation en six lots.
- Couleurs des maquettes de `frontend/design-system-source` réalignées sur celles de l'application.

# Changelog — contrats-et-versions-2026-12-29

- **Contrat signé par DocuSign** : le PDF et son certificat sont rangés dans le stockage d'Atlas et téléchargeables. Avant, aucun appel à DocuSign n'aboutissait (le kit était livré sans ses dépendances) et le PDF n'était écrit nulle part. Le kit est remplacé par `esign/DocuSignClient`. Un événement répété ne crée pas de second document.
- **Modèles de contrat et versions de documents** : rangés dans le même stockage, donc gardés à la recréation du serveur et sauvegardés.
- Parcours automatiques : plus d'échec entre 23 h et minuit (UTC).

# Changelog — sauvegarde-fichiers-2026-12-29

- **Photos et documents sauvegardés** : `infra/scripts/backup-files.sh` archive le volume `backend_storage`, relit l'archive et signale les fichiers que la base cite et qui manquent. `infra/scripts/restore-files.sh` essaie la restauration ou remet les fichiers en place. Essai automatique : `scripts/tests/sauvegarde_fichiers.sh`.

# Changelog — six-petits-defauts-2026-12-28

- **Photos et documents** : rangés dans le volume Docker `backend_storage` (local et serveur). Avant, ils partaient avec le conteneur à chaque recréation du backend.
- Une photo ou un document dont le fichier manque répond 404, sans dire son chemin, au lieu de 500.
- *Suivi des envois* : graphiques dessinés dès les premiers chiffres (et non 30 s plus tard) et de nouveau après « Actualiser ».
- Graphiques en thème sombre : couleurs du thème sombre, lues sur `<body>`.
- `npm run build-storybook` marche de nouveau : Compodoc ne dessine plus le graphe des routes.
- Pages légales : bordure du brouillon aux couleurs du design system.

# Changelog — dependances-2026-12-28

- **Frontend** : Angular 21.2.28, Storybook 10.6, Vitest 4.1.12 et les outils de développement à jour. `angular-oauth2-oidc` 21 (connexion) et `ng2-charts` 10 (*Rapports*, chargé avec l'écran et non plus au démarrage du site).
- `@angular/build`, `@angular/cli` et `@angular-devkit/build-angular` restent en 21.2.9 : en 21.2.34, `ng test` ne rend toujours pas la main. Leurs composants sont relevés par `overrides` dans `frontend/package.json`.
- **Dependabot** : une seule PR de sécurité par partie du projet. Capacitor attend le projet mobile (Node 24) ; la connexion et les graphiques attendent Angular 22.

# Changelog — parrainage-lancement-2026-12-28

**Parrainage client prêt pour le lancement** (SF-14, toujours éteint par `ATLAS_REFERRAL_ENABLED=false`, aucune migration).

- Formulaire de démo : le code de parrainage tapé est vérifié à la sortie du champ, « Code reconnu » ou « Ce code n'existe pas ». Le nom du parrain n'est jamais affiché, et la demande part même avec un code inconnu.
- Page `/biz/parrainage` : bloc « On vous a donné un code ? » qui vérifie le code et ouvre la démo avec ce code.
- Une agence recommandée qui ne paie plus dans les 90 jours suivant sa qualification perd la récompense de son parrain toute seule : attribution annulée, mois offert ou prime repris. Un mois déjà déduit d'une facture est gardé ; une résiliation n'est pas un impayé ; un remboursement se reprend toujours à la main (décision D-PAR-12).
- Toute reprise, à la main ou automatique, prévient le parrain (alerte et e-mail) ou le partenaire (e-mail).

# Changelog — ia-sf27-2026-12-28

**L'IA est coupée tant que l'administrateur de l'agence ne l'a pas acceptée, et elle justifie ce qu'elle propose** (SF-27, V253 à V256).

- *Paramètres → MCP et IA → IA de l'agence* : accord à l'annexe, région, champs lisibles, photos et fichiers, coupure immédiate.
- Noms, téléphones, e-mails, CIN et titres fonciers connus d'Atlas remplacés avant l'envoi ; journal des appels sans contenu.
- Critères lus dans les échanges : phrase citée et niveau Vérifié, Probable ou Possible. Seul le vérifié remplit le formulaire.
- Dossier : onglet *IA* avec les critères et relances préparés par Atlas ; l'agent décide.
- Agenda : « Client absent », et un modèle d'absences qui attend assez de données.
- Fournisseur Mistral en Europe, usage par agence dans `/plateforme/mcp`.
- `ml-service` supprimé, repris par `brain/conversion/`. Vérification de documents simulée retirée.

# Changelog — validation-manager-api-2026-12-27

- Un passage soumis à la validation d'un manager l'est aussi par `PATCH /api/v2/dossiers/{id}/status` (202, demande en attente, comme en v1). Par l'action groupée, le dossier est refusé avec la raison : la demande se fait dossier par dossier.

# Changelog — petits-defauts-2026-12-27

- « Gagné » d'un acheteur ou d'un locataire demande toujours le prix final et la date : les routes de statut (v1, v2, action groupée) et l'assistant le refusent sans eux, la vente passe par `POST /api/v1/dossiers/{id}/sale`.
- Le contrôle de santé du serveur ne dépend plus de WhatsApp : sans configuration, ou quand des envois échouent, l'état WhatsApp est « UNKNOWN » et le serveur reste « UP ».
- Une méthode HTTP non prévue répond 405 et un format de contenu non pris en charge 415, au lieu de 500.
- Page dossier : plus de « Dossier #null » pendant le chargement.

# Changelog — changer-de-logiciel-comptable-2026-12-27

**Une agence peut changer de logiciel comptable.**

- Les factures déjà émises restent dans l'ancien logiciel, visibles dans Atlas en lecture seule ; les nouvelles partent au nouveau.
- Ce qui n'était pas encore parti passe dans « À traiter » : Atlas ne le renvoie jamais seul, pour ne pas facturer deux fois.
- Revenir à l'ancien logiciel lui rend ses factures. Le même logiciel à une nouvelle adresse est reconnu et rien n'est figé.
- Migration V245.

# Changelog — facturation-et-comptable-2026-12-27

**Une vente sans mandat Atlas se facture, et le comptable travaille sans fausse erreur.**

- Dossier gagné sans mandat : la demande de facture se prépare au nom du client du dossier, les lignes se saisissent à la main.
- Comptable : plus de message de refus à chaque page, une cloche avec ses seules alertes, et plus de lien vers des dossiers qu'il ne peut pas ouvrir.
- Page Comptabilité : les factures en cours d'envoi se voient sous « À encaisser » ; un avoir émis n'y attend plus de règlement.
- Payeur affiché en français.

# Changelog — prix-etats-conservation-2026-12-27

**Atlas ne change plus un prix sans l'accord de l'agent, et la base contrôle tous les états** (V244).

- Annonce très demandée : Atlas suggère un prix sur la page de l'annonce, l'agent accepte ou ignore. La hausse automatique de 2 % chaque nuit est supprimée, avec sa route `/annonces/yield/run`.
- Annonce en ligne depuis plus de 30 jours sans demande : conseil d'envisager une baisse, sans montant.
- La base refuse un état inconnu sur toutes les tables, sauf les états des workflows, définis par chaque agence.
- Messages échangés avec les clients et journal de l'équipe Atlas : durée de conservation réglable sur le serveur, au moins 12 mois. Sans réglage, tout est gardé.
- Parcours automatiques corrigés pour Firefox et WebKit.

# Changelog — alertes-et-manager-2026-12-27

**Les alertes arrivent, chacun lit les siennes, et le manager voit ce qui l'attend.** Aucune migration.

- **Corrigé** : une alerte envoyée après une action (passage à valider, facture, intégration…) n'était pas enregistrée.
- Notifications : chacun voit, compte et marque comme lues les siennes, et celles adressées à toute l'agence.
- *Passages à valider* : pastille dans le menu du manager, et nom de l'agent qui demande.
- Un dossier ne peut plus être confié au comptable, qui n'a pas le droit de l'ouvrir.
- Page d'une annonce : le nom du membre remplace son identifiant.
- *Rapports* : « Website » et « Site web » comptent ensemble, et le lien vers les dossiers les ouvre tous.
- *Paramètres → Informations* : le domaine propre n'est demandé que pour l'administrateur.
- **Corrigé** : le nettoyage horaire des intégrations échouait.

# Changelog — purge-des-journaux-2026-12-27

**Les journaux techniques sont gardés 24 mois, puis effacés, et la base est assainie** (V240 à V243).

- Chaque nuit : audit, notifications, essais d'envoi, livraisons de webhooks et usage de l'API.
- Les messages échangés avec les clients et les preuves de consentement ne sont pas concernés.
- Les réglages d'un membre tiennent dans une seule table, `user_preferences`, par agence.
- Tables supprimées : anciennes connexions d'agenda, règles de workflow jamais écrites, compte,
  abonnement Stripe et régions jamais utilisés. Le code qui les lisait part avec elles.
- Les résultats d'analyse d'une annonce (score, fraude, doublon, photos) ont leur table, `annonce_analysis` :
  une analyse ne réécrit plus la fiche de l'agent et ne change plus sa date de modification.
- Toutes les dates portent leur fuseau horaire ; les heures existantes ne changent pas.
- La base refuse un état inconnu sur une facture, un mandat, une offre ou une demande de signature.

# Changelog — journee-agent-graves-et-genants-2026-12-27

**La journée d'un agent, suite : points graves et gênants de la revue.** Aucune migration.

- *Nouveau dossier* : les numéros étrangers sont acceptés (+33…, 0033…).
- Biens proposés : une catégorie inconnue devient un point à vérifier au lieu d'écarter le bien ; les biens écartés sont nommés.
- Envoi d'un bien : ce qui l'empêche est dit avant le clic, avec l'appel ou la copie du lien à la place.
- Visites : même compte sur la page de l'annonce et dans *Relances*, date affichée, premier créneau ouvré libre proposé.
- Dossier : la personne principale figure dans *Personnes du dossier*.
- Agenda : ouvert sur ses propres rendez-vous ; « Comment ça s'est passé ? » pour ceux qui sont passés.
- Tâches : celles à faire d'abord, *Supprimer* dans un menu.
- Sources et canaux en français ; bourse aux mandats masquée à l'agent d'une agence non vérifiée ; connexion par un seul bouton *Se connecter* ; « Demander à Atlas » dans la barre du haut.
- **Corrigé** : la touche Échap se relançait sans fin.

# Changelog — archivage-des-dossiers-2026-12-27

**Supprimer un dossier ne détruit plus rien : il est archivé.** Migrations V236, V237 et V238.

- L'administrateur archive un dossier depuis la liste ; messages, documents, signatures et rendez-vous sont masqués avec lui, puis reviennent s'il le restaure (bouton *Archivés*).
- Refusé si le dossier porte une facture d'honoraires, un mandat, un parrainage, une réservation de lot ou un rendez-vous à venir.
- Secrets des webhooks, de l'e-mail et des SMS chiffrés en base, y compris les anciens au démarrage.
- La base refuse un message, un document, un rendez-vous ou une tâche rattaché au dossier d'une autre agence.
- 25 index en double retirés, 25 clés étrangères indexées (PostgreSQL).
- Page *Contacts* : import de contacts sans dossier, depuis Excel ou CSV.

# Changelog — v1.11-rapports-par-email-2026-12-26

**Les rapports par e-mail promis par la vitrine partent vraiment.** Aucune migration.

- Page *Rapports*, carte *Envoi par e-mail* (manager et administrateur) : chaque semaine ou chaque mois, à l'heure du Maroc, les chiffres de la période terminée, avec le détail en fichier CSV (mêmes tableaux que l'écran). Modifier, couper, supprimer, « Envoyer maintenant », dernier échec affiché.
- Destinataires : des managers ou administrateurs actifs de l'agence, vérifiés à l'enregistrement et à chaque envoi. Aucun nom ni coordonnée de client.
- **Corrigé** : rien ne déclenchait les rapports programmés et le fichier joint était vide.
- Réglage du serveur : `ATLAS_REPORTS_MAIL_FROM` (adresse d'expéditeur, à défaut `MAIL_USERNAME`), visible dans `/plateforme/reglages`.

# Changelog — v1.09-modeles-whatsapp-prets-2026-12-25

**Les modèles WhatsApp des messages automatiques sont fournis par Atlas.** Aucune migration.

- *Paramètres → Intégrations* : l'administrateur prépare en un clic le brouillon d'un modèle manquant (accusé de réception, confirmation de visite en français et en arabe, rappel avant signature, pages d'Atlas IA), puis le relit et l'envoie à Meta. Rien ne part chez Meta sans lui ; un modèle existant n'est jamais modifié.
- L'état est donné langue par langue : un modèle arabe absent n'est plus caché par le français approuvé.
- **Corrigé** : l'écran *Modèles WhatsApp* appelait `/api/api/whatsapp/templates` et ne pouvait rien charger ni enregistrer.
- **Corrigé** : modifier un brouillon effaçait les exemples de variables, que Meta exige.

# Changelog — v1.08-attribution-depuis-un-assistant-2026-12-25

**Un manager ou un administrateur peut confier un dossier depuis Claude ou ChatGPT (SF-29, D-MCP-11).** Aucune migration.

- Deux outils : `equipe` (membres actifs, sans téléphone ni e-mail) et `attribuer_dossier`. Mêmes droits, historique et notification qu'à l'écran ; le client n'est pas prévenu. Un agent ne voit pas ces outils.
- **Au déploiement** : relancer `infra/scripts/keycloak-realm-hardening.sh` (portée `dossiers.assign`). Les connexions existantes la reçoivent dans l'heure, sans être recréées.
- **Chaque membre doit reconnecter son assistant** pour accorder ce nouvel accès ; sans cela, tout le reste continue de fonctionner.

# Changelog — v1.12-suivi-des-envois-exact-2026-12-25

**Suivi des envois : le graphique des échecs montre les vrais chiffres.** Aucune migration.

- Les échecs par jour et par code d'erreur sont comptés en base ; le graphique répartissait jusqu'ici les totaux au hasard.
- Un échec sans code compte aussi (`UNKNOWN`), dans les deux graphiques. Titres et axes en français.

# Changelog — v1.10-score-des-leads-2026-12-25

**Le score des leads a sa page, et ne change plus un statut sans l'accord de l'administrateur.** Migration `V224`.

- Page *Pilotage → Score des leads* (`/pro/score-leads`, manager et administrateur) : dossiers classés avec le détail de leurs points ; barème réglé par l'administrateur.
- **Changement de comportement** : toutes les 5 minutes, Atlas passait seul de « Nouveau » à « En qualification » les dossiers atteignant 70 points, sans que rien ne le montre. Ce passage est maintenant **coupé pour toutes les agences** ; l'administrateur peut l'activer. Il ne contourne plus un passage soumis à la validation d'un manager.
- **Corrigé** : seuls 100 dossiers nouveaux, toutes agences confondues, étaient notés à chaque passage ; un dossier clos restait dans les priorités ; deux barèmes actifs bloquaient le calcul.
- **Corrigé** : l'en-tête d'un dossier (nom, appels, statut) pouvait rester invisible à l'ouverture directe de la page, à cause de l'animation de changement de page.

# Changelog — v1.07-spec-qualite-des-donnees-2026-12-25

**Nouvelle spec SF-31, Qualité des données.** Documentation seulement : aucune migration, aucun changement de l'application.

- **SF-31** (`specs/SF-31_qualite_des_donnees.md`) : simulation de chaque import avant écriture (créées, complétées, ignorées, refusées), parcours leads aligné sur celui des annonces, « Compléter » au lieu d'« Écraser » ; téléphone normalisé et e-mail comparés partout, fusion de deux dossiers ; corbeille de 14 jours pour dossiers et annonces, effacement 09-08 immédiat ; preuve de consentement dans la langue affichée, imports sans consentement ; domaines de messagerie personnelle pour HubSpot. 27 exigences, 11 règles, 19 critères d'acceptation ; décisions d'Adel du 2026-12-25 (CH-020).
- **Calendrier** : lot 1 avant le lancement, en janvier 2027 et en premier ; corbeille et fusion d'avril à mai 2027 ; domaines personnels avec SF-21.
- **Alignements** : SF-18 (R-CTC-02 renvoie à SF-31 : l'import CSV ne compare aujourd'hui que le téléphone tel qu'il est saisi), SF-21, SF-27, exigences, jalons, backlog, registre (CH-020). L'API publique de la vague B2 est notée livrée (SF-20, lots 3.1 à 3.5) dans les exigences, le backlog et SF-15.

# Changelog — v1.06-messages-ia-et-descriptions-2026-12-25

**Fournisseur d'IA : des refus plus clairs. Descriptions : un texte plus naturel.** Aucune migration.

- **Test d'une clé** : trois messages au lieu d'un seul « ne répond pas ». `LLM_KEY_INVALID` (400) : la clé collée contient un caractère invalide, souvent invisible ; `LLM_UNREACHABLE` (503) : Atlas n'arrive pas à joindre le fournisseur (réseau, DNS) ; `LLM_UNAVAILABLE` (503) : le fournisseur est en panne ou trop lent. Le journal du brain note le type de la cause, jamais son texte.
- **Descriptions par l'IA** : la longueur suit le nombre de faits (2 ou 3 phrases pour une fiche courte, 8 au plus) et s'exprime en phrases : avec un nombre de mots, un modèle qui réfléchit les compte un par un et n'a plus de place pour répondre ; les rubriques vides ne sont plus envoyées et les faits portent un nom français. Le prix n'est plus donné au modèle : il change sans la description.

# Changelog — v1.05-cerebras-2026-12-25

**Cerebras devient un fournisseur d'IA au choix (SF-29).** Aucune migration.

- *Paramètres → MCP et IA → Fournisseur d'IA* et `/plateforme/mcp` proposent Cerebras : une clé et un modèle, sans adresse à saisir. Comme pour les autres, rien n'est enregistré sans un test réussi, et aucune autre clé ne prend le relais.
- Le brain réutilise `cerebras_client.py` (schémas adaptés, photos envoyées en entier, nouvel essai quand le quota de la minute est atteint) avec la clé et le modèle choisis, pour toutes les fonctions d'IA. Atlas IA lit aussi les photos jointes ; pas les PDF.
- Le champ « Modèle » donne un exemple qui correspond au service choisi.

# Changelog — v1.04-spec-passeport-du-bien-2026-12-24

**Nouvelle spec SF-30, Passeport du bien, et calendrier du module comptable revu.** Documentation seulement : aucune migration, aucun changement de l'application.

- **SF-30** (`specs/SF-30_passeport_du_bien.md`) : des preuves datées par annonce (annonceur, mandat, disponibilité, prix, surface, charges, visites, titre foncier) à la place des badges « Bien vérifié », « Annonce vérifiée » et « Badge Pro Vérifié ». Cinq statuts (Confirmé, Déclaré, Observé, Expiré, Non documenté), disponibilité valable 14 jours et jamais « vendue » à l'expiration, cases « vu » après une visite, comparateur de deux biens, liste « À vérifier avant de vous engager », encadré des limites. 25 exigences, 8 règles, 13 critères d'acceptation ; douze décisions d'Adel du 2026-12-24.
- **Calendrier** : passeport de mi-juin à mi-juillet 2027, 14 jours réservés aux agences, puis public pour toutes, sans pilote. Les badges actuels restent au lancement.
- **SF-25** : module comptable de fin juillet à fin octobre 2027, pilote fin octobre (D-CPT-13, remplace D-CPT-04). Exigences, jalons, backlog et registre des changements (CH-019) alignés.

# Changelog — v1.03-vitrine-a-jour-2026-12-23

**La vitrine, les fonctions et le centre d'aide rattrapent la plateforme (comparés aux SFD et à `master`).** Aucune migration, aucun changement de l'application.

- **Fonctions et Tarifs** (`shared/fonctions.ts`) : ajout de la fiche dossier (Suivi, biens qui correspondent), des appels (notés, et avec le numéro de l'agence par Twilio), de la création d'annonce en cinq étapes, de la marque de l'agence (logo et couleurs sur sa page, ses e-mails et ses documents), de l'export CSV et PDF des rapports et des applications reliées par OAuth. **Retiré** : « Suggestions d'action sur les dossiers », calculées mais pas montrées (mode « mesuré, non affiché » par défaut).
- **Intégrations** : carte Twilio (téléphonie), OAuth pour un outil de l'agence, chemin WhatsApp corrigé (Paramètres → Intégrations, carte WhatsApp Business).
- **Sécurité et données** : accès du support Atlas (motivé, 60 minutes, lecture seule, journal, bandeau), signature Meta obligatoire, applications limitées aux droits de la personne qui les autorise.
- **Nouveautés** : cinq entrées, du 16 au 23 décembre (fiche dossier, bourse sur une page, annonces et rapports, API et applications, sécurité des envois).
- **Centre d'aide** : nouvel article « Noter et passer les appels » ; « Créer le compte » décrit l'ouverture par demande ; « Suivre un dossier » (cinq onglets, « Visite planifiée », étapes d'un mandat) ; « WhatsApp » et « Bourse aux mandats » à jour. **Formation** : modules 1 à 3 alignés (chemin WhatsApp, « Visite planifiée », annonce en cinq étapes).
- **Arabe** : tous les textes nouveaux ou changés traduits, à faire relire par une personne de langue maternelle arabe.
- **Pas annoncé**, codé mais pas ouvert aux agences : Atlas IA, Claude et ChatGPT (MCP), comptabilité Odoo, domaine propre, signature en ligne du mandat, parrainage.

# Changelog — v1.02-taille-des-envois-2026-12-23

**Correctif : les photos, documents et logos de plus de 1 Mo étaient refusés.** Aucune migration.

- Spring coupait tout fichier au-delà de 1 Mo (sa limite par défaut) et répondait **500**, alors que l'application accepte 10 Mo par photo ou document. `spring.servlet.multipart` : 10 Mo par fichier, 60 Mo par envoi (plusieurs photos d'un coup).
- Au-delà : réponse **413 `FILE_TOO_LARGE`** en français (« 10 Mo au plus par fichier, 60 Mo par envoi »), plus d'erreur 500.
- Nginx (`infra/nginx.conf`, `infra/nginx-local.conf`) refusait aussi tout corps de plus de 1 Mo : `client_max_body_size 60m` sur `/api/` (la route des questions à Atlas IA garde 16 Mo).
- Test : `UploadSizeBackendE2ETest` passe par le vrai serveur web (MockMvc ne voit pas ces limites) : une photo de 3 Mo est acceptée, un fichier de 11 Mo reçoit le 413.

# Changelog — v1.01-whatsapp-signature-obligatoire-2026-12-23

**Sécurité : la signature Meta est obligatoire sur tout message WhatsApp reçu.** Aucune migration.

- `POST /api/v1/webhooks/whatsapp/inbound` acceptait un message non signé quand l'en-tête `X-Org-Id` était donné : n'importe qui connaissant l'identifiant d'une agence pouvait lui faire « recevoir » un faux message (faux dossier, fausse question à Atlas IA au nom d'un agent relié). Désormais 401 `Missing signature` sans `X-Hub-Signature-256` valide, avec ou sans `X-Org-Id`.
- Tests : les envois de test sont signés ; `WhatsAppWebhookControllerTest` et `WhatsAppWebhookIntegrationTest` vérifient le refus ; le parcours 32 envoie ses messages comme Meta (sans `X-Org-Id`, signés) et vérifie qu'un message non signé est refusé.

# Changelog — v1.00-assistant-atlas-ia-etape-5c-2026-12-22

**Atlas IA, étape 5c : l'agent relie son WhatsApp, y pose ses questions et y reçoit ses pages programmées.** Migration V221.

- **Relier son numéro** (page Programmées, carte « Atlas IA sur WhatsApp ») : Atlas affiche un code ; l'agent envoie « ATLAS 123456 » depuis son téléphone au numéro WhatsApp de l'agence, dans les 15 minutes (seul le haché du code est gardé). Le numéro est alors prouvé ; un numéro ne sert qu'un membre de l'agence. « Délier » à tout moment.
- **Questions par WhatsApp** : les messages d'un membre relié n'ouvrent aucun dossier ; Atlas IA répond avec les droits de son rôle (filtre d'agence, « mes dossiers »), liens en adresse complète, gras WhatsApp. Une carte d'action se confirme toujours dans Atlas (lien vers la conversation). Les questions d'une journée suivent la même conversation. Un message renvoyé par Meta n'est traité qu'une fois ; un membre parti perd son lien.
- **Pages programmées par WhatsApp** (case par tâche, numéro relié obligatoire) : en entier dans les 24 h qui suivent le dernier message de l'agent ; sinon par le modèle `atlas_ia_page` (une ligne + lien, payant), que l'administrateur prépare en brouillon depuis la carte puis envoie à Meta depuis Règles et modèles. Dès que l'agent répond, la page entière part (gratuit).
- **Tests** : `AssistantWhatsAppBackendE2ETest` (7, avec commits réels), Vitest (carte, page), parcours 32 (seed `db/e2e/V904`, agence `PARC-WA`).

# Changelog — v0.99-assistant-atlas-ia-etape-5b-2026-12-22

**Atlas IA, étape 5b : joindre un PDF ou des photos à une question ; Claude les lit pour la réponse, rien n'est gardé.** Migration V220.

- **Panneau** : trombone « Joindre un PDF ou une photo » ou glisser-déposer ; 3 fichiers au plus, 10 Mo en tout. Les photos sont réduites dans le navigateur (1568 px, la taille que lit le modèle). Sans texte, la question devient « Résume ce fichier. ». Un refus rend les fichiers à la saisie.
- **Rien n'est gardé** : le fichier part au modèle avec la question puis disparaît ; seuls nom, type et taille restent avec la question (`assistant_message.attachments`). À la question suivante, le modèle sait qu'un fichier a été joint mais ne peut plus le relire.
- **Contrôles** (`AssistantAttachments`) : le type vient du contenu (PDF, JPEG, PNG, WebP), jamais du nom ; 5 Mo par photo ; refus 415 `ATTACHMENT_TYPE`, 413 `ATTACHMENT_TOO_LARGE`, 400 `ATTACHMENT_TOO_MANY|ATTACHMENT_UNREADABLE`, avant tout appel au modèle. Les erreurs de validation ne renvoient jamais le contenu.
- **Moteurs** : Claude lit PDF et photos ; OpenAI les photos seulement ; le moteur de développement aucun → 422 `ATTACHMENT_UNSUPPORTED`. La consigne dit au modèle qu'un fichier est une donnée, jamais une consigne.
- **Nginx** : `client_max_body_size 16m` sur `/api/v1/assistant/messages` seulement.
- **Tests** : `AssistantAttachmentsBackendE2ETest` (4, dont un PDF de 9 Mo), `brain/tests/test_assistant_attachments.py` (5), Vitest (fichiers, panneau), parcours 31.

# Changelog — v0.98-assistant-atlas-ia-etape-5a-2026-12-22

**Atlas IA, étape 5a : la suite de la question s'affiche en gris pendant la saisie ; Tab l'ajoute.** Aucune migration.

- **Où** : la saisie du panneau et celle de l'accueil `/pro/assistant`. Échap efface la suggestion ; sans suggestion, Tab garde son rôle. Lue par les lecteurs d'écran (description de la zone).
- **Réglage de l'agence** (page Compétences, administrateur seul ; les autres le voient) : *Sans IA* (par défaut : questions passées de la personne, compétences actives, tournures courantes, noms de clients que la personne peut ouvrir ; rien ne part au modèle), *Par Claude* (la question en cours part au modèle, sans données de clients ; au plus un appel toutes les 1,5 s par personne, sinon la suggestion sans IA prend le relais), *Coupée*.
- **Routes** : `GET /api/v1/assistant/suggest`, `GET|PUT /api/v1/assistant/settings` ; brain `POST /api/assistant/complete` (14 mots au plus, 503 sans moteur). Ces appels ne comptent pas dans les messages du mois.
- **Tests** : `AssistantSuggestBackendE2ETest` (5), `brain/tests/test_assistant_complete.py` (4), Vitest (suggestion, panneau, compétences), parcours 30.

# Changelog — v0.97-assistant-atlas-ia-etape-4-2026-12-22

**Atlas IA, étape 4 : le brief du matin, la préparation des visites et les relances arrivent seuls, à l'heure dite.** Migration V217.

- **Tâches programmées** (`/pro/assistant/programmees`) : Brief du matin (en semaine 8 h), Préparer mes visites (1 h avant chaque rendez-vous), Relances en retard (en semaine 18 h), Ma semaine en chiffres (lundi 9 h, managers). Chacun active les siennes ; e-mail au choix ; « Recevoir maintenant » pour voir la page tout de suite ; aperçu du dernier brief.
- **Sans modèle** : les pages sont tirées des dossiers, rendez-vous et tâches de la personne ; rien d'inventé, aucun message compté, aucun numéro ni e-mail de client dedans.
- **Envoi** : nouvelle conversation, notification avec lien, e-mail si voulu. Une seule fois par jour ou par rendez-vous, même avec plusieurs serveurs ; rattrapage dans la fenêtre si le serveur était arrêté. Rien pour une agence suspendue, sans le module, ou si l'administrateur a coupé la compétence liée.
- **Accueil** : lien « Programmées » ; `/pro/assistant?conversation=<id>` ouvre la page dans le panneau.
- **Tests** : `AssistantSchedulesBackendE2ETest` (7), Vitest de la page, parcours 29.

# Changelog — v0.96-assistant-atlas-ia-etape-3-2026-12-22

**Atlas IA, étape 3 : un accueil, des compétences que l'administrateur règle, et ce qui est à traiter aujourd'hui.** Aucune migration.

- **Menu** : entrée « Atlas IA » sous Accueil (module `module.assistant`), le reste du menu ne change pas.
- **Accueil** `/pro/assistant` : « Bonjour *prénom* », saisie, compétences, conversations récentes, messages du mois. « À traiter aujourd'hui » vient des vraies données de la personne : relances en retard (3 jours sans activité), rendez-vous du jour, nouveaux dossiers, tâches en retard ; chaque carte envoie sa question au panneau.
- **Compétences** `/pro/assistant/competences` : sept compétences, toutes actives par défaut ; l'administrateur les coupe pour l'agence, ce qui retire aussi l'outil correspondant à l'assistant. Les autres membres voient l'état.
- **Outils** : `mes_relances` et `biens_pour_client` (recherche de correspondance existante).
- **Messages du mois** : compteur par agence ; plafond par formule prévu (`atlas.assistant.monthly-messages.*`), sans limite tant qu'il n'est pas fixé ; au-delà, 429 sans appel au modèle.
- **Tests** : `AssistantHomeBackendE2ETest` (6), `AssistantQuotaBackendE2ETest`, Vitest de l'accueil et des compétences, parcours 28.

# Changelog — v0.95-assistant-atlas-ia-etape-2-2026-12-22

**Atlas IA, étape 2 : l'assistant prépare messages WhatsApp, tâches, rendez-vous et changements de statut ; rien n'est fait sans le clic « Confirmer ».** Migration V216.

- **Cartes** : `proposer_whatsapp`, `proposer_tache`, `proposer_rendez_vous`, `proposer_statut` vérifient la demande et montrent une carte (trois au plus par réponse). Le texte d'un message ou d'une tâche se corrige avant de confirmer. La confirmation passe par le service de l'écran : fenêtre WhatsApp de 24 h et accord du client, validation d'un manager, agence en lecture seule (402). Un refus garde la carte ouverte avec sa raison ; une carte traitée ne se rejoue pas.
- **Droits** : seul l'auteur de la conversation confirme ou annule (404 pour un collègue ou une autre agence) ; table `assistant_action` filtrée par agence et par « mes dossiers ».
- **@** : citer un dossier ou une annonce dans la question ; le modèle ne le reçoit que si l'utilisateur peut le lire. `lire_dossier` donne les passages de statut permis.
- **Brain** : la consigne interdit d'annoncer une action comme faite.
- **Tests** : `AssistantActionsBackendE2ETest` (12 cas), Vitest de la carte et de la mention, parcours 27.

# Changelog — v0.94-assistant-atlas-ia-etape-1-2026-12-22

**Atlas IA, étape 1 : un assistant qui lit les données de l’agence avec les droits de chacun, et garde ses conversations.** Migration V210.

- **Écran** : la pastille « Demander à Atlas » (bas de page, Alt+A) ouvre un panneau à droite, plein écran sur téléphone ; la page garde sa place. Questions proposées, page de dossier ou d’annonce prise comme contexte (pastille retirable), liens vers les dossiers et annonces cités, ligne « A consulté : … ». Historique avec recherche, renommage, suppression. La palette de commandes envoie toujours sa question au panneau.
- **Serveur** : paquet `assistant/` (`/api/v1/assistant`, module `module.assistant`). Le serveur tient la boucle (6 tours au plus) et exécute lui-même les outils en lecture : `chercher_dossiers`, `lire_dossier`, `chercher_biens`, `agenda`, `chiffres_agence` (managers et administrateurs). Filtre d’agence et « mes dossiers » respectés ; ni téléphone ni e-mail de client envoyés au modèle. Une conversation n’est visible que de son auteur. Rien n’est enregistré si le modèle ne répond pas (503 `ASSISTANT_UNAVAILABLE`).
- **Brain** : `brain/assistant/` (`POST /api/assistant/turn`) choisit les outils et rédige ; Claude en premier, puis OpenAI, Cerebras (développement) ; sans moteur, 503. L’ancien `brain/agent/` est retiré.
- **Retiré** : `/api/ai/agent` et l’assistant par mots-clés de l’écran (`ai-agent.service`, `ai-agent-panel`). `BRAIN_AGENT_URL` devient `BRAIN_ASSISTANT_URL`.
- **Pas encore** : réponse mot à mot, envoi ou modification (étapes suivantes).
- **Tests** : `AssistantBackendE2ETest` (12 cas), `brain/tests/test_assistant.py`, Vitest du panneau et du texte, parcours 26 avec un faux modèle sur le port 8095.
# Changelog — v0.93-spec-amelioration-ia-2026-12-22

**Spec SF-27 de l'amélioration de l'IA et ADR 0014 (ml-service fondu dans brain).** Documentation seule, aucune migration, aucun code.

- **Spec** : `specs/SF-27_amelioration_ia.md` : 17 améliorations en 4 lots (preuves calculées par le code, passerelle unique vers les modèles, journal des appels, liste blanche des champs envoyés, interrupteurs IA et photos par agence, assistant branché en lecture seule, fournisseur traité en Europe, modèle d'absences aux rendez-vous, bus d'événements, file de travail de l'IA). Règles R-IA-06 à 12. Choix d'Adel du 2026-12-21 en section 14.
- **ADR** : 0014 remplace la partie ml-service de l'ADR 0009 : mêmes routes servies par `brain/conversion/`, derrière la clé API.
- **Renvois** : SF-10 (section 6), règles métier, index des specs et des ADR.

# Changelog — v0.92-modele-claude-haiku-2026-12-21

**Claude Haiku branché dans le brain, Cerebras pour le développement, tous deux coupés par défaut.** Aucune migration.

- **IA** : nouveau moteur Claude (`brain/claude_client.py`) pour la lecture des photos, la description d'annonce, les clauses du compromis, les critères lus dans les messages et le message de proposition. Sortie JSON contrainte par le même schéma qu'avec OpenAI ; un refus ou une réponse coupée retombe sur les règles ou le texte fixe, comme une panne.
- **Réglages** : `ANTHROPIC_ENABLED` (`false` par défaut), `ANTHROPIC_API_KEY`, `ANTHROPIC_MODEL` (`claude-haiku-5-5`), `ANTHROPIC_VISION_MODEL`, `ANTHROPIC_EFFORT` dans les trois `docker-compose` et `infra/.env.example`. Aucune clé dans le dépôt.
- **Données** : le traitement a lieu aux États-Unis ; ne pas allumer en production avant l'autorisation CNDP du transfert.
- **Développement** : moteur Cerebras (`brain/cerebras_client.py`, API compatible OpenAI) pour essayer `qwen-3.8-27b`, `gpt-oss-120b` et `inkling-2-small` avec des données fictives ; `CEREBRAS_ENABLED` (`false` par défaut), modèle par fonction (textes, photos, clauses), nouvel essai sur 429. Ordre des moteurs : OpenAI, Claude, Cerebras, Ollama.
- **Docs** : `docs/ops/modele-de-langage.md`.

# Changelog — v0.91-deploiement-preprod-prod-2026-12-20

**Le déploiement envoie enfin le .jar testé, et sépare préprod et production.** Aucune migration.

- **Correctif** : Deploy Backend reconstruisait l'image sur le serveur sans y copier le nouveau `backend.jar` (absent de git). Le `.jar` qui a passé les tests est gardé comme artefact GitHub et copié par rsync avant `docker compose build`.
- **Préprod** : chaque push sur `master` déploie sur l'environnement GitHub `preprod` (le serveur actuel par défaut).
- **Production** : lancement manuel (Run workflow, cible `production`), avec l'accord prévu sur l'environnement GitHub `production`. Serveur lu dans les variables `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_PATH`, `DEPLOY_KNOWN_HOSTS`.
- **Sûreté** : `git pull --ff-only` sur le serveur ; message clair si la clé SSH ou l'adresse du serveur manque.
- **Docs** : `docs/ops/deploiement.md`, ADR 0010, `07_deploiement.md`, runbook.

# Changelog — v0.90-rapports-agenda-2026-12-18

**Rapports en français avec des chiffres vrais, Agenda au même modèle que les autres pages, données de démonstration lisibles.** Migration V206.

- **Démonstration** : l'agenda et les rapports répondaient 500 en local. La valeur par défaut des canaux de rappel (V134) était enregistrée par H2 comme un texte et non une liste ; V206 la retire (sans valeur, les rappels prennent déjà WhatsApp, SMS, e-mail). Une base H2 gardée sur disque doit être recréée.
- **Rapports** : tout est en français (écran, CSV, PDF, messages). Période en un clic ou dates au choix. Tableaux et graphiques dans la même carte, étapes et origines cliquables.
- **Chiffres** : la courbe « Revenue Forecast » était tirée au hasard par le serveur : elle est remplacée par les nouveaux dossiers reçus. Les dossiers comptent pour l'agent qui les suit (et non celui qui les a créés), les perdus apparaissent, le délai d'un gain va jusqu'à la clôture enregistrée. Un indicateur sans donnée affiche « — » et non 0 ; pas de taux sous 5 dossiers.
- **Agenda** : statuts en puces, Filtres, Calendrier ou Liste, actions en haut à droite. Filtrer ne ramène plus à la semaine en cours ; sur téléphone il s’ouvre en planning. Les boutons du calendrier ont le rendu commun et ne se recouvrent plus.
- **Nettoyage** : `executive-dashboard` (aucune route, chiffres inventés) et les anciens exports de `reporting-api.service` sont supprimés.

# Changelog — v0.89-pages-standardisees-2026-12-18

**Même marge, même titre, mêmes filtres sur toutes les pages ; la liste des dossiers comme celle des annonces.** Aucune migration.

- **Marge** : toutes les pages portent `.pro-page` (`src/styles/_pro-page.scss` : 32 px, 16 px sur téléphone, largeur de 1 400 px). Rapports ne déborde plus à droite.
- **Titre** : `ds-page-header` partout, sur le modèle de « Mes *dossiers* » : surtitre, grand titre avec un mot en cuivre italique, explication en dessous (avec le nombre si besoin), actions à droite. `eyebrowLink` fait du surtitre un retour vers la page parente. La fiche d'un dossier et celle d'une annonce prennent la même police, sans mot en cuivre (nom du client, titre du bien).
- **Filtres** : barre, panneau, puces et choix d'affichage d'Annonces deviennent communs (`pro-bar`, `pro-filters`, `pro-view`…) et servent à Dossiers, Tâches, Accueil, Passages à valider et à la plateforme. Les boutons portent leur icône par `prefixIcon` (16 px).
- **Dossiers** : liste avec aperçu, case pour l'attribution groupée, Liste ou Kanban. Les cartes du téléphone ne changent pas.

# Changelog — v0.88-annonce-par-etapes-2026-12-18

**La création d'une annonce se fait de nouveau par étapes.** Aucune migration.

- **Création** : Infos de base → Localisation → Caractéristiques → Photos → Description et publication. On revient à une étape faite en cliquant sur son nom, la saisie est gardée ; on n'avance pas avec un champ à corriger. Fraude et doublon restent visibles à côté, le texte proposé vient en dernier pour profiter de la fiche et des photos.
- **Modification** : inchangée, tout sur une page. Une ancienne annonce dont la catégorie est écrite en français (« Appartement ») l'affiche de nouveau.
- **Correction** : créer une annonce échouait (erreur 500) quand deux autres avaient déjà le même titre, la même ville et la même adresse.

# Changelog — v0.87-backend-majeures-2026-12-17

**Trois grosses mises à jour du backend.** Aucune migration.

- **Journaux** : logstash-logback-encoder 9.0. Mêmes champs pour Kibana, comparés avant et après sur un démarrage `staging` et figés par `JsonLogFormatTest`.
- **Préférences** : json-schema-validator 3.0.9. Mêmes règles ; un champ obligatoire absent est signalé sur l'objet qui le contient (« $.recherche: required property 'keys' not found »). Le contrôle n'avait pas de test : `UserPreferencesValidationTest`.
- **Tests PostgreSQL** : Testcontainers 2.0.5 (modules renommés `testcontainers-postgresql`, `testcontainers-junit-jupiter`).

# Changelog — v0.86-mises-a-jour-groupees-2026-12-17

**Les petites mises à jour en attente, prises ensemble.** Aucune migration.

- **Backend** : jjwt 0.13.0, opencsv 5.12.0, surefire 3.5.5, gatling 3.15.0. **Frontend** : webpack-bundle-analyzer 5.
- **Contrôles GitHub** : checkout 6, setup-node 6, github-script 8, upload-artifact 7, download-artifact 8 (la version 3 des contrôles mobiles ne fonctionne plus), ssh-agent 0.9.1. `frontend-e2e-tests.yml` n'a plus qu'un droit de lecture (alerte CodeQL 259).
- **Dependabot** : une PR par semaine et par partie du projet pour les versions mineures ; les majeures à part, Capacitor, Storybook et Angular par famille. Outils de build Angular gardés en 21.2.9 ; Keycloak 26 se fera avec le serveur.
- **Tests** : deux tests d'expiration échouaient sur une machine qui n'est pas à l'heure UTC.

# Changelog — v0.85-controles-et-securite-2026-12-17

**Contrôles GitHub réparés, et ce qu'ils cachaient corrigé.** Aucune migration.

- **Mise en ligne** : `infra/nginx.conf` ne trouvait plus les pages du site (le build range chaque langue dans `browser/<langue>`) ; toutes les adresses auraient répondu 403 ou 500. Corrigé, et vérifié en CI par `scripts/tests/nginx_site.sh`.
- **Sécurité** : Trivy s'arrêtait sans rapport et Snyk n'avait pas de clé. 88 failles graves ou critiques dans les dépendances du backend, 13 dans celles du site livré, 4 côté Python : Spring Boot 4.0.3 → 4.0.10 (Tomcat, Spring Security, Thymeleaf, Jackson, Netty), client HTTP, client Keycloak aligné sur le serveur (24.0.5), Angular 21.2.27, jsPDF 4, `xlsx` retiré, `sentence-transformers` 5.6, `gunicorn` 23. Une seule acceptée, avec sa raison, dans `.trivyignore`.
- **Contrôles** : Snyk retiré (jamais configuré), remplacé par Trivy et `npm audit` sur ce qui est livré, bloquants. Dépendances Maven lues sur le miroir Google de Maven Central (Central bloque 30 minutes les machines GitHub). Seuils de couverture du backend : 68 % des lignes, 50 % des branches. Lighthouse : des seuils tenables, lus à un seul endroit, et un rapport conservé.
- **Accueil du portail** : la page ne saute plus quand les villes arrivent, chaque annonce est un vrai lien, `robots.txt` ajouté, les écrans de l'espace Pro se chargent à la demande (540 → 444 ko au premier chargement).
- **Licence** : `shepherd.js` (visites guidées) était en AGPL-3.0 depuis la version 15, que le contrôle des dépendances interdit ; retour à la 13.0.3 (MIT). Le titre des visites, blanc sur fond clair, est de nouveau lisible.
- À garder : `@angular/build` et `@angular/cli` restent en 21.2.9. En 21.2.33, `ng test` ne rend plus la main.

# Changelog — v0.84-bourse-poste-de-travail-2026-12-17

**La bourse aux mandats refaite sur une seule page, côté agence.** Aucune migration.

- **Une page, quatre onglets** : Bourse, Demandes directes, Mes propositions, Mandats. La liste à gauche, la demande au centre, la réponse à droite. Le nombre d'un onglet dit ce qui attend l'agence. Sur téléphone, la liste puis le détail.
- **Répondre sur place** : le formulaire est à côté de la demande ; un texte commencé est gardé quand on regarde une autre demande. Une demande directe affiche sa date limite (72 h).
- **Mes propositions** : le bien, ce qui a été proposé, où en est le choix du propriétaire, et les échanges à côté.
- **Mandats** : plus de fenêtre. Coordonnées et appel, avancement (signature, annonce, offre), signature du document, offres transmises et formulaire d'offre.
- **Défauts corrigés** : une demande directe déclinée restait « à répondre » ; les échanges d'une proposition faite par un collègue restaient en chargement sans fin ; une proposition envoyée s'affichait « Reçue » ; passer au forfait gardait 2,5 comme montant en dirhams ; retirer une proposition ne disait pas que c'était définitif.
- Les liens des alertes déjà envoyées (`/pro/mandats/demandes/…`, `/pro/mandats/propositions/…`) ouvrent la bonne ligne.
- API, champs en plus : `answerBefore`, `declined` (demande) ; `propertyType`, `surface`, `rooms`, `expectedPrice`, `statusAt` (proposition) ; `annonceStatus` (mandat).
- Tests : parcours 06 étendu (lien d'alerte, échange masqué, signature déclarée, offre transmise).

# Changelog — v0.83-annonces-poste-de-travail-2026-12-16

**Les annonces refaites : liste avec aperçu ou cartes, « À vérifier », saisie sur une page, fiche en quatre onglets.** Migration V205.

- **Liste** : deux affichages au choix, retenus sur l'appareil : liste avec aperçu (par défaut) ou cartes. Chaque bien dit ce qu'il reste à faire. Recherche aussi par quartier et par numéro ; filtres actifs retirables un par un ; filtre « À vérifier ».
- **À vérifier** : doublon (les deux annonces côte à côte) et risque de fraude (raisons, score recalculé quand on corrige le prix). Un manager peut valider tout signal, avec une raison.
- **Saisie** : une seule page au lieu de quatre étapes. Les photos d'abord (l'annonce est alors enregistrée en brouillon), un texte proposé par l'IA même sans photo, la fraude et le doublon vérifiés pendant la saisie, publication directe.
- **Fiche** : Acheteurs, Le bien, Photos et description, Publication. Visites à venir et demandes du portail à côté des acheteurs. Une visite se planifie sans attendre une réponse écrite.
- **Défauts corrigés** : un loyer était comparé aux prix de vente au m², donc jugé frauduleux et bloqué (V205 efface ces scores ; ils sont recalculés au prochain enregistrement) ; les analyses démarraient avant l'écriture de l'annonce en base et pouvaient ne rien calculer ; leur résultat restait caché par le cache de la fiche ; une annonce archivée bloquait encore son double.
- Routes : `POST /api/v1/annonces/assist/checks`, `POST /api/v1/annonces/assist/description`, `GET /api/v1/annonces/work`, `GET /api/v1/annonces/{id}/activity`, `toCheck` dans `GET /api/v1/annonces` ; brain : `POST /api/vision/description`, `transaction` dans `POST /api/fraud/analyser` (déployer le brain avant le backend).
- Tests : parcours 04 refait, parcours 24 (prix incohérent corrigé ou validé, loyer normal accepté).

# Changelog — v0.82-dossier-suivi-2026-12-16

**La fiche d'un dossier refaite autour de l'onglet « Suivi ».** Aucune migration.

- **En-tête** : le nom, les boutons d'appel et la ligne des étapes du dossier. L'étape en cours est marquée, les étapes permises sont des boutons, « Perdu » est à part. La colonne de gauche et le fil d'Ariane ont disparu.
- **Cinq onglets au lieu de dix** : Suivi, Rendez-vous, Compromis et documents, Client et accords, Activité. Les anciens liens (`?onglet=messages`…) mènent à la bonne vue.
- **Suivi** : à gauche le projet du client, le prochain rendez-vous, le contact et les notes ; au centre les échanges ; à droite les biens qui lui correspondent, avec « Envoyer » et « Visite » sans quitter le dossier. Sur téléphone, une partie à la fois. Un mandat ou une demande de démo n'affiche ni projet ni biens.
- **Activité** : le fil vertical est gardé, regroupé par jour, filtrable, avec une note à écrire sur place et les messages reçus du client. Les textes sont en français (plus de « Status changed from CRM_NEW… »).
- **Défauts corrigés** : les notes du dossier n'étaient pas enregistrées ; choisir une puce dans les critères envoyait le formulaire à chaque clic ; un collègue connu de l'agence s'affichait « Utilisateur supprimé » dans l'activité ; une visite planifiée sans proposition perdait son lien avec le bien quand les critères changeaient.
- Routes : `PATCH /api/v1/dossiers/{id}/notes`, `POST /api/v1/dossiers/{dossierId}/matches/{annonceId}` ; `steps` dans `GET /api/v1/dossiers/{id}/transitions`, `link` dans `GET /api/v1/dossiers/{dossierId}/matches`.
- Tests : parcours 23 (projet, bien, visite, note, chronologie).

# Changelog — v0.81-parcours-verts-2026-12-16

**Parcours Playwright de nouveau verts, et trois défauts corrigés.** Aucune migration.

- **Noter un appel** : un appareil dont le fuseau n'est pas à jour (retour du Maroc à UTC+0 le 20 septembre 2026) était refusé (« l'appel ne peut pas être dans le futur »). Si l'agent ne change pas l'heure proposée, le serveur date l'appel (`minutesAgo`).
- **En-tête du portail** : il débordait entre 901 et 1 200 px ; les liens passent dans le menu dès 1 239 px.
- **Date et heure obligatoires** : l'obligation est annoncée aux lecteurs d'écran, l'astérisque ne l'est plus.
- Tests : parcours 04, 08 (prix fondateur, dates non figées) et 18 alignés.

# Changelog — v0.80-console-plateforme-lot4-2026-12-15

**Console de la plateforme, lot 4 (SF-26) : à traiter et réglages.** Aucune migration.

- **À traiter** (`/plateforme/a-traiter`, nouvel accueil de la console) : vérifications, annonces à modérer, signalements, demandes d'agences, virements et essais qui expirent, du plus ancien au plus récent. Chacun ne voit que ce qu'il peut traiter.
- **Fiche d'une agence** : compte d'envoi des messages, packs payés et limite de requêtes par minute. Les messages d'une agence sur ses propres comptes ne sont plus montrés comme un quota.
- **Réglages du serveur** (`/plateforme/reglages`) : ce qui est rempli et ce qui manque, sans aucune valeur.
- Routes : `GET /api/v1/admin/todo`, `GET /api/v1/admin/settings-status`, `PUT /api/v1/admin/agencies/{orgId}/request-limit`.

# Changelog — v0.79-console-plateforme-lot3-2026-12-15

**Console de la plateforme, lot 3 (SF-26) : annonces signalées.** Migration V204.

- **File des annonces signalées** (`/plateforme/signalements`), pour le super-administrateur et le modérateur. Les signalements d'annonces de particuliers, que personne ne recevait, y sont traités.
- **Suspension par Atlas** : possible même si l'agence a écarté le signalement ; l'annonceur lit le message et ne peut pas republier seul. Une agence attend la levée par Atlas, un particulier repasse par la modération.
- **Alertes** : l'agence (notification, e-mail) ou le propriétaire (WhatsApp, SMS) est prévenu de la suspension et de sa levée.
- L'annonceur voit « Équipe Atlas » comme auteur ; la personne reste au journal.
- Routes : `GET /api/v1/admin/reported-listings`, `POST .../{annonceId}/suspend|dismiss|release`.

# Changelog — v0.78-console-plateforme-lot2-2026-12-15

**Console de la plateforme, lot 2 (SF-26) : agences et accès support.** Migration V203 (`agency_request`, `platform_support_access`).

- **Créer une agence** (`/plateforme/agences/nouvelle`) : organisation, référentiels, réglages, essai et compte Keycloak de l'administrateur, ou rien. Si l'e-mail d'invitation ne part pas, l'écran le dit et permet de le renvoyer.
- **Demandes d'agences** : `/signup` envoie une vraie demande, sans mot de passe ; l'équipe la reprend ou la refuse dans `/plateforme/demandes`. L'ancienne inscription simulée est retirée.
- **Fiche d'une agence** (`/plateforme/organisations/:orgId`) : coordonnées, vérification, abonnement, usage, messages, membres, modules, suspension et dernières actions.
- **Accès support** : un super-administrateur ne lit plus une agence en changeant d'organisation. Il ouvre un accès motivé de 60 minutes, en lecture seule, inscrit au journal ; un bandeau le rappelle dans l'espace Pro.
- **Changement** : le paramètre `orgId` des rapports n'ouvre plus une autre agence au super-administrateur ; il passe par l'accès support.
- Routes : `POST /api/v1/admin/agencies`, `GET /api/v1/admin/agencies/{orgId}`, `POST .../members/{userId}/invitation`, `POST /api/v1/portal/agency-requests`, `/api/v1/admin/agency-requests/**`, `/api/v1/admin/support-access/**`.

# Changelog — v0.77-console-plateforme-lot1-2026-12-15

**Console de la plateforme, lot 1 (SF-26).** Migration V202 (`platform_journal`, `organization.suspended_at`).

- **Espace `/plateforme`** pour l'équipe Atlas : modération, organisations, zones, usage, abonnements, parrainages, journal. Les anciennes adresses `/pro/...` redirigent.
- **Rôle `MODERATOR`** : vérifications des comptes et des titres, modération des annonces de particuliers, rien d'autre. Compte de démo `demo-moderateur`.
- **Journal de la plateforme** : chaque écriture réussie de l'équipe Atlas laisse une ligne (auteur, date, action, organisation, objet, motif), dans la même transaction (`@PlatformAction`). Un test échoue si une route d'écriture l'oublie.
- **Suspendre et réactiver une organisation**, motif obligatoire et interne : accès fermé à la requête suivante (403 `ORG_SUSPENDED`, clés d'API comprises), annonces, programmes, page d'agence et flux retirés du portail, demandes retirées de la bourse aux mandats, messages en file en échec. Les statuts ne changent pas : la réactivation rétablit tout. L'abonnement n'est pas modifié.
- Routes : `GET /api/v1/admin/organizations`, `POST /api/v1/admin/organizations/{orgId}/suspend|reactivate`, `GET /api/v1/admin/journal` (super-administrateur).

# Changelog — v0.76-documentation-spec-comptabilite-2026-12-15

**Documentation seulement : spécification du module comptable des agences.** Aucun code, aucune migration.

- **Nouvelle spec SF-25** (`02_fonctionnel/specs/SF-25_comptabilite_agence.md`), en brouillon : demande de facture d'honoraires depuis un dossier gagné et son mandat, avoirs, saisie des règlements, envoi au logiciel comptable de l'agence (Odoo d'abord, Hisab ensuite) qui émet la facture et génère les écritures CGNC ; exigences EX-CPT-001 à 022, règles R-CPT-01 à 11, critères CA-CPT-001 à 011, parcours UC-CPT1 à 4.
- **Décisions d'Adel du 2026-12-15** (D-CPT-01 à 10, CH-017) : inclus dans `addon.integrations`, rôle comptable, règlements dans Atlas, période clôturée en revue manuelle, facture en attente quand le logiciel est en panne, échanges gardés 24 mois. TVA des honoraires et comptes par défaut à confirmer par un comptable (D-CPT-11).
- **Calendrier** (CH-018, « Intégrations d'abord ») : module comptable d'avril à juin 2027 avec un pilote fin juin ; vague C des intégrations décalée à juillet à septembre 2027 (SF-15, SF-20 à SF-24, jalons, backlog).
- **Mises à jour** : index des specs, exigences (préfixe CPT), index des règles, critères d'acceptation, matrice de traçabilité (domaine ajouté au script), glossaire, nomenclature, backlog (étape 25), jalons, registre des changements.

# Changelog — v0.75-documentation-specs-integrations-2026-12-15

**Documentation seulement : spécifications des intégrations des utilisateurs et de l'API publique ouverte.** Aucun code, aucune migration.

- **Dix nouvelles specs**, en brouillon, sur le gabarit : SF-15 socle des intégrations et écran Paramètres → Intégrations (connexions personnelles et d'agence, jetons, états, déconnexion, loi 09-08) ; SF-16 agenda Google et Outlook (livré pour `ADMIN` et `PRO`, compléments : `MANAGER`, Meet et Teams, retour des modifications) ; SF-17 e-mail Gmail et Outlook (lecture complète, rattachement aux dossiers, envoi, boîte de l'agence, mode envoi seul) ; SF-18 import des contacts ; SF-19 Drive et OneDrive ; SF-20 API publique ouverte, Zapier et Make ; SF-21 HubSpot ; SF-22 Google Sheets ; SF-23 Slack et Teams ; SF-24 Notion.
- **Constat dans le code (SF-20)** : les événements de webhook (`dossier.created`, `appointment.scheduled`…) sont écrits dans `WebhookEventService` mais aucun service ne les déclenche ; l'option `addon.integrations` n'est vérifiée nulle part.
- **Mises à jour** : index des specs, exigences par domaine (préfixes INT, AGD, MEL, CTC, FIC, ZAP, HUB, SHT, COL, NTN), index des règles, critères d'acceptation, matrice de traçabilité (dix domaines ajoutés au script), glossaire, nomenclature (codes des connexions), backlog (étape 24), jalons, registre des changements.
- **Décisions ouvertes** : au § 14 de chaque spec (paliers, délais, choix par défaut, usage de Notion par les agences, auditeur CASA).

# Changelog — v0.74-documentation-api-integrations-2026-12-15

**Documentation seulement : décisions produit du 2026-12-15 sur l'API publique et les intégrations des utilisateurs.** Aucun code, aucune migration.

- **API publique** passée de *Won't* à *Should* pour Zapier et Make (CH-015) : exigences, SF-12 (statut et § 7 sur ce qui manque pour l'ouvrir), glossaire, jalons, backlog (étape 23), checklist de mise en production. Dans le code, `addon.public_api` reste coupé par défaut jusqu'à ce que l'API soit prête.
- **Intégrations des utilisateurs** (CH-016) : vagues A et B avant le lancement (écran unique Paramètres → Intégrations, agenda avec Meet et Teams, Gmail et Outlook en lecture complète, contacts, Drive, OneDrive) en *Should* ; vague C d'avril à juin 2027 (HubSpot, Sheets, Slack, Teams, Notion, Zapier, Make). Exigences, jalons et backlog (étapes 21 et 22). Le plan détaillé reste dans le pilotage, hors dépôt.

# Changelog — v0.73-documentation-parrainage-2026-12-15

**Documentation seulement : module de parrainage et d'affiliation, à l'état de proposition.** Aucun code, aucune migration.

- **Nouvelle spec SF-14** (`02_fonctionnel/specs/SF-14_parrainage_affiliation.md`) : parrainage client (un mois offert en avoir) et programme partenaires (prime unique contre facture), parcours UC-PAR1 à UC-PAR4, exigences EX-PAR-001 à 021, règles R-PAR-01 à 15, cycles de vie de l'attribution et de la récompense, modèle de données et API proposés.
- **Spécification des écrans** : Paramètres → Parrainage, ajouts à Abonnement, back-office Parrainage et partenaires (attributions, partenaires, récompenses, versements, règles), fiche partenaire, pages `/biz/parrainage` et `/biz/partenaires`, champ de code sur la démo, espace partenaire (phase 2), e-mails du module.
- **Décisions** : les onze décisions D-PAR-01 à 11 sont des propositions à valider par Adel ; registre des changements CH-014 « Proposé ».
- **Mises à jour** : index des specs, exigences par domaine et reste à faire, glossaire (Attribution, Avoir de parrainage, Filleule, Parrain, Partenaire, Prime partenaire), backlog (étape 20), jalons (phase 2 après le lancement), critères d'acceptation, domaine ajouté à la matrice de traçabilité.

# Changelog — v0.72-vitrine-arabe-complete-2026-12-15

**Code : revue complète de l'arabe de la vitrine.** Aucune migration.

- **Toute la vitrine en arabe**, sauf les pages légales : agences, promoteurs, pages par rôle, fonctions, changer d'outil, sécurité et données, nouveautés, intégrations, captures et vidéos, centre d'aide, formation et cours CRM (22 articles). Titres et descriptions des pages traduits aussi.
- **Corrections** : termes harmonisés (سوق التفويضات, الميزات, الربط بالأدوات, لوحة التحكم, التقويم), pluriels et vouvoiement, chemins de l'application Pro gardés en français, dates des nouveautés au format marocain.
- **RTL** : flèche des listes déroulantes, soulignement du menu, lien d'évitement et retraits des pages passés en propriétés logiques.
- **Contrôles** : `check:portal-i18n` couvre toute la vitrine ; un test vérifie que chaque texte des données de la vitrine a sa traduction et que seules les pages légales restent en français.
- **Glossaire** : `01_cadrage/06_glossaire_arabe.md`. Traduction encore à faire relire par une personne de langue maternelle arabe.

# Changelog — v0.71-documentation-vague-4-2026-12-14

**Documentation : qualité, traçabilité et suivi (vague 4 du plan de documentation).** Aucun changement de code applicatif.

- **`04_qa_prod/`** réécrit :
  - `01_plan_qualite_tests.md` (remplace `01_testing_strategy.md`, resté sur Karma) : objectifs qualité, niveaux de test, règles propres au projet, ce que la CI bloque, écarts connus (tests frontend jamais lancés en CI à cause de Node 18, aucun seuil JaCoCo) ;
  - `02_criteres_acceptation.md` (remplace `03_e2e_acceptance_mvp.md`) : critères `CA-<domaine>-NNN` reliés au test qui les prouve ; trois critères sans test (CA-ANN-002, CA-POR-002, CA-POR-005) ;
  - `03_matrice_tracabilite.md`, générée par le nouveau script `scripts/docs/generer_matrice_tracabilite.py` (option `--check`) : exigences et tests par domaine ;
  - `04_checklist_mise_en_production.md` (remplace `02_prod_readiness_checklist.md`) : avant chaque déploiement, et une fois avant le lancement ;
  - `05_securite_conformite.md` (nouveau) : obligations (loi 09-08, loi 43-20, engagements envers les agences), contrôles en place et leurs tests, ce qui reste à faire avec le juriste ;
  - `04_analyse_impact_isolation_agences.md` renommé `06_…`.
- **`05_roadmap/`** : `01_roadmap_jalons.md` (remplace la roadmap par sprints : jalons J0 à J6 jusqu'au lancement de mars 2027 et aux 50 agences à 12 mois, dates intermédiaires proposées) ; backlog complété par les étapes 11 à 19 vers le lancement ; nouveaux `03_registre_changements.md`, `04_plan_communication.md`, `05_lecons_apprises.md` ; état d'avancement mis à jour (Flyway jusqu'à V198, prix fondateur, quota de messages, marque blanche).
- **Exigences** : « ce qui reste à faire » mis à jour après les PR #139 à #143 ; EX-VIT-004 livré dans SF-02 ; statut de SF-08 à jour.
- **Guides** : 139 notes de travail de `frontend/docs` et `backend/docs` archivées dans `docs/archive/guides/` ; 17 notes encore utiles restent en place.

# Changelog — v0.70-prix-fondateur-quota-marque-2026-12-14

**Code : décisions produit du 2026-12-14** (PR #139, #140, #142, #143), et module Annonces enrichi (PR #141). Migrations à lancer à la main en production (ADR 0007) : V192 à V195 (annonces), V196 (prix fondateur), V197 (quota de messages), V198 (couleurs de l'agence).

- **Vitrine** : « Accès API » retiré, l'API publique étant coupée au lancement (PR #139).
- **Prix fondateur** : −50 % sur les 12 premiers mois payés, par virement et par carte ; bandeau et prix barré sur la page Tarifs (PR #140, V196).
- **Quota de messages** : compteur mensuel pour les agences qui envoient par le compte Atlas, alerte à 80 %, blocage au quota, pack de surplus ajouté par le super-admin ; les comptes propres de l'agence ne sont pas comptés. Paiement du pack pas encore branché (PR #142, V197).
- **Marque blanche** : couleur principale et couleur d'accent de l'agence sur l'application et le portail, domaine propre avec vérification DNS, réglés par l'administrateur ; certificat à la demande et envoi des e-mails depuis l'adresse de l'agence restent à faire (PR #143, V198).
- **Annonces** : catégories et caractéristiques, conditions de location, carte et géocodage, vidéo et visite 3D par liens, matching enrichi (PR #141, V192 à V195).

# Changelog — v0.69-decisions-produit-messages-marque-2026-12-14

**Documentation : décisions produit du 2026-12-14 après la vague 3.** Aucun changement de code.

- **Priorités** : le MoSCoW de `02_fonctionnel/01_exigences.md` est validé.
- **Marque blanche** : complète au lancement (logo, couleurs, domaine propre) ; SF-13 et le backlog mis à jour, ce qui reste à construire listé.
- **Messages WhatsApp et SMS** : deux façons d'envoyer, au choix de l'agence : ses propres comptes Meta et Twilio (elle paie, hors quota) ou le compte Atlas, avec les messages inclus jusqu'à un quota. Quotas par palier **validés** dans SF-08 (300, 800 et 2 000 messages payants par mois, pack de surplus), avec hypothèses de coût et sources ; nouvelle exigence EX-MSG-014 (compteur mensuel). Écart relevé : seul le compte de l'agence existe dans le code.

# Changelog — v0.68-documentation-vague-3-2026-12-14

**Documentation : spécifications fonctionnelles (vague 3 du plan de documentation).** Aucun changement de code.

- **Nouveau dossier `02_fonctionnel/specs/`** : une spec par domaine sur le gabarit, avec exigences numérotées (`EX-`), règles (`R-`), API et tests. Écrites depuis le code : SF-01 portail public, SF-02 vitrine B2B, SF-05 publication des annonces, SF-07 document et signature du mandat, SF-09 messagerie WhatsApp et SMS, SF-10 assistants IA, SF-12 API publique et espace client, SF-13 marque blanche. Renommées et remises à jour : SF-06 propriétaire et bourse aux mandats (ex-13), SF-08 modules et paliers (ex-05, avec la grille de prix du code et le prix fondateur décidé, paramètres hors dépôt), SF-11 Coop Habitat (ex-04, masqué au lancement). Index : `specs/README.md`.
- **`02_fonctionnel/01_exigences.md`** : backlog par domaine avec une priorité MoSCoW proposée pour le lancement de mars 2027 et la liste de ce qui reste à faire (à valider par le produit).
- **Nomenclature** : absorbe `12_referential_freeze_mvp.md` (transitions des annonces et du pipeline démo B2B, motifs de suspension) ; statuts d'annonce, signalements et paliers alignés sur le code.
- **Règles métier** : index des règles propres à chaque domaine (§9). **Glossaire** : termes ajoutés (espace client, marque blanche, palier, prix fondateur, fenêtre de 24 h, mode observation, Vérifié Atlas, etc.).
- **Archivage** : `01_user_stories_advanced_crm.md`, `06_portail_annonces_mvp.md`, `07_site_vitrine_biz_mvp.md`, `10_ui_pro_listings_publication.md` et `12_referential_freeze_mvp.md` déplacés dans `docs/archive/02_fonctionnel/`, liens mis à jour dans la documentation.

# Changelog — v0.67-documentation-vague-2-2026-12-14

**Documentation : architecture et exploitation (vague 2 du plan de documentation).** Aucun changement de code ; deux scripts de génération de documentation ajoutés.

- **Nouveau dossier `03_architecture/` (arc42, C4)** : contexte et conteneurs, stratégie de solution, déploiement, sécurité et isolation des agences, référence API, modèle de données, avec un index généré des contrôleurs et un dictionnaire des tables rejoué depuis les migrations (`scripts/docs/`).
- **ADR** : six décisions déjà en place consignées après coup (0008 à 0013 : Keycloak et mode simulé, brain et ml-service en Python, serveur unique, GitHub Actions seul, signature électronique simple, WhatsApp et Twilio) et index `docs/adr/README.md`.
- **Exploitation** : `docs/ops/runbook.md`, `docs/ops/supervision.md` (constat : les alertes ne préviennent personne, Alertmanager n'est pas branché), objectifs de reprise dans `sauvegardes-postgres.md`. Les valeurs à décider sont marquées [à compléter].
- **Archivage** : dix documents cibles de `03_technique/` (02, 03, 04, 11 à 17) déplacés dans `docs/archive/03_technique/`, liens mis à jour.

# Changelog — v0.66-decisions-pilotage-2026-12-14

**Décisions du pilotage du 2026-12-14 appliquées au dépôt.**

- **Migrations à la main en production (ADR 0007 accepté, option C).** Nouveau `infra/scripts/migrate-postgres.sh` (`info`, `check`, `migrate` : confirmation, sauvegarde avant, puis Flyway en conteneur avec le réglage de `application.yml`). Le job Deploy Backend lance `check` après le `git pull` et s'arrête avant de toucher au backend s'il reste une migration en attente. Constat : le jar n'embarque pas `spring-boot-flyway` (Spring Boot 4), le backend ne migrait donc déjà plus la base à son démarrage. Procédure : `docs/ops/deploiement.md`.
- **GitHub Actions seul.** `.gitlab-ci.yml` et le workflow de copie vers GitLab retirés. Les jobs Deploy Backend et Deploy Frontend ne partent plus que de `master` (push ou lancement manuel), jamais d'une pull request.
- **Modules masqués au lancement.** `atlas.features.off-by-default` (défaut : `module.coop_habitat,addon.public_api`) : Coop habitat et le nouveau module `addon.public_api` (lecture des dossiers par clé et webhooks) sont coupés tant que le super-admin ne les active pas pour une agence. Les clés d'API et les flux Mubawab et Avito restent disponibles. Menu Coop et partie dossiers et webhooks de *Accès API* masqués en conséquence. Les workflows mobiles (Android, iOS) ne partent plus qu'à la main.

# Changelog — v0.65-documentation-vague-1-2026-12-14

**Documentation : remise à niveau (vague 1 du plan de documentation).** Aucun changement de code.

- `README.md` du dossier réécrit en index : par où commencer, stack réelle, organisation, sites et domaines, conventions.
- `_gabarits/` : en-tête standard, gabarits de spécification fonctionnelle, d'ADR et de fiche d'incident, convention des identifiants (`EX-`, `CA-`, `R-`, `UC-`).
- `05_roadmap/00_etat_avancement_mvp.md` mis à jour jusqu'à la v0.64 (V191, ml-service, sécurité de production, document de mandat et signature, vitrine, import Excel, essai, avis des agences).
- Entrées v0.53 à v0.64 ajoutées ci-dessous ; `VERSION.txt` réaligné (il indiquait encore v0.36).
- Archivés dans `docs/archive/` : l'ancien `CHANGELOG.md` de la racine, `QUICK_START.md`, `README_MULTI_REGION.md`, les maquettes `AtlasiaPortail/` et `AtlasiaVitrine/`, `04_qa_prod/02_frontend_test_fixes.md`.
- `README.md` de la racine : huit liens morts remplacés par les documents existants, stack corrigée (Spring Boot 4.0.3, Java 25, Angular 21).

# Changelog — v0.64-avis-agences-usage-2026-12-14

**Avis des agences à 30 jours et usage par agence (PR #134).**

- 30 jours après sa création, l'administrateur de l'agence voit une carte « Votre avis sur Atlas Immobilier » : note de 1 à 5, commentaire facultatif, case d'accord de publication décochée par défaut ; « Plus tard » repousse de 30 jours. Rien n'est publié automatiquement.
- Page plateforme « Usage des agences » (`/pro/usage-agences`, super-administrateur) : membres, dossiers, activité par agence, avis reçus.
- Routes `/api/v1/agency-feedback` (administrateur), `/api/v1/admin/adoption/usage` et `/reviews` (super-administrateur). Migration V191 (`agency_feedback`).

# Changelog — v0.63-essai-demarrage-2026-12-14

**Liste de démarrage de l'essai et page de bienvenue (PR #133).**

- Pendant l'essai, l'accueil montre « Bien démarrer votre essai » : importer ses leads, connecter WhatsApp Business, inviter un collègue, publier une annonce, cochées d'après les données de l'agence, avec les jours d'essai restants. Page `/pro/bienvenue` avec le centre d'aide, la formation et les cours CRM.
- Route `GET /api/v1/onboarding/checklist`. Correction : « Importer des leads » ouvre l'import (il ouvrait le formulaire de nouveau dossier).

# Changelog — v0.62-vitrine-arabe-2026-12-14

**Vitrine en arabe (PR #132).**

- Accueil, tarifs, demande de démo et contact de la vitrine en arabe standard, de droite à gauche ; les autres pages restent en français avec une note en arabe. Traduction à faire relire par une personne de langue maternelle arabe avant de l'annoncer.
- Formulaire de démo : le plan souhaité propose Essentiel, Agence, Réseau.

# Changelog — v0.61-vitrine-nouveautes-integrations-2026-12-14

**Pages Nouveautés et Intégrations (PR #131).**

- `/biz/nouveautes` : changements visibles par les agences, datés ; une entrée à ajouter dans la même PR que chaque fonction livrée.
- `/biz/integrations` : liaisons réelles (WhatsApp Business, flux Mubawab et Avito, agenda, accès API, Excel et CSV) et ce qui n'existe pas encore.

# Changelog — v0.60-import-annonces-excel-2026-12-14

**Import d'annonces et de propriétaires depuis Excel ou CSV (PR #130).**

- Annonces → « Importer depuis Excel » : fichier .xlsx ou CSV avec les colonnes de l'agence, champ proposé pour chaque colonne, import en brouillon ; un propriétaire avec téléphone devient un dossier de mandat lié à l'annonce. Rien n'est envoyé aux propriétaires.
- L'import de leads accepte aussi les CSV d'Excel en français (point-virgule, Windows-1252).

# Changelog — v0.59-vitrine-vague-2-2026-12-14

**Vitrine, vague 2 (PR #128).**

- Nouvelles pages : `/biz/fonctions`, `/biz/pour/directeur-agence`, `/biz/pour/agent`, `/biz/changer-d-outil`, `/biz/securite`.
- Emplacements vidéo prévus mais masqués tant qu'aucune vidéo n'existe.
- Groupes de fonctions partagés entre les pages (`FEATURE_GROUPS`), pour qu'une fonction soit décrite une seule fois.

# Changelog — v0.58-vitrine-vague-1-2026-12-14

**Vitrine, vague 1 (PR #127).**

- Titre d'accueil centré sur les résultats, section « Fait pour le Maroc », emplacements de captures du produit, FAQ d'achat.
- Parcours d'essai libre-service prêt mais fermé : drapeau `vitrine.selfServiceTrial` à `false` jusqu'au lancement ; d'ici là, la démo est le seul accès.

# Changelog — v0.57-acces-admin-2026-12-14

**Accès refusé expliqué (PR #126).**

- Un jeton sans agence est refusé avec le code `ORG_CLAIM_MISSING`, une agence différente avec `ORG_MISMATCH`, en `application/problem+json`, et le refus est journalisé.
- Rôles lus de la même façon côté frontend et côté backend.
- Page 403 refaite (boutons qui fonctionnent, raison du refus).
- Mode simulé : le jeton des boutons de connexion simulée porte l'agence du formulaire ; le backend en mode simulé lit `org_id` et `sub` dans le jeton. Il faut se reconnecter pour obtenir un nouveau jeton.

# Changelog — v0.56-vitrine-ressources-2026-12-13

**Centre d'aide, formation et pages légales en brouillon (PR #125).**

- `/biz/aide` (11 articles), `/biz/formation` (5 modules avec exercice), `/biz/cours-crm` (6 leçons).
- Cinq pages légales (mentions légales, confidentialité, conditions d'utilisation, conditions d'abonnement, cookies) marquées « brouillon », champs `[à compléter]` surlignés, `noindex` tant qu'elles sont en brouillon. L'ancien faux ICE et l'hébergeur inventé sont retirés.
- Les pages d'erreur renvoient vers le centre d'aide.

# Changelog — v0.55-vitrine-marque-2026-12-13

**Vitrine : passage à Atlas Immobilier (PR #122).**

- Marque Atlasia remplacée par Atlas Immobilier ; mentions non vérifiées retirées.
- « Le plus choisi » devient « Recommandé » ; la carte de l'application mobile est remplacée par la bourse aux mandats ; adresse de contact changée.

# Changelog — v0.54-mandat-signature-2026-12-13

**Document de mandat et signature en ligne (lot B, PR #124).**

- Document de mandat généré dans le dossier de l'agence, signature électronique simple (loi 43-20) : le propriétaire signe par un code reçu par WhatsApp (SMS en secours), l'agence par consentement ; le document signé est classé dans le dossier.
- Signature en ligne bloquée en production tant que `ATLAS_MANDATE_TEMPLATE_VALIDATED` n'est pas à `true` (relecture du modèle par un juriste) et que l'agence n'a pas le module `addon.esign`.
- File de modération : délai compté en heures ouvrées, objectif 4 heures (proposition Q6).
- Interface `ExternalSignatureProvider` prévue pour un prestataire externe, non branchée.
- Migration V190 (`mandate_document`, `mandate_signature`).

# Changelog — v0.53-securite-prod-2026-12-13

**Durcissement de la production, recommandations 1 à 6 (PR #123).**

- Le backend refuse de démarrer sans émetteur OAuth2, sauf si le mode simulé est explicitement activé (`atlas.security.mock-auth-enabled`).
- docker-compose : seuls Nginx (80, 443) sont publiés ; les autres ports sont liés à `127.0.0.1`. Mots de passe obligatoires (PostgreSQL, Redis avec `requirepass`, Keycloak, Grafana), limites de mémoire.
- Portail public limité par IP (300 requêtes par minute ; formulaires 5 par minute et 30 par heure ; réservation de lot 3 par heure et 10 par jour), IP lue dans `CF-Connecting-IP` ou `X-Real-IP`.
- `/actuator` fermé sauf `health` ; Swagger désactivé en production.
- Un jeton sans `org_id` est refusé (403), sauf super-administrateur.
- Scripts de sauvegarde et d'essai de restauration PostgreSQL (`infra/scripts/`, voir `docs/ops/sauvegardes-postgres.md`) ; réglages d'agenda ajoutés au compose.

# Changelog — v0.52-statistiques-api-2026-12-09

**Statistiques d'utilisation de l'API (reconstruites, réelles).** L'ancien portail développeur montrait des « statistiques d'utilisation » sans données ; Accès API n'affichait qu'un total par clé sur 30 jours.

- **Paramètres → Accès API → Utilisation de l'API** (administrateur) : sur 7, 30 ou 90 jours, appels, en erreur (avec le taux), refusés par la limite de la clé (429), temps de réponse moyen ; appels par jour (graphique et tableau des jours avec appels) ; routes les plus appelées ; par clé : appels, erreurs, refus, limite par minute du palier, dernier appel. Sans appel sur la période, l'écran le dit (pas de courbe de zéros).
- Les routes sont regroupées par modèle (`GET /api/public/v1/dossiers/{id}`) au lieu d'une ligne par identifiant ; les refus par la limite sont comptés à part.
- `GET /api/v1/developer/usage?days=7|30|90` (administrateur de l'agence ; autre période : 400).
- Migration V189. Tests `ApiUsageStatsBackendE2ETest`, `utilisation-api.component.spec.ts`, parcours Playwright 11 complété (l'appel fait avec la clé apparaît dans les statistiques).

# Changelog — v0.51-clauses-ia-2026-12-09

**Conditions particulières du compromis rédigées par l'IA (reconstruit, réel).** L'ancienne « génération de contrat » renvoyait un modèle fixe en euros, sans IA ; elle avait été retirée. L'IA sert maintenant là où elle aide : mettre en forme ce que les parties ont convenu.

- **Dossier → Compromis et acte → Conditions particulières** : l'agent écrit les points convenus (« cuisine équipée laissée », « départ du vendeur 2 mois après l'acte »…) puis « Rédiger les clauses avec l'IA ». Chaque proposition se garde ou s'écarte ; les clauses se corrigent, se réordonnent, s'ajoutent à la main, puis « Enregistrer les clauses ».
- **Rien d'inventé** : la consigne interdit d'ajouter un fait, un montant, une date ou une condition ; un point flou devient « [à compléter] » ; Atlas compare les nombres de chaque proposition aux points donnés et signale ceux qui n'y figurent pas (« À vérifier : 3 ne figure pas dans vos points. »). Une proposition n'écrit rien : seules les clauses enregistrées entrent au projet.
- **Projet de compromis** : nouvelle section « Conditions particulières » (aperçu et document enregistré), avec les précisions manquantes dans la liste « À compléter ».
- **Brain** : `POST /api/document/draft-clauses` et `GET /api/document/capabilities` (OpenAI ou Ollama, ceux du brain). Sans LLM réglé, l'écran le dit et l'agent écrit les clauses lui-même. Côté backend, `BRAIN_CLAUSES_URL` (par défaut l'adresse du module document), délai 60 s.
- Correction au passage : la création d'un dossier journalisait une fausse erreur « Issue du dossier non enregistrée » (statut de départ absent).
- Migration V188. Tests `CompromisClausesBackendE2ETest` (faux brain), `brain/tests/test_clauses.py`, `compromis-clauses.component.spec.ts`, parcours Playwright 18.

# Changelog — v0.50-telephonie-twilio-2026-12-09

**Téléphonie par Twilio (reconstruite, réelle).** L'ancienne fenêtre « VoIP » (Twilio, Asterisk) gardait un réglage dans le navigateur et n'appelait rien ; elle avait été retirée. La téléphonie est maintenant branchée sur Twilio.

- **Intégrations → Téléphonie (Twilio)** (administrateur) : Account SID, Auth Token, numéro de l'agence. Rien n'est enregistré si Twilio refuse les identifiants ou si le numéro n'appartient pas au compte ; le jeton est chiffré et jamais renvoyé. Les autres membres voient seulement si la téléphonie est reliée.
- **Dossier → Appels → « Appeler avec le numéro de l’agence »** : le téléphone de l'agent sonne d'abord (numéro de son profil, demandé s'il manque), puis Twilio appelle le client en présentant le numéro de l'agence. Suivi à l'écran (« Votre téléphone sonne », « Appel du client en cours », « Appel terminé et noté »). À la fin, l'appel est noté seul dans le dossier au nom de l'agent : joint (durée arrondie à la minute supérieure), pas de réponse, occupé ; rien si l'agent n'a pas décroché. Il compte comme premier contact partout. Pas d'enregistrement de la conversation.
- Rappels de Twilio signés (`X-Twilio-Signature`, jeton de l'agence), rejoués sans doublon ; jeton d'appel aléatoire dans l'adresse.
- L'appel depuis son propre téléphone (`tel:`, WhatsApp) puis « Noter un appel » reste possible.
- Pas construit : les appels entrants vers le numéro de l'agence.
- Migration V187. Tests `VoiceCallBackendE2ETest` (faux Twilio), `dossier-calls-voice.spec.ts`, parcours Playwright 17 (faux Twilio local). Parcours 1 : attente corrigée (le bouton « Gagné » contient déjà le mot attendu ; il attend maintenant « Dossier clôturé. »).

# Changelog — v0.49-agenda-google-outlook-2026-12-09

**Synchronisation Google Agenda et Outlook (reconstruite, réelle).** L'ancienne « synchronisation » supprimée en lot 3 répondait sans rien appeler ; celle-ci se connecte vraiment, en plus de l'abonnement iCal qui reste.

- **Paramètres → Agenda** (chaque membre) : « Connecter Google Agenda » ou « Connecter Outlook (Microsoft 365) », accord chez le fournisseur, retour sur Atlas (« Agenda connecté », « Connexion annulée » ou échec). Carte de l'agenda : compte, dernière synchronisation, rendez-vous ajoutés, plages occupées relevées ; « Synchroniser maintenant », « Reconnecter » si le fournisseur a retiré l'accès, « Déconnecter » (les rendez-vous ajoutés par Atlas sont retirés de l'agenda). Jamais « Connecté » sans connexion réelle.
- **Rendez-vous → agenda** : les rendez-vous Atlas du membre sur 90 jours deviennent des événements (« Rendez-vous Atlas — client », lieu, lien vers le dossier), modifiés quand ils changent, retirés à l'annulation ou s'ils passent à un autre agent, recréés si l'événement a été supprimé à la main.
- **Agenda → visites en ligne** : les plages occupées de l'agenda (30 jours ; Outlook : sauf « disponible ») ne sont plus proposées aux visiteurs qui réservent une visite.
- Toutes les 10 minutes et à la demande. Jetons chiffrés (Jasypt), jamais renvoyés ; « state » OAuth à usage unique, gardé en empreinte, 10 minutes ; retour sans session sous `/api/v1/portal/calendar/oauth/callback`.
- **Configuration de la plateforme** (sans elle, rien n'est proposé, l'écran le dit) : `atlas.calendar.google.client-id` / `client-secret` (Google Cloud, API Calendar, URI de redirection `https://<domaine>/api/v1/portal/calendar/oauth/callback`) ; `atlas.calendar.microsoft.client-id` / `client-secret` (Azure, `Calendars.ReadWrite`, `offline_access`, `User.Read`, même URI). Adresse publique : `atlas.consent.public-base-url`.
- Migration V186. Tests `CalendarSyncBackendE2ETest` (faux serveurs Google et Microsoft), `CalendarNotConfiguredBackendE2ETest`, visite refusée sur une plage occupée (`VisitBookingBackendE2ETest`), `agenda-settings.component.spec.ts`, parcours Playwright 16 (faux Google local).

# Changelog — v0.48-regles-graphe-2026-12-09

**Éditeur graphique des règles, reconstruit et branché sur le serveur.** L'éditeur supprimé dans la v0.47 (nœuds, flèches, formulaire de passage, aperçu, variables) fonctionnait en mémoire ; il est reconstruit sur les vrais workflows de l'agence.

- **Graphe** (*Règles et modèles → Règles des dossiers*, affichage « Graphe », la « Liste » reste) : une case par statut, placée par étape de l'entonnoir puis déplaçable à la souris, au doigt ou aux flèches du clavier ; une flèche par passage permis (pointillés : réservé aux managers). Les positions sont enregistrées avec le brouillon (`positionX`, `positionY` des statuts). Choisir un statut liste ses passages ; « Ajouter un passage » puis le statut d'arrivée (ou une liste, au clavier) crée le passage, avec les exigences déjà posées vers ce statut ; aucun passage ne part d'un statut de fin.
- **Réglage d'un passage** : nom, qui peut le faire, ce qu'il exige, et **actions automatiques** : tâche (titre, échéance de 0 à 365 jours, pour l'agent du dossier ou l'auteur du passage) et **e-mail au client** (objet, texte avec `{prenom}`, `{nom}`, `{agence}`), envoyé seulement avec son accord « suivi du dossier » par e-mail. Actions vérifiées à l'enregistrement et à la publication (400 avec la raison en français). Exécutées après le changement de statut, dans le workflow actif de l'agence (`workflow/TransitionActionRunner`, une transaction par action : un échec n'annule ni le passage ni les autres actions). Le moteur d'actions existant ne lisait que des règles qu'aucun écran ni aucune route ne permettait de créer.
- **Tester les règles** (aperçu) : statut de départ, rôle (agent, manager, administrateur) et ce qui est déjà renseigné ; le serveur (`POST /api/v1/workflow/simulations`, champ `role`, résultat `moves`) dit pour chaque passage « Permis » ou « Bloqué », pourquoi (« Il manque : e-mail du client. », « Réservé aux managers et à l’administrateur. ») et quelles actions suivraient. La simulation tient compte désormais du rôle et des exigences des statuts (rendez-vous réalisé…).
- **Variables des modèles WhatsApp** : l'ordre des variables se change (« Monter », « Descendre »), leur numéro `{{n}}` suit.
- **Validation d'un passage par un manager** (construite, l'ancien éditeur n'en avait que la case) : case « Validation d’un manager avant le passage » sur un passage (`requiresApproval`, oui ou non). Un agent qui fait ce passage crée une demande (`PATCH …/status` répond 202, le dossier ne bouge pas ; une seule demande en attente par dossier, sinon 409 `APPROVAL_PENDING`), après les contrôles habituels (champs exigés, rendez-vous…). Les managers et l'administrateur passent directement. Valider (`POST /api/v1/status-change-requests/{id}/approve`) applique le passage au nom du manager ; refuser (`/reject`, note facultative) laisse le dossier ; l'auteur peut retirer sa demande (`/cancel`) ; une demande dont le dossier a changé de statut est « périmée » (409 `APPROVAL_STALE`). Les managers sont alertés de chaque demande, l'agent est prévenu de la décision (notification). Écrans : carte « Statut » du dossier (mention sur le bouton, demande en attente, valider / refuser / retirer), page **Passages à valider** (`/pro/validations`, managers et administrateur), rond orange sur la flèche du graphe, « Après validation d’un manager » dans l'essai. Table `status_change_request` (V185, filtre d'agence et « mes dossiers »). Tests `StatusChangeApprovalBackendE2ETest`, `validations.spec.ts`, parcours Playwright 15.
- Tests : `WorkflowGraphEditorBackendE2ETest`, `workflow-rules.spec.ts`, `template-editor.component.spec.ts`, parcours Playwright 13 bis.

# Changelog — v0.47-ecrans-2026-12-08

**Écrans manquants (inventaire `03_technique/19_inventaire_ecrans.md`, script `scripts/tests/routes_sans_ecran.py`).** Chaque route d'agence testée doit avoir son écran, ou être retirée.

- **Accès API** (*Paramètres → Plateforme → Accès API*, administrateur) : clés d'API (montrées une seule fois, révocation confirmée, utilisation sur 30 jours) et webhooks (adresse https contrôlée, refus du serveur affiché, suspension, derniers envois et secret de signature). Le niveau de quota n'est plus proposé à l'agence (il suit l'offre). **Retiré par choix** : l'ancienne page `pages/developer-portal`, jamais routée (messages en anglais, choix du niveau, confirmations du navigateur), remplacée par cet écran. Parcours Playwright 11.
- **Programmes neufs** (*Immobilier → Programmes neufs*, module « neuf ») : liste des programmes (lots disponibles, prix d'appel, livraison), création, fiche du programme avec ses lots (ajout, type, surface, étage, prix), réservation pour un dossier trouvé par nom ou téléphone avec acompte, vente confirmée, réservation annulée (nouvelle route `POST /api/v1/lots/{lotId}/reservations/{id}/cancel` : le lot redevient disponible ; 409 hors attente). Les réservations portent le nom de l'acheteur. Parcours Playwright 12. La page vitrine promoteurs annonçait cinq fonctions absentes : quatre sont désormais construites (ci-dessous) ; **retiré par choix** : l'envoi automatique des disponibilités.
- **Programmes neufs en ligne** (construits plutôt que retirés de la vitrine) :
  - **Publication** : *Publier sur le portail* / *Retirer du portail* (`POST /api/v1/programs/{id}/publish|unpublish`, statut ACTIVE/DRAFT), présentation publique modifiable (`PATCH /api/v1/programs/{id}`).
  - **Visite 3D** du programme et de chaque lot (`PATCH …/lots/{lotId}`) : lien https d'un hébergeur connu seulement (Matterport, Kuula, Momento360, CloudPano, YouTube, Vimeo ; 400 `VIRTUAL_TOUR_REFUSED` sinon, `neuf/VirtualTours`), intégrée sur la page publique (lien YouTube/Vimeo converti en adresse d'intégration, revérifiée côté écran).
  - **Pages publiques** `/programmes` et `/programmes/:id` (`/api/v1/portal/programmes`, sans compte) : lots et disponibilité, agence, visite 3D ; un programme non publié répond 404.
  - **Simulateur de crédit** sur la page du programme : prix du lot choisi, apport, taux saisi par l'acheteur (aucun taux inventé), durée → montant emprunté, mensualité, coût des intérêts ; « simulation indicative, hors assurance et frais ».
  - **Réservation en ligne par l'acheteur** (`POST /api/v1/portal/programmes/{id}/lots/{lotId}/reservations`) : nom, téléphone ou e-mail, consentement ; crée le dossier « Achat » (source Portail) dans l'agence du programme, réserve le lot 7 jours (canal `ONLINE`), alerte les admins et managers. Lot déjà pris → 409 ; lot d'un autre programme → 404. Côté Pro, la réservation est marquée « Réservé en ligne ».
  - **Statistiques par programme** (`GET /api/v1/programs/{id}/stats`) : consultations de la page publique, réservations en ligne et par l'agence, en attente, annulées ou expirées, lots vendus, montant des ventes. Uniquement des comptes, aucun taux.
  - Migration `V184` (visite 3D et compteur de consultations du programme, canal de la réservation). Test `ProgramPublicPageBackendE2ETest`, parcours Playwright 14.
- **Contraste au survol en sombre** : le bouton marine survolé passait à 4,0:1 en thème sombre (`--ds-marine-hover` plus foncé que le fond du bouton). Survol plus clair (6,0:1) ; test `tokens/button-contrast.spec.ts` sur les boutons marine et cuivre, survol compris, clair et sombre.
- **Règles et modèles → Règles des dossiers** : l'éditeur ne sauvegardait rien (configuration écrite en dur, enregistrement local). Il est branché sur les vrais workflows : brouillon copié du workflow standard (`POST /api/v1/workflow/definitions/from-system/{caseType}`), passages permis par statut, rôle (toute l'équipe ou managers) et champs exigés par passage, publication, activation, retour au standard (`POST …/{id}/deactivate`). Garde-fous serveur : statut inconnu ou passage vers un statut absent → 400 à la publication ; activation qui laisserait des dossiers ouverts dans un statut retiré → 409 `WORKFLOW_STRANDS_DOSSIERS`. Parcours Playwright 13. **Retiré par choix** : l'éditeur factice (éditeur graphique, aperçu, « règles et automatisations », variables, configuration en dur).
- **Export des données** (*Paramètres → Agence → Export des données*, administrateur) : l'export « prêt » ne contenait que des listes vides. Il contient désormais annonces, dossiers et historique de statut, contacts, activités, messages, rendez-vous, tâches, consentements et liste des documents de l'agence (lus par son identifiant, jamais ceux d'une autre), sans colonne de secret (chiffrée, empreinte, jeton) ; journal d'audit au choix ; JSON seulement ; le chemin du fichier sur le serveur n'est plus renvoyé.
- **API publique** : une clé suffit, sans en-tête `X-Org-Id` (avant : 400 pour tout outil externe) ; un en-tête d'une autre agence reste refusé (403).
- **Tâches** : décocher une tâche terminée appelait une route inexistante (404) → `POST /api/v1/tasks/{id}/reopen` (retour « à faire », date de fin effacée ; 409 si elle n'est pas terminée).

# Changelog — v0.46-t3-points-ouverts-2026-12-08

**Points ouverts trouvés par le lot T3 (parcours Playwright), hors tests.** Chaque correction est d'abord verrouillée par un test qui échoue.

- **Agence en lecture seule : boutons désactivés d'avance.** Le refus n'arrivait qu'à l'envoi, formulaire rempli. Les boutons d'écriture (nouveau dossier, import, nouvelle annonce, statut, appel, note, message, rendez-vous, parties, consentement, tâche) portent `appWriteAction` : clic arrêté avant tout dialogue, `aria-disabled` (le bouton reste atteignable au clavier), infobulle avec la raison selon le rôle (l'admin : « réglez l'abonnement (Paramètres → Abonnement) » ; les autres : « prévenez l'administrateur de l'agence »). L'état vient du bandeau d'abonnement (une seule lecture) et bascule sans recharger si le serveur répond 402. Le serveur reste juge (402 `SUBSCRIPTION_READ_ONLY` inchangé). Parcours 9 réécrit en conséquence.
- **Libellés des sources** : `BOURSE_MANDATS`, `PORTAIL`, `VITRINE`, `WEB`… s'affichaient en code brut (kanban, carte mobile, fiche dossier, rapports et leurs exports). Libellés français partout (`utils/lead-source.ts`) ; la recherche par source accepte le libellé tapé (« mandats » → `BOURSE_MANDATS`).
- **Fausses statistiques du portail et du site vitrine** : villes et nombres d'annonces écrits en dur, « 150+ agences », « 98 % de satisfaction »… Remplacés par les vrais chiffres (`GET /api/v1/portal/overview` : annonces publiées, agences vérifiées, villes), affichés seulement au-delà d'un seuil (50 annonces, 10 agences) ; textes de confiance réécrits sans promesse invérifiable. **Retiré par choix** : les trois témoignages inventés du site vitrine.
- **Tableau de bord cohérent** : « Biens en portefeuille » comptait les annonces *créées* sur la période, « Leads actifs » les dossiers Nouveau + Qualifié créés sur la période, « Conversion WhatsApp » était inventée (12/18/24 %, « +15 % »), les courbes étaient des séries fictives, le filtre des derniers dossiers n'était pas transmis, les « annonces récentes » ne montraient que celles notées « Yield Management » et les statuts n'avaient pas de libellé. Désormais : **Annonces publiées** (stock), **Dossiers à traiter** (statut Nouveau, stock), **Nouveaux dossiers** (arrivés sur la période, comparés à la période précédente de même longueur — aujourd'hui contre hier à la même heure ; pas de pourcentage sans point de comparaison, plus de « +100 % »). Filtres À traiter / Récents / Assignés à moi appliqués côté serveur ; 5 dernières annonces modifiées ; statuts en français ; exports PDF/CSV en français. Une erreur de calcul n'est plus masquée par un 0. **Retiré par choix** : la carte « Conversion WhatsApp » et les courbes (aucune donnée réelle).
- **Règles d'annonce saisies en JSON** : l'étape 4 de l'assistant demandait du JSON pour des « déclencheurs intelligents » qu'aucun code ne lit. **Retiré par choix** : l'étape (l'assistant compte 3 étapes, l'annonce se crée depuis Photos) ; les règles déjà enregistrées sont conservées (une modification ne les efface pas).
- **Flyway en production** : ADR 0007 (proposé) — état réel du déploiement (profil `elk` par défaut sans les migrations PostgreSQL, numéros bas refusés sans `out-of-order`, `baseline-on-migrate` dangereux, pas de sauvegarde avant déploiement), options et recommandation. Script en lecture seule `scripts/db/flyway_prod_check.py` pour comparer l'historique de la base au dépôt. Aucun changement de configuration de production.
- **Retiré par choix** : `pages/tasks/tasks.component` (non routé, tâches fictives en dur).

# Changelog — v0.45-tests-t4h-2026-12-08

**Lot T4, huitième et dernière partie : les 22 dernières routes d'écriture.** Toutes les routes d'écriture de l'API ont maintenant au moins un test (0 sur 338 sans test). L'inventaire reconnaît aussi les chemins construits avec une variable au milieu (`"/dossiers/" + id + "/closing"` puis `base + "/init"`).

**Failles corrigées (chacune reproduite d'abord par un test) :**
- **Modèles de messages** : `message_template` n'a pas de filtre d'agence ; « préremplir » et « compter l'usage » chargeaient un modèle par son seul id, y compris celui d'une autre agence. Modèle de l'agence ou partagé (`default`) seulement, 404 sinon. Le registre des tables sans filtre le classe désormais en données d'agence : le balayage d'isolation le couvre.
- **Filtres enregistrés** : un filtre privé se lisait par son id depuis toute l'agence → 404 hors de son auteur ; modifier ou supprimer celui d'un collègue → 403 (500 avant).
- **Tableaux Metabase intégrés** : la durée du lien signé était choisie par le client sans limite (un lien valable des années) → une heure au plus ; sans secret Metabase configuré, les liens étaient signés avec la clé d'exemple publique → 503 `METABASE_NOT_CONFIGURED`.

**Bugs corrigés :**
- **Notifications de mention et de commentaire** : créées dans l'organisation `default`, jamais visibles par l'agence. Elles vont désormais dans l'agence. Notification interne : lien vers un chemin de l'application seulement, dossier de l'agence obligatoire.
- **Test de connexion d'une intégration** : répondait « connexion configurée avec succès » sans rien appeler. WhatsApp : lecture réelle du numéro chez Meta ; e-mail et SMS : « NOT_VERIFIED » (aucun fournisseur interrogé ici).
- **Rapport personnalisé** (`POST /api/v1/reports/custom`) : renvoyait des chiffres tirés au hasard présentés comme un rapport → 501 `CUSTOM_REPORT_NOT_AVAILABLE` (aucun écran routé ne l'utilise).
- **Rapports programmés** : rapport d'une autre agence ou inconnu → 404 (500 avant).
- **Agence en lecture seule** : l'agent IA et l'ouverture d'un tableau Metabase (lectures faites en POST) répondaient 402 ; ils restent ouverts.

# Changelog — v0.44-tests-t4g-2026-12-08

**Lot T4, septième partie : intégrations et API** (webhooks sortants, domaines personnalisés, import de leads, modèles et diagnostics WhatsApp, SSL de la marque blanche).

**Failles corrigées (chacune reproduite d'abord par un test) :**
- **Webhooks sortants (SSRF)** : l'URL d'un webhook n'était contrôlée que sur son préfixe ; une agence pouvait faire appeler par le serveur son propre réseau (boucle locale, Elasticsearch, réseau privé, métadonnées du cloud) et en sonder les réponses par l'historique des livraisons. Les cibles internes sont refusées à la création (400) et revérifiées à chaque envoi (livraison en échec `WEBHOOK_TARGET_REFUSED`, aucun appel). Statut inconnu → 400 ; webhook inconnu ou d'une autre agence → 404 (avant : 204 sans rien faire).
- **Domaines personnalisés** : la table n'a pas de filtre d'agence et les routes par nom de domaine (lire, vérifier, supprimer) ne vérifiaient pas l'agence : n'importe quel administrateur lisait le code de vérification d'un autre ou supprimait son domaine. Domaine de l'agence obligatoire (404), nom validé et normalisé, doublon → 409.

**Bugs corrigés :**
- **Domaines personnalisés** : la vérification DNS répondait toujours oui et un faux certificat (ARN inventé) passait le domaine « actif ». La vérification lit désormais le vrai enregistrement TXT ; le domaine vérifié reste « ssl_pending » jusqu'à ce que la plateforme pose l'état du certificat (`PUT /api/v1/admin/white-label/{orgId}/ssl`). **Retiré par choix** : la fausse émission de certificat et son renouvellement `renewExpiringCertificates` (jamais appelé).
- **Import de leads** : les dossiers importés étaient écrits directement, sans état initial du workflow, sans historique, sans attribution ni indexation. Chaque ligne passe maintenant par la création ordinaire des dossiers. Fichier CSV illisible → 400 (500 avant) ; longueurs vérifiées par ligne.
- **SSL de la marque blanche** : état libre et dates effacées à chaque appel → états connus seulement (`pending`, `active`, `expired`, `failed`), dates d'émission et d'expiration acceptées.
- **Modèles WhatsApp** : traduction déjà existante → 409.

**Point ouvert :** les modèles WhatsApp sont soumis à Meta avec le compte WhatsApp Business de la plateforme (variables d'environnement), pas celui de l'agence ; sans ce compte, un identifiant « MOCK_SUBMISSION » est enregistré et le modèle paraît « en attente ».

# Changelog — v0.43-tests-t4f-2026-12-08

**Lot T4, sixième partie : routes de la plateforme** (configuration système, limites de débit, provisionnement d'agence, cache partagé) et mise en route d'une agence. Toutes les routes de plateforme étaient bien réservées à `SUPER_ADMIN` ; un test vérifie qu'un administrateur d'agence n'en atteint aucune.

**Bugs corrigés (chacun reproduit d'abord par un test) :**
- **Provisionnement d'agence** : un champ manquant ou mal typé, une demande en double ou une agence inconnue finissaient en erreur serveur (500) → 400, 409, 404. Relancer un provisionnement terminé recommençait tout (référentiels et données d'exemple en double) → 409 ; un provisionnement en échec peut toujours être relancé. Offre inconnue → 400.
- **Limites de débit** : créer une seconde limite pour la même agence → 500 (409 désormais) ; modifier ou supprimer celle d'une agence inconnue → 404 (400 avant) ; adresse IP illisible → 400.
- **Configuration système** : les réglages réseau, sécurité et performance pouvaient s'écrire par la route générique `PUT /{key}`, sans validation et avec la politique de mot de passe en clair (illisible ensuite) ; ils passent désormais par leurs routes.
- **Cache partagé injoignable** (Redis) : 503 « CACHE_UNAVAILABLE » au lieu d'une erreur serveur.
- **Mise en route** : une étape inconnue était enregistrée telle quelle → 400.

# Changelog — v0.42-tests-t4e-2026-12-08

**Lot T4, cinquième partie : workflows, préférences, coopératives, programmes neufs et modèle de conversion.** Paquet de cas complet sur chaque route d'écriture de ces familles.

**Failles et bugs corrigés (chacun reproduit d'abord par un test) :**
- **Référentiels de l'agence** (`/api/workflow-admin/referentials` : types de dossier, statuts, sources, motifs de perte et de gain) : n'importe quel agent pouvait les créer, renommer, supprimer, réimporter. Écriture réservée à l'administrateur, comme l'écran ; la lecture reste ouverte aux membres. Doublon → 409 ; modèle importé sans éléments ou élément sans code → 400 (500 avant).
- **Workflows personnalisés** : créer ou modifier une définition avec `isActive`/`isPublished` à `true` la rendait active sans validation de sa structure, et à côté d'un autre workflow actif du même type. Création et modification donnent toujours un brouillon ; publier et activer passent par leurs routes. Étapes hors d'ordre (activer un brouillon, modifier un publié, supprimer l'actif, versionner un brouillon) → 409 au lieu de 500. Supprimer une version dont une autre est issue échouait (clé étrangère) : la suivante se rattache au parent.
- **Modèles de workflow** : le second « semer les modèles » échouait toujours (500) : la vérification cherchait `SALE_STANDARD` dans la catégorie `SALE`. Copier un élément qui n'est pas un modèle → 404.
- **Langue et préférences par catégorie** (`/api/user-preferences/locale`, `/api/v1/user/preferences`) : enregistrer la langue échouait toujours (500) : l'utilisateur était lu dans `TenantContext.getUserId()`, que rien ne remplit. Il vient désormais du JWT validé quand rien n'a été posé (repli commun, profitable aussi aux préférences par catégorie). Ces deux routes restent ouvertes en lecture seule, comme les autres préférences. Modèle de tableau de bord inconnu → 400 ; configuration importée de mauvais type → 400 (500 avant).
- **Coopératives** : supprimer un projet effaçait ses lots en cascade, supprimer un membre effaçait tout son historique de versements. Refusé (409) tant qu'il en reste ; aucun écran ne proposait la suppression.
- **Programmes neufs** : réserver un lot déjà pris → 500 (409 désormais) ; une réservation se confirmait deux fois, après son expiration, ou par le chemin d'un autre lot (404). Une réservation non confirmée « expire après 7 jours » mais rien ne libérait le lot : il est libéré à la réservation suivante (réservation passée en annulée, compteur du programme rétabli).

**Point ouvert :** les anciennes routes `/api/ml/**` (prédiction, entraînement, retour arrière, tests A/B) demandent des autorités `SCOPE_*` que l'application ne délivre pas et aucun écran routé ne les appelle : elles sont fermées à tous, ce qu'un test fige. Les rouvrir ferait doublon avec le score de conversion (ADR 0006) et le retour arrière contournerait sa garde de qualité.

# Changelog — v0.41-tests-t4d-2026-12-08

**Lot T4, quatrième partie : le balayage d'isolation couvre les tables sans filtre d'agence.** `BaseEntity` ne fait que déclarer le filtre d'agence : il ne s'applique qu'aux entités qui portent elles-mêmes `@Filter(orgIdFilter)`. 42 entités n'en ont pas (bourse aux mandats, espace client, facturation, clés d'API, webhooks, exports, réglages…).
- **Inventaire** (`UnfilteredEntitiesInventoryBackendE2ETest`) : chaque entité sans filtre est déclarée dans `security/UnfilteredEntities` avec sa sorte (données d'agence lues avec contrôle, rattachée au dossier, entre deux organisations, espace client, plateforme, réglage par agence ou utilisateur, référentiel commun) et la protection qui remplace le filtre. Une nouvelle entité non déclarée fait échouer le test, une entrée périmée aussi.
- **Balayage** : une ligne marquée de l'agence A est insérée dans chacune de ces tables (hors référentiel commun), parents compris, colonnes lues dans le schéma. L'agence B appelle ensuite toutes les routes de lecture et d'écriture avec ces identifiants ; le contrôle d'écriture regarde aussi les tables sans colonne d'agence rattachées aux dossiers de A (`lead_activity`).

**Faille corrigée (reproduite d'abord par un test) :**
- **Consommation d'une clé d'API** (`GET /api/v1/developer/api-keys/{id}/usage`) : la route lisait la consommation par le seul identifiant de la clé ; n'importe quelle agence voyait les appels d'une autre (points d'accès, volumes). Clé de l'agence obligatoire, 404 sinon.

# Changelog — v0.40-tests-t4c-2026-12-08

**Lot T4, troisième partie : opérations de plateforme et routes sans contrôle d'accès.** Relevé des routes d'écriture sans test et de leurs règles d'accès ; il reste 90 routes d'écriture sans test sur 338.

**Failles corrigées (chacune reproduite d'abord par un test) :**
- **Réplication entre régions** (`POST /api/region/replication/setup-subscription`) : ouverte à tout utilisateur connecté, et ses deux paramètres entraient tels quels dans du SQL exécuté sur la base (injection SQL, abonnement de la base à un serveur choisi). Réservée à la plateforme ; région et chaîne de connexion validées.
- **Export complet des données d'une agence** (`/api/v1/data-export`) : tout membre pouvait le demander, et l'identifiant suffisait à une autre agence pour lire et télécharger l'export (la table n'a pas de filtre d'agence). Administrateur de l'agence seulement, chaque lecture vérifie l'agence.
- **Webhooks sortants** : l'événement de test de l'API publique partait aux abonnements de toutes les agences, signé avec leur secret ; les événements de dossier auraient fait de même une fois branchés. Une livraison vise désormais une seule agence, et rien ne part sans agence.
- **Édition à plusieurs** : une agence diffusait une « valeur résolue » (sous le nom de son choix) aux écrans ouverts sur un dossier d'une autre, et lisait qui le consultait. Dossier de l'agence obligatoire, auteur = utilisateur connecté.
- **Rapports programmés `/api/v1/report-schedules`** : maquette en mémoire commune à toutes les agences (plannings et destinataires visibles et modifiables par les autres ; « exécuter » n'envoyait rien). Aucun écran ne l'utilisait (l'écran passe par `/api/v1/scheduled-reports`) : retirée avec son service frontend inutilisé.
- Vider tout le cache partagé : réservé à la plateforme. Mesures de latence : régions de la configuration seulement (une boucle de noms inventés faisait grossir la mémoire).

# Changelog — v0.39-tests-t4b-2026-12-08

**Lot T4, seconde partie : documents, signature électronique, tâches et activités.** Il reste 102 routes d'écriture sans test sur 344. L'inventaire lit maintenant les constantes de chemin des tests, d'où quelques routes déjà testées qui en sortent.

**Failles et bugs corrigés (chacun reproduit d'abord par un test) :**
- **Signature électronique, retour DocuSign** : la route exigeait une connexion, donc DocuSign ne pouvait pas l'appeler (les statuts ne bougeaient jamais), et un agent pouvait y déclarer « signé » un contrat que personne n'avait signé. Nouveau webhook `/api/v1/webhooks/docusign` : signature HMAC obligatoire (`DOCUSIGN_CONNECT_HMAC_KEY`, rien d'accepté sans elle), agence prise sur l'enveloppe. Demande de signature : modèle d'une autre agence refusé ; DocuSign non configuré → message clair (503) au lieu d'une erreur serveur.
- **Activités de score d'un lead** (`/api/dossiers/{id}/activities`) : n'importe quelle agence lisait les activités de n'importe quel dossier (la table n'a pas de colonne d'agence) ; impact de score libre (+1000 accepté). Lecture par le dossier de l'agence, impact borné à ±100, score maintenu entre 0 et 100, route réservée aux membres d'agence.
- **Activités du dossier** : un collègue réécrivait ou supprimait la note ou l'appel noté d'un autre. Réservé à l'auteur, au manager et à l'administrateur ; le menu n'apparaît plus sur les notes des autres.
- **Tâches** : une tâche se rattachait au dossier d'une autre agence (relevé aussi par l'invariant `tache-meme-agence`) ; terminer une tâche déjà terminée donnait une erreur serveur (409 désormais).
- **Circuits de validation des documents** : créer un circuit depuis un modèle échouait toujours (clé étrangère vers la mauvaise table, `contract_template` au lieu de `workflow_template` ; migration V183) ; champ manquant, modèle inconnu ou action rejouée → erreur serveur (400/404/409 désormais) ; une « décision » pouvait valoir `PENDING` ; l'approbation groupée taisait les refus (elle dit maintenant ce qu'elle a décidé et refusé) ; un identifiant envoyé à la création d'un modèle faisait réécrire un modèle existant ; versions : toute erreur devenait 500.

# Changelog — v0.38-tests-t4a-2026-12-08

**Lot T4, première partie : routes d'écriture des mandats, de la clôture et des messages, avec le paquet de cas complet** (rôle autorisé puis relecture, rôle refusé, autre agence, lecture seule, module coupé, données invalides, action rejouée).
- Mandats : annulation d'une demande par le propriétaire (propositions en cours déclinées), proposition retenue, proposition retirée par l'agence (auteur ou manager, jamais un collègue ni une autre agence), publication de l'indice de performance aux propriétaires, retrait de l'annonce par le propriétaire (en modération ou publiée). Aucun défaut trouvé.
- Clôture : pose de la liste et enregistrement du brouillon de compromis, autres agences, lecture seule, module coupé, date illisible.

**Failles et bugs corrigés :**
- **Ancienne route WhatsApp Twilio** (`POST /api/webhooks/whatsapp`) : un utilisateur connecté de n'importe quelle agence créait un dossier dans une autre agence (sans statut ni historique) et faisait envoyer, depuis le numéro de la plateforme, une réponse de l'IA à n'importe quel numéro. Twilio ne pouvait de toute façon pas l'appeler (connexion exigée). Retirée avec son service.
- **Webhooks e-mail et SMS** (`/api/webhooks/email|sms/**`) : signature facultative, agence prise dans l'URL, contenu (adresses, numéros) écrit en entier dans les journaux, et aucun effet. Retirés ; un retour d'état signé reste à construire.
- **Message sortant par l'API** : sans dossier, aucun accord n'était vérifié (envoi à n'importe quel numéro) ; avec un dossier, le destinataire était libre (l'accord d'un client servait pour un autre). Le destinataire doit être un contact du dossier.
- **Réponse au rappel de rendez-vous** : le rappel invite le client à répondre OUI / ANNULER / REPORTER, mais sa réponse WhatsApp n'arrivait jamais au traitement ; elle y arrive désormais (et sans réponse de prospection en plus). Deux défauts cachés derrière : l'activité de conversation partait sans agence (échec, session en erreur), et la base refusait les statuts de rendez-vous « confirmé » et « reporté » (contrainte de V4 ; migration V182).
- Routes `/api/conversations/**` retirées : aucun écran ne les appelait, et elles permettaient de fabriquer la réponse d'un client.
- Outils de test : `AgencyStates.active` et `moduleOn` pour rétablir une agence après un cas « lecture seule » ou « module coupé ».

# Changelog — v0.37-tests-t3-2026-12-07

**Lot T3 de la stratégie de tests : 10 parcours Playwright de bout en bout.** Chaque parcours se connecte avec un compte de démo, agit à l'écran, confirme l'état par l'API et passe axe (WCAG 2.1 AA) en clair et en sombre (`frontend/e2e/parcours`, `playwright.parcours.config.ts`) :
1. agent : nouveau lead → appel noté → qualification → rendez-vous → gagné ; 2. agent : perdu avec raison, puis le manager le voit dans *Gagnés et perdus* ; 3. manager : attribution groupée, puis « chaque agent ne voit que ses dossiers » ; 4. agent : annonce créée, photos, publiée, acheteurs compatibles ; 5. visiteur : réservation de visite sur le portail, lead et rendez-vous côté agence ; 6. propriétaire : demande, proposition d'agence, acceptation signée par code, mandat et dossier côté agence ; 7. agent : compromis signé → conditions suspensives → brouillon de compromis dans les documents ; 8. admin d'une agence neuve : essai → offre → facture par virement → virement marqué reçu par la plateforme ; 9. agence en lecture seule ; 10. agent sur téléphone (390 px).
- **CI** : le workflow *Frontend E2E Tests* lance les parcours (backend H2 avec la démo, service brain, Chromium à chaque PR, Firefox et WebKit la nuit) ; il ne pouvait plus tourner (`../mvnw` absent, Node 18, 8 minutes). Le pipeline principal ne lançait aucun test sur un push sur master (fichiers changés comparés à master lui-même) : comparaison avec le commit précédent.
- Le profil `e2e-h2-mock` démarre enfin : administration Keycloak par défaut, migrations Flyway jouées (Spring Boot 4 ne les lance plus sans son module), schéma laissé à Flyway, JSON des graines e2e réellement en JSON, pas de limite de débit, RIB fictif pour proposer le virement.

**Bugs trouvés par les parcours et corrigés :**
- Dossiers : « Ouvrir le dossier existant » menait à `/dossiers/undefined` ; le dossier créé ne s'ouvrait pas ; l'historique de statut prenait l'auteur dans le corps de la requête (ou n'en avait pas) au lieu de la connexion ; une perte de lead ou de mandat ne demandait jamais la raison ; un dossier absent ou d'un collègue affichait « Dossier #null » au lieu d'un état vide.
- Attribution groupée : la route existait sans écran ; ajoutée à la liste des dossiers pour managers et administrateur.
- Annonces : « Publier l'annonce » du formulaire créait un brouillon et revenait à la liste ; compteurs par statut calculés sur la seule page affichée ; panneau de publication non rafraîchi après l'ajout de photos.
- Rapprochement (brain) : une catégorie en code (`APARTMENT`) ne correspondait jamais au libellé (« Appartement ») : aucun acheteur compatible.
- Bourse aux mandats : depuis le lot T2, le bien du propriétaire était filtré pour l'agence (proposition impossible).
- Abonnement : « 15 jours restants » pour un essai finissant dans 14 jours (heures arrondies au jour supérieur).
- Lecture seule : une action refusée affichait deux messages (avis général et erreur de l'écran), et « Voir l'abonnement » à un agent qui n'y a pas accès. Un seul avis, selon le rôle.
- Mobile : le menu fermé restait atteignable au clavier (liens invisibles) ; toucher une carte de dossier ouvrait un menu au lieu du dossier ; « Appeler » n'appelait pas (simple message) ; « Archiver » et le glissement vers la gauche passaient le dossier en « Perdu » sans raison ; « Supprimer » proposé à tous (réservé à l'administrateur, comme l'API).
- Agenda : fond blanc en thème sombre (titre illisible).
- Adresse d'API inconnue : 404 au lieu de 500.
- Accessibilité (design system) : fenêtres sans nom ; en-tête et pied de fenêtre lus comme bannière et pied de page ; groupes de boutons radio non annoncés ; description d'une case à cocher lue dans son nom ; 28 boutons icônes sans nom ; `<main>` imbriqués ; barre de progression sans nom ; interrupteurs de rappel tous nommés pareil (et « Rappels au acquéreur ») ; cartes mobiles « bouton » contenant des boutons ; icônes de l'agenda sans nom ; contrastes en thème sombre (bandeau du mandat).

- Portail en thème sombre : puce de filtre active (recherche) et bouton de connexion en blanc codé en dur, illisibles (2,7:1).

**Anciennes specs Playwright retirées** : lancées une dernière fois, 11 succès sur les 49 premiers tests ; le reste échouait sur l'ancienne interface, et 15 fichiers réussissaient grâce à des branches `if (await …)` quand l'élément n'existait plus. Seule l'accessibilité du portail est gardée (`parcours/00`). `playwright.config.ts` pointe sur les parcours ; configurations Keycloak, PostgreSQL et « fast » retirées (`frontend/e2e/README.md`).

# Changelog — v0.36-espace-client-2026-12-05

**Portail client terminé : l'espace client.** L'agent envoie au client, depuis le nouvel onglet « Espace client » du dossier, un lien personnel (WhatsApp, e-mail ou lien à copier) ; le client ouvre `/espace-client/<lien>` sans compte.
- **Côté client** : où en est le dossier (étapes tirées du workflow du type de dossier, phrase claire selon le statut), prochains rendez-vous, ce qui s'est passé (activités « visibles du client »), son conseiller (appel, WhatsApp, e-mail) et l'agence (logo, coordonnées) ; messages avec le conseiller ; documents partagés (téléchargement) ; demande de rendez-vous ; biens recommandés par le rapprochement de l'agence (annonces publiées), avec « Ça m'intéresse / Pas pour moi » ; avis sur l'accompagnement ; accords de contact par canal (suivi du dossier, nouveaux biens), avec preuve (date, IP, navigateur).
- **Côté agence** : envoyer, renvoyer (l'ancien lien cesse de marcher) ou retirer l'accès ; voir la dernière visite ; répondre aux messages (le client est prévenu, une fois tant qu'il n'a pas lu) ; accepter une demande de rendez-vous (le rendez-vous est créé, la tâche close, le client prévenu) ou la refuser avec un mot ; demander un avis et lire les notes. Dans l'onglet Documents, « Visible par le client » sur chaque document.
- Le message au client part par WhatsApp (modèles Meta `client_space_invite` et `client_space_update`, à faire approuver) si l'agence a configuré son numéro, sinon par e-mail aux couleurs de l'agence ; jamais sans l'accord « suivi du dossier ».
- **Remplace l'ancien portail** (`/api/customer-portal`, `/customer-portal`), qui ne fonctionnait pas : lien envoyé vers une mauvaise adresse, jeton JWT gardé en clair et valable 24 h, documents devinés par catégorie, faux chiffrement dans le navigateur avec une clé écrite dans le code. Désormais : jeton aléatoire de 256 bits dont la base ne garde que le condensé (et une copie chiffrée pour renvoyer le lien), valable 90 jours (`CUSTOMER_PORTAL_LINK_DAYS`), révocable ; messages chiffrés en base (Jasypt) ; jeton passé dans l'en-tête `X-Client-Token`. Les anciens liens sont clos par la migration V181.
- Garde-fous : tout est borné au dossier et à l'agence du lien ; 30 messages par jour, 3 demandes de rendez-vous en attente ; prévenir le client sans accord n'annule plus l'action de l'agent (l'envoi refusé marquait la transaction à annuler).
- Tests : `ClientSpaceBackendE2ETest` (12 cas : lien, expiration, accord, messages chiffrés, demandes, documents, recommandations, avis, accords, droits et autres agences), `ClientSpaceCommitBackendE2ETest` (requêtes réellement validées), deux invariants de données (`espace-client-meme-agence`, `espace-client-demande-acceptee`), specs des deux écrans.
- Accessibilité : le fil de messages (espace propriétaire, prospect, espace client) n'avait plus de liste valide pour les lecteurs d'écran ; boutons icônes de la liste des documents nommés.

# Changelog — v0.35-tests-t2b-2026-12-05

**Lot T2, suite : fiches d'action et failles corrigées.**
- **Requêtes SQL personnalisées** (`/api/v1/custom-queries`) : un administrateur d'agence pouvait écrire du SQL libre, l'approuver lui-même et l'exécuter, donc lire toute la base, toutes agences comprises (le SQL natif échappe au filtre d'agence). Réservé à la plateforme ; paramètres liés par le pilote (une apostrophe n'injecte plus de SQL) ; requêtes d'une seule colonne réparées ; agence réelle au lieu de « default ».
- **Identité usurpable** : commentaires, approbations de documents et signature électronique prenaient l'utilisateur dans l'en-tête `X-User-Id`, que le client choisit (approuver à la place de l'approbateur désigné). `AuthenticatedUserHeaderFilter` le remplace par l'utilisateur du jeton.
- **Clés d'API** (`/api/v1/developer`) : tout membre créait une clé d'accès à toutes les données de l'agence et choisissait le niveau « ENTERPRISE » ; la route ne fonctionnait pas avec une connexion normale. Réservé à l'administrateur, niveau gratuit sauf décision de la plateforme, agence lue dans la connexion.
- **Statistiques Metabase** : le client choisissait le paramètre d'agence signé dans l'URL intégrée ; il est imposé par le serveur. Analyses et rapports programmés n'utilisent plus l'agence « default ».
- **Statut des modèles WhatsApp** : la route « webhook » de statut (connexion requise, sans signature) laissait tout membre déclarer un modèle approuvé ; réservée à la plateforme en attendant de brancher ces événements sur le webhook signé.
- Rapports programmés : managers et administrateur. Référentiels (raisons de perte…) : écriture par l'administrateur, éléments Atlas non modifiables (400 en français). Workflow documentaire : membres de l'agence seulement.
- Fiches : requêtes SQL, identité, clés d'API, référentiels, statut des modèles WhatsApp.

# Changelog — v0.34-tests-t2-2026-12-04

**Lot T2 de la stratégie de tests (première partie) : isolation entre agences et fiches d'action.**
- **Balayage d'isolation** (`TenantIsolationSweepBackendE2ETest`, routes lues dans Spring) : chaque route `GET` appelée par une autre agence avec les identifiants d'objets marqués de l'agence A (aucune réponse ne doit contenir la marque) ; chaque route d'écriture jouée par l'agence B sans que les données de A changent ; routes à `{orgId}` refusées à une autre agence ; `/api/v1/admin/**` fermé aux administrateurs d'agence ; propriétaire particulier limité à son espace.
- **Fiches d'action** : score des leads, modèles WhatsApp, réglages d'agence et préférences utilisateur (rôle autorisé et relecture, données invalides, rôle refusé, autre agence, lecture seule). `support/AgencyStates` prépare une agence en lecture seule ou un module coupé.

**Failles et bugs corrigés :**
- **Chargement par identifiant hors agence** : le filtre d'agence ne s'appliquait pas à `findById` (lecture des notifications d'une autre agence, calcul de score et réglage du score sur les données d'une autre agence). Le filtre `orgIdFilter` s'applique maintenant aussi aux chargements par clé (`applyToLoadByKey`), pour toutes les entités.
- **Réglages d'agence** (`/api/v1/organization-settings/{orgId}`) : un administrateur lisait et modifiait les réglages et quotas de n'importe quelle agence, et pouvait relever ses propres quotas. L'agence du chemin doit être celle de la requête ; réglages complets et quotas réservés à la plateforme.
- **Administration de la plateforme ouverte aux agences** : limites de débit de toutes les agences et diagnostic WhatsApp réservés à `SUPER_ADMIN`.
- **Préférences** : un agent lisait ou modifiait celles d'un collègue ; seules les siennes (ou l'administrateur).
- **Score des leads** : aucune restriction de rôle sur la configuration ; réservée à l'administrateur, données validées (nom, seuil 0–100).
- **Modèles WhatsApp** : un brouillon ou un modèle refusé pouvait être activé ; sans identifiants Meta, le relevé de statut déclarait le modèle « approuvé » (et lui donnait un faux identifiant Meta) ; le texte d'un modèle approuvé se modifiait sur place ; l'agence pouvait saisir elle-même la décision de Meta. Activation réservée aux modèles approuvés, statut inchangé sans Meta, texte figé hors brouillon (nouvelle version), décision manuelle réservée à la plateforme ; messages d'erreur en français et 400 au lieu de 500.
- Paramètre de requête obligatoire absent : 400 au lieu de 500.

# Changelog — v0.33-tests-t1-2026-12-04

**Lot T1 de la stratégie de tests : transitions de statut et cohérence des données.**
- **Matrice des transitions** (`TransitionMatrixBackendE2ETest`, 560 cas générés depuis `DossierWorkflowCatalog`) : chaque paire d'états de chaque type de dossier passe par `PATCH /status` (acceptée avec historique et statut projeté, ou refusée sans rien écrire), avec les exigences (rendez-vous, raison de perte) et les rôles ; `GET /transitions` comparé au catalogue pour agent, manager et admin.
- **Contrôles de cohérence** (`DataInvariants`, 9 règles) lancés après chaque test E2E : historique, issue des dossiers clos, conditions suspensives, rendez-vous et tâches de la même agence, créneaux de visite, montants des factures, statut conforme au workflow. `@SkipDataInvariants("raison")` pour un test qui casse une donnée exprès.
- **Effets après commit** (`TransitionEffectsBackendE2ETest`) : issue enregistrée à la clôture, conditions suspensives au compromis signé — jamais testés par l'API jusqu'ici (les autres tests sont annulés avant commit).
- `asUser(org, sub, rôles)` dans `BaseBackendE2ETest` : droits calculés comme en production (un manager reçoit `ROLE_PRO`), contrairement à `jwtAs`.
- `scripts/tests/untested_routes.py` : routes d'écriture sans test (196 sur 345), publiées dans le résumé de la CI ; la CI échoue si une nouvelle route arrive sans test.

**Bugs trouvés et corrigés :**
- « Visite faite » (mandats) exigeait un rendez-vous effectué sans l'annoncer : l'action était proposée puis refusée avec un message en anglais. L'exigence est maintenant déclarée dans le catalogue (`completedAppointment`), annoncée par `GET /transitions` et affichée sous le bouton.
- L'historique de création d'une démo B2B ou d'un dossier de mandat enregistrait `CRM_NEW` au lieu de `B2B_NEW` / `CRM_MANDATE_PENDING` (parcours et suggestions faussés).
- Qualification automatique et signature électronique écrivaient des statuts du pipeline des leads sur des démos B2B et des mandats : elles suivent désormais le workflow du type de dossier.
- Visite réservée en ligne puis annulée par l'agence : le créneau restait bloqué (toute nouvelle réservation échouait en « créneau pris ») et le visiteur restait compté comme ayant une visite. L'annulation ou la suppression du rendez-vous annule la réservation et libère le créneau.
- Durée des rendez-vous effectués mal mesurée dans les métriques (secondes de la minute au lieu de la durée).

# Changelog — v0.32-navigation-2026-12-04

**Menu de l'espace Pro réorganisé autour du travail de l'agence.** Une seule définition (`layout/navigation.ts`) pour la barre latérale, le tiroir mobile et la palette de commandes (Ctrl+K) : mêmes libellés, mêmes icônes, mêmes droits partout.
- **Groupes** : *Accueil* ; *Activité* (Relances et visites, Agenda, Tâches) ; *Immobilier* (Dossiers, Annonces, Bourse aux mandats, Coop habitat si actif) ; *Pilotage* (Rapports, Parcours des dossiers, Dossiers gagnés et perdus — managers et administrateur, selon les modules) ; *Administration* (Règles et modèles, Suivi des envois — administrateur) ; *Plateforme* (Annonces à vérifier, Zones de la bourse, Abonnements — équipe Atlas) ; *Commercial Atlasia* (Demandes de démo, s'il y en a) ; *Paramètres*. Menu replié : un trait sépare les groupes, le nombre passe en pastille sur l'icône.
- **Mêmes noms partout** : menu, infobulle, nom accessible, palette et titre de la page (Tableau de bord → *Accueil*, Relances → *Relances et visites*, Calendrier → *Agenda*, Observabilité → *Suivi des envois*, Workflows → *Règles et modèles*, Démos B2B → *Demandes de démo*…). Les anciennes adresses redirigent toujours.
- **Badges** : dossiers en attente, et *Relances et visites* = clients qui attendent une réponse + visites à planifier (vos dossiers), annoncés dans le nom du lien (« Dossiers, 3 en attente »).
- **Mobile** : « Plus » ouvre le menu complet (il menait à une adresse inexistante qui renvoyait au portail). Les boutons flottants (assistant, guides) passent au-dessus de la barre du bas au lieu de couvrir « Plus », et sous le tiroir quand il est ouvert.
- **Droits** : *Suivi des envois* et *Règles et modèles* réservés à l'administrateur, *Rapports* aux managers et à l'administrateur (écran et menu). API : `GET /api/v1/reports/observability/metrics[/export]` réservé aux administrateurs ; le paramètre `orgId` des rapports ne permet plus de lire une autre agence (403, sauf équipe Atlas). **Correction** : la courbe des échecs du suivi des envois plantait sous H2 (`DATE()` remplacé par `CAST(… AS LocalDate)`).

# Changelog — v0.31-abonnement-2026-12-03

**Paramètres, lot 5 : abonnement et facturation** (*Paramètres → Agence → Abonnement*). Offre par paliers, toutes fonctions comprises : **Essentiel 690**, **Agence 1 290**, **Réseau 2 490** MAD HT par mois (3, 10, 30 utilisateurs), utilisateur en plus 99 MAD HT, −20 % à l'année, TVA 20 %.
- **Essai de 14 jours** pour chaque agence ; les agences déjà inscrites commencent le leur à la mise en service (jamais rétroactif). Les agences de démonstration (`DEMO-`) ont l'accès offert.
- **Paiement par virement** : une facture en MAD (numérotation continue `ATL-2026-00001`, TVA, montant en lettres, ICE du client) avec le RIB d'Atlas et le numéro de facture comme motif ; l'équipe Atlas marque le virement reçu dans *Abonnements* (plateforme). Les factures de renouvellement partent 10 jours avant l'échéance.
- **Paiement par carte** : page Stripe Checkout (MAD, TTC), prélèvement à la fin de l'essai ou de la période déjà payée ; événements Stripe **signés** (`/api/v1/webhooks/stripe`, signature vérifiée, rejeu refusé), factures Atlas créées à chaque prélèvement.
- **Après l'échéance** : 7 jours de grâce avec bandeau, puis **lecture seule** (402) : données visibles, annonces en ligne, demandes des clients reçues ; créer et modifier reprend dès le paiement. Résiliation à la fin de la période, annulable.
- Avis aux administrateurs et managers (notification et e-mail) : fin d'essai dans 3 jours, paiement attendu, lecture seule, facture émise, virement reçu, carte refusée. Bandeau dans l'espace Pro.
- Le nombre de membres est limité aux utilisateurs de l'abonnement (invitation refusée au-delà).
- Plateforme : *Abonnements* (super administrateur) liste toutes les agences, les virements à rapprocher, et permet d'offrir l'accès.
- Page *Tarifs* alignée sur l'offre ; retirées : les options payantes et la « facturation au prorata » qui n'existaient pas. Contraste AA en thème sombre du bandeau des pages vitrine, des boutons marine et du badge des tarifs.
- Retiré : l'ancienne facturation Stripe fictive (`/api/v1/billing/webhook` non signé, identifiants `cus_mock_…`, prix en dollars).
- **Production** : renseigner `ATLAS_BILLING_SELLER_*` (raison sociale, adresse, ICE, RC, IF), `ATLAS_BILLING_BANK_*` (titulaire, banque, RIB, SWIFT), `STRIPE_SECRET_KEY` et `STRIPE_WEBHOOK_SECRET`. Sans RIB, le virement n'est pas proposé ; sans clé Stripe, la carte non plus.
- API `GET /api/v1/billing/status|subscription|invoices|invoices/{id}`, `POST /api/v1/billing/subscription`, `…/cancel`, `…/resume` ; `GET /api/v1/admin/billing`, `POST /api/v1/admin/billing/invoices/{id}/paid`, `PUT /api/v1/admin/billing/agencies/{orgId}/complimentary`. Migration `V180` : `agency_subscription`, `agency_invoice`, `agency_invoice_counter`.

# Changelog — v0.30-marque-agence-2026-12-03

**Paramètres, lot 4 : la marque de l'agence côté clients.** Le nom, le logo et les coordonnées saisis dans *Paramètres → Informations* apparaissent partout où un client voit l'agence. Les couleurs restent celles d'Atlas : seul le logo change.
- **Fiche annonce du portail** : carte « Proposé par » avec le logo, le nom, l'adresse, le badge « Agence vérifiée », le téléphone (lien d'appel), le site et un lien vers toutes ses annonces. Les annonces de particuliers ne changent pas.
- **Page publique de l'agence** (`/agences/<nom>-<clé>`) : logo, présentation, activité, secteurs, langues, note des avis vérifiés, boutons Appeler / e-mail / site, et toutes ses annonces publiées (« Afficher plus »). Seule la clé, tirée au hasard, compte : renommer l'agence ne casse aucun lien (l'adresse se met à jour) et l'identifiant interne n'est jamais exposé. Traduite en arabe.
- **E-mails aux clients** (accusé de réception, confirmation de visite, rappel avant signature, rappels de rendez-vous) : logo en tête, coordonnées et lien vers la page de l'agence en pied, version texte signée. **Correction** : le fournisseur d'e-mails par agence n'envoyait que l'objet de ces messages, sans leur texte.
- **Documents imprimables** : le projet de compromis porte l'en-tête de l'agence ; nouvelle **fiche annonce imprimable** (*Annonce → Imprimer la fiche* : logo, coordonnées, photos, prix, caractéristiques, description), à enregistrer en PDF depuis la fenêtre d'impression.
- *Informations* dit où ces données apparaissent et donne le lien « Voir la page publique ». Renommer l'agence renomme aussi son profil de la bourse aux mandats (et inversement) : un seul nom partout.
- Accessibilité : en thème sombre, les boutons cuivre du portail et le badge « Vente » passent l'encre sombre (contraste 2,7:1 → conforme AA).
- API `GET /api/v1/portal/agences/{nom-clé}`, `GET /api/v1/portal/agences/{clé}/logo`, filtre `agency=` de `GET /api/v1/portal/annonces`, `GET /api/v1/annonces/{id}/fiche`. Migration `V179` : clé publique `organization.public_key` (attribuée au démarrage aux organisations existantes).

# Changelog — v0.29-whatsapp-config-2026-12-03

**Paramètres, lot 3 bis : l'agence relie elle-même son compte WhatsApp Business** (*Paramètres → Intégrations → WhatsApp Business*, administrateur seulement).
- L'administrateur saisit l'identifiant du numéro, celui du compte WhatsApp Business, le jeton d'accès permanent et la clé secrète de l'application Meta. Atlas **vérifie le numéro auprès de Meta avant d'enregistrer** : un jeton refusé ou un mauvais identifiant n'est jamais enregistré, et la raison de Meta s'affiche sous le formulaire (jeton invalide ou expiré, numéro introuvable, droits manquants).
- **Secrets** : chiffrés en base (Jasypt) et jamais renvoyés au navigateur ; les champs secrets restent vides ensuite (« laissez vide pour garder »), sans remplissage automatique du navigateur. Ni le jeton ni la réponse de Meta ne sont journalisés.
- **Correction** : avant ce lot, les colonnes `*_encrypted` de `whatsapp_provider_config` contenaient les secrets **en clair**. Ils sont chiffrés au démarrage (une seule fois, sans toucher aux valeurs déjà chiffrées).
- **Webhook** : Atlas génère un jeton de vérification propre à l'agence et affiche l'URL de rappel, à coller dans Meta, avec boutons de copie. Meta peut s'abonner avec ce jeton (ou avec celui de la plateforme, toujours accepté) ; une connexion suspendue ne s'abonne plus.
- Tester la connexion, suspendre ou réactiver, supprimer (avec confirmation). Un même numéro ne peut être relié qu'à une seule agence. La carte WhatsApp des intégrations affiche le numéro confirmé par Meta.
- Les erreurs des écrans de profil, d'agence et d'intégrations ne s'affichent plus deux fois (message de l'écran et notification générale).
- **Production** : définir `JASYPT_ENCRYPTOR_PASSWORD` (`infra/.env`, transmis par `docker-compose.yml`) **avant** le premier enregistrement d'une agence, puis ne plus la changer. Sans elle, une clé de développement est utilisée et un avertissement apparaît au démarrage.
- API `GET`/`PUT`/`DELETE /api/v1/integrations/whatsapp/config`, `POST …/test`, `PUT …/enabled`. Migration `V178` : numéro confirmé par Meta (affichage, nom vérifié, qualité, date du contrôle).

# Changelog — v0.28-integrations-2026-12-03

**Paramètres, lot 3 : intégrations réelles** (*Paramètres → Plateforme → Intégrations*). Un état n'est affiché que s'il est vérifié.
- **WhatsApp Business** (administrateur, manager) : « Connecté » seulement si la configuration de l'agence existe et est active ; « Envois en échec » quand les échecs égalent ou dépassent les envois réussis sur 7 jours. Numéro masqué, messages envoyés et en échec sur 7 jours, dernier message reçu, et statut chez Meta des trois modèles utilisés par Atlas (accusé de réception, confirmation de visite, rappel avant signature). La configuration reste faite par l'équipe Atlas.
- **Mubawab et Avito** : chaque agence crée une adresse privée de flux XML de ses annonces publiées, à donner au portail (`/api/v1/portal/feeds/<jeton>.xml`, lue sans connexion). Statut « Actif » seulement si le portail l'a lue dans les 48 dernières heures, sinon « En attente de lecture » ou « Plus lu depuis 48 h ». Copier, remplacer l'adresse (l'ancienne cesse aussitôt) ou arrêter la diffusion, avec confirmation. Les agents voient l'état, pas l'adresse. Le flux reprend aussi les photos importées dans Atlas (jusqu'ici, seules les photos par lien externe partaient).
- **Mon agenda** (chaque membre) : adresse iCal privée de ses rendez-vous (30 jours passés, 180 à venir ; heures du Maroc converties en UTC ; rendez-vous annulés marqués comme tels ; lien vers le dossier), à laquelle Google Agenda, Outlook ou Apple Calendrier s'abonnent.
- Retiré : la fausse synchronisation Google/Outlook côté serveur (`/api/v1/calendar-sync`, réponses figées, jeton iCal « example-token-123 »), que rien n'appelait. L'export ponctuel `.ics` du calendrier reste.
- Accessibilité : le jeton `--ds-text-faint` du thème sombre passe de 2,5:1 à 5,0:1 (compteur de caractères et textes discrets de toute l'application).
- API `GET /api/v1/integrations`, `POST` et `DELETE /api/v1/integrations/{mubawab|avito|ical}/feed`. Migration `V177` : table `integration_feed`.

# Changelog — v0.27-profil-agence-2026-12-03

**Paramètres, lot 2 : profil et agence modifiables.**
- *Profil* : chaque membre renseigne son téléphone professionnel (celui qu'il donne aux clients), une présentation de 600 caractères au plus et une photo (JPEG, PNG ou WebP, 5 Mo au plus, contenu vérifié). Nom, prénom et e-mail restent ceux du compte de connexion Keycloak : ils s'y modifient, avec vérification de l'e-mail.
- *Informations* : l'administrateur et les managers modifient le nom de l'agence, son adresse, sa ville, son téléphone, son e-mail de contact, son site (« agence.ma » devient « https://agence.ma ») et son logo. Le nom est le même que celui du profil public de la bourse aux mandats.
- *Équipe* : colonne « Dossiers en cours » (dossiers ni gagnés ni perdus assignés à chaque membre) et photos des membres.
- API : `PUT /api/v1/me`, `GET`/`PUT`/`DELETE /api/v1/me/photo` ; `GET`/`PUT /api/v1/agency/identity`, `GET`/`PUT`/`DELETE /api/v1/agency/identity/logo` ; `GET /api/v1/agency/members/summary` et `/api/v1/agency/members/{userId}/photo` (administrateur, manager). Images rangées par le stockage de fichiers existant (local ou S3), servies sans cache.
- Migration `V176` : table `user_profile` (un profil par membre et par agence) et colonnes de coordonnées et de logo sur `organization`.

# Changelog — v0.26-parametres-2026-12-03

**Paramètres de l'espace Pro (lot 1 de la maquette « Paramètres de l'agence »).** Une page `/pro/parametres` regroupe ce qui était dispersé, avec un menu de rubriques à gauche et une route par rubrique.
- *Compte*, pour tous : **Profil** (nom, prénom, e-mail, téléphone, rôle et agence, en lecture ; lien vers la console du compte Keycloak en connexion réelle), **Préférences** (langue, affichage, thème, formats, raccourcis), **Notifications**, **Sécurité** (console du compte pour le mot de passe, la double authentification et les appareils ; déconnexion).
- *Agence*, pour l'administrateur et les managers : **Informations** (nom, statut de vérification, RC et ICE déposés, profil public de la bourse aux mandats avec ses zones regroupées par ville ; parcours de vérification tant que l'agence n'est pas vérifiée) et **Équipe** (la page Équipe, sans changement de fonction).
- Anciennes adresses redirigées : `/pro/settings` et `/settings` vers *Préférences*, `/pro/team` et `/team` vers *Équipe*. Le menu latéral remplace « Équipe » par « Paramètres » (ouvert à tous) ; le menu du compte affiche le vrai nom et l'e-mail (il montrait « user@example.com ») et mène au profil et aux paramètres.
- Retirés de l'écran : les interrupteurs « Intégrations » (calendrier, e-mail) qui ne connectaient rien et l'onglet « Système » vide. Les vraies intégrations arrivent au lot 3.
- Ajouts : fuseau `Africa/Casablanca` et devise dirham (DH) dans les formats ; la page s'adapte au mobile (cartes et boutons ne débordent plus).
- API `GET /api/v1/me` (membres d'agence ; refusé au propriétaire particulier) : compte connecté et son agence. Pas de migration.
- Accessibilité : interrupteurs nommés pour les lecteurs d'écran (`ds-switch` accepte `ariaLabel`) ; initiales des avatars éclaircies en thème sombre (2,45:1 avant, la règle ne s'appliquait pas).

# Changelog — v0.25-appels-cascade-2026-12-03

**Appels notés.** Le faux appel VoIP (statut « en cours » simulé, clé API gardée dans le navigateur) est retiré.
- Fiche dossier, carte *Appels* : « Appeler » ouvre le téléphone de l'agent (lien `tel:`), « WhatsApp » ouvre la conversation, et la fiche d'appel s'ouvre aussitôt. L'action rapide « Appeler le client » fait de même.
- Fiche d'appel : issue (joint, pas de réponse, messagerie, occupé, mauvais numéro), sens (sortant ou reçu), canal (téléphone ou WhatsApp), heure, durée si joint, note, et « À rappeler », qui crée une tâche à son nom. Les cinq derniers appels s'affichent sous la carte, avec leur auteur quand il est connu.
- L'appel devient une activité `CALL_LOGGED`, datée de l'heure de l'appel (jamais avant l'arrivée du dossier, au plus 7 jours en arrière). Il compte comme premier contact, même sans réponse, dans *Gagnés / perdus*, *Parcours*, les suggestions d'action et le modèle de conversion : un dossier appelé n'apparaît plus « sans contact ».
- API `GET` et `POST /api/v1/dossiers/{id}/calls` (membres de l'agence, sur les dossiers de leur agence). Pas de migration.

**Cascade du financement des projets coopératifs.** Sous chaque projet, dans *Projets et lots* : le versé par type d'apport (apports initiaux, mensualités, exceptionnels, capital), l'appelé en attente, le retard et le reste à appeler, jusqu'au budget. Un appel au-delà du budget descend sous la ligne. Le résumé donne le versé et sa part du budget ; un tableau détaille chaque marche ; les apports du groupement sans projet sont signalés à part.

# Changelog — v0.24-parcours-2026-12-03

Phase 6 du plan « transactions réussies » : mesurer l'effet des phases 1 à 5 sur tout le parcours.
- Page *Parcours* de l'espace Pro (`/pro/parcours`, administrateur et manager, module `module.journey`) : les dossiers arrivés sur le dernier mois, 3, 6 ou 12 mois, suivis étape par étape (arrivés, contactés, qualifiés, visite, offre, compromis, gagnés) dans l'historique de leurs statuts, leurs rendez-vous et leurs premiers contacts.
- Pour chaque étape : part atteinte, passage depuis l'étape précédente, délai médian depuis l'arrivée, dossiers en cours ou perdus qui s'y arrêtent, et comparaison avec la période précédente de même durée (repère sur chaque barre, écart en points). Le plus gros décrochage est signalé (hors signature, que les dossiers en cours font baisser d'eux-mêmes).
- Indicateurs : dossiers arrivés, premier contact médian, part arrivée à la visite et part gagnée, comparés à la période précédente. Avertissement quand une partie des dossiers est arrivée depuis moins de 30 jours.
- Découpages par source (filtre en un clic) et par agent ; nombre de dossiers avec une visite réservée en ligne (phase 4).
- Offre et compromis ne sont suivis que dans les dossiers de mandat ; ils n'apparaissent qu'à partir de 5 de ces dossiers. Aucun taux ni délai sous 5 dossiers. Démos B2B de la plateforme exclues.
- `GET /api/v1/learning/journey?months=&source=`. Pas de migration.
- Correctif design system : la puce de filtre active n'était pas éclaircie en thème sombre (contraste 4,35:1) ; corrigé pour toutes les pages.
- À distinguer de l'entonnoir de *Rapports*, qui compte les statuts actuels des dossiers sans historique ni délais.

# Changelog — v0.23-score-2026-12-03

Phase 5 du plan « transactions réussies » : les chances de conclure d'un dossier, données par le modèle commun, seulement quand il fait mieux que la moyenne (ADR 0006).
- Fiche dossier : carte « Chances de conclure » à la place du « Score IA 85 % » codé en dur. Note sur 10, moyenne des dossiers comparables, et jusqu'à trois éléments qui jouent pour ou contre ce dossier, en clair (« Premier contact après 2 j (habituel : 30 min) »). Avant 72 h : la date à laquelle la note sera disponible. Rien n'est montré sans modèle en service, pour un dossier clos, ni tant que l'agence garde le score en observation.
- Barrière de qualité dans `ml-service` : un modèle n'est activé que s'il distingue mieux les gagnés des perdus que la moyenne (AUC ≥ 0,65) avec des probabilités plus justes (compétence de Brier ≥ 5 %), sur des dossiers de contrôle. Un modèle refusé est gardé pour mémoire ; celui en service reste. Probabilités calibrées et courbe de fiabilité.
- Notation toutes les heures des dossiers ouverts de plus de 72 h, en observation par défaut : chaque note reçoit l'issue réelle à la clôture. *Gagnés / perdus* → *Chances de conclure* : état du modèle (dossiers clos exploitables sur les 300 nécessaires, modèle refusé ou en service avec sa fiabilité), notes de l'agence comparées à l'issue réelle par niveau, et choix *Observation*, *Affichées* ou *Arrêtées* (administrateur et manager).
- Module `module.conversion_score` ; API `GET /api/v1/dossiers/{id}/conversion-score`, `GET /api/v1/learning/conversion-score/report`, `PUT /api/v1/learning/conversion-score/mode`. Pas de migration.
- Données démo : 36 dossiers clos au Détroit, le modèle n'est pas entraîné (seuil de 300) ; la section l'indique.

# Changelog — v0.22-visites-2026-12-02

Phase 4 du plan « transactions réussies » : la visite réservée en ligne, sans appel.
- Fiche annonce du portail : « Réserver une visite » propose les jours et les heures où un agent de l'agence est libre (ni rendez-vous dans son agenda, ni visite déjà réservée), sous le bouton le premier créneau libre. Le visiteur choisit, laisse son nom, son téléphone (e-mail facultatif) et coche l'accord « être recontacté(e) ». Le nom de l'agent n'est pas montré. « Aucun créneau ne vous convient ? » renvoie à la demande de visite classique.
- À la réservation, le créneau est revérifié (deux visiteurs ne peuvent pas prendre le même agent à la même heure) ; l'agent de l'annonce passe en premier, sinon le moins chargé. Le dossier du visiteur est créé dans l'agence comme une demande du portail, attribué à cet agent, avec le rendez-vous à l'adresse du bien ; l'agent est notifié.
- Confirmation au visiteur, en français ou en arabe selon la langue du portail : WhatsApp quand l'agence a configuré son numéro (modèle `visit_booking_confirmation`, à faire approuver par Meta), sinon e-mail ; lien personnel `/visite/<jeton>` pour revoir la visite et l'annuler. L'annulation libère le créneau, annule le rendez-vous et prévient l'agent ; une visite annulée par l'agence apparaît annulée sur le lien.
- Garde-fous : au plus 3 visites à venir par numéro, une seule par bien ; annonces de particuliers exclues (leurs visites passent par le fil du propriétaire).
- Réglage dans *Équipe* → *Visites réservées en ligne* (administrateur et manager) : jours, première et dernière heure, durée d'une visite (30 à 90 min), délai de prévenance, horizon. Fermé par défaut. Module `module.visit_booking`.
- API publique `GET /api/v1/portal/annonces/{id}/visit-slots`, `POST /api/v1/portal/annonces/{id}/visits`, `GET` et `DELETE /api/v1/portal/visits/{jeton}` ; réglages `GET`/`PUT /api/v1/visits/settings`. Migration V175 (`visit_booking`).
- Données démo : l'Agence du Détroit ouvre ses visites du lundi au samedi, 10 h – 18 h, par 45 min.

# Changelog — v0.21-dernier-km-2026-12-02

Phase 3 du plan « transactions réussies » : le dernier kilomètre, du compromis à l'acte.
- Onglet *Compromis et acte* de la fiche dossier (module `module.closing`) : conditions suspensives et étapes jusqu'à l'acte, chacune avec la partie qui doit agir, son échéance, son statut (en attente, levée, renoncée, non levée) et une tâche pour l'agent qui suit l'échéance et le statut. Liste de départ posée d'elle-même au passage à « Compromis signé » (ou à la demande, avec ou sans prêt) : certificat de propriété, quitus fiscal, attestation du syndic, mainlevée d'hypothèque, prêt, solde chez le notaire, acte. Liste usuelle à adapter avec le notaire ou l'adoul ; conditions libres en plus.
- Rappels au client 7 puis 2 jours avant l'échéance : WhatsApp quand l'agence a configuré son numéro (modèle `closing_condition_reminder`, à faire approuver par Meta), sinon e-mail ; jamais sans l'accord « suivi du dossier » du client. Une condition indique pourquoi un rappel n'est pas parti (pas d'accord, pas de coordonnées, erreur d'envoi).
- Projet de compromis de vente (droit marocain, dirhams) : parties inscrites, bien du mandat et numéro de titre foncier, prix de l'offre acceptée en chiffres et en lettres, avance (10 % par défaut), conditions et leurs échéances, honoraires du mandat. Rien n'est inventé : les champs manquants restent « [à compléter] » et sont listés. Enregistrable dans les documents du dossier (HTML imprimable, ouvrable dans Word) pour l'impression ou la signature électronique. Brouillon à faire relire par le notaire ou l'adoul.
- Le bouton « Générer compromis » ouvre ce projet. L'ancien générateur (`/api/dossiers/{id}/contract/generate`, compromis de droit français en euros via le brain, appelé à une adresse erronée) est retiré.
- Migration V174 (`closing_condition`). Correctif : les écouteurs après validation (issues des dossiers, conditions) travaillent dans leur propre transaction, l'erreur étant interceptée à l'extérieur, pour ne jamais faire échouer une requête déjà validée.

# Changelog — v0.20-actions-2026-12-02

Phase 2 du plan « transactions réussies » : suggestions d'action fondées sur les constats de l'agence (ADR 0006).
- Trois règles évaluées toutes les 15 minutes sur les dossiers ouverts : contact sans appel ni message noté après 15 min ; dossier resté à une étape plus longtemps que 3 dossiers gagnés sur 4 de l'agence (5 gagnés au moins à cette étape) ; bien à plus de 15 % au-dessus du repère quand l'agence gagne moins souvent dans ce cas (5 dossiers clos au moins). Chaque suggestion cite les chiffres de l'agence qui la justifient.
- Observation par défaut : les suggestions sont enregistrées (`next_action_signal`, migration V173) et mesurées sans être montrées. L'administrateur ou un manager choisit *Observation*, *Affichées* ou *Arrêtées* dans *Gagnés / perdus* → *Suggestions d'action*, où la mesure compare le taux de gain des dossiers dont la situation a été corrigée à celui des autres (à partir de 5 dossiers clos).
- Affichées : carte « À faire maintenant » sur la fiche dossier, avec « C'est fait » et « Pas pertinent ». Une suggestion se ferme seule quand la situation change (appel noté, changement d'étape, prix revu) ou quand le dossier est clos.
- Module `module.next_actions` ; API `GET /api/v1/next-actions?dossierId=`, `POST /api/v1/next-actions/{id}/feedback`, `GET /api/v1/next-actions/report`, `PUT /api/v1/next-actions/mode`.
- Données démo : l'Agence du Détroit a les suggestions affichées (3 dossiers immobiles) ; les autres agences sont en observation.

# Changelog — v0.19-gagnes-perdus-2026-12-02

Phase 1 du plan « transactions réussies » : comprendre pourquoi l'agence gagne ou perd (lecture seule, ADR 0006).
- Page *Gagnés / perdus* (`/pro/gagnes-perdus`, administrateur et manager, module `module.win_loss`) : dossiers clos, taux de gain, délai médian d'un gain et d'une perte, part des clôtures avec une raison ; taux de gain par source, par délai du premier contact et par écart du prix au repère ; temps médian passé à chaque étape par les gagnés et les perdus ; raisons de perte et de gain. Période : 3, 6, 12 ou 24 mois (date de clôture).
- Aucun pourcentage sous 5 dossiers clos : l'écran montre alors l'effectif. Tout part des issues enregistrées (`dossier_outcome`) et de l'historique des statuts.
- `GET /api/v1/learning/win-loss?months=` ; jetons de graphique `--ds-chart-won` / `--ds-chart-lost` (clair et sombre, validés pour le daltonisme et le contraste).
- Données démo : historique de 36 affaires closes de l'Agence du Détroit ; issues écrites au chargement du seed.

# Changelog — v0.18-apprentissage-2026-12-02

Phase 0 du plan « transactions réussies » : fiabiliser la donnée d'apprentissage (ADR 0006). Aucun écran ne change.
- Issue des dossiers clos enregistrée automatiquement (table `dossier_outcome`, migration V172) : gagné ou perdu, raison codée, délai de clôture et variables figées 72 h après l'arrivée du dossier. Écriture après la clôture, rattrapage chaque nuit (dossiers déjà clos, dossiers rouverts) ; la dernière prédiction reçoit son résultat réel.
- Modèle de conversion corrigé : cible gagné contre perdu (et non plus « qualifié »), plus de variable tirée au hasard, mêmes variables à l'entraînement et à la prédiction (alignées par nom, version vérifiée), un modèle commun à la plateforme entraîné à partir de 300 dossiers clos exploitables. `ml-service` ne lit plus la base ; adresse du service et entraînement planifié réparés.
- Qualité de la donnée : `GET /api/v1/learning/data-quality` (agence), `GET /api/v1/admin/learning/data-quality` et `POST /api/v1/admin/learning/reconcile` (plateforme), jauges Prometheus `atlas_learning_*`.
- Déploiement : `ml-service` dans `infra/docker-compose.yml` (profil `ml`, non exposé), tests pytest et CI dédiée.

# Changelog — v0.17-donnee-2026-12-02

Phase « donnée » de la contre-critique fonctionnelle (spec 13 § 19).
- Indice de performance des agences : 5 indicateurs mesurés dans Atlas sur 12 mois (première réponse aux leads du web, proposition sur la bourse, première offre après signature, écart offre acceptée / prix affiché, mandats menés à terme), comparés à la médiane des agences des mêmes villes. Privé par défaut (Profil de la bourse) ; publié sur décision de l'administrateur ou d'un manager, et alors montré aux propriétaires pour les seuls indicateurs mesurés au moins 3 fois.
- Alertes WhatsApp sans compte depuis la recherche du portail : numéro, critères, consentement explicite conservé mot pour mot (loi 09-08), au plus un message par jour, lien de gestion `/alertes/<jeton>`, réponse STOP. Migration V171 (`portal_alert`). Modèle WhatsApp à faire approuver par Meta (`PORTAL_ALERT_WHATSAPP_TEMPLATE`).
- Badge « Vérifié Atlas » dans les flux Mubawab et Avito (agence vérifiée) : mention et lien en fin de texte, élément `<verification_url>`, page publique `/verifie/<id>`. Les blocs CDATA ne peuvent plus être refermés par le texte d'une annonce.
- Carte des prix `/prix` : prix affichés au m² par ville et par quartier, vente ou location, par type de bien (quartier affiché à partir de 3 annonces).
- Portail public en arabe (bouton « العربية », `?lang=ar`) : sens de lecture de droite à gauche, polices arabes, 226 textes traduits ; `npm run check:portal-i18n` (ajouté à la CI) liste les textes sans traduction.
- Données démo : premier appel des leads web (délais différents selon les agences).

# Changelog — v0.16-vendeur-2026-11-28

Phase « vendeur » de la contre-critique fonctionnelle du 28 novembre 2026 (spec 13 § 18).
- Repère de prix : fourchette tirée des prix affichés des annonces publiées comparables (même type de bien, même transaction), dans le quartier puis la ville, 3 références au moins (`GET /api/v1/owner/properties/{id}/price-reference`). Carte sur la fiche du bien du propriétaire et rappel dans la demande de mandat, avec la mention « prix affichés, pas prix vendus ».
- Net vendeur sur chaque proposition d'agence (vente) : prix souhaité moins la part de commission du vendeur ; badge « Meilleur net » entre propositions ouvertes.
- Distribution des leads du portail (réglage d'équipe `leadRouting`, écran Équipe) : file partagée (par défaut), agent de l'annonce, tour de rôle. Attribution tracée et notifiée.
- Vérification des agences : au lieu du refus de la bourse, l'agence voit ce qui manque, le nombre de demandes ouvertes dans ses zones, dépose RC et ICE et suit sa demande ; l'équipe Atlas valide ou refuse avec un motif (`/pro/moderation`). Migration V170.
- Ouverture des zones (`/pro/zones`, super-admin) : agences vérifiées par ville (critère : 3), demandes sans proposition après 72 h, délai médian jusqu'à la première proposition, part des demandes confiées.
- Données démo : 49 annonces du stock propre des agences (comparables du repère de prix) ; Kech Immo Nouvelle en attente de vérification.

# Changelog — v0.15-parite-2026-11-28

Phase « parité » de la contre-critique fonctionnelle du 28 novembre 2026.
- Portail : critères de recherche appliqués par le serveur avant la pagination (prix, surface, pièces, type de bien, quartier) ; facettes réelles (`/api/v1/portal/facets`) ; tri par prix réparé ; agence nommée sur les cartes ; cartes en vrais liens ; plus de « 0 pièces ».
- Propriétaire : l'accueil affiche le mandat en cours (« En ligne — Annonce publiée par… », « Sous mandat », « Mandat à signer ») au lieu de « Pas d'annonce ».
- Accessibilité : 0 violation WCAG 2.1 AA sur 11 écrans (51 avant) ; Entrée active de nouveau liens et boutons dans l'espace Pro (un raccourci global l'annulait) ; liens « Passer au contenu » sans changement d'URL, ajoutés au portail ; test E2E `accessibility-portail.spec.ts`.
- Leads : accusé de réception automatique d'un contact du portail (module `module.lead_auto_ack`), par WhatsApp avec le modèle Meta `lead_acknowledgement` si l'agence a configuré son numéro, sinon par e-mail.

# Changelog — v0.14-donnees-demo-2026-11-27

Données de démonstration métier et comptes démo (`03_technique/18_donnees_demo.md`).
- Seed `db/demo/demo-seed.sql` (PostgreSQL et H2), chargé une fois au démarrage en profil `dev` par `DemoSeedLoader` (`atlas.demo.seed-enabled`) : 10 agences (directeur, manager, 2 agents ; une non vérifiée), 10 propriétaires, 20 biens en vente et en location à Tanger, Casablanca, Rabat et Marrakech, annonces de particuliers, bourse, demandes directes, 9 mandats (à signer, actifs, terminés, résiliés), offres, avis, 54 dossiers, visites, tâches et notifications. ORG-001 et les données E2E ne changent pas.
- Comptes démo sur `/login` (hors build de production) : jeton `mock-demo-…` dont le backend reprend `sub`, rôles et `org_id`, en mode mock uniquement.
- Générateur `scripts/demo/gen_demo_seed.py` (seed et liste des comptes du front).
- Correctif : la bourse et les recommandations répondaient 500 pour toute agence sans réglages (`organization_settings`) : la lecture du quota marquait la transaction en échec.
- Correctif : la progression des visites guidées était enregistrée sous un identifiant commun (`demo-user`) pour tous les utilisateurs, et synchronisée sans jeton avant la connexion.
- Les erreurs 500 inattendues sont maintenant journalisées (`GlobalExceptionHandler`).

# Changelog — v0.13-uc-proprietaire-offres-2026-11-26

Cas d'usage n°1, compléments du lot C : alertes aux agences, offres, note de l'agence.
- Alertes aux agences (`AgencyAlert`) : à l'ouverture d'une demande, les 10 agences les plus pertinentes ; l'agence invitée par le propriétaire ; l'agence d'une demande directe, puis un rappel à 48 h sans réponse (le propriétaire est prévenu à 72 h). Elles vont aux administrateurs et managers de l'agence (annuaire Keycloak, sinon tous les membres actifs), dans l'espace Pro et par e-mail.
- Offres : l'agence mandatée transmet l'offre d'un acquéreur anonyme (montant, profil, conditions, validité) depuis le dialogue du mandat ; le propriétaire l'accepte, la refuse ou fait une contre-proposition depuis `/proprietaire/mandats/{id}`. Dossier de l'agence `CRM_OFFER_RECEIVED` puis `CRM_NEGOTIATION`, décisions tracées en note interne, agent prévenu. Une seule offre acceptée à la fois.
- Alertes WhatsApp du propriétaire sur un mandat : lien `<site>/p/m<id>` vers le suivi du mandat.
- Profil de l'agence `/pro/mandats/profil` : note moyenne et 20 derniers avis.
- Migration V169 : `mandate_offer`.

# Changelog — v0.12-uc-proprietaire-suivi-2026-11-26

Cas d'usage n°1, lot C : matching et suivi du mandat (§ 5, UC-P8, UC-P9, critères PC-1 à PC-4).
- Score de pertinence des agences pour une demande (zone, spécialité, historique, réactivité, avis, acquéreurs compatibles ; valeurs neutres pour une agence de moins de 3 mois) ; filtres stricts : vérifiée, module actif, quota restant, zone, transaction et type de bien.
- Propriétaire : « Agences recommandées » (5) et « Inviter » (5 au plus) sur la page de la demande ; note des agences dans l'annuaire et sur les propositions ; suivi `/proprietaire/mandats/{id}` (événements marqués visibles, annonces de l'agence et contacts) ; « Terminer le mandat » avec motif ; avis une fois après un mandat signé et terminé ; « Faire vérifier le bien ».
- Agence : bourse triée (invitations, puis pertinence), colonne « Pertinence », badge « Invitée » ; fiche de la demande avec le nombre d'acquéreurs compatibles de l'agence et les badges de vérification ; « Terminer le mandat » avec motif dans le dialogue du mandat.
- Plateforme : file « Titres fonciers à contrôler » et vérification des propriétaires dans `/pro/moderation` ; quota `quotas.maxMandateProposalsMonth` par organisation.
- Fin de mandat : dossier de l'agence clos (gagné ou perdu), annonces de l'agence suspendues (`MANDATE_ENDED`) ; `CRM_CLOSED_WON` sur le dossier termine le mandat.
- Alertes : mandat bientôt échu (J-15) aux deux parties ; demande sans proposition après 48 h au propriétaire.
- Portail : badge « Bien vérifié » sur la fiche annonce.
- Migration V168 : `mandate_invitation`, `agency_review`, `mandate.ended_by`, `mandate.expiry_alerted_at`, `mandate_request.idle_alerted_at`.

# Changelog — v0.11-uc-proprietaire-bourse-2026-11-26

Cas d'usage n°1, lot B : bourse aux mandats (UC-P5 à UC-P7, critères PB-1 à PB-8).
- Propriétaire : « Demander des propositions » (toutes les agences vérifiées de la ville, ou une agence de l'annuaire), comparaison des propositions, échanges, acceptation confirmée par code.
- Agence : `/pro/mandats` (bourse de ses zones, demandes directes, propositions, mandats), fiche anonymisée, proposition, mandat obtenu avec coordonnées, signature déclarée, annonce du bien liée au mandat ; profil public et zones `/pro/mandats/profil`.
- Plateforme : vérification des agences par le super-admin ; module `module.mandate_marketplace`.
- Coordonnées masquées dans les messages tant que la proposition n'est pas acceptée (téléphones de 9 chiffres ou plus, e-mails, liens WhatsApp et Telegram).
- Exclusif : annonce du propriétaire suspendue (`MANDATE_EXCLUSIVE`), redirection 301 vers l'annonce de l'agence, plus de nouvelle demande. Simple : une seule fiche portail pour le bien, avec la liste des annonceurs.
- Nouveau type de dossier `CRM_MANDATE_SALE` / `CRM_MANDATE_RENT` et statuts `CRM_MANDATE_PENDING`, `CRM_MANDATE_SIGNED`, `CRM_LISTED`, `CRM_COMPROMISE_SIGNED`.
- Alertes WhatsApp du propriétaire : un seul modèle, bouton `<site>/p/{{1}}` (`c<id>` contact, `d<id>` demande) — remplace l'URL `/proprietaire/contacts/{{1}}` du lot A.
- Migration V167 : `agency_profile`, `agency_zone`, `mandate_request`, `mandate_proposal`, `marketplace_message`, `mandate`, `annonce.mandate_id`.

# Changelog — v0.10-uc-proprietaire-messagerie-2026-11-25

Cas d'usage n°1, lot A terminé : échanges propriétaire ↔ prospect et visites (UC-P4, critère PA-5).
- Alerte au propriétaire à chaque nouveau contact, puis à chaque message ou visite choisie.
- Fiche contact `/proprietaire/contacts/{id}` : fil d'échanges, réponse, créneaux de visite (1 à 3), annulation.
- Page du prospect `/contact/{jeton}`, sans compte : lire, répondre, choisir un créneau ; lien valable 60 jours, jeton haché en base.
- Alertes par la plateforme : WhatsApp (modèles `OWNER_ALERT_WHATSAPP_TEMPLATE`, `PROSPECT_ALERT_WHATSAPP_TEMPLATE`), sinon e-mail, sinon SMS, après validation de la transaction.
- Migration V166 : `lead_conversation`, `lead_conversation_link`, `visit_proposal`.

# Changelog — v0.9-uc-proprietaire-lot-a-2026-11-25

Cas d'usage n°1, lot A livré : le propriétaire publie seul (spec 13, critères PA-1 à PA-4).
- Inscription `/proprietaire/inscription` : code à 6 chiffres (WhatsApp, SMS en secours), mot de passe, connexion avec le numéro de téléphone ; un numéro = un compte.
- Rôle `OWNER` et organisation personnelle (`organization`, V163) ; biens (`property`, V164) ; codes de vérification (`phone_verification`, V165).
- Annonce du propriétaire : première annonce en modération a priori, publiée ensuite directement si le score de fraude est bas ; file de modération `/pro/moderation` (super-admin).
- Espace `/proprietaire` : biens, annonce, photos, publication, contacts reçus avec statuts simplifiés (Nouveau, En contact, Visite prévue, Conclu, Sans suite).
- Portail : badge « Particulier », photos servies aux visiteurs non connectés.
- Décisions Q5 (WhatsApp + SMS) et Q6 (modération par l'équipe Atlas) appliquées par défaut.

# Changelog — v0.8-uc-proprietaire-2026-11-25

Cas d'usage n°1 : le propriétaire publie seul ou confie son bien à un agent (spec TO-BE, à valider avant code).
- `02_fonctionnel/13_uc_proprietaire_mandats.md` : parcours UC-P1 à UC-P9, matching, règles R-PROP-01 à 16, modèle, API, écrans, lots A/B/C et critères d'acceptation, décisions Q1 à Q4 (propriétaire ↔ agent avant publication, demande directe, bourse gratuite avec quota, messagerie + alerte WhatsApp, indépendants admis), questions Q5 à Q8 ouvertes.
- `docs/adr/0005` : une organisation par propriétaire ; mandat et bien (`property`) comme objets inter-organisations.
- Intégré dans : personas, glossaire, nomenclature (§ 10 bis), règles métier (§ 8), feature flags (`module.mandate_marketplace`), RBAC (rôle `OWNER`), backlog (étapes 8 à 10).
- Backlog : étapes 2 à 7 marquées faites.

# Changelog — v0.7-docs-realigned-2026-11-23

Relecture des specs contre le code de `master` (commit `6c3db9ad`).
- `05_roadmap/00_etat_avancement_mvp.md` réécrit depuis le code : stack réelle, sites et routes, AS-IS par domaine, modules livrés hors spec, écarts bloquants.
- `05_roadmap/02_backlog_mvp_execution.md` : nouvel ordre de travail (leads multi-agences, publication gouvernée, signalements, rôles d’agence).
- `02_fonctionnel/02_regles_metier.md` §2 : règles de consentement réelles (MARKETING en opt-in double, TRANSACTIONNEL, réponse dans la fenêtre WhatsApp de 24 h, lien de consentement).
- WhatsApp : l’API WhatsApp Cloud de Meta remplace Twilio dans la doc (Twilio reste pour les SMS).
- Codes : `CRM_LEAD_B2B_DEMO` unifié, raisons de perte B2B alignées sur la nomenclature, sources de lead sans préfixe (comme en base), résultats de RDV corrigés.
- Coop Habitat : statut « backend seul ». Branding : état actuel `afroware.app` + routes `/`, `/biz`, `/pro`.
- `docs/implementations_archive/` déplacé dans `docs/archive/implementations/` ; liens morts vers des fichiers supprimés corrigés.
- `CLAUDE.md` : Angular 21, prochaine migration V157.

# Changelog — v0.4-week3-2026-01-04

> **Statut**: Historique  
> **Dernière vérification**: 2026-01-10  
> **Source of truth**: Non  
> **Dépendances**:  
- `docs/atlas-immobilier/README.md`

## Week 3 — Sécurité + multi-tenancy (implémenté)
- Ajout **Keycloak** dans `infra/docker-compose.yml` + import automatique du realm (`myrealm`) et utilisateur de démonstration.
- Backend : **OAuth2 Resource Server (JWT)** + mapping de rôles depuis `realm_access.roles` (Keycloak) ou `roles`.
- Sécurisation des endpoints `'/api/**'` (actuator + swagger autorisés).
- Multi-tenancy : header `X-Org-Id` obligatoire sur les endpoints API + `TenantContext` + filtre Hibernate `orgIdFilter` activé à chaque requête.
- Tests : couverture des cas `401`/`403`, validation du `TenantFilter` et tests d’isolation cross-tenant sur services Annonce/Dossier.
- Frontend : interceptor HTTP ajoutant `Authorization: Bearer <token>` + `X-Org-Id` (depuis `localStorage`) + écran de login par token (dev).

## Points restant « Advanced CRM » (spécification prête, implémentation à venir)
- Endpoints + UI : **messages**, **consentements**, **audit read-only**, **appointments**, **workflow transitions**.
- E2E Playwright (parcours critiques) + durcissement CI.

---

# Changelog — v0.3-advanced-crm-2026-01-03

## Ajouts (Advanced CRM)
- Messagerie & timeline d’activité (EMAIL/SMS/PHONE/WHATSAPP, entrant/sortant).
- Audit logging automatique via listeners JPA (`@PostPersist/@PostUpdate/@PreRemove`) avec diffs JSON avant/après.
- Consentement RGPD par canal (opt-in/opt-out) + règles bloquantes de communication.
- Multi-tenancy `org_id` : filtrage systématique en lecture/écriture + contrôles Spring Security.
- Workflow Dossier (machine à états) + endpoint des transitions autorisées.
- Recherche & reporting (PostgreSQL full-text + KPIs).
- Notifications (email/SMS) avec templates + dispatch async.
- Stratégie de tests (Testcontainers + Playwright) et objectifs de couverture.

## Correctifs FE (tests unitaires)
- `DashboardKpiService` : ajout de `HttpClientTestingModule` dans le spec (provider `HttpClient` manquant).
- `GenericTableComponent` : alignement des attentes booléennes sur la locale FR (`Oui/Non` au lieu de `Yes/No`).
- `DossiersComponent` : enregistrement de la locale `fr` (`registerLocaleData(localeFr)`) + `LOCALE_ID=fr-FR` pour éviter l’erreur `Missing locale data "fr-FR"`.

## v0.6-docs-market-ready — 2026-01-07

- Harmonisation documentation selon 4 règles de cohérence (source of truth, encart statut, AS-IS vs TO-BE, enums → référentiels).
- Ajout des spécifications “référentiels + workflows modulables” (multi-métiers immobilier).
- Mise à jour notifications/outbound selon **Choix B** : WhatsApp Outbound réel (provider, templates, outbox, retry, monitoring) + consentement strict.

## 2026-01-10 — MVP “3 sites” (Portail + Biz + Pro)

Ajouts post `docs_merged_normalized` :
- Spécification Portail d’annonces (`atlasia.ma`) + URLs/SEO.
- Spécification site vitrine B2B (`biz.atlasia.ma`) + formulaire démo.
- Workflow B2B Demo (statuts/transitions + lost reasons) pour `CRM_LEAD_B2B_DEMO`.
- Contrat API Pro pour dossiers B2B Demo.
- Spécification UI Pro (Kanban/Liste/Détail) B2B Demo.
- Spécification UI Pro Publications / Listings.
- Contrat API Pro Listings (CRUD, médias, transitions, trust, reports).
- Acceptance Criteria E2E (Portail + Biz + Pro).

## Documentation — 2026-01-10
- Ajout de la page unique **Arborescence & déploiement (MVP)** : `docs/atlas-immobilier/03_technique/14_repo_layout_deploiement.md`

## Documentation — 2026-01-11
- Ajout de la spécification **Biz — SEO & Tracking (MVP)** : `docs/atlas-immobilier/02_fonctionnel/11_biz_seo_tracking.md`

- Ajout du document **MVP — Scope Freeze** : `docs/atlas-immobilier/01_cadrage/05_mvp_scope_freeze.md`
- Ajout du document **Référentiel — Freeze MVP** : `docs/atlas-immobilier/02_fonctionnel/12_referential_freeze_mvp.md`

- Ajout du document **API Public — Portail & Biz (MVP)** : `docs/atlas-immobilier/03_technique/15_api_public_portal_biz.md`
- Ajout du document **Modèle de données — MVP (DB Schema)** : `docs/atlas-immobilier/03_technique/16_db_mvp_schema.md`
- Ajout du document **Runbook — Dev & Déploiement (MVP)** : `docs/atlas-immobilier/03_technique/17_runbook_dev_deploy_mvp.md`
- Ajout du document **Backlog — Exécution MVP** : `docs/atlas-immobilier/05_roadmap/02_backlog_mvp_execution.md`