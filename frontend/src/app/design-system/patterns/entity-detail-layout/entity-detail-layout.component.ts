import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'ds-entity-detail-layout',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="ds-detail" [class.ds-detail--full]="!rightSlot" [class.ds-detail--wide]="!leftSlot">
      @if (breadcrumbSlot) {
        <div class="ds-detail__breadcrumb">
          <ng-content select="[slot=breadcrumb]"></ng-content>
        </div>
      }
      <div class="ds-detail__topbar">
        <ng-content select="[slot=topbar]"></ng-content>
      </div>
      <div class="ds-detail__body">
        @if (leftSlot) {
          <aside class="ds-detail__left">
            <ng-content select="[slot=left]"></ng-content>
          </aside>
        }
        <div class="ds-detail__center">
          <ng-content select="[slot=center]"></ng-content>
        </div>
        @if (rightSlot) {
          <aside class="ds-detail__right">
            <ng-content select="[slot=right]"></ng-content>
          </aside>
        }
      </div>
    </div>
  `,
  styleUrls: ['./entity-detail-layout.component.scss'],
})
export class EntityDetailLayoutComponent {
  @Input() rightSlot = true;
  /** Faux : pas de colonne de gauche, le contenu prend toute la largeur. */
  @Input() leftSlot = true;
  /** Faux : le retour à la liste est dans l'en-tête, sans ligne à part. */
  @Input() breadcrumbSlot = true;
}
