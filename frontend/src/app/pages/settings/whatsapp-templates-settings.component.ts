import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, tap } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsInputComponent, DsSkeletonComponent, DsToastService,
} from '../../design-system';
import { FormsModule } from '@angular/forms';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { AuthService } from '../../services/auth.service';
import { agencyRoleOf } from '../../services/agency-role';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { WhatsappTemplateBubbleComponent } from '../../components/whatsapp-template-bubble.component';
import {
  TemplateLibraryEntry, TemplateWrite, TemplatesOverview, WhatsAppTemplateApiService, WhatsAppTemplateView,
} from '../../services/whatsapp-template-api.service';
import {
  FILTERS, TemplateFilter, groupByName, languageLabel, preview, rejectionText, templateStatusBadge, usedBy, useOf,
} from '../../utils/whatsapp-template-view';
import { EditorStart, WhatsappTemplateEditorComponent } from './whatsapp-template-editor.component';

/**
 * Paramètres → Agence → Modèles WhatsApp (administrateur et managers) : écrire un modèle, l'envoyer
 * à Meta, suivre sa réponse. L'adresse garde le modèle ouvert (`?modele=<id>`, lien des alertes).
 */
@Component({
  selector: 'app-whatsapp-templates-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsIconComponent, DsInputComponent,
    DsSkeletonComponent, WhatsappTemplateBubbleComponent, WhatsappTemplateEditorComponent, WriteActionDirective],
  template: `
    @if (data(); as d) {
      @if (d.connection !== 'READY') {
        <p class="wt-notice" data-testid="wt-connection">
          <ds-icon name="alert-circle" [size]="16"></ds-icon>
          <span>{{ d.connection === 'NOT_CONNECTED' ? 'Le WhatsApp de l’agence n’est pas relié' : 'Il manque l’identifiant du compte WhatsApp Business' }} :
            vous pouvez préparer vos modèles, pas les envoyer à Meta.
            @if (admin) { <a routerLink="/pro/parametres/integrations/whatsapp">Relier WhatsApp</a> } @else { L’administrateur de l’agence le relie. }</span>
        </p>
      }
      <div class="wt-bar">
        <div class="wt-filters" role="group" aria-label="Filtrer par état">
          @for (f of filters(); track f.value) {
            <button type="button" class="wt-lang" [attr.aria-pressed]="filter() === f.value" (click)="filter.set(f.value)">{{ f.label }} <span>{{ f.count }}</span></button>
          }
        </div>
        <div class="wt-tools">
          @if (waiting()) {
            <ds-button variant="ghost" size="sm" prefixIcon="refresh" [loading]="busy()" (dsClick)="refresh()">Actualiser</ds-button>
          }
          <ds-button appWriteAction variant="marine" size="sm" prefixIcon="plus" (dsClick)="startNew()">Nouveau modèle</ds-button>
        </div>
      </div>

      <div class="wt-split" [class.wt-split--open]="open()">
        <div class="wt-list">
          @if (d.templates.length > 6) {
            <ds-input ariaLabelInput="Rechercher un modèle" placeholder="Rechercher" prefixIcon="search" [ngModel]="search()" (ngModelChange)="search.set($event)"></ds-input>
          }
          <section aria-labelledby="wt-mine">
            <h3 class="wt-h" id="wt-mine">Vos modèles</h3>
            @if (groups().length) {
              <ds-card [pad]="false" elevation="xs">
                <ul class="wt-rows">
                  @for (g of groups(); track g.name) {
                    <li>
                      <button type="button" class="wt-row" [class.wt-row--on]="group()?.name === g.name" [attr.aria-current]="group()?.name === g.name ? 'true' : null"
                              (click)="show(g.versions[0].id)">
                        <strong>{{ g.title }}</strong>
                        <span class="wt-states">
                          @for (v of g.versions; track v.id) {
                            <ds-badge size="sm" [status]="badge(v.status).status">{{ language(v.language) }} · {{ badge(v.status).label }}</ds-badge>
                          }
                        </span>
                      </button>
                    </li>
                  }
                </ul>
              </ds-card>
            } @else {
              <p class="wt-muted">{{ d.templates.length ? 'Aucun modèle ici.' : 'Vous n’avez pas encore de modèle : partez d’un modèle d’Atlas ci-dessous, ou écrivez le vôtre.' }}</p>
            }
          </section>
          @if (d.library.length) {
            <section aria-labelledby="wt-library">
              <h3 class="wt-h" id="wt-library">Modèles prêts d’Atlas</h3>
              <ds-card [pad]="false" elevation="xs">
                <ul class="wt-rows">
                  @for (e of d.library; track e.name) {
                    <li class="wt-lib">
                      <button type="button" class="wt-row" [class.wt-row--on]="entry()?.name === e.name" (click)="peek(e)">
                        <strong>{{ e.title }}</strong>
                        <span class="wt-muted">{{ e.automatic ? 'Envoyé par Atlas' : use(e.category).label }} · {{ languages(e) }}</span>
                      </button>
                      <ds-button appWriteAction variant="ghost" size="sm" [ariaLabel]="'Ajouter : ' + e.title" [disabled]="busy()" (dsClick)="add(e)">Ajouter</ds-button>
                    </li>
                  }
                </ul>
              </ds-card>
            </section>
          }
        </div>

        @if (open()) {
          <div class="wt-detail">
            <ds-button class="wt-back" variant="ghost" size="sm" prefixIcon="chevron-left" (dsClick)="close()">Tous les modèles</ds-button>
            <ds-card [pad]="true" elevation="xs">
              @if (editing(); as start) {
                @for (s of [start]; track s) {
                  <app-whatsapp-template-editor [start]="s" [fields]="d.fields" [canSubmit]="d.connection === 'READY'" [busy]="busy()"
                    (save)="save($event)" (cancelled)="editing.set(null)"></app-whatsapp-template-editor>
                }
              } @else if (entry(); as e) {
                <section class="wt-in" aria-labelledby="wt-title">
                  <h3 class="wt-title" id="wt-title">{{ e.title }}</h3>
                  <app-whatsapp-template-bubble [text]="sample(e.text, 'fr')"></app-whatsapp-template-bubble>
                  <p class="wt-muted">{{ e.automatic ? 'Atlas l’envoie tout seul, au bon moment, une fois approuvé par Meta.' : 'Ajoutez-le, adaptez le texte, puis envoyez-le à Meta.' }}</p>
                  <div class="wt-actions"><ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="add(e)">Ajouter à mes modèles</ds-button></div>
                </section>
              } @else if (current(); as v) {
                <section class="wt-in" aria-labelledby="wt-title">
                  <div class="wt-head">
                    <h3 class="wt-title" id="wt-title">{{ v.title }}</h3>
                    <ds-badge [status]="badge(v.status).status">{{ badge(v.status).label }}</ds-badge>
                  </div>
                  <div class="wt-langs" role="group" aria-label="Langue affichée">
                    @for (o of group()!.versions; track o.id) {
                      <button type="button" class="wt-lang" [attr.aria-pressed]="o.id === v.id" (click)="show(o.id)">{{ language(o.language) }}</button>
                    }
                    @if (group()!.versions.length === 1 && !v.automatic) {
                      <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="plus" (dsClick)="translate(v)">{{ v.language === 'ar' ? 'Français' : 'Arabe' }}</ds-button>
                    }
                  </div>

                  @if (v.status === 'REJECTED') {
                    <p class="wt-notice wt-notice--error" data-testid="wt-rejection"><ds-icon name="alert-circle" [size]="16"></ds-icon> <span>{{ rejection(v.rejectionReason) }}</span></p>
                  } @else if (v.status === 'PAUSED') {
                    <p class="wt-notice"><ds-icon name="alert-circle" [size]="16"></ds-icon> <span>Meta a mis ce modèle en pause, souvent parce que des clients l’ont signalé. Adaptez le texte, ou attendez.</span></p>
                  }
                  @if (v.text) { <app-whatsapp-template-bubble [text]="sample(v.text, v.language)" [language]="v.language"></app-whatsapp-template-bubble> }
                  @if (v.draft) {
                    <div class="wt-draft" data-testid="wt-draft">
                      <h4 class="wt-h">Nouveau texte, pas encore envoyé à Meta</h4>
                      <app-whatsapp-template-bubble [text]="sample(v.draft, v.language)" [language]="v.language"></app-whatsapp-template-bubble>
                      <p class="wt-muted">Pendant que Meta le relit, ce modèle ne peut pas partir.</p>
                    </div>
                  }
                  <dl class="wt-facts">
                    <div><dt>Usage</dt><dd>{{ use(v.category).label }}</dd></div>
                    <div><dt>Accord demandé</dt><dd>{{ use(v.category).consent }}</dd></div>
                    <div><dt>Qui l’envoie</dt><dd>{{ usedBy(v) }}</dd></div>
                    @if (v.submittedAt) { <div><dt>Envoyé à Meta</dt><dd>{{ v.submittedAt | date: 'd MMMM y, HH:mm' }}</dd></div> }
                  </dl>

                  <div class="wt-actions">
                    @if (v.status === 'INACTIVE') {
                      <ds-button appWriteAction variant="marine" size="sm" [loading]="busy()" (dsClick)="restore(v)">Remettre</ds-button>
                    } @else {
                      @if (!v.sentToMeta) {
                        <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="remove(v)">Supprimer</ds-button>
                      } @else if (v.status !== 'PENDING') {
                        <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="withdraw(v)">Retirer</ds-button>
                      }
                      @if (v.status !== 'PENDING') {
                        <ds-button appWriteAction variant="ghost" size="sm" prefixIcon="edit" [disabled]="busy()" (dsClick)="edit(v)">Modifier</ds-button>
                      }
                      @if (v.status === 'DRAFT' || v.status === 'REJECTED' || v.draft) {
                        <ds-button appWriteAction variant="marine" size="sm" prefixIcon="send" [loading]="busy()" [disabled]="busy() || d.connection !== 'READY'"
                                   (dsClick)="submit(v)">Envoyer à Meta</ds-button>
                      }
                    }
                  </div>
                </section>
              }
            </ds-card>
          </div>
        }
      </div>
    } @else if (failed()) {
      <p class="wt-notice wt-notice--error"><ds-icon name="alert-circle" [size]="16"></ds-icon> <span>Les modèles n’ont pas pu être lus.</span></p>
      <ds-button variant="ghost" size="sm" prefixIcon="refresh" (dsClick)="load()">Réessayer</ds-button>
    } @else {
      <ds-skeleton variant="rect" width="100%" height="280px" [animate]="true"></ds-skeleton>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: var(--ds-space-4); container: wt / inline-size; }
    .wt-notice { margin: 0; display: flex; align-items: flex-start; gap: var(--ds-space-2); padding: var(--ds-space-3); font-size: 14px; line-height: 1.45;
      border-radius: var(--ds-radius-md); background: var(--ds-warning-hl); color: var(--ds-text); }
    .wt-notice ds-icon { flex: 0 0 auto; margin-top: 2px; color: var(--ds-warning); }
    .wt-notice--error { background: var(--ds-error-hl); }
    .wt-notice--error ds-icon { color: var(--ds-error); }
    .wt-notice a { color: var(--ds-text); font-weight: 600; text-decoration: underline; }
    .wt-bar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-3); }
    .wt-filters, .wt-tools { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .wt-split { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--ds-space-4); align-items: start; }
    .wt-list, .wt-detail, .wt-in, .wt-draft { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; }
    .wt-draft { gap: var(--ds-space-2); padding-top: var(--ds-space-3); border-top: 1px solid var(--ds-divider); }
    .wt-h { margin: 0 0 var(--ds-space-2); font-size: 13px; font-weight: 600; color: var(--ds-text-muted); }
    .wt-rows { list-style: none; margin: 0; padding: 0; }
    .wt-rows li + li { border-top: 1px solid var(--ds-divider); }
    .wt-lib { display: flex; align-items: center; gap: var(--ds-space-2); padding-inline-end: var(--ds-space-3); }
    .wt-row { flex: 1; width: 100%; min-width: 0; display: flex; flex-direction: column; align-items: flex-start; gap: 6px; padding: 12px 16px; border: 0;
      background: transparent; color: var(--ds-text); font: inherit; font-size: 14px; text-align: start; cursor: pointer; }
    .wt-row:hover { background: var(--ds-surface-offset); }
    .wt-row:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: -2px; }
    .wt-row--on, .wt-row--on:hover { background: var(--ds-marine-hl); }
    .wt-row--on .wt-muted { color: var(--ds-text); }
    .wt-states { display: flex; flex-wrap: wrap; gap: 6px; }
    .wt-muted { margin: 0; font-size: 13px; line-height: 1.45; color: var(--ds-text-muted); }
    .wt-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .wt-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .wt-langs { display: flex; align-items: center; gap: var(--ds-space-2); }
    .wt-lang { min-height: 32px; padding: 0 14px; border: 1px solid var(--ds-divider); border-radius: var(--ds-radius-pill); background: var(--ds-surface);
      color: var(--ds-text); font: inherit; font-size: 13px; cursor: pointer; }
    .wt-lang[aria-pressed='true'] { background: var(--ds-marine-hl); font-weight: 600; }
    .wt-lang span { margin-inline-start: 4px; font-variant-numeric: tabular-nums; }
    .wt-lang:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .wt-facts { margin: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); font-size: 14px; }
    .wt-facts div { display: grid; grid-template-columns: 130px minmax(0, 1fr); gap: var(--ds-space-2); }
    .wt-facts dt { color: var(--ds-text-muted); }
    .wt-facts dd { margin: 0; color: var(--ds-text); }
    .wt-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--ds-space-2); }
    /* Étroit : la liste, ou le modèle ouvert, jamais les deux. */
    .wt-split--open .wt-list { display: none; }
    @container wt (min-width: 680px) {
      .wt-split--open { grid-template-columns: minmax(260px, 2fr) minmax(0, 3fr); }
      .wt-split--open .wt-list { display: flex; }
      .wt-back { display: none; }
    }
    @container wt (max-width: 480px) { .wt-facts div { grid-template-columns: minmax(0, 1fr); gap: 0; } }
  `],
})
export class WhatsappTemplatesSettingsComponent {
  private readonly api = inject(WhatsAppTemplateApiService);
  private readonly toast = inject(DsToastService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly params = toSignal(this.route.queryParamMap, { initialValue: this.route.snapshot.queryParamMap });

  readonly admin = agencyRoleOf(inject(AuthService)) === 'ADMIN';
  readonly data = signal<TemplatesOverview | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly filter = signal<TemplateFilter>('all');
  readonly search = signal('');
  readonly editing = signal<EditorStart | null>(null);
  readonly entry = signal<TemplateLibraryEntry | null>(null);

  readonly badge = templateStatusBadge;
  readonly use = useOf;
  readonly language = languageLabel;
  readonly rejection = rejectionText;
  readonly usedBy = usedBy;

  readonly current = computed(() => {
    const id = Number(this.params().get('modele'));
    return this.data()?.templates.find((t) => t.id === id) ?? null;
  });
  readonly group = computed(() => {
    const v = this.current();
    return v && !this.entry() ? groupByName(this.data()!.templates).find((g) => g.name === v.name) ?? null : null;
  });
  readonly open = computed(() => !!(this.editing() || this.entry() || this.current()));
  readonly waiting = computed(() => this.data()?.connection === 'READY' && this.data()!.templates.some((t) => t.sentToMeta));

  readonly filters = computed(() => {
    const all = this.data()?.templates ?? [];
    return FILTERS.map((f) => ({ ...f, count: groupByName(all.filter((t) => f.statuses.includes(t.status))).length }))
      .filter((f) => f.value === 'all' || f.count > 0);
  });
  readonly groups = computed(() => {
    const f = FILTERS.find((x) => x.value === this.filter())!;
    const wanted = plain(this.search());
    return groupByName(this.data()?.templates ?? [])
      .filter((g) => g.versions.some((v) => f.statuses.includes(v.status)))
      .filter((g) => plain(g.title).includes(wanted));
  });

  constructor() {
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.overview().subscribe({ next: (d) => this.data.set(d), error: () => this.failed.set(true) });
  }

  sample(text: string, language: string): string {
    return preview(text, this.data()!.fields, language);
  }

  languages(e: TemplateLibraryEntry): string {
    return e.languages.map((l) => languageLabel(l).toLowerCase()).join(' et ');
  }

  // ---------- ouvrir ----------

  show(id: number | null): void {
    this.entry.set(null);
    this.editing.set(null);
    void this.router.navigate([], { relativeTo: this.route, queryParams: { modele: id } });
  }

  close(): void {
    this.show(null);
  }

  peek(e: TemplateLibraryEntry): void {
    this.editing.set(null);
    this.entry.set(e);
  }

  startNew(): void {
    this.entry.set(null);
    this.editing.set({ view: null, translationOf: null });
    this.focusDetail();
  }

  edit(v: WhatsAppTemplateView): void {
    this.editing.set({ view: v, translationOf: null });
    this.focusDetail();
  }

  translate(v: WhatsAppTemplateView): void {
    this.editing.set({ view: null, translationOf: v });
    this.focusDetail();
  }

  // ---------- écrire ----------

  save({ body, submit }: { body: TemplateWrite; submit: boolean }): void {
    const view = this.editing()?.view;
    this.busy.set(true);
    (view ? this.api.update(view.id, body) : this.api.create(body)).subscribe({
      next: (saved) => {
        this.editing.set(null);
        this.show(saved.id);
        if (submit) this.submit(saved);
        else this.after('Brouillon enregistré.');
      },
      error: (e) => this.fail(e, 'Le modèle n’a pas pu être enregistré.'),
    });
  }

  submit(v: WhatsAppTemplateView): void {
    this.run(this.api.submit(v.id), 'Envoyé à Meta : réponse en 24 h au plus.', 'Meta n’a pas reçu le modèle.');
  }

  add(e: TemplateLibraryEntry): void {
    this.run(this.api.prepare(e.name).pipe(tap((views) => this.show(views[0].id))),
      'Ajouté en brouillon : relisez-le, puis envoyez-le à Meta.', 'Le modèle n’a pas pu être ajouté.');
  }

  withdraw(v: WhatsAppTemplateView): void {
    this.run(this.api.withdraw(v.id), 'Modèle retiré : il ne part plus.', 'Le modèle n’a pas pu être retiré.');
  }

  restore(v: WhatsAppTemplateView): void {
    this.run(this.api.restore(v.id), 'Modèle remis.', 'Le modèle n’a pas pu être remis.');
  }

  remove(v: WhatsAppTemplateView): void {
    this.run(this.api.remove(v.id).pipe(tap(() => this.show(null))), 'Brouillon supprimé.', 'Le brouillon n’a pas pu être supprimé.');
  }

  refresh(): void {
    this.busy.set(true);
    this.api.refresh().subscribe({
      next: (d) => { this.data.set(d); this.busy.set(false); this.toast.success('États relus chez Meta.'); },
      error: (e) => this.fail(e, 'Meta n’a pas répondu.'),
    });
  }

  private run(call: Observable<unknown>, done: string, failure: string): void {
    this.busy.set(true);
    call.subscribe({ next: () => this.after(done), error: (e) => { this.fail(e, failure); this.load(); } });
  }

  private after(message: string): void {
    this.api.overview().subscribe({
      next: (d) => { this.data.set(d); this.busy.set(false); this.toast.success(message); },
      error: () => { this.busy.set(false); this.toast.success(message); },
    });
  }

  private fail(e: unknown, fallback: string): void {
    this.busy.set(false);
    this.toast.error(serverMessage(e, fallback));
  }

  private focusDetail(): void {
    setTimeout(() => this.host.nativeElement.querySelector<HTMLElement>('.wt-detail input, .wt-detail textarea')?.focus());
  }
}

function plain(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
}
