import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { PortalProgramApiService, PublicProgram } from '../../../services/portal-program-api.service';
import { madAmount } from './credit-simulator.component';

/** Programmes neufs publiés par les agences : lots disponibles, prix de départ, livraison. */
@Component({
  selector: 'app-programmes-list',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, TranslatePipe],
  template: `
    <div class="pl-page">
      <header>
        <p class="pl-eyebrow">{{ 'Immobilier neuf' | t }}</p>
        <h1 class="pl-title">{{ 'Programmes neufs' | t }}</h1>
        <p class="pl-lead">{{ 'Choisissez un lot, simulez votre crédit et réservez-le en ligne : l’agence vous recontacte pour la suite.' | t }}</p>
      </header>
      @if (programs(); as list) {
        @if (list.length) {
          <ul class="pl-grid" role="list">
            @for (p of list; track p.id) {
              <li>
                <a class="pl-card" [routerLink]="['/programmes', p.id]">
                  <span class="pl-name" dir="auto">{{ p.name }}</span>
                  @if (p.location || p.city) { <span class="pl-muted"><bdi>{{ [p.location, p.city].filter(truthy).join(', ') }}</bdi></span> }
                  @if (p.minPrice) { <span class="pl-price">{{ 'À partir de {p}' | t: { p: amount(p.minPrice) } }}</span> }
                  <span class="pl-muted">{{ (p.availableLots > 1 ? '{n} lots disponibles sur {t}' : '{n} lot disponible sur {t}') | t: { n: p.availableLots, t: p.totalLots } }}</span>
                  @if (p.deliveryDate) { <span class="pl-muted">{{ 'Livraison {d}' | t: { d: monthYear(p.deliveryDate) } }}</span> }
                  @if (p.agency) { <span class="pl-muted">{{ 'Proposé par' | t }} <bdi>{{ p.agency.name }}</bdi></span> }
                </a>
              </li>
            }
          </ul>
        } @else {
          <p class="pl-muted">{{ 'Aucun programme neuf en ligne pour le moment.' | t }}</p>
        }
      }
    </div>
  `,
  styles: [`
    .pl-page { max-width: 1120px; margin: 0 auto; padding: var(--ds-space-10) var(--ds-space-6) var(--ds-space-12); display: flex; flex-direction: column; gap: var(--ds-space-8); }
    .pl-eyebrow { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .pl-title { margin: var(--ds-space-2) 0; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); color: var(--ds-marine); }
    .pl-lead { margin: 0; max-width: 60ch; color: var(--ds-text); }
    .pl-grid { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: var(--ds-space-5); }
    .pl-card { display: flex; flex-direction: column; gap: var(--ds-space-2); height: 100%; padding: var(--ds-space-5); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-xl); background: var(--ds-surface); color: var(--ds-text); text-decoration: none; }
    .pl-card:hover, .pl-card:focus-visible { border-color: var(--ds-marine); }
    .pl-name { font-family: var(--ds-font-display); font-size: var(--ds-text-lg); font-weight: 700; color: var(--ds-marine); }
    .pl-price { font-weight: 700; }
    .pl-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
  `],
})
export class ProgrammesListComponent {
  private readonly i18n = inject(PortalI18nService);
  readonly programs = signal<PublicProgram[] | null>(null);
  readonly amount = madAmount;
  readonly truthy = (x: unknown) => !!x;

  constructor() {
    inject(Title).setTitle('Programmes neufs — Atlas Immobilier');
    inject(PortalProgramApiService).list().subscribe({ next: (l) => this.programs.set(l), error: () => this.programs.set([]) });
  }

  monthYear(d: string): string { return new Date(d).toLocaleDateString(this.i18n.lang() === 'ar' ? 'ar-MA' : 'fr-FR', { month: 'long', year: 'numeric' }); }
}
