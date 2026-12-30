import { Component, OnDestroy, OnInit, inject, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsButtonComponent } from '../../design-system';
import { DsIconComponent } from '../../design-system/icons/ds-icon.component';
import {
  AssistantApiService,
  AssistantWhatsAppCode,
  AssistantWhatsAppStatus,
} from '../../services/assistant-api.service';

const TEMPLATE_LABEL: Record<string, string> = {
  DRAFT: 'en brouillon, à envoyer à Meta',
  PENDING: 'en attente de Meta',
  APPROVED: 'approuvé par Meta',
  ACTIVE: 'approuvé par Meta',
  REJECTED: 'refusé par Meta',
  PAUSED: 'suspendu par Meta',
  INACTIVE: 'désactivé',
};

/**
 * Atlas IA sur WhatsApp (étape 5c), sur la page Programmées. Le numéro n'est relié qu'une fois
 * prouvé : la personne envoie depuis son téléphone le code affiché ici. Ensuite elle pose ses
 * questions par WhatsApp et peut y recevoir ses pages programmées.
 */
@Component({
  selector: 'app-assistant-whatsapp-card',
  standalone: true,
  imports: [DsButtonComponent, DsIconComponent, RouterLink],
  template: `
    <section class="wa" aria-labelledby="wa-title">
      <h2 id="wa-title"><ds-icon name="whatsapp" [size]="16" aria-hidden="true"></ds-icon> Atlas IA sur WhatsApp</h2>
      @if (error()) {
        <p class="wa-error" role="alert">{{ error() }}</p>
      }
      @if (status(); as st) {
        @if (!st.agencyReady) {
          <p class="wa-muted">Le WhatsApp de l’agence n’est pas encore branché. L’administrateur le règle dans Paramètres, Intégrations.</p>
        } @else if (st.linked) {
          <p class="wa-state"><ds-icon name="check" [size]="16" aria-hidden="true"></ds-icon> Relié : <strong>{{ st.phone }}</strong></p>
          <p class="wa-muted">Écrivez vos questions à Atlas IA au {{ st.agencyNumber }}, comme dans Atlas. Une carte d’action (message, tâche, rendez-vous) se confirme toujours dans Atlas.</p>
          <ds-button variant="ghost" size="sm" (dsClick)="unlink()" [disabled]="busy()">Délier ce numéro</ds-button>
        } @else if (code(); as c) {
          <p class="wa-muted">Depuis votre téléphone, envoyez ce message par WhatsApp au <strong>{{ c.agencyNumber }}</strong>, dans les 15 minutes :</p>
          <p class="wa-code" aria-label="Message à envoyer">ATLAS {{ c.code }}</p>
          <div class="wa-actions">
            @if (c.link) {
              <a class="wa-open" [href]="c.link" target="_blank" rel="noopener">Ouvrir WhatsApp</a>
            }
            <ds-button variant="ghost" size="sm" (dsClick)="refresh()" [disabled]="busy()">J’ai envoyé le code</ds-button>
          </div>
          <p class="wa-muted" role="status">{{ waiting() }}</p>
        } @else {
          <p class="wa-muted">Posez vos questions à Atlas IA depuis WhatsApp, et recevez-y vos pages programmées. Votre numéro est relié une fois que vous envoyez un code depuis votre téléphone.</p>
          <ds-button variant="marine" size="sm" prefixIcon="whatsapp" (dsClick)="startLink()" [disabled]="busy()">Relier mon WhatsApp</ds-button>
        }

        @if (st.agencyReady) {
          <div class="wa-template">
            <p class="wa-muted">
              Plus de 24 h après votre dernier message, une page part par le modèle « atlas_ia_page », que l’agence fait approuver par Meta (message payant).
              Modèle : <strong>{{ templateLabel(st.templateStatus) }}</strong>.
            </p>
            @if (st.canPrepareTemplate && !st.templateStatus) {
              <ds-button variant="ghost" size="sm" (dsClick)="prepareTemplate()" [disabled]="busy()">Préparer le modèle</ds-button>
            }
            @if (st.canPrepareTemplate && st.templateStatus === 'DRAFT') {
              <a class="wa-link" routerLink="/pro/parametres/modeles-whatsapp">L’envoyer à Meta depuis Modèles WhatsApp</a>
            }
          </div>
        }
      }
    </section>
  `,
  styles: [`
    .wa { display: grid; gap: var(--ds-space-2, 8px); padding: var(--ds-space-4, 16px); border: 1px solid var(--ds-divider);
      border-radius: var(--ds-radius-lg, 14px); background: var(--ds-surface); justify-items: start; }
    .wa h2 { margin: 0; display: inline-flex; align-items: center; gap: 6px; font-size: var(--ds-text-xs, 12px); letter-spacing: 0.06em;
      text-transform: uppercase; color: var(--ds-primary); }
    .wa-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm, 14px); line-height: 1.5; }
    .wa-state { margin: 0; display: inline-flex; align-items: center; gap: 6px; color: var(--ds-text); font-size: var(--ds-text-sm, 14px); }
    .wa-error { margin: 0; padding: 8px 10px; border-radius: var(--ds-radius-md, 8px); background: var(--ds-error-hl); color: var(--ds-error); font-size: var(--ds-text-sm, 14px); }
    .wa-code { margin: 0; padding: 10px 14px; border-radius: var(--ds-radius-md, 8px); background: var(--ds-marine-hl); color: var(--ds-text);
      font-size: var(--ds-text-xl, 22px); font-weight: 700; letter-spacing: 0.12em; font-variant-numeric: tabular-nums; }
    .wa-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2, 8px); }
    .wa-open, .wa-link { color: var(--ds-primary); font-weight: 600; font-size: var(--ds-text-sm, 14px); text-decoration: underline; text-underline-offset: 2px; }
    .wa-template { display: grid; gap: var(--ds-space-2, 8px); justify-items: start; padding-top: var(--ds-space-2, 8px); border-top: 1px solid var(--ds-divider); width: 100%; }
  `],
})
export class AssistantWhatsAppCardComponent implements OnInit, OnDestroy {
  private readonly api = inject(AssistantApiService);

  /** Vrai quand le numéro est relié (la page active alors les cases « par WhatsApp »). */
  readonly linkedChange = output<boolean>();

  readonly status = signal<AssistantWhatsAppStatus | null>(null);
  readonly code = signal<AssistantWhatsAppCode | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly waiting = signal('');
  private poll: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    this.refresh();
  }

  ngOnDestroy(): void {
    this.stopPolling();
  }

  templateLabel(status: string | null): string {
    return status ? TEMPLATE_LABEL[status] ?? status.toLowerCase() : 'pas encore préparé';
  }

  refresh(): void {
    this.api.whatsapp().subscribe({
      next: (st) => {
        this.status.set(st);
        this.linkedChange.emit(st.linked);
        if (st.linked) {
          this.code.set(null);
          this.waiting.set('');
          this.stopPolling();
        } else if (this.code()) {
          this.waiting.set('Pas encore reçu. Le numéro est relié dès que le message arrive.');
        }
      },
      error: () => this.error.set('L’état de WhatsApp n’a pas pu être lu. Réessayez.'),
    });
  }

  startLink(): void {
    this.busy.set(true);
    this.error.set('');
    this.api.linkWhatsapp().subscribe({
      next: (c) => {
        this.busy.set(false);
        this.code.set(c);
        this.waiting.set('');
        this.stopPolling();
        // Le code revient par WhatsApp : la carte regarde toutes les 3 secondes, 15 minutes au plus.
        let left = 300;
        this.poll = setInterval(() => {
          if (--left <= 0) {
            this.stopPolling();
            this.code.set(null);
            return;
          }
          this.refresh();
        }, 3000);
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(
          e?.error?.detail === 'WHATSAPP_NOT_CONFIGURED'
            ? 'Le WhatsApp de l’agence n’est pas encore branché.'
            : 'Le code n’a pas pu être préparé. Réessayez.',
        );
      },
    });
  }

  unlink(): void {
    this.busy.set(true);
    this.api.unlinkWhatsapp().subscribe({
      next: () => {
        this.busy.set(false);
        this.refresh();
      },
      error: () => {
        this.busy.set(false);
        this.error.set('Le numéro n’a pas pu être délié. Réessayez.');
      },
    });
  }

  prepareTemplate(): void {
    this.busy.set(true);
    this.api.prepareWhatsappTemplate().subscribe({
      next: (st) => {
        this.busy.set(false);
        this.status.set(st);
      },
      error: () => {
        this.busy.set(false);
        this.error.set('Le modèle n’a pas pu être préparé. Réessayez.');
      },
    });
  }

  private stopPolling(): void {
    if (this.poll) clearInterval(this.poll);
    this.poll = null;
  }
}
