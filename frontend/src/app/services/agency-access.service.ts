import { computed, Injectable, signal } from '@angular/core';
import { RoleSource } from './agency-role';
import { BillingStatus } from './billing-api.service';
import { supportSession } from './support-access';

/** Pourquoi une action d'écriture est indisponible, avec ce que la personne peut faire selon son rôle. */
export function readOnlyReason(auth: RoleSource): string {
  return auth.hasRole('ADMIN') || auth.hasRole('SUPER_ADMIN')
    ? 'Agence en lecture seule : réglez l’abonnement (Paramètres → Abonnement) pour créer ou modifier.'
    : 'Agence en lecture seule : rien ne peut être créé ni modifié. Prévenez l’administrateur de l’agence.';
}

const NO_ROLE: RoleSource = { hasRole: () => false };

/**
 * État d'accès de l'agence (lot 5), partagé par le bandeau d'abonnement (qui le lit une fois par
 * page) et les boutons d'écriture (`appWriteAction`). Le serveur reste juge (402
 * `SUBSCRIPTION_READ_ONLY`) ; ceci évite seulement de laisser remplir un formulaire qui sera refusé.
 */
@Injectable({ providedIn: 'root' })
export class AgencyAccessService {
  private readonly state = signal<BillingStatus | null>(null);
  private readonly role = signal<RoleSource>(NO_ROLE);

  /** Statut d'abonnement ; null tant qu'il n'est pas connu (ou sans abonnement : propriétaire, plateforme). */
  readonly status = this.state.asReadonly();

  /** Abonnement échu, ou accès support de l'équipe Atlas (SF-26). */
  readonly readOnly = computed(() => supportSession() !== null || this.state()?.state === 'READ_ONLY');

  readonly reason = computed(() => {
    if (supportSession()) return 'Accès support en lecture seule : vous consultez cette agence sans pouvoir la modifier.';
    return this.readOnly() ? readOnlyReason(this.role()) : '';
  });

  set(status: BillingStatus | null, auth: RoleSource): void {
    this.role.set(auth);
    this.state.set(status);
  }

  /** Le serveur a refusé une écriture (402) : l'écran passe en lecture seule sans recharger. */
  markReadOnly(auth: RoleSource): void {
    const current = this.state();
    this.set({
      state: 'READ_ONLY',
      coveredUntil: current?.coveredUntil ?? null,
      readOnlyFrom: current?.readOnlyFrom ?? null,
      cancelAtPeriodEnd: current?.cancelAtPeriodEnd ?? false,
      hasPlan: current?.hasPlan ?? false,
    }, auth);
  }
}
