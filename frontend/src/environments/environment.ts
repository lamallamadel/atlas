export const environment = {
  production: false,
  apiBaseUrl: '/api',
  /**
   * Vitrine (/biz). selfServiceTrial : relie « Essayer 14 jours » et le bouton « Essai gratuit » de
   * l'en-tête à l'inscription libre (/signup). Laissé à false tant que la plateforme est en
   * développement : la démo reste le seul accès. À passer à true au lancement.
   */
  vitrine: {
    selfServiceTrial: false,
  },
  vapidPublicKey: 'BEl62iUYgUivxIkv69yViEuiBIa-Ib9-SkvMeAtA3LFgDzkrxZJjSgSnfckjBJuBkr3qBUYIHBQFLXYp5Nksh8U',
  oidc: {
    enabled: true,
    // Keycloak realm issuer
    issuer: 'http://localhost:8081/realms/myrealm',
    clientId: 'atlas-frontend',
    scope: 'openid profile email',
    requireHttps: false,
    redirectUri: window.location.origin + '/auth/callback',
    logoutRedirectUri: window.location.origin + '/login'
  }
};
