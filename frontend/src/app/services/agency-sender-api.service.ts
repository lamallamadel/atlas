import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Expéditeur des e-mails de l'agence (SF-13, EX-MB-006), sans le mot de passe. */
export interface AgencySender {
  configured: boolean;
  fromName: string | null;
  fromEmail: string | null;
  replyTo: string | null;
  smtpHost: string | null;
  smtpPort: number | null;
  security: 'STARTTLS' | 'SSL';
  username: string | null;
  passwordSet: boolean;
}

/** Ce que l'administrateur enregistre ; un mot de passe vide garde celui déjà enregistré. */
export interface AgencySenderRequest {
  fromName: string | null;
  fromEmail: string;
  replyTo: string | null;
  smtpHost: string;
  smtpPort: number;
  security: 'STARTTLS' | 'SSL';
  username: string;
  password: string | null;
}

export interface AgencySenderTest {
  sent: boolean;
  to: string;
  message: string;
}

const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

@Injectable({ providedIn: 'root' })
export class AgencySenderApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/agency/email-sender';

  get(): Observable<AgencySender> {
    return this.http.get<AgencySender>(this.base, silent());
  }

  save(request: AgencySenderRequest): Observable<AgencySender> {
    return this.http.put<AgencySender>(this.base, request, silent());
  }

  remove(): Observable<void> {
    return this.http.delete<void>(this.base, silent());
  }

  test(): Observable<AgencySenderTest> {
    return this.http.post<AgencySenderTest>(`${this.base}/test`, {}, silent());
  }
}
