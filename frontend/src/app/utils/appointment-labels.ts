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
