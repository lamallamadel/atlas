/**
 * Règles de la session Keycloak qui ne dépendent pas d'Angular (docs/PLAN_AUTH_ONBOARDING.md,
 * phase 1) : adresse de retour après connexion, motifs affichés sur la page de connexion.
 */

/** Pages qui ne peuvent pas servir d'adresse de retour (on y bouclerait). */
const NOT_A_RETURN = ['/login', '/auth/callback', '/access-denied', '/session-expired'];

/**
 * Adresse de retour sûre : un chemin de l'application (commence par un seul « / »), jamais une autre
 * origine (`//hote`, `/\hote`, `https://…`), ni la connexion elle-même. `null` sinon.
 */
export function safeReturnUrl(raw: string | null | undefined): string | null {
  if (typeof raw !== 'string') return null;
  const url = raw.trim();
  if (!url.startsWith('/') || url.startsWith('//') || url.startsWith('/\\')) return null;
  // caractère de contrôle (saut de ligne, tabulation…) : refusé
  if ([...url].some(ch => ch.charCodeAt(0) < 0x20)) return null;
  const path = url.split(/[?#]/)[0];
  if (NOT_A_RETURN.some(p => path === p || path.startsWith(p + '/'))) return null;
  return url;
}

/**
 * Pourquoi la page de connexion s'affiche, lu dans `?state=` (renvoyé par Keycloak après la
 * déconnexion, ou posé par l'application) ou `?erreur=` (retour de connexion en échec).
 */
export type SessionNotice =
  | 'deconnecte'
  | 'supprime'
  | 'inactivite'
  | 'expiree'
  | 'annulee'
  | 'indisponible'
  | 'invalide'
  | 'echec';

const NOTICES: Record<SessionNotice, { text: string; kind: 'info' | 'error' }> = {
  deconnecte: { text: 'Vous êtes déconnecté.', kind: 'info' },
  supprime: { text: 'Votre compte est supprimé.', kind: 'info' },
  inactivite: {
    text: 'Session fermée après 30 minutes sans activité. Reconnectez-vous pour continuer.',
    kind: 'info',
  },
  expiree: { text: 'Votre session a expiré. Reconnectez-vous pour continuer.', kind: 'info' },
  annulee: { text: 'Connexion annulée.', kind: 'info' },
  indisponible: {
    text: 'Le service de connexion ne répond pas. Réessayez dans un instant.',
    kind: 'error',
  },
  invalide: {
    text: 'Ce retour de connexion n’est plus valable (page rechargée ou lien ancien). Reconnectez-vous.',
    kind: 'error',
  },
  echec: { text: 'La connexion n’a pas abouti. Réessayez.', kind: 'error' },
};

export function sessionNotice(code: string | null | undefined): { text: string; kind: 'info' | 'error' } | null {
  return code && Object.prototype.hasOwnProperty.call(NOTICES, code) ? NOTICES[code as SessionNotice] : null;
}

/**
 * Motif à afficher pour un retour de Keycloak en erreur (`?error=` de la RFC 6749 / OIDC).
 * `login_required` n'arrive qu'avec `prompt=none`, que l'application n'utilise pas : traité comme
 * une session expirée.
 */
export function callbackNotice(error: string | null | undefined): SessionNotice {
  switch (error) {
    case 'access_denied':
      return 'annulee';
    case 'login_required':
    case 'interaction_required':
      return 'expiree';
    case 'temporarily_unavailable':
    case 'server_error':
      return 'indisponible';
    case 'invalid_request':
    case 'invalid_grant':
    case 'invalid_state':
      return 'invalide';
    default:
      return 'echec';
  }
}

/**
 * Exécute `task` sous un verrou partagé par tous les onglets de l'origine (Web Locks API), ou
 * directement si le navigateur ne la connaît pas. Sert au renouvellement des jetons : avec la
 * rotation Keycloak, deux renouvellements simultanés avec le même refresh token ferment la session.
 */
export function withCrossTabLock<T>(name: string, task: () => Promise<T>): Promise<T> {
  const locks = typeof navigator !== 'undefined' ? (navigator as Navigator & { locks?: LockManager }).locks : undefined;
  if (!locks?.request) return task();
  return locks.request(name, () => task()) as Promise<T>;
}
