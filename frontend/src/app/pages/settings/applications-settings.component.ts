import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { environment } from '../../../environments/environment';
import {
  OAuthAppRequest,
  OAuthAppView,
  OAuthMemberPolicy,
  OAuthAppsApiService,
  OAuthGrantView,
  OAuthScopeView,
  isFeatureDisabled,
} from '../../services/oauth-apps-api.service';
import { TeamApiService } from '../../services/team-api.service';

/** Contrôle avant envoi, le même que le serveur : https exact, http seulement vers localhost. */
export function redirectUriError(uri: string): string | null {
  const v = uri.trim();
  try {
    const u = new URL(v);
    if (v.includes('*') || u.hash || v.includes('#')) return `${v} : pas de joker ni de fragment (#).`;
    if (u.username || u.password) return `${v} : pas d'identifiant dans l'adresse.`;
    const local = ['localhost', '127.0.0.1', '[::1]'].includes(u.hostname);
    if (u.protocol === 'https:' || (u.protocol === 'http:' && local)) return null;
    return `${v} : adresse en https:// (http seulement vers localhost).`;
  } catch {
    return `${v || '(vide)'} : adresse illisible.`;
  }
}

/** Une adresse par ligne, sans lignes vides ni doublons. */
export function parseRedirectUris(text: string): string[] {
  return [...new Set(text.split(/\r?\n/).map((l) => l.trim()).filter(Boolean))];
}

/**
 * Paramètres → Plateforme → Applications (SF-28, administrateur) : les applications privées de
 * l'agence. Atlas crée pour chacune un client chez le serveur de connexion ; le secret n'est
 * montré qu'une fois. Liste aussi les autorisations données par les membres et par l'agence.
 */
@Component({
  selector: 'app-applications-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    @if (disabled()) {
      <ds-card [pad]="true"><p class="ap-muted" role="status">L’API publique est coupée pour votre agence : les applications ne sont pas disponibles.</p></ds-card>
    } @else {
    <ds-card [pad]="true" class="ap-block">
      <h2 class="ap-title">Comment une application se connecte</h2>
      <p class="ap-muted">Une application agit soit au nom du membre qui l’autorise (il se connecte et accepte ce qu’elle demande), soit pour l’agence entière, sans membre (mode serveur à serveur).
        Elle appelle ensuite l’API publique avec le jeton reçu, dans l’en-tête <code>Authorization: Bearer</code>.</p>
      <dl class="ap-endpoints">
        <dt>Adresse d’autorisation</dt><dd><code>{{ issuer }}/protocol/openid-connect/auth</code> (PKCE S256 obligatoire)</dd>
        <dt>Adresse des jetons</dt><dd><code>{{ issuer }}/protocol/openid-connect/token</code></dd>
      </dl>
      <p class="ap-muted">Le pas à pas pour vos développeurs est dans la <a href="/biz/api#ad-applications" target="_blank" rel="noopener">documentation de l’API</a>.</p>
    </ds-card>

    <ds-card [pad]="true" class="ap-block">
      <fieldset class="ap-policy">
        <legend class="ap-title">Ce que les membres peuvent autoriser</legend>
        <label><input type="radio" name="memberPolicy" value="ALLOWED_ONLY" [checked]="policy() === 'ALLOWED_ONLY'" [disabled]="busy()" (change)="setPolicy('ALLOWED_ONLY')" />
          Seulement les applications que je permets (conseillé)</label>
        <label><input type="radio" name="memberPolicy" value="NONE" [checked]="policy() === 'NONE'" [disabled]="busy()" (change)="setPolicy('NONE')" />
          Aucune : seul un administrateur autorise une application en son nom</label>
      </fieldset>
      <p class="ap-muted">Un membre qui veut une application non permise ne peut pas s’en servir : vous recevez sa demande. Retirer la permission suspend les accès déjà donnés, sans les effacer.</p>
    </ds-card>

    <section class="ap-block" aria-labelledby="ap-apps-title">
      <div class="ap-head">
        <h2 id="ap-apps-title" class="ap-title">Applications de l’agence</h2>
        @if (!form()) {
          <ds-button appWriteAction variant="marine" size="sm" (dsClick)="startCreate()">Créer une application</ds-button>
        }
      </div>

      @if (form(); as f) {
        <ds-card [pad]="true">
          <form class="ap-form" (ngSubmit)="save()" [attr.aria-label]="f.id ? 'Modifier l’application' : 'Créer une application'">
            <label class="ds-field">
              <span class="ds-field__label">Nom</span>
              <input class="ds-field__input" name="appName" [(ngModel)]="name" maxlength="100" autocomplete="off" placeholder="Ex. notre CRM" />
            </label>
            <label class="ds-field">
              <span class="ds-field__label">Description (montrée aux membres sur l’écran d’accord)</span>
              <input class="ds-field__input" name="appDescription" [(ngModel)]="description" maxlength="500" autocomplete="off" />
            </label>
            <label class="ds-field">
              <span class="ds-field__label">Adresses de retour, une par ligne</span>
              <textarea class="ds-field__input" name="appRedirects" rows="3" [(ngModel)]="redirects" aria-describedby="ap-redirect-help"
                        placeholder="https://mon-outil.example.com/retour"></textarea>
              <span id="ap-redirect-help" class="ap-muted">Adresse exacte où l’application reçoit l’accord : https, sans joker ; http seulement vers localhost.</span>
            </label>
            <fieldset class="ap-scopes">
              <legend class="ds-field__label">Ce que l’application peut demander</legend>
              @for (s of scopes(); track s.value) {
                <label><input type="checkbox" [name]="'scope-' + s.value" [checked]="chosen().has(s.value)" (change)="toggleScope(s.value)" />
                  {{ s.label }} <code>{{ s.value }}</code></label>
              }
            </fieldset>
            <label class="ap-check"><input type="checkbox" name="membersAllowed" [checked]="membersAllowed()" (change)="membersAllowed.set(!membersAllowed())" />
              Les membres de l’agence peuvent l’autoriser à agir en leur nom</label>
            @if (!f.id) {
              <fieldset class="ap-scopes">
                <legend class="ds-field__label">Accès pour l’agence entière, sans membre (serveur à serveur)</legend>
                @for (s of dataScopes(); track s.value) {
                  <label><input type="checkbox" [name]="'agency-' + s.value" [checked]="agencyChosen().has(s.value)" (change)="toggleAgencyScope(s.value)" />
                    {{ s.label }}</label>
                }
                <span class="ap-muted">Rien de coché : l’application n’agit qu’au nom des membres qui l’autorisent.</span>
              </fieldset>
            }
            @if (formError()) { <p class="ap-error" role="alert">{{ formError() }}</p> }
            <div class="ap-actions">
              <ds-button appWriteAction nativeType="submit" variant="marine" size="sm" [loading]="busy()">{{ f.id ? 'Enregistrer' : 'Créer l’application' }}</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="form.set(null)">Annuler</ds-button>
            </div>
          </form>
        </ds-card>
      }

      @if (secret(); as s) {
        <ds-card [pad]="true" data-testid="app-secret" class="ap-secret-card" role="status">
          <p><strong>Copiez ce secret maintenant :</strong> il ne sera plus affiché. Atlas ne le garde pas.</p>
          <p class="ap-muted">Identifiant de l’application : <code>{{ s.clientId }}</code></p>
          <code class="ap-secret">{{ s.value }}</code>
          <div class="ap-actions">
            <ds-button variant="copper" size="sm" (dsClick)="copy(s.value)">Copier le secret</ds-button>
            <ds-button variant="ghost" size="sm" (dsClick)="secret.set(null)">J’ai copié le secret</ds-button>
          </div>
        </ds-card>
      }

      @if (loading()) {
        <ds-skeleton variant="rect" height="72px"></ds-skeleton>
      } @else if (!apps().length) {
        <p class="ap-muted">Aucune application. Créez-en une par outil, pour pouvoir la retirer seule.</p>
      } @else {
        <ul class="ap-list">
          @for (a of apps(); track a.id) {
            <li data-testid="oauth-app">
              <ds-card [pad]="true">
                <div class="ap-row">
                  <div>
                    <strong>{{ a.name }}</strong>
                    @if (a.description) { <div class="ap-muted">{{ a.description }}</div> }
                    <div class="ap-muted">Identifiant <code>{{ a.clientId }}</code> · créée le {{ a.createdAt | date: 'd MMM y' : '' : 'fr-FR' }}
                      @if (a.secretRotatedAt) { · secret renouvelé le {{ a.secretRotatedAt | date: 'd MMM y' : '' : 'fr-FR' }} }</div>
                    <div class="ap-muted">Peut demander : {{ labels(a.scopes) }}</div>
                    <div class="ap-muted">Retour : @for (u of a.redirectUris; track u) { <code class="ap-url">{{ u }}</code> }</div>
                    <div class="ap-muted" data-testid="agency-access">Pour l’agence : {{ agencyGrantOf(a.id) ? labels(agencyGrantOf(a.id)!.scopes) : 'pas d’accès' }}</div>
                    @if (a.previousSecretUntil) {
                      <div class="ap-muted" data-testid="previous-secret">L’ancien secret vaut encore jusqu’au {{ a.previousSecretUntil | date: 'd MMM y, HH:mm' : '' : 'fr-FR' }}.</div>
                    }
                  </div>
                  <div class="ap-badges">
                    <ds-badge [status]="a.membersAllowed ? 'success' : 'neutral'" size="sm">{{ a.membersAllowed ? 'Permise aux membres' : 'Réservée aux administrateurs' }}</ds-badge>
                    <ds-badge status="neutral" size="sm">{{ a.activeGrants }} autorisation{{ a.activeGrants > 1 ? 's' : '' }}</ds-badge>
                  </div>
                </div>
                <div class="ap-actions">
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="startEdit(a)">Modifier</ds-button>
                  <ds-button appWriteAction variant="ghost" size="sm" [loading]="busy()" (dsClick)="allowForMembers(a, !a.membersAllowed)">{{ a.membersAllowed ? 'Ne plus permettre aux membres' : 'Permettre aux membres' }}</ds-button>
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirm.set({ kind: 'secret', id: a.id })">Nouveau secret</ds-button>
                  @if (a.previousSecretUntil) {
                    <ds-button appWriteAction variant="ghost" size="sm" [loading]="busy()" (dsClick)="endPrevious(a)">Couper l’ancien secret</ds-button>
                  }
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="startAgency(a)">{{ agencyGrantOf(a.id) ? 'Changer l’accès pour l’agence' : 'Ouvrir l’accès pour l’agence' }}</ds-button>
                  <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirm.set({ kind: 'delete', id: a.id })">Supprimer</ds-button>
                </div>
                @if (confirm()?.id === a.id && confirm()?.kind === 'secret') {
                  <div class="ap-confirm" role="group" aria-label="Confirmer le nouveau secret">
                    <p>L’ancien secret vaut encore 24 heures, le temps de mettre le nouveau dans l’application. S’il a été divulgué, coupez-le tout de suite.</p>
                    <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="rotate(a, true)">Remplacer le secret</ds-button>
                    <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="rotate(a, false)">Remplacer et couper l’ancien</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="confirm.set(null)">Annuler</ds-button>
                  </div>
                }
                @if (agencyEdit() === a.id) {
                  <fieldset class="ap-confirm ap-scopes" aria-label="Accès pour l’agence">
                    <p>L’application agit pour toute l’agence, sans membre, avec ces accès seulement.</p>
                    @for (s of withoutOffline(a.scopes); track s.value) {
                      <label><input type="checkbox" [name]="'agency-edit-' + s.value" [checked]="agencyChosen().has(s.value)" (change)="toggleAgencyScope(s.value)" /> {{ s.label }}</label>
                    }
                    @if (agencyError()) { <p class="ap-error" role="alert">{{ agencyError() }}</p> }
                    <div class="ap-actions">
                      <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="saveAgency(a)">Enregistrer l’accès</ds-button>
                      <ds-button variant="ghost" size="sm" (dsClick)="agencyEdit.set(null)">Annuler</ds-button>
                    </div>
                  </fieldset>
                }
                @if (confirm()?.id === a.id && confirm()?.kind === 'delete') {
                  <div class="ap-confirm" role="group" aria-label="Confirmer la suppression">
                    <p>Ses jetons cessent de valoir, ses autorisations et ses abonnements aux événements sont retirés. Une application supprimée ne revient pas.</p>
                    <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="remove(a)">Supprimer l’application</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="confirm.set(null)">Annuler</ds-button>
                  </div>
                }
              </ds-card>
            </li>
          }
        </ul>
      }
    </section>

    <section class="ap-block" aria-labelledby="ap-grants-title">
      <h2 id="ap-grants-title" class="ap-title">Autorisations en cours</h2>
      @if (!grants().length) {
        <p class="ap-muted">Aucune autorisation en cours.</p>
      } @else {
        <table class="ap-table">
          <caption class="sr-only">Autorisations données aux applications de l’agence</caption>
          <thead><tr><th scope="col">Application</th><th scope="col">Pour</th><th scope="col">Accès</th><th scope="col">Dernier usage</th><th scope="col">Appels (30 j)</th><th scope="col"><span class="sr-only">Action</span></th></tr></thead>
          <tbody>
            @for (g of grants(); track g.id) {
              <tr data-testid="oauth-grant">
                <td>{{ g.appName }}</td>
                <td>{{ who(g) }}</td>
                <td>{{ labels(g.scopes) }}</td>
                <td>{{ g.lastUsedAt ? (g.lastUsedAt | date: 'd MMM y, HH:mm' : '' : 'fr-FR') : 'jamais' }}</td>
                <td>{{ g.requestsLast30Days }}</td>
                <td>
                  @if (revoking() === g.id) {
                    <ds-button appWriteAction variant="danger" size="sm" [loading]="busy()" (dsClick)="revoke(g)">Confirmer le retrait</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="revoking.set(null)">Annuler</ds-button>
                  } @else {
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="revoking.set(g.id)" [attr.aria-label]="'Retirer l’autorisation de ' + g.appName + ' pour ' + who(g)">Retirer</ds-button>
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      }
    </section>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .ap-block { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .ap-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3); }
    .ap-title { margin: 0; font-size: var(--ds-text-lg); }
    .ap-muted { margin: 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .ap-endpoints { margin: 0; display: grid; grid-template-columns: max-content 1fr; gap: var(--ds-space-1) var(--ds-space-3); font-size: var(--ds-text-sm); }
    .ap-endpoints dt { font-weight: 600; }
    .ap-endpoints dd { margin: 0; word-break: break-all; }
    .ap-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3); }
    .ap-row { display: flex; justify-content: space-between; align-items: flex-start; gap: var(--ds-space-3); }
    .ap-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .ap-form { display: grid; gap: var(--ds-space-3); max-width: 640px; }
    .ap-badges { display: flex; flex-direction: column; align-items: flex-end; gap: var(--ds-space-1); }
    .ap-policy { border: 0; margin: 0; padding: 0; display: grid; gap: var(--ds-space-2); font-size: var(--ds-text-sm); }
    .ap-policy legend { margin-bottom: var(--ds-space-2); }
    .ap-check { font-size: var(--ds-text-sm); }
    .ap-scopes { border: 0; margin: 0; padding: 0; display: grid; gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .ap-error { margin: 0; color: var(--ds-error); font-size: var(--ds-text-sm); }
    .ap-confirm { margin-top: var(--ds-space-3); display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .ap-confirm p { margin: 0; flex-basis: 100%; font-size: var(--ds-text-sm); }
    .ap-secret, .ap-url { word-break: break-all; }
    .ap-url + .ap-url::before { content: ' · '; }
    .ap-secret-card p { margin: 0 0 var(--ds-space-2); }
    .ap-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .ap-table th, .ap-table td { text-align: left; padding: var(--ds-space-2); border-bottom: 1px solid var(--ds-divider); vertical-align: top; }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
  `],
})
export class ApplicationsSettingsComponent {
  private readonly api = inject(OAuthAppsApiService);
  private readonly team = inject(TeamApiService);
  private readonly toasts = inject(DsToastService);

  readonly issuer = environment.oidc.issuer;
  readonly scopes = signal<OAuthScopeView[]>([]);
  readonly apps = signal<OAuthAppView[]>([]);
  readonly grants = signal<OAuthGrantView[]>([]);
  readonly names = signal<Record<string, string>>({});
  readonly loading = signal(true);
  readonly disabled = signal(false);
  readonly busy = signal(false);

  /** Formulaire ouvert : `id` absent = création. */
  readonly form = signal<{ id: number | null } | null>(null);
  readonly formError = signal<string | null>(null);
  readonly chosen = signal<Set<string>>(new Set());
  name = '';
  description = '';
  redirects = '';

  readonly membersAllowed = signal(false);
  readonly agencyChosen = signal<Set<string>>(new Set());
  readonly agencyEdit = signal<number | null>(null);
  readonly agencyError = signal<string | null>(null);
  readonly policy = signal<OAuthMemberPolicy>('ALLOWED_ONLY');

  /** Accès aux données que l'application peut demander, sans « rester connectée ». */
  readonly dataScopes = computed(() => this.scopes().filter((s) => this.chosen().has(s.value) && s.value !== 'offline_access'));

  readonly secret = signal<{ clientId: string; value: string } | null>(null);
  readonly confirm = signal<{ kind: 'secret' | 'delete'; id: number } | null>(null);
  readonly revoking = signal<number | null>(null);

  private readonly agencyGrantApps = computed(
    () => new Map(this.grants().filter((g) => !g.subject).map((g) => [g.appId, g] as const)),
  );

  constructor() {
    this.api.scopes().subscribe({ next: (s) => this.scopes.set(s), error: () => undefined });
    this.team.members().subscribe({
      next: (m) => this.names.set(Object.fromEntries(m.map((x) => [x.userId, x.name]))),
      error: () => undefined,
    });
    this.api.policy().subscribe({ next: (p) => this.policy.set(p.memberPolicy), error: () => undefined });
    this.load();
  }

  private load(): void {
    forkJoin({
      apps: this.api.list(),
      grants: this.api.agencyGrants().pipe(catchError(() => of([] as OAuthGrantView[]))),
    }).subscribe({
      next: ({ apps, grants }) => { this.apps.set(apps); this.grants.set(grants); this.loading.set(false); },
      error: (err) => { this.loading.set(false); if (isFeatureDisabled(err)) this.disabled.set(true); },
    });
  }

  labels(scopes: OAuthScopeView[]): string {
    return scopes.map((s) => s.label).join(', ') || '—';
  }

  /** Le membre par son nom quand l'annuaire répond ; l'agence pour le mode serveur à serveur. */
  who(g: OAuthGrantView): string {
    if (!g.subject) return 'L’agence (serveur à serveur)';
    return this.names()[g.subject] ?? 'Un membre';
  }

  agencyGrantOf(appId: number): OAuthGrantView | undefined {
    return this.agencyGrantApps().get(appId);
  }

  withoutOffline(scopes: OAuthScopeView[]): OAuthScopeView[] {
    return scopes.filter((s) => s.value !== 'offline_access');
  }

  startCreate(): void {
    this.name = '';
    this.description = '';
    this.redirects = '';
    this.chosen.set(new Set(['dossiers.read']));
    this.membersAllowed.set(false);
    this.agencyChosen.set(new Set(['dossiers.read']));
    this.formError.set(null);
    this.secret.set(null);
    this.form.set({ id: null });
  }

  startEdit(a: OAuthAppView): void {
    this.name = a.name;
    this.description = a.description ?? '';
    this.redirects = a.redirectUris.join('\n');
    this.chosen.set(new Set(a.scopes.map((s) => s.value)));
    this.membersAllowed.set(a.membersAllowed);
    this.formError.set(null);
    this.form.set({ id: a.id });
  }

  toggleScope(value: string): void {
    const next = new Set(this.chosen());
    const agency = new Set(this.agencyChosen());
    if (next.has(value)) { next.delete(value); agency.delete(value); } else { next.add(value); if (value !== 'offline_access') agency.add(value); }
    this.chosen.set(next);
    this.agencyChosen.set(agency);
  }

  toggleAgencyScope(value: string): void {
    const next = new Set(this.agencyChosen());
    if (next.has(value)) next.delete(value); else next.add(value);
    this.agencyChosen.set(next);
  }

  save(): void {
    const f = this.form();
    if (!f) return;
    const request: OAuthAppRequest = {
      name: this.name.trim(),
      description: this.description.trim() || null,
      redirectUris: parseRedirectUris(this.redirects),
      scopes: [...this.chosen()],
      membersAllowed: this.membersAllowed(),
      ...(f.id ? {} : { agencyScopes: [...this.agencyChosen()].filter((s) => this.chosen().has(s)) }),
    };
    const error = !request.name ? 'Donnez un nom à l’application.'
      : !request.redirectUris.length ? 'Ajoutez au moins une adresse de retour.'
      : request.redirectUris.map(redirectUriError).find((e) => e)
        ?? (request.scopes.filter((s) => s !== 'offline_access').length ? null : 'Choisissez au moins un accès aux données.');
    if (error) { this.formError.set(error); return; }
    this.busy.set(true);
    const done = () => { this.busy.set(false); this.form.set(null); this.load(); };
    const fail = (err: unknown) => { this.busy.set(false); this.formError.set(serverMessage(err, 'L’application n’a pas pu être enregistrée.')); };
    if (f.id) {
      this.api.update(f.id, request).subscribe({ next: () => { done(); this.toasts.success('Application modifiée'); }, error: fail });
    } else {
      this.api.create(request).subscribe({
        next: (r) => { done(); this.secret.set({ clientId: r.app.clientId, value: r.clientSecret }); },
        error: fail,
      });
    }
  }

  rotate(a: OAuthAppView, keepPrevious: boolean): void {
    this.busy.set(true);
    this.api.rotateSecret(a.id, keepPrevious).subscribe({
      next: (r) => { this.busy.set(false); this.confirm.set(null); this.secret.set({ clientId: r.app.clientId, value: r.clientSecret }); this.load(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Le secret n’a pas pu être renouvelé.')); },
    });
  }

  remove(a: OAuthAppView): void {
    this.busy.set(true);
    this.api.remove(a.id).subscribe({
      next: () => { this.busy.set(false); this.confirm.set(null); this.toasts.success('Application supprimée'); this.load(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Suppression impossible.')); },
    });
  }

  endPrevious(a: OAuthAppView): void {
    this.busy.set(true);
    this.api.endPreviousSecret(a.id).subscribe({
      next: () => { this.busy.set(false); this.toasts.success('L’ancien secret ne vaut plus'); this.load(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'L’ancien secret n’a pas pu être coupé.')); },
    });
  }

  setPolicy(p: OAuthMemberPolicy): void {
    const before = this.policy();
    this.policy.set(p);
    this.busy.set(true);
    this.api.setPolicy(p).subscribe({
      next: () => { this.busy.set(false); this.toasts.success('Choix enregistré'); },
      error: (err) => { this.busy.set(false); this.policy.set(before); this.toasts.error(serverMessage(err, 'Le choix n’a pas pu être enregistré.')); },
    });
  }

  allowForMembers(a: OAuthAppView, allowed: boolean): void {
    this.busy.set(true);
    this.api.allowForMembers(a.id, allowed).subscribe({
      next: () => { this.busy.set(false); this.toasts.success(allowed ? 'Application permise aux membres' : 'Application réservée aux administrateurs'); this.load(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Le choix n’a pas pu être enregistré.')); },
    });
  }

  startAgency(a: OAuthAppView): void {
    const current = this.agencyGrantOf(a.id);
    const scopes = current ? current.scopes : this.withoutOffline(a.scopes);
    this.agencyChosen.set(new Set(scopes.map((s) => s.value)));
    this.agencyError.set(null);
    this.agencyEdit.set(a.id);
  }

  saveAgency(a: OAuthAppView): void {
    const scopes = [...this.agencyChosen()];
    if (!scopes.length) { this.agencyError.set('Choisissez au moins un accès, ou retirez l’autorisation de l’agence dans la liste ci-dessous.'); return; }
    this.busy.set(true);
    this.api.allowAgency(a.id, scopes).subscribe({
      next: () => { this.busy.set(false); this.agencyEdit.set(null); this.toasts.success('Accès pour l’agence enregistré'); this.load(); },
      error: (err) => { this.busy.set(false); this.agencyError.set(serverMessage(err, 'L’accès n’a pas pu être enregistré.')); },
    });
  }

  revoke(g: OAuthGrantView): void {
    this.busy.set(true);
    this.api.revokeGrant(g.id).subscribe({
      next: () => { this.busy.set(false); this.revoking.set(null); this.toasts.success('Autorisation retirée'); this.load(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Retrait impossible.')); },
    });
  }

  copy(value: string): void {
    navigator.clipboard?.writeText(value).then(
      () => this.toasts.success('Copié'),
      () => this.toasts.error('Copie impossible : sélectionnez le texte.'),
    );
  }
}
