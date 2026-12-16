import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsBadgeStatus } from '../design-system';
import type { AnnonceResponse } from '../services/annonce-api.service';

export function fraudStatus(statut: string | null | undefined): DsBadgeStatus {
  return statut === 'FRAUDULEUX' ? 'error' : statut === 'SUSPECT' ? 'warning' : 'success';
}

/** Les deux vérifications d'une annonce, avec leur score : risque de fraude et doublon. */
@Component({
  selector: 'app-listing-trust',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, RouterLink],
  template: `
    <dl class="lt">
      <div>
        <dt>Risque de fraude</dt>
        <dd>
          @if (annonce().fraudStatut) {
            <ds-badge [status]="status()" size="sm" [showDot]="false">{{ annonce().fraudScore ?? 0 }} sur 100</ds-badge>
          } @else { <span class="lt-muted">{{ pending() }}</span> }
        </dd>
      </div>
      <div>
        <dt>Doublon</dt>
        <dd>
          @if (annonce().duplicateStatut && annonce().duplicateOfId) {
            <a [routerLink]="['/pro/annonces', annonce().duplicateOfId]">n° {{ annonce().duplicateOfId }}</a>
            <ds-badge [status]="annonce().duplicateStatut === 'DOUBLON_CERTAIN' ? 'error' : 'warning'" size="sm" [showDot]="false">{{ similarity() }} %</ds-badge>
          } @else { <ds-badge status="success" size="sm" [showDot]="false">Aucun</ds-badge> }
        </dd>
      </div>
    </dl>
    @if (detailed()) {
      @if (annonce().fraudAlertes?.length) {
        <ul class="lt-why">@for (x of annonce().fraudAlertes; track x) { <li>{{ x }}</li> }</ul>
      }
      <p class="lt-muted">Vérifié à chaque enregistrement, parmi les 50 dernières annonces de l’agence.</p>
    }
  `,
  styles: [`
    .lt { display: flex; flex-direction: column; gap: 8px; margin: 0; font-size: 14px; }
    .lt div { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
    .lt dt { color: var(--ds-text-muted); }
    .lt dd { margin: 0; display: flex; align-items: center; gap: 8px; }
    .lt a { min-height: 0 !important; padding: 0; font-weight: 600; color: var(--ds-marine); }
    .lt-why { margin: 12px 0 0; padding-inline-start: 18px; font-size: 13px; line-height: 1.5; color: var(--ds-text); }
    .lt-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); }
    p.lt-muted { margin-top: 12px; }
  `],
})
export class ListingTrustComponent {
  readonly annonce = input.required<AnnonceResponse>();
  readonly detailed = input(false);
  readonly status = computed(() => fraudStatus(this.annonce().fraudStatut));
  readonly similarity = computed(() => Math.round(this.annonce().duplicateSimilarity ?? 0));
  readonly pending = computed(() => (this.annonce().price && this.annonce().surface ? 'En attente' : 'Prix et surface à remplir'));
}
