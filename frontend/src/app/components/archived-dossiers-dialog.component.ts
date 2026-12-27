import { Component, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import {
  DsButtonComponent,
  DsDialogContentComponent,
  DsDialogHeaderComponent,
  DsToastService
} from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import { ArchivedDossier, DossierApiService } from '../services/dossier-api.service';

const REFUSALS: Record<string, string> = {
  DOSSIER_HAS_PROOFS: 'Ce dossier porte une facture d’honoraires, un mandat, un parrainage ou une réservation de lot : il ne peut pas être archivé.',
  DOSSIER_HAS_APPOINTMENTS: 'Ce dossier a un rendez-vous à venir. Annulez-le avant de l’archiver.'
};

/** Raison du refus d'archiver, en clair. */
export function archiveRefusal(err: HttpErrorResponse): string {
  const text = JSON.stringify(err?.error ?? '');
  const code = Object.keys(REFUSALS).find(c => text.includes(c));
  return code ? REFUSALS[code] : 'Le dossier n’a pas pu être archivé.';
}

/** Dossiers archivés de l'agence, avec leur restauration (administrateur). Rend vrai après une restauration. */
@Component({
  selector: 'app-archived-dossiers-dialog',
  standalone: true,
  imports: [DatePipe, DsButtonComponent, DsDialogContentComponent, DsDialogHeaderComponent, WriteActionDirective],
  template: `
    <ds-dialog-header (close)="close()">Dossiers archivés</ds-dialog-header>
    <ds-dialog-content>
      @if (failed()) {
        <div class="pro-failed" role="alert">
          <p>Les dossiers archivés n’ont pas pu être lus.</p>
          <ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button>
        </div>
      } @else if (dossiers(); as list) {
        @if (list.length) {
          <ul class="arch-list">
            @for (d of list; track d.id) {
              <li>
                <span><strong>{{ name(d) }}</strong><small>Archivé le {{ d.archivedAt | date: 'd MMMM y' }}</small></span>
                <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Restaurer ' + name(d)" (dsClick)="restore(d)">Restaurer</ds-button>
              </li>
            }
          </ul>
        } @else {
          <p>Aucun dossier archivé.</p>
        }
      } @else {
        <p role="status">Chargement…</p>
      }
    </ds-dialog-content>
  `,
  styles: [`
    .arch-list { list-style: none; margin: 0; padding: 0; }
    .arch-list li { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3, 12px); padding: 12px 0; border-bottom: 1px solid var(--ds-divider); }
    .arch-list li:last-child { border-bottom: 0; }
    .arch-list span { display: grid; min-width: 0; overflow-wrap: anywhere; }
    .arch-list small { color: var(--ds-text-muted); }
  `]
})
export class ArchivedDossiersDialogComponent implements OnInit {
  private readonly api = inject(DossierApiService);
  private readonly toast = inject(DsToastService);
  private readonly dialogRef = inject<DialogRef<boolean>>(DialogRef);

  readonly dossiers = signal<ArchivedDossier[] | null>(null);
  readonly failed = signal(false);
  private restored = false;

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.archived().subscribe({
      next: list => this.dossiers.set(list),
      error: () => this.failed.set(true)
    });
  }

  name(d: ArchivedDossier): string {
    return d.leadName || `Dossier n° ${d.id}`;
  }

  restore(d: ArchivedDossier): void {
    this.api.restore(d.id).subscribe({
      next: () => {
        this.restored = true;
        this.dossiers.update(list => (list ?? []).filter(x => x.id !== d.id));
        this.toast.success('Dossier restauré');
      },
      error: () => this.toast.error('Le dossier n’a pas pu être restauré.')
    });
  }

  close(): void {
    this.dialogRef.close(this.restored);
  }
}
