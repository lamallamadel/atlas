import { ChangeDetectionStrategy, Component, ElementRef, OnInit, computed, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DsButtonComponent, DsRadioGroupComponent, DsRadioOption } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { WhatsappTemplateBubbleComponent } from '../../components/whatsapp-template-bubble.component';
import { TemplateWrite, TemplatesOverview, WhatsAppTemplateView } from '../../services/whatsapp-template-api.service';
import { USES, brokenPart, languageLabel, preview, toReadable, toSource, useOf } from '../../utils/whatsapp-template-view';

/** Ce que l'on écrit : un nouveau modèle, une retouche, ou l'autre langue d'un modèle. */
export interface EditorStart {
  view: WhatsAppTemplateView | null;
  translationOf: WhatsAppTemplateView | null;
}

const MAX = 1024;

/** Écriture d'un modèle : les parties variables se choisissent, jamais de {{1}} à l'écran. */
@Component({
  selector: 'app-whatsapp-template-editor',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsButtonComponent, DsRadioGroupComponent, WhatsappTemplateBubbleComponent, WriteActionDirective],
  template: `
    <form class="te" (ngSubmit)="save.emit({ body: body(), submit: false })" [attr.aria-label]="heading()">
      <h3 class="te-title">{{ heading() }}</h3>
      @if (askTitle()) {
        <label class="ds-field">
          <span class="ds-field__label">Titre</span>
          <input class="ds-field__input" name="title" [ngModel]="title()" (ngModelChange)="title.set($event)" maxlength="120" autocomplete="off"
                 placeholder="Ex. Papiers à fournir" />
        </label>
      }
      @if (askUse()) {
        <ds-radio-group label="Usage" name="use" [options]="uses" [ngModel]="use()" (ngModelChange)="use.set($event)"></ds-radio-group>
      }
      <p class="te-hint">{{ consent() }}</p>
      @if (askLanguage()) {
        <ds-radio-group label="Langue" name="language" [inline]="true" [options]="languages"
                        [ngModel]="language()" (ngModelChange)="language.set($event)"></ds-radio-group>
      }

      <div class="ds-field">
        <label class="ds-field__label" for="te-text">Message en {{ language() === 'ar' ? 'arabe' : 'français' }}</label>
        <textarea #box id="te-text" class="ds-field__input te-text" name="text" rows="7" [attr.maxlength]="MAX * 2" aria-describedby="te-help te-problem"
                  [attr.dir]="language() === 'ar' ? 'rtl' : 'ltr'" [attr.lang]="language()"
                  [ngModel]="text()" (ngModelChange)="text.set($event)"></textarea>
        <span id="te-help" class="te-hint">
          {{ automatic() ? 'Atlas envoie ce message tout seul : changez les mots, gardez les parties entre crochets dans le même ordre.'
            : 'Placez le curseur dans le texte, puis choisissez ce qu’Atlas remplira pour chaque client.' }}
        </span>
        <span id="te-problem" class="te-problem" role="status">{{ text().trim() ? problem() : '' }}</span>
      </div>

      @if (!automatic()) {
        <ul class="te-parts" aria-label="Parties remplies par Atlas">
          @for (f of offered(); track f.code) {
            <li><button type="button" class="te-part" (click)="insert(f.label)">+ {{ f.label }}</button></li>
          }
        </ul>
      }

      <div>
        <h4 class="te-sub">Ce que le client lira</h4>
        @if (text().trim()) {
          <app-whatsapp-template-bubble [text]="sample()" [language]="language()"></app-whatsapp-template-bubble>
        } @else {
          <p class="te-hint">L’aperçu se remplit pendant que vous écrivez.</p>
        }
      </div>

      <p class="te-hint">Meta relit chaque texte avant le premier envoi, en 24 h au plus.
        @if (start().view?.status === 'APPROVED') { Le texte actuel reste en service jusqu’à l’envoi du nouveau à Meta. }</p>
      <div class="te-actions">
        <ds-button variant="ghost" size="md" (dsClick)="cancelled.emit()">Annuler</ds-button>
        <ds-button appWriteAction variant="ghost" size="md" nativeType="submit" [disabled]="!ok() || busy()">Enregistrer le brouillon</ds-button>
        <ds-button appWriteAction variant="marine" size="md" prefixIcon="send" [loading]="busy()" [disabled]="!ok() || busy() || !canSubmit()"
                   (dsClick)="save.emit({ body: body(), submit: true })">Envoyer à Meta</ds-button>
      </div>
      @if (!canSubmit()) { <p class="te-hint te-end">L’envoi à Meta s’ouvrira quand le WhatsApp de l’agence sera relié.</p> }
    </form>
  `,
  styles: [`
    .te { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .te-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .te-sub { margin: 0 0 var(--ds-space-2); font-size: 13px; font-weight: 600; color: var(--ds-text); }
    .te-hint { margin: 0; font-size: 13px; line-height: 1.45; color: var(--ds-text-muted); }
    .te-end { text-align: end; }
    .te-problem { font-size: 13px; color: var(--ds-error); }
    .te-problem:empty { display: none; }
    .te-text { width: 100%; min-height: 150px; padding: 10px 12px; line-height: 1.5; resize: vertical; }
    .te-parts { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .te-part {
      min-height: 32px; padding: 0 12px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-pill);
      background: var(--ds-surface); color: var(--ds-marine); font: inherit; font-size: 13px; cursor: pointer;
    }
    .te-part:hover { background: var(--ds-surface-offset); }
    .te-part:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .te-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--ds-space-2); }
    :host-context([data-theme='dark']) .te-part, :host-context(.dark-theme) .te-part { color: var(--ds-text); }
  `],
})
export class WhatsappTemplateEditorComponent implements OnInit {
  readonly start = input.required<EditorStart>();
  readonly fields = input.required<TemplatesOverview['fields']>();
  readonly canSubmit = input(false);
  readonly busy = input(false);
  readonly save = output<{ body: TemplateWrite; submit: boolean }>();
  readonly cancelled = output<void>();

  protected readonly MAX = MAX;
  private readonly box = viewChild.required<ElementRef<HTMLTextAreaElement>>('box');

  readonly uses: DsRadioOption[] = USES.map((u) => ({ value: u.value, label: u.label }));
  readonly languages: DsRadioOption[] = ['fr', 'ar'].map((l) => ({ value: l, label: languageLabel(l) }));
  readonly title = signal('');
  readonly use = signal('UTILITY');
  readonly language = signal('fr');
  readonly text = signal('');

  readonly offered = computed(() => this.fields().filter((f) => f.offered));
  private readonly model = computed(() => this.start().view ?? this.start().translationOf);
  readonly automatic = computed(() => this.model()?.automatic ?? false);
  readonly askTitle = computed(() => !this.start().translationOf && this.model()?.source !== 'ATLAS');
  readonly askUse = computed(() => !this.start().translationOf && this.model()?.source !== 'ATLAS' && !this.start().view?.sentToMeta);
  readonly askLanguage = computed(() => !this.model());
  readonly consent = computed(() => useOf(this.use()).consent);
  readonly heading = computed(() => {
    const { view, translationOf } = this.start();
    if (view) return `Modifier « ${view.title} »`;
    return translationOf ? `« ${translationOf.title} » en ${this.language() === 'ar' ? 'arabe' : 'français'}` : 'Nouveau modèle';
  });

  private readonly source = computed(() => toSource(this.text(), this.fields()));
  readonly sample = computed(() => preview(this.source(), this.fields(), this.language()));
  /** Ce que Meta refuserait, dit pendant la frappe. */
  readonly problem = computed(() => {
    const source = this.source().trim();
    if (!source) return 'Écrivez le texte du message.';
    const broken = brokenPart(this.text(), this.fields());
    if (broken) return `« ${broken} » n’est pas une partie connue : retirez les crochets, ou choisissez une partie dans la liste.`;
    if (/^[\s\p{P}]*\{\{/u.test(source) || /\}\}[\s\p{P}]*$/u.test(source)) {
      return 'WhatsApp refuse un message qui commence ou finit par une partie variable : ajoutez un mot.';
    }
    return source.length > MAX ? `Texte trop long : ${MAX} caractères au plus.` : '';
  });
  readonly ok = computed(() => !this.problem() && (!this.askTitle() || !!this.title().trim()));

  readonly body = computed<TemplateWrite>(() => ({
    title: this.title().trim(),
    category: this.use(),
    language: this.language(),
    text: this.source().trim(),
    translationOf: this.start().translationOf?.id ?? null,
  }));

  ngOnInit(): void {
    const m = this.model();
    if (!m) return;
    this.title.set(m.title);
    this.use.set(m.category);
    this.language.set(this.start().view ? m.language : m.language === 'ar' ? 'fr' : 'ar');
    if (this.start().view) this.text.set(toReadable(m.draft ?? m.text ?? '', this.fields()));
  }

  /** Ajoute la partie à l'endroit du curseur, avec une espace si besoin. */
  insert(label: string): void {
    const el = this.box().nativeElement;
    const t = this.text();
    const from = el.selectionStart ?? t.length;
    const before = t.slice(0, from);
    const part = `${before && !/[\s«(]$/.test(before) ? ' ' : ''}[${label}]`;
    this.text.set(before + part + t.slice(el.selectionEnd ?? from));
    setTimeout(() => {
      el.focus();
      el.setSelectionRange(from + part.length, from + part.length);
    });
  }
}
