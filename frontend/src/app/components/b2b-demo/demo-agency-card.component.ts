import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCardComponent } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { DossierResponse } from '../../services/dossier-api.service';
import { DemoAgencyDraft, PlatformApiService } from '../../services/platform-api.service';
import { serverMessage } from '../annonce-publication-panel.component';

const DEMO_CASE_TYPE = 'CRM_LEAD_B2B_DEMO';
const WON = 'B2B_WON';

/**
 * Démo gagnée (SF-04, EX-DEM-026, décision D4) : Atlas propose de créer l'agence avec une fiche
 * remplie depuis la demande. Rien n'est créé ici : le bouton ouvre le formulaire de la console, que
 * l'équipe vérifie et confirme. Seul un super-administrateur crée une agence (SF-26).
 */
@Component({
  selector: 'app-demo-agency-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsButtonComponent, DsCardComponent],
  template: `
    @if (shown()) {
      <ds-card [pad]="true" elevation="xs" class="dac">
        <section class="dac__body" aria-labelledby="dac-title">
          <h2 id="dac-title" class="dac__title">L’agence de cette démo</h2>
          @if (!canCreate) {
            <p>La démo est gagnée. Un super-administrateur peut créer l’agence depuis la console, avec une fiche remplie depuis la demande.</p>
          } @else if (error()) {
            <p role="alert">{{ error() }}</p>
          } @else if (draft(); as d) {
            @if (d.agencyOrgId) {
              <p>L’agence est créée : {{ d.agencyName || d.agencyOrgId }}.</p>
              <a class="dac__link" [routerLink]="['/plateforme/organisations', d.agencyOrgId]">Ouvrir sa fiche</a>
            } @else {
              <p>La démo est gagnée : créez l’agence avec une fiche remplie depuis la demande. Rien n’est créé avant que vous confirmiez le formulaire.</p>
              <ds-button variant="marine" size="sm" prefixIcon="plus" [routerLink]="['/plateforme/agences/nouvelle']" [queryParams]="{ demo: d.dossierId }">Créer l’agence</ds-button>
            }
          }
        </section>
      </ds-card>
    }
  `,
  styles: [`
    .dac { display: block; margin: 0 0 12px; }
    .dac__body { display: flex; flex-direction: column; align-items: flex-start; gap: 8px; }
    .dac__title { margin: 0; font-size: var(--ds-text-base); }
    .dac__body p { margin: 0; }
    .dac__link { color: var(--ds-text); font-size: var(--ds-text-sm); font-weight: 600; text-decoration: underline; text-underline-offset: 3px; }
  `],
})
export class DemoAgencyCardComponent {
  private readonly api = inject(PlatformApiService);
  readonly canCreate = inject(AuthService).hasRole('SUPER_ADMIN');

  readonly dossier = input<DossierResponse | null>(null);
  readonly shown = computed(() => {
    const d = this.dossier();
    return !!d && d.caseType === DEMO_CASE_TYPE && d.statusCode === WON;
  });
  readonly draft = signal<DemoAgencyDraft | null>(null);
  readonly error = signal<string | null>(null);
  private loaded: number | null = null;

  constructor() {
    effect(() => {
      const d = this.dossier();
      if (!this.shown() || !this.canCreate || !d || this.loaded === d.id) return;
      this.loaded = d.id;
      this.api.agencyFromDemo(d.id).subscribe({
        next: (draft) => { this.draft.set(draft); this.error.set(null); },
        error: (err) => this.error.set(serverMessage(err, 'La fiche de l’agence n’a pas pu être préparée.')),
      });
    });
  }
}
