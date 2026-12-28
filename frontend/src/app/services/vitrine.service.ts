import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { PortalI18nService } from '../i18n/portal-i18n.service';

export interface DemoFormData {
  nom: string;
  email: string;
  tel: string;
  ville: string;
  actorType: string;
  teamSize?: string;
  listingVolume?: string;
  desiredPlan?: string;
  needs: string[];
  message?: string;
  consent: boolean;
  /** Code de parrainage saisi ou venu du lien {@code ?ref=}. */
  referralCode?: string;
}

export interface ContactFormData {
  nom: string;
  email: string;
  tel?: string;
  sujet: string;
  message: string;
  consent: boolean;
}

/** Texte de la case à cocher, identique à PublicLeadService.CONSENT_TEXT (preuve côté serveur). */
export const PUBLIC_CONTACT_CONSENT_TEXT =
  "J'accepte d'être recontacté(e) au sujet de ma demande, par téléphone, WhatsApp ou e-mail.";

/** Contrat de POST /api/v1/portal/leads : l'agence et le type de dossier sont décidés par le serveur. */
export interface PublicLeadPayload {
  annonceId?: number | null;
  requestType: 'VISIT' | 'INFO' | 'DEMO' | 'CONTACT';
  name: string;
  phone?: string | null;
  email?: string | null;
  message?: string | null;
  consent: boolean;
  /** Demande de démo : profil de l'agence, gardé tel quel sur le dossier (lead_details). */
  demo?: {
    city?: string;
    actorType?: string;
    teamSize?: string;
    listingVolume?: string;
    desiredPlan?: string;
    needs?: string[];
  } | null;
  /** Parrainage (SF-14) : code, venu du lien ou saisi, et date du premier clic sur le lien. */
  referralCode?: string | null;
  referralFromLink?: boolean | null;
  referralClickedAt?: number | null;
  /** Langue dans laquelle la case de consentement a été lue (fr ou ar) : le serveur garde ce texte (SF-31). */
  language?: 'fr' | 'ar';
}

/** Champs de parrainage d'une demande de démo : le code saisi, sinon celui du lien gardé 90 jours. */
export function referralFields(typed?: string): Pick<PublicLeadPayload, 'referralCode' | 'referralFromLink' | 'referralClickedAt'> {
  const stored = readStoredReferral();
  const code = (typed ?? '').trim().toUpperCase();
  if (code) {
    const fromLink = !!stored && stored.code === code;
    return { referralCode: code, referralFromLink: fromLink, referralClickedAt: fromLink && stored ? stored.at : null };
  }
  if (stored) return { referralCode: stored.code, referralFromLink: true, referralClickedAt: stored.at };
  return {};
}

export const REFERRAL_STORAGE_KEY = 'atlas.referral';
export const REFERRAL_LINK_DAYS = 90;

/** Lien {@code /biz?ref=CODE} : le premier code reste, 90 jours (attribution au premier clic). */
export function storeReferralFromLink(raw: string | null | undefined, now = Date.now()): void {
  const code = (raw ?? '').trim().toUpperCase();
  if (!/^[A-Z0-9]{4,16}$/.test(code)) return;
  if (readStoredReferral(now)) return;
  try { localStorage.setItem(REFERRAL_STORAGE_KEY, JSON.stringify({ code, at: now })); } catch { /* stockage refusé */ }
}

export function readStoredReferral(now = Date.now()): { code: string; at: number } | null {
  try {
    const v = JSON.parse(localStorage.getItem(REFERRAL_STORAGE_KEY) ?? 'null') as { code?: string; at?: number } | null;
    if (!v?.code || typeof v.at !== 'number') return null;
    if (now - v.at > REFERRAL_LINK_DAYS * 86_400_000) {
      localStorage.removeItem(REFERRAL_STORAGE_KEY);
      return null;
    }
    return { code: v.code, at: v.at };
  } catch {
    return null;
  }
}

/** Message lisible pour une demande publique refusée ou en échec. */
export function publicLeadErrorMessage(err: unknown): string {
  const detail = String((err as { error?: { detail?: string } })?.error?.detail ?? '');
  if (detail.startsWith('CONSENT_REQUIRED')) {
    return 'Cochez la case pour accepter d\'être recontacté(e).';
  }
  if (detail.startsWith('CONTACT_REQUIRED')) {
    return 'Indiquez un téléphone ou une adresse e-mail.';
  }
  if (detail.startsWith('ANNONCE_NOT_FOUND')) {
    return 'Cette annonce n\'est plus disponible.';
  }
  return 'Votre demande n\'a pas pu être envoyée. Réessayez dans un instant.';
}

@Injectable({ providedIn: 'root' })
export class VitrineService {
  private readonly i18n = inject(PortalI18nService, { optional: true });

  constructor(private http: HttpClient) {}

  submitDemoRequest(data: DemoFormData): Observable<{ success: boolean }> {
    const details = [
      `Ville : ${data.ville}`,
      `Profil : ${data.actorType}`,
      `Taille de l'équipe : ${data.teamSize || '—'}`,
      `Volume d'annonces : ${data.listingVolume || '—'}`,
      `Offre souhaitée : ${data.desiredPlan || '—'}`,
      `Besoins : ${data.needs.join(', ') || '—'}`,
      data.message ? `Message : ${data.message}` : ''
    ].filter(Boolean).join('\n');

    return this.submitPublicLead({
      requestType: 'DEMO',
      name: data.nom,
      phone: data.tel,
      email: data.email,
      message: details,
      consent: data.consent,
      demo: {
        city: data.ville || undefined,
        actorType: data.actorType || undefined,
        teamSize: data.teamSize || undefined,
        listingVolume: data.listingVolume || undefined,
        desiredPlan: data.desiredPlan || undefined,
        needs: data.needs,
      },
      ...referralFields(data.referralCode),
    });
  }

  submitContactRequest(data: ContactFormData): Observable<{ success: boolean }> {
    return this.submitPublicLead({
      requestType: 'CONTACT',
      name: data.nom,
      phone: data.tel || null,
      email: data.email,
      message: `Sujet : ${data.sujet}\n${data.message}`,
      consent: data.consent
    });
  }

  submitPublicLead(payload: PublicLeadPayload): Observable<{ success: boolean }> {
    const body: PublicLeadPayload = { ...payload, language: payload.language ?? (this.i18n?.isArabic() ? 'ar' : 'fr') };
    return this.http.post<unknown>('/api/v1/portal/leads', body).pipe(
      map(() => ({ success: true }))
    );
  }
}
