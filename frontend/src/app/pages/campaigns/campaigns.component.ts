import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, debounceTime } from 'rxjs';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService, FilterBarComponent, PageHeaderComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { Campaign, PeopleApiService } from '../../services/people-api.service';
import { campaignDates, campaignState } from '../../utils/people-view';

/** Campagnes de l'agence et ce que leurs leads sont devenus. */
@Component({
  selector: 'app-campaigns',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Immobilier" titleBefore="Vos" titleAccent="campagnes" description="D’où viennent vos leads, et ce qu’ils sont devenus.">
        @if (canEdit && !creating()) { <ds-button slot="actions" appWriteAction variant="marine" (dsClick)="creating.set(true)">Nouvelle campagne</ds-button> }
      </ds-page-header>
      @if (creating()) {
        <ds-card [pad]="true">
          <form class="cp-form" aria-label="Nouvelle campagne" (ngSubmit)="create()">
            <label class="ds-field"><span class="ds-field__label">Nom</span><input class="ds-field__input" name="name" maxlength="255" required [(ngModel)]="form.name" /></label>
            <label class="ds-field"><span class="ds-field__label">Début (facultatif)</span><input class="ds-field__input" name="startsOn" type="date" [(ngModel)]="form.startsOn" /></label>
            <label class="ds-field"><span class="ds-field__label">Fin (facultatif)</span><input class="ds-field__input" name="endsOn" type="date" [(ngModel)]="form.endsOn" /></label>
            <div class="cp-actions">
              <ds-button variant="ghost" size="sm" (dsClick)="creating.set(false)">Annuler</ds-button>
              <ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() || !form.name.trim()" (dsClick)="create()">Créer la campagne</ds-button>
            </div>
          </form>
        </ds-card>
      }
      <ds-filter-bar label="des campagnes" [searchValue]="q()" searchPlaceholder="Nom de la campagne" (searchChange)="typed.next($event)"></ds-filter-bar>
      @if (failed()) {
        <div class="pro-failed" role="alert"><p>La liste n’a pas pu être chargée.</p><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
      } @else if (loading()) {
        <ds-skeleton variant="rect" height="160px"></ds-skeleton>
      } @else if (!campaigns().length) {
        <p class="pro-muted">{{ q() ? 'Aucun résultat pour cette recherche.' : 'Aucune campagne pour l’instant.' }}</p>
      } @else {
        <div class="cp-table-wrap" tabindex="0" role="region" aria-label="Campagnes">
          <table class="ds-table-stack cp-table">
            <thead><tr><th scope="col">Campagne</th><th scope="col">Période</th><th scope="col" class="cp-num">Leads</th><th scope="col" class="cp-num">Qualifiés</th><th scope="col" class="cp-num">Gagnés</th><th scope="col">Leads gagnés</th><th scope="col">État</th></tr></thead>
            <tbody>
              @for (c of campaigns(); track c.id) {
                <tr class="cp-row">
                  <th scope="row"><a [routerLink]="['/pro/campagnes', c.id]">{{ c.name }}</a></th>
                  <td data-label="Période" class="cp-muted">{{ dates(c) || '—' }}</td>
                  <td data-label="Leads" class="cp-num cp-strong">{{ c.leads }}</td>
                  <td data-label="Qualifiés" class="cp-num">{{ c.qualified }}</td>
                  <td data-label="Gagnés" class="cp-num">{{ c.won }}</td>
                  <td data-label="Leads gagnés">
                    <span class="cp-rate">
                      <span class="cp-bar" aria-hidden="true"><span class="cp-bar__q" [style.width.%]="share(c.qualified, c.leads)"></span><span class="cp-bar__w" [style.width.%]="share(c.won, c.leads)"></span></span>
                      <span class="cp-strong">{{ c.leads ? share(c.won, c.leads) + ' %' : '—' }}</span>
                    </span>
                  </td>
                  <td data-label="État">@if (state(c); as st) { <ds-badge [status]="st.badge" size="sm">{{ st.label }}</ds-badge> }</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <p class="cp-legend"><span class="cp-key cp-key--q" aria-hidden="true"></span>qualifiés <span class="cp-key cp-key--w" aria-hidden="true"></span>gagnés, sur les leads de la campagne</p>
        @if (pages() > 1) {
          <nav class="pro-pages" aria-label="Pages">
            <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="go({ page: page() - 1 || null })">Précédent</ds-button>
            <span>Page {{ page() + 1 }} sur {{ pages() }}</span>
            <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= pages()" (dsClick)="go({ page: page() + 1 })">Suivant</ds-button>
          </nav>
        }
      }
    </div>
  `,
  styles: [`
    .cp-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-3); }
    .cp-actions { grid-column: 1 / -1; display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .cp-table-wrap { overflow-x: auto; background: var(--ds-surface); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg); box-shadow: var(--ds-shadow-xs); }
    .cp-table-wrap:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .cp-table { width: 100%; min-width: 760px; border-collapse: separate; border-spacing: 0; font-size: 13.5px; color: var(--ds-text); }
    .cp-table thead th { padding: 10px 14px; font-size: 11.5px; font-weight: 600; letter-spacing: 0.5px; text-transform: uppercase; color: var(--ds-text-muted); text-align: left; white-space: nowrap; border-bottom: 1px solid var(--ds-divider); }
    .cp-table tbody th, .cp-table td { padding: 12px 14px; text-align: left; vertical-align: middle; border-bottom: 1px solid var(--ds-divider); }
    .cp-table tbody th { font-weight: 600; overflow-wrap: anywhere; }
    .cp-table tbody tr:last-child th, .cp-table tbody tr:last-child td { border-bottom: 0; }
    .cp-table tbody tr:hover th, .cp-table tbody tr:hover td { background: var(--ds-surface-2); }
    .cp-table a { color: var(--ds-text); text-decoration: none; }
    .cp-table a:hover { color: var(--ds-marine); text-decoration: underline; }
    .cp-table .cp-num { text-align: right; font-variant-numeric: tabular-nums; }
    .cp-muted { color: var(--ds-text-muted); }
    .cp-strong { font-weight: 600; }
    .cp-rate { display: inline-flex; align-items: center; gap: var(--ds-space-3); }
    .cp-bar { position: relative; display: block; width: 120px; height: 8px; border-radius: var(--ds-radius-pill); overflow: hidden; background: var(--ds-surface-offset); }
    .cp-bar__q, .cp-bar__w { position: absolute; top: 0; bottom: 0; left: 0; }
    .cp-bar__q { background: var(--ds-marine); }
    .cp-bar__w { background: var(--ds-primary); }
    .cp-legend { margin: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); font-size: 12.5px; color: var(--ds-text-muted); }
    .cp-key { width: 10px; height: 10px; border-radius: 2px; }
    .cp-key--q { background: var(--ds-marine); }
    .cp-key--w { background: var(--ds-primary); margin-left: var(--ds-space-2); }
  `],
})
export class CampaignsComponent {
  private readonly api = inject(PeopleApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly toasts = inject(DsToastService);
  readonly canEdit = isManagerOrAdmin(inject(AuthService));
  readonly campaigns = signal<Campaign[]>([]);
  readonly q = signal('');
  readonly page = signal(0);
  readonly pages = signal(0);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly creating = signal(false);
  readonly busy = signal(false);
  readonly typed = new Subject<string>();
  readonly dates = campaignDates;
  form = { name: '', startsOn: '', endsOn: '' };
  private request = 0;
  private readonly today = new Date().toLocaleDateString('sv-SE');

  state(c: Campaign) { return campaignState(c, this.today); }

  /** Part d'un total, en pour cent arrondi. */
  share(part: number, total: number): number { return total ? Math.round((part / total) * 100) : 0; }

  constructor() {
    const destroyed = inject(DestroyRef);
    this.typed.pipe(debounceTime(300), takeUntilDestroyed(destroyed)).subscribe((q) => this.go({ q: q.trim() || null, page: null }));
    this.route.queryParamMap.pipe(takeUntilDestroyed(destroyed)).subscribe((p) => {
      this.q.set(p.get('q') ?? '');
      this.page.set(Math.max(0, Number(p.get('page')) || 0));
      this.load();
    });
  }

  go(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' });
  }

  load(): void {
    const mine = ++this.request;
    this.loading.set(true);
    this.failed.set(false);
    this.api.campaigns(this.q(), this.page()).subscribe({
      next: (r) => {
        if (mine !== this.request) return;
        this.campaigns.set(r.content);
        this.pages.set(r.totalPages);
        this.loading.set(false);
      },
      error: () => { if (mine === this.request) { this.loading.set(false); this.failed.set(true); } },
    });
  }

  create(): void {
    if (this.busy() || !this.form.name.trim()) return;
    this.busy.set(true);
    this.api.saveCampaign(null, { name: this.form.name, startsOn: this.form.startsOn || null, endsOn: this.form.endsOn || null }).subscribe({
      next: (c) => { this.busy.set(false); this.toasts.success('Campagne créée'); void this.router.navigate(['/pro/campagnes', c.id]); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'La campagne n’a pas pu être créée.')); },
    });
  }
}
