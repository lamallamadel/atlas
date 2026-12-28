import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DsBadgeComponent, DsBadgeStatus, DsButtonComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { ConsentementApiService, ConsentementChannel, ConsentementResponse, ConsentementStatus } from '../../services/consentement-api.service';
import { serverMessage } from '../annonce-publication-panel.component';
import { ImportOrigin, ListingImportApiService, importOriginText } from '../../services/listing-import-api.service';

const CHANNELS: Partial<Record<ConsentementChannel, string>> = {
  WHATSAPP: 'WhatsApp', SMS: 'SMS', EMAIL: 'E-mail', PHONE: 'Téléphone', POSTAL_MAIL: 'Courrier', IN_PERSON: 'En personne',
};
const PURPOSES: Record<string, string> = {
  TRANSACTIONNEL: 'Suivi', MARKETING: 'Prospection', PROFILING: 'Profilage', GESTIONNEL: 'Gestion', RECHERCHE: 'Recherche',
};
const STATUSES: Record<ConsentementStatus, [string, DsBadgeStatus]> = {
  GRANTED: ['Accordé', 'success'], DENIED: ['Refusé', 'error'], REVOKED: ['Retiré', 'error'], PENDING: ['En attente', 'warning'], EXPIRED: ['Expiré', 'neutral'],
};
const METHODS = [['PHONE_CALL', 'Au téléphone'], ['IN_PERSON', 'En agence ou en visite'], ['WRITTEN', 'Par écrit (document signé)'],
  ['MESSAGE', 'Par message'], ['OTHER', 'Autre']] as const;

/** Accords et refus d'une personne, tous dossiers confondus ; se notent ici sans dossier. */
@Component({
  selector: 'app-contact-consents',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, WriteActionDirective],
  template: `
    <p class="cc-muted">Ils valent pour tous ses dossiers : la réponse la plus récente l’emporte.</p>
    @if (loadError()) { <p role="alert">Les accords n’ont pas pu être chargés.</p> }
    @else if (latest().length) {
      <ul class="cc-list" aria-label="Accords et refus du contact">
        @for (c of latest(); track c.id) {
          <li><span>{{ channels[c.channel] }} · {{ purposes[c.consentType ?? ''] || c.consentType }}</span>
            <span class="cc-muted">{{ c.updatedAt | date: 'd MMM y' : '' : 'fr-FR' }}@if (c.dossierId) { · dossier {{ c.dossierId }} }</span>
            <ds-badge [status]="statuses[c.status][1]" size="sm">{{ statuses[c.status][0] }}</ds-badge>
            @if (proof(c); as p) { <span class="cc-muted cc-wide" data-testid="cc-proof">Texte lu : {{ p }}</span> }</li>
        }
      </ul>
    } @else if (consents()) { <p>Non renseigné : aucun accord ni refus noté.</p> }
    @if (origin()) { <p class="cc-muted" data-testid="cc-import-origin">{{ originText(origin()) }} Aucun accord n’est déduit d’un fichier importé.</p> }
    @if (open()) {
      <form class="cc-form" aria-label="Noter une réponse" (ngSubmit)="save()">
        <label class="ds-field"><span class="ds-field__label">Canal</span>
          <select class="ds-field__input" name="channel" [(ngModel)]="form.channel"><option value="WHATSAPP">WhatsApp</option><option value="SMS">SMS</option><option value="EMAIL">E-mail</option></select></label>
        <label class="ds-field"><span class="ds-field__label">Pour</span>
          <select class="ds-field__input" name="purpose" [(ngModel)]="form.purpose"><option value="TRANSACTIONNEL">Suivi (réponses, visites, documents)</option><option value="MARKETING">Prospection (propositions de biens)</option></select></label>
        <label class="ds-field"><span class="ds-field__label">Réponse du client</span>
          <select class="ds-field__input" name="status" [(ngModel)]="form.status"><option value="GRANTED">D’accord</option><option value="DENIED">Refuse</option><option value="REVOKED">Retire son accord</option></select></label>
        <label class="ds-field"><span class="ds-field__label">Recueillie</span>
          <select class="ds-field__input" name="method" [(ngModel)]="form.method">@for (m of methods; track m[0]) { <option [value]="m[0]">{{ m[1] }}</option> }</select></label>
        @if (form.purpose === 'MARKETING' && form.status === 'GRANTED') {
          <p class="cc-muted cc-wide">La prospection reste bloquée tant que le client n’a pas confirmé lui-même, par le lien envoyé depuis un dossier.</p>
        }
        <div class="cc-wide cc-actions">
          <ds-button variant="ghost" size="sm" (dsClick)="open.set(false)">Annuler</ds-button>
          <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="save()">Enregistrer</ds-button>
        </div>
      </form>
    } @else {
      <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="open.set(true)">Noter un accord ou un refus</ds-button>
    }
  `,
  styles: [`
    :host { display: grid; gap: var(--ds-space-3); justify-items: start; }
    p { margin: 0; }
    .cc-muted { color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .cc-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-2); width: 100%; }
    .cc-list li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-1) var(--ds-space-3); }
    .cc-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-3); width: 100%; }
    .cc-wide { grid-column: 1 / -1; }
    .cc-actions { display: flex; gap: var(--ds-space-2); }
    .cc-list li .cc-wide { flex-basis: 100%; }
  `],
})
export class ContactConsentsComponent {
  readonly contactId = input.required<number>();
  private readonly api = inject(ConsentementApiService);
  private readonly toasts = inject(DsToastService);
  private readonly imports = inject(ListingImportApiService);
  /** Origine du contact s'il vient d'un import (SF-31, EX-QDD-032). */
  readonly origin = signal<ImportOrigin | null>(null);
  readonly originText = importOriginText;
  readonly channels = CHANNELS;
  readonly purposes = PURPOSES;
  readonly statuses = STATUSES;
  readonly methods = METHODS;
  readonly consents = signal<ConsentementResponse[] | null>(null);
  readonly loadError = signal(false);
  readonly open = signal(false);
  readonly busy = signal(false);
  private loadedId: number | null = null;
  form = { channel: ConsentementChannel.WHATSAPP, purpose: 'TRANSACTIONNEL', status: ConsentementStatus.GRANTED, method: 'PHONE_CALL' };

  /** Dernière réponse par canal et par usage ; le serveur les donne de la plus récente à la plus ancienne. */
  readonly latest = computed(() => {
    const seen = new Set<string>();
    return (this.consents() ?? []).filter((c) => {
      const key = `${c.channel}|${c.consentType}`;
      return !seen.has(key) && !!seen.add(key);
    });
  });

  constructor() { effect(() => this.load(this.contactId())); }

  private load(id: number): void {
    // Autre personne : rien de la précédente ne reste affiché, et une réponse en cours de saisie
    // ne peut pas s'enregistrer sur la nouvelle.
    if (id !== this.loadedId) {
      this.loadedId = id;
      this.consents.set(null);
      this.open.set(false);
      this.form = { channel: ConsentementChannel.WHATSAPP, purpose: 'TRANSACTIONNEL', status: ConsentementStatus.GRANTED, method: 'PHONE_CALL' };
    }
    this.loadError.set(false);
    this.origin.set(null);
    this.imports.originOfContact(id).subscribe({
      next: (o) => { if (id === this.contactId()) this.origin.set(o ?? null); },
      error: () => undefined,
    });
    this.api.ofContact(id).subscribe({
      next: (l) => { if (id === this.contactId()) this.consents.set(l); },
      error: () => { if (id === this.contactId()) this.loadError.set(true); },
    });
  }

  /** Texte que la personne a lu, avec sa version et sa langue (SF-31, EX-QDD-033). */
  proof(c: ConsentementResponse): string {
    const m = c.meta || {};
    const text = typeof m['consentText'] === 'string' ? (m['consentText'] as string).replace(/\n/g, ' ') : '';
    if (!text) return '';
    const lang = m['consentLanguage'] === 'ar' ? 'lu en arabe' : m['consentLanguage'] === 'fr' ? 'lu en français' : '';
    const details = [m['consentTextVersion'] ? `version ${m['consentTextVersion']}` : '', lang].filter(Boolean).join(' · ');
    return `« ${text} »${details ? ` (${details})` : ''}`;
  }

  save(): void {
    if (this.busy()) return;
    this.busy.set(true);
    const f = this.form;
    this.api.create({ contactId: this.contactId(), channel: f.channel, consentType: f.purpose, status: f.status, meta: { source: 'AGENT', method: f.method } }).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.toasts.success('Réponse du client enregistrée'); this.load(this.contactId()); },
      error: (e) => { this.busy.set(false); this.toasts.error(serverMessage(e, 'La réponse n’a pas pu être enregistrée.')); },
    });
  }
}
