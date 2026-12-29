import { ChangeDetectionStrategy, Component, Input, OnChanges, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  DsBadgeComponent, DsButtonComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent,
  DsSkeletonComponent, DsToastService,
} from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';
import { serverMessage } from './annonce-publication-panel.component';
import { DossierEmail, MailApiService, MailSearchHit } from '../services/mail-api.service';

/** « 12 déc. 2026, 10:05 ». */
export function emailDate(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleString('fr-FR', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
}

/** « 12 ko », « 1,2 Mo ». */
export function fileSize(bytes: number): string {
  if (!bytes || bytes < 1024) return `${bytes || 0} o`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} ko`;
  return `${(bytes / (1024 * 1024)).toFixed(1).replace('.', ',')} Mo`;
}

/**
 * E-mails du dossier (SF-17 lot 1, EX-MEL-006, 008, 010) : lus dans les boîtes Gmail ou Outlook
 * reliées par les membres, du plus récent au plus ancien. On retire un e-mail du dossier, ou on
 * rattache une conversation trouvée dans sa propre boîte. Le texte seul est montré, jamais le HTML.
 */
@Component({
  selector: 'app-dossier-emails',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsEmptyStateComponent, DsIconComponent,
    DsInputComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    <div class="de">
      <div class="de-head">
        <span class="de-muted">Échangés avec le client depuis les boîtes reliées.</span>
        <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="plus" (dsClick)="toggleSearch()">Rattacher un e-mail</ds-button>
      </div>

      @if (searching()) {
        <form class="de-search" (ngSubmit)="search()" role="search" aria-label="Chercher dans ma boîte">
          <ds-input label="Chercher dans ma boîte" name="q" placeholder="Objet, adresse, nom…" prefixIcon="search" [(ngModel)]="query"></ds-input>
          <div class="de-actions">
            <ds-button type="submit" variant="marine" size="sm" [loading]="busy() === 'search'" [disabled]="query.trim().length < 2">Chercher</ds-button>
            <ds-button variant="ghost" size="sm" (dsClick)="toggleSearch()">Fermer</ds-button>
          </div>
          @if (searchError()) { <p class="de-alert" role="alert">{{ searchError() }}</p> }
          @if (hits(); as hs) {
            @if (hs.length === 0) {
              <p class="de-muted">Aucun e-mail trouvé dans votre boîte.</p>
            } @else {
              <ul class="de-hits" data-testid="de-hits">
                @for (h of hs; track h.connectionId + ':' + h.id) {
                  <li class="de-hit">
                    <div class="de-hit__main">
                      <strong>{{ h.subject || 'Sans objet' }}</strong>
                      <span class="de-muted">{{ h.from }} · {{ date(h.at) }}</span>
                    </div>
                    @if (h.inDossier) {
                      <ds-badge status="neutral" size="sm" [showDot]="false">Déjà dans le dossier</ds-badge>
                    } @else if (h.privateSender) {
                      <ds-badge status="warning" size="sm" [showDot]="false">Adresse privée</ds-badge>
                    } @else if (h.threadId) {
                      <ds-button appWriteAction variant="ghost" size="sm" [loading]="busy() === 'attach:' + h.threadId"
                        (dsClick)="attach(h)">Rattacher la conversation</ds-button>
                    }
                  </li>
                }
              </ul>
            }
          }
        </form>
      }

      @if (emails() === null) {
        <ds-skeleton variant="rect" width="100%" height="120px" [animate]="true"></ds-skeleton>
      } @else if (loadError()) {
        <p class="de-alert" role="alert">{{ loadError() }}</p>
      } @else if (emails()!.length === 0) {
        <ds-empty-state icon="mail" title="Aucun e-mail rattaché"
          description="Les e-mails échangés avec ce client depuis une boîte Gmail ou Outlook reliée apparaîtront ici."></ds-empty-state>
        <a class="de-link" routerLink="/pro/parametres/integrations">Relier ma boîte e-mail</a>
      } @else {
        <ul class="de-list" data-testid="de-emails">
          @for (e of emails()!; track e.id) {
            <li class="de-mail" [class.de-mail--in]="e.direction === 'INBOUND'">
              <div class="de-meta">
                <ds-badge [status]="e.direction === 'INBOUND' ? 'info' : 'neutral'" size="sm" [showDot]="false">
                  {{ e.direction === 'INBOUND' ? 'Reçu' : 'Envoyé' }}
                </ds-badge>
                <span class="de-muted">{{ date(e.at) }}</span>
                @if (e.attachedByHand) { <span class="de-muted">· rattaché à la main</span> }
              </div>
              <p class="de-who">{{ e.from }} → {{ e.to.join(', ') }}@if (e.cc.length) { <span class="de-muted"> (copie : {{ e.cc.join(', ') }})</span> }</p>
              <p class="de-subject">{{ e.subject || 'Sans objet' }}</p>
              @if (open() === e.id) {
                <p class="de-text">{{ e.text }}</p>
              } @else if (e.preview) {
                <p class="de-preview">{{ e.preview }}</p>
              }
              @if (e.attachments.length) {
                <ul class="de-files" aria-label="Pièces jointes">
                  @for (a of e.attachments; track $index) {
                    <li><ds-icon name="paperclip" [size]="16"></ds-icon> {{ a.name }} <span class="de-muted">{{ size(a.size) }}</span></li>
                  }
                </ul>
              }
              <div class="de-actions">
                <ds-button variant="ghost" size="sm" (dsClick)="open.set(open() === e.id ? null : e.id)">{{ open() === e.id ? 'Réduire' : 'Lire' }}</ds-button>
                @if (e.canRemove) {
                  @if (confirming() === e.id) {
                    <span class="de-muted">Le retirer de ce dossier ? Il n’y reviendra pas.</span>
                    <ds-button appWriteAction variant="danger" size="sm" [loading]="busy() === 'remove:' + e.id" (dsClick)="remove(e)">Retirer</ds-button>
                    <ds-button variant="ghost" size="sm" (dsClick)="confirming.set(null)">Annuler</ds-button>
                  } @else {
                    <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="confirming.set(e.id)">Retirer du dossier</ds-button>
                  }
                }
              </div>
            </li>
          }
        </ul>
      }
    </div>
  `,
  styles: [`
    .de { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .de-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-2); flex-wrap: wrap; }
    .de-muted { color: var(--ds-text-muted); font-size: var(--ds-text-sm); }
    .de-alert { margin: 0; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); font-size: var(--ds-text-sm); }
    .de-search { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .de-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); align-items: center; }
    .de-hits, .de-list, .de-files { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .de-hit { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-2); flex-wrap: wrap; }
    .de-hit__main { display: flex; flex-direction: column; min-width: 0; }
    .de-mail { display: flex; flex-direction: column; gap: var(--ds-space-1); padding: var(--ds-space-3); border-radius: var(--ds-radius-md); border: 1px solid var(--ds-border); }
    .de-mail--in { background: var(--ds-surface-2); }
    .de-meta { display: flex; gap: var(--ds-space-2); align-items: center; flex-wrap: wrap; }
    .de-who, .de-subject, .de-preview, .de-text { margin: 0; font-size: var(--ds-text-sm); overflow-wrap: anywhere; }
    .de-subject { font-weight: 600; color: var(--ds-text); }
    .de-preview { color: var(--ds-text-muted); }
    .de-text { white-space: pre-wrap; color: var(--ds-text); }
    .de-files li { display: flex; align-items: center; gap: var(--ds-space-1); font-size: var(--ds-text-sm); }
    .de-link { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-marine); }
    .de-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    :host-context([data-theme='dark']) .de-link, :host-context(.dark-theme) .de-link { color: var(--ds-marine-light); }
  `],
})
export class DossierEmailsComponent implements OnChanges {
  private readonly api = inject(MailApiService);
  private readonly toast = inject(DsToastService);

  @Input({ required: true }) dossierId!: number;

  readonly emails = signal<DossierEmail[] | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly searching = signal(false);
  readonly hits = signal<MailSearchHit[] | null>(null);
  readonly searchError = signal<string | null>(null);
  readonly open = signal<number | null>(null);
  readonly confirming = signal<number | null>(null);
  readonly busy = signal<string | null>(null);
  query = '';

  readonly date = emailDate;
  readonly size = fileSize;

  ngOnChanges(): void {
    this.load();
  }

  load(): void {
    if (!this.dossierId) return;
    this.api.ofDossier(this.dossierId).subscribe({
      next: (list) => { this.loadError.set(null); this.emails.set(list); },
      error: (err) => {
        this.emails.set([]);
        this.loadError.set(serverMessage(err, 'Impossible de charger les e-mails du dossier.'));
      },
    });
  }

  toggleSearch(): void {
    this.searching.set(!this.searching());
    this.hits.set(null);
    this.searchError.set(null);
  }

  search(): void {
    const q = this.query.trim();
    if (q.length < 2) return;
    this.busy.set('search');
    this.searchError.set(null);
    this.api.search(q, this.dossierId).subscribe({
      next: (hits) => { this.busy.set(null); this.hits.set(hits); },
      error: (err) => {
        this.busy.set(null);
        this.hits.set(null);
        this.searchError.set(String(err?.error?.detail ?? '').includes('MAIL_NOT_CONNECTED')
          ? 'Reliez d’abord votre boîte Gmail ou Outlook dans Paramètres → Intégrations.'
          : serverMessage(err, 'La recherche n’a pas abouti. Réessayez dans un instant.'));
      },
    });
  }

  attach(h: MailSearchHit): void {
    if (!h.threadId) return;
    this.busy.set('attach:' + h.threadId);
    this.api.attach(this.dossierId, h.connectionId, h.threadId).subscribe({
      next: (r) => {
        this.busy.set(null);
        const n = r.attached;
        this.toast.success(n === 0 ? 'Cette conversation était déjà dans le dossier.'
          : n === 1 ? '1 e-mail rattaché au dossier.' : `${n} e-mails rattachés au dossier.`);
        if (r.privateSkipped > 0) {
          this.toast.info(`${r.privateSkipped} e-mail(s) avec une adresse privée n’ont pas été rattachés.`);
        }
        this.hits.set((this.hits() ?? []).map((x) => x.threadId === h.threadId && x.connectionId === h.connectionId ? { ...x, inDossier: true } : x));
        this.load();
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'La conversation n’a pas pu être rattachée.'));
      },
    });
  }

  remove(e: DossierEmail): void {
    this.busy.set('remove:' + e.id);
    this.api.remove(e.id, this.dossierId).subscribe({
      next: () => {
        this.busy.set(null);
        this.confirming.set(null);
        this.emails.set((this.emails() ?? []).filter((x) => x.id !== e.id));
        this.toast.success('E-mail retiré du dossier.');
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'L’e-mail n’a pas pu être retiré.'));
      },
    });
  }
}
