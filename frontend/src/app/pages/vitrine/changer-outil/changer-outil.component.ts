import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Meta, Title } from '@angular/platform-browser';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';

/**
 * Page « Changer d'outil » (vague 2 du plan « 5 CRM »). Ne décrit que l'import qui existe :
 * leads en CSV (backend `LeadImportService` : en-tête name,phone,email,source,lead_source,notes,
 * score ; name, phone et source obligatoires ; doublons repérés par le téléphone). Les annonces,
 * l'historique des échanges et les documents ne s'importent pas encore.
 */
@Component({
  selector: 'app-changer-outil',
  templateUrl: './changer-outil.component.html',
  styleUrls: ['./changer-outil.component.scss'],
  imports: [RouterLink],
})
export class ChangerOutilComponent {
  readonly templateFile = 'assets/vitrine/modele-import-leads.csv';

  /** Colonnes du fichier, dans l'ordre du modèle, telles que le serveur les lit. */
  readonly columns = [
    { name: 'name', required: true, desc: 'Nom du client, 255 caractères au plus.' },
    { name: 'phone', required: true, desc: 'Téléphone du client. Il sert aussi à repérer les doublons.' },
    { name: 'email', required: false, desc: 'E-mail du client.' },
    { name: 'source', required: true, desc: 'Par où le client est arrivé, avec l’une des valeurs ci-dessous.' },
    { name: 'lead_source', required: false, desc: 'Précision libre sur la source, par exemple le nom du portail ou de la campagne.' },
    { name: 'notes', required: false, desc: 'Vos notes sur le client.' },
    { name: 'score', required: false, desc: 'Nombre entier de 0 à 100, si votre ancien outil en donnait un.' },
  ];

  readonly sources = [
    { value: 'web', label: 'site web ou portail' },
    { value: 'phone', label: 'téléphone' },
    { value: 'email', label: 'e-mail' },
    { value: 'social_media', label: 'réseaux sociaux' },
    { value: 'referral', label: 'recommandation' },
    { value: 'walk_in', label: 'visite à l’agence' },
    { value: 'mobile', label: 'application mobile' },
    { value: 'unknown', label: 'inconnue' },
  ];

  readonly duplicates = [
    { label: 'Ignorer les doublons', desc: 'Le client déjà présent avec ce téléphone est laissé tel quel.' },
    { label: 'Écraser les doublons', desc: 'Ses informations sont mises à jour avec celles du fichier.' },
    { label: 'Créer de nouveaux prospects', desc: 'Un nouveau dossier est créé même si le téléphone existe déjà.' },
  ];

  readonly notYet = ['Les annonces', 'L’historique des échanges avec vos clients', 'Les documents et les photos'];

  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  constructor() {
    inject(Title).setTitle('Changer d’outil — Atlas Immobilier');
    inject(Meta).updateTag({
      name: 'description',
      content: 'Passer d’Excel ou d’un autre CRM à Atlas Immobilier : importez vos leads depuis un fichier CSV, avec le modèle et la marche à suivre.',
    });
  }
}
