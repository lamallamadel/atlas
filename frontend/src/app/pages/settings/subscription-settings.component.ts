import { ChangeDetectionStrategy, Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import {
  AccessState,
  BillingApiService,
  BillingPeriod,
  InvoiceRow,
  PaymentMethod,
  PlanCode,
  PlanOffer,
  SubscriptionView,
  daysUntil,
  longDate,
  founderApplies,
  mad,
  quote,
  MessageQuotaStatus,
} from '../../services/billing-api.service';
import { REFERRAL_ENABLED, ReferralApiService, ReferralSubscriptionInfo } from '../../services/referral-api.service';

interface Badge { status: DsBadgeStatus; label: string }

export const ACCESS_BADGES: Record<AccessState, Badge> = {
  TRIAL: { status: 'info', label: 'Essai gratuit' },
  ACTIVE: { status: 'success', label: 'Abonnement actif' },
  PAYMENT_DUE: { status: 'warning', label: 'Paiement attendu' },
  READ_ONLY: { status: 'error', label: 'Lecture seule' },
  COMPLIMENTARY: { status: 'success', label: 'Accès offert' },
};

const INVOICE_BADGES: Record<InvoiceRow['status'], Badge> = {
  OPEN: { status: 'warning', label: 'À payer' },
  PAID: { status: 'success', label: 'Payée' },
  VOID: { status: 'neutral', label: 'Annulée' },
};

const PLAN_LABELS: Record<PlanCode, string> = { ESSENTIEL: 'Essentiel', AGENCE: 'Agence', PREMIUM: 'Premium', RESEAU: 'Réseau' };

/** Garde contre une faute de frappe (serveur : `Plan.MAX_SEATS`) ; aucun plafond n'est décidé. */
export const MAX_SEATS = 999;

/** Ce qui distingue un niveau, en une ligne (grille du 2026-12-29). */
export const PLAN_SUMMARIES: Record<PlanCode, string> = {
  ESSENTIEL: 'CRM, annonces, WhatsApp, bourse aux mandats, signature et IA rapide',
  AGENCE: 'En plus : photos lues par l’IA, espace client, logo et couleurs, gagnés et perdus, API',
  PREMIUM: 'En plus : IA avancée, domaine propre, parcours par agent, programmes neufs',
  RESEAU: 'En plus : plusieurs agences, visio d’équipe, applications privées, journal d’audit',
};

/**
 * Paramètres → Agence → Abonnement (lot 5) : état de l'essai ou de l'abonnement, choix du niveau
 * (Essentiel, Agence, Premium, Réseau, grille par utilisateur du 2026-12-29) et du nombre
 * d'utilisateurs, au mois ou à l'année, paiement par carte (Stripe) ou par virement, factures.
 * L'administrateur choisit ; les managers consultent.
 */
@Component({
  selector: 'app-subscription-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent],
  template: `
    @if (loading()) {
      <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="60%"></ds-skeleton><ds-skeleton variant="text" width="40%"></ds-skeleton></ds-card>
    } @else if (view(); as v) {
      @if (returning()) {
        <p class="sb-note sb-note--info" role="status">
          Paiement enregistré par Stripe. Votre abonnement s’active dès la confirmation de Stripe, en général en quelques secondes.
        </p>
      }

      @if (referral(); as r) {
        @if (r.referralTrial && r.trialEndsAt) {
          <p class="sb-note sb-note--info" role="status">
            Essai de {{ r.referredBy ? 'parrainage, grâce à ' + r.referredBy : 'parrainage' }} : jusqu’au {{ date(r.trialEndsAt) }}.
          </p>
        }
        @if (r.pendingCredits > 0) {
          <p class="sb-note sb-note--info" role="status">
            Parrainage : {{ r.pendingCredits }} mois offert{{ r.pendingCredits > 1 ? 's' : '' }} à déduire de vos prochaines factures.
            <a routerLink="../parrainage">Voir le parrainage</a>
          </p>
        }
      }

      <ds-card [pad]="true" elevation="xs">
        <div class="sb-card">
          <div class="sb-head">
            <h3 class="sb-title">Votre abonnement</h3>
            <ds-badge [status]="badge().status">{{ badge().label }}</ds-badge>
          </div>
          <p class="sb-lead">{{ headline() }}</p>
          @if (detail(); as d) { <p class="sb-muted">{{ d }}</p> }
          <dl class="sb-facts">
            @if (v.plan) {
              <div><dt>Niveau</dt><dd>{{ planLabel(v.plan) }} · {{ v.period === 'ANNUAL' ? 'annuel' : 'mensuel' }}</dd></div>
              <div><dt>Paiement</dt><dd>{{ v.method === 'CARD' ? 'Carte bancaire' : 'Virement sur facture' }}</dd></div>
            }
            @if (v.seats !== null || v.members !== null) {
              <div><dt>Utilisateurs</dt><dd>{{ usersLabel() }}</dd></div>
            }
          </dl>
          @if (v.state === 'READ_ONLY') {
            <p class="sb-note sb-note--error">
              Vos données restent visibles et vos annonces en ligne ; les demandes de vos clients continuent d’arriver.
              Créer et modifier reprend dès le paiement reçu.
            </p>
          }
          @if (v.canManage && v.plan && v.state !== 'COMPLIMENTARY') {
            <div class="sb-actions">
              @if (v.cancelAtPeriodEnd) {
                <ds-button variant="ghost" size="sm" [loading]="busy() === 'resume'" [disabled]="!!busy()" (dsClick)="resume()">Annuler la résiliation</ds-button>
              } @else if (confirmCancel()) {
                <div class="sb-confirm" role="group" aria-label="Confirmer la résiliation">
                  <p class="sb-muted">L’accès reste complet jusqu’au {{ date(v.coveredUntil) }}, puis l’agence passe en lecture seule. Vous pourrez revenir sur votre décision d’ici là.</p>
                  <div class="sb-actions">
                    <ds-button variant="danger" size="sm" [loading]="busy() === 'cancel'" [disabled]="!!busy()" (dsClick)="cancel()">Résilier</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="confirmCancel.set(false)">Garder l’abonnement</ds-button>
                  </div>
                </div>
              } @else {
                <ds-button variant="ghost" size="sm" (dsClick)="confirmCancel.set(true)">Résilier l’abonnement</ds-button>
              }
            </div>
          }
        </div>
      </ds-card>

      @if (v.openInvoice; as inv) {
        <ds-card [pad]="true" elevation="xs">
          <div class="sb-card">
            <div class="sb-head">
              <h3 class="sb-title">Facture {{ inv.number }} à régler</h3>
              <ds-badge status="warning">À payer</ds-badge>
            </div>
            <p class="sb-lead"><strong>{{ money(inv.amountTtcCents) }} TTC</strong> avant le {{ date(inv.dueAt) }}</p>
            @if (v.transfer; as t) {
              <dl class="sb-bank">
                <div><dt>Bénéficiaire</dt><dd>{{ t.holder }}</dd></div>
                @if (t.bankName) { <div><dt>Banque</dt><dd>{{ t.bankName }}</dd></div> }
                <div><dt>RIB</dt><dd class="sb-mono"><bdi dir="ltr">{{ t.rib }}</bdi>
                  <ds-button variant="ghost" size="sm" prefixIcon="copy" [ariaLabel]="'Copier le RIB'" (dsClick)="copy(t.rib, 'RIB copié.')">Copier</ds-button></dd></div>
                @if (t.swift) { <div><dt>SWIFT</dt><dd class="sb-mono">{{ t.swift }}</dd></div> }
                <div><dt>Motif du virement</dt><dd class="sb-mono">{{ inv.number }}
                  <ds-button variant="ghost" size="sm" prefixIcon="copy" [ariaLabel]="'Copier le motif du virement'" (dsClick)="copy(inv.number, 'Motif copié.')">Copier</ds-button></dd></div>
              </dl>
              <p class="sb-muted">Indiquez le numéro de facture en motif : l’équipe Atlas rapproche votre virement et vous prévient dès réception.</p>
            }
            <div class="sb-actions">
              <ds-button variant="ghost" size="sm" prefixIcon="file-pdf" [loading]="printing() === inv.id" [disabled]="printing() !== null" (dsClick)="print(inv.id)">Imprimer la facture</ds-button>
            </div>
          </div>
        </ds-card>
      }

      @if (v.canManage && v.state !== 'COMPLIMENTARY') {
        <ds-card [pad]="true" elevation="xs">
          <form class="sb-card" (ngSubmit)="submit()" novalidate>
            <div class="sb-head">
              <h3 class="sb-title">{{ v.plan ? 'Changer d’offre' : 'Choisir votre offre' }}</h3>
            </div>
            <p class="sb-muted">
              Prix par utilisateur et par mois : vous payez le prix du niveau multiplié par vos utilisateurs. Les niveaux diffèrent par leurs fonctions et leurs quotas. Prix hors taxes, TVA de {{ v.tvaPercent }} % en plus.
              @if (v.plan) { Un changement s’applique à la prochaine échéance. }
            </p>
            @if (founder()) {
              <p class="sb-founder">
                <strong>Prix fondateur</strong> : −{{ v.founderDiscountPercent }} % sur vos 12 premiers mois payés{{ v.founderUntil ? ', jusqu’au ' + date(v.founderUntil) : '' }}.
              </p>
            }

            <fieldset class="sb-period">
              <legend class="sr-only">Durée de l’abonnement</legend>
              <label class="sb-seg" [class.sb-seg--on]="period() === 'MONTHLY'">
                <input type="radio" name="period" value="MONTHLY" [checked]="period() === 'MONTHLY'" (change)="period.set('MONTHLY')"> Mensuel
              </label>
              <label class="sb-seg" [class.sb-seg--on]="period() === 'ANNUAL'">
                <input type="radio" name="period" value="ANNUAL" [checked]="period() === 'ANNUAL'" (change)="period.set('ANNUAL')"> Annuel <span class="sb-save">−{{ v.annualDiscountPercent }} %</span>
              </label>
            </fieldset>

            <fieldset class="sb-plans">
              <legend class="sr-only">Niveau</legend>
              @for (p of v.plans; track p.plan) {
                <label class="sb-plan" [class.sb-plan--on]="plan() === p.plan">
                  <input type="radio" name="plan" class="sr-only" [value]="p.plan" [checked]="plan() === p.plan" (change)="plan.set(p.plan)">
                  @if (p.plan === 'AGENCE') { <span class="sb-plan__tag">Recommandé</span> }
                  <span class="sb-plan__name">{{ p.label }}</span>
                  <span class="sb-plan__price">{{ money(period() === 'ANNUAL' ? p.seatAnnualMonthlyHtCents : p.seatMonthlyHtCents) }}</span>
                  <span class="sb-plan__unit">HT par utilisateur et par mois</span>
                  <span class="sb-plan__users">{{ summary(p.plan) }}</span>
                  <span class="sb-plan__note">{{ p.limits.messagesPerSeat }} messages WhatsApp et {{ p.limits.aiRequestsPerSeat }} demandes à l’IA par utilisateur et par mois</span>
                  @if (v.plan === p.plan) { <span class="sb-plan__note">Votre niveau actuel</span> }
                </label>
              }
            </fieldset>

            <div class="sb-extra">
              <label class="sb-label" for="sb-seats">Nombre d’utilisateurs</label>
              <div class="sb-stepper">
                <ds-button variant="ghost" size="sm" [ariaLabel]="'Un utilisateur de moins'" [disabled]="seats() <= 1" (dsClick)="setSeats(seats() - 1)">−</ds-button>
                <input id="sb-seats" class="sb-number" type="number" inputmode="numeric" min="1" [attr.max]="maxSeats" [ngModel]="seats()" name="seats" (ngModelChange)="setSeats($event)" aria-describedby="sb-seats-help">
                <ds-button variant="ghost" size="sm" [ariaLabel]="'Un utilisateur de plus'" [disabled]="seats() >= maxSeats" (dsClick)="setSeats(seats() + 1)">+</ds-button>
              </div>
              @if (offer(); as o) {
                <p id="sb-seats-help" class="sb-muted">{{ seats() }} × {{ money(period() === 'ANNUAL' ? o.seatAnnualMonthlyHtCents : o.seatMonthlyHtCents) }} HT par mois. Chaque utilisateur actif de l’agence compte.</p>
              }
              @if (tooFew(); as n) {
                <p class="sb-error" role="alert">Votre agence compte {{ n }} membres actifs : choisissez au moins {{ n }} utilisateurs, ou désactivez des comptes dans Équipe.</p>
              }
            </div>

            <fieldset class="sb-methods">
              <legend class="sb-label">Paiement</legend>
              <label class="sb-method" [class.sb-method--on]="method() === 'CARD'" [class.sb-method--off]="!v.cardAvailable">
                <input type="radio" name="method" value="CARD" [checked]="method() === 'CARD'" [disabled]="!v.cardAvailable" (change)="method.set('CARD')">
                <span><strong>Carte bancaire</strong>
                  <span class="sb-muted">{{ v.cardAvailable ? 'Prélèvement automatique à chaque échéance, sur la page sécurisée de Stripe.' : 'Bientôt disponible.' }}</span></span>
              </label>
              <label class="sb-method" [class.sb-method--on]="method() === 'TRANSFER'" [class.sb-method--off]="!v.transferAvailable">
                <input type="radio" name="method" value="TRANSFER" [checked]="method() === 'TRANSFER'" [disabled]="!v.transferAvailable" (change)="method.set('TRANSFER')">
                <span><strong>Virement</strong>
                  <span class="sb-muted">{{ v.transferAvailable ? 'Une facture à chaque échéance, avec le RIB d’Atlas.' : 'Bientôt disponible.' }}</span></span>
              </label>
            </fieldset>

            @if (total(); as t) {
              <dl class="sb-total" aria-live="polite">
                @if (t.founderDiscount) {
                  <div><dt>Prix fondateur −{{ v.founderDiscountPercent }} %</dt><dd>−{{ money(t.founderDiscount) }}</dd></div>
                }
                <div><dt>Total HT</dt><dd>{{ money(t.ht) }}</dd></div>
                <div><dt>TVA {{ v.tvaPercent }} %</dt><dd>{{ money(t.tva) }}</dd></div>
                <div class="sb-total__ttc"><dt>À payer {{ period() === 'ANNUAL' ? 'par an' : 'par mois' }}</dt><dd>{{ money(t.ttc) }} TTC</dd></div>
              </dl>
              <p class="sb-muted">{{ whenNote() }}</p>
            }
            @if (error()) { <p class="sb-error" role="alert">{{ error() }}</p> }
            <div class="sb-actions">
              <ds-button variant="marine" size="md" nativeType="submit" [loading]="busy() === 'choose'" [disabled]="!!busy() || !canSubmit()">
                {{ method() === 'CARD' ? 'Payer par carte' : 'Recevoir la facture' }}
              </ds-button>
            </div>
          </form>
        </ds-card>
      }

      @if (quota(); as q) {
        <ds-card [pad]="true" elevation="xs">
          <div class="sb-card">
            <h3 class="sb-title">Messages WhatsApp et SMS</h3>
            @if (q.counted) {
              <p class="sb-quota" data-testid="message-quota">{{ q.usedUnits }} sur {{ q.includedUnits + q.packUnits }} messages utilisés ce mois, {{ q.remainingUnits }} restants.</p>
              <p class="sb-muted">Un SMS compte pour {{ q.smsUnits }} messages. Les réponses dans les 24 h qui suivent le message d’un client ne sont pas comptées. Au-delà, l’équipe Atlas peut ajouter un pack de {{ q.packSize }} messages à {{ money(q.packPriceHtCents) }} HT.</p>
            } @else {
              <p class="sb-muted" data-testid="message-quota">Vos messages passent par vos propres comptes WhatsApp et SMS : ils vous sont facturés directement et ne sont pas comptés.</p>
            }
          </div>
        </ds-card>
      }

      <ds-card [pad]="true" elevation="xs">
        <div class="sb-card">
          <h3 class="sb-title">Factures</h3>
          @if (invoices().length === 0) {
            <p class="sb-muted">Aucune facture pour l’instant.</p>
          } @else {
            <div class="sb-table-wrap">
              <table class="sb-table">
                <caption class="sr-only">Factures de l’abonnement</caption>
                <thead><tr><th scope="col">Numéro</th><th scope="col">Période</th><th scope="col" class="sb-num">Montant TTC</th><th scope="col">État</th><th scope="col"><span class="sr-only">Action</span></th></tr></thead>
                <tbody>
                  @for (i of invoices(); track i.id) {
                    <tr>
                      <td class="sb-mono">{{ i.number }}</td>
                      <td>{{ i.planLabel }} · {{ shortDate(i.periodStart) }} – {{ shortDate(endDay(i.periodEnd)) }}</td>
                      <td class="sb-num">{{ money(i.amountTtcCents) }}</td>
                      <td><ds-badge [status]="invoiceBadge(i).status" size="sm">{{ invoiceBadge(i).label }}</ds-badge></td>
                      <td><ds-button variant="ghost" size="sm" [ariaLabel]="'Imprimer la facture ' + i.number" [loading]="printing() === i.id" [disabled]="printing() !== null" (dsClick)="print(i.id)">Imprimer</ds-button></td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </div>
      </ds-card>
    } @else if (loadError()) {
      <ds-card [pad]="true" elevation="xs"><p class="sb-error" role="alert">{{ loadError() }}</p></ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .sb-card { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .sb-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3); flex-wrap: wrap; }
    .sb-title { margin: 0; font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .sb-lead { margin: 0; font-size: var(--ds-text-base); color: var(--ds-text); }
    .sb-quota { margin: 0; font-weight: 600; }
    .sb-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .sb-error { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-error); }
    .sb-label { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .sb-note { margin: 0; padding: var(--ds-space-3) var(--ds-space-4); border-radius: var(--ds-radius-md); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .sb-note--info { background: var(--ds-info-hl, var(--ds-surface-2)); border: 1px solid var(--ds-border); }
    .sb-note--error { background: var(--ds-error-hl, var(--ds-surface-2)); border: 1px solid var(--ds-error); }
    .sb-facts, .sb-bank, .sb-total { margin: 0; display: grid; gap: var(--ds-space-3) var(--ds-space-6); }
    .sb-facts { grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); }
    .sb-facts dt, .sb-bank dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.6px; text-transform: uppercase; color: var(--ds-text-muted); }
    .sb-facts dd, .sb-bank dd { margin: var(--ds-space-1) 0 0; color: var(--ds-text); display: flex; align-items: center; flex-wrap: wrap; gap: var(--ds-space-2); }
    .sb-bank { grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); padding: var(--ds-space-4); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .sb-mono { font-family: var(--ds-font-mono, monospace); font-variant-numeric: tabular-nums; }
    .sb-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .sb-confirm { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    fieldset { margin: 0; padding: 0; border: 0; min-width: 0; }
    .sb-period { display: inline-flex; align-self: flex-start; padding: 4px; gap: 4px; border-radius: var(--ds-radius-pill); background: var(--ds-surface-2); border: 1px solid var(--ds-border); }
    .sb-seg { display: inline-flex; align-items: center; gap: var(--ds-space-2); min-height: 36px; padding: 0 var(--ds-space-4); border-radius: var(--ds-radius-pill); font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text-muted); cursor: pointer; }
    .sb-seg input { position: absolute; opacity: 0; width: 1px; height: 1px; }
    .sb-seg:focus-within { outline: 2px solid var(--ds-primary); outline-offset: 2px; }
    .sb-seg--on { background: var(--ds-surface); color: var(--ds-text); box-shadow: var(--ds-shadow-sm); }
    .sb-save { font-size: var(--ds-text-xs); color: var(--ds-success); }
    .sb-founder { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-success-hl); color: var(--ds-success); font-size: var(--ds-text-sm); }
    .sb-plans { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: var(--ds-space-3); }
    .sb-plan { position: relative; display: flex; flex-direction: column; gap: var(--ds-space-1); padding: var(--ds-space-5) var(--ds-space-4) var(--ds-space-4); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); cursor: pointer; }
    .sb-plan:hover { border-color: var(--ds-text-muted); }
    .sb-plan:focus-within { outline: 2px solid var(--ds-primary); outline-offset: 2px; }
    .sb-plan--on { border: 2px solid var(--ds-marine); padding: calc(var(--ds-space-5) - 1px) calc(var(--ds-space-4) - 1px) calc(var(--ds-space-4) - 1px); }
    .sb-plan__tag { position: absolute; top: -10px; inset-inline-start: var(--ds-space-4); padding: 2px var(--ds-space-2); border-radius: var(--ds-radius-pill); background: var(--ds-marine); color: var(--ds-text-inverse); font-size: var(--ds-text-xs); font-weight: 700; }
    .sb-plan__name { font-weight: 700; color: var(--ds-text); }
    .sb-plan__price { margin-top: var(--ds-space-1); font-family: var(--ds-font-display); font-size: var(--ds-text-xl); font-weight: 700; line-height: 1.2; color: var(--ds-text); white-space: nowrap; }
    .sb-plan__unit { margin-bottom: var(--ds-space-2); font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .sb-plan__users { display: inline-flex; align-items: center; gap: var(--ds-space-1); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .sb-plan__note { font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .sb-extra { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .sb-stepper { display: inline-flex; align-items: center; gap: var(--ds-space-2); }
    .sb-number { width: 72px; min-height: 36px; padding: 0 var(--ds-space-2); text-align: center; border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text); font: inherit; }
    .sb-number:focus-visible { outline: 2px solid var(--ds-primary); outline-offset: 1px; }
    .sb-methods { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: var(--ds-space-3); }
    .sb-methods legend { margin-bottom: var(--ds-space-2); }
    .sb-method { display: flex; align-items: flex-start; gap: var(--ds-space-3); padding: var(--ds-space-3) var(--ds-space-4); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); cursor: pointer; }
    .sb-method > span { display: flex; flex-direction: column; gap: 2px; color: var(--ds-text); }
    .sb-method input { margin-top: 3px; accent-color: var(--ds-marine); }
    .sb-method--on { border-color: var(--ds-marine); background: var(--ds-surface-2); }
    .sb-method--off { cursor: not-allowed; }
    .sb-total { grid-template-columns: 1fr; max-width: 360px; margin-inline-start: auto; width: 100%; }
    .sb-total div { display: flex; justify-content: space-between; gap: var(--ds-space-4); }
    .sb-total dt { color: var(--ds-text-muted); }
    .sb-total dd { margin: 0; color: var(--ds-text); font-variant-numeric: tabular-nums; }
    .sb-total__ttc { padding-top: var(--ds-space-2); border-top: 1px solid var(--ds-border); }
    .sb-total__ttc dt, .sb-total__ttc dd { font-weight: 700; color: var(--ds-text); }
    .sb-table-wrap { overflow-x: auto; }
    .sb-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .sb-table th { text-align: start; font-weight: 600; font-size: var(--ds-text-xs); color: var(--ds-text-muted); padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-border); }
    .sb-table td { padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-divider, var(--ds-border)); color: var(--ds-text); white-space: nowrap; }
    .sb-num { text-align: end; font-variant-numeric: tabular-nums; }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    :host-context([data-theme='dark']) .sb-plan--on, :host-context(.dark-theme) .sb-plan--on,
    :host-context([data-theme='dark']) .sb-method--on, :host-context(.dark-theme) .sb-method--on { border-color: var(--ds-marine-light); }
    @media (max-width: 1100px) { .sb-plans { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 760px) { .sb-plans { grid-template-columns: minmax(0, 1fr); } }
  `],
})
export class SubscriptionSettingsComponent implements OnDestroy {
  private readonly api = inject(BillingApiService);
  private readonly toast = inject(DsToastService);
  private readonly route = inject(ActivatedRoute);
  private readonly referralApi = inject(ReferralApiService);
  private readonly referralOn = inject(REFERRAL_ENABLED);

  /** Parrainage (SF-14) : mois offerts en attente, essai de filleule. Null si le module est éteint. */
  readonly referral = signal<ReferralSubscriptionInfo | null>(null);
  readonly loading = signal(true);
  readonly quota = signal<MessageQuotaStatus | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly view = signal<SubscriptionView | null>(null);
  readonly invoices = signal<InvoiceRow[]>([]);
  readonly plan = signal<PlanCode>('AGENCE');
  readonly period = signal<BillingPeriod>('MONTHLY');
  readonly seats = signal(1);
  readonly maxSeats = MAX_SEATS;
  readonly method = signal<PaymentMethod | null>(null);
  readonly busy = signal<'choose' | 'cancel' | 'resume' | null>(null);
  readonly error = signal<string | null>(null);
  readonly confirmCancel = signal(false);
  readonly printing = signal<number | null>(null);
  readonly returning = signal(this.route.snapshot.queryParamMap.get('paiement') === 'ok');
  private printFrame: HTMLIFrameElement | null = null;
  private refreshTimer: ReturnType<typeof setTimeout> | null = null;

  readonly badge = computed(() => ACCESS_BADGES[this.view()?.state ?? 'TRIAL']);

  readonly offer = computed<PlanOffer | undefined>(() => this.view()?.plans.find((p) => p.plan === this.plan()));
  readonly seatsChosen = computed(() => this.seats());

  readonly total = computed(() => {
    const v = this.view();
    const o = this.offer();
    if (!v || !o) return null;
    const founderPercent = founderApplies(v) ? (v.founderDiscountPercent ?? 0) : 0;
    return quote(o, this.period(), this.seats(), v.tvaPercent, founderPercent);
  });

  readonly founder = computed(() => {
    const v = this.view();
    return !!v && founderApplies(v);
  });

  /** Membres actifs au-delà des utilisateurs choisis (null si assez de place ou inconnu). */
  readonly tooFew = computed(() => {
    const members = this.view()?.members;
    return members != null && members > this.seatsChosen() ? members : null;
  });

  readonly canSubmit = computed(() => {
    const v = this.view();
    const m = this.method();
    if (!v || !m || this.tooFew() !== null) return false;
    return m === 'CARD' ? v.cardAvailable : v.transferAvailable;
  });

  readonly headline = computed(() => {
    const v = this.view();
    if (!v) return '';
    switch (v.state) {
      case 'TRIAL': {
        const days = daysUntil(v.coveredUntil);
        if (days <= 0) return `Essai gratuit : dernier jour, jusqu’au ${longDate(v.coveredUntil)}.`;
        return `Essai gratuit : ${days} jour${days > 1 ? 's' : ''} restant${days > 1 ? 's' : ''}, jusqu’au ${longDate(v.coveredUntil)}.`;
      }
      case 'ACTIVE':
        return v.cancelAtPeriodEnd
          ? `Abonnement résilié : accès complet jusqu’au ${longDate(v.coveredUntil)}.`
          : `Abonnement ${PLAN_LABELS[v.plan ?? 'AGENCE']} payé jusqu’au ${longDate(v.coveredUntil)}.`;
      case 'PAYMENT_DUE':
        return `Paiement attendu : sans règlement, l’agence passe en lecture seule le ${longDate(v.readOnlyFrom)}.`;
      case 'READ_ONLY':
        return `Agence en lecture seule depuis le ${longDate(v.readOnlyFrom)}.`;
      default:
        return 'L’accès de votre agence est offert par Atlas : rien à payer.';
    }
  });

  readonly detail = computed(() => {
    const v = this.view();
    if (!v || v.state === 'COMPLIMENTARY') return null;
    if (v.state === 'TRIAL' && !v.plan) return 'Choisissez votre offre avant la fin de l’essai pour continuer sans interruption.';
    if (v.state === 'TRIAL' && v.plan && v.method === 'CARD') return `Offre ${PLAN_LABELS[v.plan]} choisie : premier prélèvement à la fin de l’essai.`;
    if (v.state === 'TRIAL' && v.plan) return `Offre ${PLAN_LABELS[v.plan]} choisie : réglez la facture avant la fin de l’essai.`;
    if (v.state === 'ACTIVE' && !v.cancelAtPeriodEnd && v.method === 'CARD') return 'Renouvellement automatique par carte à l’échéance.';
    if (v.state === 'ACTIVE' && !v.cancelAtPeriodEnd) return 'La facture suivante vous est envoyée quelques jours avant l’échéance.';
    return null;
  });

  readonly usersLabel = computed(() => {
    const v = this.view();
    if (!v) return '';
    if (v.seats !== null && v.members !== null) return `${v.members} sur ${v.seats}`;
    if (v.seats !== null) return `${v.seats} payés`;
    return `${v.members} membres actifs`;
  });

  readonly whenNote = computed(() => {
    const v = this.view();
    const m = this.method();
    if (!v || !m) return 'Choisissez un moyen de paiement.';
    const covered = v.coveredUntil && new Date(v.coveredUntil).getTime() > Date.now() ? v.coveredUntil : null;
    if (m === 'CARD') {
      return covered
        ? `Vous saisissez votre carte sur la page sécurisée de Stripe ; le premier prélèvement a lieu le ${longDate(covered)}.`
        : 'Vous saisissez votre carte sur la page sécurisée de Stripe ; le prélèvement est immédiat.';
    }
    return covered
      ? `Une facture est émise aussitôt, à régler par virement avant le ${longDate(covered)}.`
      : 'Une facture est émise aussitôt, à régler par virement sous 7 jours. L’accès reprend dès réception.';
  });

  constructor() {
    this.load();
    // Lu une fois : une page sans compteur reste utilisable.
    this.api.messageQuota().subscribe({ next: (q) => this.quota.set(q), error: () => this.quota.set(null) });
    if (this.referralOn) {
      this.referralApi.subscriptionInfo().subscribe({ next: (r) => this.referral.set(r), error: () => this.referral.set(null) });
    }
  }

  ngOnDestroy(): void {
    this.printFrame?.remove();
    if (this.refreshTimer) clearTimeout(this.refreshTimer);
  }

  load(): void {
    this.api.subscription().subscribe({
      next: (v) => {
        this.apply(v);
        this.loading.set(false);
        if (this.returning() && v.method !== 'CARD' && !this.refreshTimer) {
          // Retour de Stripe avant la confirmation : on relit une fois quelques secondes plus tard.
          this.refreshTimer = setTimeout(() => this.load(), 4000);
        }
      },
      error: (err) => {
        this.loading.set(false);
        this.loadError.set(serverMessage(err, 'L’abonnement n’a pas pu être chargé.'));
      },
    });
    this.api.invoices().subscribe({ next: (list) => this.invoices.set(list), error: () => this.invoices.set([]) });
  }

  private apply(v: SubscriptionView): void {
    this.view.set(v);
    if (v.plan) this.plan.set(v.plan);
    if (v.period) this.period.set(v.period);
    // Utilisateurs payés, sinon les membres actifs : personne n'est laissé dehors.
    this.seats.set(Math.max(1, v.seats ?? v.members ?? 1));
    const method = v.method ?? (v.transferAvailable ? 'TRANSFER' : v.cardAvailable ? 'CARD' : null);
    this.method.set(method === 'CARD' && !v.cardAvailable ? (v.transferAvailable ? 'TRANSFER' : null) : method);
  }

  setSeats(value: number | string | null): void {
    const n = Math.round(Number(value));
    this.seats.set(Number.isFinite(n) ? Math.min(MAX_SEATS, Math.max(1, n)) : 1);
  }

  submit(): void {
    const m = this.method();
    if (!this.canSubmit() || !m || this.busy()) return;
    this.busy.set('choose');
    this.error.set(null);
    this.api.choose({ plan: this.plan(), period: this.period(), seats: this.seats(), method: m }).subscribe({
      next: (res) => {
        if (res.checkoutUrl) {
          window.location.assign(res.checkoutUrl);
          return;
        }
        this.busy.set(null);
        this.apply(res.view);
        this.api.invoices().subscribe({ next: (list) => this.invoices.set(list) });
        this.toast.success('Offre enregistrée : votre facture est prête.');
      },
      error: (err) => {
        this.busy.set(null);
        this.error.set(serverMessage(err, 'L’offre n’a pas pu être enregistrée.'));
      },
    });
  }

  cancel(): void {
    this.busy.set('cancel');
    this.api.cancel().subscribe({
      next: (v) => {
        this.busy.set(null);
        this.confirmCancel.set(false);
        this.apply(v);
        this.api.invoices().subscribe({ next: (list) => this.invoices.set(list) });
        this.toast.success('Abonnement résilié à la fin de la période.');
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'La résiliation n’a pas pu être enregistrée.'));
      },
    });
  }

  resume(): void {
    this.busy.set('resume');
    this.api.resume().subscribe({
      next: (v) => {
        this.busy.set(null);
        this.apply(v);
        this.api.invoices().subscribe({ next: (list) => this.invoices.set(list) });
        this.toast.success('Résiliation annulée.');
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'La résiliation n’a pas pu être annulée.'));
      },
    });
  }

  /** Facture imprimée depuis un cadre caché (« Enregistrer en PDF » dans la fenêtre d'impression). */
  print(id: number): void {
    if (this.printing() !== null) return;
    this.printing.set(id);
    this.api.invoiceHtml(id).subscribe({
      next: (html) => {
        this.printFrame?.remove();
        const frame = document.createElement('iframe');
        frame.title = 'Facture à imprimer';
        frame.setAttribute('aria-hidden', 'true');
        frame.tabIndex = -1;
        frame.style.cssText = 'position:fixed;inset-inline-end:0;bottom:0;width:0;height:0;border:0;visibility:hidden';
        frame.onload = () => {
          this.printing.set(null);
          frame.contentWindow?.focus();
          frame.contentWindow?.print();
        };
        frame.srcdoc = html;
        document.body.appendChild(frame);
        this.printFrame = frame;
      },
      error: () => {
        this.printing.set(null);
        this.toast.error('La facture n’a pas pu être préparée. Réessayez.');
      },
    });
  }

  copy(text: string, done: string): void {
    navigator.clipboard?.writeText(text).then(
      () => this.toast.success(done),
      () => this.toast.error('Copie impossible : sélectionnez le texte.'),
    );
  }

  invoiceBadge(i: InvoiceRow): Badge { return INVOICE_BADGES[i.status]; }
  planLabel(p: PlanCode): string { return PLAN_LABELS[p]; }
  summary(p: PlanCode): string { return PLAN_SUMMARIES[p]; }
  money(cents: number): string { return mad(cents); }
  date(iso: string | null): string { return longDate(iso); }
  shortDate(iso: string): string { return new Date(iso).toLocaleDateString('fr-FR'); }
  /** Dernier jour couvert (la période finit à minuit le jour suivant). */
  endDay(iso: string): string { return new Date(new Date(iso).getTime() - 86_400_000).toISOString(); }
}
