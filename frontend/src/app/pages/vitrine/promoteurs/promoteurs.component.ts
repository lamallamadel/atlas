import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { ProductCapturesComponent } from '../shared/product-captures.component';
import { CaptureKey } from '../shared/captures';
import { ProductVideosComponent } from '../shared/product-videos.component';
import { VideoKey } from '../shared/videos';

@Component({
    selector: 'app-promoteurs',
    templateUrl: './promoteurs.component.html',
    styleUrls: ['./promoteurs.component.scss'],
    imports: [RouterLink, ProductCapturesComponent, ProductVideosComponent, TranslatePipe]
})
export class PromoTeursComponent {
  readonly captureKeys: CaptureKey[] = ['programme'];
  readonly videoKeys: VideoKey[] = ['demo-promoteur'];

  /** Uniquement ce que l'application fait (Programmes neufs côté Pro, page publique d'un programme). */
  readonly features = [
    { icon: '🧭', title: 'Visite 3D', desc: 'Ajoutez la visite 3D du programme et de chaque lot (Matterport, Kuula, Momento360, CloudPano, YouTube, Vimeo) : elle s’affiche sur la page publique du programme.' },
    { icon: '🧮', title: 'Simulateur de crédit', desc: 'Sur la page du programme, l’acheteur calcule sa mensualité à partir du prix du lot, de son apport, du taux de sa banque et de la durée.' },
    { icon: '🛒', title: 'Réservation en ligne par l’acheteur', desc: 'L’acheteur réserve un lot disponible depuis le portail : le lot est bloqué 7 jours, le dossier arrive dans votre CRM et l’agence est alertée pour confirmer la vente.' },
    { icon: '📊', title: 'Statistiques par programme', desc: 'Consultations de la page publique, réservations en ligne et par l’agence, ventes confirmées, lots vendus et montant des ventes.' },
    { icon: '🏗️', title: 'Programmes et lots', desc: 'Chaque programme avec ses lots : type, surface, étage, prix, et ce qui reste disponible.' },
    { icon: '📑', title: 'Réservations suivies', desc: 'Réservez un lot pour un acheteur, notez l’acompte, confirmez la vente ; sans confirmation sous 7 jours, le lot se libère.' },
    { icon: '👥', title: 'Vos acheteurs dans le CRM', desc: 'Chaque acheteur est un dossier : relances, rendez-vous, appels et messages WhatsApp au même endroit.' },
    { icon: '📣', title: 'Diffusion des annonces', desc: 'Publiez sur le portail Atlas Immobilier, avec un flux d’annonces pour Mubawab et Avito.' },
  ];
}
