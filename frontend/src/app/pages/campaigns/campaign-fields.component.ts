import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { DsChoiceCardsComponent } from '../../design-system';
import { CAMPAIGN_CHANNELS, CAMPAIGN_GOALS, CampaignDraft, DraftErrors } from './campaign-view';
import { CAMPAIGN_STYLES } from './campaign-styles';

/**
 * Champs d'une campagne, les mêmes à la création et dans les réglages : nom, canal et objectif
 * (`campaign`), puis période et budget (`period`).
 */
@Component({
  selector: 'app-campaign-fields',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsChoiceCardsComponent],
  template: `
    @if (part() !== 'period') {
      <fieldset class="cp-group">
        <legend>Campagne</legend>
        <div class="cp-stack">
          <label class="ds-field" [class.ds-field--error]="errors().name">
            <span class="ds-field__label">Nom</span>
            <input class="ds-field__input" [id]="prefix() + '-name'" name="name" maxlength="255" required autocomplete="off" [value]="draft().name"
              [attr.aria-invalid]="errors().name ? 'true' : null" [attr.aria-describedby]="errors().name ? prefix() + '-name-err' : null" (input)="set('name', $event)" />
            @if (errors().name; as e) { <span class="cp-err" [id]="prefix() + '-name-err'">{{ e }}</span> }
          </label>
          <ds-choice-cards legend="Canal" [name]="prefix() + '-channel'" [choices]="channels" [value]="draft().channel || null" [error]="errors().channel ?? null" (valueChange)="put('channel', $event)"></ds-choice-cards>
          <p class="cp-hint">Le canal dit où la campagne est menée. Les relances aux contacts inscrits partent toujours par WhatsApp.</p>
        </div>
      </fieldset>
      <fieldset class="cp-group">
        <legend>Objectif (facultatif)</legend>
        <div class="cp-form">
          <label class="ds-field" [class.ds-field--error]="errors().metric">
            <span class="ds-field__label">Chiffre visé</span>
            <select class="ds-field__input ds-field__select" [id]="prefix() + '-metric'" name="metric"
              [attr.aria-invalid]="errors().metric ? 'true' : null" [attr.aria-describedby]="errors().metric ? prefix() + '-metric-err' : null" (change)="set('metric', $event)">
              <option value="" [selected]="!draft().metric">Aucun objectif</option>
              @for (g of goals; track g.value) { <option [value]="g.value" [selected]="draft().metric === g.value">{{ g.label }}</option> }
            </select>
            @if (errors().metric; as e) { <span class="cp-err" [id]="prefix() + '-metric-err'">{{ e }}</span> }
          </label>
          <label class="ds-field" [class.ds-field--error]="errors().target">
            <span class="ds-field__label">Nombre à atteindre</span>
            <input class="ds-field__input" [id]="prefix() + '-target'" name="target" type="number" inputmode="numeric" min="1" step="1" [value]="draft().target"
              [attr.aria-invalid]="errors().target ? 'true' : null" [attr.aria-describedby]="errors().target ? prefix() + '-target-err' : null" (input)="set('target', $event)" />
            @if (errors().target; as e) { <span class="cp-err" [id]="prefix() + '-target-err'">{{ e }}</span> }
          </label>
        </div>
        <p class="cp-hint">L’avancement se compte sur les dossiers de la campagne, comme ses chiffres.</p>
      </fieldset>
    }
    @if (part() !== 'campaign') {
      <fieldset class="cp-group">
        <legend>Période</legend>
        <div class="cp-form">
          <label class="ds-field">
            <span class="ds-field__label">Début (facultatif)</span>
            <input class="ds-field__input" [id]="prefix() + '-startsOn'" name="startsOn" type="date" [value]="draft().startsOn" (input)="set('startsOn', $event)" />
          </label>
          <label class="ds-field" [class.ds-field--error]="errors().endsOn">
            <span class="ds-field__label">Fin (facultatif)</span>
            <input class="ds-field__input" [id]="prefix() + '-endsOn'" name="endsOn" type="date" [value]="draft().endsOn"
              [attr.aria-invalid]="errors().endsOn ? 'true' : null" [attr.aria-describedby]="errors().endsOn ? prefix() + '-endsOn-err' : null" (input)="set('endsOn', $event)" />
            @if (errors().endsOn; as e) { <span class="cp-err" [id]="prefix() + '-endsOn-err'">{{ e }}</span> }
          </label>
        </div>
      </fieldset>
      <fieldset class="cp-group">
        <legend>Budget (facultatif)</legend>
        <div class="cp-form">
          <label class="ds-field" [class.ds-field--error]="errors().budget">
            <span class="ds-field__label">Budget prévu, en dirhams</span>
            <input class="ds-field__input" [id]="prefix() + '-budget'" name="budget" type="number" inputmode="numeric" min="1" step="1" [value]="draft().budget"
              [attr.aria-invalid]="errors().budget ? 'true' : null" [attr.aria-describedby]="errors().budget ? prefix() + '-budget-err' : null" (input)="set('budget', $event)" />
            @if (errors().budget; as e) { <span class="cp-err" [id]="prefix() + '-budget-err'">{{ e }}</span> }
          </label>
          <div></div>
        </div>
        <p class="cp-hint">Sert à calculer le coût par lead. Seuls les managers et l’administrateur le voient.</p>
      </fieldset>
    }
  `,
  styles: [CAMPAIGN_STYLES],
})
export class CampaignFieldsComponent {
  readonly draft = input.required<CampaignDraft>();
  readonly errors = input<DraftErrors>({});
  readonly part = input<'all' | 'campaign' | 'period'>('all');
  /** Préfixe des identifiants de champ, unique dans la page. */
  readonly prefix = input('cp');
  readonly changed = output<CampaignDraft>();
  readonly channels = CAMPAIGN_CHANNELS;
  readonly goals = Object.entries(CAMPAIGN_GOALS).map(([value, g]) => ({ value, label: g[0] }));

  set(key: keyof CampaignDraft, event: Event): void {
    this.put(key, (event.target as HTMLInputElement | HTMLSelectElement).value);
  }

  put(key: keyof CampaignDraft, value: string): void {
    this.changed.emit({ ...this.draft(), [key]: value });
  }
}
