import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsCardComponent, DsInputComponent, DsRadioGroupComponent, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AuthService } from '../../services/auth.service';
import { agencyRoleOf } from '../../services/agency-role';
import {
  LlmProviderApiService,
  LlmProviderKind,
  LlmProviderRequest,
  LlmProviderView,
} from '../../services/llm-provider-api.service';
import {
  LLM_PROVIDER_OPTIONS,
  cleanApiKey,
  currentSourceLabel,
  llmErrorMessage,
  providerLabel,
} from '../../utils/llm-view';

/**
 * Paramètres → MCP et IA → Fournisseur d'IA (SF-29, EX-IAF-002/003). L'administrateur choisit le
 * service qui sert Atlas IA et apporte sa propre clé ; le manager voit seulement ce qui sert.
 * Une clé n'est enregistrée qu'après un test réussi, et ne se relit jamais.
 */
@Component({
  selector: 'app-llm-provider-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule,
    DsButtonComponent,
    DsCardComponent,
    DsInputComponent,
    DsRadioGroupComponent,
    DsSkeletonComponent,
    WriteActionDirective,
  ],
  template: `
    <section class="pro-page ds-form-stack llm-page">
      <ds-card>
        <h2 class="llm-title">Fournisseur d’IA</h2>
        <p class="llm-lead">
          Atlas IA répond avec le service choisi ici. Par défaut, c’est celui d’Atlas. Avec votre propre clé,
          vous payez votre consommation directement chez le fournisseur, sans le plafond mensuel de messages d’Atlas.
        </p>

        @if (!loaded()) {
          <ds-skeleton height="96px"></ds-skeleton>
        } @else {
          <p class="llm-current" data-testid="llm-current">
            Service actuel : <strong>{{ sourceLabel() }}</strong>
            @if (current(); as view) {
              · {{ providerLabel(view.provider) }}, modèle {{ view.model }}
            }
          </p>

          @if (!admin()) {
            <p class="llm-note">Seul l’administrateur de l’agence peut changer de service d’IA.</p>
          } @else {
            <form class="llm-form" (ngSubmit)="submit()">
              <ds-radio-group
                label="Service"
                name="llm-provider"
                [options]="providerOptions"
                [(ngModel)]="provider"
                (ngModelChange)="error.set(null)"
                [inline]="false"
              ></ds-radio-group>

              <ds-input
                label="Modèle"
                name="llm-model"
                placeholder="ex: claude-sonnet-5-6"
                [(ngModel)]="model"
                (ngModelChange)="error.set(null)"
              ></ds-input>

              @if (provider === 'OPENAI_COMPATIBLE') {
                <ds-input
                  label="Adresse du service (https)"
                  name="llm-base-url"
                  placeholder="https://…"
                  [(ngModel)]="baseUrl"
                  (ngModelChange)="error.set(null)"
                ></ds-input>
              }

              <ds-input
                label="Clé d’API"
                name="llm-key"
                type="password"
                autocomplete="off"
                [(ngModel)]="apiKey"
                (ngModelChange)="error.set(null)"
              ></ds-input>

              @if (error(); as msg) {
                <p class="llm-error" role="alert">{{ msg }}</p>
              }
              @if (success(); as msg) {
                <p class="llm-success" role="status">{{ msg }}</p>
              }

              <div class="llm-actions">
                <ds-button
                  appWriteAction
                  nativeType="button"
                  variant="ghost"
                  [disabled]="busy()"
                  [loading]="testing()"
                  (click)="test()"
                >Tester sans enregistrer</ds-button>
                <ds-button
                  appWriteAction
                  nativeType="submit"
                  variant="marine"
                  [disabled]="busy()"
                  [loading]="saving()"
                >Tester et enregistrer</ds-button>
              </div>
            </form>

            @if (current()?.ownedByAgency) {
              <div class="llm-reset">
                @if (!confirmReset()) {
                  <ds-button appWriteAction variant="ghost" (click)="confirmReset.set(true)">Revenir au défaut d’Atlas</ds-button>
                } @else {
                  <p class="llm-note">Atlas IA repassera au service d’Atlas. Votre clé sera supprimée.</p>
                  <ds-button appWriteAction variant="danger" [loading]="resetting()" (click)="reset()">Confirmer le retour au défaut</ds-button>
                  <ds-button appWriteAction variant="ghost" (click)="confirmReset.set(false)">Annuler</ds-button>
                }
              </div>
            }
          }
        }
      </ds-card>
    </section>
  `,
  styles: [`
    .llm-page { max-width: 720px; }
    .llm-title { margin: 0 0 var(--ds-space-2, 8px); font: var(--ds-font-h3, 600 1.125rem/1.3 sans-serif); }
    .llm-lead, .llm-note { color: var(--ds-text-muted, #6b6b6b); margin: 0 0 var(--ds-space-3, 12px); }
    .llm-current { margin: 0 0 var(--ds-space-3, 12px); }
    .llm-form { display: grid; gap: var(--ds-space-3, 12px); }
    .llm-actions, .llm-reset { display: flex; gap: var(--ds-space-2, 8px); flex-wrap: wrap; align-items: center; margin-top: var(--ds-space-3, 12px); }
    .llm-error { color: var(--ds-danger, #b42318); margin: 0; }
    .llm-success { color: var(--ds-success, #067647); margin: 0; }
  `],
})
export class LlmProviderSettingsComponent implements OnInit {
  private readonly api = inject(LlmProviderApiService);
  private readonly auth = inject(AuthService);

  readonly admin = computed(() => agencyRoleOf(this.auth) === 'ADMIN');
  readonly providerOptions = LLM_PROVIDER_OPTIONS.map((o) => ({ value: o.value, label: o.label, description: o.description }));
  readonly providerLabel = providerLabel;

  readonly current = signal<LlmProviderView | null>(null);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly testing = signal(false);
  readonly saving = signal(false);
  readonly resetting = signal(false);
  readonly confirmReset = signal(false);
  readonly error = signal<string | null>(null);
  readonly success = signal<string | null>(null);
  readonly sourceLabel = computed(() => currentSourceLabel(this.current()));

  // Saisie : la clé n'est jamais préremplie, même quand une configuration existe.
  provider: LlmProviderKind = 'ANTHROPIC';
  model = '';
  baseUrl = '';
  apiKey = '';

  ngOnInit(): void {
    this.api.get().subscribe({
      next: (view) => {
        this.current.set(view);
        if (view) {
          this.provider = view.provider;
          this.model = view.model;
          this.baseUrl = view.baseUrl ?? '';
        }
        this.loaded.set(true);
      },
      error: () => this.loaded.set(true),
    });
  }

  submit(): void {
    if (this.busy()) return;
    const req = this.request();
    if (!req) return;
    this.busy.set(true);
    this.saving.set(true);
    this.error.set(null);
    this.success.set(null);
    this.api.save(req).subscribe({
      next: (view) => {
        this.current.set(view);
        this.apiKey = '';
        this.success.set('Fournisseur vérifié et enregistré. Atlas IA l’utilise dès maintenant.');
        this.done();
      },
      error: (err) => {
        this.error.set(llmErrorMessage(err));
        this.done();
      },
    });
  }

  test(): void {
    if (this.busy()) return;
    const req = this.request();
    if (!req) return;
    this.busy.set(true);
    this.testing.set(true);
    this.error.set(null);
    this.success.set(null);
    this.api.test(req).subscribe({
      next: () => {
        this.success.set('Le fournisseur accepte cette clé et ce modèle. Rien n’a été enregistré.');
        this.done();
      },
      error: (err) => {
        this.error.set(llmErrorMessage(err));
        this.done();
      },
    });
  }

  reset(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.resetting.set(true);
    this.api.reset().subscribe({
      next: () => {
        this.current.set(null);
        this.confirmReset.set(false);
        this.success.set('Atlas IA utilise de nouveau le service d’Atlas.');
        this.done();
      },
      error: (err) => {
        this.error.set(llmErrorMessage(err));
        this.done();
      },
    });
  }

  /** Demande prête à envoyer, ou `null` avec le message d'erreur affiché. */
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

  private done(): void {
    this.busy.set(false);
    this.testing.set(false);
    this.saving.set(false);
    this.resetting.set(false);
  }
}
