import { Injectable, signal } from '@angular/core';

/**
 * État du panneau Atlas IA partagé par la mise en page (place réservée à droite), la palette de
 * commandes (question envoyée au panneau) et le panneau lui-même.
 */
@Injectable({ providedIn: 'root' })
export class AssistantService {
  readonly open = signal(false);
  /** Question à placer dans la saisie à l'ouverture (palette de commandes). */
  readonly pendingQuery = signal('');

  openPanel(query = ''): void {
    this.pendingQuery.set(query);
    this.open.set(true);
  }

  closePanel(): void {
    this.open.set(false);
  }

  togglePanel(): void {
    if (this.open()) this.closePanel();
    else this.openPanel();
  }
}
