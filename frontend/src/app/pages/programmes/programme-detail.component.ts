import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService, PageHeaderComponent } from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { CreateLot, LotReservation, LotType, Program, ProgramApiService, ProgramLot } from '../../services/program-api.service';
import { DossierApiService, DossierResponse } from '../../services/dossier-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { mad, place } from './programmes.component';

export const LOT_TYPES: { value: LotType; label: string }[] = [
  { value: 'APARTMENT', label: 'Appartement' },
  { value: 'VILLA', label: 'Villa' },
  { value: 'COMMERCIAL', label: 'Local commercial' },
  { value: 'LAND', label: 'Terrain' },
];
const LOT_STATUS: Record<string, { label: string; status: DsBadgeStatus }> = {
  AVAILABLE: { label: 'Disponible', status: 'success' },
  RESERVED: { label: 'Réservé', status: 'warning' },
  SOLD: { label: 'Vendu', status: 'neutral' },
};

/** État d'une réservation tel que l'agent doit le lire (une réservation non confirmée expire après 7 jours). */
export function reservationLabel(r: LotReservation, now = new Date()): string {
  if (r.status === 'CONFIRMED') return 'Vente confirmée';
  if (r.status === 'CANCELLED') return 'Annulée';
  if (r.expiryDate && new Date(r.expiryDate) < now) return 'Expirée';
  return 'En attente de confirmation';
}

function num(v: unknown): number | undefined {
  const s = String(v ?? '').replace(/\s/g, '').replace(',', '.');
  if (!s) return undefined;
  const n = Number(s);
  return Number.isFinite(n) ? n : undefined;
}

/**
 * Un programme neuf : ses lots (type, surface, prix, disponibilité) et, pour chaque lot réservé,
 * l'acheteur, l'acompte et l'échéance. Réserver pour un dossier de l'agence, confirmer la vente ou
 * annuler la réservation (le lot redevient disponible).
 */
@Component({
  selector: 'app-programme-detail',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <a class="prg-back" routerLink="/pro/programmes">← Programmes neufs</a>
      @if (program(); as p) {
        <ds-page-header eyebrow="Programme neuf" [titleBefore]="p.name"
          [description]="(place(p)) + (p.deliveryDate ? ' · livraison ' + (p.deliveryDate | date: 'MMMM y' : '' : 'fr-FR') : '')">
          <ng-container slot="actions">
            @if (!addingLot()) {
              <ds-button appWriteAction variant="marine" size="md" prefixIcon="plus" (dsClick)="startLot()">Ajouter un lot</ds-button>
            }
          </ng-container>
        </ds-page-header>
        <p class="prg-summary">{{ p.availableLots }} lot{{ p.availableLots > 1 ? 's' : '' }} disponible{{ p.availableLots > 1 ? 's' : '' }} sur {{ p.totalLots }}@if (p.minPrice) { · à partir de {{ mad(p.minPrice) }} }</p>
      } @else {
        <ds-skeleton variant="heading" width="40%"></ds-skeleton>
      }

      @if (addingLot()) {
        <ds-card [pad]="true">
          <form class="prg-form" (ngSubmit)="addLot()" aria-label="Nouveau lot">
            <label class="ds-field"><span class="ds-field__label">Numéro du lot</span>
              <input class="ds-field__input" name="lotNumber" [(ngModel)]="lot.lotNumber" maxlength="50" /></label>
            <label class="ds-field"><span class="ds-field__label">Type</span>
              <select class="ds-field__input" name="lotType" [(ngModel)]="lot.type">
                @for (t of types; track t.value) { <option [value]="t.value">{{ t.label }}</option> }
              </select></label>
            <label class="ds-field"><span class="ds-field__label">Prix (MAD)</span>
              <input class="ds-field__input" name="price" inputmode="numeric" [(ngModel)]="lot.price" /></label>
            <label class="ds-field"><span class="ds-field__label">Surface (m²)</span>
              <input class="ds-field__input" name="surface" inputmode="decimal" [(ngModel)]="lot.surface" /></label>
            <label class="ds-field"><span class="ds-field__label">Étage</span>
              <input class="ds-field__input" name="floorNumber" inputmode="numeric" [(ngModel)]="lot.floorNumber" /></label>
            <label class="ds-field"><span class="ds-field__label">Chambres</span>
              <input class="ds-field__input" name="bedrooms" inputmode="numeric" [(ngModel)]="lot.bedrooms" /></label>
            @if (lotError()) { <p class="prg-error" role="alert">{{ lotError() }}</p> }
            <div class="prg-actions">
              <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Enregistrer le lot</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="addingLot.set(false)">Annuler</ds-button>
            </div>
          </form>
        </ds-card>
      }

      @if (reserving(); as target) {
        <ds-card [pad]="true">
          <form class="prg-form" (ngSubmit)="reserve(target)" [attr.aria-label]="'Réserver le lot ' + target.lotNumber">
            <h2 class="prg-h2">Réserver le lot {{ target.lotNumber }} · {{ mad(target.price) }}</h2>
            <div class="prg-search">
              <label class="ds-field"><span class="ds-field__label">Dossier de l’acheteur (nom ou téléphone)</span>
                <input class="ds-field__input" name="dossierQuery" [(ngModel)]="query" autocomplete="off" /></label>
              <ds-button variant="ghost" size="sm" (dsClick)="search()">Chercher</ds-button>
            </div>
            @if (found().length) {
              <ul class="prg-found" aria-label="Dossiers trouvés">
                @for (d of found(); track d.id) {
                  <li><ds-button variant="ghost" size="sm" [attr.aria-pressed]="buyer()?.id === d.id" (dsClick)="buyer.set(d)">{{ d.leadName || 'Sans nom' }} · {{ d.leadPhone || '—' }}</ds-button></li>
                }
              </ul>
            } @else if (searched()) {
              <p class="prg-muted">Aucun dossier ne correspond.</p>
            }
            <label class="ds-field"><span class="ds-field__label">Acompte (MAD, facultatif)</span>
              <input class="ds-field__input" name="deposit" inputmode="numeric" [(ngModel)]="deposit" /></label>
            <p class="prg-muted">Sans confirmation de la vente sous 7 jours, la réservation expire et le lot redevient disponible.</p>
            @if (reserveError()) { <p class="prg-error" role="alert">{{ reserveError() }}</p> }
            <div class="prg-actions">
              <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Réserver le lot {{ target.lotNumber }}</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="reserving.set(null)">Annuler</ds-button>
            </div>
          </form>
        </ds-card>
      }

      @if (lots().length) {
        <ds-card [pad]="true">
          <table class="prg-table">
            <caption class="sr-only">Lots du programme</caption>
            <thead><tr>
              <th scope="col">Lot</th><th scope="col">Type</th><th scope="col">Surface</th><th scope="col">Étage</th>
              <th scope="col">Prix</th><th scope="col">Statut</th><th scope="col">Réservation</th><th scope="col"><span class="sr-only">Actions</span></th>
            </tr></thead>
            <tbody>
              @for (l of lots(); track l.id) {
                <tr>
                  <th scope="row">{{ l.lotNumber }}</th>
                  <td>{{ typeLabel(l.type) }}@if (l.bedrooms) { · {{ l.bedrooms }} ch. }</td>
                  <td>{{ l.surface ? l.surface + ' m²' : '—' }}</td>
                  <td>{{ l.floorNumber ?? '—' }}</td>
                  <td>{{ mad(l.price) }}</td>
                  <td><ds-badge [status]="lotStatus(l).status" size="sm">{{ lotStatus(l).label }}</ds-badge></td>
                  <td>
                    @if (current(l); as r) {
                      <a [routerLink]="['/pro/dossiers', r.dossierId]">{{ r.dossierName || 'Dossier ' + r.dossierId }}</a>
                      <div class="prg-muted">{{ reservationLabel(r) }}@if (r.status === 'PENDING' && r.expiryDate) { · jusqu’au {{ r.expiryDate | date: 'd MMM' : '' : 'fr-FR' }} }@if (r.depositAmount) { · acompte {{ mad(r.depositAmount) }} }</div>
                    } @else { — }
                  </td>
                  <td class="prg-row-actions">
                    @if (l.status === 'AVAILABLE') {
                      <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="startReserve(l)">Réserver</ds-button>
                    }
                    @if (current(l); as r) {
                      @if (r.status === 'PENDING') {
                        @if (cancelling() === r.id) {
                          <span class="prg-confirm" role="group" aria-label="Confirmer l’annulation">
                            <ds-button appWriteAction variant="danger" size="sm" (dsClick)="cancel(l, r)">Oui, libérer le lot</ds-button>
                            <ds-button variant="ghost" size="sm" (dsClick)="cancelling.set(null)">Non</ds-button>
                          </span>
                        } @else {
                          @if (reservationLabel(r) !== 'Expirée') {
                            <ds-button appWriteAction variant="marine" size="sm" (dsClick)="confirm(l, r)">Confirmer la vente</ds-button>
                          }
                          <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="cancelling.set(r.id)">Annuler la réservation</ds-button>
                        }
                      }
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </ds-card>
      } @else if (program()) {
        <p class="prg-muted">Aucun lot. Ajoutez les lots du programme pour les réserver.</p>
      }
    </div>
  `,
  styles: [`
    .prg-back { align-self: flex-start; font-size: var(--ds-text-sm); }
    .prg-summary { margin: 0; }
    .prg-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .prg-h2 { margin: 0; font-size: var(--ds-text-lg); }
    .prg-form { display: grid; gap: var(--ds-space-3); max-width: 640px; }
    .prg-search { display: flex; align-items: flex-end; gap: var(--ds-space-2); }
    .prg-search .ds-field { flex: 1; }
    .prg-found { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .prg-error { margin: 0; color: var(--ds-error); font-size: var(--ds-text-sm); }
    .prg-actions, .prg-row-actions, .prg-confirm { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .prg-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .prg-table th, .prg-table td { text-align: left; padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); vertical-align: top; }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  `],
})
export class ProgrammeDetailComponent {
  private readonly api = inject(ProgramApiService);
  private readonly dossiers = inject(DossierApiService);
  private readonly toasts = inject(DsToastService);
  private readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  readonly mad = mad;
  readonly place = place;
  readonly types = LOT_TYPES;
  readonly reservationLabel = reservationLabel;
  readonly program = signal<Program | null>(null);
  readonly lots = signal<ProgramLot[]>([]);
  readonly reservations = signal<Record<number, LotReservation[]>>({});
  readonly busy = signal(false);

  readonly addingLot = signal(false);
  readonly lotError = signal<string | null>(null);
  lot: { lotNumber: string; type: LotType; price: string; surface: string; floorNumber: string; bedrooms: string } = this.emptyLot();

  readonly reserving = signal<ProgramLot | null>(null);
  readonly found = signal<DossierResponse[]>([]);
  readonly searched = signal(false);
  readonly buyer = signal<DossierResponse | null>(null);
  readonly reserveError = signal<string | null>(null);
  readonly cancelling = signal<number | null>(null);
  query = '';
  deposit = '';

  constructor() { this.load(); }

  typeLabel(t: LotType): string { return LOT_TYPES.find((x) => x.value === t)?.label ?? t; }
  lotStatus(l: ProgramLot) { return LOT_STATUS[l.status] ?? { label: l.status, status: 'neutral' as DsBadgeStatus }; }

  /** Réservation qui occupe le lot (la plus récente non annulée). */
  current(l: ProgramLot): LotReservation | null {
    if (l.status === 'AVAILABLE') return null;
    const list = (this.reservations()[l.id] ?? []).filter((r) => r.status !== 'CANCELLED');
    return list.length ? list[list.length - 1] : null;
  }

  private load(): void {
    this.api.get(this.id).subscribe({ next: (p) => this.program.set(p) });
    this.api.lots(this.id).subscribe({
      next: (lots) => {
        this.lots.set(lots);
        for (const l of lots.filter((x) => x.status !== 'AVAILABLE')) {
          this.api.reservations(l.id).subscribe({
            next: (rs) => this.reservations.update((all) => ({ ...all, [l.id]: rs })),
          });
        }
      },
    });
  }

  private emptyLot() { return { lotNumber: '', type: 'APARTMENT' as LotType, price: '', surface: '', floorNumber: '', bedrooms: '' }; }

  startLot(): void { this.lot = this.emptyLot(); this.lotError.set(null); this.addingLot.set(true); }

  addLot(): void {
    const lotNumber = this.lot.lotNumber.trim();
    const price = num(this.lot.price);
    if (!lotNumber) { this.lotError.set('Le numéro du lot est obligatoire.'); return; }
    if (price == null || price <= 0) { this.lotError.set('Le prix est obligatoire.'); return; }
    const body: CreateLot = { lotNumber, type: this.lot.type, price };
    const surface = num(this.lot.surface); if (surface != null) body.surface = surface;
    const floor = num(this.lot.floorNumber); if (floor != null) body.floorNumber = floor;
    const bedrooms = num(this.lot.bedrooms); if (bedrooms != null) body.bedrooms = bedrooms;
    this.busy.set(true);
    this.api.addLot(this.id, body).subscribe({
      next: () => { this.busy.set(false); this.addingLot.set(false); this.toasts.success(`Lot ${lotNumber} ajouté`); this.load(); },
      error: (err) => { this.busy.set(false); this.lotError.set(serverMessage(err, 'Le lot n’a pas pu être ajouté.')); },
    });
  }

  startReserve(l: ProgramLot): void {
    this.reserving.set(l);
    this.query = '';
    this.deposit = '';
    this.found.set([]);
    this.searched.set(false);
    this.buyer.set(null);
    this.reserveError.set(null);
  }

  search(): void {
    const q = this.query.trim();
    if (!q) return;
    this.dossiers.list({ q, size: 8 }).subscribe({
      next: (page) => { this.found.set(page.content ?? []); this.searched.set(true); },
    });
  }

  reserve(l: ProgramLot): void {
    const buyer = this.buyer();
    if (!buyer) { this.reserveError.set('Choisissez le dossier de l’acheteur.'); return; }
    const body: { dossierId: number; depositAmount?: number } = { dossierId: buyer.id };
    const deposit = num(this.deposit);
    if (deposit != null) body.depositAmount = deposit;
    this.busy.set(true);
    this.api.reserve(l.id, body).subscribe({
      next: () => { this.busy.set(false); this.reserving.set(null); this.toasts.success(`Lot ${l.lotNumber} réservé`); this.load(); },
      error: (err) => { this.busy.set(false); this.reserveError.set(serverMessage(err, 'La réservation a échoué.')); },
    });
  }

  confirm(l: ProgramLot, r: LotReservation): void {
    this.api.confirm(l.id, r.id).subscribe({
      next: () => { this.toasts.success(`Lot ${l.lotNumber} vendu`); this.load(); },
      error: (err) => { this.toasts.error(serverMessage(err, 'Confirmation impossible.')); this.load(); },
    });
  }

  cancel(l: ProgramLot, r: LotReservation): void {
    this.cancelling.set(null);
    this.api.cancel(l.id, r.id).subscribe({
      next: () => { this.toasts.success(`Lot ${l.lotNumber} de nouveau disponible`); this.load(); },
      error: (err) => { this.toasts.error(serverMessage(err, 'Annulation impossible.')); this.load(); },
    });
  }
}
