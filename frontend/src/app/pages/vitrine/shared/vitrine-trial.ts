import { InjectionToken } from '@angular/core';
import { environment } from '../../../../environments/environment';

/**
 * Essai gratuit en libre-service depuis la vitrine.
 *
 * - false (par défaut) : « Essayer 14 jours » et les boutons d'essai mènent au formulaire de démo ;
 *   aucun lien vers /signup n'est affiché.
 * - true (au lancement) : « Essayer 14 jours » mène à l'inscription (/signup, essai 14 jours et
 *   données d'exemple), la démo reste en second bouton.
 *
 * Pour l'activer : passer `vitrine.selfServiceTrial` à true dans `environments/environment.prod.ts`
 * (et `environment.ts` en local), puis reconstruire et redéployer le frontend.
 */
export const VITRINE_SELF_SERVICE_TRIAL = new InjectionToken<boolean>('VITRINE_SELF_SERVICE_TRIAL', {
  providedIn: 'root',
  factory: () => environment.vitrine?.selfServiceTrial === true,
});

export const TRIAL_ROUTE = '/signup';
export const DEMO_ROUTE = '/biz/demo';
