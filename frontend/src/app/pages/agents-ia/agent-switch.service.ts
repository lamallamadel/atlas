import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, switchMap, tap } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import { DsDialogService, DsToastService } from '../../design-system';
import { AgentCard, AgentsApiService } from '../../services/agents-api.service';
import { AGENT_TEXTS, agentRefusal } from '../../utils/agents-view';

/**
 * Allumer ou éteindre un agent IA, depuis la liste comme depuis la page de l'agent IA (SF-33).
 * Allumer est immédiat ; éteindre arrête des envois et se confirme.
 */
@Injectable({ providedIn: 'root' })
export class AgentSwitchService {
  private readonly api = inject(AgentsApiService);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);

  /**
   * Rend la carte enregistrée, ou `null` si rien n'a changé : l'administrateur a renoncé, ou le
   * serveur a refusé (le refus est alors déjà dit à l'écran).
   */
  change(card: AgentCard, on: boolean): Observable<AgentCard | null> {
    const asked = on
      ? of(true)
      : this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
          width: '460px',
          data: {
            title: `Éteindre l’agent IA «\u00a0${card.name}\u00a0»\u00a0?`,
            message: `${AGENT_TEXTS[card.key].off} Ce que cet agent IA a déjà produit reste lisible : rien n’est supprimé.`,
            confirmLabel: 'Éteindre', cancelLabel: 'Laisser allumé', icon: 'alert-circle',
          },
        }).closed;
    return asked.pipe(
      switchMap((yes) => {
        if (!yes) return of(null);
        return this.api.switch(card.key, on).pipe(
          tap((saved) => this.toasts.success(this.said(saved))),
          catchError((e) => {
            this.toasts.error(agentRefusal(e));
            return of(null);
          }),
        );
      }),
      map((saved) => saved ?? null),
    );
  }

  private said(card: AgentCard): string {
    if (card.state === 'OFF') return `${card.name} est éteint. Ses envois à venir sont arrêtés.`;
    if (card.state === 'WAITING') return `${card.name} est en attente : il démarrera dès que ses prérequis seront levés.`;
    return `${card.name} est allumé${card.state === 'ON' ? '' : ' sans IA'}.`;
  }
}
