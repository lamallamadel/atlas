import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsInputComponent, DsRadioGroupComponent, DsRadioOption, DsTextareaComponent,
  DsToastService,
} from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { MandateSignaturePanelComponent } from '../../components/mandate-signature-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import {
  AGENCY_END_REASON_CHOICES, END_REASON_LABELS, MANDATE_STATUS, MandateOffer, MandateView, canWithdrawOffer,
  madLabel, offerStatusOf,
} from '../../services/mandate-api.service';
import { MarketplaceApiService } from '../../services/marketplace-api.service';
import { commissionText, termsLabel } from '../../utils/marketplace-view';

/** Motifs de fin côté agence (UC-P9), dans l'ordre de l'API. */
const AGENCY_END_REASONS = ['DEAL_CLOSED_AGENCY', 'SOLD_THIRD_PARTY', 'WITHDRAWN_AGENCY'];

interface Step { label: string; detail: string; state: 'done' | 'now' | 'todo' }

/**
 * Mandat obtenu : coordonnées du propriétaire et adresse du bien (données à la seule agence
 * mandatée), avancement, signature, offres transmises, fin du mandat.
 */
@Component({
  selector: 'app-marketplace-mandate',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsInputComponent,
    DsRadioGroupComponent, DsTextareaComponent, MandateSignaturePanelComponent, WriteActionDirective,
  ],
  template: `
    @let m = mandate();
    <div class="mk-col">
      <ds-card [pad]="true" elevation="xs">
        <section class="mk-box" aria-labelledby="mk-mandate">
          <div class="mk-line">
            <h2 class="mk-title" id="mk-mandate">{{ m.owner?.name || 'Mandat n° ' + m.id }}</h2>
            <ds-badge size="sm" [showDot]="false" [status]="status().status">{{ status().label }}</ds-badge>
          </div>
          @if (!m.owner) { <p class="mk-muted">Ce mandat est terminé : les coordonnées du propriétaire ne sont plus affichées ici. Elles restent dans le dossier.</p> }
          <dl class="mk-facts">
            @if (m.owner; as o) {
              @if (o.phone) { <dt>Téléphone</dt><dd>{{ o.phone }}</dd> }
              <dt>Bien</dt><dd>{{ property() }}</dd>
              <dt>Adresse</dt><dd>{{ address() }}</dd>
              @if (o.landTitleNumber) { <dt>Titre foncier</dt><dd>{{ o.landTitleNumber }}</dd> }
              @if (o.expectedPrice) { <dt>Prix souhaité</dt><dd>{{ mad(o.expectedPrice) }}</dd> }
            }
            <dt>Mandat</dt><dd>{{ terms(m) }}</dd>
            <dt>Commission</dt><dd>{{ commission(m) }}</dd>
            <dt>Fin</dt><dd>{{ m.endsAt | date: 'd MMMM y' }}</dd>
          </dl>
          <div class="mk-actions">
            @if (m.owner?.phone; as phone) { <a class="mk-link mk-link--main" [href]="'tel:' + phone"><ds-icon name="phone" [size]="16" aria-hidden="true"></ds-icon>Appeler</a> }
            @if (m.dossierId) { <a class="mk-link" [routerLink]="['/pro/dossiers', m.dossierId]">Ouvrir le dossier</a> }
            @if (m.annonceId) { <a class="mk-link" [routerLink]="['/pro/annonces', m.annonceId]">Ouvrir l’annonce</a> }
            @else if (m.status === 'MANDATE_ACTIVE') {
              <ds-button appWriteAction variant="copper" size="md" [loading]="busy()" [disabled]="busy()" (dsClick)="createListing()">Créer l’annonce</ds-button>
            }
          </div>
        </section>
      </ds-card>

      <ds-card [pad]="true" elevation="xs">
        <section class="mk-box" aria-labelledby="mk-progress">
          <h2 class="mk-sub" id="mk-progress">Où en est le mandat</h2>
          <ul class="mk-steps">
            @for (s of steps(); track s.label) {
              <li [class.mk-step--done]="s.state === 'done'" [class.mk-step--now]="s.state === 'now'">
                <ds-icon [name]="s.state === 'done' ? 'check' : 'clock'" [size]="20" aria-hidden="true"></ds-icon>
                <span><strong>{{ s.label }}</strong>@if (s.detail) { <span class="mk-muted">{{ s.detail }}</span> }</span>
              </li>
            }
          </ul>
          @if (ending()) {
            <form class="mk-form" aria-label="Mettre fin au mandat" (ngSubmit)="end()">
              <ds-radio-group name="endReason" label="Pourquoi le mandat prend-il fin ?" [options]="endOptions" [(ngModel)]="endReason"></ds-radio-group>
              <p class="mk-note"><ds-icon name="info" [size]="16" aria-hidden="true"></ds-icon><span>@if (inDossier()) {
                Avancez le dossier jusqu’à « Gagné » : le prix et la date y sont demandés, puis le mandat se termine et le propriétaire est prévenu.
              } @else {
                Le propriétaire est prévenu du motif et pourra noter votre agence. Le dossier est clos et vos annonces du bien quittent le portail.
              }</span></p>
              <div class="mk-actions">
                <ds-button appWriteAction variant="marine" nativeType="submit" [loading]="busy()" [disabled]="busy() || !endReason()">{{ inDossier() ? 'Conclure dans le dossier' : 'Mettre fin au mandat' }}</ds-button>
                <ds-button variant="ghost" [disabled]="busy()" (dsClick)="ending.set(false)">Annuler</ds-button>
              </div>
            </form>
          } @else if (live()) {
            <div><ds-button appWriteAction variant="ghost" size="sm" (dsClick)="ending.set(true)">Mettre fin au mandat</ds-button></div>
          }
        </section>
      </ds-card>
    </div>

    <div class="mk-col">
      @if (m.status === 'MANDATE_PENDING_SIGNATURE') {
        <ds-card [pad]="true" elevation="xs">
          <div class="mk-box">
            <p>Faites signer le mandat sous 7 jours, en ligne ou sur papier. Vous pourrez ensuite publier le bien.</p>
            @for (id of [m.id]; track id) { <app-mandate-signature-panel [mandateId]="id" side="agency" (completed)="onlineSigned()"></app-mandate-signature-panel> }
            <div class="mk-form">
              <p class="mk-muted">Le propriétaire a signé sur papier ?</p>
              <div><ds-button appWriteAction variant="marine" size="md" prefixIcon="check" [loading]="busy()" [disabled]="busy()" (dsClick)="signed()">Déclarer le mandat signé</ds-button></div>
            </div>
          </div>
        </ds-card>
      } @else {
        <ds-card [pad]="true" elevation="xs">
          <section class="mk-box" aria-labelledby="mk-offers">
            <h2 class="mk-title" id="mk-offers">Offres transmises</h2>
            @if (offersFailed()) {
              <p role="alert">Les offres n’ont pas pu être chargées.</p>
              <div><ds-button variant="ghost" size="sm" (dsClick)="loadOffers(m.id)">Réessayer</ds-button></div>
            } @else {
              <ul class="mk-steps">
                @for (r of offerRows(); track r.offer.id) {
                  <li class="mk-offer">
                    <span><strong>{{ r.amount }}</strong>@for (l of r.lines; track l) { <span class="mk-muted">{{ l }}</span> }</span>
                    <div class="mk-offer__side">
                      <ds-badge size="sm" [showDot]="false" [status]="r.badge.status">{{ r.badge.label }}</ds-badge>
                      @if (r.withdrawable) { <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="'Retirer l’offre de ' + r.amount" (dsClick)="withdraw(r.offer)">Retirer</ds-button> }
                    </div>
                  </li>
                } @empty { <li class="mk-muted">Aucune offre transmise.</li> }
              </ul>
            }
            @if (m.status === 'MANDATE_ACTIVE') {
              <form class="mk-form" aria-labelledby="mk-offer-form" (ngSubmit)="submitOffer()">
                <h3 class="mk-sub" id="mk-offer-form">Transmettre une offre</h3>
                <div class="mk-two">
                  <ds-input label="Montant (MAD)" name="amount" type="number" [(ngModel)]="offer.amount"></ds-input>
                  <ds-input label="Valable jusqu’au" name="validUntil" type="date" [(ngModel)]="offer.validUntil"></ds-input>
                </div>
                <ds-input label="Acquéreur" name="buyer" placeholder="Couple, prêt bancaire accordé" [(ngModel)]="offer.buyerSummary"></ds-input>
                <ds-textarea label="Conditions" name="conditions" [rows]="2" [maxLength]="1000" placeholder="Financement, délai de signature" [(ngModel)]="offer.conditions"></ds-textarea>
                <p class="mk-note"><ds-icon name="lock" [size]="16" aria-hidden="true"></ds-icon><span>Pas de nom ni de coordonnées : téléphones et e-mails sont masqués. Le propriétaire répond depuis son espace.</span></p>
                <div><ds-button appWriteAction variant="marine" nativeType="submit" prefixIcon="send" [loading]="busy()" [disabled]="busy() || !offerValid()">Transmettre au propriétaire</ds-button></div>
              </form>
            }
          </section>
        </ds-card>
        @if (m.status === 'MANDATE_ACTIVE') {
          <ds-card [pad]="true" elevation="xs">
            <div class="mk-box">
              <button type="button" class="mk-link" [attr.aria-expanded]="showDocument()" (click)="showDocument.set(!showDocument())">{{ showDocument() ? 'Masquer le document de mandat' : 'Voir le document de mandat' }}</button>
              @if (showDocument()) { <app-mandate-signature-panel [mandateId]="m.id" side="agency"></app-mandate-signature-panel> }
            </div>
          </ds-card>
        }
      }
    </div>
  `,
  styles: [`
    :host { display: contents; }
    .mk-col { display: flex; flex-direction: column; gap: 18px; min-width: 0; }
    .mk-offer { justify-content: space-between; }
    .mk-offer__side { display: flex; flex-direction: column; align-items: flex-end; gap: 8px; flex: none; }
  `],
  styleUrls: ['./marketplace-panels.scss'],
})
export class MarketplaceMandateComponent {
  readonly mandate = input.required<MandateView>();
  readonly updated = output<MandateView>();

  private readonly api = inject(MarketplaceApiService);
  private readonly router = inject(Router);
  private readonly toast = inject(DsToastService);

  readonly busy = signal(false);
  readonly ending = signal(false);
  readonly endReason = signal<string | null>(null);
  readonly showDocument = signal(false);
  readonly offers = signal<MandateOffer[]>([]);
  readonly offersFailed = signal(false);
  offer = emptyOffer();

  readonly endOptions: DsRadioOption[] = AGENCY_END_REASONS.map(r => ({ value: r, label: AGENCY_END_REASON_CHOICES[r] ?? r }));
  readonly mad = madLabel;
  readonly status = computed(() => MANDATE_STATUS[this.mandate().status] ?? { label: this.mandate().status, status: 'neutral' as const });
  readonly live = computed(() => ['MANDATE_PENDING_SIGNATURE', 'MANDATE_ACTIVE'].includes(this.mandate().status));
  readonly terms = termsLabel;
  readonly commission = commissionText;
  readonly property = computed(() => {
    const o = this.mandate().owner;
    return [o?.propertyTitle, o?.surface ? `${o.surface} m²` : '', o?.rooms ? `${o.rooms} pièces` : ''].filter(Boolean).join(' · ');
  });
  readonly address = computed(() => {
    const o = this.mandate().owner;
    return [o?.address, o?.district, o?.city].filter(Boolean).join(', ');
  });
  readonly offerRows = computed(() => this.offers().map(o => ({
    offer: o, amount: madLabel(o.amount), lines: offerLines(o), badge: offerStatusOf(o), withdrawable: this.mandate().status === 'MANDATE_ACTIVE' && canWithdrawOffer(o.status),
  })));
  readonly steps = computed(() => this.progress(this.mandate(), this.offers()));

  constructor() {
    const id = computed(() => this.mandate().id);
    const pending = computed(() => this.mandate().status === 'MANDATE_PENDING_SIGNATURE');
    effect(() => {
      const key = id();
      const unsigned = pending();
      untracked(() => {
        this.ending.set(false);
        this.endReason.set(null);
        this.showDocument.set(false);
        this.offer = emptyOffer();
        this.offers.set([]);
        this.offersFailed.set(false);
        if (!unsigned) this.loadOffers(key);
      });
    });
  }

  loadOffers(id: number): void {
    this.offersFailed.set(false);
    this.api.offers(id).subscribe({
      next: l => { if (this.mandate().id === id) this.offers.set(l); },
      error: () => { if (this.mandate().id === id) this.offersFailed.set(true); },
    });
  }

  private progress(m: MandateView, offers: MandateOffer[]): Step[] {
    const steps: Step[] = [];
    if (m.signedAt) steps.push({ label: 'Mandat signé', detail: longDay(m.signedAt), state: 'done' });
    else if (m.status === 'MANDATE_PENDING_SIGNATURE') steps.push({ label: 'Mandat à signer', detail: '', state: 'now' });
    if (m.annonceStatus === 'PUBLISHED') steps.push({ label: 'Annonce en ligne', detail: '', state: 'done' });
    else if (this.live()) steps.push({ label: m.annonceId ? 'Annonce à publier' : 'Annonce à créer', detail: '', state: m.status === 'MANDATE_ACTIVE' ? 'now' : 'todo' });
    const accepted = offers.find(o => o.status === 'OFFER_ACCEPTED');
    // De la plus récente à la plus ancienne : la dernière offre dit où en est la négociation.
    const last = this.live() ? offers.find(o => o.status === 'OFFER_COUNTERED' || o.status === 'OFFER_PENDING') : undefined;
    if (accepted) steps.push({ label: 'Offre acceptée', detail: madLabel(accepted.amount), state: 'done' });
    else if (last?.status === 'OFFER_COUNTERED') steps.push({ label: 'Le propriétaire propose un autre prix', detail: madLabel(last.counterAmount), state: 'now' });
    else if (last) steps.push({ label: 'Offre en attente de réponse', detail: madLabel(last.amount), state: 'now' });
    else if (this.live()) steps.push({ label: 'Pas encore d’offre', detail: '', state: 'todo' });
    if (!this.live()) steps.push({ label: this.endedLine(m), detail: m.endedAt ? longDay(m.endedAt) : '', state: 'done' });
    return steps;
  }

  private endedLine(m: MandateView): string {
    const by = m.endedBy === 'OWNER' ? ' par le propriétaire' : m.endedBy === 'AGENCY' ? ' par votre agence' : '';
    const reason = m.endReason ? END_REASON_LABELS[m.endReason] ?? m.endReason : '';
    return `Terminé${by}${reason ? ' : ' + reason.charAt(0).toLowerCase() + reason.slice(1) : ''}`;
  }

  offerValid(): boolean { return Number(this.offer.amount) > 0; }

  submitOffer(): void {
    if (this.busy() || !this.offerValid()) return;
    this.run(this.api.submitOffer(this.mandate().id, {
      amount: Number(this.offer.amount),
      buyerSummary: this.offer.buyerSummary.trim() || null,
      conditions: this.offer.conditions.trim() || null,
      validUntil: this.offer.validUntil || null,
    }), 'Offre transmise, le propriétaire est prévenu', 'Transmission impossible', list => {
      this.offers.set(list);
      this.offer = emptyOffer();
    });
  }

  withdraw(o: MandateOffer): void {
    this.run(this.api.withdrawOffer(this.mandate().id, o.id), 'Offre retirée, le propriétaire est prévenu', 'Action impossible', list => this.offers.set(list));
  }

  /** Transaction conclue : elle se note sur le dossier, avec son prix et sa date. */
  readonly inDossier = computed(() => this.endReason() === 'DEAL_CLOSED_AGENCY' && !!this.mandate().dossierId);

  end(): void {
    const reason = this.endReason();
    if (!reason) return;
    if (this.inDossier()) {
      this.router.navigate(['/pro/dossiers', this.mandate().dossierId], { queryParams: { conclure: 'gagne' } });
      return;
    }
    this.run(this.api.endMandate(this.mandate().id, reason), 'Mandat terminé, le propriétaire est prévenu', 'Action impossible', m => {
      this.ending.set(false);
      this.updated.emit(m);
    });
  }

  signed(): void {
    this.run(this.api.markSigned(this.mandate().id), 'Mandat signé : vous pouvez publier le bien', 'Action impossible', m => this.updated.emit(m));
  }

  /** Seconde signature en ligne : le mandat est actif, le bien peut être publié. */
  onlineSigned(): void {
    this.updated.emit({ ...this.mandate(), status: 'MANDATE_ACTIVE', signedAt: new Date().toISOString() });
  }

  createListing(): void {
    this.run(this.api.createAnnonce(this.mandate().id), null, 'Création impossible', r => this.router.navigate(['/pro/annonces', r.annonceId, 'edit']));
  }

  private run<T>(call: Observable<T>, success: string | null, failure: string, then: (value: T) => void): void {
    this.busy.set(true);
    call.subscribe({
      next: v => { this.busy.set(false); if (success) this.toast.success(success); then(v); },
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, failure)); },
    });
  }
}

function emptyOffer(): { amount: number | string | null; buyerSummary: string; conditions: string; validUntil: string } {
  return { amount: null, buyerSummary: '', conditions: '', validUntil: '' };
}

function longDay(iso: string): string {
  return new Date(iso).toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
}

function offerLines(o: MandateOffer): string[] {
  const lines = [[o.buyerSummary, `transmise le ${new Date(o.createdAt).toLocaleDateString('fr-FR', { day: 'numeric', month: 'long' })}`].filter(Boolean).join(', ')];
  if (o.validUntil) lines.push(`Valable jusqu’au ${longDay(o.validUntil)}`);
  if (o.status === 'OFFER_COUNTERED') lines.push(`Le propriétaire propose ${madLabel(o.counterAmount)}`);
  if (o.ownerComment) lines.push(`« ${o.ownerComment} »`);
  return lines.map(l => l.charAt(0).toUpperCase() + l.slice(1));
}
