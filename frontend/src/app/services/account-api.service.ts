import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map, of, shareReplay, tap } from 'rxjs';
import type { AgencyRole } from './agency-role';
import { AuthService } from './auth.service';

/** Compte de l'utilisateur connecté (`GET /api/v1/me`). */
export interface Account {
  userId: string | null;
  name: string | null;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  /** Présentation publique (600 caractères au plus). */
  bio: string | null;
  hasPhoto: boolean;
  role: AgencyRole | null;
  roleLabel: string | null;
  orgId: string | null;
  agencyName: string | null;
  agencyVerified: boolean;
}

@Injectable({ providedIn: 'root' })
export class AccountApiService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private me$?: Observable<Account>;
  private cachedFor: string | null = null;

  /** Lu une fois par connexion : un autre jeton (changement de compte) relit le compte. */
  me(): Observable<Account> {
    const token = this.auth.getToken();
    if (!this.me$ || token !== this.cachedFor) {
      this.cachedFor = token;
      this.me$ = this.http.get<Account>('/api/v1/me').pipe(
        // Un échec n'est pas mis en cache : la prochaine lecture réessaie.
        tap({ error: () => (this.me$ = undefined) }),
        shareReplay(1),
      );
    }
    return this.me$;
  }

  /** Téléphone professionnel et présentation ; le compte mis à jour remplace le cache. */
  update(body: { phone: string | null; bio: string | null }): Observable<Account> {
    return this.http.put<Account>('/api/v1/me', body).pipe(tap((a) => this.remember(a)));
  }

  uploadPhoto(file: File): Observable<Account> {
    const form = new FormData();
    form.append('file', file);
    return this.http.put<Account>('/api/v1/me/photo', form).pipe(tap((a) => this.remember(a)));
  }

  deletePhoto(): Observable<Account> {
    return this.http.delete<Account>('/api/v1/me/photo').pipe(tap((a) => this.remember(a)));
  }

  /** Photo en URL locale (`blob:`), à libérer avec `URL.revokeObjectURL`. */
  photoUrl(): Observable<string> {
    return this.http.get('/api/v1/me/photo', { responseType: 'blob' }).pipe(map((b) => URL.createObjectURL(b)));
  }

  /** Oublie le compte en cache (par exemple après un changement du nom de l'agence). */
  forget(): void {
    this.me$ = undefined;
  }

  private remember(account: Account): void {
    this.cachedFor = this.auth.getToken();
    this.me$ = of(account);
  }
}

/** Initiales d'un nom (« Samira Bennis » → « SB »), « ? » sans nom. */
export function initialsOf(name: string | null | undefined): string {
  const words = (name ?? '').trim().split(/\s+/).filter(Boolean);
  if (!words.length) return '?';
  const first = words[0][0] ?? '';
  const last = words.length > 1 ? words[words.length - 1][0] ?? '' : '';
  return (first + last).toUpperCase();
}
