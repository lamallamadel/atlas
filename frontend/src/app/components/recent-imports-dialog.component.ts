import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import {
  DsButtonComponent,
  DsDialogActionsComponent,
  DsDialogContentComponent,
  DsDialogHeaderComponent,
  DsProgressBarComponent,
  DsToastService
} from '../design-system';
import { CancelledImport, ListingImportApiService, RecentImport } from '../services/listing-import-api.service';

const KIND: Record<string, string> = {
  CONTACTS: 'Contacts',
  LEADS: 'Leads',
  DOSSIERS: 'Dossiers',
  COMPANIES: 'Sociétés'
};

/**
 * Imports de contacts, sociétés, leads et dossiers des 14 derniers jours (SF-03, EX-CRM-045) :
 * chacun s'annule en un clic. Ce qu'il a créé est archivé (contacts, dossiers) ou effacé (sociétés
 * que plus rien n'utilise) ; une fiche modifiée depuis est gardée et nommée.
 */
@Component({
  selector: 'app-recent-imports-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsButtonComponent, DsDialogHeaderComponent, DsDialogContentComponent, DsDialogActionsComponent, DsProgressBarComponent],
  template: `
    <ds-dialog-header (close)="close()">Imports récents</ds-dialog-header>
    <ds-dialog-content>
      <p class="ri-intro">Un import s'annule en un clic pendant 14 jours : ce qu'il a créé est archivé. Ce qu'il a complété sur des fiches déjà connues reste.</p>
      @if (loading()) {
        <ds-progress-bar mode="indeterminate" variant="primary"></ds-progress-bar>
      } @else if (failed()) {
        <p class="ri-error" role="alert">La liste des imports n'a pas pu être lue.</p>
      } @else if (!imports().length) {
        <p class="ri-faint">Aucun import ces 14 derniers jours.</p>
      } @else {
        <ul class="ri-list">
          @for (i of imports(); track i.id) {
            <li class="ri-item" [attr.data-testid]="'ri-' + i.id">
              <div>
                <p class="ri-strong">{{ kind(i.kind) }} · {{ i.filename || 'Fichier sans nom' }}</p>
                <p class="ri-faint">
                  Le {{ i.importedAt | date: 'd MMM y, HH:mm' }}{{ i.importedByName ? ' par ' + i.importedByName : '' }} ·
                  {{ i.created }} créée(s), {{ i.completed }} complétée(s), {{ i.ignored }} ignorée(s), {{ i.refused }} refusée(s)
                </p>
                @if (i.cancelledAt) {
                  <p class="ri-faint">Annulé le {{ i.cancelledAt | date: 'd MMM y, HH:mm' }}.</p>
                }
                @if (notes()[i.id]?.length) {
                  @for (n of notes()[i.id]; track $index) {
                    <p class="ri-faint">Gardé : {{ n }}</p>
                  }
                }
              </div>
              @if (!i.cancelledAt && i.created) {
                <ds-button variant="ghost" size="sm" [disabled]="busy() === i.id" (dsClick)="cancel(i)">
                  {{ busy() === i.id ? 'Annulation…' : 'Annuler l’import' }}
                </ds-button>
              }
            </li>
          }
        </ul>
      }
    </ds-dialog-content>
    <ds-dialog-actions align="end">
      <ds-button variant="ghost" size="md" (dsClick)="close()">Fermer</ds-button>
    </ds-dialog-actions>
  `,
  styles: [`
    .ri-intro { margin: 0 0 var(--ds-space-4); color: var(--ds-text); }
    .ri-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
    .ri-item { display: flex; justify-content: space-between; align-items: flex-start; gap: var(--ds-space-3); padding: var(--ds-space-3) 0; border-bottom: 1px solid var(--ds-divider); }
    .ri-strong { margin: 0; font-weight: 600; }
    .ri-faint { margin: 0; font-size: 12px; color: var(--ds-text-faint); }
    .ri-error { margin: 0; color: var(--ds-error); }
  `]
})
export class RecentImportsDialogComponent {
  private readonly api = inject(ListingImportApiService);
  private readonly toast = inject(DsToastService);
  private readonly dialogRef = inject<DialogRef<boolean>>(DialogRef);

  readonly imports = signal<RecentImport[]>([]);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly busy = signal<number | null>(null);
  readonly notes = signal<Record<number, string[]>>({});
  private changed = false;

  constructor() {
    this.load();
  }

  kind(k: string): string {
    return KIND[k] ?? k;
  }

  private load(): void {
    this.loading.set(true);
    this.api.recent().subscribe({
      next: list => { this.imports.set(list); this.loading.set(false); },
      error: () => { this.failed.set(true); this.loading.set(false); }
    });
  }

  cancel(i: RecentImport): void {
    this.busy.set(i.id);
    this.api.cancel(i.id).subscribe({
      next: (c: CancelledImport) => {
        this.busy.set(null);
        this.changed = true;
        this.notes.update(n => ({ ...n, [i.id]: c.kept }));
        this.imports.update(list => list.map(x => x.id === i.id ? { ...x, cancelledAt: new Date().toISOString() } : x));
        const parts = [
          c.contacts ? `${c.contacts} contact(s) archivé(s)` : '',
          c.dossiers ? `${c.dossiers} dossier(s) archivé(s)` : '',
          c.companies ? `${c.companies} société(s) effacée(s)` : ''
        ].filter(Boolean);
        this.toast.success(`Import annulé${parts.length ? ' : ' + parts.join(', ') : ''}.`);
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(null);
        const detail = err?.error?.detail;
        this.toast.error(typeof detail === 'string' && detail.trim() ? detail : "L'import n'a pas pu être annulé.");
      }
    });
  }

  close(): void {
    this.dialogRef.close(this.changed);
  }
}
