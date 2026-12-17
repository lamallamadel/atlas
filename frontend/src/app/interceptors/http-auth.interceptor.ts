import { Injectable } from '@angular/core';
import { HttpInterceptor, HttpRequest, HttpHandler, HttpEvent, HttpErrorResponse } from '@angular/common/http';
import { Observable, catchError, from, switchMap, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';
import { organizationFor } from '../services/support-access';

/**
 * Jeton et agence sur chaque appel `/api/`.
 *
 * Keycloak : le jeton est renouvelé avant l'appel s'il expire dans moins de 30 s ; un 401 donne
 * lieu à un seul renouvellement puis l'appel est rejoué. Si le renouvellement est refusé, le 401
 * remonte (CorrelationIdInterceptor propose alors de se reconnecter).
 */
@Injectable()
export class HttpAuthInterceptor implements HttpInterceptor {
  private readonly DEFAULT_ORG_ID = 'ORG-001';

  constructor(private authService: AuthService) { }

  intercept(req: HttpRequest<any>, next: HttpHandler): Observable<HttpEvent<any>> {
    if (!req.url.includes('/api/')) {
      return next.handle(req);
    }

    return from(this.authService.validToken()).pipe(
      switchMap(token =>
        next.handle(this.authorize(req, token)).pipe(
          catchError((error: unknown) => {
            if (!(error instanceof HttpErrorResponse) || error.status !== 401 || !token) {
              return throwError(() => error);
            }
            return from(this.authService.tokenAfterUnauthorized(token)).pipe(
              switchMap(fresh => (fresh ? next.handle(this.authorize(req, fresh)) : throwError(() => error)))
            );
          })
        )
      )
    );
  }

  private authorize(req: HttpRequest<any>, token: string | null): HttpRequest<any> {
    const headers: { [key: string]: string } = {};

    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }

    // X-Org-Id is required by the backend for all /api/ calls (including public endpoints).
    // Keycloak : l'agence du jeton ; jeton manuel ou démo : la valeur locale. ORG-001 seulement
    // pour que l'en-tête existe (le backend le compare au claim du jeton).
    const own = this.authService.getOrgId() ?? this.DEFAULT_ORG_ID;
    headers['X-Org-Id'] = organizationFor(req.url, own);
    if (headers['X-Org-Id'] !== own) {
      // Accès support : le service worker range les réponses par adresse, sans l'organisation. Les
      // données de l'agence suivie ne doivent ni y rester, ni en sortir pour une autre.
      headers['ngsw-bypass'] = 'true';
    }

    return req.clone({ setHeaders: headers });
  }
}
