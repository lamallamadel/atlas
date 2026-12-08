import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, PageHeaderComponent } from '../../design-system';
import { CreateProgram, Program, ProgramApiService } from '../../services/program-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';

/** Montant en dirhams, espaces fines comme le reste de l'espace Pro. */
/** Quartier et ville du programme. */
export function place(p: { location?: string; city?: string }): string {
  return [p.location, p.city].filter((x) => !!x && x.trim()).join(', ') || 'Lieu à préciser';
}

export function mad(value: number | null | undefined): string {
  return value == null ? '—' : `${new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(value)} MAD`;
}

/**
 * Programmes neufs de l'agence (module « neuf ») : disponibilités réelles (lots non réservés ni
 * vendus), prix d'appel, livraison ; création d'un programme.
 */
@Component({
  selector: 'app-programmes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Immobilier" titleBefore="Programmes" titleAccent="neufs"
        description="Vos programmes, leurs lots et les réservations des acheteurs.">
        <ng-container slot="actions">
          @if (!creating()) {
            <ds-button appWriteAction variant="marine" size="md" prefixIcon="plus" (dsClick)="start()">Nouveau programme</ds-button>
          }
        </ng-container>
      </ds-page-header>

      @if (creating()) {
        <ds-card [pad]="true">
          <form class="prg-form" (ngSubmit)="create()" aria-label="Nouveau programme">
            <label class="ds-field"><span class="ds-field__label">Nom du programme</span>
              <input class="ds-field__input" name="name" [(ngModel)]="draft.name" maxlength="200" [attr.aria-invalid]="error() ? true : null" aria-describedby="prg-error" /></label>
            <label class="ds-field"><span class="ds-field__label">Ville</span>
              <input class="ds-field__input" name="city" [(ngModel)]="draft.city" maxlength="100" /></label>
            <label class="ds-field"><span class="ds-field__label">Quartier ou adresse</span>
              <input class="ds-field__input" name="location" [(ngModel)]="draft.location" maxlength="255" /></label>
            <label class="ds-field"><span class="ds-field__label">Livraison prévue</span>
              <input class="ds-field__input" name="deliveryDate" type="date" [(ngModel)]="draft.deliveryDate" /></label>
            @if (error()) { <p id="prg-error" class="prg-error" role="alert">{{ error() }}</p> }
            <div class="prg-actions">
              <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Créer le programme</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="creating.set(false)">Annuler</ds-button>
            </div>
          </form>
        </ds-card>
      }

      @if (loading()) {
        <ds-skeleton variant="rect" height="96px"></ds-skeleton>
      } @else if (!programs().length) {
        <ds-card [pad]="true">
          <ds-empty-state icon="building" title="Aucun programme"
            description="Créez un programme, ajoutez ses lots, puis réservez-les pour vos acheteurs."></ds-empty-state>
        </ds-card>
      } @else {
        <ul class="prg-grid">
          @for (p of programs(); track p.id) {
            <li data-testid="programme">
              <ds-card [pad]="true">
                <h2 class="prg-title"><a [routerLink]="['/pro/programmes', p.id]">{{ p.name }}</a></h2>
                <p class="prg-muted">{{ place(p) }}</p>
                <p>{{ p.availableLots }} lot{{ p.availableLots > 1 ? 's' : '' }} disponible{{ p.availableLots > 1 ? 's' : '' }} sur {{ p.totalLots }}</p>
                @if (p.minPrice) { <p class="prg-muted">à partir de {{ mad(p.minPrice) }}</p> }
                @if (p.deliveryDate) { <p class="prg-muted">Livraison {{ p.deliveryDate | date: 'MMMM y' : '' : 'fr-FR' }}</p> }
              </ds-card>
            </li>
          }
        </ul>
      }
    </div>
  `,
  styles: [`
    .prg-grid { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-4); grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); }
    .prg-title { margin: 0 0 var(--ds-space-1); font-size: var(--ds-text-lg); }
    .prg-title a { color: inherit; }
    .prg-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    p { margin: var(--ds-space-1) 0 0; }
    .prg-form { display: grid; gap: var(--ds-space-3); max-width: 560px; }
    .prg-error { margin: 0; color: var(--ds-error); font-size: var(--ds-text-sm); }
    .prg-actions { display: flex; gap: var(--ds-space-2); }
  `],
})
export class ProgrammesComponent {
  private readonly api = inject(ProgramApiService);
  readonly mad = mad;
  readonly place = place;
  readonly programs = signal<Program[]>([]);
  readonly loading = signal(true);
  readonly creating = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  draft: CreateProgram = { name: '' };

  constructor() { this.load(); }

  private load(): void {
    this.api.list().subscribe({
      next: (p) => { this.programs.set(p); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }

  start(): void {
    this.draft = { name: '' };
    this.error.set(null);
    this.creating.set(true);
  }

  create(): void {
    const body: CreateProgram = { name: this.draft.name.trim() };
    if (!body.name) { this.error.set('Le nom est obligatoire.'); return; }
    for (const k of ['city', 'location', 'deliveryDate'] as const) {
      const v = this.draft[k]?.trim();
      if (v) body[k] = v;
    }
    this.busy.set(true);
    this.api.create(body).subscribe({
      next: () => { this.busy.set(false); this.creating.set(false); this.load(); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Le programme n’a pas pu être créé.')); },
    });
  }
}
