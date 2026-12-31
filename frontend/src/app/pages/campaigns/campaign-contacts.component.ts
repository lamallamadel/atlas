import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Observable, map } from 'rxjs';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { PickerOption, RecordPickerComponent } from '../../components/deals/record-picker.component';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsGaugeComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AgencyAccessService } from '../../services/agency-access.service';
import { CampaignContact, PeopleApiService } from '../../services/people-api.service';
import { contactName } from '../../utils/people-view';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { plural, share } from './campaign-view';

/** Contacts inscrits dans une campagne : on en inscrit, on en retire, et on voit qui a confirmé son accord. */
@Component({
  selector: 'app-campaign-contacts',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsGaugeComponent, RecordPickerComponent, WriteActionDirective],
  template: `
    @if (access.readOnly()) { <div class="cp-note cp-note--warning" role="status"><p>{{ access.reason() }}</p></div> }
    <ds-card [pad]="true">
      <section class="cp-stack" aria-labelledby="cp-contacts">
        <h2 class="cp-title cp-title--flat" id="cp-contacts">Contacts inscrits ({{ total() }})</h2>
        <app-record-picker label="Inscrire un contact" action="Inscrire" [suggest]="true" [busy]="busy()" [search]="search" (picked)="add($event)"></app-record-picker>
        <p class="cp-hint">Un propriétaire confidentiel ne s’inscrit pas dans une campagne.</p>
        @if (consents(); as k) {
          <ds-gauge label="Accord confirmé pour recevoir des propositions" [value]="k.confirmed + ' sur ' + plural(k.total, 'contact', 'contacts')" [percent]="share(k.confirmed, k.total)" variant="success"></ds-gauge>
        }
        @if (contacts().length) {
          <ul class="cp-list" aria-label="Contacts inscrits">
            @for (p of contacts(); track p.id) {
              <li>
                <span class="cp-grow"><a class="cp-link" [routerLink]="['/pro/contacts', p.id]">{{ name(p) }}</a>@if (p.displayName && (p.phone || p.email)) { <span class="pro-muted">{{ p.phone ?? p.email }}</span> }</span>
                <ds-badge [status]="p.consentConfirmed ? 'success' : 'warning'" size="sm">{{ p.consentConfirmed ? 'Accord confirmé' : 'Accord non confirmé' }}</ds-badge>
                <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="'Retirer ' + name(p)" (dsClick)="remove(p)">Retirer</ds-button>
              </li>
            }
          </ul>
        } @else if (loaded()) { <p class="pro-muted">Aucun contact inscrit.</p> }
        @if (pages() > 1) {
          <nav class="pro-pages" aria-label="Pages">
            <ds-button variant="ghost" size="sm" [disabled]="page() === 0" (dsClick)="load(page() - 1)">Précédent</ds-button>
            <span>Page {{ page() + 1 }} sur {{ pages() }}</span>
            <ds-button variant="ghost" size="sm" [disabled]="page() + 1 >= pages()" (dsClick)="load(page() + 1)">Suivant</ds-button>
          </nav>
        }
      </section>
    </ds-card>
  `,
  styles: [CAMPAIGN_STYLES, `:host { display: grid; gap: 18px; } .cp-link { display: block; }`],
})
export class CampaignContactsComponent {
  readonly campaignId = input.required<number>();
  /** Nombre d'inscrits après une inscription ou un retrait. */
  readonly changed = output<number>();
  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly access = inject(AgencyAccessService);
  readonly contacts = signal<CampaignContact[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly pages = signal(0);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  private readonly counts = signal<{ total: number; confirmed: number | null } | null>(null);
  /** Part des accords confirmés ; absente sans inscrit, ou quand le serveur ne la compte pas (plus de 500 inscrits). */
  readonly consents = computed(() => {
    const k = this.counts();
    return k && k.total && k.confirmed !== null ? { total: k.total, confirmed: k.confirmed } : null;
  });
  readonly name = contactName;
  readonly plural = plural;
  readonly share = share;
  /** Contacts de l'agence qui ne sont pas encore inscrits. */
  readonly search = (q: string): Observable<PickerOption[]> => this.api.campaignCandidates(q, this.campaignId()).pipe(
    map((r) => r.content.map((c) => ({ id: c.id, label: contactName(c), detail: (c.displayName ? c.phone ?? c.email : null) ?? undefined }))),
  );

  constructor() {
    effect(() => { this.campaignId(); untracked(() => { this.loaded.set(false); this.load(0); }); });
  }

  load(page: number): void {
    const id = this.campaignId();
    this.api.campaignContacts(id, page).subscribe({
      next: (r) => {
        if (id !== this.campaignId()) return;
        this.contacts.set(r.content); this.total.set(r.totalElements); this.page.set(r.page); this.pages.set(r.totalPages); this.loaded.set(true);
      },
      error: () => this.toasts.error('Les contacts n’ont pas pu être chargés.'),
    });
    this.api.campaignConsents(id).subscribe({ next: (k) => { if (id === this.campaignId()) this.counts.set(k); }, error: () => this.counts.set(null) });
  }

  add(o: PickerOption): void {
    this.run(this.api.enrol(this.campaignId(), o.id), `${o.label} est inscrit dans la campagne.`, 1);
  }

  remove(p: CampaignContact): void {
    this.run(this.api.unenrol(this.campaignId(), p.id), `${contactName(p)} est retiré de la campagne.`, -1);
  }

  private run(call: Observable<void>, done: string, delta: number): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.toasts.success(done); this.changed.emit(Math.max(0, this.total() + delta)); this.load(0); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'L’enregistrement a échoué. Réessayez.')); },
    });
  }
}
