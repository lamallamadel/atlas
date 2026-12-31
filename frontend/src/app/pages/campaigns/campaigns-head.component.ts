import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { Router } from '@angular/router';
import { DsButtonComponent, DsTab, DsTabsComponent, PageHeaderComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AgencyAccessService } from '../../services/agency-access.service';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { CampaignLimit } from '../../services/people-api.service';
import { CAMPAIGN_STYLES } from './campaign-styles';

/** En-tête des deux vues des campagnes (liste, bilan par canal) : titre, création, onglets et notes d'accès. */
@Component({
  selector: 'app-campaigns-head',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsTabsComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <ds-page-header eyebrow="Immobilier" titleBefore="Vos" titleAccent="campagnes" description="D’où viennent vos leads, et ce qu’ils sont devenus.">
      @if (canEdit) {
        <ds-button slot="actions" appWriteAction variant="marine" [disabled]="!!limit()?.reached" [title]="limit()?.reached ? limit()!.message : null" (dsClick)="create()">Nouvelle campagne</ds-button>
      }
    </ds-page-header>
    <ds-tabs label="Vues des campagnes" [tabs]="tabs" [activeTab]="view()" (tabChange)="open($event)"></ds-tabs>
    @if (canEdit && access.readOnly()) { <div class="cp-note cp-note--warning" role="status"><p>{{ access.reason() }}</p></div> }
    @if (canEdit && limit()?.reached) {
      <div class="cp-note cp-note--warning" role="status">
        <p>{{ limit()!.message }}</p>
        <ds-button variant="ghost" size="sm" (dsClick)="levels()">Voir les niveaux</ds-button>
      </div>
    }
  `,
  styles: [CAMPAIGN_STYLES, `:host { display: grid; gap: 18px; }`],
})
export class CampaignsHeadComponent {
  readonly view = input.required<'liste' | 'canaux'>();
  /** Limite du niveau de l'agence ; vide tant qu'elle n'est pas connue. */
  readonly limit = input<CampaignLimit | null>(null);
  readonly access = inject(AgencyAccessService);
  readonly canEdit = isManagerOrAdmin(inject(AuthService));
  private readonly router = inject(Router);
  readonly tabs: DsTab[] = [{ value: 'liste', label: 'Campagnes' }, { value: 'canaux', label: 'Par canal' }];

  open(view: string): void {
    void this.router.navigate(view === 'canaux' ? ['/pro/campagnes/canaux'] : ['/pro/campagnes']);
  }

  create(): void {
    void this.router.navigate(['/pro/campagnes/nouvelle']);
  }

  levels(): void {
    void this.router.navigate(['/pro/parametres/abonnement']);
  }
}
