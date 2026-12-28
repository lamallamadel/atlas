import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { DsButtonComponent, DsIconComponent } from '../design-system';
import { PlatformApiService } from '../services/platform-api.service';
import { AuthService } from '../services/auth.service';
import { PAGE_LOADER, SupportAccessView, agencySheetUrl, clearSupport, startSupport, supportSession } from '../services/support-access';

/**
 * Bandeau de l'accès support : quelle agence, jusqu'à quand, et comment en sortir (SF-26).
 * L'onglet fermé, l'accès reste ouvert côté serveur : le bandeau propose de le reprendre ou de le fermer.
 */
@Component({
  selector: 'app-support-banner',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsIconComponent],
  template: `
    @if (session(); as s) {
      <div class="spb" role="region" aria-label="Accès support en cours">
        <ds-icon name="eye" [size]="16" aria-hidden="true"></ds-icon>
        <p class="spb__text"><strong>Accès support : {{ s.agencyName }}</strong>, en lecture seule jusqu’à {{ time(s.endsAt) }}. L’ouverture est inscrite au journal.
          @if (failed()) { <span role="alert"> L’accès n’a pas pu être fermé. Vérifiez la connexion, puis recommencez.</span> }</p>
        <ds-button variant="ghost" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="quit()">Quitter l’agence</ds-button>
      </div>
    } @else if (left(); as a) {
      <div class="spb" role="region" aria-label="Accès support encore ouvert">
        <ds-icon name="eye" [size]="16" aria-hidden="true"></ds-icon>
        <p class="spb__text"><strong>Accès support encore ouvert : {{ a.agencyName }}</strong>. Vous l’avez quitté sans le fermer.
          @if (unread()) { <span role="alert"> L’accès n’a pas pu être repris. Vérifiez la connexion, puis recommencez.</span> }
          @if (failed()) { <span role="alert"> L’accès n’a pas pu être fermé. Vérifiez la connexion, puis recommencez.</span> }</p>
        <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="resume(a.orgId)">Reprendre l’accès</ds-button>
        <ds-button variant="ghost" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="quit()">Fermer l’accès</ds-button>
      </div>
    }
  `,
  styles: [`
    :host { display: block; }
    .spb { display: flex; align-items: center; flex-wrap: wrap; gap: var(--ds-space-2) var(--ds-space-3); margin: var(--ds-space-4) var(--ds-space-8) 0; padding: var(--ds-space-2) var(--ds-space-4); border: 2px solid var(--ds-warning); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .spb ds-icon { flex: none; color: var(--ds-warning); }
    .spb__text { flex: 1 1 260px; margin: 0; }
    @media (max-width: 768px) { .spb { margin: var(--ds-space-3) var(--ds-space-4) 0; } }
  `],
})
export class SupportBannerComponent {
  private readonly api = inject(PlatformApiService);
  private readonly load = inject(PAGE_LOADER);
  readonly session = supportSession;
  /** Accès ouvert sur le serveur, inconnu de cet onglet. */
  readonly left = signal<SupportAccessView | null>(null);
  readonly busy = signal(false);
  readonly failed = signal(false);
  readonly unread = signal(false);

  constructor() {
    const s = supportSession();
    if (!s) {
      if (inject(AuthService).hasRole('SUPER_ADMIN')) this.api.currentSupport().subscribe({ next: (a) => this.left.set(a), error: () => undefined });
      return;
    }
    const timer = setTimeout(() => this.leave(true), Math.max(0, s.endsAt - Date.now()));
    inject(DestroyRef).onDestroy(() => clearTimeout(timer));
  }

  quit(): void {
    this.busy.set(true);
    this.unread.set(false);
    this.failed.set(false);
    this.api.closeSupport().subscribe({
      next: () => this.leave(false),
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        // 409 : déjà fermé ou expiré côté serveur.
        if (err.status === 409) this.leave(false);
        else this.failed.set(true);
      },
    });
  }

  /** Relu au clic : la page a pu rester ouverte jusqu'à la fin de l'accès. */
  resume(orgId: string): void {
    this.busy.set(true);
    this.unread.set(false);
    this.failed.set(false);
    this.api.currentSupport().subscribe({
      next: (access) => {
        if (access?.orgId === orgId) {
          startSupport(access);
          this.load('/pro/dashboard');
        } else {
          this.left.set(null);
          this.load(agencySheetUrl(orgId, true));
        }
      },
      error: () => { this.busy.set(false); this.unread.set(true); },
    });
  }

  time(ms: number): string {
    return new Date(ms).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
  }

  private leave(expired: boolean): void {
    const orgId = supportSession()?.orgId ?? this.left()?.orgId;
    clearSupport();
    this.left.set(null);
    if (orgId) this.load(agencySheetUrl(orgId, expired));
  }
}
