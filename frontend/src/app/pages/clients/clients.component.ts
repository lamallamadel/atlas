import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, Subject, debounceTime, forkJoin, of } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { DsBadgeComponent, DsButtonComponent, DsSkeletonComponent, PageHeaderComponent } from '../../design-system';
import { Customer, CustomerAccount, PeopleApiService } from '../../services/people-api.service';
import { ACCOUNT_BADGE, ACCOUNT_KIND, ACCOUNT_STATUS, CUSTOMER_ROLE, initials } from '../../utils/people-view';

/** Effectifs de chaque étape de la relation, comptés sur ce que la personne voit. */
interface Stages { leads: number | null; opportunities: number | null; customers: number | null; contacts: number | null }

/**
 * Clients et comptes (ADR 0015) : seulement les vrais clients, ceux pour qui une affaire est gagnée
 * ou un mandat signé, avec leurs comptes. Leads, opportunités et contacts restent dans Contacts ; la
 * bande du haut montre où en est chacun et y mène.
 */
@Component({
  selector: 'app-clients',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, DsBadgeComponent, DsButtonComponent, DsSkeletonComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Relation client" titleBefore="Clients" titleAccent="et comptes" [count]="count()"
        description="Une personne devient cliente quand une affaire est gagnée ou un mandat signé : un compte s’ouvre. Avant, elle est un lead, puis un contact avec une opportunité, et se suit dans son dossier.">
      </ds-page-header>

      <section class="cl-stages" aria-label="Du premier message au client">
        <a class="cl-stage" routerLink="/pro/contacts" [queryParams]="{ onglet: 'leads' }">
          <span class="cl-eyebrow">1 · Lead</span>
          <span class="cl-stage__head"><span class="cl-stage__name">Leads</span><span class="cl-stage__n">{{ stages().leads ?? '—' }}</span></span>
          <span class="cl-stage__text">Se sont manifestés, pas encore qualifiés. Pas de compte, pas de client.</span>
        </a>
        <span class="cl-arrow" aria-hidden="true">→<span>à Qualifié</span></span>
        <a class="cl-stage" routerLink="/pro/contacts" [queryParams]="{ onglet: 'opportunites' }">
          <span class="cl-eyebrow">2 · Opportunité</span>
          <span class="cl-stage__head"><span class="cl-stage__name">Opportunités</span><span class="cl-stage__n">{{ stages().opportunities ?? '—' }}</span></span>
          <span class="cl-stage__text">Affaire en cours. L’espace client se gère dans l’onglet du dossier.</span>
        </a>
        <span class="cl-arrow" aria-hidden="true">→<span>à Gagné ou mandat signé</span></span>
        <div class="cl-stage cl-stage--here" aria-current="page">
          <span class="cl-eyebrow">3 · Client <span class="cl-here">Cette page</span></span>
          <span class="cl-stage__head"><span class="cl-stage__name">Clients</span><span class="cl-stage__n">{{ stages().customers ?? '—' }}</span></span>
          <span class="cl-stage__text">Au moins un compte. Actif tant qu’un compte n’est pas clos.</span>
        </div>
        <a class="cl-stage cl-stage--aside" routerLink="/pro/contacts">
          <span class="cl-eyebrow">À part</span>
          <span class="cl-stage__head"><span class="cl-stage__name">Contacts</span><span class="cl-stage__n">{{ stages().contacts ?? '—' }}</span></span>
          <span class="cl-stage__text">Toutes les personnes connues : co-acheteur, notaire, banque, ancien lead.</span>
        </a>
      </section>

      <div class="cl-search">
        <label class="ds-field cl-search__field">
          <span class="ds-field__label">Rechercher un client</span>
          <span class="ds-field__wrap"><input class="ds-field__input" type="search" placeholder="Nom du client" [value]="q()" (input)="typed.next($any($event.target).value)" /></span>
        </label>
      </div>

      @if (failed()) {
        <div class="pro-failed" role="alert"><p>La liste n’a pas pu être chargée.</p><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
      } @else if (loading()) {
        <ds-skeleton variant="rect" height="160px"></ds-skeleton>
      } @else if (!total()) {
        <p class="pro-muted">{{ q() ? 'Aucun client pour cette recherche.' : 'Aucun client pour l’instant : un client apparaît quand une affaire est gagnée ou un mandat signé.' }}</p>
      } @else {
        <div class="cl-table-wrap" tabindex="0" role="region" aria-label="Clients et comptes">
          <table class="ds-table-stack cl-table" aria-label="Clients">
            <thead><tr><th scope="col">Client</th><th scope="col">Client depuis</th><th scope="col">Comptes</th><th scope="col">Espace client</th><th scope="col">Agent</th><th scope="col">État</th></tr></thead>
            <tbody>
              @for (c of customers(); track c.id) {
                <tr class="cl-row">
                  <th scope="row">
                    <span class="cl-person">
                      <span class="cl-avatar" aria-hidden="true">{{ initials(name(c)) }}</span>
                      <span class="cl-who">
                        @if (c.contacts[0]; as main) { <a [routerLink]="['/pro/contacts', main.contactId]">{{ name(c) }}</a> } @else { <span>{{ name(c) }}</span> }
                        <span class="cl-muted">{{ people(c) }}</span>
                      </span>
                    </span>
                  </th>
                  <td data-label="Client depuis" class="cl-nowrap">{{ since(c) ? (since(c) | date: 'd MMM y' : '' : 'fr-FR') : '—' }}</td>
                  <td data-label="Comptes">
                    @if (c.accounts.length) {
                      <ul class="cl-accounts">
                        @for (a of c.accounts; track a.id) {
                          <li>
                            <strong>{{ kind[a.kind] }}</strong>
                            @if (a.property) { <span>· {{ a.property }}</span> }
                            @if (a.dossierId) { <a class="cl-muted" [routerLink]="['/pro/dossiers', a.dossierId]">dossier #{{ a.dossierId }}</a> }
                            <ds-badge [status]="badge[a.status]" size="sm">{{ status[a.status] }}</ds-badge>
                          </li>
                        }
                      </ul>
                    } @else { <span class="cl-muted">Aucun compte</span> }
                  </td>
                  <td data-label="Espace client">
                    @switch (c.space?.state) {
                      @case ('ACTIVE') { <span class="cl-space cl-space--on">Accès actif</span>@if (c.space?.until) { <span class="cl-muted cl-block">jusqu’au {{ c.space!.until | date: 'd MMM' : '' : 'fr-FR' }}</span> } }
                      @case ('EXPIRED') { <span class="cl-space cl-space--late">Accès expiré</span><span class="cl-muted cl-block">à renvoyer depuis le dossier</span> }
                      @default { <span class="cl-space">Pas d’accès</span> }
                    }
                  </td>
                  <td data-label="Agent" class="cl-nowrap cl-muted">{{ agents(c) || '—' }}</td>
                  <td data-label="État"><ds-badge [status]="c.active ? 'success' : 'neutral'" size="sm">{{ c.active ? 'Actif' : 'Tous comptes clos' }}</ds-badge></td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        @if (pages() > 1) {
          <nav class="pro-pages" aria-label="Pages">
            <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="go({ page: page() - 1 || null })">Précédent</ds-button>
            <span>Page {{ page() + 1 }} sur {{ pages() }}</span>
            <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= pages()" (dsClick)="go({ page: page() + 1 })">Suivant</ds-button>
          </nav>
        }
      }

      <p class="cl-note"><strong>Espace client.</strong> Avant d’être client, l’acheteur a déjà son espace : il se gère dans l’onglet « Espace client » de son dossier. Ici, la colonne montre seulement si le client y a encore accès.</p>
    </div>
  `,
  styles: [`
    .cl-stages { display: flex; flex-wrap: wrap; align-items: stretch; gap: 10px; }
    .cl-stage { flex: 1 1 200px; min-width: 0; display: flex; flex-direction: column; gap: 6px; padding: 16px 18px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg, 12px); background: var(--ds-surface); color: var(--ds-text); text-decoration: none; }
    a.cl-stage:hover { border-color: var(--ds-marine); }
    a.cl-stage:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .cl-stage--here { border-color: var(--ds-primary); background: var(--ds-primary-subtle); }
    .cl-stage--aside { border-style: dashed; }
    .cl-eyebrow { display: flex; justify-content: space-between; gap: 8px; font-size: 11px; font-weight: 600; letter-spacing: 1.4px; text-transform: uppercase; color: var(--ds-text-muted); }
    .cl-here { letter-spacing: 0; text-transform: none; font-weight: 700; color: var(--ds-primary); }
    .cl-stage__head { display: flex; align-items: baseline; gap: 10px; }
    .cl-stage__name, .cl-stage__n { font-family: var(--ds-font-display); font-size: 22px; font-weight: 600; }
    .cl-stage__n { font-weight: 500; color: var(--ds-marine); }
    .cl-stage__text { font-size: 12.5px; line-height: 1.45; color: var(--ds-text-muted); }
    .cl-arrow { flex: 0 0 auto; align-self: center; display: flex; flex-direction: column; align-items: center; max-width: 92px; font-size: 11px; font-weight: 600; text-align: center; color: var(--ds-text-muted); }
    .cl-search { display: flex; }
    .cl-search__field { flex: 0 1 320px; }
    .cl-table-wrap { overflow-x: auto; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-lg, 12px); background: var(--ds-surface); }
    .cl-table-wrap:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .cl-table { width: 100%; min-width: 960px; border-collapse: collapse; font-size: 13.5px; }
    .cl-table th[scope='col'] { padding: 10px 14px; font-size: 11.5px; font-weight: 600; letter-spacing: 0.5px; text-transform: uppercase; text-align: left; color: var(--ds-text-muted); border-bottom: 1px solid var(--ds-divider); }
    .cl-table td, .cl-table th[scope='row'] { padding: 12px 14px; text-align: left; vertical-align: middle; border-bottom: 1px solid var(--ds-divider); }
    .cl-table tbody tr:last-child > * { border-bottom: 0; }
    .cl-person { display: flex; align-items: center; gap: 10px; }
    .cl-avatar { flex: none; display: inline-flex; align-items: center; justify-content: center; width: 32px; height: 32px; border-radius: 50%; font-size: 12px; font-weight: 700; background: var(--ds-marine-hl); color: var(--ds-marine-light); }
    .cl-who { display: flex; flex-direction: column; min-width: 0; font-weight: 600; }
    .cl-who a { color: var(--ds-text); text-decoration: none; }
    .cl-who a:hover { color: var(--ds-marine); text-decoration: underline; }
    .cl-muted { font-size: 12px; font-weight: 500; color: var(--ds-text-muted); }
    .cl-nowrap { white-space: nowrap; }
    .cl-accounts { display: flex; flex-direction: column; gap: 4px; margin: 0; padding: 0; list-style: none; }
    .cl-accounts li { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 8px; }
    .cl-space { font-size: 13px; font-weight: 600; color: var(--ds-text-muted); }
    .cl-space--on { color: var(--ds-success); }
    .cl-space--late { color: var(--ds-warning); }
    .cl-block { display: block; }
    .cl-note { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); }
    .cl-note strong { color: var(--ds-text); }
  `],
})
export class ClientsComponent {
  private readonly api = inject(PeopleApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly q = signal('');
  readonly page = signal(0);
  readonly customers = signal<Customer[]>([]);
  readonly total = signal(0);
  readonly pages = signal(0);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly stages = signal<Stages>({ leads: null, opportunities: null, customers: null, contacts: null });
  readonly typed = new Subject<string>();
  readonly initials = initials;
  readonly kind = ACCOUNT_KIND;
  readonly status = ACCOUNT_STATUS;
  readonly badge = ACCOUNT_BADGE;
  readonly count = computed(() => (this.loading() || this.failed() ? null : `${this.total()} client${this.total() > 1 ? 's' : ''}`));
  private request = 0;

  constructor() {
    const destroyed = inject(DestroyRef);
    this.typed.pipe(debounceTime(300), takeUntilDestroyed(destroyed)).subscribe((q) => this.go({ q: q.trim() || null, page: null }));
    this.route.queryParamMap.pipe(takeUntilDestroyed(destroyed)).subscribe((p) => {
      this.q.set(p.get('q') ?? '');
      this.page.set(Math.max(0, Number(p.get('page')) || 0));
      this.load();
    });
    this.loadStages();
  }

  go(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' });
  }

  load(): void {
    const mine = ++this.request;
    this.loading.set(true);
    this.failed.set(false);
    this.api.customers(this.q(), this.page()).subscribe({
      next: (r) => {
        if (mine !== this.request) return;
        this.customers.set(r.content);
        this.total.set(r.totalElements);
        this.pages.set(r.totalPages);
        this.loading.set(false);
      },
      error: () => { if (mine === this.request) { this.loading.set(false); this.failed.set(true); } },
    });
  }

  /** Une étape qui ne se charge pas affiche un tiret ; la liste des clients reste utilisable. */
  private loadStages(): void {
    const total = (o: Observable<{ totalElements: number }>) => o.pipe(map((r): number | null => r.totalElements), catchError(() => of(null)));
    forkJoin({
      leads: total(this.api.leads('', 0)),
      opportunities: total(this.api.opportunities('', 'OPEN', null, 0)),
      customers: total(this.api.customers('', 0)),
      contacts: total(this.api.contacts('', 0)),
    }).subscribe((s) => this.stages.set(s));
  }

  name(c: Customer): string {
    return c.displayName || c.contacts[0]?.displayName || 'Sans nom';
  }

  people(c: Customer): string {
    const holders = c.contacts.filter((p) => p.role !== 'REPRESENTATIVE').length;
    const rep = c.contacts.find((p) => p.role === 'REPRESENTATIVE');
    if (rep) return `représenté par ${rep.displayName || 'un représentant'}`;
    if (holders > 1) return `${holders} titulaires`;
    return c.contacts[0] ? CUSTOMER_ROLE[c.contacts[0].role].toLowerCase() : '';
  }

  /** Agents qui suivent les dossiers des comptes, sans doublon. */
  agents(c: Customer): string {
    return [...new Set(c.accounts.map((a) => a.agent).filter((a): a is string => !!a))].join(', ');
  }

  /** Ouverture du plus ancien compte : le jour où la personne est devenue cliente. */
  since(c: Customer): string | null {
    return c.accounts.map((a: CustomerAccount) => a.openedAt).filter(Boolean).sort()[0] ?? null;
  }
}
