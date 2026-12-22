import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsSkeletonComponent,
  DsToastService,
} from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { DeveloperPortalApiService } from '../../services/developer-portal-api.service';
import { FeatureService } from '../../services/feature.service';
import {
  ApiKey,
  ApiKeyStatus,
  ApiUsage,
  WebhookDelivery,
  WebhookStatus,
  WebhookSubscription,
} from '../../models/api-marketplace.models';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { UtilisationApiComponent } from './utilisation-api.component';

/** Événements que le serveur envoie réellement (WebhookService). */
/** Les événements qu'Atlas envoie vraiment (SF-20, lot 3.4). */
export const WEBHOOK_EVENTS: { value: string; label: string }[] = [
  { value: 'dossier.created', label: 'Dossier créé' },
  { value: 'dossier.status_changed', label: 'Statut de dossier changé' },
  { value: 'message.received', label: 'Message reçu' },
  { value: 'appointment.scheduled', label: 'Rendez-vous planifié' },
  { value: 'appointment.updated', label: 'Rendez-vous modifié' },
  { value: 'appointment.cancelled', label: 'Rendez-vous annulé' },
  { value: 'annonce.published', label: 'Annonce publiée' },
];

/** Événements proposés autrefois, qu'Atlas n'a jamais envoyés. */
const NEVER_SENT: Record<string, string> = {
  'dossier.updated': 'Dossier modifié (jamais envoyé)',
  'message.sent': 'Message envoyé (jamais envoyé)',
};

const KEY_STATUS: Record<string, { label: string; status: DsBadgeStatus }> = {
  [ApiKeyStatus.ACTIVE]: { label: 'Active', status: 'success' },
  [ApiKeyStatus.REVOKED]: { label: 'Révoquée', status: 'neutral' },
  [ApiKeyStatus.EXPIRED]: { label: 'Expirée', status: 'warning' },
};
const HOOK_STATUS: Record<string, { label: string; status: DsBadgeStatus }> = {
  [WebhookStatus.ACTIVE]: { label: 'Actif', status: 'success' },
  [WebhookStatus.PAUSED]: { label: 'Suspendu', status: 'warning' },
  [WebhookStatus.DISABLED]: { label: 'Désactivé', status: 'neutral' },
};
const DELIVERY_STATUS: Record<string, string> = {
  SUCCESS: 'Livré', FAILED: 'Échec', PENDING: 'En attente', RETRY: 'Nouvel essai prévu',
};

/** Contrôle avant envoi ; le serveur refuse en plus les adresses du réseau interne. */
export function webhookUrlError(url: string): string | null {
  const v = url.trim();
  if (!v) return 'Obligatoire.';
  try {
    const u = new URL(v);
    return u.protocol === 'https:' && u.hostname ? null : 'Adresse en https:// obligatoire.';
  } catch {
    return 'Adresse en https:// obligatoire.';
  }
}

/**
 * Fichier nommé « acces-api » et non « api-… » : en développement, le proxy de `ng serve` envoie
 * au backend tout chemin qui commence par /api, y compris le morceau JS chargé à la demande.
 *
 * Paramètres → Accès API (administrateur) : clés d'API pour l'API publique de l'agence et
 * webhooks sortants. Une clé n'est montrée qu'une fois, à sa création ; le serveur n'en garde que
 * l'empreinte. Le niveau de quota suit l'offre et n'est pas choisi ici.
 */
@Component({
  selector: 'app-api-access-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective, UtilisationApiComponent],
  template: `
    <ds-card [pad]="true" class="api-block">
      <h2 class="api-title">Utiliser l’API</h2>
      <p class="api-muted">Chaque appel porte la clé dans l’en-tête <code>X-API-Key</code> et ne voit que les données de l’agence.</p>
      <ul class="api-endpoints">
        @if (publicApi()) {
          <li><code>GET /api/public/v1/dossiers</code> — liste paginée des dossiers (<code>?page=0&amp;size=20</code>)</li>
          <li><code>GET /api/public/v1/dossiers/&#123;id&#125;</code> — un dossier</li>
        }
        <li><code>GET /api/public/v1/syndication/mubawab</code> et <code>/avito</code> — flux XML des annonces publiées</li>
      </ul>
    </ds-card>

    <section class="api-block" aria-labelledby="api-keys-title">
      <div class="api-head">
        <h2 id="api-keys-title" class="api-title">Clés d’API</h2>
        @if (!creatingKey()) {
          <ds-button appWriteAction variant="marine" size="sm" (dsClick)="startKey()">Créer une clé</ds-button>
        }
      </div>

      @if (creatingKey()) {
        <ds-card [pad]="true">
          <form class="api-form" (ngSubmit)="createKey()">
            <label class="ds-field">
              <span class="ds-field__label">Nom de la clé</span>
              <input class="ds-field__input" name="keyName" [(ngModel)]="keyName" maxlength="100" autocomplete="off"
                     placeholder="Ex. logiciel comptable" [attr.aria-invalid]="keyError() ? true : null" aria-describedby="key-error" />
            </label>
            <fieldset class="api-scope">
              <legend class="ds-field__label">Ce que la clé peut faire</legend>
              <label><input type="radio" name="keyScope" value="READ" [checked]="!keyWrite()" (change)="keyWrite.set(false)"> Lire seulement</label>
              <label><input type="radio" name="keyScope" value="WRITE" [checked]="keyWrite()" (change)="keyWrite.set(true)"> Lire et créer des leads et des notes</label>
            </fieldset>
            <label class="ds-field">
              <span class="ds-field__label">Requêtes par minute</span>
              <input class="ds-field__input api-number" type="number" inputmode="numeric" name="keyLimit" min="1" [max]="ceiling()"
                     [(ngModel)]="keyLimit" aria-describedby="key-limit-help" />
              <span id="key-limit-help" class="api-muted">Au plus {{ ceiling() }} par minute pour votre offre. Au-delà, les appels sont refusés jusqu’à la minute suivante.</span>
            </label>
            @if (keyError()) { <p id="key-error" class="api-error" role="alert">{{ keyError() }}</p> }
            <div class="api-actions">
              <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Créer la clé</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="creatingKey.set(false)">Annuler</ds-button>
            </div>
          </form>
        </ds-card>
      }

      @if (newKey(); as plain) {
        <ds-card [pad]="true" data-testid="new-key" class="api-new-key" role="status">
          <p><strong>Copiez cette clé maintenant :</strong> elle ne sera plus affichée.</p>
          <code class="api-secret">{{ plain }}</code>
          <div class="api-actions">
            <ds-button variant="copper" size="sm" (dsClick)="copy(plain)">Copier</ds-button>
            <ds-button variant="ghost" size="sm" (dsClick)="newKey.set(null)">J’ai copié la clé</ds-button>
          </div>
        </ds-card>
      }

      @if (loadingKeys()) {
        <ds-skeleton variant="rect" height="72px"></ds-skeleton>
      } @else if (!keys().length) {
        <p class="api-muted">Aucune clé. Créez-en une par outil, pour pouvoir la révoquer seule.</p>
      } @else {
        <ul class="api-list">
          @for (k of keys(); track k.id) {
            <li data-testid="api-key">
              <ds-card [pad]="true">
                <div class="api-row">
                  <div>
                    <strong>{{ k.name }}</strong>
                    <div class="api-muted"><code>{{ k.keyPrefix }}…</code> · créée le {{ k.createdAt | date: 'd MMM y' : '' : 'fr-FR' }}
                      · {{ k.lastUsedAt ? 'dernier appel le ' + (k.lastUsedAt | date: 'd MMM y, HH:mm' : '' : 'fr-FR') : 'jamais utilisée' }}</div>
                    <div class="api-muted" data-testid="api-key-scope">{{ k.canWrite ? 'Lecture et création' : 'Lecture seule' }}
                      @if (k.requestsPerMinute) { · {{ k.requestsPerMinute }} requêtes par minute }</div>
                  </div>
                  <ds-badge [status]="keyStatus(k).status" size="sm">{{ keyStatus(k).label }}</ds-badge>
                </div>
                <div class="api-actions">
                  <ds-button variant="ghost" size="sm" (dsClick)="toggleUsage(k)" [attr.aria-expanded]="usageFor() === k.id">Utilisation</ds-button>
                  @if (k.status === 'ACTIVE' && revoking() !== k.id) {
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="startEdit(k)" [attr.aria-expanded]="editing() === k.id">Modifier</ds-button>
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="revoking.set(k.id)">Révoquer</ds-button>
                  }
                </div>
                @if (editing() === k.id) {
                  <form class="api-form api-edit" (ngSubmit)="saveEdit(k)" [attr.aria-label]="'Modifier la clé ' + k.name">
                    <fieldset class="api-scope">
                      <legend class="ds-field__label">Ce que la clé peut faire</legend>
                      <label><input type="radio" name="editScope" value="READ" [checked]="!editWrite()" (change)="editWrite.set(false)"> Lire seulement</label>
                      <label><input type="radio" name="editScope" value="WRITE" [checked]="editWrite()" (change)="editWrite.set(true)"> Lire et créer des leads et des notes</label>
                    </fieldset>
                    <label class="ds-field">
                      <span class="ds-field__label">Requêtes par minute</span>
                      <input class="ds-field__input api-number" type="number" inputmode="numeric" name="editLimit" min="1" [max]="ceiling()"
                             [(ngModel)]="editLimit" [attr.aria-describedby]="'edit-help-' + k.id" />
                      <span [id]="'edit-help-' + k.id" class="api-muted">Au plus {{ ceiling() }} par minute pour votre offre.</span>
                    </label>
                    @if (editError()) { <p class="api-error" role="alert">{{ editError() }}</p> }
                    <div class="api-actions">
                      <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Enregistrer</ds-button>
                      <ds-button variant="ghost" size="sm" (dsClick)="editing.set(null)">Annuler</ds-button>
                    </div>
                  </form>
                }
                @if (revoking() === k.id) {
                  <div class="api-confirm" role="group" aria-label="Confirmer la révocation">
                    <p>Les outils qui l’utilisent perdront l’accès immédiatement. Une clé révoquée ne se réactive pas.</p>
                    <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="revoke(k)">Révoquer définitivement</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="revoking.set(null)">Annuler</ds-button>
                  </div>
                }
                @if (usageFor() === k.id) {
                  <p class="api-muted" role="status">
                    @if (usage(); as u) {
                      30 derniers jours : {{ u.requests }} appel{{ u.requests > 1 ? 's' : '' }}, {{ u.errors }} en erreur.
                    } @else { Chargement… }
                  </p>
                }
              </ds-card>
            </li>
          }
        </ul>
      }
    </section>

    <app-utilisation-api class="api-block"></app-utilisation-api>

    @if (publicApi()) {
    <section class="api-block" aria-labelledby="api-hooks-title">
      <div class="api-head">
        <h2 id="api-hooks-title" class="api-title">Webhooks</h2>
        @if (!creatingHook()) {
          <ds-button appWriteAction variant="marine" size="sm" (dsClick)="startHook()">Ajouter un webhook</ds-button>
        }
      </div>
      <p class="api-muted">Atlas envoie un POST signé (en-tête de signature, secret propre à chaque webhook) à votre adresse quand l’événement se produit. Les adresses du réseau interne sont refusées.</p>

      @if (creatingHook()) {
        <ds-card [pad]="true">
          <form class="api-form" (ngSubmit)="createHook()">
            <label class="ds-field">
              <span class="ds-field__label">Nom</span>
              <input class="ds-field__input" name="hookName" [(ngModel)]="hookName" maxlength="100" autocomplete="off" />
            </label>
            <label class="ds-field">
              <span class="ds-field__label">Adresse (https)</span>
              <input class="ds-field__input" name="hookUrl" type="url" [(ngModel)]="hookUrl" autocomplete="off" inputmode="url"
                     placeholder="https://…" [attr.aria-invalid]="hookError() ? true : null" aria-describedby="hook-error" />
            </label>
            <label class="ds-field">
              <span class="ds-field__label">Événement</span>
              <select class="ds-field__input" name="hookEvent" [(ngModel)]="hookEvent">
                @for (e of events; track e.value) { <option [value]="e.value">{{ e.label }}</option> }
              </select>
            </label>
            @if (hookError()) { <p id="hook-error" class="api-error" role="alert">{{ hookError() }}</p> }
            <div class="api-actions">
              <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">Enregistrer le webhook</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="creatingHook.set(false)">Annuler</ds-button>
            </div>
          </form>
        </ds-card>
      }

      @if (!loadingHooks() && !hooks().length) {
        <p class="api-muted">Aucun webhook.</p>
      }
      <ul class="api-list">
        @for (h of hooks(); track h.id) {
          <li data-testid="webhook">
            <ds-card [pad]="true">
              <div class="api-row">
                <div>
                  <strong>{{ h.name }}</strong> · {{ eventLabel(h.eventType) }}
                  <div class="api-muted"><code class="api-url">{{ h.url }}</code></div>
                  <div class="api-muted">{{ h.successCount }} envoi{{ h.successCount > 1 ? 's' : '' }} réussi{{ h.successCount > 1 ? 's' : '' }}, {{ h.failureCount }} échec{{ h.failureCount > 1 ? 's' : '' }} depuis le dernier envoi réussi</div>
                  @if (h.createdVia === 'API') {
                    <div class="api-muted" data-testid="webhook-via-api">Créé par un outil avec sa clé d'API</div>
                  }
                  @if (h.status === 'PAUSED' && (h.consecutiveFailures ?? 0) >= 50) {
                    <div class="api-muted" data-testid="webhook-paused-reason">Mis en pause après {{ h.consecutiveFailures }} échecs à la suite : vérifiez l'adresse, puis réactivez-le.</div>
                  }
                </div>
                <ds-badge [status]="hookStatus(h).status" size="sm">{{ hookStatus(h).label }}</ds-badge>
              </div>
              <div class="api-actions">
                <ds-button variant="ghost" size="sm" (dsClick)="toggleDeliveries(h)" [attr.aria-expanded]="openHook() === h.id">Voir les envois</ds-button>
                <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="setStatus(h, h.status === 'ACTIVE' ? 'PAUSED' : 'ACTIVE')">{{ h.status === 'ACTIVE' ? 'Suspendre' : 'Réactiver' }}</ds-button>
                @if (deleting() !== h.id) {
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="deleting.set(h.id)">Supprimer</ds-button>
                }
              </div>
              @if (deleting() === h.id) {
                <div class="api-confirm" role="group" aria-label="Confirmer la suppression">
                  <p>Plus aucun envoi vers cette adresse ; l’historique des envois est supprimé avec.</p>
                  <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="remove(h)">Supprimer le webhook</ds-button>
                  <ds-button variant="ghost" size="sm" (dsClick)="deleting.set(null)">Annuler</ds-button>
                </div>
              }
              @if (openHook() === h.id) {
                <div data-testid="deliveries">
                  @if (secret()) {
                    <p class="api-muted">Secret de signature : <code class="api-secret">{{ secret() }}</code></p>
                  }
                  @if (!deliveries().length) {
                    <p class="api-muted">Aucun envoi pour l’instant.</p>
                  } @else {
                    <table class="api-table">
                      <caption class="sr-only">Derniers envois du webhook {{ h.name }}</caption>
                      <thead><tr><th scope="col">Date</th><th scope="col">Événement</th><th scope="col">Résultat</th><th scope="col">Réponse</th></tr></thead>
                      <tbody>
                        @for (d of deliveries(); track d.id) {
                          <tr>
                            <td>{{ d.lastAttemptAt ? (d.lastAttemptAt | date: 'd MMM, HH:mm' : '' : 'fr-FR') : '—' }}</td>
                            <td>{{ eventLabel(d.eventType) }}</td>
                            <td>{{ deliveryLabel(d.status) }} · {{ d.attemptCount }} tentative{{ d.attemptCount > 1 ? 's' : '' }}</td>
                            <td>{{ d.responseStatusCode ?? '—' }}</td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  }
                </div>
              }
            </ds-card>
          </li>
        }
      </ul>
    </section>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .api-block { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .api-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3); }
    .api-title { margin: 0; font-size: var(--ds-text-lg); }
    .api-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .api-endpoints { margin: 0; padding-left: var(--ds-space-5); display: grid; gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .api-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3); }
    .api-row { display: flex; justify-content: space-between; align-items: flex-start; gap: var(--ds-space-3); }
    .api-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .api-form { display: grid; gap: var(--ds-space-3); max-width: 560px; }
    .api-edit { margin-top: var(--ds-space-3); }
    .api-scope { border: 0; margin: 0; padding: 0; display: grid; gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .api-number { max-width: 140px; }
    .api-error { margin: 0; color: var(--ds-error); font-size: var(--ds-text-sm); }
    .api-confirm { margin-top: var(--ds-space-3); display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .api-confirm p { margin: 0; flex-basis: 100%; font-size: var(--ds-text-sm); }
    .api-secret, .api-url { word-break: break-all; }
    .api-new-key p { margin: 0 0 var(--ds-space-2); }
    .api-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); margin-top: var(--ds-space-2); }
    .api-table th, .api-table td { text-align: left; padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  `],
})
export class ApiAccessSettingsComponent {
  private readonly api = inject(DeveloperPortalApiService);
  private readonly toasts = inject(DsToastService);
  private readonly features = inject(FeatureService);

  /** Lecture des dossiers et webhooks : module API publique, coupé par défaut au lancement. */
  readonly publicApi = computed(() => this.features.isEnabled('addon.public_api'));
  private hooksRequested = false;

  readonly events = WEBHOOK_EVENTS;
  readonly keys = signal<ApiKey[]>([]);
  readonly hooks = signal<WebhookSubscription[]>([]);
  readonly loadingKeys = signal(true);
  readonly loadingHooks = signal(true);
  readonly busy = signal(false);

  readonly creatingKey = signal(false);
  readonly keyError = signal<string | null>(null);
  readonly newKey = signal<string | null>(null);
  readonly revoking = signal<number | null>(null);
  readonly usageFor = signal<number | null>(null);
  readonly usage = signal<{ requests: number; errors: number } | null>(null);
  keyName = '';
  keyLimit: number | null = null;
  readonly keyWrite = signal(false);
  /** Plus haute limite par minute d'une clé de l'agence (60, 600 au palier Réseau). */
  readonly ceiling = signal(60);
  readonly editing = signal<number | null>(null);
  readonly editWrite = signal(false);
  readonly editError = signal<string | null>(null);
  editLimit: number | null = null;

  readonly creatingHook = signal(false);
  readonly hookError = signal<string | null>(null);
  readonly deleting = signal<number | null>(null);
  readonly openHook = signal<number | null>(null);
  readonly deliveries = signal<WebhookDelivery[]>([]);
  readonly secret = signal<string | null>(null);
  hookName = '';
  hookUrl = '';
  hookEvent = WEBHOOK_EVENTS[0].value;

  constructor() {
    // Les clés servent aussi aux flux Mubawab et Avito : elles restent visibles sans le module.
    this.loadKeys();
    this.api.getKeyLimits().subscribe({ next: (l) => this.ceiling.set(l.ceiling), error: () => undefined });
    effect(() => {
      if (this.publicApi() && !this.hooksRequested) {
        this.hooksRequested = true;
        untracked(() => this.loadHooks());
      }
    });
  }

  keyStatus(k: ApiKey) { return KEY_STATUS[k.status] ?? { label: k.status, status: 'neutral' as DsBadgeStatus }; }
  hookStatus(h: WebhookSubscription) { return HOOK_STATUS[h.status] ?? { label: h.status, status: 'neutral' as DsBadgeStatus }; }
  eventLabel(e: string): string { return WEBHOOK_EVENTS.find((x) => x.value === e)?.label ?? NEVER_SENT[e] ?? e; }
  deliveryLabel(s: string): string { return DELIVERY_STATUS[s] ?? s; }

  private loadKeys(): void {
    this.api.listApiKeys().subscribe({
      next: (k) => { this.keys.set(k); this.loadingKeys.set(false); },
      error: () => this.loadingKeys.set(false),
    });
  }

  private loadHooks(): void {
    this.api.listWebhooks().subscribe({
      next: (h) => { this.hooks.set(h); this.loadingHooks.set(false); },
      error: () => this.loadingHooks.set(false),
    });
  }

  startKey(): void {
    this.keyName = '';
    this.keyLimit = this.ceiling();
    this.keyWrite.set(false);
    this.keyError.set(null);
    this.creatingKey.set(true);
  }

  createKey(): void {
    const name = this.keyName.trim();
    if (!name) { this.keyError.set('Donnez un nom à la clé (l’outil qui l’utilisera).'); return; }
    const limitError = this.limitError(this.keyLimit);
    if (limitError) { this.keyError.set(limitError); return; }
    this.busy.set(true);
    this.api.createApiKey({
      name,
      scopes: this.keyWrite() ? 'READ,WRITE' : 'READ',
      requestsPerMinute: this.keyLimit ?? null,
    }).subscribe({
      next: (k) => {
        this.busy.set(false);
        this.creatingKey.set(false);
        this.newKey.set(k.plainTextKey ?? null);
        this.loadKeys();
      },
      error: (err) => { this.busy.set(false); this.keyError.set(serverMessage(err, 'La clé n’a pas pu être créée.')); },
    });
  }

  startEdit(k: ApiKey): void {
    this.revoking.set(null);
    this.editWrite.set(!!k.canWrite);
    this.editLimit = k.requestsPerMinute ? Math.min(k.requestsPerMinute, this.ceiling()) : this.ceiling();
    this.editError.set(null);
    this.editing.set(k.id);
  }

  saveEdit(k: ApiKey): void {
    const limitError = this.limitError(this.editLimit);
    if (limitError) { this.editError.set(limitError); return; }
    this.busy.set(true);
    this.api.updateApiKey(k.id, {
      scopes: this.editWrite() ? 'READ,WRITE' : 'READ',
      requestsPerMinute: this.editLimit ?? null,
    }).subscribe({
      next: () => { this.busy.set(false); this.editing.set(null); this.toasts.success('Clé modifiée'); this.loadKeys(); },
      error: (err) => { this.busy.set(false); this.editError.set(serverMessage(err, 'La clé n’a pas pu être modifiée.')); },
    });
  }

  /** Vide = le plafond ; sinon un nombre entier entre 1 et le plafond. */
  private limitError(value: number | null): string | null {
    if (value === null || value === undefined || (value as unknown) === '') return null;
    const max = this.ceiling();
    return Number.isInteger(value) && value >= 1 && value <= max
      ? null
      : `Choisissez une limite entre 1 et ${max} requêtes par minute.`;
  }

  copy(value: string): void {
    navigator.clipboard?.writeText(value).then(
      () => this.toasts.success('Copié'),
      () => this.toasts.error('Copie impossible : sélectionnez le texte.'),
    );
  }

  revoke(k: ApiKey): void {
    this.busy.set(true);
    this.api.revokeApiKey(k.id).subscribe({
      next: () => { this.busy.set(false); this.revoking.set(null); this.toasts.success('Clé révoquée'); this.loadKeys(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Révocation impossible.')); },
    });
  }

  toggleUsage(k: ApiKey): void {
    if (this.usageFor() === k.id) { this.usageFor.set(null); return; }
    this.usageFor.set(k.id);
    this.usage.set(null);
    this.api.getApiKeyUsage(k.id, 30).subscribe({
      next: (rows: ApiUsage[]) => this.usage.set({
        requests: rows.reduce((n, r) => n + (r.requestCount ?? 0), 0),
        errors: rows.reduce((n, r) => n + (r.errorCount ?? 0), 0),
      }),
      error: () => this.usage.set({ requests: 0, errors: 0 }),
    });
  }

  startHook(): void {
    this.hookName = '';
    this.hookUrl = '';
    this.hookEvent = WEBHOOK_EVENTS[0].value;
    this.hookError.set(null);
    this.creatingHook.set(true);
  }

  createHook(): void {
    const name = this.hookName.trim();
    const url = this.hookUrl.trim();
    const error = !name ? 'Donnez un nom au webhook.' : webhookUrlError(url);
    if (error) { this.hookError.set(error); return; }
    this.hookError.set(null);
    this.busy.set(true);
    this.api.createWebhook({ name, url, eventType: this.hookEvent }).subscribe({
      next: () => { this.busy.set(false); this.creatingHook.set(false); this.toasts.success('Webhook enregistré'); this.loadHooks(); },
      error: (err) => { this.busy.set(false); this.hookError.set(serverMessage(err, 'Le webhook n’a pas pu être enregistré.')); },
    });
  }

  setStatus(h: WebhookSubscription, status: 'ACTIVE' | 'PAUSED'): void {
    this.api.updateWebhookStatus(h.id, status as WebhookStatus).subscribe({
      next: () => { this.toasts.success(status === 'ACTIVE' ? 'Webhook réactivé' : 'Webhook suspendu'); this.loadHooks(); },
      error: (err) => this.toasts.error(serverMessage(err, 'Changement impossible.')),
    });
  }

  remove(h: WebhookSubscription): void {
    this.busy.set(true);
    this.api.deleteWebhook(h.id).subscribe({
      next: () => { this.busy.set(false); this.deleting.set(null); this.toasts.success('Webhook supprimé'); this.loadHooks(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Suppression impossible.')); },
    });
  }

  toggleDeliveries(h: WebhookSubscription): void {
    if (this.openHook() === h.id) { this.openHook.set(null); return; }
    this.openHook.set(h.id);
    this.deliveries.set([]);
    this.secret.set(null);
    this.api.getWebhook(h.id).subscribe({ next: (full) => this.secret.set(full.secret ?? null) });
    this.api.getWebhookDeliveries(h.id).subscribe({ next: (page) => this.deliveries.set(page.content ?? []) });
  }
}
