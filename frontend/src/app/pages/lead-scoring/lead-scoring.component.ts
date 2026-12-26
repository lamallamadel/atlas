import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { switchMap } from 'rxjs';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsCheckboxComponent,
  DsEmptyStateComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsToastService,
  PageHeaderComponent,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { agencyRoleOf } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { LeadPriority, LeadScoringApiService, LeadScoringConfig } from '../../services/lead-scoring-api.service';
import { dossierChannelLabel, dossierOriginLabel } from '../../utils/lead-source';

type Group = 'general' | 'sourceWeights' | 'engagementWeights' | 'propertyMatchWeights' | 'timing';

interface Field {
  id: string;
  group: Group;
  key: string;
  label: string;
  /** Valeur prise par le calcul quand rien n'est réglé. */
  fallback: number;
  min: number;
  max: number;
}

const points = (group: Group, key: string, label: string, fallback: number): Field =>
  ({ id: `${group}-${key}`, group, key, label, fallback, min: 0, max: 100 });

const FIELDS: Field[] = [
  { ...points('general', 'autoQualificationThreshold', 'Seuil (points)', 70) },
  ...['referral', 'phone', 'walk_in', 'web', 'mobile', 'social_media', 'email', 'unknown']
    .map((k) => points('sourceWeights', k, dossierChannelLabel(k), 10)),
  points('engagementWeights', 'inboundMessage', 'Message reçu (5 comptés au plus)', 5),
  points('engagementWeights', 'outboundMessage', 'Message envoyé (10 comptés au plus)', 2),
  points('engagementWeights', 'appointment', 'Rendez-vous', 15),
  points('propertyMatchWeights', 'hasProperty', 'Dossier lié à une annonce', 10),
  points('propertyMatchWeights', 'hasPrice', 'Annonce avec un prix', 5),
  points('propertyMatchWeights', 'hasPhotos', 'Annonce avec des photos', 5),
  points('timing', 'responseTimeWeight', 'Points d’une réponse rapide', 20),
  { id: 'timing-fast', group: 'timing', key: 'fastResponseMinutes', label: 'Réponse rapide : moins de (minutes)', fallback: 60, min: 1, max: 100000 },
  { id: 'timing-medium', group: 'timing', key: 'mediumResponseMinutes', label: 'Moitié des points : moins de (minutes)', fallback: 240, min: 1, max: 100000 },
];

const GROUPS: { group: Group; title: string }[] = [
  { group: 'sourceWeights', title: 'Provenance' },
  { group: 'timing', title: 'Délai du premier message' },
  { group: 'engagementWeights', title: 'Échanges (50 points au plus)' },
  { group: 'propertyMatchWeights', title: 'Bien demandé' },
];

/**
 * Score des leads : un barème de points réglé par l'agence, qui classe les dossiers à qualifier. Ce
 * n'est pas une prévision (voir « Chances de conclure » sur la page d'un dossier). Le passage seul
 * « En qualification » est un choix de l'administrateur, coupé au départ.
 */
@Component({
  selector: 'app-lead-scoring',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsEmptyStateComponent,
    DsInputComponent, DsSkeletonComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Pilotage" titleBefore="Score des" titleAccent="leads"
        description="Un barème de points, réglé par l’agence, pour savoir quels dossiers traiter en premier.">
        @if (admin) {
          <ng-container slot="actions">
            <ds-button appWriteAction variant="ghost" size="md" prefixIcon="refresh" [loading]="busy() === 'recalc'" (dsClick)="recalculate()">Recalculer</ds-button>
          </ng-container>
        }
      </ds-page-header>

      @if (error()) {
        <ds-card [pad]="true" elevation="xs"><p class="ls-error" role="alert">{{ error() }}</p></ds-card>
      } @else {
        <div class="pro-split pro-split--wide">
          <ds-card [pad]="true" elevation="xs">
            <h2 class="ls-title" id="ls-list">Dossiers à traiter en premier</h2>
            <p class="pro-muted">Dossiers nouveaux, en qualification ou qualifiés. Les nouveaux sont recalculés toutes les 5 minutes.</p>
            @if (leads(); as list) {
              @if (list.length) {
                <ul class="ls-rows" aria-labelledby="ls-list">
                  @for (l of list; track l.dossier.id) {
                    <li>
                      <span class="ls-score"><strong>{{ l.score.totalScore }}</strong> points</span>
                      <span class="ls-main">
                        <a [routerLink]="['/pro/dossiers', l.dossier.id]">{{ l.dossier.leadName || 'Client sans nom' }}</a>
                        @if (origin(l); as o) { <span class="pro-muted">{{ o }}</span> }
                        <span class="pro-muted">Provenance {{ l.score.sourceScore }} · Délai {{ l.score.responseTimeScore }} · Échanges {{ l.score.engagementScore }} · Bien {{ l.score.propertyMatchScore }}</span>
                      </span>
                      @if (l.score.totalScore >= threshold()) { <ds-badge size="sm" status="success">Seuil atteint</ds-badge> }
                    </li>
                  }
                </ul>
              } @else {
                <ds-empty-state icon="folder" title="Aucun dossier noté"
                  description="Les nouveaux dossiers reçoivent leur score dans les 5 minutes."></ds-empty-state>
              }
            } @else {
              <ds-skeleton variant="rect" height="240px"></ds-skeleton>
            }
          </ds-card>

          <ds-card [pad]="true" elevation="xs">
            <h2 class="ls-title">Barème</h2>
            <p class="pro-muted">Ces points classent les dossiers ; ils ne prédisent pas une vente. Les « Chances de conclure » d’un dossier sont un autre calcul.</p>
            @if (config()) {
              <form class="ds-form-stack" (ngSubmit)="save()">
                <ds-checkbox name="auto" label="Passer seul en qualification" [disabled]="!admin" [(ngModel)]="auto"
                  description="Quand un dossier nouveau atteint le seuil, Atlas change son statut. Jamais si ce passage demande l’accord d’un manager."></ds-checkbox>
                @for (f of fieldsOf('general'); track f.id) {
                  <ds-input type="number" [name]="f.id" [label]="f.label" [inputId]="f.id" [disabled]="!admin" [error]="errors()[f.id] || null" [(ngModel)]="values[f.id]"></ds-input>
                }
                @for (g of groups; track g.group) {
                  <fieldset class="ls-group">
                    <legend>{{ g.title }}</legend>
                    @for (f of fieldsOf(g.group); track f.id) {
                      <ds-input type="number" [name]="f.id" [label]="f.label" [inputId]="f.id" [disabled]="!admin" [error]="errors()[f.id] || null" [(ngModel)]="values[f.id]"></ds-input>
                    }
                  </fieldset>
                }
                @if (admin) {
                  <ds-button appWriteAction nativeType="submit" variant="marine" size="md" [loading]="busy() === 'save'">Enregistrer le barème</ds-button>
                } @else {
                  <p class="pro-muted">L’administrateur de l’agence règle ce barème.</p>
                }
              </form>
            } @else {
              <ds-skeleton variant="rect" height="320px"></ds-skeleton>
            }
          </ds-card>
        </div>
      }
    </div>
  `,
  styles: [`
    .ls-title { margin: 0 0 var(--ds-space-1); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .ls-error { margin: 0; color: var(--ds-error); }
    .ls-rows { list-style: none; margin: var(--ds-space-4) 0 0; padding: 0; }
    .ls-rows li { display: flex; align-items: center; gap: var(--ds-space-4); padding: var(--ds-space-3) 0; border-top: 1px solid var(--ds-divider); }
    .ls-score { flex: 0 0 64px; font-size: var(--ds-text-xs); color: var(--ds-text-muted); text-align: center; }
    .ls-score strong { display: block; font-size: var(--ds-text-xl); line-height: 1.1; color: var(--ds-text); font-variant-numeric: tabular-nums; }
    .ls-main { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
    .ls-main a { font-weight: 600; color: var(--ds-marine); overflow-wrap: anywhere; }
    .ls-group { display: flex; flex-direction: column; gap: var(--ds-space-3); margin: 0; padding: var(--ds-space-3) 0 0; border: 0; border-top: 1px solid var(--ds-divider); }
    .ls-group legend { float: left; padding: 0; font-weight: 600; color: var(--ds-text); }
  `],
})
export class LeadScoringComponent {
  private readonly api = inject(LeadScoringApiService);
  private readonly toast = inject(DsToastService);
  readonly admin = agencyRoleOf(inject(AuthService)) === 'ADMIN';

  readonly groups = GROUPS;
  readonly config = signal<LeadScoringConfig | null>(null);
  readonly leads = signal<LeadPriority[] | null>(null);
  readonly error = signal<string | null>(null);
  readonly errors = signal<Record<string, string>>({});
  readonly busy = signal<'save' | 'recalc' | null>(null);
  readonly threshold = computed(() => this.config()?.autoQualificationThreshold ?? 70);

  auto = false;
  /** Valeurs saisies ; un champ numérique rend un texte. */
  values: Record<string, number | string> = {};

  constructor() {
    this.api.getActiveConfig().subscribe({ next: (c) => this.show(c), error: () => this.failed() });
    this.loadLeads();
  }

  fieldsOf(group: Group): Field[] {
    return FIELDS.filter((f) => f.group === group);
  }

  origin(l: LeadPriority): string | null {
    return dossierOriginLabel(l.dossier);
  }

  save(): void {
    const errors: Record<string, string> = {};
    for (const f of FIELDS) {
      const raw = this.values[f.id];
      const n = Number(raw);
      if (raw === '' || raw === null || !Number.isInteger(n) || n < f.min || n > f.max) {
        errors[f.id] = f.max > 100 ? 'Un nombre entier de minutes, 1 au moins.' : `Un nombre entier de ${f.min} à ${f.max}.`;
      }
    }
    this.errors.set(errors);
    const first = FIELDS.find((f) => errors[f.id]);
    if (first) {
      document.getElementById(first.id)?.focus();
      return;
    }
    const current = this.config()!;
    const next: Partial<LeadScoringConfig> = {
      configName: current.configName,
      isActive: true,
      autoQualificationEnabled: this.auto,
      autoQualificationThreshold: this.number('general-autoQualificationThreshold'),
      responseTimeWeight: this.number('timing-responseTimeWeight'),
      fastResponseMinutes: this.number('timing-fast'),
      mediumResponseMinutes: this.number('timing-medium'),
      sourceWeights: this.weights('sourceWeights', current),
      engagementWeights: this.weights('engagementWeights', current),
      propertyMatchWeights: this.weights('propertyMatchWeights', current),
    };
    this.busy.set('save');
    (current.id ? this.api.updateConfig(current.id, next) : this.api.createConfig(next)).subscribe({
      next: (c) => {
        this.busy.set(null);
        this.show(c);
        this.toast.success('Barème enregistré. Recalculez pour l’appliquer aux dossiers déjà notés.');
      },
      error: (err) => this.refused(err, 'Le barème n’a pas pu être enregistré.'),
    });
  }

  recalculate(): void {
    this.busy.set('recalc');
    this.api.recalculateAllScores().pipe(switchMap(() => this.api.getPriorityQueue())).subscribe({
      next: (list) => {
        this.busy.set(null);
        this.leads.set(list);
        this.toast.success('Scores recalculés.');
      },
      error: (err) => this.refused(err, 'Le calcul a échoué.'),
    });
  }

  private loadLeads(): void {
    this.api.getPriorityQueue().subscribe({ next: (list) => this.leads.set(list), error: () => this.failed() });
  }

  private show(c: LeadScoringConfig): void {
    this.auto = !!c.autoQualificationEnabled;
    for (const f of FIELDS) {
      const from = f.group === 'general' || f.group === 'timing' ? c : c[f.group];
      this.values[f.id] = (from as unknown as Record<string, number> | null)?.[f.key] ?? f.fallback;
    }
    this.config.set(c);
  }

  private number(id: string): number {
    return Number(this.values[id]);
  }

  private weights(group: 'sourceWeights' | 'engagementWeights' | 'propertyMatchWeights', current: LeadScoringConfig): Record<string, number> {
    return { ...current[group], ...Object.fromEntries(this.fieldsOf(group).map((f) => [f.key, this.number(f.id)])) };
  }

  private failed(): void {
    this.error.set('Impossible de charger le score des leads. Réessayez dans un instant.');
  }

  private refused(err: unknown, fallback: string): void {
    this.busy.set(null);
    this.toast.error(serverMessage(err, fallback));
  }
}
