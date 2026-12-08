import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsIconComponent } from '../design-system';
import { AuthService } from '../services/auth.service';
import { isManagerOrAdmin } from '../services/agency-role';
import { BillingApiService, BillingStatus, daysUntil, longDate } from '../services/billing-api.service';
import { AgencyAccessService } from '../services/agency-access.service';

type Tone = 'info' | 'warning' | 'error';

/** Ce que dit le bandeau ; null quand il n'y a rien à signaler. */
export function bannerMessage(s: BillingStatus | null, now = new Date()): { tone: Tone; text: string } | null {
  if (!s) return null;
  switch (s.state) {
    case 'TRIAL': {
      const days = daysUntil(s.coveredUntil, now);
      if (s.hasPlan || days > 7) return null;
      return {
        tone: 'info',
        text: days <= 0
          ? 'Votre essai gratuit se termine aujourd’hui.'
          : `Votre essai gratuit se termine dans ${days} jour${days > 1 ? 's' : ''}, le ${longDate(s.coveredUntil)}.`,
      };
    }
    case 'ACTIVE': {
      const days = daysUntil(s.coveredUntil, now);
      return s.cancelAtPeriodEnd && days <= 7
        ? { tone: 'warning', text: `Abonnement résilié : lecture seule à partir du ${longDate(s.coveredUntil)}.` }
        : null;
    }
    case 'PAYMENT_DUE':
      return { tone: 'warning', text: `Abonnement à régler : sans paiement, l’agence passe en lecture seule le ${longDate(s.readOnlyFrom)}.` };
    case 'READ_ONLY':
      return { tone: 'error', text: 'Agence en lecture seule : vos données et vos annonces restent en ligne, mais rien ne peut être créé ni modifié.' };
    default:
      return null;
  }
}

/** Bandeau de l'espace Pro : fin d'essai proche, paiement attendu, lecture seule. */
@Component({
  selector: 'app-subscription-banner',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsIconComponent],
  host: { '[class.sbb-on]': 'message() !== null' },
  template: `
    @if (message(); as m) {
      <div class="sbb" [class]="'sbb sbb--' + m.tone" role="status">
        <ds-icon [name]="m.tone === 'info' ? 'clock' : 'alert-circle'" [size]="16"></ds-icon>
        <span class="sbb__text">{{ m.text }}</span>
        @if (manager) {
          <a class="sbb__link" routerLink="/pro/parametres/abonnement">{{ status()?.hasPlan ? 'Voir l’abonnement' : 'Choisir une offre' }}</a>
        } @else {
          <span class="sbb__hint">Prévenez l’administrateur de l’agence.</span>
        }
      </div>
    }
  `,
  styles: [`
    :host { display: block; }
    :host(.sbb-on) { padding: var(--ds-space-4) var(--ds-space-8) 0; }
    @media (max-width: 768px) { :host(.sbb-on) { padding: var(--ds-space-3) var(--ds-space-4) 0; } }
    .sbb { display: flex; align-items: center; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-3); margin: 0; padding: var(--ds-space-2) var(--ds-space-4); border-radius: var(--ds-radius-md); border: 1px solid var(--ds-border); background: var(--ds-surface-2); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .sbb ds-icon { flex: none; }
    .sbb--info ds-icon { color: var(--ds-info); }
    .sbb--warning { border-color: var(--ds-warning); }
    .sbb--warning ds-icon { color: var(--ds-warning); }
    .sbb--error { border-color: var(--ds-error); }
    .sbb--error ds-icon { color: var(--ds-error); }
    .sbb__text { flex: 1 1 260px; }
    .sbb__link { min-height: 0 !important; padding: 0 !important; font-weight: 600; color: var(--ds-text); text-decoration: underline; text-underline-offset: 3px; }
    .sbb__link:focus-visible { outline: 2px solid var(--ds-primary); outline-offset: 2px; }
    .sbb__hint { color: var(--ds-text-muted); }
  `],
})
export class SubscriptionBannerComponent {
  private readonly auth = inject(AuthService);
  private readonly access = inject(AgencyAccessService);
  readonly manager = isManagerOrAdmin(this.auth);
  /** Même état que les boutons d'écriture (`appWriteAction`). */
  readonly status = this.access.status;
  readonly message = computed(() => bannerMessage(this.status()));

  constructor() {
    // La plateforme n'a pas d'abonnement : pas de bandeau ni d'appel.
    if (this.auth.hasRole('SUPER_ADMIN')) return;
    // Sans réponse (propriétaire, plateforme, serveur ancien) : pas de bandeau, rien de bloqué.
    inject(BillingApiService).status().subscribe({
      next: (s) => this.access.set(s, this.auth),
      error: () => this.access.set(null, this.auth),
    });
  }
}
