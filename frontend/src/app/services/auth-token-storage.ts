import { OAuthStorage } from 'angular-oauth2-oidc';

/**
 * Stockage des jetons Keycloak (docs/PLAN_AUTH_ONBOARDING.md, phase 1).
 *
 * - `refresh_token` : `localStorage`, une seule chaîne pour tous les onglets. Keycloak tourne le
 *   refresh token à chaque usage (rotation) et refuse une seconde chaîne de la même session
 *   (« Stale token ») ; une réutilisation ferme la session. Les onglets partagent donc la même
 *   chaîne et ne la renouvellent que sous verrou (`withCrossTabLock`).
 * - `nonce`, `PKCE_verifier`, `session_state` : `sessionStorage`, le temps de l'aller-retour de
 *   connexion dans l'onglet qui l'a lancé.
 * - Tout le reste (access token, id token, échéances) : en mémoire, perdu au rechargement de la
 *   page (le refresh token en redonne un). Un onglet qui renouvelle les jetons les passe aux
 *   autres (`adopt`).
 */
export class AtlasTokenStorage implements OAuthStorage {
  static readonly SHARED_PREFIX = 'atlas.oidc.';
  private static readonly SHARED = new Set(['refresh_token']);
  private static readonly TAB = new Set(['nonce', 'PKCE_verifier', 'session_state']);

  private readonly memory = new Map<string, string>();

  getItem(key: string): string | null {
    if (AtlasTokenStorage.SHARED.has(key)) {
      return safe(() => localStorage.getItem(AtlasTokenStorage.SHARED_PREFIX + key));
    }
    if (AtlasTokenStorage.TAB.has(key)) {
      return safe(() => sessionStorage.getItem(AtlasTokenStorage.SHARED_PREFIX + key));
    }
    return this.memory.get(key) ?? null;
  }

  setItem(key: string, data: string): void {
    if (AtlasTokenStorage.SHARED.has(key)) {
      safe(() => localStorage.setItem(AtlasTokenStorage.SHARED_PREFIX + key, data));
      return;
    }
    if (AtlasTokenStorage.TAB.has(key)) {
      safe(() => sessionStorage.setItem(AtlasTokenStorage.SHARED_PREFIX + key, data));
      return;
    }
    this.memory.set(key, data);
  }

  removeItem(key: string): void {
    if (AtlasTokenStorage.SHARED.has(key)) {
      safe(() => localStorage.removeItem(AtlasTokenStorage.SHARED_PREFIX + key));
      return;
    }
    if (AtlasTokenStorage.TAB.has(key)) {
      safe(() => sessionStorage.removeItem(AtlasTokenStorage.SHARED_PREFIX + key));
      return;
    }
    this.memory.delete(key);
  }

  /** Jetons de l'onglet (hors refresh token, déjà partagé) à transmettre aux autres onglets. */
  tabTokens(): Record<string, string> {
    return Object.fromEntries(this.memory.entries());
  }

  /** Reprend les jetons renouvelés par un autre onglet. */
  adopt(entries: Record<string, string>): void {
    this.memory.clear();
    for (const [key, value] of Object.entries(entries)) {
      if (typeof value === 'string' && !AtlasTokenStorage.SHARED.has(key) && !AtlasTokenStorage.TAB.has(key)) {
        this.memory.set(key, value);
      }
    }
  }

  /** Efface tout : mémoire, chaîne partagée, valeurs de l'onglet. */
  clear(): void {
    this.memory.clear();
    for (const key of AtlasTokenStorage.SHARED) this.removeItem(key);
    for (const key of AtlasTokenStorage.TAB) this.removeItem(key);
  }
}

function safe<T>(op: () => T): T | null {
  try {
    return op();
  } catch {
    return null; // stockage indisponible (navigation privée stricte) : comme vide
  }
}
