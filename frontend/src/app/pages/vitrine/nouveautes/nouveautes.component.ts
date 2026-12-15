import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { vitrinePageMeta } from '../shared/page-meta';
import { NOUVEAUTES, formatNouveauteDate } from '../shared/nouveautes';

/** Page « Nouveautés » (vague 3 du plan « 5 CRM », action 14) : voir `shared/nouveautes.ts`. */
@Component({
  selector: 'app-nouveautes',
  templateUrl: './nouveautes.component.html',
  styleUrls: ['./nouveautes.component.scss'],
  imports: [RouterLink, TranslatePipe],
})
export class NouveautesComponent {
  readonly entries = NOUVEAUTES;
  private readonly i18n = inject(PortalI18nService);

  /** Date en toutes lettres, mois marocains en arabe (« 14 دجنبر 2026 »). */
  date(iso: string): string {
    return formatNouveauteDate(iso, this.i18n.isArabic() ? 'ar' : 'fr');
  }

  constructor() {
    vitrinePageMeta(() => ({
      title: 'Nouveautés',
      description: 'Ce qui change dans Atlas Immobilier, daté : nouvelles fonctions, aide et sécurité.',
    }));
  }
}
