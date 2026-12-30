import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FEATURE_GROUPS, FeatureGroup } from '../shared/fonctions';
import { CAPTURES, VitrineCapture } from '../shared/captures';
import { SHOW_CAPTURE_PLACEHOLDERS } from '../shared/product-captures.component';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { vitrinePageMeta } from '../shared/page-meta';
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
  imports: [RouterLink, TranslatePipe],
})
export class FonctionsComponent {
  readonly groups = FEATURE_GROUPS;

  /** Ce que l'application ne fait pas encore, dit tel quel. */
  readonly notYet = [
    'Pages légales en arabe : elles restent en français tant que leur texte n’est pas validé.',
    'Application mobile publiée dans les stores.',
  ];

  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  private readonly showPlaceholders = inject(SHOW_CAPTURE_PLACEHOLDERS);

  constructor() {
    vitrinePageMeta(() => ({
      title: 'Fonctions',
      description: 'Les fonctions d’Atlas Immobilier : dossiers et relances, WhatsApp, bourse aux mandats, équipe, pilotage et export des données, avec leur niveau sur la page Tarifs.',
    }));
  }

  /** Capture de la section, seulement si elle est prête (ou en développement, son cadre). */
  captureOf(g: FeatureGroup): VitrineCapture | null {
    if (!g.capture) return null;
    const c = CAPTURES.find(x => x.key === g.capture) ?? null;
    return c && (c.ready || this.showPlaceholders) ? c : null;
  }
}
