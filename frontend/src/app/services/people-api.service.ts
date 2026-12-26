import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Contacts, clients et comptes de l'agence (ADR 0015). */
export type AccountKind = 'SALE' | 'PURCHASE' | 'MANAGEMENT' | 'TENANCY';
export type AccountStatus = 'OPEN' | 'ACTIVE' | 'SUSPENDED' | 'CLOSED';
export type DealKind = 'PURCHASE' | 'RENTAL' | 'MANDATE' | 'B2B';
export type CustomerRole = 'HOLDER' | 'CO_HOLDER' | 'REPRESENTATIVE';

export interface Contact {
  id: number;
  displayName: string | null;
  firstName: string | null;
  lastName: string | null;
  phone: string | null;
  email: string | null;
  address: string | null;
  createdAt: string;
}

export interface ContactPatch {
  displayName?: string;
  phone?: string;
  email?: string;
  address?: string;
}

export interface CustomerAccount {
  id: number;
  kind: AccountKind;
  status: AccountStatus;
  dossierId: number | null;
  openedAt: string;
  closedAt: string | null;
  closeReason: string | null;
  /** États vers lesquels le compte peut passer. */
  next: AccountStatus[];
}

export interface Customer {
  id: number;
  displayName: string | null;
  active: boolean;
  contacts: { contactId: number; displayName: string | null; role: CustomerRole }[];
  accounts: CustomerAccount[];
}

export interface ContactSheet {
  contact: Contact;
  dossiers: { id: number; caseType: string | null; statusCode: string | null; agent: string | null; createdAt: string }[];
  customers: Customer[];
}

export interface Deal {
  converted: boolean;
  kind: DealKind | null;
  contact: Contact | null;
  others: { contact: Contact; role: string }[];
  accounts: CustomerAccount[];
  /** Contacts déjà connus qui ont le même téléphone ou le même e-mail. */
  candidates: Contact[];
}

export interface PeoplePage<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

@Injectable({ providedIn: 'root' })
export class PeopleApiService {
  private readonly http = inject(HttpClient);
  /** Les écrans affichent eux-mêmes leurs erreurs. */
  private readonly silent = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

  contacts(q: string, page: number): Observable<PeoplePage<Contact>> {
    return this.http.get<PeoplePage<Contact>>('/api/v1/contacts', { ...this.silent, params: this.params(q, page) });
  }

  contact(id: number): Observable<ContactSheet> {
    return this.http.get<ContactSheet>(`/api/v1/contacts/${id}`, this.silent);
  }

  updateContact(id: number, patch: ContactPatch): Observable<Contact> {
    return this.http.patch<Contact>(`/api/v1/contacts/${id}`, patch, this.silent);
  }

  customers(q: string, page: number): Observable<PeoplePage<Customer>> {
    return this.http.get<PeoplePage<Customer>>('/api/v1/customers', { ...this.silent, params: this.params(q, page) });
  }

  changeAccountStatus(id: number, status: AccountStatus, reason?: string): Observable<CustomerAccount> {
    return this.http.post<CustomerAccount>(`/api/v1/accounts/${id}/status`, { status, reason }, this.silent);
  }

  deal(dossierId: number): Observable<Deal> {
    return this.http.get<Deal>(`/api/v1/dossiers/${dossierId}/deal`, this.silent);
  }

  chooseContact(dossierId: number, contactId: number): Observable<Deal> {
    return this.http.put<Deal>(`/api/v1/dossiers/${dossierId}/deal/contact`, { contactId }, this.silent);
  }

  private params(q: string, page: number): HttpParams {
    const params = new HttpParams().set('page', page);
    return q.trim() ? params.set('q', q.trim()) : params;
  }
}
