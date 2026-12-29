import { ChangeDetectionStrategy, Component, InjectionToken, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService } from '../../design-system';
import { CalendarProviderId, CalendarStatus, CalendarSyncApiService } from '../../services/calendar-sync-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';

export const PROVIDER_LABEL: Record<CalendarProviderId, string> = { GOOGLE: 'Google Agenda', MICROSOFT: 'Outlook (Microsoft 365)' };

/** Ouvre la page du fournisseur (remplaçable dans les tests). */
export const EXTERNAL_NAVIGATE = new InjectionToken<(url: string) => void>('EXTERNAL_NAVIGATE', {
  providedIn: 'root',
  factory: () => (url: string) => window.location.assign(url),
});

/** Message du retour de connexion (paramètre « agenda » posé par le serveur). */
export const CONNECTION_OUTCOME: Record<string, { text: string; ok: boolean }> = {
  connecte: { text: 'Agenda connecté : vos rendez-vous Atlas y sont ajoutés.', ok: true },
  refus: { text: 'Connexion annulée : l’accès à votre agenda n’a pas été accordé.', ok: false },
  erreur: { text: 'La connexion a échoué ou le lien a expiré. Réessayez.', ok: false },
};

/**
 * Paramètres → Agenda : relier son Google Agenda ou son Outlook. Les rendez-vous Atlas des 90
 * prochains jours y deviennent des événements (modifiés et retirés avec eux) ; les plages occupées
 * de l'agenda ne sont pas proposées aux visiteurs qui réservent une visite en ligne.
 */
@Component({
  selector: 'app-agenda-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent],
  template: `
    @if (outcome(); as o) {
      <p class="ag-outcome" [class.ag-outcome--ko]="!o.ok" role="status">{{ o.text }}</p>
    }
    @if (state(); as s) {
      @if (s.provider) {
        <ds-card [pad]="true" class="ag-block">
          <div class="ag-head">
            <h2 class="ag-h2">{{ label(s.provider) }}</h2>
            @if (s.status === 'CONNECTED') {
              <ds-badge status="success" size="sm">Connecté</ds-badge>
            } @else {
              <ds-badge status="warning" size="sm">À reconnecter</ds-badge>
            }
          </div>
          @if (s.accountEmail) { <p class="ag-muted">Compte : {{ s.accountEmail }}</p> }
          <dl class="ag-facts">
            <div><dt>Dernière synchronisation</dt><dd>{{ s.lastSyncAt ? (s.lastSyncAt | date: 'd MMM, HH:mm' : '' : 'fr-FR') : 'Pas encore' }}</dd></div>
            <div><dt>Rendez-vous et réunions ajoutés à l’agenda</dt><dd>{{ s.eventsPushed }}</dd></div>
            <div><dt>Plages occupées relevées (30 jours)</dt><dd>{{ s.busyBlocks }}</dd></div>
          </dl>
          @if (s.lastError) { <p class="ag-error" role="alert">{{ s.lastError }}</p> }
          <div class="ag-row">
            @if (s.status === 'RECONNECT') {
              <ds-button variant="marine" size="sm" [loading]="busy()" (dsClick)="connect(s.provider)">Reconnecter</ds-button>
            } @else {
              <ds-button variant="marine" size="sm" [loading]="busy()" (dsClick)="sync()">Synchroniser maintenant</ds-button>
            }
            @if (confirmOff()) {
              <span>Les rendez-vous et réunions ajoutés par Atlas seront retirés de votre agenda.</span>
              <ds-button variant="danger" size="sm" (dsClick)="disconnect()">Oui, déconnecter</ds-button>
              <ds-button variant="ghost" size="sm" (dsClick)="confirmOff.set(false)">Non</ds-button>
            } @else {
              <ds-button variant="ghost" size="sm" (dsClick)="confirmOff.set(true)">Déconnecter</ds-button>
            }
          </div>
        </ds-card>
      } @else {
        <ds-card [pad]="true" class="ag-block">
          <p>Reliez votre agenda : vos rendez-vous Atlas y apparaissent, et vos rendez-vous personnels empêchent qu’un visiteur réserve une visite sur ces créneaux.</p>
          @if (s.availableProviders.length) {
            <div class="ag-row">
              @for (p of s.availableProviders; track p) {
                <ds-button variant="marine" size="sm" [loading]="busy()" (dsClick)="connect(p)">Connecter {{ label(p) }}</ds-button>
              }
            </div>
          } @else {
            <p class="ag-muted">La connexion à Google Agenda et à Outlook n’est pas encore ouverte sur Atlas. En attendant, abonnez-vous à votre agenda Atlas (lien iCal) depuis Paramètres → Intégrations.</p>
          }
        </ds-card>
      }
      @if (error()) { <p class="ag-error" role="alert">{{ error() }}</p> }
    } @else {
      <ds-skeleton variant="rect" height="120px"></ds-skeleton>
    }
  `,
  styles: [`
    :host { display: grid; gap: var(--ds-space-4); }
    .ag-block p { margin: 0 0 var(--ds-space-3); }
    .ag-head { display: flex; align-items: center; gap: var(--ds-space-2); margin-bottom: var(--ds-space-2); }
    .ag-h2 { margin: 0; font-size: var(--ds-text-lg); }
    .ag-muted { color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .ag-facts { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: var(--ds-space-3); margin: 0 0 var(--ds-space-3); }
    .ag-facts dt { font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ag-facts dd { margin: var(--ds-space-1) 0 0; font-weight: 600; }
    .ag-row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); }
    .ag-error { margin: 0; color: var(--ds-error); }
    .ag-outcome { margin: 0; padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-success-hl); color: var(--ds-text); }
    .ag-outcome--ko { background: var(--ds-warning-hl); }
  `],
})
export class AgendaSettingsComponent {
  private readonly api = inject(CalendarSyncApiService);
  private readonly toasts = inject(DsToastService);
  private readonly navigate = inject(EXTERNAL_NAVIGATE);
  readonly state = signal<CalendarStatus | null>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly confirmOff = signal(false);
  readonly outcome = signal<{ text: string; ok: boolean } | null>(CONNECTION_OUTCOME[inject(ActivatedRoute).snapshot.queryParamMap.get('agenda') ?? ''] ?? null);

  constructor() { this.load(); }

  label(p: CalendarProviderId): string { return PROVIDER_LABEL[p] ?? p; }

  private load(): void {
    this.api.status().subscribe({ next: (s) => this.state.set(s), error: () => this.error.set('État de l’agenda indisponible.') });
  }

  connect(p: CalendarProviderId): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.connect(p).subscribe({
      // Le fournisseur demande l'accord, puis revient sur cet écran.
      next: (r) => this.navigate(r.authorizationUrl),
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'La connexion n’a pas pu démarrer.')); },
    });
  }

  sync(): void {
    this.busy.set(true);
    this.error.set(null);
    this.api.sync().subscribe({
      next: (s) => { this.busy.set(false); this.state.set(s); if (!s.lastError) this.toasts.success('Agenda synchronisé'); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'Synchronisation impossible.')); },
    });
  }

  disconnect(): void {
    this.confirmOff.set(false);
    this.api.disconnect().subscribe({
      next: () => { this.toasts.success('Agenda déconnecté'); this.outcome.set(null); this.load(); },
      error: (err) => this.error.set(serverMessage(err, 'Déconnexion impossible.')),
    });
  }
}
