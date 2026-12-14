import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PageHeaderComponent } from '../../design-system/patterns/page-header/page-header.component';
import { TrialChecklistComponent } from '../../components/trial-checklist/trial-checklist.component';
import { AuthService } from '../../services/auth.service';

/**
 * Page de bienvenue de l'essai (vague 3 du plan « 5 CRM », action 13) : la liste de démarrage et
 * les ressources pour prendre l'outil en main. Ouverte depuis la carte de l'accueil.
 */
@Component({
  selector: 'app-bienvenue',
  standalone: true,
  imports: [RouterLink, PageHeaderComponent, TrialChecklistComponent],
  templateUrl: './bienvenue.component.html',
  styleUrls: ['./bienvenue.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BienvenueComponent {
  private readonly auth = inject(AuthService);

  /** Seul l'administrateur choisit le palier de l'agence. */
  readonly canChoosePlan = computed(() => this.auth.hasRole('ADMIN') || this.auth.hasRole('SUPER_ADMIN'));

  readonly resources = [
    { href: '/biz/aide', title: 'Centre d’aide', text: 'Réponses courtes aux questions de tous les jours.' },
    { href: '/biz/formation', title: 'Formation', text: 'Cinq modules pour prendre l’outil en main avec votre équipe.' },
    { href: '/biz/cours-crm', title: 'Cours CRM', text: 'Les bases du suivi de leads et de mandats.' },
  ];
}
