import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Meta, Title } from '@angular/platform-browser';

/**
 * Page « Sécurité et données » (vague 2 du plan « 5 CRM »). Règle : rien que le code ne fasse, et
 * aucune affirmation sur l'hébergeur, le pays d'hébergement, une certification ou une déclaration
 * qui ne soit pas encore vraie. Vérifié sur master :
 * - séparation des agences : `HibernateFilterInterceptor` (filtre par `org_id`, jeton sans agence refusé) ;
 * - connexion : serveur d'identité Keycloak, Paramètres → Sécurité (`security-settings.component.ts`) ;
 * - rôles : Administrateur, Manager, Agent ; « chaque agent ne voit que ses dossiers » ;
 * - journal détaillé par dossier (onglet Activité, `AuditEventApiService`) ;
 * - export : JSON, administrateur, lien limité dans le temps et en nombre de téléchargements,
 *   sans les fichiers des documents ni les clés et secrets (`export-donnees-settings.component.ts`).
 * Hébergeur, pays d'hébergement, sous-traitants, durées de conservation et récépissé CNDP :
 * à publier ici quand ils seront connus.
 */
@Component({
  selector: 'app-securite',
  templateUrl: './securite.component.html',
  styleUrls: ['./securite.component.scss'],
  imports: [RouterLink],
})
export class SecuriteComponent {
  readonly blocks = [
    {
      title: 'Chaque agence chez elle',
      points: [
        'Les données d’une agence ne sont visibles que par ses membres : chaque requête est filtrée sur l’agence de la personne connectée.',
        'Une connexion qui ne porte aucune agence est refusée.',
      ],
    },
    {
      title: 'Des comptes protégés',
      points: [
        'La connexion passe par un serveur d’identité dédié, qui gère les mots de passe.',
        'Chaque membre peut activer la double authentification et voir les appareils connectés à son compte, dans Paramètres → Sécurité.',
        'Un compte par personne : l’historique dit qui a fait quoi.',
      ],
      help: { label: 'Sécuriser votre compte', route: '/biz/aide/securite-du-compte' },
    },
    {
      title: 'Chacun voit ce qui le concerne',
      points: [
        'Trois rôles : Administrateur, Manager et Agent.',
        'Un réglage réserve à chaque agent ses propres dossiers ; managers et administrateur gardent la vue d’ensemble.',
        'Les réglages sensibles sont réservés à l’administrateur : WhatsApp Business, accès API, abonnement, export des données.',
        'Un compte désactivé ne se connecte plus, et ses dossiers restent dans l’agence.',
      ],
      help: { label: 'Inviter l’équipe et choisir les rôles', route: '/biz/aide/inviter-equipe' },
    },
    {
      title: 'Une trace de chaque changement',
      points: [
        'Chaque dossier garde son journal détaillé : changements de statut, messages, modifications, avec leur auteur et leur date.',
        'Le consentement du client à être contacté sur WhatsApp s’enregistre dans son dossier.',
      ],
    },
    {
      title: 'Vos données, que vous emportez',
      points: [
        'L’administrateur exporte toutes les données de l’agence dans un fichier : annonces, dossiers et leur historique, contacts, activités, messages, rendez-vous, tâches, consentements et liste des documents.',
        'Le lien de téléchargement expire et ne sert qu’un nombre limité de fois. Les fichiers des documents ne sont pas dans l’export, ni les clés et secrets.',
        'La liste des leads s’exporte aussi en CSV.',
      ],
      help: { label: 'Abonnement, factures et export des données', route: '/biz/aide/abonnement-et-export' },
    },
  ];

  /** Ce qui n'est pas encore publiable : dit tel quel plutôt que deviné. */
  readonly toPublish = [
    'L’hébergeur et le pays où les données sont hébergées',
    'Les sous-traitants qui traitent des données pour Atlas Immobilier',
    'Les durées de conservation',
    'Le numéro de récépissé de la Commission nationale de contrôle de la protection des données à caractère personnel (CNDP)',
  ];

  constructor() {
    inject(Title).setTitle('Sécurité et données — Atlas Immobilier');
    inject(Meta).updateTag({
      name: 'description',
      content: 'Comment Atlas Immobilier protège les données des agences : séparation des agences, double authentification, rôles, journal des dossiers et export des données.',
    });
  }
}
