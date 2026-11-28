import { Pipe, PipeTransform, inject } from '@angular/core';
import { PortalI18nService } from './portal-i18n.service';

/** `{{ 'Vente' | t }}`, `{{ '{n} annonces' | t: { n: total } }}` : texte du portail traduit. */
@Pipe({ name: 't', standalone: true, pure: false })
export class TranslatePipe implements PipeTransform {
  private readonly i18n = inject(PortalI18nService);

  transform(source: string, params?: Record<string, string | number | null | undefined>): string {
    return this.i18n.t(source, params);
  }
}
