import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent, DsCardComponent, DsEmptyStateComponent, DsSelectComponent, DsSkeletonComponent, PageHeaderComponent,
} from '../../design-system';
import type { DsSelectOption } from '../../design-system';
import { longDate, mad } from '../../services/billing-api.service';
import { PlatformApiService, PlatformTodo, TodoItem, TodoKind } from '../../services/platform-api.service';

/** Libellé d'une ligne, nom du filtre, et écran où elle se traite. */
const KINDS: Record<TodoKind, { label: string; plural: string; route: (i: TodoItem) => string }> = {
  AGENCY_VERIFICATION: { label: 'Agence à vérifier', plural: 'Agences à vérifier', route: () => '/plateforme/moderation' },
  PROPERTY_VERIFICATION: { label: 'Titre foncier à contrôler', plural: 'Titres fonciers', route: () => '/plateforme/moderation' },
  LISTING_REVIEW: { label: 'Annonce à vérifier', plural: 'Annonces à vérifier', route: () => '/plateforme/moderation' },
  REPORT: { label: 'Annonce signalée', plural: 'Signalements', route: () => '/plateforme/signalements' },
  AGENCY_REQUEST: { label: 'Demande d’agence', plural: 'Demandes d’agences', route: () => '/plateforme/demandes' },
  TRANSFER: { label: 'Virement à valider', plural: 'Virements à valider', route: () => '/plateforme/abonnements' },
  TRIAL_ENDING: { label: 'Essai qui expire', plural: 'Essais qui expirent', route: (i) => `/plateforme/organisations/${i.orgId}` },
};
const DAY = 86_400_000;

/**
 * Plateforme : ce qui attend l'équipe Atlas, l'attente la plus ancienne d'abord (SF-26,
 * EX-PLT-013). Le serveur ne renvoie que ce que le rôle peut traiter.
 */
@Component({
  selector: 'app-plateforme-accueil',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsCardComponent, DsEmptyStateComponent, DsSelectComponent, DsSkeletonComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="À" titleAccent="traiter"
        description="Ce qui attend l’équipe Atlas, du plus ancien au plus récent. Une ligne disparaît quand elle est traitée."></ds-page-header>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (!todo()) {
        <ds-empty-state title="La liste n’a pas pu être chargée" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else if (total() === 0) {
        <ds-empty-state icon="check" title="Rien à traiter" description="Les demandes, signalements et virements apparaîtront ici."></ds-empty-state>
      } @else {
        <ds-card [pad]="true" elevation="xs">
          <div class="pf-filters">
            <ds-select label="Afficher" name="kind" [options]="filters()" [ngModel]="kind()" (ngModelChange)="kind.set($event)"></ds-select>
          </div>
        </ds-card>
        <ds-card [pad]="true" elevation="xs">
          @if (shown().length) {
            <ul class="pf-todo" aria-label="À traiter">
              @for (i of shown(); track $index) {
                <li>
                  <div class="pf-todo__text">
                    <a class="pf-link pf-name" [routerLink]="kinds[i.kind].route(i)">{{ i.title || kinds[i.kind].label }}</a>
                    <span class="pf-id">{{ info(i) }}</span>
                  </div>
                  <ds-badge status="neutral" size="sm">{{ kinds[i.kind].label }}</ds-badge>
                  <span class="pf-todo__age">{{ age(i) }}</span>
                </li>
              }
            </ul>
          } @else { <p class="pf-id">Aucune ligne de ce type parmi les plus anciennes : ouvrez son écran depuis le menu.</p> }
          @if (total() > todo()!.items.length) {
            <p class="pf-id">Les {{ todo()!.items.length }} plus anciennes sur {{ total() }}. Les autres sont dans leurs écrans.</p>
          }
        </ds-card>
      }
    </div>
  `,
})
export class AccueilComponent {
  private readonly api = inject(PlatformApiService);

  readonly kinds = KINDS;
  readonly todo = signal<PlatformTodo | null>(null);
  readonly loading = signal(true);
  readonly kind = signal<TodoKind | ''>('');

  readonly total = computed(() => Object.values(this.todo()?.counts ?? {}).reduce((a, b) => a + b, 0));
  readonly shown = computed(() => (this.todo()?.items ?? []).filter((i) => !this.kind() || i.kind === this.kind()));
  readonly filters = computed<DsSelectOption[]>(() => {
    const counts = this.todo()?.counts ?? {};
    return [
      { value: '', label: `Tout (${this.total()})` },
      ...(Object.keys(KINDS) as TodoKind[]).filter((k) => counts[k]).map((k) => ({ value: k, label: `${KINDS[k].plural} (${counts[k]})` })),
    ];
  });

  constructor() { this.load(); }

  load(): void {
    this.loading.set(true);
    this.api.todo().subscribe({
      next: (t) => { this.todo.set(t); this.loading.set(false); },
      error: () => { this.todo.set(null); this.loading.set(false); },
    });
  }

  info(i: TodoItem): string {
    if (i.kind === 'TRANSFER') return `Facture ${i.reference}, ${mad(i.amountCents ?? 0)}, à payer avant le ${longDate(i.deadline)}`;
    if (i.kind === 'TRIAL_ENDING') {
      return new Date(i.deadline!).getTime() < Date.now()
        ? `Essai terminé le ${longDate(i.deadline)}, sans abonnement`
        : `L’essai se termine le ${longDate(i.deadline)}`;
    }
    return i.detail ?? '';
  }

  age(i: TodoItem): string {
    if (!i.since) return '';
    const days = Math.floor((Date.now() - new Date(i.since).getTime()) / DAY);
    return days < 1 ? 'depuis moins d’un jour' : `depuis ${days} jour${days > 1 ? 's' : ''}`;
  }
}
