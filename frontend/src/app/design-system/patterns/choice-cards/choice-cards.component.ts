import { Component, EventEmitter, Input, Output } from '@angular/core';

export interface DsChoice {
  value: string;
  label: string;
  /** Une ligne qui dit ce que le choix recouvre. */
  description?: string;
}

/**
 * Cartes de choix : un groupe de boutons radio dont chaque étiquette porte un titre et une ligne
 * d'explication. Pour 2 à 9 options ; au-delà, une liste déroulante. Sous 600 px les cartes
 * s'empilent et ne gardent que leur titre.
 */
@Component({
  selector: 'ds-choice-cards',
  standalone: true,
  template: `
    <fieldset class="ds-choices" [attr.aria-invalid]="error ? 'true' : null" [attr.aria-describedby]="error ? name + '-err' : null">
      <legend class="ds-choices__legend">{{ legend }}</legend>
      <div class="ds-choices__grid">
        @for (c of choices; track c.value; let i = $index) {
          <label class="ds-choices__card" [class.ds-choices__card--on]="c.value === value">
            <input type="radio" class="ds-choices__input" [name]="name" [id]="name + '-' + i" [value]="c.value" [checked]="c.value === value" [disabled]="disabled" (change)="choose(c.value)" />
            <span class="ds-choices__title">{{ c.label }}</span>
            @if (c.description) { <span class="ds-choices__desc">{{ c.description }}</span> }
          </label>
        }
      </div>
      @if (error) { <span class="ds-choices__error" [id]="name + '-err'">{{ error }}</span> }
    </fieldset>
  `,
  styleUrls: ['./choice-cards.component.scss'],
})
export class DsChoiceCardsComponent {
  @Input({ required: true }) legend = '';
  /** Nom du groupe radio, unique dans la page. */
  @Input({ required: true }) name = '';
  @Input() choices: DsChoice[] = [];
  @Input() value: string | null = null;
  @Input() error: string | null = null;
  @Input() disabled = false;
  @Output() valueChange = new EventEmitter<string>();

  choose(value: string): void {
    this.value = value;
    this.valueChange.emit(value);
  }
}
