import { ChangeDetectionStrategy, Component, Input, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsProgressBarComponent, DsTextareaComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { MailApiService, MailboxView } from '../../services/mail-api.service';

/** Une adresse ou un domaine par ligne ; virgules et points-virgules acceptés. */
export function privateList(text: string): string[] {
  return text.split(/[\n,;]+/).map((v) => v.trim()).filter((v) => v.length > 0);
}

/**
 * Sous la carte Gmail ou Outlook reliée (SF-17 lot 1) : avancement de la lecture des 90 derniers
 * jours (UC-MEL1) et adresses ou domaines privés du membre, dont aucun e-mail n'est rattaché
 * (EX-MEL-007). Propres au membre : personne d'autre ne les voit.
 */
@Component({
  selector: 'app-mail-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsProgressBarComponent, DsTextareaComponent, WriteActionDirective],
  template: `
    <div class="ms">
      @if (mailbox(); as m) {
        @if (m.phase === 'INITIAL') {
          <div class="ms-progress" role="status">
            <p class="ms-text">
              Lecture en cours@if (m.percent !== null) { : {{ m.percent }} % } · {{ m.read }} e-mails parcourus.
              Les e-mails échangés avec vos clients rejoignent leurs dossiers au fil de la lecture.
            </p>
            @if (m.percent !== null) { <ds-progress-bar label="Lecture de la boîte" [value]="m.percent"></ds-progress-bar> }
          </div>
        } @else {
          <p class="ms-hint">Boîte lue : les nouveaux e-mails rejoignent les dossiers toutes les 5 minutes.</p>
        }
      }
      @if (editing()) {
        <ds-textarea label="Adresses et domaines privés" [rows]="4" name="privates"
          placeholder="Une par ligne : medecin@exemple.ma, clinique.ma…" [(ngModel)]="draft"></ds-textarea>
        <p class="ms-hint">Aucun e-mail où figure l’une de ces adresses, ou une adresse de ces domaines, n’est rattaché à un dossier. Vous seul les voyez.</p>
        <div class="ms-actions">
          <ds-button appWriteAction variant="marine" size="sm" [loading]="saving()" (dsClick)="save()">Enregistrer</ds-button>
          <ds-button variant="ghost" size="sm" (dsClick)="editing.set(false)">Annuler</ds-button>
        </div>
      } @else {
        <p class="ms-text">
          @if (values().length === 0) { Aucune adresse privée. }
          @else if (values().length === 1) { 1 adresse privée : {{ values()[0] }}. }
          @else { {{ values().length }} adresses privées : {{ values().slice(0, 3).join(', ') }}@if (values().length > 3) { … }. }
          <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="edit()">Adresses privées</ds-button>
        </p>
      }
    </div>
  `,
  styles: [`
    .ms { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .ms-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ms-hint { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ms-progress { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .ms-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
  `],
})
export class MailSettingsComponent implements OnInit {
  private readonly api = inject(MailApiService);
  private readonly toast = inject(DsToastService);

  @Input({ required: true }) connectionId!: number;

  readonly mailbox = signal<MailboxView | null>(null);
  readonly values = signal<string[]>([]);
  readonly editing = signal(false);
  readonly saving = signal(false);
  draft = '';

  ngOnInit(): void {
    this.api.mailboxes().subscribe({
      next: (list) => this.mailbox.set(list.find((m) => m.connectionId === this.connectionId) ?? null),
      error: () => this.mailbox.set(null),
    });
    this.api.privateSenders().subscribe({ next: (v) => this.values.set(v), error: () => this.values.set([]) });
  }

  edit(): void {
    this.draft = this.values().join('\n');
    this.editing.set(true);
  }

  save(): void {
    this.saving.set(true);
    this.api.savePrivateSenders(privateList(this.draft)).subscribe({
      next: (v) => {
        this.saving.set(false);
        this.values.set(v);
        this.editing.set(false);
        this.toast.success('Adresses privées enregistrées.');
      },
      error: (err) => {
        this.saving.set(false);
        this.toast.error(serverMessage(err, 'Les adresses n’ont pas pu être enregistrées.'));
      },
    });
  }
}
