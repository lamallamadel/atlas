import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsInputComponent, DsRadioGroupComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { McpStepsComponent } from '../../components/mcp-steps.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AuthService } from '../../services/auth.service';
import { McpAssistant, McpConnection, McpConnectionsService, McpOverview } from '../../services/mcp-connections.service';
import { isFeatureDisabled } from '../../services/oauth-apps-api.service';
import { MCP_ASSISTANTS, mcpErrorMessage } from '../../utils/mcp-view';

/**
 * MCP et IA → Connexion (SF-29, EX-MCP-002) : l'administrateur connecte un assistant pour
 * l'agence ; chaque membre y trouve ensuite de quoi brancher le sien, avec ses propres droits.
 */
@Component({
  selector: 'app-mcp-connection',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsInputComponent, DsRadioGroupComponent, DsSkeletonComponent, McpStepsComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true">
      <h2>Atlas dans votre assistant</h2>
      <p class="mc-muted">
        Interrogez vos dossiers, vos annonces et votre agenda depuis Claude ou ChatGPT, et créez-y des tâches,
        des rendez-vous, des notes et des leads. Chaque membre se connecte avec son compte et garde ses droits.
        L’assistant ne peut ni écrire à un client, ni changer le statut d’un dossier, et ne reçoit pas les
        téléphones ni les e-mails des clients.
      </p>
    </ds-card>

    @if (loading()) {
      <ds-skeleton variant="rect" height="96px"></ds-skeleton>
    } @else if (disabled()) {
      <ds-card [pad]="true"><p class="mc-muted" role="status">La connexion aux assistants est coupée pour votre agence. Contactez Atlas pour la rouvrir.</p></ds-card>
    } @else if (failed()) {
      <ds-card [pad]="true">
        <p class="mc-error" role="alert">Les connexions n’ont pas pu être lues.</p>
        <ds-button variant="ghost" (dsClick)="load()">Réessayer</ds-button>
      </ds-card>
    } @else if (overview(); as o) {
      @for (c of o.connections; track c.id) {
        <ds-card [pad]="true">
          <section [attr.aria-labelledby]="'mc-' + c.id" data-testid="mcp-connection">
            <h3 [id]="'mc-' + c.id">{{ c.name }}</h3>
            <p class="mc-muted">
              Connecté à l’agence le {{ c.createdAt | date: 'd MMM y' : '' : 'fr-FR' }}
              · {{ c.members === 0 ? 'aucun membre ne s’en sert encore' : c.members + (c.members > 1 ? ' membres s’en servent' : ' membre s’en sert') }}
            </p>
            <app-mcp-steps [assistant]="c.assistant" [serverUrl]="o.serverUrl" [clientId]="c.clientId"></app-mcp-steps>
            @if (admin()) {
              <div class="mc-actions">
                @if (removing() === c.id) {
                  <p class="mc-confirm">Tous les membres perdent aussitôt l’accès par {{ c.name }}. Pour le rouvrir, il faudra un nouvel identifiant.</p>
                  <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="disconnect(c)">Couper {{ c.name }}</ds-button>
                  <ds-button variant="ghost" size="sm" (dsClick)="removing.set(null)">Annuler</ds-button>
                } @else {
                  <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Couper ' + c.name + ' pour l’agence'" (dsClick)="removing.set(c.id)">Couper pour l’agence</ds-button>
                }
              </div>
            }
          </section>
        </ds-card>
      }

      @if (!admin()) {
        @if (!o.connections.length) {
          <ds-card [pad]="true"><p class="mc-muted">Aucun assistant n’est connecté à votre agence. L’administrateur peut en connecter un ici.</p></ds-card>
        }
      } @else if (choices().length) {
        <ds-card [pad]="true">
          <h3>Connecter un assistant</h3>
          <form class="mc-form" (ngSubmit)="connect()">
            <ds-radio-group label="Assistant" name="mcp-assistant" [options]="choices()" [inline]="false"
              [(ngModel)]="assistant" (ngModelChange)="error.set(null)"></ds-radio-group>
            @if (assistant === 'CHATGPT') {
              <ds-input label="Adresse de retour affichée par ChatGPT (facultatif)" name="mcp-redirect"
                placeholder="https://chatgpt.com/connector…" [(ngModel)]="redirectUri" (ngModelChange)="error.set(null)"></ds-input>
            }
            <ds-checkbox name="mcp-transfer"
              label="J’accepte que des données de l’agence partent chez l’éditeur de l’assistant"
              description="Ce que les membres demandent à l’assistant et ce qu’Atlas lui répond (noms de clients, notes, annonces) est traité par Anthropic ou OpenAI, hors du Maroc."
              [(ngModel)]="transferAccepted" (ngModelChange)="error.set(null)"></ds-checkbox>
            @if (error(); as msg) { <p class="mc-error" role="alert">{{ msg }}</p> }
            <div class="mc-actions">
              <ds-button appWriteAction nativeType="submit" variant="marine" [disabled]="busy()" [loading]="busy()">Connecter à l’agence</ds-button>
            </div>
          </form>
        </ds-card>
      }
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    h2, h3 { margin: 0 0 var(--ds-space-2); font-size: 1.125rem; font-weight: 600; }
    h3 { font-size: 1rem; }
    .mc-muted { margin: 0; color: var(--ds-text-muted); }
    section .mc-muted { margin-bottom: var(--ds-space-3); font-size: var(--ds-text-sm); }
    .mc-form { display: grid; gap: var(--ds-space-3); }
    .mc-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .mc-confirm { margin: 0; flex-basis: 100%; }
    .mc-error { margin: 0; color: var(--ds-error); }
  `],
})
export class McpConnectionComponent {
  private readonly api = inject(McpConnectionsService);
  private readonly auth = inject(AuthService);
  private readonly toasts = inject(DsToastService);

  readonly admin = computed(() => this.auth.hasRole('ADMIN'));
  readonly overview = signal<McpOverview | null>(null);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly disabled = signal(false);
  readonly busy = signal(false);
  readonly removing = signal<number | null>(null);
  readonly error = signal<string | null>(null);

  /** Un assistant déjà connecté ne se propose plus (un de chaque au plus). */
  readonly choices = computed(() => {
    const taken = new Set(this.overview()?.connections.map((c) => c.assistant));
    return MCP_ASSISTANTS.filter((a) => !taken.has(a.value)).map((a) => ({ ...a }));
  });

  assistant: McpAssistant = 'CLAUDE';
  redirectUri = '';
  transferAccepted = false;

  constructor() {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.overview().subscribe({
      next: (o) => {
        this.overview.set(o);
        this.assistant = this.choices()[0]?.value ?? 'CLAUDE';
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        if (isFeatureDisabled(err)) this.disabled.set(true);
        else this.failed.set(true);
      },
    });
  }

  connect(): void {
    if (this.busy()) return;
    if (!this.transferAccepted) {
      this.error.set('Acceptez l’envoi des données à l’éditeur de l’assistant.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.api
      .connect({
        assistant: this.assistant,
        redirectUri: this.assistant === 'CHATGPT' ? this.redirectUri.trim() || null : null,
        transferAccepted: true,
      })
      .subscribe({
        next: (c) => {
          this.busy.set(false);
          this.transferAccepted = false;
          this.redirectUri = '';
          this.toasts.success(`${c.name} est connecté à l’agence`);
          this.load();
        },
        error: (err) => {
          this.busy.set(false);
          this.error.set(mcpErrorMessage(err, 'Connexion impossible. Rien n’a été changé, réessayez plus tard.'));
        },
      });
  }

  disconnect(c: McpConnection): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.disconnect(c.id).subscribe({
      next: () => {
        this.busy.set(false);
        this.removing.set(null);
        this.toasts.success(`${c.name} est coupé`);
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.toasts.error(mcpErrorMessage(err, 'L’assistant n’a pas pu être coupé.'));
      },
    });
  }
}
