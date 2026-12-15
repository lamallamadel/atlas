import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { vitrinePageMeta } from '../shared/page-meta';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';

/**
 * Page « Changer d'outil » (vague 2 du plan « 5 CRM », complétée en vague 3). Ne décrit que
 * l'import qui existe : leads en CSV, virgule ou point-virgule (backend `LeadImportService` :
 * en-tête name,phone,email,source,lead_source,notes,score ; name, phone et source obligatoires ;
 * doublons repérés par le téléphone) et annonces depuis Excel ou CSV avec correspondance des
 * colonnes (backend `ListingImportService` : ville obligatoire, brouillons, propriétaire avec
 * téléphone en dossier de mandat, doublon = même titre, ville et adresse). L'historique des
 * échanges, les documents et les photos ne s'importent pas encore.
 */
@Component({
  selector: 'app-changer-outil',
  templateUrl: './changer-outil.component.html',
  styleUrls: ['./changer-outil.component.scss'],
  imports: [RouterLink, TranslatePipe],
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

  /** Champs d'annonce, avec ce que le serveur en lit (`ListingImportField`, `ListingImportValues`). */
  readonly listingFields = [
    { name: 'Titre', desc: 'Repris tel quel. S’il manque, Atlas écrit « Appartement à Casablanca » d’après le type de bien et la ville.' },
    { name: 'Transaction', desc: 'Vente, location, bail ou échange, en toutes lettres (« à vendre », « à louer » aussi).' },
    { name: 'Type de bien', desc: 'Appartement, maison (villa, riad, duplex), studio ou local commercial (bureau, magasin). Un autre type est laissé vide et signalé.' },
    { name: 'Ville', desc: 'Obligatoire.' },
    { name: 'Adresse', desc: 'Adresse ou quartier.' },
    { name: 'Surface et prix', desc: 'Des nombres, avec ou sans espaces, « m² », « DH » ou « MAD » : « 1 850 000 DH » se lit 1850000.' },
    { name: 'Devise', desc: 'MAD par défaut ; EUR et USD aussi.' },
    { name: 'Description', desc: 'Reprise telle quelle.' },
    { name: 'Propriétaire', desc: 'Nom, téléphone et e-mail. Avec un téléphone, il devient un dossier de mandat (vente ou location) lié à son annonce.' },
  ];

  readonly listingRules = [
    { label: 'En brouillon', desc: 'aucune annonce n’est publiée par l’import ; vous les relisez, ajoutez les photos et publiez.' },
    { label: 'Rien n’est envoyé', desc: 'les propriétaires importés ne reçoivent aucun message.' },
    { label: 'Fichier corrigé', desc: 'réimportez-le : une annonce de même titre, ville et adresse déjà présente est ignorée.' },
  ];

  readonly notYet = ['L’historique des échanges avec vos clients', 'Les documents et les photos'];

  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  constructor() {
    vitrinePageMeta(() => ({
      title: 'Changer d’outil',
      description: 'Passer d’Excel ou d’un autre CRM à Atlas Immobilier : importez vos leads en CSV et vos annonces depuis Excel, avec la marche à suivre.',
    }));
  }
}
