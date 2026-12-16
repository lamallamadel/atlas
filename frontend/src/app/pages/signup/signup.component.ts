import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCheckboxComponent, DsInputComponent, DsSelectComponent, DsTextareaComponent } from '../../design-system';
import type { DsSelectOption } from '../../design-system';
import { AuthHeroComponent } from '../../design-system/patterns/auth-hero/auth-hero.component';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { AgencyRequestForm, PlatformApiService } from '../../services/platform-api.service';
import { FieldErrors, missingFields } from '../../utils/form-checks';

type Field = keyof AgencyRequestForm;

const REQUIRED: Partial<Record<Field, string>> = {
  agencyName: 'Indiquez le nom de l’agence.',
  city: 'Indiquez la ville.',
  firstName: 'Indiquez votre prénom.',
  lastName: 'Indiquez votre nom.',
  email: 'Indiquez une adresse e-mail valide.',
  phone: 'Indiquez votre téléphone.',
};

/**
 * Inscription d'une agence (SF-26, EX-PLT-008) : une demande que l'équipe Atlas étudie. Aucun mot
 * de passe ici ; il se choisit depuis l'e-mail d'invitation, une fois l'agence créée.
 */
@Component({
  selector: 'app-signup',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, AuthHeroComponent, DsButtonComponent, DsCheckboxComponent, DsInputComponent, DsSelectComponent, DsTextareaComponent],
  styleUrls: ['./signup.component.scss'],
  template: `
    <ds-auth-hero eyebrow="Agences" titleBefore="Ouvrez votre" titleAccent="agence"
      subtitle="Laissez vos coordonnées. L’équipe Atlas étudie votre demande et vous recontacte."
      heroDisplay="Vos annonces, vos clients et vos visites au même endroit." heroSub="Essai gratuit de 14 jours, sans carte bancaire.">
      @if (sent()) {
        <div class="su-form" role="status">
          <h2 class="su-title">Votre demande est envoyée</h2>
          <p class="su-text">L’équipe Atlas vous recontacte à {{ form.email }} ou au {{ form.phone }}. Une fois l’agence créée, vous recevrez un e-mail pour choisir votre mot de passe.</p>
          <p class="su-text"><a routerLink="/">Retour à l’accueil</a></p>
        </div>
      } @else {
        <form class="su-form" (ngSubmit)="submit()" novalidate>
          <ds-input label="Nom de l’agence" name="agencyName" autocomplete="organization" [(ngModel)]="form.agencyName" [error]="errors().agencyName ?? null"></ds-input>
          <ds-input label="Ville" name="city" autocomplete="address-level2" [(ngModel)]="form.city" [error]="errors().city ?? null"></ds-input>
          <div class="su-row">
            <ds-input label="Prénom" name="firstName" autocomplete="given-name" [(ngModel)]="form.firstName" [error]="errors().firstName ?? null"></ds-input>
            <ds-input label="Nom" name="lastName" autocomplete="family-name" [(ngModel)]="form.lastName" [error]="errors().lastName ?? null"></ds-input>
          </div>
          <ds-input label="E-mail professionnel" type="email" name="email" autocomplete="email" [(ngModel)]="form.email" [error]="errors().email ?? null"></ds-input>
          <ds-input label="Téléphone" type="tel" name="phone" autocomplete="tel" placeholder="06 12 34 56 78" [(ngModel)]="form.phone" [error]="errors().phone ?? null"></ds-input>
          <ds-select label="Taille de l’équipe (facultatif)" name="teamSize" [options]="sizes" [(ngModel)]="form.teamSize"></ds-select>
          <ds-textarea label="Votre message (facultatif)" name="message" [rows]="3" [maxLength]="2000" [(ngModel)]="form.message"></ds-textarea>
          <ds-checkbox name="consent" [(ngModel)]="form.consent" [error]="errors().consent ?? null"
            label="J’accepte que l’équipe Atlas Immobilier utilise ces informations pour étudier ma demande et me recontacter."></ds-checkbox>
          <p class="su-text"><a routerLink="/confidentialite">Politique de confidentialité</a></p>
          @if (error()) { <p class="su-error" role="alert">{{ error() }}</p> }
          <ds-button variant="marine" nativeType="submit" [loading]="busy()" [disabled]="busy()">Envoyer ma demande</ds-button>
          <p class="su-text">Déjà un compte ? <a routerLink="/login">Se connecter</a></p>
          <p class="su-text">Vous vendez ou louez votre bien ? <a routerLink="/proprietaire/inscription">Espace propriétaire</a></p>
        </form>
      }
    </ds-auth-hero>
  `,
})
export class SignupComponent {
  private readonly api = inject(PlatformApiService);

  readonly sizes: DsSelectOption[] = [
    { value: '', label: 'Non précisée' },
    { value: '1-2', label: '1 à 2 personnes' },
    { value: '3-10', label: '3 à 10 personnes' },
    { value: '11-30', label: '11 à 30 personnes' },
    { value: '30+', label: 'Plus de 30 personnes' },
  ];
  readonly form: AgencyRequestForm = {
    agencyName: '', city: '', firstName: '', lastName: '', email: '', phone: '', teamSize: '', message: '', consent: false,
  };
  readonly errors = signal<FieldErrors<Field>>({});
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  readonly sent = signal(false);

  submit(): void {
    const errors = missingFields<Field>(this.form, REQUIRED, ['email']);
    if (!this.form.consent) errors.consent = 'Cochez la case pour que nous puissions vous répondre.';
    this.errors.set(errors);
    this.error.set(null);
    if (Object.keys(errors).length || this.busy()) return;
    this.busy.set(true);
    const f = this.form;
    this.api.submitRequest({
      ...f, agencyName: f.agencyName.trim(), city: f.city.trim(), firstName: f.firstName.trim(), lastName: f.lastName.trim(),
      email: f.email.trim(), phone: f.phone.trim(), message: f.message.trim(),
    }).subscribe({
      next: () => { this.busy.set(false); this.sent.set(true); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'La demande n’est pas partie. Vérifiez la connexion, puis recommencez.')); },
    });
  }
}
