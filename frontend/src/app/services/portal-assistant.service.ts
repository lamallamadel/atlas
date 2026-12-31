import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, of, shareReplay } from 'rxjs';

/** Réponse de `GET /api/v1/portal/assistant/config`. */
export interface PortalAssistantConfig {
  enabled: boolean;
  /** ATLAS sur le portail commun, AGENCY sur le domaine propre d'une agence. */
  mode: 'ATLAS' | 'AGENCY' | null;
  /** Lot 1 : toujours faux, aucun modèle n'est appelé. */
  ai: boolean;
  agencyKey: string | null;
  agencyName: string | null;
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

/** Corps de `POST /api/v1/portal/assistant/handoff`. */
export interface AssistantHandoff {
  annonceId: number;
  name: string;
  phone: string | null;
  email: string | null;
  consent: boolean;
  language: string;
  criteria: AssistantCriteria | null;
  steps: AssistantStep[];
}

const OFF: PortalAssistantConfig = { enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null };

/** Assistant du portail : interrupteur et passage de main (le reste vit dans le navigateur). */
@Injectable({ providedIn: 'root' })
export class PortalAssistantService {
  private readonly http = inject(HttpClient);
  private config$?: Observable<PortalAssistantConfig>;

  /** Une seule question par visite ; sans réponse, l'assistant reste fermé. */
  config(): Observable<PortalAssistantConfig> {
    this.config$ ??= this.http.get<PortalAssistantConfig>('/api/v1/portal/assistant/config').pipe(
      catchError(() => of(OFF)),
      shareReplay(1),
    );
    return this.config$;
  }

  handoff(body: AssistantHandoff): Observable<{ status: string; agency?: string }> {
    return this.http.post<{ status: string; agency?: string }>('/api/v1/portal/assistant/handoff', body);
  }
}
