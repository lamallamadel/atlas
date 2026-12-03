import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { DsButtonComponent, DsCardComponent, DsIconComponent } from '../../design-system';
import { AuthService } from '../../services/auth.service';

/**
 * Paramètres → Sécurité. Mot de passe, double authentification et appareils connectés sont gérés
 * par le serveur de connexion (Keycloak) : la page y renvoie plutôt que d'imiter ses écrans.
 */
@Component({
  selector: 'app-security-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsCardComponent, DsIconComponent],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <div class="sc-card">
        <div class="sc-row">
          <span class="sc-icon" aria-hidden="true"><ds-icon name="lock" [size]="20"></ds-icon></span>
          <div class="sc-body">
            <h3 class="sc-title">Mot de passe et connexion</h3>
            @if (accountUrl) {
              <p class="sc-muted">Changez votre mot de passe, activez la double authentification et voyez les appareils connectés à votre compte.</p>
              <a class="sc-link" [href]="accountUrl" target="_blank" rel="noopener">Gérer la sécurité du compte<span class="sc-sr"> (nouvel onglet)</span></a>
            } @else {
              <p class="sc-muted">Vous êtes connecté avec un compte de démonstration : il n'a ni mot de passe ni double authentification à gérer.</p>
            }
          </div>
        </div>
      </div>
    </ds-card>

    <ds-card [pad]="true" elevation="xs">
      <div class="sc-row">
        <span class="sc-icon" aria-hidden="true"><ds-icon name="log-out" [size]="20"></ds-icon></span>
        <div class="sc-body">
          <h3 class="sc-title">Session</h3>
          <p class="sc-muted">Fermez votre session sur cet appareil, par exemple sur un ordinateur partagé à l'agence.</p>
          <div><ds-button variant="ghost" size="md" prefixIcon="log-out" (dsClick)="logout()">Se déconnecter</ds-button></div>
        </div>
      </div>
    </ds-card>
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .sc-row { display: flex; align-items: flex-start; gap: var(--ds-space-4); }
    .sc-icon { flex: none; display: inline-flex; align-items: center; justify-content: center; width: 40px; height: 40px;
      border-radius: var(--ds-radius-md); background: var(--ds-marine-hl); color: var(--ds-marine); }
    .sc-body { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-2); min-width: 0; }
    .sc-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .sc-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .sc-link { display: inline-flex; align-items: center; min-height: 40px; padding: 0 var(--ds-space-4); border-radius: var(--ds-radius-md);
      background: var(--ds-marine); color: var(--ds-text-inverse); font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none; }
    .sc-link:hover { background: var(--ds-marine-hover); }
    .sc-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .sc-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `],
})
export class SecuritySettingsComponent {
  private readonly auth = inject(AuthService);
  readonly accountUrl = this.auth.accountConsoleUrl();

  logout(): void {
    this.auth.logout();
  }
}
