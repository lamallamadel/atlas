import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable } from 'rxjs';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsProgressBarComponent, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { DossierPiece, DossierPieceApiService, DossierPieces } from '../../services/dossier-piece-api.service';
import type { DossierType } from '../../utils/dossier-types';
import { serverText } from '../../utils/server-text';

/** « 12 janvier 2027 ». */
function day(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  return isNaN(d.getTime()) ? '' : d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
}

/** Ce qui prouve la réception d'une pièce, en une phrase ; vide tant qu'elle est attendue. */
export function pieceProof(p: DossierPiece): string {
  const parts: string[] = [];
  if (p.signedAt) parts.push(`Signé sur Atlas le ${day(p.signedAt)}`);
  if (p.documents.length) parts.push(p.documents.map(d => d.fileName).join(', '));
  if (p.seenOnSite) {
    parts.push(['Vue sur place', p.seenBy ? `par ${p.seenBy}` : '', p.seenAt ? `le ${day(p.seenAt)}` : ''].filter(Boolean).join(' '));
  }
  return parts.join(' · ');
}

/**
 * Pièces attendues d'un dossier (SF-03 EX-CRM-059 à 061) : ce que l'agence attend pour ce type,
 * et ce qui est reçu. Une pièce est reçue par un fait vérifiable : un document rattaché, un mandat
 * signé sur Atlas, ou la mention « vue sur place » posée par un agent. La carte renseigne,
 * elle ne bloque aucune étape (R-CRM-14).
 */
@Component({
  selector: 'app-dossier-pieces',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  // Un type sans pièce attendue (Prospect, Démo) : la carte ne prend aucune place dans la colonne.
  host: { '[style.display]': "empty() ? 'none' : null" },
  imports: [DsBadgeComponent, DsButtonComponent, DsCardComponent, DsProgressBarComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <section class="dp" aria-labelledby="dp-title">
          <h2 class="dp-title" id="dp-title">{{ type().piecesTitle }}</h2>
          <p class="dp-muted" role="alert">Les pièces n’ont pas pu être chargées.</p>
          <div><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
        </section>
      </ds-card>
    } @else if (!data()) {
      <ds-skeleton variant="rect" width="100%" height="180px" [animate]="true"></ds-skeleton>
    } @else if (data()!.total > 0) {
      <ds-card [pad]="true" elevation="xs">
        <section class="dp" aria-labelledby="dp-title">
          <h2 class="dp-title" id="dp-title">{{ type().piecesTitle }}</h2>
          <div class="dp-gauge">
            <div class="dp-gauge__head"><span class="dp-muted">Pièces reçues</span>&ngsp;<strong class="dp-count">{{ data()!.received }} sur {{ data()!.total }}</strong></div>
            <ds-progress-bar [label]="gaugeLabel()" [value]="percent()" [variant]="complete() ? 'success' : 'primary'"></ds-progress-bar>
          </div>
          <ul class="dp-list">
            @for (p of data()!.pieces; track p.code) {
              <li class="dp-item">
                <div class="dp-item__head">
                  <span class="dp-label">{{ p.label }}</span>&ngsp;
                  <ds-badge [status]="p.received ? 'success' : 'neutral'" size="sm">{{ p.received ? 'Reçue' : 'Attendue' }}</ds-badge>
                </div>
                @if (proof(p)) { <p class="dp-muted">{{ proof(p) }}</p> }
                @if (p.seenOnSite) {
                  <div><ds-button appWriteAction variant="ghost" size="sm" [loading]="saving() === p.code" [disabled]="saving() !== null && saving() !== p.code"
                    [ariaLabel]="'Retirer la mention « vue sur place » : ' + p.label" (dsClick)="unmark(p)">Retirer la mention</ds-button></div>
                } @else if (!p.received) {
                  <div><ds-button appWriteAction variant="ghost" size="sm" [loading]="saving() === p.code" [disabled]="saving() !== null && saving() !== p.code"
                    [ariaLabel]="'Vue sur place : ' + p.label" (dsClick)="mark(p)">Vue sur place</ds-button></div>
                }
              </li>
            }
          </ul>
          @if (error()) { <p class="dp-error" role="alert">{{ error() }}</p> }
          <p class="dp-muted">Pour joindre un fichier, déposez-le dans l’onglet « {{ type().documentsTab }} » en choisissant la pièce. « Vue sur place » : vous avez vu l’original, sans en garder de copie.</p>
        </section>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: block; min-width: 0; }
    .dp { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .dp-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .dp-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); overflow-wrap: anywhere; }
    .dp-gauge { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .dp-gauge__head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2); }
    .dp-count { font-size: 14px; font-weight: 700; color: var(--ds-text); }
    .dp-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
    .dp-item { display: flex; flex-direction: column; gap: var(--ds-space-1); padding: var(--ds-space-2) 0; border-top: 1px solid var(--ds-divider); min-width: 0; }
    .dp-item__head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .dp-label { font-size: 14px; font-weight: 600; line-height: 1.4; color: var(--ds-text); overflow-wrap: anywhere; }
    .dp-error { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-error); }
  `],
})
export class DossierPiecesComponent {
  private readonly api = inject(DossierPieceApiService);

  readonly dossierId = input.required<number>();
  readonly type = input.required<DossierType>();
  /** L'état des pièces a changé : la fiche relit ce qui en dépend. */
  readonly changed = output<DossierPieces>();

  readonly data = signal<DossierPieces | null>(null);
  readonly failed = signal(false);
  /** Code de la pièce en cours d'enregistrement. */
  readonly saving = signal<string | null>(null);
  readonly error = signal('');

  readonly empty = computed(() => !this.failed() && this.data()?.total === 0);
  readonly complete = computed(() => { const d = this.data(); return !!d && d.total > 0 && d.received >= d.total; });
  readonly percent = computed(() => { const d = this.data(); return d && d.total > 0 ? Math.round((d.received / d.total) * 100) : 0; });
  readonly gaugeLabel = computed(() => { const d = this.data(); return d ? `Pièces reçues : ${d.received} sur ${d.total}` : 'Pièces reçues'; });

  constructor() {
    // Relit quand la fiche passe à un autre dossier ou que son type vient d'être précisé.
    effect(() => {
      this.dossierId();
      this.type();
      untracked(() => this.load());
    });
  }

  proof(p: DossierPiece): string {
    return pieceProof(p);
  }

  load(): void {
    this.failed.set(false);
    this.error.set('');
    this.api.pieces(this.dossierId()).subscribe({
      next: d => this.data.set(d),
      error: () => { this.data.set(null); this.failed.set(true); },
    });
  }

  mark(p: DossierPiece): void {
    this.save(p, () => this.api.markSeen(this.dossierId(), p.code), 'La mention n’a pas pu être enregistrée.');
  }

  unmark(p: DossierPiece): void {
    this.save(p, () => this.api.unmarkSeen(this.dossierId(), p.code), 'La mention n’a pas pu être retirée.');
  }

  /** Une seule demande à la fois : un second clic pendant l'enregistrement n'envoie rien. */
  private save(p: DossierPiece, call: () => Observable<DossierPieces>, fallback: string): void {
    if (this.saving()) return;
    this.saving.set(p.code);
    this.error.set('');
    call().subscribe({
      next: d => { this.saving.set(null); this.data.set(d); this.changed.emit(d); },
      error: (err: HttpErrorResponse) => { this.saving.set(null); this.error.set(serverText(err.error?.detail, fallback)); },
    });
  }
}
