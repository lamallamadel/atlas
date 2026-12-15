import { Routes } from '@angular/router';
import { LegalPageComponent } from './legal-page.component';
import { LEGAL_DOCS } from './legal.content';

/**
 * Une route par document légal. `base` est le préfixe des liens entre documents : vide pour le
 * portail (/confidentialite), '/biz' pour la vitrine (/biz/confidentialite), afin que la page
 * légale garde l'en-tête et le pied de page du site d'où l'on vient.
 */
export function legalRoutes(base: '' | '/biz'): Routes {
  return LEGAL_DOCS.map(d => ({ path: d.slug, component: LegalPageComponent, data: { doc: d.slug, base } }));
}
