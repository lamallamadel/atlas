import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, switchMap, tap } from 'rxjs';
import { DsDialogService, DsToastService } from '../../design-system';
import { FollowUpPlan, FollowUpPlansApiService } from '../../services/follow-up-plans-api.service';
import { ConfirmDeleteDialogComponent } from '../confirm-delete-dialog.component';

export type DismissOutcome = 'dismissed' | 'kept' | 'refused';

/**
 * Écarter un plan de suivi proposé, depuis « Relances et visites » comme depuis le dossier (SF-33,
 * UC-AGT4). La décision se confirme : Atlas ne reproposera rien tant que l'agence n'a pas récrit.
 */
@Injectable({ providedIn: 'root' })
export class FollowUpPlanDismissService {
  private readonly api = inject(FollowUpPlansApiService);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);

  /** `kept` : le membre a renoncé ; `refused` : le serveur a refusé, l'écran relit l'état. */
  dismiss(plan: FollowUpPlan): Observable<DismissOutcome> {
    return this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '460px',
      data: {
        title: 'Écarter ce plan de suivi\u00a0?',
        message: 'Rien ne partira. Atlas ne proposera pas d’autre plan pour ce dossier tant que le client n’a pas reçu de nouveau message de votre part.',
        confirmLabel: 'Écarter le plan', cancelLabel: 'Garder le plan', icon: 'alert-circle',
      },
    }).closed.pipe(
      switchMap((yes) => {
        if (!yes) return of<DismissOutcome>('kept');
        return this.api.dismiss(plan.id).pipe(
          map((): DismissOutcome => 'dismissed'),
          tap(() => this.toasts.success('Plan écarté. Rien n’est parti.')),
          catchError((e) => {
            this.toasts.error(refusal(e?.status));
            return of<DismissOutcome>('refused');
          }),
        );
      }),
    );
  }
}

function refusal(status: number | undefined): string {
  if (status === 409) return 'Ce plan n’attend plus de décision. La page est rechargée.';
  if (status === 402) return 'Votre abonnement est en lecture seule : le plan n’a pas été écarté.';
  if (status === 404) return 'Ce plan de suivi est introuvable.';
  return 'Le plan n’a pas pu être écarté. Réessayez dans un instant.';
}
