import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
    selector: 'app-promoteurs',
    templateUrl: './promoteurs.component.html',
    styleUrls: ['./promoteurs.component.scss'],
    imports: [RouterLink]
})
export class PromoTeursComponent {
  /** Uniquement ce que l'espace Pro fait aujourd'hui (Programmes neufs, dossiers, messagerie). */
  readonly features = [
    { icon: '🏗️', title: 'Programmes et lots', desc: 'Chaque programme avec ses lots : type, surface, étage, prix, et ce qui reste disponible.' },
    { icon: '📑', title: 'Réservations suivies', desc: 'Réservez un lot pour un acheteur, notez l’acompte, confirmez la vente ; sans confirmation sous 7 jours, le lot se libère.' },
    { icon: '👥', title: 'Vos acheteurs dans le CRM', desc: 'Chaque acheteur est un dossier : relances, rendez-vous, appels et messages WhatsApp au même endroit.' },
    { icon: '📣', title: 'Diffusion des annonces', desc: 'Publiez sur le portail Atlas et diffusez sur Mubawab et Avito.' },
  ];
}
