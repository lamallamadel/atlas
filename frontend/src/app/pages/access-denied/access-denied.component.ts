import { Component, computed, inject } from '@angular/core';
import { Location } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { AuthService } from '../../services/auth.service';
import { DsButtonComponent } from '../../design-system/primitives/ds-button/ds-button.component';

/**
 * Motif du refus, passé en paramètre `raison` :
 * - `role` : la route demande un rôle que le compte n'a pas (RoleGuard) ;
 * - `agence` : le serveur refuse le compte, sans agence dans le jeton (403 ORG_CLAIM_MISSING) ;
 * - `agence-differente` : l'agence demandée n'est pas celle du compte (403 ORG_MISMATCH) ;
 * - `suspendue` : l'équipe Atlas a suspendu l'organisation (403 ORG_SUSPENDED).
 */
export type AccessDeniedReason = 'role' | 'agence' | 'agence-differente' | 'suspendue' | 'autre';

@Component({
  selector: 'app-access-denied',
  standalone: true,
  imports: [DsButtonComponent, RouterLink],
  templateUrl: './access-denied.component.html',
  styleUrls: ['./access-denied.component.css'],
})
export class AccessDeniedComponent {
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly auth = inject(AuthService);
  private readonly params = toSignal(inject(ActivatedRoute).queryParamMap, { requireSync: true });

  readonly reason = computed<AccessDeniedReason>(() => {
    const raw = this.params().get('raison');
    return raw === 'role' || raw === 'agence' || raw === 'agence-differente' || raw === 'suspendue' ? raw : 'autre';
  });

  /** Page demandée (RoleGuard), sans paramètres. */
  readonly page = computed(() => (this.params().get('page') || '').split('?')[0] || null);

  /** Rôles exigés par la page (RoleGuard). */
  readonly requiredRoles = computed(() =>
    (this.params().get('roles') || '').split(',').map(r => r.trim()).filter(Boolean));

  readonly account = this.auth.accountSummary();

  /** Sans agence dans le jeton, l'espace de travail renverrait au même refus : on ne le propose pas. */
  readonly canGoHome = computed(() => this.reason() === 'role' || this.reason() === 'autre');

  readonly title = computed(() => {
    switch (this.reason()) {
      case 'agence': return 'Votre compte n’est rattaché à aucune agence';
      case 'agence-differente': return 'Cette agence n’est pas la vôtre';
      case 'suspendue': return 'Le compte de votre organisation est suspendu';
      case 'role': return 'Cette page ne fait pas partie de vos droits';
      default: return 'Accès refusé';
    }
  });

  goBack(): void {
    if (typeof window !== 'undefined' && window.history.length > 1) {
      this.location.back();
      return;
    }
    this.goHome();
  }

  goHome(): void {
    this.router.navigateByUrl(this.auth.homeUrl(), { replaceUrl: true });
  }

  reconnect(): void {
    this.auth.reconnect();
  }
}
