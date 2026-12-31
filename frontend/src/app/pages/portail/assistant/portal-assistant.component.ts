import { ChangeDetectionStrategy, Component, ElementRef, EventEmitter, HostListener, Input, Output, computed, effect, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { DsIconComponent } from '../../../design-system/icons/ds-icon.component';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { Listing, PortailService } from '../../../services/portail.service';
import { AssistantStep, PortalAssistantService } from '../../../services/portal-assistant.service';
import { PUBLIC_CONTACT_CONSENT_TEXT, publicLeadErrorMessage } from '../../../services/vitrine.service';
import { FactTopic, TOPIC_CODE, budgetPresets, factAnswer, stepsOf } from './assistant-answers';
import { budgetOf, cityOf, noPreference, roomsOf, topicsOf, transactionOf, wantsContact, wantsSearch, wantsVisit } from './assistant-understanding';

type Step = 'menu' | 'tx' | 'city' | 'budget' | 'rooms' | 'results' | 'contact' | 'sent' | 'wait';

interface Message {
  from: 'VISITOR' | 'ASSISTANT';
  text: string;
  links?: { title: string; price: string; meta: string; url: string }[];
}

const TOPICS: { topic: FactTopic; label: string }[] = [
  { topic: 'prix', label: 'Le prix' },
  { topic: 'surface', label: 'Surface et pièces' },
  { topic: 'quartier', label: 'Le quartier' },
  { topic: 'equipements', label: 'Les équipements' },
  { topic: 'autres', label: 'Autres informations' },
  { topic: 'adresse', label: 'L’adresse exacte' },
  { topic: 'negociation', label: 'Le prix est-il négociable ?' },
];

/**
 * Assistant du portail, lot 1 : version sans IA (spec des agents, décision 1). Fenêtre de
 * conversation sur la recherche et les fiches : recherche guidée par choix, réponses tirées des
 * champs de la fiche, réservation de visite par le panneau existant, puis passage de main à
 * l'annonceur avec l'accord « être recontacté ». La conversation reste dans la page : le serveur
 * n'en reçoit rien avant ce passage de main. Il reçoit alors les questions choisies et les textes
 * saisis sur l'annonce transmise, jamais les phrases de l'assistant : il les réécrit d'après la
 * fiche publiée (SF-33, EX-AGT-037 et EX-AGT-038). Coupé tant que le serveur ne l'ouvre pas.
 *
 * Les choix proposés sont dans la conversation, sous le dernier message ; la zone de saisie reste
 * libre à tout moment. Un texte tapé est lu par mots connus (`assistant-understanding`).
 *
 * Sur le domaine propre d'une agence, il ne parle que des annonces de cette agence.
 */
@Component({
  selector: 'app-portal-assistant',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, TranslatePipe, DsIconComponent],
  templateUrl: './portal-assistant.component.html',
  styleUrl: './portal-assistant.component.scss',
})
export class PortalAssistantComponent {
  private readonly i18n = inject(PortalI18nService);
  private readonly portail = inject(PortailService);
  private readonly assistant = inject(PortalAssistantService);
  private readonly router = inject(Router);
  private readonly composer = viewChild<ElementRef<HTMLTextAreaElement>>('composer');
  private readonly thread = viewChild<ElementRef<HTMLElement>>('thread');

  /** Annonce ouverte ; absente sur la recherche. */
  @Input() set listing(value: Listing | null) {
    // Autre annonce : ses questions sont de nouveau proposées.
    if (value?.id !== this.listingSig()?.id) this.asked.set([]);
    this.listingSig.set(value);
  }
  /** L'annonceur ouvre des créneaux en ligne : la visite passe par le panneau de la fiche. */
  @Input() canBookOnline = false;
  @Output() visitRequested = new EventEmitter<void>();

  readonly config = toSignal(this.assistant.config(), { initialValue: null });
  private readonly listingSig = signal<Listing | null>(null);
  readonly open = signal(false);
  readonly messages = signal<Message[]>([]);
  readonly step = signal<Step>('menu');
  readonly cities = signal<string[]>([]);
  /** La dernière recherche a trouvé au moins une annonce. */
  readonly found = signal(false);
  private readonly asked = signal<FactTopic[]>([]);
  /** Questions pas encore posées sur cette annonce. */
  readonly topics = computed(() => TOPICS.filter(q => !this.asked().includes(q.topic)));
  readonly searching = computed(() => ['tx', 'city', 'budget', 'rooms'].includes(this.step()));
  readonly sending = signal(false);
  readonly error = signal('');
  readonly consentText = PUBLIC_CONTACT_CONSENT_TEXT;

  question = '';
  form = { name: '', phone: '', email: '', consent: false };
  /** Ce que le visiteur a demandé ou écrit sur une annonce, pour le passage de main. */
  private readonly said: AssistantStep[] = [];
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

  constructor() {
    // Nouveau message ou nouveaux choix : on y descend, le dernier échange en haut de la fenêtre.
    effect(() => {
      this.messages(); this.step(); this.cities();
      if (this.open()) setTimeout(() => this.showLast());
    });
  }

  private showLast(): void {
    const box = this.thread()?.nativeElement;
    if (!box) return;
    const items = box.querySelectorAll<HTMLElement>('.pa-msg');
    const said = box.querySelectorAll<HTMLElement>('.pa-visitor');
    const from = said[said.length - 1] ?? items[0];
    box.scrollTop = from && said.length ? from.offsetTop - 12 : 0;
  }

  /** Le choix cliqué disparaît : le curseur revient à la saisie, sans ouvrir le clavier d'un téléphone. */
  private focusComposer(): void {
    if (document.activeElement === this.composer()?.nativeElement) return;
    const touch = typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches;
    setTimeout(() => (touch ? this.thread() : this.composer())?.nativeElement.focus({ preventScroll: true }));
  }

  openPanel(): void {
    this.open.set(true);
    if (!this.messages().length) this.greet();
    this.focusComposer();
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
    this.focusComposer();
  }

  /** Garde une étape sur l'annonce ouverte ; rien hors d'une annonce dont l'assistant peut parler. */
  private note(step: Omit<AssistantStep, 'annonceId'>): void {
    const l = this.listingSig();
    if (l && this.inScope()) this.said.push({ ...step, annonceId: Number(l.id) });
  }

  private noteText(text: string): void {
    this.note({ kind: 'TEXT', text });
  }

  ask(topic: FactTopic, label: string): void {
    if (!this.listingSig()) return;
    this.hear(this.i18n.t(label));
    this.answer(topic);
  }

  /** `typed` : question comprise dans un texte saisi, déjà gardé mot pour mot. */
  private answer(topic: FactTopic, typed = false): void {
    const l = this.listingSig();
    if (!l) return;
    this.note({ kind: 'QUESTION', topic: TOPIC_CODE[topic], typed });
    this.asked.update(a => [...a, topic]);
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

  /** `typed` : la demande de visite a été écrite ; sinon le choix a été cliqué. */
  visit(typed = ''): void {
    this.hear(typed || this.i18n.t('Réserver une visite'));
    if (typed) this.noteText(typed);
    else this.note({ kind: 'QUESTION', topic: 'VISIT' });
    if (this.canBookOnline) {
      this.say(this.i18n.t('J’ouvre la réservation en ligne : choisissez un créneau libre.'));
      this.visitRequested.emit();
      this.close();
    } else {
      this.say(this.i18n.t('Les visites de cette annonce ne se réservent pas en ligne. Laissez vos coordonnées : l’annonceur vous propose un créneau.'));
      this.step.set('contact');
    }
  }

  startContact(typed = ''): void {
    this.hear(typed || this.i18n.t('Être recontacté(e)'));
    if (typed) this.noteText(typed);
    this.say(this.i18n.t('Avec votre accord, je transmets votre demande et cette conversation à {annonceur}.', { annonceur: this.publisher() }));
    this.error.set('');
    this.step.set('contact');
  }

  onEnter(event: Event): void {
    if ((event as KeyboardEvent).shiftKey || (event as KeyboardEvent).isComposing) return;
    event.preventDefault();
    this.send();
  }

  /** Texte libre : une réponse à la question en cours, sinon une question ou une demande. */
  send(): void {
    const q = this.question.trim().slice(0, 600);
    // Demande en cours d'envoi : la conversation est déjà partie, le texte attend dans la saisie.
    if (!q || this.sending()) return;
    this.question = '';
    switch (this.step()) {
      case 'tx': return this.typedTx(q);
      case 'city': return this.typedCity(q);
      case 'budget': return this.typedBudget(q);
      case 'rooms': return this.typedRooms(q);
      case 'contact':
        this.hear(q);
        this.noteText(q);
        return this.say(this.i18n.t('C’est noté : votre message partira avec votre demande.'));
    }
    const tx = transactionOf(q);
    // « Je cherche un 3 pièces » n'est pas une question sur l'annonce ouverte.
    const search = wantsSearch(q) || (!!tx && !this.inScope());
    if (this.inScope() && !search) {
      if (wantsVisit(q)) return this.visit(q);
      if (wantsContact(q)) return this.startContact(q);
      const topics = topicsOf(q);
      if (topics.length) {
        this.hear(q);
        this.noteText(q);
        this.step.set('menu');
        return topics.forEach(topic => this.answer(topic, true));
      }
    }
    if (search) {
      this.resetCriteria();
      if (tx) return this.pickTx(tx, q, q);
      this.hear(q);
      return this.askTx();
    }
    this.hear(q);
    // Question sans réponse sur la fiche : elle part avec la demande, pour l'annonceur.
    this.noteText(q);
    this.say(this.inScope()
      ? this.i18n.t('Je réponds seulement avec ce qui est écrit sur la fiche. Je peux transmettre votre question à {annonceur} si vous laissez vos coordonnées.', { annonceur: this.publisher() })
      : this.i18n.t('Je réponds seulement avec ce qui est écrit sur les annonces. Ouvrez une annonce pour transmettre votre question à son annonceur.'));
    this.step.set('menu');
  }

  private typedTx(q: string): void {
    const tx = transactionOf(q);
    if (tx) return this.pickTx(tx, q, q);
    this.hear(q);
    this.askTx();
  }

  private typedCity(q: string): void {
    const city = noPreference(q) ? '' : cityOf(q, this.cities(), c => this.i18n.t(c));
    if (city !== null) return this.pickCity(city, q);
    this.hear(q);
    this.say(this.i18n.t('Je ne trouve pas d’annonce dans cette ville. Choisissez une ville de la liste, ou « Toutes les villes ».'));
  }

  private typedBudget(q: string): void {
    const amount = noPreference(q) ? null : budgetOf(q, this.criteria.tx === 'location' ? 'location' : 'vente');
    if (amount !== null || noPreference(q)) return this.pickBudget(amount, q);
    this.hear(q);
    this.say(this.i18n.t('Je n’ai pas compris ce montant. Écrivez-le en dirhams, par exemple {exemple}.', { exemple: this.i18n.num(this.budgets()[1]) }));
  }

  private typedRooms(q: string): void {
    const n = noPreference(q) ? 0 : roomsOf(q);
    if (n !== null) return this.pickRooms(n, q);
    this.hear(q);
    this.say(this.i18n.t('Écrivez un nombre de pièces, par exemple 3.'));
  }

  private resetCriteria(): void {
    this.criteria = { tx: '', city: '', budgetMax: null, rooms: 0 };
  }

  startSearch(): void {
    this.resetCriteria();
    this.hear(this.i18n.t(this.inScope() ? 'Chercher un autre bien' : 'Chercher un bien'));
    this.askTx();
  }

  private askTx(): void {
    this.say(this.i18n.t('Vous cherchez à acheter ou à louer ?'));
    this.step.set('tx');
  }

  /** `typed` : phrase du visiteur ; une ville du portail qui s'y trouve n'est pas redemandée. */
  pickTx(tx: 'vente' | 'location', label: string, typed = ''): void {
    this.criteria.tx = tx;
    this.hear(this.i18n.t(label));
    this.step.set('wait');
    this.portail.getFacets().subscribe({
      next: f => this.askCity(f.cities, typed),
      error: () => this.askCity([], ''),
    });
  }

  private askCity(cities: string[], typed: string): void {
    this.cities.set(cities);
    const known = typed ? cityOf(typed, cities, c => this.i18n.t(c)) : null;
    if (known) {
      this.criteria.city = known;
      return this.askBudget();
    }
    this.say(this.i18n.t('Dans quelle ville ?'));
    this.step.set('city');
  }

  pickCity(city: string, said = city ? this.i18n.t(city) : this.i18n.t('Toutes les villes')): void {
    this.criteria.city = city;
    this.hear(said);
    this.askBudget();
  }

  private askBudget(): void {
    this.say(this.i18n.t('Quel budget maximum ?'));
    this.step.set('budget');
  }

  pickBudget(b: number | null, said = b == null ? this.i18n.t('Sans limite') : this.budgetLabel(b)): void {
    this.criteria.budgetMax = b;
    this.hear(said);
    this.say(this.i18n.t('Combien de pièces ?'));
    this.step.set('rooms');
  }

  /** Même filtre que la recherche du portail : 1, 2 ou 3 pièces exactement, 4 et plus. */
  roomsLabel(n: number): string {
    return n ? this.i18n.t(n >= 4 ? '{n} pièces et plus' : n > 1 ? '{n} pièces' : '{n} pièce', { n: Math.min(n, 4) }) : this.i18n.t('Peu importe');
  }

  pickRooms(n: number, said = this.roomsLabel(n)): void {
    this.criteria.rooms = Math.min(n, 4);
    this.hear(said);
    this.search();
  }

  budgetLabel(b: number): string {
    return this.portail.formatPrice(b, this.criteria.tx === 'location' ? 'location' : 'vente');
  }

  /** Mêmes règles que la recherche du portail (critères, date) : aucune agence favorisée. */
  private search(): void {
    const c = this.config();
    this.step.set('wait');
    this.found.set(false);
    this.portail.searchAnnonces({
      tx: this.criteria.tx, ville: this.criteria.city, prixMin: null, prixMax: this.criteria.budgetMax,
      surfMin: null, surfMax: null, pieces: this.criteria.rooms, sort: 'recent', page: 1,
      agence: c?.mode === 'AGENCY' ? (c.agencyKey ?? undefined) : undefined,
    }).subscribe({
      next: res => {
        const links = res.content.slice(0, 3).map(l => ({
          title: l.title,
          price: this.portail.formatPrice(l.price, l.tx),
          meta: [this.i18n.t(l.city), c?.mode === 'AGENCY' ? null : (l.agency?.name ?? this.i18n.t('Particulier'))].filter(Boolean).join(' · '),
          url: '/annonces/' + l.id,
        }));
        this.found.set(res.totalElements > 0);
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
    if (this.criteria.rooms) q['pieces'] = String(this.criteria.rooms);
    this.close();
    this.router.navigate(['/recherche'], { queryParams: q });
  }

  backToMenu(): void {
    this.error.set('');
    this.step.set('menu');
    this.focusComposer();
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
      steps: stepsOf(this.said, Number(l.id)),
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
