import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { DsButtonComponent, DsCardComponent, DsTypeMarkComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { DossierApiService, DossierResponse } from '../../services/dossier-api.service';
import { DossierType, dossierType } from '../../utils/dossier-types';
import { serverText } from '../../utils/server-text';

type Target = 'CRM_LEAD_BUY' | 'CRM_LEAD_RENT';

/**
 * « Projet à préciser » (SF-03 EX-CRM-057, décision D13) : sur la fiche d'un Prospect, dire s'il
 * achète ou s'il loue. Le dossier garde son étape et son numéro. Rien d'autre ne se choisit ici :
 * un bien confié est un nouveau dossier de mandat.
 */
@Component({
  selector: 'app-dossier-type-choice',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsCardComponent, DsTypeMarkComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="tc" aria-labelledby="tc-title">
        <h2 class="tc-title" id="tc-title">Projet à préciser</h2>
        <p class="tc-text">{{ question() }} Le type choisi règle les étapes, les pièces et ce que la fiche met en avant.</p>
        @if (picked(); as t) {
          <p class="tc-strong" role="status">Le dossier devient un dossier {{ t.label }}, à la même étape. Ce choix ne se modifie plus ensuite.</p>
          <div class="tc-actions">
            <ds-button appWriteAction variant="marine" size="sm" [loading]="saving()" (dsClick)="confirm()">Confirmer : {{ t.label }}</ds-button>
            <ds-button variant="ghost" size="sm" [disabled]="saving()" (dsClick)="picked.set(null)">Annuler</ds-button>
          </div>
        } @else {
          <div class="tc-choices" role="group" aria-label="Type du dossier">
            @for (t of targets; track t.code) {
              <button type="button" class="tc-choice" appWriteAction (click)="pick(t)">
                <ds-type-mark [icon]="t.icon" [tone]="t.tone" />
                <span class="tc-choice__text"><span class="tc-choice__label">{{ t.label }}</span><span class="tc-choice__role">{{ t.role }}</span></span>
              </button>
            }
          </div>
        }
        @if (error()) { <p class="tc-error" role="alert">{{ error() }}</p> }
        <p class="tc-hint">Il veut confier un bien ? Créez un dossier de mandat : c’est un autre dossier, avec ses propres étapes.</p>
      </section>
    </ds-card>
  `,
  styles: [`
    :host { display: block; }
    .tc { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .tc-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .tc-text, .tc-hint { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); }
    .tc-strong { margin: 0; font-size: 14px; font-weight: 600; line-height: 1.5; color: var(--ds-text); }
    .tc-choices, .tc-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .tc-choice {
      flex: 1 1 120px; display: flex; align-items: center; justify-content: flex-start; gap: var(--ds-space-2); min-height: 48px; padding: var(--ds-space-2) var(--ds-space-3);
      border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text);
      font: inherit; text-align: start; cursor: pointer;
    }
    .tc-choice:hover { border-color: var(--ds-marine); }
    .tc-choice:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .tc-choice:disabled { cursor: not-allowed; opacity: 0.6; }
    .tc-choice__text { display: flex; flex-direction: column; min-width: 0; }
    .tc-choice__label { font-size: 14px; font-weight: 600; }
    .tc-choice__role { font-size: 12px; color: var(--ds-text-muted); }
    .tc-error { margin: 0; font-size: 13px; color: var(--ds-error); }
  `],
})
export class DossierTypeChoiceComponent {
  readonly dossierId = input.required<number>();
  /** Nom du client, pour la question posée. */
  readonly clientName = input<string | null>(null);
  /** Le dossier, une fois son type précisé. */
  readonly changed = output<DossierResponse>();

  private readonly api = inject(DossierApiService);

  readonly targets: DossierType[] = [dossierType('CRM_LEAD_BUY'), dossierType('CRM_LEAD_RENT')];
  readonly picked = signal<DossierType | null>(null);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly question = computed(() =>
    `${this.clientName()?.trim() || 'Ce client'} cherche-t-il à acheter, à louer, ou veut-il confier un bien ?`);

  pick(type: DossierType): void {
    this.error.set('');
    this.picked.set(type);
  }

  confirm(): void {
    const type = this.picked();
    if (!type || this.saving()) return;
    this.saving.set(true);
    this.error.set('');
    this.api.specifyCaseType(this.dossierId(), type.code as Target).subscribe({
      next: dossier => { this.saving.set(false); this.picked.set(null); this.changed.emit(dossier); },
      error: (err: HttpErrorResponse) => {
        this.saving.set(false);
        this.error.set(serverText(err?.error?.detail, 'Le type n’a pas pu être précisé. Réessayez dans un instant.'));
      },
    });
  }
}
