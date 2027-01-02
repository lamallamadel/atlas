import { ChangeDetectionStrategy, Component, ElementRef, EventEmitter, HostListener, Input, OnInit, Output, computed, effect, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { DsIconComponent } from '../../../design-system/icons/ds-icon.component';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { AssistantI18n } from './assistant-i18n';
import { FilterState, Listing, PortailService, REPORT_REASONS, formatPortalPrice } from '../../../services/portail.service';
import { ASSISTANT_CONSENT_VERSION, AssistantStep, AssistantTrial, PortalAssistantConfig, PortalAssistantService } from '../../../services/portal-assistant.service';
import { publicLeadErrorMessage } from '../../../services/vitrine.service';
import { FactTopic, TOPIC_CODE, budgetPresets, factAnswer, stepsOf } from './assistant-answers';
import { budgetOf, cityOf, namesProperty, noPreference, roomsOf, topicsOf, transactionOf, wantsContact, wantsReport, wantsSearch, wantsVisit } from './assistant-understanding';

/** `off` : le serveur a refusé la conversation, la fenêtre ne propose plus rien. */
type Step = 'menu' | 'tx' | 'city' | 'budget' | 'rooms' | 'results' | 'contact' | 'report' | 'sent' | 'wait' | 'off';

interface Message {
  from: 'VISITOR' | 'ASSISTANT';
  text: string;
  /** `verified` : l'annonce porte le badge « Vérifié Atlas ». */
  links?: { id: string; title: string; price: string; meta: string; url: string; verified: boolean }[];
  /** Propose d'ouvrir le formulaire de contact de la fiche. */
  cta?: boolean;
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
 * L'annonce porte-t-elle le badge « Vérifié Atlas » ? Même règle que le serveur
 * (`ListingVerificationService.badge`) : Atlas a vérifié l'agence qui la publie. Jamais pour un
 * particulier, et ni « Annonce vérifiée » ni « Bien vérifié » n'en tiennent lieu (EX-AGT-046).
 */
export function carriesAtlasBadge(l: Pick<Listing, 'privateSeller' | 'agency'>): boolean {
  return !l.privateSeller && l.agency?.verified === true;
}

/**
 * Assistant du portail, lot 1 : version sans IA (spec des agents, décision 1). Fenêtre de
 * conversation sur la recherche et les fiches : recherche guidée par choix, réponses tirées des
 * champs de la fiche, réservation de visite par le panneau existant, puis passage de main à
 * l'annonceur avec l'accord « être recontacté ». La conversation reste dans la page : le serveur
 * n'en reçoit rien avant ce passage de main. Il reçoit alors les questions choisies et les textes
 * saisis sur l'annonce transmise, jamais les phrases de l'assistant : il les réécrit d'après la
 * fiche publiée (SF-33, EX-AGT-037 et EX-AGT-038). Coupé tant que le serveur ne l'ouvre pas.
 *
 * Lot 2 : la première ouverture de la visite est comptée par le serveur, qui la refuse une fois le
 * plafond du jour atteint (EX-AGT-040) ; la recherche passe par la route de l'assistant, que le
 * serveur borne au domaine servi (EX-AGT-034) ; si l'annonceur a éteint son assistant, la fenêtre
 * renvoie au formulaire de contact de la fiche au lieu de demander des coordonnées (EX-AGT-039).
 * Il cite le badge « Vérifié Atlas » de l'annonce qui le porte, rappelle de ne rien payer avant la
 * visite, et reçoit un signalement, envoyé par la route de la fiche avec son origine : rien de la
 * conversation ne l'accompagne, et l'annonceur n'en lit rien au passage de main (EX-AGT-046, 114).
 *
 * Les choix proposés sont dans la conversation, sous le dernier message ; la zone de saisie reste
 * libre à tout moment. Un texte tapé est lu par mots connus (`assistant-understanding`).
 *
 * Sur le domaine propre d'une agence, il ne parle que des annonces de cette agence.
 *
 * En essai (`trial`, écran Agents IA de l'espace Pro, SF-33 UC-AGT2), la même fenêtre est posée
 * dans la page, toujours ouverte. Elle lit les annonces publiées comme le fait le portail, mais
 * n'envoie rien : une annonce trouvée s'ouvre dans la fenêtre au lieu de changer de page, la
 * réservation de visite n'est pas ouverte, le passage de main rend le texte que le serveur
 * écrirait dans le dossier sans créer ni dossier, ni message, ni consentement, et aucun
 * signalement n'est envoyé.
 */
@Component({
  selector: 'app-portal-assistant',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, NgTemplateOutlet, RouterLink, TranslatePipe, DsIconComponent],
  templateUrl: './portal-assistant.component.html',
  styleUrl: './portal-assistant.component.scss',
  // La fenêtre a sa propre langue : celle de la page, sauf l'arabe quand l'assistant ne le parle pas ici.
  providers: [AssistantI18n, { provide: PortalI18nService, useExisting: AssistantI18n }],
  host: {
    '[class.pa-embedded]': '!!trialSig()',
    '[attr.lang]': 'french() ? "fr" : null',
    '[attr.dir]': 'french() ? "ltr" : null',
  },
})
export class PortalAssistantComponent implements OnInit {
  private readonly i18n = inject(AssistantI18n);
  private readonly portail = inject(PortailService);
  private readonly assistant = inject(PortalAssistantService);
  private readonly router = inject(Router);
  private readonly composer = viewChild<ElementRef<HTMLTextAreaElement>>('composer');
  private readonly thread = viewChild<ElementRef<HTMLElement>>('thread');

  /** Annonce ouverte ; absente sur la recherche. */
  @Input() set listing(value: Listing | null) {
    // Autre annonce : ses questions sont de nouveau proposées.
    if (value?.id !== this.listingSig()?.id) { this.asked.set([]); this.formOnly.set(false); this.reason = ''; }
    this.listingSig.set(value);
  }
  /** L'annonceur ouvre des créneaux en ligne : la visite passe par le panneau de la fiche. */
  @Input() canBookOnline = false;
  /** Essai depuis l'espace Pro : rien n'est envoyé. Absent sur le portail. */
  @Input() set trial(value: AssistantTrial | null) { this.trialSig.set(value); }
  @Output() visitRequested = new EventEmitter<void>();
  /** L'annonceur ne reçoit pas de visiteur de l'assistant : la fiche ouvre son formulaire de contact. */
  @Output() contactFormRequested = new EventEmitter<void>();

  readonly trialSig = signal<AssistantTrial | null>(null);
  private readonly served = toSignal(this.assistant.config(), { initialValue: null });
  /** En essai, le mode est celui que l'administrateur a choisi, pas celui de l'hôte de la page. */
  readonly config = computed<PortalAssistantConfig | null>(() => {
    const t = this.trialSig();
    return t ? { enabled: true, mode: t.mode, ai: false, agencyKey: t.agencyKey, agencyName: t.agencyName } : this.served();
  });
  /** L'assistant répond en français dans une page en arabe (EX-AGT-047) : la fenêtre se lit de gauche à droite. */
  readonly french = computed(() => this.i18n.frenchInAnArabicPage());
  /** Essai : l'annonce ouverte est-elle à l'agence qui essaie ? Le passage de main ne s'essaie que sur les siennes. */
  readonly trialForeign = computed(() => {
    const t = this.trialSig();
    const l = this.listingSig();
    return !!t && !!l && l.agency?.key !== t.agencyKey;
  });
  /** Essai : titre de l'annonce ouverte dans la fenêtre. */
  readonly trialListing = computed(() => (this.trialSig() ? this.listingSig()?.title ?? null : null));
  private readonly listingSig = signal<Listing | null>(null);
  readonly open = signal(false);
  /** Le serveur a refusé la conversation (plafond du jour, assistant éteint) : la fenêtre n'est plus proposée. */
  readonly refused = signal(false);
  /** L'annonceur de cette annonce ne reçoit pas par l'assistant : le menu propose son formulaire de contact. */
  readonly formOnly = signal(false);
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

  /** Motifs de signalement : ceux de la fiche, les seuls que connaît la file du modérateur. */
  readonly reasons = REPORT_REASONS;
  /** Annonces déjà signalées pendant cette visite : « Signaler cette annonce » n'y est plus proposé. */
  private readonly reported = signal<string[]>([]);
  /** Signaler l'annonce ouverte : seulement une annonce dont l'assistant parle, et une seule fois. */
  readonly canReport = computed(() => {
    const l = this.listingSig();
    return !!l && this.inScope() && !this.reported().includes(l.id);
  });

  question = '';
  /** Motif choisi dans le formulaire de signalement. */
  reason = '';
  form = { name: '', phone: '', email: '', consent: false };
  /** Ce que le visiteur a demandé ou écrit sur une annonce, pour le passage de main. */
  private readonly said: AssistantStep[] = [];
  private criteria: { tx: 'vente' | 'location' | ''; city: string; budgetMax: number | null; rooms: number } = { tx: '', city: '', budgetMax: null, rooms: 0 };
  /** Phrase qui a lancé la recherche en cours, quand elle ne disait pas « acheter » ou « louer ». */
  private opening = '';

  /** L'annonce ouverte est-elle de celles dont l'assistant peut parler ? */
  readonly inScope = computed(() => {
    const l = this.listingSig();
    const c = this.config();
    if (!l || !c) return false;
    return c.mode !== 'AGENCY' || (!!c.agencyKey && l.agency?.key === c.agencyKey);
  });

  /**
   * Qui parle (EX-AGT-045) : l'agence sur son domaine, le portail ailleurs. Pas « Atlas » seul :
   * d'autres sociétés portent ce nom (D-AGT-18).
   */
  readonly title = computed(() => {
    const c = this.config();
    return c?.mode === 'AGENCY' && c.agencyName
      ? this.i18n.t('Assistant de {agence}', { agence: c.agencyName })
      : this.i18n.t('Assistant du portail');
  });

  /** Comment l'assistant répond (EX-AGT-045). Le serveur dit « avec IA » ; jamais l'écran seul. */
  readonly subtitle = computed(() =>
    this.config()?.ai && !this.fallback() ? this.i18n.t('avec IA') : this.i18n.t('automatique, sans IA'));

  /** Qui reçoit la demande : l'agence de l'annonce, ou son propriétaire. */
  readonly publisher = computed(() => {
    const l = this.listingSig();
    if (!l) return '';
    return l.agency?.name ?? (l.privateSeller ? this.i18n.t('son propriétaire') : l.agent.agency);
  });

  /**
   * Qui la case d'accord nomme (EX-AGT-042) : l'agence par son nom, un particulier sans son nom.
   * Mêmes mots que le serveur (`ConsentProof.assistantContact`), qui les garde en preuve.
   */
  private readonly advertiser = computed(() => {
    const l = this.listingSig();
    if (!l) return '';
    if (l.privateSeller) return this.i18n.t('le particulier qui publie cette annonce');
    return l.agency?.name?.trim() || this.i18n.t('l’agence qui publie cette annonce');
  });

  /** La case d'accord. Changer ce texte, c'est changer sa version, ici et dans `ConsentProof`. */
  readonly consentText = computed(() =>
    this.i18n.t('J’accepte d’être recontacté(e) par {annonceur} au sujet de ma demande, par téléphone, WhatsApp ou e-mail.', { annonceur: this.advertiser() }));

  /**
   * « Être recontacté(e) » reste à portée pendant une recherche et devant ses résultats, dès
   * qu'une annonce est choisie (EX-AGT-044). Le menu de l'annonce le porte déjà ; le formulaire
   * ouvert et la demande partie n'en ont plus besoin.
   */
  readonly contactInReach = computed(() => this.inScope() && (this.searching() || this.step() === 'results'));

  readonly budgets = computed(() => budgetPresets(this.criteria.tx === 'location' ? 'location' : 'vente'));

  constructor() {
    this.i18n.speaks(() => this.config()?.languages);
    // Nouveau message ou nouveaux choix : on y descend, le dernier échange en haut de la fenêtre.
    effect(() => {
      this.messages(); this.step(); this.cities();
      if (this.open()) setTimeout(() => this.showLast());
    });
  }

  ngOnInit(): void {
    // Essai : la fenêtre est posée dans la page, déjà ouverte, sans prendre le curseur.
    if (this.trialSig()) {
      this.open.set(true);
      this.greet();
    }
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
    if (this.trialSig() && !this.messages().some(m => m.from === 'VISITOR')) return;
    if (document.activeElement === this.composer()?.nativeElement) return;
    const touch = typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches;
    setTimeout(() => (touch ? this.thread() : this.composer())?.nativeElement.focus({ preventScroll: true }));
  }

  openPanel(): void {
    this.open.set(true);
    if (!this.messages().length) this.greet();
    this.focusComposer();
    // La conversation est comptée à la première ouverture de la visite ; l'essai ne compte rien.
    if (!this.trialSig()) {
      this.assistant.open().subscribe(r => { if (r === 'REFUSED') this.refuse(); });
    }
  }

  /** Plafond du jour atteint ou assistant éteint entre-temps : une phrase, puis plus de fenêtre. */
  private refuse(): void {
    this.refused.set(true);
    this.messages.set([]);
    this.say(this.i18n.t('L’assistant n’est plus disponible aujourd’hui. Pour joindre un annonceur, utilisez le formulaire de contact de sa fiche.'), undefined, !!this.listingSig());
    this.step.set('off');
  }

  /** Ouvre le formulaire de contact de la fiche, à la place du passage de main. */
  contactForm(): void {
    this.contactFormRequested.emit();
    this.close();
  }

  /** En essai, la fenêtre fait partie de la page : elle ne se ferme pas. */
  close(): void { if (!this.trialSig()) this.open.set(false); }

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
    // Le badge n'est cité que pour l'annonce qui le porte, et dont l'assistant parle (EX-AGT-046).
    if (l && this.inScope() && carriesAtlasBadge(l)) {
      this.say(this.i18n.t('Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l’annonceur.'));
    }
  }

  /** `cta` : le message propose d'ouvrir le formulaire de contact de la fiche. */
  private say(text: string, links?: Message['links'], cta = false): void {
    this.messages.update(m => [...m, { from: 'ASSISTANT', text, links, ...(cta ? { cta } : {}) }]);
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
    this.say(factAnswer(topic, l, this.i18n, (p, tx) => this.price(p, tx)));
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
      if (this.trialSig()) {
        this.say('Essai : la réservation en ligne s’ouvrirait ici. Aucune visite n’est réservée.');
        return;
      }
      this.visitRequested.emit();
      this.close();
    } else {
      this.toContact(this.i18n.t('Les visites de cette annonce ne se réservent pas en ligne. Laissez vos coordonnées : l’annonceur vous propose un créneau.'));
    }
  }

  startContact(typed = ''): void {
    this.hear(typed || this.i18n.t('Être recontacté(e)'));
    if (typed) this.noteText(typed);
    this.toContact(this.i18n.t('Avec votre accord, je transmets à {annonceur} votre demande, avec vos questions et vos messages sur cette annonce.', { annonceur: this.publisher() }));
  }

  /**
   * Avant de demander des coordonnées, l'assistant vérifie que l'annonceur reçoit ses visiteurs :
   * une agence qui a éteint son assistant reste jointe par le formulaire de contact de la fiche.
   */
  private toContact(intro: string): void {
    const l = this.listingSig();
    this.error.set('');
    if (this.trialSig() || !l) {
      this.say(intro);
      this.step.set('contact');
      return;
    }
    this.step.set('wait');
    this.assistant.handoffOpen(Number(l.id)).subscribe(open => {
      if (!open) { this.toContactForm(); return; }
      this.say(intro);
      this.step.set('contact');
    });
  }

  /**
   * Signaler l'annonce ouverte (EX-AGT-046). Ni le choix ni la phrase tapée ne sont gardés pour le
   * passage de main : l'annonceur ne lit pas qu'un visiteur l'a signalé.
   */
  startReport(typed = ''): void {
    if (!this.canReport()) return;
    this.hear(typed || this.i18n.t('Signaler cette annonce'));
    this.error.set('');
    this.reason = '';
    this.say(this.i18n.t('Pour quel motif signalez-vous cette annonce ?'));
    this.step.set('report');
  }

  /** Le signalement part par la route de la fiche, avec son origine (EX-AGT-114). */
  report(): void {
    const l = this.listingSig();
    if (!l || !this.reason || this.sending() || !this.canReport()) return;
    this.error.set('');
    if (this.trialSig()) {
      this.say('Essai : aucun signalement n’a été envoyé. Sur le portail, il arriverait à l’équipe de modération d’Atlas.');
      this.reason = '';
      this.step.set('menu');
      return;
    }
    this.sending.set(true);
    this.portail.reportListing(l.id, { reasonCode: this.reason, origin: 'ASSISTANT' }).subscribe({
      next: () => {
        this.sending.set(false);
        this.reported.update(ids => [...ids, l.id]);
        this.reason = '';
        this.say(this.i18n.t('Signalement envoyé à l’équipe de modération d’Atlas. Merci.'));
        this.step.set('menu');
      },
      error: () => {
        this.sending.set(false);
        this.error.set(this.i18n.t('Le signalement n’a pas pu être envoyé. Réessayez dans un instant.'));
      },
    });
  }

  private toContactForm(): void {
    this.formOnly.set(true);
    // Le bouton du formulaire prend la place de « Être recontacté(e) » dans le menu, et y reste.
    this.say(this.i18n.t('Pour cette annonce, utilisez le formulaire de contact de la fiche.'));
    this.error.set('');
    this.step.set('menu');
  }

  onEnter(event: Event): void {
    if ((event as KeyboardEvent).shiftKey || (event as KeyboardEvent).isComposing) return;
    event.preventDefault();
    this.send();
  }

  /** Texte libre : une réponse à la question en cours, sinon une question ou une demande. */
  readonly proof = signal<{id:string; image:string} | null>(null);
  readonly remaining = signal(30);
  readonly fallback = signal(false);
  readonly arabicUi = computed(() => this.i18n.isArabic());
  private conversation: string | null = null;
  proofAnswer = '';

  guided(): void {
    this.fallback.set(true);
    this.proof.set(null);
    this.proofAnswer = '';
    this.conversation = null;
    this.sending.set(false);
  }

  private interpret(q: string): void {
    this.sending.set(true);
    if (!this.conversation && !this.proof()) {
      this.question = q;
      this.assistant.humanCheck().subscribe({
        next: proof => { this.proof.set(proof); this.sending.set(false); },
        error: () => this.guided(),
      });
      return;
    }
    this.assistant.message(q, this.i18n.isArabic() ? 'ar' : 'fr', this.conversation, this.proof()?.id, this.proofAnswer).subscribe({
      next: reply => {
        this.proof.set(null);
        this.proofAnswer = '';
        this.sending.set(false);
        this.conversation = reply.conversation;
        this.remaining.set(reply.remaining);
        this.hear(q);
        this.step.set('menu');
        if (this.inScope() && ['prix','surface','quartier','equipements'].includes(reply.topic)) {
          this.answer(reply.topic as FactTopic, true);
        } else {
          this.say(this.i18n.t('Je réponds seulement avec ce qui est écrit sur les annonces. Ouvrez une annonce pour transmettre votre question à son annonceur.'));
        }
        if (!reply.remaining) this.guided();
      },
      error: () => { this.question = q; this.guided(); },
    });
  }

  send(): void {
    const q = this.question.trim().slice(0, 600);
    // Demande en cours d'envoi : la conversation est déjà partie, le texte attend dans la saisie.
    if (!q || this.sending()) return;
    this.question = '';
    // Au milieu d'une recherche, demander à être rappelé n'est pas une réponse à la question posée.
    if (this.searching() && this.inScope() && wantsContact(q)) return this.startContact(q);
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
    // Sans annonce ouverte (accueil, recherche), nommer un bien, c'est déjà chercher (EX-AGT-041).
    const search = wantsSearch(q) || (!!tx && !this.inScope()) || (!this.listingSig() && namesProperty(q));
    if (this.inScope() && !search) {
      if (this.canReport() && wantsReport(q)) return this.startReport(q);
      if (wantsVisit(q)) return this.visit(q);
      if (wantsContact(q)) return this.startContact(q);
      if (this.config()?.ai && !this.fallback() && !this.trialSig()) return this.interpret(q);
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
      // La ville dite dans cette phrase ne sera pas redemandée après « acheter ou louer ».
      this.opening = q;
      this.hear(q);
      return this.askTx();
    }
    if (this.config()?.ai && !this.fallback() && !this.trialSig()) return this.interpret(q);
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
    this.opening = '';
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
    const said = `${typed} ${this.opening}`.trim();
    this.portail.getFacets().subscribe({
      next: f => this.askCity(f.cities, said),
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

  /** Prix dans la langue de la fenêtre, qui n'est pas toujours celle de la page. */
  private price(price: number, tx: 'vente' | 'location'): string {
    return formatPortalPrice(this.i18n, price, tx);
  }

  budgetLabel(b: number): string {
    return this.price(b, this.criteria.tx === 'location' ? 'location' : 'vente');
  }

  /** Mêmes règles que la recherche du portail (critères, date) : aucune agence favorisée. */
  private search(): void {
    const c = this.config();
    this.step.set('wait');
    this.found.set(false);
    const trial = this.trialSig();
    const asked: FilterState = {
      tx: this.criteria.tx, ville: this.criteria.city, prixMin: null, prixMax: this.criteria.budgetMax,
      surfMin: null, surfMax: null, pieces: this.criteria.rooms, sort: 'recent', page: 1,
      // Sur le portail, le serveur borne la recherche au domaine servi : l'écran n'a rien à passer.
      // L'essai se fait depuis l'espace Pro : il nomme l'agence qui essaie.
      agence: trial && c?.mode === 'AGENCY' ? (c.agencyKey ?? undefined) : undefined,
    };
    (trial ? this.portail.searchAnnonces(asked) : this.portail.assistantAnnonces(asked)).subscribe({
      next: res => {
        const links = res.content.slice(0, 3).map(l => ({
          id: String(l.id),
          title: l.title,
          price: this.price(l.price, l.tx),
          meta: [this.i18n.t(l.city), c?.mode === 'AGENCY' ? null : (l.agency?.name ?? this.i18n.t('Particulier'))].filter(Boolean).join(' · '),
          url: '/annonces/' + l.id,
          verified: carriesAtlasBadge(l),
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

  /**
   * Essai : l'annonce trouvée s'ouvre dans la fenêtre, comme sa fiche s'ouvrirait sur le portail.
   * La conversation repart de zéro, ce que fait le portail en changeant de page.
   */
  openInTrial(id: string): void {
    if (!this.trialSig()) return;
    this.step.set('wait');
    this.portail.getListingById(id).subscribe({
      next: l => {
        this.listing = l;
        this.canBookOnline = false;
        this.said.length = 0;
        this.resetCriteria();
        this.error.set('');
        this.messages.set([]);
        this.greet();
        this.step.set('menu');
        // Lecture seule : l'essai dit ce que l'assistant dirait, sans jamais réserver.
        this.portail.visitSlots(l.id).subscribe({
          next: a => { this.canBookOnline = !!a?.enabled; },
          error: () => { this.canBookOnline = false; },
        });
      },
      error: () => {
        this.say(this.i18n.t("L'annonce n'est plus publiée : le bien est peut-être vendu ou loué."));
        this.step.set('results');
      },
    });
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
    const trial = this.trialSig();
    if (trial) {
      // Essai : ni nom, ni téléphone, ni e-mail ne quittent la page.
      trial.handoff({
        annonceId: Number(l.id),
        criteria: tx ? {
          transaction: tx === 'vente' ? 'SALE' : 'RENT',
          city: this.criteria.city || null,
          budgetMax: this.criteria.budgetMax,
          rooms: this.criteria.rooms || null,
        } : null,
        steps: stepsOf(this.said, Number(l.id)),
      }).subscribe({
        next: text => {
          this.sending.set(false);
          this.say(`Essai : aucun dossier n’a été créé. Voici ce que ${this.publisher()} lirait dans le dossier :`);
          this.say(text);
          this.form = { name: '', phone: '', email: '', consent: false };
          this.step.set('sent');
        },
        error: () => {
          this.sending.set(false);
          this.error.set('L’essai du passage de main n’a pas répondu. Réessayez dans un instant.');
        },
      });
      return;
    }
    this.assistant.handoff({
      annonceId: Number(l.id),
      name: this.form.name.trim(),
      phone: this.form.phone.trim() || null,
      email: this.form.email.trim() || null,
      consent: this.form.consent,
      // La case que cette fenêtre a montrée : le serveur ne garde de preuve que pour celle-là.
      consentVersion: ASSISTANT_CONSENT_VERSION,
      language: this.i18n.isArabic() ? 'ar' : 'fr',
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
        // L'agence a éteint son assistant pendant la conversation : rien n'est transmis.
        if (err?.status === 409 && String(err?.error?.detail ?? '').startsWith('ASSISTANT_OFF')) {
          this.toContactForm();
          return;
        }
        if (String(err?.error?.detail ?? '').startsWith('CONSENT_TEXT_OUTDATED')) {
          this.error.set(this.i18n.t('Le texte d’accord a changé. Rechargez la page, puis renvoyez votre demande.'));
          return;
        }
        this.error.set(publicLeadErrorMessage(err));
      },
    });
  }
}
