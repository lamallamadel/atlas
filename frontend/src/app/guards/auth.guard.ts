import { Injectable } from '@angular/core';
import { CanActivate, CanActivateChild, Router, ActivatedRouteSnapshot, RouterStateSnapshot, UrlTree } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { ACCOUNTANT_PAGES, isAccountantOnly, isAccountantPage, isPlatformOnly } from '../services/agency-role';
import { safeReturnUrl } from '../utils/auth-session';

@Injectable({ providedIn: 'root' })
export class AuthGuard implements CanActivate, CanActivateChild {

  constructor(private authService: AuthService, private router: Router) { }

  canActivate(
    route: ActivatedRouteSnapshot,
    state: RouterStateSnapshot
  ): boolean | UrlTree | Promise<boolean | UrlTree> {
    const ready = this.authService.sessionReady();
    return ready instanceof Promise ? ready.then(ok => this.decide(ok, state)) : this.decide(ready, state);
  }

  /** Un lien interne ne rejoue pas la garde du parent : chaque page de l'espace est vérifiée. */
  canActivateChild(
    route: ActivatedRouteSnapshot,
    state: RouterStateSnapshot
  ): boolean | UrlTree | Promise<boolean | UrlTree> {
    return this.canActivate(route, state);
  }

  private decide(signedIn: boolean, state: RouterStateSnapshot): boolean | UrlTree {
    if (signedIn) {
      // Cas d'usage n°1 : un compte propriétaire n'a pas d'espace Pro, il va dans le sien.
      const url = state.url || '';
      // « /proprietaire » commence aussi par « /pro » : on teste le segment entier.
      const proSpace = url === '/pro' || url.startsWith('/pro/') || url.startsWith('/pro?');
      if (proSpace && this.authService.hasRole('OWNER')) {
        return this.router.createUrlTree(['/proprietaire']);
      }
      // Modérateur Atlas (SF-26) : pas d'agence, donc pas d'espace Pro.
      if (proSpace && isPlatformOnly(this.authService)) {
        return this.router.createUrlTree(['/plateforme']);
      }
      // Comptable (SF-25) : son compte et la comptabilité seulement, le reste lui serait refusé.
      if (proSpace && isAccountantOnly(this.authService) && !isAccountantPage(url)) {
        return this.router.createUrlTree([ACCOUNTANT_PAGES[0]]);
      }
      // Compte Keycloak sans agence (claim org_id absent), hors équipe Atlas : le serveur refuserait
      // chaque appel, on explique plutôt que d'ouvrir un espace vide.
      if (this.authService.isOidcMode() && !this.authService.getOrgId()
        && !this.authService.hasRole('SUPER_ADMIN') && !this.authService.hasRole('MODERATOR')) {
        return this.router.createUrlTree(['/access-denied'], { queryParams: { raison: 'agence' } });
      }
      return true;
    }

    const back = safeReturnUrl(state.url);
    if (back) {
      sessionStorage.setItem('returnUrl', back);
    }
    return state.url.startsWith('/proprietaire')
      ? this.router.createUrlTree(['/login'], { queryParams: { espace: 'proprietaire' } })
      : this.router.createUrlTree(['/login']);
  }
}
