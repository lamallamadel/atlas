import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../annonce-publication-panel.component';
import { FeeRequestCardComponent } from '../fee-request-card/fee-request-card.component';
import { AccountingApiService, FeeRequest } from '../../services/accounting-api.service';
import { parseAmount } from '../../utils/accounting-view';

/**
 * Onglet « Facturation » d'un dossier (SF-25, EX-CPT-017) : préparer les demandes de facture
 * d'honoraires d'un dossier gagné depuis son mandat, puis suivre leur émission par le logiciel
 * comptable, les règlements et les avoirs.
 */
@Component({
  selector: 'app-dossier-billing',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsCardComponent, DsSkeletonComponent, FeeRequestCardComponent, WriteActionDirective],
  template: `
    <div class="db">
      @if (requests(); as list) {
        @if (canPrepare()) {
          <ds-card [pad]="true" elevation="xs">
            <section class="db-prepare" aria-labelledby="db-prepare-title">
              <h3 id="db-prepare-title">Préparer la facture des honoraires</h3>
              <p class="db-muted">
                Atlas propose les lignes d’après le mandat du dossier ; un honoraire en pourcentage se calcule sur le prix final.
                Sans mandat, vous saisissez les lignes à l’étape suivante.
                La demande sera ensuite émise par le logiciel comptable de l’agence, qui lui donnera son numéro légal.
              </p>
              <label class="ds-field db-price"><span class="ds-field__label">Prix final (MAD, vide : le prix indiqué à la conclusion)</span>
                <input class="ds-field__input" name="salePrice" inputmode="decimal" [(ngModel)]="salePrice" /></label>
              @if (error()) { <p class="db-error" role="alert">{{ error() }}</p> }
              <div><ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="prepare()">Préparer la demande</ds-button></div>
            </section>
          </ds-card>
        }
        @for (r of list; track r.id) {
          <app-fee-request-card [request]="r" (changed)="load()"></app-fee-request-card>
        } @empty {
          @if (!canPrepare()) {
            <p class="db-muted">La facturation s’ouvre quand le dossier est gagné.</p>
          }
        }
      } @else if (loadError()) {
        <p class="db-error" role="alert">{{ loadError() }}</p>
      } @else {
        <ds-skeleton variant="rect" height="140px"></ds-skeleton>
      }
    </div>
  `,
  styles: [`
    .db { display: grid; gap: var(--ds-space-3); }
    .db-prepare { display: grid; gap: var(--ds-space-2); }
    .db-prepare h3 { margin: 0; font-size: var(--ds-text-lg); }
    .db-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .db-error { margin: 0; color: var(--ds-error-text, var(--ds-text)); }
    .db-price { max-width: 320px; }
  `],
})
export class DossierBillingComponent {
  private readonly api = inject(AccountingApiService);
  private readonly toasts = inject(DsToastService);

  readonly dossierId = input.required<number>();
  /** Seul un dossier gagné se facture. */
  readonly won = input(false);

  readonly requests = signal<FeeRequest[] | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  salePrice = '';

  /** Une demande vivante existe déjà : on ne prépare pas une deuxième facture du même dossier. */
  readonly canPrepare = computed(() => {
    const list = this.requests();
    return this.won() && !!list && !list.some((r) => r.kind === 'INVOICE' && r.status !== 'CANCELLED');
  });

  constructor() {
    effect(() => {
      this.dossierId();
      this.load();
    });
  }

  load(): void {
    this.loadError.set(null);
    this.api.forDossier(this.dossierId()).subscribe({
      next: (l) => this.requests.set(l),
      error: (e) => this.loadError.set(serverMessage(e, 'La facturation du dossier n’a pas pu être chargée.')),
    });
  }

  prepare(): void {
    const text = this.salePrice.trim();
    const price = text ? parseAmount(text) : null;
    if (text && price == null) { this.error.set('Prix illisible (ex. 1 250 000,00).'); return; }
    this.busy.set(true);
    this.error.set(null);
    this.api.prepare(this.dossierId(), { salePriceCents: price }).subscribe({
      next: (created) => {
        this.busy.set(false);
        this.toasts.success(created.length > 1 ? `${created.length} demandes préparées, une par payeur.` : 'Demande préparée : complétez-la puis faites-la valider.');
        this.load();
      },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'La demande n’a pas pu être préparée.')); },
    });
  }
}
