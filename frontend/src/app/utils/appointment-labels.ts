import { AppointmentResponse } from '../services/appointment-api.service';

/**
 * Titre d'un rendez-vous dans l'agenda : le client d'abord (lisible même tronqué en vue mois),
 * jamais un identifiant technique quand un nom est connu.
 */
export function appointmentTitle(apt: Pick<AppointmentResponse, 'id' | 'leadName'>): string {
  return apt.leadName?.trim() || `Rendez-vous n° ${apt.id}`;
}

/** Nom de l'agent assigné ; l'identifiant seulement si le serveur ne connaît pas son nom. */
export function assigneeLabel(apt: Pick<AppointmentResponse, 'assignedTo' | 'assignedToName'>): string | null {
  return apt.assignedToName?.trim() || apt.assignedTo || null;
}

/** « jeu. 17 déc. à 10:00 » : jour et heure d'un rendez-vous dans un message. */
export function formatSlot(iso: string): string {
  const d = new Date(iso);
  const day = d.toLocaleDateString('fr-FR', { weekday: 'short', day: 'numeric', month: 'short' });
  const time = d.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
  return `${day} à ${time}`;
}

/** Rendez-vous de cette personne, selon le serveur ; à défaut, le sien ou sans agent mais créé par elle. */
export function isMine(apt: Pick<AppointmentResponse, 'ownerId' | 'assignedTo' | 'createdBy'>, userId: string): boolean {
  if (apt.ownerId) return apt.ownerId === userId;
  return apt.assignedTo ? apt.assignedTo === userId : apt.createdBy === userId;
}
