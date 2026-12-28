import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { Campaign, Contact, Deal, DealKind, PeopleApiService } from '../../services/people-api.service';
import { ACCOUNT_BADGE, ACCOUNT_KIND, ACCOUNT_STATUS, DEAL_KIND, contactName, contactRole, initials } from '../../utils/people-view';
import { serverMessage } from '../annonce-publication-panel.component';

/**
 * « Acheteurs et intervenants » du dossier : les personnes de l'affaire, sa campagne d'origine et, une
 * fois l'affaire gagnée, les comptes du client (gérés dans « Clients et comptes »). Quand un contact
 * connu a le même téléphone ou le même e-mail, l'agent dit si c'est la même personne ; Atlas ne
 * fusionne jamais seul.
 */
/** Personne cliquée dans la carte : par sa clé dans la fiche, sinon par sa fiche contact. */
export interface PersonPick {
  key: string | null;
  contactId: number | null;
  main: boolean;
  name: string;
}

/** Une personne du dossier, telle que la fiche la montre. */
export interface DossierPerson {
  key: string;
  name: string;
  role: string;
  phone: string | null;
  contactId: number | null;
  /** Client du lead : ses accords sont ceux du dossier. */
  main: boolean;
}

@Component({
  selector: 'app-dossier-deal',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="dl" aria-labelledby="dl-title">
        <span class="dl-eyebrow">Personnes du dossier@if (deal(); as d) { · {{ d.converted ? (d.contact ? 1 : 0) + d.others.length : (d.contact ? 1 : 0) + before(d).length }} }</span>
        <h2 class="dl-title" id="dl-title">{{ title() }}</h2>
        @if (deal(); as d) {
          @if (!d.converted) {
            <!-- Avant l'affaire : les mêmes personnes que l'onglet « Personnes et accords ». -->
            <ul class="dl-people">
              @if (d.contact; as c) {
                <li class="dl-row">
                  <span class="dl-avatar dl-avatar--main" aria-hidden="true">{{ initials(name(c)) }}</span>
                  <span class="dl-who">
                    <button type="button" class="dl-pick" (click)="pick.emit({ key: null, contactId: c.id, main: true, name: name(c) })">{{ name(c) }}</button>
                    <span class="dl-role">{{ mainRole(d.kind) }}</span>
                    <span class="dl-main">Personne principale du dossier</span>
                  </span>
                  @if (c.phone) { <a class="dl-icon" [href]="'tel:' + c.phone" [attr.aria-label]="'Appeler ' + name(c)"><ds-icon name="phone" [size]="16"></ds-icon></a> }
                </li>
              }
              @for (p of before(d); track p.key) {
                <li class="dl-row">
                  <span class="dl-avatar" [class.dl-avatar--main]="p.main" aria-hidden="true">{{ initials(p.name) }}</span>
                  <span class="dl-who">
                    <button type="button" class="dl-pick" (click)="pick.emit({ key: p.key, contactId: p.contactId, main: p.main, name: p.name })">{{ p.name }}</button>
                    <span class="dl-role">{{ p.role }}</span>
                    @if (p.main) { <span class="dl-main">Personne principale du dossier</span> }
                  </span>
                  @if (p.phone) { <a class="dl-icon" [href]="'tel:' + p.phone" [attr.aria-label]="'Appeler ' + p.name"><ds-icon name="phone" [size]="16"></ds-icon></a> }
                </li>
              }
            </ul>
            @if (!d.contact && !before(d).length) { <p class="dl-muted">Personne pour l’instant.</p> }
          } @else {
          <ul class="dl-people">
            @if (d.contact; as c) {
              <li class="dl-row">
                <span class="dl-avatar dl-avatar--main" aria-hidden="true">{{ initials(name(c)) }}</span>
                <span class="dl-who">
                  <button type="button" class="dl-pick" (click)="pick.emit({ key: null, contactId: c.id, main: true, name: name(c) })">{{ name(c) }}</button>
                  <span class="dl-role">{{ mainRole(d.kind) }}</span>
                  <span class="dl-main">Personne principale du dossier</span>
                </span>
                @if (c.phone) { <a class="dl-icon" [href]="'tel:' + c.phone" [attr.aria-label]="'Appeler ' + name(c)"><ds-icon name="phone" [size]="16"></ds-icon></a> }
              </li>
            }
            @for (o of d.others; track o.contact.id + o.role) {
              <li class="dl-row">
                <span class="dl-avatar" aria-hidden="true">{{ initials(name(o.contact)) }}</span>
                <span class="dl-who">
                  <button type="button" class="dl-pick" (click)="pick.emit({ key: null, contactId: o.contact.id, main: false, name: name(o.contact) })">{{ name(o.contact) }}</button>
                  <span class="dl-role">{{ role(o.role) }}</span>
                </span>
                @if (o.contact.phone) { <a class="dl-icon" [href]="'tel:' + o.contact.phone" [attr.aria-label]="'Appeler ' + name(o.contact)"><ds-icon name="phone" [size]="16"></ds-icon></a> }
              </li>
            }
          </ul>
          @if (!d.contact && !d.others.length) { <p class="dl-muted">Personne pour l’instant.</p> }
          }
          <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="plus" (dsClick)="add.emit()">Ajouter une personne</ds-button>
          @if (d.sale; as s) {
            <p class="dl-line dl-sale">Conclu à <strong>{{ s.finalPrice | number:'1.0-2' }} MAD{{ d.kind === 'RENTAL' ? ' par mois' : '' }}</strong> le {{ s.closedOn | date:'d MMMM y' }}@if (s.annonceId) {<span class="dl-muted"> · </span><a [routerLink]="['/pro/annonces', s.annonceId]">{{ s.title || 'Annonce n° ' + s.annonceId }}</a>}</p>
          }
          @if (!d.converted) {
            <p class="dl-muted">Le contact et l’affaire se créent quand le dossier est qualifié{{ d.contact ? ', avec ce contact' : '' }}.</p>
          }
          @if (d.fromLead && (campaigns().length || d.campaign)) {
            <label class="ds-field dl-campaign"><span class="ds-field__label">Campagne d’origine</span>
              <select class="ds-field__input ds-field__select" [disabled]="busy()" (change)="campaign($event)">
                <option value="" [selected]="!d.campaign">Aucune</option>
                @if (d.campaign && !listed(d.campaign.id)) { <option [value]="d.campaign.id" selected>{{ d.campaign.name }}</option> }
                @for (c of campaigns(); track c.id) { <option [value]="c.id" [selected]="d.campaign?.id === c.id">{{ c.name }}</option> }
              </select>
            </label>
          }
          @if (d.candidates.length) {
            <div class="dl-known" role="group" aria-label="Contacts déjà connus">
              <p class="dl-muted">Même téléphone ou même e-mail. Est-ce la même personne ?</p>
              @for (c of d.candidates; track c.id) {
                <div class="dl-candidate">
                  <a [routerLink]="['/pro/contacts', c.id]">{{ name(c) }}</a>
                  <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="'Utiliser le contact ' + name(c)" (dsClick)="choose(c)">C’est elle ou lui</ds-button>
                </div>
              }
            </div>
          }
          @if (d.accounts.length) {
            <div class="dl-accounts">
              <span class="dl-eyebrow">Client · {{ d.accounts.length }} compte{{ d.accounts.length > 1 ? 's' : '' }}</span>
              <ul class="dl-account-list">
                @for (a of d.accounts; track a.id) {
                  <li><strong>{{ accountKind[a.kind] }}</strong><ds-badge [status]="accountBadge[a.status]" size="sm">{{ accountStatus[a.status] }}</ds-badge></li>
                }
              </ul>
              <a class="dl-link" routerLink="/pro/clients" [queryParams]="{ q: d.contact ? name(d.contact) : null }">Voir dans Clients et comptes</a>
            </div>
          } @else if (d.converted && d.kind !== 'B2B') {
            <p class="dl-muted">{{ d.kind === 'MANDATE' ? 'Aucun compte.' : 'Le compte s’ouvrira quand l’affaire sera gagnée : la personne deviendra cliente.' }}</p>
          }
        } @else if (failed()) {
          <p class="dl-muted" role="alert">Les personnes du dossier n’ont pas pu être chargées.</p>
        } @else {
          <ds-skeleton variant="rect" width="100%" height="72px"></ds-skeleton>
        }
      </section>
    </ds-card>
  `,
  styles: [`
    .dl { display: flex; flex-direction: column; align-items: flex-start; }
    .dl-eyebrow { display: block; font-size: 11px; font-weight: 600; letter-spacing: 1.4px; text-transform: uppercase; color: var(--ds-text-muted); }
    .dl-title { margin: 2px 0 12px; font-family: var(--ds-font-display); font-size: 18px; font-weight: 600; color: var(--ds-text); }
    .dl-people { align-self: stretch; margin: 0 0 8px; padding: 0; list-style: none; }
    .dl-row { display: flex; align-items: center; gap: 12px; padding: 12px 0; border-top: 1px solid var(--ds-divider); }
    .dl-avatar { flex: none; display: inline-flex; align-items: center; justify-content: center; width: 40px; height: 40px; border-radius: 50%; font-size: 13px; font-weight: 700; background: var(--ds-surface-offset); color: var(--ds-text-muted); }
    .dl-avatar--main { background: var(--ds-marine-hl); color: var(--ds-marine-light); }
    .dl-who { flex: 1; min-width: 0; display: flex; flex-direction: column; }
    .dl-who a { font-size: 14px; font-weight: 600; color: var(--ds-text); text-decoration: none; overflow-wrap: anywhere; }
    .dl-who a:hover { color: var(--ds-marine); text-decoration: underline; }
    .dl-role { font-size: 12.5px; color: var(--ds-text-muted); }
    .dl-name { font-size: 14px; font-weight: 600; color: var(--ds-text); overflow-wrap: anywhere; }
    /* Un clic sur une personne ouvre ses accords, dans l'onglet « Personnes et accords ». */
    .dl-pick { padding: 0; border: 0; background: transparent; font: inherit; font-size: 14px; font-weight: 600; color: var(--ds-text); text-align: left; cursor: pointer; overflow-wrap: anywhere; }
    .dl-pick:hover { color: var(--ds-marine); text-decoration: underline; }
    .dl-pick:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; border-radius: var(--ds-radius-sm); }
    .dl-main { margin-top: 2px; font-size: 11.5px; font-weight: 600; color: var(--ds-primary); }
    .dl-icon { flex: none; display: inline-flex; align-items: center; justify-content: center; width: 40px; height: 40px; border-radius: var(--ds-radius-md); color: var(--ds-marine); }
    .dl-icon:hover { background: var(--ds-marine-hl); }
    .dl-icon:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .dl-line { margin: 12px 0 8px; font-size: 14px; overflow-wrap: anywhere; }
    .dl-muted { margin: 8px 0; font-size: 14px; line-height: 1.5; color: var(--ds-text-muted); }
    .dl-campaign { align-self: stretch; margin: 12px 0; }
    .dl-known { align-self: stretch; padding: 12px; margin: 8px 0; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); }
    .dl-candidate { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; font-size: 14px; }
    .dl-accounts { align-self: stretch; display: flex; flex-direction: column; gap: 6px; margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--ds-divider); }
    .dl-account-list { display: flex; flex-direction: column; gap: 4px; margin: 0; padding: 0; list-style: none; font-size: 13.5px; }
    .dl-account-list li { display: flex; align-items: center; gap: 8px; }
    .dl-link { font-size: 13px; font-weight: 600; }
  `],
})
export class DossierDealComponent {
  readonly dossierId = input.required<number>();
  /** Statut du dossier : un changement peut convertir le lead ou ouvrir un compte. */
  readonly status = input<string | null | undefined>(null);

  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly deal = signal<Deal | null>(null);
  readonly campaigns = signal<Campaign[]>([]);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly kinds = DEAL_KIND;
  readonly name = contactName;
  readonly role = contactRole;
  readonly initials = initials;
  readonly accountKind = ACCOUNT_KIND;
  readonly accountStatus = ACCOUNT_STATUS;
  readonly accountBadge = ACCOUNT_BADGE;
  /** Personnes du dossier (client du lead et personnes ajoutées), montrées tant que l'affaire n'existe pas. */
  readonly people = input<DossierPerson[]>([]);
  /** Personne choisie : le dossier montre ses accords. */
  readonly pick = output<PersonPick>();
  /** « Ajouter une personne » : le dossier ouvre son formulaire. */
  readonly add = output<void>();
  readonly title = computed(() => {
    const k = this.deal()?.kind;
    return `${k === 'MANDATE' ? 'Propriétaires' : k === 'RENTAL' ? 'Locataires' : k === 'PURCHASE' ? 'Acheteurs' : 'Clients'} et intervenants`;
  });

  /** Avant l'affaire : le contact choisi tient lieu de client du lead. */
  before(d: Deal): DossierPerson[] {
    return d.contact ? this.people().filter((p) => !p.main) : this.people();
  }

  mainRole(kind: DealKind | null): string {
    return kind === 'MANDATE' ? 'Propriétaire' : kind === 'RENTAL' ? 'Locataire' : kind === 'PURCHASE' ? 'Acheteur' : kind === 'B2B' ? 'Prospect' : 'Client';
  }

  constructor() {
    this.api.campaigns('', 0, 100).subscribe({ next: (r) => this.campaigns.set(r.content), error: () => this.campaigns.set([]) });
    effect(() => { this.status(); this.load(this.dossierId()); });
  }

  load(id: number): void {
    this.api.deal(id).subscribe({
      next: (d) => { if (id === this.dossierId()) { this.failed.set(false); this.deal.set(d); } },
      error: () => { this.deal.set(null); this.failed.set(true); },
    });
  }

  listed(id: number): boolean { return this.campaigns().some((c) => c.id === id); }

  campaign(e: Event): void {
    const select = e.target as HTMLSelectElement;
    this.busy.set(true);
    this.api.chooseCampaign(this.dossierId(), Number(select.value) || null).subscribe({
      next: (d) => { this.busy.set(false); this.deal.set(d); this.toasts.success('Campagne enregistrée'); },
      error: (err) => {
        this.busy.set(false);
        select.value = String(this.deal()?.campaign?.id ?? '');
        this.toasts.error(serverMessage(err, 'La campagne n’a pas pu être enregistrée.'));
      },
    });
  }

  choose(c: Contact): void {
    this.busy.set(true);
    this.api.chooseContact(this.dossierId(), c.id).subscribe({
      next: (d) => { this.busy.set(false); this.deal.set(d); this.toasts.success(`Contact du dossier : ${contactName(c)}`); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Le contact n’a pas pu être choisi.')); },
    });
  }
}
