import { Injectable, inject } from '@angular/core';
import { AgencyAccessService } from '../services/agency-access.service';
import { HttpInterceptor, HttpRequest, HttpHandler, HttpEvent, HttpErrorResponse, HttpContextToken } from '@angular/common/http';
import { Observable, throwError } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { Router } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { PAGE_LOADER, agencySheetUrl, clearSupport, supportSession } from '../services/support-access';
import { NotificationService } from '../services/notification.service';
import { serverText } from '../utils/server-text';
import { DsToastService } from '../design-system/primitives/ds-toast/ds-toast.service';

interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  [key: string]: unknown;
}

/** Requête dont la page gère elle-même l'erreur : pas de notification globale. */
export const SILENT_HTTP_ERRORS = new HttpContextToken<boolean>(() => false);

const SERVER_ERROR = 'Un problème est survenu de notre côté. Vos données sont intactes : réessayez dans un instant.';

/** 403 : module coupé pour l'agence (FEATURE_DISABLED, nommé par le serveur) ou rôle insuffisant. */
export function forbiddenMessage(detail?: string | null): string {
  // Module hors du niveau de l'agence (grille par utilisateur du 2026-12-29).
  if (detail?.startsWith('PLAN_UPGRADE_REQUIRED')) {
    const name = /« (.+?) »/.exec(detail)?.[1];
    const level = /à partir du niveau (\S+)/.exec(detail)?.[1];
    if (name && level) {
      return `« ${name} » est inclus à partir du niveau ${level}. L’administrateur peut changer de niveau dans Paramètres → Abonnement.`;
    }
    return 'Cette fonction n’est pas incluse dans le niveau de votre agence. L’administrateur peut changer de niveau dans Paramètres → Abonnement.';
  }
  const module = detail?.startsWith('FEATURE_DISABLED') ? /« (.+?) »/.exec(detail)?.[1] : null;
  if (module) {
    return `Le module « ${module} » n’est pas activé pour votre agence.`;
  }
  return 'Votre rôle ne permet pas cette action. Demandez à un responsable de l’agence si vous en avez besoin.';
}

/** Refus qui touchent tout le compte : code du serveur → motif de la page d'accès refusé. */
const ORG_REFUSALS: Readonly<Record<string, string>> = {
  ORG_CLAIM_MISSING: 'agence',
  ORG_MISMATCH: 'agence-differente',
  ORG_SUSPENDED: 'suspendue',
};

@Injectable()
export class CorrelationIdInterceptor implements HttpInterceptor {
  private pendingRequests = new Map<string, HttpRequest<any>>();
  private readonly loadPage = inject(PAGE_LOADER);

  constructor(
    private notificationService: NotificationService,
    private router: Router,
    private authService: AuthService,
    private toasts: DsToastService,
    private access: AgencyAccessService
  ) { }

  intercept(req: HttpRequest<any>, next: HttpHandler): Observable<HttpEvent<any>> {
    if (!req.url.includes('/api/')) {
      return next.handle(req);
    }

    const correlationId = this.generateCorrelationId();

    const modifiedReq = req.clone({
      setHeaders: {
        'X-Correlation-Id': correlationId
      }
    });

    this.pendingRequests.set(correlationId, modifiedReq);

    return next.handle(modifiedReq).pipe(
      catchError((error: HttpErrorResponse) => {
        console.error(`HTTP Error [${correlationId}]:`, {
          status: error.status,
          statusText: error.statusText,
          message: error.message,
          url: error.url,
          correlationId: correlationId
        });

        if (!req.context.get(SILENT_HTTP_ERRORS)) {
          this.handleError(error, modifiedReq, correlationId);
        } else if (error.status === 402) {
          // L'écran dit la raison ; ses boutons d'écriture se bloquent quand même.
          this.access.markReadOnly(this.authService);
        }
        this.pendingRequests.delete(correlationId);
        return throwError(() => error);
      })
    );
  }

  private handleError(error: HttpErrorResponse, originalRequest: HttpRequest<any>, correlationId: string): void {
    const problemDetail = this.parseProblemDetail(error);

    switch (error.status) {
      case 401:
        this.notificationService.error(
          'Votre session a expiré. Reconnectez-vous pour continuer : ce qui a été enregistré n’est pas perdu.',
          'Reconnecter',
          () => {
            this.authService.handleSessionExpired();
          },
          false
        );
        break;

      case 402:
        // Les boutons d'écriture de l'écran passent en lecture seule sans recharger la page.
        this.access.markReadOnly(this.authService);
        // Lot 5 : agence en lecture seule faute d'abonnement payé. Un seul avis par action refusée
        // (l'erreur propre à l'écran est tue), avec ce que la personne peut faire selon son rôle.
        this.toasts.blocked(
          this.authService.hasRole('ADMIN')
            ? 'Agence en lecture seule : vos données restent visibles, mais rien ne peut être créé ni modifié avant le règlement de l’abonnement.'
            : 'Agence en lecture seule : vos données restent visibles, mais rien ne peut être créé ni modifié. L’administrateur de l’agence doit régler l’abonnement.',
          this.authService.hasRole('ADMIN')
            ? { label: 'Voir l’abonnement', handler: () => { this.router.navigate(['/pro/parametres/abonnement']); } }
            : undefined
        );
        break;

      case 403: {
        // Compte sans agence, agence différente ou organisation suspendue : tout écran serait refusé.
        // Une seule page qui explique, au lieu d'un avis « Accès refusé » à chaque requête.
        const code = typeof problemDetail?.['code'] === 'string' ? problemDetail['code'] : null;
        if (code === 'SUPPORT_READ_ONLY') {
          this.toasts.blocked('Accès support en lecture seule : rien n’a été modifié dans cette agence.');
          break;
        }
        const support = supportSession();
        if (code === 'SUPPORT_ACCESS_REQUIRED' && support) {
          // Accès expiré ou fermé ailleurs : tout l'écran serait refusé, on revient à la fiche.
          clearSupport();
          this.loadPage(agencySheetUrl(support.orgId, true));
          break;
        }
        if (code === 'SUPPORT_ACCESS_REQUIRED') {
          this.toasts.blocked('Ouvrez un accès support depuis la fiche de l’agence pour consulter ses données.');
          break;
        }
        const reason = code ? ORG_REFUSALS[code] : undefined;
        if (reason) {
          if (!this.router.url.startsWith('/access-denied')) {
            this.router.navigate(['/access-denied'], {
              queryParams: { raison: reason },
              replaceUrl: true
            });
          }
          break;
        }
        this.notificationService.error(
          forbiddenMessage(problemDetail?.detail),
          'Fermer',
          undefined,
          false
        );
        break;
      }

      case 400: {
        const badRequestMessage = serverText(problemDetail?.detail, 'Certaines informations ne sont pas valides. Vérifiez les champs signalés et réessayez.');
        this.notificationService.error(badRequestMessage, 'Fermer', undefined, false);
        break;
      }

      case 404: {
        const notFoundMessage = serverText(problemDetail?.detail, 'Cet élément n’existe plus ou a été déplacé. Actualisez la page.');
        this.notificationService.error(notFoundMessage, 'Fermer', undefined, false);
        break;
      }

      case 409: {
        // Sans explication du serveur, c'est une modification concurrente : relancer la même requête
        // ne sert à rien, il faut recharger la dernière version.
        if (problemDetail?.detail) {
          this.notificationService.warning(
            serverText(problemDetail.detail, 'Cette action n’est plus possible. Actualisez la page.'),
            'Réessayer',
            () => this.retryRequest(originalRequest, correlationId),
            false
          );
        } else {
          this.notificationService.warning(
            'Quelqu’un a modifié cet élément en même temps que vous. Actualisez la page pour voir la dernière version.',
            'Actualiser',
            () => window.location.reload(),
            false
          );
        }
        break;
      }

      case 500: {
        const serverErrorMessage = serverText(problemDetail?.detail, SERVER_ERROR);
        this.notificationService.error(
          serverErrorMessage,
          'Réessayer',
          () => this.retryRequest(originalRequest, correlationId),
          false
        );
        break;
      }

      case 429: {
        this.notificationService.warning(
          'Trop de demandes en peu de temps. Attendez une minute, puis réessayez : ce qui est déjà enregistré est conservé.',
          'Réessayer',
          () => this.retryRequest(originalRequest, correlationId),
          false
        );
        break;
      }

      case 504:
      case 503: {
        this.notificationService.error(
          'Atlas ne répond pas pour le moment. Réessayez dans un instant.',
          'Réessayer',
          () => this.retryRequest(originalRequest, correlationId),
          false
        );
        break;
      }

      case 0: {
        this.notificationService.error(
          'Connexion perdue. Vérifiez votre accès à Internet, puis réessayez.',
          'Réessayer',
          () => this.retryRequest(originalRequest, correlationId),
          false
        );
        break;
      }

      default: {
        if (error.status >= 500) {
          this.notificationService.error(
            SERVER_ERROR,
            'Réessayer',
            () => this.retryRequest(originalRequest, correlationId),
            false
          );
        }
        break;
      }
    }
  }

  private retryRequest(request: HttpRequest<any>, correlationId: string): void {
    console.log(`Retrying request [${correlationId}]:`, request.url);
    window.location.reload();
  }

  private parseProblemDetail(error: HttpErrorResponse): ProblemDetail | null {
    if (!error.error) {
      return null;
    }

    if (typeof error.error === 'object' &&
      ('detail' in error.error || 'title' in error.error || 'type' in error.error)) {
      return error.error as ProblemDetail;
    }

    return null;
  }

  private generateCorrelationId(): string {
    return `${Date.now()}-${Math.random().toString(36).substring(2, 15)}`;
  }
}
