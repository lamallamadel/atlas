import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsCardComponent, DsInputComponent, DsRadioGroupComponent, DsSkeletonComponent, PageHeaderComponent } from '../../design-system';
import { McpStepsComponent } from '../../components/mcp-steps.component';
import { McpAssistant, McpConnectionsService, McpPlatformAccess } from '../../services/mcp-connections.service';
import { MCP_ASSISTANTS } from '../../utils/mcp-view';
import { AiEuropeComponent } from './ai-europe.component';
import { AiUsageComponent } from './ai-usage.component';
import { AuthService } from '../../services/auth.service';
import {
  LlmProviderApiService,
  LlmProviderKind,
  LlmProviderRequest,
  LlmProviderView,
} from '../../services/llm-provider-api.service';
import {
  LLM_PROVIDER_OPTIONS,
  cleanApiKey,
  llmErrorMessage,
  modelExample,
  providerLabel,
} from '../../utils/llm-view';

/**
 * Console → MCP et IA : de quoi consulter la console depuis un assistant (EX-MCP-009), et le fournisseur d'IA par défaut, servi à toutes les agences qui n'ont pas
 * leur propre clé (SF-29, EX-IAF-001). Le serveur teste la clé avant d'enregistrer ; elle ne se relit jamais.
 */
@Component({
  selector: 'app-llm-platform',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [AiEuropeComponent, AiUsageComponent, FormsModule, DsButtonComponent, DsCardComponent, DsInputComponent, DsRadioGroupComponent, DsSkeletonComponent, McpStepsComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="MCP et" titleAccent="IA"
        description="Consulter la console depuis un assistant, et choisir le service d’IA servi aux agences."></ds-page-header>

      <ds-card [pad]="true">
        <h2 class="llm-title">La console dans votre assistant</h2>
        <p class="llm-lead">
          Ce qui est à traiter, les vérifications et les annonces signalées{{ superAdmin() ? ', les agences et le journal' : '' }} se consultent depuis
          votre assistant. Les décisions se prennent ici. Chaque consultation est écrite au journal.
        </p>
        @if (access(); as a) {
          <ds-radio-group label="Assistant" name="mcp-platform-assistant" [options]="assistants" [(ngModel)]="assistant"></ds-radio-group>
          <app-mcp-steps [assistant]="assistant" [serverUrl]="a.serverUrl" [clientId]="a.clientId"></app-mcp-steps>
        } @else if (accessFailed()) {
          <p class="llm-error" role="alert">L’adresse de connexion n’a pas pu être lue.</p>
          <ds-button variant="ghost" (dsClick)="loadAccess()">Réessayer</ds-button>
        } @else {
          <ds-skeleton height="96px"></ds-skeleton>
        }
      </ds-card>

      @if (superAdmin()) {
      <ds-card [pad]="true">
        <h2 class="llm-title">Fournisseur d’IA par défaut</h2>
        <p class="llm-lead">
          Ce service répond pour toutes les agences qui n’ont pas apporté leur propre clé. Une agence qui la remplace
          paie sa consommation chez le fournisseur ; les autres utilisent ce défaut.
        </p>

        @if (!loaded()) {
          <ds-skeleton height="96px"></ds-skeleton>
        } @else if (failed()) {
          <p class="llm-error" role="alert">Le réglage actuel n’a pas pu être lu.</p>
          <ds-button variant="ghost" (click)="load()">Réessayer</ds-button>
        } @else {
          <p class="llm-current" data-testid="llm-platform-current">
            Défaut actuel :
            @if (current(); as view) {
              <strong>{{ providerLabel(view.provider) }}</strong>, modèle {{ view.model }}
            } @else {
              <strong>aucun réglé</strong> : le réglage du serveur s’applique
            }
          </p>

          <form class="llm-form" (ngSubmit)="submit()">
            <ds-radio-group
              label="Service"
              name="llm-platform-provider"
              [options]="providerOptions"
              [(ngModel)]="provider"
              (ngModelChange)="error.set(null)"
            ></ds-radio-group>

            <ds-input label="Modèle" name="llm-platform-model" [placeholder]="modelExample(provider)" [(ngModel)]="model" (ngModelChange)="error.set(null)"></ds-input>

            @if (provider === 'OPENAI_COMPATIBLE') {
              <ds-input label="Adresse du service (https)" name="llm-platform-base-url" [(ngModel)]="baseUrl" (ngModelChange)="error.set(null)"></ds-input>
            }

            <ds-input label="Clé d’API" name="llm-platform-key" type="password" autocomplete="off" [(ngModel)]="apiKey" (ngModelChange)="error.set(null)"></ds-input>

            @if (error(); as msg) {
              <p class="llm-error" role="alert">{{ msg }}</p>
            }
            @if (success(); as msg) {
              <p class="llm-success" role="status">{{ msg }}</p>
            }

            <div class="llm-actions">
              <ds-button nativeType="submit" variant="marine" [disabled]="busy()" [loading]="busy()">Tester et enregistrer</ds-button>
            </div>
          </form>
        }
      </ds-card>
      <app-ai-europe></app-ai-europe>
      <app-ai-usage></app-ai-usage>
      }
    </div>
  `,
  styles: [`
    .llm-title { margin: 0 0 var(--ds-space-2, 8px); font-size: 1.125rem; font-weight: 600; }
    .llm-lead { color: var(--ds-text-muted); margin: 0 0 var(--ds-space-3, 12px); }
    .llm-current { margin: 0 0 var(--ds-space-3, 12px); }
    .llm-form { display: grid; gap: var(--ds-space-3, 12px); }
    .llm-actions { display: flex; gap: var(--ds-space-2, 8px); margin-top: var(--ds-space-3, 12px); }
    .llm-error { color: var(--ds-error); margin: 0; }
    .llm-success { color: var(--ds-success); margin: 0; }
  `],
})
export class LlmPlatformComponent implements OnInit {
  private readonly api = inject(LlmProviderApiService);
  private readonly auth = inject(AuthService);

  readonly superAdmin = computed(() => this.auth.hasRole('SUPER_ADMIN'));
  readonly providerOptions = LLM_PROVIDER_OPTIONS.map((o) => ({ value: o.value, label: o.label, description: o.description }));
  readonly providerLabel = providerLabel;
  readonly modelExample = modelExample;

  readonly current = signal<LlmProviderView | null>(null);
  readonly loaded = signal(false);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly success = signal<string | null>(null);

  // Saisie : la clé n'est jamais préremplie.
  provider: LlmProviderKind = 'ANTHROPIC';
  model = '';
  baseUrl = '';
  apiKey = '';

  // Consultation de la console depuis un assistant : équipe et modérateurs.
  private readonly mcp = inject(McpConnectionsService);
  readonly assistants = MCP_ASSISTANTS.map((a) => ({ ...a }));
  readonly access = signal<McpPlatformAccess | null>(null);
  readonly accessFailed = signal(false);
  assistant: McpAssistant = 'CLAUDE';

  loadAccess(): void {
    this.accessFailed.set(false);
    this.mcp.platformAccess().subscribe({
      next: (a) => this.access.set(a),
      error: () => this.accessFailed.set(true),
    });
  }

  ngOnInit(): void {
    this.loadAccess();
    if (this.superAdmin()) this.load();
  }

  load(): void {
    this.loaded.set(false);
    this.failed.set(false);
    this.api.platformGet().subscribe({
      next: (view) => {
        this.current.set(view);
        if (view) {
          this.provider = view.provider;
          this.model = view.model;
          this.baseUrl = view.baseUrl ?? '';
        }
        this.loaded.set(true);
      },
      error: () => {
        this.failed.set(true);
        this.loaded.set(true);
      },
    });
  }

  submit(): void {
    if (this.busy()) return;
    const req = this.request();
    if (!req) return;
    this.busy.set(true);
    this.error.set(null);
    this.success.set(null);
    this.api.platformSave(req).subscribe({
      next: (view) => {
        this.current.set(view);
        this.apiKey = '';
        this.success.set('Défaut enregistré après test. Les agences sans clé propre l’utilisent dès maintenant.');
        this.busy.set(false);
      },
      error: (err) => {
        this.error.set(llmErrorMessage(err));
        this.busy.set(false);
      },
    });
  }

  private request(): LlmProviderRequest | null {
    const apiKey = cleanApiKey(this.apiKey);
    if (!apiKey) {
      this.error.set('Collez la clé d’API.');
      return null;
    }
    if (!this.model.trim()) {
      this.error.set('Indiquez le modèle à utiliser.');
      return null;
    }
    return {
      provider: this.provider,
      model: this.model.trim(),
      baseUrl: this.provider === 'OPENAI_COMPATIBLE' ? this.baseUrl.trim() : null,
      apiKey,
    };
  }
}
