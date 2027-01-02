import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, shareReplay, tap } from 'rxjs';

/** Réponse de `GET /api/v1/portal/assistant/config`. */
export interface PortalAssistantConfig {
  enabled: boolean;
  /** ATLAS sur le portail commun, AGENCY sur le domaine propre d'une agence. */
  mode: 'ATLAS' | 'AGENCY' | null;
  /** Lot 1 : toujours faux, aucun modèle n'est appelé. */
  ai: boolean;
  agencyKey: string | null;
  agencyName: string | null;
  /**
   * Langues dans lesquelles l'assistant parle, le français d'abord (SF-33, EX-AGT-047). Sur le
   * domaine d'une agence, celles que son administrateur a réglées ; absent, toutes celles du portail.
   */
  languages?: string[];
}

export interface AssistantCriteria {
  transaction?: 'SALE' | 'RENT' | null;
  city?: string | null;
  district?: string | null;
  budgetMax?: number | null;
  rooms?: number | null;
}

/** Questions qu'un choix de la fenêtre pose sur une annonce. */
export type AssistantTopic = 'PRICE' | 'SURFACE' | 'DISTRICT' | 'FEATURES' | 'OTHER' | 'ADDRESS' | 'NEGOTIATION' | 'VISIT';

/**
 * Une étape de la conversation sur une annonce. Le navigateur n'envoie aucune phrase de
 * l'assistant : le serveur réécrit ses réponses d'après la fiche publiée. Seul `text`, saisi par
 * le visiteur, est repris tel quel et marqué comme tel dans le dossier.
 */
export interface AssistantStep {
  kind: 'QUESTION' | 'TEXT';
  annonceId: number;
  /** QUESTION : le sujet choisi. */
  topic?: AssistantTopic;
  /** QUESTION : comprise dans un texte saisi (déjà envoyé en TEXT) plutôt que cliquée. */
  typed?: boolean;
  /** TEXT : les mots du visiteur, 600 caractères au plus. */
  text?: string;
}

/**
 * Version de la case d'accord que la fenêtre affiche (SF-33, EX-AGT-042), la même que
 * `ConsentProof.ASSISTANT_CONTACT_VERSION` côté serveur. Un changement de formulation change les deux.
 */
export const ASSISTANT_CONSENT_VERSION = 'ASSISTANT_CONTACT_V1';

/** Corps de `POST /api/v1/portal/assistant/handoff`. */
export interface AssistantHandoff {
  annonceId: number;
  name: string;
  phone: string | null;
  email: string | null;
  consent: boolean;
  /** Version de la case d'accord montrée ; une autre que celle du serveur est refusée (400). */
  consentVersion: string;
  language: string;
  criteria: AssistantCriteria | null;
  steps: AssistantStep[];
}

/** Ce que l'essai envoie au passage de main : ni nom, ni téléphone, ni e-mail. */
export type AssistantTrialHandoff = Pick<AssistantHandoff, 'annonceId' | 'criteria' | 'steps'>;

/**
 * Essai de l'assistant depuis l'écran Agents IA (SF-33, UC-AGT2) : la fenêtre converse comme sur
 * le portail, mais rien n'est envoyé et aucun dossier n'est créé.
 */
export interface AssistantTrial {
  mode: 'ATLAS' | 'AGENCY';
  /** L'agence qui essaie : en mode AGENCY l'assistant parle en son nom et ne cherche que chez elle. */
  agencyKey: string;
  agencyName: string;
  /** Rend le texte que le serveur écrirait dans le dossier, sans rien créer. */
  handoff(body: AssistantTrialHandoff): Observable<string>;
}

const OFF: PortalAssistantConfig = { enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null };

/** L'ouverture d'une fenêtre : acceptée, ou refusée par le serveur (plafond du jour atteint, assistant éteint). */
export type AssistantOpening = 'OPEN' | 'REFUSED';

/**
 * Assistant du portail : interrupteur, ouverture comptée, recherche bornée par le serveur
 * (`PortailService.assistantAnnonces`) et passage de main. La conversation vit dans le navigateur.
 */
@Injectable({ providedIn: 'root' })
export class PortalAssistantService {
  private readonly http = inject(HttpClient);
  private config$?: Observable<PortalAssistantConfig>;
  private opening$?: Observable<AssistantOpening>;

  /** Une seule question par visite ; sans réponse, l'assistant reste fermé. */
  humanCheck() {
    return this.http.post<{id:string; image:string}>('/api/v1/portal/assistant/human-check', null);
  }

  message(question:string, language:string, conversation:string | null, challenge?:string, answer?:string) {
    return this.http.post<{topic:string; remaining:number; conversation:string}>('/api/v1/portal/assistant/messages', {question, language, conversation, challenge, answer});
  }

  config(): Observable<PortalAssistantConfig> {
    this.config$ ??= this.http.get<PortalAssistantConfig>('/api/v1/portal/assistant/config').pipe(
      catchError(() => of(OFF)),
      shareReplay(1),
    );
    return this.config$;
  }

  /**
   * Compte la conversation, une seule fois par visite (SF-33, EX-AGT-040). Un refus du serveur
   * vaut pour toute la visite ; une panne ne ferme pas la fenêtre et sera retentée.
   */
  open(): Observable<AssistantOpening> {
    this.opening$ ??= this.http.post<void>('/api/v1/portal/assistant/conversations', null).pipe(
      map((): AssistantOpening => 'OPEN'),
      catchError((e) => {
        const refused = [404, 409, 429].includes(e?.status);
        return of<AssistantOpening>(refused ? 'REFUSED' : 'OPEN').pipe(tap(() => { if (!refused) this.opening$ = undefined; }));
      }),
      shareReplay(1),
    );
    return this.opening$;
  }

  /**
   * L'annonceur de cette annonce reçoit-il des visiteurs de l'assistant ? Sinon, la fenêtre
   * renvoie au formulaire de contact de la fiche (SF-33, EX-AGT-039). Une panne ne ferme rien :
   * le passage de main dira lui-même son refus.
   */
  handoffOpen(annonceId: number): Observable<boolean> {
    return this.http.get<{ open: boolean }>(`/api/v1/portal/assistant/annonces/${annonceId}/handoff`).pipe(
      map((r) => !!r?.open),
      catchError((e) => of(![404, 409].includes(e?.status))),
    );
  }

  handoff(body: AssistantHandoff): Observable<{ status: string; agency?: string }> {
    return this.http.post<{ status: string; agency?: string }>('/api/v1/portal/assistant/handoff', body);
  }
}
