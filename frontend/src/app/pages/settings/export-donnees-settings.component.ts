import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsToastService } from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { DataExportRequest, DataExportService } from '../../services/data-export.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';

const STATUS: Record<string, { label: string; status: DsBadgeStatus }> = {
  pending: { label: 'En attente', status: 'neutral' },
  processing: { label: 'En cours', status: 'info' },
  completed: { label: 'Prêt', status: 'success' },
  failed: { label: 'Échec', status: 'error' },
};

/**
 * Paramètres → Export des données (administrateur) : un fichier JSON avec toutes les données de
 * l'agence (portabilité, loi 09-08), préparé en arrière-plan, téléchargeable 3 fois pendant 7 jours.
 */
@Component({
  selector: 'app-export-donnees-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsBadgeComponent, DsButtonComponent, DsCardComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" class="ex-block">
      <p>Le fichier contient les annonces, dossiers et leur historique de statut, contacts, activités, messages, rendez-vous, tâches, consentements et la liste des documents de l’agence. Les fichiers des documents ne sont pas inclus ; les clés et secrets non plus.</p>
      <label class="ex-check"><input type="checkbox" [checked]="audit()" (change)="audit.set(!audit())" /> Inclure le journal d’audit (qui a fait quoi)</label>
      <div>
        <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="request()">Demander un export</ds-button>
      </div>
      @if (error()) { <p class="ex-error" role="alert">{{ error() }}</p> }
    </ds-card>

    @if (list().length) {
      <ds-card [pad]="true">
        <table class="ex-table">
          <caption>Exports demandés</caption>
          <thead><tr><th scope="col">Demandé le</th><th scope="col">Par</th><th scope="col">État</th><th scope="col">Disponible</th><th scope="col"><span class="sr-only">Action</span></th></tr></thead>
          <tbody>
            @for (r of list(); track r.id) {
              <tr>
                <td>{{ r.createdAt | date: 'd MMM y, HH:mm' : '' : 'fr-FR' }}</td>
                <td>{{ r.requesterEmail }}</td>
                <td><ds-badge [status]="status(r).status" size="sm">{{ status(r).label }}</ds-badge></td>
                <td>
                  @if (r.status === 'completed') {
                    @if (left(r) > 0 && !expired(r)) {
                      jusqu’au {{ r.downloadUrlExpiresAt | date: 'd MMM' : '' : 'fr-FR' }} · {{ left(r) }} téléchargement{{ left(r) > 1 ? 's' : '' }} restant{{ left(r) > 1 ? 's' : '' }}
                    } @else { Expiré }
                  } @else { — }
                </td>
                <td>
                  @if (r.status === 'completed' && left(r) > 0 && !expired(r)) {
                    <ds-button variant="ghost" size="sm" (dsClick)="download(r)">Télécharger</ds-button>
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
        @if (waiting()) { <ds-button variant="ghost" size="sm" (dsClick)="load()">Actualiser</ds-button> }
      </ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ex-block p { margin: 0 0 var(--ds-space-3); }
    .ex-check { display: flex; align-items: center; gap: var(--ds-space-2); margin-bottom: var(--ds-space-3); }
    .ex-error { margin: var(--ds-space-2) 0 0; color: var(--ds-error); }
    .ex-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .ex-table caption { text-align: left; font-weight: 600; margin-bottom: var(--ds-space-2); }
    .ex-table th, .ex-table td { text-align: left; padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  `],
})
export class ExportDonneesSettingsComponent {
  private readonly api = inject(DataExportService);
  private readonly toasts = inject(DsToastService);
  readonly list = signal<DataExportRequest[]>([]);
  readonly audit = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly waiting = signal(false);

  constructor() { this.load(); }

  status(r: DataExportRequest) { return STATUS[r.status] ?? { label: r.status, status: 'neutral' as DsBadgeStatus }; }
  left(r: DataExportRequest): number { return Math.max(0, (r.maxDownloads ?? 0) - (r.downloadCount ?? 0)); }
  expired(r: DataExportRequest): boolean { return !!r.downloadUrlExpiresAt && new Date(r.downloadUrlExpiresAt) < new Date(); }

  load(): void {
    this.api.getExportRequests().subscribe({
      next: (l) => {
        const sorted = [...l].sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        this.list.set(sorted);
        this.waiting.set(sorted.some((r) => r.status === 'pending' || r.status === 'processing'));
      },
    });
  }

  request(): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.requestExport('full', 'json', true, this.audit()).subscribe({
      next: () => { this.busy.set(false); this.toasts.success('Export demandé : il sera prêt dans quelques instants.'); this.load(); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'L’export n’a pas pu être demandé.')); },
    });
  }

  download(r: DataExportRequest): void {
    this.api.downloadExport(r.id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `export-agence-${(r.createdAt ?? '').slice(0, 10)}.json`;
        a.click();
        URL.revokeObjectURL(url);
        this.load();
      },
      error: () => this.toasts.error('Téléchargement impossible : l’export a peut-être expiré.'),
    });
  }
}
