import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsRadioGroupComponent,
  DsSkeletonComponent, DsToastService,
} from '../../design-system';
import type { DsRadioOption } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { MailSettingsComponent } from './mail-settings.component';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { sinceLabel } from '../../services/integrations-api.service';
import { AuthService } from '../../services/auth.service';
import { agencyRoleOf } from '../../services/agency-role';
import {
  IntegrationApp,
  IntegrationConnectionsApiService,
} from '../../services/integration-connections-api.service';
import {
  ACTION_LABELS, PRODUCT_ACCESS, PRODUCT_ICONS, PRODUCT_PURPOSE, PROVIDER_NAMES, appBadge, groupApps,
  primaryAction,
} from '../../utils/integration-view';
import { appKey } from '../../utils/integration-catalog';

const keyOf = (a: IntegrationApp) => `${a.product}-${a.provider}`;

/**
 * Applications du socle que le membre relie (SF-15, EX-INT-001 à 003, 009, 010) : cartes par
 * usage, état vérifié par le serveur, relier en deux actions (la phrase « ce qui sera lu et
 * écrit » d'abord), déconnexion avec le choix de garder ou d'effacer ce qui a été rattaché.
 */
@Component({
  selector: 'app-integration-apps',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent,
    DsRadioGroupComponent, DsSkeletonComponent, WriteActionDirective, MailSettingsComponent],
  template: `
    @if (error()) {
      <ds-card [pad]="true" elevation="xs"><p class="ia-error" role="alert">{{ error() }}</p></ds-card>
    } @else if (visible(); as gs) {
      @if (gs.length === 0) {
        <ds-card [pad]="true" elevation="xs">
          <p class="ia-hint">Aucune application à relier pour l’instant : elles apparaîtront ici dès qu’Atlas les proposera.</p>
        </ds-card>
      }
      @for (g of gs; track g.group.key) {
        <section class="ia-group" [attr.aria-labelledby]="'ia-g-' + g.group.key">
          <h3 class="ia-group__title" [class.sr-only]="only()" [id]="'ia-g-' + g.group.key">{{ g.group.label }}</h3>
          @for (a of g.apps; track key(a)) {
            <ds-card [pad]="true" elevation="xs">
              <article class="ia-item" [attr.aria-labelledby]="'ia-' + key(a)">
                <div class="ia-head">
                  <span class="ia-icon" aria-hidden="true"><ds-icon [name]="icons[a.product]" [size]="20"></ds-icon></span>
                  <div class="ia-title">
                    <h4 [id]="'ia-' + key(a)">{{ a.label }}</h4>
                    <p class="ia-muted">{{ purpose[a.product] }}</p>
                  </div>
                  <div class="ia-badges">
                    @if (a.earlyAccess) { <ds-badge status="info" size="sm">Accès anticipé</ds-badge> }
                    <ds-badge [status]="badge(a).status">{{ badge(a).label }}</ds-badge>
                  </div>
                </div>

                @if (a.connection; as c) {
                  <p class="ia-text">
                    @if (c.accountLabel) { Compte {{ c.accountLabel }} · }
                    @if (since(c.lastSyncAt); as s) { dernière synchronisation {{ s }} } @else { pas encore synchronisé }
                  </p>
                  @if (c.status === 'A_RECONNECTER') {
                    <p class="ia-alert" role="status">L’accès a été retiré chez {{ providers[a.provider] }} : reconnectez le compte pour reprendre la synchronisation.</p>
                  } @else if (c.status === 'EN_ERREUR') {
                    <p class="ia-alert" role="status">{{ providers[a.provider] }} ne répond pas depuis plus de 24 h. Atlas réessaie de lui-même.</p>
                  } @else if (c.status === 'INCOMPLETE') {
                    <p class="ia-alert" role="status">Autorisations manquantes : {{ c.missingScopes.join(', ') }}.</p>
                  }
                }
                @if (a.product === 'MAIL' && a.connection && a.connection.status !== 'A_RECONNECTER' && a.connection.status !== 'DECONNECTEE') {
                  <app-mail-settings [connectionId]="a.connection.id"></app-mail-settings>
                }
                @if (a.suspended) {
                  <p class="ia-hint">L’équipe Atlas a suspendu cette application pour un temps : aucune synchronisation ne part.</p>
                } @else if (!a.usable && a.earlyAccess && !a.connection) {
                  <p class="ia-hint">Cette application est en accès anticipé, réservé aux comptes testeurs inscrits par l’équipe Atlas.</p>
                } @else if (!a.usable && a.scope === 'ORG' && !a.connection) {
                  <p class="ia-hint">L’administrateur de l’agence relie cette application pour toute l’agence.</p>
                }

                @if (opening() === key(a)) {
                  <div class="ia-confirm" role="group" [attr.aria-label]="'Relier ' + a.label">
                    <p class="ia-text">{{ access[a.product] }}</p>
                    <div class="ia-actions">
                      <ds-button appWriteAction variant="marine" size="sm" [loading]="busy() === key(a)" [disabled]="busy() === key(a)"
                        (dsClick)="connect(a)">Continuer chez {{ providers[a.provider] }}</ds-button>
                      <ds-button variant="ghost" size="sm" (dsClick)="opening.set(null)">Annuler</ds-button>
                    </div>
                  </div>
                } @else if (closing() === key(a) && a.connection) {
                  <div class="ia-confirm" role="group" [attr.aria-label]="'Déconnecter ' + a.label">
                    <p class="ia-text">Atlas retire son accès chez {{ providers[a.provider] }} et efface les jetons.</p>
                    <ds-radio-group label="Ce qui a été rattaché aux dossiers" [options]="keepOptions" [(ngModel)]="purge"></ds-radio-group>
                    <div class="ia-actions">
                      <ds-button appWriteAction variant="danger" size="sm" [loading]="busy() === key(a)" [disabled]="busy() === key(a)"
                        (dsClick)="disconnect(a)">Déconnecter</ds-button>
                      <ds-button variant="ghost" size="sm" (dsClick)="closing.set(null)">Annuler</ds-button>
                    </div>
                  </div>
                } @else {
                  <div class="ia-actions">
                    @if (action(a); as act) {
                      <ds-button appWriteAction variant="marine" size="sm" prefixIcon="plus" (dsClick)="open(a)">{{ actionLabels[act] }}</ds-button>
                    }
                    @if (a.connection && (a.connection.status === 'CONNECTEE' || a.connection.status === 'EN_ERREUR' || a.connection.status === 'INCOMPLETE')) {
                      <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="refresh" [loading]="busy() === key(a) + ':sync'"
                        (dsClick)="sync(a)">Synchroniser</ds-button>
                    }
                    @if (a.connection && (a.scope === 'USER' || admin)) {
                      <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="startClosing(a)">Déconnecter</ds-button>
                    }
                    @if (a.product === 'CONTACTS' && a.connection && a.connection.status !== 'A_RECONNECTER') {
                      <a class="ia-link" routerLink="/pro/contacts/import" [queryParams]="{ connexion: a.connection.id }">Importer des contacts</a>
                    }
                    @if (a.product === 'CALENDAR' && a.connection) {
                      <a class="ia-link" routerLink="../agenda">Détails de l’agenda</a>
                    }
                  </div>
                }
              </article>
            </ds-card>
          }
        </section>
      }
    } @else {
      <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="heading" width="200px"></ds-skeleton><ds-skeleton [lines]="2"></ds-skeleton></ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ia-group { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ia-group__title { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .ia-item { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ia-head { display: flex; align-items: flex-start; gap: var(--ds-space-3); flex-wrap: wrap; }
    .ia-icon { flex: none; display: inline-flex; align-items: center; justify-content: center; width: 40px; height: 40px;
      border-radius: var(--ds-radius-md); background: var(--ds-marine-hl); color: var(--ds-marine); }
    .ia-title { flex: 1; min-width: 200px; }
    .ia-title h4 { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .ia-badges { display: flex; gap: var(--ds-space-2); flex-wrap: wrap; align-items: center; }
    .ia-muted { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ia-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ia-hint { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ia-alert { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .ia-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .ia-confirm { display: flex; flex-direction: column; gap: var(--ds-space-3); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .ia-link { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-marine); }
    .ia-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ia-error { margin: 0; color: var(--ds-error); }
    :host-context([data-theme='dark']) .ia-icon, :host-context(.dark-theme) .ia-icon,
    :host-context([data-theme='dark']) .ia-title h4, :host-context(.dark-theme) .ia-title h4,
    :host-context([data-theme='dark']) .ia-link, :host-context(.dark-theme) .ia-link { color: var(--ds-marine-light); }
  `],
})
export class IntegrationAppsComponent {
  private readonly api = inject(IntegrationConnectionsApiService);
  private readonly toast = inject(DsToastService);

  /** L'administrateur délie aussi les comptes de l'agence. */
  readonly admin = agencyRoleOf(inject(AuthService)) === 'ADMIN';

  readonly icons = PRODUCT_ICONS;
  readonly purpose = PRODUCT_PURPOSE;
  readonly access = PRODUCT_ACCESS;
  readonly providers = PROVIDER_NAMES;
  readonly actionLabels = ACTION_LABELS;
  readonly badge = appBadge;
  readonly action = primaryAction;
  readonly key = keyOf;
  readonly since = (iso: string | null) => sinceLabel(iso);
  readonly keepOptions: DsRadioOption[] = [
    { value: false, label: 'Les garder', description: 'Ce qui est déjà dans les dossiers y reste.' },
    { value: true, label: 'Les effacer aussi', description: 'Ce que l’application a rattaché aux dossiers est retiré.' },
  ];

  readonly groups = signal<ReturnType<typeof groupApps<IntegrationApp>> | null>(null);
  /** Clé d'une seule application (`calendar-google`) : sa fiche n'affiche qu'elle. */
  readonly only = input<string | null>(null);
  /** Une connexion a changé (déconnectée, synchronisée) : la page relit ses états. */
  readonly changed = output<void>();
  readonly visible = computed(() => {
    const gs = this.groups();
    const k = this.only();
    if (!gs || !k) return gs;
    return gs.map((g) => ({ ...g, apps: g.apps.filter((a) => appKey(a) === k) })).filter((g) => g.apps.length > 0);
  });
  readonly error = signal<string | null>(null);
  readonly opening = signal<string | null>(null);
  readonly closing = signal<string | null>(null);
  readonly busy = signal<string | null>(null);
  purge = false;
  /** Départ vers l'écran de consentement (remplacé dans les tests). */
  redirect = (url: string) => window.location.assign(url);

  constructor() {
    this.load();
  }

  load(): void {
    this.api.catalog().subscribe({
      next: (apps) => this.groups.set(groupApps(apps)),
      error: (err: HttpErrorResponse) => this.error.set(
        String(err?.error?.detail ?? '').includes('FEATURE_DISABLED')
          ? 'Les intégrations sont désactivées pour l’agence.'
          : 'Impossible de charger les applications. Réessayez dans un instant.'),
    });
  }

  open(a: IntegrationApp): void {
    this.closing.set(null);
    this.opening.set(keyOf(a));
  }

  startClosing(a: IntegrationApp): void {
    this.opening.set(null);
    this.purge = false;
    this.closing.set(keyOf(a));
  }

  /** Part chez l'éditeur ; le retour arrive sur cet écran avec `?connexion=`. */
  connect(a: IntegrationApp): void {
    this.busy.set(keyOf(a));
    this.api.connect(a.product, a.provider).subscribe({
      next: ({ authorizationUrl }) => this.redirect(authorizationUrl),
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'La connexion n’a pas pu démarrer.'));
      },
    });
  }

  disconnect(a: IntegrationApp): void {
    const c = a.connection;
    if (!c) return;
    this.busy.set(keyOf(a));
    this.api.disconnect(c.id, this.purge).subscribe({
      next: () => {
        this.busy.set(null);
        this.closing.set(null);
        this.toast.success(`${a.label} est déconnecté.`);
        this.load();
        this.changed.emit();
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'La déconnexion a échoué.'));
      },
    });
  }

  sync(a: IntegrationApp): void {
    const c = a.connection;
    if (!c) return;
    this.busy.set(keyOf(a) + ':sync');
    this.api.sync(c.id).subscribe({
      next: () => {
        this.busy.set(null);
        this.toast.success('Synchronisation demandée.');
        this.load();
        this.changed.emit();
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'La synchronisation n’a pas pu être demandée.'));
      },
    });
  }
}
