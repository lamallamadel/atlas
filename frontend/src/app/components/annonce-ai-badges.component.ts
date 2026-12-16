import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DsBadgeComponent, DsBadgeStatus, DsIconComponent } from '../design-system';
import { AnnonceResponse } from '../services/annonce-api.service';

/** Résultats d'analyse IA d'une annonce (sous-ensemble de AnnonceResponse). */
export type AnnonceAiFields = Pick<
  AnnonceResponse,
  | 'fraudScore'
  | 'fraudStatut'
  | 'fraudAlertes'
  | 'duplicateOfId'
  | 'duplicateSimilarity'
  | 'duplicateStatut'
>;

export interface AiBadge {
  kind: 'fraud' | 'duplicate';
  status: DsBadgeStatus;
  label: string;
  tooltip: string;
}

const FRAUD_LABELS: Record<string, { status: DsBadgeStatus; label: string }> = {
  SAIN: { status: 'success', label: 'Aucune anomalie' },
  SUSPECT: { status: 'warning', label: 'Suspecte' },
  FRAUDULEUX: { status: 'error', label: 'Fraude probable' },
};

const DUPLICATE_LABELS: Record<string, { status: DsBadgeStatus; label: string }> = {
  DOUBLON_PROBABLE: { status: 'warning', label: 'Doublon probable' },
  DOUBLON_CERTAIN: { status: 'error', label: 'Doublon' },
};

/**
 * Badges d'alerte à afficher sur une carte ou une ligne de liste.
 * Une annonce saine ou pas encore analysée n'a aucun badge : on ne signale que les risques.
 */
export function computeAiAlertBadges(a: AnnonceAiFields): AiBadge[] {
  const badges: AiBadge[] = [];

  const fraud = a.fraudStatut ? FRAUD_LABELS[a.fraudStatut] : undefined;
  if (fraud && a.fraudStatut !== 'SAIN') {
    const alertes = a.fraudAlertes?.length ? a.fraudAlertes.join(' · ') : 'Analyse de fraude';
    badges.push({
      kind: 'fraud',
      status: fraud.status,
      label: a.fraudScore != null ? `${fraud.label}, ${a.fraudScore} sur 100` : fraud.label,
      tooltip: `Risque de fraude ${a.fraudScore ?? '?'}/100 — ${alertes}`,
    });
  }

  const duplicate = a.duplicateStatut ? DUPLICATE_LABELS[a.duplicateStatut] : undefined;
  if (duplicate && a.duplicateOfId != null) {
    const similarity = a.duplicateSimilarity != null ? ` (${Math.round(a.duplicateSimilarity)} % similaire)` : '';
    badges.push({
      kind: 'duplicate',
      status: duplicate.status,
      label: a.duplicateSimilarity != null ? `${duplicate.label}, ${Math.round(a.duplicateSimilarity)} %` : duplicate.label,
      tooltip: `Ressemble à l'annonce #${a.duplicateOfId}${similarity}`,
    });
  }

  return badges;
}

/** Alertes d'une annonce dans la liste et les cartes : fraude et doublon, avec leur score. */
@Component({
  selector: 'app-annonce-ai-badges',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsBadgeComponent, DsIconComponent],
  template: `
    @if (alertBadges().length) {
      <span class="ai-badges" data-testid="annonce-ai-badges">
        @for (b of alertBadges(); track b.kind) {
          <ds-badge [status]="b.status" size="sm" [showDot]="false" [attr.title]="b.tooltip">
            <ds-icon [name]="b.kind === 'fraud' ? 'alert-circle' : 'copy'" [size]="12" aria-hidden="true"></ds-icon>
            {{ b.label }}
          </ds-badge>
        }
      </span>
    }
  `,
  styles: [`
    :host { display: contents; }
    .ai-badges { display: inline-flex; flex-wrap: wrap; gap: var(--ds-space-1); }
    .ai-badges ds-icon { margin-inline-end: 4px; }
  `],
})
export class AnnonceAiBadgesComponent {
  readonly annonce = input.required<AnnonceAiFields>();
  readonly alertBadges = computed(() => computeAiAlertBadges(this.annonce()));
}
