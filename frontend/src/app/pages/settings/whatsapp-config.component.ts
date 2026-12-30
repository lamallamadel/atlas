import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsIconComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsToastService,
} from '../../design-system';
import type { DsBadgeStatus } from '../../design-system';
import { IntegrationsApiService, WhatsAppConfig, sinceLabel } from '../../services/integrations-api.service';
import { serverMessage } from '../../components/annonce-publication-panel.component';

/** Note de qualité Meta du numéro. */
export function qualityLabel(rating: string | null): { status: DsBadgeStatus; label: string } | null {
  switch (rating) {
    case 'GREEN': return { status: 'success', label: 'Qualité bonne' };
    case 'YELLOW': return { status: 'warning', label: 'Qualité moyenne' };
    case 'RED': return { status: 'error', label: 'Qualité faible' };
    default: return null;
  }
}

/** Erreurs de saisie détectées avant l'appel à Meta (le serveur refait les mêmes contrôles). */
export function metaIdError(value: string, required: boolean): string | null {
  const v = value.replace(/\s+/g, '');
  if (!v) return required ? 'Obligatoire.' : null;
  return /^\d{5,30}$/.test(v) ? null : 'Uniquement des chiffres, copiés depuis Meta.';
}

export function appSecretError(value: string, required: boolean): string | null {
  const v = value.trim();
  if (!v) return required ? 'Obligatoire.' : null;
  return /^[0-9a-fA-F]{32}$/.test(v) ? null : '32 caractères : chiffres et lettres de a à f.';
}

export function tokenError(value: string, required: boolean): string | null {
  const v = value.replace(/\s+/g, '');
  if (!v) return required ? 'Obligatoire.' : null;
  return v.length >= 20 ? null : 'Ce n’est pas un jeton Meta complet.';
}

/**
 * Paramètres → Intégrations → WhatsApp Business : l'administrateur relie le compte WhatsApp
 * Business de l'agence. Atlas vérifie le numéro auprès de Meta avant d'enregistrer ; les clés sont
 * chiffrées et ne se relisent pas.
 */
@Component({
  selector: 'app-whatsapp-config',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsInputComponent, DsSkeletonComponent],
  template: `
    <a class="wa-back" routerLink="/pro/parametres/integrations">
      <ds-icon name="chevron-left" [size]="16" aria-hidden="true"></ds-icon> Intégrations
    </a>

    @if (loadError()) {
      <ds-card [pad]="true" elevation="xs"><p class="wa-error" role="alert">{{ loadError() }}</p></ds-card>
    } @else if (config(); as c) {
      @if (c.configured) {
        <ds-card [pad]="true" elevation="xs">
          <section class="wa-section" aria-labelledby="wa-status">
            <div class="wa-head">
              <h3 class="wa-title" id="wa-status">Connexion</h3>
              <ds-badge [status]="c.enabled ? 'success' : 'neutral'">{{ c.enabled ? 'Active' : 'Suspendue' }}</ds-badge>
            </div>
            <p class="wa-number"><bdi dir="ltr">{{ c.displayPhoneNumber || c.phoneNumberId }}</bdi>
              @if (c.verifiedName) { <span class="wa-muted">· {{ c.verifiedName }}</span> }
              @if (quality(); as q) { <ds-badge size="sm" [status]="q.status">{{ q.label }}</ds-badge> }
            </p>
            <p class="wa-muted">
              @if (since(c.verifiedAt); as v) { Numéro confirmé par Meta {{ v }}. } @else { Pas encore contrôlé auprès de Meta. }
              @if (!c.enabled) { Les messages partent par e-mail tant que la connexion est suspendue. }
            </p>
            @if (confirmDelete()) {
              <div class="wa-confirm" role="group" aria-label="Confirmer la suppression">
                <p class="wa-text">La configuration et ses clés seront effacées d’Atlas. Les messages partiront par e-mail ; pour revenir, il faudra tout ressaisir.</p>
                <div class="wa-actions">
                  <ds-button variant="marine" size="sm" [loading]="busy() === 'delete'" [disabled]="!!busy()" (dsClick)="remove()">Supprimer</ds-button>
                  <ds-button variant="ghost" size="sm" (dsClick)="confirmDelete.set(false)">Annuler</ds-button>
                </div>
              </div>
            } @else {
              <div class="wa-actions">
                <ds-button variant="ghost" size="sm" prefixIcon="refresh" [loading]="busy() === 'test'" [disabled]="!!busy()" (dsClick)="test()">Tester la connexion</ds-button>
                <ds-button variant="ghost" size="sm" [loading]="busy() === 'enabled'" [disabled]="!!busy()" (dsClick)="toggle(!c.enabled)">{{ c.enabled ? 'Suspendre' : 'Réactiver' }}</ds-button>
                <ds-button variant="ghost" size="sm" [disabled]="!!busy()" (dsClick)="confirmDelete.set(true)">Supprimer la configuration</ds-button>
              </div>
            }
          </section>
        </ds-card>
      }

      <ds-card [pad]="true" elevation="xs">
        <form class="wa-section" aria-labelledby="wa-form" (ngSubmit)="save()" novalidate>
          <h3 class="wa-title" id="wa-form">Identifiants Meta</h3>
          <p class="wa-muted">À recopier depuis le compte Meta de l’agence. Atlas vérifie le numéro auprès de Meta avant d’enregistrer ; les clés sont chiffrées et ne s’affichent plus ensuite.</p>
          <div class="wa-grid">
            <div class="wa-field">
              <ds-input label="Identifiant du numéro (Phone number ID)" name="phoneNumberId" [(ngModel)]="form.phoneNumberId"
                (ngModelChange)="touch()" [error]="errors().phoneNumberId" [spellcheck]="false" autocomplete="off"></ds-input>
              <p class="wa-hint">WhatsApp Manager, « Configuration de l’API ».</p>
            </div>
            <div class="wa-field">
              <ds-input label="Identifiant du compte WhatsApp Business" name="businessAccountId" [(ngModel)]="form.businessAccountId"
                (ngModelChange)="touch()" [error]="errors().businessAccountId" [spellcheck]="false" autocomplete="off"></ds-input>
              <p class="wa-hint">Même page. Nécessaire pour envoyer vos modèles à Meta.</p>
            </div>
            <div class="wa-field">
              <ds-input label="Jeton d’accès permanent" name="accessToken" type="password" [(ngModel)]="form.accessToken"
                (ngModelChange)="touch()" [error]="errors().accessToken" [spellcheck]="false" autocomplete="new-password"
                [placeholder]="c.hasAccessToken ? 'Enregistré : laissez vide pour le garder' : ''"></ds-input>
              <p class="wa-hint">Paramètres de l’entreprise, « Utilisateurs système » : jeton sans expiration, avec les autorisations whatsapp_business_messaging et whatsapp_business_management.</p>
            </div>
            <div class="wa-field">
              <ds-input label="Clé secrète de l’application" name="appSecret" type="password" [(ngModel)]="form.appSecret"
                (ngModelChange)="touch()" [error]="errors().appSecret" [spellcheck]="false" autocomplete="new-password"
                [placeholder]="c.hasAppSecret ? 'Enregistrée : laissez vide pour la garder' : ''"></ds-input>
              <p class="wa-hint">Application Meta, « Paramètres », « De base ». Elle permet de vérifier que les messages reçus viennent bien de Meta.</p>
            </div>
          </div>
          @if (saveError()) { <p class="wa-alert" role="alert">{{ saveError() }}</p> }
          <div class="wa-actions wa-actions--end">
            <ds-button variant="marine" size="md" nativeType="submit" [loading]="busy() === 'save'" [disabled]="!!busy() || !canSave()">
              {{ c.configured ? 'Vérifier et enregistrer' : 'Vérifier et connecter' }}
            </ds-button>
          </div>
        </form>
      </ds-card>

      @if (c.configured && c.verifyToken) {
        <ds-card [pad]="true" elevation="xs">
          <section class="wa-section" aria-labelledby="wa-webhook">
            <h3 class="wa-title" id="wa-webhook">Messages reçus (webhook)</h3>
            <p class="wa-muted">Pour que les réponses des clients arrivent dans Atlas : dans l’application Meta, « WhatsApp », « Configuration », « Webhook », collez ces deux valeurs, validez, puis abonnez le champ « messages ».</p>
            <div class="wa-copy">
              <label class="wa-label" for="wa-url">URL de rappel</label>
              <div class="wa-copy__row">
                <input class="wa-copy__input" id="wa-url" type="text" readonly [value]="c.webhookUrl" (focus)="select($event)">
                <ds-button variant="ghost" size="md" prefixIcon="copy" (dsClick)="copy(c.webhookUrl)">Copier</ds-button>
              </div>
            </div>
            <div class="wa-copy">
              <label class="wa-label" for="wa-verify">Jeton de vérification</label>
              <div class="wa-copy__row">
                <input class="wa-copy__input" id="wa-verify" type="text" readonly [value]="c.verifyToken" (focus)="select($event)">
                <ds-button variant="ghost" size="md" prefixIcon="copy" (dsClick)="copy(c.verifyToken)">Copier</ds-button>
              </div>
            </div>
          </section>
        </ds-card>
      }
    } @else {
      <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="heading" width="200px"></ds-skeleton><ds-skeleton [lines]="4"></ds-skeleton></ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .wa-back { align-self: flex-start; gap: var(--ds-space-1); padding: 0 var(--ds-space-2); color: var(--ds-text-muted); font-size: var(--ds-text-sm); font-weight: 600; text-decoration: none; border-radius: var(--ds-radius-md); }
    .wa-back:hover { color: var(--ds-text); background: var(--ds-surface-offset); }
    .wa-back:focus-visible, .wa-copy__input:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .wa-section { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .wa-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-3); }
    .wa-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .wa-number { margin: 0; display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .wa-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .wa-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .wa-hint { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .wa-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(300px, 100%), 1fr)); gap: var(--ds-space-4); }
    .wa-field { display: flex; flex-direction: column; gap: var(--ds-space-1); }
    .wa-alert { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-error-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .wa-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .wa-actions--end { justify-content: flex-end; }
    .wa-confirm { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .wa-copy { display: flex; flex-direction: column; gap: var(--ds-space-1); }
    .wa-label { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .wa-copy__row { display: flex; gap: var(--ds-space-2); align-items: center; }
    .wa-copy__input { flex: 1; min-width: 0; height: 40px; padding: 0 var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md);
      background: var(--ds-surface-2); color: var(--ds-text); font-family: var(--ds-font-mono, monospace); font-size: var(--ds-text-sm); }
    .wa-error { margin: 0; color: var(--ds-error); }
    :host-context([data-theme='dark']) .wa-title, :host-context(.dark-theme) .wa-title { color: var(--ds-marine-light); }
    @media (max-width: 600px) { .wa-copy__row { flex-direction: column; align-items: stretch; } }
  `],
})
export class WhatsAppConfigComponent {
  private readonly api = inject(IntegrationsApiService);
  private readonly toast = inject(DsToastService);

  readonly config = signal<WhatsAppConfig | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly saveError = signal<string | null>(null);
  readonly busy = signal<'save' | 'test' | 'enabled' | 'delete' | null>(null);
  readonly confirmDelete = signal(false);
  readonly since = (iso: string | null) => sinceLabel(iso);

  form = { phoneNumberId: '', businessAccountId: '', accessToken: '', appSecret: '' };
  private readonly edits = signal(0);

  readonly quality = computed(() => qualityLabel(this.config()?.qualityRating ?? null));
  readonly errors = computed(() => {
    this.edits();
    const creating = !this.config()?.configured;
    return {
      phoneNumberId: this.form.phoneNumberId ? metaIdError(this.form.phoneNumberId, true) : null,
      businessAccountId: metaIdError(this.form.businessAccountId, false),
      accessToken: this.form.accessToken ? tokenError(this.form.accessToken, creating) : null,
      appSecret: this.form.appSecret ? appSecretError(this.form.appSecret, creating) : null,
    };
  });
  /** Tout ce que Meta exige est présent et bien formé. */
  readonly canSave = computed(() => {
    this.edits();
    const creating = !this.config()?.configured;
    return !metaIdError(this.form.phoneNumberId, true)
      && !metaIdError(this.form.businessAccountId, false)
      && !tokenError(this.form.accessToken, creating)
      && !appSecretError(this.form.appSecret, creating);
  });

  constructor() {
    this.api.whatsappConfig().subscribe({
      next: (c) => this.apply(c),
      error: (err) => this.loadError.set(
        err?.status === 403
          ? 'Seul l’administrateur de l’agence configure WhatsApp.'
          : 'Impossible de charger la configuration WhatsApp. Réessayez dans un instant.'),
    });
  }

  touch(): void {
    this.edits.update((n) => n + 1);
    this.saveError.set(null);
  }

  save(): void {
    if (!this.canSave() || this.busy()) return;
    this.busy.set('save');
    this.saveError.set(null);
    this.api.saveWhatsappConfig({
      phoneNumberId: this.form.phoneNumberId.replace(/\s+/g, ''),
      businessAccountId: this.form.businessAccountId.replace(/\s+/g, '') || null,
      accessToken: this.form.accessToken.trim() || null,
      appSecret: this.form.appSecret.trim() || null,
    }).subscribe({
      next: (c) => {
        const first = !this.config()?.configured;
        this.busy.set(null);
        this.apply(c);
        this.toast.success(first ? 'WhatsApp connecté : Meta a confirmé le numéro.' : 'Configuration enregistrée.');
      },
      error: (err) => {
        this.busy.set(null);
        // La raison de Meta reste à l'écran, près du formulaire, plutôt que dans un toast éphémère.
        this.saveError.set(serverMessage(err, 'La configuration n’a pas pu être enregistrée.'));
      },
    });
  }

  test(): void {
    this.run('test', this.api.testWhatsappConfig(), 'Connexion vérifiée auprès de Meta.');
  }

  toggle(enabled: boolean): void {
    this.run('enabled', this.api.setWhatsappEnabled(enabled), enabled ? 'Connexion réactivée.' : 'Connexion suspendue.');
  }

  remove(): void {
    this.run('delete', this.api.deleteWhatsappConfig(), 'Configuration supprimée.');
  }

  async copy(value: string | null): Promise<void> {
    if (!value) return;
    try {
      await navigator.clipboard.writeText(value);
      this.toast.success('Copié.');
    } catch {
      this.toast.error('Copie impossible : sélectionnez le texte et copiez-le.');
    }
  }

  select(event: Event): void {
    (event.target as HTMLInputElement).select();
  }

  private run(action: 'test' | 'enabled' | 'delete', request: ReturnType<IntegrationsApiService['testWhatsappConfig']>, done: string): void {
    this.busy.set(action);
    request.subscribe({
      next: (c) => {
        this.busy.set(null);
        this.confirmDelete.set(false);
        this.apply(c);
        this.toast.success(done);
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'L’opération a échoué.'));
      },
    });
  }

  /** Les secrets ne reviennent jamais du serveur : les champs se vident après chaque réponse. */
  private apply(c: WhatsAppConfig): void {
    this.config.set(c);
    this.form = {
      phoneNumberId: c.phoneNumberId ?? '',
      businessAccountId: c.businessAccountId ?? '',
      accessToken: '',
      appSecret: '',
    };
    this.touch();
  }
}
