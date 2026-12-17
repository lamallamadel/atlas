import { Injectable, NgZone, OnDestroy, inject } from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { Subscription, filter } from 'rxjs';
import { AuthService } from './auth.service';
import { DsToastService } from '../design-system/primitives/ds-toast/ds-toast.service';

/**
 * Fermeture de la session Keycloak après 30 minutes sans activité (docs/PLAN_AUTH_ONBOARDING.md,
 * phase 1).
 *
 * Keycloak mesure l'inactivité aux renouvellements de jetons : un onglet ouvert qui les renouvelle
 * garderait la session indéfiniment. L'activité réelle (clic, touche, molette, toucher,
 * navigation) est donc suivie ici, partagée entre les onglets (`localStorage`) : avertissement à
 * 28 minutes, déconnexion complète à 30. Tant que la personne est active, le jeton est renouvelé
 * avant son expiration même sans appel à l'API, pour que Keycloak ne ferme pas la session.
 *
 * Seulement en mode Keycloak : les jetons manuels et de démonstration ne sont pas concernés.
 */
@Injectable({ providedIn: 'root' })
export class SessionIdleService implements OnDestroy {
  static readonly ACTIVITY_KEY = 'atlas.session.lastActivity';
  static readonly IDLE_LIMIT_MS = 30 * 60_000;
  static readonly WARNING_MS = 28 * 60_000;
  /** Activité récente : le jeton est renouvelé à l'avance pour garder la session Keycloak. */
  static readonly RECENT_MS = 5 * 60_000;
  static readonly RENEW_BEFORE_MS = 90_000;
  private static readonly TICK_MS = 15_000;
  private static readonly WRITE_EVERY_MS = 10_000;
  private static readonly EVENTS = ['pointerdown', 'keydown', 'wheel', 'touchstart'];

  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly zone = inject(NgZone);
  private readonly toasts = inject(DsToastService);

  private timer: ReturnType<typeof setInterval> | null = null;
  private navigation: Subscription | null = null;
  private lastWrite = 0;
  private warningId: string | null = null;
  private readonly onActivity = () => this.recordActivity();

  start(): void {
    if (this.timer || typeof window === 'undefined') return;
    // Ouvrir ou recharger la page compte comme une activité.
    this.recordActivity(true);
    this.zone.runOutsideAngular(() => {
      for (const type of SessionIdleService.EVENTS) {
        window.addEventListener(type, this.onActivity, { passive: true, capture: true });
      }
      this.timer = setInterval(() => this.tick(), SessionIdleService.TICK_MS);
    });
    this.navigation = this.router.events
      .pipe(filter(event => event instanceof NavigationEnd))
      .subscribe(() => this.recordActivity());
  }

  ngOnDestroy(): void {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    this.navigation?.unsubscribe();
    if (typeof window !== 'undefined') {
      for (const type of SessionIdleService.EVENTS) {
        window.removeEventListener(type, this.onActivity, { capture: true });
      }
    }
  }

  recordActivity(force = false): void {
    const now = Date.now();
    if (!force && now - this.lastWrite < SessionIdleService.WRITE_EVERY_MS) return;
    this.lastWrite = now;
    try {
      localStorage.setItem(SessionIdleService.ACTIVITY_KEY, String(now));
    } catch {
      // stockage indisponible : l'onglet garde sa propre mesure
    }
    if (this.warningId) {
      this.zone.run(() => this.dismissWarning());
    }
  }

  /** Dernière activité connue, tous onglets confondus. */
  lastActivity(): number {
    const stored = Number(safeRead(SessionIdleService.ACTIVITY_KEY));
    return Number.isFinite(stored) && stored > 0 ? Math.max(stored, this.lastWrite) : this.lastWrite;
  }

  /** Une vérification : avertir, déconnecter ou renouveler le jeton. */
  tick(now = Date.now()): void {
    if (!this.auth.isOidcMode()) {
      if (this.warningId) this.zone.run(() => this.dismissWarning());
      return;
    }
    const idle = now - this.lastActivity();

    if (idle >= SessionIdleService.IDLE_LIMIT_MS) {
      this.zone.run(() => {
        this.dismissWarning();
        this.auth.logout('inactivite');
      });
      return;
    }

    if (idle >= SessionIdleService.WARNING_MS) {
      if (!this.warningId) this.zone.run(() => this.showWarning());
      return;
    }
    if (this.warningId) this.zone.run(() => this.dismissWarning());

    if (idle < SessionIdleService.RECENT_MS && this.auth.accessTokenExpiresIn() < SessionIdleService.RENEW_BEFORE_MS) {
      void this.auth.refreshTokens();
    }
  }

  private showWarning(): void {
    this.warningId = this.toasts.warning(
      'Sans activité, votre session se fermera dans 2 minutes.',
      { label: 'Rester connecté', handler: () => this.recordActivity(true) },
      SessionIdleService.IDLE_LIMIT_MS - SessionIdleService.WARNING_MS + 30_000
    );
  }

  private dismissWarning(): void {
    if (this.warningId) this.toasts.dismiss(this.warningId);
    this.warningId = null;
  }
}

function safeRead(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}
