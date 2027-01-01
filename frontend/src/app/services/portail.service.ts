import { conditionLabel, conditionSentences } from '../utils/annonce-referentials';
import { Injectable, inject } from '@angular/core';
import { PortalI18nService } from '../i18n/portal-i18n.service';
import { HttpClient, HttpParams } from '@angular/common/http';
import { BehaviorSubject, Observable, map } from 'rxjs';

export interface Listing {
  id: string;
  slug: string;
  title: string;
  tx: 'vente' | 'location';
  price: number;
  city: string;
  zone: string;
  /** Quartier publié ; jamais l'adresse (l'assistant du portail n'en donne pas d'autre). */
  district?: string | null;
  surface: number;
  /** Nombre de pièces connu ; null si l'annonce ne le dit pas (jamais « 0 pièces »). */
  pieces: number | null;
  /** Type de bien (appartement, villa, riad…). */
  category: string;
  desc: string;
  agent: { name: string; agency: string; initials: string };
  /** Lot 4 : marque de l'agence (logo, coordonnées, page publique) ; null pour un particulier. */
  agency: PublicAgency | null;
  verified: boolean;
  /** Cas d'usage n°1 : annonce publiée par le propriétaire lui-même. */
  privateSeller: boolean;
  /** Lot B : annonceurs d'un même bien (mandats simples) ; vide s'il n'y en a qu'un. */
  publishers: ListingPublisher[];
  /** Lot C : titre foncier contrôlé par Atlas (fiche détaillée uniquement). */
  propertyVerified: boolean;
  date: string;
  imgs: string[];
  /** Équipements déclarés (codes, voir utils/annonce-referentials). */
  features?: string[];
  /** Liens de la vidéo (YouTube/Vimeo) et de la visite 3D, déjà vérifiés par le serveur. */
  videoUrl?: string | null;
  virtualTourUrl?: string | null;
  /** Conditions de location déjà formulées en français (locations seulement). */
  conditions?: string[];
  /** Position publiée (point exact ou zone approximative) ; absente si l'annonce n'en a pas. */
  location?: { latitude: number; longitude: number; precision: string; radiusMeters?: number } | null;
  /** Autres caractéristiques renseignées (chambres, étage, état…). */
  facts?: { label: string; value: string }[];
}

/** Agence vue du portail : ce qu'elle publie dans Paramètres → Informations. */
export interface PublicAgency {
  key: string | null;
  /** Adresse de sa page sur le portail (/agences/<nom>-<clé>). */
  path: string | null;
  name: string;
  verified: boolean;
  logoUrl: string | null;
  location: string | null;
  city: string | null;
  phone: string | null;
  email: string | null;
  website: string | null;
  /** Marque blanche (SF-13) : couleurs #rrggbb de l'agence ; null : celles d'Atlas. */
  brandColor?: string | null;
  accentColor?: string | null;
}

/** Page publique d'une agence. */
export interface AgencyPage {
  agency: PublicAgency;
  /** Adresse à jour : la page s'y replace si le nom de l'adresse a changé. */
  path: string;
  description: string | null;
  languages: string[];
  propertyTypes: string[];
  transactions: string[];
  zones: { city: string; district: string | null }[];
  rating: number | null;
  reviews: number;
}

/** Numéro composable (tel:) : chiffres et « + » seulement. */
export function telHref(phone: string): string {
  return 'tel:' + phone.replace(/[^+0-9]/g, '');
}

/** Site sans « https:// » ni barre finale, pour l'affichage. */
export function websiteLabel(url: string): string {
  return url.replace(/^https?:\/\//i, '').replace(/\/$/, '');
}

export interface ListingPublisher {
  annonceId: string;
  kind: 'OWNER' | 'AGENCY';
  name: string;
}

export interface City {
  name: string;
  count: number;
  icon: string;
}

export interface FilterState {
  tx: string;
  ville: string;
  prixMin: number | null;
  prixMax: number | null;
  surfMin: number | null;
  surfMax: number | null;
  pieces: number;
  sort: 'recent' | 'prix-asc' | 'prix-desc' | 'surface-desc';
  page: number;
  /** Type de bien (catégorie de l'annonce), vide = tous. */
  categorie?: string;
  /** Quartier, dans la ville choisie ; vide = tous. */
  quartier?: string;
  /** Équipements exigés (codes) : l'annonce doit tous les déclarer. */
  equipements?: string[];
  /** Clé publique d'une agence : ses seules annonces (assistant sur le domaine de l'agence). */
  agence?: string;
}

/** Critères d'une alerte WhatsApp du portail (côté serveur). */
export interface AlertCriteria {
  city: string;
  transaction: 'SALE' | 'RENT';
  district?: string | null;
  category?: string | null;
  priceMin?: number | null;
  priceMax?: number | null;
  surfaceMin?: number | null;
  rooms?: number | null;
}

export interface PortalAlert {
  token: string;
  /** Numéro masqué (+2126••••••11). */
  phone: string;
  criteria: AlertCriteria;
  status: 'ACTIVE' | 'STOPPED';
  createdAt: string;
  lastSentAt: string | null;
  sentCount: number;
}

/** Créneaux de visite réservables en ligne (`GET /api/v1/portal/annonces/{id}/visit-slots`). */
export interface VisitAvailability {
  /** L'agence ouvre la réservation en ligne pour cette annonce. */
  enabled: boolean;
  slotMinutes: number;
  /** Jours qui ont au moins un créneau libre ; heures « HH:mm ». */
  days: { date: string; times: string[] }[];
}

/** Une visite réservée, vue par le visiteur (lien personnel). */
export interface VisitBooking {
  token: string;
  status: 'BOOKED' | 'CANCELLED' | 'PAST';
  start: string;
  end: string;
  annonceId: number;
  annonceTitle: string | null;
  city: string | null;
  /** Adresse du bien, tant que la visite tient. */
  address: string | null;
  agency: string | null;
  /** Numéro masqué. */
  phone: string;
  cancellable: boolean;
  /** L'agence peut envoyer la confirmation (WhatsApp ou e-mail relié). */
  confirmation: boolean;
}

export interface VisitBookingRequest {
  /** Début du créneau, heure locale « 2026-12-07T10:00 ». */
  start: string;
  name: string;
  phone: string;
  email: string | null;
  consent: boolean;
  lang: 'fr' | 'ar';
}

/** Message d'erreur d'une réservation (texte source français, à traduire). */
export function visitBookingErrorMessage(err: unknown): string {
  const detail = String((err as { error?: { detail?: string } })?.error?.detail ?? '');
  const code = detail.split(':')[0];
  switch (code) {
    case 'SLOT_TAKEN': return 'Ce créneau vient d\'être pris. Choisissez-en un autre.';
    case 'ALREADY_BOOKED': return 'Vous avez déjà une visite prévue pour ce bien.';
    case 'TOO_MANY_BOOKINGS': return 'Vous avez déjà 3 visites à venir. Annulez-en une pour en réserver une autre.';
    case 'PHONE_INVALID': return 'Indiquez un numéro de téléphone valide.';
    case 'CONSENT_REQUIRED': return 'Cochez la case pour accepter d\'être recontacté(e).';
    case 'VISITS_UNAVAILABLE': return 'Cette annonce ne propose plus de réservation en ligne.';
    default: return 'La visite n\'a pas pu être réservée. Réessayez dans un instant.';
  }
}

/** Critères d'alerte tirés des filtres de la recherche (la ville et la transaction sont requises). */
export function alertCriteriaFrom(f: FilterState): AlertCriteria | null {
  if (!f.ville) return null;
  return {
    city: f.ville,
    transaction: f.tx === 'location' ? 'RENT' : 'SALE',
    district: f.quartier || null,
    category: f.categorie || null,
    priceMin: f.prixMin,
    priceMax: f.prixMax,
    surfaceMin: f.surfMin,
    rooms: f.pieces || null,
  };
}

/**
 * « Appartement à vendre, Malabata, Tanger, jusqu'à 1 500 000 MAD ». `t` traduit chaque morceau
 * (portail en arabe) ; sans `t`, le texte reste en français.
 */
export function describeAlert(c: AlertCriteria, t: (s: string, p?: Record<string, string | number>) => string = (s, p) =>
  p ? s.replace(/\{(\w+)\}/g, (_, k) => String(p[k] ?? '')) : s,
  fmt: (n: number) => string = n => new Intl.NumberFormat('fr-FR').format(n).replace(/\u202f/g, ' ')): string {
  const what = t(c.category || 'Bien');
  const parts = [t(c.transaction === 'RENT' ? '{what} à louer' : '{what} à vendre', { what }),
    c.district ? `${c.district}, ${t(c.city)}` : t(c.city)];
  if (c.rooms) parts.push(t(c.rooms >= 4 ? '{n} pièces et plus' : '{n} pièces', { n: c.rooms }));
  if (c.priceMax) parts.push(t("jusqu'à {price} MAD", { price: fmt(c.priceMax) }));
  if (c.surfaceMin) parts.push(t('dès {n} m²', { n: c.surfaceMin }));
  return parts.join(t(', '));
}

/** Page publique « Vérifié Atlas » d'une annonce (lien ajouté aux flux Mubawab et Avito). */
export interface ListingVerification {
  annonceId: number;
  title: string | null;
  city: string | null;
  publisherName: string;
  published: boolean;
  agencyVerified: boolean;
  propertyVerified: boolean;
  verified: boolean;
  listingUrl: string | null;
  checkedAt: string;
}

/** Prix affiché au m² (MAD) : médiane, quartiles, nombre d'annonces. */
export interface PriceStats { area: string; median: number; q1: number; q3: number; sample: number; }
export interface PriceSide { city: PriceStats | null; districts: PriceStats[]; }
export interface PriceMap {
  city: string | null;
  cities: string[];
  category: string | null;
  categories: string[];
  sale: PriceSide;
  rent: PriceSide;
  minSample: number;
  basis: 'ASKING_PRICES';
  computedAt: string;
}

/** Accueil du portail (`GET /api/v1/portal/overview`). */
export interface PortalOverview {
  listings: number;
  verifiedAgencies: number;
  cities: { name: string; count: number }[];
}

/** Valeurs des filtres présentes parmi les annonces publiées (`GET /api/v1/portal/facets`). */
export interface PortalFacets {
  cities: string[];
  categories: string[];
  districts: string[];
}

/** Motifs de signalement (codes REPORT_* du serveur). */
export const REPORT_REASONS: { value: string; label: string }[] = [
  { value: 'REPORT_FRAUD', label: 'Arnaque ou annonce suspecte' },
  { value: 'REPORT_INCORRECT_INFO', label: 'Informations fausses (prix, surface, photos…)' },
  { value: 'REPORT_DUPLICATE', label: 'Annonce en double' },
  { value: 'REPORT_SPAM', label: 'Contenu inapproprié ou publicité' },
  { value: 'REPORT_OTHER', label: 'Autre' },
];

@Injectable({ providedIn: 'root' })
export class PortailService {
  readonly PAGE_SIZE = 9;
  private readonly i18n = inject(PortalI18nService);

  /** Pictogramme d'une ville de l'accueil (les chiffres, eux, viennent de l'API). */
  static readonly CITY_ICONS: Record<string, string> = {
    Casablanca: '🏙️', Rabat: '🏛️', Tanger: '🌊', Marrakech: '🌴',
    'Fès': '🕌', Agadir: '☀️', 'Meknès': '🏰', 'Tétouan': '🏔️',
  };

  private filterState$ = new BehaviorSubject<FilterState>({
    tx: '', ville: '', prixMin: null, prixMax: null,
    surfMin: null, surfMax: null, pieces: 0, sort: 'recent', page: 1
  });

  constructor(private http: HttpClient) {}

  getFilters() { return this.filterState$.asObservable(); }
  getFiltersSnapshot() { return this.filterState$.value; }

  updateFilters(partial: Partial<FilterState>): void {
    this.filterState$.next({ ...this.filterState$.value, ...partial, page: 1 });
  }

  setPage(page: number): void {
    this.filterState$.next({ ...this.filterState$.value, page });
  }

  /** Caractéristiques déclarées, dans l'ordre d'affichage ; rien pour une valeur absente. */
  static facts(meta: any): { label: string; value: string }[] {
    if (!meta) return [];
    const out: { label: string; value: string }[] = [];
    const add = (label: string, v: unknown, suffix = '') => {
      if (v !== null && v !== undefined && v !== '') out.push({ label, value: `${v}${suffix}` });
    };
    add('Chambres', meta.bedrooms);
    add('Salles de bain', meta.bathrooms);
    if (typeof meta.floor === 'number') {
      add('Étage', meta.floor === 0 ? 'Rez-de-chaussée' : meta.floor, meta.totalFloors ? ` sur ${meta.totalFloors}` : '');
    }
    add('Construit en', meta.yearBuilt);
    add('Terrain', meta.landSurface, ' m²');
    if (typeof meta.furnished === 'boolean') add('Ameublement', meta.furnished ? 'Meublé' : 'Non meublé');
    add('État', conditionLabel(meta.condition));
    return out;
  }

  static location(raw: any): Listing['location'] {
    return raw && typeof raw.latitude === 'number' && typeof raw.longitude === 'number'
      ? { latitude: raw.latitude, longitude: raw.longitude, precision: raw.precision, radiusMeters: raw.radiusMeters }
      : null;
  }

  // Maps Backend AnnonceResponse to Frontend Listing interface
  private mapToListing(annonce: any): Listing {
    return {
      id: annonce.id.toString(),
      slug: annonce.meta?.slug || `annonce-${annonce.id}`,
      title: annonce.title,
      tx: annonce.type === 'SALE' ? 'vente' : 'location',
      price: annonce.price || 0,
      city: annonce.city || '',
      zone: annonce.address || '',
      district: typeof annonce.meta?.district === 'string' && annonce.meta.district.trim() ? annonce.meta.district.trim() : null,
      surface: annonce.surface || 0,
      category: annonce.category || '',
      desc: annonce.description || '',
      agent: annonce.publisherKind === 'OWNER'
        ? { name: 'Particulier', agency: 'Annonce publiée par le propriétaire', initials: 'P' }
        : annonce.meta?.agent || {
            name: annonce.agencyName || 'Agence',
            agency: annonce.agencyName || 'Agence',
            initials: PortailService.initials(annonce.agencyName) || 'AG',
          },
      agency: annonce.publisherKind === 'OWNER' ? null : (annonce.agency ?? null),
      verified: annonce.meta?.verified || false,
      privateSeller: annonce.publisherKind === 'OWNER',
      publishers: (annonce.publishers ?? []).map((p: { annonceId: number; kind: 'OWNER' | 'AGENCY'; name: string }) => ({
        annonceId: String(p.annonceId), kind: p.kind, name: p.name,
      })),
      propertyVerified: annonce.propertyVerified === true,
      pieces: annonce.rooms ?? (Number(annonce.meta?.pieces || annonce.meta?.rooms) || null),
      features: Array.isArray(annonce.meta?.features) ? annonce.meta.features : [],
      conditions: conditionSentences(annonce.meta?.conditions),
      facts: PortailService.facts(annonce.meta),
      videoUrl: typeof annonce.meta?.videoUrl === 'string' ? annonce.meta.videoUrl : null,
      virtualTourUrl: typeof annonce.meta?.virtualTourUrl === 'string' ? annonce.meta.virtualTourUrl : null,
      location: PortailService.location(annonce.meta?.location),
      date: annonce.createdAt || new Date().toISOString(),
      imgs: annonce.photos && annonce.photos.length > 0 
        ? annonce.photos 
        : ['https://images.unsplash.com/photo-1600596542815-ffad4c1539a9?w=800&q=80']
    };
  }

  searchAnnonces(state: FilterState): Observable<{ content: Listing[], totalElements: number }> {
    return this.annoncesAt('/api/v1/portal/annonces', state);
  }

  /**
   * Recherche de l'assistant du portail (SF-33, EX-AGT-034) : mêmes critères et même ordre que
   * la recherche du portail. Sur le domaine d'une agence, le serveur ne rend que ses annonces,
   * quoi que l'écran envoie.
   */
  assistantAnnonces(state: FilterState): Observable<{ content: Listing[], totalElements: number }> {
    return this.annoncesAt('/api/v1/portal/assistant/annonces', state);
  }

  private annoncesAt(url: string, state: FilterState): Observable<{ content: Listing[], totalElements: number }> {
    let params = new HttpParams()
      .set('page', (state.page - 1).toString())
      .set('size', this.PAGE_SIZE.toString());

    if (state.tx) {
      params = params.set('type', state.tx === 'vente' ? 'SALE' : 'RENT');
    }
    if (state.ville) {
      params = params.set('city', state.ville);
    }
    if (state.categorie) params = params.set('category', state.categorie);
    if (state.ville && state.quartier) params = params.set('district', state.quartier);
    // Tous les critères partent au serveur, qui filtre avant de paginer : le total et les pages
    // correspondent toujours à la recherche.
    if (state.prixMin != null) params = params.set('priceMin', String(state.prixMin));
    if (state.prixMax != null) params = params.set('priceMax', String(state.prixMax));
    if (state.surfMin != null) params = params.set('surfaceMin', String(state.surfMin));
    if (state.surfMax != null) params = params.set('surfaceMax', String(state.surfMax));
    if (state.pieces) params = params.set('rooms', String(state.pieces));
    if (state.equipements?.length) params = params.set('features', state.equipements.join(','));
    if (state.agence) params = params.set('agency', state.agence);
    params = params.set('sort', PortailService.SORTS[state.sort] ?? 'id,desc');

    return this.http.get<any>(url, { params }).pipe(
      map((res: any) => ({
        content: (res.content ?? []).map((item: any) => this.mapToListing(item)),
        totalElements: res.totalElements ?? 0,
      }))
    );
  }

  /** Tri demandé → paramètre `sort` de l'API. */
  static readonly SORTS: Record<FilterState['sort'], string> = {
    'recent': 'id,desc',
    'prix-asc': 'price,asc',
    'prix-desc': 'price,desc',
    'surface-desc': 'surface,desc',
  };

  /** Chiffres de l'accueil, lus en base : annonces publiées, agences vérifiées, villes. */
  getOverview(): Observable<PortalOverview> {
    return this.http.get<PortalOverview>('/api/v1/portal/overview');
  }

  /** Villes, types de bien et quartiers (de la ville donnée) réellement publiés. */
  getFacets(city?: string): Observable<PortalFacets> {
    let params = new HttpParams();
    if (city) params = params.set('city', city);
    return this.http.get<PortalFacets>('/api/v1/portal/facets', { params });
  }

  static initials(name?: string | null): string {
    return (name ?? '')
      .split(/\s+/)
      .filter(w => w.length > 2)
      .slice(0, 2)
      .map(w => w[0].toUpperCase())
      .join('');
  }

  /** Signalement anonyme, transmis à l'agence qui publie l'annonce. */
  /** `origin` : `ASSISTANT` quand le visiteur signale depuis la fenêtre de l'assistant ; la fiche sinon. */
  reportListing(id: string, body: { reasonCode: string; comment?: string | null; email?: string | null; origin?: 'ASSISTANT' }): Observable<unknown> {
    return this.http.post(`/api/v1/portal/annonces/${id}/reports`, body);
  }

  priceMap(city?: string | null, category?: string | null): Observable<PriceMap> {
    let params = new HttpParams();
    if (city) params = params.set('city', city);
    if (category) params = params.set('category', category);
    return this.http.get<PriceMap>('/api/v1/portal/prices', { params });
  }

  verifyListing(id: string): Observable<ListingVerification> {
    return this.http.get<ListingVerification>(`/api/v1/portal/verification/${encodeURIComponent(id)}`);
  }

  alertConsent(): Observable<{ text: string }> {
    return this.http.get<{ text: string }>('/api/v1/portal/alerts/consent');
  }

  createAlert(body: { phone: string; criteria: AlertCriteria; consent: boolean; locale?: string }): Observable<PortalAlert> {
    return this.http.post<PortalAlert>('/api/v1/portal/alerts', body);
  }

  getAlert(token: string): Observable<PortalAlert> {
    return this.http.get<PortalAlert>(`/api/v1/portal/alerts/${encodeURIComponent(token)}`);
  }

  stopAlert(token: string): Observable<PortalAlert> {
    return this.http.delete<PortalAlert>(`/api/v1/portal/alerts/${encodeURIComponent(token)}`);
  }

  visitSlots(annonceId: string | number): Observable<VisitAvailability> {
    return this.http.get<VisitAvailability>(`/api/v1/portal/annonces/${encodeURIComponent(String(annonceId))}/visit-slots`);
  }

  bookVisit(annonceId: string | number, body: VisitBookingRequest): Observable<VisitBooking> {
    return this.http.post<VisitBooking>(`/api/v1/portal/annonces/${encodeURIComponent(String(annonceId))}/visits`, body);
  }

  getVisit(token: string): Observable<VisitBooking> {
    return this.http.get<VisitBooking>(`/api/v1/portal/visits/${encodeURIComponent(token)}`);
  }

  cancelVisit(token: string): Observable<VisitBooking> {
    return this.http.delete<VisitBooking>(`/api/v1/portal/visits/${encodeURIComponent(token)}`);
  }

  /** Agence servie sur un domaine propre (SF-13) ; 404 pour un domaine qui n'est pas celui d'une agence. */
  agencyForDomain(host: string): Observable<{ domain: string; path: string }> {
    return this.http.get<{ domain: string; path: string }>(`/api/v1/portal/domaines/${encodeURIComponent(host)}`);
  }

  /** Page publique d'une agence (adresse /agences/<nom>-<clé>). */
  agencyPage(slugAndKey: string): Observable<AgencyPage> {
    return this.http.get<AgencyPage>(`/api/v1/portal/agences/${encodeURIComponent(slugAndKey)}`);
  }

  /** Annonces publiées d'une agence, les plus récentes d'abord. */
  agencyListings(slugAndKey: string, page: number, size = this.PAGE_SIZE): Observable<{ content: Listing[]; totalElements: number }> {
    const params = new HttpParams()
      .set('agency', slugAndKey)
      .set('page', String(page))
      .set('size', String(size))
      .set('sort', 'id,desc');
    return this.http.get<any>('/api/v1/portal/annonces', { params }).pipe(
      map(res => ({ content: (res.content ?? []).map((a: any) => this.mapToListing(a)), totalElements: res.totalElements ?? 0 }))
    );
  }

  getListingById(id: string): Observable<Listing> {
    // Endpoint public : annonce publiée de n'importe quelle agence, 404 sinon.
    return this.http.get<any>(`/api/v1/portal/annonces/${id}`).pipe(
      map(res => this.mapToListing(res))
    );
  }

  formatPrice(price: number, tx: 'vente' | 'location'): string {
    return formatPortalPrice(this.i18n, price, tx);
  }
}

/** Prix d'une annonce dans la langue de `i18n` : celle du portail, ou celle de la fenêtre de l'assistant. */
export function formatPortalPrice(i18n: Pick<PortalI18nService, 't' | 'num'>, price: number, tx: 'vente' | 'location'): string {
  if (tx === 'location') return i18n.num(price) + ' ' + i18n.t('MAD/mois');
  if (price >= 1000000)  return (price / 1000000).toFixed(price % 1000000 === 0 ? 0 : 2) + ' ' + i18n.t('M MAD');
  return i18n.num(price) + ' ' + i18n.t('MAD');
}
