import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { switchMap } from 'rxjs';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { WhatsAppTemplateApiService } from '../../services/whatsapp-template-api.service';
import { VoiceConfigCardComponent } from './voice-config-card.component';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, DsTabsComponent, DsToastService } from '../../design-system';
import type { DsBadgeStatus, DsIconName, DsTab } from '../../design-system';
import { IntegrationAppsComponent } from './integration-apps.component';
import { IntegrationAgencyComponent } from './integration-agency.component';
import { CONNECTION_OUTCOMES } from '../../utils/integration-view';
import {
  FeedKind,
  FeedState,
  Integrations,
  IntegrationsApiService,
  WhatsAppState,
  sinceLabel,
} from '../../services/integrations-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../services/auth.service';
import { agencyRoleOf } from '../../services/agency-role';

interface Badge { status: DsBadgeStatus; label: string }

export const WHATSAPP_BADGES: Record<WhatsAppState, Badge> = {
  CONNECTED: { status: 'success', label: 'Connecté' },
  ERROR: { status: 'error', label: 'Envois en échec' },
  DISABLED: { status: 'neutral', label: 'Désactivé' },
  NOT_CONFIGURED: { status: 'neutral', label: 'Non configuré' },
};

/** Libellés propres à l'agenda (un abonnement, pas une diffusion). */
export const CALENDAR_BADGES: Record<FeedState, Badge> = {
  ACTIVE: { status: 'success', label: 'Synchronisé' },
  WAITING: { status: 'info', label: 'En attente d’abonnement' },
  STALE: { status: 'warning', label: 'Plus lu depuis 48 h' },
  OFF: { status: 'neutral', label: 'Non activé' },
};

export const FEED_BADGES: Record<FeedState, Badge> = {
  ACTIVE: { status: 'success', label: 'Actif' },
  WAITING: { status: 'info', label: 'En attente de lecture' },
  STALE: { status: 'warning', label: 'Plus lu depuis 48 h' },
  OFF: { status: 'neutral', label: 'Non diffusé' },
};

export function templateBadge(status: string): Badge {
  switch (status) {
    case 'APPROVED':
    case 'ACTIVE':
      return { status: 'success', label: 'Approuvé par Meta' };
    case 'PENDING':
      return { status: 'info', label: 'En attente chez Meta' };
    case 'REJECTED':
      return { status: 'error', label: 'Refusé par Meta' };
    case 'MISSING':
      return { status: 'warning', label: 'À créer' };
    default:
      return { status: 'neutral', label: 'Brouillon' };
  }
}

interface FeedCopy {
  kind: FeedKind;
  key: 'mubawab' | 'avito' | 'calendar';
  title: string;
  icon: DsIconName;
  what: string;
  how: string;
  count: (n: number) => string;
  create: string;
}

const PORTAL_HOW =
  'Donnez cette adresse à votre interlocuteur chez le portail : il la lit régulièrement et reprend vos annonces publiées, photos comprises. Gardez-la pour l’agence, elle suffit à lire vos annonces.';

const FEEDS: FeedCopy[] = [
  {
    kind: 'mubawab', key: 'mubawab', title: 'Mubawab', icon: 'globe',
    what: 'Diffusion de vos annonces publiées sur Mubawab, par flux XML.',
    how: PORTAL_HOW,
    count: (n) => `${n} annonce${n > 1 ? 's' : ''} publiée${n > 1 ? 's' : ''} dans le flux`,
    create: 'Créer l’adresse du flux',
  },
  {
    kind: 'avito', key: 'avito', title: 'Avito Immobilier', icon: 'globe',
    what: 'Diffusion de vos annonces publiées sur Avito.ma, par flux XML.',
    how: PORTAL_HOW,
    count: (n) => `${n} annonce${n > 1 ? 's' : ''} publiée${n > 1 ? 's' : ''} dans le flux`,
    create: 'Créer l’adresse du flux',
  },
  {
    kind: 'ical', key: 'calendar', title: 'Abonnement d’agenda (iCal)', icon: 'calendar',
    what: 'Vos rendez-vous Atlas dans Google Agenda, Outlook ou Apple Calendrier, par abonnement.',
    how: 'Google Agenda : « Autres agendas », « + », « À partir de l’URL ». Outlook : « Ajouter un calendrier », « S’abonner à partir du web ». Apple Calendrier : « Fichier », « Nouvel abonnement ». L’agenda se met à jour seul, parfois avec quelques heures de décalage chez Google. L’adresse est personnelle : elle montre vos rendez-vous à qui la connaît.',
    count: (n) => `${n} rendez-vous à venir`,
    create: 'Créer mon adresse d’agenda',
  },
];

/**
 * Paramètres → Intégrations. Deux onglets dans l'adresse (`?onglet=moi|agence`) : les
 * applications du socle que le membre relie (SF-15), puis WhatsApp, la téléphonie et les flux ;
 * l'onglet « Agence » (administrateur, manager en lecture) règle les applications autorisées et
 * montre l'état des connexions des membres. Chaque état vient du serveur et d'une preuve.
 */
@Component({
  selector: 'app-integrations-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, WriteActionDirective, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsSkeletonComponent, DsTabsComponent, VoiceConfigCardComponent,
    IntegrationAppsComponent, IntegrationAgencyComponent],
  template: `
    @if (outcome(); as o) {
      <p class="in-outcome" [class.in-outcome--ok]="o.ok" role="status">{{ o.text }}</p>
    }
    @if (showTabs) {
      <ds-tabs [tabs]="tabs" [activeTab]="tab()" label="Sections des intégrations" (tabChange)="selectTab($event)"></ds-tabs>
    }
    @if (tab() === 'agence') {
      <app-integration-agency></app-integration-agency>
    } @else {
    <app-integration-apps></app-integration-apps>
    <h3 class="in-group">Messages et diffusion des annonces</h3>
    @if (error()) {
      <ds-card [pad]="true" elevation="xs"><p class="in-error" role="alert">{{ error() }}</p></ds-card>
    } @else if (data(); as d) {
      @if (d.whatsapp; as w) {
        <ds-card [pad]="true" elevation="xs">
          <section class="in-item" aria-labelledby="in-whatsapp">
            <div class="in-head">
              <span class="in-icon" aria-hidden="true"><ds-icon name="whatsapp" [size]="20"></ds-icon></span>
              <div class="in-title">
                <h3 id="in-whatsapp">WhatsApp Business</h3>
                <p class="in-muted">Messages aux clients : accusés de réception, confirmations de visite, rappels avant signature.</p>
              </div>
              <ds-badge [status]="whatsappBadges[w.state].status">{{ whatsappBadges[w.state].label }}</ds-badge>
            </div>
            @if (w.state === 'NOT_CONFIGURED') {
              <p class="in-text">La connexion se fait avec le compte WhatsApp Business de l’agence chez Meta. En attendant, les messages partent par e-mail quand le client en a un.</p>
            } @else {
              <p class="in-text">
                Numéro {{ w.phone }} · {{ w.sent7d }} message{{ w.sent7d > 1 ? 's' : '' }} envoyé{{ w.sent7d > 1 ? 's' : '' }}
                et {{ w.failed7d }} échec{{ w.failed7d > 1 ? 's' : '' }} sur 7 jours
                @if (since(w.lastReceivedAt); as r) { · dernier message reçu {{ r }} }
              </p>
              @if (w.state === 'ERROR') {
                <p class="in-alert" role="status">Plus d’échecs que d’envois réussis cette semaine : testez la connexion à Meta depuis la configuration.</p>
              }
            }
            @if (admin) {
              <div class="in-actions">
                <a class="in-link" routerLink="whatsapp">{{ w.state === 'NOT_CONFIGURED' ? 'Connecter WhatsApp Business' : 'Gérer la configuration' }}</a>
              </div>
            } @else {
              <p class="in-hint">L’administrateur de l’agence configure la connexion (elle utilise des clés secrètes).</p>
            }
            <div>
              <h4 class="in-subtitle">Modèles de messages</h4>
              <ul class="in-templates">
                @for (t of w.templates; track t.name + t.language) {
                  <li>
                    <span>{{ t.label }}</span>
                    <span class="in-template__state">
                      <ds-badge size="sm" [status]="templateBadge(t.status).status">{{ templateBadge(t.status).label }}</ds-badge>
                      @if (admin && t.status === 'MISSING') {
                        <ds-button appWriteAction variant="ghost" size="sm" [loading]="preparing() === t.name"
                          [ariaLabel]="'Préparer le brouillon : ' + t.label" (dsClick)="prepare(t.name)">Préparer le brouillon</ds-button>
                      } @else if (admin && t.id && (t.status === 'DRAFT' || t.status === 'REJECTED')) {
                        <a class="in-link" [routerLink]="['/pro/workflow-admin/templates', t.id]" [attr.aria-label]="'Relire et envoyer à Meta : ' + t.label">Relire et envoyer à Meta</a>
                      }
                    </span>
                  </li>
                }
              </ul>
              @if (admin) {
                <p class="in-hint">Atlas fournit le texte de ces modèles. Un brouillon ne part chez Meta que lorsque vous l’envoyez, et ne sert qu’une fois approuvé.</p>
              }
            </div>
          </section>
        </ds-card>
      }

      <app-voice-config-card [admin]="admin"></app-voice-config-card>

      @for (f of feeds; track f.kind) {
        @let feed = d[f.key];
        <ds-card [pad]="true" elevation="xs">
          <section class="in-item" [attr.aria-labelledby]="'in-' + f.kind">
            <div class="in-head">
              <span class="in-icon" aria-hidden="true"><ds-icon [name]="f.icon" [size]="20"></ds-icon></span>
              <div class="in-title">
                <h3 [id]="'in-' + f.kind">{{ f.title }}</h3>
                <p class="in-muted">{{ f.what }}</p>
              </div>
              @let badge = (f.kind === 'ical' ? calendarBadges : feedBadges)[feed.state];
              <ds-badge [status]="badge.status">{{ badge.label }}</ds-badge>
            </div>

            <p class="in-text">
              {{ f.count(feed.listings) }}
              @if (feed.state !== 'OFF') {
                · @if (since(feed.lastFetchedAt); as s) { dernière lecture {{ s }} } @else { pas encore lue }
              }
            </p>

            @if (feed.url) {
              <div class="in-url">
                <label class="in-label" [for]="'in-url-' + f.kind">Adresse privée</label>
                <div class="in-url__row">
                  <input class="in-url__input" [id]="'in-url-' + f.kind" type="text" readonly [value]="feed.url" (focus)="select($event)">
                  <ds-button variant="ghost" size="md" prefixIcon="copy" (dsClick)="copy(feed.url)">Copier</ds-button>
                </div>
                <p class="in-hint">{{ f.how }}</p>
              </div>
            }

            @if (feed.canManage) {
              @if (confirming()?.kind === f.kind) {
                <div class="in-confirm" role="group" [attr.aria-label]="'Confirmer pour ' + f.title">
                  <p class="in-text">
                    {{ confirming()!.action === 'renew'
                      ? 'L’adresse actuelle cessera de fonctionner : il faudra donner la nouvelle.'
                      : 'L’adresse cessera de fonctionner et ' + (f.kind === 'ical' ? 'votre agenda ne sera plus mis à jour.' : 'le portail ne recevra plus vos annonces.') }}
                  </p>
                  <div class="in-actions">
                    <ds-button variant="marine" size="sm" [loading]="busy() === f.kind" [disabled]="busy() === f.kind" (dsClick)="confirm(f.kind)">Confirmer</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="confirming.set(null)">Annuler</ds-button>
                  </div>
                </div>
              } @else {
                <div class="in-actions">
                  @if (feed.state === 'OFF') {
                    <ds-button variant="marine" size="md" prefixIcon="plus" [loading]="busy() === f.kind" [disabled]="busy() === f.kind" (dsClick)="renew(f.kind)">{{ f.create }}</ds-button>
                  } @else {
                    <ds-button variant="ghost" size="sm" prefixIcon="refresh" (dsClick)="confirming.set({ kind: f.kind, action: 'renew' })">Nouvelle adresse</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="confirming.set({ kind: f.kind, action: 'disable' })">{{ f.kind === 'ical' ? 'Arrêter l’abonnement' : 'Arrêter la diffusion' }}</ds-button>
                  }
                </div>
              }
            } @else if (!feed.url) {
              <p class="in-hint">L’administrateur et les managers de l’agence gèrent cette diffusion.</p>
            }
          </section>
        </ds-card>
      }
    } @else {
      @for (i of [1, 2, 3]; track i) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="heading" width="200px"></ds-skeleton><ds-skeleton [lines]="2"></ds-skeleton></ds-card>
      }
    }
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .in-group { margin: var(--ds-space-2) 0 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .in-outcome { margin: 0; padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .in-outcome--ok { background: var(--ds-success-hl); }
    .in-item { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .in-head { display: flex; align-items: flex-start; gap: var(--ds-space-3); flex-wrap: wrap; }
    .in-icon { flex: none; display: inline-flex; align-items: center; justify-content: center; width: 40px; height: 40px;
      border-radius: var(--ds-radius-md); background: var(--ds-marine-hl); color: var(--ds-marine); }
    .in-title { flex: 1; min-width: 200px; }
    .in-title h3 { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .in-subtitle { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .in-muted { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .in-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .in-hint { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .in-alert { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-error-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .in-templates { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .in-templates li { display: flex; justify-content: space-between; align-items: center; gap: var(--ds-space-3); font-size: var(--ds-text-sm); color: var(--ds-text);
      padding-bottom: var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); }
    .in-template__state { display: flex; flex-wrap: wrap; justify-content: flex-end; align-items: center; gap: var(--ds-space-2); }
    .in-url { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .in-label { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .in-url__row { display: flex; gap: var(--ds-space-2); align-items: center; }
    .in-url__input { flex: 1; min-width: 0; height: 40px; padding: 0 var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md);
      background: var(--ds-surface-2); color: var(--ds-text); font-family: var(--ds-font-mono, monospace); font-size: var(--ds-text-sm); }
    .in-url__input:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .in-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .in-link { align-self: flex-start; border-radius: var(--ds-radius-md); background: var(--ds-marine); color: var(--ds-text-inverse);
      font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none; }
    .in-link:hover { background: var(--ds-marine-hover); }
    .in-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .in-confirm { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .in-error { margin: 0; color: var(--ds-error); }
    :host-context([data-theme='dark']) .in-icon, :host-context(.dark-theme) .in-icon,
    :host-context([data-theme='dark']) .in-title h3, :host-context(.dark-theme) .in-title h3 { color: var(--ds-marine-light); }
    @media (max-width: 600px) { .in-url__row { flex-direction: column; align-items: stretch; } }
  `],
})
export class IntegrationsSettingsComponent {
  private readonly api = inject(IntegrationsApiService);
  private readonly toast = inject(DsToastService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly role = agencyRoleOf(inject(AuthService));
  /** Seul l'administrateur saisit les clés WhatsApp. */
  readonly admin = this.role === 'ADMIN';
  /** L'onglet « Agence » : administrateur, et manager en lecture. */
  private readonly templates = inject(WhatsAppTemplateApiService);
  readonly showTabs = this.role === 'ADMIN' || this.role === 'MANAGER';
  readonly tabs: DsTab[] = [
    { value: 'moi', label: 'Mes connexions' },
    { value: 'agence', label: 'Agence' },
  ];
  private readonly query = toSignal(this.route.queryParamMap, { initialValue: this.route.snapshot.queryParamMap });
  readonly tab = computed(() => (this.showTabs && this.query().get('onglet') === 'agence' ? 'agence' : 'moi'));
  /** Retour de l'éditeur après le consentement (`?connexion=`). */
  readonly outcome = computed(() => CONNECTION_OUTCOMES[this.query().get('connexion') ?? ''] ?? null);

  readonly feeds = FEEDS;
  readonly whatsappBadges = WHATSAPP_BADGES;
  readonly feedBadges = FEED_BADGES;
  readonly calendarBadges = CALENDAR_BADGES;
  readonly templateBadge = templateBadge;
  readonly since = (iso: string | null) => sinceLabel(iso);

  readonly data = signal<Integrations | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal<FeedKind | null>(null);
  /** Modèle WhatsApp en cours de préparation. */
  readonly preparing = signal<string | null>(null);
  readonly confirming = signal<{ kind: FeedKind; action: 'renew' | 'disable' } | null>(null);

  constructor() {
    this.api.status().subscribe({
      next: (d) => this.data.set(d),
      error: () => this.error.set('Impossible de charger les intégrations. Réessayez dans un instant.'),
    });
  }

  prepare(name: string): void {
    this.preparing.set(name);
    this.templates.prepareTemplate(name).pipe(switchMap(() => this.api.status())).subscribe({
      next: (d) => {
        this.preparing.set(null);
        this.data.set(d);
        this.toast.success('Brouillon prêt : relisez-le, puis envoyez-le à Meta.');
      },
      error: (err) => {
        this.preparing.set(null);
        this.toast.error(serverMessage(err, 'Le brouillon n’a pas pu être préparé.'));
      },
    });
  }

  selectTab(value: string): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: { onglet: value === 'agence' ? 'agence' : null } });
  }

  renew(kind: FeedKind): void {
    this.run(kind, this.api.renew(kind), this.data()?.[keyOf(kind)].state === 'OFF' ? 'Adresse créée.' : 'Nouvelle adresse créée ; l’ancienne ne fonctionne plus.');
  }

  confirm(kind: FeedKind): void {
    const action = this.confirming()?.action;
    if (action === 'renew') this.renew(kind);
    else if (action === 'disable') this.run(kind, this.api.disable(kind), 'Adresse coupée.');
  }

  async copy(url: string | null): Promise<void> {
    if (!url) return;
    try {
      await navigator.clipboard.writeText(url);
      this.toast.success('Adresse copiée.');
    } catch {
      this.toast.error('Copie impossible : sélectionnez l’adresse et copiez-la.');
    }
  }

  select(event: Event): void {
    (event.target as HTMLInputElement).select();
  }

  private run(kind: FeedKind, request: ReturnType<IntegrationsApiService['renew']>, done: string): void {
    this.busy.set(kind);
    request.subscribe({
      next: (d) => {
        this.busy.set(null);
        this.confirming.set(null);
        this.data.set(d);
        this.toast.success(done);
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'L’opération a échoué.'));
      },
    });
  }
}

function keyOf(kind: FeedKind): 'mubawab' | 'avito' | 'calendar' {
  return kind === 'ical' ? 'calendar' : kind;
}

