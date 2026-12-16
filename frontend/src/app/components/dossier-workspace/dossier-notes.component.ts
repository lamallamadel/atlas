import { ChangeDetectionStrategy, Component, OnDestroy, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsCardComponent, DsTextareaComponent } from '../../design-system';
import { AgencyAccessService } from '../../services/agency-access.service';
import { DossierApiService } from '../../services/dossier-api.service';

/** Délai sans frappe avant l'enregistrement. */
export const NOTES_IDLE_MS = 2000;

/** Notes du dossier, enregistrées toutes seules (pause de frappe, sortie du champ, départ de l'écran). */
@Component({
  selector: 'app-dossier-notes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsCardComponent, DsTextareaComponent],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section aria-labelledby="dn-title">
        <h2 class="dn-title" id="dn-title">Notes du dossier</h2>
        <ds-textarea ariaLabelTextarea="Notes du dossier" name="dossier-notes" [rows]="5" [maxLength]="10000"
          [placeholder]="access.readOnly() ? 'Aucune note' : 'Ce qu’il faut retenir de ce client'" [readonly]="access.readOnly()"
          [ngModel]="text()" (ngModelChange)="type($event)" (focusout)="save()"></ds-textarea>
        <p class="dn-state" role="status">{{ stateLabel() }}</p>
      </section>
    </ds-card>
  `,
  styles: [`
    .dn-title { margin: 0 0 12px; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .dn-state { min-height: 18px; margin: 4px 0 0; font-size: 12px; color: var(--ds-text-muted); }
  `],
})
export class DossierNotesComponent implements OnDestroy {
  readonly dossierId = input.required<number>();
  readonly notes = input<string | null | undefined>(null);
  /** Chaque frappe : la page garde le texte si l'agent change d'onglet avant l'enregistrement. */
  readonly notesChange = output<string>();
  /** Texte enregistré : la page prévient les collègues qui ont le dossier ouvert. */
  readonly saved = output<string>();

  readonly access = inject(AgencyAccessService);
  private readonly api = inject(DossierApiService);

  readonly text = signal('');
  readonly state = signal<'idle' | 'dirty' | 'saving' | 'saved' | 'error'>('idle');
  private gone = false;
  private timer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    // Notes venues du serveur ou d'un collègue : jamais par-dessus une frappe non enregistrée.
    effect(() => {
      const incoming = this.notes() ?? '';
      if (untracked(() => this.state()) !== 'dirty') this.text.set(incoming);
    });
  }

  stateLabel(): string {
    switch (this.state()) {
      case 'dirty':
      case 'saving': return 'Enregistrement…';
      case 'saved': return 'Enregistré';
      case 'error': return 'Non enregistré : vérifiez la connexion, puis modifiez la note pour réessayer.';
      default: return '';
    }
  }

  type(value: string): void {
    if (value === this.text() || this.access.readOnly()) return;
    this.text.set(value);
    this.state.set('dirty');
    this.notesChange.emit(value);
    this.clear();
    this.timer = setTimeout(() => this.save(), NOTES_IDLE_MS);
  }

  save(): void {
    this.clear();
    if (this.state() !== 'dirty') return;
    const value = this.text();
    this.state.set('saving');
    this.api.updateNotes(this.dossierId(), value).subscribe({
      next: () => {
        // Une frappe pendant l'envoi reste à enregistrer.
        if (this.state() === 'saving') this.state.set('saved');
        if (!this.gone) this.saved.emit(value);
      },
      error: () => { if (this.state() === 'saving') this.state.set('error'); },
    });
  }

  ngOnDestroy(): void {
    this.gone = true;
    this.save();
  }

  private clear(): void {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
  }
}
