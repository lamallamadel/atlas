import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { map } from 'rxjs';
import { DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsSelectComponent, DsSkeletonComponent } from '../../design-system';
import { PortalI18nService } from '../../i18n/portal-i18n.service';
import { AgentsApiService } from '../../services/agents-api.service';
import { AssistantTrial } from '../../services/portal-assistant.service';
import { PortailService } from '../../services/portail.service';
import { PortalAssistantComponent } from '../portail/assistant/portal-assistant.component';
import { AGENT_STYLES } from './agents-ia.styles';

type Mode = 'ATLAS' | 'AGENCY';
type Lang = 'fr' | 'ar';

/**
 * Essai de l'assistant du portail depuis l'espace Pro (SF-33, UC-AGT2, EX-AGT-020 et 021).
 * L'administrateur ou le manager converse comme un visiteur, dans le mode et la langue qu'il
 * choisit. Rien n'est envoyé : le passage de main rend le texte que le serveur écrirait, sans
 * créer ni dossier, ni message, ni consentement.
 *
 * La langue de l'essai ne touche pas celle de l'espace Pro : ce composant a ses propres instances
 * du service de traduction et du service du portail, réglées sans recharger la page.
 */
@Component({
  selector: 'app-agent-portal-trial',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [PortalI18nService, PortailService],
  imports: [FormsModule, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsSelectComponent, DsSkeletonComponent, PortalAssistantComponent],
  template: `
    <div class="ag-note ag-note--trial" role="note">
      <ds-icon name="eye" [size]="16" aria-hidden="true"></ds-icon>
      <p><strong>Essai : rien n’est envoyé, aucun dossier n’est créé.</strong> L’essai ne compte dans aucun chiffre.</p>
    </div>

    <div class="ag-split">
      <ds-card>
        <section class="ag-section" aria-labelledby="ag-trial">
          <h2 class="ag-h2" id="ag-trial">Conversez comme un visiteur</h2>
          <div class="ag-fields">
            <ds-select label="Mode" [options]="modes" [ngModel]="mode()" (ngModelChange)="setMode($event)"></ds-select>
            <ds-select label="Langue" [options]="langs" [ngModel]="lang()" (ngModelChange)="setLang($event)"></ds-select>
          </div>
          <p class="pro-muted">{{ modeLine() }}</p>
          @if (spoken() !== lang() && !loading()) {
            <p class="pro-muted" role="status">L’arabe est décoché dans les réglages : sur votre domaine, l’assistant répond en français.</p>
          }
          <div>
            <ds-button variant="ghost" size="sm" prefixIcon="refresh" [disabled]="loading()" (dsClick)="restart()">Recommencer la conversation</ds-button>
          </div>
        </section>
      </ds-card>

      <div [attr.lang]="spoken()" [attr.dir]="spoken() === 'ar' ? 'rtl' : 'ltr'">
        @if (problem(); as why) {
          <ds-empty-state icon="alert-circle" title="L’essai ne peut pas démarrer" [description]="why" ctaLabel="Réessayer" (ctaClick)="restart()"></ds-empty-state>
        } @else {
          @for (t of sessions(); track t) {
            <app-portal-assistant [listing]="null" [trial]="t"></app-portal-assistant>
          } @empty {
            <ds-skeleton variant="rect" height="480px"></ds-skeleton>
          }
        }
      </div>
    </div>
  `,
  styles: [AGENT_STYLES, `
    :host { display: grid; gap: var(--ds-space-4); }
    .ag-note--trial { flex-wrap: nowrap; align-items: flex-start; border-color: var(--ds-copper); background: var(--ds-copper-hl); }
    .ag-note--trial ds-icon { flex: none; margin-top: 2px; color: var(--ds-copper); }
  `],
})
export class AgentPortalTrialComponent implements OnInit {
  private readonly api = inject(AgentsApiService);
  private readonly i18n = inject(PortalI18nService);

  readonly modes = [{ value: 'ATLAS', label: 'Portail commun' }, { value: 'AGENCY', label: 'Domaine de l’agence' }];
  readonly langs = [{ value: 'fr', label: 'Français' }, { value: 'ar', label: 'العربية' }];

  readonly mode = signal<Mode>('ATLAS');
  readonly lang = signal<Lang>('fr');
  /** Langue dans laquelle l'assistant répond : celle choisie, ou le français quand l'agence a retiré l'arabe de son domaine. */
  readonly spoken = signal<Lang>('fr');
  readonly loading = signal(false);
  readonly problem = signal<string | null>(null);
  /** L'essai en cours ; un nouvel objet recrée la fenêtre, donc la conversation. */
  private readonly session = signal<AssistantTrial | null>(null);
  readonly sessions = computed(() => { const s = this.session(); return s ? [s] : []; });
  private readonly agency = signal('votre agence');
  readonly modeLine = computed(() =>
    this.mode() === 'AGENCY'
      ? `Sur votre domaine, l’assistant ne cherche que parmi les annonces de ${this.agency()}.`
      : 'Sur le portail commun, l’assistant cherche parmi toutes les annonces publiées, des plus récentes aux plus anciennes, sans favoriser une agence.',
  );
  /** Numéro de l'essai demandé : une réponse en retard ne remplace pas un essai plus récent. */
  private asked = 0;

  ngOnInit(): void {
    this.i18n.active.set(true);
    this.restart();
  }

  setMode(mode: Mode): void {
    if (mode === this.mode()) return;
    this.mode.set(mode);
    this.restart();
  }

  setLang(lang: Lang): void {
    if (lang === this.lang()) return;
    this.lang.set(lang);
    this.restart();
  }

  /** Le serveur dit si l'essai est permis et au nom de quelle agence l'assistant parle. */
  restart(): void {
    const mode = this.mode();
    const language = this.lang();
    const turn = ++this.asked;
    this.loading.set(true);
    this.problem.set(null);
    this.session.set(null);
    this.api.preview('PORTAL', { mode, language }).subscribe({
      next: (p) => {
        if (turn !== this.asked) return;
        this.loading.set(false);
        this.agency.set(p.agencyName);
        const spoken: Lang = p.language === 'ar' ? 'ar' : 'fr';
        this.spoken.set(spoken);
        this.i18n.lang.set(spoken);
        this.session.set({
          mode, agencyKey: p.agencyKey, agencyName: p.agencyName,
          handoff: (body) => this.api.preview('PORTAL', { mode, language, ...body }).pipe(map((r) => r.handoff?.text ?? '')),
        });
      },
      error: (e) => {
        if (turn !== this.asked) return;
        this.loading.set(false);
        this.problem.set(refusal(e));
      },
    });
  }
}

function refusal(error: unknown): string {
  const detail = (error as { error?: { detail?: unknown } })?.error?.detail;
  const text = typeof detail === 'string' ? detail : '';
  if (text.startsWith('AGENT_PREVIEW_UNAVAILABLE')) return 'Votre agence n’a pas encore de page publique : l’assistant n’a rien à essayer.';
  if (text.startsWith('FEATURE_DISABLED')) return 'L’assistant du portail n’est pas ouvert pour votre agence.';
  if (text.startsWith('ORG_SUSPENDED')) return 'Votre agence est suspendue : l’essai est fermé.';
  return 'L’essai n’a pas répondu. Réessayez dans un instant.';
}
