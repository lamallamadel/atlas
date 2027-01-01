/* Maquette SF-33. Textes des exigences repris de docs/atlas-immobilier/02_fonctionnel/specs/SF-33_agents_ia.md,
   icônes de ds-icon.component.ts, chaînes arabes de portal-messages.ar.ts, au 2026-12-31.
   À reprendre de ces sources quand elles changent. */
const SF33_EX = {
"EX-AGT-001": [
"L'écran doit montrer une carte par agent IA (assistant du portail, suivi des leads, estimation du bien, diffusion des annonces) et une carte Atlas IA qui renvoie à ses propres réglages.",
"1",
"UC-AGT1"
],
"EX-AGT-002": [
"Chaque carte doit afficher un état parmi cinq : Allumé, Allumé sans IA, Éteint, En attente, Bloqué.",
"1",
"UC-AGT1"
],
"EX-AGT-003": [
"Une carte En attente ou Bloquée doit nommer chaque prérequis manquant et donner le lien qui permet de le lever.",
"1",
"UC-AGT1"
],
"EX-AGT-004": [
"Seul l'administrateur doit pouvoir allumer, éteindre et régler un agent IA ; le manager lit.",
"1",
"UC-AGT1"
],
"EX-AGT-005": [
"Chaque carte doit afficher trois chiffres sur 7 jours glissants, chacun menant à la liste qui le compose.",
"1",
"UC-AGT1"
],
"EX-AGT-006": [
"Chaque carte doit afficher le nombre d'éléments à traiter et mener à l'endroit où on les traite déjà (Relances et visites, onglet IA du dossier, fiche de l'annonce) ; l'écran ne doit pas créer une seconde boîte de réception.",
"1",
"UC-AGT1"
],
"EX-AGT-007": [
"L'écran doit afficher la consommation du mois en requêtes d'IA et en messages, avec le plafond du forfait.",
"1",
"UC-AGT1"
],
"EX-AGT-008": [
"Éteindre un agent IA doit arrêter ses envois à venir et garder ce qu'il a déjà produit.",
"1",
"UC-AGT1"
],
"EX-AGT-009": [
"Un agent qui ouvre un élément d'un agent IA éteint doit lire pourquoi : « [Nom de l'agent IA] est éteint pour votre agence. »",
"1",
"UC-AGT1"
],
"EX-AGT-010": [
"Chaque allumage, extinction et changement de réglage doit être tracé avec son auteur et sa date.",
"1",
"UC-AGT1"
],
"EX-AGT-020": [
"L'aperçu ne doit créer ni dossier, ni message, ni consentement, et ne doit compter dans aucun chiffre.",
"1",
"UC-AGT2"
],
"EX-AGT-021": [
"L'aperçu de l'assistant du portail doit se faire dans le mode et la langue choisis.",
"1",
"UC-AGT2"
],
"EX-AGT-022": [
"Atlas doit fournir un jeu d'essai par agent IA, avec la réponse attendue de chaque question, dont les refus de R-AGT-03.",
"7",
"UC-AGT2"
],
"EX-AGT-023": [
"L'IA d'un agent IA ne doit pas pouvoir être allumée tant qu'un refus du jeu d'essai échoue.",
"7",
"UC-AGT2"
],
"EX-AGT-024": [
"Le jeu d'essai doit tourner aussi comme test automatique du dépôt.",
"7",
"UC-AGT2"
],
"EX-AGT-030": [
"L'assistant doit parler au nom du portail sur le portail commun (mode `ATLAS`) et au nom de l'agence sur son domaine propre vérifié (mode `AGENCY`).",
"A0",
"UC-AGT3"
],
"EX-AGT-031": [
"L'assistant ne doit répondre qu'avec les champs publiés de l'annonce et dire quand la fiche ne renseigne pas un point.",
"A0",
"UC-AGT3"
],
"EX-AGT-032": [
"L'assistant ne doit jamais donner l'adresse exacte ni le nom d'un propriétaire, ni parler de remise ou de négociation.",
"A0",
"UC-AGT3"
],
"EX-AGT-033": [
"La recherche de l'assistant doit suivre les règles de la recherche du portail, des plus récentes aux plus anciennes, sans favoriser une agence.",
"A0",
"UC-AGT3"
],
"EX-AGT-034": [
"Sur le domaine d'une agence, la recherche et le passage de main doivent se limiter à ses annonces ; la limite de la recherche doit être imposée par le serveur d'après le domaine.",
"A0 pour le passage de main et l'écran ; 2 pour le serveur",
"UC-AGT3"
],
"EX-AGT-035": [
"Le passage de main doit exiger une annonce choisie, un nom, un téléphone ou un e-mail, et l'accord ; il crée un dossier dans l'agence de l'annonce avec un consentement de suivi de la demande et sa preuve.",
"A0",
"UC-AGT3"
],
"EX-AGT-036": [
"Rien de la conversation ne doit être gardé par le serveur avant le passage de main, et la fenêtre doit le dire.",
"A0",
"UC-AGT3"
],
"EX-AGT-037": [
"Le serveur doit écrire lui-même le texte du passage de main : une phrase de résumé, les critères, puis les échanges. Ce que le visiteur a tapé doit y être marqué « Texte saisi par le visiteur ».",
"0",
"UC-AGT3"
],
"EX-AGT-038": [
"Le dossier ne doit recevoir que les critères de recherche et les échanges sur l'annonce choisie ; aucune ligne sur une autre annonce.",
"0",
"UC-AGT3"
],
"EX-AGT-039": [
"Chaque agence doit avoir son interrupteur. Éteint, l'assistant disparaît de son domaine ; sur le portail commun, ses annonces restent citées et le visiteur est envoyé vers le formulaire de contact de la fiche.",
"2",
"UC-AGT3"
],
"EX-AGT-040": [
"Un plafond de conversations par jour doit s'appliquer par agence et pour le portail commun ; l'ouverture d'une fenêtre est comptée sans donnée personnelle.",
"2",
"UC-AGT3"
],
"EX-AGT-041": [
"L'assistant doit être présent sur la page d'accueil.",
"2",
"UC-AGT3"
],
"EX-AGT-042": [
"La case d'accord doit nommer l'agence, ou dire « le particulier qui publie cette annonce », avant l'envoi ; la preuve garde la version du texte.",
"2",
"UC-AGT3"
],
"EX-AGT-043": [
"Une seconde demande du même visiteur sur la même annonce doit compléter le dossier ouvert, selon les règles de doublon de SF-31.",
"2",
"UC-AGT3"
],
"EX-AGT-044": [
"Dès qu'une annonce est choisie, « Être recontacté(e) » doit rester visible à chaque étape.",
"2",
"UC-AGT3"
],
"EX-AGT-045": [
"L'en-tête doit dire « Assistant du portail » ou « Assistant de [agence] », suivi de « automatique, sans IA » ou « avec IA ».",
"2",
"UC-AGT3"
],
"EX-AGT-046": [
"L'assistant doit citer le badge « Vérifié Atlas » seulement quand l'annonce le porte, proposer « Signaler cette annonce » et rappeler avant le passage de main : « Ne payez rien avant d'avoir visité le bien. »",
"2",
"UC-AGT3"
],
"EX-AGT-047": [
"L'assistant doit exister en français et en arabe, lire les mots courants de darija, et s'afficher de droite à gauche en arabe.",
"A0 ; relecture par un locuteur natif au lot 2",
"UC-AGT3"
],
"EX-AGT-048": [
"Avec IA, le modèle ne doit recevoir que les champs publiés de la liste blanche et doit refuser conseil juridique, fiscal ou de crédit et promesse de disponibilité.",
"7",
"UC-AGT3"
],
"EX-AGT-049": [
"Avec IA, la conversation doit être anonyme, gardée 24 heures au plus, limitée à 30 messages, et précédée d'une preuve d'humain.",
"7",
"UC-AGT3"
],
"EX-AGT-050": [
"En mode `AGENCY`, l'IA ne doit répondre que si l'agence a accepté l'annexe IA ; sinon l'assistant reste sans IA.",
"7",
"UC-AGT3"
],
"EX-AGT-060": [
"Atlas doit proposer un plan de suivi au plus par dossier ouvert, quand le client n'a pas répondu.",
"5",
"UC-AGT4"
],
"EX-AGT-061": [
"Rien ne doit partir avant la validation du plan entier par l'agent du dossier, un manager ou l'administrateur ; « mes dossiers » s'applique.",
"5",
"UC-AGT4"
],
"EX-AGT-062": [
"Chaque texte doit pouvoir être modifié avant la validation, et une étape à venir après.",
"5",
"UC-AGT4"
],
"EX-AGT-063": [
"Une étape doit partir par la file d'envoi habituelle, pendant les heures d'ouverture de l'agence ; hors de ces heures, à l'ouverture suivante.",
"5",
"UC-AGT4"
],
"EX-AGT-064": [
"Hors de la fenêtre de 24 heures, une étape WhatsApp ne doit partir qu'avec un modèle approuvé dans la langue du client ; sinon elle passe au canal suivant permis par le consentement, ou elle est sautée et le dit.",
"5",
"UC-AGT4"
],
"EX-AGT-065": [
"Le plan doit s'arrêter dès que le client répond, qu'une visite est prise, que le dossier change d'étape ou est clos, que le client demande l'arrêt, ou qu'un membre l'arrête ; la cause est écrite dans le dossier.",
"5",
"UC-AGT4"
],
"EX-AGT-066": [
"Le plan ne doit jamais dépasser quatre messages sans réponse.",
"5",
"UC-AGT4"
],
"EX-AGT-067": [
"Un message retenu par la limite de WhatsApp (erreur 131049) doit être reporté d'au moins 24 heures sans compter dans les quatre ; après deux reports, l'étape est sautée.",
"5",
"UC-AGT4"
],
"EX-AGT-068": [
"« Stop » et ses équivalents en français et en arabe, reçus sur une conversation de dossier, doivent arrêter tous les plans de ce contact dans l'agence, retirer l'accord du canal et en garder la trace.",
"5",
"UC-AGT4"
],
"EX-AGT-069": [
"Une étape qui propose d'autres biens doit exiger un consentement de prospection ; sans lui, elle n'est pas proposée.",
"5",
"UC-AGT4"
],
"EX-AGT-070": [
"À la réponse du client, l'IA doit proposer une réponse dans l'onglet IA ; elle ne doit jamais répondre seule.",
"5",
"UC-AGT4"
],
"EX-AGT-071": [
"Un contact ne doit pas recevoir une étape de plan et une relance de campagne dans les mêmes 7 jours (D-AGT-11).",
"5",
"UC-AGT4"
],
"EX-AGT-072": [
"Quand l'agent IA est allumé, le plan doit remplacer le brouillon de relance que la file de l'IA produit aujourd'hui.",
"5",
"UC-AGT4"
],
"EX-AGT-073": [
"Chaque étape envoyée doit compter dans le quota de messages de l'agence ; quota épuisé, le plan est en pause.",
"5",
"UC-AGT4"
],
"EX-AGT-074": [
"L'administrateur doit pouvoir régler le nombre d'étapes (1 à 4), les délais et les canaux.",
"5",
"UC-AGT4"
],
"EX-AGT-075": [
"Sans IA, les textes du plan doivent venir des modèles ; avec IA, le texte proposé part des mêmes modèles et reste modifiable.",
"5",
"UC-AGT4"
],
"EX-AGT-080": [
"Un membre doit pouvoir demander l'estimation d'un bien de son agence.",
"4",
"UC-AGT5"
],
"EX-AGT-081": [
"Les comparables doivent être des annonces publiées de même type et de même transaction, une par bien, du quartier puis de la ville, publiées ou mises à jour depuis 12 mois au plus.",
"4",
"UC-AGT5"
],
"EX-AGT-082": [
"Les corrections (surface, étage, état) doivent suivre des règles fixes et versionnées, appliquées par le code.",
"4",
"UC-AGT5"
],
"EX-AGT-083": [
"L'estimation doit rendre une fourchette basse, médiane et haute et un prix au m² ; sous trois comparables, aucun chiffre.",
"4",
"UC-AGT5"
],
"EX-AGT-084": [
"L'estimation doit porter une fiabilité Bonne, Moyenne ou Faible, calculée par le code.",
"4",
"UC-AGT5"
],
"EX-AGT-085": [
"Un comparable d'une autre agence ou d'un particulier ne doit sortir du serveur que sous la forme quartier, surface, prix au m².",
"4",
"UC-AGT5"
],
"EX-AGT-086": [
"L'écran et le PDF doivent porter la mention : « Calculé sur des prix affichés, pas sur des prix de vente. »",
"4",
"UC-AGT5"
],
"EX-AGT-087": [
"L'IA peut rédiger l'argumentaire, jamais un chiffre. Un texte qui contient un montant absent du calcul, ou le nom ou la référence d'un autre annonceur, doit être écarté au profit du texte sans IA.",
"4",
"UC-AGT5"
],
"EX-AGT-088": [
"Le PDF doit être aux couleurs de l'agence et ne citer aucun autre annonceur.",
"4",
"UC-AGT5"
],
"EX-AGT-089": [
"Chaque estimation doit garder ses comparables, ses corrections et la version des règles.",
"4",
"UC-AGT5"
],
"EX-AGT-090": [
"Le particulier doit garder son repère de prix actuel, sans PDF et sans texte de l'IA.",
"4",
"UC-AGT5"
],
"EX-AGT-091": [
"Un membre doit pouvoir estimer le bien d'une demande de mandat d'un particulier que son agence peut lire, avant toute annonce : le type, la transaction, la ville, le quartier et la surface viennent de la demande, l'agent saisit l'étage et l'état.",
"4.3",
"UC-AGT5"
],
"EX-AGT-092": [
"L'estimation d'une demande de mandat doit pouvoir remplir « Estimation basse » et « Estimation haute » de la proposition de l'agence, sur un clic de l'agent, qui peut encore les changer ; rien ne part vers le particulier avant « Envoyer la proposition ».",
"4.3",
"UC-AGT5"
],
"EX-AGT-093": [
"Le particulier ne doit lire de l'estimation d'une agence que la fourchette de la proposition et la mention « Calculé sur des prix affichés, pas sur des prix de vente. » quand les deux montants viennent du calcul : ni comparables, ni fiabilité, ni argumentaire, ni PDF remis par Atlas.",
"4.3",
"UC-AGT5"
],
"EX-AGT-094": [
"Le repère de prix du particulier et l'estimation de l'agence doivent lire les mêmes annonces comparables : même quartier d'une annonce, même ancienneté de 12 mois, dirhams seulement, mêmes orthographes du type de bien.",
"4.3",
"UC-AGT5"
],
"EX-AGT-095": [
"Une estimation faite sur une demande de mandat ne doit garder du particulier que le bien confirmé : ni son nom, ni ses coordonnées, ni le numéro de titre foncier. Demande retirée ou compte supprimé, l'agence relit son estimation, sans lien vers la demande.",
"4.3",
"UC-AGT5"
],
"EX-AGT-096": [
"Une annonce publiée par un particulier doit compter comme comparable et ne sortir que sous la forme quartier, surface, prix au m² ; le nom de ce particulier fait partie des noms que l'argumentaire de l'IA n'a pas le droit de citer.",
"4.3",
"UC-AGT5"
],
"EX-AGT-097": [
"module.agent.valuation doit être ouvert par défaut après la semaine des agences pilotes. L'ouverture ne doit allumer l'agent IA d'aucune agence : il reste éteint jusqu'au clic de l'administrateur.",
"4.3",
"Commun"
],
"EX-AGT-098": [
"Une agence dont le niveau n'inclut pas l'estimation doit lire la carte à l'arrêt, avec le niveau qui l'inclut, ne pas avoir l'onglet « Estimation » et recevoir 403 PLAN_UPGRADE_REQUIRED sur chaque route d'estimation.",
"4.3",
"Commun"
],
"EX-AGT-099": [
"Couper le module après usage, pour tout le serveur ou pour une agence, doit garder les estimations et la trace des PDF ; le rouvrir doit les rendre telles qu'elles étaient.",
"4.3",
"Commun"
],
"EX-AGT-100": [
"Avant le flux, Atlas doit contrôler sans IA les champs exigés par chaque portail, les photos, les doublons et un prix hors de la fourchette du quartier.",
"3",
"UC-AGT6"
],
"EX-AGT-101": [
"Atlas doit signaler un flux non lu depuis 48 heures, une annonce encore publiée pour un bien vendu ou loué, et une annonce sans demande depuis 30 jours.",
"3",
"UC-AGT6"
],
"EX-AGT-102": [
"Chaque alerte doit offrir une action en un clic : corriger, dépublier, ignorer ; ignorer exige un motif.",
"3",
"UC-AGT6"
],
"EX-AGT-103": [
"Aucune alerte ne doit modifier ni dépublier une annonce d'elle-même.",
"3",
"UC-AGT6"
],
"EX-AGT-104": [
"Un agent doit voir les alertes de ses annonces ; le manager et l'administrateur, toutes.",
"3",
"UC-AGT6"
],
"EX-AGT-105": [
"L'écran ne doit rien affirmer de ce que le portail a fait du flux au-delà de sa dernière lecture.",
"3",
"UC-AGT6"
],
"EX-AGT-106": [
"Atlas doit proposer un titre et une description par portail, en français et en arabe, à côté de l'original ; rien n'est appliqué sans clic.",
"8",
"UC-AGT6"
],
"EX-AGT-110": [
"L'équipe Atlas doit pouvoir allumer et éteindre l'assistant du portail commun, régler son plafond du jour et son budget du mois ; chaque changement va au journal de la plateforme.",
"6",
"UC-AGT7"
],
"EX-AGT-111": [
"La console doit montrer, par agence, la part des visiteurs transmis rapportée à sa part d'annonces sur les mêmes recherches, sur 30 jours.",
"6",
"UC-AGT7"
],
"EX-AGT-112": [
"L'équipe Atlas ne doit lire, sur une agence, que des volumes et des coûts ; le contenu ne se lit qu'en accès support, en lecture seule.",
"6",
"UC-AGT7"
],
"EX-AGT-113": [
"L'équipe Atlas ne doit pouvoir ni allumer l'agent IA d'une agence, ni accepter l'annexe IA à sa place.",
"1",
"UC-AGT7"
],
"EX-AGT-114": [
"Un signalement fait depuis la conversation doit arriver dans la file existante du modérateur.",
"2",
"UC-AGT7"
],
"EX-AGT-115": [
"Les appels d'IA du mode `ATLAS` doivent être journalisés au nom de l'organisation de la plateforme.",
"7",
"UC-AGT7"
],
"EX-AGT-120": [
"Chaque agent IA doit avoir sa clé de module, coupée par défaut ; coupée, ni menu, ni écran, ni API.",
"1",
"Commun"
],
"EX-AGT-121": [
"Aucune donnée d'un agent IA ne doit être lisible depuis une autre agence, ni par un comptable ; un particulier ne lit que les visiteurs transmis sur ses annonces.",
"1 à 7",
"Commun"
],
"EX-AGT-122": [
"Dans une agence suspendue ou en lecture seule, aucun agent IA ne doit envoyer de message ni appeler un modèle ; l'assistant du portail renvoie au formulaire de contact.",
"1",
"Commun"
],
"EX-AGT-123": [
"Tout appel à un modèle doit porter le code de fonction de son agent IA et suivre R-IA-07 et R-IA-08.",
"4, 7, 8",
"Commun"
],
"EX-AGT-124": [
"Quota d'IA épuisé, un agent IA doit continuer sans IA.",
"1",
"Commun"
],
"EX-AGT-125": [
"Une action validée doit passer par la route habituelle (consentement, lecture seule, validation du manager) : valider ne donne aucun droit de plus.",
"5",
"Commun"
],
"EX-AGT-126": [
"Chaque écran doit respecter le design system (`ds-*`) et WCAG 2.1 AA, en clair et en sombre, de 390 à 1 280 px.",
"1 à 8",
"Commun"
],
"EX-AGT-127": [
"Menu, palette de commandes et titres doivent dire « Agents IA », jamais « Agents » seul.",
"1",
"Commun"
],
"EX-AGT-128": [
"Une agence en essai doit pouvoir allumer l'estimation du bien, sans IA générative : pendant l'essai, l'agent IA reste « Allumé sans IA », l'argumentaire est le texte d'Atlas et aucun modèle n'est appelé.",
"4.3",
"Commun"
]
};
const DS_ICONS = {
"home": "<path d=\"M3 9l9-7 9 7v11a2 2 0 01-2 2H5a2 2 0 01-2-2V9z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"folder": "<path d=\"M22 19a2 2 0 01-2 2H4a2 2 0 01-2-2V5a2 2 0 012-2h5l2 3h9a2 2 0 012 2z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"calendar": "<rect x=\"3\" y=\"4\" width=\"18\" height=\"18\" rx=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M16 2v4M8 2v4M3 10h18\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"tasks": "<path d=\"M9 11l3 3L22 4\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><path d=\"M21 12v7a2 2 0 01-2 2H5a2 2 0 01-2-2V5a2 2 0 012-2h11\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"chart": "<path d=\"M18 20V10M12 20V4M6 20v-6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>",
"settings": "<circle cx=\"12\" cy=\"12\" r=\"3\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M19.4 15a1.65 1.65 0 00.33 1.82l.06.06a2 2 0 11-2.83 2.83l-.06-.06a1.65 1.65 0 00-1.82-.33 1.65 1.65 0 00-1 1.51V21a2 2 0 11-4 0v-.09a1.65 1.65 0 00-1-1.51 1.65 1.65 0 00-1.82.33l-.06.06a2 2 0 11-2.83-2.83l.06-.06a1.65 1.65 0 00.33-1.82 1.65 1.65 0 00-1.51-1H3a2 2 0 110-4h.09a1.65 1.65 0 001.51-1 1.65 1.65 0 00-.33-1.82l-.06-.06a2 2 0 112.83-2.83l.06.06a1.65 1.65 0 001.82.33h.01a1.65 1.65 0 001-1.51V3a2 2 0 114 0v.09a1.65 1.65 0 001 1.51 1.65 1.65 0 001.82-.33l.06-.06a2 2 0 112.83 2.83l-.06.06a1.65 1.65 0 00-.33 1.82v.01a1.65 1.65 0 001.51 1H21a2 2 0 110 4h-.09a1.65 1.65 0 00-1.51 1z\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"plus": "<path d=\"M12 5v14M5 12h14\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"close": "<path d=\"M18 6L6 18M6 6l12 12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"search": "<circle cx=\"11\" cy=\"11\" r=\"8\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M21 21l-4.35-4.35\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"filter": "<path d=\"M22 3H2l8 9.46V19l4 2v-8.54L22 3z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"edit": "<path d=\"M11 4H4a2 2 0 00-2 2v14a2 2 0 002 2h14a2 2 0 002-2v-7\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><path d=\"M18.5 2.5a2.121 2.121 0 013 3L12 15l-4 1 1-4 9.5-9.5z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"trash": "<polyline points=\"3 6 5 6 21 6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/><path d=\"M19 6l-1 14a2 2 0 01-2 2H8a2 2 0 01-2-2L5 6M10 11v6M14 11v6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/><path d=\"M9 6V4a1 1 0 011-1h4a1 1 0 011 1v2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"download": "<path d=\"M21 15v4a2 2 0 01-2 2H5a2 2 0 01-2-2v-4M7 10l5 5 5-5M12 15V3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"refresh": "<path d=\"M23 4v6h-6M1 20v-6h6M3.51 9a9 9 0 0114.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0020.49 15\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"upload": "<path d=\"M21 15v4a2 2 0 01-2 2H5a2 2 0 01-2-2v-4M17 8l-5-5-5 5M12 3v12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"chevron-right": "<path d=\"M9 18l6-6-6-6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"chevron-left": "<path d=\"M15 18l-6-6 6-6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"chevron-down": "<path d=\"M6 9l6 6 6-6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"chevron-up": "<path d=\"M18 15l-6-6-6 6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"more-vertical": "<circle cx=\"12\" cy=\"5\" r=\"1.5\" fill=\"currentColor\"/><circle cx=\"12\" cy=\"12\" r=\"1.5\" fill=\"currentColor\"/><circle cx=\"12\" cy=\"19\" r=\"1.5\" fill=\"currentColor\"/>",
"menu": "<path d=\"M3 6h18M3 12h18M3 18h18\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/>",
"eye": "<path d=\"M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><circle cx=\"12\" cy=\"12\" r=\"3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"image": "<rect x=\"3\" y=\"3\" width=\"18\" height=\"18\" rx=\"2\" ry=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><circle cx=\"8.5\" cy=\"8.5\" r=\"1.5\" fill=\"currentColor\"/><polyline points=\"21 15 16 10 5 21\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"map-pin": "<path d=\"M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0118 0z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><circle cx=\"12\" cy=\"10\" r=\"3\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"maximize": "<path d=\"M8 3H5a2 2 0 00-2 2v3m18 0V5a2 2 0 00-2-2h-3m0 18h3a2 2 0 002-2v-3M3 16v3a2 2 0 002 2h3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"building": "<path d=\"M3 9l9-7 9 7v11a2 2 0 01-2 2H5a2 2 0 01-2-2V9z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/><polyline points=\"9 22 9 12 15 12 15 22\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/>",
"map": "<polygon points=\"1 6 1 22 8 18 16 22 23 18 23 2 16 6 8 2 1 6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><line x1=\"8\" y1=\"2\" x2=\"8\" y2=\"18\" stroke=\"currentColor\" stroke-width=\"1.5\"/><line x1=\"16\" y1=\"6\" x2=\"16\" y2=\"22\" stroke=\"currentColor\" stroke-width=\"1.5\"/>",
"phone": "<path d=\"M22 16.92v3a2 2 0 01-2.18 2 19.79 19.79 0 01-8.63-3.07A19.5 19.5 0 013.07 8.81a19.79 19.79 0 01-3.07-8.68A2 2 0 012.18 2h3a2 2 0 012 1.72c.127.96.361 1.903.7 2.81a2 2 0 01-.45 2.11L6.91 9.91a16 16 0 006.72 6.72l1.27-1.27a2 2 0 012.11-.45c.907.339 1.85.573 2.81.7A2 2 0 0122 16.92z\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"mail": "<path d=\"M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><polyline points=\"22,6 12,13 2,6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/>",
"whatsapp": "<path d=\"M21 11.5a8.38 8.38 0 01-.9 3.8 8.5 8.5 0 01-7.6 4.7 8.38 8.38 0 01-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 01-.9-3.8 8.5 8.5 0 014.7-7.6 8.38 8.38 0 013.8-.9h.5a8.48 8.48 0 018 8v.5z\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"bed": "<path d=\"M3 21V8a2 2 0 012-2h14a2 2 0 012 2v13M3 16h18M3 12h18M8 12V8\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"bath": "<path d=\"M9 6V4a2 2 0 012-2h2a2 2 0 012 2v2M3 11h18v3a5 5 0 01-5 5H8a5 5 0 01-5-5v-3z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/><path d=\"M5 19l-1 3M19 19l1 3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"area": "<rect x=\"3\" y=\"3\" width=\"18\" height=\"18\" rx=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M3 8h4M3 16h4M8 3v4M16 3v4M17 17l4-4M17 21v-4h4\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/>",
"heart": "<path d=\"M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"heart-filled": "<path d=\"M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"currentColor\"/>",
"pin": "<path d=\"M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0118 0z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><circle cx=\"12\" cy=\"10\" r=\"3\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"check": "<polyline points=\"20 6 9 17 4 12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"alert-circle": "<circle cx=\"12\" cy=\"12\" r=\"10\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><line x1=\"12\" y1=\"8\" x2=\"12\" y2=\"12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"12\" y1=\"16\" x2=\"12.01\" y2=\"16\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"/>",
"info": "<circle cx=\"12\" cy=\"12\" r=\"10\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><line x1=\"12\" y1=\"16\" x2=\"12\" y2=\"12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"12\" y1=\"8\" x2=\"12.01\" y2=\"8\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"/>",
"lock": "<rect x=\"5\" y=\"11\" width=\"14\" height=\"10\" rx=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M8 11V7a4 4 0 018 0v4\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"star": "<polygon points=\"12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"user": "<path d=\"M20 21v-2a4 4 0 00-4-4H8a4 4 0 00-4 4v2\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/><circle cx=\"12\" cy=\"7\" r=\"4\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/>",
"users": "<path d=\"M17 21v-2a4 4 0 00-4-4H5a4 4 0 00-4 4v2\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/><circle cx=\"9\" cy=\"7\" r=\"4\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M23 21v-2a4 4 0 00-3-3.87M16 3.13a4 4 0 010 7.75\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" fill=\"none\"/>",
"log-out": "<path d=\"M9 21H5a2 2 0 01-2-2V5a2 2 0 012-2h4M16 17l5-5-5-5M21 12H9\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"bell": "<path d=\"M18 8a6 6 0 10-12 0c0 7-3 9-3 9h18s-3-2-3-9\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><path d=\"M10 21a2 2 0 004 0\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"sms": "<path d=\"M21 15a2 2 0 01-2 2H7l-4 4V5a2 2 0 012-2h14a2 2 0 012 2z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"megaphone": "<path d=\"M3 11v2a1 1 0 001 1h2l3 5h2l-1.5-5H13l6 3V8l-6 3H4a1 1 0 00-1 1z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"monitor": "<rect x=\"3\" y=\"4\" width=\"18\" height=\"12\" rx=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M8 20h8M12 16v4\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"globe": "<circle cx=\"12\" cy=\"12\" r=\"10\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M2 12h20M12 2a15 15 0 010 20M12 2a15 15 0 000 20\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"coin": "<circle cx=\"12\" cy=\"12\" r=\"9\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M9 10c0-1.1.9-2 2-2h2a2 2 0 010 4h-2a2 2 0 000 4h2a2 2 0 002-2M12 7v10\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"clock": "<circle cx=\"12\" cy=\"12\" r=\"10\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><polyline points=\"12 6 12 12 16 14\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"trending-up": "<polyline points=\"23 6 13.5 15.5 8.5 10.5 1 18\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><polyline points=\"17 6 23 6 23 12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"table": "<rect x=\"3\" y=\"4\" width=\"18\" height=\"16\" rx=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M3 9h18M3 14h18M10 4v16\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"paperclip": "<path d=\"M21.44 11.05l-9.19 9.19a6 6 0 01-8.49-8.49l9.19-9.19a4 4 0 015.66 5.66l-9.2 9.19a2 2 0 01-2.83-2.83l8.49-8.48\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"file-pdf": "<path d=\"M14 2H6a2 2 0 00-2 2v16a2 2 0 002 2h12a2 2 0 002-2V8l-6-6z\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\" stroke-linejoin=\"round\"/><path d=\"M14 2v6h6M10 11h4M10 15h4M10 19h4\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"code": "<polyline points=\"16 18 22 12 16 6\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/><polyline points=\"8 6 2 12 8 18\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>",
"pie-chart": "<path d=\"M21 12A9 9 0 006 12\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\" stroke-linecap=\"round\"/><path d=\"M12 3a9 9 0 019 9h-9V3z\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\" stroke-linejoin=\"round\"/>",
"gauge": "<path d=\"M12 2a10 10 0 0110 10\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\" stroke-linecap=\"round\"/><path d=\"M12 12l6-4\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"bars-asc": "<path d=\"M4 20V12M10 20V8M16 20V4\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"moon": "<path d=\"M21 12.79A9 9 0 1111.21 3 7 7 0 0021 12.79z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"sun": "<circle cx=\"12\" cy=\"12\" r=\"5\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><line x1=\"12\" y1=\"1\" x2=\"12\" y2=\"3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"12\" y1=\"21\" x2=\"12\" y2=\"23\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"4.22\" y1=\"4.22\" x2=\"5.64\" y2=\"5.64\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"18.36\" y1=\"18.36\" x2=\"19.78\" y2=\"19.78\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"1\" y1=\"12\" x2=\"3\" y2=\"12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"21\" y1=\"12\" x2=\"23\" y2=\"12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"4.22\" y1=\"19.78\" x2=\"5.64\" y2=\"18.36\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><line x1=\"18.36\" y1=\"5.64\" x2=\"19.78\" y2=\"4.22\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"keyboard": "<rect x=\"2\" y=\"6\" width=\"20\" height=\"12\" rx=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><line x1=\"6\" y1=\"10\" x2=\"6.01\" y2=\"10\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"/><line x1=\"10\" y1=\"10\" x2=\"10.01\" y2=\"10\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"/><line x1=\"14\" y1=\"10\" x2=\"14.01\" y2=\"10\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"/><line x1=\"18\" y1=\"10\" x2=\"18.01\" y2=\"10\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"/><line x1=\"6\" y1=\"14\" x2=\"18\" y2=\"14\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/>",
"help-circle": "<circle cx=\"12\" cy=\"12\" r=\"10\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M9.09 9a3 3 0 015.83 1c0 2-3 3-3 3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><line x1=\"12\" y1=\"17\" x2=\"12.01\" y2=\"17\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\"/>",
"sparkle": "<path d=\"M12 2l2.09 5.26L19.5 9l-5.41 1.74L12 16l-2.09-5.26L4.5 9l5.41-1.74L12 2z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><path d=\"M19 15l.97 2.03L22 18l-2.03.97L19 21l-.97-2.03L16 18l2.03-.97L19 15z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><path d=\"M5 15l.65 1.35L7 17l-1.35.65L5 19l-.65-1.35L3 17l1.35-.65L5 15z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"send": "<line x1=\"22\" y1=\"2\" x2=\"11\" y2=\"13\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/><polygon points=\"22 2 15 22 11 13 2 9 22 2\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"inbox": "<polyline points=\"22 12 16 12 14 15 10 15 8 12 2 12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><path d=\"M5.45 5.11L2 12v6a2 2 0 002 2h16a2 2 0 002-2v-6l-3.45-6.89A2 2 0 0016.76 4H7.24a2 2 0 00-1.79 1.11z\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"target": "<circle cx=\"12\" cy=\"12\" r=\"10\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><circle cx=\"12\" cy=\"12\" r=\"4\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"currentColor\"/>",
"arrow-right": "<line x1=\"5\" y1=\"12\" x2=\"19\" y2=\"12\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\"/><polyline points=\"12 5 19 12 12 19\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"copy": "<rect x=\"9\" y=\"9\" width=\"13\" height=\"13\" rx=\"2\" ry=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" fill=\"none\"/><path d=\"M5 15H4a2 2 0 01-2-2V4a2 2 0 012-2h9a2 2 0 012 2v1\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"mic": "<path d=\"M12 2a3 3 0 00-3 3v7a3 3 0 006 0V5a3 3 0 00-3-3zM19 10v2a7 7 0 01-14 0v-2M12 19v3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"mic-off": "<path d=\"M2 2l20 20M9 9v3a3 3 0 005 2.24M15 9.34V5a3 3 0 00-5.94-.6M5 10v2a7 7 0 0011.9 5M19 10v2a7 7 0 01-.11 1.23M12 19v3\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"video": "<rect x=\"2\" y=\"6\" width=\"14\" height=\"12\" rx=\"2\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/><path d=\"M16 10.5l6-3.5v10l-6-3.5\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"video-off": "<path d=\"M2 2l20 20M10.5 6H14a2 2 0 012 2v2.5l6-3.5v10M16 16a2 2 0 01-2 2H4a2 2 0 01-2-2V8a2 2 0 012-2\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"hand": "<path d=\"M18 11V6a2 2 0 00-4 0M14 10V4a2 2 0 00-4 0v2M10 10.5V6a2 2 0 00-4 0v8M18 8a2 2 0 114 0v6a8 8 0 01-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 012.83-2.82L7 15\" stroke=\"currentColor\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\"/>",
"selector": "ds-icon",
"template": "\n    <svg\n      [attr.width]=\"size\"\n      [attr.height]=\"size\"\n      viewBox=\"0 0 24 24\"\n      fill=\"none\"\n      [attr.aria-hidden]=\"ariaLabel ? null : 'true'\"\n      [attr.aria-label]=\"ariaLabel || null\"\n      [attr.role]=\"ariaLabel ? 'img' : null\"\n      class=\"ds-icon\"\n      [class]=\"'ds-icon--' + size\"\n      [innerHTML]=\"svgContent\">\n    </svg>\n  "
};
const AR_REPO = {
"Une question ? L’assistant répond": "سؤال؟ المساعد يجيب",
"Fermer l’assistant": "إغلاق المساعد",
"Assistant automatique, sans IA : il répond seulement avec ce qui est écrit sur les annonces. Rien n’est gardé tant que vous ne demandez pas à être recontacté(e).": "مساعد آلي بدون ذكاء اصطناعي: يجيب فقط بما هو مكتوب في الإعلانات. لا يُحفظ أي شيء ما لم تطلب أن يتم التواصل معك.",
"Vous": "أنت",
"Assistant": "المساعد",
"Assistant Atlas": "مساعد Atlas",
"Assistant de {agence}": "مساعد {agence}",
"Questions sur cette annonce": "أسئلة حول هذا الإعلان",
"Le prix": "الثمن",
"Surface et pièces": "المساحة والغرف",
"Le quartier": "الحي",
"Les équipements": "التجهيزات",
"Autres informations": "معلومات أخرى",
"L’adresse exacte": "العنوان الدقيق",
"Le prix est-il négociable ?": "هل الثمن قابل للتفاوض؟",
"Être recontacté(e)": "أريد أن يتم التواصل معي",
"Chercher un autre bien": "البحث عن عقار آخر",
"Chercher un bien": "البحث عن عقار",
"Les étapes d’un achat": "مراحل الشراء",
"Les étapes d’une location": "مراحل الكراء",
"Vous cherchez à": "تبحث عن",
"Budget maximum": "الميزانية القصوى",
"Peu importe": "لا يهم",
"Voir tous les résultats": "عرض جميع النتائج",
"Recommencer la recherche": "إعادة البحث",
"Autre chose": "شيء آخر",
"Votre message": "رسالتك",
"Écrivez votre message…": "اكتب رسالتك…",
"Conversation": "المحادثة",
"Réponses automatiques, sans IA": "أجوبة آلية، بدون ذكاء اصطناعي",
"C’est noté : votre message partira avec votre demande.": "تم التسجيل: ستُرسل رسالتك مع طلبك.",
"Je ne trouve pas d’annonce dans cette ville. Choisissez une ville de la liste, ou « Toutes les villes ».": "لا أجد إعلانات في هذه المدينة. اختر مدينة من القائمة أو «جميع المدن».",
"Je n’ai pas compris ce montant. Écrivez-le en dirhams, par exemple {exemple}.": "لم أفهم هذا المبلغ. اكتبه بالدرهم، مثلاً {exemple}.",
"Écrivez un nombre de pièces, par exemple 3.": "اكتب عدد الغرف، مثلاً 3.",
"Envoyer": "إرسال",
"Votre demande sera transmise à {annonceur}, avec vos questions et vos messages sur cette annonce.": "سيُرسَل طلبك إلى {annonceur}، مع أسئلتك ورسائلك حول هذا الإعلان.",
"Un téléphone ou un e-mail suffit.": "يكفي رقم هاتف أو بريد إلكتروني.",
"Envoi…": "جارٍ الإرسال…",
"Transmettre ma demande": "إرسال طلبي",
"son propriétaire": "مالكه",
"Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je réponds d’après la fiche de cette annonce.": "مرحباً، أنا المساعد الآلي لـ {agence}، ولست شخصاً. أجيب انطلاقاً من بطاقة هذا الإعلان.",
"Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je réponds d’après la fiche de cette annonce, publiée par {annonceur}.": "مرحباً، أنا المساعد الآلي لـ Atlas، ولست شخصاً. أجيب انطلاقاً من بطاقة هذا الإعلان الذي نشره {annonceur}.",
"Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je réponds seulement sur les annonces de {agence}.": "مرحباً، أنا المساعد الآلي لـ {agence}، ولست شخصاً. أجيب فقط عن إعلانات {agence}.",
"Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je vous aide à trouver un bien parmi ses annonces.": "مرحباً، أنا المساعد الآلي لـ {agence}، ولست شخصاً. أساعدك على إيجاد عقار من بين إعلاناتها.",
"Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je vous aide à trouver un bien parmi les annonces publiées sur Atlas.": "مرحباً، أنا المساعد الآلي لـ Atlas، ولست شخصاً. أساعدك على إيجاد عقار من بين الإعلانات المنشورة على Atlas.",
"En général : visite, accord sur le prix avec le vendeur, compromis de vente avec une avance, puis acte définitif chez le notaire une fois le financement obtenu. L’annonceur vous précise ce qui vaut pour son bien.": "بشكل عام: زيارة، ثم الاتفاق على الثمن مع البائع، ثم وعد بالبيع مع تسبيق، ثم العقد النهائي لدى الموثق بعد الحصول على التمويل. يوضح لك المعلن ما ينطبق على عقاره.",
"En général : visite, dossier (pièce d’identité, justificatifs de revenus), contrat de bail, caution, puis remise des clés avec un état des lieux. L’annonceur vous précise ce qui vaut pour son bien.": "بشكل عام: زيارة، ثم ملف (بطاقة التعريف، ما يثبت الدخل)، ثم عقد الكراء والضمانة، ثم تسليم المفاتيح مع محضر حالة العقار. يوضح لك المعلن ما ينطبق على عقاره.",
"J’ouvre la réservation en ligne : choisissez un créneau libre.": "أفتح الحجز عبر الإنترنت: اختر موعداً متاحاً.",
"Les visites de cette annonce ne se réservent pas en ligne. Laissez vos coordonnées : l’annonceur vous propose un créneau.": "لا يمكن حجز زيارة هذا الإعلان عبر الإنترنت. اترك معلومات الاتصال بك وسيقترح عليك المعلن موعداً.",
"Avec votre accord, je transmets à {annonceur} votre demande, avec vos questions et vos messages sur cette annonce.": "بموافقتك، أرسل إلى {annonceur} طلبك، مع أسئلتك ورسائلك حول هذا الإعلان.",
"Je réponds seulement avec ce qui est écrit sur la fiche. Je peux transmettre votre question à {annonceur} si vous laissez vos coordonnées.": "أجيب فقط بما هو مكتوب في البطاقة. يمكنني إرسال سؤالك إلى {annonceur} إذا تركت معلومات الاتصال بك.",
"Je réponds seulement avec ce qui est écrit sur les annonces. Ouvrez une annonce pour transmettre votre question à son annonceur.": "أجيب فقط بما هو مكتوب في الإعلانات. افتح إعلاناً لإرسال سؤالك إلى صاحبه.",
"Vous cherchez à acheter ou à louer ?": "هل تبحث عن الشراء أم الكراء؟",
"Dans quelle ville ?": "في أي مدينة؟",
"Quel budget maximum ?": "ما هي ميزانيتك القصوى؟",
"Combien de pièces ?": "كم عدد الغرف؟",
"{n} annonce(s) correspondent. Les plus récentes :": "{n} إعلان(ات) مطابقة. الأحدث:",
"Aucune annonce ne correspond pour l’instant. Essayez un autre budget ou une autre ville.": "لا يوجد إعلان مطابق حالياً. جرّب ميزانية أخرى أو مدينة أخرى.",
"La recherche n’a pas répondu. Réessayez dans un instant.": "لم يستجب البحث. أعد المحاولة بعد لحظة.",
"C’est transmis à {annonceur}. Vous serez recontacté(e) par téléphone, WhatsApp ou e-mail.": "تم الإرسال إلى {annonceur}. سيتم التواصل معك عبر الهاتف أو واتساب أو البريد الإلكتروني.",
"Prix affiché sur la fiche : {prix}.": "الثمن المعروض في البطاقة: {prix}.",
"La fiche n’indique pas de prix.": "لا تذكر البطاقة أي ثمن.",
"{n} m²": "{n} م²",
"D’après la fiche : {details}.": "حسب البطاقة: {details}.",
"La fiche n’indique ni la surface ni le nombre de pièces.": "لا تذكر البطاقة المساحة ولا عدد الغرف.",
"D’après la fiche, le bien est à {quartier}, {ville}.": "حسب البطاقة، يوجد العقار في {quartier}، {ville}.",
"D’après la fiche, le bien est à {ville} ; le quartier n’est pas indiqué.": "حسب البطاقة، يوجد العقار في {ville}؛ والحي غير مذكور.",
"La fiche n’indique pas le quartier.": "لا تذكر البطاقة الحي.",
"L’adresse exacte est donnée par l’annonceur.": "يقدّم المعلن العنوان الدقيق.",
"Équipements indiqués sur la fiche : {liste}.": "التجهيزات المذكورة في البطاقة: {liste}.",
"La fiche n’indique pas d’équipements.": "لا تذكر البطاقة أي تجهيزات.",
"Autres informations de la fiche : {liste}.": "معلومات أخرى من البطاقة: {liste}.",
"La fiche ne donne pas d’autres informations.": "لا تقدم البطاقة معلومات أخرى.",
"Je ne parle ni de remise ni de négociation : seul l’annonceur peut vous répondre sur le prix.": "لا أتحدث عن التخفيض ولا عن التفاوض: المعلن وحده يمكنه أن يجيبك عن الثمن.",
"Je ne donne pas l’adresse exacte. L’annonceur vous la communique, par exemple pour la visite.": "لا أقدّم العنوان الدقيق. يمنحك إياه المعلن، مثلاً عند الزيارة.",
"Acheter": "شراء",
"Louer": "كراء",
"Toutes les villes": "جميع المدن",
"Votre nom": "اسمك",
"Téléphone (WhatsApp)": "الهاتف (واتساب)",
"Email": "البريد الإلكتروني",
"Annuler": "إلغاء",
"Fermer": "إغلاق",
"Réserver une visite": "احجز زيارة",
"Cochez la case pour accepter d’être recontacté(e).": "ضعوا علامة في الخانة لقبول التواصل معكم.",
"Vérifié Atlas": "موثّق من Atlas",
"Tanger": "طنجة",
"Casablanca": "الدار البيضاء",
"Rabat": "الرباط",
"Marrakech": "مراكش",
"Appartement": "شقة",
"Villa": "فيلا",
"Rechercher": "بحث",
"Annonces": "الإعلانات",
"Accueil": "الرئيسية",
"Indiquez votre nom.": "أدخلوا اسمكم.",
"Téléphone": "الهاتف",
"Vérifié": "موثّق"
};
