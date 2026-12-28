import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsToastService,
} from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { AccountApiService, initialsOf } from '../../services/account-api.service';
import {
  AgencyIdentity,
  AgencyIdentityApiService,
  AgencyIdentityUpdate,
  imageError,
} from '../../services/agency-identity-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { phoneError } from './profile-settings.component';
import { AgencySettings, AgencyVerification, MarketplaceApiService } from '../../services/marketplace-api.service';
import { AgencyVerificationPanelComponent } from '../marketplace/agency-verification-panel.component';
import { agencyRoleOf } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { AgencyDomainSettingsComponent } from './agency-domain-settings.component';
import { AgencyEmailSenderSettingsComponent } from './agency-email-sender-settings.component';
import { AgencyThemeService } from '../../services/agency-theme.service';
import { agencyThemeVars, brandColorError, normalizeHex } from '../../utils/agency-theme';

const TRANSACTION_LABELS: Record<string, string> = { SALE: 'Vente', RENT: 'Location' };

/** Zones regroupées par ville : « Tanger : Centre, Malabata · Tétouan ». */
export function zonesLabel(zones: { city: string; district: string | null }[]): string {
  const byCity = new Map<string, string[]>();
  for (const z of zones) {
    const city = z.city.trim();
    if (!city) continue;
    const districts = byCity.get(city) ?? [];
    if (z.district?.trim()) districts.push(z.district.trim());
    byCity.set(city, districts);
  }
  return [...byCity].map(([city, d]) => (d.length ? `${city} : ${d.join(', ')}` : city)).join(' · ');
}

/** Libellé et couleur du statut de vérification de l'agence. */
export function verificationBadge(
  verified: boolean,
  v: AgencyVerification | null,
): { status: DsBadgeStatus; label: string } {
  if (verified || v?.status === 'VERIFIED') return { status: 'success', label: 'Agence vérifiée' };
  if (v?.status === 'PENDING') return { status: 'info', label: 'Vérification en cours' };
  if (v?.status === 'REJECTED') return { status: 'error', label: 'Vérification refusée' };
  return { status: 'warning', label: 'Non vérifiée' };
}

/** Erreur de l'e-mail de l'agence (vide accepté). */
export function emailError(value: string): string | null {
  const v = value.trim();
  return !v || /^[^@\s]+@[^@\s]+\.[^@\s]{2,}$/.test(v) ? null : 'E-mail non valide.';
}

type IdentityForm = { [K in keyof AgencyIdentityUpdate]-?: string };

function formOf(i: AgencyIdentity): IdentityForm {
  return {
    name: i.name ?? '', addressLine: i.addressLine ?? '', city: i.city ?? '',
    phone: i.phone ?? '', email: i.email ?? '', website: i.website ?? '',
    brandColor: i.brandColor ?? '', accentColor: i.accentColor ?? '',
  };
}

/**
 * Paramètres → Agence → Informations : nom, coordonnées et logo de l'agence (modifiables par
 * l'administrateur et les managers), statut de vérification et profil public de la bourse aux
 * mandats. Le profil public se modifie sur sa page (`/pro/mandats/profil`) ; sans le module de la
 * bourse, seules l'identité et les coordonnées s'affichent.
 */
@Component({
  selector: 'app-agency-info-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule, RouterLink,
    DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent, DsSkeletonComponent,
    AgencyVerificationPanelComponent, AgencyDomainSettingsComponent, AgencyEmailSenderSettingsComponent,
  ],
  template: `
    @if (error()) {
      <ds-card [pad]="true" elevation="xs"><p class="ai-error" role="alert">{{ error() }}</p></ds-card>
    } @else if (identity(); as id) {
      <ds-card [pad]="true" elevation="xs">
        <div class="ai-card">
          <div class="ai-head">
            <h3 class="ai-title">Identité et coordonnées</h3>
            <ds-badge [status]="badge().status">{{ badge().label }}</ds-badge>
          </div>
          <p class="ai-muted ai-where">
            Vos clients voient ce nom, ce logo et ces coordonnées sur vos annonces du portail, sur la page
            de l'agence, dans les e-mails qu'ils reçoivent et sur les fiches et projets de compromis imprimés.
            @if (id.publicPath) {
              <a class="ai-public" [href]="id.publicPath" target="_blank" rel="noopener">Voir la page publique<span class="ai-sr"> (nouvel onglet)</span></a>
            }
          </p>

          <div class="ai-logo">
            <div class="ai-logo__frame" [class.ai-logo__frame--empty]="!logoUrl()">
              @if (logoUrl()) { <img [src]="logoUrl()" [alt]="'Logo de ' + (id.name || 'l’agence')"> }
              @else { <span aria-hidden="true">{{ initials() }}</span> }
            </div>
            <div class="ai-logo__text">
              <span class="ai-strong">Logo</span>
              <span class="ai-muted">JPEG, PNG ou WebP, 5 Mo au plus. Un logo carré sur fond clair rend le mieux.</span>
              @if (id.canEdit) {
                <div class="ai-logo__actions">
                  <input #logoInput class="ai-file" type="file" accept="image/jpeg,image/png,image/webp"
                    tabindex="-1" aria-hidden="true" (change)="onLogo($event)">
                  <ds-button variant="ghost" size="sm" prefixIcon="upload" [loading]="logoBusy()" [disabled]="logoBusy()"
                    (dsClick)="logoInput.click()">{{ id.hasLogo ? 'Changer le logo' : 'Ajouter un logo' }}</ds-button>
                  @if (id.hasLogo) {
                    <ds-button variant="ghost" size="sm" [disabled]="logoBusy()" (dsClick)="removeLogo()">Retirer</ds-button>
                  }
                </div>
              }
            </div>
          </div>

          @if (id.canEdit) {
            <form class="ai-form" (ngSubmit)="save()" novalidate>
              <ds-input class="ai-span" label="Nom de l'agence" name="name" [(ngModel)]="form.name" (ngModelChange)="touch()"
                [error]="nameErr()"></ds-input>
              <ds-input class="ai-span" label="Adresse" name="addressLine" placeholder="12, avenue Mohammed VI" [(ngModel)]="form.addressLine" (ngModelChange)="touch()"></ds-input>
              <ds-input label="Ville" name="city" placeholder="Tanger" [(ngModel)]="form.city" (ngModelChange)="touch()"></ds-input>
              <ds-input label="Téléphone de l'agence" type="tel" name="phone" placeholder="+212 5 39 00 11 22" [(ngModel)]="form.phone"
                (ngModelChange)="touch()" [error]="phoneErr()"></ds-input>
              <ds-input label="E-mail de contact" type="email" name="email" placeholder="contact@agence.ma" [(ngModel)]="form.email"
                (ngModelChange)="touch()" [error]="emailErr()"></ds-input>
              <ds-input label="Site web" name="website" placeholder="agence.ma" [(ngModel)]="form.website" (ngModelChange)="touch()"></ds-input>
              <fieldset class="ai-colors ai-span">
                <legend class="ai-strong">Couleurs de l'agence</legend>
                <p class="ai-muted">Elles remplacent celles d'Atlas dans l'application (thème clair) et sur la page de l'agence du portail. Laissez vide pour garder celles d'Atlas.</p>
                <div class="ai-color">
                  <input class="ai-swatch" type="color" aria-label="Choisir la couleur principale"
                    [value]="hexOr(form.brandColor, '#0d2c4a')" (input)="pick('brandColor', $event)">
                  <ds-input label="Couleur principale (bandeaux, titres)" name="brandColor" placeholder="#0d2c4a"
                    [(ngModel)]="form.brandColor" (ngModelChange)="touch()" [error]="brandErr()"></ds-input>
                </div>
                <div class="ai-color">
                  <input class="ai-swatch" type="color" aria-label="Choisir la couleur d'accent"
                    [value]="hexOr(form.accentColor, '#b55126')" (input)="pick('accentColor', $event)">
                  <ds-input label="Couleur d'accent (boutons)" name="accentColor" placeholder="#b55126"
                    [(ngModel)]="form.accentColor" (ngModelChange)="touch()" [error]="accentErr()"></ds-input>
                </div>
                <div class="ai-preview" [style]="previewVars()" aria-hidden="true" data-testid="brand-preview">
                  <span class="ai-preview__band">{{ form.name || 'Votre agence' }}</span>
                  <span class="ai-preview__btn">Contacter l'agence</span>
                </div>
                @if (form.brandColor || form.accentColor) {
                  <ds-button variant="ghost" size="sm" (dsClick)="resetColors()">Revenir aux couleurs d'Atlas</ds-button>
                }
              </fieldset>
              <div class="ai-actions ai-span">
                <ds-button variant="marine" size="md" nativeType="submit" [loading]="saving()"
                  [disabled]="saving() || !dirty() || invalid()">Enregistrer</ds-button>
              </div>
            </form>
          } @else {
            <dl class="ai-fields">
              <div class="ai-field"><dt>Nom de l'agence</dt><dd>{{ id.name || '—' }}</dd></div>
              <div class="ai-field"><dt>Adresse</dt><dd>{{ address(id) || '—' }}</dd></div>
              <div class="ai-field"><dt>Téléphone</dt><dd>@if (id.phone) { <bdi dir="ltr">{{ id.phone }}</bdi> } @else { — }</dd></div>
              <div class="ai-field"><dt>E-mail</dt><dd>{{ id.email || '—' }}</dd></div>
              <div class="ai-field"><dt>Site web</dt><dd>{{ id.website || '—' }}</dd></div>
              <div class="ai-field"><dt>Couleurs</dt><dd>{{ colors(id) || 'Celles d’Atlas' }}</dd></div>
            </dl>
            <p class="ai-muted">Seuls l'administrateur et les managers modifient ces informations.</p>
          }

          @if (verification(); as v) {
            @if (v.rc || v.ice) {
              <dl class="ai-fields ai-fields--legal">
                @if (v.rc) { <div class="ai-field"><dt>Registre de commerce</dt><dd>{{ v.rc }}</dd></div> }
                @if (v.ice) { <div class="ai-field"><dt>ICE</dt><dd>{{ v.ice }}</dd></div> }
              </dl>
            }
          }
        </div>
      </ds-card>

      @if (id.canEdit && isAdmin) {
        <app-agency-domain-settings></app-agency-domain-settings>
        <app-agency-email-sender-settings></app-agency-email-sender-settings>
      }

      @if (profile(); as p) {
        <ds-card [pad]="true" elevation="xs">
          <div class="ai-card">
            <div class="ai-head">
              <div>
                <h3 class="ai-title">Profil public</h3>
                <p class="ai-muted">Ce que les propriétaires voient de l'agence dans l'annuaire de la bourse aux mandats.</p>
              </div>
              <a class="ai-link" routerLink="/pro/mandats/profil">Modifier le profil</a>
            </div>
            <dl class="ai-fields">
              <div class="ai-field ai-field--wide"><dt>Présentation</dt><dd class="ai-pre">{{ p.description || 'Pas encore de présentation.' }}</dd></div>
              <div class="ai-field"><dt>Langues parlées</dt><dd>{{ p.languages.length ? p.languages.join(', ') : '—' }}</dd></div>
              <div class="ai-field"><dt>Types de biens</dt><dd>{{ p.propertyTypes.length ? p.propertyTypes.join(', ') : '—' }}</dd></div>
              <div class="ai-field"><dt>Transactions</dt><dd>{{ transactions() || '—' }}</dd></div>
              <div class="ai-field"><dt>Zones d'intervention</dt><dd>{{ zones() || '—' }}</dd></div>
            </dl>
          </div>
        </ds-card>
      }

      @if (showVerificationPanel()) {
        <app-agency-verification-panel [verification]="verification()" (changed)="verification.set($event)"></app-agency-verification-panel>
      }
    } @else {
      <ds-card [pad]="true" elevation="xs">
        <ds-skeleton variant="heading" width="180px"></ds-skeleton>
        <ds-skeleton [lines]="3"></ds-skeleton>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ai-card { display: flex; flex-direction: column; gap: var(--ds-space-5); }
    .ai-head { display: flex; flex-wrap: wrap; align-items: flex-start; justify-content: space-between; gap: var(--ds-space-3); }
    .ai-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .ai-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ai-head .ai-muted { margin-top: var(--ds-space-1); }
    .ai-strong { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .ai-where { margin: 0; max-width: 72ch; }
    .ai-public { display: inline; min-height: 0 !important; padding: 0 !important; margin-inline-start: var(--ds-space-1); font-weight: 600; color: var(--ds-marine); text-decoration: underline; text-underline-offset: 3px; }
    :host-context([data-theme='dark']) .ai-public, :host-context(.dark-theme) .ai-public { color: var(--ds-marine-light); }
    .ai-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .ai-logo { display: flex; align-items: center; gap: var(--ds-space-4); }
    .ai-logo__frame { flex: none; width: 88px; height: 88px; border-radius: var(--ds-radius-lg); border: 1px solid var(--ds-border);
      background: var(--ds-surface); display: flex; align-items: center; justify-content: center; overflow: hidden; }
    .ai-logo__frame img { width: 100%; height: 100%; object-fit: contain; }
    .ai-logo__frame--empty { background: var(--ds-marine-hl); color: var(--ds-marine); font-family: var(--ds-font-display); font-size: var(--ds-text-xl); font-weight: 700; }
    .ai-logo__text { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-1); min-width: 0; }
    .ai-logo__actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); margin-top: var(--ds-space-1); }
    .ai-file { position: absolute; width: 1px; height: 1px; opacity: 0; pointer-events: none; }
    .ai-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); gap: var(--ds-space-4); }
    .ai-span { grid-column: 1 / -1; }
    .ai-actions { display: flex; justify-content: flex-end; }
    .ai-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-4) var(--ds-space-6); margin: 0; }
    .ai-fields--legal { padding-top: var(--ds-space-4); border-top: 1px solid var(--ds-divider); }
    .ai-field { display: flex; flex-direction: column; gap: var(--ds-space-1); padding-bottom: var(--ds-space-3); border-bottom: 1px solid var(--ds-divider); }
    .ai-field--wide { grid-column: 1 / -1; }
    .ai-field dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .ai-field dd { margin: 0; font-size: var(--ds-text-base); color: var(--ds-text); overflow-wrap: anywhere; }
    .ai-pre { white-space: pre-line; }
    .ai-link { display: inline-flex; align-items: center; min-height: 40px; padding: 0 var(--ds-space-4); border: 1px solid var(--ds-border);
      border-radius: var(--ds-radius-md); color: var(--ds-text); font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none; }
    .ai-link:hover { background: var(--ds-surface-offset); }
    .ai-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ai-error { margin: 0; color: var(--ds-error); }
    .ai-colors { display: flex; flex-direction: column; gap: var(--ds-space-3); margin: 0; padding: var(--ds-space-4) 0 0; border: none; border-top: 1px solid var(--ds-divider); }
    .ai-colors legend { padding: 0; }
    .ai-color { display: flex; align-items: flex-end; gap: var(--ds-space-3); max-width: 420px; }
    .ai-color ds-input { flex: 1; }
    .ai-swatch { flex: none; width: 44px; height: 44px; padding: 2px; border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); cursor: pointer; }
    .ai-swatch:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .ai-preview { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3); max-width: 420px; padding: var(--ds-space-3) var(--ds-space-4);
      border-radius: var(--ds-radius-md); background: var(--ds-marine); color: #ffffff; }
    .ai-preview__band { font-family: var(--ds-font-display); font-weight: 700; overflow-wrap: anywhere; }
    .ai-preview__btn { flex: none; padding: var(--ds-space-1) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-primary); color: #ffffff; font-size: var(--ds-text-sm); font-weight: 600; }
    :host-context([data-theme='dark']) .ai-logo__frame--empty,
    :host-context(.dark-theme) .ai-logo__frame--empty { color: var(--ds-marine-light); }
  `],
})
export class AgencyInfoSettingsComponent {
  private readonly api = inject(AgencyIdentityApiService);
  private readonly accounts = inject(AccountApiService);
  private readonly marketplace = inject(MarketplaceApiService);
  private readonly toast = inject(DsToastService);
  private readonly agencyTheme = inject(AgencyThemeService);
  /** Le domaine propre est à l'administrateur ; le manager modifie le reste de la page. */
  readonly isAdmin = agencyRoleOf(inject(AuthService)) === 'ADMIN';

  readonly identity = signal<AgencyIdentity | null>(null);
  readonly profile = signal<AgencySettings | null>(null);
  readonly verification = signal<AgencyVerification | null>(null);
  readonly error = signal<string | null>(null);
  readonly logoUrl = signal<string | null>(null);
  readonly saving = signal(false);
  readonly logoBusy = signal(false);

  form: IdentityForm = formOf({} as AgencyIdentity);
  /** Version du formulaire : les champs liés par ngModel ne sont pas des signaux. */
  private readonly edits = signal(0);

  readonly badge = computed(() =>
    verificationBadge(this.identity()?.verified || this.profile()?.verified || false, this.verification()));
  readonly transactions = computed(() =>
    (this.profile()?.transactions ?? []).map((t) => TRANSACTION_LABELS[t] ?? t).join(', '));
  readonly zones = computed(() => zonesLabel(this.profile()?.zones ?? []));
  readonly initials = computed(() => initialsOf(this.identity()?.name ?? ''));
  readonly nameErr = computed(() => (this.edits(), this.form.name.trim() ? null : 'Indiquez le nom de l’agence.'));
  readonly phoneErr = computed(() => (this.edits(), phoneError(this.form.phone)));
  readonly emailErr = computed(() => (this.edits(), emailError(this.form.email)));
  readonly brandErr = computed(() => (this.edits(), brandColorError(this.form.brandColor)));
  readonly accentErr = computed(() => (this.edits(), brandColorError(this.form.accentColor)));
  /** Aperçu : bandeau et bouton aux couleurs saisies (celles d'Atlas tant qu'elles ne sont pas valides). */
  readonly previewVars = computed(() => (this.edits(), agencyThemeVars(this.form.brandColor, this.form.accentColor)));
  readonly invalid = computed(() =>
    !!(this.nameErr() || this.phoneErr() || this.emailErr() || this.brandErr() || this.accentErr()));
  readonly dirty = computed(() => {
    this.edits();
    const i = this.identity();
    if (!i) return false;
    const saved = formOf(i);
    return (Object.keys(saved) as (keyof IdentityForm)[]).some((k) => this.form[k].trim() !== saved[k]);
  });
  /** Parcours de vérification, seulement s'il reste quelque chose à faire. */
  readonly showVerificationPanel = computed(() => {
    const v = this.verification();
    return !!v && v.status !== 'VERIFIED' && !this.identity()?.verified;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.setLogoUrl(null));
    this.api.identity().subscribe({
      next: (i) => this.apply(i),
      error: () => this.error.set('Impossible de charger les informations de l’agence. Réessayez dans un instant.'),
    });
    // Profil et vérification dépendent du module « Bourse aux mandats » : sans lui (403), on
    // n'affiche que l'identité.
    this.marketplace.settings().subscribe({ next: (p) => this.profile.set(p), error: () => this.profile.set(null) });
    this.marketplace.verification().subscribe({ next: (v) => this.verification.set(v), error: () => this.verification.set(null) });
  }

  touch(): void {
    this.edits.update((n) => n + 1);
  }

  address(i: AgencyIdentity): string {
    return [i.addressLine, i.city].filter(Boolean).join(', ');
  }

  /** Couleurs choisies par l'agence ; vide si elle garde celles d'Atlas. */
  colors(i: AgencyIdentity): string {
    return [i.brandColor, i.accentColor].filter(Boolean).join(', ');
  }

  save(): void {
    if (!this.dirty() || this.invalid()) return;
    this.saving.set(true);
    const body: AgencyIdentityUpdate = {
      name: this.form.name.trim(),
      addressLine: this.form.addressLine.trim() || null,
      city: this.form.city.trim() || null,
      phone: this.form.phone.trim() || null,
      email: this.form.email.trim() || null,
      website: this.form.website.trim() || null,
      brandColor: normalizeHex(this.form.brandColor),
      accentColor: normalizeHex(this.form.accentColor),
    };
    this.api.update(body).subscribe({
      next: (i) => {
        this.saving.set(false);
        this.apply(i);
        this.accounts.forget();
        this.agencyTheme.set(i.brandColor, i.accentColor);
        this.toast.success('Informations de l’agence enregistrées.');
      },
      error: (err) => {
        this.saving.set(false);
        this.toast.error(serverMessage(err, 'Les informations n’ont pas pu être enregistrées.'));
      },
    });
  }

  hexOr(value: string, fallback: string): string {
    return normalizeHex(value) ?? fallback;
  }

  pick(field: 'brandColor' | 'accentColor', event: Event): void {
    this.form[field] = (event.target as HTMLInputElement).value;
    this.touch();
  }

  resetColors(): void {
    this.form.brandColor = '';
    this.form.accentColor = '';
    this.touch();
  }

  onLogo(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    const problem = imageError(file);
    if (problem) {
      this.toast.error(problem);
      return;
    }
    this.logoBusy.set(true);
    this.api.uploadLogo(file).subscribe({
      next: (i) => {
        this.logoBusy.set(false);
        this.identity.set(i);
        this.setLogoUrl(URL.createObjectURL(file));
        this.toast.success('Logo mis à jour.');
      },
      error: (err) => {
        this.logoBusy.set(false);
        this.toast.error(serverMessage(err, 'Le logo n’a pas pu être enregistré.'));
      },
    });
  }

  removeLogo(): void {
    this.logoBusy.set(true);
    this.api.deleteLogo().subscribe({
      next: (i) => {
        this.logoBusy.set(false);
        this.identity.set(i);
        this.setLogoUrl(null);
        this.toast.success('Logo retiré.');
      },
      error: (err) => {
        this.logoBusy.set(false);
        this.toast.error(serverMessage(err, 'Le logo n’a pas pu être retiré.'));
      },
    });
  }

  private apply(i: AgencyIdentity): void {
    this.identity.set(i);
    this.form = formOf(i);
    this.touch();
    if (i.hasLogo && !this.logoUrl()) {
      this.api.logoUrl().subscribe({ next: (url) => this.setLogoUrl(url), error: () => undefined });
    }
  }

  private setLogoUrl(url: string | null): void {
    const previous = this.logoUrl();
    if (previous) URL.revokeObjectURL(previous);
    this.logoUrl.set(url);
  }
}
