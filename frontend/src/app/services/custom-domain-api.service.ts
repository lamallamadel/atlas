import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Domaine propre de l'agence (SF-13, EX-MB-005), tel que le serveur le garde. */
export interface CustomDomain {
  domain: string;
  isPrimary: boolean;
  dnsConfigured: boolean;
  cnameTarget: string;
  txtVerificationCode: string;
  /** pending_verification, dns_pending (TXT introuvable), ssl_pending (vérifié), active (ouvert en https). */
  status: string;
  sslEnabled?: boolean;
  /** Fin du certificat vu en https (UTC), une fois le domaine actif. */
  sslExpiresAt?: string | null;
}

/** Le domaine propre est-il ouvert sur Atlas (cible du CNAME réglée) et les certificats émis ? */
export interface CustomDomainAvailability {
  available: boolean;
  cnameTarget: string | null;
  certificates: boolean;
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/** Libellé de l'état d'un domaine pour l'agence. */
export function domainStatusLabel(d: CustomDomain): { label: string; tone: 'success' | 'info' | 'warning' } {
  if (d.dnsConfigured && d.status === 'active') return { label: 'Actif en https', tone: 'success' };
  if (d.dnsConfigured) return { label: 'Vérifié, certificat en attente', tone: 'info' };
  if (d.status === 'dns_pending') return { label: 'Enregistrement TXT introuvable', tone: 'warning' };
  return { label: 'À vérifier', tone: 'info' };
}

@Injectable({ providedIn: 'root' })
export class CustomDomainApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/custom-domains';

  availability(): Observable<CustomDomainAvailability> {
    return this.http.get<CustomDomainAvailability>(`${this.base}/availability`, silent());
  }

  list(): Observable<CustomDomain[]> {
    return this.http.get<CustomDomain[]>(this.base, silent());
  }

  add(domain: string): Observable<CustomDomain> {
    return this.http.post<CustomDomain>(this.base, { domain, isPrimary: true }, silent());
  }

  verify(domain: string): Observable<{ verified: boolean }> {
    return this.http.post<{ verified: boolean }>(`${this.base}/${encodeURIComponent(domain)}/verify`, {}, silent());
  }

  remove(domain: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/${encodeURIComponent(domain)}`, silent());
  }
}
