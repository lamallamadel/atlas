import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DsAvatarComponent,
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsTextareaComponent,
  DsToastService,
} from '../../design-system';
import { Account, AccountApiService } from '../../services/account-api.service';
import { imageError } from '../../services/agency-identity-api.service';
import { AuthService } from '../../services/auth.service';
import { isManagerOrAdmin } from '../../services/agency-role';
import { serverMessage } from '../../components/annonce-publication-panel.component';

export const BIO_MAX = 600;

/** Téléphone accepté : chiffres, espaces, points, tirets, parenthèses, « + » en tête ; 8 à 15 chiffres. */
export function phoneError(value: string): string | null {
  const v = value.trim();
  if (!v) return null;
  const digits = v.replace(/\D/g, '').length;
  return /^\+?[0-9 .()-]{8,24}$/.test(v) && digits >= 8 && digits <= 15
    ? null
    : 'Numéro non valide (ex. +212 6 61 23 45 67).';
}

/**
 * Paramètres → Profil. Nom, prénom et e-mail viennent du compte de connexion (Keycloak) ; le
 * téléphone professionnel, la présentation et la photo se modifient ici.
 */
@Component({
  selector: 'app-profile-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule,
    DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent, DsSkeletonComponent, DsTextareaComponent,
  ],
  template: `
    @if (error()) {
      <ds-card [pad]="true" elevation="xs"><p class="pf-error" role="alert">{{ error() }}</p></ds-card>
    } @else if (account(); as a) {
      <ds-card [pad]="true" elevation="xs">
        <div class="pf">
          <div class="pf-head">
            <ds-avatar [name]="a.name || '?'" [src]="photoUrl()" size="xl"></ds-avatar>
            <div class="pf-id">
              <p class="pf-name">{{ a.name || 'Nom non renseigné' }}</p>
              <p class="pf-sub">
                {{ a.roleLabel || 'Membre' }} · {{ a.agencyName || 'Agence' }}
                @if (a.agencyVerified) { <ds-badge status="success" size="sm">Agence vérifiée</ds-badge> }
              </p>
            </div>
            <div class="pf-photo-actions">
              <input #photoInput class="pf-file" type="file" accept="image/jpeg,image/png,image/webp"
                tabindex="-1" aria-hidden="true" (change)="onPhoto($event)">
              <ds-button variant="ghost" size="md" prefixIcon="upload" [loading]="photoBusy()" [disabled]="photoBusy()"
                (dsClick)="photoInput.click()">{{ a.hasPhoto ? 'Changer la photo' : 'Ajouter une photo' }}</ds-button>
              @if (a.hasPhoto) {
                <ds-button variant="ghost" size="md" [disabled]="photoBusy()" (dsClick)="removePhoto()">Retirer</ds-button>
              }
            </div>
          </div>

          <section class="pf-block" aria-labelledby="pf-identity">
            <h3 class="pf-title" id="pf-identity">Identité de connexion</h3>
            <dl class="pf-fields">
              <div class="pf-field"><dt>Prénom</dt><dd>{{ a.firstName || '—' }}</dd></div>
              <div class="pf-field"><dt>Nom</dt><dd>{{ a.lastName || '—' }}</dd></div>
              <div class="pf-field"><dt>E-mail</dt><dd>{{ a.email || '—' }}</dd></div>
            </dl>
            @if (accountUrl) {
              <p class="pf-hint">Nom et e-mail se modifient dans votre compte de connexion, avec vérification de l'e-mail.</p>
              <a class="pf-link" [href]="accountUrl" target="_blank" rel="noopener">Modifier dans mon compte<span class="pf-sr"> (nouvel onglet)</span></a>
            } @else {
              <p class="pf-hint">Nom et e-mail viennent du compte de connexion ; un compte de démonstration ne peut pas les modifier.</p>
            }
          </section>

          <form class="pf-block" aria-labelledby="pf-public" (ngSubmit)="save()" novalidate>
            <h3 class="pf-title" id="pf-public">Profil professionnel</h3>
            <div class="pf-phone">
              <ds-input label="Téléphone professionnel" type="tel" name="phone" placeholder="+212 6 61 23 45 67"
                [(ngModel)]="phone" [error]="phoneErr()"></ds-input>
              <p class="pf-hint">Le numéro que vous donnez aux clients.</p>
            </div>
            <ds-textarea label="Présentation" name="bio" [rows]="4" [maxLength]="bioMax" [showCount]="true"
              placeholder="Votre expérience, vos quartiers, les langues que vous parlez" [(ngModel)]="bio"></ds-textarea>
            <div class="pf-actions">
              @if (!manager) { <p class="pf-hint">Votre rôle dans l'agence est fixé par son administrateur.</p> }
              <ds-button variant="marine" size="md" nativeType="submit" [loading]="saving()" [disabled]="saving() || !dirty() || !!phoneErr()">
                Enregistrer
              </ds-button>
            </div>
          </form>
        </div>
      </ds-card>
    } @else {
      <ds-card [pad]="true" elevation="xs">
        <div class="pf-head">
          <ds-skeleton variant="circle" width="64px" height="64px"></ds-skeleton>
          <div class="pf-id"><ds-skeleton width="220px" height="24px"></ds-skeleton><ds-skeleton width="160px" height="16px"></ds-skeleton></div>
        </div>
      </ds-card>
    }
  `,
  styles: [`
    .pf { display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .pf-head { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-4); }
    .pf-id { display: flex; flex-direction: column; gap: var(--ds-space-1); min-width: 0; flex: 1; }
    .pf-name { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-xl); font-weight: 600; color: var(--ds-text); }
    .pf-sub { margin: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pf-photo-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .pf-file { position: absolute; width: 1px; height: 1px; opacity: 0; pointer-events: none; }
    .pf-block { display: flex; flex-direction: column; align-items: stretch; gap: var(--ds-space-3); padding-top: var(--ds-space-5); border-top: 1px solid var(--ds-divider); }
    .pf-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .pf-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-4) var(--ds-space-6); margin: 0; }
    .pf-field { display: flex; flex-direction: column; gap: var(--ds-space-1); }
    .pf-field dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .pf-field dd { margin: 0; font-size: var(--ds-text-base); color: var(--ds-text); overflow-wrap: anywhere; }
    .pf-phone { display: flex; flex-direction: column; gap: var(--ds-space-1); max-width: 360px; }
    .pf-actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-3); }
    .pf-actions ds-button { margin-inline-start: auto; }
    .pf-hint { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pf-link { align-self: flex-start; border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); color: var(--ds-text);
      font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none; }
    .pf-link:hover { background: var(--ds-surface-offset); }
    .pf-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .pf-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .pf-error { margin: 0; color: var(--ds-error); }
  `],
})
export class ProfileSettingsComponent {
  private readonly api = inject(AccountApiService);
  private readonly auth = inject(AuthService);
  private readonly toast = inject(DsToastService);
  readonly accountUrl = this.auth.accountConsoleUrl();
  readonly manager = isManagerOrAdmin(this.auth);
  readonly bioMax = BIO_MAX;

  readonly account = signal<Account | null>(null);
  readonly error = signal<string | null>(null);
  readonly photoUrl = signal<string | null>(null);
  readonly saving = signal(false);
  readonly photoBusy = signal(false);

  private readonly phoneValue = signal('');
  private readonly bioValue = signal('');
  get phone(): string { return this.phoneValue(); }
  set phone(v: string) { this.phoneValue.set(v ?? ''); }
  get bio(): string { return this.bioValue(); }
  set bio(v: string) { this.bioValue.set(v ?? ''); }

  readonly phoneErr = computed(() => phoneError(this.phoneValue()));
  readonly dirty = computed(() => {
    const a = this.account();
    return !!a && (this.phoneValue().trim() !== (a.phone ?? '') || this.bioValue().trim() !== (a.bio ?? ''));
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.setPhotoUrl(null));
    this.api.me().subscribe({
      next: (a) => this.apply(a),
      error: () => this.error.set('Impossible de charger votre profil. Réessayez dans un instant.'),
    });
  }

  save(): void {
    if (!this.dirty() || this.phoneErr()) return;
    this.saving.set(true);
    this.api.update({ phone: this.phone.trim() || null, bio: this.bio.trim() || null }).subscribe({
      next: (a) => {
        this.saving.set(false);
        this.apply(a);
        this.toast.success('Profil enregistré.');
      },
      error: (err) => {
        this.saving.set(false);
        this.toast.error(serverMessage(err, 'Le profil n’a pas pu être enregistré.'));
      },
    });
  }

  onPhoto(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    const problem = imageError(file);
    if (problem) {
      this.toast.error(problem);
      return;
    }
    this.photoBusy.set(true);
    this.api.uploadPhoto(file).subscribe({
      next: (a) => {
        this.photoBusy.set(false);
        this.account.set(a);
        this.setPhotoUrl(URL.createObjectURL(file));
        this.toast.success('Photo mise à jour.');
      },
      error: (err) => {
        this.photoBusy.set(false);
        this.toast.error(serverMessage(err, 'La photo n’a pas pu être enregistrée.'));
      },
    });
  }

  removePhoto(): void {
    this.photoBusy.set(true);
    this.api.deletePhoto().subscribe({
      next: (a) => {
        this.photoBusy.set(false);
        this.account.set(a);
        this.setPhotoUrl(null);
        this.toast.success('Photo retirée.');
      },
      error: (err) => {
        this.photoBusy.set(false);
        this.toast.error(serverMessage(err, 'La photo n’a pas pu être retirée.'));
      },
    });
  }

  private apply(a: Account): void {
    this.account.set(a);
    this.phone = a.phone ?? '';
    this.bio = a.bio ?? '';
    if (a.hasPhoto && !this.photoUrl()) {
      this.api.photoUrl().subscribe({ next: (url) => this.setPhotoUrl(url), error: () => undefined });
    }
  }

  private setPhotoUrl(url: string | null): void {
    const previous = this.photoUrl();
    if (previous) URL.revokeObjectURL(previous);
    this.photoUrl.set(url);
  }
}
