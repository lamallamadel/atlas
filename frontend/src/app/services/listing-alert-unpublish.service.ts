import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, switchMap } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../components/confirm-delete-dialog.component';
import { serverMessage } from '../components/annonce-publication-panel.component';
import { DsDialogService, DsToastService } from '../design-system';
import { AnnonceApiService } from './annonce-api.service';
import { ListingAlert } from './listing-alert-api.service';

/** Motif écrit avec la suspension : la fiche dit ainsi pourquoi l'annonce a été retirée. */
export const UNPUBLISH_COMMENT = 'Bien vendu ou loué (alerte de diffusion)';

/**
 * Bouton « Dépublier » d'une alerte « bien conclu encore publié » (SF-33, EX-AGT-102). L'alerte ne
 * retire rien d'elle-même (EX-AGT-103) : le membre confirme, et c'est la suspension habituelle de
 * l'annonce qui est demandée au serveur, avec ses droits et ses refus.
 */
@Injectable({ providedIn: 'root' })
export class ListingAlertUnpublishService {
  private readonly annonces = inject(AnnonceApiService);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);

  /** Rend `true` quand l'annonce a été dépubliée ; `false` si le membre renonce ou si le serveur refuse. */
  unpublish(alert: ListingAlert): Observable<boolean> {
    const id = alert.annonceId;
    if (id == null) return of(false);
    const name = alert.annonceTitle?.trim() ? `«\u00a0${alert.annonceTitle.trim()}\u00a0» (n° ${id})` : `L’annonce n° ${id}`;
    return this.dialogs
      .open<boolean>(ConfirmDeleteDialogComponent, {
        width: '480px',
        data: {
          title: 'Dépublier cette annonce\u00a0?',
          message: `${name} sera retirée du prochain flux vers Mubawab et Avito. Vous pourrez la republier.`,
          confirmLabel: 'Dépublier', cancelLabel: 'Laisser publiée', icon: 'alert-circle',
        },
      })
      .closed.pipe(
        switchMap(yes => {
          if (!yes) return of(false);
          return this.annonces.applyTransition(id, 'ANN_T_SUSPEND', 'OWNER_PAUSE', UNPUBLISH_COMMENT).pipe(
            map(() => {
              this.toasts.success('Annonce dépubliée. Elle sort du prochain flux.');
              return true;
            }),
            catchError(err => {
              this.toasts.error(serverMessage(err, 'L’annonce n’a pas pu être dépubliée.'));
              return of(false);
            }),
          );
        }),
      );
  }
}
