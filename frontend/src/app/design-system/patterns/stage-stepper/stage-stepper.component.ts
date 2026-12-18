import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';

export interface DsStage {
  label: string;
  state: 'done' | 'current' | 'upcoming';
}

@Component({
  selector: 'ds-stage-stepper',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="ds-stages" [class.ds-stages--selectable]="selectable" role="list" [attr.aria-label]="ariaLabel">
      @for (stage of stages; track stage.label) {
        <div class="ds-stages__step" role="listitem" [attr.aria-label]="selectable ? stage.label : null" [attr.aria-current]="stage.state === 'current' ? 'step' : null">
          <div class="ds-stages__pill" [class]="'ds-stages__pill--' + stage.state"></div>
          @if (selectable && stage.state === 'done') {
            <button type="button" class="ds-stages__label ds-stages__link" (click)="stageSelect.emit($index)">{{ stage.label }}</button>
          } @else {
            <span class="ds-stages__label">{{ stage.label }}</span>
          }
        </div>
      }
    </div>
  `,
  styleUrls: ['./stage-stepper.component.scss'],
})
export class StageStepperComponent {
  @Input() stages: DsStage[] = [];
  @Input() ariaLabel = 'Étapes du dossier';
  /** Les étapes déjà faites deviennent des boutons pour y revenir. */
  @Input() selectable = false;
  @Output() stageSelect = new EventEmitter<number>();
}
