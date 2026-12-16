import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { DsDialogContentComponent, DsDialogHeaderComponent } from '../../design-system';
import { DossierSearchCriteria } from '../../services/dossier-matching-api.service';
import { DossierCriteriaFormComponent } from './dossier-criteria-form.component';

/** « Modifier » du projet du client : le formulaire complet des critères, hors de la colonne étroite. */
@Component({
  selector: 'app-dossier-criteria-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsDialogHeaderComponent, DsDialogContentComponent, DossierCriteriaFormComponent],
  template: `
    <ds-dialog-header (close)="ref.close()">Projet du client</ds-dialog-header>
    <ds-dialog-content>
      <app-dossier-criteria-form [dossierId]="data.dossierId" (saved)="ref.close($event)"></app-dossier-criteria-form>
    </ds-dialog-content>
  `,
})
export class DossierCriteriaDialogComponent {
  readonly data = inject<{ dossierId: number }>(DIALOG_DATA);
  readonly ref = inject<DialogRef<DossierSearchCriteria>>(DialogRef);
}
