import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { OAuthAppsApiService, OAuthGrantView, isFeatureDisabled } from '../../services/oauth-apps-api.service';

/**
 * Paramètres → Compte → Applications autorisées (SF-28, EX-OAU-017) : les applications que le
 * membre a autorisées à agir en son nom, et le retrait de chacune. Retirer refuse aussitôt ses
 * jetons et supprime ses abonnements aux événements.
 */
@Component({
  selector: 'app-authorized-apps-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (loading()) {
      <ds-skeleton variant="rect" height="72px"></ds-skeleton>
    } @else if (disabled()) {
      <ds-card [pad]="true"><p class="aa-muted" role="status">L’API publique est coupée pour votre agence : aucune application ne peut agir en votre nom.</p></ds-card>
    } @else if (!grants().length) {
      <ds-card [pad]="true"><p class="aa-muted">Vous n’avez autorisé aucune application. Quand un outil de l’agence vous demandera l’accès, il apparaîtra ici.</p></ds-card>
    } @else {
      <ul class="aa-list">
        @for (g of grants(); track g.id) {
          <li data-testid="authorized-app">
            <ds-card [pad]="true">
              <strong>{{ g.appName }}</strong>
              <p class="aa-muted">Peut : {{ labels(g) }}</p>
              <p class="aa-muted">Autorisée le {{ g.grantedAt | date: 'd MMM y' : '' : 'fr-FR' }}
                · {{ g.lastUsedAt ? 'dernier usage le ' + (g.lastUsedAt | date: 'd MMM y, HH:mm' : '' : 'fr-FR') : 'jamais utilisée' }}
                · {{ g.requestsLast30Days }} appel{{ g.requestsLast30Days > 1 ? 's' : '' }} sur 30 jours</p>
              @if (g.paused) {
                <p class="aa-paused" data-testid="authorized-app-paused" role="status">Votre administrateur ne permet plus cette application aux membres : elle ne peut pas agir en votre nom pour l’instant.</p>
              }
              <div class="aa-actions">
                @if (revoking() === g.id) {
                  <p class="aa-confirm">L’application perd l’accès tout de suite ; elle devra vous redemander votre accord.</p>
                  <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="revoke(g)">Retirer l’accès</ds-button>
                  <ds-button variant="ghost" size="sm" (dsClick)="revoking.set(null)">Annuler</ds-button>
                } @else {
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="revoking.set(g.id)" [attr.aria-label]="'Retirer l’accès de ' + g.appName">Retirer l’accès</ds-button>
                }
              </div>
            </ds-card>
          </li>
        }
      </ul>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .aa-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3); }
    .aa-muted { margin: var(--ds-space-1) 0 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .aa-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .aa-paused { margin: var(--ds-space-2) 0 0; font-size: var(--ds-text-sm); color: var(--ds-warning-text, var(--ds-text)); }
    .aa-confirm { margin: 0; flex-basis: 100%; font-size: var(--ds-text-sm); }
  `],
})
export class AuthorizedAppsSettingsComponent {
  private readonly api = inject(OAuthAppsApiService);
  private readonly toasts = inject(DsToastService);

  readonly grants = signal<OAuthGrantView[]>([]);
  readonly loading = signal(true);
  readonly disabled = signal(false);
  readonly busy = signal(false);
  readonly revoking = signal<number | null>(null);

  constructor() {
    this.load();
  }

  private load(): void {
    this.api.myGrants().subscribe({
      next: (g) => { this.grants.set(g); this.loading.set(false); },
      error: (err) => {
        this.loading.set(false);
        if (isFeatureDisabled(err)) this.disabled.set(true);
        else this.toasts.error(serverMessage(err, 'Vos applications autorisées n’ont pas pu être lues.'));
      },
    });
  }

  labels(g: OAuthGrantView): string {
    return g.scopes.map((s) => s.label).join(', ') || '—';
  }

  revoke(g: OAuthGrantView): void {
    this.busy.set(true);
    this.api.revokeMine(g.id).subscribe({
      next: () => { this.busy.set(false); this.revoking.set(null); this.toasts.success('Accès retiré'); this.load(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Retrait impossible.')); },
    });
  }
}
