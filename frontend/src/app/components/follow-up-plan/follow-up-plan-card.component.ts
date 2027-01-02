import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, StageStepperComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { FollowUpPlansApiService, type FollowUpPlan } from '../../services/follow-up-plans-api.service';
import { PLAN_BADGES, PLAN_CHANNELS, PLAN_LANGUAGES, STEP_BADGES, planStages, stepConsent } from '../../utils/follow-up-plan-view';
import { FollowUpPlanDismissService } from './follow-up-plan-dismiss.service';

/**
 * Carte « Plan de suivi » d'un dossier (SF-33, UC-AGT4) : les étapes, leur canal, l'accord dont
 * chacune dépend et le texte de son modèle. Lot 5.1 : le plan se lit et s'écarte ; il se valide
 * et se modifie à partir du lot 5.2.
 */
@Component({
  selector: 'app-follow-up-plan-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, StageStepperComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="fp" aria-labelledby="fp-title" data-testid="follow-up-plan">
        <div class="fp__head">
          <div class="fp__heading">
            <h2 class="fp__title" id="fp-title">Plan de suivi</h2>
            <ds-badge size="sm" [status]="badge().status" [showDot]="false">{{ badge().label }}</ds-badge>
          </div>
          @if (plan().status === 'PROPOSED' && enabled()) {
            <ds-button appWriteAction variant="ghost" size="sm" [loading]="busy()" (dsClick)="dismiss()">Écarter</ds-button>
          }
        </div>

        <p class="fp__muted">
          {{ plan().clientName || 'Ce client' }} n’a pas répondu depuis le {{ plan().silentSince | date: 'EEEE d MMMM' }}.
          Langue des messages : {{ languages[plan().language] }}.
        </p>

        @if (!enabled()) {
          <p class="fp__note" role="note"><strong>Suivi des leads est éteint pour votre agence.</strong> Ce plan reste lisible ; plus aucune étape ne part.</p>
        }
        @if (plan().status === 'DISMISSED') {
          <p class="fp__note" role="note">
            @if (plan().stopReason === 'CASE_CLOSED') { Plan écarté : le dossier est clos. Rien n’est parti. }
            @else { Plan écarté{{ plan().stoppedByName ? ' par ' + plan().stoppedByName : '' }}@if (plan().stoppedAt) { le {{ plan().stoppedAt | date: 'd MMMM à HH:mm' }}}. Rien n’est parti. }
          </p>
        }

        @if (reason(); as why) { <p class="fp__note" role="status">{{ why }}</p> }
        @if (failure()) { <p role="alert">{{ failure() }}</p> }
        <ds-stage-stepper [stages]="stages()" ariaLabel="Étapes du plan"></ds-stage-stepper>

        <ol class="fp__steps">
          @for (s of plan().steps; track s.position) {
            <li class="fp__step">
              <div class="fp__when">
                <strong>J+{{ s.delayDays }}</strong>
                @if (s.dueOn) { <span>{{ s.dueOn | date: 'EEE d MMM' }}</span> }
              </div>
              <div class="fp__body">
                <div class="fp__meta">
                  <ds-badge size="sm" [status]="steps[s.status].status" [showDot]="false">{{ s.queued ? 'En file' : steps[s.status].label }}</ds-badge>
                  <span class="fp__channel"><ds-icon [name]="channels[s.channel].icon" [size]="16" aria-hidden="true"></ds-icon>{{ channels[s.channel].label }}</span>
                  <span>Accord : {{ consent(s) }}</span>
                  <span>Modèle <code>{{ s.templateName }}</code></span>
                  @if (s.category === 'OTHER_LISTINGS') { <span>Propose d’autres biens</span> }
                </div>
                @if (s.status === 'SKIPPED') { <p>{{ s.postponements === 2 ? 'Limite WhatsApp après deux reports.' : 'Aucun modèle approuvé ni autre canal autorisé.' }}</p> }
                @if (s.status === 'POSTPONED') { <p>Limite WhatsApp : report de 24 h au minimum.</p> }
                @if (enabled() && editing() === s.position) {
                  <label>Texte à envoyer<textarea #copy maxlength="1024" rows="5" [value]="s.text" dir="auto"></textarea></label>
                  <ds-button appWriteAction [loading]="busy()" (dsClick)="decide('edit', s.position, copy.value)">Enregistrer</ds-button>
                  <ds-button variant="ghost" (dsClick)="editing.set(0)">Annuler</ds-button>
                } @else {
                <p class="fp__text" [attr.lang]="plan().language" [attr.dir]="plan().language === 'ar' ? 'rtl' : null">{{ s.text }}</p>
                @if (enabled() && plan().canEdit !== false && !s.queued && s.status === 'PLANNED' && ['PROPOSED','ACTIVE','PAUSED'].includes(plan().status)) {
                  <ds-button variant="ghost" size="sm" appWriteAction [ariaLabel]="'Modifier le message J+' + s.delayDays" (dsClick)="editing.set(s.position)">Modifier</ds-button>
                }
                }
              </div>
            </li>
          }
        </ol>

        <p class="fp__muted">
          @if (plan().status === 'PROPOSED') { Rien ne part avant la validation du plan entier. }
          Quatre messages au plus sans réponse.
        </p>
        @if (enabled() && plan().canManage !== false && !editing()) {
          @if (plan().status === 'PROPOSED') {
            <p class="fp__muted">Hors de la fenêtre WhatsApp de 24 h, un texte modifié sans modèle approuvé passe au canal autorisé suivant. Sans alternative, l’étape est sautée.</p>
            @if (plan().canValidate === false) { <p>Validation réservée au manager ou à l’administrateur.</p> }
            @else { <ds-button appWriteAction [loading]="busy()" (dsClick)="decide('validate')">Valider le plan</ds-button> }
          } @else if (plan().status === 'ACTIVE' || plan().status === 'PAUSED') {
            <ds-button appWriteAction [loading]="busy()" (dsClick)="decide('stop')">Arrêter le plan</ds-button>
          }
        }
      </section>
    </ds-card>
  `,
  styles: [`
    textarea { display:block; width:100%; font:inherit; color:inherit; background:transparent; padding:var(--ds-space-2); }
    .fp { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .fp__head { display: flex; flex-wrap: wrap; align-items: flex-start; justify-content: space-between; gap: var(--ds-space-3); }
    .fp__heading { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-3); }
    .fp__title { margin: 0; font-size: 1.125rem; font-weight: 600; color: var(--ds-text); }
    .fp__muted { margin: 0; font-size: 14px; line-height: 1.5; color: var(--ds-text-muted); max-width: 72ch; }
    .fp__note { margin: 0; padding: var(--ds-space-3) var(--ds-space-4); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); font-size: 14px; line-height: 1.5; color: var(--ds-text); }
    .fp__steps { list-style: none; margin: 0; padding: 0; }
    .fp__step { display: grid; grid-template-columns: 96px minmax(0, 1fr); gap: var(--ds-space-4); padding: var(--ds-space-4) 0; border-top: 1px solid var(--ds-divider); }
    .fp__when { display: flex; flex-direction: column; gap: 2px; font-size: 13px; color: var(--ds-text-muted); }
    .fp__when strong { font-size: 15px; color: var(--ds-text); }
    .fp__body { display: flex; flex-direction: column; gap: var(--ds-space-2); min-width: 0; }
    .fp__meta { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-4); font-size: 13px; color: var(--ds-text-muted); }
    .fp__channel { display: inline-flex; align-items: center; gap: 6px; color: var(--ds-text); }
    .fp__meta code { font-family: var(--ds-font-mono, monospace); font-size: 12px; color: var(--ds-text); overflow-wrap: anywhere; }
    .fp__text { margin: 0; padding: var(--ds-space-3) var(--ds-space-4); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); background: var(--ds-surface-offset); font-size: 14px; line-height: 1.6; color: var(--ds-text); white-space: pre-line; overflow-wrap: anywhere; max-width: 72ch; }
    @media (max-width: 560px) {
      .fp__step { grid-template-columns: minmax(0, 1fr); gap: var(--ds-space-2); }
      .fp__when { flex-direction: row; align-items: baseline; gap: var(--ds-space-2); }
    }
  `],
})
export class FollowUpPlanCardComponent {
  readonly plan = input.required<FollowUpPlan>();
  /** L'agent IA « Suivi des leads » travaille pour l'agence ; éteint, le plan reste lisible. */
  readonly enabled = input(true);
  /** Le plan a été écarté, ou le serveur a refusé : la page relit le dossier. */
  readonly changed = output<void>();

  private readonly dismissal = inject(FollowUpPlanDismissService);

  readonly channels = PLAN_CHANNELS;
  readonly languages = PLAN_LANGUAGES;
  readonly steps = STEP_BADGES;
  readonly consent = stepConsent;
  readonly busy = signal(false);
  readonly badge = computed(() => PLAN_BADGES[this.plan().status]);
  readonly stages = computed(() => planStages(this.plan()));

  private readonly api = inject(FollowUpPlansApiService);
  readonly editing = signal(0);
  readonly failure = signal('');
  readonly reason = computed(() => {
    const reasons: Record<string,string> = { AGENT_OFF: 'Suivi des leads éteint.', MESSAGE_QUOTA: 'Quota de messages atteint. Le plan est en pause.', STOP: 'Le client a demandé l’arrêt.', REPLY: 'Le client a répondu.', VISIT: 'Une visite est prévue.', STAGE_CHANGED: 'Le dossier a changé d’étape.', MEMBER: 'Arrêt demandé par un membre.', CASE_CLOSED: 'Dossier clos.', AGENCY_BLOCKED: 'Agence bloquée.', CONSENT_WITHDRAWN: 'Accord retiré ou expiré.' };
    return this.plan().status === 'DISMISSED' && ['MEMBER','CASE_CLOSED'].includes(this.plan().stopReason ?? '') ? '' : reasons[this.plan().stopReason ?? ''];
  });

  decide(action: 'validate'|'stop'|'edit', position = 0, text = ''): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.failure.set('');
    this.api.decide(this.plan().id, action, position, text).subscribe({
      next: () => { this.busy.set(false); this.editing.set(0); this.changed.emit(); },
      error: e => { this.busy.set(false); this.failure.set(e.error?.detail?.includes('MANAGER_REQUIRED') ? 'Ce plan doit être validé par un manager ou l’administrateur.' : 'Action refusée. Vérifiez vos droits, les accords et le quota.'); },
    });
  }

  dismiss(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.dismissal.dismiss(this.plan()).subscribe((outcome) => {
      this.busy.set(false);
      // Refusé : le plan a peut-être été décidé ailleurs, la page relit aussi.
      if (outcome !== 'kept') this.changed.emit();
    });
  }
}
