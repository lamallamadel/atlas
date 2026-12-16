import { DemoAccount } from './demo-accounts';
import { encodeBase64Url } from '../../utils/base64url';

/**
 * Jeton « mock-demo-<en-tête>.<charge utile>.demo » : le backend en mode mock lit sub, rôles et
 * org_id dans la charge utile (SecurityConfig.demoJwt). Refusé par un backend relié à Keycloak.
 */
export function demoToken(account: DemoAccount, nowSeconds = Math.floor(Date.now() / 1000)): string {
  const header = { alg: 'none', typ: 'JWT' };
  const payload = {
    sub: account.sub,
    name: account.name,
    preferred_username: account.sub,
    email: account.email,
    org_id: account.orgId,
    roles: account.roles,
    realm_access: { roles: account.roles },
    iat: nowSeconds,
    exp: nowSeconds + 8 * 3600,
  };
  return `mock-demo-${encodeBase64Url(JSON.stringify(header))}.${encodeBase64Url(JSON.stringify(payload))}.demo`;
}

/** Page d'arrivée selon le profil. */
export function demoLanding(account: DemoAccount): string {
  if (account.roles.includes('OWNER')) return '/proprietaire';
  if (account.roles.includes('SUPER_ADMIN') || account.roles.includes('MODERATOR')) return '/plateforme/moderation';
  return '/dashboard';
}

/**
 * Jeton des boutons « Mock admin » et « Connexion simulée » (backend en mode mock) :
 * « mock-<en-tête>.<charge utile>.mock-signature ». L'agence (org_id) est celle choisie sur la page,
 * comme l'en-tête X-Org-Id : sans elle, le serveur refuse chaque écran (403). Base64url sans « = » :
 * un « = » au milieu du jeton le fait rejeter (401).
 */
export function mockLoginToken(roles: string[], orgId: string, nowMs = Date.now()): string {
  const header = { alg: 'HS256', typ: 'JWT' };
  const payload = {
    sub: 'mock-user-' + nowMs,
    org_id: orgId,
    roles,
    realm_access: { roles },
    exp: Math.floor(nowMs / 1000) + 8 * 3600,
  };
  return `mock-${encodeBase64Url(JSON.stringify(header))}.${encodeBase64Url(JSON.stringify(payload))}.mock-signature`;
}
