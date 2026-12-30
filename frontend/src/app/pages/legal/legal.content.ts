import { Block, h2, p, ul } from '../vitrine/ressources/ressources.model';

/**
 * Pages légales EN BROUILLON. L'entité juridique, l'adresse de contact définitive et les
 * numéros (RC, ICE, récépissé CNDP) ne sont pas encore connus : chaque inconnue est écrite
 * entre crochets et s'affiche surlignée. Ne rien inventer ici : remplacer un crochet seulement
 * par une information réelle et vérifiée, puis retirer `draft` une fois le texte relu par un juriste.
 */
export interface LegalDoc {
  slug: string;
  title: string;
  summary: string;
  draft: boolean;
  updated: string;
  blocks: Block[];
}

const RESPONSABLE = '[Raison sociale de l’éditeur, à compléter]';
const CONTACT = '[adresse de contact définitive, à compléter]';

export const LEGAL_DOCS: LegalDoc[] = [
  {
    slug: 'mentions-legales',
    title: 'Mentions légales',
    summary: 'Qui édite le site Atlas Immobilier et qui l’héberge.',
    draft: true,
    updated: '13 décembre 2026',
    blocks: [
      h2('Éditeur du site'),
      ul(
        `Raison sociale : ${RESPONSABLE}`,
        'Forme juridique et capital : [à compléter]',
        'Siège social : [adresse du siège, à compléter]',
        'Registre de commerce : [numéro RC et tribunal, à compléter]',
        'ICE : [à compléter]',
        'Identifiant fiscal : [à compléter]',
        'Directeur de la publication : [nom et qualité, à compléter]',
        `Contact : ${CONTACT}`,
      ),
      h2('Hébergement'),
      ul(
        'Hébergeur : [nom de l’hébergeur, à compléter]',
        'Adresse : [adresse de l’hébergeur, à compléter]',
      ),
      h2('Propriété intellectuelle'),
      p('Les textes, visuels, logos et éléments graphiques du site sont la propriété de leur éditeur ou de ses partenaires. Leur reproduction sans autorisation écrite préalable n’est pas permise. Les annonces publiées sur le portail restent sous la responsabilité de l’agence ou du particulier qui les publie.'),
      h2('Données personnelles'),
      p('Le traitement des données personnelles est décrit dans la politique de confidentialité.'),
    ],
  },
  {
    slug: 'confidentialite',
    title: 'Politique de confidentialité',
    summary: 'Quelles données le site et l’outil traitent, pourquoi, et comment exercer vos droits (loi 09-08).',
    draft: true,
    updated: '13 décembre 2026',
    blocks: [
      h2('Responsable du traitement'),
      p(`${RESPONSABLE}, [adresse du siège]. Contact pour toute question sur vos données : ${CONTACT}.`),
      p('Déclaration auprès de la CNDP : [numéro de récépissé, à compléter après dépôt]. Transfert de données hors du Maroc : [numéro d’autorisation ou de notification, à compléter le cas échéant].'),
      h2('Les données traitées'),
      ul(
        'Visiteurs du portail qui demandent une visite ou écrivent à une agence : nom, téléphone, e-mail et message. Ces informations sont transmises à l’agence qui publie l’annonce, pour cette demande.',
        'Visiteurs qui s’abonnent aux alertes WhatsApp : numéro de téléphone et critères de recherche. Le numéro sert uniquement à ces alertes et n’est pas transmis aux agences.',
        'Propriétaires inscrits : identité, coordonnées, biens et demandes de mandat.',
        'Professionnels qui écrivent depuis la vitrine (contact, démo) : nom, agence, coordonnées et message.',
        'Utilisateurs de l’espace Pro : identité, coordonnées professionnelles, rôle et journal de connexion.',
      ),
      h2('Les données que les agences mettent dans l’outil'),
      p('Une agence abonnée enregistre dans Atlas les données de ses propres clients (acquéreurs, locataires, propriétaires). Pour ces données, l’agence est responsable du traitement et [éditeur] agit pour son compte comme sous-traitant, dans les conditions du contrat d’abonnement. Les demandes concernant ces données sont à adresser à l’agence.'),
      h2('Finalités'),
      ul(
        'Fournir le portail, l’espace propriétaire et l’espace Pro.',
        'Transmettre une demande de visite ou de contact à l’agence concernée.',
        'Envoyer les alertes demandées par la personne.',
        'Répondre aux demandes reçues par la vitrine et gérer les abonnements des agences.',
        'Assurer la sécurité du service.',
      ),
      h2('Destinataires et sous-traitants'),
      p('Les données sont accessibles aux personnes habilitées de [éditeur] et, pour les demandes qui les concernent, aux agences. Prestataires techniques : [liste à compléter : hébergement, envoi des messages WhatsApp (Meta), envoi des e-mails, autres].'),
      h2('Durées de conservation'),
      p('[Durées à définir par type de données et à reprendre de la déclaration CNDP.]'),
      h2('Vos droits'),
      p(`Conformément à la loi 09-08, vous pouvez accéder à vos données, les faire rectifier et vous opposer à leur traitement pour un motif légitime, ainsi qu’à leur utilisation à des fins de prospection. Écrivez à ${CONTACT}. Vous pouvez aussi vous adresser à la CNDP (www.cndp.ma).`),
    ],
  },
  {
    slug: 'conditions-utilisation',
    title: 'Conditions d’utilisation du portail',
    summary: 'Les règles d’usage du portail d’annonces et de l’espace propriétaire.',
    draft: true,
    updated: '13 décembre 2026',
    blocks: [
      h2('Objet'),
      p(`Ces conditions encadrent l’utilisation du portail Atlas Immobilier, édité par ${RESPONSABLE} : recherche d’annonces, demandes de visite, alertes et espace propriétaire.`),
      h2('Les annonces'),
      p('Les annonces sont publiées par des agences ou des particuliers, qui sont responsables de leur contenu, de leur exactitude et de la disponibilité des biens. [Éditeur] vérifie certaines annonces et certains comptes mais ne garantit pas chaque information publiée.'),
      h2('Votre utilisation'),
      ul(
        'Fournir des informations exactes lors d’une demande ou d’une inscription.',
        'Ne pas publier de contenu illicite, trompeur ou qui porte atteinte aux droits d’autrui.',
        'Ne pas collecter de façon automatisée les annonces ou les coordonnées affichées.',
      ),
      h2('Responsabilité'),
      p('[Clause de responsabilité à rédiger avec un juriste.]'),
      h2('Droit applicable'),
      p('[Droit applicable et juridiction compétente, à valider avec un juriste.]'),
      h2('Contact'),
      p(`Pour toute question : ${CONTACT}.`),
    ],
  },
  {
    slug: 'conditions-abonnement',
    title: 'Conditions générales d’abonnement',
    summary: 'Les conditions de l’abonnement des agences à l’outil Atlas Immobilier.',
    draft: true,
    updated: '13 décembre 2026',
    blocks: [
      h2('Objet'),
      p(`Ces conditions régissent l’abonnement d’une agence immobilière ou d’un promoteur (« le client ») au logiciel Atlas Immobilier, fourni par ${RESPONSABLE} (« l’éditeur »).`),
      h2('Offres et prix'),
      p('Quatre offres sont proposées : Essentiel, Agence, Premium et Réseau. Le prix est fixé par utilisateur et par mois, multiplié par le nombre d’utilisateurs que le client choisit. Les offres diffèrent par leurs fonctions et leurs quotas, décrits sur la page Tarifs. Les prix en vigueur sont affichés hors taxes sur la page Tarifs. [Conditions de révision des prix, à compléter.]'),
      h2('Essai'),
      p('Chaque agence dispose d’un essai gratuit de 14 jours à partir de la création de son compte, sans moyen de paiement demandé.'),
      h2('Paiement et facturation'),
      p('L’abonnement se paie par carte ou par virement, mensuellement ou annuellement. [Échéances, délai de paiement et conséquences d’un retard, à compléter.]'),
      h2('Durée et résiliation'),
      p('[Durée d’engagement, reconduction et préavis de résiliation, à compléter.]'),
      h2('Données du client'),
      ul(
        'Le client reste propriétaire des données qu’il enregistre et responsable de leur traitement vis-à-vis de ses propres clients, y compris de sa déclaration auprès de la CNDP.',
        'L’éditeur traite ces données pour le compte du client, uniquement pour fournir le service. [Clauses de sous-traitance, sécurité et confidentialité, à compléter.]',
        'L’administrateur de l’agence peut à tout moment exporter les données de l’agence depuis Paramètres → Export des données.',
      ),
      h2('Services de tiers'),
      p('WhatsApp Business, les portails de diffusion (Mubawab, Avito) et les agendas externes sont des services de tiers, soumis à leurs propres conditions. Leur disponibilité ne dépend pas de l’éditeur.'),
      h2('Disponibilité et support'),
      p('[Engagements de disponibilité et modalités du support, à compléter.]'),
      h2('Droit applicable'),
      p('[Droit applicable et juridiction compétente, à valider avec un juriste.]'),
    ],
  },
  {
    slug: 'cookies',
    title: 'Cookies et stockage local',
    summary: 'Ce que le site enregistre dans votre navigateur.',
    draft: true,
    updated: '13 décembre 2026',
    blocks: [
      p('Dans sa version actuelle, le site ne charge aucun outil de publicité ni de mesure d’audience. Il enregistre seulement dans votre navigateur ce qui est nécessaire à son fonctionnement.'),
      h2('Ce qui est enregistré'),
      ul(
        'Vos préférences d’affichage : thème clair ou sombre, langue du portail.',
        'Votre session de connexion à l’espace Pro ou à l’espace propriétaire, tant que vous restez connecté.',
        'Vos préférences dans l’espace Pro (affichage, recherches récentes).',
        'Le service de connexion dépose ses propres cookies techniques, nécessaires pour vous identifier.',
      ),
      p('Ces éléments ne servent pas à vous suivre sur d’autres sites. Vous pouvez les effacer depuis les réglages de votre navigateur ; vous serez alors déconnecté et vos préférences reviendront aux valeurs par défaut.'),
      h2('Évolutions'),
      p('Si un outil de mesure d’audience ou un service tiers déposant des cookies est ajouté, cette page sera mise à jour et votre accord sera demandé lorsque c’est nécessaire. [Cookies éventuellement déposés par l’hébergeur ou le réseau de diffusion, à vérifier.]'),
    ],
  },
];
