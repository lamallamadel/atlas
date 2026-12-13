import { Collection, h2, ol, p, tip, ul } from './ressources.model';

/**
 * Cours CRM pour agents immobiliers : contenu pédagogique général, utile même sans Atlas.
 * Pas d'argument commercial ici ; la leçon 6 n'est pas un avis juridique et le dit.
 */
export const COURS_CRM: Collection = {
  key: 'cours-crm',
  basePath: '/biz/cours-crm',
  eyebrow: 'Cours CRM',
  title: 'Le CRM expliqué aux agents immobiliers',
  lead: 'Six leçons courtes et pratiques sur le suivi des clients, la relance, les mandats et WhatsApp. Elles valent avec n’importe quel outil, même un carnet.',
  metaDescription: 'Cours gratuits pour agents immobiliers au Maroc : pipeline, qualification des leads, relance, mandats, WhatsApp et loi 09-08.',
  minutesLabel: 'min de lecture',
  sections: [
    {
      title: 'Les bases',
      articles: [
        {
          slug: 'pourquoi-un-crm',
          title: 'Leçon 1 · Ce qu’un CRM change dans une agence',
          summary: 'Un CRM n’est pas un logiciel de plus : c’est la mémoire commune de l’agence.',
          minutes: 4,
          blocks: [
            p('Dans beaucoup d’agences, le suivi des clients vit dans le téléphone de chaque agent : contacts WhatsApp, notes vocales, captures d’écran. Tant que l’agent est là, ça marche. Le jour où il part en congé ou quitte l’agence, ses clients partent avec lui.'),
            h2('Ce qu’apporte un CRM'),
            ul(
              'Une fiche par client, avec tout l’historique, lisible par l’équipe.',
              'Une liste claire de qui attend une réponse aujourd’hui.',
              'Des chiffres simples : combien de contacts, combien de visites, combien de ventes, et où ça bloque.',
            ),
            h2('Ce qu’un CRM ne fait pas'),
            p('Il ne vend pas à votre place et il ne remplace pas le terrain. Un CRM rempli à moitié est pire qu’un carnet : on ne lui fait plus confiance. La règle d’or est simple : ce qui n’est pas dans le CRM n’existe pas.'),
            tip('Commencez petit : un mois où chaque nouveau contact a sa fiche vaut mieux qu’un grand import de vieux fichiers.'),
          ],
        },
        {
          slug: 'construire-son-pipeline',
          title: 'Leçon 2 · Construire un pipeline qui ressemble à vos ventes',
          summary: 'Cinq ou six étapes définies par un fait vérifiable, pas par une impression.',
          minutes: 5,
          blocks: [
            p('Le pipeline est la suite d’étapes qu’un client traverse, du premier contact à la signature. Il sert à voir d’un coup d’œil où en est chaque dossier et où l’agence perd ses clients.'),
            h2('Une étape = un fait'),
            p('Chaque étape doit se reconnaître sans discussion. « Client chaud » est une impression ; « visite faite » est un fait. Par exemple :'),
            ol(
              'Nouveau : le contact est arrivé.',
              'En qualification : un premier échange a eu lieu.',
              'Qualifié : projet, budget et délai sont connus.',
              'Visite ou rendez-vous fixé.',
              'Offre ou réservation.',
              'Gagné ou perdu, avec la raison.',
            ),
            h2('Les erreurs fréquentes'),
            ul(
              'Trop d’étapes : personne ne les tient à jour.',
              'Des dossiers « en cours » depuis six mois : fermez-les en perdu, avec la raison.',
              'Un pipeline différent par agent : les chiffres de l’agence ne veulent plus rien dire.',
            ),
            tip('Une fois par semaine, regardez l’étape où les dossiers s’accumulent. C’est là que se trouve votre meilleure marge de progrès.'),
          ],
        },
        {
          slug: 'qualifier-un-lead',
          title: 'Leçon 3 · Qualifier un lead en cinq questions',
          summary: 'Projet, budget, financement, délai, décideurs : ce qu’il faut savoir avant la première visite.',
          minutes: 4,
          blocks: [
            p('Qualifier, c’est vérifier qu’un contact a un vrai projet que vous pouvez servir. Cela évite les visites inutiles et montre au client que vous l’écoutez.'),
            h2('Les cinq questions'),
            ol(
              'Le projet : achat, location, investissement ? Quel type de bien, quel quartier, quelles conditions non négociables ?',
              'Le budget : quel montant maximum, frais compris ?',
              'Le financement : apport, crédit déjà accordé ou en cours, vente d’un autre bien ?',
              'Le délai : quand faut-il avoir les clés, et pourquoi cette date ?',
              'Les décideurs : qui d’autre doit voir le bien avant de décider ?',
            ),
            p('Notez les réponses dans la fiche du client, avec ses mots. Un « pas avant la rentrée » écrit vaut mieux qu’une étoile de priorité.'),
            tip('Posez les questions au fil de la conversation, pas comme un formulaire. Un client qui se sent interrogé se ferme.'),
          ],
        },
        {
          slug: 'art-de-la-relance',
          title: 'Leçon 4 · L’art de la relance',
          summary: 'Répondre vite, relancer avec une raison, savoir s’arrêter.',
          minutes: 4,
          blocks: [
            p('La plupart des clients ne disent pas non : ils arrêtent de répondre. Une bonne relance remet la conversation en route sans forcer.'),
            h2('Trois règles'),
            ul(
              'Répondre vite au premier message : c’est souvent l’agence la plus rapide qui obtient la visite.',
              'Relancer avec une raison : un nouveau bien, une baisse de prix, une question précise. « Vous avez du nouveau ? » n’en est pas une.',
              'Savoir s’arrêter : après deux ou trois relances sans réponse, proposez au client de reprendre contact quand il le souhaite, et classez le dossier.',
            ),
            h2('Un rythme simple'),
            ol(
              'Le jour même : réponse personnelle au premier message.',
              'Deux ou trois jours après une proposition : une question sur ce qu’il en a pensé.',
              'Une semaine plus tard : un bien différent ou une information utile.',
            ),
            tip('Respectez toujours un « non merci » ou un « ne me contactez plus » : notez-le dans la fiche pour que personne dans l’agence ne relance.'),
          ],
        },
      ],
    },
    {
      title: 'Mandats et relation client',
      articles: [
        {
          slug: 'rentrer-et-tenir-ses-mandats',
          title: 'Leçon 5 · Rentrer et tenir ses mandats',
          summary: 'Un mandat écrit et clair protège le propriétaire, l’acheteur et l’agence.',
          minutes: 5,
          blocks: [
            p('Le mandat est l’accord par lequel un propriétaire confie la vente ou la location de son bien à une agence. Sans écrit, la commission et le rôle de chacun restent discutables.'),
            h2('Ce qu’un bon mandat précise'),
            ul(
              'Le bien et son prix demandé.',
              'Le type de mandat : simple (le propriétaire peut confier le bien à d’autres agences) ou exclusif (une seule agence).',
              'La durée et la façon d’y mettre fin.',
              'La commission : pourcentage ou forfait, et qui la paie.',
              'Ce que l’agence s’engage à faire : photos, diffusion, visites, comptes rendus.',
            ),
            h2('Tenir le mandat'),
            p('Un propriétaire qui n’a pas de nouvelles pense que rien ne se passe. Envoyez un compte rendu régulier : nombre de demandes, visites faites, retours des visiteurs, offres reçues. C’est ce compte rendu qui transforme un mandat simple en exclusivité la fois suivante.'),
            tip('Faites relire votre modèle de mandat par un professionnel du droit : cette leçon décrit de bonnes pratiques, pas des obligations légales.'),
          ],
        },
        {
          slug: 'whatsapp-et-loi-09-08',
          title: 'Leçon 6 · WhatsApp et loi 09-08 : les bons réflexes',
          summary: 'Les données de vos clients sont un fichier : informer, demander l’accord pour la prospection, respecter les refus.',
          minutes: 6,
          blocks: [
            p('Au Maroc, la loi 09-08 protège les personnes dont on traite les données personnelles. Le fichier clients d’une agence en fait partie : noms, téléphones, projets, budgets.'),
            h2('Les principes à retenir'),
            ul(
              'Informer : dire au client qui garde ses données, pourquoi et comment exercer ses droits.',
              'Les droits du client : accès, rectification et opposition. Il peut demander ce que vous savez de lui et vous demander d’arrêter.',
              'La prospection par e-mail : la loi demande en principe le consentement préalable de la personne.',
              'La déclaration : un fichier clients se déclare à la CNDP, l’autorité marocaine de protection des données.',
            ),
            h2('WhatsApp au quotidien'),
            ul(
              'Écrivez d’abord à ceux qui vous ont contacté ou qui ont accepté d’être recontactés.',
              'Utilisez un compte professionnel au nom de l’agence plutôt que le numéro personnel d’un agent.',
              'Pas de messages groupés à des inconnus : c’est mal reçu et WhatsApp peut bloquer le numéro.',
              'Notez dans la fiche le refus d’un client, pour que personne ne lui réécrive.',
            ),
            p('WhatsApp Business limite aussi les messages libres à 24 heures après le dernier message du client ; au-delà, il faut un modèle de message approuvé par Meta.'),
            tip('Cette leçon résume des principes généraux et n’est pas un avis juridique. Pour votre propre fichier, référez-vous au site de la CNDP ou à un avocat.'),
          ],
        },
      ],
    },
  ],
};
