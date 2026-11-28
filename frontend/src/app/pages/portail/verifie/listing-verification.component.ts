import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsIconComponent } from '../../../design-system';
import { ListingVerification, PortailService } from '../../../services/portail.service';

/**
 * Page publique du badge « Vérifié Atlas » : ouverte depuis le lien ajouté au texte d'une annonce
 * diffusée sur un autre portail, elle dit ce qu'Atlas a contrôlé, sans rien promettre de plus.
 */
@Component({
  selector: 'app-listing-verification',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe, DatePipe, RouterLink, DsIconComponent],
  template: `
    <div class="lv-page">
      @if (v(); as x) {
        <div class="lv-status" [class.lv-status--ok]="x.verified">
          <ds-icon [name]="x.verified ? 'check' : 'info'" [size]="28"></ds-icon>
          <div>
            <p class="lv-eyebrow">{{ 'Annonce n° {id}' | t: { id: x.annonceId } }}</p>
            <h1 class="lv-title">{{ (x.verified ? 'Vérifié Atlas' : (x.published ? 'Annonce non vérifiée' : 'Annonce plus en ligne')) | t }}</h1>
          </div>
        </div>
        @if (x.published) {
          <p class="lv-what">{{ x.title }} · {{ x.city! | t }} · {{ 'publiée par' | t }} <strong>{{ x.publisherName | t }}</strong></p>
        }
        <ul class="lv-checks" role="list">
          <li [class.lv-yes]="x.agencyVerified">
            <ds-icon [name]="x.agencyVerified ? 'check' : 'close'" [size]="16"></ds-icon>
            {{ (x.agencyVerified ? 'Agence contrôlée par Atlas : registre de commerce et ICE vérifiés.' : "L'annonceur n'est pas une agence vérifiée par Atlas.") | t }}
          </li>
          <li [class.lv-yes]="x.propertyVerified">
            <ds-icon [name]="x.propertyVerified ? 'check' : 'info'" [size]="16"></ds-icon>
            {{ (x.propertyVerified ? 'Titre foncier du bien vérifié.' : 'Titre foncier non vérifié par Atlas.') | t }}
          </li>
          <li [class.lv-yes]="x.published">
            <ds-icon [name]="x.published ? 'check' : 'close'" [size]="16"></ds-icon>
            {{ (x.published ? 'Annonce en ligne sur le portail Atlas.' : "L'annonce n'est plus publiée : le bien est peut-être vendu ou loué.") | t }}
          </li>
        </ul>
        @if (x.listingUrl) {
          <a class="lv-cta" [routerLink]="['/annonces', x.annonceId]">{{ "Voir l'annonce sur Atlas" | t }}</a>
        }
        <p class="lv-note">{{ "Comparez le prix et les photos avec l'annonce que vous lisez : si elles diffèrent, l'annonce a pu être copiée. Ne versez jamais d'argent avant une visite." | t }} {{ 'Contrôle effectué le {date}.' | t: { date: (x.checkedAt | date: 'd MMMM y, HH:mm') } }}</p>
      } @else if (error()) {
        <h1 class="lv-title">{{ "Annonce inconnue d'Atlas" | t }}</h1>
        <p class="lv-note" role="alert">{{ 'Aucune annonce Atlas ne porte ce numéro. Si une annonce affiche un badge « Vérifié Atlas » avec ce lien, méfiez-vous : elle ne vient pas de nous.' | t }}</p>
      }
    </div>
  `,
  styles: [`
    .lv-page { max-width: 720px; margin: 0 auto; padding: var(--ds-space-12) var(--ds-space-6); display: flex; flex-direction: column; gap: var(--ds-space-5); }
    .lv-status { display: flex; align-items: center; gap: var(--ds-space-4); padding: var(--ds-space-5); border-radius: var(--ds-radius-lg); background: var(--ds-surface); border: 1px solid var(--ds-border); }
    .lv-status > ds-icon { color: var(--ds-text-muted); flex: none; }
    .lv-status--ok { border-color: var(--ds-success); background: var(--ds-success-hl); }
    .lv-status--ok > ds-icon { color: var(--ds-success); }
    .lv-eyebrow { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .lv-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); color: var(--ds-marine); }
    .lv-what { margin: 0; font-size: var(--ds-text-base); color: var(--ds-text); }
    .lv-checks { display: flex; flex-direction: column; gap: var(--ds-space-2); margin: 0; padding: 0; list-style: none; }
    .lv-checks li { display: flex; align-items: flex-start; gap: var(--ds-space-2); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .lv-checks li ds-icon { flex: none; margin-top: 2px; }
    .lv-checks li.lv-yes { color: var(--ds-text); }
    .lv-checks li.lv-yes ds-icon { color: var(--ds-success); }
    .lv-cta { align-self: flex-start; min-height: 0; padding: 0; font-weight: 600; color: var(--ds-marine); }
    .lv-note { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
  `],
})
export class ListingVerificationComponent implements OnInit {
  private readonly portail = inject(PortailService);
  private readonly route = inject(ActivatedRoute);

  readonly v = signal<ListingVerification | null>(null);
  readonly error = signal(false);

  ngOnInit(): void {
    this.portail.verifyListing(this.route.snapshot.paramMap.get('id') ?? '').subscribe({
      next: x => this.v.set(x),
      error: () => this.error.set(true),
    });
  }
}
