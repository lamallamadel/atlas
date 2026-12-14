export const environment = {
  production: true,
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
    issuer: 'https://identity.afroware.app/realms/myrealm',
    clientId: 'atlas-frontend',
    scope: 'openid profile email',
    requireHttps: true,
    redirectUri: (typeof window !== 'undefined' ? window.location.origin : '') + '/auth/callback'
  }
};
