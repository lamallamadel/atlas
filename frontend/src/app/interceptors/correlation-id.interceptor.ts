import { Injectable } from '@angular/core';
import { AgencyAccessService } from '../services/agency-access.service';
import { HttpInterceptor, HttpRequest, HttpHandler, HttpEvent, HttpErrorResponse, HttpContextToken } from '@angular/common/http';
import { Observable, throwError } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { Router } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { NotificationService } from '../services/notification.service';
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

@Injectable()
export class CorrelationIdInterceptor implements HttpInterceptor {
  private pendingRequests = new Map<string, HttpRequest<any>>();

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
          'Session expirée. Veuillez vous reconnecter.',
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
        // Compte sans agence dans le jeton, ou agence différente : chaque écran serait refusé.
        // Une seule page qui explique, au lieu d'un avis « Accès refusé » à chaque requête.
        const code = typeof problemDetail?.['code'] === 'string' ? problemDetail['code'] : null;
        if (code === 'ORG_CLAIM_MISSING' || code === 'ORG_MISMATCH') {
          if (!this.router.url.startsWith('/access-denied')) {
            this.router.navigate(['/access-denied'], {
              queryParams: { raison: code === 'ORG_CLAIM_MISSING' ? 'agence' : 'agence-differente' },
              replaceUrl: true
            });
          }
          break;
        }
        this.notificationService.error(
          "Accès refusé. Vous n'avez pas les droits nécessaires.",
          'Fermer',
          undefined,
          false
        );
        break;
      }

      case 400: {
        const badRequestMessage = problemDetail?.detail || 'Requête invalide. Veuillez vérifier votre saisie.';
        this.notificationService.error(badRequestMessage, 'Fermer', undefined, false);
        break;
      }

      case 404: {
        const notFoundMessage = problemDetail?.detail || 'La ressource demandée est introuvable.';
        this.notificationService.error(notFoundMessage, 'Fermer', undefined, false);
        break;
      }

      case 409: {
        const conflictMessage = problemDetail?.detail || 'Un conflit est survenu. Veuillez réessayer.';
        this.notificationService.warning(
          conflictMessage,
          'Réessayer',
          () => this.retryRequest(originalRequest, correlationId),
          false
        );
        break;
      }

      case 500: {
        const serverErrorMessage = problemDetail?.detail || 'Une erreur interne est survenue.';
        this.notificationService.error(
          serverErrorMessage,
          'Réessayer',
          () => this.retryRequest(originalRequest, correlationId),
          false
        );
        break;
      }

      case 0:
      case 504:
      case 503: {
        this.notificationService.error(
          'Impossible de contacter le serveur. Vérifiez votre connexion.',
          'Réessayer',
          () => this.retryRequest(originalRequest, correlationId),
          false
        );
        break;
      }

      default: {
        if (error.status >= 500) {
          this.notificationService.error(
            'Une erreur serveur est survenue.',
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
