import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { map } from 'rxjs';
import { DsButtonComponent, DsSkeletonComponent } from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import { AnnonceApiService } from '../services/annonce-api.service';
import { DossierTransitionOption } from '../services/dossier-api.service';
import { DossierSaleApiService, SaleForm, SaleListing } from '../services/dossier-sale-api.service';
import { StatusChangeRequestView } from '../services/status-approval-api.service';
import { serverMessage } from './annonce-publication-panel.component';
import { PickerOption, RecordPickerComponent } from './deals/record-picker.component';

/** Valeur du choix « le bien n'est pas dans Atlas ». */
const ELSEWHERE = 0;
/** Le bien confié par le propriétaire, sans annonce en cours. */
const ENTRUSTED = -1;

/**
 * « Gagné » d'un acheteur, d'un locataire ou d'un mandat : quel bien, à quel prix, quand. L'annonce encore en
 * ligne et les visites à venir sont traitées dans le même geste, si l'agent les laisse cochées.
 */
@Component({
  selector: 'app-dossier-sale-form',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, FormsModule, DsButtonComponent, DsSkeletonComponent, RecordPickerComponent, WriteActionDirective],
  template: `
    <section class="sale" aria-labelledby="sale-title">
      <h3 class="sale__title" id="sale-title">{{ form()?.rental ? 'Conclure la location' : 'Conclure la vente' }}</h3>
      @if (form(); as f) {
        <fieldset class="sale__group">
          <legend>{{ f.rental ? 'Bien loué' : 'Bien vendu' }}</legend>
          @for (l of listings(); track l.id) {
            <label class="sale__option"><input type="radio" name="saleListing" [checked]="listing() === l.id" (change)="choose(l)" />
              <span>{{ l.title || 'Annonce n° ' + l.id }}<span class="sale__muted">@if (l.city) { · {{ l.city }} }@if (l.price) { · affiché {{ l.price | number:'1.0-0' }} {{ l.currency || 'MAD' }} }</span></span></label>
          }
          @if (f.property; as p) {
            <label class="sale__option"><input type="radio" name="saleListing" [checked]="listing() === entrusted" (change)="listing.set(entrusted)" />
              <span>{{ p.title || 'Le bien confié' }}<span class="sale__muted">@if (p.city) { · {{ p.city }} } · bien confié, sans annonce en cours</span></span></label>
          }
          <label class="sale__option"><input type="radio" name="saleListing" [checked]="listing() === elsewhere" (change)="listing.set(elsewhere)" /><span>Le bien n’est pas dans Atlas</span></label>
          @if (searching()) {
            <app-record-picker label="Chercher une annonce" action="Choisir" [search]="search" (picked)="add($event)"></app-record-picker>
          } @else {
            <div><ds-button variant="ghost" size="sm" prefixIcon="search" (dsClick)="searching.set(true)">Un autre bien de l’agence</ds-button></div>
          }
        </fieldset>
        <div class="sale__fields">
          <label class="ds-field"><span class="ds-field__label">{{ f.rental ? 'Loyer mensuel convenu (MAD)' : 'Prix final (MAD)' }}</span>
            <input class="ds-field__input" type="number" inputmode="decimal" min="1" step="any" name="salePrice" [ngModel]="price()" (ngModelChange)="price.set($event)" /></label>
          <label class="ds-field"><span class="ds-field__label">{{ f.rental ? 'Bail signé le' : 'Vente conclue le' }}</span>
            <input class="ds-field__input" type="date" name="saleDate" [max]="today" [ngModel]="date()" (ngModelChange)="date.set($event)" /></label>
          @if (option().reasons.length) {
            <label class="ds-field"><span class="ds-field__label">Raison{{ option().requires.includes('wonReason') ? '' : ' (facultatif)' }}</span>
              <select class="ds-field__input ds-field__select" name="saleReason" [ngModel]="reason()" (ngModelChange)="reason.set($event)">
                <option value="">Aucune</option>
                @for (r of option().reasons; track r.code) { <option [value]="r.code">{{ r.label }}</option> }
              </select></label>
          }
        </div>
        @if (onlineListing()) {
          <label class="sale__option"><input type="checkbox" name="saleWithdraw" [ngModel]="withdraw()" (ngModelChange)="withdraw.set($event)" /><span>Retirer l’annonce du portail</span></label>
        }
        @if (f.upcoming.length) {
          <label class="sale__option"><input type="checkbox" name="saleCancel" [ngModel]="cancelVisits()" (ngModelChange)="cancelVisits.set($event)" />
            <span>Annuler {{ f.upcoming.length > 1 ? 'les rendez-vous prévus' : 'le rendez-vous prévu' }} :
              @for (v of f.upcoming; track v.id; let last = $last) { {{ v.startTime | date:'EEEE d MMMM à HH:mm' }}{{ last ? '' : ', ' }} }</span></label>
        }
        @if (option().needsApproval) { <p class="sale__muted">Un manager doit valider avant que le dossier passe à « {{ option().label }} ». L’annonce et les rendez-vous restent en place d’ici là.</p> }
        @if (error()) { <p class="sale__error" role="alert">{{ error() }}</p> }
        <div class="sale__actions">
          <ds-button size="sm" variant="ghost" [disabled]="busy()" (dsClick)="closed.emit()">Annuler</ds-button>
          <ds-button appWriteAction size="sm" variant="marine" [disabled]="busy() || !ready()" (dsClick)="conclude()">{{ option().needsApproval ? 'Demander la validation' : f.rental ? 'Conclure la location' : 'Conclure la vente' }}</ds-button>
        </div>
        @if (f.suggestedPrice) { <p class="sale__muted">Prix repris de l’offre acceptée par le propriétaire. Corrigez-le si le prix signé est différent.</p> }
        @if (!ready()) { <p class="sale__muted">Choisissez le bien et indiquez le prix.</p> }
      } @else if (error()) {
        <p class="sale__error" role="alert">{{ error() }}</p>
        <div class="sale__actions"><ds-button size="sm" variant="ghost" (dsClick)="closed.emit()">Fermer</ds-button></div>
      } @else {
        <ds-skeleton variant="rect" width="100%" height="160px"></ds-skeleton>
      }
    </section>
  `,
  styles: [`
    .sale { display: grid; gap: 12px; max-width: 640px; padding: 16px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); background: var(--ds-surface); }
    .sale__title { margin: 0; font-size: 16px; font-weight: 700; color: var(--ds-marine); }
    .sale__group { display: grid; gap: 8px; margin: 0; padding: 0; border: 0; }
    .sale__group legend { padding: 0; margin-bottom: 4px; font-size: 13px; font-weight: 600; color: var(--ds-text); }
    .sale__option { display: flex; align-items: flex-start; gap: 8px; min-height: 40px; font-size: 14px; line-height: 1.5; color: var(--ds-text); cursor: pointer; overflow-wrap: anywhere; }
    .sale__option input { flex: none; width: 18px; height: 18px; min-width: 0 !important; min-height: 0 !important; margin: 2px 0 0; accent-color: var(--ds-marine); }
    .sale__fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 12px; }
    .sale__muted { margin: 0; font-size: 13px; color: var(--ds-text-muted); }
    .sale__error { margin: 0; font-size: 13px; color: var(--ds-error); }
    .sale__actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; }
  `],
})
export class DossierSaleFormComponent implements OnInit {
  readonly dossierId = input.required<number>();
  readonly option = input.required<DossierTransitionOption>();
  /** Affaire conclue ; une demande quand un manager doit d'abord valider. */
  readonly concluded = output<StatusChangeRequestView | null>();
  readonly closed = output<void>();

  private readonly api = inject(DossierSaleApiService);
  private readonly annonces = inject(AnnonceApiService);

  readonly elsewhere = ELSEWHERE;
  readonly entrusted = ENTRUSTED;
  readonly today = localDay(new Date());
  readonly form = signal<SaleForm | null>(null);
  readonly listings = signal<SaleListing[]>([]);
  readonly listing = signal<number | null>(null);
  readonly price = signal<number | null>(null);
  readonly date = signal(this.today);
  readonly reason = signal('');
  readonly withdraw = signal(true);
  readonly cancelVisits = signal(true);
  readonly searching = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  readonly onlineListing = computed(() => this.listings().some(l => l.id === this.listing() && l.online));
  readonly ready = computed(() => this.listing() !== null && Number(this.price()) > 0 && !!this.date()
    && (!!this.reason() || !this.option().requires.includes('wonReason')));

  readonly search = (q: string) => this.annonces.list({ q, size: 10 }).pipe(map(page => {
    this.found = page.content.map(a => ({
      id: a.id, title: a.title, city: a.city ?? null, price: a.price ?? null, currency: a.currency ?? null,
      online: String(a.status) === 'PUBLISHED',
    }));
    return this.found.map(l => ({ id: l.id, label: l.title || `Annonce n° ${l.id}`, detail: l.city ?? undefined }));
  }));
  private found: SaleListing[] = [];

  ngOnInit(): void {
    this.api.form(this.dossierId()).subscribe({
      next: f => {
        this.form.set(f);
        this.listings.set(f.listings);
        this.listing.set(f.suggestedAnnonceId ?? (f.property ? ENTRUSTED : null));
        this.price.set(f.suggestedPrice ?? null);
      },
      error: err => this.error.set(serverMessage(err, 'Le formulaire n’a pas pu être chargé. Réessayez.')),
    });
  }

  choose(l: SaleListing): void {
    this.listing.set(l.id);
  }

  add(o: PickerOption): void {
    const l = this.found.find(x => x.id === o.id);
    if (!l) return;
    if (!this.listings().some(x => x.id === l.id)) this.listings.update(list => [...list, l]);
    this.listing.set(l.id);
    this.searching.set(false);
  }

  conclude(): void {
    if (!this.ready() || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.api.conclude(this.dossierId(), {
      annonceId: Number(this.listing()) > 0 ? this.listing() : null,
      finalPrice: Number(this.price()),
      closedOn: this.date(),
      wonReason: this.reason() || null,
      withdrawListing: this.onlineListing() && this.withdraw(),
      cancelAppointments: !!this.form()?.upcoming.length && this.cancelVisits(),
    }).subscribe({
      next: r => { this.busy.set(false); this.concluded.emit(r.status === 202 ? r.body : null); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'L’affaire n’a pas pu être conclue.')); },
    });
  }
}

function localDay(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
