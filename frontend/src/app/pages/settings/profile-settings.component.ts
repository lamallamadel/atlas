import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DsAvatarComponent, DsBadgeComponent, DsCardComponent, DsSkeletonComponent } from '../../design-system';
import { Account, AccountApiService } from '../../services/account-api.service';
import { AuthService } from '../../services/auth.service';
import { isManagerOrAdmin } from '../../services/agency-role';

/**
 * Paramètres → Profil : identité de l'utilisateur et son agence, en lecture. Nom, e-mail et
 * téléphone viennent du compte de connexion ; ils se modifient dans la console du compte (la
 * modification depuis Atlas arrive avec le lot 2).
 */
@Component({
  selector: 'app-profile-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsAvatarComponent, DsBadgeComponent, DsCardComponent, DsSkeletonComponent],
  template: `
    <ds-card [pad]="true" elevation="xs">
      @if (error()) {
        <p class="pf-error" role="alert">{{ error() }}</p>
      } @else if (account(); as a) {
        <div class="pf">
          <div class="pf-head">
            <ds-avatar [name]="a.name || '?'" size="xl"></ds-avatar>
            <div class="pf-id">
              <p class="pf-name">{{ a.name || 'Nom non renseigné' }}</p>
              <p class="pf-sub">
                {{ a.roleLabel || 'Membre' }} · {{ a.agencyName || 'Agence' }}
                @if (a.agencyVerified) { <ds-badge status="success" size="sm">Agence vérifiée</ds-badge> }
              </p>
            </div>
          </div>

          <dl class="pf-fields">
            <div class="pf-field"><dt>Prénom</dt><dd>{{ a.firstName || '—' }}</dd></div>
            <div class="pf-field"><dt>Nom</dt><dd>{{ a.lastName || '—' }}</dd></div>
            <div class="pf-field"><dt>E-mail</dt><dd>{{ a.email || '—' }}</dd></div>
            <div class="pf-field"><dt>Téléphone</dt><dd>@if (a.phone) { <bdi dir="ltr">{{ a.phone }}</bdi> } @else { — }</dd></div>
          </dl>

          <div class="pf-foot">
            @if (accountUrl) {
              <p class="pf-hint">Ces informations viennent de votre compte de connexion. Modifiez-les dans votre compte, puis reconnectez-vous pour les voir ici.</p>
              <a class="pf-link" [href]="accountUrl" target="_blank" rel="noopener">Modifier dans mon compte<span class="pf-sr"> (nouvel onglet)</span></a>
            } @else {
              <p class="pf-hint">Ces informations viennent de votre compte de connexion. Un compte de démonstration ne peut pas les modifier.</p>
            }
            @if (!manager) {
              <p class="pf-hint">Votre rôle dans l'agence est fixé par son administrateur.</p>
            }
          </div>
        </div>
      } @else {
        <div class="pf-head">
          <ds-skeleton variant="circle" width="64px" height="64px"></ds-skeleton>
          <div class="pf-id"><ds-skeleton width="220px" height="24px"></ds-skeleton><ds-skeleton width="160px" height="16px"></ds-skeleton></div>
        </div>
      }
    </ds-card>
  `,
  styles: [`
    .pf { display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .pf-head { display: flex; align-items: center; gap: var(--ds-space-4); }
    .pf-id { display: flex; flex-direction: column; gap: var(--ds-space-1); min-width: 0; }
    .pf-name { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-xl); font-weight: 600; color: var(--ds-text); }
    .pf-sub { margin: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pf-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-4) var(--ds-space-6); margin: 0; }
    .pf-field { display: flex; flex-direction: column; gap: var(--ds-space-1); padding-bottom: var(--ds-space-3); border-bottom: 1px solid var(--ds-divider); }
    .pf-field dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .pf-field dd { margin: 0; font-size: var(--ds-text-base); color: var(--ds-text); overflow-wrap: anywhere; }
    .pf-foot { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-2); }
    .pf-hint { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pf-link { display: inline-flex; align-items: center; min-height: 40px; padding: 0 var(--ds-space-4); border: 1px solid var(--ds-border);
      border-radius: var(--ds-radius-md); color: var(--ds-text); font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none; }
    .pf-link:hover { background: var(--ds-surface-offset); }
    .pf-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .pf-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .pf-error { margin: 0; color: var(--ds-error); }
  `],
})
export class ProfileSettingsComponent {
  private readonly api = inject(AccountApiService);
  private readonly auth = inject(AuthService);
  readonly accountUrl = this.auth.accountConsoleUrl();
  readonly manager = isManagerOrAdmin(this.auth);

  readonly account = signal<Account | null>(null);
  readonly error = signal<string | null>(null);

  constructor() {
    this.api.me().subscribe({
      next: (a) => this.account.set(a),
      error: () => this.error.set('Impossible de charger votre profil. Réessayez dans un instant.'),
    });
  }
}
