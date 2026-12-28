import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsCardComponent, DsInputComponent } from '../../design-system';
import { LlmProviderApiService, LlmProviderView } from '../../services/llm-provider-api.service';
import { cleanApiKey, llmErrorMessage, modelExample } from '../../utils/llm-view';

/** Fournisseur d'IA des agences qui ont choisi l'Europe (SF-27, A15) : Mistral, jamais remplacé par un autre. */
@Component({
  selector: 'app-ai-europe',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsCardComponent, DsInputComponent],
  template: `
    <ds-card [pad]="true">
      <h2 class="t">Fournisseur en Europe</h2>
      <p class="m">
        Mistral, à son adresse européenne, pour les agences qui ont choisi « Europe seulement ». Tant qu’il n’est pas réglé, leur IA reste arrêtée.
      </p>
      <p class="c" data-testid="ai-europe-current">
        @if (current(); as v) { Réglé : <strong>modèle {{ v.model }}</strong> } @else if (loaded()) { <strong>Pas encore réglé</strong> } @else { Lecture… }
      </p>
      <form (ngSubmit)="submit()">
        <ds-input label="Modèle Mistral" name="ai-europe-model" [placeholder]="example" [(ngModel)]="model" (ngModelChange)="error.set(null)"></ds-input>
        <ds-input label="Clé d’API Mistral" name="ai-europe-key" type="password" autocomplete="off" [(ngModel)]="apiKey" (ngModelChange)="error.set(null)"></ds-input>
        @if (error(); as e) { <p class="e" role="alert">{{ e }}</p> }
        @if (saved()) { <p class="s" role="status">Fournisseur en Europe vérifié et enregistré.</p> }
        <div><ds-button nativeType="submit" variant="marine" [loading]="busy()" [disabled]="busy()">Tester et enregistrer</ds-button></div>
      </form>
    </ds-card>
  `,
  styles: [`
    .t { margin: 0 0 var(--ds-space-2); font-size: 1.125rem; font-weight: 600; }
    .m { margin: 0 0 var(--ds-space-3); color: var(--ds-text-muted); max-width: 72ch; }
    .c { margin: 0 0 var(--ds-space-3); }
    form { display: grid; gap: var(--ds-space-3); }
    .e { margin: 0; color: var(--ds-error); }
    .s { margin: 0; color: var(--ds-success); }
  `],
})
export class AiEuropeComponent implements OnInit {
  private readonly api = inject(LlmProviderApiService);

  readonly example = modelExample('MISTRAL');
  readonly current = signal<LlmProviderView | null>(null);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly saved = signal(false);
  readonly error = signal<string | null>(null);
  model = '';
  apiKey = '';

  ngOnInit(): void {
    this.api.europeGet().subscribe({
      next: (v) => {
        this.current.set(v);
        this.model = v?.model ?? '';
        this.loaded.set(true);
      },
      error: () => this.error.set('Le réglage actuel n’a pas pu être lu.'),
    });
  }

  submit(): void {
    if (this.busy()) return;
    const apiKey = cleanApiKey(this.apiKey);
    if (!apiKey || !this.model.trim()) {
      this.error.set(apiKey ? 'Indiquez le modèle à utiliser.' : 'Collez la clé d’API.');
      return;
    }
    this.busy.set(true);
    this.saved.set(false);
    this.error.set(null);
    this.api.europeSave({ provider: 'MISTRAL', model: this.model.trim(), baseUrl: null, apiKey }).subscribe({
      next: (v) => {
        this.busy.set(false);
        this.current.set(v);
        this.apiKey = '';
        this.saved.set(true);
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(llmErrorMessage(e));
      },
    });
  }
}
