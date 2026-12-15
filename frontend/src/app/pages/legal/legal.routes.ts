import { Routes } from '@angular/router';

/** Slugs des documents de legal.content.ts (le spec vérifie qu'ils correspondent). */
export const LEGAL_SLUGS: readonly string[] = ['mentions-legales', 'confidentialite', 'conditions-utilisation', 'conditions-abonnement', 'cookies'];

/**
 * Une route par document légal, montée sous le portail (/confidentialite) et sous la vitrine
 * (/biz/confidentialite) pour que la page légale garde l'en-tête et le pied de page du site d'où
 * l'on vient. Les liens entre documents sont relatifs (`..`), donc restent dans le même site.
 * Page et textes chargés à la demande : ni la vitrine ni le portail ne les téléchargent d'avance.
 */
export function legalRoutes(): Routes {
  return LEGAL_SLUGS.map(slug => ({
    path: slug,
    loadComponent: () => import('./legal-page.component').then(m => m.LegalPageComponent),
    data: { doc: slug },
  }));
}
