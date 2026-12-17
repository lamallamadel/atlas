import { inject } from '@angular/core';
import { CanActivateChildFn, Router, UrlTree } from '@angular/router';
import { Observable, catchError, map, of } from 'rxjs';
import { AccountApiService } from '../services/account-api.service';
import { safeReturnUrl } from '../utils/auth-session';

/** Adresse de l'écran de mise en route (une page, qui affiche l'étape en cours). */
export const ONBOARDING_ROUTE = '/pro/mise-en-route';

/** Page demandée avant la mise en route, rouverte une fois les étapes faites. */
export const ONBOARDING_RETURN_KEY = 'atlas.onboarding.returnUrl';

/**
 * Espace pro : tant qu'une étape bloquante attend (`onboarding.pending` de `GET /api/v1/me`),
 * toute page renvoie vers la mise en route. Après `AuthGuard` : la session est déjà là.
 *
 * Jamais d'enfermement : `/me` en échec (réseau, 403 d'un compte de la plateforme…) laisse passer,
 * et l'écran de mise en route lui-même n'est pas gardé.
 */
export const onboardingGuard: CanActivateChildFn = (_route, state): Observable<boolean | UrlTree> => {
  if (state.url === ONBOARDING_ROUTE || state.url.startsWith(ONBOARDING_ROUTE + '/')
      || state.url.startsWith(ONBOARDING_ROUTE + '?')) {
    return of(true);
  }
  const router = inject(Router);
  return inject(AccountApiService).me().pipe(
    map(account => {
      if (!account.onboarding?.pending?.length) return true;
      const target = safeReturnUrl(state.url);
      if (target) sessionStorage.setItem(ONBOARDING_RETURN_KEY, target);
      return router.parseUrl(account.onboarding.next || ONBOARDING_ROUTE);
    }),
    catchError(() => of(true)),
  );
};
