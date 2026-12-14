import { Component } from '@angular/core';
import { TranslatePipe } from '../../../i18n/t.pipe';

/**
 * Bandeau « Fait pour le Maroc » : uniquement ce que la plateforme fait déjà.
 * Mubawab et Avito : Atlas produit un flux de vos annonces ; la lecture du flux par ces portails
 * dépend d'eux, d'où le mot « flux » et non « synchronisation ».
 */
@Component({
  selector: 'app-maroc-band',
  imports: [TranslatePipe],
  template: `
    <section class="at-section vz-maroc" aria-labelledby="vz-maroc-title">
      <div class="at-container">
        <div class="at-section-header--centered">
          <p class="at-section-eyebrow">{{ 'Fait pour le Maroc' | t }}</p>
          <h2 class="at-section-title" id="vz-maroc-title">{{ 'Pensé pour la façon dont on travaille ici' | t }}</h2>
        </div>
        <ul class="vz-maroc-grid" role="list">
          @for (item of items; track item.title) {
            <li class="vz-maroc-item">
              <span class="vz-maroc-title">{{ item.title | t }}</span>
              <span class="vz-maroc-desc">{{ item.desc | t }}</span>
            </li>
          }
        </ul>
      </div>
    </section>
  `,
  styles: [`
    .vz-maroc-grid {
      list-style: none; margin: var(--ds-space-8) 0 0; padding: 0;
      display: grid; gap: var(--ds-space-4);
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
    }
    .vz-maroc-item {
      display: flex; flex-direction: column; gap: var(--ds-space-2);
      padding: var(--ds-space-5);
      border: 1px solid var(--ds-border);
      border-radius: var(--ds-radius-lg);
      background: var(--ds-surface);
      border-top: 3px solid var(--ds-primary);
    }
    .vz-maroc-title { font-weight: 700; color: var(--ds-text); }
    .vz-maroc-desc { font-size: var(--ds-text-sm); color: var(--ds-text-muted); line-height: 1.6; }
  `],
})
export class MarocBandComponent {
  readonly items = [
    { title: 'WhatsApp officiel', desc: 'WhatsApp Business par l’API officielle de Meta, dans le dossier de chaque client, pour toute l’équipe.' },
    { title: 'Flux Mubawab et Avito', desc: 'Atlas Immobilier produit un flux de vos annonces pour Mubawab et Avito, en plus du portail Atlas Immobilier.' },
    { title: 'Bourse aux mandats', desc: 'Les propriétaires de votre ville qui cherchent une agence, et vos propositions, au même endroit.' },
    { title: 'Facture en dirhams', desc: 'Prix en MAD hors taxes, facture en dirhams, paiement par carte ou par virement.' },
  ];
}
