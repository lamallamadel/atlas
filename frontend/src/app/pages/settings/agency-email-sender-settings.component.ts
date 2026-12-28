import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent, DsSelectComponent, DsToastService } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { AgencySender, AgencySenderApiService } from '../../services/agency-sender-api.service';

interface SenderDraft {
  fromName: string;
  fromEmail: string;
  replyTo: string;
  smtpHost: string;
  smtpPort: number;
  security: 'STARTTLS' | 'SSL';
  username: string;
  password: string;
}

const EMAIL = /^[^\s@<>]+@([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/i;

/** Message d'erreur d'une adresse e-mail saisie, ou null. */
export function senderEmailError(value: string, required: boolean): string | null {
  const v = value.trim();
  if (!v) return required ? 'Adresse obligatoire.' : null;
  return EMAIL.test(v) ? null : 'Adresse non valide, par exemple contact@mon-agence.ma.';
}

function draftOf(s: AgencySender | null): SenderDraft {
  return {
    fromName: s?.fromName ?? '',
    fromEmail: s?.fromEmail ?? '',
    replyTo: s?.replyTo ?? '',
    smtpHost: s?.smtpHost ?? '',
    smtpPort: s?.smtpPort ?? 587,
    security: s?.security ?? 'STARTTLS',
    username: s?.username ?? '',
    password: '',
  };
}

/**
 * Paramètres → Informations : expéditeur des e-mails de l'agence (SF-13, EX-MB-006). L'administrateur
 * relie le serveur d'envoi de sa messagerie ; les e-mails aux clients partent alors de son adresse.
 * Le mot de passe n'est jamais réaffiché. Réservé à l'administrateur : un manager ne voit pas la carte.
 */
@Component({
  selector: 'app-agency-email-sender-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent, DsSelectComponent],
  template: `
    @if (sender(); as s) {
      <ds-card [pad]="true" elevation="xs">
        <div class="es-card">
          <div class="es-head">
            <div>
              <h3 class="es-title">Expéditeur des e-mails</h3>
              <p class="es-muted">Les e-mails à vos clients (confirmations de visite, rappels, relances) partent de l'adresse de l'agence, par le serveur d'envoi de votre messagerie (Google Workspace, OVH, Zoho…).</p>
            </div>
            @if (s.configured) {
              <ds-badge status="success" size="sm">{{ s.fromEmail }}</ds-badge>
            } @else {
              <ds-badge status="warning" size="sm">Aucun e-mail client ne part</ds-badge>
            }
          </div>
          <form class="es-form" (ngSubmit)="save()" novalidate>
            <div class="es-grid">
              <ds-input label="Nom affiché" name="fromName" placeholder="Agence du Port" [(ngModel)]="draft.fromName"></ds-input>
              <ds-input label="Adresse d'expédition" name="fromEmail" type="email" placeholder="contact@mon-agence.ma"
                [(ngModel)]="draft.fromEmail" (ngModelChange)="touch()" [error]="fromError()"></ds-input>
              <ds-input label="Adresse de réponse (facultative)" name="replyTo" type="email"
                [(ngModel)]="draft.replyTo" (ngModelChange)="touch()" [error]="replyError()"></ds-input>
              <ds-input label="Serveur d'envoi" name="smtpHost" placeholder="smtp.gmail.com" [(ngModel)]="draft.smtpHost" (ngModelChange)="touch()"></ds-input>
              <ds-select label="Sécurité" name="security" [options]="securities" [(ngModel)]="draft.security" (ngModelChange)="securityChanged($event)"></ds-select>
              <ds-input label="Port" name="smtpPort" type="number" [(ngModel)]="draft.smtpPort" (ngModelChange)="touch()"></ds-input>
              <ds-input label="Identifiant" name="username" autocomplete="off" [(ngModel)]="draft.username" (ngModelChange)="touch()"></ds-input>
              <ds-input label="Mot de passe" name="password" type="password" autocomplete="new-password"
                [placeholder]="s.passwordSet ? 'Enregistré, laisser vide pour le garder' : ''" [(ngModel)]="draft.password" (ngModelChange)="touch()"></ds-input>
            </div>
            <p class="es-muted">Avec Google Workspace ou Gmail, utilisez un mot de passe d'application. Le mot de passe est chiffré et n'est jamais réaffiché.</p>
            <div class="es-actions">
              <ds-button variant="marine" size="md" nativeType="submit" [loading]="busy() === 'save'" [disabled]="!!busy() || !canSave()">Enregistrer</ds-button>
              @if (s.configured) {
                <ds-button variant="ghost" size="md" [loading]="busy() === 'test'" [disabled]="!!busy()" (dsClick)="test()">Envoyer un essai</ds-button>
                <ds-button variant="ghost" size="md" [loading]="busy() === 'remove'" [disabled]="!!busy()" (dsClick)="remove()">Ne plus envoyer</ds-button>
              }
            </div>
            @if (testMessage(); as m) {
              <p class="es-result" [class.es-result--ko]="!m.sent" role="status">{{ m.message }}</p>
            }
          </form>
        </div>
      </ds-card>
    }
  `,
  styles: [`
    .es-card { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .es-head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: flex-start; gap: var(--ds-space-3); }
    .es-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .es-muted { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); max-width: 72ch; }
    .es-form { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .es-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: var(--ds-space-3); }
    .es-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .es-result { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .es-result--ko { color: var(--ds-error); }
    :host-context([data-theme='dark']) .es-title, :host-context(.dark-theme) .es-title { color: var(--ds-marine-light); }
  `],
})
export class AgencyEmailSenderSettingsComponent {
  private readonly api = inject(AgencySenderApiService);
  private readonly toast = inject(DsToastService);

  readonly securities = [
    { value: 'STARTTLS', label: 'STARTTLS (port 587)' },
    { value: 'SSL', label: 'SSL (port 465)' },
  ];

  /** Null tant que rien n'est lu, et pour un manager (403) : la carte n'apparaît pas. */
  readonly sender = signal<AgencySender | null>(null);
  readonly busy = signal<'save' | 'test' | 'remove' | null>(null);
  readonly testMessage = signal<{ sent: boolean; message: string } | null>(null);
  readonly edited = signal(0);
  draft: SenderDraft = draftOf(null);

  constructor() {
    this.api.get().subscribe({
      next: (s) => this.loaded(s),
      error: (_err: HttpErrorResponse) => this.sender.set(null),
    });
  }

  touch(): void {
    this.edited.update((n) => n + 1);
  }

  fromError(): string | null {
    this.edited();
    return this.draft.fromEmail ? senderEmailError(this.draft.fromEmail, true) : null;
  }

  replyError(): string | null {
    this.edited();
    return senderEmailError(this.draft.replyTo, false);
  }

  canSave(): boolean {
    this.edited();
    const d = this.draft;
    const s = this.sender();
    return (
      !senderEmailError(d.fromEmail, true) &&
      !senderEmailError(d.replyTo, false) &&
      !!d.smtpHost.trim() &&
      !!Number(d.smtpPort) &&
      !!d.username.trim() &&
      (!!d.password || !!s?.passwordSet)
    );
  }

  securityChanged(value: 'STARTTLS' | 'SSL'): void {
    if (value === 'SSL' && Number(this.draft.smtpPort) === 587) this.draft.smtpPort = 465;
    if (value === 'STARTTLS' && Number(this.draft.smtpPort) === 465) this.draft.smtpPort = 587;
    this.touch();
  }

  save(): void {
    if (!this.canSave()) return;
    const d = this.draft;
    this.busy.set('save');
    this.testMessage.set(null);
    this.api
      .save({
        fromName: d.fromName.trim() || null,
        fromEmail: d.fromEmail.trim(),
        replyTo: d.replyTo.trim() || null,
        smtpHost: d.smtpHost.trim(),
        smtpPort: Number(d.smtpPort),
        security: d.security,
        username: d.username.trim(),
        password: d.password || null,
      })
      .subscribe({
        next: (s) => {
          this.busy.set(null);
          this.loaded(s);
          this.toast.success('Expéditeur enregistré. Envoyez un essai pour le vérifier.');
        },
        error: (err) => {
          this.busy.set(null);
          this.toast.error(serverMessage(err, 'L’expéditeur n’a pas pu être enregistré.'));
        },
      });
  }

  test(): void {
    this.busy.set('test');
    this.testMessage.set(null);
    this.api.test().subscribe({
      next: (r) => {
        this.busy.set(null);
        this.testMessage.set({ sent: r.sent, message: r.message });
      },
      error: (err) => {
        this.busy.set(null);
        this.testMessage.set({ sent: false, message: serverMessage(err, 'L’essai n’a pas pu être envoyé.') });
      },
    });
  }

  remove(): void {
    this.busy.set('remove');
    this.testMessage.set(null);
    this.api.remove().subscribe({
      next: () => {
        this.busy.set(null);
        this.loaded({ configured: false, fromName: null, fromEmail: null, replyTo: null, smtpHost: null, smtpPort: null, security: 'STARTTLS', username: null, passwordSet: false });
        this.toast.success('Les e-mails ne partent plus de l’adresse de l’agence.');
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'L’expéditeur n’a pas pu être retiré.'));
      },
    });
  }

  private loaded(s: AgencySender): void {
    this.sender.set(s);
    this.draft = draftOf(s);
    this.touch();
  }
}
