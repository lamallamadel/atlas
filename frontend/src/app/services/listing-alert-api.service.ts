import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { formatAnnoncePrice } from '../utils/annonce-format';

/** Clé du module de l'agent de diffusion (SF-33) : fermé, l'onglet « Alertes » n'est pas montré. */
export const SYNDICATION_FEATURE = 'module.agent.syndication';

/** Constats que le contrôle d'une annonce publiée sait faire (SF-33, EX-AGT-100). */
export type ListingAlertKind =
  | 'FEED_STALE' | 'SOLD_STILL_PUBLISHED' | 'PRICE_OUTLIER' | 'MISSING_FIELD' | 'PHOTOS' | 'DUPLICATE' | 'NO_REQUEST_30D';
export type ListingAlertSeverity = 'HIGH' | 'MEDIUM' | 'LOW';
export type ListingAlertStatus = 'OPEN' | 'FIXED' | 'IGNORED';

/** Champs qu'un flux écrit pour un portail, et portails suivis. */
export type ListingAlertField = 'TITLE' | 'DESCRIPTION' | 'PRICE' | 'CITY' | 'CATEGORY' | 'TYPE' | 'SURFACE';
export type ListingAlertPortal = 'MUBAWAB' | 'AVITO';

/** Valeurs relevées par le contrôle : elles dépendent du constat. */
export interface ListingAlertDetail {
  /** PRICE_OUTLIER */
  direction?: 'ABOVE' | 'BELOW';
  price?: number;
  low?: number;
  high?: number;
  area?: string;
  comparables?: number;
  percent?: number;
  /** PHOTOS */
  count?: number;
  min?: number;
  /** DUPLICATE : l'annonce plus ancienne de la même agence. */
  annonceId?: number;
  title?: string;
  /** MISSING_FIELD */
  portals?: { portal: ListingAlertPortal; fields: ListingAlertField[] }[];
}

export interface ListingAlert {
  id: number;
  annonceId: number;
  annonceTitle?: string | null;
  kind: ListingAlertKind;
  severity: ListingAlertSeverity;
  status: ListingAlertStatus;
  detail?: ListingAlertDetail | null;
  detectedAt: string;
  ignoreReason?: string | null;
  closedAt?: string | null;
  closedByName?: string | null;
}

/**
 * {@code running} : l'agent de diffusion est allumé pour l'agence. {@code readable} : la personne
 * connectée a le droit de lire les alertes de l'annonce demandée (un agent ne lit que les siennes).
 */
export interface ListingAlertView {
  running: boolean;
  readable: boolean;
  alerts: ListingAlert[];
}

export const LISTING_ALERT_REASON_MAX = 300;

export const LISTING_ALERT_KIND_LABELS: Record<ListingAlertKind, string> = {
  FEED_STALE: 'Flux non lu',
  SOLD_STILL_PUBLISHED: 'Bien conclu encore publié',
  PRICE_OUTLIER: 'Prix hors fourchette',
  MISSING_FIELD: 'Champ vide dans un flux',
  PHOTOS: 'Photos',
  DUPLICATE: 'Doublon',
  NO_REQUEST_30D: 'Sans demande',
};

export const LISTING_ALERT_SEVERITY: Record<ListingAlertSeverity, { label: string; status: 'error' | 'warning' | 'info' }> = {
  HIGH: { label: 'Grave', status: 'error' },
  MEDIUM: { label: 'À corriger', status: 'warning' },
  LOW: { label: 'À surveiller', status: 'info' },
};

const PORTAL_LABELS: Record<ListingAlertPortal, string> = { MUBAWAB: 'Mubawab', AVITO: 'Avito' };

const FIELD_LABELS: Record<ListingAlertField, string> = {
  TITLE: 'le titre',
  DESCRIPTION: 'la description',
  PRICE: 'le prix',
  CITY: 'la ville',
  CATEGORY: 'la catégorie',
  TYPE: 'le type de transaction',
  SURFACE: 'la surface',
};

const mad = (n: number | undefined): string => formatAnnoncePrice({ price: n ?? null, currency: 'MAD' });

const list = (items: string[]): string =>
  items.length <= 1 ? items.join('') : `${items.slice(0, -1).join(', ')} et ${items[items.length - 1]}`;

/**
 * Phrases de l'alerte, écrites ici à partir des valeurs relevées : aucune ne dit qu'une annonce est
 * « publiée sur » un portail ni qu'un portail la refuse, Atlas ne le sait pas (SF-33, CA-AGT-065).
 */
export function listingAlertText(a: ListingAlert): { title: string; body: string } {
  const d = a.detail ?? {};
  switch (a.kind) {
    case 'PRICE_OUTLIER': {
      const side = d.direction === 'BELOW' ? 'en dessous du bas' : 'au-dessus du haut';
      const where = d.area ? ` (${d.area}${d.comparables ? `, ${d.comparables} annonces comparables` : ''})` : '';
      return {
        title: `Prix à plus de ${d.percent ?? 40} % ${side} de la fourchette du quartier.`,
        body: `${mad(d.price)} affichés ; fourchette du quartier${where} : ${mad(d.low)} à ${mad(d.high)}.`,
      };
    }
    case 'PHOTOS': {
      const count = d.count ?? 0;
      const have = count === 0 ? 'Cette annonce n’a aucune photo' : count === 1 ? 'Cette annonce n’a qu’une photo' : `Cette annonce n’a que ${count} photos`;
      return { title: `${have}.`, body: `Atlas en demande au moins ${d.min ?? 3} pour publier une annonce.` };
    }
    case 'DUPLICATE':
      return {
        title: `Doublon probable de l’annonce n° ${d.annonceId} de votre agence.`,
        body: `Même adresse, même surface et même type de transaction${d.title ? ` que « ${d.title} »` : ''}.`,
      };
    case 'MISSING_FIELD': {
      const portals = d.portals ?? [];
      const lines = portals.map(p => `${PORTAL_LABELS[p.portal] ?? p.portal} : ${list(p.fields.map(f => FIELD_LABELS[f] ?? f))}`);
      const several = portals.length > 1 || (portals[0]?.fields.length ?? 0) > 1;
      return {
        title: several ? 'Des champs envoyés dans vos flux sont vides.' : 'Un champ envoyé dans votre flux est vide.',
        body: `${lines.join(' ; ')}.`,
      };
    }
    default:
      return { title: LISTING_ALERT_KIND_LABELS[a.kind] ?? a.kind, body: '' };
  }
}

/** Alertes de diffusion des annonces publiées (SF-33, lot 3). */
@Injectable({ providedIn: 'root' })
export class ListingAlertApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/listing-alerts';

  list(filter: { annonceId?: number; status?: ListingAlertStatus | 'ALL' } = {}): Observable<ListingAlertView> {
    let params = new HttpParams();
    if (filter.annonceId != null) params = params.set('annonceId', filter.annonceId);
    if (filter.status) params = params.set('status', filter.status);
    return this.http.get<ListingAlertView>(this.base, { params });
  }

  /** Le motif est obligatoire : il est gardé avec l'alerte et le nom de qui l'a ignorée. */
  ignore(id: number, reason: string): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/ignore`, { reason });
  }
}
