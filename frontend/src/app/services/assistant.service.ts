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
  /** La question est envoyée dès l'ouverture (accueil, compétences, « À traiter aujourd'hui »). */
  readonly pendingSend = signal(false);
  /** Conversation à rouvrir dans le panneau (historique de l'accueil). */
  readonly pendingConversation = signal<number | null>(null);

  openPanel(query = '', send = false): void {
    this.pendingQuery.set(query);
    this.pendingSend.set(send && !!query.trim());
    this.open.set(true);
  }

  openConversation(id: number): void {
    this.pendingConversation.set(id);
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
