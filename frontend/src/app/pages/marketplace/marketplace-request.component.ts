import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DsBadgeComponent, DsCardComponent, DsIconComponent } from '../../design-system';
import { SERVICE_LABELS } from '../../services/mandate-api.service';
import type { AgencyRequest } from '../../services/marketplace-api.service';
import { dayAndHour, propertyPlace, propertyPrice, propertyTitle } from '../../utils/marketplace-view';

const DEADLINES: Record<string, string> = { ASAP: 'Dès que possible', '3_MONTHS': 'Sous 3 mois', '6_MONTHS': 'Sous 6 mois', FLEXIBLE: 'Pas pressé' };

/**
 * Demande d'un propriétaire vue par l'agence (UC-P6), anonymisée : l'adresse et le téléphone
 * n'apparaissent qu'une fois le mandat confié.
 */
@Component({
  selector: 'app-marketplace-request',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsBadgeComponent, DsCardComponent, DsIconComponent],
  template: `
    @let r = request();
    <ds-card [pad]="true" elevation="xs">
      <section class="mk-box" aria-labelledby="mk-request">
        <div class="mk-top">
          <h2 class="mk-title" id="mk-request">{{ title(r) }}</h2>
          <span class="mk-muted">{{ place(r) }}</span>
          <strong class="mk-price">{{ price(r) }}</strong>
          @if (r.invited) { <div><ds-badge status="info" size="sm" [showDot]="false">Le propriétaire vous invite</ds-badge></div> }
        </div>
        <ul class="mk-figures" aria-label="Repères sur la demande">
          <li><strong>{{ r.compatibleBuyers }}</strong> {{ r.compatibleBuyers > 1 ? 'acheteurs' : 'acheteur' }} chez vous</li>
          @if (r.relevance) { <li><strong>{{ r.relevance }} sur 100</strong> pertinence pour vous</li> }
        </ul>
        @if (r.message) { <p class="mk-quote">« {{ r.message }} »</p> }
        <dl class="mk-facts">
          <dt>Propriétaire</dt><dd>{{ r.ownerName }}</dd>
          <dt>Vérification</dt><dd>{{ verified(r) }}</dd>
          <dt>Mandat accepté</dt><dd>{{ types(r) }}</dd>
          @if (r.deadline) { <dt>Délai souhaité</dt><dd>{{ deadline(r.deadline) }}</dd> }
          @if (r.services.length) { <dt>Services attendus</dt><dd>{{ services(r.services) }}</dd> }
          @if (r.availability) { <dt>Visites</dt><dd>{{ r.availability }}</dd> }
          @if (r.languages) { <dt>Langues</dt><dd>{{ r.languages.split(',').join(', ') }}</dd> }
          @if (r.commissionNote) { <dt>Commission attendue</dt><dd>{{ r.commissionNote }}</dd> }
          @if (r.answerBefore) { <dt>Réponse avant</dt><dd>{{ r.direct ? when(r.answerBefore) : (r.answerBefore | date: 'd MMMM') }}</dd> }
        </dl>
        <p class="mk-note"><ds-icon name="lock" [size]="16" aria-hidden="true"></ds-icon><span>L’adresse et le téléphone vous sont donnés si le propriétaire vous choisit.</span></p>
      </section>
    </ds-card>
  `,
  styleUrls: ['./marketplace-panels.scss'],
})
export class MarketplaceRequestComponent {
  readonly request = input.required<AgencyRequest>();

  readonly title = propertyTitle;
  readonly place = propertyPlace;
  readonly price = propertyPrice;
  readonly when = dayAndHour;
  readonly deadline = (d: string): string => DEADLINES[d] ?? d;
  readonly services = (list: string[]): string => list.map(s => SERVICE_LABELS[s] ?? s).join(', ');

  types(r: AgencyRequest): string {
    const simple = r.mandateTypes.includes('SIMPLE');
    const exclusive = r.mandateTypes.includes('EXCLUSIVE');
    return simple && exclusive ? 'Simple ou exclusif' : exclusive ? 'Exclusif' : 'Simple';
  }

  verified(r: AgencyRequest): string {
    if (r.ownerVerified && r.propertyVerified) return 'Identité et titre foncier vérifiés';
    if (r.ownerVerified) return 'Identité vérifiée, titre foncier non vérifié';
    return r.propertyVerified ? 'Titre foncier vérifié, identité non vérifiée' : 'Identité et titre foncier non vérifiés';
  }
}
