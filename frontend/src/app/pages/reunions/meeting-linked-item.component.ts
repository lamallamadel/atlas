import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { Observable, catchError, map, of, switchMap, tap } from 'rxjs';
import { DsButtonComponent } from '../../design-system';
import { AnnonceApiService } from '../../services/annonce-api.service';
import { DossierApiService } from '../../services/dossier-api.service';
import type { MeetingLinkKind } from '../../services/meetings-api.service';
import { statusLabel } from '../../utils/activity-view';
import { formatAnnoncePrice } from '../../utils/annonce-format';
import { typeLabel } from '../../utils/annonce-referentials';

interface Shown {
  title: string;
  details: string;
}

/** Annonce ou dossier présenté : lu par chacun avec ses propres droits. */
@Component({
  selector: 'app-meeting-linked-item',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent],
  template: `
    <div class="mi">
      @if (by(); as who) { <p class="mi-muted">Présenté par {{ who }}</p> }
      @if (item(); as it) {
        <h2 class="mi-title">{{ it.title }}</h2>
        @if (it.details) { <p>{{ it.details }}</p> }
        <p class="mi-muted">Chaque participant ouvre cet élément avec ses propres droits.</p>
        <a class="mi-link" [href]="address()" target="_blank" rel="noopener">{{ kind() === 'DOSSIER' ? 'Ouvrir le dossier' : 'Ouvrir l’annonce' }} (nouvel onglet)</a>
      } @else if (failed() === 'rights') {
        <h2 class="mi-title">Élément hors de vos droits</h2>
        <p class="mi-muted">Demandez l’accès à votre manager si vous devez le lire.</p>
      } @else if (failed()) {
        <p role="alert">L’élément n’a pas pu être chargé.</p>
        <ds-button variant="ghost" size="sm" (dsClick)="again.set(again() + 1)">Réessayer</ds-button>
      } @else { <p class="mi-muted" aria-busy="true">Chargement…</p> }
    </div>
  `,
  styles: [`
    .mi { display: grid; gap: var(--ds-space-3); justify-items: start; padding: var(--ds-space-6); overflow-wrap: anywhere; }
    .mi p { margin: 0; }
    .mi-title { margin: 0; font-family: var(--ds-font-display); font-size: 24px; font-weight: 500; }
    .mi-muted { color: var(--ds-text-muted); }
    .mi-link { padding: 0; color: var(--ds-marine); }
  `],
})
export class MeetingLinkedItemComponent {
  private readonly annonces = inject(AnnonceApiService);
  private readonly dossiers = inject(DossierApiService);

  readonly kind = input.required<MeetingLinkKind>();
  readonly itemId = input.required<number>();
  readonly by = input('');
  readonly item = signal<Shown | null>(null);
  readonly failed = signal<'rights' | 'error' | null>(null);
  readonly again = signal(0);
  // Un autre onglet : suivre le lien ici ferait quitter la salle.
  readonly address = computed(() => `/pro/${this.kind() === 'DOSSIER' ? 'dossiers' : 'annonces'}/${this.itemId()}`);

  constructor() {
    toObservable(computed(() => ({ kind: this.kind(), id: this.itemId(), try: this.again() }))).pipe(
      tap(() => { this.item.set(null); this.failed.set(null); }),
      switchMap(({ kind, id }) => this.read(kind, id).pipe(catchError((e: HttpErrorResponse) => of(e)))),
      takeUntilDestroyed(),
    ).subscribe((r) => {
      if (r instanceof HttpErrorResponse) this.failed.set([403, 404].includes(r.status) ? 'rights' : 'error');
      else this.item.set(r);
    });
  }

  private read(kind: MeetingLinkKind, id: number): Observable<Shown> {
    const line = (...parts: (string | null | undefined | false)[]) => parts.filter(Boolean).join(' · ');
    return kind === 'DOSSIER'
      ? this.dossiers.getById(id, true).pipe(map((d) => ({ title: d.leadName || `Dossier n° ${d.id}`, details: line(d.statusCode && statusLabel(d.statusCode), d.annonceTitle) })))
      : this.annonces.getById(id, true).pipe(map((a) => ({ title: a.title, details: line(typeLabel(a.type), formatAnnoncePrice(a), !!a.surface && `${a.surface} m²`, a.city) })));
  }
}
