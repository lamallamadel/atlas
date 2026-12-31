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
  /** Nom réservé à la personne qui l'a saisi, aux managers et à l'administrateur. */
  confidential: boolean;
  /** Archivé (SF-03) : hors de la liste et des propositions, rien n'est effacé. */
  archivedAt?: string | null;
}

/** Personne pas encore qualifiée ; le travail se fait sur son dossier. */
export interface Lead {
  dossierId: number;
  name: string | null;
  phone: string | null;
  email: string | null;
  leadSource: string | null;
  source: string | null;
  statusCode: string | null;
  agent: string | null;
  createdAt: string;
}

export type DealState = 'OPEN' | 'WON' | 'LOST';

/** Affaire que l'agence essaie de conclure ; son statut est celui du dossier. */
export interface Opportunity {
  id: number;
  kind: DealKind;
  dossierId: number;
  name: string | null;
  statusCode: string | null;
  agent: string | null;
  createdAt: string;
}

/** Bien confié à l'agence hors de la bourse d'Atlas. */
export type EntrustOrigin = 'ATLAS' | 'PAPER' | 'VERBAL';

export interface PropertyOwner {
  id: number;
  contactId: number | null;
  /** Absent si le propriétaire est anonyme, ou confidentiel pour vous. */
  name: string | null;
  confidential: boolean;
  share: number | null;
}

export interface Entrustment {
  entrusted: boolean;
  /** Absent quand personne ne l'a dit, par exemple après un import. */
  origin: EntrustOrigin | null;
  agent: string | null;
  /** Absent si le dossier du bien est hors de vos droits. */
  dossierId: number | null;
  owners: PropertyOwner[];
}

export interface OwnerRequest {
  name: string | null;
  phone: string | null;
  email: string | null;
  share: number | null;
  confidential: boolean;
}

export interface ContactPatch {
  confidential?: boolean;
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
  /** Titre du bien, ou son quartier et sa ville. */
  property?: string | null;
  /** Agent qui suit le dossier de l'affaire. */
  agent?: string | null;
}

/** Accès du client à son espace : un lien valable, des liens expirés ou retirés, ou aucun. */
export interface ClientSpaceAccess { state: 'ACTIVE' | 'EXPIRED' | 'NONE'; until: string | null }

export interface Customer {
  id: number;
  displayName: string | null;
  active: boolean;
  contacts: { contactId: number; displayName: string | null; role: CustomerRole }[];
  accounts: CustomerAccount[];
  space?: ClientSpaceAccess | null;
}

export interface Company { id: number; name: string; ice: string | null; rcNumber: string | null }

export interface CompanySheet { company: Company; contacts: Contact[] }

export interface CompanyRequest { name: string; ice: string; rcNumber: string }

export type CampaignChannel = 'EVENT' | 'SOCIAL_MEDIA' | 'PORTAL' | 'ADVERTISING' | 'WEB' | 'PHONE' | 'REFERRAL' | 'WALK_IN' | 'OTHER';
export type CampaignGoalMetric = 'LEADS' | 'QUALIFIED' | 'WON';
export type CampaignState = 'ACTIVE' | 'UPCOMING' | 'ENDED';
export type CampaignLeadFilter = 'ALL' | 'QUALIFIED' | 'WON' | 'LOST';

/** Chiffres comptés sur les dossiers visibles de la personne. Le budget n'est rendu qu'aux managers. */
export interface Campaign {
  id: number;
  name: string;
  startsOn: string | null;
  endsOn: string | null;
  state: CampaignState;
  channel: CampaignChannel | null;
  goalMetric: CampaignGoalMetric | null;
  goalTarget: number | null;
  budget: number | null;
  leads: number;
  qualified: number;
  won: number;
}

/** Qui peut recevoir la relance d'une campagne, et pourquoi les autres non. */
export interface CampaignAudience {
  total: number;
  ready: number;
  example: string | null;
  excluded: { text: string; count: number }[];
}

export interface CampaignRequest {
  name: string;
  startsOn: string | null;
  endsOn: string | null;
  channel: CampaignChannel | null;
  goalMetric: CampaignGoalMetric | null;
  goalTarget: number | null;
  budget: number | null;
  /** Contacts à inscrire dès la création. */
  contactIds?: number[];
}

/** Limite du niveau de l'agence sur les campagnes en cours ou à venir ; `max` à -1 : sans limite. */
export interface CampaignLimit { max: number; open: number; reached: boolean; message: string | null }

/** Chiffres clés de toutes les campagnes, puis décompte par état de celles qui répondent aux filtres. */
export interface CampaignSummary {
  campaigns: number;
  active: number;
  leads: number;
  qualified: number;
  won: number;
  matching: number;
  matchingActive: number;
  matchingUpcoming: number;
  matchingEnded: number;
  channels: CampaignChannel[];
  limit: CampaignLimit;
}

/** Ce qu'un canal a rapporté ; budget et leads des campagnes à budget pour les managers seulement. */
export interface CampaignChannelRow {
  channel: CampaignChannel | null;
  campaigns: number;
  leads: number;
  qualified: number;
  won: number;
  budget: number | null;
  paidLeads: number | null;
}

export interface CampaignLead {
  dossierId: number;
  client: string | null;
  caseType: string | null;
  statusCode: string | null;
  status: string | null;
  qualified: boolean;
  agent: string | null;
  receivedAt: string;
}

export interface CampaignSend { sentAt: string; language: string; by: string | null; queued: number; refused: number }

export interface CampaignOverview {
  steps: { statusCode: string | null; status: string | null; leads: number }[];
  agents: { name: string | null; leads: number; qualified: number; won: number }[];
  latest: CampaignLead[];
  contacts: number;
  lastSend: CampaignSend | null;
}

export interface CampaignLeads { page: PeoplePage<CampaignLead>; all: number; qualified: number; won: number; lost: number }

/** Contact inscrit ou à inscrire, avec son accord pour recevoir des propositions. */
export interface CampaignContact { id: number; displayName: string | null; phone: string | null; email: string | null; consentConfirmed: boolean }

export interface ContactSheet {
  contact: Contact;
  company: Company | null;
  dossiers: { id: number; caseType: string | null; statusCode: string | null; agent: string | null; createdAt: string }[];
  customers: Customer[];
  roles: { dossierId: number; role: string; from: string; to: string | null }[];
}

export interface Deal {
  converted: boolean;
  kind: DealKind | null;
  contact: Contact | null;
  others: { contact: Contact; role: string }[];
  accounts: CustomerAccount[];
  /** Contacts déjà connus qui ont le même téléphone ou le même e-mail. */
  candidates: Contact[];
  /** Faux pour un mandat : il ne vient pas d'un lead. */
  fromLead: boolean;
  campaign: { id: number; name: string } | null;
  /** Bien, prix (MAD) et date d'une affaire gagnée. */
  sale?: { annonceId: number | null; title: string | null; finalPrice: number; closedOn: string } | null;
}

export interface PeoplePage<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/** Fiche à corriger : un contact (contactId) ou la personne d'un dossier pas encore qualifié (dossierId). */
export interface UnreadablePhone { contactId: number | null; dossierId: number | null; name: string | null; phone: string }
export interface UnreadablePhones { total: number; items: UnreadablePhone[] }

@Injectable({ providedIn: 'root' })
export class PeopleApiService {
  private readonly http = inject(HttpClient);
  /** Les écrans affichent eux-mêmes leurs erreurs. */
  private readonly silent = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

  /** Numéros qu'Atlas ne sait pas lire, gardés tels quels, à corriger (SF-31, EX-QDD-014 ; administrateur). */
  unreadablePhones(): Observable<UnreadablePhones> {
    return this.http.get<UnreadablePhones>('/api/v1/contacts/unreadable-phones', this.silent);
  }

  contacts(q: string, page: number, archived = false): Observable<PeoplePage<Contact>> {
    const params = this.params(q, page);
    return this.http.get<PeoplePage<Contact>>('/api/v1/contacts', { ...this.silent, params: archived ? params.set('archived', true) : params });
  }

  archiveContact(id: number): Observable<Contact> {
    return this.http.post<Contact>(`/api/v1/contacts/${id}/archive`, null, this.silent);
  }

  restoreContact(id: number): Observable<Contact> {
    return this.http.post<Contact>(`/api/v1/contacts/${id}/restore`, null, this.silent);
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

  leads(q: string, page: number): Observable<PeoplePage<Lead>> {
    return this.http.get<PeoplePage<Lead>>('/api/v1/leads', { ...this.silent, params: this.params(q, page) });
  }

  opportunities(q: string, state: DealState, kind: DealKind | null, page: number): Observable<PeoplePage<Opportunity>> {
    let params = this.params(q, page).set('state', state);
    if (kind) params = params.set('kind', kind);
    return this.http.get<PeoplePage<Opportunity>>('/api/v1/opportunities', { ...this.silent, params });
  }

  campaigns(q: string, page: number, size = 20, state: CampaignState | null = null, channel: CampaignChannel | null = null): Observable<PeoplePage<Campaign>> {
    let params = this.params(q, page).set('size', size);
    if (state) params = params.set('state', state);
    if (channel) params = params.set('channel', channel);
    return this.http.get<PeoplePage<Campaign>>('/api/v1/campaigns', { ...this.silent, params });
  }

  campaignSummary(q = '', channel: CampaignChannel | null = null): Observable<CampaignSummary> {
    let params = new HttpParams().set('q', q);
    if (channel) params = params.set('channel', channel);
    return this.http.get<CampaignSummary>('/api/v1/campaigns/summary', { ...this.silent, params });
  }

  campaignChannels(): Observable<CampaignChannelRow[]> {
    return this.http.get<CampaignChannelRow[]>('/api/v1/campaigns/channels', this.silent);
  }

  /** Contacts qu'on peut inscrire ; `campaignId` écarte ceux qui le sont déjà. */
  campaignCandidates(q: string, campaignId: number | null = null, size = 10): Observable<PeoplePage<CampaignContact>> {
    let params = new HttpParams().set('q', q).set('size', size);
    if (campaignId !== null) params = params.set('campaignId', campaignId);
    return this.http.get<PeoplePage<CampaignContact>>('/api/v1/campaigns/candidates', { ...this.silent, params });
  }

  campaign(id: number): Observable<Campaign> {
    return this.http.get<Campaign>(`/api/v1/campaigns/${id}`, this.silent);
  }

  campaignOverview(id: number): Observable<CampaignOverview> {
    return this.http.get<CampaignOverview>(`/api/v1/campaigns/${id}/overview`, this.silent);
  }

  campaignLeads(id: number, filter: CampaignLeadFilter, page: number, size = 10): Observable<CampaignLeads> {
    return this.http.get<CampaignLeads>(`/api/v1/campaigns/${id}/leads`, { ...this.silent, params: new HttpParams().set('filter', filter).set('page', page).set('size', size) });
  }

  /** Sans identifiant : création. */
  saveCampaign(id: number | null, request: CampaignRequest): Observable<Campaign> {
    return id === null
      ? this.http.post<Campaign>('/api/v1/campaigns', request, this.silent)
      : this.http.put<Campaign>(`/api/v1/campaigns/${id}`, request, this.silent);
  }

  campaignContacts(id: number, page: number, size = 10): Observable<PeoplePage<CampaignContact>> {
    return this.http.get<PeoplePage<CampaignContact>>(`/api/v1/campaigns/${id}/contacts`, { ...this.silent, params: this.params('', page).set('size', size) });
  }

  /** Part des inscrits dont l'accord est confirmé ; `confirmed` vide au-delà de 500 inscrits. */
  campaignConsents(id: number): Observable<{ total: number; confirmed: number | null }> {
    return this.http.get<{ total: number; confirmed: number | null }>(`/api/v1/campaigns/${id}/contacts/consents`, this.silent);
  }

  enrol(id: number, contactId: number): Observable<void> {
    return this.http.put<void>(`/api/v1/campaigns/${id}/contacts/${contactId}`, null, this.silent);
  }

  unenrol(id: number, contactId: number): Observable<void> {
    return this.http.delete<void>(`/api/v1/campaigns/${id}/contacts/${contactId}`, this.silent);
  }

  campaignSends(id: number): Observable<CampaignSend[]> {
    return this.http.get<CampaignSend[]>(`/api/v1/campaigns/${id}/messages/sends`, this.silent);
  }

  campaignAudience(id: number, language: string): Observable<CampaignAudience> {
    return this.http.get<CampaignAudience>(`/api/v1/campaigns/${id}/messages/audience`, { ...this.silent, params: new HttpParams().set('language', language) });
  }

  sendCampaign(id: number, language: string, expected: number): Observable<{ sent: number; failed: number }> {
    return this.http.post<{ sent: number; failed: number }>(`/api/v1/campaigns/${id}/messages`, { language, expected }, this.silent);
  }

  chooseCampaign(dossierId: number, campaignId: number | null): Observable<Deal> {
    return this.http.put<Deal>(`/api/v1/dossiers/${dossierId}/deal/campaign`, { campaignId }, this.silent);
  }

  companies(q: string, page: number): Observable<PeoplePage<Company>> {
    return this.http.get<PeoplePage<Company>>('/api/v1/companies', { ...this.silent, params: this.params(q, page) });
  }

  company(id: number): Observable<CompanySheet> {
    return this.http.get<CompanySheet>(`/api/v1/companies/${id}`, this.silent);
  }

  /** Sans identifiant : création. */
  saveCompany(id: number | null, request: CompanyRequest): Observable<Company> {
    return id === null
      ? this.http.post<Company>('/api/v1/companies', request, this.silent)
      : this.http.put<Company>(`/api/v1/companies/${id}`, request, this.silent);
  }

  chooseCompany(contactId: number, companyId: number | null): Observable<ContactSheet> {
    return this.http.put<ContactSheet>(`/api/v1/contacts/${contactId}/company`, { companyId }, this.silent);
  }

  entrustment(annonceId: number): Observable<Entrustment> {
    return this.http.get<Entrustment>(this.entrustmentUrl(annonceId), this.silent);
  }

  entrust(annonceId: number, origin: EntrustOrigin): Observable<Entrustment> {
    return this.http.put<Entrustment>(this.entrustmentUrl(annonceId), { origin }, this.silent);
  }

  addOwner(annonceId: number, owner: OwnerRequest): Observable<Entrustment> {
    return this.http.post<Entrustment>(`${this.entrustmentUrl(annonceId)}/owners`, owner, this.silent);
  }

  removeOwner(annonceId: number, ownerId: number): Observable<Entrustment> {
    return this.http.delete<Entrustment>(`${this.entrustmentUrl(annonceId)}/owners/${ownerId}`, this.silent);
  }

  private entrustmentUrl(annonceId: number): string {
    return `/api/v1/annonces/${annonceId}/entrustment`;
  }

  private params(q: string, page: number): HttpParams {
    const params = new HttpParams().set('page', page);
    return q.trim() ? params.set('q', q.trim()) : params;
  }
}
