import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, debounceTime } from 'rxjs';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService, FilterBarComponent, PageHeaderComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { Campaign, PeopleApiService } from '../../services/people-api.service';
import { campaignDates, campaignFigures } from '../../utils/people-view';

/** Campagnes de l'agence et ce que leurs leads sont devenus. */
@Component({
  selector: 'app-campaigns',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsCardComponent, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent, WriteActionDirective],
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
        <ds-card [pad]="true">
          <ul class="cp-list" aria-label="Campagnes">
            @for (c of campaigns(); track c.id) {
              <li><span><a [routerLink]="['/pro/campagnes', c.id]">{{ c.name }}</a><span class="pro-muted"> {{ dates(c) }}</span></span><span class="pro-muted">{{ figures(c) }}</span></li>
            }
          </ul>
        </ds-card>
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
    .cp-list { list-style: none; margin: 0; padding: 0; }
    .cp-list li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--ds-space-1) var(--ds-space-4); padding: var(--ds-space-3) 0; overflow-wrap: anywhere; }
    .cp-list li + li { border-top: 1px solid var(--ds-divider); }
    .cp-list a { font-weight: 600; }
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
  readonly figures = campaignFigures;
  form = { name: '', startsOn: '', endsOn: '' };
  private request = 0;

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
