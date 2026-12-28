import { Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import { Observable } from 'rxjs';

export type BuyerMatchStatus = 'NEW' | 'SEEN' | 'DISMISSED';

/** Dossier acheteur dont les critères correspondent à l'annonce. */
export interface BuyerMatch {
  id: number;
  dossierId: number;
  leadName: string | null;
  dossierStatus: string | null;
  score: number;
  reasons: string[];
  alerts: string[];
  status: BuyerMatchStatus;
  createdAt: string | null;
  /** Dernière proposition envoyée au client (null si jamais proposé). */
  pitchedAt: string | null;
  pitchChannel: PitchChannel | null;
  /** Réponse du client à la proposition (null tant qu'il n'a pas répondu). */
  replyIntent: ReplyIntent | null;
  replyExcerpt: string | null;
  replyAt: string | null;
  /** Créneau libre proposé à l'agent quand le client veut visiter. */
  proposedStart: string | null;
  proposedEnd: string | null;
  visitAppointmentId: number | null;
  /** Date du rendez-vous de visite, lue sur le rendez-vous. */
  visitStart?: string | null;
  /** Relance en attente : client sans réponse depuis 24 h, ou client silencieux depuis 3 jours. */
  followUpKind: FollowUpKind | null;
}

export type FollowUpKind = 'AGENT_REPLY_DUE' | 'CLIENT_SILENT';
/** PITCH : proposition ; FOLLOW_UP : relance. */
export type PitchPurpose = 'PITCH' | 'FOLLOW_UP';

export type ReplyIntent = 'VISITE' | 'INTERESSE' | 'NEGOCIATION' | 'QUESTION' | 'PAS_INTERESSE' | 'AUTRE';

export interface VisitPlanResult {
  appointmentId: number;
  startTime: string;
  endTime: string;
  /** Chevauchements avec d'autres rendez-vous de l'agent. */
  warnings: string[];
}

export type PitchChannel = 'WHATSAPP' | 'SMS';
export type PitchLanguage = 'fr' | 'ar' | 'en';

/** Brouillon de message à relire : rien n'est envoyé. */
export interface PitchDraft {
  message: string;
  /** openai, ollama ou modele (texte sans IA). */
  engine: string;
  /** Pourquoi le texte de l'IA a été écarté (chiffre inventé…), sinon null. */
  aiRejection: string | null;
  language: PitchLanguage;
  channel: PitchChannel;
  to: string | null;
  consentStatus: string;
  /** Le client a écrit sur WhatsApp il y a moins de 24 h (null pour SMS). */
  whatsappWindowOpen: boolean | null;
  /** Raisons empêchant l'envoi (vide si l'envoi est possible). */
  blockers: string[];
  warnings: string[];
  maxLength: number;
  pitchedAt: string | null;
  pitchChannel: PitchChannel | null;
  /** Photos envoyables par WhatsApp (vide pour SMS), présélectionnées en premier. */
  photos: PitchPhoto[];
}

export interface PitchPhoto {
  mediaId: number;
  source: 'UPLOAD' | 'URL';
  /** UPLOAD : chemin de l'API (à charger avec le jeton). URL : lien externe. */
  url: string;
  roomType: string | null;
  caption: string | null;
  suggested: boolean;
}

export interface PitchSendResult {
  outboundMessageId: number;
  status: string | null;
  channel: PitchChannel;
  pitchedAt: string;
  photosQueued: number;
}

@Injectable({ providedIn: 'root' })
export class AnnonceBuyerMatchesApiService {
  constructor(private http: HttpClient) {}

  private base(annonceId: number): string {
    return `/api/v1/annonces/${annonceId}/buyer-matches`;
  }

  /** Les correspondances NEW passent à SEEN côté serveur après cette lecture. */
  /** `markSeen` faux : simple aperçu, les nouveaux acheteurs restent « nouveaux ». */
  list(annonceId: number, markSeen = true): Observable<BuyerMatch[]> {
    return this.http.get<BuyerMatch[]>(this.base(annonceId), markSeen ? {} : { params: { markSeen: 'false' } });
  }

  /** Relance le calcul (HTTP 503 si le service IA est indisponible). */
  refresh(annonceId: number): Observable<BuyerMatch[]> {
    return this.http.post<BuyerMatch[]>(`${this.base(annonceId)}/refresh`, null);
  }

  dismiss(annonceId: number, matchId: number): Observable<void> {
    return this.http.post<void>(`${this.base(annonceId)}/${matchId}/dismiss`, null);
  }

  undismiss(annonceId: number, matchId: number): Observable<void> {
    return this.http.delete<void>(`${this.base(annonceId)}/${matchId}/dismiss`);
  }

  /** Brouillon rédigé par l'IA (ou un modèle sans IA) : rien n'est envoyé. */
  draftPitch(
    annonceId: number,
    matchId: number,
    language: PitchLanguage,
    channel: PitchChannel,
    purpose: PitchPurpose = 'PITCH',
    write = true,
  ): Observable<PitchDraft> {
    let params = new HttpParams().set('language', language).set('channel', channel).set('purpose', purpose);
    // Un texte est déjà prêt : seulement les contrôles d'envoi, sans appel au modèle.
    if (!write) params = params.set('write', false);
    return this.http.post<PitchDraft>(`${this.base(annonceId)}/${matchId}/pitch/draft`, null, { params });
  }

  /** Relance faite en dehors d'Atlas (téléphone…) : ferme le rappel. */
  followUpDone(annonceId: number, matchId: number): Observable<void> {
    return this.http.post<void>(`${this.base(annonceId)}/${matchId}/follow-up/done`, null);
  }

  /** Prochain créneau ouvré libre de l'agent connecté ; null si aucun. */
  visitSlot(annonceId: number, matchId: number): Observable<{ startTime: string; endTime: string } | null> {
    return this.http.get<{ startTime: string; endTime: string } | null>(`${this.base(annonceId)}/${matchId}/visit-slot`,
      { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
  }

  /** Crée le rendez-vous de visite (heures locales, format ISO sans fuseau). */
  planVisit(
    annonceId: number,
    matchId: number,
    body: { startTime: string; endTime: string; location?: string; notes?: string; confirmOutsideHours?: boolean },
  ): Observable<VisitPlanResult> {
    return this.http.post<VisitPlanResult>(`${this.base(annonceId)}/${matchId}/visit`, body, { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) });
  }

  /** Envoie le message relu et validé par l'agent. */
  sendPitch(
    annonceId: number,
    matchId: number,
    body: { message: string; channel: PitchChannel; language: PitchLanguage; mediaIds?: number[]; purpose?: PitchPurpose },
  ): Observable<PitchSendResult> {
    return this.http.post<PitchSendResult>(`${this.base(annonceId)}/${matchId}/pitch/send`, body);
  }
}
