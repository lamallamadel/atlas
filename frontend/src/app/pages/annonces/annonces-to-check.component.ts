import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subject, catchError, debounceTime, filter, of, switchMap } from 'rxjs';
import { AnnonceApiService, AnnonceResponse, ListingChecks, ListingWork } from '../../services/annonce-api.service';
import { AuthService } from '../../services/auth.service';
import { isManagerOrAdmin } from '../../services/agency-role';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { ListingThumbComponent } from '../../components/listing-thumb.component';
import { fraudStatus } from '../../components/listing-trust.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { annonceStatusLabel, formatAnnoncePrice } from '../../utils/annonce-format';
import { categoryLabel, isRentType } from '../../utils/annonce-referentials';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent,
  DsProgressBarComponent, DsSkeletonComponent, DsTextareaComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';

/** Seuil du brain à partir duquel une annonce est signalée. */
const FLAGGED = 25;

/**
 * Doublons et risques de fraude trouvés par Atlas : la raison du signalement, l'annonce qui se
 * ressemble à côté, et ce qu'on peut faire (corriger le prix, archiver, faire valider).
 */
@Component({
  selector: 'app-annonces-to-check',
  standalone: true,
  imports: [
    FormsModule, RouterLink, WriteActionDirective, ListingThumbComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent,
    DsEmptyStateComponent, DsIconComponent, DsInputComponent, DsProgressBarComponent, DsSkeletonComponent, DsTextareaComponent, PageHeaderComponent,
  ],
  templateUrl: './annonces-to-check.component.html',
  styleUrls: ['./annonces-to-check.component.scss'],
})
export class AnnoncesToCheckComponent implements OnInit {
  private readonly api = inject(AnnonceApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly toast = inject(DsToastService);
  readonly isManager = isManagerOrAdmin(inject(AuthService));

  readonly list = signal<AnnonceResponse[] | null>(null);
  readonly failed = signal(false);
  private readonly selectedId = signal<number | null>(null);
  readonly current = computed(() => this.list()?.find(a => a.id === this.selectedId()) ?? this.list()?.[0] ?? null);
  /** L'annonce qui ressemble à celle affichée ; `null` si elle n'existe plus. */
  readonly twin = signal<AnnonceResponse | null | undefined>(undefined);
  readonly work = signal<Record<number, ListingWork>>({});
  readonly busy = signal(false);

  price = '';
  surface = '';
  reason = '';
  /** Nouveau calcul pendant la correction ; sinon celui de l'enregistrement. */
  readonly recheck = signal<ListingChecks['fraud']>(null);
  private readonly edited = new Subject<void>();

  readonly hasDuplicate = computed(() => !!this.current()?.duplicateStatut && !!this.current()?.duplicateOfId);
  readonly flaggedFraud = computed(() => (this.current()?.fraudScore ?? 0) >= FLAGGED);
  readonly fraud = computed(() => {
    const a = this.current();
    const r = this.recheck();
    return {
      score: r?.score ?? a?.fraudScore ?? 0,
      statut: r?.statut ?? a?.fraudStatut ?? 'SAIN',
      alertes: r?.alertes ?? a?.fraudAlertes ?? [],
      perM2: r?.pricePerM2 ?? (a?.price && a.surface ? Math.round(a.price / a.surface) : null),
    };
  });
  readonly fraudText = computed(() => {
    const s = this.fraud().statut;
    return s === 'FRAUDULEUX' ? 'Fraude probable. La publication est bloquée.' : s === 'SUSPECT' ? 'Annonce suspecte. Vérifiez avant de publier.' : 'Aucune anomalie.';
  });

  constructor() {
    this.edited.pipe(
      debounceTime(400),
      filter(() => !!this.current() && this.number(this.price) > 0 && this.number(this.surface) > 0),
      switchMap(() => {
        const a = this.current()!;
        return this.api.checks({
          annonceId: a.id, category: a.category, type: a.type, city: a.city,
          price: this.number(this.price), surface: this.number(this.surface),
        }).pipe(catchError(() => of(null)));
      }),
      takeUntilDestroyed(inject(DestroyRef)),
    ).subscribe(r => this.recheck.set(r?.fraud ?? null));
  }

  ngOnInit(): void {
    this.selectedId.set(Number(this.route.snapshot.queryParamMap.get('id')) || null);
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.list({ toCheck: true, size: 50, sort: 'id,desc' }).subscribe({
      next: p => {
        this.list.set(p.content);
        this.open(this.current());
      },
      error: () => this.failed.set(true),
    });
  }

  choose(a: AnnonceResponse): void {
    this.selectedId.set(a.id);
    this.open(a);
  }

  private open(a: AnnonceResponse | null): void {
    this.recheck.set(null);
    this.reason = '';
    this.twin.set(undefined);
    this.price = a?.price != null ? String(a.price) : '';
    this.surface = a?.surface != null ? String(a.surface) : '';
    if (!a) return;
    const ids = [a.id];
    if (a.duplicateOfId) {
      ids.push(a.duplicateOfId);
      this.api.getById(a.duplicateOfId).subscribe({
        next: t => { if (this.current()?.id === a.id) this.twin.set(t); },
        error: () => { if (this.current()?.id === a.id) this.twin.set(null); },
      });
    }
    this.api.work(ids).subscribe({
      next: rows => this.work.update(w => ({ ...w, ...Object.fromEntries(rows.map(r => [r.annonceId, r])) })),
      error: () => undefined,
    });
  }

  onEdit(): void {
    this.edited.next();
  }

  get changed(): boolean {
    const a = this.current();
    return !!a && this.number(this.price) > 0 && this.number(this.surface) > 0
      && (this.number(this.price) !== a.price || this.number(this.surface) !== a.surface);
  }

  saveFigures(): void {
    const a = this.current();
    if (!a || !this.changed) return;
    this.busy.set(true);
    const figures = { price: this.number(this.price), surface: this.number(this.surface) };
    // Le score enregistré arrive quelques secondes plus tard : on demande le même calcul tout de suite.
    this.api.update(a.id, figures).pipe(
      switchMap(saved => this.api.checks({ annonceId: a.id, category: a.category, type: a.type, city: a.city, ...figures }).pipe(
        catchError(() => of(null)),
        switchMap(r => of({ saved, fraud: r?.fraud })),
      )),
    ).subscribe({
      next: ({ saved, fraud }) => {
        this.busy.set(false);
        this.toast.success('Annonce corrigée');
        if (fraud && fraud.score < FLAGGED && !this.hasDuplicate()) {
          this.done(a.id);
          return;
        }
        const updated = { ...saved, toCheck: true, duplicateOfId: a.duplicateOfId, duplicateStatut: a.duplicateStatut, duplicateSimilarity: a.duplicateSimilarity };
        if (fraud) Object.assign(updated, { fraudScore: fraud.score, fraudStatut: fraud.statut, fraudAlertes: fraud.alertes });
        this.list.update(l => l?.map(x => (x.id === a.id ? updated : x)) ?? l);
        this.recheck.set(null);
      },
      error: err => this.fail(err, 'L’annonce n’a pas pu être corrigée'),
    });
  }

  archive(): void {
    const a = this.current();
    if (!a) return;
    this.busy.set(true);
    this.api.applyTransition(a.id, 'ANN_T_ARCHIVE').subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success(`Annonce n° ${a.id} archivée`);
        // L'autre annonce de la paire n'est plus bloquée : le serveur a retiré son signalement.
        this.list.update(l => l?.filter(x => x.id !== a.id && !(x.duplicateOfId === a.id && (x.fraudScore ?? 0) < FLAGGED)) ?? l);
        this.next();
      },
      error: err => this.fail(err, 'L’annonce n’a pas pu être archivée'),
    });
  }

  approve(): void {
    const a = this.current();
    const reason = this.reason.trim();
    if (!a || !reason) return;
    this.busy.set(true);
    this.api.overrideTrust(a.id, reason).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success('Annonce validée');
        this.done(a.id);
      },
      error: err => this.fail(err, 'L’annonce n’a pas pu être validée'),
    });
  }

  private fail(err: unknown, fallback: string): void {
    this.busy.set(false);
    this.toast.error(serverMessage(err, fallback));
  }

  private done(id: number): void {
    this.list.update(l => l?.filter(x => x.id !== id) ?? l);
    this.next();
  }

  private next(): void {
    this.selectedId.set(null);
    this.open(this.current());
  }

  private number(v: string | number | null): number {
    return Number(v) || 0;
  }

  signals(a: AnnonceResponse): string[] {
    const out: string[] = [];
    if (a.duplicateStatut && a.duplicateOfId) out.push(`Doublon, ${Math.round(a.duplicateSimilarity ?? 0)} %`);
    if ((a.fraudScore ?? 0) >= FLAGGED) out.push(`${a.fraudStatut === 'FRAUDULEUX' ? 'Fraude probable' : 'Suspecte'}, ${a.fraudScore} sur 100`);
    return out;
  }

  /** Les deux annonces, ligne par ligne ; `differs` : la valeur n'est pas la même. */
  compare(a: AnnonceResponse, b: AnnonceResponse): { label: string; mine: string; other: string; differs: boolean }[] {
    const row = (label: string, get: (x: AnnonceResponse) => string) => {
      const mine = get(a) || 'Non précisé';
      const other = get(b) || 'Non précisé';
      return { label, mine, other, differs: mine !== other };
    };
    return [
      row('Titre', x => x.title),
      row('Catégorie', x => categoryLabel(x.category)),
      row('Prix', x => formatAnnoncePrice(x)),
      row('Surface', x => (x.surface ? `${x.surface} m²` : '')),
      row('Quartier', x => x.district || x.city || ''),
      row('Pièces', x => (x.rooms ? String(x.rooms) : '')),
      row('Étage', x => (x.floor === 0 ? 'Rez-de-chaussée' : x.floor != null ? String(x.floor) : '')),
      row('Statut', x => annonceStatusLabel(x.status)),
      row('Créée le', x => (x.createdAt ? new Date(x.createdAt).toLocaleDateString('fr-FR') : '')),
    ];
  }

  similarity(a: AnnonceResponse): number {
    return Math.round(a.duplicateSimilarity ?? 0);
  }

  place(a: AnnonceResponse): string {
    return [a.district || a.city, a.surface ? `${a.surface} m²` : '', `n° ${a.id}`].filter(Boolean).join(' · ');
  }

  readonly priceOf = formatAnnoncePrice;
  readonly fraudStatus = fraudStatus;
  readonly isRent = isRentType;
  readonly thousands = (n: number): string => new Intl.NumberFormat('fr-FR').format(n);
}
