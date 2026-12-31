import { ChangeDetectionStrategy, Component, ElementRef, Injector, afterNextRender, effect, inject, input, output, signal, untracked } from '@angular/core';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { DsButtonComponent, DsCardComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AgencyAccessService } from '../../services/agency-access.service';
import { Campaign, PeopleApiService } from '../../services/people-api.service';
import { CampaignFieldsComponent } from './campaign-fields.component';
import { CAMPAIGN_STYLES } from './campaign-styles';
import { CampaignDraft, DraftErrors, blankDraft, draftOf, requestOf, validateDraft } from './campaign-view';

/** Réglages d'une campagne : les champs de la création, tous modifiables (managers et administrateur). */
@Component({
  selector: 'app-campaign-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsCardComponent, WriteActionDirective, CampaignFieldsComponent],
  template: `
    @if (access.readOnly()) { <div class="cp-note cp-note--warning" role="status"><p>{{ access.reason() }}</p></div> }
    <ds-card [pad]="true">
      <h2 class="cp-title">Réglages</h2>
      <form aria-label="Réglages de la campagne" novalidate (submit)="save($event)">
        <app-campaign-fields prefix="s" [draft]="draft()" [errors]="errors()" (changed)="edit($event)"></app-campaign-fields>
        <div class="cp-actions cp-foot"><ds-button appWriteAction variant="marine" size="sm" nativeType="submit" [loading]="busy()" [disabled]="busy()">Enregistrer</ds-button></div>
      </form>
    </ds-card>
  `,
  styles: [CAMPAIGN_STYLES, `:host { display: grid; gap: 18px; }`],
})
export class CampaignSettingsComponent {
  readonly campaign = input.required<Campaign>();
  readonly saved = output<Campaign>();
  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  private readonly injector = inject(Injector);
  private readonly host: HTMLElement = inject(ElementRef).nativeElement;
  readonly access = inject(AgencyAccessService);
  readonly draft = signal<CampaignDraft>(blankDraft());
  readonly errors = signal<DraftErrors>({});
  readonly busy = signal(false);

  constructor() {
    effect(() => { const c = this.campaign(); untracked(() => { this.draft.set(draftOf(c)); this.errors.set({}); }); });
  }

  edit(draft: CampaignDraft): void {
    this.draft.set(draft);
    // Une erreur affichée disparaît dès qu'elle est corrigée ; aucune n'apparaît pendant la saisie.
    if (Object.keys(this.errors()).length) {
      const all = validateDraft(draft);
      this.errors.set(Object.fromEntries(Object.keys(this.errors()).filter((k) => all[k as keyof CampaignDraft]).map((k) => [k, all[k as keyof CampaignDraft]])) as DraftErrors);
    }
  }

  save(event: Event): void {
    event.preventDefault();
    if (this.busy() || this.access.readOnly()) return;
    const errors = validateDraft(this.draft());
    this.errors.set(errors);
    if (Object.keys(errors).length) {
      afterNextRender(() => (this.host.querySelector('input[aria-invalid="true"], select[aria-invalid="true"], fieldset[aria-invalid="true"] input') as HTMLElement | null)?.focus(), { injector: this.injector });
      return;
    }
    this.busy.set(true);
    this.api.saveCampaign(this.campaign().id, requestOf(this.draft())).subscribe({
      next: (c) => { this.busy.set(false); this.toasts.success('Campagne enregistrée.'); this.saved.emit(c); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'L’enregistrement a échoué. Réessayez.')); },
    });
  }
}
