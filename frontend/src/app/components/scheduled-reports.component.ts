import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';

import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsInputComponent, DsSelectComponent, DsSkeletonComponent,
  DsToastService,
} from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import { AnalyticsApiService, ScheduledReportRequest, ScheduledReportResponse } from '../services/analytics-api.service';
import { TeamApiService, TeamMember } from '../services/team-api.service';
import { serverMessage } from './annonce-publication-panel.component';

const DAYS = [
  { value: 'MONDAY', label: 'Lundi' }, { value: 'TUESDAY', label: 'Mardi' }, { value: 'WEDNESDAY', label: 'Mercredi' },
  { value: 'THURSDAY', label: 'Jeudi' }, { value: 'FRIDAY', label: 'Vendredi' }, { value: 'SATURDAY', label: 'Samedi' },
  { value: 'SUNDAY', label: 'Dimanche' },
];

interface Form {
  id: number | null;
  name: string;
  frequency: 'WEEKLY' | 'MONTHLY';
  dayOfWeek: string;
  dayOfMonth: number | string;
  hour: number | string;
  enabled: boolean;
  recipients: Record<string, boolean>;
}

/**
 * Rapports envoyés par e-mail (carte de la page « Rapports ») : la semaine ou le mois terminé, aux
 * managers et administrateurs choisis. Les heures sont celles du Maroc, comme le serveur les rend.
 */
@Component({
  selector: 'app-scheduled-reports',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsInputComponent, DsSelectComponent,
    DsSkeletonComponent, WriteActionDirective,
  ],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <div class="sr-head">
        <div>
          <h2 id="sr-title">Envoi par e-mail</h2>
          <p class="pro-muted">Les chiffres de la semaine ou du mois terminé, avec le détail en fichier CSV.</p>
        </div>
        @if (!form() && reports()) {
          <ds-button appWriteAction variant="ghost" size="md" prefixIcon="plus" (dsClick)="edit(null)">Programmer un envoi</ds-button>
        }
      </div>

      @if (error()) {
        <div class="pro-failed" role="alert">
          <p>{{ error() }}</p>
          <ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button>
        </div>
      } @else if (reports(); as list) {
        @if (list.length) {
          <ul class="sr-rows" aria-labelledby="sr-title">
            @for (r of list; track r.id) {
              <li>
                <div class="sr-main">
                  <strong>{{ r.name }}</strong>
                  <span class="pro-muted">{{ rhythm(r) }} · {{ names(r) }}</span>
                  @if (r.enabled) { <span class="pro-muted">Prochain envoi : {{ date(r.nextRunAt) }}</span> }
                  @if (r.lastRunAt && r.lastStatus === 'SUCCESS') { <span class="pro-muted">Dernier envoi : {{ date(r.lastRunAt) }}</span> }
                  @if (r.lastStatus === 'FAILED') { <span class="sr-error">Échec du {{ date(r.lastRunAt) }} : {{ r.lastError }}</span> }
                </div>
                @if (!r.enabled) { <ds-badge size="sm" status="neutral">Coupé</ds-badge> }
                <div class="sr-actions">
                  @if (removing() === r.id) {
                    <span>Supprimer cet envoi programmé ? Les rapports déjà envoyés restent chez leurs destinataires.</span>
                    <ds-button appWriteAction variant="danger" size="sm" [loading]="busy() === r.id" (dsClick)="remove(r)">Supprimer</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="removing.set(null)">Annuler</ds-button>
                  } @else {
                    <ds-button appWriteAction variant="ghost" size="sm" [loading]="busy() === r.id" (dsClick)="run(r)">Envoyer maintenant</ds-button>
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="edit(r)">Modifier</ds-button>
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="removing.set(r.id)">Supprimer</ds-button>
                  }
                </div>
              </li>
            }
          </ul>
        } @else if (!form()) {
          <p class="pro-muted">Aucun envoi programmé.</p>
        }
      } @else {
        <ds-skeleton variant="rect" width="100%" height="64px"></ds-skeleton>
      }

      @if (form(); as f) {
        <form class="ds-form-stack sr-form" [attr.aria-label]="f.id ? 'Modifier l’envoi' : 'Programmer un envoi'" (ngSubmit)="save()">
          <ds-input label="Nom du rapport" name="name" inputId="sr-name" [error]="errors()['name'] || null" [(ngModel)]="f.name"></ds-input>
          <div class="sr-when">
            <ds-select label="Fréquence" name="frequency" [options]="frequencies" [(ngModel)]="f.frequency"></ds-select>
            @if (f.frequency === 'WEEKLY') {
              <ds-select label="Jour" name="dayOfWeek" [options]="days" [(ngModel)]="f.dayOfWeek"></ds-select>
            } @else {
              <ds-select label="Jour du mois" name="dayOfMonth" [options]="monthDays" [(ngModel)]="f.dayOfMonth"></ds-select>
            }
            <ds-select label="Heure (Maroc)" name="hour" [options]="hours" [(ngModel)]="f.hour"></ds-select>
          </div>
          <fieldset class="sr-people">
            <legend>Destinataires</legend>
            @if (readers(); as people) {
              @for (m of people; track m.userId) {
                <ds-checkbox [name]="'to-' + m.userId" [label]="m.name" [description]="m.email || ''" [(ngModel)]="f.recipients[m.userId]"></ds-checkbox>
              } @empty {
                <p class="pro-muted" role="status">La liste des managers et administrateurs n’est pas disponible pour le moment. Réessayez plus tard.</p>
              }
            } @else {
              <ds-skeleton variant="rect" width="100%" height="48px"></ds-skeleton>
            }
          </fieldset>
          @if (errors()['recipients']) { <p class="sr-error" role="alert">{{ errors()['recipients'] }}</p> }
          <ds-checkbox name="enabled" label="Envoi actif" description="Décochez pour le couper sans le supprimer." [(ngModel)]="f.enabled"></ds-checkbox>
          @if (formError()) { <p class="sr-error" role="alert">{{ formError() }}</p> }
          <div class="sr-actions">
            <ds-button appWriteAction nativeType="submit" variant="marine" size="md" [loading]="busy() === 'save'">Enregistrer</ds-button>
            <ds-button variant="ghost" size="md" (dsClick)="form.set(null)">Annuler</ds-button>
          </div>
        </form>
      }
    </ds-card>
  `,
  styles: [`
    :host { display: block; }
    h2 { margin: 0 0 4px; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-text); }
    p { margin: 0; }
    .sr-head, .sr-rows li, .sr-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3); }
    .sr-head { justify-content: space-between; margin-bottom: var(--ds-space-4); }
    .sr-rows { list-style: none; margin: 0; padding: 0; }
    .sr-rows li { padding: var(--ds-space-3) 0; border-top: 1px solid var(--ds-divider); }
    .sr-main { flex: 1 1 260px; min-width: 0; display: flex; flex-direction: column; gap: 2px; overflow-wrap: anywhere; color: var(--ds-text); }
    .sr-error { color: var(--ds-error); }
    .sr-form { padding-top: var(--ds-space-4); border-top: 1px solid var(--ds-divider); }
    .sr-when { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: var(--ds-space-3); }
    .sr-people { display: flex; flex-direction: column; gap: var(--ds-space-2); margin: 0; padding: 0; border: 0; }
    .sr-people legend { padding: 0 0 var(--ds-space-2); font-weight: 600; color: var(--ds-text); }
  `],
})
export class ScheduledReportsComponent {
  private readonly api = inject(AnalyticsApiService);
  private readonly team = inject(TeamApiService);
  private readonly toast = inject(DsToastService);

  readonly frequencies = [{ value: 'WEEKLY', label: 'Chaque semaine' }, { value: 'MONTHLY', label: 'Chaque mois' }];
  readonly days = DAYS;
  readonly monthDays = Array.from({ length: 31 }, (_, i) => ({ value: i + 1, label: i ? String(i + 1) : '1er' }));
  readonly hours = Array.from({ length: 24 }, (_, h) => ({ value: h, label: `${h} h` }));

  readonly reports = signal<ScheduledReportResponse[] | null>(null);
  readonly members = signal<TeamMember[] | null>(null);
  readonly readers = computed(() => this.members()?.filter(m => (m.role === 'ADMIN' || m.role === 'MANAGER') && m.enabled !== false && !!m.email) ?? null);
  readonly form = signal<Form | null>(null);
  readonly errors = signal<Record<string, string>>({});
  readonly formError = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal<number | 'save' | null>(null);
  readonly removing = signal<number | null>(null);

  constructor() {
    this.load();
    this.team.members().subscribe({ next: m => this.members.set(m), error: () => this.members.set([]) });
  }

  load(): void {
    this.error.set(null);
    this.api.getScheduledReports(0, 50).subscribe({
      next: page => this.reports.set(page.content),
      error: () => this.error.set('Les envois programmés n’ont pas pu être chargés.'),
    });
  }

  rhythm(r: ScheduledReportResponse): string {
    const day = r.frequency === 'MONTHLY'
      ? `Chaque mois, le ${r.dayOfMonth === 1 ? '1er' : r.dayOfMonth}`
      : `Chaque ${(DAYS.find(d => d.value === r.dayOfWeek)?.label ?? 'semaine').toLowerCase()}`;
    return `${day} à ${r.hour} h`;
  }

  names(r: ScheduledReportResponse): string {
    const found = r.recipients.map(id => this.members()?.find(m => m.userId === id)?.name).filter(Boolean);
    const others = r.recipients.length - found.length;
    if (!found.length) return `${others} destinataire${others > 1 ? 's' : ''}`;
    return found.join(', ') + (others ? ` et ${others} autre${others > 1 ? 's' : ''}` : '');
  }

  date(iso: string | null | undefined): string {
    return iso ? new Date(iso).toLocaleString('fr-FR', { dateStyle: 'long', timeStyle: 'short' }) : '—';
  }

  edit(r: ScheduledReportResponse | null): void {
    this.errors.set({});
    this.formError.set(null);
    this.removing.set(null);
    this.form.set({
      id: r?.id ?? null,
      name: r?.name ?? 'Rapport de l’agence',
      frequency: r?.frequency ?? 'WEEKLY',
      dayOfWeek: r?.dayOfWeek ?? 'MONDAY',
      dayOfMonth: r?.dayOfMonth ?? 1,
      hour: r?.hour ?? 8,
      enabled: r?.enabled ?? true,
      recipients: Object.fromEntries((r?.recipients ?? []).map(id => [id, true])),
    });
  }

  save(): void {
    const f = this.form();
    if (!f || this.busy()) return;
    // Un membre parti n'est plus proposé : il sort de la liste à l'enregistrement.
    const recipients = (this.readers() ?? []).map(m => m.userId).filter(id => f.recipients[id]);
    const errors: Record<string, string> = {};
    if (!f.name.trim()) errors['name'] = 'Donnez un nom au rapport.';
    if (!recipients.length) errors['recipients'] = 'Choisissez au moins un destinataire.';
    this.errors.set(errors);
    this.formError.set(null);
    if (Object.keys(errors).length) return;

    const request: ScheduledReportRequest = {
      name: f.name.trim(), frequency: f.frequency, recipients, hour: Number(f.hour), enabled: f.enabled,
      dayOfWeek: f.dayOfWeek, dayOfMonth: Number(f.dayOfMonth),
    };
    this.busy.set('save');
    const call: Observable<ScheduledReportResponse> = f.id
      ? this.api.updateScheduledReport(f.id, request) : this.api.createScheduledReport(request);
    call.subscribe({
      next: r => {
        this.busy.set(null);
        this.form.set(null);
        this.toast.success(r.enabled ? `Envoi enregistré. Prochain envoi : ${this.date(r.nextRunAt)}.` : 'Envoi enregistré, coupé pour le moment.');
        this.load();
      },
      error: err => {
        this.busy.set(null);
        this.formError.set(serverMessage(err, 'L’envoi n’a pas pu être enregistré. Réessayez.'));
      },
    });
  }

  run(r: ScheduledReportResponse): void {
    if (this.busy()) return;
    this.busy.set(r.id);
    this.api.runScheduledReport(r.id).subscribe({
      next: done => {
        this.busy.set(null);
        this.reports.update(list => list?.map(x => (x.id === done.id ? done : x)) ?? null);
        if (done.lastStatus === 'SUCCESS') this.toast.success('Rapport envoyé.');
        else this.toast.error(done.lastError || 'Le rapport n’est pas parti.');
      },
      error: err => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'Le rapport n’est pas parti. Réessayez.'));
      },
    });
  }

  remove(r: ScheduledReportResponse): void {
    if (this.busy()) return;
    this.busy.set(r.id);
    this.api.deleteScheduledReport(r.id).subscribe({
      next: () => {
        this.busy.set(null);
        this.removing.set(null);
        if (this.form()?.id === r.id) this.form.set(null);
        this.reports.update(list => list?.filter(x => x.id !== r.id) ?? null);
        this.toast.success('Envoi supprimé.');
      },
      error: err => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'L’envoi n’a pas pu être supprimé.'));
      },
    });
  }
}
