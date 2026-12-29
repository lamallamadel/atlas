import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsEmptyStateComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsToastService,
  FilterBarComponent,
  PageHeaderComponent,
} from '../../design-system';
import type { DsBadgeStatus, DsFilterOption } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { longDate, mad } from '../../services/billing-api.service';
import {
  AttributionRow,
  AttributionStatus,
  LegalStatus,
  PartnerCreate,
  PartnerRow,
  PartnerStatus,
  PayoutRow,
  ReferralApiService,
  ReferralRule,
  RewardRow,
} from '../../services/referral-api.service';

type Tab = 'attributions' | 'partenaires' | 'recompenses' | 'versements' | 'regles';
interface Badge { status: DsBadgeStatus; label: string }

export const ATTRIBUTION_BADGES: Record<AttributionStatus, Badge> = {
  EN_ATTENTE: { status: 'neutral', label: 'En attente' },
  QUALIFIEE: { status: 'info', label: 'Qualifiée' },
  REJETEE: { status: 'warning', label: 'Rejetée' },
  ANNULEE: { status: 'neutral', label: 'Annulée' },
};

export const PARTNER_BADGES: Record<PartnerStatus, Badge> = {
  CANDIDAT: { status: 'info', label: 'Candidature' },
  ACTIF: { status: 'success', label: 'Actif' },
  SUSPENDU: { status: 'warning', label: 'Suspendu' },
  REFUSE: { status: 'neutral', label: 'Refusé' },
  CLOS: { status: 'neutral', label: 'Clos' },
};

const SOURCES: Record<AttributionRow['source'], string> = {
  LIEN: 'Lien', CODE: 'Code tapé', DECLARATION: 'Déclaration', RECLAMATION: 'Réclamation',
};
const LEGAL: Record<LegalStatus, string> = {
  SOCIETE: 'Société', AUTO_ENTREPRENEUR: 'Auto-entrepreneur', PARTICULIER: 'Particulier',
};
const SIGNALS: Record<string, string> = {
  MEME_DOMAINE: 'Même domaine e-mail que le parrain',
  MEME_TELEPHONE: 'Même téléphone que le parrain',
  MEME_ICE: 'Même ICE que le parrain',
  MEME_RC: 'Même RC que le parrain',
  DEJA_CLIENTE: 'Agence déjà cliente',
  DEMO_ANTERIEURE: 'Demande de démo antérieure au parrainage',
};

/** Trimestre en cours au format 2027-T1. */
export function currentQuarter(now = new Date()): string {
  return `${now.getFullYear()}-T${Math.floor(now.getMonth() / 3) + 1}`;
}

/**
 * Plateforme → Parrainages (SF-14, phase 1), réservé à l'équipe Atlas : parrainages à valider,
 * déclarations et réclamations, partenaires (candidatures, contrat, suspension), mois offerts et
 * primes, versements trimestriels. Rien n'est payé d'ici : « Marquer versé » enregistre un virement
 * fait ailleurs, sur facture du partenaire.
 */
@Component({
  selector: 'app-referral-admin',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsInputComponent, DsSkeletonComponent, FilterBarComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack ra-page">
      <ds-page-header eyebrow="Plateforme" titleBefore="Parrainages et" titleAccent="partenaires"
        description="Parrainages à valider, partenaires, mois offerts et primes à verser. Aucun paiement ne part d’ici."></ds-page-header>

      <div class="ra-tabs" role="tablist" aria-label="Rubriques du parrainage">
        @for (t of tabs; track t.id) {
          <button type="button" role="tab" class="ra-tab" [class.ra-tab--active]="tab() === t.id"
            [attr.aria-selected]="tab() === t.id" (click)="open(t.id)">{{ t.label }}</button>
        }
      </div>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else {
        @switch (tab()) {
          @case ('attributions') {
            <div class="pro-bar">
              <ds-filter-bar label="des parrainages" [showSearch]="false" [filters]="states" [activeFilter]="statusFilter()" (filterChange)="filter($any($event))"></ds-filter-bar>
              <ds-button variant="ghost" size="sm" prefixIcon="plus" (dsClick)="declaring.set(!declaring())">Déclarer un parrainage</ds-button>
            </div>
            @if (declaring()) {
              <ds-card [pad]="true" elevation="xs">
                <form class="ra-form" (ngSubmit)="declare()" novalidate>
                  <label class="ra-field">Parrain
                    <select [(ngModel)]="decl.partnerId" name="partnerId">
                      <option [ngValue]="null">Choisir</option>
                      @for (p of activePartners(); track p.id) { <option [ngValue]="p.id">{{ p.companyName }}</option> }
                    </select>
                  </label>
                  <label class="ra-field">Type
                    <select [(ngModel)]="decl.source" name="source">
                      <option value="DECLARATION">Déclaration (avant l’inscription)</option>
                      <option value="RECLAMATION">Réclamation (agence déjà inscrite)</option>
                    </select>
                  </label>
                  <ds-input label="Numéro de la demande de démo" name="dossierId" [(ngModel)]="decl.dossierId"></ds-input>
                  <ds-input label="Identifiant de l’agence" name="orgId" [(ngModel)]="decl.orgId"></ds-input>
                  <ds-input label="Preuve (e-mail, échange, date)" name="proof" [(ngModel)]="decl.proof" [error]="formError()"></ds-input>
                  <div class="ra-row">
                    <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy() === 'declare'" [disabled]="!!busy()">Enregistrer</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="declaring.set(false)">Annuler</ds-button>
                  </div>
                </form>
              </ds-card>
            }
            @if (attributions().length === 0) {
              <ds-empty-state title="Aucun parrainage" description="Les parrainages arrivent par le lien, le code tapé dans la demande de démo ou une déclaration."></ds-empty-state>
            } @else {
              <ds-card [pad]="true" elevation="xs"><div class="ra-wrap">
                <table class="ra-table">
                  <caption class="sr-only">Parrainages</caption>
                  <thead><tr><th scope="col">Parrain</th><th scope="col">Agence ou prospect</th><th scope="col">Origine</th><th scope="col">État</th><th scope="col"><span class="sr-only">Actions</span></th></tr></thead>
                  <tbody>
                    @for (a of attributions(); track a.id) {
                      <tr>
                        <th scope="row"><span class="ra-name">{{ a.partnerName }}</span><span class="ra-sub">{{ a.partnerType === 'CLIENT' ? 'Agence cliente' : 'Partenaire' }}</span></th>
                        <td><span class="ra-name">{{ a.referredOrgName ?? a.leadName ?? '—' }}</span>
                          <span class="ra-sub">{{ a.referredOrgId ? 'Agence inscrite' : (a.leadEmail ?? '') }}</span>
                          @if (a.referredOrgId) { <span class="ra-sub">{{ a.paidMonths }} mois payé{{ a.paidMonths > 1 ? 's' : '' }}{{ a.annualPaidAt ? ', année payée' : '' }}</span> }</td>
                        <td>{{ source(a) }}<span class="ra-sub">{{ date(a.firstClickAt ?? a.createdAt) }}</span></td>
                        <td><ds-badge [status]="attrBadge(a).status" size="sm">{{ attrBadge(a).label }}</ds-badge>
                          @if (a.rewardStatus) { <span class="ra-sub">Récompense : {{ rewardLabel(a.rewardStatus) }}</span> }
                          @if (a.reason) { <span class="ra-sub">{{ a.reason }}</span> }
                          @for (s of a.signals; track s) { <span class="ra-signal">{{ signalLabel(s) }}</span> }</td>
                        <td><div class="ra-actions">
                          @if (pending()?.id === a.id && pending()?.kind === 'link') {
                            <form class="ra-form" (ngSubmit)="link(a)" novalidate>
                              <ds-input label="Identifiant de l’agence" name="org" [(ngModel)]="note" [error]="formError()"></ds-input>
                              <div class="ra-row"><ds-button variant="marine" size="sm" nativeType="submit" [disabled]="!!busy()">Relier</ds-button>
                                <ds-button variant="ghost" size="sm" (dsClick)="pending.set(null)">Annuler</ds-button></div>
                            </form>
                          } @else if (pending()?.id === a.id && pending()?.kind === 'reject') {
                            <form class="ra-form" (ngSubmit)="reject(a)" novalidate>
                              <ds-input label="Motif" name="motif" [(ngModel)]="note" [error]="formError()"></ds-input>
                              <div class="ra-row"><ds-button variant="danger" size="sm" nativeType="submit" [disabled]="!!busy()">Rejeter</ds-button>
                                <ds-button variant="ghost" size="sm" (dsClick)="pending.set(null)">Annuler</ds-button></div>
                            </form>
                          } @else {
                            @if (a.status === 'QUALIFIEE' && !a.rewardId) {
                              <ds-button variant="marine" size="sm" [loading]="busy() === 'validate:' + a.id" [disabled]="!!busy()" (dsClick)="validate(a)">Valider</ds-button>
                            }
                            @if (!a.referredOrgId && a.status === 'EN_ATTENTE') {
                              <ds-button variant="ghost" size="sm" (dsClick)="ask(a.id, 'link')">Relier une agence</ds-button>
                            }
                            @if (a.status === 'EN_ATTENTE' || a.status === 'QUALIFIEE') {
                              <ds-button variant="ghost" size="sm" (dsClick)="ask(a.id, 'reject')">Rejeter</ds-button>
                            }
                          }
                        </div></td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div></ds-card>
            }
          }

          @case ('partenaires') {
            <div class="ra-bar">
              <ds-button variant="ghost" size="sm" prefixIcon="plus" (dsClick)="creating.set(!creating())">Ajouter un partenaire</ds-button>
            </div>
            @if (creating()) {
              <ds-card [pad]="true" elevation="xs">
                <form class="ra-form ra-grid" (ngSubmit)="createPartner()" novalidate>
                  <ds-input label="Raison sociale" name="companyName" [(ngModel)]="partner.companyName"></ds-input>
                  <label class="ra-field">Statut juridique
                    <select [(ngModel)]="partner.legalStatus" name="legalStatus">
                      <option value="SOCIETE">Société</option>
                      <option value="AUTO_ENTREPRENEUR">Auto-entrepreneur</option>
                    </select>
                  </label>
                  <ds-input label="ICE" name="ice" [(ngModel)]="partner.ice"></ds-input>
                  <ds-input label="RC" name="rc" [(ngModel)]="partner.rc"></ds-input>
                  <ds-input label="Contact" name="contactName" [(ngModel)]="partner.contactName"></ds-input>
                  <ds-input label="E-mail" type="email" name="email" [(ngModel)]="partner.email"></ds-input>
                  <ds-input label="Téléphone" name="phone" [(ngModel)]="partner.phone"></ds-input>
                  <ds-input label="Ville" name="city" [(ngModel)]="partner.city" [error]="formError()"></ds-input>
                  <div class="ra-row">
                    <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy() === 'partner'" [disabled]="!!busy()">Enregistrer la candidature</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="creating.set(false)">Annuler</ds-button>
                  </div>
                </form>
              </ds-card>
            }
            @if (partners().length === 0) {
              <ds-empty-state title="Aucun partenaire" description="Les candidatures de la page Partenaires de la vitrine arrivent ici."></ds-empty-state>
            } @else {
              <ds-card [pad]="true" elevation="xs"><div class="ra-wrap">
                <table class="ra-table">
                  <caption class="sr-only">Partenaires</caption>
                  <thead><tr><th scope="col">Partenaire</th><th scope="col">Contact</th><th scope="col">Code</th><th scope="col">État</th><th scope="col"><span class="sr-only">Actions</span></th></tr></thead>
                  <tbody>
                    @for (p of partners(); track p.id) {
                      <tr>
                        <th scope="row"><span class="ra-name">{{ p.companyName }}</span>
                          <span class="ra-sub">{{ p.type === 'CLIENT' ? 'Agence cliente' : legal(p.legalStatus) }}{{ p.ice ? ' · ICE ' + p.ice : '' }}</span>
                          @if (p.pitch) { <span class="ra-sub">{{ p.pitch }}</span> }</th>
                        <td>{{ p.contactName ?? '—' }}<span class="ra-sub">{{ p.contactEmail ?? '' }}</span><span class="ra-sub">{{ p.contactPhone ?? '' }}</span></td>
                        <td><span class="ra-mono">{{ p.code ?? '—' }}</span><span class="ra-sub">{{ p.attributions }} parrainage{{ p.attributions > 1 ? 's' : '' }}</span></td>
                        <td><ds-badge [status]="partnerBadge(p).status" size="sm">{{ partnerBadge(p).label }}</ds-badge>
                          @if (p.contractDate) { <span class="ra-sub">Contrat du {{ date(p.contractDate) }}</span> }
                          @if (p.statusReason) { <span class="ra-sub">{{ p.statusReason }}</span> }</td>
                        <td><div class="ra-actions">
                          @if (p.type === 'PARTENAIRE') {
                            @if (pending()?.id === p.id && pending()?.kind === 'accept') {
                              <form class="ra-form" (ngSubmit)="setPartner(p, 'ACTIF')" novalidate>
                                <ds-input label="Contrat signé le" type="date" name="contract" [(ngModel)]="day" [error]="formError()"></ds-input>
                                <div class="ra-row"><ds-button variant="marine" size="sm" nativeType="submit" [disabled]="!!busy()">Activer</ds-button>
                                  <ds-button variant="ghost" size="sm" (dsClick)="pending.set(null)">Annuler</ds-button></div>
                              </form>
                            } @else if (pending()?.id === p.id && (pending()?.kind === 'refuse' || pending()?.kind === 'suspend')) {
                              <form class="ra-form" (ngSubmit)="setPartner(p, pending()?.kind === 'refuse' ? 'REFUSE' : 'SUSPENDU')" novalidate>
                                <ds-input label="Motif" name="motif" [(ngModel)]="note" [error]="formError()"></ds-input>
                                <div class="ra-row"><ds-button variant="danger" size="sm" nativeType="submit" [disabled]="!!busy()">{{ pending()?.kind === 'refuse' ? 'Refuser' : 'Suspendre' }}</ds-button>
                                  <ds-button variant="ghost" size="sm" (dsClick)="pending.set(null)">Annuler</ds-button></div>
                              </form>
                            } @else {
                              @if (p.status === 'CANDIDAT') {
                                <ds-button variant="marine" size="sm" (dsClick)="ask(p.id, 'accept')">Accepter</ds-button>
                                <ds-button variant="ghost" size="sm" (dsClick)="ask(p.id, 'refuse')">Refuser</ds-button>
                              }
                              @if (p.status === 'ACTIF') {
                                <ds-button variant="ghost" size="sm" (dsClick)="ask(p.id, 'suspend')">Suspendre</ds-button>
                              }
                              @if (p.status === 'SUSPENDU') {
                                <ds-button variant="ghost" size="sm" [disabled]="!!busy()" (dsClick)="setPartner(p, 'ACTIF')">Réactiver</ds-button>
                              }
                              @if (p.status === 'ACTIF' || p.status === 'SUSPENDU') {
                                <ds-button variant="ghost" size="sm" [disabled]="!!busy()" (dsClick)="setPartner(p, 'CLOS')">Clore</ds-button>
                              }
                            }
                          }
                        </div></td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div></ds-card>
            }
          }

          @case ('recompenses') {
            @if (rewards().length === 0) {
              <ds-empty-state title="Aucune récompense" description="Un mois offert ou une prime apparaît ici dès qu’un parrainage est validé."></ds-empty-state>
            } @else {
              <ds-card [pad]="true" elevation="xs"><div class="ra-wrap">
                <table class="ra-table">
                  <caption class="sr-only">Mois offerts et primes</caption>
                  <thead><tr><th scope="col">Bénéficiaire</th><th scope="col">Récompense</th><th scope="col">Montant HT</th><th scope="col">État</th><th scope="col"><span class="sr-only">Actions</span></th></tr></thead>
                  <tbody>
                    @for (r of rewards(); track r.id) {
                      <tr>
                        <th scope="row">{{ r.partnerName }}</th>
                        <td>{{ r.type === 'AVOIR' ? 'Mois offert' : 'Prime' }}<span class="ra-sub">{{ r.plan ?? '' }}</span></td>
                        <td>{{ money(r.amountHtCents) }}</td>
                        <td>{{ rewardLabel(r.status) }}<span class="ra-sub">{{ r.acquiredAt ? 'Acquise le ' + date(r.acquiredAt) : '' }}</span>
                          @if (r.reason) { <span class="ra-sub">{{ r.reason }}</span> }</td>
                        <td><div class="ra-actions">
                          @if (pending()?.id === r.id && pending()?.kind === 'reclaim') {
                            <form class="ra-form" (ngSubmit)="reclaim(r)" novalidate>
                              <ds-input label="Motif" name="motif" [(ngModel)]="note" [error]="formError()"></ds-input>
                              <div class="ra-row"><ds-button variant="danger" size="sm" nativeType="submit" [disabled]="!!busy()">Reprendre</ds-button>
                                <ds-button variant="ghost" size="sm" (dsClick)="pending.set(null)">Annuler</ds-button></div>
                            </form>
                          } @else if (r.status === 'ACQUISE' || (r.status === 'VERSEE' && r.type === 'PRIME')) {
                            <ds-button variant="ghost" size="sm" (dsClick)="ask(r.id, 'reclaim')">Reprendre</ds-button>
                          }
                        </div></td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div></ds-card>
            }
          }

          @case ('versements') {
            <ds-card [pad]="true" elevation="xs">
              <form class="ra-bar" (ngSubmit)="prepare()" novalidate>
                <ds-input label="Trimestre (2027-T1)" name="trimestre" [(ngModel)]="quarter" [error]="formError()"></ds-input>
                <ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy() === 'prepare'" [disabled]="!!busy()">Préparer les versements</ds-button>
                <ds-button variant="ghost" size="sm" prefixIcon="download" [disabled]="!!busy()" (dsClick)="exportCsv()">Exporter (CSV)</ds-button>
              </form>
              @if (runMessage()) { <p class="ra-muted" role="status">{{ runMessage() }}</p> }
            </ds-card>
            @if (payouts().length === 0) {
              <ds-empty-state title="Aucun versement" description="Les primes acquises sont regroupées par trimestre, au-dessus du seuil de versement."></ds-empty-state>
            } @else {
              <ds-card [pad]="true" elevation="xs"><div class="ra-wrap">
                <table class="ra-table">
                  <caption class="sr-only">Versements</caption>
                  <thead><tr><th scope="col">Partenaire</th><th scope="col">Trimestre</th><th scope="col">HT</th><th scope="col">TVA</th><th scope="col">TTC</th><th scope="col">État</th><th scope="col"><span class="sr-only">Actions</span></th></tr></thead>
                  <tbody>
                    @for (v of payouts(); track v.id) {
                      <tr>
                        <th scope="row">{{ v.partnerName }}<span class="ra-sub">{{ legal(v.legalStatus) }}</span></th>
                        <td>{{ v.quarter }}</td>
                        <td>{{ money(v.totalHtCents) }}</td>
                        <td>{{ money(v.tvaCents) }}</td>
                        <td>{{ money(v.totalTtcCents) }}</td>
                        <td>{{ v.status === 'VERSE' ? 'Versé' : 'À verser' }}
                          @if (v.invoiceReference) { <span class="ra-sub">Facture {{ v.invoiceReference }}</span> }
                          @if (v.paidAt) { <span class="ra-sub">le {{ date(v.paidAt) }}</span> }</td>
                        <td><div class="ra-actions">
                          @if (v.status === 'PREPARE') {
                            @if (pending()?.id === v.id && pending()?.kind === 'paid') {
                              <form class="ra-form" (ngSubmit)="markPaid(v)" novalidate>
                                <ds-input label="Référence de la facture du partenaire" name="ref" [(ngModel)]="note" [error]="formError()"></ds-input>
                                <ds-input label="Virement fait le" type="date" name="paidOn" [(ngModel)]="day"></ds-input>
                                <div class="ra-row"><ds-button variant="marine" size="sm" nativeType="submit" [disabled]="!!busy()">Confirmer</ds-button>
                                  <ds-button variant="ghost" size="sm" (dsClick)="pending.set(null)">Annuler</ds-button></div>
                              </form>
                            } @else {
                              <ds-button variant="ghost" size="sm" (dsClick)="ask(v.id, 'paid')">Marquer versé</ds-button>
                            }
                          }
                        </div></td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div></ds-card>
            }
          }

          @case ('regles') {
            <ds-card [pad]="true" elevation="xs">
              <p class="ra-muted">Règles en vigueur, réglées côté serveur (atlas.referral.*). Elles restent à valider avec vous avant l’ouverture.</p>
              <dl class="ra-rules">
                @for (r of rules(); track r.key) { <div><dt>{{ r.label }}</dt><dd>{{ r.value }}</dd></div> }
              </dl>
            </ds-card>
          }
        }
      }
    </div>
  `,
  styles: [`
    .ra-tabs { display: flex; flex-wrap: wrap; gap: var(--ds-space-1); border-bottom: 1px solid var(--ds-border); }
    .ra-tab { padding: var(--ds-space-2) var(--ds-space-3); border: 0; border-bottom: 2px solid transparent; background: none; color: var(--ds-text-muted); font: inherit; font-size: var(--ds-text-sm); font-weight: 500; cursor: pointer; }
    .ra-tab:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ra-tab--active { color: var(--ds-marine); border-bottom-color: var(--ds-marine); font-weight: 600; }
    .ra-bar { display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-3); }
    .ra-form { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .ra-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-3); }
    .ra-field { display: flex; flex-direction: column; gap: var(--ds-space-1); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ra-field select { min-height: 40px; padding: 0 var(--ds-space-2); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text); font: inherit; }
    .ra-row { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .ra-wrap { overflow-x: auto; }
    .ra-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .ra-table th, .ra-table td { text-align: start; vertical-align: top; padding: var(--ds-space-3) var(--ds-space-2); border-bottom: 1px solid var(--ds-border); color: var(--ds-text); }
    .ra-table thead th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); }
    .ra-name { display: block; font-weight: 600; }
    .ra-sub { display: block; font-size: var(--ds-text-xs); font-weight: 400; color: var(--ds-text-muted); }
    .ra-signal { display: block; margin-top: var(--ds-space-1); font-size: var(--ds-text-xs); color: var(--ds-warning, var(--ds-text)); }
    .ra-mono { font-family: var(--ds-font-mono, monospace); }
    .ra-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ra-actions { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-2); min-width: 200px; }
    .ra-rules { margin: var(--ds-space-3) 0 0; display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: var(--ds-space-3); }
    .ra-rules dt { font-size: var(--ds-text-xs); font-weight: 600; text-transform: uppercase; letter-spacing: 0.6px; color: var(--ds-text-muted); }
    .ra-rules dd { margin: var(--ds-space-1) 0 0; color: var(--ds-text); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `],
})
export class ReferralAdminComponent {
  private readonly api = inject(ReferralApiService);
  private readonly toast = inject(DsToastService);

  readonly tabs: { id: Tab; label: string }[] = [
    { id: 'attributions', label: 'Parrainages' },
    { id: 'partenaires', label: 'Partenaires' },
    { id: 'recompenses', label: 'Récompenses' },
    { id: 'versements', label: 'Versements' },
    { id: 'regles', label: 'Règles' },
  ];

  readonly tab = signal<Tab>('attributions');
  readonly loading = signal(true);
  readonly busy = signal<string | null>(null);
  readonly formError = signal<string | null>(null);
  readonly pending = signal<{ id: number; kind: string } | null>(null);
  readonly declaring = signal(false);
  readonly creating = signal(false);
  readonly states: DsFilterOption[] = [
    { value: '', label: 'Tous' }, { value: 'EN_ATTENTE', label: 'En attente' }, { value: 'QUALIFIEE', label: 'Qualifiées' }, { value: 'REJETEE', label: 'Rejetées' },
  ];
  readonly statusFilter = signal<AttributionStatus | ''>('');
  readonly runMessage = signal<string | null>(null);

  readonly attributions = signal<AttributionRow[]>([]);
  readonly partners = signal<PartnerRow[]>([]);
  readonly rewards = signal<RewardRow[]>([]);
  readonly payouts = signal<PayoutRow[]>([]);
  readonly rules = signal<ReferralRule[]>([]);
  readonly activePartners = computed(() => this.partners().filter((p) => p.status === 'ACTIF'));

  note = '';
  day = new Date().toISOString().slice(0, 10);
  quarter = currentQuarter();
  decl: { partnerId: number | null; source: 'DECLARATION' | 'RECLAMATION'; dossierId: string; orgId: string; proof: string } = this.emptyDeclaration();
  partner: PartnerCreate = this.emptyPartner();

  constructor() {
    this.loadAttributions();
    this.api.partners().subscribe({ next: (rows) => this.partners.set(rows), error: () => this.partners.set([]) });
  }

  open(tab: Tab): void {
    this.tab.set(tab);
    this.pending.set(null);
    this.formError.set(null);
    if (tab === 'recompenses') this.api.rewards().subscribe({ next: (r) => this.rewards.set(r), error: () => this.rewards.set([]) });
    if (tab === 'versements') this.api.payouts().subscribe({ next: (r) => this.payouts.set(r), error: () => this.payouts.set([]) });
    if (tab === 'regles') this.api.rules().subscribe({ next: (r) => this.rules.set(r), error: () => this.rules.set([]) });
    if (tab === 'partenaires') this.api.partners().subscribe({ next: (r) => this.partners.set(r), error: () => this.partners.set([]) });
  }

  filter(status: AttributionStatus | ''): void {
    this.statusFilter.set(status);
    this.loadAttributions();
  }

  private loadAttributions(): void {
    this.api.attributions(this.statusFilter()).subscribe({
      next: (rows) => { this.attributions.set(rows); this.loading.set(false); },
      error: (err) => { this.loading.set(false); this.toast.error(serverMessage(err, 'Les parrainages n’ont pas pu être chargés.')); },
    });
  }

  ask(id: number, kind: string): void {
    this.note = '';
    this.day = new Date().toISOString().slice(0, 10);
    this.formError.set(null);
    this.pending.set({ id, kind });
  }

  declare(): void {
    const d = this.decl;
    if (!d.partnerId) { this.formError.set('Choisissez le parrain.'); return; }
    if (!d.proof.trim()) { this.formError.set('Indiquez la preuve du parrainage.'); return; }
    const dossierId = Number(d.dossierId.trim());
    this.run('declare', this.api.declare({
      partnerId: d.partnerId,
      source: d.source,
      dossierId: d.dossierId.trim() && Number.isFinite(dossierId) ? dossierId : null,
      orgId: d.orgId.trim() || null,
      proof: d.proof.trim(),
    }), (row: AttributionRow) => {
      this.attributions.update((list) => [row, ...list]);
      this.declaring.set(false);
      this.decl = this.emptyDeclaration();
      this.toast.success('Parrainage enregistré.');
    });
  }

  link(a: AttributionRow): void {
    if (!this.note.trim()) { this.formError.set('Indiquez l’identifiant de l’agence.'); return; }
    this.run('link:' + a.id, this.api.linkAgency(a.id, this.note.trim()), (row: AttributionRow) => this.replaceAttribution(row, 'Agence reliée.'));
  }

  validate(a: AttributionRow): void {
    this.run('validate:' + a.id, this.api.validate(a.id), (row: AttributionRow) => this.replaceAttribution(row, 'Parrainage validé : la récompense est acquise.'));
  }

  reject(a: AttributionRow): void {
    if (!this.note.trim()) { this.formError.set('Indiquez le motif.'); return; }
    this.run('reject:' + a.id, this.api.reject(a.id, this.note.trim()), (row: AttributionRow) => this.replaceAttribution(row, 'Parrainage rejeté.'));
  }

  createPartner(): void {
    const p = this.partner;
    if (!p.companyName.trim() || !p.contactName.trim() || !p.email.trim()) {
      this.formError.set('Raison sociale, contact et e-mail sont obligatoires.');
      return;
    }
    if (!/^\d{15}$/.test(p.ice.replace(/\s/g, ''))) {
      this.formError.set('Indiquez l’ICE du partenaire (15 chiffres).');
      return;
    }
    this.run('partner', this.api.createPartner(p), (row: PartnerRow) => {
      this.partners.update((list) => [row, ...list]);
      this.creating.set(false);
      this.partner = this.emptyPartner();
      this.toast.success('Candidature enregistrée.');
    });
  }

  setPartner(p: PartnerRow, status: PartnerStatus): void {
    const needsReason = status === 'REFUSE' || status === 'SUSPENDU';
    if (needsReason && !this.note.trim()) { this.formError.set('Indiquez le motif.'); return; }
    const contractDate = status === 'ACTIF' && p.status === 'CANDIDAT' ? this.day || null : null;
    if (status === 'ACTIF' && p.status === 'CANDIDAT' && !contractDate) { this.formError.set('Indiquez la date du contrat signé.'); return; }
    this.run('partner:' + p.id, this.api.updatePartner(p.id, { status, reason: needsReason ? this.note.trim() : null, contractDate }), (row: PartnerRow) => {
      this.partners.update((list) => list.map((x) => (x.id === row.id ? row : x)));
      this.toast.success(`${row.companyName} : ${PARTNER_BADGES[row.status].label.toLowerCase()}.`);
    });
  }

  reclaim(r: RewardRow): void {
    if (!this.note.trim()) { this.formError.set('Indiquez le motif.'); return; }
    this.run('reclaim:' + r.id, this.api.reclaim(r.id, this.note.trim()), (row: RewardRow) => {
      this.rewards.update((list) => list.map((x) => (x.id === row.id ? row : x)));
      this.toast.success('Récompense reprise.');
    });
  }

  prepare(): void {
    if (!/^\d{4}-[TQ][1-4]$/i.test(this.quarter.trim())) { this.formError.set('Trimestre au format 2027-T1.'); return; }
    this.run('prepare', this.api.preparePayouts(this.quarter.trim()), (run: { quarter: string; payouts: PayoutRow[]; message: string | null }) => {
      this.quarter = run.quarter;
      this.runMessage.set(run.message ?? `${run.payouts.length} versement${run.payouts.length > 1 ? 's' : ''} préparé${run.payouts.length > 1 ? 's' : ''} pour ${run.quarter}.`);
      this.api.payouts().subscribe({ next: (r) => this.payouts.set(r) });
    });
  }

  exportCsv(): void {
    const q = this.quarter.trim();
    this.run('export', this.api.exportPayouts(q), (blob: Blob) => {
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `versements-parrainage-${q}.csv`;
      a.click();
      URL.revokeObjectURL(url);
    });
  }

  markPaid(v: PayoutRow): void {
    if (!this.note.trim()) { this.formError.set('Indiquez la référence de la facture du partenaire.'); return; }
    this.run('paid:' + v.id, this.api.markPaid(v.id, this.note.trim(), this.day), (row: PayoutRow) => {
      this.payouts.update((list) => list.map((x) => (x.id === row.id ? row : x)));
      this.toast.success(`Versement enregistré pour ${row.partnerName}.`);
    });
  }

  /** Un appel à la fois : bouton occupé, erreur du serveur sous le formulaire ouvert. */
  private run<T>(key: string, call: Observable<T>, done: (value: T) => void): void {
    this.busy.set(key);
    this.formError.set(null);
    call.subscribe({
      next: (value) => { this.busy.set(null); this.pending.set(null); done(value); },
      error: (err) => {
        this.busy.set(null);
        const msg = serverMessage(err, 'L’action n’a pas pu être enregistrée.');
        if (this.pending() || this.declaring() || this.creating() || key === 'prepare') this.formError.set(msg);
        else this.toast.error(msg);
      },
    });
  }

  private replaceAttribution(row: AttributionRow, done: string): void {
    this.attributions.update((list) => list.map((x) => (x.id === row.id ? row : x)));
    this.toast.success(done);
  }

  private emptyDeclaration() {
    return { partnerId: null as number | null, source: 'DECLARATION' as const, dossierId: '', orgId: '', proof: '' };
  }

  private emptyPartner(): PartnerCreate {
    return { companyName: '', legalStatus: 'SOCIETE', ice: '', rc: '', contactName: '', email: '', phone: '', city: '', pitch: '' };
  }

  attrBadge(a: AttributionRow): Badge { return ATTRIBUTION_BADGES[a.status]; }
  partnerBadge(p: PartnerRow): Badge { return PARTNER_BADGES[p.status]; }
  source(a: AttributionRow): string { return SOURCES[a.source]; }
  legal(l: LegalStatus | null): string { return l ? LEGAL[l] : '—'; }
  signalLabel(code: string): string { return SIGNALS[code] ?? code; }
  rewardLabel(s: RewardRow['status']): string {
    return { EN_ATTENTE: 'En attente', ACQUISE: 'Acquise', VERSEE: 'Versée ou déduite', REPRISE: 'Reprise' }[s];
  }
  money(c: number): string { return mad(c); }
  date(iso: string | null): string { return longDate(iso); }
}
