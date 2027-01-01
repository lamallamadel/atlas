import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router } from '@angular/router';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsDialogService,
  DsEmptyStateComponent,
  DsSkeletonComponent,
  DsToastService,
} from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import {
  LISTING_ALERT_KIND_LABELS,
  LISTING_ALERT_SEVERITY,
  ListingAlert,
  ListingAlertApiService,
  listingAlertText,
} from '../services/listing-alert-api.service';
import { serverMessage } from './annonce-publication-panel.component';
import { ListingAlertIgnoreDialogComponent } from './listing-alert-ignore-dialog.component';

/** Où mène le bouton qui corrige : la page de modification, l'onglet des photos, l'autre annonce. */
interface AlertFix {
  label: string;
  /** Le bouton mène à une modification : arrêté quand l'agence est en lecture seule. */
  write?: boolean;
  link?: (string | number)[];
  tab?: string;
}

/**
 * Onglet « Alertes » de la fiche d'annonce (SF-33, lot 3) : ce que le contrôle a relevé sur l'annonce
 * publiée. Une alerte se corrige dans l'annonce, ou s'ignore avec un motif ; elle ne change jamais
 * l'annonce d'elle-même et se referme seule au contrôle qui suit la correction.
 */
@Component({
  selector: 'app-annonce-listing-alerts-panel',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (loading()) {
      <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%" height="16px"></ds-skeleton></ds-card>
    } @else if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <p class="la-note" role="alert">Les alertes n’ont pas pu être chargées.</p>
        <ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button>
      </ds-card>
    } @else if (!readable()) {
      <ds-card [pad]="true" elevation="xs">
        <p class="la-note">Les alertes de cette annonce sont visibles par son agent, un manager ou l’administrateur.</p>
      </ds-card>
    } @else {
      @if (!running()) {
        <p class="la-note la-note--off"><strong>L’agent de diffusion est éteint pour votre agence.</strong> Les annonces ne sont plus contrôlées ; les alertes déjà relevées restent lisibles.</p>
      }
      @if (open().length) {
        <ds-card [pad]="true" elevation="xs">
          <section aria-labelledby="la-open">
            <h2 class="la-title" id="la-open">Alertes à traiter</h2>
            <ul class="la-list">
              @for (a of open(); track a.id) {
                <li class="la-item">
                  <div class="la-item__top">
                    <ds-badge [status]="severity(a).status" size="sm">{{ severity(a).label }}</ds-badge>
                    <span class="la-kind">{{ kindLabel(a) }}</span>
                    <span class="la-muted">Relevée le {{ a.detectedAt | date: 'dd/MM/yyyy' }}</span>
                  </div>
                  <p class="la-text"><strong>{{ text(a).title }}</strong> {{ text(a).body }}</p>
                  <div class="la-actions">
                    @if (fix(a); as f) {
                      @if (f.write) {
                        <ds-button appWriteAction variant="marine" size="sm" (dsClick)="go(f)">{{ f.label }}</ds-button>
                      } @else {
                        <ds-button variant="marine" size="sm" (dsClick)="go(f)">{{ f.label }}</ds-button>
                      }
                    }
                    <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()"
                      [ariaLabel]="'Ignorer l’alerte : ' + kindLabel(a)" (dsClick)="ignore(a)">Ignorer</ds-button>
                  </div>
                </li>
              }
            </ul>
          </section>
        </ds-card>
        <p class="la-muted la-foot">Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même. Une alerte corrigée se referme au contrôle suivant.</p>
      } @else if (running()) {
        <ds-card [pad]="true" elevation="xs">
          @if (ignored().length) {
            <ds-empty-state icon="check" title="Aucune alerte à traiter" [compact]="true"
              description="Les alertes ignorées restent ci-dessous, avec leur motif."></ds-empty-state>
          } @else {
            <ds-empty-state icon="check" title="Aucune alerte de diffusion" [compact]="true"
              description="Le contrôle n’a rien relevé sur cette annonce : photos, prix, champs des flux et doublons."></ds-empty-state>
          }
        </ds-card>
      }
      @if (ignored().length) {
        <ds-card [pad]="true" elevation="xs">
          <section aria-labelledby="la-ignored">
            <h2 class="la-title" id="la-ignored">Alertes ignorées</h2>
            <ul class="la-list">
              @for (a of ignored(); track a.id) {
                <li class="la-item la-item--closed">
                  <div class="la-item__top">
                    <span class="la-kind">{{ kindLabel(a) }}</span>
                    <span class="la-muted">
                      Ignorée@if (a.closedByName) { par {{ a.closedByName }} }@if (a.closedAt) { le {{ a.closedAt | date: 'dd/MM/yyyy' }} }
                    </span>
                  </div>
                  <p class="la-text">{{ text(a).title }}</p>
                  <p class="la-muted">Motif : {{ a.ignoreReason }}</p>
                </li>
              }
            </ul>
          </section>
        </ds-card>
      }
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .la-title { font-size: var(--ds-text-base); font-weight: 600; margin: 0 0 var(--ds-space-3); }
    .la-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .la-item { padding: var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); font-size: var(--ds-text-sm); }
    .la-item__top { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); }
    .la-kind { font-weight: 600; color: var(--ds-text); }
    .la-text { margin: var(--ds-space-2) 0 0; color: var(--ds-text); }
    .la-muted { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .la-item--closed .la-muted { margin-top: var(--ds-space-1); }
    .la-item--closed .la-item__top .la-muted { margin-top: 0; }
    .la-foot { font-size: var(--ds-text-sm); }
    .la-note { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .la-note--off { padding: var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .la-note strong { color: var(--ds-text); }
    .la-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); margin-top: var(--ds-space-3); }
  `],
})
export class AnnonceListingAlertsPanelComponent implements OnInit {
  readonly annonceId = input.required<number>();
  /** Le nombre d'alertes ouvertes a changé : la fiche met à jour le chiffre de l'onglet. */
  readonly changed = output<void>();
  /** « Ajouter des photos » ouvre l'onglet des photos de la fiche. */
  readonly openTab = output<string>();

  private readonly api = inject(ListingAlertApiService);
  private readonly dialog = inject(DsDialogService);
  private readonly toast = inject(DsToastService);
  private readonly router = inject(Router);

  readonly alerts = signal<ListingAlert[]>([]);
  readonly running = signal(true);
  readonly readable = signal(true);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly busy = signal(false);

  readonly open = computed(() => this.alerts().filter(a => a.status === 'OPEN'));
  readonly ignored = computed(() => this.alerts().filter(a => a.status === 'IGNORED'));

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.list({ annonceId: this.annonceId(), status: 'ALL' }).subscribe({
      next: view => {
        this.alerts.set(view.alerts ?? []);
        this.running.set(view.running);
        this.readable.set(view.readable);
        this.loading.set(false);
      },
      error: () => { this.loading.set(false); this.failed.set(true); },
    });
  }

  ignore(alert: ListingAlert): void {
    this.dialog.open<string>(ListingAlertIgnoreDialogComponent, { data: { title: this.text(alert).title }, width: '520px' })
      .closed.subscribe(reason => {
        if (!reason) return;
        this.busy.set(true);
        this.api.ignore(alert.id, reason).subscribe({
          next: () => {
            this.busy.set(false);
            this.toast.success('Alerte ignorée. Le motif est gardé.');
            this.load();
            this.changed.emit();
          },
          error: err => {
            this.busy.set(false);
            this.toast.error(serverMessage(err, 'L’alerte n’a pas pu être ignorée.'));
            this.load();
          },
        });
      });
  }

  kindLabel(a: ListingAlert): string {
    return LISTING_ALERT_KIND_LABELS[a.kind] ?? a.kind;
  }

  severity(a: ListingAlert): { label: string; status: 'error' | 'warning' | 'info' } {
    return LISTING_ALERT_SEVERITY[a.severity] ?? LISTING_ALERT_SEVERITY.MEDIUM;
  }

  text(a: ListingAlert): { title: string; body: string } {
    return listingAlertText(a);
  }

  go(fix: AlertFix): void {
    if (fix.link) this.router.navigate(fix.link);
    else if (fix.tab) this.openTab.emit(fix.tab);
  }

  fix(a: ListingAlert): AlertFix | null {
    const edit = ['/pro/annonces', a.annonceId, 'edit'];
    switch (a.kind) {
      case 'PRICE_OUTLIER': return { label: 'Corriger le prix', link: edit, write: true };
      case 'MISSING_FIELD': return { label: 'Corriger', link: edit, write: true };
      case 'PHOTOS': return { label: 'Ajouter des photos', tab: 'photos', write: true };
      case 'DUPLICATE': return a.detail?.annonceId ? { label: 'Comparer', link: ['/pro/annonces', a.detail.annonceId] } : null;
      default: return null;
    }
  }
}
