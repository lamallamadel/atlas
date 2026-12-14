import { DOCUMENT } from '@angular/common';
import { Injectable, inject } from '@angular/core';
import { ThemeService } from './theme.service';
import { agencyThemeVars, applyAgencyTheme } from '../utils/agency-theme';

/**
 * Couleurs de l'agence dans l'application (SF-13, EX-MB-004) : posées sur la racine du document en
 * thème clair, retirées en thème sombre (ses teintes sont réglées pour le fond sombre) et à la
 * sortie de l'espace agence.
 */
@Injectable({ providedIn: 'root' })
export class AgencyThemeService {
  private readonly doc = inject(DOCUMENT);
  private brand: string | null = null;
  private accent: string | null = null;
  private dark = false;

  constructor() {
    inject(ThemeService).currentTheme$?.subscribe((t) => {
      this.dark = t === 'dark';
      this.render();
    });
  }

  set(brand: string | null | undefined, accent: string | null | undefined): void {
    this.brand = brand ?? null;
    this.accent = accent ?? null;
    this.render();
  }

  clear(): void {
    this.set(null, null);
  }

  private render(): void {
    const root = this.doc?.documentElement;
    if (!root) return;
    applyAgencyTheme(root, this.dark ? {} : agencyThemeVars(this.brand, this.accent));
  }
}
