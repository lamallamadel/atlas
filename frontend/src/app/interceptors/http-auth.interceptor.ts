import { Injectable } from '@angular/core';
import { HttpInterceptor, HttpRequest, HttpHandler, HttpEvent } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AuthService } from '../services/auth.service';
import { organizationFor } from '../services/support-access';

@Injectable()
export class HttpAuthInterceptor implements HttpInterceptor {
  private readonly ORG_ID_KEY = 'org_id';
  private readonly DEFAULT_ORG_ID = 'ORG-001';

  constructor(private authService: AuthService) { }

  intercept(req: HttpRequest<any>, next: HttpHandler): Observable<HttpEvent<any>> {
    if (!req.url.includes('/api/')) {
      return next.handle(req);
    }

    const token = this.authService.getToken();
    const orgId = localStorage.getItem(this.ORG_ID_KEY);

    const headers: { [key: string]: string } = {};

    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }

    // X-Org-Id is required by the backend for all /api/ calls (including public endpoints).
    const own = orgId || this.DEFAULT_ORG_ID;
    headers['X-Org-Id'] = organizationFor(req.url, own);
    if (headers['X-Org-Id'] !== own) {
      // Accès support : le service worker range les réponses par adresse, sans l'organisation. Les
      // données de l'agence suivie ne doivent ni y rester, ni en sortir pour une autre.
      headers['ngsw-bypass'] = 'true';
    }

    if (Object.keys(headers).length > 0) {
      const modifiedReq = req.clone({ setHeaders: headers });
      return next.handle(modifiedReq);
    }

    return next.handle(req);
  }
}
