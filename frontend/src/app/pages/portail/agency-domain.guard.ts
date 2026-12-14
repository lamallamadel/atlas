import { DOCUMENT } from '@angular/common';
import { InjectionToken, inject } from '@angular/core';
import { CanActivateFn, Router, UrlTree } from '@angular/router';
import { Observable, catchError, map, of } from 'rxjs';
import { PortailService } from '../../services/portail.service';
import { environment } from '../../../environments/environment';

/** Hôte qui peut être le domaine propre d'une agence : ni local, ni adresse IP, ni un hôte d'Atlas. */
export function isAgencyDomainCandidate(host: string, platformHosts: readonly string[]): boolean {
  const h = (host || '').toLowerCase();
  if (!h || h === 'localhost' || h.endsWith('.localhost') || !h.includes('.')) return false;
  if (/^[0-9.]+$/.test(h) || h.includes(':')) return false;
  return !platformHosts.some((p) => h === p || h.endsWith('.' + p));
}

/** Nom d'hôte de la page ouverte (remplaçable dans les tests). */
export const PAGE_HOST = new InjectionToken<string>('PAGE_HOST', {
  providedIn: 'root',
  factory: () => inject(DOCUMENT).location?.hostname ?? '',
});

let resolved: { host: string; path: string | null } | null = null;

/** Pour les tests : oublie la réponse gardée pour la visite. */
export function resetAgencyDomainCache(): void {
  resolved = null;
}

/**
 * Accueil du portail ouvert sur le domaine propre d'une agence (SF-13, EX-MB-005) : on montre la
 * page de cette agence. Une seule question au serveur par visite ; en cas d'erreur, l'accueil
 * normal s'affiche.
 */
export const agencyDomainGuard: CanActivateFn = (): Observable<boolean | UrlTree> | boolean | UrlTree => {
  const host = inject(PAGE_HOST);
  if (!isAgencyDomainCandidate(host, environment.platformHosts ?? [])) return true;
  const router = inject(Router);
  if (resolved?.host === host) {
    return resolved.path ? router.parseUrl(resolved.path) : true;
  }
  return inject(PortailService)
    .agencyForDomain(host)
    .pipe(
      map((r) => {
        resolved = { host, path: r?.path ?? null };
        return r?.path ? router.parseUrl(r.path) : true;
      }),
      catchError(() => {
        resolved = { host, path: null };
        return of(true);
      }),
    );
};
