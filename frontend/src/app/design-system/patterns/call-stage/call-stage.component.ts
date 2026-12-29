import { Component, Input } from '@angular/core';

/**
 * Salle de réunion : titre, vignettes, partage, panneau et barre de commandes. Toujours sombre,
 * quel que soit le thème de l'application.
 *
 * Emplacements : `status` (à droite du titre), `notice` (avis au-dessus des vignettes), `shared`
 * (écran ou élément partagé), `panel`, `controls` ; le reste est la liste des vignettes.
 */
@Component({
  selector: 'ds-call-stage',
  standalone: true,
  template: `
    <section class="ds-call-stage" data-theme="dark" [attr.aria-label]="title">
      <header class="ds-call-stage__head">
        <h1 class="ds-call-stage__title">{{ title }}</h1>
        <ng-content select="[slot=status]"></ng-content>
      </header>
      <div class="ds-call-stage__body" [class.ds-call-stage__body--panel]="panelOpen">
        <div class="ds-call-stage__main">
          <ng-content select="[slot=notice]"></ng-content>
          <div class="ds-call-stage__view" [class.ds-call-stage__view--sharing]="sharing">
            <div class="ds-call-stage__shared" [hidden]="!sharing"><ng-content select="[slot=shared]"></ng-content></div>
            <div class="ds-call-stage__tiles" role="list" aria-label="Participants"
                 [style.--cols]="columns" [attr.tabindex]="sharing ? 0 : null">
              <ng-content></ng-content>
            </div>
          </div>
        </div>
        <div class="ds-call-stage__panel" [hidden]="!panelOpen"><ng-content select="[slot=panel]"></ng-content></div>
      </div>
      <div class="ds-call-stage__bar" role="group" aria-label="Commandes de la réunion">
        <ng-content select="[slot=controls]"></ng-content>
      </div>
    </section>
  `,
  styleUrls: ['./call-stage.component.scss'],
})
export class CallStageComponent {
  @Input({ required: true }) title!: string;
  /** Nombre de vignettes : règle la grille. */
  @Input() count = 1;
  @Input() sharing = false;
  /** Sous 1024 px, le panneau prend la place des vignettes. */
  @Input() panelOpen = false;

  get columns(): number {
    return Math.max(1, Math.ceil(Math.sqrt(this.count)));
  }
}
