import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, catchError, combineLatest, filter, map, of, startWith, switchMap, tap } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import {
  DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsDialogService, DsEmptyStateComponent, DsSkeletonComponent, DsTabsComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { FeatureService } from '../../services/feature.service';
import { Absence, MEETING_FEATURE, MeetingPage, MeetingsApiService } from '../../services/meetings-api.service';
import { localIso } from '../../utils/agenda';
import { ABSENCE_REASONS, MODULE_OFF, NO_VIDEO, absenceDates, meetingBadge, meetingDay, meetingInfo, meetingMessage, meetingReported } from '../../utils/meeting-view';
import { AbsenceDialogComponent } from './absence-dialog.component';
import { MeetingCodeDialogComponent } from './meeting-code-dialog.component';
import { MeetingFormDialogComponent } from './meeting-form-dialog.component';

type Tab = 'a-venir' | 'passees' | 'absences';
const TABS: { value: Tab; label: string }[] = [
  { value: 'a-venir', label: 'À venir' },
  { value: 'passees', label: 'Passées' },
  { value: 'absences', label: 'Absences' },
];

/** Atlas Meeting : réunions de l'équipe et absences. L'adresse porte l'onglet et la page. */
@Component({
  selector: 'app-reunions',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink, DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, DsTabsComponent, PageHeaderComponent, WriteActionDirective,
  ],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Activité" titleBefore="Atlas" titleAccent="Meeting"
        description="Les réunions de votre équipe, avec l’ordre du jour, les décisions et les actions au même endroit.">
        @if (enabled()) {
          <ng-container slot="actions">
            @if (tab() === 'absences') {
              <ds-button appWriteAction variant="marine" prefixIcon="plus" (dsClick)="declare()">Déclarer une absence</ds-button>
            } @else {
              @if (list()?.videoReady) { <ds-button appWriteAction variant="ghost" (dsClick)="code()">Rejoindre avec un code</ds-button> }
              <ds-button appWriteAction variant="marine" prefixIcon="plus" (dsClick)="plan()">Planifier</ds-button>
              @if (list()?.videoReady) { <ds-button appWriteAction variant="copper" prefixIcon="video" [loading]="starting()" [disabled]="starting()" (dsClick)="instant()">Réunion instantanée</ds-button> }
            }
          </ng-container>
        }
      </ds-page-header>

      @if (!enabled()) {
        <ds-empty-state icon="video-off" [title]="moduleOff" description="L’administrateur peut en demander l’activation à l’équipe Atlas."></ds-empty-state>
      } @else {
        <ds-tabs [tabs]="tabs" [activeTab]="tab()" label="Réunions et absences" (tabChange)="go({ onglet: $event, page: null })"></ds-tabs>

        @if (tab() === 'absences') {
          <p class="pro-muted rn-note">{{ management ? 'Vous lisez les motifs. Vos agents voient seulement «\u00a0Absent\u00a0».' : 'Vos collègues voient seulement «\u00a0Absent\u00a0». La direction lit le motif.' }}</p>
        } @else if (tab() === 'a-venir' && list()?.videoReady === false) {
          <p class="pro-muted rn-note">{{ noVideo }}</p>
        }

        @if (refusal(); as why) { <div class="pro-failed" role="alert"><p>{{ why }}</p></div> }
        @if (failed()) {
          <div class="pro-failed" role="alert"><p>{{ tab() === 'absences' ? 'Les absences' : 'Les réunions' }} n’ont pas pu être chargées.</p><ds-button variant="ghost" size="sm" (dsClick)="reload()">Réessayer</ds-button></div>
        } @else if (loading()) {
          <ds-card><div aria-busy="true" aria-label="Chargement"><ds-skeleton variant="rect" height="72px"></ds-skeleton></div></ds-card>
        } @else if (absences(); as all) {
          @if (all.length) {
            <ds-card>
              <h2 class="rn-title rn-title--card">En cours et à venir</h2>
              <ul class="rn-list">
                @for (a of all; track a.id) {
                  <li>
                    <ds-avatar [name]="a.userName" aria-hidden="true"></ds-avatar>
                    <div class="rn-main"><strong>{{ a.userName }}</strong><p class="pro-muted">{{ dates(a) }}</p></div>
                    <ds-badge status="warning">{{ a.reason ? reasons[a.reason] : 'Absent' }}</ds-badge>
                    @if (a.canRemove) { <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Retirer l’absence de ' + a.userName" (dsClick)="remove(a)">Retirer</ds-button> }
                  </li>
                }
              </ul>
            </ds-card>
          } @else {
            <ds-empty-state icon="calendar" title="Aucune absence déclarée" description="Les jours d’absence sortent des créneaux de visite en ligne et des rendez-vous."></ds-empty-state>
          }
        } @else if (list(); as p) {
          @if (p.content.length) {
            <ds-card>
              <ul class="rn-list">
                @for (m of p.content; track m.id) {
                  <li>
                    <time class="rn-time" [attr.datetime]="m.startTime"><strong>{{ m.startTime.slice(11, 16) }}</strong><span class="pro-muted">{{ day(m.startTime) }}</span></time>
                    <div class="rn-main">
                      <div class="rn-head"><h2 class="rn-title"><a [routerLink]="['/pro/reunions', m.id]">{{ m.title }}</a></h2>@if (badge(m); as b) { <ds-badge [status]="b.status">{{ b.label }}</ds-badge> }</div>
                      <p class="pro-muted">{{ info(m, me) }}</p>
                    </div>
                    @if (m.canEnter && p.videoReady) { <a class="rn-join" [routerLink]="['/pro/reunions', m.id]" [attr.aria-label]="'Rejoindre : ' + m.title">Rejoindre</a> }
                    @if (reported(m)) { <a class="rn-report" [routerLink]="['/pro/reunions', m.id, 'compte-rendu']" [attr.aria-label]="'Compte rendu : ' + m.title">Compte rendu</a> }
                  </li>
                }
              </ul>
            </ds-card>
            @if (p.totalPages > 1) {
              <nav class="pro-pages" aria-label="Pages">
                <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="go({ page: page() - 1 || null })">Précédent</ds-button>
                <span>Page {{ page() + 1 }} sur {{ p.totalPages }}</span>
                <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= p.totalPages" (dsClick)="go({ page: page() + 1 })">Suivant</ds-button>
              </nav>
            }
          } @else if (tab() === 'passees') {
            <ds-empty-state icon="clock" title="Aucune réunion passée" description="Vos réunions terminées ou annulées resteront ici."></ds-empty-state>
          } @else {
            <ds-empty-state icon="calendar" title="Aucune réunion prévue" description="Planifiez le prochain point d’équipe : les participants sont prévenus et leur agenda se met à jour."></ds-empty-state>
          }
        }
      }
    </div>
  `,
  styles: [`
    .rn-note { margin: 0; }
    .rn-title { margin: 0; font-family: var(--ds-font-display); font-size: 18px; font-weight: 500; overflow-wrap: anywhere; }
    .rn-title--card { margin-bottom: 14px; }
    .rn-title a { padding: 0; color: var(--ds-text); text-decoration: none; }
    .rn-title a:hover { color: var(--ds-marine); text-decoration: underline; }
    .rn-list { list-style: none; margin: 0; padding: 0; }
    .rn-list li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3); padding: 14px 0; }
    .rn-list li + li { border-top: 1px solid var(--ds-divider); }
    .rn-list li:first-child { padding-top: 0; }
    .rn-list li:last-child { padding-bottom: 0; }
    .rn-time { display: grid; gap: 2px; width: 104px; }
    .rn-main { flex: 1 1 200px; min-width: 0; }
    .rn-main p { margin: 4px 0 0; }
    .rn-report { padding: 0; color: var(--ds-marine); }
    .rn-join { padding: 0; color: var(--ds-marine); font-weight: 600; }
    .rn-head { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); }
  `],
})
export class ReunionsComponent {
  private readonly api = inject(MeetingsApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly dialogs = inject(DsDialogService);
  private readonly toasts = inject(DsToastService);
  private readonly features = inject(FeatureService);
  private readonly destroyed = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  readonly me = this.auth.getUserId();
  readonly management = isManagerOrAdmin(this.auth);

  readonly tabs = TABS;
  readonly tab = signal<Tab>('a-venir');
  readonly page = signal(0);
  readonly list = signal<MeetingPage | null>(null);
  readonly absences = signal<Absence[] | null>(null);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly starting = signal(false);
  readonly refusal = signal<string | null>(null);
  readonly enabled = computed(() => !this.features.ready() || this.features.isEnabled(MEETING_FEATURE));
  private readonly again = new Subject<void>();

  readonly moduleOff = MODULE_OFF;
  readonly noVideo = NO_VIDEO;
  readonly reasons = ABSENCE_REASONS;
  readonly day = meetingDay;
  readonly info = meetingInfo;
  readonly badge = meetingBadge;
  readonly reported = meetingReported;

  constructor() {
    this.features.load();
    const open = toObservable(computed(() => this.features.ready() && this.enabled())).pipe(filter(Boolean));
    const address = this.route.queryParamMap.pipe(
      tap((q) => {
        this.tab.set(TABS.find((t) => t.value === q.get('onglet'))?.value ?? 'a-venir');
        this.page.set(Math.max(0, Math.trunc(Number(q.get('page'))) || 0));
      }),
    );
    combineLatest([address, this.again.pipe(startWith(undefined)), open])
      .pipe(
        tap(() => {
          this.loading.set(true);
          this.failed.set(false);
          this.refusal.set(null);
          this.list.set(null);
          this.absences.set(null);
        }),
        // Une réponse de l'onglet quitté ne remplace pas la suivante.
        switchMap(() => this.read().pipe(catchError(() => of(null)))),
        takeUntilDestroyed(),
      )
      .subscribe((show) => {
        this.loading.set(false);
        if (show) show();
        else this.failed.set(true);
      });
  }

  private read() {
    if (this.tab() === 'absences') {
      const now = new Date();
      const to = new Date(now.getFullYear() + 1, now.getMonth(), now.getDate());
      return this.api.absences(localIso(now).slice(0, 10), localIso(to).slice(0, 10)).pipe(map((a) => () => this.absences.set(a)));
    }
    return this.api.list(this.tab() === 'passees' ? 'PAST' : 'UPCOMING', this.page()).pipe(map((p) => () => this.list.set(p)));
  }

  dates(a: Absence): string { return absenceDates(a.startDate, a.endDate); }

  reload(): void { this.again.next(); }

  go(queryParams: Record<string, unknown>): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' });
  }

  plan(): void {
    this.dialogs.open<boolean>(MeetingFormDialogComponent, { width: '600px', data: {} }).closed
      .pipe(filter(Boolean), takeUntilDestroyed(this.destroyed)).subscribe(() => this.reload());
  }

  code(): void {
    this.dialogs.open<number>(MeetingCodeDialogComponent, { width: '440px' }).closed
      .pipe(filter(Boolean), takeUntilDestroyed(this.destroyed)).subscribe((id) => this.enter(id));
  }

  instant(): void {
    if (this.starting()) return;
    this.starting.set(true);
    this.refusal.set(null);
    this.api.instant().pipe(takeUntilDestroyed(this.destroyed)).subscribe({
      next: (v) => this.enter(v.meeting.id),
      error: (e) => {
        this.starting.set(false);
        this.refusal.set(meetingMessage(e, 'La réunion n’a pas pu être lancée. Réessayez dans un instant.'));
      },
    });
  }

  private enter(id: number): void { void this.router.navigate(['/pro/reunions', id]); }

  declare(): void {
    // Échap après l'enregistrement ferme sans rien rendre : on relit toujours.
    this.dialogs.open<boolean>(AbsenceDialogComponent, { width: '520px' }).closed
      .pipe(takeUntilDestroyed(this.destroyed)).subscribe(() => this.reload());
  }

  remove(a: Absence): void {
    this.dialogs.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '440px',
      data: { title: 'Retirer cette absence\u00a0?', message: `${a.userName} · ${this.dates(a)}. Ces jours redeviennent libres dans l’agenda.`, confirmLabel: 'Retirer', cancelLabel: 'Garder' },
    }).closed.pipe(filter(Boolean), switchMap(() => this.api.removeAbsence(a.id)), takeUntilDestroyed(this.destroyed)).subscribe({
      next: () => { this.toasts.success('Absence retirée'); this.reload(); },
      error: (e) => this.toasts.error(meetingMessage(e, 'L’absence n’a pas pu être retirée. Réessayez dans un instant.')),
    });
  }
}
