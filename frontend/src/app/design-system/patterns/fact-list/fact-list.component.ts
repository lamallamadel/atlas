import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, Directive, Input, TemplateRef, contentChildren, inject } from '@angular/core';

/**
 * Un fait : une étiquette et sa valeur, dans une `ds-fact-list`. Se pose sur un `ng-template`
 * dont le contenu est la valeur : `<ng-template dsFact="Budget">18 000 MAD</ng-template>`.
 */
@Directive({ selector: '[dsFact]', standalone: true })
export class DsFactDirective {
  /** Étiquette du fait. */
  @Input({ required: true }) dsFact = '';
  readonly value = inject<TemplateRef<unknown>>(TemplateRef);
}

/**
 * Liste de faits : paires étiquette et valeur, pour un récapitulatif ou un encart de fiche.
 * Remplace un tableau à deux colonnes ; la liste écrit elle-même le `dl` et ses couples `dt` / `dd`.
 */
@Component({
  selector: 'ds-fact-list',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [NgTemplateOutlet],
  template: `
    <dl class="ds-facts" [class.ds-facts--stack]="stacked">
      @for (fact of facts(); track fact) {
        <div class="ds-facts__row">
          <dt class="ds-facts__label">{{ fact.dsFact }}</dt>
          <dd class="ds-facts__value"><ng-container [ngTemplateOutlet]="fact.value"></ng-container></dd>
        </div>
      }
    </dl>
  `,
  styleUrls: ['./fact-list.component.scss'],
})
export class DsFactListComponent {
  /** L'étiquette au-dessus de la valeur, pour des valeurs longues. */
  @Input() stacked = false;
  readonly facts = contentChildren(DsFactDirective);
}
