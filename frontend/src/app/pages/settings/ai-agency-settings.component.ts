import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsRadioGroupComponent, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AiFieldView, AiRegion, AiSettingsApiService, AiSettingsView } from '../../services/ai-settings-api.service';
import { aiSettingsError } from '../../utils/ai-view';

/**
 * Paramètres → MCP et IA → IA de l'agence (SF-27). L'administrateur accepte l'annexe et allume l'IA,
 * choisit la région et ce qu'elle peut lire ; le manager lit. Couper vaut tout de suite.
 */
@Component({
  selector: 'app-ai-agency-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsRadioGroupComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (failed()) {
      <ds-card [pad]="true">
        <p class="ai-error" role="alert">Les réglages d’IA n’ont pas pu être lus.</p>
        <ds-button variant="ghost" (dsClick)="load()">Réessayer</ds-button>
      </ds-card>
    } @else if (view(); as v) {
      <form class="ai-form" (ngSubmit)="save()">
        <ds-card [pad]="true">
          <div class="ai-head">
            <h2 class="ai-title">IA de l’agence</h2>
            <ds-badge [status]="v.available ? 'success' : v.generative ? 'warning' : 'neutral'" data-testid="ai-state">{{ stateLabel() }}</ds-badge>
          </div>
          <p class="ai-lead">
            Allumée, l’IA répond dans Atlas IA, lit les critères dans les messages, rédige des brouillons et des clauses.
            Coupée, rien ne part chez un fournisseur : Atlas garde ses règles et ses textes fixes.
          </p>
          @if (v.generative && !v.available) {
            <p class="ai-warn" role="status">Atlas n’a pas encore réglé de fournisseur en Europe : l’IA reste arrêtée. Aucune donnée ne part ailleurs.</p>
          }
          @if (v.annex; as a) {
            <p class="ai-muted">Annexe IA, version {{ a.version }}, acceptée le {{ a.acceptedAt | date: 'dd/MM/yyyy à HH:mm' }}.</p>
          }
          @if (!v.editable) {
            <p class="ai-muted">Seul l’administrateur de l’agence peut changer ces réglages.</p>
          } @else if (!v.generative && !v.annexVersion) {
            <p class="ai-warn" role="status">Le texte de l’annexe IA n’est pas encore publié : l’IA ne peut pas être allumée.</p>
          }
        </ds-card>

        <ds-card [pad]="true">
          <h2 class="ai-title">Où les données sont traitées</h2>
          <ds-radio-group label="Région" name="ai-region" [options]="regions()" [(ngModel)]="region" [disabled]="!v.editable" [inline]="false"></ds-radio-group>
          <p class="ai-muted">Dans les deux cas, les données sortent du Maroc. Votre propre clé, si vous en avez réglé une, passe avant ce choix.</p>
        </ds-card>

        <ds-card [pad]="true">
          <h2 class="ai-title">Ce que l’IA peut lire</h2>
          <p class="ai-lead">
            Une case décochée disparaît d’Atlas IA et des assistants Claude ou ChatGPT branchés sur Atlas.
          </p>
          <div class="ai-groups">
            @for (g of groups(); track g.name) {
              <fieldset class="ai-group">
                <legend>{{ g.name }}</legend>
                @for (f of g.fields; track f.code) {
                  <ds-checkbox [label]="f.label" [name]="'ai-field-' + f.code" [ngModel]="allowed()[f.code]" (ngModelChange)="allow(f.code, $event)" [disabled]="!v.editable"></ds-checkbox>
                }
              </fieldset>
            }
          </div>
          <ds-checkbox label="Photos et fichiers joints" name="ai-files" [(ngModel)]="files" [disabled]="!v.editable"
            description="Leur contenu part tel quel : Atlas ne peut pas y masquer un nom ou un numéro."></ds-checkbox>
          <p class="ai-muted">
            Les noms, téléphones, e-mails, numéros de CIN et titres fonciers connus d’Atlas sont remplacés avant l’envoi. Un nom qu’Atlas
            ne connaît pas, tapé dans une question ou une note, peut partir tel quel.
          </p>
        </ds-card>

        @if (v.editable) {
          <ds-card [pad]="true">
            @if (needsAnnex()) {
              <h2 class="ai-title">Annexe IA du contrat</h2>
              @if (v.annexVersion.startsWith('provisoire')) {
                <p class="ai-warn">Texte provisoire, pour essai : il n’a pas encore été validé par un juriste.</p>
              }
              <p class="ai-lead">
                L’agence reste responsable des données de ses clients. Elle autorise Atlas à transmettre au fournisseur choisi les informations
                cochées plus haut, pour répondre à ses membres, et sait que ce fournisseur est hors du Maroc. Elle peut couper l’IA à tout moment.
              </p>
              <ds-checkbox [label]="'J’accepte l’annexe IA au nom de l’agence (version ' + v.annexVersion + ')'" name="ai-annex" [(ngModel)]="accepted"></ds-checkbox>
            }
            @if (error(); as e) { <p class="ai-error" role="alert">{{ e }}</p> }
            @if (done(); as d) { <p class="ai-ok" role="status">{{ d }}</p> }
            <div class="ai-actions">
              @if (v.generative) {
                <ds-button appWriteAction nativeType="submit" variant="marine" [loading]="busy()" [disabled]="busy()">Enregistrer</ds-button>
                <ds-button variant="danger" [disabled]="busy()" (dsClick)="switchOff()">Couper l’IA</ds-button>
              } @else {
                <ds-button appWriteAction nativeType="submit" variant="marine" [loading]="busy()" [disabled]="busy() || !v.annexVersion">Allumer l’IA</ds-button>
              }
            </div>
          </ds-card>
        }
      </form>
    } @else {
      <ds-skeleton height="240px"></ds-skeleton>
    }
  `,
  styles: [`
    .ai-form { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ai-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .ai-title { margin: 0 0 var(--ds-space-2); font-size: 1.125rem; font-weight: 600; color: var(--ds-text); }
    .ai-lead { margin: 0 0 var(--ds-space-3); color: var(--ds-text-muted); max-width: 72ch; }
    .ai-muted { margin: var(--ds-space-2) 0 0; font-size: 14px; color: var(--ds-text-muted); max-width: 72ch; }
    .ai-warn { margin: 0 0 var(--ds-space-3); padding: 10px 12px; border-radius: var(--ds-radius-md, 8px); background: var(--ds-warning-hl); color: var(--ds-text); }
    .ai-groups { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-3); margin-bottom: var(--ds-space-3); }
    .ai-group { display: flex; flex-direction: column; gap: var(--ds-space-2); margin: 0; padding: 0; border: 0; min-width: 0; }
    .ai-group legend { padding: 0; margin-bottom: var(--ds-space-2); font-size: 13px; font-weight: 600; color: var(--ds-text); }
    .ai-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .ai-error { margin: var(--ds-space-2) 0 0; color: var(--ds-error); }
    .ai-ok { margin: var(--ds-space-2) 0 0; color: var(--ds-success); }
  `],
})
export class AiAgencySettingsComponent implements OnInit {
  private readonly api = inject(AiSettingsApiService);

  readonly view = signal<AiSettingsView | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly done = signal<string | null>(null);
  readonly allowed = signal<Record<string, boolean>>({});

  region: AiRegion = 'STANDARD';
  files = false;
  accepted = false;

  readonly stateLabel = computed(() => {
    const v = this.view();
    return !v?.generative ? 'Coupée' : v.available ? 'Allumée' : 'En attente d’un fournisseur';
  });
  readonly needsAnnex = computed(() => {
    const v = this.view();
    return !!v && !!v.annexVersion && !v.generative && v.annex?.version !== v.annexVersion;
  });
  readonly regions = computed(() => [
    { value: 'STANDARD', label: 'Fournisseur standard d’Atlas', description: 'Le plus souvent aux États-Unis.' },
    {
      value: 'EUROPE', label: 'Europe seulement',
      description: this.view()?.europeConfigured
        ? 'Un fournisseur qui traite les demandes en Europe.'
        : 'Pas encore disponible : l’IA resterait arrêtée jusqu’à ce qu’Atlas règle ce fournisseur.',
    },
  ]);
  readonly groups = computed(() => {
    const out: { name: string; fields: AiFieldView[] }[] = [];
    for (const f of this.view()?.fields ?? []) {
      const g = out.find((x) => x.name === f.group);
      if (g) g.fields.push(f);
      else out.push({ name: f.group, fields: [f] });
    }
    return out;
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.get().subscribe({ next: (v) => this.show(v), error: () => this.failed.set(true) });
  }

  allow(code: string, on: boolean): void {
    this.allowed.update((a) => ({ ...a, [code]: on }));
  }

  save(): void {
    if (this.busy()) return;
    if (this.needsAnnex() && !this.accepted) {
      this.error.set('Acceptez l’annexe IA pour allumer l’IA.');
      return;
    }
    const wasOn = this.view()?.generative;
    this.run(this.api.save({
      generative: true, region: this.region, files: this.files, acceptAnnex: this.accepted,
      fieldsOff: Object.entries(this.allowed()).filter(([, on]) => !on).map(([code]) => code),
    }), wasOn ? 'Réglages enregistrés.' : 'L’IA est allumée pour l’agence.');
  }

  switchOff(): void {
    if (this.busy()) return;
    this.run(this.api.switchOff(), 'L’IA est coupée. Plus rien ne part chez un fournisseur.');
  }

  private run(call: ReturnType<AiSettingsApiService['save']>, message: string): void {
    this.busy.set(true);
    this.error.set(null);
    this.done.set(null);
    call.subscribe({
      next: (v) => {
        this.busy.set(false);
        this.show(v);
        this.done.set(message);
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(aiSettingsError(e));
      },
    });
  }

  private show(v: AiSettingsView): void {
    this.view.set(v);
    this.region = v.region;
    this.files = v.files;
    this.accepted = false;
    this.allowed.set(Object.fromEntries(v.fields.map((f) => [f.code, f.allowed])));
  }
}
