import { Collection, h2, ol, p, tip, ul } from './ressources.model';

/**
 * Formation à l'outil : un parcours de prise en main en cinq modules, avec un exercice
 * concret par module. Les écrans cités existent dans l'espace Pro.
 */
export const FORMATION: Collection = {
  key: 'formation',
  basePath: '/biz/formation',
  eyebrow: 'Formation à l’outil',
  title: 'Prendre en main Atlas en cinq modules',
  lead: 'Un parcours court pour l’administrateur, les managers et les agents. Chaque module se termine par un exercice à faire dans votre espace Pro, pendant l’essai.',
  metaDescription: 'Formation Atlas Immobilier : installer l’agence, traiter un lead, publier et diffuser une annonce, organiser sa journée, piloter l’équipe.',
  minutesLabel: 'min',
  sections: [
    {
      title: 'Pour l’administrateur',
      articles: [
        {
          slug: 'installer-agence',
          title: 'Module 1 · Installer l’agence',
          summary: 'Informations, équipe, distribution des leads, WhatsApp et diffusion : les réglages à faire une fois.',
          minutes: 30,
          blocks: [
            p('Ce module s’adresse à l’administrateur. À la fin, l’agence est prête à recevoir ses premiers clients.'),
            h2('Étapes'),
            ol(
              'Paramètres → Informations : identité de l’agence et profil public.',
              'Paramètres → Équipe : invitez les membres, choisissez leur rôle et le mode de distribution des leads.',
              'Paramètres → Intégrations, carte WhatsApp Business : reliez le compte de l’agence.',
              'Paramètres → Intégrations : créez les adresses de flux Mubawab et Avito si vous diffusez sur ces portails.',
              'Paramètres → Sécurité : activez la double authentification sur votre compte.',
            ),
            h2('Exercice'),
            p('Invitez un collègue comme Agent, choisissez « Agent de l’annonce » comme distribution, puis vérifiez dans Paramètres → Équipe que son compte apparaît avec le bon rôle.'),
            tip('Si vous n’avez pas encore de compte WhatsApp Business, faites le reste : l’agence peut travailler, et WhatsApp se branche ensuite.'),
          ],
        },
      ],
    },
    {
      title: 'Pour toute l’équipe',
      articles: [
        {
          slug: 'traiter-un-lead',
          title: 'Module 2 · Traiter un lead de bout en bout',
          summary: 'Du contact entrant au rendez-vous : qualifier, répondre sur WhatsApp, faire avancer le dossier.',
          minutes: 25,
          blocks: [
            p('Un lead est un contact qui ne connaît pas encore votre agence. Ce module suit un dossier de son arrivée jusqu’à la visite.'),
            h2('Étapes'),
            ol(
              'Ouvrez le dossier depuis Dossiers ou depuis l’alerte reçue.',
              'Passez-le en « En qualification » et notez ce que vous apprenez du projet.',
              'Répondez au client sur WhatsApp depuis le dossier, dans les 24 heures qui suivent son message.',
              'Quand le besoin, le budget et le délai sont connus, passez-le en « Qualifié ».',
              'Dans l’onglet Suivi, proposez un bien avec « Envoyer », planifiez la visite avec « Visite », puis passez le dossier en « Visite planifiée ».',
            ),
            h2('Exercice'),
            p('Créez un dossier de test à votre nom, faites-le avancer jusqu’à « Visite planifiée », puis retrouvez la visite dans votre Agenda.'),
            tip('Le premier message compte : un client qui reçoit une réponse rapide et personnelle compare moins les agences.'),
          ],
        },
        {
          slug: 'publier-une-annonce',
          title: 'Module 3 · Publier et diffuser une annonce',
          summary: 'Créer l’annonce, la mettre en ligne sur le portail Atlas Immobilier et dans vos flux.',
          minutes: 20,
          blocks: [
            p('Une annonce part en brouillon, puis passe en ligne quand elle est prête. Une annonce en ligne apparaît sur le portail Atlas Immobilier et dans les flux de diffusion de l’agence.'),
            h2('Étapes'),
            ol(
              'Immobilier → Annonces, « Nouvelle annonce » : remplissez les cinq étapes, Infos de base, Localisation, Caractéristiques, Photos, puis Description et publication. Un clic sur le nom d’une étape faite y ramène, sans perdre la saisie.',
              'Relisez la description à la dernière étape, puis publiez l’annonce.',
              'Dans Paramètres → Intégrations, vérifiez que le nombre d’annonces du flux a augmenté.',
              'Revenez sur l’annonce : elle montre les acheteurs compatibles parmi vos dossiers.',
            ),
            h2('Exercice'),
            p('Publiez une annonce de test, retrouvez-la sur le portail, puis remettez-la en brouillon ou archivez-la.'),
            tip('De bonnes photos et un prix au m² cohérent avec le quartier font plus pour une annonce que la longueur du texte.'),
          ],
        },
        {
          slug: 'journee-type',
          title: 'Module 4 · La journée type d’un agent',
          summary: 'Accueil, Relances et visites, Agenda, Tâches : l’ordre qui évite d’oublier un client.',
          minutes: 15,
          blocks: [
            p('Atlas est pensé pour qu’un agent sache en quelques secondes ce qui l’attend. Voici une routine simple.'),
            h2('Le matin'),
            ol(
              'Accueil : indicateurs, derniers dossiers et actions rapides.',
              'Activité → Relances et visites : traitez d’abord les clients qui attendent une réponse.',
              'Agenda : vérifiez les visites du jour.',
            ),
            h2('Le soir'),
            ul(
              'Repassez sur Relances et visites jusqu’à « Rien ne vous attend ».',
              'Notez dans chaque dossier ce qui s’est dit aujourd’hui.',
              'Créez une tâche pour ce qui n’a pas de date dans l’agenda.',
            ),
            h2('Raccourcis clavier'),
            p('Sur ordinateur : g puis h pour l’Accueil, g puis d pour les Dossiers, g puis a pour les Annonces, g puis c pour l’Agenda, g puis t pour les Tâches.'),
            h2('Exercice'),
            p('Pendant une journée de l’essai, suivez cette routine et comptez les clients relancés.'),
          ],
        },
      ],
    },
    {
      title: 'Pour les managers',
      articles: [
        {
          slug: 'piloter-agence',
          title: 'Module 5 · Piloter l’agence',
          summary: 'Valider les passages, lire les rapports et comprendre où les dossiers s’arrêtent.',
          minutes: 20,
          blocks: [
            p('Les managers et l’administrateur ont un menu Pilotage. Il sert à décider où mettre l’effort de l’équipe.'),
            ul(
              'Activité → Passages à valider : les changements de statut demandés par les agents.',
              'Pilotage → Rapports : les indicateurs de l’agence.',
              'Pilotage → Parcours des dossiers : où les dossiers s’arrêtent, de l’arrivée à la signature (si le module est activé pour l’agence).',
              'Pilotage → Dossiers gagnés et perdus : pourquoi l’agence gagne et perd des dossiers (si le module est activé).',
            ),
            h2('Une revue hebdomadaire en 20 minutes'),
            ol(
              'Regardez l’étape où le plus de dossiers s’arrêtent.',
              'Lisez les raisons de perte de la semaine.',
              'Choisissez une seule action pour la semaine suivante, et dites-la à l’équipe.',
            ),
            h2('Exercice'),
            p('Ouvrez Rapports et notez trois chiffres de départ. Vous les comparerez à la fin de l’essai.'),
          ],
        },
      ],
    },
  ],
};
