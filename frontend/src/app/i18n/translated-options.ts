import { computed, Signal } from '@angular/core';
import type { DsSelectOption } from '../design-system';
import { PortalI18nService } from './portal-i18n.service';

/** Libellés des options traduits quand l'arabe est affiché ; les valeurs envoyées ne changent pas. */
export function translatedOptions(i18n: PortalI18nService, options: DsSelectOption[]): Signal<DsSelectOption[]> {
  return computed(() => options.map(o => ({ ...o, label: i18n.t(o.label) })));
}
