import { DOCUMENT } from '@angular/common';
import { Injectable, inject, signal } from '@angular/core';
import { PORTAL_AR } from './portal-messages.ar';
import { VITRINE_AR } from './vitrine-messages.ar';

/** Portail et pages traduites de la vitrine ; une clé du portail n'est pas redéfinie par la vitrine. */
const AR: Record<string, string> = { ...VITRINE_AR, ...PORTAL_AR };

export type PortalLang = 'fr' | 'ar';

const STORAGE_KEY = 'portal_lang';

/**
 * Langue du portail public (français ou arabe), choisie à l'exécution : le texte source français
 * sert de clé, la traduction arabe vient de {@link PORTAL_AR} ; une clé absente reste en
 * français. En arabe, la page passe en lecture de droite à gauche (`dir="rtl"`). Sont traduits le
 * portail et toute la vitrine sauf ses pages légales (voir `isVitrineArabicPage`) ; l'espace Pro,
 * l'espace propriétaire et les pages légales restent en français.
 */
@Injectable({ providedIn: 'root' })
export class PortalI18nService {
  private readonly document = inject(DOCUMENT);
  readonly lang = signal<PortalLang>(this.initial());
  /** Vrai sur les pages traduites ; ailleurs (espace propriétaire, reste de la vitrine) tout reste en français. */
  readonly active = signal(false);

  /** Traduit un texte source ; `{nom}` est remplacé par `params.nom`. */
  t(source: string, params?: Record<string, string | number | null | undefined>): string {
    const text = this.isArabic() ? (AR[source] ?? source) : source;
    return params ? text.replace(/\{(\w+)\}/g, (_, k) => String(params[k] ?? '')) : text;
  }

  /** Arabe affiché : langue choisie et page du portail. */
  isArabic(): boolean {
    return this.active() && this.lang() === 'ar';
  }

  /**
   * Change de langue et recharge la page : les libellés calculés une fois (listes, options)
   * repartent ainsi dans la bonne langue.
   */
  /**
   * Nombre entier groupé par milliers. En arabe, le séparateur est le point (usage marocain) : une
   * espace couperait le nombre en deux dans un texte de droite à gauche (« 637 15 »).
   */
  num(n: number): string {
    const rounded = Math.round(n);
    return this.isArabic()
      ? new Intl.NumberFormat('en-US').format(rounded).replace(/,/g, '.')
      : new Intl.NumberFormat('fr-FR').format(rounded).replace(/\u202f/g, ' ');
  }

  setLang(lang: PortalLang): void {
    this.lang.set(lang);
    try { localStorage.setItem(STORAGE_KEY, lang); } catch { /* stockage indisponible */ }
    this.apply();
    this.document.defaultView?.location.reload();
  }

  /** Indique si la page affichée fait partie du portail, et applique langue et sens de lecture. */
  setActive(active: boolean): void {
    this.active.set(active);
    this.apply();
  }

  private apply(): void {
    const html = this.document.documentElement;
    const ar = this.isArabic();
    html.setAttribute('lang', ar ? 'ar' : 'fr');
    html.setAttribute('dir', ar ? 'rtl' : 'ltr');
  }

  private initial(): PortalLang {
    try {
      const fromUrl = new URLSearchParams(this.document.defaultView?.location.search ?? '').get('lang');
      if (fromUrl === 'ar' || fromUrl === 'fr') return fromUrl;
      return localStorage.getItem(STORAGE_KEY) === 'ar' ? 'ar' : 'fr';
    } catch {
      return 'fr';
    }
  }
}
