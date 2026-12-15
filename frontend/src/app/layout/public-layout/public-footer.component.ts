import { Component, Input, ViewEncapsulation, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PortalI18nService } from '../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../i18n/t.pipe';

/** Un lien du pied de page : libellé français (clé de traduction) et route. */
export interface FooterLink {
  label: string;
  route: string;
  queryParams?: Record<string, string>;
}

/** Une colonne du pied de page. */
export interface FooterColumn {
  title: string;
  links: FooterLink[];
  /** Pages en français seulement : une note le dit en arabe. */
  frenchOnly?: boolean;
}

/**
 * Colonnes du pied de page de la vitrine (/biz). Une seule liste pour toutes les pages de la
 * vitrine, pages légales comprises : n'y mettre que des pages qui existent (voir vitrine.routes.ts).
 * En arabe, les libellés passent par le filtre `t` (traductions dans vitrine-messages.ar.ts).
 */
export const VITRINE_FOOTER_COLUMNS: readonly FooterColumn[] = [
  {
    title: 'Pour qui',
    links: [
      { label: 'Agences', route: '/biz/agences' },
      { label: 'Promoteurs', route: '/biz/promoteurs' },
      { label: 'Directeur d’agence', route: '/biz/pour/directeur-agence' },
      { label: 'Agent', route: '/biz/pour/agent' },
      { label: 'Fonctions', route: '/biz/fonctions' },
      { label: 'Intégrations', route: '/biz/integrations' },
      { label: 'Tarifs', route: '/biz/tarifs' },
    ],
  },
  {
    title: 'Ressources',
    links: [
      { label: 'Centre d’aide', route: '/biz/aide' },
      { label: 'Formation à l’outil', route: '/biz/formation' },
      { label: 'Cours CRM', route: '/biz/cours-crm' },
      { label: 'Nouveautés', route: '/biz/nouveautes' },
      { label: 'Changer d’outil', route: '/biz/changer-d-outil' },
      { label: 'Sécurité et données', route: '/biz/securite' },
    ],
  },
  {
    title: 'Nous contacter',
    links: [
      { label: 'Demander une démo', route: '/biz/demo' },
      { label: 'Contact', route: '/biz/contact' },
      { label: 'Connexion Espace Pro', route: '/pro' },
      { label: 'Portail annonces', route: '/' },
    ],
  },
  {
    title: 'Légal',
    frenchOnly: true,
    links: [
      { label: 'Mentions légales', route: '/biz/mentions-legales' },
      { label: 'Confidentialité', route: '/biz/confidentialite' },
      { label: 'Conditions d’utilisation', route: '/biz/conditions-utilisation' },
      { label: 'Conditions d’abonnement', route: '/biz/conditions-abonnement' },
      { label: 'Cookies', route: '/biz/cookies' },
    ],
  },
];

/** Colonnes du pied de page du portail public (annonces, prix, pages légales du portail). */
export const PORTAIL_FOOTER_COLUMNS: readonly FooterColumn[] = [
  {
    title: 'Rechercher',
    links: [
      { label: 'Vente', route: '/recherche', queryParams: { tx: 'vente' } },
      { label: 'Location', route: '/recherche', queryParams: { tx: 'location' } },
      { label: 'Toutes les annonces', route: '/recherche' },
      { label: 'Prix au m²', route: '/prix' },
    ],
  },
  {
    title: 'Professionnels',
    links: [
      { label: 'Connexion Espace Pro', route: '/pro' },
      { label: 'Atlas Immobilier (Solutions Pro)', route: '/biz' },
      { label: 'Demander une démo', route: '/biz/demo' },
      { label: 'Centre d’aide', route: '/biz/aide' },
    ],
  },
  {
    title: 'Légal',
    frenchOnly: true,
    links: [
      { label: 'Mentions légales', route: '/mentions-legales' },
      { label: 'Confidentialité', route: '/confidentialite' },
      { label: 'Conditions d’utilisation', route: '/conditions-utilisation' },
      { label: 'Cookies', route: '/cookies' },
    ],
  },
];

/**
 * Pied de page unique des pages publiques. Toutes les pages de la vitrine (/biz, pages légales
 * de la vitrine comprises) affichent la variante vitrine ; le portail garde la sienne. Les styles
 * sont dans public-layout.component.scss (encapsulation désactivée).
 */
@Component({
  selector: 'app-public-footer',
  standalone: true,
  encapsulation: ViewEncapsulation.None,
  imports: [RouterLink, TranslatePipe],
  template: `
    <footer class="pub-footer">
      <div class="at-container">
        <div class="pub-footer-grid" [class.pub-footer-grid--5]="vitrine">
          <div>
            <a [routerLink]="vitrine ? '/biz' : '/'" class="pub-footer-logo">
              <svg width="24" height="24" viewBox="0 0 32 32" fill="none" aria-hidden="true">
                <rect width="32" height="32" rx="8" fill="rgba(255,255,255,0.1)"/>
                <path d="M16 6 L26 16 L16 26 L6 16 Z" fill="none" stroke="#b5622e" stroke-width="1.5"/>
                <circle cx="16" cy="16" r="2.5" fill="#b5622e"/>
              </svg>
              Atlas Immobilier
            </a>
            @if (vitrine) {
              <p class="pub-footer-desc">{{ 'Le CRM des agences immobilières au Maroc : dossiers, WhatsApp, visites et bourse aux mandats.' | t }}</p>
            } @else {
              <p class="pub-footer-desc">{{ 'Portail immobilier au Maroc. Annonces vente et location dans toutes les grandes villes.' | t }}</p>
            }
          </div>

          @for (col of columns; track col.title) {
            <div>
              <p class="pub-footer-col-title">{{ col.title | t }}</p>
              <ul class="pub-footer-links">
                @for (link of col.links; track link) {
                  <li><a [routerLink]="link.route" [queryParams]="link.queryParams">{{ link.label | t }}</a></li>
                }
              </ul>
              @if (col.frenchOnly && i18n.isArabic()) {
                <p class="pub-fr-note">({{ 'Contenu en français' | t }})</p>
              }
            </div>
          }
        </div>

        <div class="pub-footer-bottom">
          <span>{{ '© 2026 Atlas Immobilier — Maroc' | t }}</span>
          <span>{{ 'Tous droits réservés' | t }}</span>
        </div>
      </div>
    </footer>
  `,
})
export class PublicFooterComponent {
  /** Vrai sur toutes les pages de la vitrine (/biz). */
  @Input() vitrine = false;

  readonly i18n = inject(PortalI18nService);

  get columns(): readonly FooterColumn[] {
    return this.vitrine ? VITRINE_FOOTER_COLUMNS : PORTAIL_FOOTER_COLUMNS;
  }
}
