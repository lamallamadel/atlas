import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable, map } from 'rxjs';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { PickerOption, RecordPickerComponent } from '../../components/deals/record-picker.component';
import { CampaignMessageComponent } from './campaign-message.component';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService, PageHeaderComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { Campaign, Contact, PeopleApiService } from '../../services/people-api.service';
import { campaignFigures, contactName } from '../../utils/people-view';

/** Une campagne : ses dates, ses chiffres et les contacts inscrits. */
@Component({
  selector: 'app-campaign-detail',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsCardComponent, DsSkeletonComponent, PageHeaderComponent, RecordPickerComponent, CampaignMessageComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      @if (campaign(); as c) {
        <ds-page-header eyebrow="Campagnes" eyebrowLink="/pro/campagnes" titleBefore="Campagne" [titleAccent]="c.name" [count]="figures(c)"></ds-page-header>
        @if (canEdit) {
          <ds-card [pad]="true">
            <h2 class="cp-title">Réglages</h2>
            <form class="cp-form" (ngSubmit)="save()">
              <label class="ds-field"><span class="ds-field__label">Nom</span><input class="ds-field__input" name="name" maxlength="255" required [(ngModel)]="form.name" /></label>
              <label class="ds-field"><span class="ds-field__label">Début (facultatif)</span><input class="ds-field__input" name="startsOn" type="date" [(ngModel)]="form.startsOn" /></label>
              <label class="ds-field"><span class="ds-field__label">Fin (facultatif)</span><input class="ds-field__input" name="endsOn" type="date" [(ngModel)]="form.endsOn" /></label>
              <div class="cp-save"><ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() || !form.name.trim()" (dsClick)="save()">Enregistrer</ds-button></div>
            </form>
          </ds-card>
        }
        <ds-card [pad]="true">
          <section aria-labelledby="cp-contacts">
            <h2 class="cp-title" id="cp-contacts">Contacts inscrits ({{ total() }})</h2>
            <app-record-picker label="Inscrire un contact" action="Inscrire" [suggest]="true" [busy]="busy()" [search]="search" (picked)="add($event)"></app-record-picker>
            @if (contacts().length) {
              <ul class="cp-list" aria-label="Contacts inscrits">
                @for (p of contacts(); track p.id) {
                  <li><a [routerLink]="['/pro/contacts', p.id]">{{ name(p) }}</a>
                    <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="'Retirer ' + name(p)" (dsClick)="remove(p)">Retirer</ds-button></li>
                }
              </ul>
            } @else { <p class="pro-muted">Aucun contact inscrit.</p> }
            @if (pages() > 1) {
              <nav class="pro-pages" aria-label="Pages">
                <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="loadContacts(page() - 1)">Précédent</ds-button>
                <span>Page {{ page() + 1 }} sur {{ pages() }}</span>
                <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= pages()" (dsClick)="loadContacts(page() + 1)">Suivant</ds-button>
              </nav>
            }
          </section>
        </ds-card>
        @if (canEdit && total()) { <app-campaign-message [campaignId]="c.id" [contacts]="total()"></app-campaign-message> }
      } @else if (failed()) {
        <ds-page-header eyebrow="Campagnes" eyebrowLink="/pro/campagnes" titleBefore="Campagne" titleAccent="introuvable"></ds-page-header>
      } @else {
        <ds-page-header eyebrow="Campagnes" eyebrowLink="/pro/campagnes" titleBefore="Votre" titleAccent="campagne"></ds-page-header>
        <ds-skeleton variant="rect" height="200px"></ds-skeleton>
      }
    </div>
  `,
  styles: [`
    .cp-title { margin: 0 0 var(--ds-space-3); font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .cp-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-3); }
    .cp-save { grid-column: 1 / -1; }
    .cp-list { list-style: none; margin: var(--ds-space-3) 0 0; padding: 0; }
    .cp-list li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); padding: var(--ds-space-2) 0; border-top: 1px solid var(--ds-divider); overflow-wrap: anywhere; }
  `],
})
export class CampaignDetailComponent {
  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly canEdit = isManagerOrAdmin(inject(AuthService));
  readonly campaign = signal<Campaign | null>(null);
  readonly contacts = signal<Contact[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly pages = signal(0);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly name = contactName;
  readonly figures = campaignFigures;
  readonly search = (q: string): Observable<PickerOption[]> => this.api.contacts(q, 0).pipe(
    map((r) => r.content.filter((c) => !c.confidential && !this.contacts().some((x) => x.id === c.id)).map((c) => ({ id: c.id, label: contactName(c), detail: c.phone ?? undefined }))),
  );
  form = { name: '', startsOn: '', endsOn: '' };

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe((p) => {
      this.campaign.set(null);
      this.failed.set(false);
      this.api.campaign(Number(p.get('id'))).subscribe({
        next: (c) => { this.show(c); this.loadContacts(0); },
        error: () => this.failed.set(true),
      });
    });
  }

  loadContacts(page: number): void {
    const c = this.campaign();
    if (!c) return;
    this.api.campaignContacts(c.id, page).subscribe({
      next: (r) => { this.contacts.set(r.content); this.total.set(r.totalElements); this.page.set(r.page); this.pages.set(r.totalPages); },
      error: () => this.toasts.error('Les contacts n’ont pas pu être chargés.'),
    });
  }

  save(): void {
    const c = this.campaign();
    if (!c || this.busy() || !this.form.name.trim()) return;
    this.run(this.api.saveCampaign(c.id, { name: this.form.name, startsOn: this.form.startsOn || null, endsOn: this.form.endsOn || null }), 'Campagne enregistrée', (saved) => this.show(saved));
  }

  add(o: PickerOption): void {
    this.run(this.api.enrol(this.campaign()!.id, o.id), `${o.label} : contact inscrit`, () => this.loadContacts(0));
  }

  remove(p: Contact): void {
    this.run(this.api.unenrol(this.campaign()!.id, p.id), `${contactName(p)} n’est plus dans la campagne`, () => this.loadContacts(0));
  }

  private show(c: Campaign): void {
    this.form = { name: c.name, startsOn: c.startsOn ?? '', endsOn: c.endsOn ?? '' };
    this.campaign.set(c);
  }

  private run<T>(call: Observable<T>, done: string, after: (r: T) => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: (r) => { this.busy.set(false); this.toasts.success(done); after(r); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'L’enregistrement a échoué. Réessayez.')); },
    });
  }
}
