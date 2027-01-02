import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { MessageQuotaStatus, PlatformRow } from './billing-api.service';
import type { FeatureStatus } from './feature.service';
import type { AnnonceReportOrigin, AnnonceReportReason, AnnonceReportResolution } from './annonce-report-api.service';
import type { SupportAccessView } from './support-access';

export type OrganizationType = 'AGENCY' | 'OWNER' | 'PLATFORM';

export interface PlatformOrganization {
  orgId: string;
  name: string;
  type: OrganizationType;
  city: string | null;
  verified: boolean;
  createdAt: string;
  suspendedAt: string | null;
}

export interface JournalEntry {
  id: number;
  occurredAt: string;
  actorId: string;
  actorName: string;
  action: string;
  orgId: string | null;
  target: string | null;
  reason: string | null;
}

/**
 * Assistant du portail commun, piloté par l'équipe Atlas (SF-33, EX-AGT-110).
 * `serverEnabled` : le coupe-circuit du serveur ; coupé, l'assistant ne travaille nulle part.
 * `saved` : faux tant que rien n'a été enregistré ici, les réglages du serveur valent alors.
 */
export interface PortalAssistantSettings {
  enabled: boolean;
  serverEnabled: boolean;
  running: boolean;
  dailyCap: number;
  /** En dirhams ; `null` tant qu'il n'est pas réglé. */
  monthlyBudget: number | null;
  reservedCentimes?: number;
  budgetReached?: boolean;
  openedToday: number;
  saved: boolean;
  changedBy: string | null;
  changedAt: string | null;
}

export interface PortalAssistantChange {
  enabled?: boolean;
  dailyCap?: number;
  monthlyBudget?: number;
}

export interface PlatformPage<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
}

export interface AgencyMember {
  userId: string;
  name: string | null;
  email: string | null;
  role: 'ADMIN' | 'MANAGER' | 'AGENT' | null;
  enabled: boolean;
}

export interface AgencySheet {
  organization: PlatformOrganization;
  contact: { address: string | null; phone: string | null; email: string | null; website: string | null };
  verification: {
    status: 'NONE' | 'PENDING' | 'REJECTED' | 'VERIFIED';
    rc: string | null;
    ice: string | null;
    contact: string | null;
    requestedAt: string | null;
    note: string | null;
  };
  /** null : organisation non facturée. */
  subscription: PlatformRow | null;
  usage: {
    members: number;
    dossiers: number;
    dossiersLast30Days: number;
    publishedListings: number;
    messagesLast30Days: number;
    lastDossierActivity: string | null;
  } | null;
  modules: FeatureStatus[];
  messages: MessageQuotaStatus;
  /** custom null : limite standard. */
  requestLimit: { custom: number | null; standard: number };
  members: AgencyMember[];
  /** Faux : annuaire injoignable, liste tirée des dossiers. */
  membersFromDirectory: boolean;
  /** Démo gagnée d'où l'agence a été créée, avec le profil saisi ; absent sinon (SF-04). */
  demo?: { dossierId: number; profile: DemoProfile } | null;
}

/** Profil saisi dans le formulaire de démo de la vitrine (SF-04, EX-DEM-004). */
export interface DemoProfile {
  city?: string;
  actorType?: string;
  teamSize?: string;
  listingVolume?: string;
  desiredPlan?: string;
  needs?: string[];
}

/** Fiche proposée pour l'agence d'une demande de démo (SF-04, EX-DEM-026). */
export interface DemoAgencyDraft {
  dossierId: number;
  statusCode: string;
  won: boolean;
  /** Toujours vide : le formulaire de démo ne demande pas le nom de l'agence. */
  name: string | null;
  city: string | null;
  phone: string | null;
  email: string | null;
  adminFirstName: string | null;
  adminLastName: string | null;
  profile: DemoProfile;
  /** Rempli : l'agence de cette démo existe déjà. */
  agencyOrgId: string | null;
  agencyName: string | null;
}

export interface NewAgency {
  name: string;
  city: string;
  phone: string;
  contactEmail: string;
  adminFirstName: string;
  adminLastName: string;
  adminEmail: string;
  requestId: number | null;
  /** Démo gagnée d'où vient l'agence (SF-04). */
  demoDossierId?: number | null;
}

export interface CreatedAgency {
  orgId: string;
  name: string;
  adminUserId: string;
  invitationSent: boolean;
}

export type AgencyRequestStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED';

export interface AgencyRequestRow {
  id: number;
  agencyName: string;
  city: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  teamSize: string | null;
  message: string | null;
  status: AgencyRequestStatus;
  decisionNote: string | null;
  decidedAt: string | null;
  orgId: string | null;
  createdAt: string;
}

/** Signalement d'un visiteur, vu par l'équipe Atlas. */
export interface ListingReport {
  id: number;
  reasonCode: AnnonceReportReason;
  comment: string | null;
  reporterEmail: string | null;
  status: 'OPEN' | 'CLOSED';
  resolution: AnnonceReportResolution | null;
  resolutionComment: string | null;
  closedByAtlas: boolean;
  closedAt: string | null;
  createdAt: string;
  /** La fiche de l'annonce, ou la fenêtre de l'assistant du portail (SF-33, EX-AGT-114). */
  origin?: AnnonceReportOrigin;
}

export interface ReportedListing {
  annonceId: number;
  title: string;
  city: string | null;
  price: number | null;
  status: 'DRAFT' | 'PUBLISHED' | 'SUSPENDED' | 'ARCHIVED';
  orgId: string;
  organizationName: string;
  privateOwner: boolean;
  /** Suspendue par Atlas depuis cette date ; null sinon. */
  heldAt: string | null;
  holdMessage: string | null;
  reports: ListingReport[];
}

export type TodoKind =
  'AGENCY_VERIFICATION' | 'PROPERTY_VERIFICATION' | 'LISTING_REVIEW' | 'REPORT' | 'AGENCY_REQUEST' | 'TRANSFER' | 'TRIAL_ENDING' | 'NEUTRALITY_GAP';

export interface TodoItem {
  kind: TodoKind;
  orgId: string | null;
  targetId: number | null;
  title: string | null;
  detail: string | null;
  since: string | null;
  deadline: string | null;
  amountCents: number | null;
  reference: string | null;
}

export interface PlatformTodo {
  items: TodoItem[];
  /** Tout est compté, même au-delà des lignes renvoyées. */
  counts: Partial<Record<TodoKind, number>>;
}

/** Un annonceur du portail commun : une agence, ou les particuliers comptés ensemble (`owners`). Parts et écart en points, arrondis. */
export interface NeutralityRow {
  advertiser: string;
  name: string;
  owners: boolean;
  cited: number;
  handoffs: number;
  refused: number;
  citedShare: number;
  handoffShare: number;
  gap: number;
  beyond: boolean;
}

/** Neutralité entre annonceurs sur le portail commun (EX-AGT-111) ; `measured` : assez de visiteurs transmis pour juger les parts. */
export interface PortalAssistantNeutrality {
  days: number;
  threshold: number;
  minHandoffs: number;
  cited: number;
  handoffs: number;
  refused: number;
  measured: boolean;
  beyond: boolean;
  rows: NeutralityRow[];
}

export interface AgencyAssistantVolume {
  orgId: string;
  name: string;
  assistant: 'ON' | 'ON_NO_AI' | 'OFF';
  conversations: number;
  handoffs: number;
  refused: number;
  aiRequests: number;
  aiFailures: number;
}

/** Volumes et coûts (EX-AGT-112) : des nombres, jamais un contenu. `total` compte aussi les agences au-delà de celles rendues. */
export interface PortalAssistantVolumes {
  days: number;
  common: { conversations: number; handoffs: number; refused: number };
  agencies: AgencyAssistantVolume[];
  total: number;
}

/** Réglage du serveur : rempli ou non, jamais sa valeur. */
export interface SettingStatus {
  key: string;
  ready: boolean;
  settings: string[];
}

export interface AgencyRequestForm {
  agencyName: string;
  city: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  teamSize: string;
  message: string;
  consent: boolean;
}

/** L'écran montre lui-même l'erreur. */
const silent = () => ({ context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });

/** Console de la plateforme (SF-26), réservée à SUPER_ADMIN ; seule la demande d'agence est publique. */
@Injectable({ providedIn: 'root' })
export class PlatformApiService {
  private readonly http = inject(HttpClient);

  organizations(f: { q?: string; type?: string; suspended?: boolean; page?: number }): Observable<PlatformPage<PlatformOrganization>> {
    return this.http.get<PlatformPage<PlatformOrganization>>('/api/v1/admin/organizations', { params: params(f) });
  }

  suspend(orgId: string, reason: string): Observable<PlatformOrganization> {
    return this.http.post<PlatformOrganization>(`/api/v1/admin/organizations/${encodeURIComponent(orgId)}/suspend`, { reason });
  }

  reactivate(orgId: string, reason: string): Observable<PlatformOrganization> {
    return this.http.post<PlatformOrganization>(`/api/v1/admin/organizations/${encodeURIComponent(orgId)}/reactivate`, { reason });
  }

  testPortalAssistant(): Observable<{question:string; expected:string; passed:boolean}[]> {
    return this.http.post<{question:string; expected:string; passed:boolean}[]>('/api/v1/admin/portal-assistant/test-runs', {}, silent());
  }

  portalAssistant(): Observable<PortalAssistantSettings> {
    return this.http.get<PortalAssistantSettings>('/api/v1/admin/portal-assistant', silent());
  }

  /** Une valeur absente n'est pas touchée. Chaque changement est inscrit au journal de la plateforme. */
  setPortalAssistant(change: PortalAssistantChange): Observable<PortalAssistantSettings> {
    return this.http.put<PortalAssistantSettings>('/api/v1/admin/portal-assistant', change, silent());
  }

  portalAssistantNeutrality(): Observable<PortalAssistantNeutrality> {
    return this.http.get<PortalAssistantNeutrality>('/api/v1/admin/portal-assistant/neutrality', silent());
  }

  portalAssistantVolumes(): Observable<PortalAssistantVolumes> {
    return this.http.get<PortalAssistantVolumes>('/api/v1/admin/portal-assistant/volumes', silent());
  }

  journal(f: { orgId?: string; action?: string; page?: number }): Observable<PlatformPage<JournalEntry>> {
    return this.http.get<PlatformPage<JournalEntry>>('/api/v1/admin/journal', { params: params(f) });
  }

  todo(): Observable<PlatformTodo> {
    return this.http.get<PlatformTodo>('/api/v1/admin/todo', silent());
  }

  settingsStatus(): Observable<SettingStatus[]> {
    return this.http.get<SettingStatus[]>('/api/v1/admin/settings-status', silent());
  }

  /** null : retour à la limite standard. */
  setRequestLimit(orgId: string, requestsPerMinute: number | null): Observable<AgencySheet> {
    return this.http.put<AgencySheet>(`/api/v1/admin/agencies/${encodeURIComponent(orgId)}/request-limit`, { requestsPerMinute }, silent());
  }

  addMessagePacks(orgId: string, count: number): Observable<MessageQuotaStatus> {
    return this.http.post<MessageQuotaStatus>(`/api/v1/admin/message-quota/${encodeURIComponent(orgId)}/packs`, { count }, silent());
  }

  setMessageModes(orgId: string, modes: { whatsapp?: 'AGENCY' | 'ATLAS'; sms?: 'AGENCY' | 'ATLAS' }): Observable<MessageQuotaStatus> {
    return this.http.put<MessageQuotaStatus>(`/api/v1/admin/message-quota/${encodeURIComponent(orgId)}/mode`, modes, silent());
  }

  agency(orgId: string): Observable<AgencySheet> {
    return this.http.get<AgencySheet>(`/api/v1/admin/agencies/${encodeURIComponent(orgId)}`, silent());
  }

  /** Fiche proposée pour l'agence d'une demande de démo, et l'agence déjà créée s'il y en a une. */
  agencyFromDemo(dossierId: number): Observable<DemoAgencyDraft> {
    return this.http.get<DemoAgencyDraft>(`/api/v1/admin/agencies/from-demo/${dossierId}`, silent());
  }

  createAgency(agency: NewAgency): Observable<CreatedAgency> {
    return this.http.post<CreatedAgency>('/api/v1/admin/agencies', agency, silent());
  }

  sendInvitation(orgId: string, userId: string): Observable<void> {
    return this.http
      .post(`/api/v1/admin/agencies/${encodeURIComponent(orgId)}/members/${encodeURIComponent(userId)}/invitation`, {}, silent())
      .pipe(map(() => undefined));
  }

  setModule(orgId: string, key: string, enabled: boolean): Observable<unknown> {
    return this.http.put(`/api/v1/admin/white-label/${encodeURIComponent(orgId)}/features/${encodeURIComponent(key)}`, null, {
      params: { enabled }, ...silent(),
    });
  }

  requests(f: { status?: string; page?: number }): Observable<PlatformPage<AgencyRequestRow>> {
    return this.http.get<PlatformPage<AgencyRequestRow>>('/api/v1/admin/agency-requests', { params: params(f) });
  }

  request(id: number): Observable<AgencyRequestRow> {
    return this.http.get<AgencyRequestRow>(`/api/v1/admin/agency-requests/${id}`, silent());
  }

  rejectRequest(id: number, reason: string): Observable<AgencyRequestRow> {
    return this.http.post<AgencyRequestRow>(`/api/v1/admin/agency-requests/${id}/reject`, { reason }, silent());
  }

  /** Formulaire public de la page d'inscription. */
  submitRequest(form: AgencyRequestForm): Observable<void> {
    return this.http.post<void>('/api/v1/portal/agency-requests', form, silent());
  }

  reportedListings(f: { view: string; page?: number }): Observable<PlatformPage<ReportedListing>> {
    return this.http.get<PlatformPage<ReportedListing>>('/api/v1/admin/reported-listings', { params: params(f) });
  }

  /** Le message est lu par l'annonceur. */
  suspendListing(annonceId: number, reason: string): Observable<ReportedListing> {
    return this.http.post<ReportedListing>(`/api/v1/admin/reported-listings/${annonceId}/suspend`, { reason }, silent());
  }

  dismissReports(annonceId: number, reason: string): Observable<ReportedListing> {
    return this.http.post<ReportedListing>(`/api/v1/admin/reported-listings/${annonceId}/dismiss`, { reason }, silent());
  }

  releaseListing(annonceId: number, reason: string): Observable<ReportedListing> {
    return this.http.post<ReportedListing>(`/api/v1/admin/reported-listings/${annonceId}/release`, { reason }, silent());
  }

  openSupport(orgId: string, reason: string): Observable<SupportAccessView> {
    return this.http.post<SupportAccessView>('/api/v1/admin/support-access', { orgId, reason }, silent());
  }

  /** Accès encore ouvert de cette personne, null sinon (204). */
  currentSupport(): Observable<SupportAccessView | null> {
    return this.http.get<SupportAccessView | null>('/api/v1/admin/support-access/current', silent());
  }

  closeSupport(): Observable<SupportAccessView> {
    return this.http.post<SupportAccessView>('/api/v1/admin/support-access/close', {}, silent());
  }
}

/** Un filtre vide n'est pas envoyé. */
function params(filters: Record<string, string | number | boolean | undefined>): HttpParams {
  return Object.entries(filters).reduce(
    (p, [key, value]) => (value === undefined || value === '' ? p : p.set(key, value)),
    new HttpParams(),
  );
}
