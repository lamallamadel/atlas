import { Collection, h2, ol, p, tip, ul } from './ressources.model';

/**
 * Centre d'aide. Chaque article décrit un écran ou un réglage qui existe dans l'espace Pro
 * (libellés repris de l'application : navigation.ts, app.routes.ts, Paramètres).
 */
export const AIDE: Collection = {
  key: 'aide',
  basePath: '/biz/aide',
  eyebrow: 'Centre d’aide',
  title: 'Comment pouvons-nous vous aider ?',
  lead: 'Des réponses courtes aux questions les plus fréquentes, écrites par l’équipe Atlas Immobilier à partir des écrans de l’outil.',
  metaDescription: 'Centre d’aide Atlas Immobilier : démarrer l’essai, inviter l’équipe, suivre les dossiers, WhatsApp, diffusion Mubawab et Avito, bourse aux mandats.',
  minutesLabel: 'min de lecture',
  sections: [
    {
      title: 'Bien démarrer',
      articles: [
        {
          slug: 'creer-compte-essai',
          title: 'Créer le compte de l’agence et démarrer l’essai',
          summary: 'L’essai dure 14 jours à partir de la création de l’agence, sans carte bancaire.',
          minutes: 2,
          blocks: [
            p('L’ouverture du compte se demande depuis la vitrine, avec le bouton « Demander une démo ». L’équipe Atlas Immobilier vous recontacte, crée l’agence, puis vous envoie un e-mail pour choisir votre mot de passe. Ce premier compte est celui de l’administrateur de l’agence.'),
            h2('Ce que comprend l’essai'),
            ul(
              'Toutes les fonctions de l’outil : il n’y a pas de version réduite pendant l’essai.',
              'Une durée de 14 jours, comptée à partir de la création de l’agence par l’équipe Atlas Immobilier.',
              'Aucune carte bancaire demandée pour commencer.',
            ),
            h2('Après l’essai'),
            p('L’administrateur choisit l’offre et le nombre d’utilisateurs dans Paramètres → Abonnement : Essentiel, Agence, Premium ou Réseau. Le prix est fixé par utilisateur et par mois ; chaque offre ajoute des fonctions et des quotas à la précédente, comme le détaille la page Tarifs.'),
            tip('Commencez par compléter Paramètres → Informations (nom, ville, coordonnées de l’agence) : ces informations servent à votre page publique et à la bourse aux mandats.'),
          ],
        },
        {
          slug: 'inviter-equipe',
          title: 'Inviter l’équipe et choisir les rôles',
          summary: 'Trois rôles : Administrateur, Manager et Agent, avec la possibilité de limiter chaque agent à ses propres dossiers.',
          minutes: 3,
          blocks: [
            p('Les membres de l’agence se gèrent dans Paramètres → Équipe. L’administrateur et les managers y invitent leurs collègues, changent un rôle ou désactivent un compte.'),
            h2('Les trois rôles'),
            ul(
              'Administrateur : tous les réglages de l’agence, dont l’abonnement, WhatsApp Business et l’export des données.',
              'Manager : l’équipe, les rapports et la validation des passages de statut demandés par les agents.',
              'Agent : ses dossiers, ses annonces, ses relances et son agenda.',
            ),
            h2('Limiter l’accès aux dossiers'),
            p('Le réglage « Chaque agent ne voit que ses dossiers » réserve à chaque agent les dossiers qui lui sont attribués. Les managers et l’administrateur gardent la vue sur toute l’agence.'),
            tip('Un compte désactivé ne se connecte plus, mais ses dossiers restent dans l’agence : vous pouvez les réattribuer.'),
          ],
        },
        {
          slug: 'distribution-leads',
          title: 'Choisir comment les leads sont distribués',
          summary: 'File partagée, agent de l’annonce ou tour de rôle : un réglage décide qui reçoit chaque nouveau contact.',
          minutes: 2,
          blocks: [
            p('Quand un client écrit depuis le portail ou une annonce, Atlas crée un dossier. Le réglage de distribution, dans Paramètres → Équipe, décide à quel agent il revient.'),
            ul(
              'File partagée : le dossier reste « à attribuer » et le premier agent disponible le prend.',
              'Agent de l’annonce : le dossier va à l’agent qui a publié l’annonce ; à défaut, au tour de rôle.',
              'Tour de rôle : chaque dossier va à l’agent qui attend un nouveau dossier depuis le plus longtemps.',
            ),
            tip('Dans une petite équipe où chacun suit ses biens, « Agent de l’annonce » évite les doublons. Dans une équipe d’accueil, le tour de rôle répartit la charge.'),
          ],
        },
      ],
    },
    {
      title: 'Au quotidien',
      articles: [
        {
          slug: 'suivre-un-dossier',
          title: 'Suivre un dossier, du premier contact à la signature',
          summary: 'Chaque client a un dossier qui avance par étapes : Nouveau, En qualification, Qualifié, Visite planifiée, puis Gagné ou Perdu.',
          minutes: 3,
          blocks: [
            p('Le menu Dossiers regroupe vos clients en cours, gagnés et perdus, en liste ou en colonnes par étape. Un dossier réunit les coordonnées du client, ses échanges, ses rendez-vous et les biens qui lui ont été proposés.'),
            h2('La fiche d’un dossier'),
            p('En haut, le nom du client, les boutons d’appel et la ligne des étapes : l’étape en cours est marquée, et les étapes permises se choisissent d’un clic. La fiche a six onglets : Suivi, Rendez-vous, Compromis et documents, Personnes et accords, Espace client, Activité. Le troisième prend le nom du type de dossier : « Bail et documents » pour une location, « Mandat et documents » pour un mandat.'),
            p('L’onglet Suivi montre à gauche le projet du client, son prochain rendez-vous et vos notes, au centre les échanges, et à droite les biens qui lui correspondent. « Envoyer » propose un bien au client et « Visite » planifie la visite, sans quitter le dossier.'),
            p('Selon le type du dossier, la fiche liste les pièces attendues : « Pièces de l’acquéreur », « Pièces du locataire » ou « Pièces du bien ». Une pièce passe à « Reçue » quand vous déposez son fichier dans le troisième onglet en la choisissant, ou quand vous la déclarez « Vue sur place » après avoir vu l’original. Une pièce manquante ne bloque aucune étape. L’administrateur de l’agence règle la liste dans « Règles des dossiers ».'),
            p('Sur un mandat de vente, la carte « Prix et positionnement » situe le prix dans l’estimation de l’agence, donne le net vendeur et l’écart au prix au m² des annonces comparables. « Renseigner l’estimation » enregistre votre fourchette : elle reste à l’agence, le propriétaire ne la voit pas. Sur un mandat de location, la carte « Conditions de location » montre les charges, le dépôt demandé au locataire, la durée minimale du bail et la date de disponibilité : ce sont celles de l’annonce du bien, et les modifier ici les modifie sur l’annonce.'),
            h2('Les étapes d’un dossier'),
            ol(
              'Nouveau : le contact vient d’arriver.',
              'En qualification : vous échangez pour comprendre le projet.',
              'Qualifié : le besoin, le budget et le délai sont connus.',
              'Visite planifiée : une visite est prévue.',
              'Gagné ou Perdu : le dossier est clos, avec son issue.',
            ),
            p('Un mandat de vente a ses propres étapes : Mandat à signer, Mandat signé, En commercialisation, Visite planifiée, Visite effectuée, Offre reçue, Négociation, Compromis signé, puis Gagné ou Perdu.'),
            p('Un mandat de location suit les mêmes étapes jusqu’aux visites, puis : Candidature reçue, Dossier complet, Accord du bailleur, Bail signé, puis Gagné ou Perdu.'),
            h2('Les passages à valider'),
            p('Selon les règles de l’agence, certains changements de statut demandés par un agent attendent l’accord d’un manager. Ils apparaissent dans Activité → Passages à valider.'),
            tip('Quand vous classez un dossier en Perdu, indiquez la raison : c’est elle qui rend utiles les rapports « Dossiers gagnés et perdus ».'),
          ],
        },
        {
          slug: 'whatsapp-dans-le-dossier',
          title: 'Écrire au client sur WhatsApp depuis son dossier',
          summary: 'Les messages partent réellement sur WhatsApp, par l’API officielle de Meta, et restent dans le dossier.',
          minutes: 3,
          blocks: [
            p('Une fois le compte WhatsApp Business de l’agence relié, chaque agent écrit au client depuis l’onglet Suivi de son dossier, où les échanges occupent la colonne du centre. Toute l’équipe voit ainsi l’historique, même si l’agent change.'),
            h2('Relier le compte de l’agence'),
            p('L’administrateur relie le compte WhatsApp Business de l’agence (Meta) dans Paramètres → Intégrations, carte WhatsApp Business. Ce réglage lui est réservé : les clés donnent le droit d’écrire aux clients au nom de l’agence.'),
            h2('La règle des 24 heures'),
            p('WhatsApp autorise les messages libres pendant 24 heures après le dernier message du client. Au-delà, WhatsApp refuse les messages libres : il faut attendre que le client réécrive ou utiliser un modèle de message approuvé.'),
            h2('Le consentement du client'),
            p('Depuis le dossier, vous pouvez envoyer au client un lien de consentement. Si le client vous a écrit dans les dernières 24 heures, le lien part par WhatsApp ; sinon, copiez-le et transmettez-le autrement.'),
            tip('Le suivi des messages en attente, des échecs et des quotas se trouve dans Administration → Suivi des envois.'),
          ],
        },
        {
          slug: 'relances-et-visites',
          title: 'Ne laisser aucun client sans réponse',
          summary: 'La page Relances et visites liste les clients qui attendent une réponse et les visites à planifier.',
          minutes: 2,
          blocks: [
            p('Activité → Relances et visites rassemble, toutes annonces confondues, les clients qui ont répondu à une proposition de bien, les visites demandées et les visites prévues.'),
            ul(
              'Le filtre « Mes clients » montre vos dossiers ; « Toute l’agence » montre ceux de l’équipe.',
              'Une proposition restée sans réponse affiche sa date d’envoi.',
              'Quand un créneau libre a été proposé, il apparaît sur la ligne du client.',
            ),
            p('Quand la page affiche « Rien ne vous attend », tous les clients ont eu une réponse.'),
            tip('Ouvrez cette page en début et en fin de journée : c’est la liste la plus courte entre un contact et un rendez-vous.'),
          ],
        },
        {
          slug: 'appels',
          title: 'Noter et passer les appels',
          summary: 'Chaque appel se note dans le dossier ; avec le compte Twilio de l’agence, l’agent appelle le client avec le numéro de l’agence.',
          minutes: 2,
          blocks: [
            p('Les boutons d’appel sont en haut de chaque dossier. L’agent appelle depuis son téléphone, puis note l’appel : sens, issue, durée et ce qui s’est dit.'),
            ul(
              'Cochez « À rappeler » pour créer une tâche de rappel à votre nom, à la date choisie.',
              'Un appel noté compte comme premier contact avec le client, dans les rapports aussi.',
            ),
            h2('Appeler avec le numéro de l’agence'),
            p('Quand l’administrateur a relié le compte Twilio de l’agence dans Paramètres → Intégrations, carte Téléphonie, le bouton « Appeler avec le numéro de l’agence » apparaît. Atlas fait d’abord sonner votre téléphone, puis appelle le client : il voit le numéro de l’agence, pas le vôtre. L’appel est noté seul dans le dossier.'),
            tip('Renseignez votre numéro de téléphone dans Paramètres → Profil : c’est lui qu’Atlas fait sonner.'),
          ],
        },
      ],
    },
    {
      title: 'Annonces et mandats',
      articles: [
        {
          slug: 'diffuser-mubawab-avito',
          title: 'Diffuser vos annonces sur Mubawab et Avito',
          summary: 'Atlas produit un flux XML de vos annonces publiées, que le portail lit régulièrement.',
          minutes: 3,
          blocks: [
            p('La diffusion se fait par flux : Atlas tient à jour une adresse privée qui contient vos annonces publiées, photos comprises. Le portail lit cette adresse régulièrement et reprend vos annonces.'),
            h2('Mettre en place la diffusion'),
            ol(
              'Ouvrez Paramètres → Intégrations.',
              'Sur la carte Mubawab ou Avito Immobilier, cliquez sur « Créer l’adresse du flux ».',
              'Transmettez cette adresse à votre interlocuteur chez le portail, selon les conditions de votre contrat avec lui.',
              'Revenez sur la carte : elle affiche le nombre d’annonces du flux et la date de la dernière lecture par le portail.',
            ),
            p('La diffusion dépend de votre accord avec chaque portail : Atlas fournit le flux, le portail décide de ses propres règles de publication.'),
            tip('Gardez l’adresse du flux pour l’agence : elle suffit à lire vos annonces. Si elle a circulé, créez-en une nouvelle.'),
          ],
        },
        {
          slug: 'bourse-aux-mandats',
          title: 'Recevoir des mandats par la bourse aux mandats',
          summary: 'Des propriétaires décrivent leur bien et choisissent une agence parmi les propositions reçues.',
          minutes: 4,
          blocks: [
            p('La bourse aux mandats met en relation des propriétaires qui cherchent une agence et les agences vérifiées de leur ville. Elle se trouve dans Immobilier → Bourse aux mandats, sur une seule page en quatre onglets : Bourse, Demandes directes, Mes propositions et Mandats. Le nombre affiché sur un onglet compte ce qui attend une réponse de l’agence.'),
            h2('Faire vérifier l’agence'),
            p('La bourse est réservée aux agences contrôlées par l’équipe Atlas Immobilier : c’est la promesse faite aux propriétaires. Pour demander la vérification, l’administrateur ou un manager complète le profil et les zones de l’agence, puis indique son registre de commerce et son ICE.'),
            h2('Répondre à une demande'),
            ol(
              'Ouvrez une demande : la fiche du propriétaire et du bien y est anonymisée.',
              'Dans le formulaire à côté de la demande, choisissez le type de mandat et la commission (pourcentage du prix ou forfait), et qui la paie. Un texte commencé est gardé si vous regardez une autre demande.',
              'Envoyez la proposition : le propriétaire est prévenu. Une demande directe, adressée à votre seule agence, affiche sa date limite de réponse.',
            ),
            p('Quand le propriétaire retient votre agence, le mandat passe dans l’onglet Mandats : coordonnées, avancement de la signature et de l’annonce, puis offres d’achat à transmettre au propriétaire.'),
            tip('Votre indice de performance (délai de proposition, mandats menés à terme…) se compare à la médiane des agences de vos villes, et vous choisissez de le montrer ou non aux propriétaires.'),
          ],
        },
      ],
    },
    {
      title: 'Compte, agenda et abonnement',
      articles: [
        {
          slug: 'agenda',
          title: 'Voir vos rendez-vous Atlas dans votre agenda',
          summary: 'Abonnez votre Google Agenda, Outlook ou Apple Calendrier à l’adresse iCal de votre agenda Atlas.',
          minutes: 2,
          blocks: [
            p('Dans Paramètres → Intégrations, la carte « Mon agenda » crée une adresse personnelle qui contient vos rendez-vous Atlas à venir.'),
            ul(
              'Google Agenda : « Autres agendas », « + », « À partir de l’URL ».',
              'Outlook : « Ajouter un calendrier », « S’abonner à partir du web ».',
              'Apple Calendrier : « Fichier », « Nouvel abonnement ».',
            ),
            p('L’agenda se met à jour seul, parfois avec quelques heures de décalage selon l’application. L’abonnement est en lecture : les rendez-vous se créent et se modifient dans Atlas.'),
            tip('Quand la connexion directe à Google Agenda ou Outlook est proposée pour votre agence, elle se règle dans Paramètres → Agenda.'),
          ],
        },
        {
          slug: 'securite-du-compte',
          title: 'Sécuriser votre compte',
          summary: 'Mot de passe, double authentification et appareils connectés se gèrent dans Paramètres → Sécurité.',
          minutes: 2,
          blocks: [
            p('Paramètres → Sécurité permet de changer votre mot de passe, d’activer la double authentification et de voir les appareils connectés à votre compte.'),
            ul(
              'Activez la double authentification, surtout pour les comptes administrateur.',
              'Déconnectez un appareil que vous ne reconnaissez pas.',
              'Ne partagez pas un compte entre plusieurs agents : chaque membre a le sien, et l’historique des dossiers reste juste.',
            ),
          ],
        },
        {
          slug: 'abonnement-et-export',
          title: 'Abonnement, factures et export des données',
          summary: 'L’administrateur choisit l’offre, paie par carte ou par virement et peut exporter toutes les données de l’agence.',
          minutes: 2,
          blocks: [
            p('Paramètres → Abonnement montre votre offre, son paiement par carte ou par virement, et vos factures. Le choix de l’offre revient à l’administrateur.'),
            h2('Exporter les données de l’agence'),
            p('Paramètres → Export des données produit un fichier avec toutes les données de l’agence, pour les garder ou les reprendre ailleurs. Cette fonction est réservée à l’administrateur.'),
            tip('Les prix et le détail des offres sont sur la page Tarifs.'),
          ],
        },
      ],
    },
  ],
};
