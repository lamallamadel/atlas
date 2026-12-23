import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { vitrinePageMeta } from '../shared/page-meta';

/**
 * Page « Intégrations » (vague 3 du plan « 5 CRM », action 14). Règle : seulement ce que
 * l'application relie vraiment aujourd'hui, vérifié sur master :
 * - WhatsApp Business par l'API de Meta (`integrations/WhatsAppConfigController`, Paramètres →
 *   WhatsApp Business, administrateur) ;
 * - flux XML Mubawab et Avito (`PublicApiV1Controller` /syndication/*, `FeedPublicationService`,
 *   Paramètres → Intégrations) ;
 * - agenda : abonnement iCal (carte « Mon agenda ») ; connexion directe Google / Microsoft
 *   (`calendar/`) seulement quand elle est activée pour l'agence ;
 * - l'API publique (`publicapi/`, SF-20) : clés dans Paramètres → Accès API, leads, notes, lecture
 *   des annonces et rendez-vous, webhooks ; ouverte à toutes les agences depuis le lot 3.5
 *   (EX-API-017), documentée sur `/biz/api`. Les applications Zapier et Make n'existent pas encore :
 *   elles ne sont pas nommées ;
 * - fichiers : import de leads en CSV, export des leads et export complet de l'agence ;
 * - téléphonie : compte Twilio de l'agence (`voice/`, carte Téléphonie de Paramètres → Intégrations) ;
 * - applications privées de l'agence par OAuth (`oauthapps/`, SF-28, Paramètres → Applications).
 * Pas nommés tant qu'ils ne sont pas ouverts aux agences : Claude et ChatGPT par MCP (SF-29),
 * Odoo (SF-25), Gmail, Outlook, Drive et la vague C (SF-17 à SF-24).
 */
@Component({
  selector: 'app-integrations',
  templateUrl: './integrations.component.html',
  styleUrls: ['./integrations.component.scss'],
  imports: [RouterLink, TranslatePipe],
})
export class IntegrationsComponent {
  readonly items = [
    {
      name: 'WhatsApp Business',
      kind: 'Messagerie',
      what: 'Vos agents écrivent aux clients depuis leur dossier, par l’API officielle de Meta. Les réponses arrivent dans le dossier et l’historique reste dans l’agence.',
      setup: 'L’administrateur relie le compte WhatsApp Business de l’agence dans Paramètres → Intégrations, carte WhatsApp Business.',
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
      name: 'Twilio',
      kind: 'Téléphonie',
      what: 'Vos agents appellent les clients avec le numéro de l’agence : Atlas fait sonner le téléphone de l’agent, puis appelle le client. L’appel est noté seul dans le dossier.',
      setup: 'L’administrateur relie le compte Twilio de l’agence dans Paramètres → Intégrations, carte Téléphonie.',
      help: { label: 'Noter et passer les appels', route: '/biz/aide/appels' },
    },
    {
      name: 'API et webhooks',
      kind: 'Vos propres outils',
      what: 'Le site de l’agence ou un outil d’automatisation crée des leads dans Atlas, lit les annonces publiées et les rendez-vous, et reçoit les nouveaux dossiers, messages et rendez-vous dès qu’ils arrivent.',
      setup: 'L’administrateur crée une clé et ses webhooks dans Paramètres → Accès API. Un outil développé pour l’agence peut aussi se relier par OAuth, depuis Paramètres → Applications : chaque membre autorise l’outil, puis retire son autorisation quand il veut.',
      help: { label: 'Lire la documentation de l’API', route: '/biz/api' },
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
    'La publication directe sur Facebook ou Instagram.',
    'Le lien avec un logiciel de comptabilité.',
  ];

  constructor() {
    vitrinePageMeta(() => ({
      title: 'Intégrations',
      description: 'Ce qu’Atlas Immobilier relie aujourd’hui : WhatsApp Business, Mubawab, Avito, votre agenda, la téléphonie Twilio, l’API et vos fichiers Excel ou CSV.',
    }));
  }
}
