import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export const MEETING_FEATURE = 'module.meeting';

export type MeetingStatus = 'PLANNED' | 'LIVE' | 'ENDED' | 'CANCELLED';
export type MeetingReply = 'PENDING' | 'ACCEPTED' | 'DECLINED';
export type MeetingLinkKind = 'ANNONCE' | 'DOSSIER';
export type MeetingAttendance = 'PRESENT' | 'EXCUSED' | 'ABSENT';
export type AbsenceReason = 'LEAVE' | 'TRAINING' | 'OTHER';

export interface MeetingSummary {
  id: number;
  title: string;
  startTime: string;
  endTime: string;
  status: MeetingStatus;
  hostId: string;
  hostName: string;
  participantCount: number;
  /** `null` : la personne connectée n'est pas invitée. */
  myReply: MeetingReply | null;
  canEdit: boolean;
  canEnter: boolean;
  /** Fait partie d'une série : chaque semaine se modifie seule. */
  weekly: boolean;
}

export interface MeetingPage {
  content: MeetingSummary[];
  page: number;
  totalPages: number;
  totalElements: number;
  videoReady: boolean;
}

export interface MeetingParticipant {
  id: number;
  userId: string;
  name: string;
  reply: MeetingReply;
  /** `null` : personne n'est entré dans une salle, rien n'est déduit. */
  attendance: MeetingAttendance | null;
}

export interface MeetingAgendaPoint {
  id: number;
  title: string;
  done: boolean;
}

export interface MeetingDecision {
  id: number;
  text: string;
}

export interface MeetingAction {
  id: number;
  title: string;
  assigneeId: string;
  assigneeName: string;
  dueDate: string;
  /** Devenue une tâche : ne se retire plus d'ici. */
  sent: boolean;
  taskId: number | null;
}

export type MeetingActionRequest = Pick<MeetingAction, 'title' | 'assigneeId' | 'dueDate'>;

export interface MeetingLink {
  kind: MeetingLinkKind;
  id: number;
  /** `null` : hors des droits de la personne connectée. */
  title: string | null;
}

export interface MeetingView {
  meeting: MeetingSummary;
  joinCode: string | null;
  participants: MeetingParticipant[];
  agenda: MeetingAgendaPoint[];
  decisions: MeetingDecision[];
  actions: MeetingAction[];
  link: MeetingLink | null;
  canNote: boolean;
  videoReady: boolean;
}

/** Accès personnel à une salle, valable 5 minutes. Dans la salle, une personne s'appelle `p<id>`. */
export interface RoomAccess {
  url: string;
  token: string;
  participants: { id: number; name: string }[];
}

export interface MeetingRequest {
  title: string;
  startTime: string;
  endTime: string;
  participants: string[];
  /** `id` d'un point déjà enregistré : il garde son état. */
  agenda: { id: number | null; title: string }[];
  linkedKind: MeetingLinkKind | null;
  linkedId: number | null;
  /** Nombre de semaines, 2 à 12 ; `null` : une seule réunion. Sans effet quand on modifie. */
  weeks: number | null;
}

export interface Availability {
  userId: string;
  state: 'FREE' | 'BUSY' | 'ABSENT';
  /** Réunion répétée : les semaines suivantes où il est pris. */
  later?: { date: string; state: 'BUSY' | 'ABSENT' }[];
}

export interface Absence {
  id: number;
  userId: string;
  userName: string;
  startDate: string;
  endDate: string;
  /** Absent pour qui n'a pas le droit de le lire. */
  reason?: AbsenceReason;
  canRemove: boolean;
}

export interface AbsenceRequest {
  userId: string;
  startDate: string;
  endDate: string;
  reason: AbsenceReason;
}

/** Déjà prévu pendant l’absence ; `title` nul : hors des droits du lecteur, et `id` aussi pour une réunion. */
export interface Affected {
  id: number | null;
  start: string;
  title: string | null;
}

export interface AbsenceCreated {
  absence: Absence;
  appointments: Affected[];
  meetings: Affected[];
}

/** Réunions d'équipe et absences (SF-32). Chaque écran montre lui-même ses erreurs. */
@Injectable({ providedIn: 'root' })
export class MeetingsApiService {
  private readonly http = inject(HttpClient);
  private readonly meetings = '/api/v1/meetings';
  private readonly absencesUrl = '/api/v1/absences';

  list(view: 'UPCOMING' | 'PAST', page = 0): Observable<MeetingPage> {
    return this.http.get<MeetingPage>(this.meetings, { params: { view, page, size: 20 }, ...silent() });
  }

  get(id: number): Observable<MeetingView> {
    return this.http.get<MeetingView>(`${this.meetings}/${id}`, silent());
  }

  create(request: MeetingRequest): Observable<MeetingView> {
    return this.http.post<MeetingView>(this.meetings, request, silent());
  }

  update(id: number, request: MeetingRequest): Observable<MeetingView> {
    return this.http.put<MeetingView>(`${this.meetings}/${id}`, request, silent());
  }

  cancel(id: number): Observable<MeetingView> {
    return this.http.post<MeetingView>(`${this.meetings}/${id}/cancel`, null, silent());
  }

  /** `confirmTaken` : accepter bien que son créneau soit déjà pris (sinon 409 `MEETING_SLOT_TAKEN`). */
  reply(id: number, reply: MeetingReply, confirmTaken = false): Observable<MeetingView> {
    return this.http.put<MeetingView>(`${this.meetings}/${id}/reply`, confirmTaken ? { reply, confirmTaken } : { reply }, silent());
  }

  /** Commence maintenant avec toute l'équipe active. */
  instant(): Observable<MeetingView> {
    return this.http.post<MeetingView>(`${this.meetings}/instant`, null, silent());
  }

  join(code: string): Observable<{ id: number }> {
    return this.http.post<{ id: number }>(`${this.meetings}/join`, { code }, silent());
  }

  room(id: number): Observable<RoomAccess> {
    return this.http.post<RoomAccess>(`${this.meetings}/${id}/room`, null, silent());
  }

  /** Termine pour tout le monde. */
  end(id: number): Observable<MeetingView> {
    return this.http.post<MeetingView>(`${this.meetings}/${id}/end`, null, silent());
  }

  /** Coupe un micro ; seule la personne peut le rouvrir. */
  mute(id: number, participantId: number): Observable<void> {
    return this.http.post<void>(`${this.meetings}/${id}/participants/${participantId}/mute`, null, silent());
  }

  setDone(id: number, itemId: number, done: boolean): Observable<MeetingAgendaPoint> {
    return this.http.put<MeetingAgendaPoint>(`${this.meetings}/${id}/agenda/${itemId}`, { done }, silent());
  }

  addDecision(id: number, text: string): Observable<MeetingDecision> {
    return this.http.post<MeetingDecision>(`${this.meetings}/${id}/decisions`, { text }, silent());
  }

  removeDecision(id: number, decisionId: number): Observable<void> {
    return this.http.delete<void>(`${this.meetings}/${id}/decisions/${decisionId}`, silent());
  }

  addAction(id: number, request: MeetingActionRequest): Observable<MeetingAction> {
    return this.http.post<MeetingAction>(`${this.meetings}/${id}/actions`, request, silent());
  }

  removeAction(id: number, actionId: number): Observable<void> {
    return this.http.delete<void>(`${this.meetings}/${id}/actions/${actionId}`, silent());
  }

  /** Une tâche par action pas encore envoyée. */
  sendTasks(id: number): Observable<{ created: number }> {
    return this.http.post<{ created: number }>(`${this.meetings}/${id}/actions/tasks`, null, silent());
  }

  /** `except` : la réunion qu'on modifie, qui ne se gêne pas elle-même. */
  availability(start: string, end: string, except?: number, weeks?: number): Observable<Availability[]> {
    let params = new HttpParams().set('start', start).set('end', end);
    if (except) params = params.set('except', except);
    if (weeks) params = params.set('weeks', weeks);
    return this.http.get<Availability[]>(`${this.meetings}/availability`, { params, ...silent() });
  }

  absences(from: string, to: string): Observable<Absence[]> {
    return this.http.get<Absence[]>(this.absencesUrl, { params: { from, to }, ...silent() });
  }

  declareAbsence(request: AbsenceRequest): Observable<AbsenceCreated> {
    return this.http.post<AbsenceCreated>(this.absencesUrl, request, silent());
  }

  removeAbsence(id: number): Observable<void> {
    return this.http.delete<void>(`${this.absencesUrl}/${id}`, silent());
  }
}

function silent(): { context: HttpContext } {
  return { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };
}
