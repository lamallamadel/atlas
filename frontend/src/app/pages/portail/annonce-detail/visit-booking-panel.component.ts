import { ChangeDetectionStrategy, Component, EventEmitter, Input, Output, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { PortailService, VisitAvailability, VisitBooking, visitBookingErrorMessage } from '../../../services/portail.service';
import { PUBLIC_CONTACT_CONSENT_TEXT } from '../../../services/vitrine.service';

/** « 2026-12-07 » → date locale (sans décalage de fuseau). */
function localDate(day: string): Date {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(y, m - 1, d);
}

/** Libellé d'un jour ou d'une date et heure de visite, dans la langue du portail (chiffres latins). */
export function visitDateLabel(value: string, lang: 'fr' | 'ar', opts: Intl.DateTimeFormatOptions): string {
  const date = value.length <= 10 ? localDate(value) : new Date(value);
  const text = new Intl.DateTimeFormat(lang === 'ar' ? 'ar-MA-u-nu-latn' : 'fr-FR', opts).format(date);
  // « vendredi 4 décembre » en tête de phrase : majuscule sur la première lettre seulement.
  return text.charAt(0).toLocaleUpperCase('fr-FR') + text.slice(1);
}

/**
 * Réservation d'une visite sur les créneaux libres de l'agence : choix du jour et de l'heure, puis
 * coordonnées et accord, puis confirmation avec le lien personnel. Le nom de l'agent n'est jamais
 * montré avant la visite : l'agence le choisit à la réservation.
 */
@Component({
  selector: 'app-visit-booking-panel',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, TranslatePipe],
  template: `
    @if (booked(); as b) {
      <div class="vb-done" role="status">
        <div class="vb-done-icon" aria-hidden="true">
          <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>
        </div>
        <h3 class="vb-done-title">{{ 'Visite réservée' | t }}</h3>
        <p class="vb-done-when"><bdi>{{ longLabel(b.start) }}</bdi></p>
        @if (b.address || b.city) {
          <p class="vb-muted">{{ [b.address, b.city].filter(isSet).join(', ') }}</p>
        }
        @if (b.confirmation) {
          <p class="vb-muted">{{ 'Vous recevez une confirmation par WhatsApp ou par e-mail, avec un lien pour annuler si besoin.' | t }}</p>
        } @else {
          <p class="vb-muted">{{ 'Ouvrez votre visite et gardez son adresse : elle permet de la retrouver et de l’annuler.' | t }}</p>
        }
        <a class="at-btn at-btn-secondary vb-full" [routerLink]="['/visite', b.token]">{{ 'Voir ma visite' | t }}</a>
      </div>
    } @else if (availability.days.length === 0) {
      <div class="vb-empty">
        <p class="vb-muted">{{ 'Aucun créneau libre ces prochains jours.' | t }}</p>
        <button type="button" class="at-btn at-btn-secondary vb-full" (click)="requestInstead.emit()">{{ "Proposer vos disponibilités à l'agence" | t }}</button>
      </div>
    } @else {
      <div class="at-form-stack">
        <fieldset class="vb-fieldset">
          <legend class="at-form-label">{{ 'Jour' | t }}</legend>
          <div class="vb-days" role="radiogroup" [attr.aria-label]="'Jour' | t">
            @for (d of availability.days; track d.date) {
              <button type="button" class="vb-day" role="radio"
                [attr.aria-checked]="d.date === day()"
                [class.vb-selected]="d.date === day()"
                (click)="pickDay(d.date)">
                <span class="vb-day-name">{{ dayName(d.date) }}</span>
                <span class="vb-day-num"><bdi>{{ dayNumber(d.date) }}</bdi></span>
              </button>
            }
          </div>
        </fieldset>
        <fieldset class="vb-fieldset">
          <legend class="at-form-label">{{ 'Heure (visite de {n} min)' | t: { n: availability.slotMinutes } }}</legend>
          <div class="vb-times" role="radiogroup" [attr.aria-label]="'Heure' | t">
            @for (t of times(); track t) {
              <button type="button" class="vb-time" role="radio"
                [attr.aria-checked]="t === time()"
                [class.vb-selected]="t === time()"
                (click)="time.set(t)"><bdi>{{ t }}</bdi></button>
            }
          </div>
        </fieldset>

        @if (time()) {
          <p class="vb-chosen" aria-live="polite"><bdi>{{ longLabel(day() + 'T' + time()) }}</bdi></p>
          <div class="at-form-group">
            <label class="at-form-label" for="vb-name">{{ 'Votre nom' | t }} <span class="at-req">*</span></label>
            <input id="vb-name" class="at-form-input" autocomplete="name" [(ngModel)]="form.name" [placeholder]="'Prénom Nom' | t"/>
          </div>
          <div class="at-form-grid-2">
            <div class="at-form-group">
              <label class="at-form-label" for="vb-phone">{{ 'Téléphone (WhatsApp)' | t }} <span class="at-req">*</span></label>
              <input id="vb-phone" class="at-form-input" type="tel" autocomplete="tel" dir="ltr" [(ngModel)]="form.phone" placeholder="+212 6xx xxx xxx"/>
            </div>
            <div class="at-form-group">
              <label class="at-form-label" for="vb-email">{{ 'Email' | t }}</label>
              <input id="vb-email" class="at-form-input" type="email" autocomplete="email" dir="ltr" [(ngModel)]="form.email" placeholder="votre@email.ma"/>
            </div>
          </div>
          <label class="at-consent-label">
            <input type="checkbox" [(ngModel)]="form.consent" id="vb-consent"/>
            {{ consentText | t }}
          </label>
          <button type="button" class="at-btn at-btn-primary at-btn-lg vb-full"
            [disabled]="!form.name.trim() || !form.phone.trim() || !form.consent || sending()"
            (click)="book()">
            {{ (sending() ? 'Réservation…' : 'Réserver cette visite') | t }}
          </button>
        }
        @if (error()) {
          <div class="at-error-banner visible" role="alert">{{ error() }}</div>
        }
        <button type="button" class="vb-link" (click)="requestInstead.emit()">{{ 'Aucun créneau ne vous convient ? Proposez vos disponibilités' | t }}</button>
      </div>
    }
  `,
  styles: [`
    :host { display: block; }
    .vb-fieldset { border: 0; margin: 0; padding: 0; min-width: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .vb-days { display: flex; gap: var(--ds-space-2); overflow-x: auto; padding-bottom: var(--ds-space-1); }
    .vb-day, .vb-time {
      font: inherit; cursor: pointer; color: var(--ds-text); background: var(--ds-surface);
      border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md);
      transition: border-color 0.15s, background 0.15s;
    }
    .vb-day { flex: 0 0 auto; min-width: 64px; min-height: 64px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; padding: var(--ds-space-2); }
    .vb-day-name { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .vb-day-num { font-size: var(--ds-text-lg); font-weight: 600; }
    .vb-times { display: grid; grid-template-columns: repeat(auto-fill, minmax(76px, 1fr)); gap: var(--ds-space-2); }
    .vb-time { min-height: 44px; font-weight: 600; font-variant-numeric: tabular-nums; }
    .vb-day:hover, .vb-time:hover { border-color: var(--ds-marine); }
    .vb-day:focus-visible, .vb-time:focus-visible, .vb-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .vb-selected { background: var(--ds-marine); border-color: var(--ds-marine); color: var(--ds-text-inverse); }
    .vb-selected .vb-day-name { color: var(--ds-text-inverse); }
    .vb-chosen { margin: 0; padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); font-weight: 600; color: var(--ds-text); }
    .vb-full { width: 100%; justify-content: center; }
    .vb-link { align-self: center; background: none; border: 0; padding: var(--ds-space-2); min-height: 44px; font: inherit; font-size: var(--ds-text-sm); color: var(--ds-marine); text-decoration: underline; cursor: pointer; }
    .vb-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .vb-empty { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .vb-done { display: flex; flex-direction: column; align-items: center; gap: var(--ds-space-3); text-align: center; padding: var(--ds-space-4) 0; }
    .vb-done-icon { width: 60px; height: 60px; border-radius: 50%; display: flex; align-items: center; justify-content: center; background: var(--ds-success-hl); color: var(--ds-success); }
    .vb-done-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-xl); color: var(--ds-text); }
    .vb-done-when { margin: 0; font-weight: 600; color: var(--ds-text); }
  `],
})
export class VisitBookingPanelComponent {
  private readonly portail = inject(PortailService);
  private readonly i18n = inject(PortalI18nService);

  @Input({ required: true }) annonceId!: string;
  @Input({ required: true }) set availability(a: VisitAvailability) {
    this.avail.set(a);
    if (!a.days.some(d => d.date === this.day())) {
      this.day.set(a.days[0]?.date ?? '');
      this.time.set('');
    }
  }
  get availability(): VisitAvailability { return this.avail(); }

  /** Le visiteur préfère proposer ses disponibilités (demande classique). */
  @Output() readonly requestInstead = new EventEmitter<void>();
  /** Aucun créneau à jour : la fiche recharge les disponibilités. */
  @Output() readonly slotTaken = new EventEmitter<void>();

  private readonly avail = signal<VisitAvailability>({ enabled: false, slotMinutes: 0, days: [] });
  readonly day = signal('');
  readonly time = signal('');
  readonly sending = signal(false);
  readonly error = signal('');
  readonly booked = signal<VisitBooking | null>(null);
  readonly times = computed(() => this.avail().days.find(d => d.date === this.day())?.times ?? []);

  readonly consentText = PUBLIC_CONTACT_CONSENT_TEXT;
  form = { name: '', phone: '', email: '', consent: false };

  readonly isSet = (s: string | null) => !!s;

  pickDay(date: string): void {
    this.day.set(date);
    this.time.set('');
    this.error.set('');
  }

  dayName(date: string): string {
    return visitDateLabel(date, this.i18n.lang(), { weekday: 'short' });
  }

  dayNumber(date: string): string {
    return visitDateLabel(date, this.i18n.lang(), { day: 'numeric', month: 'short' });
  }

  longLabel(dateTime: string): string {
    return visitDateLabel(dateTime, this.i18n.lang(), {
      weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit',
    });
  }

  book(): void {
    if (!this.time() || this.sending()) return;
    this.sending.set(true);
    this.error.set('');
    this.portail.bookVisit(this.annonceId, {
      start: `${this.day()}T${this.time()}`,
      name: this.form.name.trim(),
      phone: this.form.phone.trim(),
      email: this.form.email.trim() || null,
      consent: this.form.consent,
      lang: this.i18n.lang(),
    }).subscribe({
      next: b => { this.sending.set(false); this.booked.set(b); },
      error: err => {
        this.sending.set(false);
        this.error.set(this.i18n.t(visitBookingErrorMessage(err)));
        if (String(err?.error?.detail ?? '').startsWith('SLOT_TAKEN')) {
          this.time.set('');
          this.slotTaken.emit();
        }
      },
    });
  }
}
