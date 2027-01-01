import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsToastService } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { SERVICE_LABELS, madLabel } from '../../services/mandate-api.service';
import { AgencyProposal, MarketplaceApiService } from '../../services/marketplace-api.service';
import { commissionText, isPending, propertyPlace, propertyPrice, propertyTitle, proposalTag, termsLabel } from '../../utils/marketplace-view';
import { VALUATION_DISPLAYED_PRICES } from '../../utils/valuation-pdf';

const OUTCOMES: Record<string, string> = {
  MPROP_DECLINED: 'Le propriétaire n’a pas retenu votre proposition',
  MPROP_WITHDRAWN: 'Vous avez retiré votre proposition',
  MPROP_EXPIRED: 'La demande a expiré sans réponse du propriétaire',
};

/** Proposition envoyée par l'agence : ce qu'elle contient, où elle en est, et son retrait. */
@Component({
  selector: 'app-marketplace-proposal',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, WriteActionDirective],
  template: `
    @let p = proposal();
    <ds-card [pad]="true" elevation="xs">
      <section class="mk-box" aria-labelledby="mk-proposal">
        <div class="mk-line">
          <h2 class="mk-title" id="mk-proposal">{{ withProperty() ? title(p) : 'Votre proposition' }}</h2>
          <ds-badge size="sm" [showDot]="false" [status]="tag().status">{{ tag().label }}</ds-badge>
        </div>
        @if (withProperty()) {
          <div class="mk-top"><span class="mk-muted">{{ place(p) }}</span><strong class="mk-price">{{ price(p) }}</strong></div>
          <h3 class="mk-sub">Ce que vous avez proposé</h3>
        }
        <dl class="mk-facts">
          <dt>Mandat</dt><dd>{{ terms(p) }}</dd>
          <dt>Commission</dt><dd>{{ commission(p) }}</dd>
          @if (estimate(); as e) { <dt>Estimation</dt><dd>{{ e }}@if (p.estimateFromCalculation) { <span class="mk-muted mk-block">{{ mention }}</span> }</dd> }
          @if (p.services.length) { <dt>Services</dt><dd>{{ services() }}</dd> }
          <dt>Envoyée</dt><dd>{{ p.createdAt | date: 'd MMMM' }}{{ p.agentName ? ', par ' + p.agentName : '' }}</dd>
        </dl>
        <h3 class="mk-sub">La suite</h3>
        <ul class="mk-steps">
          @switch (p.status) {
            @case ('MPROP_SENT') {
              <li class="mk-step--now"><ds-icon name="clock" [size]="20" aria-hidden="true"></ds-icon><span><strong>Le propriétaire compare les propositions</strong><span class="mk-muted">Sa réponse arrivera ici et dans vos notifications.</span></span></li>
            }
            @case ('MPROP_SHORTLISTED') {
              <li class="mk-step--done"><ds-icon name="check" [size]="20" aria-hidden="true"></ds-icon><span><strong>Présélectionnée</strong><span class="mk-muted">{{ p.statusAt | date: 'd MMMM, HH:mm' }}</span></span></li>
              <li class="mk-step--now"><ds-icon name="clock" [size]="20" aria-hidden="true"></ds-icon><span><strong>Choix du propriétaire</strong><span class="mk-muted">S’il vous choisit, le mandat et son dossier sont créés.</span></span></li>
            }
            @case ('MPROP_ACCEPTED') {
              <li class="mk-step--done"><ds-icon name="check" [size]="20" aria-hidden="true"></ds-icon><span><strong>Le propriétaire vous a choisi</strong><span class="mk-muted">{{ p.statusAt | date: 'd MMMM, HH:mm' }}</span></span></li>
            }
            @default {
              <li><ds-icon name="x" [size]="20" aria-hidden="true"></ds-icon><span><strong>{{ outcome() }}</strong><span class="mk-muted">{{ p.statusAt | date: 'd MMMM, HH:mm' }}</span></span></li>
            }
          }
        </ul>
        @if (!mine()) {
          <p class="mk-note"><ds-icon name="info" [size]="16" aria-hidden="true"></ds-icon><span>{{ p.agentName || 'Un collègue' }} suit cette proposition. Les échanges sont visibles par cette personne et par vos managers.</span></p>
        } @else if (p.mandateId) {
          <div><a class="mk-link mk-link--main" routerLink="/pro/mandats" [queryParams]="{ onglet: 'mandats', mandat: p.mandateId }">Voir le mandat</a></div>
        } @else {
          @if (!withProperty()) {
            <div><a class="mk-link" routerLink="/pro/mandats" [queryParams]="{ onglet: 'propositions', proposition: p.id }">Écrire au propriétaire</a></div>
          }
          @if (canWithdraw()) {
            @if (confirming()) {
              <p role="status">Retirer votre proposition ? Vous ne pourrez plus en faire sur cette demande.</p>
              <div class="mk-actions">
                <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="withdraw()">Oui, la retirer</ds-button>
                <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="confirming.set(false)">La garder</ds-button>
              </div>
            } @else {
              <div><ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirming.set(true)">Retirer la proposition</ds-button></div>
            }
          }
        }
      </section>
    </ds-card>
  `,
  styleUrls: ['./marketplace-panels.scss'],
})
export class MarketplaceProposalComponent {
  readonly proposal = input.required<AgencyProposal>();
  /** Le bien est rappelé quand la demande n'est pas affichée à côté. */
  readonly withProperty = input(false);
  /** Proposition de la personne connectée, ou de son équipe pour un manager. */
  readonly mine = input(true);
  readonly withdrawn = output<AgencyProposal>();

  private readonly api = inject(MarketplaceApiService);
  private readonly toast = inject(DsToastService);
  readonly busy = signal(false);
  readonly confirming = signal(false);

  readonly tag = computed(() => proposalTag(this.proposal().status));
  readonly canWithdraw = computed(() => isPending(this.proposal()));
  readonly mention = VALUATION_DISPLAYED_PRICES;
  readonly outcome = computed(() => OUTCOMES[this.proposal().status] ?? this.tag().label);
  readonly services = computed(() => this.proposal().services.map(s => SERVICE_LABELS[s] ?? s).join(', '));
  readonly estimate = computed(() => {
    const { estimateMin: min, estimateMax: max } = this.proposal();
    if (min && max) return `${madLabel(min).replace(/ MAD$/, '')} à ${madLabel(max)}`;
    return min ? `À partir de ${madLabel(min)}` : max ? `Jusqu’à ${madLabel(max)}` : null;
  });

  readonly terms = termsLabel;
  readonly commission = commissionText;
  readonly title = propertyTitle;
  readonly place = propertyPlace;
  readonly price = propertyPrice;

  constructor() {
    const id = computed(() => this.proposal().id);
    effect(() => { id(); this.confirming.set(false); });
  }

  withdraw(): void {
    this.busy.set(true);
    this.api.withdraw(this.proposal().id).subscribe({
      next: p => { this.busy.set(false); this.confirming.set(false); this.toast.success('Proposition retirée'); this.withdrawn.emit(p); },
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Action impossible')); },
    });
  }
}
