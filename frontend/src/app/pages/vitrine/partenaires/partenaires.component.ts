import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { LegalStatus, PartnerApplication, ReferralApiService } from '../../../services/referral-api.service';
import { publicLeadErrorMessage } from '../../../services/vitrine.service';
import { vitrinePageMeta } from '../shared/page-meta';

/** Même texte que ReferralService.PARTNER_CONSENT_TEXT, enregistré par le serveur avec la candidature. */
export const PARTNER_CONSENT_TEXT =
  "J'accepte qu'Atlas Immobilier traite ces informations pour étudier ma candidature au programme partenaires et me répondre par e-mail ou par téléphone.";

/**
 * Vitrine → Partenaires (SF-14) : programme pour ceux qui conseillent des agences sans en être une,
 * et formulaire de candidature (POST /api/v1/portal/referral/partner-applications). Réservé aux
 * sociétés et auto-entrepreneurs ; un particulier reçoit une réponse polie, sans compte. Aucun
 * montant de seuil n'est affiché : il figure au contrat.
 */
@Component({
  selector: 'app-partenaires',
  imports: [FormsModule, RouterLink, TranslatePipe],
  template: `
    <section class="at-page-hero"><div class="at-container at-page-hero-content">
      <p class="at-page-hero-eyebrow">{{ 'Programme partenaires' | t }}</p>
      <h1 class="at-page-hero-title">{{ 'Vous conseillez des agences ? Devenez partenaire' | t }}</h1>
      <p class="at-page-hero-lead">{{ 'Notaires, cabinets, consultants, promoteurs : recommandez Atlas Immobilier et recevez une prime pour chaque agence qui devient cliente.' | t }}</p>
    </div></section>

    <section class="at-section"><div class="at-container pa-layout">
      <div class="pa-points">
        <h2 class="at-section-title">{{ 'Comment ça marche' | t }}</h2>
        <ul role="list">@for (p of points; track p) { <li>{{ p | t }}</li> }</ul>
        <p class="pa-muted">{{ 'Vous êtes une agence cliente ?' | t }} <a routerLink="/biz/parrainage">{{ 'Le parrainage vous offre des mois d’abonnement.' | t }}</a></p>
      </div>

      <div class="at-card pa-form-card">
        @if (result(); as r) {
          <div role="status">
            @if (r === 'REFUSE') {
              <h2 class="at-card-title">{{ 'Le programme est réservé aux professionnels' | t }}</h2>
              <p>{{ 'Il s’adresse aux sociétés et aux auto-entrepreneurs. Vous pouvez quand même recommander Atlas Immobilier à une agence : elle profitera de l’essai.' | t }}</p>
            } @else {
              <h2 class="at-card-title">{{ 'Merci, votre candidature est reçue' | t }}</h2>
              <p>{{ 'Notre équipe l’étudie et vous répond par e-mail. Le programme démarre avec la signature du contrat partenaire.' | t }}</p>
            }
          </div>
        } @else {
          <h2 class="at-card-title">{{ 'Proposer votre candidature' | t }}</h2>
          <form class="at-form-stack" (ngSubmit)="submit()" novalidate>
            <div class="at-form-group">
              <label class="at-form-label" for="pa-company">{{ 'Raison sociale' | t }} <span class="at-req">*</span></label>
              <input id="pa-company" class="at-form-input" [(ngModel)]="form.companyName" name="companyName" required/>
            </div>
            <div class="at-form-group">
              <label class="at-form-label" for="pa-status">{{ 'Statut' | t }} <span class="at-req">*</span></label>
              <select id="pa-status" class="at-form-select" [(ngModel)]="form.legalStatus" name="legalStatus" required>
                <option value="">{{ 'Choisir' | t }}</option>
                @for (s of statuses; track s.value) { <option [value]="s.value">{{ s.label | t }}</option> }
              </select>
            </div>
            @if (form.legalStatus !== 'PARTICULIER') {
              <div class="at-form-group">
                <label class="at-form-label" for="pa-ice">{{ 'ICE' | t }} <span class="at-req">*</span></label>
                <input id="pa-ice" class="at-form-input" [(ngModel)]="form.ice" name="ice" inputmode="numeric" maxlength="15"/>
              </div>
            }
            <div class="at-form-group">
              <label class="at-form-label" for="pa-contact">{{ 'Nom & Prénom' | t }} <span class="at-req">*</span></label>
              <input id="pa-contact" class="at-form-input" [(ngModel)]="form.contactName" name="contactName" required/>
            </div>
            <div class="at-form-group">
              <label class="at-form-label" for="pa-email">{{ 'Email professionnel' | t }} <span class="at-req">*</span></label>
              <input id="pa-email" class="at-form-input" type="email" [(ngModel)]="form.email" name="email" placeholder="vous@cabinet.ma" required/>
            </div>
            <div class="at-form-group">
              <label class="at-form-label" for="pa-phone">{{ 'Téléphone' | t }} <span class="at-req">*</span></label>
              <input id="pa-phone" class="at-form-input" [(ngModel)]="form.phone" name="phone" placeholder="+212 6xx xxx xxx" required/>
            </div>
            <div class="at-form-group">
              <label class="at-form-label" for="pa-city">{{ 'Ville' | t }}</label>
              <input id="pa-city" class="at-form-input" [(ngModel)]="form.city" name="city"/>
            </div>
            <div class="at-form-group">
              <label class="at-form-label" for="pa-pitch">{{ 'Comment comptez-vous recommander Atlas Immobilier ?' | t }}</label>
              <textarea id="pa-pitch" class="at-form-textarea" [(ngModel)]="form.pitch" name="pitch" maxlength="1000"></textarea>
            </div>
            <label class="at-consent-label">
              <input type="checkbox" [(ngModel)]="form.consent" name="consent" id="pa-consent"/>
              {{ consentText | t }}
            </label>
            @if (errorMessage()) {
              <div class="at-error-banner visible" role="alert">{{ errorMessage() | t }}</div>
            }
            <button type="submit" class="at-btn at-btn-primary at-btn-lg" [disabled]="!isValid() || submitting()">
              {{ (submitting() ? 'Envoi en cours…' : 'Envoyer ma candidature') | t }}
            </button>
          </form>
        }
      </div>
    </div></section>
  `,
  styles: [`
    .pa-layout { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 440px); gap: var(--ds-space-8); align-items: start; }
    .pa-points ul { margin: var(--ds-space-4) 0; padding-inline-start: var(--ds-space-5); display: flex; flex-direction: column; gap: var(--ds-space-3); color: var(--ds-text); }
    .pa-muted { color: var(--ds-text-muted); }
    .pa-form-card { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    @media (max-width: 900px) { .pa-layout { grid-template-columns: minmax(0, 1fr); } }
  `],
})
export class PartenairesComponent {
  private readonly api = inject(ReferralApiService);

  readonly consentText = PARTNER_CONSENT_TEXT;
  readonly submitting = signal(false);
  readonly errorMessage = signal('');
  readonly result = signal<string | null>(null);

  readonly points = [
    'Une prime égale à un mois de l’offre choisie par l’agence, hors taxes, pour chaque agence devenue cliente.',
    'La prime est acquise quand l’agence a payé deux mois, ou une année.',
    'Elle est versée chaque trimestre par virement, sur votre facture, à partir d’un seuil fixé au contrat.',
    'Un code et un lien à votre nom, et le suivi de vos recommandations par notre équipe.',
    'Réservé aux sociétés et aux auto-entrepreneurs, avec un contrat partenaire signé.',
  ];

  readonly statuses: { value: LegalStatus; label: string }[] = [
    { value: 'SOCIETE', label: 'Société' },
    { value: 'AUTO_ENTREPRENEUR', label: 'Auto-entrepreneur' },
    { value: 'PARTICULIER', label: 'Particulier' },
  ];

  form: PartnerApplication = {
    companyName: '', legalStatus: '', ice: '', contactName: '', email: '', phone: '', city: '', pitch: '', consent: false,
  };

  constructor() {
    vitrinePageMeta(() => ({
      title: 'Programme partenaires',
      description: 'Notaires, cabinets, consultants : recommandez Atlas Immobilier aux agences et recevez une prime pour chaque agence cliente.',
    }));
  }

  isValid(): boolean {
    const f = this.form;
    const iceOk = f.legalStatus === 'PARTICULIER' || /^\d{15}$/.test(f.ice.replace(/\s/g, ''));
    return !!f.companyName.trim() && !!f.legalStatus && iceOk && !!f.contactName.trim()
      && !!f.email.trim() && !!f.phone.trim() && f.consent;
  }

  submit(): void {
    if (!this.isValid() || this.submitting()) return;
    this.submitting.set(true);
    this.errorMessage.set('');
    const body = { ...this.form, ice: this.form.legalStatus === 'PARTICULIER' ? '' : this.form.ice.trim() };
    this.api.apply(body).subscribe({
      next: (r) => { this.submitting.set(false); this.result.set(r.status); },
      error: (err) => { this.submitting.set(false); this.errorMessage.set(publicLeadErrorMessage(err)); },
    });
  }
}
