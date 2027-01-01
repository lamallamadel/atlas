import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { AsyncPipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsDialogService, DsEmptyStateComponent, DsIconComponent, DsSkeletonComponent,
  DsToastService,
} from '../../design-system';
import { ListingAlertIgnoreDialogComponent } from '../../components/listing-alert-ignore-dialog.component';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { MemberNamePipe } from '../../pipes/member-name.pipe';
import {
  LISTING_ALERT_KIND_LABELS, LISTING_ALERT_SEVERITY, LISTING_PORTAL_LABELS, ListingAlert, ListingAlertAction, ListingAlertApiService,
  ListingAlertSeverity, ListingAlertView, ListingFeedRead, listingAlertAction, listingAlertDate, listingAlertText,
} from '../../services/listing-alert-api.service';
import { ListingAlertUnpublishService } from '../../services/listing-alert-unpublish.service';

const SEVERITIES: ListingAlertSeverity[] = ['HIGH', 'MEDIUM', 'LOW'];

/**
 * Alertes de diffusion de l'agence, dans « Mes annonces » (SF-33, lot 3, UC-AGT6) : la dernière
 * lecture de chaque flux, puis les alertes à traiter, les plus graves d'abord. Un agent y trouve
 * celles de ses annonces ; le manager et l'administrateur, celles de toute l'agence, avec les flux.
 *
 * D'un portail, l'écran ne dit que la date à laquelle il a lu le flux (EX-AGT-105). Aucune alerte
 * ne change une annonce : corriger, dépublier et ignorer demandent chacun un clic (EX-AGT-103).
 */
@Component({
  selector: 'app-listing-alerts-list',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    AsyncPipe, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsSkeletonComponent,
    MemberNamePipe, WriteActionDirective,
  ],
  template: `
    @if (failed()) {
      <div class="pro-failed" role="alert">
        <p>Les alertes de diffusion n’ont pas pu être chargées.</p>
        <ds-button variant="ghost" size="sm" (dsClick)="reload.emit()">Réessayer</ds-button>
      </div>
    } @else if (view(); as v) {
      @if (!v.running) {
        <div class="al-note" role="status">
          <p><strong>L’agent de diffusion est éteint pour votre agence.</strong> Les annonces ne sont plus contrôlées et les flux ne sont plus surveillés.</p>
          @if (admin()) { <a class="al-link" routerLink="/pro/agents-ia">Ouvrir Agents IA</a> }
        </div>
      } @else if (v.feeds?.length) {
        <ds-card [pad]="true" elevation="xs">
          <section aria-labelledby="al-feeds">
            <h2 class="al-title" id="al-feeds">Dernière lecture des flux</h2>
            <dl class="al-feeds">
              @for (f of v.feeds; track f.portal) {
                <div>
                  <dt>{{ portal(f) }}</dt>
                  <dd>
                    <span>{{ read(f) }}</span>
                    @if (f.stale) { <ds-badge status="error" size="sm">Plus de 48 heures</ds-badge> }
                  </dd>
                </div>
              }
            </dl>
            <p class="pro-muted al-feeds__note">Atlas sait quand un portail a lu votre flux, rien de plus : ce que le portail en a fait se vérifie sur le portail.</p>
          </section>
        </ds-card>
      }

      @if (!direction()) {
        <p class="pro-muted">Vous voyez les alertes de vos annonces. Le manager et l’administrateur voient celles de toute l’agence.</p>
      }

      @if (v.alerts.length) {
        <ds-card [pad]="false" elevation="xs">
          <section aria-label="Alertes de diffusion">
            @for (g of groups(); track g.severity) {
              <div class="al-sev">
                <ds-badge [status]="g.status" size="sm">{{ g.label }}</ds-badge>
                <span class="pro-muted">{{ g.alerts.length }} {{ g.alerts.length > 1 ? 'alertes' : 'alerte' }}</span>
              </div>
              <ul class="al-list" [attr.aria-label]="'Alertes : ' + g.label">
                @for (a of g.alerts; track a.id) {
                  <li class="al-item">
                    <ds-icon class="al-item__icon" [class.al-item__icon--low]="a.severity === 'LOW'" [name]="a.severity === 'LOW' ? 'info' : 'alert-circle'" [size]="16" aria-hidden="true"></ds-icon>
                    <div class="al-item__main">
                      <p class="al-item__text">{{ text(a).title }}</p>
                      <p class="pro-muted">
                        @if (a.annonceId !== null && a.annonceId !== undefined) {
                          <a class="al-link" [routerLink]="['/pro/annonces', a.annonceId]" [queryParams]="{ onglet: 'alertes' }">{{ a.annonceTitle || 'Annonce' }}</a>
                          · n° {{ a.annonceId }}
                          @if (direction() && a.annonceCreatedBy) { · {{ a.annonceCreatedBy | memberName | async }} }
                        } @else {
                          Flux {{ portalOf(a) }} · Toutes les annonces
                        }
                        · {{ kind(a) }}
                      </p>
                      @if (text(a).body) { <p class="pro-muted">{{ text(a).body }}</p> }
                    </div>
                    <div class="al-item__actions">
                      @if (action(a); as f) {
                        @if (f.write) {
                          <ds-button appWriteAction variant="marine" size="sm" [disabled]="busy()" [ariaLabel]="f.label + ' : ' + subject(a)" (dsClick)="go(a, f)">{{ f.label }}</ds-button>
                        } @else {
                          <ds-button variant="marine" size="sm" [disabled]="busy()" [ariaLabel]="f.label + ' : ' + subject(a)" (dsClick)="go(a, f)">{{ f.label }}</ds-button>
                        }
                      }
                      <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="'Ignorer l’alerte : ' + subject(a)" (dsClick)="ignore(a)">Ignorer</ds-button>
                    </div>
                  </li>
                }
              </ul>
            }
          </section>
        </ds-card>
        <p class="pro-muted">Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même : chaque action demande votre clic.</p>
      } @else if (v.running) {
        <ds-card [pad]="true" elevation="xs">
          <ds-empty-state icon="check" title="Aucune alerte de diffusion" [description]="emptyText()"></ds-empty-state>
        </ds-card>
      }
    } @else {
      <div aria-busy="true" aria-label="Chargement des alertes de diffusion">
        <ds-skeleton variant="rect" width="100%" height="280px" [animate]="true"></ds-skeleton>
      </div>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .al-title { margin: 0 0 var(--ds-space-3); font-size: var(--ds-text-base); font-weight: 600; color: var(--ds-text); }
    .al-feeds { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 240px), 1fr)); gap: var(--ds-space-3) var(--ds-space-6); margin: 0; }
    .al-feeds div { display: flex; flex-direction: column; gap: 2px; }
    .al-feeds dt { font-size: 13px; color: var(--ds-text-muted); }
    .al-feeds dd { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin: 0; font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .pro-muted.al-feeds__note { margin: var(--ds-space-3) 0 0; }
    .al-note { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-4); padding: var(--ds-space-3) var(--ds-space-4); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .al-note p { flex: 1 1 240px; margin: 0; }
    .al-link { display: inline; min-width: 0 !important; min-height: 0 !important; padding: 0; color: var(--ds-text); font-weight: 600; text-decoration: underline; text-underline-offset: 2px; }
    .al-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; border-radius: var(--ds-radius-sm); }
    .al-sev { display: flex; align-items: center; gap: var(--ds-space-3); padding: var(--ds-space-3) var(--ds-space-4); border-bottom: 1px solid var(--ds-divider); background: var(--ds-surface-offset); font-size: 13px; }
    .al-list { list-style: none; margin: 0; padding: 0; }
    .al-item { display: flex; flex-wrap: wrap; align-items: flex-start; gap: var(--ds-space-3); padding: var(--ds-space-4); border-bottom: 1px solid var(--ds-divider); font-size: 14px; }
    section > .al-list:last-child .al-item:last-child { border-bottom: 0; }
    .al-item__icon { flex: none; margin-top: 2px; color: var(--ds-error); }
    .al-item__icon--low { color: var(--ds-text-muted); }
    .al-item__main { flex: 1 1 260px; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
    .al-item__main p { margin: 0; overflow-wrap: anywhere; }
    .al-item__text { font-weight: 600; color: var(--ds-text); }
    .al-item__actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .pro-muted { margin: 0; }
  `],
})
export class ListingAlertsListComponent {
  /** `null` : en cours de chargement. */
  readonly view = input<ListingAlertView | null>(null);
  readonly failed = input(false);
  /** Manager ou administrateur : il voit toute l'agence, l'agent de chaque annonce et les flux. */
  readonly direction = input(false);
  /** L'administrateur règle l'agent IA : lui seul reçoit le lien vers Agents IA. */
  readonly admin = input(false);
  /** Une alerte a été ignorée, ou une annonce dépubliée : la liste est à relire. */
  readonly changed = output<void>();
  readonly reload = output<void>();

  private readonly api = inject(ListingAlertApiService);
  private readonly unpublisher = inject(ListingAlertUnpublishService);
  private readonly dialog = inject(DsDialogService);
  private readonly toast = inject(DsToastService);
  private readonly router = inject(Router);

  readonly busy = signal(false);

  readonly groups = computed(() => {
    const alerts = this.view()?.alerts ?? [];
    return SEVERITIES
      .map(severity => ({ severity, ...LISTING_ALERT_SEVERITY[severity], alerts: alerts.filter(a => a.severity === severity) }))
      .filter(g => g.alerts.length);
  });

  /** Dit seulement ce qui est su : rien sur les flux tant qu'un portail n'a pas lu le sien à temps. */
  readonly emptyText = computed(() => {
    const feeds = this.view()?.feeds ?? [];
    const base = this.direction()
      ? 'Le contrôle n’a rien relevé sur les annonces publiées de l’agence.'
      : 'Le contrôle n’a rien relevé sur vos annonces publiées.';
    if (!feeds.length || feeds.some(f => f.stale || !f.lastFetchedAt)) return base;
    const names = feeds.map(f => this.portal(f));
    return `${base} ${names.length > 1 ? `${names.slice(0, -1).join(', ')} et ${names[names.length - 1]} ont lu leur flux` : `${names[0]} a lu son flux`} depuis moins de 48 heures.`;
  });

  portal(f: ListingFeedRead): string {
    return LISTING_PORTAL_LABELS[f.portal] ?? f.portal;
  }

  portalOf(a: ListingAlert): string {
    const p = a.portal ?? a.detail?.portal;
    return p ? LISTING_PORTAL_LABELS[p] ?? p : '';
  }

  read(f: ListingFeedRead): string {
    return listingAlertDate(f.lastFetchedAt) || 'Pas encore lu';
  }

  kind(a: ListingAlert): string {
    return LISTING_ALERT_KIND_LABELS[a.kind] ?? a.kind;
  }

  text(a: ListingAlert): { title: string; body: string } {
    return listingAlertText(a);
  }

  /** Ce sur quoi porte l'alerte, pour le nom accessible de ses boutons. */
  subject(a: ListingAlert): string {
    return a.annonceId == null ? `flux ${this.portalOf(a)}` : `${a.annonceTitle || 'annonce'} (n° ${a.annonceId})`;
  }

  action(a: ListingAlert): ListingAlertAction | null {
    return listingAlertAction(a);
  }

  go(alert: ListingAlert, action: ListingAlertAction): void {
    if (action.unpublish) {
      this.busy.set(true);
      this.unpublisher.unpublish(alert).subscribe(done => {
        this.busy.set(false);
        if (done) this.changed.emit();
      });
    } else if (action.link) this.router.navigate(action.link);
    else if (action.tab && alert.annonceId != null) this.router.navigate(['/pro/annonces', alert.annonceId], { queryParams: { onglet: action.tab } });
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
            this.changed.emit();
          },
          error: err => {
            this.busy.set(false);
            this.toast.error(serverMessage(err, 'L’alerte n’a pas pu être ignorée.'));
            this.changed.emit();
          },
        });
      });
  }
}
