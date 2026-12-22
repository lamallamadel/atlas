import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { DsButtonComponent } from '../design-system';
import { DsIconComponent } from '../design-system/icons/ds-icon.component';
import { WriteActionDirective } from '../directives/write-action.directive';
import { AssistantAction, AssistantApiService } from '../services/assistant-api.service';

const KIND: Record<AssistantAction['kind'], { icon: string; label: string; field: string }> = {
  WHATSAPP: { icon: 'whatsapp', label: 'Message WhatsApp', field: 'Texte du message' },
  TACHE: { icon: 'tasks', label: 'Tâche', field: 'Titre de la tâche' },
  RENDEZ_VOUS: { icon: 'calendar', label: 'Rendez-vous', field: 'Objet' },
  STATUT: { icon: 'target', label: 'Statut du dossier', field: '' },
};

/**
 * Carte d'une action proposée par Atlas IA. Rien n'est fait avant « Confirmer » ; le texte d'un
 * message ou d'une tâche se corrige avant. Un refus (accord du client, fenêtre WhatsApp…) laisse la
 * carte ouverte avec sa raison.
 */
@Component({
  selector: 'app-assistant-action-card',
  standalone: true,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsIconComponent, WriteActionDirective],
  template: `
    @let a = action();
    <article class="card" [class.card--done]="a.status === 'FAITE'" [class.card--cancelled]="a.status === 'ANNULEE'"
      [attr.aria-labelledby]="'card-' + a.id">
      <p class="card-kind"><ds-icon [name]="$any(kind().icon)" [size]="16" aria-hidden="true"></ds-icon>{{ kind().label }}</p>
      <h3 class="card-title" [id]="'card-' + a.id">{{ a.summary }}</h3>

      @if (a.editable) {
        <label class="card-field">
          <span>{{ kind().field }}</span>
          <textarea [rows]="a.kind === 'WHATSAPP' ? 4 : 2" [(ngModel)]="text" [maxlength]="a.kind === 'WHATSAPP' ? 4096 : 200"></textarea>
        </label>
      } @else if (a.text) {
        <p class="card-text">{{ a.text }}</p>
      }

      @switch (a.status) {
        @case ('PROPOSEE') {
          @if (error() || a.outcome) {
            <p class="card-refusal" role="alert">{{ error() || a.outcome }}</p>
          }
          <p class="card-note">Rien n’est fait avant votre confirmation.</p>
          <div class="card-actions">
            <ds-button variant="copper" size="sm" prefixIcon="check" appWriteAction [loading]="busy()"
              [disabled]="busy() || (a.editable && !text.trim())" (dsClick)="confirm()">Confirmer</ds-button>
            <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="cancel()">Annuler</ds-button>
          </div>
        }
        @case ('FAITE') {
          <p class="card-done" role="status">
            <ds-icon name="check" [size]="16" aria-hidden="true"></ds-icon>{{ a.outcome }}
            @if (a.link) { <a [routerLink]="path()" [queryParams]="query()">Ouvrir</a> }
          </p>
        }
        @case ('ANNULEE') {
          <p class="card-cancelled">Annulé, rien n’a été fait.</p>
        }
      }
    </article>
  `,
  styles: [`
    .card { margin-top: var(--ds-space-2, 8px); padding: var(--ds-space-3, 12px); border: 1px solid var(--ds-divider);
      border-left: 3px solid var(--ds-primary); border-radius: var(--ds-radius-md, 8px); background: var(--ds-bg); display: grid; gap: var(--ds-space-2, 8px); }
    .card--done { border-left-color: var(--ds-success); }
    .card--cancelled { border-left-color: var(--ds-divider); }
    .card-kind { margin: 0; display: flex; align-items: center; gap: 6px; font-size: var(--ds-text-xs, 12px); font-weight: 600;
      text-transform: uppercase; letter-spacing: 0.04em; color: var(--ds-text-muted); }
    .card-title { margin: 0; font-size: var(--ds-text-sm, 14px); font-weight: 600; line-height: 1.4; color: var(--ds-text); }
    .card-field { display: grid; gap: 4px; font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); }
    .card-field textarea { resize: vertical; padding: 8px 10px; border-radius: var(--ds-radius-sm, 6px); border: 1px solid var(--ds-border, var(--ds-divider));
      background: var(--ds-surface); color: var(--ds-text); font: inherit; font-size: var(--ds-text-sm, 14px); }
    .card-field textarea:focus { outline: 2px solid var(--ds-primary); outline-offset: 1px; }
    .card-text { margin: 0; padding: 8px 10px; border-radius: var(--ds-radius-sm, 6px); background: var(--ds-surface); font-size: var(--ds-text-sm, 14px); white-space: pre-wrap; }
    .card-note { margin: 0; font-size: var(--ds-text-xs, 12px); color: var(--ds-text-muted); }
    .card-refusal { margin: 0; padding: 8px 10px; border-radius: var(--ds-radius-sm, 6px); background: var(--ds-error-hl); color: var(--ds-error); font-size: var(--ds-text-sm, 14px); }
    .card-actions { display: flex; gap: var(--ds-space-2, 8px); }
    .card-done { margin: 0; display: flex; align-items: center; gap: 6px; flex-wrap: wrap; font-size: var(--ds-text-sm, 14px); color: var(--ds-success); font-weight: 600; }
    .card-done a { color: var(--ds-primary); margin-left: 4px; }
    .card-cancelled { margin: 0; font-size: var(--ds-text-sm, 14px); color: var(--ds-text-muted); }
  `],
})
export class AssistantActionCardComponent implements OnInit {
  private readonly api = inject(AssistantApiService);

  readonly action = input.required<AssistantAction>();
  readonly changed = output<AssistantAction>();

  readonly busy = signal(false);
  readonly error = signal('');
  readonly kind = computed(() => KIND[this.action().kind]);
  readonly path = computed(() => (this.action().link ?? '').split('?')[0]);
  readonly query = computed(() => {
    const q = (this.action().link ?? '').split('?')[1];
    return q ? Object.fromEntries(new URLSearchParams(q)) : null;
  });

  text = '';

  ngOnInit(): void {
    this.text = this.action().text ?? '';
  }

  confirm(): void {
    const a = this.action();
    this.busy.set(true);
    this.error.set('');
    const edited = a.editable && this.text.trim() !== (a.text ?? '').trim() ? this.text.trim() : null;
    this.api.confirm(a.id, edited).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.changed.emit(updated);
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(
          err.status === 402
            ? 'Agence en lecture seule : l’action n’est pas faite.'
            : err.status === 409
              ? 'Cette carte a déjà été traitée.'
              : 'L’action n’a pas pu être faite. Réessayez.',
        );
      },
    });
  }

  cancel(): void {
    this.busy.set(true);
    this.api.cancel(this.action().id).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.changed.emit(updated);
      },
      error: () => {
        this.busy.set(false);
        this.error.set('La carte n’a pas pu être annulée. Réessayez.');
      },
    });
  }
}
