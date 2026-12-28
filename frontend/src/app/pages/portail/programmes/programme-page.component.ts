import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Title, DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsBadgeComponent } from '../../../design-system';
import type { DsBadgeStatus } from '../../../design-system';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import {
  OnlineReservation, PortalProgramApiService, PublicLot, PublicProgram, embeddableTour,
} from '../../../services/portal-program-api.service';
import { PUBLIC_CONTACT_CONSENT_TEXT } from '../../../services/vitrine.service';
import { CreditSimulatorComponent, madAmount } from './credit-simulator.component';

export const PUBLIC_LOT_TYPE: Record<string, string> = {
  APARTMENT: 'Appartement', VILLA: 'Villa', COMMERCIAL: 'Local commercial', LAND: 'Terrain',
};
const LOT_STATUS: Record<string, { label: string; status: DsBadgeStatus }> = {
  AVAILABLE: { label: 'Disponible', status: 'success' },
  RESERVED: { label: 'Réservé', status: 'warning' },
  SOLD: { label: 'Vendu', status: 'neutral' },
};

/** Message à afficher pour un refus du serveur (texte source français, traduit par l'appelant). */
export function reservationError(err: unknown): string {
  const status = (err as { status?: number })?.status;
  const detail = String((err as { error?: { detail?: string } })?.error?.detail ?? '');
  if (status === 409 || detail.startsWith('LOT_TAKEN')) return 'Ce lot vient d’être réservé par un autre acheteur. Choisissez un autre lot.';
  if (detail.startsWith('CONSENT_REQUIRED')) return 'Cochez la case pour accepter d’être recontacté(e).';
  if (detail.startsWith('CONTACT_REQUIRED')) return 'Indiquez un téléphone ou une adresse e-mail.';
  if (status === 404) return 'Ce programme ou ce lot n’est plus en ligne.';
  return 'La réservation n’a pas pu être enregistrée. Réessayez dans un instant.';
}

/**
 * Page publique d'un programme neuf : présentation, visite 3D (programme ou lot), lots avec leur
 * disponibilité, simulateur de crédit et réservation en ligne d'un lot disponible (7 jours, l'agence
 * confirme la vente).
 */
@Component({
  selector: 'app-programme-page',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, TranslatePipe, DsBadgeComponent, CreditSimulatorComponent],
  template: `
    <div class="pp-page">
      @if (program(); as p) {
        <header class="pp-head">
          <p class="pp-eyebrow">{{ 'Programme neuf' | t }}</p>
          <h1 class="pp-name" dir="auto">{{ p.name }}</h1>
          <p class="pp-facts">
            @if (p.location || p.city) { <bdi>{{ [p.location, p.city].filter(truthy).join(', ') }}</bdi> }
            @if (p.deliveryDate) { <span>{{ 'Livraison {d}' | t: { d: monthYear(p.deliveryDate) } }}</span> }
            <span>{{ (p.availableLots > 1 ? '{n} lots disponibles sur {t}' : '{n} lot disponible sur {t}') | t: { n: p.availableLots, t: p.totalLots } }}</span>
          </p>
          @if (p.agency; as a) {
            <p class="pp-agency">{{ 'Proposé par' | t }}
              @if (a.path) { <a [routerLink]="a.path"><bdi>{{ a.name }}</bdi></a> } @else { <bdi>{{ a.name }}</bdi> }
            </p>
          }
        </header>

        @if (p.description) { <p class="pp-desc" dir="auto">{{ p.description }}</p> }

        @if (tour(); as t) {
          <section class="pp-tour" aria-labelledby="pp-tour-title">
            <h2 id="pp-tour-title" class="pp-h2">{{ tourTitle() }}</h2>
            <iframe [src]="t" [title]="tourTitle()" loading="lazy" allow="fullscreen; xr-spatial-tracking; gyroscope; accelerometer" allowfullscreen referrerpolicy="strict-origin-when-cross-origin"></iframe>
            @if (tourLot() && programTour()) {
              <button type="button" class="at-btn at-btn-secondary" (click)="tourLot.set(null)">{{ 'Revenir à la visite du programme' | t }}</button>
            }
          </section>
        }

        <section aria-labelledby="pp-lots-title">
          <h2 id="pp-lots-title" class="pp-h2">{{ 'Lots' | t }}</h2>
          @if (p.lots.length) {
            <div class="pp-table-wrap">
              <table class="pp-table">
                <caption class="sr-only">{{ 'Lots du programme et disponibilité' | t }}</caption>
                <thead><tr>
                  <th scope="col">{{ 'Lot' | t }}</th><th scope="col">{{ 'Type' | t }}</th><th scope="col">{{ 'Surface' | t }}</th>
                  <th scope="col">{{ 'Étage' | t }}</th><th scope="col">{{ 'Prix' | t }}</th><th scope="col">{{ 'Disponibilité' | t }}</th>
                  <th scope="col"><span class="sr-only">{{ 'Actions' | t }}</span></th>
                </tr></thead>
                <tbody>
                  @for (l of p.lots; track l.id) {
                    <tr [class.pp-selected]="chosen()?.id === l.id">
                      <th scope="row"><bdi>{{ l.lotNumber }}</bdi></th>
                      <td>{{ (lotType(l) | t) }}@if (l.bedrooms) { · {{ (l.bedrooms > 1 ? '{n} chambres' : '{n} chambre') | t: { n: l.bedrooms } }} }</td>
                      <td><bdi>{{ l.surface ? l.surface + ' m²' : '—' }}</bdi></td>
                      <td>{{ l.floorNumber ?? '—' }}</td>
                      <td><bdi>{{ l.price ? amount(l.price) : '—' }}</bdi></td>
                      <td><ds-badge [status]="status(l).status" size="sm">{{ status(l).label | t }}</ds-badge></td>
                      <td class="pp-actions">
                        @if (embeddable(l.virtualTourUrl)) {
                          <button type="button" class="at-btn at-btn-secondary at-btn-sm" (click)="tourLot.set(l)">{{ 'Visite 3D du lot {n}' | t: { n: l.lotNumber } }}</button>
                        }
                        @if (l.status === 'AVAILABLE') {
                          <button type="button" class="at-btn at-btn-primary at-btn-sm" (click)="choose(l)">{{ 'Réserver le lot {n}' | t: { n: l.lotNumber } }}</button>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          } @else {
            <p class="pp-muted">{{ 'Les lots de ce programme ne sont pas encore en ligne.' | t }}</p>
          }
        </section>

        @if (done(); as d) {
          <section class="pp-box pp-done" role="status" aria-labelledby="pp-done-title">
            <h2 id="pp-done-title" class="pp-h2">{{ 'Lot {n} réservé' | t: { n: d.lotNumber } }}</h2>
            <p>{{ 'Votre réservation est enregistrée jusqu’au {d}. L’agence vous contacte pour confirmer la vente ; sans confirmation, le lot redevient disponible.' | t: { d: day(d.expiryDate) } }}</p>
          </section>
        } @else if (chosen(); as l) {
          <section class="pp-box" aria-labelledby="pp-form-title">
            <h2 id="pp-form-title" class="pp-h2">{{ 'Réserver le lot {n}' | t: { n: l.lotNumber } }}@if (l.price) { · <bdi>{{ amount(l.price) }}</bdi> }</h2>
            <p class="pp-muted">{{ 'La réservation bloque le lot 7 jours, sans paiement en ligne. L’agence vous recontacte pour l’acompte et la signature.' | t }}</p>
            <form class="at-form-stack" (ngSubmit)="reserve(p, l)" [attr.aria-label]="'Réserver le lot {n}' | t: { n: l.lotNumber }">
              <div class="at-form-group">
                <label class="at-form-label" for="pp-name">{{ 'Votre nom' | t }} <span class="at-req">*</span></label>
                <input id="pp-name" name="name" class="at-form-input" autocomplete="name" [(ngModel)]="form.name" />
              </div>
              <div class="at-form-grid-2">
                <div class="at-form-group">
                  <label class="at-form-label" for="pp-phone">{{ 'Téléphone' | t }}</label>
                  <input id="pp-phone" name="phone" class="at-form-input" type="tel" autocomplete="tel" [(ngModel)]="form.phone" />
                </div>
                <div class="at-form-group">
                  <label class="at-form-label" for="pp-email">{{ 'Email' | t }}</label>
                  <input id="pp-email" name="email" class="at-form-input" type="email" autocomplete="email" [(ngModel)]="form.email" />
                </div>
              </div>
              <p class="pp-muted">{{ 'Un téléphone ou une adresse e-mail est nécessaire.' | t }}</p>
              <div class="at-form-group">
                <label class="at-form-label" for="pp-msg">{{ 'Message' | t }}</label>
                <textarea id="pp-msg" name="message" class="at-form-textarea" [(ngModel)]="form.message"></textarea>
              </div>
              <label class="at-consent-label">
                <input type="checkbox" name="consent" [(ngModel)]="form.consent" />
                {{ consentText | t }}
              </label>
              @if (error()) { <div class="at-error-banner visible" role="alert">{{ error()! | t }}</div> }
              <div class="pp-actions">
                <button type="submit" class="at-btn at-btn-primary" [disabled]="sending()">{{ 'Confirmer la réservation' | t }}</button>
                <button type="button" class="at-btn at-btn-secondary" (click)="chosen.set(null)">{{ 'Annuler' | t }}</button>
              </div>
            </form>
          </section>
        }

        <app-credit-simulator [price]="chosen()?.price ?? p.minPrice" />
      } @else if (notFound()) {
        <h1 class="pp-name">{{ 'Programme introuvable' | t }}</h1>
        <p class="pp-muted" role="alert">{{ 'Ce programme n’est pas ou plus en ligne.' | t }}</p>
        <a routerLink="/programmes">{{ 'Voir les programmes neufs' | t }}</a>
      }
    </div>
  `,
  styles: [`
    .pp-page { max-width: 1120px; margin: 0 auto; padding: var(--ds-space-10) var(--ds-space-6) var(--ds-space-12); display: flex; flex-direction: column; gap: var(--ds-space-8); }
    .pp-head { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .pp-eyebrow { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .pp-name { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); line-height: 1.15; color: var(--ds-marine); overflow-wrap: anywhere; }
    .pp-facts { margin: 0; display: flex; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-4); color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .pp-agency { margin: 0; font-size: var(--ds-text-sm); }
    .pp-desc { margin: 0; max-width: 70ch; line-height: 1.6; white-space: pre-line; color: var(--ds-text); }
    .pp-h2 { margin: 0 0 var(--ds-space-4); font-family: var(--ds-font-display); font-size: var(--ds-text-xl); color: var(--ds-text); }
    .pp-tour iframe { display: block; width: 100%; aspect-ratio: 16 / 9; border: 0; border-radius: var(--ds-radius-xl); background: var(--ds-surface-offset); margin-bottom: var(--ds-space-3); }
    .pp-table-wrap { overflow-x: auto; }
    .pp-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .pp-table th, .pp-table td { text-align: start; padding: var(--ds-space-3) var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); vertical-align: middle; }
    .pp-selected { background: var(--ds-marine-hl); }
    .pp-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .pp-box { padding: var(--ds-space-6); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-xl); background: var(--ds-surface); }
    .pp-done { border-color: var(--ds-success); }
    .pp-done p { margin: 0; }
    .pp-muted { margin: 0 0 var(--ds-space-3); color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  `],
})
export class ProgrammePageComponent {
  private readonly api = inject(PortalProgramApiService);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly i18n = inject(PortalI18nService);
  private readonly title = inject(Title);
  private readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  readonly program = signal<PublicProgram | null>(null);
  readonly notFound = signal(false);
  readonly chosen = signal<PublicLot | null>(null);
  readonly tourLot = signal<PublicLot | null>(null);
  readonly sending = signal(false);
  readonly error = signal<string | null>(null);
  readonly done = signal<OnlineReservation | null>(null);
  readonly consentText = PUBLIC_CONTACT_CONSENT_TEXT;
  readonly amount = madAmount;
  readonly truthy = (x: unknown) => !!x;
  form = { name: '', phone: '', email: '', message: '', consent: false };

  readonly programTour = computed(() => embeddableTour(this.program()?.virtualTourUrl));
  /** Visite affichée : celle du lot choisi, sinon celle du programme. */
  readonly tour = computed<SafeResourceUrl | null>(() => {
    const url = embeddableTour(this.tourLot()?.virtualTourUrl) ?? this.programTour();
    // Adresse vérifiée ci-dessus (https, hôte de la liste) : seule une telle adresse est intégrée.
    return url ? this.sanitizer.bypassSecurityTrustResourceUrl(url) : null;
  });
  readonly tourTitle = computed(() => {
    const l = this.tourLot();
    return l && embeddableTour(l.virtualTourUrl)
      ? this.i18n.t('Visite 3D du lot {n}', { n: l.lotNumber })
      : this.i18n.t('Visite 3D du programme');
  });

  constructor() { this.load(); }

  embeddable(url: string | null): boolean { return !!embeddableTour(url); }
  lotType(l: PublicLot): string { return (l.type && PUBLIC_LOT_TYPE[l.type]) || 'Lot'; }
  status(l: PublicLot) { return LOT_STATUS[l.status] ?? LOT_STATUS['SOLD']; }
  monthYear(d: string): string { return new Date(d).toLocaleDateString(this.i18n.lang() === 'ar' ? 'ar-MA' : 'fr-FR', { month: 'long', year: 'numeric' }); }
  day(d: string | null): string { return d ? new Date(d).toLocaleDateString(this.i18n.lang() === 'ar' ? 'ar-MA' : 'fr-FR', { day: 'numeric', month: 'long' }) : ''; }

  private load(): void {
    this.api.get(this.id).subscribe({
      next: (p) => { this.program.set(p); this.title.setTitle(`${p.name} — Atlas Immobilier`); },
      error: () => this.notFound.set(true),
    });
  }

  /** Le lot n'est plus disponible (sans relire la page : une relecture compterait une consultation). */
  private markTaken(l: PublicLot): void {
    this.program.update((p) => p && {
      ...p,
      availableLots: Math.max(0, p.availableLots - (l.status === 'AVAILABLE' ? 1 : 0)),
      lots: p.lots.map((x) => (x.id === l.id ? { ...x, status: 'RESERVED' as const } : x)),
    });
  }

  choose(l: PublicLot): void { this.chosen.set(l); this.error.set(null); }

  reserve(p: PublicProgram, l: PublicLot): void {
    const f = this.form;
    if (!f.name.trim()) { this.error.set('Indiquez votre nom.'); return; }
    if (!f.phone.trim() && !f.email.trim()) { this.error.set('Indiquez un téléphone ou une adresse e-mail.'); return; }
    if (!f.consent) { this.error.set('Cochez la case pour accepter d’être recontacté(e).'); return; }
    this.sending.set(true);
    this.error.set(null);
    this.api.reserve(p.id, l.id, {
      name: f.name.trim(), phone: f.phone.trim() || undefined, email: f.email.trim() || undefined,
      message: f.message.trim() || undefined, consent: true,
      language: this.i18n.isArabic() ? 'ar' : 'fr',
    }).subscribe({
      next: (r) => { this.sending.set(false); this.done.set(r); this.chosen.set(null); this.markTaken(l); },
      error: (err) => {
        this.sending.set(false);
        this.error.set(reservationError(err));
        if ((err as { status?: number })?.status === 409) this.markTaken(l);
      },
    });
  }
}
