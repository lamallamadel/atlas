import { effect, inject } from '@angular/core';
import { Meta, Title } from '@angular/platform-browser';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';

/** Titre et description d'une page de la vitrine, dans le texte source français. */
export interface VitrinePageMeta {
  /** Nom de la page (« Fonctions ») ; « — Atlas Immobilier » est ajouté. */
  title: string;
  description: string;
}

/**
 * Pose le titre de l'onglet et la description de la page, traduits quand l'arabe est affiché.
 * À appeler dans le constructeur d'un composant de page. L'effet se relance quand la langue ou la
 * page active changent : le titre suit l'arabe même si la page devient active après sa création.
 */
export function vitrinePageMeta(source: () => VitrinePageMeta): void {
  const i18n = inject(PortalI18nService);
  const title = inject(Title);
  const meta = inject(Meta);
  effect(() => {
    const m = source();
    i18n.isArabic();
    title.setTitle(`${m.title.split(' — ').map(part => i18n.t(part)).join(' — ')} — Atlas Immobilier`);
    meta.updateTag({ name: 'description', content: i18n.t(m.description) });
  });
}
