import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { from, concatMap, tap, toArray } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsProgressBarComponent,
  DsSelectComponent, DsSkeletonComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsBadgeStatus, DsSelectOption } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import {
  AppContactsApiService, AppContactsReport, BookPerson, BookState, ContactBook, ContactsConnection, DossierKind,
  IMPORT_BATCH, ImportLine, ImportMode, ImportOutcome,
} from '../../services/app-contacts-api.service';

const PAGE = 100;

export const STATE_LABEL: Record<BookState, { label: string; status: DsBadgeStatus }> = {
  NEW: { label: 'À importer', status: 'neutral' },
  IMPORTED: { label: 'Déjà importé', status: 'success' },
  PROPOSED: { label: 'Nouveau dans un groupe suivi', status: 'info' },
  NO_DETAILS: { label: 'Sans téléphone ni e-mail', status: 'warning' },
};

export const OUTCOME_LABEL: Record<ImportOutcome, string> = {
  CREATED: 'Créé',
  COMPLETED: 'Fiche existante complétée',
  IGNORED: 'Ignoré',
  ALREADY_IMPORTED: 'Déjà importé',
  NO_DETAILS: 'Pas importé',
  HIDDEN: 'Déjà dans l’agence',
};

export const DOSSIER_KINDS: DsSelectOption[] = [
  { value: 'BUYER', label: 'Acquéreur' },
  { value: 'TENANT', label: 'Locataire' },
  { value: 'SELLER', label: 'Propriétaire vendeur' },
  { value: 'LANDLORD', label: 'Propriétaire bailleur' },
];

/** Phrase de bilan d'un import (ou d'une vérification). */
export function reportSentence(r: Pick<AppContactsReport, 'created' | 'completed' | 'ignored' | 'alreadyImported' | 'withoutDetails' | 'simulated'>): string {
  const parts: string[] = [];
  const s = (n: number) => (n > 1 ? 's' : '');
  const fut = r.simulated;
  if (r.created) parts.push(`${r.created} contact${s(r.created)} ${fut ? 'à créer' : `créé${s(r.created)}`}`);
  if (r.completed) parts.push(`${r.completed} fiche${s(r.completed)} existante${s(r.completed)} ${fut ? 'à compléter' : `complétée${s(r.completed)}`}`);
  if (r.alreadyImported) parts.push(`${r.alreadyImported} déjà importé${s(r.alreadyImported)}`);
  if (r.ignored) parts.push(`${r.ignored} ignoré${s(r.ignored)}`);
  const head = parts.length ? parts.join(', ') + '.' : 'Rien à importer.';
  const tail = r.withoutDetails
    ? ` ${r.withoutDetails} contact${s(r.withoutDetails)} sans téléphone ni e-mail ${r.withoutDetails > 1 ? 'ne seront' : 'ne sera'} pas importé${s(r.withoutDetails)}.`
    : '';
  return head + (fut ? tail : tail.replace('ne seront', 'n’ont').replace('ne sera', 'n’a').replace(' pas importé', ' pas été importé'));
}

/**
 * Import des contacts Google ou Outlook (SF-18) : le carnet est lu chez l'éditeur sans rien garder
 * (EX-CTC-002) ; l'agent coche des contacts ou des groupes (suivis ensuite, EX-CTC-006), vérifie ce
 * qui sera créé ou complété et choisit pour chaque personne déjà connue (EX-CTC-004), importe par
 * lots, puis crée un dossier pour un contact importé (EX-CTC-005). Aucun accord n'est noté.
 */
@Component({
  selector: 'app-contacts-app-import',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent,
    DsProgressBarComponent, DsSelectComponent, DsSkeletonComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Contacts" titleBefore="Importer depuis" titleAccent="Google ou Outlook"
        description="Choisissez les contacts à retrouver dans Atlas. Seuls ceux que vous cochez sont gardés ; leur accord pour la prospection reste à recueillir.">
        <ng-container slot="actions">
          <a class="ci-link" routerLink="/pro/contacts">Retour aux contacts</a>
        </ng-container>
      </ds-page-header>

      @if (connections(); as cs) {
        @if (cs.length === 0) {
          <ds-card [pad]="true" elevation="xs">
            <p class="ci-text">Reliez d’abord vos contacts Google ou Outlook dans les paramètres. Atlas les lit sans rien écrire chez l’éditeur.</p>
            <a class="ci-link" routerLink="/pro/parametres/integrations">Ouvrir Paramètres → Intégrations</a>
          </ds-card>
        } @else {
          @if (cs.length > 1) {
            <ds-select label="Carnet" [options]="connectionOptions()" [ngModel]="connectionId()" (ngModelChange)="pick($event)"></ds-select>
          }

          @if (error()) {
            <ds-card [pad]="true" elevation="xs"><p class="ci-error" role="alert">{{ error() }}</p></ds-card>
          } @else if (step() === 'done' && report(); as r) {
            <ds-card [pad]="true" elevation="xs">
              <h2 class="ci-title">Import terminé</h2>
              <p class="ci-text" role="status">{{ sentence(r) }}</p>
              @if (r.followedGroups.length) {
                <p class="ci-muted">Groupes suivis : {{ r.followedGroups.join(', ') }}. Les nouveaux venus vous seront proposés, jamais importés d’office.</p>
              }
              @if (imported().length) {
                <h3 class="ci-sub">Créer un dossier dans la foulée</h3>
                <ul class="ci-list" aria-label="Contacts importés">
                  @for (l of imported(); track l.id) {
                    <li class="ci-row">
                      <a class="ci-strong" [routerLink]="['/pro/contacts', l.contactId]">{{ l.name }}</a>
                      @if (dossierOf()[l.contactId!]; as d) {
                        <a class="ci-link" [routerLink]="['/pro/dossiers', d]">Dossier n° {{ d }}</a>
                      } @else {
                        <ds-select [ariaLabelSelect]="'Type de dossier pour ' + l.name" placeholder="Type de dossier" [options]="kinds"
                          [ngModel]="kindOf()[l.contactId!] ?? null" (ngModelChange)="setKind(l.contactId!, $event)"></ds-select>
                        <ds-button appWriteAction variant="ghost" size="sm" [disabled]="!kindOf()[l.contactId!] || busy() === 'd' + l.contactId"
                          [loading]="busy() === 'd' + l.contactId" (dsClick)="dossier(l)">Créer le dossier</ds-button>
                      }
                    </li>
                  }
                </ul>
              }
              <div class="ci-actions">
                <ds-button variant="marine" size="sm" (dsClick)="restart()">Importer d’autres contacts</ds-button>
                <a class="ci-link" routerLink="/pro/contacts">Voir les contacts</a>
              </div>
            </ds-card>
          } @else if (step() === 'check' && report(); as r) {
            <ds-card [pad]="true" elevation="xs">
              <h2 class="ci-title">Vérifier avant d’importer</h2>
              <p class="ci-text" role="status">{{ sentence(r) }}</p>
              @if (known().length) {
                <p class="ci-muted">Ces personnes sont déjà dans l’agence (même téléphone ou même e-mail). Choisissez pour chacune.</p>
                <ul class="ci-list" aria-label="Personnes déjà connues">
                  @for (l of known(); track l.id) {
                    <li class="ci-row">
                      <span class="ci-strong">{{ l.name }}</span>
                      <span class="ci-muted">= « {{ l.match!.name }} »@if (!l.match!.sameName) { , autre nom }</span>
                      <ds-select [ariaLabelSelect]="'Que faire de ' + l.name" [options]="modeOptions" [ngModel]="modes()[l.id] ?? 'COMPLETE'"
                        (ngModelChange)="setMode(l.id, $event)"></ds-select>
                    </li>
                  }
                </ul>
              }
              @if (notImported().length) {
                <details class="ci-details">
                  <summary>Ce qui ne sera pas importé ({{ notImported().length }})</summary>
                  <ul class="ci-list">
                    @for (l of notImported(); track l.id) { <li class="ci-muted">{{ l.name }} : {{ l.reason }}</li> }
                  </ul>
                </details>
              }
              @if (progress(); as p) {
                <ds-progress-bar label="Import en cours" [value]="p"></ds-progress-bar>
              }
              <div class="ci-actions">
                <ds-button appWriteAction variant="marine" size="sm" [loading]="busy() === 'import'" [disabled]="!!busy()" (dsClick)="run(false)">Importer</ds-button>
                <ds-button variant="ghost" size="sm" [disabled]="!!busy()" (dsClick)="step.set('choose')">Revenir au choix</ds-button>
              </div>
            </ds-card>
          } @else if (book(); as b) {
            @if (proposedCount()) {
              <ds-card [pad]="true" elevation="xs">
                <p class="ci-text" role="status">{{ proposedCount() }} {{ proposedCount() > 1 ? 'nouveaux contacts sont arrivés' : 'nouveau contact est arrivé' }} dans vos groupes suivis. Rien n’a été importé.</p>
                <div class="ci-actions">
                  <ds-button variant="ghost" size="sm" (dsClick)="groupFilter.set('__proposed')">Les voir</ds-button>
                  <ds-button appWriteAction variant="ghost" size="sm" [disabled]="!!busy()" (dsClick)="dismissProposed()">Les écarter</ds-button>
                </div>
              </ds-card>
            }
            <ds-card [pad]="true" elevation="xs">
              <p class="ci-muted">{{ b.label }}@if (b.account) { · {{ b.account }} } · {{ b.total }} contacts@if (b.truncated) { (les premiers seulement) }</p>
              @if (b.groups.length) {
                <fieldset class="ci-groups">
                  <legend class="ci-sub">Groupes : tout importer et suivre les nouveaux venus</legend>
                  @for (g of b.groups; track g.id) {
                    <div class="ci-group">
                      <ds-checkbox [label]="g.name + ' (' + g.size + ')'" [checked]="follow().has(g.id)" (checkedChange)="toggleGroup(g.id, $event)"
                        [description]="g.followed ? 'Suivi' + (g.proposed ? ' · ' + g.proposed + ' à voir' : '') : null"></ds-checkbox>
                      @if (g.followed && g.followId) {
                        <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="unfollow(g.followId, g.name)">Ne plus suivre</ds-button>
                      }
                    </div>
                  }
                </fieldset>
              }
              <div class="ci-filters">
                <label class="ci-search">
                  <span class="ci-sub">Rechercher</span>
                  <input type="search" class="ci-input" [ngModel]="q()" (ngModelChange)="q.set($event); shown.set(page)" placeholder="Nom, téléphone ou e-mail" />
                </label>
                <ds-select label="Afficher" [options]="filterOptions()" [ngModel]="groupFilter()" (ngModelChange)="groupFilter.set($event); shown.set(page)"></ds-select>
              </div>
              <table class="ci-table" aria-label="Contacts du carnet">
                <thead>
                  <tr>
                    <th scope="col"><input type="checkbox" aria-label="Tout cocher" [checked]="allChecked()" (change)="checkAll($any($event.target).checked)" /></th>
                    <th scope="col">Nom</th><th scope="col">Téléphone</th><th scope="col">E-mail</th><th scope="col">État</th>
                  </tr>
                </thead>
                <tbody>
                  @for (p of visible(); track p.id) {
                    <tr>
                      <td><input type="checkbox" [attr.aria-label]="'Importer ' + p.name" [checked]="selected().has(p.id)"
                        [disabled]="!importable(p)" (change)="toggle(p.id, $any($event.target).checked)" /></td>
                      <th scope="row">{{ p.name }}</th>
                      <td>{{ p.phone || '—' }}</td>
                      <td>{{ p.email || '—' }}</td>
                      <td><ds-badge size="sm" [status]="states[p.state].status">{{ states[p.state].label }}</ds-badge></td>
                    </tr>
                  } @empty {
                    <tr><td colspan="5" class="ci-muted">Aucun contact ne correspond.</td></tr>
                  }
                </tbody>
              </table>
              @if (filtered().length > visible().length) {
                <ds-button variant="ghost" size="sm" (dsClick)="shown.set(shown() + page)">Afficher plus ({{ filtered().length - visible().length }})</ds-button>
              }
              <div class="ci-actions">
                <ds-button appWriteAction variant="marine" size="sm" [disabled]="!selected().size || !!busy()" [loading]="busy() === 'check'"
                  (dsClick)="run(true)">Vérifier {{ selected().size }} contact{{ selected().size > 1 ? 's' : '' }}</ds-button>
              </div>
            </ds-card>
          } @else {
            <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="heading" width="240px"></ds-skeleton><ds-skeleton [lines]="4"></ds-skeleton></ds-card>
          }
        }
      } @else if (error()) {
        <ds-card [pad]="true" elevation="xs"><p class="ci-error" role="alert">{{ error() }}</p></ds-card>
      } @else {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton [lines]="3"></ds-skeleton></ds-card>
      }
    </div>
  `,
  styles: [`
    .ci-title { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-lg); color: var(--ds-marine); }
    .ci-sub { margin: 0; font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .ci-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ci-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ci-error { margin: 0; color: var(--ds-error); }
    .ci-strong { font-weight: 600; color: var(--ds-text); }
    .ci-link { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-marine); }
    .ci-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ci-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; margin-top: var(--ds-space-3); }
    .ci-list { list-style: none; margin: var(--ds-space-2) 0 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .ci-row { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .ci-groups { border: 0; margin: var(--ds-space-3) 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .ci-group { display: flex; gap: var(--ds-space-2); align-items: center; flex-wrap: wrap; }
    .ci-filters { display: flex; flex-wrap: wrap; gap: var(--ds-space-3); align-items: flex-end; margin: var(--ds-space-3) 0; }
    .ci-search { display: flex; flex-direction: column; gap: var(--ds-space-1); min-width: 240px; flex: 1; }
    .ci-input { padding: var(--ds-space-2) var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md);
      background: var(--ds-surface); color: var(--ds-text); font: inherit; }
    .ci-input:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 1px; }
    .ci-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .ci-table th, .ci-table td { text-align: left; padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-border); color: var(--ds-text); }
    .ci-table thead th { font-weight: 600; color: var(--ds-text-muted); }
    .ci-details summary { cursor: pointer; font-size: var(--ds-text-sm); color: var(--ds-text); margin-top: var(--ds-space-3); }
    :host-context([data-theme='dark']) .ci-title, :host-context(.dark-theme) .ci-title,
    :host-context([data-theme='dark']) .ci-link, :host-context(.dark-theme) .ci-link { color: var(--ds-marine-light); }
  `],
})
export class ContactsAppImportComponent {
  private readonly api = inject(AppContactsApiService);
  private readonly toast = inject(DsToastService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly page = PAGE;
  readonly states = STATE_LABEL;
  readonly kinds = DOSSIER_KINDS;
  readonly sentence = reportSentence;
  readonly modeOptions: DsSelectOption[] = [
    { value: 'COMPLETE', label: 'Compléter la fiche' },
    { value: 'IGNORE', label: 'Ignorer' },
    { value: 'CREATE', label: 'Créer quand même' },
  ];

  readonly connections = signal<ContactsConnection[] | null>(null);
  readonly connectionId = signal<number | null>(null);
  readonly book = signal<ContactBook | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal<string | null>(null);
  readonly step = signal<'choose' | 'check' | 'done'>('choose');
  readonly q = signal('');
  readonly groupFilter = signal<string>('');
  readonly shown = signal(PAGE);
  readonly selected = signal<Set<string>>(new Set());
  readonly follow = signal<Set<string>>(new Set());
  readonly report = signal<AppContactsReport | null>(null);
  readonly modes = signal<Partial<Record<string, ImportMode>>>({});
  readonly progress = signal<number | null>(null);
  readonly kindOf = signal<Partial<Record<number, DossierKind>>>({});
  readonly dossierOf = signal<Partial<Record<number, number>>>({});

  readonly connectionOptions = computed<DsSelectOption[]>(() =>
    (this.connections() ?? []).map((c) => ({ value: c.id, label: c.label + (c.account ? ` · ${c.account}` : '') })));

  readonly filterOptions = computed<DsSelectOption[]>(() => [
    { value: '', label: 'Tous les contacts' },
    { value: '__proposed', label: 'Nouveaux dans les groupes suivis' },
    ...(this.book()?.groups ?? []).map((g) => ({ value: g.id, label: `Groupe ${g.name}` })),
  ]);

  readonly proposedCount = computed(() => (this.book()?.people ?? []).filter((p) => p.state === 'PROPOSED').length);

  readonly filtered = computed<BookPerson[]>(() => {
    const b = this.book();
    if (!b) return [];
    const needle = fold(this.q().trim());
    const g = this.groupFilter();
    return b.people.filter((p) =>
      (!g || (g === '__proposed' ? p.state === 'PROPOSED' : p.groups.includes(g)))
      && (!needle || fold(`${p.name} ${p.phone ?? ''} ${p.email ?? ''}`).includes(needle)));
  });

  readonly visible = computed(() => this.filtered().slice(0, this.shown()));

  readonly allChecked = computed(() => {
    const list = this.filtered().filter((p) => this.importable(p));
    return list.length > 0 && list.every((p) => this.selected().has(p.id));
  });

  readonly known = computed<ImportLine[]>(() => (this.report()?.lines ?? []).filter((l) => !!l.match && (l.outcome === 'COMPLETED' || l.outcome === 'CREATED' || l.outcome === 'IGNORED')));
  readonly notImported = computed<ImportLine[]>(() => (this.report()?.lines ?? []).filter((l) => !l.match && (l.outcome === 'NO_DETAILS' || l.outcome === 'IGNORED' || l.outcome === 'HIDDEN' || l.outcome === 'ALREADY_IMPORTED')));
  readonly imported = computed<ImportLine[]>(() => (this.report()?.lines ?? []).filter((l) => (l.outcome === 'CREATED' || l.outcome === 'COMPLETED') && l.contactId != null));

  constructor() {
    this.api.connections().subscribe({
      next: (cs) => {
        this.connections.set(cs);
        const wanted = Number(this.route.snapshot.queryParamMap.get('connexion'));
        const first = cs.find((c) => c.id === wanted) ?? cs[0];
        if (first) this.pick(first.id);
      },
      error: (err: HttpErrorResponse) => this.error.set(serverMessage(err, 'Impossible de charger vos carnets. Réessayez dans un instant.')),
    });
  }

  pick(id: number): void {
    this.connectionId.set(id);
    this.restart();
    void this.router.navigate([], { relativeTo: this.route, queryParams: { connexion: id }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  restart(): void {
    this.step.set('choose');
    this.report.set(null);
    this.modes.set({});
    this.selected.set(new Set());
    this.follow.set(new Set());
    this.progress.set(null);
    this.load();
  }

  load(): void {
    const id = this.connectionId();
    if (id == null) return;
    this.book.set(null);
    this.error.set(null);
    this.api.book(id).subscribe({
      next: (b) => this.book.set(b),
      error: (err: HttpErrorResponse) => this.error.set(serverMessage(err, 'Le carnet n’a pas pu être lu. Réessayez dans un instant.')),
    });
  }

  importable(p: BookPerson): boolean {
    return p.state === 'NEW' || p.state === 'PROPOSED';
  }

  toggle(id: string, on: boolean): void {
    const s = new Set(this.selected());
    if (on) s.add(id); else s.delete(id);
    this.selected.set(s);
  }

  checkAll(on: boolean): void {
    const s = new Set(this.selected());
    for (const p of this.filtered()) if (this.importable(p)) { if (on) s.add(p.id); else s.delete(p.id); }
    this.selected.set(s);
  }

  /** Cocher un groupe coche ses contacts à importer et le fait suivre. */
  toggleGroup(groupId: string, on: boolean): void {
    const f = new Set(this.follow());
    const s = new Set(this.selected());
    if (on) f.add(groupId); else f.delete(groupId);
    for (const p of this.book()?.people ?? []) {
      if (p.groups.includes(groupId) && this.importable(p)) { if (on) s.add(p.id); else s.delete(p.id); }
    }
    this.follow.set(f);
    this.selected.set(s);
  }

  setMode(id: string, mode: ImportMode): void {
    this.modes.set({ ...this.modes(), [id]: mode });
  }

  setKind(contactId: number, kind: DossierKind): void {
    this.kindOf.set({ ...this.kindOf(), [contactId]: kind });
  }

  /** Vérification (rien n'est écrit) puis import par lots, avec la progression. */
  run(simulate: boolean): void {
    const id = this.connectionId();
    if (id == null) return;
    const ids = [...this.selected()];
    const batches: string[][] = [];
    for (let i = 0; i < ids.length; i += IMPORT_BATCH) batches.push(ids.slice(i, i + IMPORT_BATCH));
    if (!batches.length) batches.push([]);
    const follow = [...this.follow()];
    this.busy.set(simulate ? 'check' : 'import');
    if (!simulate) this.progress.set(0);
    let done = 0;
    from(batches).pipe(
      concatMap((batch, i) => this.api.importContacts(id, {
        ids: batch, simulate, modes: this.modes(), follow: i === batches.length - 1 ? follow : [],
      }).pipe(tap(() => {
        done++;
        if (!simulate) this.progress.set(Math.round((done / batches.length) * 100));
      }))),
      toArray(),
    ).subscribe({
      next: (reports) => {
        this.busy.set(null);
        this.progress.set(null);
        const merged = merge(reports, simulate);
        this.report.set(merged);
        this.step.set(simulate ? 'check' : 'done');
        if (!simulate) this.toast.success(reportSentence(merged));
      },
      error: (err) => {
        this.busy.set(null);
        this.progress.set(null);
        this.toast.error(serverMessage(err, simulate ? 'La vérification a échoué.' : 'L’import s’est arrêté : ce qui a été importé reste.'));
        if (!simulate && done > 0) this.restart();
      },
    });
  }

  dismissProposed(): void {
    const id = this.connectionId();
    const ids = (this.book()?.people ?? []).filter((p) => p.state === 'PROPOSED').map((p) => p.id);
    if (id == null || !ids.length) return;
    this.busy.set('dismiss');
    this.api.dismiss(id, ids).subscribe({
      next: () => { this.busy.set(null); this.toast.success('Contacts écartés : ils ne vous seront plus proposés.'); this.groupFilter.set(''); this.load(); },
      error: (err) => { this.busy.set(null); this.toast.error(serverMessage(err, 'Les contacts n’ont pas pu être écartés.')); },
    });
  }

  unfollow(followId: number, name: string): void {
    this.api.unfollow(followId).subscribe({
      next: () => { this.toast.success(`Le groupe ${name} n’est plus suivi ; ses contacts importés restent.`); this.load(); },
      error: (err) => this.toast.error(serverMessage(err, 'Le groupe n’a pas pu être retiré.')),
    });
  }

  dossier(l: ImportLine): void {
    const contactId = l.contactId;
    const kind = contactId == null ? null : this.kindOf()[contactId];
    if (contactId == null || !kind) return;
    this.busy.set('d' + contactId);
    this.api.createDossier(contactId, kind).subscribe({
      next: (r) => {
        this.busy.set(null);
        this.dossierOf.set({ ...this.dossierOf(), [contactId]: r.dossierId });
        this.toast.success(`Dossier n° ${r.dossierId} créé pour ${l.name}.`);
      },
      error: (err) => { this.busy.set(null); this.toast.error(serverMessage(err, 'Le dossier n’a pas pu être créé.')); },
    });
  }
}

function fold(s: string): string {
  return s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

function merge(reports: AppContactsReport[], simulated: boolean): AppContactsReport {
  return reports.reduce<AppContactsReport>((acc, r) => ({
    simulated,
    created: acc.created + r.created,
    completed: acc.completed + r.completed,
    ignored: acc.ignored + r.ignored,
    alreadyImported: acc.alreadyImported + r.alreadyImported,
    withoutDetails: acc.withoutDetails + r.withoutDetails,
    lines: [...acc.lines, ...r.lines],
    followedGroups: [...acc.followedGroups, ...r.followedGroups],
    importJobId: r.importJobId ?? acc.importJobId,
  }), { simulated, created: 0, completed: 0, ignored: 0, alreadyImported: 0, withoutDetails: 0, lines: [], followedGroups: [], importJobId: null });
}
