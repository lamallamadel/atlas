import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Observable, forkJoin, of } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { McpConnectionsService } from '../../services/mcp-connections.service';
import { OAuthGrantView, isFeatureDisabled } from '../../services/oauth-apps-api.service';
import { TeamApiService } from '../../services/team-api.service';
import { mcpErrorMessage } from '../../utils/mcp-view';

interface Row { grant: OAuthGrantView; mine: boolean; who: string }

/**
 * MCP et IA → Accès (SF-29, EX-MCP-003) : les assistants qui agissent au nom du membre ; pour
 * l'administrateur, ceux de toute l'agence. Retirer reste possible en lecture seule.
 */
@Component({
  selector: 'app-mcp-grants',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsButtonComponent, DsCardComponent, DsSkeletonComponent],
  template: `
    @if (loading()) {
      <ds-skeleton variant="rect" height="72px"></ds-skeleton>
    } @else if (disabled()) {
      <ds-card [pad]="true"><p class="mg-muted" role="status">La connexion aux assistants est coupée pour votre agence : aucun n’a accès à vos données.</p></ds-card>
    } @else if (failed()) {
      <ds-card [pad]="true">
        <p class="mg-error" role="alert">Les accès n’ont pas pu être lus.</p>
        <ds-button variant="ghost" (dsClick)="load()">Réessayer</ds-button>
      </ds-card>
    } @else if (!rows().length) {
      <ds-card [pad]="true"><p class="mg-muted">{{ admin ? 'Aucun membre n’a encore branché son assistant.' : 'Vous n’avez branché aucun assistant.' }}</p></ds-card>
    } @else {
      <ul class="mg-list">
        @for (r of rows(); track r.grant.id) {
          <li data-testid="mcp-grant">
            <ds-card [pad]="true">
              <strong>{{ r.grant.appName }} · {{ r.who }}</strong>
              <p class="mg-muted">Peut : {{ labels(r.grant) }}</p>
              <p class="mg-muted">Accordé le {{ r.grant.grantedAt | date: 'd MMM y' : '' : 'fr-FR' }}
                · {{ r.grant.lastUsedAt ? 'dernier usage le ' + (r.grant.lastUsedAt | date: 'd MMM y, HH:mm' : '' : 'fr-FR') : 'jamais utilisé' }}</p>
              <div class="mg-actions">
                @if (revoking() === r.grant.id) {
                  <p class="mg-confirm">L’assistant perd l’accès tout de suite ; il faudra le reconnecter pour s’en resservir.</p>
                  <ds-button variant="danger" size="sm" [loading]="busy()" (dsClick)="revoke(r)">Retirer l’accès</ds-button>
                  <ds-button variant="ghost" size="sm" (dsClick)="revoking.set(null)">Annuler</ds-button>
                } @else {
                  <ds-button variant="ghost" size="sm" [ariaLabel]="'Retirer l’accès de ' + r.grant.appName + ', ' + r.who" (dsClick)="revoking.set(r.grant.id)">Retirer l’accès</ds-button>
                }
              </div>
            </ds-card>
          </li>
        }
      </ul>
    }
  `,
  styles: [`
    :host { display: block; }
    .mg-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3); }
    .mg-muted { margin: var(--ds-space-1) 0 0; color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .mg-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .mg-confirm { margin: 0; flex-basis: 100%; font-size: var(--ds-text-sm); }
    .mg-error { margin: 0; color: var(--ds-error); }
  `],
})
export class McpGrantsComponent {
  private readonly api = inject(McpConnectionsService);
  private readonly team = inject(TeamApiService);
  private readonly toasts = inject(DsToastService);

  readonly admin = inject(AuthService).hasRole('ADMIN');
  readonly rows = signal<Row[]>([]);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly disabled = signal(false);
  readonly busy = signal(false);
  readonly revoking = signal<number | null>(null);

  constructor() {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    const names: Observable<Record<string, string>> = this.admin
      ? this.team.members().pipe(
          map((m) => Object.fromEntries(m.map((x) => [x.userId, x.name])) as Record<string, string>),
          catchError(() => of({} as Record<string, string>)),
        )
      : of({} as Record<string, string>);
    forkJoin({
      mine: this.api.myGrants(),
      all: this.admin ? this.api.agencyGrants() : of([] as OAuthGrantView[]),
      names,
    }).subscribe({
      next: ({ mine, all, names: byId }) => {
        const own = new Set(mine.map((g) => g.id));
        this.rows.set([
          ...mine.map((grant) => ({ grant, mine: true, who: 'vous' })),
          ...all
            .filter((g) => !own.has(g.id))
            .map((grant) => ({ grant, mine: false, who: (grant.subject && byId[grant.subject]) || 'un membre' })),
        ]);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        if (isFeatureDisabled(err)) this.disabled.set(true);
        else this.failed.set(true);
      },
    });
  }

  labels(g: OAuthGrantView): string {
    return g.scopes.map((s) => s.label).join(', ') || '—';
  }

  revoke(r: Row): void {
    if (this.busy()) return;
    this.busy.set(true);
    (r.mine ? this.api.revokeMine(r.grant.id) : this.api.revoke(r.grant.id)).subscribe({
      next: () => { this.busy.set(false); this.revoking.set(null); this.toasts.success('Accès retiré'); this.load(); },
      error: (err) => { this.busy.set(false); this.toasts.error(mcpErrorMessage(err, 'Retrait impossible.')); },
    });
  }
}
