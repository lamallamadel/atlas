import { Component } from '@angular/core';

/**
 * Retour de Keycloak (/auth/callback). Le travail est fait par AuthService.init() avant le
 * routage : échange du code, puis adresse de retour, ou page de connexion avec le motif d'échec.
 * Cette page ne s'affiche que le temps de cette navigation.
 */
@Component({
  selector: 'app-auth-callback',
  standalone: true,
  template: `
    <main class="auth-callback" aria-busy="true">
      <p role="status">Connexion en cours…</p>
    </main>
  `,
  styles: [`
    .auth-callback {
      min-height: 100vh;
      display: grid;
      place-items: center;
      color: var(--ds-text-muted);
    }
  `],
})
export class AuthCallbackComponent {}
