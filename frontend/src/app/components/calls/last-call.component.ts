import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DsBadgeComponent } from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { CallLog, CallOutcome } from '../../services/calls-api.service';

/** Dernier appel noté ; les autres sont dans l'activité du dossier. */
@Component({
  selector: 'app-last-call',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsBadgeComponent],
  template: `
    @if (calls().length) {
      <span class="lc-label">Dernier appel</span>
      <ul class="lc-list" aria-label="Derniers appels">
        @for (c of calls().slice(0, 1); track c.id) {
          <li>
            <div class="lc-head">
              <ds-badge [status]="badge(c.outcome)" size="sm">{{ c.outcomeLabel }}</ds-badge>
              <span class="lc-muted">{{ c.direction === 'INBOUND' ? 'Reçu' : 'Sortant' }}{{ c.channel === 'WHATSAPP' ? ' · WhatsApp' : '' }}{{ c.durationMinutes !== null ? ' · ' + c.durationMinutes + ' min' : '' }}</span>
            </div>
            <p class="lc-muted">{{ c.calledAt | date: "d MMM 'à' HH'h'mm" }}{{ c.by ? ' · ' + c.by : '' }}</p>
            @if (c.note) { <p class="lc-note">{{ c.note }}</p> }
            @if (c.callbackAt) { <p class="lc-muted">Rappel prévu le {{ c.callbackAt | date: "d MMM 'à' HH'h'mm" }}</p> }
          </li>
        }
      </ul>
      @if (calls().length > 1) {
        <p class="lc-muted">Et {{ calls().length - 1 }} appel{{ calls().length > 2 ? 's' : '' }} plus ancien{{ calls().length > 2 ? 's' : '' }} dans l'activité.</p>
      }
    }
  `,
  styles: [`
    :host { display: block; }
    .lc-label { font-size: 12px; color: var(--ds-text-muted); }
    .lc-list { margin: 4px 0 0; padding: 0; list-style: none; }
    .lc-head { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
    .lc-muted { margin: 4px 0 0; font-size: 13px; color: var(--ds-text-muted); }
    .lc-head .lc-muted { margin: 0; }
    .lc-note { margin: 4px 0 0; font-size: 14px; line-height: 1.45; color: var(--ds-text); white-space: pre-line; overflow-wrap: anywhere; }
  `],
})
export class LastCallComponent {
  readonly calls = input.required<CallLog[]>();

  badge(outcome: CallOutcome): DsBadgeStatus {
    switch (outcome) {
      case 'ANSWERED': return 'success';
      case 'WRONG_NUMBER': return 'error';
      case 'NO_ANSWER':
      case 'BUSY': return 'warning';
      default: return 'neutral';
    }
  }
}
