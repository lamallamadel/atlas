import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCardComponent, DsToastService } from '../design-system';
import { AnnonceApiService, ListingActivity } from '../services/annonce-api.service';
import { MANDATE_STATUS, commissionLabel } from '../services/mandate-api.service';
import { WriteActionDirective } from '../directives/write-action.directive';
import { formatAnnoncePrice } from '../utils/annonce-format';
import { visitWhen } from '../utils/listing-todo';


/** Note d'un dossier du portail : « [Demande de visite] … » → le type de demande et le message. */
export function requestText(message: string | undefined): string {
  return (message ?? '')
    .split('\n')
    .filter(l => !l.startsWith('E-mail :'))
    .map(l => l.replace(/^\[(.*)\]$/, '$1'))
    .filter(Boolean)
    .join(' : ');
}

/**
 * Ce qui se passe autour d'un bien : visites à venir et demandes du portail (`part` = `buyers`),
 * ou propriétaire et mandat reçu par la bourse (`part` = `mandate`).
 */
@Component({
  selector: 'app-listing-activity',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsButtonComponent, DsCardComponent, RouterLink, WriteActionDirective],
  template: `
    @if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <p class="la-muted" role="alert">Les visites et demandes n’ont pas pu être chargées.</p>
        <ds-button variant="ghost" size="sm" (dsClick)="load(annonceId())">Réessayer</ds-button>
      </ds-card>
    } @else if (part() === 'mandate') {
      @if (data()?.mandate; as m) {
        <ds-card [pad]="true" elevation="xs">
          <section aria-labelledby="la-mandate">
            <h2 class="la-title" id="la-mandate">Propriétaire et mandat</h2>
            <dl>
              @if (m.ownerName) { <div><dt>Propriétaire</dt><dd>{{ m.ownerName }}</dd></div> }
              <div><dt>Mandat</dt><dd>{{ m.mandateType === 'EXCLUSIVE' ? 'Exclusif' : 'Simple' }}, {{ status(m.status) }}</dd></div>
              @if (m.endsAt) { <div><dt>Fin</dt><dd>{{ m.endsAt | date: 'd MMMM y' }}</dd></div> }
              @if (commission(); as c) { <div><dt>Commission</dt><dd>{{ c }}</dd></div> }
            </dl>
            <a class="la-link" routerLink="/pro/mandats">Ouvrir la bourse aux mandats</a>
          </section>
        </ds-card>
      }
    } @else {
      @if (data()?.priceHint; as h) {
        <ds-card [pad]="true" elevation="xs">
          <section aria-labelledby="la-price">
            <h2 class="la-title" id="la-price">Prix à revoir ?</h2>
            @if (h.suggested; as next) {
              <p class="la-hint">Ce bien reçoit beaucoup de demandes depuis une semaine. Vous pouvez passer de {{ money(h.price) }} à <strong>{{ money(next) }}</strong>.</p>
              <div class="la-actions">
                <ds-button size="sm" appWriteAction [loading]="answering()" (dsClick)="answer(next)">Passer à {{ money(next) }}</ds-button>
                <ds-button variant="ghost" size="sm" appWriteAction [disabled]="answering()" (dsClick)="answer(null)">Ignorer</ds-button>
              </div>
            } @else {
              <p class="la-hint">Ce bien a reçu très peu de demandes en 30 jours. Une baisse de prix peut aider : modifiez l’annonce si vous le souhaitez.</p>
              <div class="la-actions"><ds-button variant="ghost" size="sm" appWriteAction [loading]="answering()" (dsClick)="answer(null)">Ignorer</ds-button></div>
            }
          </section>
        </ds-card>
      }
      <ds-card [pad]="true" elevation="xs">
        <section aria-labelledby="la-visits">
          <h2 class="la-title" id="la-visits">Visites à venir</h2>
          <ul>
            @for (v of data()?.visits; track $index) {
              <li><strong class="la-cap">{{ when(v.startTime) }}</strong>@if (v.dossierId) { <a class="la-link" [routerLink]="['/pro/dossiers', v.dossierId]">{{ v.clientName || 'Dossier n° ' + v.dossierId }}</a> } @else { <span class="la-muted">Visite d’un collègue</span> }</li>
            } @empty { <li class="la-muted">{{ data() ? 'Aucune. Planifiez-la depuis un acheteur qui a répondu.' : 'Chargement…' }}</li> }
          </ul>
        </section>
      </ds-card>
      <ds-card [pad]="true" elevation="xs">
        <section aria-labelledby="la-requests">
          <h2 class="la-title" id="la-requests">Demandes du portail</h2>
          <ul>
            @for (r of data()?.requests; track r.dossierId) {
              <li>
                <a class="la-link" [routerLink]="['/pro/dossiers', r.dossierId]">{{ r.clientName || 'Dossier n° ' + r.dossierId }}</a>
                @if (text(r.message); as t) { <span class="la-message">{{ t }}</span> }
                <span class="la-muted">{{ r.createdAt | date: 'd MMMM à HH:mm' }}</span>
              </li>
            } @empty { <li class="la-muted">{{ data() ? 'Aucune demande pour ce bien.' : 'Chargement…' }}</li> }
          </ul>
        </section>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: 16px; }
    :host:empty { display: none; }
    .la-title { margin: 0 0 8px; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-direction: column; gap: 3px; padding: 10px 0; border-top: 1px solid var(--ds-divider); font-size: 14px; line-height: 1.45; }
    .la-hint { margin: 0 0 12px; font-size: 14px; line-height: 1.45; }
    .la-actions { display: flex; flex-wrap: wrap; gap: 8px; }
    .la-cap::first-letter { text-transform: uppercase; }
    .la-cap { display: block; }
    .la-message { display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; overflow-wrap: anywhere; }
    .la-muted { margin: 0; font-size: 13px; color: var(--ds-text-muted); }
    .la-link { align-self: flex-start; min-height: 0 !important; padding: 0; font-weight: 600; color: var(--ds-marine); }
    dl { display: flex; flex-direction: column; gap: 10px; margin: 0 0 12px; }
    dt { font-size: 12px; color: var(--ds-text-muted); }
    dd { margin: 0; font-size: 14px; font-weight: 600; }
  `],
})
export class ListingActivityComponent {
  readonly annonceId = input.required<number>();
  readonly part = input<'buyers' | 'mandate'>('buyers');

  private readonly api = inject(AnnonceApiService);
  private readonly toast = inject(DsToastService);
  readonly data = signal<ListingActivity | null>(null);
  readonly failed = signal(false);
  readonly answering = signal(false);
  readonly currency = input<string | null | undefined>(null);
  /** Le prix de l'annonce a changé : la page le relit. */
  readonly priceChanged = output<void>();

  readonly commission = computed(() => {
    const m = this.data()?.mandate;
    return m?.commissionValue == null ? null : commissionLabel(m.commissionKind ?? 'PERCENT', m.commissionValue, m.commissionPayer);
  });

  readonly when = (iso: string): string => visitWhen(iso);
  readonly text = requestText;
  readonly money = (price: number): string => formatAnnoncePrice({ price, currency: this.currency() });
  readonly status = (s: string): string => (MANDATE_STATUS[s]?.label ?? s).toLowerCase();

  constructor() {
    effect(() => this.load(this.annonceId()));
  }

  answer(price: number | null): void {
    const id = this.annonceId();
    this.answering.set(true);
    this.api.answerPriceHint(id, price).subscribe({
      next: () => {
        this.answering.set(false);
        this.toast.success(price ? `Prix passé à ${this.money(price)}` : 'Suggestion ignorée pendant 30 jours');
        this.data.update((d) => d && { ...d, priceHint: null });
        if (price) this.priceChanged.emit();
      },
      // Le message est affiché par l'intercepteur ; la suggestion est relue.
      error: () => { this.answering.set(false); this.load(id); },
    });
  }

  load(id: number): void {
    this.failed.set(false);
    this.data.set(null);
    this.api.activity(id).subscribe({
      next: d => { if (this.annonceId() === id) this.data.set(d); },
      error: () => { if (this.annonceId() === id) this.failed.set(true); },
    });
  }
}
