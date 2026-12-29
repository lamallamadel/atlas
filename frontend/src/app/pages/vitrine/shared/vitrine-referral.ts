import { inject, signal } from '@angular/core';
import { CanActivateChildFn, CanMatchFn } from '@angular/router';
import { REFERRAL_ENABLED, ReferralApiService } from '../../../services/referral-api.service';
import { storeReferralFromLink } from '../../../services/vitrine.service';

/**
 * Parrainage (SF-14) sur la vitrine : pages /biz/parrainage et /biz/partenaires, champ « code de
 * parrainage » du formulaire de démo, et lien {@code /biz?ref=CODE} gardé 90 jours dans le
 * navigateur. Tout dépend de `environment.referral` (voir {@link REFERRAL_ENABLED}).
 */

/** Garde le code du lien {@code ?ref=} au premier passage sur une page de la vitrine. */
export const captureReferral: CanActivateChildFn = (route) => {
  if (inject(REFERRAL_ENABLED)) storeReferralFromLink(route.queryParamMap.get('ref'));
  return true;
};

/** Pages du parrainage : absentes tant que le module est éteint. */
export const referralPagesOn: CanMatchFn = () => inject(REFERRAL_ENABLED);

/** Résultat de la vérification d'un code tapé (EX-PAR-003). */
export type ReferralCodeState = 'idle' | 'checking' | 'valid' | 'unknown';

export const REFERRAL_CODE_VALID = 'Code reconnu : vous aurez 30 jours d’essai.';
export const REFERRAL_CODE_UNKNOWN = 'Ce code n’existe pas. Vérifiez-le auprès de la personne qui vous l’a donné.';

/**
 * Vérifie un code de parrainage tapé à la sortie du champ (`GET /api/v1/portal/referral/codes/…`).
 * Le nom du parrain n'est jamais demandé ni affiché. Un code inconnu n'empêche pas l'envoi : le
 * serveur l'ignore. Une panne du serveur ne dit rien (état `idle`). À créer dans un contexte
 * d'injection (champ d'un composant).
 */
export function referralCodeCheck() {
  const api = inject(ReferralApiService);
  const state = signal<ReferralCodeState>('idle');
  let asked = '';
  return {
    state: state.asReadonly(),
    check(raw: string | null | undefined): void {
      const code = (raw ?? '').trim().toUpperCase();
      if (code === asked && state() !== 'idle') return;
      asked = code;
      if (!code) { state.set('idle'); return; }
      if (!/^[A-Z0-9]{4,16}$/.test(code)) { state.set('unknown'); return; }
      state.set('checking');
      api.checkCode(code).subscribe({
        next: (r) => { if (asked === code) state.set(r?.valide ? 'valid' : 'unknown'); },
        error: (err: { status?: number }) => { if (asked === code) state.set(err?.status === 404 ? 'unknown' : 'idle'); },
      });
    },
    reset(): void { asked = ''; state.set('idle'); },
  };
}
