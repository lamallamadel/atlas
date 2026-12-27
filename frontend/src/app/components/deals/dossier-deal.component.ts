import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { Campaign, Contact, Deal, PeopleApiService } from '../../services/people-api.service';
import { DEAL_KIND, contactName, contactRole } from '../../utils/people-view';
import { serverMessage } from '../annonce-publication-panel.component';
import { AccountListComponent } from './account-list.component';

/**
 * « Client et comptes » du dossier : la personne, l'affaire et ce que l'agence gère. Quand un contact
 * connu a le même téléphone ou le même e-mail, l'agent dit si c'est la même personne ; Atlas ne
 * fusionne jamais seul.
 */
@Component({
  selector: 'app-dossier-deal',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, RouterLink, DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective, AccountListComponent],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section aria-labelledby="dl-title">
        <h2 class="dl-title" id="dl-title">Client et comptes</h2>
        @if (deal(); as d) {
          @if (d.contact) {
            <p class="dl-line"><a [routerLink]="['/pro/contacts', d.contact.id]">{{ name(d.contact) }}</a>@if (d.kind) { <span class="dl-muted"> · {{ kinds[d.kind] }}</span> }</p>
          }
          @if (d.sale; as s) {
            <p class="dl-line">Conclu à <strong>{{ s.finalPrice | number:'1.0-2' }} MAD{{ d.kind === 'RENTAL' ? ' par mois' : '' }}</strong> le {{ s.closedOn | date:'d MMMM y' }}@if (s.annonceId) {<span class="dl-muted"> · </span><a [routerLink]="['/pro/annonces', s.annonceId]">{{ s.title || 'Annonce n° ' + s.annonceId }}</a>}</p>
          }
          @if (!d.converted) {
            <p class="dl-muted">Le contact et l’affaire se créent quand le dossier est qualifié{{ d.contact ? ', avec ce contact' : '' }}.</p>
          }
          @for (o of d.others; track o.contact.id + o.role) {
            <p class="dl-line"><a [routerLink]="['/pro/contacts', o.contact.id]">{{ name(o.contact) }}</a><span class="dl-muted"> · {{ role(o.role) }}</span></p>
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
            <app-account-list [accounts]="d.accounts" [showDossier]="false" (changed)="load(dossierId())"></app-account-list>
          } @else if (d.converted && d.kind !== 'B2B') {
            <p class="dl-muted">{{ d.kind === 'MANDATE' ? 'Aucun compte.' : 'Le compte s’ouvrira quand l’affaire sera gagnée.' }}</p>
          }
        } @else if (failed()) {
          <p class="dl-muted" role="alert">Le client n’a pas pu être chargé.</p>
        } @else {
          <ds-skeleton variant="rect" width="100%" height="72px"></ds-skeleton>
        }
      </section>
    </ds-card>
  `,
  styles: [`
    .dl-title { margin: 0 0 8px; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .dl-line { margin: 0 0 8px; font-size: 14px; overflow-wrap: anywhere; }
    .dl-muted { margin: 0 0 8px; font-size: 14px; line-height: 1.5; color: var(--ds-text-muted); }
    .dl-campaign { margin-bottom: 12px; }
    .dl-known { padding: 12px; margin-bottom: 8px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); }
    .dl-candidate { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; font-size: 14px; }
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
