import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DsButtonComponent,
  DsCardComponent,
  DsCheckboxComponent,
  DsSelectComponent,
  DsSwitchComponent,
  DsToastService,
} from '../../design-system';
import type { DsSelectOption } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { isManagerOrAdmin } from '../../services/agency-role';
import { VisitSettings, VisitsApiService, slotsPerDay } from '../../services/visits-api.service';
import { serverMessage } from '../annonce-publication-panel.component';

const DAYS = ['Lundi', 'Mardi', 'Mercredi', 'Jeudi', 'Vendredi', 'Samedi', 'Dimanche'];

function times(): DsSelectOption[] {
  const out: DsSelectOption[] = [];
  for (let m = 7 * 60; m <= 22 * 60; m += 30) {
    const t = `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
    out.push({ value: t, label: t });
  }
  return out;
}

/**
 * Réservation de visites en ligne (écran « Équipe ») : jours et heures où les visiteurs du portail
 * peuvent réserver une visite sur les créneaux libres des agents. Réglage de l'administrateur et
 * des managers ; masqué quand le module est désactivé pour l'agence.
 */
@Component({
  selector: 'app-visit-settings-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsSelectComponent, DsSwitchComponent],
  template: `
    @if (form(); as f) {
      <ds-card [pad]="true" elevation="xs">
        <div class="vs">
          <div class="vs-head">
            <h2 class="vs-title">Visites réservées en ligne</h2>
            <p class="vs-desc">Les visiteurs du portail réservent une visite sur les créneaux libres de vos agents, sans appel. L'agent de l'annonce passe en premier ; le rendez-vous arrive dans son agenda et le visiteur reçoit une confirmation avec un lien pour annuler.</p>
          </div>
          @if (canManage) {
            <ds-switch
              label="Ouvrir la réservation en ligne"
              description="Sur toutes les annonces publiées de l'agence."
              [checked]="f.enabled"
              [disabled]="saving()"
              (checkedChange)="patch({ enabled: $event })">
            </ds-switch>
            <fieldset class="vs-days" [disabled]="saving()">
              <legend class="vs-label">Jours de visite</legend>
              <div class="vs-days__list">
                @for (d of days; track d.value) {
                  <ds-checkbox [label]="d.label" [checked]="f.days.includes(d.value)" (checkedChange)="toggleDay(d.value, $event)"></ds-checkbox>
                }
              </div>
            </fieldset>
            <div class="vs-grid">
              <ds-select label="Première visite" [options]="timeOptions" [ngModel]="f.start" (ngModelChange)="patch({ start: $event })" [disabled]="saving()"></ds-select>
              <ds-select label="Fin de la dernière visite" [options]="timeOptions" [ngModel]="f.end" (ngModelChange)="patch({ end: $event })" [disabled]="saving()"></ds-select>
              <ds-select label="Durée d'une visite" [options]="slotOptions" [ngModel]="f.slotMinutes" (ngModelChange)="patch({ slotMinutes: +$event })" [disabled]="saving()"></ds-select>
              <ds-select label="Réservable au plus tard" [options]="noticeOptions" [ngModel]="f.minNoticeHours" (ngModelChange)="patch({ minNoticeHours: +$event })" [disabled]="saving()"></ds-select>
              <ds-select label="Réservable jusqu'à" [options]="horizonOptions" [ngModel]="f.horizonDays" (ngModelChange)="patch({ horizonDays: +$event })" [disabled]="saving()"></ds-select>
            </div>
            <div class="vs-foot">
              <p class="vs-summary" [class.vs-summary--warn]="perDay() === 0" aria-live="polite">{{ summary() }}</p>
              <ds-button variant="marine" size="md" [loading]="saving()" [disabled]="saving() || !dirty() || perDay() === 0 || f.days.length === 0" (dsClick)="save()">Enregistrer</ds-button>
            </div>
          } @else {
            <p class="vs-value">{{ f.enabled ? summary() : 'Réservation en ligne fermée : les visiteurs envoient une demande de visite.' }}</p>
          }
        </div>
      </ds-card>
    }
  `,
  styles: [`
    .vs { display: flex; flex-direction: column; gap: var(--ds-space-5); }
    .vs-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .vs-desc { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); max-width: 72ch; }
    .vs-days { border: 0; margin: 0; padding: 0; min-width: 0; }
    .vs-label { margin-bottom: var(--ds-space-2); font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .vs-days__list { display: flex; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-5); }
    .vs-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(190px, 1fr)); gap: var(--ds-space-4); }
    .vs-foot { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-3); padding-top: var(--ds-space-4); border-top: 1px solid var(--ds-border); }
    .vs-summary { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .vs-summary--warn { color: var(--ds-error); }
    .vs-value { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
  `],
})
export class VisitSettingsCardComponent implements OnInit {
  private readonly api = inject(VisitsApiService);
  private readonly toast = inject(DsToastService);
  private readonly auth = inject(AuthService);

  readonly canManage = isManagerOrAdmin(this.auth);
  readonly days = DAYS.map((label, i) => ({ value: i + 1, label }));
  readonly timeOptions = times();
  readonly slotOptions: DsSelectOption[] = [30, 45, 60, 90].map(m => ({ value: m, label: `${m} min` }));
  readonly noticeOptions: DsSelectOption[] = [1, 2, 3, 6, 12, 24, 48].map(h => ({ value: h, label: `${h} h avant` }));
  readonly horizonOptions: DsSelectOption[] = [7, 14, 21, 30, 60].map(d => ({ value: d, label: `${d} jours à l'avance` }));

  /** `null` tant que les réglages ne sont pas chargés (ou module désactivé). */
  readonly form = signal<VisitSettings | null>(null);
  private readonly saved = signal<VisitSettings | null>(null);
  readonly saving = signal(false);

  readonly perDay = computed(() => { const f = this.form(); return f ? slotsPerDay(f) : 0; });
  readonly dirty = computed(() => JSON.stringify(this.form()) !== JSON.stringify(this.saved()));
  readonly summary = computed(() => {
    const f = this.form();
    if (!f) return '';
    if (this.perDay() === 0) return 'La plage horaire ne contient aucune visite.';
    const names = this.days.filter(d => f.days.includes(d.value)).map(d => d.label.toLowerCase());
    const contiguous = f.days.length > 2 && f.days[f.days.length - 1] - f.days[0] === f.days.length - 1;
    const when = names.length === 7 ? 'tous les jours'
      : contiguous ? `du ${names[0]} au ${names[names.length - 1]}`
      : names.join(', ');
    return `${this.perDay()} visite${this.perDay() > 1 ? 's' : ''} de ${f.slotMinutes}\u00a0min par agent et par jour (${when}), de ${f.start} à ${f.end}.`;
  });

  ngOnInit(): void {
    this.api.settings().subscribe({
      next: s => { this.form.set({ ...s, days: [...s.days] }); this.saved.set({ ...s, days: [...s.days] }); },
      error: () => this.form.set(null),
    });
  }

  patch(change: Partial<VisitSettings>): void {
    const f = this.form();
    if (f) this.form.set({ ...f, ...change });
  }

  toggleDay(day: number, on: boolean): void {
    const f = this.form();
    if (!f) return;
    const next = on ? [...new Set([...f.days, day])] : f.days.filter(d => d !== day);
    this.patch({ days: next.sort((a, b) => a - b) });
  }

  save(): void {
    const f = this.form();
    if (!f) return;
    this.saving.set(true);
    this.api.updateSettings(f).subscribe({
      next: s => {
        this.saving.set(false);
        this.form.set({ ...s, days: [...s.days] });
        this.saved.set({ ...s, days: [...s.days] });
        this.toast.success(s.enabled ? 'Réservation en ligne ouverte' : 'Réglages des visites enregistrés');
      },
      error: err => {
        this.saving.set(false);
        this.toast.error(serverMessage(err, "Le réglage n'a pas été enregistré"));
      },
    });
  }
}
