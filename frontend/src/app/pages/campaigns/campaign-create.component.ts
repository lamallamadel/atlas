import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { Subject, catchError, debounceTime, of, startWith, switchMap } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsFactDirective, DsFactListComponent, DsStage, DsToastService,
  PageHeaderComponent, StageStepperComponent,
} from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AgencyAccessService } from '../../services/agency-access.service';
import { isManagerOrAdmin } from '../../services/agency-role';
import { AuthService } from '../../services/auth.service';
import { CampaignContact, CampaignLimit, PeopleApiService } from '../../services/people-api.service';
import { campaignDates, contactName } from '../../utils/people-view';
import { CampaignFieldsComponent } from './campaign-fields.component';
import { CAMPAIGN_STYLES } from './campaign-styles';
import {
  CampaignDraft, DraftErrors, MANAGERS_ONLY, STATE_VIEW, blankDraft, channelLabel, draftOf, goalText, mad, plural, requestOf, stateOf, today, validateDraft,
} from './campaign-view';

/** Étapes de la création et champs contrôlés à chacune. */
const STAGES: { label: string; fields: (keyof CampaignDraft)[] }[] = [
  { label: 'Campagne', fields: ['name', 'channel', 'metric', 'target'] },
  { label: 'Période et budget', fields: ['startsOn', 'endsOn', 'budget'] },
  { label: 'Contacts', fields: [] },
];

/** Nouvelle campagne, en trois étapes : seuls le nom et le canal sont obligatoires. */
@Component({
  selector: 'app-campaign-create',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsFactDirective, DsFactListComponent, PageHeaderComponent, StageStepperComponent,
    WriteActionDirective, CampaignFieldsComponent,
  ],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Campagnes" eyebrowLink="/pro/campagnes" titleBefore="Nouvelle" titleAccent="campagne"
        description="Trois étapes. Seuls le nom et le canal sont obligatoires : le reste se complète plus tard, dans les réglages et sur la fiche."></ds-page-header>
      @if (!canEdit) {
        <div class="cp-note" role="status"><p>{{ managersOnly }}</p><ds-button variant="ghost" size="sm" (dsClick)="leave()">Campagnes</ds-button></div>
      } @else {
        @if (access.readOnly()) { <div class="cp-note cp-note--warning" role="status"><p>{{ access.reason() }}</p></div> }
        @if (limit()?.reached) {
          <div class="cp-note cp-note--warning" role="status"><p>{{ limit()!.message }}</p><ds-button variant="ghost" size="sm" (dsClick)="levels()">Voir les niveaux</ds-button></div>
        }
        @if (failed()) { <div class="cp-note cp-note--error" role="alert"><p>La campagne n’a pas pu être créée. Vos saisies sont gardées.</p></div> }
        <ds-stage-stepper [stages]="stages()" [selectable]="true" ariaLabel="Étapes de la création" (stageSelect)="show($event)"></ds-stage-stepper>
        <div class="cp-cols cp-cols--wide">
          <ds-card [pad]="true">
            <form aria-label="Nouvelle campagne" novalidate (submit)="submit($event)">
              <p class="cp-eyebrow" #stage tabindex="-1">Étape {{ step() + 1 }} sur {{ count }}</p>
              @if (step() === 0) {
                <app-campaign-fields part="campaign" prefix="n" [draft]="draft()" [errors]="errors()" (changed)="edit($event)"></app-campaign-fields>
              } @else if (step() === 1) {
                <app-campaign-fields part="period" prefix="n" [draft]="draft()" [errors]="errors()" (changed)="edit($event)"></app-campaign-fields>
              } @else {
                <fieldset class="cp-group">
                  <legend>Contacts à inscrire (facultatif)</legend>
                  <label class="ds-field"><span class="ds-field__label">Rechercher un contact</span>
                    <input class="ds-field__input" type="search" maxlength="255" autocomplete="off" placeholder="Nom, téléphone ou e-mail" [value]="q()" (input)="type($event)" />
                  </label>
                  <div aria-live="polite">
                    @if (searchFailed()) {
                      <p class="pro-muted">La recherche a échoué. Réessayez.</p>
                    } @else if (shown().length) {
                      <ul class="cp-list cp-picks" aria-label="Contacts à inscrire">
                        @for (p of shown(); track p.id) {
                          <li>
                            <ds-checkbox class="cp-grow" [label]="name(p)" [description]="p.phone ?? p.email" [checked]="picked().has(p.id)" (checkedChange)="toggle(p, $event)"></ds-checkbox>
                            <ds-badge [status]="p.consentConfirmed ? 'success' : 'warning'" size="sm">{{ p.consentConfirmed ? 'Accord confirmé' : 'Accord non confirmé' }}</ds-badge>
                          </li>
                        }
                      </ul>
                    } @else if (candidates()) {
                      <p class="pro-muted">{{ q().trim() ? 'Aucun résultat.' : 'Aucun contact à inscrire pour l’instant.' }}</p>
                    }
                  </div>
                  <p class="cp-hint cp-hint--top">Un contact dont l’accord n’est pas confirmé reste inscrit, mais ne reçoit pas la relance. Vous pourrez en inscrire d’autres depuis la fiche.</p>
                </fieldset>
              }
              <div class="cp-actions cp-foot">
                @if (step()) { <ds-button variant="ghost" [disabled]="busy()" (dsClick)="show(step() - 1)">Retour</ds-button> }
                @else { <ds-button variant="ghost" (dsClick)="leave()">Annuler</ds-button> }
                <ds-button appWriteAction variant="marine" nativeType="submit" [loading]="busy()" [disabled]="busy() || !!limit()?.reached" [title]="limit()?.reached ? limit()!.message : null">{{ label() }}</ds-button>
              </div>
            </form>
          </ds-card>
          <div class="cp-column">
            <ds-card [pad]="true">
              <div class="cp-stack">
                <h2 class="cp-title cp-title--flat">Récapitulatif</h2>
                <p class="cp-recap">@if (draft().name.trim()) { {{ draft().name.trim() }} } @else { <span class="cp-muted">Campagne sans nom</span> }</p>
                <ds-fact-list>
                  <ng-template dsFact="Canal">@if (draft().channel) { <ds-badge status="neutral" size="sm">{{ channelOf(draft().channel || null) }}</ds-badge> } @else { <span class="cp-none">À choisir</span> }</ng-template>
                  <ng-template dsFact="Objectif">@if (goal(); as g) { {{ g }} } @else { <span class="cp-none">Aucun objectif</span> }</ng-template>
                  <ng-template dsFact="Période">
                    @if (all().endsOn) { <span class="cp-none">Dates à corriger</span> }
                    @else {
                      @if (dates(); as d) { {{ d }} } @else { <span class="cp-none">Sans dates</span> }
                      <ds-badge [status]="state().badge" size="sm">{{ state().label }}</ds-badge>
                    }
                  </ng-template>
                  <ng-template dsFact="Budget">@if (budget(); as b) { {{ b }} } @else { <span class="cp-none">Aucun budget</span> }</ng-template>
                  <ng-template dsFact="Contacts">@if (picked().size) { {{ plural(picked().size, 'contact à inscrire', 'contacts à inscrire') }} } @else { <span class="cp-none">Aucun pour l’instant</span> }</ng-template>
                </ds-fact-list>
              </div>
            </ds-card>
            <ds-card [pad]="true">
              <h2 class="cp-title">Ensuite</h2>
              <ol class="cp-next"><li>Choisissez la campagne comme origine sur la carte des dossiers.</li><li>Suivez ses leads, ses qualifiés et ses gagnés.</li><li>Relancez les contacts inscrits par WhatsApp.</li></ol>
            </ds-card>
          </div>
        </div>
      }
    </div>
  `,
  styles: [CAMPAIGN_STYLES, `
    .cp-eyebrow { margin: 0 0 var(--ds-space-4); font-size: 11px; font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .cp-eyebrow:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .cp-recap { margin: 0; font-size: 16px; font-weight: 600; line-height: 1.35; overflow-wrap: anywhere; color: var(--ds-text); }
    .cp-none { font-weight: 400; color: var(--ds-text-muted); }
    .cp-next { margin: 0; padding-inline-start: var(--ds-space-5); display: grid; gap: var(--ds-space-2); font-size: 13.5px; line-height: 1.45; color: var(--ds-text); }
    .cp-picks { margin-top: var(--ds-space-3); }
    .cp-hint--top { margin-top: var(--ds-space-3); }
  `],
})
export class CampaignCreateComponent {
  private readonly api = inject(PeopleApiService);
  private readonly router = inject(Router);
  private readonly toasts = inject(DsToastService);
  private readonly injector = inject(Injector);
  private readonly host: HTMLElement = inject(ElementRef).nativeElement;
  private readonly stage = viewChild<ElementRef<HTMLElement>>('stage');
  readonly access = inject(AgencyAccessService);
  readonly canEdit = isManagerOrAdmin(inject(AuthService));
  readonly draft = signal<CampaignDraft>(blankDraft());
  readonly errors = signal<DraftErrors>({});
  readonly step = signal(0);
  readonly busy = signal(false);
  readonly failed = signal(false);
  readonly limit = signal<CampaignLimit | null>(null);
  readonly q = signal('');
  readonly candidates = signal<CampaignContact[] | null>(null);
  readonly searchFailed = signal(false);
  /** Contacts cochés, gardés d'une recherche à l'autre. */
  readonly picked = signal<Map<number, CampaignContact>>(new Map());
  readonly count = STAGES.length;
  readonly managersOnly = MANAGERS_ONLY;
  readonly name = contactName;
  readonly channelOf = channelLabel;
  readonly plural = plural;
  private readonly typed = new Subject<string>();

  readonly stages = computed<DsStage[]>(() => STAGES.map((s, i) => ({ label: s.label, state: i < this.step() ? 'done' : i === this.step() ? 'current' : 'upcoming' })));
  readonly label = computed(() => this.step() < STAGES.length - 1 ? 'Continuer' : this.failed() ? 'Réessayer' : 'Créer la campagne');
  /** Tout ce qui reste à corriger, quelle que soit l'étape : le récapitulatif n'affiche pas une valeur fausse. */
  readonly all = computed(() => validateDraft(this.draft()));
  readonly goal = computed(() => { const d = this.draft(); return d.metric && !this.all().target ? goalText(d.metric, Number(d.target)) : ''; });
  readonly budget = computed(() => { const d = this.draft(); return String(d.budget).trim() && !this.all().budget ? mad(Number(d.budget)) : ''; });
  readonly dates = computed(() => campaignDates({ startsOn: this.draft().startsOn || null, endsOn: this.draft().endsOn || null }));
  readonly state = computed(() => STATE_VIEW[stateOf(this.draft().startsOn || null, this.draft().endsOn || null, today())]);
  /** Les contacts cochés d'abord, puis ceux que la recherche propose. */
  readonly shown = computed(() => {
    const found = this.candidates() ?? [];
    return [...[...this.picked().values()].filter((p) => !found.some((f) => f.id === p.id)), ...found];
  });

  constructor() {
    if (!this.canEdit) return;
    const destroyed = inject(DestroyRef);
    const copy = Number(inject(ActivatedRoute).snapshot.queryParamMap.get('copie'));
    if (copy) {
      this.api.campaign(copy).subscribe({
        next: (c) => {
          this.draft.set({ ...draftOf(c), name: `${c.name} (copie)`.slice(0, 255), startsOn: '', endsOn: '' });
          this.toasts.info('Copie prête : vérifiez le nom et les dates.');
        },
        error: () => this.toasts.error('La campagne à copier n’a pas pu être lue.'),
      });
    }
    this.loadLimit();
    this.typed.pipe(
      debounceTime(300),
      startWith(''),
      switchMap((q) => this.api.campaignCandidates(q).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(destroyed),
    ).subscribe((r) => { this.searchFailed.set(r === null); this.candidates.set(r?.content ?? []); });
  }

  edit(draft: CampaignDraft): void {
    this.draft.set(draft);
    // Une erreur affichée disparaît dès qu'elle est corrigée ; aucune n'apparaît pendant la saisie.
    if (Object.keys(this.errors()).length) this.errors.set(this.pick(Object.keys(this.errors()) as (keyof CampaignDraft)[]));
  }

  type(event: Event): void {
    this.q.set((event.target as HTMLInputElement).value);
    this.typed.next(this.q().trim());
  }

  toggle(p: CampaignContact, on: boolean): void {
    const next = new Map(this.picked());
    if (on) next.set(p.id, p); else next.delete(p.id);
    this.picked.set(next);
  }

  show(step: number): void {
    this.errors.set({});
    this.step.set(step);
    afterNextRender(() => this.stage()?.nativeElement.focus(), { injector: this.injector });
  }

  submit(event: Event): void {
    event.preventDefault();
    if (this.busy() || this.access.readOnly() || this.limit()?.reached) return;
    const last = this.step() === STAGES.length - 1;
    // À la dernière étape tout est recontrôlé : on revient à la première étape qui a une erreur.
    const wrong = STAGES.findIndex((s, i) => (last || i === this.step()) && Object.keys(this.pick(s.fields)).length);
    if (wrong >= 0) {
      this.step.set(wrong);
      this.errors.set(this.pick(STAGES[wrong].fields));
      afterNextRender(() => (this.host.querySelector('form input[aria-invalid="true"], form select[aria-invalid="true"], form fieldset[aria-invalid="true"] input') as HTMLElement | null)?.focus(), { injector: this.injector });
      return;
    }
    if (!last) return this.show(this.step() + 1);
    const ids = [...this.picked().keys()];
    this.busy.set(true);
    this.failed.set(false);
    this.api.saveCampaign(null, requestOf(this.draft(), ids)).subscribe({
      next: (c) => {
        this.toasts.success(ids.length ? `Campagne créée, ${plural(ids.length, 'contact inscrit', 'contacts inscrits')}.` : 'Campagne créée.');
        void this.router.navigate(['/pro/campagnes', c.id]);
      },
      error: () => { this.busy.set(false); this.failed.set(true); this.loadLimit(); },
    });
  }

  leave(): void {
    void this.router.navigate(['/pro/campagnes']);
  }

  levels(): void {
    void this.router.navigate(['/pro/parametres/abonnement']);
  }

  private pick(fields: (keyof CampaignDraft)[]): DraftErrors {
    const all = this.all();
    return Object.fromEntries(fields.filter((f) => all[f]).map((f) => [f, all[f]])) as DraftErrors;
  }

  private loadLimit(): void {
    this.api.campaignSummary().subscribe({ next: (s) => this.limit.set(s.limit), error: () => this.limit.set(null) });
  }
}
