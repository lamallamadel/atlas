import { Injectable } from '@angular/core';
import { CanActivate, ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { AuthService } from '../services/auth.service';

@Injectable({
  providedIn: 'root'
})
export class RoleGuard implements CanActivate {

  constructor(
    private authService: AuthService,
    private router: Router
  ) {}

  canActivate(
    route: ActivatedRouteSnapshot,
    state?: RouterStateSnapshot
  ): boolean | UrlTree | Promise<boolean | UrlTree> {
    // Lancée en même temps qu'AuthGuard : les rôles se lisent après le renouvellement du jeton.
    const ready = this.authService.sessionReady();
    return ready instanceof Promise ? ready.then(() => this.decide(route, state)) : this.decide(route, state);
  }

  private decide(route: ActivatedRouteSnapshot, state?: RouterStateSnapshot): boolean | UrlTree {
    const requiredRoles = route.data['roles'] as string[];

    if (!requiredRoles || requiredRoles.length === 0) {
      return true;
    }

    const hasRequiredRole = requiredRoles.some(role => this.authService.hasRole(role));

    if (hasRequiredRole) {
      return true;
    }

    // La page d'accès refusé dit quelle page et quels rôles manquent, et propose d'aller ailleurs.
    return this.router.createUrlTree(['/access-denied'], {
      queryParams: {
        raison: 'role',
        page: state?.url || null,
        roles: requiredRoles.join(',')
      }
    });
  }
}
