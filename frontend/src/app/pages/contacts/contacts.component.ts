import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, debounceTime } from 'rxjs';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsFilterOption, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent } from '../../design-system';
import { Company, Contact, Customer, Lead, PeopleApiService, PeoplePage } from '../../services/people-api.service';
import { dossierOriginLabel } from '../../utils/lead-source';
import { ACCOUNT_KIND, ACCOUNT_STATUS, contactName } from '../../utils/people-view';

type Tab = 'leads' | 'contacts' | 'clients' | 'societes';

const TABS: Tab[] = ['leads', 'contacts', 'clients', 'societes'];
const NOUN: Record<Tab, string> = { leads: 'lead', contacts: 'contact', clients: 'client', societes: 'société' };

/**
 * Leads (pas encore qualifiés), contacts (personnes connues de l'agence) et clients (ceux pour qui elle gère au moins un compte).
 * L'onglet, la recherche et la page sont dans l'adresse.
 */
@Component({
  selector: 'app-contacts',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Immobilier" titleBefore="Vos" titleAccent="contacts" [count]="count()"
        description="Les leads à qualifier, les personnes de vos dossiers et les clients pour qui l’agence a conclu une affaire."></ds-page-header>
      <ds-filter-bar label="des contacts" [filters]="tabs" [activeFilter]="tab()" [searchValue]="q()"
        [searchPlaceholder]="tab() === 'societes' ? 'Nom ou ICE' : tab() === 'clients' ? 'Nom du client' : 'Nom, téléphone ou e-mail'"
        (filterChange)="go({ onglet: $event === 'contacts' ? null : $event, q: null, page: null })" (searchChange)="typed.next($event)"></ds-filter-bar>
      @if (failed()) {
        <div class="pro-failed" role="alert"><p>La liste n’a pas pu être chargée.</p><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
      } @else if (loading()) {
        <ds-skeleton variant="rect" height="160px"></ds-skeleton>
      } @else if (!total()) {
        <p class="pro-muted">{{ q() ? 'Aucun résultat pour cette recherche.' : tab() === 'societes' ? 'Aucune société pour l’instant : ajoutez-en une depuis la fiche d’un contact.' : tab() === 'leads' ? 'Aucun lead à qualifier.' : tab() === 'clients' ? 'Aucun client pour l’instant : un client apparaît quand une affaire est gagnée ou un mandat signé.' : 'Aucun contact pour l’instant : un contact apparaît quand un dossier est qualifié.' }}</p>
      } @else {
        <ds-card [pad]="true">
          @if (tab() === 'leads') {
            <ul class="ct-list" aria-label="Leads">
              @for (l of leads(); track l.dossierId) {
                <li class="ct-row"><a [routerLink]="['/pro/dossiers', l.dossierId]">{{ l.name || l.phone || 'Sans nom' }}</a><span class="pro-muted">{{ leadDetails(l) }}</span></li>
              }
            </ul>
          } @else if (tab() === 'societes') {
            <ul class="ct-list" aria-label="Sociétés">
              @for (c of companies(); track c.id) {
                <li class="ct-row"><a [routerLink]="['/pro/societes', c.id]">{{ c.name }}</a><span class="pro-muted">{{ c.ice ? 'ICE ' + c.ice : 'Sans ICE' }}</span></li>
              }
            </ul>
          } @else if (tab() === 'contacts') {
            <ul class="ct-list" aria-label="Contacts">
              @for (c of contacts(); track c.id) {
                <li class="ct-row"><a [routerLink]="['/pro/contacts', c.id]">{{ name(c) }}</a><span class="pro-muted">{{ details(c) }}</span></li>
              }
            </ul>
          } @else {
            <ul class="ct-list" aria-label="Clients">
              @for (c of customers(); track c.id) {
                <li class="ct-row">
                  @if (c.contacts[0]; as main) { <a [routerLink]="['/pro/contacts', main.contactId]">{{ c.displayName || main.displayName || 'Sans nom' }}</a> } @else { <strong>{{ c.displayName || 'Sans nom' }}</strong> }
                  <span class="pro-muted">{{ accounts(c) }}</span>
                  <ds-badge [status]="c.active ? 'success' : 'neutral'" size="sm">{{ c.active ? 'Actif' : 'Sans compte ouvert' }}</ds-badge>
                </li>
              }
            </ul>
          }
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
    .ct-list { list-style: none; margin: 0; padding: 0; display: grid; }
    .ct-row { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-1) var(--ds-space-4); padding: var(--ds-space-3) 0; overflow-wrap: anywhere; }
    .ct-row + .ct-row { border-top: 1px solid var(--ds-divider); }
    .ct-row a { font-weight: 600; }
  `],
})
export class ContactsComponent {
  private readonly api = inject(PeopleApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly tabs: DsFilterOption[] = [{ value: 'leads', label: 'Leads' }, { value: 'contacts', label: 'Contacts' }, { value: 'clients', label: 'Clients' }, { value: 'societes', label: 'Sociétés' }];
  readonly tab = signal<Tab>('contacts');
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
  readonly count = computed(() => {
    const n = this.total();
    if (this.loading() || this.failed()) return null;
    return `${n} ${NOUN[this.tab()]}${n > 1 ? 's' : ''}`;
  });
  private request = 0;

  constructor() {
    const destroyed = inject(DestroyRef);
    this.typed.pipe(debounceTime(300), takeUntilDestroyed(destroyed)).subscribe((q) => this.go({ q: q.trim() || null, page: null }));
    this.route.queryParamMap.pipe(takeUntilDestroyed(destroyed)).subscribe((p) => {
      this.tab.set(TABS.find((t) => t === p.get('onglet')) ?? 'contacts');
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
    else if (this.tab() === 'leads') this.api.leads(this.q(), this.page()).subscribe(done<Lead>((l) => this.leads.set(l)));
    else this.api.contacts(this.q(), this.page()).subscribe(done<Contact>((l) => this.contacts.set(l)));
  }

  leadDetails(l: Lead): string {
    return [l.phone, dossierOriginLabel(l), l.agent].filter(Boolean).join(' · ');
  }

  details(c: Contact): string {
    return [c.phone, c.email].filter(Boolean).join(' · ') || 'Aucune coordonnée';
  }

  accounts(c: Customer): string {
    return c.accounts.map((a) => `${ACCOUNT_KIND[a.kind]} (${ACCOUNT_STATUS[a.status].toLowerCase()})`).join(' · ') || 'Aucun compte';
  }
}
