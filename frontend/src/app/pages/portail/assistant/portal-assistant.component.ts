import { ChangeDetectionStrategy, Component, ElementRef, EventEmitter, HostListener, Input, Output, computed, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { Listing, PortailService } from '../../../services/portail.service';
import { PortalAssistantService } from '../../../services/portal-assistant.service';
import { PUBLIC_CONTACT_CONSENT_TEXT, publicLeadErrorMessage } from '../../../services/vitrine.service';
import { FactTopic, budgetPresets, factAnswer, transcriptOf } from './assistant-answers';

type Step = 'menu' | 'tx' | 'city' | 'budget' | 'rooms' | 'results' | 'question' | 'contact' | 'sent';

interface Message {
  from: 'VISITOR' | 'ASSISTANT';
  text: string;
  links?: { label: string; url: string }[];
}

/**
 * Assistant du portail, lot 1 : version sans IA (spec des agents, décision 1). Fenêtre de
 * conversation sur la recherche et les fiches : recherche guidée par choix, réponses tirées des
 * champs de la fiche, réservation de visite par le panneau existant, puis passage de main à
 * l'annonceur avec l'accord « être recontacté ». La conversation reste dans la page : le serveur
 * n'en reçoit rien avant ce passage de main. Coupé tant que le serveur ne l'ouvre pas.
 *
 * Sur le domaine propre d'une agence, il ne parle que des annonces de cette agence.
 */
@Component({
  selector: 'app-portal-assistant',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, TranslatePipe],
  template: `
    @if (config()?.enabled) {
      @if (!open()) {
        <button type="button" class="at-btn at-btn-primary pa-launcher" aria-haspopup="dialog" (click)="openPanel()">
          {{ 'Une question ? L’assistant répond' | t }}
        </button>
      } @else {
        <section class="pa-panel" role="dialog" aria-labelledby="pa-title">
          <header class="pa-head">
            <h2 id="pa-title" class="pa-title">{{ title() }}</h2>
            <button #closeButton type="button" class="pa-close" (click)="close()" [attr.aria-label]="'Fermer l’assistant' | t">
              <span aria-hidden="true">×</span>
            </button>
          </header>
          <p class="pa-notice">{{ 'Assistant automatique, sans IA : il répond seulement avec ce qui est écrit sur les annonces. Rien n’est gardé tant que vous ne demandez pas à être recontacté(e).' | t }}</p>

          <ol class="pa-log" aria-live="polite">
            @for (m of messages(); track $index) {
              <li class="pa-msg" [class.pa-visitor]="m.from === 'VISITOR'">
                <span class="pa-sr">{{ (m.from === 'VISITOR' ? 'Vous' : 'Assistant') | t }} :</span>
                {{ m.text }}
                @if (m.links?.length) {
                  <ul class="pa-links">
                    @for (k of m.links; track k.url) {
                      <li><a [routerLink]="k.url" (click)="close()">{{ k.label }}</a></li>
                    }
                  </ul>
                }
              </li>
            }
          </ol>

          <div class="pa-actions">
            @switch (step()) {
              @case ('menu') {
                @if (inScope()) {
                  <div class="pa-chips" role="group" [attr.aria-label]="'Questions sur cette annonce' | t">
                    <button type="button" class="pa-chip" (click)="ask('prix', 'Le prix')">{{ 'Le prix' | t }}</button>
                    <button type="button" class="pa-chip" (click)="ask('surface', 'Surface et pièces')">{{ 'Surface et pièces' | t }}</button>
                    <button type="button" class="pa-chip" (click)="ask('quartier', 'Le quartier')">{{ 'Le quartier' | t }}</button>
                    <button type="button" class="pa-chip" (click)="ask('equipements', 'Les équipements')">{{ 'Les équipements' | t }}</button>
                    <button type="button" class="pa-chip" (click)="ask('autres', 'Autres informations')">{{ 'Autres informations' | t }}</button>
                    <button type="button" class="pa-chip" (click)="ask('adresse', 'L’adresse exacte')">{{ 'L’adresse exacte' | t }}</button>
                    <button type="button" class="pa-chip" (click)="ask('negociation', 'Le prix est-il négociable ?')">{{ 'Le prix est-il négociable ?' | t }}</button>
                  </div>
                  <div class="pa-chips">
                    <button type="button" class="pa-chip pa-main" (click)="visit()">{{ 'Réserver une visite' | t }}</button>
                    <button type="button" class="pa-chip pa-main" (click)="startContact()">{{ 'Être recontacté(e)' | t }}</button>
                    <button type="button" class="pa-chip" (click)="startQuestion()">{{ 'Poser une autre question' | t }}</button>
                    <button type="button" class="pa-chip" (click)="startSearch()">{{ 'Chercher un autre bien' | t }}</button>
                  </div>
                } @else {
                  <div class="pa-chips">
                    <button type="button" class="pa-chip pa-main" (click)="startSearch()">{{ 'Chercher un bien' | t }}</button>
                    <button type="button" class="pa-chip" (click)="steps('achat')">{{ 'Les étapes d’un achat' | t }}</button>
                    <button type="button" class="pa-chip" (click)="steps('location')">{{ 'Les étapes d’une location' | t }}</button>
                    <button type="button" class="pa-chip" (click)="startQuestion()">{{ 'Poser une autre question' | t }}</button>
                  </div>
                }
              }
              @case ('tx') {
                <div class="pa-chips" role="group" [attr.aria-label]="'Vous cherchez à' | t">
                  <button type="button" class="pa-chip" (click)="pickTx('vente', 'Acheter')">{{ 'Acheter' | t }}</button>
                  <button type="button" class="pa-chip" (click)="pickTx('location', 'Louer')">{{ 'Louer' | t }}</button>
                </div>
              }
              @case ('city') {
                <div class="pa-chips" role="group" [attr.aria-label]="'Ville' | t">
                  @for (c of cities(); track c) {
                    <button type="button" class="pa-chip" (click)="pickCity(c)">{{ c | t }}</button>
                  }
                  <button type="button" class="pa-chip" (click)="pickCity('')">{{ 'Toutes les villes' | t }}</button>
                </div>
              }
              @case ('budget') {
                <div class="pa-chips" role="group" [attr.aria-label]="'Budget maximum' | t">
                  @for (b of budgets(); track b) {
                    <button type="button" class="pa-chip" (click)="pickBudget(b)"><bdi>{{ budgetLabel(b) }}</bdi></button>
                  }
                  <button type="button" class="pa-chip" (click)="pickBudget(null)">{{ 'Sans limite' | t }}</button>
                </div>
              }
              @case ('rooms') {
                <div class="pa-chips" role="group" [attr.aria-label]="'Nombre de pièces' | t">
                  <button type="button" class="pa-chip" (click)="pickRooms(2, '2 pièces ou plus')">{{ '2 pièces ou plus' | t }}</button>
                  <button type="button" class="pa-chip" (click)="pickRooms(3, '3 pièces ou plus')">{{ '3 pièces ou plus' | t }}</button>
                  <button type="button" class="pa-chip" (click)="pickRooms(4, '4 pièces ou plus')">{{ '4 pièces ou plus' | t }}</button>
                  <button type="button" class="pa-chip" (click)="pickRooms(0, 'Peu importe')">{{ 'Peu importe' | t }}</button>
                </div>
              }
              @case ('results') {
                <div class="pa-chips">
                  @if (config()?.mode !== 'AGENCY') {
                    <button type="button" class="pa-chip pa-main" (click)="seeAll()">{{ 'Voir tous les résultats' | t }}</button>
                  }
                  <button type="button" class="pa-chip" (click)="startSearch()">{{ 'Recommencer la recherche' | t }}</button>
                  <button type="button" class="pa-chip" (click)="backToMenu()">{{ 'Autre chose' | t }}</button>
                </div>
              }
              @case ('question') {
                <form class="pa-form" (ngSubmit)="sendQuestion()">
                  <label class="at-form-label" for="pa-question">{{ 'Votre question' | t }}</label>
                  <textarea id="pa-question" name="question" class="at-form-input" rows="3" maxlength="600" [(ngModel)]="question"></textarea>
                  <div class="pa-chips">
                    <button type="submit" class="pa-chip pa-main" [disabled]="!question.trim()">{{ 'Envoyer' | t }}</button>
                    <button type="button" class="pa-chip" (click)="backToMenu()">{{ 'Annuler' | t }}</button>
                  </div>
                </form>
              }
              @case ('contact') {
                <form class="pa-form" (ngSubmit)="handoff()">
                  <p class="pa-hint">{{ 'Votre demande et cette conversation seront transmises à {annonceur}.' | t: { annonceur: publisher() } }}</p>
                  <div class="at-form-group">
                    <label class="at-form-label" for="pa-name">{{ 'Votre nom' | t }} <span class="at-req">*</span></label>
                    <input id="pa-name" name="name" class="at-form-input" autocomplete="name" maxlength="255" [(ngModel)]="form.name"/>
                  </div>
                  <div class="at-form-group">
                    <label class="at-form-label" for="pa-phone">{{ 'Téléphone (WhatsApp)' | t }}</label>
                    <input id="pa-phone" name="phone" class="at-form-input" type="tel" autocomplete="tel" dir="ltr" maxlength="50" [(ngModel)]="form.phone"/>
                  </div>
                  <div class="at-form-group">
                    <label class="at-form-label" for="pa-email">{{ 'Email' | t }}</label>
                    <input id="pa-email" name="email" class="at-form-input" type="email" autocomplete="email" dir="ltr" maxlength="255" [(ngModel)]="form.email"/>
                  </div>
                  <p class="pa-hint">{{ 'Un téléphone ou un e-mail suffit.' | t }}</p>
                  <label class="at-consent-label">
                    <input type="checkbox" name="consent" [(ngModel)]="form.consent"/>
                    {{ consentText | t }}
                  </label>
                  @if (error()) {
                    <div class="at-error-banner visible" role="alert">{{ error() }}</div>
                  }
                  <div class="pa-chips">
                    <button type="submit" class="pa-chip pa-main" [disabled]="!canSend()">{{ (sending() ? 'Envoi…' : 'Transmettre ma demande') | t }}</button>
                    <button type="button" class="pa-chip" (click)="backToMenu()">{{ 'Annuler' | t }}</button>
                  </div>
                </form>
              }
              @case ('sent') {
                <div class="pa-chips">
                  <button type="button" class="pa-chip" (click)="close()">{{ 'Fermer' | t }}</button>
                </div>
              }
            }
          </div>
        </section>
      }
    }
  `,
  styles: [`
    :host { position: fixed; inset-inline-end: var(--ds-space-4); inset-block-end: var(--ds-space-4); z-index: var(--ds-z-raised); }
    .pa-launcher { box-shadow: var(--ds-shadow-md); }
    .pa-panel { width: min(380px, calc(100vw - 2 * var(--ds-space-4))); max-height: min(620px, calc(100vh - 2 * var(--ds-space-4)));
      display: flex; flex-direction: column; background: var(--ds-surface); color: var(--ds-text);
      border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); box-shadow: var(--ds-shadow-lg); overflow: hidden; }
    .pa-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-2);
      padding: var(--ds-space-3) var(--ds-space-4); background: var(--ds-marine); color: var(--ds-text-inverse); }
    .pa-title { margin: 0; font-size: var(--ds-text-lg); font-family: var(--ds-font-display); }
    .pa-close { background: none; border: 0; color: inherit; font-size: var(--ds-text-xl); line-height: 1; cursor: pointer; padding: var(--ds-space-1); }
    .pa-notice { margin: 0; padding: var(--ds-space-2) var(--ds-space-4); font-size: var(--ds-text-xs); color: var(--ds-text-muted); background: var(--ds-surface-2); }
    .pa-log { list-style: none; margin: 0; padding: var(--ds-space-3) var(--ds-space-4); display: flex; flex-direction: column; gap: var(--ds-space-2); overflow-y: auto; flex: 1; }
    .pa-msg { align-self: flex-start; max-width: 90%; padding: var(--ds-space-2) var(--ds-space-3); border-radius: var(--ds-radius-md);
      background: var(--ds-surface-2); font-size: var(--ds-text-sm); white-space: pre-line; }
    .pa-visitor { align-self: flex-end; background: var(--ds-marine); color: var(--ds-text-inverse); }
    .pa-links { margin: var(--ds-space-2) 0 0; padding-inline-start: var(--ds-space-4); }
    .pa-links a { color: inherit; text-decoration: underline; }
    .pa-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
    .pa-actions { padding: var(--ds-space-3) var(--ds-space-4); border-top: 1px solid var(--ds-border); display: flex; flex-direction: column; gap: var(--ds-space-2); overflow-y: auto; max-height: 45%; }
    .pa-chips { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .pa-chip { border: 1px solid var(--ds-border); background: var(--ds-surface); color: var(--ds-text); border-radius: var(--ds-radius-pill);
      padding: var(--ds-space-1) var(--ds-space-3); font-size: var(--ds-text-sm); cursor: pointer; }
    .pa-chip:hover:not([disabled]) { border-color: var(--ds-marine); }
    .pa-chip[disabled] { opacity: .5; cursor: not-allowed; }
    .pa-main { background: var(--ds-marine); color: var(--ds-text-inverse); border-color: var(--ds-marine); }
    .pa-form { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .pa-hint { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    @media (max-width: 480px) {
      :host { inset-inline: var(--ds-space-2); inset-block-end: var(--ds-space-2); }
      .pa-launcher { width: 100%; justify-content: center; }
      .pa-panel { width: 100%; }
    }
  `],
})
export class PortalAssistantComponent {
  private readonly i18n = inject(PortalI18nService);
  private readonly portail = inject(PortailService);
  private readonly assistant = inject(PortalAssistantService);
  private readonly router = inject(Router);
  private readonly closeButton = viewChild<ElementRef<HTMLButtonElement>>('closeButton');

  /** Annonce ouverte ; absente sur la recherche. */
  @Input() set listing(value: Listing | null) { this.listingSig.set(value); }
  /** L'annonceur ouvre des créneaux en ligne : la visite passe par le panneau de la fiche. */
  @Input() canBookOnline = false;
  @Output() visitRequested = new EventEmitter<void>();

  readonly config = toSignal(this.assistant.config(), { initialValue: null });
  private readonly listingSig = signal<Listing | null>(null);
  readonly open = signal(false);
  readonly messages = signal<Message[]>([]);
  readonly step = signal<Step>('menu');
  readonly cities = signal<string[]>([]);
  readonly sending = signal(false);
  readonly error = signal('');
  readonly consentText = PUBLIC_CONTACT_CONSENT_TEXT;

  question = '';
  form = { name: '', phone: '', email: '', consent: false };
  private criteria: { tx: 'vente' | 'location' | ''; city: string; budgetMax: number | null; rooms: number } = { tx: '', city: '', budgetMax: null, rooms: 0 };

  /** L'annonce ouverte est-elle de celles dont l'assistant peut parler ? */
  readonly inScope = computed(() => {
    const l = this.listingSig();
    const c = this.config();
    if (!l || !c) return false;
    return c.mode !== 'AGENCY' || (!!c.agencyKey && l.agency?.key === c.agencyKey);
  });

  readonly title = computed(() => {
    const c = this.config();
    return c?.mode === 'AGENCY' && c.agencyName
      ? this.i18n.t('Assistant de {agence}', { agence: c.agencyName })
      : this.i18n.t('Assistant Atlas');
  });

  /** Qui reçoit la demande : l'agence de l'annonce, ou son propriétaire. */
  readonly publisher = computed(() => {
    const l = this.listingSig();
    if (!l) return '';
    return l.agency?.name ?? (l.privateSeller ? this.i18n.t('son propriétaire') : l.agent.agency);
  });

  readonly budgets = computed(() => budgetPresets(this.criteria.tx === 'location' ? 'location' : 'vente'));

  openPanel(): void {
    this.open.set(true);
    if (!this.messages().length) this.greet();
    setTimeout(() => this.closeButton()?.nativeElement.focus());
  }

  close(): void { this.open.set(false); }

  @HostListener('document:keydown.escape')
  onEscape(): void { if (this.open()) this.close(); }

  private greet(): void {
    const c = this.config();
    const l = this.listingSig();
    const agency = c?.mode === 'AGENCY' ? c.agencyName : null;
    let text: string;
    if (this.inScope()) {
      text = agency
        ? this.i18n.t('Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je réponds d’après la fiche de cette annonce.', { agence: agency })
        : this.i18n.t('Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je réponds d’après la fiche de cette annonce, publiée par {annonceur}.', { annonceur: this.publisher() });
    } else if (l && agency) {
      text = this.i18n.t('Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je réponds seulement sur les annonces de {agence}.', { agence: agency });
    } else if (agency) {
      text = this.i18n.t('Bonjour, je suis l’assistant automatique de {agence}, pas une personne. Je vous aide à trouver un bien parmi ses annonces.', { agence: agency });
    } else {
      text = this.i18n.t('Bonjour, je suis l’assistant automatique d’Atlas, pas une personne. Je vous aide à trouver un bien parmi les annonces publiées sur Atlas.');
    }
    this.say(text);
  }

  private say(text: string, links?: Message['links']): void {
    this.messages.update(m => [...m, { from: 'ASSISTANT', text, links }]);
  }

  private hear(text: string): void {
    this.messages.update(m => [...m, { from: 'VISITOR', text }]);
  }

  ask(topic: FactTopic, label: string): void {
    const l = this.listingSig();
    if (!l) return;
    this.hear(this.i18n.t(label));
    this.say(factAnswer(topic, l, this.i18n, (p, tx) => this.portail.formatPrice(p, tx)));
  }

  steps(kind: 'achat' | 'location'): void {
    if (kind === 'achat') {
      this.hear(this.i18n.t('Les étapes d’un achat'));
      this.say(this.i18n.t('En général : visite, accord sur le prix avec le vendeur, compromis de vente avec une avance, puis acte définitif chez le notaire une fois le financement obtenu. L’annonceur vous précise ce qui vaut pour son bien.'));
    } else {
      this.hear(this.i18n.t('Les étapes d’une location'));
      this.say(this.i18n.t('En général : visite, dossier (pièce d’identité, justificatifs de revenus), contrat de bail, caution, puis remise des clés avec un état des lieux. L’annonceur vous précise ce qui vaut pour son bien.'));
    }
  }

  visit(): void {
    this.hear(this.i18n.t('Réserver une visite'));
    if (this.canBookOnline) {
      this.say(this.i18n.t('J’ouvre la réservation en ligne : choisissez un créneau libre.'));
      this.visitRequested.emit();
      this.close();
    } else {
      this.say(this.i18n.t('Les visites de cette annonce ne se réservent pas en ligne. Laissez vos coordonnées : l’annonceur vous propose un créneau.'));
      this.step.set('contact');
    }
  }

  startContact(): void {
    this.hear(this.i18n.t('Être recontacté(e)'));
    this.say(this.i18n.t('Avec votre accord, je transmets votre demande et cette conversation à {annonceur}.', { annonceur: this.publisher() }));
    this.error.set('');
    this.step.set('contact');
  }

  startQuestion(): void {
    this.question = '';
    this.step.set('question');
  }

  sendQuestion(): void {
    const q = this.question.trim();
    if (!q) return;
    this.hear(q.slice(0, 600));
    this.question = '';
    if (this.inScope()) {
      this.say(this.i18n.t('Je réponds seulement avec ce qui est écrit sur la fiche. Je peux transmettre votre question à {annonceur} si vous laissez vos coordonnées.', { annonceur: this.publisher() }));
    } else {
      this.say(this.i18n.t('Je réponds seulement avec ce qui est écrit sur les annonces. Ouvrez une annonce pour transmettre votre question à son annonceur.'));
    }
    this.step.set('menu');
  }

  startSearch(): void {
    this.criteria = { tx: '', city: '', budgetMax: null, rooms: 0 };
    this.say(this.i18n.t('Vous cherchez à acheter ou à louer ?'));
    this.step.set('tx');
  }

  pickTx(tx: 'vente' | 'location', label: string): void {
    this.criteria.tx = tx;
    this.hear(this.i18n.t(label));
    this.say(this.i18n.t('Dans quelle ville ?'));
    this.step.set('city');
    this.portail.getFacets().subscribe({
      next: f => this.cities.set(f.cities.slice(0, 8)),
      error: () => this.cities.set([]),
    });
  }

  pickCity(city: string): void {
    this.criteria.city = city;
    this.hear(city ? this.i18n.t(city) : this.i18n.t('Toutes les villes'));
    this.say(this.i18n.t('Quel budget maximum ?'));
    this.step.set('budget');
  }

  pickBudget(b: number | null): void {
    this.criteria.budgetMax = b;
    this.hear(b == null ? this.i18n.t('Sans limite') : this.budgetLabel(b));
    this.say(this.i18n.t('Combien de pièces ?'));
    this.step.set('rooms');
  }

  pickRooms(n: number, label: string): void {
    this.criteria.rooms = n;
    this.hear(this.i18n.t(label));
    this.search();
  }

  budgetLabel(b: number): string {
    return this.portail.formatPrice(b, this.criteria.tx === 'location' ? 'location' : 'vente');
  }

  /** Mêmes règles que la recherche du portail (critères, date) : aucune agence favorisée. */
  private search(): void {
    const c = this.config();
    this.portail.searchAnnonces({
      tx: this.criteria.tx, ville: this.criteria.city, prixMin: null, prixMax: this.criteria.budgetMax,
      surfMin: null, surfMax: null, pieces: this.criteria.rooms, sort: 'recent', page: 1,
      agence: c?.mode === 'AGENCY' ? (c.agencyKey ?? undefined) : undefined,
    }).subscribe({
      next: res => {
        const links = res.content.slice(0, 3).map(l => ({
          label: [l.title, this.portail.formatPrice(l.price, l.tx), this.i18n.t(l.city),
            c?.mode === 'AGENCY' ? null : (l.agency?.name ?? this.i18n.t('Particulier'))].filter(Boolean).join(' · '),
          url: '/annonces/' + l.id,
        }));
        this.say(res.totalElements
          ? this.i18n.t('{n} annonce(s) correspondent. Les plus récentes :', { n: res.totalElements })
          : this.i18n.t('Aucune annonce ne correspond pour l’instant. Essayez un autre budget ou une autre ville.'), links);
        this.step.set('results');
      },
      error: () => {
        this.say(this.i18n.t('La recherche n’a pas répondu. Réessayez dans un instant.'));
        this.step.set('results');
      },
    });
  }

  seeAll(): void {
    const q: Record<string, string> = {};
    if (this.criteria.tx) q['tx'] = this.criteria.tx;
    if (this.criteria.city) q['ville'] = this.criteria.city;
    if (this.criteria.budgetMax != null) q['prixMax'] = String(this.criteria.budgetMax);
    this.close();
    this.router.navigate(['/recherche'], { queryParams: q });
  }

  backToMenu(): void {
    this.error.set('');
    this.step.set('menu');
  }

  canSend(): boolean {
    return !!this.form.name.trim() && !!(this.form.phone.trim() || this.form.email.trim()) && this.form.consent && !this.sending();
  }

  handoff(): void {
    const l = this.listingSig();
    if (!l || !this.inScope() || !this.canSend()) return;
    this.sending.set(true);
    this.error.set('');
    const tx = this.criteria.tx;
    this.assistant.handoff({
      annonceId: Number(l.id),
      name: this.form.name.trim(),
      phone: this.form.phone.trim() || null,
      email: this.form.email.trim() || null,
      consent: this.form.consent,
      language: this.i18n.lang(),
      criteria: tx ? {
        transaction: tx === 'vente' ? 'SALE' : 'RENT',
        city: this.criteria.city || null,
        budgetMax: this.criteria.budgetMax,
        rooms: this.criteria.rooms || null,
      } : null,
      transcript: transcriptOf(this.messages()),
    }).subscribe({
      next: () => {
        this.sending.set(false);
        this.say(this.i18n.t('C’est transmis à {annonceur}. Vous serez recontacté(e) par téléphone, WhatsApp ou e-mail.', { annonceur: this.publisher() }));
        this.form = { name: '', phone: '', email: '', consent: false };
        this.step.set('sent');
      },
      error: err => {
        this.sending.set(false);
        this.error.set(publicLeadErrorMessage(err));
      },
    });
  }
}
