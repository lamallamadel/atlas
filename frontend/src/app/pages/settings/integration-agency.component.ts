import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsSwitchComponent, DsToastService,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { FeatureService } from '../../services/feature.service';
import { AccountingSettingsComponent } from './accounting-settings.component';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { AuthService } from '../../services/auth.service';
import { AGENCY_ROLE_LABELS, AgencyRole, agencyRoleOf } from '../../services/agency-role';
import {
  IntegrationConnectionsApiService,
  IntegrationMembers,
  IntegrationSetting,
} from '../../services/integration-connections-api.service';
import { CONNECTION_BADGES, appLabel, groupApps } from '../../utils/integration-view';

const keyOf = (s: { product: string; provider: string }) => `${s.product}-${s.provider}`;

/**
 * Onglet « Agence » de Paramètres → Intégrations (SF-15, EX-INT-012 et 013) : l'administrateur
 * autorise ou interdit chaque application pour les membres ; le manager lit. Le tableau des
 * membres montre quelles applications sont reliées et leur état, jamais le compte ni le contenu.
 */
@Component({
  selector: 'app-integration-agency',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [AccountingSettingsComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsSwitchComponent, WriteActionDirective],
  template: `
    @if (error()) {
      <ds-card [pad]="true" elevation="xs"><p class="ig-error" role="alert">{{ error() }}</p></ds-card>
    } @else if (settings(); as list) {
      <ds-card [pad]="true" elevation="xs">
        <section class="ig-section" aria-labelledby="ig-allowed">
          <div>
            <h3 id="ig-allowed">Applications autorisées pour les membres</h3>
            <p class="ig-muted">
              @if (admin) { Interdire une application ferme les connexions ouvertes et prévient les membres concernés. }
              @else { Seul l’administrateur de l’agence change ces réglages. }
            </p>
          </div>
          @if (list.length === 0) {
            <p class="ig-muted">Aucune application n’est proposée par Atlas pour l’instant.</p>
          }
          @for (g of grouped(); track g.group.key) {
            <div class="ig-group">
              <h4 class="ig-group__title">{{ g.group.label }}</h4>
              <ul class="ig-rows">
                @for (s of g.apps; track key(s) + ':' + version()) {
                  <li class="ig-row">
                    <div class="ig-row__main">
                      <span class="ig-row__name">{{ s.label }}</span>
                      <span class="ig-muted">
                        {{ s.activeConnections }} connexion{{ s.activeConnections > 1 ? 's' : '' }} ouverte{{ s.activeConnections > 1 ? 's' : '' }}
                        @if (s.scope === 'ORG') { · relié pour toute l’agence }
                      </span>
                    </div>
                    @if (s.suspended) { <ds-badge status="neutral" size="sm">Momentanément indisponible</ds-badge> }
                    @if (s.earlyAccess) { <ds-badge status="info" size="sm">Accès anticipé</ds-badge> }
                    <ds-switch appWriteAction [checked]="s.allowed && confirming()?.key !== key(s)" [disabled]="!admin || busy() === key(s)"
                      [ariaLabel]="s.label + ' autorisée pour les membres'" label="Autorisée"
                      (checkedChange)="toggle(s, $event)"></ds-switch>
                  </li>
                  @if (confirming()?.key === key(s)) {
                    <li class="ig-confirm" role="group" [attr.aria-label]="'Interdire ' + s.label">
                      <p class="ig-text">{{ confirming()!.affected }} connexion{{ confirming()!.affected > 1 ? 's' : '' }} à {{ s.label }}
                        {{ confirming()!.affected > 1 ? 'seront fermées' : 'sera fermée' }}, et les membres concernés seront prévenus.</p>
                      <div class="ig-actions">
                        <ds-button appWriteAction variant="danger" size="sm" [loading]="busy() === key(s)" (dsClick)="forbid(s)">Interdire</ds-button>
                        <ds-button variant="ghost" size="sm" (dsClick)="cancel()">Annuler</ds-button>
                      </div>
                    </li>
                  }
                }
              </ul>
            </div>
          }
        </section>
      </ds-card>

      @if (accountingVisible) {
        <app-accounting-settings></app-accounting-settings>
      }

      @if (members(); as m) {
        <ds-card [pad]="true" elevation="xs">
          <section class="ig-section" aria-labelledby="ig-members">
            <div>
              <h3 id="ig-members">Connexions des membres</h3>
              <p class="ig-muted">L’état de chaque connexion, sans le compte relié ni ce qui est synchronisé.</p>
            </div>
            @if (!m.directoryComplete) {
              <p class="ig-muted">L’annuaire de l’équipe est incomplet : certains noms peuvent manquer.</p>
            }
            @if (m.agency.length > 0) {
              <div class="ig-group">
                <h4 class="ig-group__title">Comptes de l’agence</h4>
                <ul class="ig-chips">
                  @for (c of m.agency; track c.id) {
                    <li>{{ label(c.product, c.provider) }} <ds-badge size="sm" [status]="badges[c.status].status">{{ badges[c.status].label }}</ds-badge></li>
                  }
                </ul>
              </div>
            }
            <table class="ig-table">
              <caption class="sr-only">Applications reliées par membre</caption>
              <thead><tr><th scope="col">Membre</th><th scope="col">Rôle</th><th scope="col">Applications reliées</th></tr></thead>
              <tbody>
                @for (row of m.members; track row.userId) {
                  <tr>
                    <th scope="row">{{ row.name || 'Membre inconnu de l’annuaire' }}@if (!row.enabled) { <span class="ig-muted"> (désactivé)</span> }</th>
                    <td>{{ roleLabel(row.role) }}</td>
                    <td>
                      @if (row.connections.length === 0) { <span class="ig-muted">Aucune</span> }
                      @else {
                        <ul class="ig-chips">
                          @for (c of row.connections; track c.id) {
                            <li>{{ label(c.product, c.provider) }} <ds-badge size="sm" [status]="badges[c.status].status">{{ badges[c.status].label }}</ds-badge></li>
                          }
                        </ul>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        </ds-card>
      }
    } @else {
      <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="heading" width="200px"></ds-skeleton><ds-skeleton [lines]="3"></ds-skeleton></ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ig-section { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ig-section h3 { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .ig-group { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .ig-group__title { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .ig-rows { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
    .ig-row { display: flex; align-items: center; gap: var(--ds-space-3); flex-wrap: wrap; padding: var(--ds-space-2) 0; border-bottom: 1px solid var(--ds-divider); }
    .ig-row__main { flex: 1; min-width: 180px; display: flex; flex-direction: column; }
    .ig-row__name { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .ig-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ig-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ig-confirm { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-3); margin: var(--ds-space-2) 0; border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .ig-actions { display: flex; gap: var(--ds-space-2); flex-wrap: wrap; }
    .ig-chips { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ig-chips li { display: inline-flex; align-items: center; gap: var(--ds-space-1); }
    .ig-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .ig-table th, .ig-table td { text-align: left; vertical-align: top; padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); }
    .ig-table thead th { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .ig-table tbody th { font-weight: 600; }
    .ig-error { margin: 0; color: var(--ds-error); }
    :host-context([data-theme='dark']) .ig-section h3, :host-context(.dark-theme) .ig-section h3 { color: var(--ds-marine-light); }
    @media (max-width: 600px) { .ig-table thead { display: none; } .ig-table tr, .ig-table th, .ig-table td { display: block; } .ig-table td { border-bottom: none; padding-top: 0; } }
  `],
})
export class IntegrationAgencyComponent {
  private readonly api = inject(IntegrationConnectionsApiService);
  private readonly toast = inject(DsToastService);

  readonly admin = agencyRoleOf(inject(AuthService)) === 'ADMIN';
  /** Logiciel comptable (SF-25) : module des intégrations actif. */
  readonly accountingVisible = inject(FeatureService).isEnabled('addon.integrations');
  readonly badges = CONNECTION_BADGES;
  readonly label = appLabel;
  readonly key = keyOf;

  readonly settings = signal<IntegrationSetting[] | null>(null);
  readonly members = signal<IntegrationMembers | null>(null);
  readonly grouped = computed(() => groupApps(this.settings() ?? []));
  readonly error = signal<string | null>(null);
  readonly busy = signal<string | null>(null);
  readonly confirming = signal<{ key: string; affected: number } | null>(null);
  /** Change à chaque refus : les interrupteurs sont redessinés à leur valeur enregistrée. */
  readonly version = signal(0);

  constructor() {
    this.load();
  }

  load(): void {
    forkJoin({ settings: this.api.settings(), members: this.api.members() }).subscribe({
      next: ({ settings, members }) => {
        this.settings.set(settings);
        this.members.set(members);
      },
      error: (err: HttpErrorResponse) => this.error.set(
        String(err?.error?.detail ?? '').includes('FEATURE_DISABLED')
          ? 'Les intégrations sont désactivées pour l’agence.'
          : 'Impossible de charger les réglages des intégrations. Réessayez dans un instant.'),
    });
  }

  roleLabel(role: string | null): string {
    return role && role in AGENCY_ROLE_LABELS ? AGENCY_ROLE_LABELS[role as AgencyRole] : '—';
  }

  toggle(s: IntegrationSetting, allowed: boolean): void {
    this.confirming.set(null);
    this.save(s, allowed, false);
  }

  forbid(s: IntegrationSetting): void {
    this.save(s, false, true);
  }

  /** Annuler l'interdiction : l'interrupteur revient à « autorisée ». */
  cancel(): void {
    this.confirming.set(null);
  }

  private save(s: IntegrationSetting, allowed: boolean, confirm: boolean): void {
    this.busy.set(keyOf(s));
    this.api.setAllowed(s.product, s.provider, allowed, confirm).subscribe({
      next: ({ closed }) => {
        this.busy.set(null);
        this.confirming.set(null);
        this.toast.success(allowed
          ? `${s.label} est autorisée pour les membres.`
          : `${s.label} est interdite${closed > 0 ? ` ; ${closed} connexion${closed > 1 ? 's' : ''} fermée${closed > 1 ? 's' : ''}` : ''}.`);
        this.load();
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(null);
        if (err.status === 409 && err.error?.code === 'CONFIRMATION_REQUIRED') {
          this.confirming.set({ key: keyOf(s), affected: Number(err.error.affected) || 0 });
          return;
        }
        this.version.update((v) => v + 1);
        this.toast.error(serverMessage(err, 'Le réglage n’a pas été enregistré.'));
      },
    });
  }
}
