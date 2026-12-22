/**
 * Rôles d'agence (étape 6). Même lecture que le serveur : `PRO` vaut `AGENT`, `SUPER_ADMIN` a les
 * droits d'un administrateur. Le front s'en sert pour masquer des actions ; le serveur décide.
 */
export type AgencyRole = 'ADMIN' | 'MANAGER' | 'AGENT' | 'ACCOUNTANT';

export const AGENCY_ROLES: readonly AgencyRole[] = ['AGENT', 'MANAGER', 'ADMIN', 'ACCOUNTANT'];

export const AGENCY_ROLE_LABELS: Record<AgencyRole, string> = {
  ADMIN: 'Administrateur',
  MANAGER: 'Manager',
  AGENT: 'Agent',
  ACCOUNTANT: 'Comptable',
};

/** Ce dont les règles ont besoin d'AuthService. */
export interface RoleSource {
  hasRole(role: string): boolean;
}

export function agencyRoleOf(auth: RoleSource): AgencyRole | null {
  if (auth.hasRole('ADMIN') || auth.hasRole('SUPER_ADMIN')) return 'ADMIN';
  if (auth.hasRole('MANAGER')) return 'MANAGER';
  if (auth.hasRole('AGENT') || auth.hasRole('PRO')) return 'AGENT';
  if (auth.hasRole('ACCOUNTANT')) return 'ACCOUNTANT';
  return null;
}

/**
 * Comptable de l'agence sans autre rôle (SF-25) : ni dossiers, ni annonces, ni clients. Le serveur
 * ne lui ouvre que son compte et la comptabilité, l'écran ne propose donc que ces pages.
 */
export function isAccountantOnly(auth: RoleSource): boolean {
  return agencyRoleOf(auth) === 'ACCOUNTANT' && !auth.hasRole('MODERATOR');
}

/** Pages de l'espace Pro ouvertes au comptable seul ; la première est son accueil. */
export const ACCOUNTANT_PAGES: readonly string[] = [
  '/pro/comptabilite',
  '/pro/parametres/profil',
  '/pro/parametres/preferences',
  '/pro/parametres/securite',
];

/** L'adresse (chemin, avec ou sans paramètres) est-elle une page du comptable ? */
export function isAccountantPage(url: string): boolean {
  const path = url.split(/[?#]/)[0];
  return ACCOUNTANT_PAGES.some((p) => path === p || path.startsWith(p + '/'));
}

/**
 * Équipe Atlas sans rôle d'agence (modérateur, SF-26) : ni dossiers, ni abonnement, ni équipe. Les
 * routes d'agence lui répondent 403, l'écran ne les appelle donc pas.
 */
export function isPlatformOnly(auth: RoleSource): boolean {
  return auth.hasRole('MODERATOR') && agencyRoleOf(auth) === null;
}

export function isManagerOrAdmin(auth: RoleSource): boolean {
  const role = agencyRoleOf(auth);
  return role === 'ADMIN' || role === 'MANAGER';
}

/** Rôles qu'un utilisateur peut inviter : tous pour l'admin, des agents pour le manager. */
export function invitableRoles(auth: RoleSource): AgencyRole[] {
  const role = agencyRoleOf(auth);
  if (role === 'ADMIN') return [...AGENCY_ROLES];
  if (role === 'MANAGER') return ['AGENT'];
  return [];
}
