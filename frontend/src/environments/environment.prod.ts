export const environment = {
  production: true,
  apiBaseUrl: '/api',
  /**
   * Parrainage et affiliation (SF-14) : écran Paramètres → Parrainage, suivi par l'équipe Atlas,
   * pages /biz/parrainage et /biz/partenaires, champ « code » de la démo et lien /biz?ref=CODE.
   * À passer à true en même temps que ATLAS_REFERRAL_ENABLED=true côté serveur.
   */
  referral: false,
  /**
   * Vitrine (/biz). selfServiceTrial : relie « Essayer 14 jours » et le bouton « Essai gratuit » de
   * l'en-tête à l'inscription libre (/signup). Laissé à false tant que la plateforme est en
   * développement : la démo reste le seul accès. À passer à true au lancement.
   */
  vitrine: {
    selfServiceTrial: false,
  },
  /**
   * Noms d'hôte d'Atlas (sans le domaine propre d'une agence) : l'accueil du portail n'y cherche pas
   * d'agence. À compléter avec le domaine d'Atlas une fois choisi ; vide, l'accueil pose la question
   * une fois par visite et le serveur répond 404.
   */
  platformHosts: [] as string[],
  vapidPublicKey: 'BEl62iUYgUivxIkv69yViEuiBIa-Ib9-SkvMeAtA3LFgDzkrxZJjSgSnfckjBJuBkr3qBUYIHBQFLXYp5Nksh8U',
  oidc: {
    enabled: true,
    issuer: 'https://identity.afroware.app/realms/myrealm',
    clientId: 'atlas-frontend',
    scope: 'openid profile email',
    requireHttps: true,
    redirectUri: (typeof window !== 'undefined' ? window.location.origin : '') + '/auth/callback',
    // Après la fin de session Keycloak (doit figurer dans « post.logout.redirect.uris » du client)
    logoutRedirectUri: (typeof window !== 'undefined' ? window.location.origin : '') + '/login'
  }
};
