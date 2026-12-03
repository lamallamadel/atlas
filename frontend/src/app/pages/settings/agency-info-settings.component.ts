import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsCardComponent, DsSkeletonComponent } from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { Account, AccountApiService } from '../../services/account-api.service';
import { AgencySettings, AgencyVerification, MarketplaceApiService } from '../../services/marketplace-api.service';
import { AgencyVerificationPanelComponent } from '../marketplace/agency-verification-panel.component';

const TRANSACTION_LABELS: Record<string, string> = { SALE: 'Vente', RENT: 'Location' };

/** Zones regroupées par ville : « Tanger : Centre, Malabata · Tétouan ». */
export function zonesLabel(zones: { city: string; district: string | null }[]): string {
  const byCity = new Map<string, string[]>();
  for (const z of zones) {
    const city = z.city.trim();
    if (!city) continue;
    const districts = byCity.get(city) ?? [];
    if (z.district?.trim()) districts.push(z.district.trim());
    byCity.set(city, districts);
  }
  return [...byCity].map(([city, d]) => (d.length ? `${city} : ${d.join(', ')}` : city)).join(' · ');
}

/** Libellé et couleur du statut de vérification de l'agence. */
export function verificationBadge(
  verified: boolean,
  v: AgencyVerification | null,
): { status: DsBadgeStatus; label: string } {
  if (verified || v?.status === 'VERIFIED') return { status: 'success', label: 'Agence vérifiée' };
  if (v?.status === 'PENDING') return { status: 'info', label: 'Vérification en cours' };
  if (v?.status === 'REJECTED') return { status: 'error', label: 'Vérification refusée' };
  return { status: 'warning', label: 'Non vérifiée' };
}

/**
 * Paramètres → Agence → Informations : identité de l'agence, statut de vérification et profil
 * public de la bourse aux mandats, regroupés ici. Le profil se modifie toujours sur sa page
 * (`/pro/mandats/profil`) ; sans le module de la bourse, seule l'identité s'affiche.
 */
@Component({
  selector: 'app-agency-info-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsBadgeComponent, DsCardComponent, DsSkeletonComponent, AgencyVerificationPanelComponent],
  template: `
    @if (error()) {
      <ds-card [pad]="true" elevation="xs"><p class="ai-error" role="alert">{{ error() }}</p></ds-card>
    } @else if (account(); as a) {
      <ds-card [pad]="true" elevation="xs">
        <div class="ai-card">
          <div class="ai-head">
            <h3 class="ai-title">Identité</h3>
            <ds-badge [status]="badge().status">{{ badge().label }}</ds-badge>
          </div>
          <dl class="ai-fields">
            <div class="ai-field"><dt>Nom de l'agence</dt><dd>{{ profile()?.displayName || a.agencyName || '—' }}</dd></div>
            @if (verification(); as v) {
              @if (v.rc) { <div class="ai-field"><dt>Registre de commerce</dt><dd>{{ v.rc }}</dd></div> }
              @if (v.ice) { <div class="ai-field"><dt>ICE</dt><dd>{{ v.ice }}</dd></div> }
              @if (v.contact) { <div class="ai-field"><dt>Contact de vérification</dt><dd>{{ v.contact }}</dd></div> }
            }
          </dl>
        </div>
      </ds-card>

      @if (profile(); as p) {
        <ds-card [pad]="true" elevation="xs">
          <div class="ai-card">
            <div class="ai-head">
              <div>
                <h3 class="ai-title">Profil public</h3>
                <p class="ai-muted">Ce que les propriétaires voient de l'agence dans l'annuaire de la bourse aux mandats.</p>
              </div>
              <a class="ai-link" routerLink="/pro/mandats/profil">Modifier le profil</a>
            </div>
            <dl class="ai-fields">
              <div class="ai-field ai-field--wide"><dt>Présentation</dt><dd class="ai-pre">{{ p.description || 'Pas encore de présentation.' }}</dd></div>
              <div class="ai-field"><dt>Langues parlées</dt><dd>{{ p.languages.length ? p.languages.join(', ') : '—' }}</dd></div>
              <div class="ai-field"><dt>Types de biens</dt><dd>{{ p.propertyTypes.length ? p.propertyTypes.join(', ') : '—' }}</dd></div>
              <div class="ai-field"><dt>Transactions</dt><dd>{{ transactions() || '—' }}</dd></div>
              <div class="ai-field"><dt>Zones d'intervention</dt><dd>{{ zones() || '—' }}</dd></div>
            </dl>
          </div>
        </ds-card>
      }

      @if (showVerificationPanel()) {
        <app-agency-verification-panel [verification]="verification()" (changed)="verification.set($event)"></app-agency-verification-panel>
      }
    } @else {
      <ds-card [pad]="true" elevation="xs">
        <ds-skeleton variant="heading" width="180px"></ds-skeleton>
        <ds-skeleton [lines]="3"></ds-skeleton>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ai-card { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ai-head { display: flex; flex-wrap: wrap; align-items: flex-start; justify-content: space-between; gap: var(--ds-space-3); }
    .ai-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .ai-muted { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ai-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-4) var(--ds-space-6); margin: 0; }
    .ai-field { display: flex; flex-direction: column; gap: var(--ds-space-1); padding-bottom: var(--ds-space-3); border-bottom: 1px solid var(--ds-divider); }
    .ai-field--wide { grid-column: 1 / -1; }
    .ai-field dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .ai-field dd { margin: 0; font-size: var(--ds-text-base); color: var(--ds-text); overflow-wrap: anywhere; }
    .ai-pre { white-space: pre-line; }
    .ai-link { display: inline-flex; align-items: center; min-height: 40px; padding: 0 var(--ds-space-4); border: 1px solid var(--ds-border);
      border-radius: var(--ds-radius-md); color: var(--ds-text); font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none; }
    .ai-link:hover { background: var(--ds-surface-offset); }
    .ai-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ai-error { margin: 0; color: var(--ds-error); }
  `],
})
export class AgencyInfoSettingsComponent {
  private readonly accounts = inject(AccountApiService);
  private readonly marketplace = inject(MarketplaceApiService);

  readonly account = signal<Account | null>(null);
  readonly profile = signal<AgencySettings | null>(null);
  readonly verification = signal<AgencyVerification | null>(null);
  readonly error = signal<string | null>(null);

  readonly badge = computed(() =>
    verificationBadge(this.account()?.agencyVerified || this.profile()?.verified || false, this.verification()));
  readonly transactions = computed(() =>
    (this.profile()?.transactions ?? []).map((t) => TRANSACTION_LABELS[t] ?? t).join(', '));
  readonly zones = computed(() => zonesLabel(this.profile()?.zones ?? []));
  /** Parcours de vérification, seulement s'il reste quelque chose à faire. */
  readonly showVerificationPanel = computed(() => {
    const v = this.verification();
    return !!v && v.status !== 'VERIFIED' && !this.account()?.agencyVerified;
  });

  constructor() {
    this.accounts.me().subscribe({
      next: (a) => this.account.set(a),
      error: () => this.error.set('Impossible de charger les informations de l’agence. Réessayez dans un instant.'),
    });
    // Profil et vérification dépendent du module « Bourse aux mandats » : sans lui (403), on
    // n'affiche que l'identité.
    this.marketplace.settings().subscribe({ next: (p) => this.profile.set(p), error: () => this.profile.set(null) });
    this.marketplace.verification().subscribe({ next: (v) => this.verification.set(v), error: () => this.verification.set(null) });
  }
}
