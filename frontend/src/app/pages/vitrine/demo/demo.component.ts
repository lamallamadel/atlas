import { Component, inject } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { VitrineService, DemoFormData, PUBLIC_CONTACT_CONSENT_TEXT, publicLeadErrorMessage } from '../../../services/vitrine.service';
import { FormsModule } from '@angular/forms';
import { DsSelectComponent } from '../../../design-system';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { translatedOptions } from '../../../i18n/translated-options';
import { REFERRAL_ENABLED } from '../../../services/referral-api.service';
import { readStoredReferral } from '../../../services/vitrine.service';
import { REFERRAL_CODE_UNKNOWN, REFERRAL_CODE_VALID, referralCodeCheck } from '../shared/vitrine-referral';

@Component({
    selector: 'app-demo',
    templateUrl: './demo.component.html',
    styleUrls: ['./demo.component.scss'],
    imports: [RouterLink, FormsModule, DsSelectComponent, TranslatePipe]
})
export class DemoComponent {
  submitting = false;
  submitted = false;
  errorMessage = '';
  readonly consentText = PUBLIC_CONTACT_CONSENT_TEXT;
  private readonly i18n = inject(PortalI18nService);
  /** Champ « code de parrainage » : seulement quand le parrainage est allumé (SF-14). */
  readonly referralOn = inject(REFERRAL_ENABLED);
  /** Vérification du code tapé, à la sortie du champ (EX-PAR-003). */
  readonly codeCheck = referralCodeCheck();
  readonly codeValidText = REFERRAL_CODE_VALID;
  readonly codeUnknownText = REFERRAL_CODE_UNKNOWN;
  /** Code donné par la page Parrainage (`/biz/demo?code=…`), sinon celui d'un lien. */
  private readonly typedCode = this.referralOn
    ? (inject(ActivatedRoute).snapshot.queryParamMap.get('code') ?? '').trim().toUpperCase().slice(0, 16)
    : '';

  form: DemoFormData = {
    nom: '', email: '', tel: '', ville: '', actorType: '',
    teamSize: '', listingVolume: '', desiredPlan: '',
    needs: [], message: '', consent: false,
    referralCode: this.referralOn ? (this.typedCode || readStoredReferral()?.code || '') : ''
  };

  readonly needOptions = [
    'Publication d\'annonces', 'CRM & leads', 'Agenda & visites',
    'WhatsApp Business', 'Analytiques', 'Multi-agences', 'Promoteur / programmes'
  ];

  readonly villes = translatedOptions(this.i18n, [
    { value: 'Casablanca', label: 'Casablanca' },
    { value: 'Rabat', label: 'Rabat' },
    { value: 'Tanger', label: 'Tanger' },
    { value: 'Marrakech', label: 'Marrakech' },
    { value: 'Fès', label: 'Fès' },
    { value: 'Agadir', label: 'Agadir' },
    { value: 'Autres', label: 'Autres villes' }
  ]);

  readonly actorTypes = translatedOptions(this.i18n, [
    { value: 'agence', label: 'Agence immobilière' },
    { value: 'promoteur', label: 'Promoteur immobilier' },
    { value: 'agent', label: 'Agent indépendant' },
    { value: 'reseau', label: 'Réseau d\'agences' },
    { value: 'autre', label: 'Autre profil' }
  ]);

  readonly teamSizes = translatedOptions(this.i18n, [
    { value: '1-3', label: '1–3 personnes' },
    { value: '4-10', label: '4–10 personnes' },
    { value: '11-30', label: '11–30 personnes' },
    { value: '30+', label: '30+ personnes' }
  ]);

  /** Les niveaux de la page Tarifs (Essentiel, Agence, Premium, Réseau ; grille du 2026-12-29). */
  readonly desiredPlans = translatedOptions(this.i18n, [
    { value: '', label: 'Je ne sais pas encore' },
    { value: 'essentiel', label: 'Palier Essentiel' },
    { value: 'agence', label: 'Palier Agence' },
    { value: 'premium', label: 'Palier Premium' },
    { value: 'reseau', label: 'Palier Réseau' }
  ]);

  constructor(private vitrineService: VitrineService, private router: Router) {
    if (this.typedCode) this.codeCheck.check(this.typedCode);
  }

  checkReferralCode(): void {
    this.codeCheck.check(this.form.referralCode);
  }

  toggleNeed(need: string): void {
    const idx = this.form.needs.indexOf(need);
    if (idx === -1) this.form.needs.push(need);
    else this.form.needs.splice(idx, 1);
  }

  hasNeed(need: string): boolean { return this.form.needs.includes(need); }

  isValid(): boolean {
    return !!this.form.nom && !!this.form.email && !!this.form.tel && !!this.form.actorType && this.form.consent;
  }

  submit(): void {
    if (!this.isValid() || this.submitting) return;
    this.submitting = true;
    this.errorMessage = '';
    this.vitrineService.submitDemoRequest(this.form).subscribe({
      next: () => { this.submitting = false; this.submitted = true; },
      error: (err) => { this.submitting = false; this.errorMessage = publicLeadErrorMessage(err); }
    });
  }
}
