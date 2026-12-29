import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsInputComponent, DsSelectComponent,
  DsSkeletonComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsSelectOption } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import {
  IntegrationEventType, IntegrationPlatformApiService, PlatformIntegrationApp, PlatformIntegrationEvent, PlatformIntegrationTester,
} from '../../services/integration-platform-api.service';
import { PROVIDER_NAMES } from '../../utils/integration-view';

/** Ce que dit chaque ligne du journal technique (EX-INT-014). */
export const INTEGRATION_EVENT_LABELS: Readonly<Record<IntegrationEventType, string>> = {
  CONNECTED: 'Reliée',
  INCOMPLETE: 'Reliée, autorisations incomplètes',
  RECONNECT_REQUIRED: 'À reconnecter',
  SYNC_DELAYED: 'Synchronisation en retard',
  RECOVERED: 'Synchronisation revenue',
  DISCONNECTED: 'Déconnectée',
  REVOKE_FAILED: 'Retrait chez l’éditeur en échec',
  PURGED: 'Éléments rattachés effacés',
  EXPIRED: 'Déconnectée après 30 jours',
  MEMBER_LEFT: 'Membre parti',
  LINKER_LEFT: 'Reliée par un membre parti',
  APP_FORBIDDEN: 'Interdite par l’agence',
  SUSPENDED: 'Suspendue par Atlas',
  RESUMED: 'Rouverte par Atlas',
};

const key = (a: { product: string; provider: string }) => `${a.product}/${a.provider}`;

/**
 * Plateforme : les applications que les membres relient (SF-15), pour toutes les agences. L'équipe
 * Atlas suspend une application en cas d'incident (EX-INT-016), la réserve aux testeurs tant que
 * l'éditeur ne l'a pas vérifiée (EX-INT-015, R-INT-10) et lit le journal technique (EX-INT-014).
 */
@Component({
  selector: 'app-plateforme-integrations',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsInputComponent,
    DsSelectComponent, DsSkeletonComponent, PageHeaderComponent,
  ],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Applications" titleAccent="reliées"
        description="Pour toutes les agences. Une application suspendue ne fait plus aucun appel ; à la réouverture, chaque connexion retrouve son état."></ds-page-header>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (failed()) {
        <ds-empty-state title="Les applications n’ont pas pu être lues" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else if (apps().length === 0) {
        <ds-empty-state title="Aucune application" description="Atlas ne sait encore relier aucune application."></ds-empty-state>
      } @else {
        <ds-card [pad]="true" elevation="xs">
          <div class="pf-wrap">
            <table class="pf-table">
              <caption class="sr-only">Applications reliées par les membres</caption>
              <thead>
                <tr><th scope="col">Application</th><th scope="col">État</th><th scope="col">Connexions ouvertes</th><th scope="col">Actions</th></tr>
              </thead>
              <tbody>
                @for (a of apps(); track key(a)) {
                  <tr>
                    <td>
                      <span class="pf-name">{{ a.label }}</span>
                      <span class="pf-id">{{ a.configured ? 'Identifiants présents sur le serveur' : 'Identifiants absents : la connexion n’est pas proposée' }}</span>
                    </td>
                    <td>
                      <span class="pf-row">
                        @if (a.suspended) { <ds-badge status="neutral" size="sm">Suspendue</ds-badge> }
                        @if (a.earlyAccess) { <ds-badge status="info" size="sm">Accès anticipé</ds-badge> }
                        @if (!a.suspended && !a.earlyAccess) { <ds-badge status="success" size="sm">Ouverte</ds-badge> }
                      </span>
                      @if (a.suspended && a.suspendedAt) { <span class="pf-id">Depuis le {{ a.suspendedAt | date: 'dd/MM/yyyy HH:mm' }}</span> }
                    </td>
                    <td>{{ a.activeConnections }}</td>
                    <td>
                      @if (deciding() === key(a)) {
                        <div class="pf-decide">
                          <p>{{ suspendText(a) }}</p>
                          <span class="pf-row">
                            <ds-button variant="marine" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="confirmSuspend(a)">
                              {{ a.suspended ? 'Confirmer la réouverture' : 'Confirmer la suspension' }}</ds-button>
                            <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="deciding.set(null)">Annuler</ds-button>
                          </span>
                        </div>
                      } @else {
                        <span class="pf-row">
                          <ds-button variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="(a.suspended ? 'Rouvrir ' : 'Suspendre ') + a.label"
                            (dsClick)="deciding.set(key(a))">{{ a.suspended ? 'Rouvrir' : 'Suspendre' }}</ds-button>
                          <ds-button variant="ghost" size="sm" [disabled]="busy()"
                            [ariaLabel]="(a.earlyAccess ? 'Ouvrir à tous ' : 'Réserver aux testeurs ') + a.label"
                            (dsClick)="toggleEarlyAccess(a)">{{ a.earlyAccess ? 'Ouvrir à tous' : 'Réserver aux testeurs' }}</ds-button>
                          <ds-button variant="ghost" size="sm" [ariaLabel]="'Testeurs de ' + a.label"
                            (dsClick)="openTesters(a)">Testeurs ({{ a.testers }})</ds-button>
                        </span>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          @if (error()) { <p class="pf-error" role="alert">{{ error() }}</p> }
        </ds-card>

        @if (testersOf(); as a) {
          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" [attr.aria-label]="'Testeurs de ' + a.label">
              <h2>Testeurs de {{ a.label }}</h2>
              <p>Tant que {{ providerName(a) }} n’a pas vérifié Atlas, seules ces adresses peuvent relier l’application.
                {{ a.providerTesters }} adresse{{ a.providerTesters > 1 ? 's' : '' }} sur {{ a.maxTesters }} pour {{ providerName(a) }}, toutes applications comprises.</p>
              <form class="pf-row" (ngSubmit)="addTester(a)" novalidate>
                <ds-input label="Adresse e-mail du testeur" name="testerEmail" type="email" [(ngModel)]="testerEmail"></ds-input>
                <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy()" [disabled]="busy()">Inscrire</ds-button>
              </form>
              @if (testerError()) { <p class="pf-error" role="alert">{{ testerError() }}</p> }
              @if (testers().length === 0) {
                <p>Aucun testeur inscrit.</p>
              } @else {
                <ul class="pf-list">
                  @for (t of testers(); track t.id) {
                    <li class="pf-row"><span>{{ t.email }}</span>
                      <ds-button variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="'Retirer ' + t.email" (dsClick)="removeTester(a, t)">Retirer</ds-button>
                    </li>
                  }
                </ul>
              }
            </section>
          </ds-card>
        }
      }

      <ds-card [pad]="true" elevation="xs">
        <section class="pf-section" aria-label="Journal des connexions">
          <h2>Journal des connexions</h2>
          <p>Connexions, renouvellements refusés, déconnexions et effacements, les plus récents d’abord. Ni jeton, ni compte relié, ni contenu.</p>
          <form class="pro-filters" role="search" aria-label="Filtrer le journal des connexions" (ngSubmit)="searchEvents()">
            <ds-select label="Application" name="eventApp" [options]="appOptions()" [(ngModel)]="eventApp"></ds-select>
            <ds-input label="Identifiant de l’organisation" name="eventOrg" placeholder="ORG-…" [(ngModel)]="eventOrg"></ds-input>
            <ds-button variant="marine" prefixIcon="filter" nativeType="submit">Filtrer</ds-button>
          </form>
          @if (eventsFailed()) {
            <ds-empty-state title="Le journal n’a pas pu être lu" description="Vérifiez la connexion, puis recommencez."
              ctaLabel="Réessayer" (ctaClick)="loadEvents()"></ds-empty-state>
          } @else if (events().length === 0) {
            <p>Aucune ligne ne correspond à ces filtres.</p>
          } @else {
            <div class="pf-wrap">
              <table class="pf-table">
                <caption class="sr-only">Journal des connexions</caption>
                <thead>
                  <tr><th scope="col">Date</th><th scope="col">Organisation</th><th scope="col">Membre</th><th scope="col">Application</th><th scope="col">Événement</th><th scope="col">Détail</th></tr>
                </thead>
                <tbody>
                  @for (e of events(); track e.id) {
                    <tr>
                      <td class="pf-nowrap">{{ e.at | date: 'dd/MM/yyyy HH:mm' }}</td>
                      <td>{{ e.orgId }}</td>
                      <td>{{ e.userId || 'Agence' }}</td>
                      <td>{{ appLabel(e) }}</td>
                      <td>{{ eventLabel(e.type) }}</td>
                      <td>{{ e.detail || '—' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            <nav class="pf-pager" aria-label="Pages du journal des connexions">
              <span>{{ eventsTotal() }} ligne{{ eventsTotal() > 1 ? 's' : '' }}, page {{ eventsPage() + 1 }} sur {{ eventsPages() }}</span>
              <span class="pf-row">
                <ds-button variant="ghost" size="sm" [disabled]="eventsPage() === 0" (dsClick)="goEvents(eventsPage() - 1)">Précédente</ds-button>
                <ds-button variant="ghost" size="sm" [disabled]="eventsPage() + 1 >= eventsPages()" (dsClick)="goEvents(eventsPage() + 1)">Suivante</ds-button>
              </span>
            </nav>
          }
        </section>
      </ds-card>
    </div>
  `,
})
export class IntegrationsPlateformeComponent {
  private readonly api = inject(IntegrationPlatformApiService);
  private readonly toast = inject(DsToastService);

  readonly key = key;
  readonly apps = signal<PlatformIntegrationApp[]>([]);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  /** Application dont la suspension ou la réouverture attend confirmation. */
  readonly deciding = signal<string | null>(null);

  readonly testersKey = signal<string | null>(null);
  readonly testersOf = computed(() => this.apps().find((a) => key(a) === this.testersKey()) ?? null);
  readonly testers = signal<PlatformIntegrationTester[]>([]);
  readonly testerError = signal<string | null>(null);
  testerEmail = '';

  readonly events = signal<PlatformIntegrationEvent[]>([]);
  readonly eventsTotal = signal(0);
  readonly eventsPage = signal(0);
  readonly eventsPages = signal(1);
  readonly eventsFailed = signal(false);
  eventApp = '';
  eventOrg = '';
  readonly appOptions = computed<DsSelectOption[]>(() => [
    { value: '', label: 'Toutes les applications' },
    ...this.apps().map((a) => ({ value: key(a), label: a.label })),
  ]);

  constructor() {
    this.load();
    this.loadEvents();
  }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.api.apps().subscribe({
      next: (list) => { this.apps.set(list); this.loading.set(false); },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
  }

  providerName(a: PlatformIntegrationApp): string { return PROVIDER_NAMES[a.provider] ?? a.provider; }

  suspendText(a: PlatformIntegrationApp): string {
    const n = a.activeConnections;
    const many = n > 1;
    if (a.suspended) {
      if (n === 0) return `${a.label} sera de nouveau proposée aux agences.`;
      return many
        ? `${n} connexions retrouveront leur état d’avant et les synchronisations repartiront.`
        : '1 connexion retrouvera son état d’avant et les synchronisations repartiront.';
    }
    if (n === 0) return `Aucune connexion n’est ouverte. ${a.label} affichera « Momentanément indisponible » aux agences.`;
    return `${many ? `${n} connexions seront mises` : '1 connexion sera mise'} en pause dans toutes les agences : plus aucun appel ne part, rien n’est effacé. Les membres verront « Momentanément indisponible ».`;
  }

  confirmSuspend(a: PlatformIntegrationApp): void {
    const on = !a.suspended;
    this.busy.set(true);
    this.error.set(null);
    this.api.setSuspended(a, on).subscribe({
      next: () => {
        this.busy.set(false);
        this.deciding.set(null);
        this.toast.success(on ? `${a.label} est suspendue.` : `${a.label} est rouverte.`);
        this.load();
        this.loadEvents();
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'La décision n’a pas pu être enregistrée.'));
      },
    });
  }

  toggleEarlyAccess(a: PlatformIntegrationApp): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.setEarlyAccess(a, !a.earlyAccess).subscribe({
      next: (row) => {
        this.busy.set(false);
        this.apps.update((list) => list.map((x) => (key(x) === key(row) ? row : x)));
        this.toast.success(row.earlyAccess ? `${row.label} est réservée aux testeurs.` : `${row.label} est ouverte à tous.`);
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'Le réglage n’a pas pu être enregistré.'));
      },
    });
  }

  openTesters(a: PlatformIntegrationApp): void {
    this.testersKey.set(key(a));
    this.testerEmail = '';
    this.testerError.set(null);
    this.loadTesters(a);
  }

  private loadTesters(a: PlatformIntegrationApp): void {
    this.api.testers(a).subscribe({
      next: (list) => this.testers.set(list),
      error: (err) => this.testerError.set(serverMessage(err, 'Les testeurs n’ont pas pu être lus.')),
    });
  }

  addTester(a: PlatformIntegrationApp): void {
    const email = this.testerEmail.trim();
    if (!email) {
      this.testerError.set('Indiquez l’adresse e-mail du testeur.');
      return;
    }
    this.busy.set(true);
    this.testerError.set(null);
    this.api.addTester(a, email).subscribe({
      next: (t) => {
        this.busy.set(false);
        this.testerEmail = '';
        this.toast.success(`${t.email} est inscrit comme testeur.`);
        this.loadTesters(a);
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.testerError.set(serverMessage(err, 'Le testeur n’a pas pu être inscrit.'));
      },
    });
  }

  removeTester(a: PlatformIntegrationApp, t: PlatformIntegrationTester): void {
    this.busy.set(true);
    this.testerError.set(null);
    this.api.removeTester(a, t.id).subscribe({
      next: () => {
        this.busy.set(false);
        this.testers.update((list) => list.filter((x) => x.id !== t.id));
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.testerError.set(serverMessage(err, 'Le testeur n’a pas pu être retiré.'));
      },
    });
  }

  searchEvents(): void { this.goEvents(0); }

  goEvents(page: number): void {
    this.eventsPage.set(page);
    this.loadEvents();
  }

  loadEvents(): void {
    this.eventsFailed.set(false);
    const [product, provider] = this.eventApp ? this.eventApp.split('/') : ['', ''];
    this.api.events({ product: product.toLowerCase(), provider: provider.toLowerCase(), orgId: this.eventOrg.trim(), page: this.eventsPage() })
      .subscribe({
        next: (p) => {
          this.events.set(p.content);
          this.eventsTotal.set(p.totalElements);
          this.eventsPages.set(Math.max(1, p.totalPages));
        },
        error: () => this.eventsFailed.set(true),
      });
  }

  appLabel(e: PlatformIntegrationEvent): string {
    return this.apps().find((a) => key(a) === key(e))?.label ?? `${e.product} ${e.provider}`;
  }

  eventLabel(type: IntegrationEventType): string { return INTEGRATION_EVENT_LABELS[type] ?? type; }
}
