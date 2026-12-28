import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsBadgeComponent, DsBadgeStatus, DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService, PageHeaderComponent } from '../../design-system';
import { AccountListComponent } from '../../components/deals/account-list.component';
import { ContactConsentsComponent } from '../../components/deals/contact-consents.component';
import { ManagementFeesComponent } from '../../components/deals/management-fees.component';
import { FeatureService } from '../../services/feature.service';
import { PickerOption, RecordPickerComponent } from '../../components/deals/record-picker.component';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { Observable, map, switchMap } from 'rxjs';
import { ContactSheet, PeopleApiService } from '../../services/people-api.service';
import { statusLabel } from '../../utils/activity-view';
import { CUSTOMER_ROLE, contactName, contactRole, statusBadge } from '../../utils/people-view';

type AffairRow = ContactSheet['dossiers'][number] & { listed: boolean; roles: ContactSheet['roles'] };

/** Fiche d'un contact : coordonnées, dossiers, et comptes quand il est client. */
@Component({
  selector: 'app-contact-detail',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsSkeletonComponent, PageHeaderComponent, AccountListComponent, ContactConsentsComponent, ManagementFeesComponent, RecordPickerComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      @if (sheet(); as s) {
        <ds-page-header eyebrow="Contacts" eyebrowLink="/pro/contacts" titleBefore="Fiche de" [titleAccent]="name(s.contact)"
          [description]="since(s.contact.createdAt)">
          @if (s.contact.phone) {
            <a slot="actions" class="cd-call" [href]="'tel:' + s.contact.phone">Appeler</a>
          }
        </ds-page-header>
        @if (s.contact.archivedAt) {
          <div class="cd-archived" role="status">
            <p>Archivé le {{ s.contact.archivedAt | date: 'd MMM y' : '' : 'fr-FR' }} : il n’apparaît plus dans la liste, les propositions ni les campagnes. Rien n’a été effacé.</p>
            <ds-button appWriteAction variant="marine" size="sm" [disabled]="busy()" (dsClick)="restore()">Désarchiver</ds-button>
          </div>
        }
        <div class="cd-grid">
        <div class="cd-col">
        <ds-card [pad]="true">
          <div class="cd-head">
            <div><span class="cd-eyebrow">Fiche</span><h2 class="cd-title">Coordonnées</h2></div>
            @if (!s.contact.archivedAt) {
              <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="archive()">Archiver</ds-button>
            }
          </div>
          @if (s.contact.confidential) {
            <div class="cd-secret">
              <p class="pro-muted">Confidentiel : seuls la personne qui l’a saisi, les managers et l’administrateur voient ce nom.</p>
              <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="reveal()">Montrer ce nom à toute l’agence</ds-button>
            </div>
          }
          <form class="cd-form" (ngSubmit)="save()">
            <label class="ds-field"><span class="ds-field__label">Nom</span><input class="ds-field__input" name="displayName" maxlength="255" required [(ngModel)]="form.displayName" /></label>
            <label class="ds-field"><span class="ds-field__label">Téléphone</span><input class="ds-field__input" name="phone" type="tel" maxlength="50" [(ngModel)]="form.phone" /></label>
            <label class="ds-field"><span class="ds-field__label">E-mail</span><input class="ds-field__input" name="email" type="email" maxlength="255" [(ngModel)]="form.email" /></label>
            <label class="ds-field"><span class="ds-field__label">Adresse</span><input class="ds-field__input" name="address" maxlength="500" [(ngModel)]="form.address" /></label>
            <div class="cd-save"><ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() || !form.displayName.trim()" (dsClick)="save()">Enregistrer</ds-button></div>
          </form>
        </ds-card>
        <ds-card [pad]="true">
          <section aria-labelledby="cd-company">
            <span class="cd-eyebrow">Entreprise</span>
            <h2 class="cd-title" id="cd-company">Société</h2>
            @if (s.company; as co) {
              <div class="cd-secret">
                <div><a class="cd-strong" [routerLink]="['/pro/societes', co.id]">{{ co.name }}</a>
                  @if (co.ice) { <span class="cd-sub">ICE {{ co.ice }}</span> }</div>
                <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="company(null)">Détacher</ds-button>
              </div>
            } @else if (adding()) {
              <form class="cd-form" aria-label="Nouvelle société" (ngSubmit)="createCompany()">
                <label class="ds-field"><span class="ds-field__label">Raison sociale</span><input class="ds-field__input" name="coName" maxlength="255" required [(ngModel)]="newCompany.name" /></label>
                <label class="ds-field"><span class="ds-field__label">ICE (15 chiffres, facultatif)</span><input class="ds-field__input" name="coIce" inputmode="numeric" maxlength="30" [(ngModel)]="newCompany.ice" /></label>
                <div class="cd-save">
                  <ds-button variant="ghost" size="sm" (dsClick)="adding.set(false)">Annuler</ds-button>
                  <ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() || !newCompany.name.trim()" (dsClick)="createCompany()">Créer et relier</ds-button>
                </div>
              </form>
            } @else {
              <app-record-picker label="Relier à une société" action="Relier" [busy]="busy()" [search]="searchCompany" (picked)="company($event.id)"></app-record-picker>
              <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="adding.set(true)">Nouvelle société</ds-button>
            }
          </section>
        </ds-card>
        <ds-card [pad]="true">
          <span class="cd-eyebrow">Loi 09-08</span>
          <h2 class="cd-title">Accords et refus</h2>
          <app-contact-consents [contactId]="s.contact.id"></app-contact-consents>
        </ds-card>
        </div>
        <div class="cd-col">
        <ds-card [pad]="true">
          <span class="cd-eyebrow">Affaires</span>
          <h2 class="cd-title">Dossiers et rôles</h2>
          @if (affairs(s); as rows) {
            @if (rows.length) {
              <ul class="cd-list cd-rows" aria-label="Dossiers et rôles du contact">
                @for (r of rows; track r.id) {
                  <li><span class="cd-row-main"><a class="cd-strong" [routerLink]="['/pro/dossiers', r.id]">Dossier {{ r.id }}@if (kind(r.caseType); as k) { · {{ k }} }</a>
                    @for (line of affairLines(r); track $index) { <span class="cd-sub">{{ line }}</span> }</span>
                    @if (r.listed) { <ds-badge [status]="badge(r.statusCode)" size="sm">{{ status(r.statusCode) }}</ds-badge> }</li>
                }
              </ul>
            } @else { <p class="pro-muted">Aucun dossier.</p> }
          }
        </ds-card>
        @for (c of s.customers; track c.id) {
          <ds-card [pad]="true">
            <span class="cd-eyebrow">Client · {{ c.active ? 'actif' : 'inactif' }}</span>
            <h2 class="cd-title">Comptes de {{ c.displayName || name(s.contact) }}</h2>
            @if (c.contacts.length > 1) {
              <p class="pro-muted">@for (p of c.contacts; track p.contactId; let last = $last) { {{ p.displayName || 'Sans nom' }} ({{ roles[p.role].toLowerCase() }}){{ last ? '' : ', ' }} }</p>
            }
            <app-account-list [accounts]="c.accounts" (changed)="load(s.contact.id)"></app-account-list>
            @if (billing) {
              @for (a of c.accounts; track a.id) { @if (a.kind === 'MANAGEMENT') { <app-management-fees [account]="a"></app-management-fees> } }
            }
          </ds-card>
        }
        </div>
        </div>
      } @else if (failed()) {
        <ds-page-header eyebrow="Contacts" eyebrowLink="/pro/contacts" titleBefore="Contact" titleAccent="introuvable" description="Il n’existe pas, ou il est hors de vos droits."></ds-page-header>
      } @else {
        <ds-page-header eyebrow="Contacts" eyebrowLink="/pro/contacts" titleBefore="Fiche du" titleAccent="contact"></ds-page-header>
        <ds-skeleton variant="rect" height="200px"></ds-skeleton>
      }
    </div>
  `,
  styles: [`
    .cd-grid { display: flex; flex-wrap: wrap; gap: var(--ds-space-5); align-items: flex-start; }
    .cd-col { flex: 1 1 420px; min-width: 0; display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .cd-eyebrow { display: block; font-size: 11px; font-weight: 600; letter-spacing: 1.4px; text-transform: uppercase; color: var(--ds-text-muted); }
    .cd-title { margin: 2px 0 var(--ds-space-3); font-family: var(--ds-font-display); font-size: 18px; font-weight: 600; color: var(--ds-text); }
    .cd-strong { font-weight: 600; font-size: 14px; text-decoration: none; }
    .cd-sub { display: block; font-size: 12.5px; color: var(--ds-text-muted); }
    .cd-rows { gap: 0; }
    .cd-rows li { align-items: center; padding: var(--ds-space-3) 0; border-top: 1px solid var(--ds-divider); }
    .cd-row-main { flex: 1; min-width: 200px; }
    .cd-call { display: inline-flex; align-items: center; min-height: 40px; padding: 0 var(--ds-space-4); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); font-weight: 600; font-size: 14px; color: var(--ds-text); text-decoration: none; background: var(--ds-surface); }
    .cd-call:hover { background: var(--ds-surface-offset); }
    .cd-head { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--ds-space-2); }
    .cd-archived { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-3); padding: var(--ds-space-3) var(--ds-space-4); border-radius: var(--ds-radius-md); background: var(--ds-surface-2); }
    .cd-archived p { margin: 0; }
    .cd-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-3); }
    .cd-secret { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); margin-bottom: var(--ds-space-3); }
    .cd-save { grid-column: 1 / -1; display: flex; justify-content: flex-end; gap: var(--ds-space-2); }
    .cd-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3); }
    .cd-list li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--ds-space-1) var(--ds-space-4); }
  `],
})
export class ContactDetailComponent {
  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly billing = inject(FeatureService).isEnabled('addon.integrations');
  readonly sheet = signal<ContactSheet | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly adding = signal(false);
  newCompany = { name: '', ice: '', rcNumber: '' };
  readonly searchCompany = (q: string): Observable<PickerOption[]> => this.api.companies(q, 0).pipe(
    map((r) => r.content.map((c) => ({ id: c.id, label: c.name, detail: c.ice ?? undefined }))),
  );
  readonly name = contactName;
  readonly role = contactRole;
  readonly roles = CUSTOMER_ROLE;
  form = { displayName: '', phone: '', email: '', address: '' };

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe((p) => {
      this.sheet.set(null);
      this.load(Number(p.get('id')));
    });
  }

  status(code: string | null): string { return code ? statusLabel(code) : 'Sans statut'; }

  badge(code: string | null): DsBadgeStatus { return statusBadge(code); }

  /**
   * Une ligne par dossier, avec les rôles du contact dessus. Un rôle sur un dossier
   * absent de la liste garde sa propre ligne, sans étape : rien ne disparaît.
   */
  /** Les lignes en gris sous un dossier : chaque rôle et sa période, l'agent sur la dernière. */
  affairLines(r: AffairRow): string[] {
    const day = (v: string) => new Date(v).toLocaleDateString('fr-FR', { day: 'numeric', month: 'short', year: 'numeric' });
    const lines = r.roles.map((x) => `${contactRole(x.role)} ${x.to ? `du ${day(x.from)} au ${day(x.to)}` : `depuis le ${day(x.from)}`}`);
    if (!lines.length && r.createdAt) lines.push(`Depuis le ${day(r.createdAt)}`);
    if (r.agent) {
      if (lines.length) lines[lines.length - 1] += ` · ${r.agent}`;
      else lines.push(r.agent);
    }
    return lines;
  }

  affairs(s: ContactSheet): AffairRow[] {
    const rows: AffairRow[] = s.dossiers.map((d) => ({ ...d, listed: true, roles: [] }));
    for (const r of s.roles) {
      let row = rows.find((x) => x.id === r.dossierId);
      if (!row) {
        row = { id: r.dossierId, caseType: null, statusCode: null, agent: null, createdAt: '', listed: false, roles: [] };
        rows.push(row);
      }
      row.roles.push(r);
    }
    return rows;
  }

  /** Achat, Location ou Mandat, d'après le type du dossier ; rien s'il est inconnu. */
  kind(type: string | null): string {
    const t = type ?? '';
    return t.includes('MANDATE') ? (t.includes('RENT') ? 'Location' : 'Mandat') : t.includes('RENT') ? 'Location' : t.includes('BUY') ? 'Achat' : '';
  }

  since(createdAt: string | null): string | null {
    if (!createdAt) return null;
    const d = new Date(createdAt);
    return Number.isNaN(d.getTime()) ? null : `Contact depuis le ${d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'short', year: 'numeric' })}`;
  }

  load(id: number): void {
    this.failed.set(false);
    this.api.contact(id).subscribe({
      next: (s) => {
        const c = s.contact;
        this.form = { displayName: c.displayName ?? '', phone: c.phone ?? '', email: c.email ?? '', address: c.address ?? '' };
        this.sheet.set(s);
      },
      error: () => { this.sheet.set(null); this.failed.set(true); },
    });
  }

  company(id: number | null): void {
    this.saveCompany(this.api.chooseCompany(this.sheet()!.contact.id, id), id ? 'Société reliée' : 'Société détachée');
  }

  createCompany(): void {
    if (!this.newCompany.name.trim()) return;
    const contact = this.sheet()!.contact.id;
    this.saveCompany(this.api.saveCompany(null, this.newCompany).pipe(switchMap((c) => this.api.chooseCompany(contact, c.id))), 'Société créée et reliée');
  }

  private saveCompany(call: Observable<ContactSheet>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: (s) => { this.busy.set(false); this.adding.set(false); this.newCompany = { name: '', ice: '', rcNumber: '' }; this.sheet.set(s); this.toasts.success(done); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'La société n’a pas pu être enregistrée.')); },
    });
  }

  /** SF-03 : la fiche sort de la liste et des propositions ; rien n'est effacé. */
  archive(): void {
    this.toggleArchive(true);
  }

  restore(): void {
    this.toggleArchive(false);
  }

  private toggleArchive(archive: boolean): void {
    const s = this.sheet();
    if (!s || this.busy()) return;
    this.busy.set(true);
    (archive ? this.api.archiveContact(s.contact.id) : this.api.restoreContact(s.contact.id)).subscribe({
      next: (contact) => { this.busy.set(false); this.sheet.set({ ...s, contact }); this.toasts.success(archive ? 'Contact archivé' : 'Contact désarchivé'); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, archive ? 'Le contact n’a pas pu être archivé.' : 'Le contact n’a pas pu être désarchivé.')); },
    });
  }

  reveal(): void {
    const s = this.sheet();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.api.updateContact(s.contact.id, { confidential: false }).subscribe({
      next: () => { this.busy.set(false); this.toasts.success('Ce nom est maintenant visible de toute l’agence'); this.load(s.contact.id); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Le contact n’a pas pu être enregistré.')); },
    });
  }

  save(): void {
    const s = this.sheet();
    if (!s || this.busy() || !this.form.displayName.trim()) return;
    this.busy.set(true);
    this.api.updateContact(s.contact.id, this.form).subscribe({
      next: (contact) => { this.busy.set(false); this.sheet.set({ ...s, contact }); this.toasts.success('Contact enregistré'); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'Le contact n’a pas pu être enregistré.')); },
    });
  }
}
