import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { switchMap } from 'rxjs';
import { DsButtonComponent, DsCardComponent, DsInputComponent, DsSkeletonComponent } from '../../design-system';
import { PageHeaderComponent } from '../../design-system/patterns/page-header/page-header.component';
import { Account, AccountApiService, OnboardingStep } from '../../services/account-api.service';
import { AgencyIdentity, AgencyIdentityApiService } from '../../services/agency-identity-api.service';
import { AuthService } from '../../services/auth.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { phoneError } from '../settings/profile-settings.component';
import { ONBOARDING_RETURN_KEY } from '../../guards/onboarding.guard';
import { safeReturnUrl } from '../../utils/auth-session';

const STEP_TITLES: Record<OnboardingStep, string> = {
  AGENCY_INFO: 'Les coordonnées de votre agence',
  PROFILE_PHONE: 'Votre téléphone professionnel',
};

/**
 * Mise en route (docs/PLAN_AUTH_ONBOARDING.md, phase 2) : une étape bloquante à la fois, telle que
 * `GET /api/v1/me` la donne. Chaque étape enregistre la donnée elle-même (coordonnées de l'agence,
 * téléphone du profil) : le serveur recalcule ensuite ce qui reste, la page reprend donc où elle en
 * était après un rechargement, et un double clic ne crée rien de plus.
 */
@Component({
  selector: 'app-mise-en-route',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsCardComponent, DsInputComponent, DsSkeletonComponent, PageHeaderComponent],
  template: `
    <div class="pro-page mer">
      <ds-page-header eyebrow="Espace Pro" titleAccent="Mise en route"
        description="Une information à compléter avant d'utiliser Atlas Immobilier.">
      </ds-page-header>

      @if (loadError()) {
        <ds-card [pad]="true" elevation="xs">
          <p class="mer-error" role="alert">{{ loadError() }}</p>
          <ds-button variant="ghost" size="sm" (dsClick)="load()">Réessayer</ds-button>
        </ds-card>
      } @else if (step(); as current) {
        <ds-card [pad]="true" elevation="xs">
          @if (total() > 1) {
            <p class="mer-muted">Étape {{ position() }} sur {{ total() }}</p>
          }
          <h2 class="mer-title" tabindex="-1" id="mer-title">{{ titles[current] }}</h2>

          @if (current === 'AGENCY_INFO') {
            <p class="mer-muted">
              Vos clients les voient sur vos annonces du portail, sur la page de l'agence, dans leurs
              e-mails et sur les documents imprimés. Le reste (logo, couleurs, site) se règle plus tard dans
              Paramètres → Informations.
            </p>
            @if (identity()) {
              <form class="mer-form" (ngSubmit)="saveAgency()" novalidate aria-labelledby="mer-title">
                <ds-input class="mer-span" label="Nom de l'agence" name="name" [(ngModel)]="agency.name"
                  [error]="submitted() && !agency.name.trim() ? 'Indiquez le nom de l’agence.' : ''"></ds-input>
                <ds-input label="Ville" name="city" placeholder="Tanger" [(ngModel)]="agency.city"
                  [error]="submitted() && !agency.city.trim() ? 'Indiquez la ville.' : ''"></ds-input>
                <ds-input label="Téléphone de l'agence" type="tel" name="phone" placeholder="+212 5 39 00 11 22"
                  [(ngModel)]="agency.phone" [error]="agencyPhoneErr()"></ds-input>
                @if (saveError()) { <p class="mer-error mer-span" role="alert">{{ saveError() }}</p> }
                <div class="mer-actions mer-span">
                  <ds-button nativeType="submit" [loading]="saving()" [disabled]="saving()">Enregistrer et continuer</ds-button>
                </div>
              </form>
            } @else {
              <ds-skeleton variant="text" [lines]="3"></ds-skeleton>
            }
          } @else {
            <p class="mer-muted">
              Votre agence appelle ses clients avec son numéro : l'appel sonne d'abord sur ce téléphone, puis
              compose celui du client. Il figure aussi sur votre profil.
            </p>
            <form class="mer-form" (ngSubmit)="savePhone()" novalidate aria-labelledby="mer-title">
              <ds-input class="mer-span" label="Téléphone professionnel" type="tel" name="phone"
                placeholder="+212 6 61 23 45 67" [(ngModel)]="phone" [error]="profilePhoneErr()"></ds-input>
              @if (saveError()) { <p class="mer-error mer-span" role="alert">{{ saveError() }}</p> }
              <div class="mer-actions mer-span">
                <ds-button nativeType="submit" [loading]="saving()" [disabled]="saving()">Enregistrer et continuer</ds-button>
              </div>
            </form>
          }
        </ds-card>
      } @else {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" [lines]="4"></ds-skeleton></ds-card>
      }
    </div>
  `,
  styles: [`
    .mer { max-width: 44rem; }
    .mer-title { margin: 0 0 var(--ds-space-2); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .mer-title:focus { outline: none; }
    .mer-muted { margin: 0 0 var(--ds-space-4); color: var(--ds-text-muted); }
    .mer-error { margin: 0 0 var(--ds-space-3); color: var(--ds-error); }
    .mer-form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--ds-space-4); }
    .mer-span { grid-column: 1 / -1; }
    .mer-actions { display: flex; justify-content: flex-end; }
    @media (max-width: 600px) { .mer-form { grid-template-columns: 1fr; } }
  `],
})
export class MiseEnRouteComponent implements OnInit {
  private readonly accounts = inject(AccountApiService);
  private readonly identities = inject(AgencyIdentityApiService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly titles = STEP_TITLES;
  readonly account = signal<Account | null>(null);
  readonly identity = signal<AgencyIdentity | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly saveError = signal<string | null>(null);
  readonly saving = signal(false);
  readonly submitted = signal(false);
  /** Nombre d'étapes au premier affichage, pour « Étape 2 sur 2 ». */
  private readonly initialTotal = signal(0);

  readonly step = computed<OnboardingStep | null>(() => this.account()?.onboarding?.pending?.[0] ?? null);
  readonly total = computed(() => this.initialTotal());
  readonly position = computed(() =>
    this.initialTotal() - (this.account()?.onboarding?.pending?.length ?? 0) + 1);

  agency = { name: '', city: '', phone: '' };
  phone = '';

  // Méthodes (pas computed) : elles lisent les champs du formulaire, qui ne sont pas des signaux.
  agencyPhoneErr(): string {
    if (!this.submitted()) return '';
    return !this.agency.phone.trim() ? 'Indiquez le téléphone de l’agence.' : phoneError(this.agency.phone) ?? '';
  }

  profilePhoneErr(): string {
    if (!this.submitted()) return '';
    return !this.phone.trim() ? 'Indiquez votre téléphone.' : phoneError(this.phone) ?? '';
  }

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loadError.set(null);
    this.accounts.forget();
    this.accounts.me().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: account => this.show(account),
      error: () => this.loadError.set('Impossible de lire votre compte. Vérifiez la connexion puis réessayez.'),
    });
  }

  saveAgency(): void {
    this.submitted.set(true);
    const current = this.identity();
    if (!current || this.saving()) return;
    if (!this.agency.name.trim() || !this.agency.city.trim() || this.agencyPhoneErr()) return;
    this.saving.set(true);
    this.saveError.set(null);
    // Le serveur remplace toutes les coordonnées : les autres champs repartent tels quels.
    this.identities.update({
      name: this.agency.name.trim(),
      addressLine: current.addressLine,
      city: this.agency.city.trim(),
      phone: this.agency.phone.trim(),
      email: current.email,
      website: current.website,
      brandColor: current.brandColor ?? null,
      accentColor: current.accentColor ?? null,
    }).pipe(
      switchMap(() => { this.accounts.forget(); return this.accounts.me(); }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: account => this.afterSave(account),
      error: err => this.failed(err),
    });
  }

  savePhone(): void {
    this.submitted.set(true);
    const account = this.account();
    if (!account || this.saving() || this.profilePhoneErr()) return;
    this.saving.set(true);
    this.saveError.set(null);
    this.accounts.update({ phone: this.phone.trim(), bio: account.bio })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: a => this.afterSave(a), error: err => this.failed(err) });
  }

  private show(account: Account): void {
    this.account.set(account);
    const pending = account.onboarding?.pending ?? [];
    if (!this.initialTotal()) this.initialTotal.set(pending.length);
    if (!pending.length) {
      this.leave();
      return;
    }
    this.submitted.set(false);
    if (pending[0] === 'AGENCY_INFO' && !this.identity()) {
      this.identities.identity().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: id => {
          this.agency = { name: id.name ?? '', city: id.city ?? '', phone: id.phone ?? '' };
          this.identity.set(id);
        },
        error: () => this.loadError.set('Impossible de lire les coordonnées de l’agence. Réessayez.'),
      });
    }
    if (pending[0] === 'PROFILE_PHONE') this.phone = account.phone ?? '';
    queueMicrotask(() => document.getElementById('mer-title')?.focus());
  }

  private afterSave(account: Account): void {
    this.saving.set(false);
    this.show(account);
  }

  private failed(err: unknown): void {
    this.saving.set(false);
    this.saveError.set(serverMessage(err, 'L’enregistrement n’a pas abouti. Réessayez.'));
  }

  /** Plus rien n'attend : la page demandée au départ, sinon l'accueil du compte. */
  private leave(): void {
    const target = safeReturnUrl(sessionStorage.getItem(ONBOARDING_RETURN_KEY));
    sessionStorage.removeItem(ONBOARDING_RETURN_KEY);
    void this.router.navigateByUrl(target ?? this.auth.homeUrl(), { replaceUrl: true });
  }
}
