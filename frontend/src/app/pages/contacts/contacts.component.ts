import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, debounceTime } from 'rxjs';
import { DsBadgeComponent, DsButtonComponent, DsFilterOption, DsRadioGroupComponent, DsDialogService, DsRadioOption, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent } from '../../design-system';
import { Company, Contact, Customer, DealKind, DealState, Lead, Opportunity, PeopleApiService, PeoplePage, UnreadablePhones } from '../../services/people-api.service';
import { AuthService } from '../../services/auth.service';
import { ListingImportDialogComponent } from '../../components/listing-import-dialog.component';
import { RecentImportsDialogComponent } from '../../components/recent-imports-dialog.component';
import { isManagerOrAdmin } from '../../services/agency-role';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { ListingImportResult } from '../../services/listing-import-api.service';
import { dossierOriginLabel } from '../../utils/lead-source';
import { statusLabel } from '../../utils/activity-view';
import { ACCOUNT_KIND, ACCOUNT_STATUS, CUSTOMER_ROLE, DEAL_KIND, contactName, initials, statusBadge } from '../../utils/people-view';

type Tab = 'leads' | 'opportunites' | 'contacts' | 'clients' | 'societes';

const TABS: Tab[] = ['leads', 'opportunites', 'contacts', 'clients', 'societes'];
const NOUN: Record<Tab, string> = { leads: 'lead', opportunites: 'opportunité', contacts: 'contact', clients: 'client', societes: 'société' };

const STATES: Record<string, DealState> = { ouvertes: 'OPEN', gagnees: 'WON', perdues: 'LOST' };
const KINDS: Record<string, DealKind> = { achat: 'PURCHASE', location: 'RENTAL', mandat: 'MANDATE' };

/**
 * Leads (pas encore qualifiés), opportunités (affaires à conclure), contacts (personnes connues de l'agence) et clients (ceux pour qui elle gère au moins un compte).
 * L'onglet, les filtres, la recherche et la page sont dans l'adresse.
 */
@Component({
  selector: 'app-contacts',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsRadioGroupComponent, DsBadgeComponent, DsButtonComponent, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Immobilier" titleBefore="Vos" titleAccent="contacts" [count]="count()"
        description="Les leads à qualifier, les affaires en cours, les personnes de vos dossiers et les clients pour qui l’agence a conclu une affaire.">
        <ng-container slot="actions">
          @if (canImport && importKind()) {
            <ds-button appWriteAction variant="ghost" size="md" prefixIcon="upload" (dsClick)="openImport()">{{ importLabel() }}</ds-button>
            <ds-button variant="ghost" size="md" (dsClick)="openRecentImports()">Imports récents</ds-button>
          }
          @if (tab() === 'contacts') {
            <a class="ct-app-import" routerLink="/pro/contacts/import">Depuis Google ou Outlook</a>
          }
        </ng-container>
      </ds-page-header>
      <ds-filter-bar label="des contacts" [filters]="tabs" [activeFilter]="tab()" [searchValue]="q()"
        [searchPlaceholder]="tab() === 'societes' ? 'Nom ou ICE' : tab() === 'clients' ? 'Nom du client' : tab() === 'opportunites' ? 'Nom ou téléphone' : 'Nom, téléphone ou e-mail'"
        (filterChange)="go({ onglet: $event === 'contacts' ? null : $event, q: null, page: null, etat: null, type: null, vue: null })" (searchChange)="typed.next($event)"></ds-filter-bar>
      @if (tab() === 'contacts' && unreadable()?.total) {
        <details class="ct-unreadable" data-testid="ct-unreadable">
          <summary>{{ unreadable()!.total }} numéro{{ unreadable()!.total > 1 ? 's' : '' }} qu’Atlas ne sait pas lire, gardé{{ unreadable()!.total > 1 ? 's' : '' }} tel{{ unreadable()!.total > 1 ? 's' : '' }} quel{{ unreadable()!.total > 1 ? 's' : '' }} : à corriger</summary>
          <p class="ct-muted">Un numéro marocain s’écrit 06…, 07… ou 05… ; un numéro étranger commence par « + » ou « 00 » et l’indicatif du pays.</p>
          <ul>
            @for (u of unreadable()!.items; track $index) {
              <li>
                @if (u.contactId) { <a [routerLink]="['/pro/contacts', u.contactId]">{{ u.name || 'Sans nom' }}</a> }
                @else { <a [routerLink]="['/pro/dossiers', u.dossierId]">{{ u.name || 'Sans nom' }} (dossier n° {{ u.dossierId }})</a> }
                : <span class="ct-nowrap">{{ u.phone }}</span>
              </li>
            }
          </ul>
          @if (unreadable()!.total > unreadable()!.items.length) {
            <p class="ct-muted">Les {{ unreadable()!.items.length }} premiers sont listés.</p>
          }
        </details>
      }
      @if (tab() === 'contacts') {
        <div class="ct-filters">
          <ds-radio-group label="Contacts" [options]="views" [inline]="true" [ngModel]="archived() ? 'archives' : 'actifs'" (ngModelChange)="go({ vue: $event === 'archives' ? 'archives' : null, page: null })" name="ct-view"></ds-radio-group>
        </div>
      }
      @if (tab() === 'opportunites') {
        <div class="ct-filters">
          <ds-radio-group label="État" [options]="states" [inline]="true" [ngModel]="state()" (ngModelChange)="go({ etat: $event === 'ouvertes' ? null : $event, page: null })" name="ct-state"></ds-radio-group>
          <ds-radio-group label="Type" [options]="kinds" [inline]="true" [ngModel]="kind()" (ngModelChange)="go({ type: $event || null, page: null })" name="ct-kind"></ds-radio-group>
        </div>
      }
      @if (failed()) {
        <div class="pro-failed" role="alert"><p>La liste n’a pas pu être chargée.</p><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
      } @else if (loading()) {
        <ds-skeleton variant="rect" height="160px"></ds-skeleton>
      } @else if (!total()) {
        <p class="pro-muted">{{ q() ? 'Aucun résultat pour cette recherche.' : tab() === 'societes' ? 'Aucune société pour l’instant : ajoutez-en une depuis la fiche d’un contact.' : tab() === 'opportunites' ? 'Aucune opportunité ici : une opportunité apparaît quand un lead est qualifié ou qu’un mandat avance.' : tab() === 'leads' ? 'Aucun lead à qualifier.' : tab() === 'clients' ? 'Aucun client pour l’instant : un client apparaît quand une affaire est gagnée ou un mandat signé.' : archived() ? 'Aucun contact archivé.' : 'Aucun contact pour l’instant : un contact apparaît quand un dossier est qualifié ou que vous importez un fichier.' }}</p>
      } @else {
        <div class="ct-table-wrap" tabindex="0" role="region" [attr.aria-label]="tabLabel()">
          @if (tab() === 'leads') {
            <table class="ds-table-stack ct-table" aria-label="Leads">
              <thead><tr><th scope="col">Nom</th><th scope="col">Téléphone</th><th scope="col">Vient de</th><th scope="col">Étape</th><th scope="col">Agent</th><th scope="col">Arrivé le</th></tr></thead>
              <tbody>
                @for (l of leads(); track l.dossierId) {
                  <tr class="ct-row">
                    <th scope="row"><span class="ct-person"><span class="ct-avatar" aria-hidden="true">{{ initials(l.name) || '?' }}</span><a [routerLink]="['/pro/dossiers', l.dossierId]">{{ l.name || l.phone || 'Sans nom' }}</a></span></th>
                    <td data-label="Téléphone" class="ct-nowrap">{{ l.phone || '—' }}</td>
                    <td data-label="Vient de">{{ origin(l) || '—' }}</td>
                    <td data-label="Étape">@if (l.statusCode) { <ds-badge [status]="badge(l.statusCode)" size="sm">{{ status(l.statusCode) }}</ds-badge> }</td>
                    <td data-label="Agent">{{ l.agent || 'À attribuer' }}</td>
                    <td data-label="Arrivé le" class="ct-muted ct-nowrap">{{ l.createdAt | date: 'd MMM y' : '' : 'fr-FR' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          } @else if (tab() === 'opportunites') {
            <table class="ds-table-stack ct-table" aria-label="Opportunités">
              <thead><tr><th scope="col">Affaire</th><th scope="col">Type</th><th scope="col">Étape</th><th scope="col">Agent</th><th scope="col">Créée le</th></tr></thead>
              <tbody>
                @for (o of opportunities(); track o.id) {
                  <tr class="ct-row">
                    <th scope="row"><a [routerLink]="['/pro/dossiers', o.dossierId]">{{ o.name || 'Sans nom' }}</a></th>
                    <td data-label="Type">{{ kindLabel[o.kind] }}</td>
                    <td data-label="Étape">@if (o.statusCode) { <ds-badge [status]="badge(o.statusCode)" size="sm">{{ status(o.statusCode) }}</ds-badge> }</td>
                    <td data-label="Agent">{{ o.agent || 'À attribuer' }}</td>
                    <td data-label="Créée le" class="ct-muted ct-nowrap">{{ o.createdAt | date: 'd MMM y' : '' : 'fr-FR' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          } @else if (tab() === 'societes') {
            <table class="ds-table-stack ct-table" aria-label="Sociétés">
              <thead><tr><th scope="col">Raison sociale</th><th scope="col">ICE</th><th scope="col">RC</th></tr></thead>
              <tbody>
                @for (c of companies(); track c.id) {
                  <tr class="ct-row">
                    <th scope="row"><a [routerLink]="['/pro/societes', c.id]">{{ c.name }}</a></th>
                    <td data-label="ICE" class="ct-nowrap">{{ c.ice || 'Sans ICE' }}</td>
                    <td data-label="RC" class="ct-nowrap">{{ c.rcNumber || '—' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          } @else if (tab() === 'contacts') {
            <table class="ds-table-stack ct-table" aria-label="Contacts">
              <thead><tr><th scope="col">Nom</th><th scope="col">Téléphone</th><th scope="col">E-mail</th><th scope="col">Ajouté le</th></tr></thead>
              <tbody>
                @for (c of contacts(); track c.id) {
                  <tr class="ct-row">
                    <th scope="row"><span class="ct-person"><span class="ct-avatar" aria-hidden="true">{{ initials(c.displayName) || '?' }}</span><a [routerLink]="['/pro/contacts', c.id]">{{ name(c) }}</a>
                      @if (c.confidential) { <ds-badge status="neutral" size="sm">Confidentiel</ds-badge> }</span></th>
                    <td data-label="Téléphone" class="ct-nowrap">{{ c.phone || '—' }}</td>
                    <td data-label="E-mail" class="ct-break">{{ c.email || '—' }}</td>
                    <td data-label="Ajouté le" class="ct-muted ct-nowrap">{{ c.createdAt | date: 'd MMM y' : '' : 'fr-FR' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          } @else {
            <table class="ds-table-stack ct-table" aria-label="Clients">
              <thead><tr><th scope="col">Client</th><th scope="col">Personnes</th><th scope="col">Comptes</th><th scope="col">État</th></tr></thead>
              <tbody>
                @for (c of customers(); track c.id) {
                  <tr class="ct-row">
                    <th scope="row">
                      @if (c.contacts[0]; as main) { <a [routerLink]="['/pro/contacts', main.contactId]">{{ c.displayName || main.displayName || 'Sans nom' }}</a> } @else { {{ c.displayName || 'Sans nom' }} }
                    </th>
                    <td data-label="Personnes">{{ people(c) }}</td>
                    <td data-label="Comptes">{{ accounts(c) }}</td>
                    <td data-label="État"><ds-badge [status]="c.active ? 'success' : 'neutral'" size="sm">{{ c.active ? 'Actif' : 'Sans compte ouvert' }}</ds-badge></td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </div>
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
    .ct-app-import { align-self: center; font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-marine); }
    .ct-app-import:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    :host-context([data-theme='dark']) .ct-app-import, :host-context(.dark-theme) .ct-app-import { color: var(--ds-marine-light); }
    .ct-filters { display: flex; flex-wrap: wrap; gap: var(--ds-space-3) var(--ds-space-6); }
    .ct-table-wrap { overflow-x: auto; background: var(--ds-surface); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg); box-shadow: var(--ds-shadow-xs); }
    .ct-table-wrap:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ct-table { width: 100%; min-width: 640px; border-collapse: separate; border-spacing: 0; font-size: 13.5px; color: var(--ds-text); }
    .ct-table thead th { padding: 10px 14px; font-size: 11.5px; font-weight: 600; letter-spacing: 0.5px; text-transform: uppercase; color: var(--ds-text-muted); text-align: left; white-space: nowrap; border-bottom: 1px solid var(--ds-divider); }
    .ct-table tbody th, .ct-table td { padding: 12px 14px; text-align: left; vertical-align: middle; border-bottom: 1px solid var(--ds-divider); }
    .ct-table tbody th { font-weight: 600; }
    .ct-table tbody tr:last-child th, .ct-table tbody tr:last-child td { border-bottom: 0; }
    .ct-table tbody tr:hover th, .ct-table tbody tr:hover td { background: var(--ds-surface-2); }
    .ct-table a { font-weight: 600; color: var(--ds-text); text-decoration: none; }
    .ct-table a:hover { color: var(--ds-marine); text-decoration: underline; }
    .ct-person { display: inline-flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); }
    .ct-avatar { width: 30px; height: 30px; flex: none; border-radius: 50%; display: inline-flex; align-items: center; justify-content: center; background: var(--ds-marine-hl); color: var(--ds-marine-light); font-family: var(--ds-font-display); font-weight: 700; font-size: 11px; }
    .ct-muted { color: var(--ds-text-muted); }
    .ct-nowrap { white-space: nowrap; }
    .ct-break { overflow-wrap: anywhere; }
    .ct-unreadable { padding: var(--ds-space-3) var(--ds-space-4); border-left: 3px solid var(--ds-warning); background: var(--ds-warning-hl); border-radius: var(--ds-radius-md); }
    .ct-unreadable summary { cursor: pointer; font-weight: 600; }
    .ct-unreadable ul { margin: var(--ds-space-2) 0 0; padding-left: var(--ds-space-5); }
  `],
})
export class ContactsComponent {
  private readonly api = inject(PeopleApiService);
  private readonly dialog = inject(DsDialogService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService, { optional: true });
  /** Numéros illisibles de l'agence, pour l'administrateur (SF-31, EX-QDD-014). */
  readonly unreadable = signal<UnreadablePhones | null>(null);

  readonly tabs: DsFilterOption[] = [{ value: 'leads', label: 'Leads' }, { value: 'opportunites', label: 'Opportunités' }, { value: 'contacts', label: 'Contacts' }, { value: 'clients', label: 'Clients' }, { value: 'societes', label: 'Sociétés' }];
  readonly tab = signal<Tab>('contacts');
  readonly states: DsRadioOption[] = [{ value: 'ouvertes', label: 'En cours' }, { value: 'gagnees', label: 'Gagnées' }, { value: 'perdues', label: 'Perdues' }];
  readonly kinds: DsRadioOption[] = [{ value: '', label: 'Tous' }, { value: 'achat', label: 'Achat' }, { value: 'location', label: 'Location' }, { value: 'mandat', label: 'Mandat' }];
  readonly views: DsRadioOption[] = [{ value: 'actifs', label: 'Actifs' }, { value: 'archives', label: 'Archivés' }];
  readonly archived = signal(false);
  readonly state = signal('ouvertes');
  readonly kind = signal('');
  readonly opportunities = signal<Opportunity[]>([]);
  readonly q = signal('');
  readonly page = signal(0);
  readonly leads = signal<Lead[]>([]);
  readonly companies = signal<Company[]>([]);
  readonly contacts = signal<Contact[]>([]);
  readonly customers = signal<Customer[]>([]);
  readonly total = signal(0);
  readonly pages = signal(0);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly typed = new Subject<string>();
  readonly name = contactName;
  readonly initials = initials;
  readonly badge = statusBadge;
  readonly status = statusLabel;
  readonly origin = dossierOriginLabel;
  readonly kindLabel = DEAL_KIND;
  readonly tabLabel = computed(() => this.tabs.find((t) => t.value === this.tab())?.label ?? 'Contacts');
  readonly count = computed(() => {
    const n = this.total();
    if (this.loading() || this.failed()) return null;
    return `${n} ${NOUN[this.tab()]}${n > 1 ? 's' : ''}`;
  });
  private request = 0;

  constructor() {
    const destroyed = inject(DestroyRef);
    if (this.auth?.hasRole('ADMIN')) {
      this.api.unreadablePhones().subscribe({ next: (u) => this.unreadable.set(u), error: () => this.unreadable.set(null) });
    }
    this.typed.pipe(debounceTime(300), takeUntilDestroyed(destroyed)).subscribe((q) => this.go({ q: q.trim() || null, page: null }));
    this.route.queryParamMap.pipe(takeUntilDestroyed(destroyed)).subscribe((p) => {
      this.tab.set(TABS.find((t) => t === p.get('onglet')) ?? 'contacts');
      const state = p.get('etat') ?? '';
      const kind = p.get('type') ?? '';
      this.state.set(state in STATES ? state : 'ouvertes');
      this.kind.set(kind in KINDS ? kind : '');
      this.archived.set(p.get('vue') === 'archives');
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
    const done = <T>(into: (rows: T[]) => void) => ({
      next: (r: PeoplePage<T>) => {
        if (mine !== this.request) return;
        into(r.content);
        this.total.set(r.totalElements);
        this.pages.set(r.totalPages);
        this.loading.set(false);
      },
      error: () => { if (mine === this.request) { this.loading.set(false); this.failed.set(true); } },
    });
    if (this.tab() === 'clients') this.api.customers(this.q(), this.page()).subscribe(done<Customer>((l) => this.customers.set(l)));
    else if (this.tab() === 'societes') this.api.companies(this.q(), this.page()).subscribe(done<Company>((l) => this.companies.set(l)));
    else if (this.tab() === 'opportunites') this.api.opportunities(this.q(), STATES[this.state()], KINDS[this.kind()] ?? null, this.page()).subscribe(done<Opportunity>((l) => this.opportunities.set(l)));
    else if (this.tab() === 'leads') this.api.leads(this.q(), this.page()).subscribe(done<Lead>((l) => this.leads.set(l)));
    else this.api.contacts(this.q(), this.page(), this.archived()).subscribe(done<Contact>((l) => this.contacts.set(l)));
  }

  /** Import et annulation d'import : responsable de l'agence seulement (SF-03, EX-CRM-046). */
  get canImport(): boolean {
    return !!this.auth && isManagerOrAdmin(this.auth);
  }

  /** Bouton d'import de l'onglet : contacts, leads ou sociétés (SF-03, EX-CRM-040). */
  importKind(): 'contacts' | 'leads' | 'companies' | null {
    const t = this.tab();
    return t === 'contacts' ? 'contacts' : t === 'leads' ? 'leads' : t === 'societes' ? 'companies' : null;
  }

  importLabel(): string {
    const k = this.importKind();
    return k === 'leads' ? 'Importer des leads' : k === 'companies' ? 'Importer des sociétés' : 'Importer';
  }

  /** Import guidé de l'onglet : la liste est relue si des fiches ont été ajoutées ou complétées. */
  openImport(): void {
    const kind = this.importKind();
    if (!kind) return;
    this.dialog.open<ListingImportResult | null>(ListingImportDialogComponent, { width: '760px', data: { kind } })
      .closed.subscribe((r) => { if (r && (r.created || r.completed)) this.load(); });
  }

  /** Imports des 14 derniers jours, annulables en un clic (EX-CRM-045). */
  openRecentImports(): void {
    this.dialog.open<boolean>(RecentImportsDialogComponent, { width: '680px' })
      .closed.subscribe((changed) => { if (changed) this.load(); });
  }

  people(c: Customer): string {
    return c.contacts.map((p) => `${p.displayName || 'Sans nom'} (${CUSTOMER_ROLE[p.role].toLowerCase()})`).join(', ') || '—';
  }

  accounts(c: Customer): string {
    return c.accounts.map((a) => `${ACCOUNT_KIND[a.kind]} (${ACCOUNT_STATUS[a.status].toLowerCase()})`).join(' · ') || 'Aucun compte';
  }
}
