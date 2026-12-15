import { inject } from '@angular/core';
import { CanActivateChildFn, CanMatchFn } from '@angular/router';
import { REFERRAL_ENABLED } from '../../../services/referral-api.service';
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
