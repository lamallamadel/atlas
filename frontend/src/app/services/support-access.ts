import { InjectionToken, signal } from '@angular/core';

/** Accès support renvoyé par le serveur (SF-26, EX-PLT-010). */
export interface SupportAccessView {
  orgId: string;
  agencyName: string;
  openedAt: string;
  expiresAt: string;
  /** Durée restante : l'écran n'a pas à connaître le fuseau du serveur. */
  remainingSeconds: number;
}

export interface SupportSession {
  orgId: string;
  agencyName: string;
  /** Fin, à l'horloge de ce navigateur (millisecondes). */
  endsAt: number;
}

/**
 * Entrer dans une agence et en sortir rechargent la page : aucun écran ni cache en mémoire ne garde
 * les données de l'organisation précédente.
 */
export const PAGE_LOADER = new InjectionToken<(url: string) => void>('PAGE_LOADER', {
  providedIn: 'root',
  factory: () => (url: string) => window.location.assign(url),
});

const KEY = 'atlas_support_access';

/**
 * État de l'onglet, hors de l'injection : l'intercepteur HTTP le lit, il ne peut donc pas dépendre
 * d'un service qui utilise HttpClient. Le serveur reste juge (403 `SUPPORT_ACCESS_REQUIRED`).
 */
const session = signal<SupportSession | null>(read());

/** Session gardée, même si l'heure de fin vient de passer (pour l'affichage). */
export const supportSession = session.asReadonly();

export function activeSupport(): SupportSession | null {
  const s = session();
  return s && s.endsAt > Date.now() ? s : null;
}

export function startSupport(view: SupportAccessView): void {
  const s: SupportSession = {
    orgId: view.orgId,
    agencyName: view.agencyName,
    endsAt: Date.now() + view.remainingSeconds * 1000,
  };
  session.set(s);
  try {
    sessionStorage.setItem(KEY, JSON.stringify(s));
  } catch {
    // Sans stockage, l'accès se perd au rechargement : rien de faux, il faut le rouvrir.
  }
}

export function clearSupport(): void {
  session.set(null);
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    // ignore
  }
}

/** Fiche de l'agence dans la console, où l'on revient en quittant l'accès. */
export function agencySheetUrl(orgId: string, expired = false): string {
  return `/plateforme/organisations/${encodeURIComponent(orgId)}${expired ? '?acces=expire' : ''}`;
}

/**
 * Routes qui visent une organisation par leur adresse, ou aucune : mêmes préfixes que
 * `SupportAccessGuard`. Les erreurs d'écran sont celles de l'équipe, pas de l'agence suivie.
 */
const OWN_ORGANIZATION = /\/api\/v1\/(admin\/(?!organization\/settings)|system\/config|portal\/|webhooks\/|public\/|auth\/|observability\/client-errors)/;

/** Organisation à envoyer dans `X-Org-Id` : l'agence suivie pour ses routes, la sienne sinon. */
export function organizationFor(url: string, own: string): string {
  const support = activeSupport();
  return support && !OWN_ORGANIZATION.test(url) ? support.orgId : own;
}

function read(): SupportSession | null {
  try {
    const s = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as SupportSession | null;
    return s && typeof s.orgId === 'string' && typeof s.endsAt === 'number' ? s : null;
  } catch {
    return null;
  }
}
