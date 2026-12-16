import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsFilterChipComponent,
  DsIconComponent,
  DsSkeletonComponent,
  DsToastService,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { BuyerMatch, PitchSendResult, VisitPlanResult } from '../../services/annonce-buyer-matches-api.service';
import {
  DossierMatch,
  DossierMatchesResponse,
  DossierMatchingApiService,
  DossierSearchCriteria,
  MatchScope,
} from '../../services/dossier-matching-api.service';
import { REPLY_LABELS } from '../annonce-buyer-matches.component';
import { AnnoncePitchComposerComponent, apiErrorMessage } from '../annonce-pitch-composer.component';
import { AnnonceVisitPlannerComponent } from '../annonce-visit-planner.component';
import { exclusionSummary, scoreStatus } from './dossier-criteria-form.component';

/** Biens montrés avant « Voir tous ». */
export const FIRST_PROPERTIES = 3;

/**
 * Biens qui correspondent au projet du client : score, ce qui colle et ce qui manque, puis
 * « Envoyer » (message relu par l'agent) ou « Visite » sans quitter le dossier.
 */
@Component({
  selector: 'app-dossier-properties',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    AnnoncePitchComposerComponent, AnnonceVisitPlannerComponent, DatePipe, DecimalPipe, DsBadgeComponent, DsButtonComponent,
    DsCardComponent, DsFilterChipComponent, DsIconComponent, DsSkeletonComponent, RouterLink, WriteActionDirective,
  ],
  templateUrl: './dossier-properties.component.html',
  styleUrls: ['./dossier-properties.component.scss'],
})
export class DossierPropertiesComponent {
  readonly dossierId = input.required<number>();
  readonly clientName = input<string | null>(null);
  /** Critères du client ; undefined tant qu'ils ne sont pas lus. Un changement relance la recherche. */
  readonly criteria = input<DossierSearchCriteria | null | undefined>(undefined);
  readonly visitPlanned = output<VisitPlanResult>();
  readonly sent = output<PitchSendResult>();

  private readonly api = inject(DossierMatchingApiService);
  private readonly toast = inject(DsToastService);

  readonly scope = signal<MatchScope>('ALL');
  readonly result = signal<DossierMatchesResponse | null>(null);
  readonly searching = signal(false);
  readonly failure = signal<string | null>(null);
  readonly all = signal(false);
  readonly busy = signal<string | null>(null);
  /** Bien dont le message ou la visite est ouvert. */
  readonly panel = signal<{ annonceId: number; kind: 'pitch' | 'visit'; match: BuyerMatch } | null>(null);

  readonly shown = computed(() => {
    const list = this.result()?.matches ?? [];
    return this.all() ? list : list.slice(0, FIRST_PROPERTIES);
  });
  readonly title = computed(() => {
    const count = this.result()?.matches.length;
    const who = this.clientName()?.trim().split(/\s+/)[0] || 'ce client';
    return count ? `${count} bien${count > 1 ? 's' : ''} pour ${who}` : `Biens pour ${who}`;
  });
  readonly exclusion = computed(() => { const r = this.result(); return r ? exclusionSummary(r.excluded) : null; });
  /** Ce qui convient, en bref ; ce qui manque est toujours montré en entier. */
  readonly maxReasons = 4;
  readonly scoreStatus = scoreStatus;
  readonly replyLabels = REPLY_LABELS;

  constructor() {
    effect(() => {
      const criteria = this.criteria();
      const scope = this.scope();
      const id = this.dossierId();
      if (criteria) this.search(id, scope);
      else this.result.set(null);
    });
  }

  retry(): void { this.search(this.dossierId(), this.scope()); }

  private search(id: number, scope: MatchScope): void {
    this.searching.set(true);
    this.failure.set(null);
    this.panel.set(null);
    this.api.matches(id, scope).subscribe({
      next: r => { this.searching.set(false); this.result.set(r); },
      error: (err: HttpErrorResponse) => {
        this.searching.set(false);
        this.result.set(null);
        this.failure.set(err?.status === 503
          ? 'La recherche de biens est momentanément indisponible.'
          : 'La recherche de biens a échoué.');
      },
    });
  }

  /** Retient le bien pour ce client (rien n'est envoyé), puis ouvre le message ou la visite. */
  open(m: DossierMatch, kind: 'pitch' | 'visit'): void {
    const p = this.panel();
    if (p?.annonceId === m.annonceId && p.kind === kind) { this.panel.set(null); return; }
    this.busy.set(`${kind}:${m.annonceId}`);
    this.api.choose(this.dossierId(), m.annonceId).subscribe({
      next: match => {
        this.busy.set(null);
        this.link(m.annonceId, match);
        this.panel.set({ annonceId: m.annonceId, kind, match });
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(null);
        this.toast.error(apiErrorMessage(err, 'Ce bien n’a pas pu être ouvert pour ce client'));
      },
    });
  }

  onSent(m: DossierMatch, r: PitchSendResult): void {
    this.panel.set(null);
    this.link(m.annonceId, { ...(m.link as BuyerMatch), pitchedAt: r.pitchedAt, pitchChannel: r.channel });
    this.sent.emit(r);
  }

  onPlanned(m: DossierMatch, r: VisitPlanResult): void {
    this.panel.set(null);
    this.link(m.annonceId, { ...(m.link as BuyerMatch), visitAppointmentId: r.appointmentId });
    this.visitPlanned.emit(r);
  }

  private link(annonceId: number, link: BuyerMatch): void {
    this.result.update(r => r && { ...r, matches: r.matches.map(x => (x.annonceId === annonceId ? { ...x, link } : x)) });
  }
}
