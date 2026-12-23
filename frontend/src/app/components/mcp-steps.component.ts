import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { DsButtonComponent, DsToastService } from '../design-system';
import type { McpAssistant } from '../services/mcp-connections.service';
import { MCP_STEPS, claudeCodeCommand } from '../utils/mcp-view';

/** Adresse, identifiant et étapes pour brancher un assistant sur Atlas (SF-29) : agence et console. */
@Component({
  selector: 'app-mcp-steps',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent],
  template: `
    <dl class="ms-values">
      @for (v of values(); track v.label) {
        <div>
          <dt>{{ v.label }}</dt>
          <dd><code>{{ v.value }}</code>
            <ds-button variant="ghost" size="sm" prefixIcon="copy" [ariaLabel]="'Copier : ' + v.label" (dsClick)="copy(v.value)">Copier</ds-button></dd>
        </div>
      }
    </dl>
    <ol class="ms-steps">
      @for (s of steps(); track s) { <li>{{ s }}</li> }
    </ol>
  `,
  styles: [`
    :host { display: block; }
    .ms-values { margin: 0; display: grid; gap: var(--ds-space-2); }
    dt { font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    dd { margin: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    code { overflow-wrap: anywhere; font-size: var(--ds-text-sm); }
    .ms-steps { margin: var(--ds-space-3) 0 0; padding-left: var(--ds-space-5); display: grid; gap: var(--ds-space-1); }
  `],
})
export class McpStepsComponent {
  private readonly toasts = inject(DsToastService);

  readonly assistant = input.required<McpAssistant>();
  readonly serverUrl = input.required<string>();
  readonly clientId = input.required<string>();

  readonly steps = computed(() => MCP_STEPS[this.assistant()]);
  readonly values = computed(() =>
    this.assistant() === 'CLAUDE_CODE'
      ? [{ label: 'Commande', value: claudeCodeCommand(this.serverUrl(), this.clientId()) }]
      : [
          { label: 'Adresse du serveur', value: this.serverUrl() },
          { label: 'Identifiant client', value: this.clientId() },
        ],
  );

  copy(value: string): void {
    const written = navigator.clipboard?.writeText(value);
    if (!written) {
      this.toasts.error('Copie impossible : sélectionnez le texte.');
      return;
    }
    written.then(
      () => this.toasts.success('Copié'),
      () => this.toasts.error('Copie impossible : sélectionnez le texte.'),
    );
  }
}
