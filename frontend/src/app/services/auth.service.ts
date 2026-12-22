import { clearSupport } from './support-access';
import { ACCOUNTANT_PAGES, isAccountantOnly, isPlatformOnly } from './agency-role';
import { Injectable, NgZone, OnDestroy } from '@angular/core';
import { OAuthService, AuthConfig } from 'angular-oauth2-oidc';
import { Router } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { environment } from '../../environments/environment';
import { decodeBase64Url } from '../utils/base64url';
import { AtlasTokenStorage } from './auth-token-storage';
import { callbackNotice, safeReturnUrl, SessionNotice, withCrossTabLock } from '../utils/auth-session';

interface JwtPayload {
  sub?: string;
  roles?: string[];
  realm_access?: { roles?: string[] };
  resource_access?: Record<string, { roles?: string[] }>;
  exp?: number;
  [key: string]: unknown;
}

/** Message échangé entre les onglets de l'application (`BroadcastChannel`). */
type TabMessage =
  | { type: 'tokens'; entries: Record<string, string> }
  | { type: 'logout'; reason: SessionNotice };

/**
 * Session de l'utilisateur : Keycloak (code + PKCE) ou jeton manuel / démo (développement).
 *
 * Keycloak (docs/PLAN_AUTH_ONBOARDING.md, phase 1) : access token de 5 min en mémoire, renouvelé
 * par le refresh token (rotation) sous verrou partagé entre onglets ; déconnexion complète par
 * l'`end_session_endpoint` ; l'agence vient du claim `org_id` du jeton.
 */
@Injectable({
  providedIn: 'root'
})
export class AuthService implements OnDestroy {
  private readonly TOKEN_KEY = 'auth_token';
  private readonly AUTH_MODE_KEY = 'auth_mode'; // 'manual' | 'oidc'
  private readonly RETURN_URL_KEY = 'returnUrl';
  private readonly DEFAULT_ORG_ID = 'ORG-001';
  private readonly REFRESH_LOCK = 'atlas-oidc-refresh';
  /** Un jeton qui expire dans moins de 30 s est renouvelé avant l'appel. */
  private readonly MIN_VALIDITY_MS = 30_000;

  /**
   * Prevents navigation ping-pong when multiple concurrent API calls return 401.
   */
  private handlingSessionExpired = false;
  private refreshing: Promise<boolean> | null = null;
  private discoveryLoaded = false;
  private readonly storage = new AtlasTokenStorage();
  private readonly channel: BroadcastChannel | null =
    typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('atlas-auth') : null;

  private readonly authConfig: AuthConfig = {
    issuer: environment.oidc.issuer,
    redirectUri: environment.oidc.redirectUri,
    postLogoutRedirectUri: environment.oidc.logoutRedirectUri,
    clientId: environment.oidc.clientId,
    responseType: 'code',
    scope: environment.oidc.scope,
    requireHttps: environment.oidc.requireHttps,
    showDebugInformation: !environment.production,
    strictDiscoveryDocumentValidation: false,
    useSilentRefresh: false,
    sessionChecksEnabled: false,
    clearHashAfterLogin: true,
    skipIssuerCheck: false,
    oidc: true
  };

  constructor(
    private readonly oauthService: OAuthService,
    private readonly router: Router,
    private readonly zone: NgZone
  ) {
    // Configure OAuthService once at startup.
    this.oauthService.configure(this.authConfig);
    this.oauthService.setStorage(this.storage);
    if (this.channel) {
      this.channel.onmessage = (event: MessageEvent<TabMessage>) =>
        this.zone.run(() => this.onTabMessage(event.data));
    }
  }

  ngOnDestroy(): void {
    this.channel?.close();
  }

  /**
   * App initializer : charge la découverte OIDC, termine un retour de connexion, ou reprend la
   * session de l'onglet à partir du refresh token partagé. Ne lève jamais (le démarrage continue).
   */
  async init(): Promise<void> {
    if (!environment.oidc.enabled) {
      return;
    }

    const location = this.browserLocation();
    const onCallback = !!location && location.pathname.startsWith('/auth/callback');
    try {
      if (onCallback) {
        await this.finishLogin(location!.search);
        return;
      }
      if (this.isOidcMode() && this.storage.getItem('refresh_token')) {
        await this.loadDiscovery();
        await this.refreshTokens();
      }
    } catch (err) {
      console.warn('[AuthService] OIDC init failed (app will continue without SSO):', err);
      if (onCallback) {
        this.router.navigate(['/login'], { queryParams: { erreur: 'indisponible' }, replaceUrl: true });
      }
    }
  }

  /** Retour de Keycloak sur /auth/callback : erreur affichée, ou jetons puis adresse de retour. */
  private async finishLogin(search: string): Promise<void> {
    const params = new URLSearchParams(search);
    const error = params.get('error');
    if (error || !params.get('code')) {
      // Un retour sans code (adresse ouverte à la main) n'est pas une erreur à signaler.
      const notice = error ? callbackNotice(error) : null;
      this.router.navigate(['/login'], {
        queryParams: notice ? { erreur: notice } : {},
        replaceUrl: true
      });
      return;
    }

    await this.loadDiscovery();
    try {
      await this.oauthService.tryLoginCodeFlow();
    } catch {
      // state ou nonce inconnus : page rechargée, onglet différent, lien rejoué
      this.router.navigate(['/login'], { queryParams: { erreur: 'invalide' }, replaceUrl: true });
      return;
    }

    if (!this.oauthService.hasValidAccessToken()) {
      this.router.navigate(['/login'], { queryParams: { erreur: 'echec' }, replaceUrl: true });
      return;
    }

    localStorage.setItem(this.AUTH_MODE_KEY, 'oidc');
    localStorage.removeItem(this.TOKEN_KEY);
    this.syncOrgIdFromToken();
    this.broadcastTokens();
    const target = safeReturnUrl(sessionStorage.getItem(this.RETURN_URL_KEY)) ?? this.homeUrl();
    sessionStorage.removeItem(this.RETURN_URL_KEY);
    this.router.navigateByUrl(target, { replaceUrl: true });
  }

  /** Adresse courante du navigateur (remplaçable dans les tests). */
  protected browserLocation(): Pick<Location, 'pathname' | 'search'> | null {
    return typeof window !== 'undefined' ? window.location : null;
  }

  private async loadDiscovery(): Promise<void> {
    if (this.discoveryLoaded) return;
    // Keycloak injoignable : l'application démarre quand même (pages publiques).
    const OIDC_TIMEOUT_MS = 5_000;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const timeout = new Promise<never>((_, reject) => {
      timer = setTimeout(() => reject(new Error(`OIDC discovery timed out after ${OIDC_TIMEOUT_MS}ms`)), OIDC_TIMEOUT_MS);
    });
    try {
      await Promise.race([this.oauthService.loadDiscoveryDocument(), timeout]);
      this.discoveryLoaded = true;
    } finally {
      clearTimeout(timer);
    }
  }

  /** Manual / mock token login (kept for development). */
  login(token: string): void {
    localStorage.setItem(this.TOKEN_KEY, token);
    localStorage.setItem(this.AUTH_MODE_KEY, 'manual');

    // Ensure an org id exists to avoid 400 Bad Request from the API.
    if (!localStorage.getItem('org_id')) {
      localStorage.setItem('org_id', this.DEFAULT_ORG_ID);
    }
  }

  /**
   * Connexion Keycloak (Authorization Code + PKCE S256). L'agence n'est pas choisie ici : elle
   * vient du jeton (claim `org_id`).
   */
  /**
   * Part vers l'écran de connexion Keycloak. `false` si Keycloak ne répond pas : à l'écran de le
   * dire (une navigation vers /login?erreur= depuis /login réutiliserait la page sans rien afficher).
   */
  async loginWithKeycloak(): Promise<boolean> {
    if (!environment.oidc.enabled) {
      return false;
    }

    // Clear any manual token to avoid mixing modes.
    localStorage.removeItem(this.TOKEN_KEY);
    this.storage.clear();
    localStorage.setItem(this.AUTH_MODE_KEY, 'oidc');

    try {
      await this.loadDiscovery();
    } catch {
      return false;
    }
    this.oauthService.initCodeFlow();
    return true;
  }

  /**
   * Se déconnecter. Keycloak : état local vidé, autres onglets prévenus, puis fermeture de la
   * session SSO (`end_session_endpoint`, avec `id_token_hint` et `client_id`) et retour sur
   * /login?state=<motif>. Sinon : session locale effacée, retour sur /login.
   */
  logout(reason: SessionNotice = 'deconnecte'): void {
    void this.logoutAsync(reason);
  }

  private async logoutAsync(reason: SessionNotice): Promise<void> {
    const oidc = this.isOidcMode();
    this.clearLocalState();
    this.broadcast({ type: 'logout', reason });
    // Le cache doit être vidé avant de quitter la page ; 500 ms au plus.
    await Promise.race([clearApiCaches(), new Promise(resolve => setTimeout(resolve, 500))]);

    if (oidc) {
      try {
        await this.loadDiscovery();
        // La librairie vide ses jetons puis redirige vers Keycloak, avec `id_token_hint` s'il est
        // connu (sinon Keycloak demande confirmation, mais la session SSO est bien fermée).
        // `state` revient dans l'adresse de retour : /login?state=<motif>.
        this.oauthService.logOut({ client_id: environment.oidc.clientId, state: reason });
        return;
      } catch {
        // Keycloak injoignable : au moins la session locale
      }
    }
    this.storage.clear();
    this.router.navigate(['/login'], { queryParams: oidc ? { state: reason } : {}, replaceUrl: true });
  }

  /**
   * Console de compte Keycloak (mot de passe, double authentification, sessions), ou `null` hors
   * connexion OIDC : un compte de démonstration ou un jeton manuel n'a pas de compte à gérer.
   */
  accountConsoleUrl(): string | null {
    if (!environment.oidc.enabled || !this.isOidcMode()) {
      return null;
    }
    const issuer = (environment.oidc.issuer || '').replace(/\/+$/, '');
    return issuer ? `${issuer}/account` : null;
  }

  /**
   * Session locale effacée, sans passer par Keycloak : sert quand la session serveur est déjà
   * perdue (renouvellement refusé) et pour casser une boucle de redirection.
   */
  logoutLocal(): void {
    this.clearLocalState();
    this.storage.clear();
    try {
      // "true" = noRedirectToLogoutUrl
      this.oauthService.logOut(true);
    } catch {
      // ignore
    }
  }

  private clearLocalState(): void {
    const oidc = this.isOidcMode();
    clearSupport();
    localStorage.removeItem(this.TOKEN_KEY);
    localStorage.removeItem(this.AUTH_MODE_KEY);
    if (oidc) {
      // En mode Keycloak l'agence vient du jeton : rien à garder pour le compte suivant.
      localStorage.removeItem('org_id');
    }
  }

  /**
   * Session perdue (401 après un renouvellement refusé) : session locale effacée, une seule
   * navigation vers /login?state=expiree, adresse courante gardée pour y revenir.
   */
  handleSessionExpired(): void {
    if (this.handlingSessionExpired) {
      return;
    }
    this.handlingSessionExpired = true;

    const oidc = this.isOidcMode();
    const current = safeReturnUrl(this.router.url);
    if (current) {
      sessionStorage.setItem(this.RETURN_URL_KEY, current);
    }
    this.logoutLocal();
    this.broadcast({ type: 'logout', reason: 'expiree' });

    // replaceUrl prevents the browser history from replaying protected routes.
    this.router.navigate(['/login'], { queryParams: oidc ? { state: 'expiree' } : {}, replaceUrl: true }).finally(() => {
      // Release lock after navigation tick.
      setTimeout(() => (this.handlingSessionExpired = false), 0);
    });
  }

  /**
   * Prefer Keycloak access token if present, otherwise fall back to manual/mock token.
   */
  getToken(): string | null {
    if (this.oauthService.hasValidAccessToken()) {
      const t = this.oauthService.getAccessToken();
      return t || null;
    }

    if (this.isOidcMode()) {
      return null;
    }
    return localStorage.getItem(this.TOKEN_KEY);
  }

  /**
   * Jeton à joindre à un appel : renouvelé d'abord s'il expire dans moins de 30 s (Keycloak).
   * `null` sans session.
   */
  async validToken(): Promise<string | null> {
    if (!this.isOidcMode()) {
      return this.getToken();
    }
    if (this.accessTokenValidFor(this.MIN_VALIDITY_MS)) {
      return this.oauthService.getAccessToken() || null;
    }
    await this.refreshTokens();
    return this.getToken();
  }

  /**
   * Le serveur a refusé `rejected` (401) : nouveau jeton si un autre onglet n'en a pas déjà obtenu
   * un, sinon renouvellement. Retourne le jeton à rejouer, ou `null` (session perdue).
   */
  async tokenAfterUnauthorized(rejected: string | null): Promise<string | null> {
    if (!this.isOidcMode()) {
      return null;
    }
    const current = this.oauthService.getAccessToken();
    if (current && current !== rejected && this.accessTokenValidFor(this.MIN_VALIDITY_MS)) {
      return current;
    }
    const ok = await this.refreshTokens(true);
    return ok ? this.getToken() : null;
  }

  /** Millisecondes avant l'expiration de l'access token Keycloak (0 sans jeton). */
  accessTokenExpiresIn(): number {
    const exp = this.oauthService.getAccessTokenExpiration();
    return this.oauthService.getAccessToken() && exp ? Math.max(0, exp - Date.now()) : 0;
  }

  isOidcMode(): boolean {
    return localStorage.getItem(this.AUTH_MODE_KEY) === 'oidc';
  }

  /**
   * Renouvelle les jetons par le refresh token partagé, une seule fois à la fois dans l'onglet et
   * entre les onglets. Sous le verrou, un jeton déjà renouvelé par un autre onglet suffit. Seul un
   * refus de Keycloak (400/401 : jeton expiré, révoqué ou réutilisé) efface la chaîne ; une panne
   * réseau ou un Keycloak lent la garde pour un nouvel essai.
   */
  refreshTokens(force = false): Promise<boolean> {
    if (!this.refreshing) {
      this.refreshing = withCrossTabLock(this.REFRESH_LOCK, async () => {
        if (!force && this.accessTokenValidFor(this.MIN_VALIDITY_MS)) {
          return true;
        }
        if (!this.storage.getItem('refresh_token')) {
          return false;
        }
        try {
          await this.loadDiscovery();
          await this.oauthService.refreshToken();
          this.syncOrgIdFromToken();
          this.broadcastTokens();
          return true;
        } catch (err) {
          if (AuthService.refusedByKeycloak(err)) {
            console.warn('[AuthService] Token refresh refused:', err);
            this.storage.removeItem('refresh_token');
          } else {
            console.warn('[AuthService] Token refresh failed, kept for a retry:', err);
          }
          return false;
        }
      }).finally(() => {
        this.refreshing = null;
      });
    }
    return this.refreshing;
  }

  private static refusedByKeycloak(err: unknown): boolean {
    return err instanceof HttpErrorResponse && (err.status === 400 || err.status === 401);
  }

  /**
   * Pour les gardes de route : `true` si la session est utilisable, en renouvelant d'abord un jeton
   * d'accès expiré (Keycloak, 5 min) tant que le refresh token est là — une page lue sans clic
   * pendant plus de 5 min ne renvoie pas vers la connexion.
   */
  sessionReady(): boolean | Promise<boolean> {
    if (this.isAuthenticated()) {
      return true;
    }
    if (!this.isOidcMode() || !this.storage.getItem('refresh_token')) {
      return false;
    }
    return this.refreshTokens();
  }

  private accessTokenValidFor(ms: number): boolean {
    return this.oauthService.hasValidAccessToken() && this.accessTokenExpiresIn() > ms;
  }

  isAuthenticated(): boolean {
    if (this.oauthService.hasValidAccessToken()) {
      return true;
    }
    if (this.isOidcMode()) {
      return false;
    }

    const token = localStorage.getItem(this.TOKEN_KEY);
    if (!token) {
      return false;
    }

    try {
      const payload = this.decodeToken(token);
      if (payload.exp) {
        const currentTime = Math.floor(Date.now() / 1000);
        return payload.exp > currentTime;
      }
      return true;
    } catch {
      return false;
    }
  }

  /**
   * Agence de l'utilisateur. Keycloak : claim `org_id` du jeton seulement (le backend refuse un
   * X-Org-Id différent). Jeton manuel ou démo : valeur locale.
   */
  getOrgId(): string | null {
    if (this.isOidcMode()) {
      return this.orgIdFromToken();
    }
    return localStorage.getItem('org_id');
  }

  getUserRoles(): string[] {
    const token = this.getToken();
    if (!token) {
      return [];
    }

    try {
      const payload = this.decodeToken(token);
      const direct = Array.isArray(payload.roles) ? payload.roles : [];
      const realm = Array.isArray(payload.realm_access?.roles) ? payload.realm_access?.roles : [];

      const clientId = environment.oidc.clientId;
      const clientRoles = payload.resource_access?.[clientId]?.roles || [];

      // Mêmes règles que le backend (SecurityConfig.toAuthorities) : « admin » ou « ROLE_ADMIN »
      // valent « ADMIN ». Sans cela, un rôle Keycloak en minuscules ouvrait l'API mais fermait l'écran.
      return Array.from(new Set(
        [...(direct || []), ...(realm || []), ...(clientRoles || [])]
          .map(role => AuthService.normalizeRole(role))
          .filter((role): role is string => !!role)
      ));
    } catch {
      return [];
    }
  }

  hasRole(role: string): boolean {
    const wanted = AuthService.normalizeRole(role);
    return !!wanted && this.getUserRoles().includes(wanted);
  }

  /** « admin », « ROLE_ADMIN » et « ADMIN » désignent le même rôle. */
  static normalizeRole(role: unknown): string | null {
    if (typeof role !== 'string') return null;
    let name = role.trim().toUpperCase();
    if (name.startsWith('ROLE_')) name = name.substring('ROLE_'.length);
    return name || null;
  }

  /**
   * Ce que dit le jeton du compte connecté, pour expliquer un refus d'accès : identifiant,
   * rôles et agence (`org_id`). `null` hors connexion ou si le jeton est illisible.
   */
  accountSummary(): { username: string | null; roles: string[]; orgId: string | null } | null {
    const token = this.getToken();
    if (!token) return null;
    try {
      const payload = this.decodeToken(token);
      const username = [payload['preferred_username'], payload['email'], payload.sub]
        .find((v): v is string => typeof v === 'string' && v.trim().length > 0) ?? null;
      const orgId = typeof payload['org_id'] === 'string' && payload['org_id'].trim()
        ? payload['org_id'].trim()
        : null;
      return { username, roles: this.getUserRoles(), orgId };
    } catch {
      return null;
    }
  }

  /** Espace d'accueil du compte : propriétaire, plateforme (modérateur) ou espace pro. */
  homeUrl(): string {
    if (isPlatformOnly(this)) return '/plateforme';
    if (isAccountantOnly(this)) return ACCOUNTANT_PAGES[0];
    return this.hasRole('OWNER') && !this.hasRole('ADMIN') && !this.hasRole('SUPER_ADMIN')
      ? '/proprietaire'
      : '/pro/dashboard';
  }

  /**
   * Se reconnecter : efface la session locale puis relance la connexion Keycloak (nouveau jeton,
   * avec les rôles et l'agence à jour), ou la page de connexion hors Keycloak.
   */
  reconnect(): void {
    const oidc = environment.oidc.enabled && this.isOidcMode();
    this.logoutLocal();
    if (oidc) {
      void this.loginWithKeycloak().then(started => {
        if (!started) {
          void this.router.navigate(['/login'], { queryParams: { erreur: 'indisponible' }, replaceUrl: true });
        }
      });
      return;
    }
    this.router.navigate(['/login'], { replaceUrl: true });
  }

  getUserId(): string | null {
    const token = this.getToken();
    if (!token) {
      return null;
    }

    try {
      const payload = this.decodeToken(token);
      return payload.sub || null;
    } catch {
      return null;
    }
  }

  private orgIdFromToken(): string | null {
    const token = this.oauthService.getAccessToken();
    if (!token) return null;
    try {
      const orgId = this.decodeToken(token)['org_id'];
      return typeof orgId === 'string' && orgId.trim() ? orgId.trim() : null;
    } catch {
      return null;
    }
  }

  /**
   * Copie locale de l'agence du jeton, pour le code qui lit encore `localStorage.org_id`. La valeur
   * qui compte est celle du jeton (`getOrgId`).
   */
  private syncOrgIdFromToken(): void {
    const orgId = this.orgIdFromToken();
    if (orgId) {
      localStorage.setItem('org_id', orgId);
    } else {
      localStorage.removeItem('org_id');
    }
  }

  private broadcastTokens(): void {
    this.broadcast({ type: 'tokens', entries: this.storage.tabTokens() });
  }

  private broadcast(message: TabMessage): void {
    try {
      this.channel?.postMessage(message);
    } catch {
      // canal fermé : les autres onglets se recaleront au prochain appel
    }
  }

  private onTabMessage(message: TabMessage): void {
    if (!message || typeof message !== 'object') return;
    if (message.type === 'tokens' && this.isOidcMode()) {
      this.storage.adopt(message.entries);
      return;
    }
    if (message.type === 'logout') {
      // Un autre onglet ferme la session (déconnexion, inactivité, expiration) : on suit, sans
      // repasser par Keycloak (c'est lui qui s'en charge).
      const wasSignedIn = this.isAuthenticated() || this.isOidcMode();
      this.clearLocalState();
      this.storage.clear();
      if (wasSignedIn) {
        this.router.navigate(['/login'], { queryParams: { state: message.reason }, replaceUrl: true });
      }
    }
  }

  private decodeToken(token: string): JwtPayload {
    const parts = token.split('.');
    if (parts.length !== 3) {
      throw new Error('Invalid token format');
    }

    // UTF-8 : un nom accentué (« Leïla ») reste lisible.
    return JSON.parse(decodeBase64Url(parts[1]));
  }
}

/**
 * Caches du service worker qui gardent des réponses de l'API (`dataGroups` de ngsw-config.json) :
 * vidés à la déconnexion, pour que le compte suivant sur le même poste ne les voie pas hors ligne.
 */
async function clearApiCaches(): Promise<void> {
  if (typeof caches === 'undefined') return;
  try {
    const names = await caches.keys();
    await Promise.all(names.filter(name => name.includes(':data:')).map(name => caches.delete(name)));
  } catch {
    // stockage indisponible : rien à vider
  }
}
