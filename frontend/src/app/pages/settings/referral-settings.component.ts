import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { longDate } from '../../services/billing-api.service';
import { RefereeState, ReferralApiService, ReferralMe } from '../../services/referral-api.service';

interface Badge { status: DsBadgeStatus; label: string }

/** État d'une agence recommandée, dit sans donnée de facturation (R-PAR-09). */
export const REFEREE_BADGES: Record<RefereeState, Badge> = {
  DEMANDE_RECUE: { status: 'neutral', label: 'Demande reçue' },
  EN_ESSAI: { status: 'info', label: 'En essai' },
  CLIENTE_EN_VERIFICATION: { status: 'info', label: 'Cliente, en vérification' },
  MOIS_GAGNE: { status: 'success', label: 'Mois gagné' },
  MOIS_APPLIQUE: { status: 'success', label: 'Mois déduit' },
  NON_RETENUE: { status: 'warning', label: 'Non retenue' },
};

/**
 * Paramètres → Agence → Parrainage (SF-14, phase 1) : le code et le lien de l'agence, ce qu'il
 * rapporte, et les agences recommandées. L'administrateur change de code et choisit si le nom de
 * l'agence est montré aux filleules ; les managers consultent. Rubrique visible seulement quand
 * `environment.referral` est allumé ; le serveur répond 404 tant que le module est éteint.
 */
@Component({
  selector: 'app-referral-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent],
  template: `
    @if (loading()) {
      <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="60%"></ds-skeleton><ds-skeleton variant="text" width="40%"></ds-skeleton></ds-card>
    } @else if (me(); as m) {
      @if (m.subscriptionInactive) {
        <p class="rf-note rf-note--warning" role="status">
          Votre abonnement n’est plus actif : les mois gagnés restent acquis et seront déduits dès la reprise de l’abonnement.
        </p>
      }

      <ds-card [pad]="true" elevation="xs">
        <div class="rf-card">
          <h3 class="rf-title">Votre code de parrainage</h3>
          <p class="rf-muted">Une agence qui s’inscrit avec votre code ou votre lien profite d’un essai de {{ m.refereeTrialDays }} jours. Quand elle devient cliente, vous gagnez un mois d’abonnement offert.</p>
          <dl class="rf-facts">
            <div>
              <dt>Code</dt>
              <dd><span class="rf-mono rf-code"><bdi dir="ltr">{{ m.code }}</bdi></span>
                <ds-button variant="ghost" size="sm" prefixIcon="copy" [ariaLabel]="'Copier le code'" (dsClick)="copy(m.code, 'Code copié.')">Copier</ds-button></dd>
            </div>
            <div>
              <dt>Lien</dt>
              <dd><span class="rf-mono rf-link"><bdi dir="ltr">{{ m.link }}</bdi></span>
                <ds-button variant="ghost" size="sm" prefixIcon="copy" [ariaLabel]="'Copier le lien'" (dsClick)="copy(m.link, 'Lien copié.')">Copier</ds-button></dd>
            </div>
          </dl>
          @if (m.canManage) {
            <div class="rf-actions">
              @if (confirmNew()) {
                <div class="rf-confirm" role="group" aria-label="Confirmer le changement de code">
                  <p class="rf-muted">L’ancien code reste valable 30 jours, puis il ne fonctionne plus. Les agences déjà recommandées restent les vôtres.</p>
                  <div class="rf-actions">
                    <ds-button variant="marine" size="sm" [loading]="busy() === 'code'" [disabled]="!!busy()" (dsClick)="newCode()">Changer de code</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="confirmNew.set(false)">Garder ce code</ds-button>
                  </div>
                </div>
              } @else {
                <ds-button variant="ghost" size="sm" (dsClick)="confirmNew.set(true)">Changer de code</ds-button>
              }
            </div>
            <label class="rf-check">
              <input type="checkbox" [checked]="m.showName" [disabled]="!!busy()" (change)="setShowName($any($event.target))" />
              <span>Montrer le nom de l’agence aux agences que vous recommandez</span>
            </label>
          }
        </div>
      </ds-card>

      <ds-card [pad]="true" elevation="xs">
        <div class="rf-card">
          <h3 class="rf-title">Ce que votre parrainage a rapporté</h3>
          <dl class="rf-facts rf-counters">
            <div><dt>Agences recommandées</dt><dd>{{ m.counters.recommended }}</dd></div>
            <div><dt>Devenues clientes</dt><dd>{{ m.counters.clients }}</dd></div>
            <div><dt>Mois gagnés</dt><dd>{{ m.counters.monthsEarned }}</dd></div>
            <div><dt>Mois à déduire</dt><dd>{{ m.counters.monthsLeftToApply }}</dd></div>
          </dl>
          @if (m.capReached) {
            <p class="rf-note rf-note--info">Vous avez atteint le plafond de {{ m.creditCap }} mois offerts sur 12 mois. Les agences que vous recommandez gardent leur essai.</p>
          } @else {
            <p class="rf-muted">Un mois offert par agence devenue cliente, jusqu’à {{ m.creditCap }} mois sur 12 mois. Il est déduit de votre prochaine facture.</p>
          }
        </div>
      </ds-card>

      <ds-card [pad]="true" elevation="xs">
        <div class="rf-card">
          <h3 class="rf-title">Agences recommandées</h3>
          @if (m.referees.length === 0) {
            <p class="rf-muted">Aucune agence pour l’instant. Partagez votre lien : il est gardé 90 jours par le navigateur de la personne qui l’ouvre.</p>
          } @else {
            <table class="rf-table">
              <thead><tr><th scope="col">Agence</th><th scope="col">Demande</th><th scope="col">État</th></tr></thead>
              <tbody>
                @for (r of m.referees; track $index) {
                  <tr>
                    <td>{{ r.agencyName ?? 'Agence en cours de création' }}</td>
                    <td>{{ date(r.requestedAt) }}</td>
                    <td><ds-badge [status]="badge(r.state).status">{{ badge(r.state).label }}</ds-badge>
                      @if (r.appliedAt) { <span class="rf-muted"> le {{ date(r.appliedAt) }}</span> }</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </div>
      </ds-card>
    } @else {
      <p class="rf-note rf-note--warning" role="alert">{{ loadError() }}</p>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .rf-card { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .rf-title { margin: 0; font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .rf-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .rf-facts { margin: 0; display: grid; gap: var(--ds-space-3) var(--ds-space-6); grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); }
    .rf-counters { grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); }
    .rf-facts dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.6px; text-transform: uppercase; color: var(--ds-text-muted); }
    .rf-facts dd { margin: var(--ds-space-1) 0 0; color: var(--ds-text); display: flex; align-items: center; flex-wrap: wrap; gap: var(--ds-space-2); }
    .rf-counters dd { font-size: var(--ds-text-xl); font-weight: 600; }
    .rf-mono { font-family: var(--ds-font-mono, monospace); }
    .rf-code { font-size: var(--ds-text-lg); font-weight: 600; letter-spacing: 1px; }
    .rf-link { word-break: break-all; font-size: var(--ds-text-sm); }
    .rf-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .rf-confirm { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .rf-check { display: flex; align-items: center; gap: var(--ds-space-2); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .rf-note { margin: 0; padding: var(--ds-space-3) var(--ds-space-4); border-radius: var(--ds-radius-md); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .rf-note--info { background: var(--ds-info-hl, var(--ds-surface-2)); border: 1px solid var(--ds-border); }
    .rf-note--warning { background: var(--ds-warning-hl, var(--ds-surface-2)); border: 1px solid var(--ds-border); }
    .rf-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .rf-table th { text-align: start; font-size: var(--ds-text-xs); font-weight: 600; text-transform: uppercase; letter-spacing: 0.6px; color: var(--ds-text-muted); padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-border); }
    .rf-table td { padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-border); color: var(--ds-text); }
  `],
})
export class ReferralSettingsComponent {
  private readonly api = inject(ReferralApiService);
  private readonly toast = inject(DsToastService);

  readonly loading = signal(true);
  readonly loadError = signal('');
  readonly me = signal<ReferralMe | null>(null);
  readonly busy = signal<'code' | 'name' | null>(null);
  readonly confirmNew = signal(false);

  constructor() {
    this.api.me().subscribe({
      next: (m) => { this.me.set(m); this.loading.set(false); },
      error: (err) => {
        this.loading.set(false);
        this.loadError.set(serverMessage(err, 'Le parrainage n’a pas pu être chargé.'));
      },
    });
  }

  newCode(): void {
    this.busy.set('code');
    this.api.newCode().subscribe({
      next: (m) => { this.me.set(m); this.busy.set(null); this.confirmNew.set(false); this.toast.success('Nouveau code enregistré.'); },
      error: (err) => { this.busy.set(null); this.toast.error(serverMessage(err, 'Le code n’a pas pu être changé.')); },
    });
  }

  setShowName(box: HTMLInputElement): void {
    const showName = box.checked;
    this.busy.set('name');
    this.api.setShowName(showName).subscribe({
      next: (m) => { this.me.set(m); this.busy.set(null); },
      error: (err) => {
        // Le serveur a gardé l'ancienne valeur : la case la reprend (la liaison [checked] ne change pas).
        box.checked = !showName;
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'Le réglage n’a pas pu être enregistré.'));
      },
    });
  }

  copy(text: string, done: string): void {
    navigator.clipboard?.writeText(text).then(
      () => this.toast.success(done),
      () => this.toast.error('Copie impossible : sélectionnez le texte.'),
    );
  }

  badge(state: RefereeState): Badge { return REFEREE_BADGES[state]; }
  date(iso: string | null): string { return longDate(iso); }
}
