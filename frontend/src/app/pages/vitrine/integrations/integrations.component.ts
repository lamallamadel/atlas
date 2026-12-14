import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Meta, Title } from '@angular/platform-browser';

/**
 * Page « Intégrations » (vague 3 du plan « 5 CRM », action 14). Règle : seulement ce que
 * l'application relie vraiment aujourd'hui, vérifié sur master :
 * - WhatsApp Business par l'API de Meta (`integrations/WhatsAppConfigController`, Paramètres →
 *   WhatsApp Business, administrateur) ;
 * - flux XML Mubawab et Avito (`PublicApiV1Controller` /syndication/*, `FeedPublicationService`,
 *   Paramètres → Intégrations) ;
 * - agenda : abonnement iCal (carte « Mon agenda ») ; connexion directe Google / Microsoft
 *   (`calendar/`) seulement quand elle est activée pour l'agence ;
 * - API : clés d'API (Paramètres → Accès API), lecture des dossiers sur /api/public/v1/dossiers.
 *   Les webhooks s'enregistrent mais seul l'événement de test part : ils restent dans « pas encore » ;
 * - fichiers : import de leads en CSV, export des leads et export complet de l'agence.
 */
@Component({
  selector: 'app-integrations',
  templateUrl: './integrations.component.html',
  styleUrls: ['./integrations.component.scss'],
  imports: [RouterLink],
})
export class IntegrationsComponent {
  readonly items = [
    {
      name: 'WhatsApp Business',
      kind: 'Messagerie',
      what: 'Vos agents écrivent aux clients depuis leur dossier, par l’API officielle de Meta. Les réponses arrivent dans le dossier et l’historique reste dans l’agence.',
      setup: 'L’administrateur relie le compte WhatsApp Business de l’agence dans Paramètres → WhatsApp Business.',
      help: { label: 'Écrire au client sur WhatsApp depuis son dossier', route: '/biz/aide/whatsapp-dans-le-dossier' },
    },
    {
      name: 'Mubawab',
      kind: 'Diffusion d’annonces',
      what: 'Atlas tient à jour un flux de vos annonces publiées, photos comprises, que Mubawab lit régulièrement.',
      setup: 'Paramètres → Intégrations, carte Mubawab : créez l’adresse du flux et transmettez-la à Mubawab, selon votre contrat avec le portail.',
      help: { label: 'Diffuser vos annonces sur Mubawab et Avito', route: '/biz/aide/diffuser-mubawab-avito' },
    },
    {
      name: 'Avito Immobilier',
      kind: 'Diffusion d’annonces',
      what: 'Le même flux, au format attendu par Avito Immobilier. La carte montre le nombre d’annonces du flux et la dernière lecture par le portail.',
      setup: 'Paramètres → Intégrations, carte Avito Immobilier.',
      help: { label: 'Diffuser vos annonces sur Mubawab et Avito', route: '/biz/aide/diffuser-mubawab-avito' },
    },
    {
      name: 'Google Agenda, Outlook, Apple Calendrier',
      kind: 'Agenda',
      what: 'Chaque membre abonne son agenda habituel à ses rendez-vous Atlas. L’abonnement est en lecture : les rendez-vous se créent dans Atlas.',
      setup: 'Paramètres → Intégrations, carte « Mon agenda ». La connexion directe à Google Agenda ou Outlook se règle dans Paramètres → Agenda quand elle est activée pour votre agence.',
      help: { label: 'Voir vos rendez-vous dans votre agenda', route: '/biz/aide/agenda' },
    },
    {
      name: 'Accès API',
      kind: 'Vos outils',
      what: 'Une clé d’API permet à vos outils de lire les dossiers de l’agence.',
      setup: 'L’administrateur crée et révoque les clés dans Paramètres → Accès API : une clé ouvre les données de l’agence.',
    },
    {
      name: 'Excel et CSV',
      kind: 'Fichiers',
      what: 'Vos leads s’importent depuis un fichier CSV. La liste des leads et l’ensemble des données de l’agence s’exportent.',
      setup: 'La page Changer d’outil donne la marche à suivre et le modèle de fichier.',
      help: { label: 'Changer d’outil', route: '/biz/changer-d-outil' },
    },
  ];

  /** Ce qui n'existe pas encore, dit tel quel. */
  readonly notYet = [
    'Les webhooks qui préviennent vos outils d’un nouveau dossier ou d’un changement d’étape : l’abonnement existe, les événements ne partent pas encore.',
    'La publication directe sur Facebook ou Instagram.',
    'Le lien avec un logiciel de comptabilité.',
  ];

  constructor() {
    inject(Title).setTitle('Intégrations — Atlas Immobilier');
    inject(Meta).updateTag({
      name: 'description',
      content: 'Ce qu’Atlas Immobilier relie aujourd’hui : WhatsApp Business, Mubawab, Avito, votre agenda, une API et vos fichiers Excel ou CSV.',
    });
  }
}
