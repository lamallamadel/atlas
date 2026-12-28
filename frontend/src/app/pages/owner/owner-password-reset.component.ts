import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import {
  DsButtonComponent,
  DsCardComponent,
  DsIconComponent,
  DsInputComponent,
  PageHeaderComponent,
} from '../../design-system';
import { OwnerApiService } from '../../services/owner-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';

type Step = 'phone' | 'password' | 'done';

/** Longueur minimale, comme la politique du realm (keycloak-realm-hardening.sh). */
export const OWNER_PASSWORD_MIN = 10;

/**
 * Mot de passe oublié d'un propriétaire (docs/PLAN_AUTH_ONBOARDING.md, phase 2) : son identifiant
 * est son téléphone, l'e-mail est facultatif, donc le code passe par SMS. Le serveur répond pareil
 * qu'un compte existe ou non ; le nouveau mot de passe ferme toutes les sessions du compte.
 */
@Component({
  selector: 'app-owner-password-reset',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsCardComponent, DsIconComponent, DsInputComponent, PageHeaderComponent],
  template: `
    <div class="pro-page owner-reset">
      <ds-page-header eyebrow="Propriétaires" titleAccent="Mot de passe oublié"
        description="Choisissez un nouveau mot de passe avec un code envoyé à votre téléphone.">
      </ds-page-header>

      <ds-card [pad]="true" elevation="sm">
        @switch (step()) {
          @case ('phone') {
            <form class="ds-form-stack" #fp="ngForm" (ngSubmit)="sendCode(fp)">
              <h2 class="or-title">Votre numéro de téléphone</h2>
              <p class="or-help">Celui avec lequel vous vous êtes inscrit : c'est votre identifiant de connexion.</p>
              <ds-input label="Téléphone" name="phone" type="tel" prefixIcon="phone" placeholder="06 12 34 56 78"
                [(ngModel)]="phone" required [error]="error()"></ds-input>
              <ds-button variant="marine" nativeType="submit" [loading]="busy()" [disabled]="busy() || !phone.trim()">Recevoir un code</ds-button>
            </form>
          }
          @case ('password') {
            <form class="ds-form-stack" #fc="ngForm" (ngSubmit)="complete(fc)">
              <h2 class="or-title">Nouveau mot de passe</h2>
              <p class="or-help" role="status">Si un compte existe pour le {{ phone }}, un code vient de lui être envoyé.
                <button type="button" class="or-link" (click)="restart()">Changer de numéro</button></p>
              <ds-input label="Code reçu" name="code" autocomplete="one-time-code" [(ngModel)]="code" required></ds-input>
              <ds-input [label]="'Nouveau mot de passe (' + min + ' caractères au moins)'" type="password" name="password"
                autocomplete="new-password" prefixIcon="lock" [(ngModel)]="password" required minlength="10"></ds-input>
              @if (error()) { <p class="or-error" role="alert">{{ error() }}</p> }
              <ds-button variant="marine" nativeType="submit" [loading]="busy()"
                [disabled]="busy() || !code.trim() || password.length < min">Changer le mot de passe</ds-button>
            </form>
          }
          @case ('done') {
            <div class="or-done">
              <span class="or-done__icon" aria-hidden="true"><ds-icon name="check" [size]="28"></ds-icon></span>
              <h2 class="or-title" tabindex="-1" id="or-done-title">Mot de passe changé</h2>
              <p class="or-help">Vos autres appareils ont été déconnectés. Connectez-vous avec votre numéro et ce nouveau mot de passe.</p>
              <ds-button variant="marine" (dsClick)="login()">Se connecter</ds-button>
            </div>
          }
        }
      </ds-card>

      @if (step() !== 'done') {
        <p class="or-footnote">Pas encore de compte ? <a class="or-link" routerLink="/proprietaire/inscription">S'inscrire</a></p>
      }
    </div>
  `,
  styles: [`
    .owner-reset { max-width: 560px; display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .or-title { margin: 0; font-size: var(--ds-text-lg); font-weight: 700; color: var(--ds-marine); }
    .or-title:focus { outline: none; }
    .or-help { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .or-error { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-error); }
    .or-link { padding: 0; border: none; background: none; color: var(--ds-marine); font: inherit; text-decoration: underline; cursor: pointer; }
    .or-footnote { margin: 0; text-align: center; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .or-done { display: flex; flex-direction: column; align-items: center; gap: var(--ds-space-4); text-align: center; padding: var(--ds-space-4) 0; }
    .or-done__icon { display: inline-flex; align-items: center; justify-content: center; width: 56px; height: 56px; border-radius: 50%; background: var(--ds-success-hl); color: var(--ds-success); }
  `],
})
export class OwnerPasswordResetComponent {
  private readonly api = inject(OwnerApiService);
  private readonly router = inject(Router);

  readonly min = OWNER_PASSWORD_MIN;
  readonly step = signal<Step>('phone');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  phone = '';
  code = '';
  password = '';

  sendCode(form: NgForm): void {
    if (form.invalid || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.api.startPasswordReset(this.phone.trim()).subscribe({
      next: () => { this.busy.set(false); this.step.set('password'); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Envoi du code impossible, réessayez.')); },
    });
  }

  complete(form: NgForm): void {
    if (form.invalid || this.busy() || this.password.length < this.min) return;
    this.busy.set(true);
    this.error.set(null);
    this.api.completePasswordReset({ phone: this.phone.trim(), code: this.code.trim(), password: this.password }).subscribe({
      next: () => {
        this.busy.set(false);
        this.password = '';
        this.step.set('done');
        queueMicrotask(() => document.getElementById('or-done-title')?.focus());
      },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Le changement n’a pas abouti, réessayez.')); },
    });
  }

  restart(): void {
    this.code = '';
    this.password = '';
    this.error.set(null);
    this.step.set('phone');
  }

  /** La page de connexion commune ; un compte propriétaire est ensuite dirigé vers son espace. */
  login(): void {
    sessionStorage.setItem('returnUrl', '/proprietaire');
    void this.router.navigate(['/login'], { queryParams: { espace: 'proprietaire' } });
  }
}
