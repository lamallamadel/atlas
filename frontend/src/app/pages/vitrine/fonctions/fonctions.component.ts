import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Meta, Title } from '@angular/platform-browser';
import { FEATURE_GROUPS, FeatureGroup } from '../shared/fonctions';
import { CAPTURES, VitrineCapture } from '../shared/captures';
import { SHOW_CAPTURE_PLACEHOLDERS } from '../shared/product-captures.component';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';

/**
 * Page « Fonctions » (vague 2 du plan « 5 CRM ») : une section par catégorie du tableau des
 * tarifs, avec sa capture quand elle existe et les articles d'aide qui décrivent ces écrans.
 * Même catalogue que la page Tarifs (`shared/fonctions.ts`).
 */
@Component({
  selector: 'app-fonctions',
  templateUrl: './fonctions.component.html',
  styleUrls: ['./fonctions.component.scss'],
  imports: [RouterLink],
})
export class FonctionsComponent {
  readonly groups = FEATURE_GROUPS;

  /** Ce que l'application ne fait pas encore, dit tel quel. */
  readonly notYet = [
    'Import des annonces depuis un fichier : seuls les leads s’importent aujourd’hui, en CSV.',
    'Vitrine en arabe pour les autres pages : l’accueil, les tarifs, la demande de démo et le contact sont traduits, le reste est encore en français.',
    'Application mobile publiée dans les stores.',
  ];

  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  private readonly showPlaceholders = inject(SHOW_CAPTURE_PLACEHOLDERS);

  constructor() {
    inject(Title).setTitle('Fonctions — Atlas Immobilier');
    inject(Meta).updateTag({
      name: 'description',
      content: 'Toutes les fonctions d’Atlas Immobilier, incluses dans chaque offre : dossiers et relances, WhatsApp, bourse aux mandats, équipe, pilotage et export des données.',
    });
  }

  /** Capture de la section, seulement si elle est prête (ou en développement, son cadre). */
  captureOf(g: FeatureGroup): VitrineCapture | null {
    if (!g.capture) return null;
    const c = CAPTURES.find(x => x.key === g.capture) ?? null;
    return c && (c.ready || this.showPlaceholders) ? c : null;
  }
}
