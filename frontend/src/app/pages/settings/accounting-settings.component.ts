import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { AuthService } from '../../services/auth.service';
import { agencyRoleOf } from '../../services/agency-role';
import {
  AccountingApiService, AccountingConnection, AccountingMappings, MappingRow, MappingsInput,
} from '../../services/accounting-api.service';
import { CONNECTION_BADGES, NOT_LINKED } from '../../utils/integration-view';

interface Choice { value: number; label: string }

/** Jours avant l'échéance de la clé d'API (EX-CPT-020) ; `null` sans date connue. */
export function daysBefore(date: string | null, today = new Date()): number | null {
  if (!date) return null;
  const [y, m, d] = date.split('-').map(Number);
  const end = Date.UTC(y, m - 1, d);
  const now = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate());
  return Math.round((end - now) / 86_400_000);
}

/**
 * Carte « Logiciel comptable » de l'onglet Agence (SF-25, lot 2.4) : l'administrateur relie Odoo
 * avec une clé d'API (jamais réaffichée), relit sa configuration et fait les correspondances
 * (TVA, journaux, articles) sans lesquelles aucune demande ne se valide. Le manager lit.
 */
@Component({
  selector: 'app-accounting-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    <ds-card [pad]="true" elevation="xs">
      <section class="ac" aria-labelledby="ac-title">
        <header class="ac-head">
          <div>
            <h3 id="ac-title">Logiciel comptable</h3>
            <p class="ac-muted">Atlas prépare les demandes de facture ; le logiciel de l’agence les émet avec leur numéro légal et reçoit les règlements.</p>
          </div>
          @if (connection(); as c) {
            <ds-badge [status]="badge(c).status" size="sm">{{ badge(c).label }}</ds-badge>
          }
        </header>

        @if (loadError()) {
          <p class="ac-error" role="alert">{{ loadError() }}</p>
        } @else if (connection(); as c) {
          @if (c.status === 'DECONNECTEE') {
            @if (admin) {
              <form class="ac-form" (submit)="$event.preventDefault(); connect()">
                <p class="ac-muted">Odoo 17 ou plus récent. Créez dans Odoo un utilisateur dédié à Atlas et une clé d’API (Préférences → Sécurité du compte) ; l’adresse doit être en https.</p>
                @if (c.baseUrl) {
                  <p class="ac-warn">Dernier logiciel relié : {{ c.baseUrl }} · base {{ c.database }}. Si vous en reliez un autre, les factures déjà émises restent dans l’ancien, en lecture seule, et les envois non partis passent dans « À traiter ».</p>
                }
                <label class="ds-field"><span class="ds-field__label">Adresse d’Odoo</span>
                  <input class="ds-field__input" name="baseUrl" type="url" placeholder="https://agence.odoo.com" [(ngModel)]="form.baseUrl" required /></label>
                <label class="ds-field"><span class="ds-field__label">Base de données</span>
                  <input class="ds-field__input" name="database" [(ngModel)]="form.database" required /></label>
                <label class="ds-field"><span class="ds-field__label">Identifiant de l’utilisateur Atlas (Odoo 17 et 18)</span>
                  <input class="ds-field__input" name="login" autocomplete="off" [(ngModel)]="form.login" /></label>
                <label class="ds-field"><span class="ds-field__label">Clé d’API</span>
                  <input class="ds-field__input" name="apiKey" type="password" autocomplete="new-password" [(ngModel)]="form.apiKey" required /></label>
                <label class="ds-field"><span class="ds-field__label">Échéance de la clé</span>
                  <input class="ds-field__input" name="keyExpiresOn" type="date" [(ngModel)]="form.keyExpiresOn" /></label>
                @if (error()) { <p class="ac-error" role="alert">{{ error() }}</p> }
                <div class="ac-actions"><ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Relier le logiciel</ds-button></div>
              </form>
            } @else {
              <p class="ac-muted">Aucun logiciel comptable relié. Seul l’administrateur de l’agence le relie.</p>
            }
          } @else {
            <dl class="ac-facts">
              <div><dt>Société</dt><dd>{{ c.companyName || '—' }}@if (c.companyVat) { · {{ c.companyVat }} }</dd></div>
              <div><dt>Adresse</dt><dd>{{ c.baseUrl }} · base {{ c.database }}</dd></div>
              <div><dt>Version</dt><dd>Odoo {{ c.serverVersion || '?' }}</dd></div>
              <div><dt>Échéance de la clé</dt><dd>
                @if (c.keyExpiresOn) {
                  {{ c.keyExpiresOn | date: 'd MMMM y' : '' : 'fr-FR' }}
                  @if (keyDays() !== null && keyDays()! < 0) { <span class="ac-warn">· échue : les envois attendent une nouvelle clé</span> }
                  @else if (keyDays() !== null && keyDays()! <= 15) { <span class="ac-warn">· dans {{ keyDays() }} jour(s)</span> }
                } @else { non indiquée }
              </dd></div>
              @if (c.lockDate || c.taxLockDate) {
                <div><dt>Périodes clôturées</dt><dd>jusqu’au {{ (c.taxLockDate && (!c.lockDate || c.taxLockDate > c.lockDate) ? c.taxLockDate : c.lockDate) | date: 'd MMMM y' : '' : 'fr-FR' }}</dd></div>
              }
              @if (c.setupReadAt) { <div><dt>Configuration lue</dt><dd>{{ c.setupReadAt | date: 'd MMM y, HH:mm' : '' : 'fr-FR' }}</dd></div> }
            </dl>
            @for (w of c.warnings; track w) { <p class="ac-warn">{{ w }}</p> }
            @if (!c.ready) { <p class="ac-warn">Correspondances incomplètes : aucune demande ne peut être validée tant qu’elles manquent.</p> }

            @if (mappings(); as m) {
              <form class="ac-maps" (submit)="$event.preventDefault(); saveMappings()">
                <h4>Correspondances</h4>
                <p class="ac-muted">Choisissez, pour chaque élément d’Atlas, celui du logiciel. Les comptes CGNC sont indicatifs : faites-les confirmer par votre comptable.</p>
                @for (group of groups; track group.key) {
                  <fieldset class="ac-group">
                    <legend>{{ group.title }}</legend>
                    @for (row of rows(m, group.key); track row.key) {
                      <div class="ac-row">
                        <label class="ds-field ac-grow"><span class="ds-field__label">{{ row.label }}</span>
                          <select class="ds-field__input" [name]="group.key + row.key" [disabled]="!admin" [(ngModel)]="picks[group.key + ':' + row.key]">
                            <option [ngValue]="null">— À choisir —</option>
                            @for (o of choices(m, group.key); track o.value) { <option [ngValue]="o.value">{{ o.label }}</option> }
                          </select></label>
                        <label class="ds-field ac-account"><span class="ds-field__label">Compte CGNC</span>
                          <input class="ds-field__input" [name]="'acc' + group.key + row.key" maxlength="20" [disabled]="!admin"
                            [placeholder]="row.cgncHint || ''" [(ngModel)]="accounts[group.key + ':' + row.key]" /></label>
                      </div>
                      @if (row.remoteId === null && row.proposedRemoteId !== null) { <p class="ac-muted">Proposé par Atlas d’après le logiciel, à confirmer.</p> }
                    }
                  </fieldset>
                }
                @if (mapError()) { <p class="ac-error" role="alert">{{ mapError() }}</p> }
                @if (admin) {
                  <div class="ac-actions"><ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Enregistrer les correspondances</ds-button></div>
                }
              </form>
            }

            @if (admin) {
              <div class="ac-actions">
                <ds-button appWriteAction variant="copper" size="sm" prefixIcon="refresh" [loading]="busy()" (dsClick)="refresh()">Relire la configuration</ds-button>
                @if (confirmDisconnect()) {
                  <span class="ac-muted">Les envois en attente resteront en file jusqu’à une nouvelle connexion. Avec un autre logiciel, les factures déjà émises restent dans l’ancien, en lecture seule.</span>
                  <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="disconnect()">Délier</ds-button>
                  <ds-button variant="ghost" size="sm" (dsClick)="confirmDisconnect.set(false)">Annuler</ds-button>
                } @else {
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirmDisconnect.set(true)">Délier le logiciel</ds-button>
                }
              </div>
              @if (error()) { <p class="ac-error" role="alert">{{ error() }}</p> }
            }
          }
        } @else {
          <ds-skeleton [lines]="3"></ds-skeleton>
        }
      </section>
    </ds-card>
  `,
  styles: [`
    .ac { display: grid; gap: var(--ds-space-3); }
    .ac-head { display: flex; justify-content: space-between; gap: var(--ds-space-3); align-items: start; }
    .ac-head h3 { margin: 0; }
    h4 { margin: 0; }
    .ac-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .ac-warn { margin: 0; color: var(--ds-warning-text, var(--ds-text)); font-size: var(--ds-text-sm); }
    .ac-error { margin: 0; color: var(--ds-error-text, var(--ds-text)); }
    .ac-form, .ac-maps { display: grid; gap: var(--ds-space-2); max-width: 720px; }
    .ac-group { display: grid; gap: var(--ds-space-2); border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-md); padding: var(--ds-space-3); margin: 0; }
    .ac-row { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: flex-end; }
    .ac-grow { flex: 1; min-width: 220px; }
    .ac-account { width: 140px; }
    .ac-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .ac-facts { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-2); margin: 0; }
    .ac-facts dt { color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .ac-facts dd { margin: 0; }
  `],
})
export class AccountingSettingsComponent {
  private readonly api = inject(AccountingApiService);
  private readonly toasts = inject(DsToastService);
  readonly admin = agencyRoleOf(inject(AuthService)) === 'ADMIN';

  readonly connection = signal<AccountingConnection | null>(null);
  readonly mappings = signal<AccountingMappings | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly mapError = signal<string | null>(null);
  readonly busy = signal(false);
  readonly confirmDisconnect = signal(false);
  readonly keyDays = computed(() => daysBefore(this.connection()?.keyExpiresOn ?? null));

  readonly groups = [
    { key: 'taxes' as const, title: 'TVA' },
    { key: 'journals' as const, title: 'Journaux' },
    { key: 'fees' as const, title: 'Articles des honoraires' },
  ];

  form = { baseUrl: '', database: '', login: '', apiKey: '', keyExpiresOn: '' };
  picks: Record<string, number | null> = {};
  accounts: Record<string, string> = {};

  constructor() { this.load(); }

  badge(c: AccountingConnection) {
    return CONNECTION_BADGES[c.status] ?? NOT_LINKED;
  }

  rows(m: AccountingMappings, group: 'taxes' | 'journals' | 'fees'): MappingRow[] {
    return m[group];
  }

  choices(m: AccountingMappings, group: 'taxes' | 'journals' | 'fees'): Choice[] {
    const s = m.setup;
    if (!s) return [];
    if (group === 'taxes') return s.taxes.map((t) => ({ value: t.id, label: `${t.name} (${t.rate} %)` }));
    if (group === 'journals') return s.journals.map((j) => ({ value: j.id, label: `${j.name} (${j.code})` }));
    return s.products.map((p) => ({ value: p.id, label: p.reference ? `${p.name} [${p.reference}]` : p.name }));
  }

  load(): void {
    this.loadError.set(null);
    this.api.connection().subscribe({
      next: (c) => {
        this.connection.set(c);
        if (c.status !== 'DECONNECTEE') this.loadMappings();
      },
      error: (e: HttpErrorResponse) => this.loadError.set(serverMessage(e, 'L’état du logiciel comptable n’a pas pu être lu.')),
    });
  }

  private loadMappings(): void {
    this.api.mappings().subscribe({
      next: (m) => this.applyMappings(m),
      error: (e) => this.mapError.set(serverMessage(e, 'Les correspondances n’ont pas pu être lues.')),
    });
  }

  private applyMappings(m: AccountingMappings): void {
    this.picks = {};
    this.accounts = {};
    for (const g of this.groups) {
      for (const r of m[g.key]) {
        this.picks[`${g.key}:${r.key}`] = r.remoteId ?? r.proposedRemoteId ?? null;
        this.accounts[`${g.key}:${r.key}`] = r.cgncAccount ?? '';
      }
    }
    this.mappings.set(m);
  }

  connect(): void {
    const f = this.form;
    if (!f.baseUrl.trim() || !f.database.trim() || !f.apiKey.trim()) {
      this.error.set('Adresse, base de données et clé d’API sont nécessaires.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.api.connect({
      provider: 'ODOO', baseUrl: f.baseUrl.trim(), database: f.database.trim(), login: f.login.trim() || null,
      apiKey: f.apiKey.trim(), keyExpiresOn: f.keyExpiresOn || null,
    }).subscribe({
      next: (c) => {
        this.busy.set(false);
        this.form = { baseUrl: '', database: '', login: '', apiKey: '', keyExpiresOn: '' };
        this.connection.set(c);
        this.toasts.success('Logiciel comptable relié. Faites maintenant les correspondances.');
        this.loadMappings();
      },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'Le logiciel n’a pas pu être relié.')); },
    });
  }

  saveMappings(): void {
    const m = this.mappings();
    if (!m) return;
    const pick = (g: string, k: string) => this.picks[`${g}:${k}`];
    const acc = (g: string, k: string) => (this.accounts[`${g}:${k}`] ?? '').trim() || null;
    const input: MappingsInput = {
      taxes: m.taxes.filter((r) => pick('taxes', r.key) != null)
        .map((r) => ({ tvaRate: Number(r.key), validFrom: r.validFrom, remoteId: pick('taxes', r.key)!, cgncAccount: acc('taxes', r.key) })),
      journals: m.journals.filter((r) => pick('journals', r.key) != null)
        .map((r) => ({ usage: r.key, remoteId: pick('journals', r.key)!, cgncAccount: acc('journals', r.key) })),
      fees: m.fees.filter((r) => pick('fees', r.key) != null)
        .map((r) => ({ feeKind: r.key, remoteId: pick('fees', r.key)!, cgncAccount: acc('fees', r.key) })),
    };
    this.busy.set(true);
    this.mapError.set(null);
    this.api.saveMappings(input).subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.applyMappings(saved);
        this.toasts.success(saved.missing.length ? 'Correspondances enregistrées ; il en manque encore.' : 'Correspondances enregistrées.');
        this.api.connection().subscribe({ next: (c) => this.connection.set(c), error: () => undefined });
      },
      error: (e) => { this.busy.set(false); this.mapError.set(serverMessage(e, 'Les correspondances n’ont pas pu être enregistrées.')); },
    });
  }

  refresh(): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.refreshSetup().subscribe({
      next: (c) => { this.busy.set(false); this.connection.set(c); this.toasts.success('Configuration relue.'); this.loadMappings(); },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'La configuration n’a pas pu être relue.')); },
    });
  }

  disconnect(): void {
    this.busy.set(true);
    this.api.disconnect().subscribe({
      next: (c) => { this.busy.set(false); this.confirmDisconnect.set(false); this.connection.set(c); this.mappings.set(null); this.toasts.success('Logiciel comptable délié.'); },
      error: (e) => { this.busy.set(false); this.error.set(serverMessage(e, 'Le logiciel n’a pas pu être délié.')); },
    });
  }
}
