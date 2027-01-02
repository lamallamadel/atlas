import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, Subject, of } from 'rxjs';
import { catchError, debounceTime, distinctUntilChanged, map, switchMap } from 'rxjs/operators';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent, DsProgressBarComponent, DsSkeletonComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import {
  DossierRetainedCandidate, DossierRetainedCandidateApiService, RetainedCandidateOption,
} from '../../services/dossier-retained-candidate-api.service';
import { stageLabel } from '../../utils/dossier-stages';
import { serverText } from '../../utils/server-text';

/** « 12 janvier 2027 ». */
function day(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  return isNaN(d.getTime()) ? '' : d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
}

/** Ce que la carte dit de l'étape « Dossier complet » ; `warning` : à regarder avant d'aller plus loin. */
export function retainedCandidateHint(r: DossierRetainedCandidate): { text: string; warning: boolean } | null {
  switch (r.hint) {
    case 'READY_FOR_COMPLETE':
      return { text: 'Toutes les pièces du candidat sont reçues : le mandat peut passer à « Dossier complet ».', warning: false };
    case 'PIECES_MISSING':
      return { text: 'Le mandat est à « Dossier complet » alors qu’il manque des pièces au dossier du candidat.', warning: true };
    case 'NO_CANDIDATE':
      return { text: 'Le mandat est à « Dossier complet » sans candidat retenu : reliez-le au dossier du locataire.', warning: true };
    default:
      return null;
  }
}

/**
 * « Candidat retenu » d'un mandat de location (SF-03 EX-CRM-087 à 089) : le dossier du locataire
 * que le bailleur retient, et où en sont ses pièces. C'est ce qui donne son sens à l'étape
 * « Dossier complet » du mandat. La carte renseigne : elle ne fait avancer ni ne bloque aucune
 * étape (R-CRM-14).
 *
 * Un candidat dont le dossier n'est pas attribué à l'utilisateur reste masqué : la carte dit
 * seulement qu'il y en a un.
 */
@Component({
  selector: 'app-dossier-retained-candidate',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent, DsProgressBarComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <section class="rc" aria-labelledby="rc-title">
          <h2 class="rc-title" id="rc-title">Candidat retenu</h2>
          <p class="rc-muted" role="alert">Cette carte n’a pas pu être chargée.</p>
          <div><ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button></div>
        </section>
      </ds-card>
    } @else if (!data()) {
      <ds-skeleton variant="rect" width="100%" height="140px" [animate]="true"></ds-skeleton>
    } @else {
      <ds-card [pad]="true" elevation="xs">
        <section class="rc" aria-labelledby="rc-title">
          <h2 class="rc-title" id="rc-title">Candidat retenu</h2>

          @if (candidate(); as c) {
            @if (c.visible) {
              <a class="rc-link" [routerLink]="['/pro/dossiers', c.dossierId]">{{ c.name || 'Dossier n° ' + c.dossierId }}</a>
              @if (c.total > 0) {
                <div class="rc-gauge">
                  <div class="rc-gauge__head"><span class="rc-muted">Pièces reçues</span>&ngsp;<strong class="rc-count">{{ c.received }} sur {{ c.total }}</strong></div>
                  <ds-progress-bar [label]="'Pièces du candidat reçues : ' + c.received + ' sur ' + c.total" [value]="percent()" [variant]="c.complete ? 'success' : 'primary'"></ds-progress-bar>
                </div>
                @if (c.missing.length) {
                  <div>
                    <p class="rc-muted" id="rc-missing">Il manque :</p>
                    <ul class="rc-missing" aria-labelledby="rc-missing">
                      @for (m of c.missing; track m) { <li>{{ m }}</li> }
                    </ul>
                  </div>
                }
              } @else {
                <p class="rc-muted">Aucune pièce n’est attendue pour ce dossier.</p>
              }
            } @else {
              <p class="rc-muted">Un candidat est retenu, mais son dossier ne vous est pas attribué : son nom et ses pièces ne s’affichent pas ici.</p>
            }
            @if (retainedBy()) { <p class="rc-muted">{{ retainedBy() }}</p> }
          } @else if (!picking()) {
            <p class="rc-muted">Reliez ce mandat au dossier du locataire que le bailleur retient : ses pièces se lisent ici, avant de passer à « Dossier complet ».</p>
          }

          @if (hint(); as h) { <p class="rc-muted" [class.rc-warning]="h.warning">{{ h.text }}</p> }
          @if (error()) { <p class="rc-error" role="alert">{{ error() }}</p> }

          @if (picking()) {
            <div class="rc-picker">
              <ds-input label="Rechercher un dossier de locataire" type="search" name="rc-search" autocomplete="off"
                [ngModel]="query()" (ngModelChange)="search($event)"></ds-input>
              @if (options(); as list) {
                @if (list.length) {
                  <ul class="rc-options" aria-label="Dossiers de locataire">
                    @for (o of list; track o.dossierId) {
                      <li class="rc-option">
                        <div class="rc-option__who">
                          <span class="rc-option__name">{{ o.name || 'Dossier n° ' + o.dossierId }}</span>
                          <span class="rc-muted">{{ optionNote(o) }}</span>
                        </div>
                        @if (o.retained) {
                          <ds-badge status="success" size="sm">Retenu</ds-badge>
                        } @else {
                          <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()"
                            [ariaLabel]="'Retenir ' + (o.name || 'le dossier n° ' + o.dossierId)" (dsClick)="retain(o)">Retenir</ds-button>
                        }
                      </li>
                    }
                  </ul>
                } @else {
                  <p class="rc-muted" role="status">{{ query().trim() ? 'Aucun dossier de locataire en cours ne correspond à cette recherche.' : 'L’agence n’a aucun dossier de locataire en cours.' }}</p>
                }
              } @else if (optionsFailed()) {
                <p class="rc-muted" role="alert">Les dossiers de locataire n’ont pas pu être chargés.</p>
              } @else {
                <ds-skeleton variant="rect" width="100%" height="72px" [animate]="true"></ds-skeleton>
              }
              <div><ds-button variant="ghost" size="sm" (dsClick)="cancel()">Annuler</ds-button></div>
            </div>
          } @else {
            <div class="rc-actions">
              @if (candidate()) {
                <ds-button appWriteAction variant="ghost" size="sm" ariaLabel="Changer de candidat retenu" [disabled]="busy()" (dsClick)="pick()">Changer</ds-button>
                <ds-button appWriteAction variant="ghost" size="sm" ariaLabel="Retirer le candidat retenu" [loading]="busy()" (dsClick)="release()">Retirer</ds-button>
              } @else {
                <ds-button appWriteAction variant="marine" size="sm" (dsClick)="pick()">Choisir un candidat</ds-button>
              }
            </div>
          }
        </section>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: block; min-width: 0; }
    .rc { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .rc-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .rc-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); overflow-wrap: anywhere; }
    .rc-warning { color: var(--ds-text); font-weight: 600; }
    .rc-error { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-error); }
    .rc-link { align-self: flex-start; font-size: 14px; font-weight: 600; color: var(--ds-marine); overflow-wrap: anywhere; }
    .rc-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .rc-gauge { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .rc-gauge__head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2); }
    .rc-count { font-size: 14px; font-weight: 700; color: var(--ds-text); }
    .rc-missing { margin: var(--ds-space-1) 0 0; padding-left: 18px; font-size: 13px; line-height: 1.5; color: var(--ds-text); overflow-wrap: anywhere; }
    .rc-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .rc-picker { display: flex; flex-direction: column; gap: var(--ds-space-3); min-width: 0; }
    .rc-options { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
    .rc-option { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); padding: var(--ds-space-2) 0; border-top: 1px solid var(--ds-divider); min-width: 0; }
    .rc-option__who { display: flex; flex-direction: column; min-width: 0; flex: 1 1 160px; }
    .rc-option__name { font-size: 14px; font-weight: 600; line-height: 1.4; color: var(--ds-text); overflow-wrap: anywhere; }
  `],
})
export class DossierRetainedCandidateComponent {
  private readonly api = inject(DossierRetainedCandidateApiService);
  private readonly destroyRef = inject(DestroyRef);

  readonly dossierId = input.required<number>();
  /** Étape du mandat : ce que la carte dit de « Dossier complet » en dépend, elle se relit s'il change. */
  readonly statusCode = input<string | null | undefined>(null);
  /** Le candidat retenu a changé : l'historique a une ligne de plus. */
  readonly changed = output<void>();

  readonly data = signal<DossierRetainedCandidate | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');

  readonly picking = signal(false);
  readonly query = signal('');
  /** Absent tant que la liste n'est pas lue. */
  readonly options = signal<RetainedCandidateOption[] | null>(null);
  readonly optionsFailed = signal(false);
  private readonly search$ = new Subject<string>();
  /** Dernière étape vue ; indéfinie avant la première lecture, qui appartient au chargement de la carte. */
  private seenStatus: string | null | undefined;

  readonly candidate = computed(() => this.data()?.candidate ?? null);
  readonly percent = computed(() => { const c = this.candidate(); return c && c.total > 0 ? Math.round((c.received / c.total) * 100) : 0; });
  readonly hint = computed(() => { const d = this.data(); return d ? retainedCandidateHint(d) : null; });

  /** « Retenu par Amine Tazi le 12 janvier 2027. » */
  readonly retainedBy = computed(() => {
    const d = this.data();
    if (!d?.candidate) return '';
    const parts = ['Retenu', d.retainedBy ? `par ${d.retainedBy}` : '', d.retainedAt ? `le ${day(d.retainedAt)}` : ''].filter(Boolean);
    return parts.length > 1 ? `${parts.join(' ')}.` : '';
  });

  constructor() {
    effect(() => {
      this.dossierId();
      untracked(() => { this.data.set(null); this.cancel(); this.load(); });
    });
    // L'étape du mandat a changé sur la fiche : la phrase sur « Dossier complet » se relit, sans vider la carte.
    effect(() => {
      const code = this.statusCode() ?? null;
      untracked(() => {
        const first = this.seenStatus === undefined;
        const moved = this.seenStatus !== code;
        this.seenStatus = code;
        if (!first && moved) this.load();
      });
    });
    this.search$.pipe(
      debounceTime(300),
      distinctUntilChanged(),
      switchMap(q => this.readOptions(q)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(list => this.showOptions(list));
  }

  load(): void {
    this.failed.set(false);
    const id = this.dossierId();
    this.api.read(id).subscribe({
      next: d => { if (this.dossierId() === id) this.data.set(d); },
      error: () => { this.data.set(null); this.failed.set(true); },
    });
  }

  /** Ouvre le choix : les dossiers de locataire en cours, ceux du bien d'abord. */
  pick(): void {
    this.error.set('');
    this.query.set('');
    this.options.set(null);
    this.optionsFailed.set(false);
    this.picking.set(true);
    this.readOptions('').subscribe(list => this.showOptions(list));
  }

  search(q: string): void {
    this.query.set(q ?? '');
    this.search$.next((q ?? '').trim());
  }

  cancel(): void {
    this.picking.set(false);
    this.options.set(null);
    this.query.set('');
  }

  optionNote(o: RetainedCandidateOption): string {
    return [o.statusCode ? stageLabel(o.statusCode) : '', o.onListing ? 'Sur une annonce de ce bien' : ''].filter(Boolean).join(' · ');
  }

  retain(o: RetainedCandidateOption): void {
    this.write(() => this.api.retain(this.dossierId(), o.dossierId), 'Le candidat n’a pas pu être retenu.');
  }

  release(): void {
    this.write(() => this.api.release(this.dossierId()), 'Le candidat retenu n’a pas pu être retiré.');
  }

  /** Une écriture à la fois : un second clic pendant l'appel n'envoie rien. */
  private write(call: () => Observable<DossierRetainedCandidate>, fallback: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    call().subscribe({
      next: d => {
        this.busy.set(false);
        this.data.set(d);
        this.cancel();
        this.changed.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(serverText(err.error?.detail, fallback));
      },
    });
  }

  private readOptions(q: string): Observable<RetainedCandidateOption[] | null> {
    return this.api.options(this.dossierId(), q).pipe(map(list => list ?? []), catchError(() => of(null)));
  }

  private showOptions(list: RetainedCandidateOption[] | null): void {
    if (!this.picking()) return;
    this.options.set(list);
    this.optionsFailed.set(list === null);
  }
}
