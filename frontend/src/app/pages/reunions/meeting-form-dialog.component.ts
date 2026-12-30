import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Observable, Subject, catchError, debounceTime, map, of, switchMap } from 'rxjs';
import { addMinutesLocal, defaultStart } from '../../components/annonce-visit-planner.component';
import {
  DsButtonComponent, DsCheckboxComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsInputComponent, DsSelectComponent, DsTextareaComponent, DsToastService,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AnnonceApiService } from '../../services/annonce-api.service';
import { AuthService } from '../../services/auth.service';
import { DossierApiService } from '../../services/dossier-api.service';
import { Availability, MeetingLink, MeetingLinkKind, MeetingRequest, MeetingView, MeetingsApiService } from '../../services/meetings-api.service';
import { TeamApiService, canFollowDossiers } from '../../services/team-api.service';
import { durationOptions, lastDay, localIso, minutesBetween } from '../../utils/agenda';
import { AVAILABILITY, dateText, meetingMessage, meetingStarted, weeklyAvailability } from '../../utils/meeting-view';

function plusWeeks(day: string, weeks: number): string {
  const d = new Date(`${day}T12:00:00`);
  d.setDate(d.getDate() + 7 * weeks);
  return localIso(d).slice(0, 10);
}

/**
 * Planifie ou modifie une réunion. Le formulaire enregistre lui-même et se ferme sur `true` ; un
 * refus garde la saisie.
 */
@Component({
  selector: 'app-meeting-form-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule, WriteActionDirective, DsButtonComponent, DsCheckboxComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsInputComponent, DsSelectComponent, DsTextareaComponent,
  ],
  template: `
    <ds-dialog-header (close)="close()"><span>{{ editing ? 'Modifier la réunion' : 'Planifier une réunion' }}</span></ds-dialog-header>
    <ds-dialog-content>
      <form class="ds-form-stack mf" (ngSubmit)="save()" (input)="refusal.set(null)" (change)="refusal.set(null)">
        <ds-input label="Titre" name="mf-title" placeholder="Point d’équipe, revue des mandats…" [ngModel]="title()" (ngModelChange)="title.set($event)"></ds-input>
        <div class="mf-when">
          <div class="ds-field">
            <label class="ds-field__label" for="mf-day">Date</label>
            <div class="ds-field__wrap"><input id="mf-day" class="ds-field__input" type="date" name="mf-day" required [min]="live ? '' : minDay" [max]="maxDay" [disabled]="live" [ngModel]="day()" (ngModelChange)="day.set($event); moved()" /></div>
          </div>
          <div class="ds-field">
            <label class="ds-field__label" for="mf-time">Heure</label>
            <div class="ds-field__wrap"><input id="mf-time" class="ds-field__input" type="time" step="300" name="mf-time" required [disabled]="live" [ngModel]="time()" (ngModelChange)="time.set($event); moved()" /></div>
          </div>
          <ds-select label="Durée" name="mf-duration" [options]="durations" [ngModel]="duration()" (ngModelChange)="duration.set(+$event); moved()"></ds-select>
        </div>
        @if (live) { <p class="mf-hint">La réunion a commencé : seule sa durée change.</p> }
        @if (weekly) { <p class="mf-hint">Seule cette réunion change, les autres semaines restent comme prévu.</p> }
        @if (!editing) {
          <ds-select label="Répétition" name="mf-weeks" [options]="repeats()" [ngModel]="weeks()" (ngModelChange)="repeat($event)"></ds-select>
          <!-- Toujours là : un changement fait par Atlas est annoncé. -->
          <p class="mf-hint mf-repeat" role="status">{{ shortened() }} @if (until(); as last) { {{ weeks() }} réunions, jusqu’au {{ last }}. Un collègue pris une des semaines est signalé. }</p>
        }

        <fieldset class="mf-people">
          <legend class="ds-field__label">Participants</legend>
          @for (p of people(); track p.userId) {
            <ds-checkbox [label]="p.name" [description]="states()[p.userId] ?? null" [name]="'mf-p-' + p.userId" [ngModel]="chosen().has(p.userId)" (ngModelChange)="toggle(p.userId, $event)"></ds-checkbox>
          } @empty { <p class="mf-hint">{{ teamFailed() ? 'L’équipe n’a pas pu être chargée. Fermez puis rouvrez ce formulaire.' : 'Aucun collègue à inviter pour l’instant.' }}</p> }
        </fieldset>
        @if (someTaken()) { <p class="mf-hint" role="status">Vous pouvez inviter un collègue occupé ou absent : il sera prévenu et pourra décliner.</p> }

        <ds-textarea label="Ordre du jour, un point par ligne" name="mf-agenda" [rows]="3" [ngModel]="agenda()" (ngModelChange)="agenda.set($event)"></ds-textarea>

        @if (link(); as l) {
          <div class="mf-link" role="group" [attr.aria-label]="l.kind === 'DOSSIER' ? 'Dossier lié' : 'Annonce liée'">
            <span>{{ l.kind === 'DOSSIER' ? 'Dossier' : 'Annonce' }} : <strong>{{ l.title ?? 'Élément hors de vos droits' }}</strong></span>
            <ds-button variant="ghost" size="sm" (dsClick)="link.set(null)">Retirer le lien</ds-button>
          </div>
        } @else {
          <ds-select label="Annonce ou dossier lié (facultatif)" name="mf-kind" [options]="kinds" [ngModel]="kind()" (ngModelChange)="chooseKind($event)"></ds-select>
          @if (kind()) {
            <div>
              <ds-input [label]="kind() === 'DOSSIER' ? 'Chercher un dossier' : 'Chercher une annonce'" name="mf-query" prefixIcon="search" autocomplete="off" [placeholder]="kind() === 'DOSSIER' ? 'Nom ou téléphone' : 'Titre ou ville'" [ngModel]="query()" (ngModelChange)="search($event)"></ds-input>
              <div aria-live="polite">
                @if (found(); as list) {
                  @if (list.length) {
                    <ul class="mf-found" aria-label="Résultats">@for (r of list; track r.id) { <li><button type="button" (click)="link.set(r)">{{ r.title }}</button></li> }</ul>
                  } @else { <p class="mf-hint">Aucun résultat.</p> }
                }
              </div>
            </div>
          }
        }
        <button type="submit" hidden></button>
      </form>
    </ds-dialog-content>
    <!-- Hors de la zone qui défile : un refus se voit sans descendre. -->
    @if (refusal(); as why) { <p class="mf-alert" role="alert">{{ why }}</p> }
    <ds-dialog-actions align="end">
      <ds-button variant="ghost" [disabled]="saving()" (dsClick)="close()">Fermer</ds-button>
      <ds-button appWriteAction variant="marine" [loading]="saving()" [disabled]="saving()" (dsClick)="save()">{{ editing ? 'Enregistrer' : 'Planifier' }}</ds-button>
    </ds-dialog-actions>
  `,
  styles: [`
    .mf p { margin: 0; }
    .mf [hidden] { display: none; }
    .mf-hint { font-size: 13px; color: var(--ds-text-muted); }
    .mf-when { display: grid; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); gap: var(--ds-space-3); align-items: end; }
    .mf-people { display: grid; gap: var(--ds-space-3); margin: 0; padding: 0; border: 0; }
    .mf-people legend { padding: 0; margin-bottom: var(--ds-space-2); }
    .mf-link { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .mf-found { list-style: none; margin: var(--ds-space-2) 0 0; padding: 0; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); }
    .mf-found li + li { border-top: 1px solid var(--ds-divider); }
    .mf-found button { width: 100%; min-height: 44px; padding: var(--ds-space-2) var(--ds-space-3); border: 0; background: none; color: var(--ds-text); font: inherit; text-align: start; cursor: pointer; }
    .mf-found button:hover { background: var(--ds-surface-2); }
    .mf-alert { flex: 0 0 auto; margin: 0 var(--ds-space-6) var(--ds-space-3); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-error-hl); color: var(--ds-error); }
  `],
})
export class MeetingFormDialogComponent {
  private readonly before = (inject<{ meeting?: MeetingView } | null>(DIALOG_DATA, { optional: true }) ?? {}).meeting;
  private readonly dialogRef = inject<DialogRef<boolean>>(DialogRef);
  private readonly api = inject(MeetingsApiService);
  private readonly dossiers = inject(DossierApiService);
  private readonly annonces = inject(AnnonceApiService);
  private readonly toasts = inject(DsToastService);
  private readonly me = inject(AuthService).getUserId();

  readonly editing = !!this.before;
  /** Commencée : son début ne bouge plus. */
  readonly live = !!this.before && meetingStarted(this.before.meeting);
  readonly weekly = !!this.before?.meeting.weekly;
  private readonly host = this.before?.meeting.hostId ?? this.me;
  private readonly start = (this.before?.meeting.startTime ?? defaultStart()).slice(0, 16);

  readonly title = signal(this.before?.meeting.title ?? '');
  readonly day = signal(this.start.slice(0, 10));
  readonly time = signal(this.start.slice(11));
  readonly duration = signal(this.before ? minutesBetween(this.before.meeting.startTime, this.before.meeting.endTime) : 30);
  readonly agenda = signal(this.before?.agenda.map((a) => a.title).join('\n') ?? '');
  readonly link = signal<MeetingLink | null>(this.before?.link ?? null);
  readonly chosen = signal(new Set(this.before?.participants.map((p) => p.userId).filter((u) => u !== this.host) ?? []));
  /** Les invités déjà là restent proposés, même partis de l'annuaire : on ne les retire qu'exprès. */
  readonly people = signal(this.before?.participants.filter((p) => p.userId !== this.host).map(({ userId, name }) => ({ userId, name })) ?? []);
  readonly teamFailed = signal(false);
  readonly states = signal<Record<string, string | null>>({});
  readonly someTaken = computed(() => [...this.chosen()].some((u) => this.states()[u]));

  readonly durations = durationOptions(this.duration());
  readonly minDay = localIso(new Date()).slice(0, 10);
  readonly maxDay = localIso(lastDay()).slice(0, 10);
  /** Nombre de semaines, vide pour une seule réunion ; borné par les 3 mois. */
  readonly weeks = signal('');
  readonly repeats = computed(() => {
    const day = this.day();
    const possible = Array.from({ length: 11 }, (_, i) => i + 2).filter((n) => !day || plusWeeks(day, n - 1) <= this.maxDay);
    return [{ value: '', label: 'Une seule fois' }, ...possible.map((n) => ({ value: `${n}`, label: `Chaque semaine, pendant ${n} semaines` }))];
  });
  /** Dit que la date choisie a réduit la répétition. */
  readonly shortened = signal('');
  readonly until = computed(() => (this.weeks() && this.day() ? dateText(plusWeeks(this.day(), +this.weeks() - 1)) : null));
  readonly kinds = [{ value: '', label: 'Aucun' }, { value: 'ANNONCE', label: 'Une annonce' }, { value: 'DOSSIER', label: 'Un dossier' }];
  readonly kind = signal<MeetingLinkKind | ''>('');
  readonly query = signal('');
  readonly found = signal<MeetingLink[] | null>(null);
  readonly saving = signal(false);
  readonly refusal = signal<string | null>(null);

  private readonly moves = new Subject<void>();
  private readonly searches = new Subject<string>();

  constructor() {
    inject(TeamApiService).members().pipe(takeUntilDestroyed()).subscribe({
      next: (team) => this.people.update((known) => [
        ...team.filter((m) => m.userId !== this.host && canFollowDossiers(m)).map(({ userId, name }) => ({ userId, name })),
        ...known.filter((k) => !team.some((m) => m.userId === k.userId)),
      ]),
      error: () => this.teamFailed.set(true),
    });
    // Une réponse en retard ne parle pas de l'horaire affiché ; en échec, on n'annonce rien.
    this.moves.pipe(
      debounceTime(300),
      switchMap(() => {
        const at = this.slot();
        const [day, weeks] = [this.day(), +this.weeks()];
        const list = at ? this.api.availability(at.startTime, at.endTime, this.before?.meeting.id, weeks || undefined).pipe(catchError(() => of([] as Availability[]))) : of([] as Availability[]);
        return list.pipe(map((all) => all.map((a) => [a.userId, weeks ? weeklyAvailability(a, day, weeks) : AVAILABILITY[a.state]])));
      }),
      takeUntilDestroyed(),
    ).subscribe((states) => this.states.set(Object.fromEntries(states)));
    this.searches.pipe(
      debounceTime(250),
      switchMap((q) => (q.length < 2 ? of(null) : this.find(q).pipe(catchError(() => of([] as MeetingLink[]))))),
      takeUntilDestroyed(),
    ).subscribe((list) => this.found.set(list));
    this.moved();
  }

  private find(q: string): Observable<MeetingLink[]> {
    return this.kind() === 'DOSSIER'
      ? this.dossiers.list({ q, size: 6 }).pipe(map((p) => p.content.map((d) => ({ kind: 'DOSSIER' as const, id: d.id, title: d.leadName?.trim() || `Dossier n° ${d.id}` }))))
      : this.annonces.list({ q, size: 6 }).pipe(map((p) => p.content.map((a) => ({ kind: 'ANNONCE' as const, id: a.id, title: a.title?.trim() || `Annonce n° ${a.id}` }))));
  }

  /** L'horaire a changé : les disponibilités affichées ne valent plus. */
  moved(): void {
    this.shortened.set('');
    if (!this.repeats().some((r) => r.value === this.weeks())) {
      this.weeks.set(this.repeats().at(-1)!.value);
      this.shortened.set(`Répétition ${this.weeks() ? `ramenée à ${this.weeks()} semaines` : 'retirée'} : une réunion se planifie 3 mois à l’avance au plus.`);
    }
    this.states.set({});
    this.moves.next();
  }

  repeat(weeks: string): void {
    this.weeks.set(weeks);
    this.shortened.set('');
    this.states.set({});
    this.moves.next();
  }

  private slot(): { startTime: string; endTime: string } | null {
    if (!this.day() || !this.time()) return null;
    const start = this.live ? this.start : `${this.day()}T${this.time()}`;
    // Commencée, elle garde son début à la seconde près : le serveur le compare.
    return { startTime: this.live ? this.before!.meeting.startTime : `${start}:00`, endTime: `${addMinutesLocal(start, this.duration())}:00` };
  }

  toggle(userId: string, on: boolean): void {
    this.chosen.update((s) => {
      const next = new Set(s);
      if (on) next.add(userId); else next.delete(userId);
      return next;
    });
  }

  chooseKind(kind: MeetingLinkKind | ''): void {
    this.kind.set(kind);
    this.search('');
  }

  search(text: string): void {
    this.query.set(text);
    this.found.set(null);
    this.searches.next(text.trim());
  }

  close(): void { this.dialogRef.close(); }

  save(): void {
    if (this.saving()) return;
    const at = this.slot();
    const missing = !this.title().trim() ? 'Donnez un titre à la réunion.'
      : !at || (!this.live && new Date(at.startTime) <= new Date()) ? 'Choisissez une date et une heure à venir.'
      : !this.chosen().size ? 'Invitez au moins un collègue.' : null;
    this.refusal.set(missing);
    if (missing || !at) return;

    // Un point au même intitulé garde son numéro, donc son état.
    const known = [...(this.before?.agenda ?? [])];
    const request: MeetingRequest = {
      title: this.title().trim(), ...at,
      participants: [...this.chosen()],
      agenda: this.agenda().split('\n').map((t) => t.trim()).filter(Boolean).map((title) => {
        const i = known.findIndex((k) => k.title === title);
        return { id: i < 0 ? null : known.splice(i, 1)[0].id, title };
      }),
      linkedKind: this.link()?.kind ?? null,
      linkedId: this.link()?.id ?? null,
      weeks: this.weeks() ? +this.weeks() : null,
    };
    this.saving.set(true);
    this.dialogRef.disableClose = true;
    (this.before ? this.api.update(this.before.meeting.id, request) : this.api.create(request)).subscribe({
      next: () => {
        this.toasts.success(this.before ? 'Réunion enregistrée' : `${request.weeks ? `${request.weeks} réunions planifiées` : 'Réunion planifiée'}, les participants sont prévenus`);
        this.dialogRef.close(true);
      },
      error: (e: HttpErrorResponse) => {
        this.saving.set(false);
        this.dialogRef.disableClose = false;
        this.refusal.set(meetingMessage(e, 'La réunion n’a pas pu être enregistrée. Réessayez dans un instant.'));
      },
    });
  }
}
