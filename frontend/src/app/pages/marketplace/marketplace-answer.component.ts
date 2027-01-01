import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsIconComponent, DsInputComponent, DsSelectComponent, DsTextareaComponent, DsToastService,
} from '../../design-system';
import type { DsSelectOption } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { SERVICE_LABELS } from '../../services/mandate-api.service';
import type { CommissionKind, CommissionPayer, MandateType } from '../../services/mandate-api.service';
import { AgencyRequest, MarketplaceApiService } from '../../services/marketplace-api.service';
import { closedReason } from '../../utils/marketplace-view';
import { VALUATION_DISPLAYED_PRICES } from '../../utils/valuation-pdf';
import { MarketplaceProposalComponent } from './marketplace-proposal.component';
import { MarketplaceValuationComponent, TakenRange } from './marketplace-valuation.component';

/** Ce qui ne concerne que la vente ou que la location. */
const ONLY_RENT = ['TENANT_SELECTION', 'RENT_MANAGEMENT'];

interface Draft {
  mandateType: MandateType;
  duration: string;
  commissionKind: CommissionKind;
  commissionValue: number | string | null;
  commissionPayer: CommissionPayer;
  estimateMin: number | string | null;
  estimateMax: number | string | null;
  services: string[];
  message: string;
  /** La fourchette reprise d'une estimation calculée, telle qu'elle a été reprise. */
  taken: TakenRange | null;
}

/**
 * Réponse de l'agence à une demande : le formulaire, puis la proposition envoyée. Un texte
 * commencé est gardé tant qu'on reste sur la bourse, même en regardant une autre demande. Au-dessus
 * du formulaire, le bloc « Estimation » calcule une fourchette que l'agent peut reprendre (SF-33,
 * EX-AGT-092) : la mention du calcul ne part que si les deux montants sont restés ceux du calcul.
 */
@Component({
  selector: 'app-marketplace-answer',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsIconComponent, DsInputComponent, DsSelectComponent,
    DsTextareaComponent, WriteActionDirective, MarketplaceProposalComponent, MarketplaceValuationComponent,
  ],
  template: `
    @let r = request();
    @if (r.myProposal; as p) {
      <app-marketplace-proposal [proposal]="p" [mine]="mine()" (withdrawn)="changed.emit({ request: { ...r, myProposal: $event }, declined: false })"></app-marketplace-proposal>
    } @else if (r.canPropose) {
      <app-marketplace-valuation [request]="r" (rangeTaken)="take($event)"></app-marketplace-valuation>
      <ds-card [pad]="true" elevation="xs">
        <form class="mk-box" aria-labelledby="mk-answer" (ngSubmit)="propose()">
          <h2 class="mk-title" id="mk-answer">Votre proposition</h2>
          @if (r.declined) { <p class="mk-note"><ds-icon name="info" [size]="16" aria-hidden="true"></ds-icon><span>Vous avez répondu que vous ne pouviez pas. Vous pouvez encore proposer.</span></p> }
          @let d = draft();
          <div class="mk-two">
            <ds-select label="Mandat" name="type" [options]="typeOptions()" [(ngModel)]="d.mandateType"></ds-select>
            <ds-select label="Durée" name="duration" [options]="durations" [(ngModel)]="d.duration"></ds-select>
          </div>
          <div class="mk-two">
            <ds-select label="Commission" name="kind" [options]="kinds" [ngModel]="d.commissionKind" (ngModelChange)="setKind($event)"></ds-select>
            <ds-input [label]="d.commissionKind === 'PERCENT' ? 'Taux (%)' : 'Montant (MAD)'" name="value" type="number" [(ngModel)]="d.commissionValue"></ds-input>
          </div>
          <ds-select label="Payée par" name="payer" [options]="payers" [(ngModel)]="d.commissionPayer"></ds-select>
          <div class="mk-two">
            <ds-input [label]="r.objective === 'RENT' ? 'Loyer bas (MAD)' : 'Estimation basse (MAD)'" name="min" type="number" [(ngModel)]="d.estimateMin"></ds-input>
            <ds-input [label]="r.objective === 'RENT' ? 'Loyer haut (MAD)' : 'Estimation haute (MAD)'" name="max" type="number" [(ngModel)]="d.estimateMax"></ds-input>
          </div>
          @switch (rangeSource()) {
            @case ('CALCULATION') {
              <p class="mk-note" role="status"><ds-icon name="info" [size]="16" aria-hidden="true"></ds-icon><span>Fourchette reprise du calcul. Le propriétaire lira : « {{ mention }} »</span></p>
            }
            @case ('CHANGED') {
              <p class="mk-note" role="status"><ds-icon name="info" [size]="16" aria-hidden="true"></ds-icon><span>Montants modifiés : la proposition partira avec vos montants, sans la mention du calcul.</span></p>
            }
          }
          <fieldset class="mk-services">
            <legend>Services inclus</legend>
            @for (s of serviceKeys(); track s) {
              <ds-checkbox [name]="'svc-' + s" [label]="labels[s]" [ngModel]="d.services.includes(s)" (ngModelChange)="toggle(s, $event)"></ds-checkbox>
            }
          </fieldset>
          <ds-textarea label="Message au propriétaire" name="message" [rows]="4" [maxLength]="2000" [(ngModel)]="d.message"
            placeholder="Votre connaissance du quartier, votre méthode, vos références"></ds-textarea>
          <p class="mk-note"><ds-icon name="lock" [size]="16" aria-hidden="true"></ds-icon><span>Téléphones et e-mails écrits dans le message restent masqués jusqu’à son choix.</span></p>
          <div class="mk-actions">
            <ds-button appWriteAction variant="copper" nativeType="submit" prefixIcon="send" [loading]="busy()" [disabled]="busy() || !valid()">Envoyer la proposition</ds-button>
            @if (r.direct && !r.declined) {
              <ds-button appWriteAction variant="ghost" [disabled]="busy()" (dsClick)="decline()">Je ne peux pas</ds-button>
            }
          </div>
        </form>
      </ds-card>
    } @else {
      <ds-card [pad]="true" elevation="xs">
        <section class="mk-box" aria-labelledby="mk-closed">
          <h2 class="mk-title" id="mk-closed">Votre proposition</h2>
          <p>{{ reason(r) }}</p>
        </section>
      </ds-card>
    }
  `,
  styleUrls: ['./marketplace-panels.scss'],
})
export class MarketplaceAnswerComponent {
  readonly request = input.required<AgencyRequest>();
  readonly mine = input(true);
  readonly changed = output<{ request: AgencyRequest; declined: boolean }>();

  private readonly api = inject(MarketplaceApiService);
  private readonly toast = inject(DsToastService);
  private readonly drafts = new Map<number, Draft>();
  readonly busy = signal(false);
  readonly draft = signal<Draft>(this.blank(null));

  readonly mention = VALUATION_DISPLAYED_PRICES;
  readonly labels = SERVICE_LABELS;
  readonly reason = closedReason;
  readonly durations: DsSelectOption[] = [1, 2, 3, 6, 9, 12].map(n => ({ value: String(n), label: `${n} mois` }));
  readonly kinds: DsSelectOption[] = [{ value: 'PERCENT', label: 'Pourcentage' }, { value: 'FLAT', label: 'Forfait' }];
  readonly payers: DsSelectOption[] = [{ value: 'SELLER', label: 'Le propriétaire' }, { value: 'BUYER', label: 'L’acquéreur' }, { value: 'SHARED', label: 'Les deux' }];
  readonly typeOptions = computed<DsSelectOption[]>(() =>
    this.request().mandateTypes.map(t => ({ value: t, label: t === 'EXCLUSIVE' ? 'Exclusif' : 'Simple' })));
  readonly serviceKeys = computed(() =>
    Object.keys(SERVICE_LABELS).filter(s => this.request().objective === 'RENT' || !ONLY_RENT.includes(s)));

  constructor() {
    const id = computed(() => this.request().id);
    effect(() => {
      const key = id();
      let d = this.drafts.get(key);
      if (!d) this.drafts.set(key, (d = this.blank(this.request())));
      this.draft.set(d);
    });
  }

  private blank(r: AgencyRequest | null): Draft {
    return {
      mandateType: r?.mandateTypes[0] ?? 'SIMPLE', duration: '3', commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER',
      estimateMin: null, estimateMax: null, services: ['PHOTOS', 'VISITS', 'NEGOTIATION'], message: '', taken: null,
    };
  }

  /** « Reprendre la fourchette » : les deux montants du calcul, que l'agent peut encore changer. */
  take(range: TakenRange): void {
    this.draft.update(d => {
      const next = { ...d, estimateMin: range.low, estimateMax: range.high, taken: range };
      this.drafts.set(this.request().id, next);
      return next;
    });
  }

  /** D'où viennent les deux montants : du calcul, du calcul puis changés, ou de l'agent (null). */
  rangeSource(): 'CALCULATION' | 'CHANGED' | null {
    const d = this.draft();
    if (!d.taken) return null;
    return Number(d.estimateMin) === d.taken.low && Number(d.estimateMax) === d.taken.high ? 'CALCULATION' : 'CHANGED';
  }

  valid(): boolean {
    return Number(this.draft().commissionValue) > 0;
  }

  /** 2,5 % ne veut rien dire en dirhams : le montant est à saisir. */
  setKind(kind: CommissionKind): void {
    const d = this.draft();
    d.commissionKind = kind;
    d.commissionValue = kind === 'PERCENT' ? 2.5 : null;
  }

  toggle(key: string, on: boolean): void {
    const d = this.draft();
    d.services = on ? [...d.services, key] : d.services.filter(s => s !== key);
  }

  propose(): void {
    const r = this.request();
    const d = this.draft();
    if (this.busy() || !this.valid()) return;
    this.busy.set(true);
    this.api.propose(r.id, {
      mandateType: d.mandateType,
      durationMonths: Number(d.duration),
      commissionKind: d.commissionKind,
      commissionValue: Number(d.commissionValue),
      commissionPayer: d.commissionPayer,
      services: d.services,
      estimateMin: Number(d.estimateMin) || null,
      estimateMax: Number(d.estimateMax) || null,
      message: d.message.trim() || null,
      valuationId: this.rangeSource() === 'CALCULATION' ? d.taken?.valuationId ?? null : null,
    }).subscribe({
      next: updated => {
        this.busy.set(false);
        this.drafts.delete(r.id);
        this.toast.success('Proposition envoyée : le propriétaire est prévenu');
        this.changed.emit({ request: updated, declined: false });
      },
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Envoi impossible')); },
    });
  }

  decline(): void {
    this.busy.set(true);
    this.api.declineDirect(this.request().id).subscribe({
      next: updated => { this.busy.set(false); this.toast.success('Le propriétaire est prévenu'); this.changed.emit({ request: updated, declined: true }); },
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Action impossible')); },
    });
  }
}
