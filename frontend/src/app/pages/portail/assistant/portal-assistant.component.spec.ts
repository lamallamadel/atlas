import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { PortalAssistantComponent } from './portal-assistant.component';
import { Listing } from '../../../services/portail.service';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { AssistantTrial, PortalAssistantConfig } from '../../../services/portal-assistant.service';
import { factAnswer, stepsOf } from './assistant-answers';
import { budgetOf, cityOf, namesProperty, roomsOf, topicsOf, transactionOf, wantsReport } from './assistant-understanding';

const LISTING: Listing = {
  id: '42', slug: 'annonce-42', title: 'Appartement Maârif', tx: 'vente', price: 1450000,
  city: 'Casablanca', zone: '12 rue Ibnou Mounir', district: 'Maârif', surface: 110, pieces: 4,
  category: 'Appartement', desc: '', agent: { name: 'Agence Océan', agency: 'Agence Océan', initials: 'AO' },
  agency: { key: 'k3m9p2qa', path: '/agences/agence-ocean-k3m9p2qa', name: 'Agence Océan', verified: true, logoUrl: null,
    location: null, city: 'Casablanca', phone: null, email: null, website: null },
  verified: false, privateSeller: false, publishers: [], propertyVerified: false, date: '2026-12-01', imgs: [],
  features: [], conditions: [], facts: [{ label: 'Étage', value: '3' }],
};

const ATLAS: PortalAssistantConfig = { enabled: true, mode: 'ATLAS', ai: false, agencyKey: null, agencyName: null };

describe('PortalAssistantComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
  const button = (el: HTMLElement, label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find(b => b.textContent!.trim() === label)!;

  function create(config: PortalAssistantConfig, listing: Listing | null = LISTING, canBookOnline = false) {
    const fixture = TestBed.createComponent(PortalAssistantComponent);
    fixture.componentRef.setInput('listing', listing);
    fixture.componentRef.setInput('canBookOnline', canBookOnline);
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/portal/assistant/config').flush(config);
    fixture.detectChanges();
    return fixture;
  }

  const OPENING = '/api/v1/portal/assistant/conversations';

  /** Ouvre la fenêtre ; le serveur compte la conversation, une seule fois par visite. */
  function openPanel(fixture: ReturnType<typeof create>) {
    button(fixture.nativeElement, 'Une question ? L’assistant répond').click();
    httpMock.match(OPENING).forEach(r => r.flush(null, { status: 204, statusText: 'No Content' }));
    fixture.detectChanges();
  }

  /** Le serveur dit si l'annonceur reçoit les visiteurs de l'assistant. */
  function receives(fixture: ReturnType<typeof create>, open = true, annonceId = 42) {
    httpMock.expectOne(`/api/v1/portal/assistant/annonces/${annonceId}/handoff`).flush({ open });
    fixture.detectChanges();
  }

  async function type(fixture: ReturnType<typeof create>, message: string) {
    // Les champs d'un formulaire s'enregistrent après le premier rendu.
    await fixture.whenStable();
    const box = fixture.nativeElement.querySelector('#pa-question') as HTMLTextAreaElement;
    box.value = message;
    box.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    box.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    fixture.detectChanges();
  }

  beforeEach(() => {
    localStorage.removeItem('portal_lang');
    TestBed.configureTestingModule({
      imports: [PortalAssistantComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('exige une preuve avant le modèle et conserve la question en cas de panne', async () => {
    const fixture = create({...ATLAS, ai: true}, null);
    openPanel(fixture);
    await type(fixture, 'Quel est le prix ?');
    httpMock.expectNone('/api/v1/portal/assistant/messages');
    httpMock.expectOne('/api/v1/portal/assistant/human-check').flush({id:'preuve', image:'data:image/png;base64,AA=='});
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    cmp.proofAnswer = '123456';
    cmp.send();
    const call = httpMock.expectOne('/api/v1/portal/assistant/messages');
    expect(call.request.body.challenge).toBe('preuve');
    call.flush({}, {status:503,statusText:'Indisponible'});
    fixture.detectChanges();
    expect(cmp.question).toBe('Quel est le prix ?');
    expect(cmp.fallback()).toBe(true);
    expect(cmp.proof()).toBeNull();
  });

  it('shows nothing while the server keeps the assistant off', () => {
    const fixture = create({ enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null });
    expect(fixture.nativeElement.querySelector('button')).toBeNull();
  });

  // EX-AGT-045 : l'en-tête dit qui parle, puis comment l'assistant répond.
  const header = (el: HTMLElement) => ({
    title: el.querySelector('#pa-title')!.textContent!.trim(),
    subtitle: text(el.querySelector('.pa-subtitle') as HTMLElement).trim(),
    named: el.querySelector('[role="dialog"]')!.getAttribute('aria-labelledby'),
  });

  it('names the portal in its header on the common portal, and says it works without AI', () => {
    const fixture = create(ATLAS, null);
    openPanel(fixture);
    // Le nom de la fenêtre, lu par un lecteur d'écran, est son titre. Pas de « Atlas » : plusieurs
    // agences portent ce nom (D-AGT-18).
    expect(header(fixture.nativeElement)).toEqual({ title: 'Assistant du portail', subtitle: 'automatique, sans IA', named: 'pa-title' });
  });

  it('names the agency in its header on the agency\'s own domain', () => {
    const fixture = create({ enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'k3m9p2qa', agencyName: 'Agence Océan' }, null);
    openPanel(fixture);
    expect(header(fixture.nativeElement)).toEqual({ title: 'Assistant de Agence Océan', subtitle: 'automatique, sans IA', named: 'pa-title' });
  });

  it('says « avec IA » in its header once the server answers with AI', () => {
    const fixture = create({ ...ATLAS, ai: true }, null);
    openPanel(fixture);
    expect(header(fixture.nativeElement)).toEqual({ title: 'Assistant du portail', subtitle: 'avec IA', named: 'pa-title' });
  });

  it('writes its header in Arabic for an Arabic visitor, the agency name left as it is', () => {
    const i18n = TestBed.inject(PortalI18nService);
    i18n.lang.set('ar');
    i18n.active.set(true);
    const fixture = create({ enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'k3m9p2qa', agencyName: 'Agence Océan' }, null);
    button(fixture.nativeElement, 'سؤال؟ المساعد يجيب').click();
    httpMock.match(OPENING).forEach(r => r.flush(null, { status: 204, statusText: 'No Content' }));
    fixture.detectChanges();
    expect(header(fixture.nativeElement)).toEqual({ title: 'مساعد Agence Océan', subtitle: 'آلي، بدون ذكاء اصطناعي', named: 'pa-title' });
  });

  it('says it is an automatic assistant and answers from the listing, never the address nor a discount', () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('assistant automatique d’Atlas, pas une personne');
    expect(text(el)).toContain('publiée par Agence Océan');

    button(el, 'Le prix').click();
    button(el, 'Le quartier').click();
    button(el, 'L’adresse exacte').click();
    button(el, 'Le prix est-il négociable ?').click();
    fixture.detectChanges();
    const log = text(el.querySelector('.pa-log') as HTMLElement);
    expect(log).toContain('Prix affiché sur la fiche : 1.45 M MAD.');
    expect(log).toContain('le bien est à Maârif, Casablanca');
    expect(log).not.toContain('Ibnou Mounir');
    expect(log).toContain('Je ne donne pas l’adresse exacte');
    expect(log).toContain('Je ne parle ni de remise ni de négociation');
  });

  it('keeps the typing box free at every step, the choices staying in the conversation', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    const free = () => {
      const box = el.querySelector<HTMLTextAreaElement>('.pa-composer textarea');
      expect(box && !box.disabled).toBe(true);
      expect(el.querySelector('.pa-composer .pa-chip')).toBeNull();
    };
    free();
    expect(button(el, 'Le prix').closest('.pa-thread')).not.toBeNull();
    button(el, 'Être recontacté(e)').click();
    fixture.detectChanges();
    receives(fixture);
    free();
    await type(fixture, 'Je préfère le soir');
    expect(text(el)).toContain('votre message partira avec votre demande');
    expect(el.querySelector('#pa-name')).not.toBeNull();
  });

  it('answers a typed question from the listing, and admits what it does not know', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await type(fixture, 'Quel est le prix et la surface ?');
    expect(text(el)).toContain('Prix affiché sur la fiche : 1.45 M MAD.');
    expect(text(el)).toContain('D’après la fiche : 110 m², 4 pièces.');
    // Une question déjà posée n'est plus proposée.
    expect(button(el, 'Le prix')).toBeUndefined();
    await type(fixture, 'Le vendeur est-il pressé ?');
    expect(text(el)).toContain('Je peux transmettre votre question à Agence Océan');
    expect(el.querySelector<HTMLTextAreaElement>('#pa-question')).not.toBeNull();
  });

  it('starts a search from a listing page, even when the sentence names rooms', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await type(fixture, 'Je cherche un appartement de 3 pièces');
    expect(text(el)).toContain('Vous cherchez à acheter ou à louer ?');
    expect(text(el)).not.toContain('110 m²');
  });

  // EX-AGT-041 : sur l'accueil, aucune annonce n'est ouverte ; nommer un bien, c'est chercher.
  it('starts a search when a visitor with no listing open names a kind of property, keeping the city of that sentence', async () => {
    const fixture = create(ATLAS, null);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await type(fixture, 'Appartement à Tanger');
    expect(text(el)).toContain('Vous cherchez à acheter ou à louer ?');
    expect(text(el)).not.toContain('Ouvrez une annonce');
    button(el, 'Acheter').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Rabat', 'Tanger'], categories: [], districts: [] });
    fixture.detectChanges();
    // La ville dite au début n'est pas redemandée.
    expect(text(el)).not.toContain('Dans quelle ville');
    expect(text(el)).toContain('Quel budget maximum ?');
    await type(fixture, 'sans limite');
    await type(fixture, 'peu importe');
    const search = httpMock.expectOne(r => r.url === '/api/v1/portal/assistant/annonces');
    expect([search.request.params.get('city'), search.request.params.get('type')]).toEqual(['Tanger', 'SALE']);
    search.flush({ content: [], totalElements: 0 });
  });

  it('forgets the city of an earlier sentence when the visitor starts another search', async () => {
    const fixture = create(ATLAS, null);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await type(fixture, 'Villa à Tanger');
    button(el, 'Louer').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Rabat', 'Tanger'], categories: [], districts: [] });
    fixture.detectChanges();
    expect(text(el)).not.toContain('Dans quelle ville');
    // Nouvelle recherche, par le bouton : rien n'est repris de la phrase d'avant.
    await type(fixture, 'sans limite');
    await type(fixture, 'peu importe');
    httpMock.expectOne(r => r.url === '/api/v1/portal/assistant/annonces').flush({ content: [], totalElements: 0 });
    fixture.detectChanges();
    button(el, 'Recommencer la recherche').click();
    fixture.detectChanges();
    button(el, 'Acheter').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Rabat', 'Tanger'], categories: [], districts: [] });
    fixture.detectChanges();
    expect(text(el)).toContain('Dans quelle ville ?');
  });

  it('keeps answering about the open listing when the question names its kind of property', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await type(fixture, 'Quel est le prix de cet appartement ?');
    expect(text(el)).not.toContain('Vous cherchez à acheter ou à louer ?');
    expect(text(el)).toContain('Prix affiché sur la fiche : 1.45 M MAD.');
  });

  it('searches from typed words, without asking again for a city already given', async () => {
    const fixture = create(ATLAS, null);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await type(fixture, 'Je veux acheter à Tanger');
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Rabat', 'Tanger'], categories: [], districts: [] });
    fixture.detectChanges();
    expect(text(el)).not.toContain('Dans quelle ville');
    await type(fixture, 'pas trop cher');
    expect(text(el)).toContain('Je n’ai pas compris ce montant');
    await type(fixture, '1,5 million');
    await type(fixture, 'trois');
    // La recherche de l'assistant a sa route : le serveur la borne au domaine servi.
    const search = httpMock.expectOne(r => r.url === '/api/v1/portal/assistant/annonces');
    expect(search.request.params.get('city')).toBe('Tanger');
    expect(search.request.params.get('type')).toBe('SALE');
    expect([...search.request.params.keys()].map(k => search.request.params.get(k))).toContain('1500000');
    expect(search.request.params.get('rooms')).toBe('3');
    search.flush({ content: [], totalElements: 0 });
    fixture.detectChanges();
    // Rien à voir : pas de bouton qui mènerait à une liste vide.
    expect(button(el, 'Voir tous les résultats')).toBeUndefined();
    expect(button(el, 'Recommencer la recherche')).toBeDefined();
  });

  it('opens the online booking panel when the agency has free slots', () => {
    const fixture = create(ATLAS, LISTING, true);
    let asked = 0;
    fixture.componentInstance.visitRequested.subscribe(() => asked++);
    openPanel(fixture);
    button(fixture.nativeElement, 'Réserver une visite').click();
    fixture.detectChanges();
    expect(asked).toBe(1);
    // La fenêtre se ferme pour laisser la place au panneau de réservation.
    expect(fixture.nativeElement.querySelector('.pa-panel')).toBeNull();
  });

  it('hands over only with consent and a contact, with the conversation', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Le prix').click();
    button(el, 'Être recontacté(e)').click();
    fixture.detectChanges();
    // Rien n'est demandé au visiteur tant que le serveur n'a pas dit que l'annonceur le reçoit.
    expect(el.querySelector('#pa-name')).toBeNull();
    receives(fixture);
    expect(text(el)).toContain('sera transmise à Agence Océan');
    // Les champs d'un formulaire s'enregistrent après le premier rendu.
    await fixture.whenStable();

    const send = () => button(el, 'Transmettre ma demande');
    const name = el.querySelector<HTMLInputElement>('#pa-name')!;
    name.value = 'Karim E.'; name.dispatchEvent(new Event('input'));
    const phone = el.querySelector<HTMLInputElement>('#pa-phone')!;
    phone.value = '+212622334455'; phone.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
    expect(send().disabled).toBe(true);

    el.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(send().disabled).toBe(false);
    send().click();

    // Tapé pendant l'envoi : ce texte ne partirait pas, il reste dans la saisie.
    await type(fixture, 'Et le soir ?');
    expect(text(el)).not.toContain('votre message partira');
    expect(el.querySelector<HTMLTextAreaElement>('#pa-question')!.value).toBe('Et le soir ?');

    const req = httpMock.expectOne('/api/v1/portal/assistant/handoff');
    expect(req.request.body).toEqual(expect.objectContaining({
      annonceId: 42, name: 'Karim E.', phone: '+212622334455', email: null, consent: true, language: 'fr', criteria: null,
    }));
    // Le sujet de la question part, jamais la phrase de l'assistant : le serveur la réécrit.
    expect(req.request.body.steps).toEqual([{ kind: 'QUESTION', annonceId: 42, topic: 'PRICE', typed: false }]);
    expect(req.request.body.transcript).toBeUndefined();
    expect(JSON.stringify(req.request.body)).not.toContain('Prix affiché');
    req.flush({ status: 'RECEIVED', agency: 'Agence Océan' }, { status: 201, statusText: 'Created' });
    fixture.detectChanges();
    expect(text(el)).toContain('C’est transmis à Agence Océan');
  });

  /** Remplit le formulaire de contact déjà ouvert et renvoie le corps du passage de main. */
  async function handBody(fixture: ReturnType<typeof create>) {
    const el: HTMLElement = fixture.nativeElement;
    await fixture.whenStable();
    const name = el.querySelector<HTMLInputElement>('#pa-name')!;
    name.value = 'Karim E.'; name.dispatchEvent(new Event('input'));
    const phone = el.querySelector<HTMLInputElement>('#pa-phone')!;
    phone.value = '+212622334455'; phone.dispatchEvent(new Event('input'));
    el.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    button(el, 'Transmettre ma demande').click();
    const req = httpMock.expectOne('/api/v1/portal/assistant/handoff');
    const body = req.request.body;
    req.flush({ status: 'RECEIVED', agency: 'Agence Océan' }, { status: 201, statusText: 'Created' });
    return body;
  }

  it('sends what the visitor typed about the listing as typed text, not the search nor the answers', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    // Question comprise : le texte saisi, puis le sujet marqué comme tapé.
    await type(fixture, 'Quel est le prix ?');
    // Question sans réponse sur la fiche : elle part pour l'annonceur.
    await type(fixture, 'Le vendeur est-il pressé ?');
    // Une recherche n'est pas une question sur cette annonce.
    await type(fixture, 'Je cherche un appartement de 3 pièces');
    await type(fixture, 'acheter');
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Rabat'], categories: [], districts: [] });
    fixture.detectChanges();
    button(el, 'Annuler').click();
    fixture.detectChanges();
    // Demande de visite écrite, sans réservation en ligne : le formulaire s'ouvre.
    await type(fixture, 'Je voudrais visiter samedi');
    receives(fixture);
    await type(fixture, 'Plutôt le matin');

    const body = await handBody(fixture);
    expect(body.steps).toEqual([
      { kind: 'TEXT', annonceId: 42, text: 'Quel est le prix ?' },
      { kind: 'QUESTION', annonceId: 42, topic: 'PRICE', typed: true },
      { kind: 'TEXT', annonceId: 42, text: 'Le vendeur est-il pressé ?' },
      { kind: 'TEXT', annonceId: 42, text: 'Je voudrais visiter samedi' },
      { kind: 'TEXT', annonceId: 42, text: 'Plutôt le matin' },
    ]);
    expect(body.criteria).toEqual({ transaction: 'SALE', city: null, budgetMax: null, rooms: null });
  });

  it('sends nothing about another listing, and offers its questions again', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Le prix').click();
    await type(fixture, 'La villa a-t-elle une piscine ?');
    fixture.detectChanges();
    expect(button(el, 'Le prix')).toBeUndefined();

    // Le visiteur ouvre une autre annonce, d'un autre annonceur, dans la même fenêtre.
    fixture.componentRef.setInput('listing', { ...LISTING, id: '77', title: 'Studio Gauthier' });
    fixture.detectChanges();
    expect(button(el, 'Le prix')).toBeDefined();
    button(el, 'Surface et pièces').click();
    button(el, 'Réserver une visite').click();
    fixture.detectChanges();
    receives(fixture, true, 77);

    const body = await handBody(fixture);
    expect(body.annonceId).toBe(77);
    expect(body.steps).toEqual([
      { kind: 'QUESTION', annonceId: 77, topic: 'SURFACE', typed: false },
      { kind: 'QUESTION', annonceId: 77, topic: 'VISIT' },
    ]);
    expect(JSON.stringify(body)).not.toContain('piscine');
  });

  it('on an agency domain, speaks for the agency and searches only its listings', () => {
    const fixture = create({ enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'other123', agencyName: 'Immo Assist' });
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Assistant de Immo Assist');
    // L'annonce ouverte est d'une autre agence : pas de questions sur elle, pas de passage de main.
    expect(text(el)).toContain('Je réponds seulement sur les annonces de Immo Assist');
    expect(button(el, 'Le prix')).toBeUndefined();

    button(el, 'Chercher un bien').click();
    fixture.detectChanges();
    button(el, 'Louer').click();
    fixture.detectChanges();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Rabat'], categories: [], districts: [] });
    fixture.detectChanges();
    button(el, 'Rabat').click();
    fixture.detectChanges();
    button(el, 'Sans limite').click();
    fixture.detectChanges();
    button(el, 'Peu importe').click();
    // CA-AGT-013 : l'écran ne passe aucun filtre d'agence, c'est le serveur qui borne la recherche.
    const search = httpMock.expectOne(r => r.url === '/api/v1/portal/assistant/annonces');
    expect(search.request.params.has('agency')).toBe(false);
    expect(search.request.params.get('type')).toBe('RENT');
    expect(search.request.params.get('city')).toBe('Rabat');
    search.flush({ content: [], totalElements: 0 });
    fixture.detectChanges();
    expect(text(el)).toContain('Aucune annonce ne correspond');
    // Sur le domaine de l'agence, la recherche complète montrerait encore toutes les agences.
    expect(button(el, 'Voir tous les résultats')).toBeUndefined();
  });

  // EX-AGT-044 : dès qu'une annonce est choisie, « Être recontacté(e) » reste à portée à chaque étape.
  const CONTACT = 'Être recontacté(e)';
  const FACETS = { cities: ['Rabat', 'Tanger'], categories: [], districts: [] };

  it('keeps « Être recontacté(e) » within reach at every step of a search started from a listing (EX-AGT-044)', () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    const offered = () => { fixture.detectChanges(); return !!button(el, CONTACT); };
    expect(offered()).toBe(true);
    button(el, 'Chercher un autre bien').click();
    // Acheter ou louer.
    expect(offered()).toBe(true);
    // Ce n'est pas une réponse à la question posée : le bouton reste hors du groupe des choix.
    expect(button(el, CONTACT).closest('[role="group"]')).toBeNull();
    button(el, 'Acheter').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush(FACETS);
    // Ville.
    expect(offered()).toBe(true);
    button(el, 'Rabat').click();
    // Budget.
    expect(offered()).toBe(true);
    button(el, 'Sans limite').click();
    // Pièces.
    expect(offered()).toBe(true);
    button(el, 'Peu importe').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/assistant/annonces').flush({ content: [], totalElements: 0 });
    // Résultats.
    expect(offered()).toBe(true);

    // Le bouton ouvre le passage de main sur l'annonce de la page, pas sur un résultat.
    button(el, CONTACT).click();
    fixture.detectChanges();
    receives(fixture);
    expect(el.querySelector('#pa-name')).not.toBeNull();
    expect(text(el)).toContain('sera transmise à Agence Océan');
    // Formulaire ouvert : le bouton n'a plus lieu d'être.
    expect(button(el, CONTACT)).toBeUndefined();
  });

  it('hands over from the middle of a search with what the visitor already chose, and stops offering it once sent', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Chercher un autre bien').click();
    fixture.detectChanges();
    button(el, 'Louer').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush(FACETS);
    fixture.detectChanges();
    button(el, CONTACT).click();
    fixture.detectChanges();
    receives(fixture);
    const body = await handBody(fixture);
    expect(body.annonceId).toBe(42);
    expect(body.criteria).toEqual({ transaction: 'RENT', city: null, budgetMax: null, rooms: null });
    fixture.detectChanges();
    // Demande partie : la redemander créerait une seconde demande.
    expect(button(el, CONTACT)).toBeUndefined();
    expect(button(el, 'Autre chose')).toBeDefined();
  });

  it('understands a typed request to be called back in the middle of a search', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Chercher un autre bien').click();
    fixture.detectChanges();
    await type(fixture, 'Rappelez-moi plutôt');
    receives(fixture);
    expect(el.querySelector('#pa-name')).not.toBeNull();
    // Le dossier ne reçoit que les questions choisies et les textes saisis : la fenêtre ne promet pas « cette conversation ».
    expect(text(el)).toContain('Avec votre accord, je transmets à Agence Océan votre demande, avec vos questions et vos messages sur cette annonce.');
    expect(text(el)).toContain('Votre demande sera transmise à Agence Océan, avec vos questions et vos messages sur cette annonce.');
    expect(text(el)).not.toContain('cette conversation seront');
  });

  it('does not offer « Être recontacté(e) » while no listing is chosen', () => {
    const fixture = create(ATLAS, null);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    const offered = () => { fixture.detectChanges(); return !!button(el, CONTACT); };
    expect(offered()).toBe(false);
    button(el, 'Chercher un bien').click();
    expect(offered()).toBe(false);
    button(el, 'Acheter').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush(FACETS);
    expect(offered()).toBe(false);
    button(el, 'Rabat').click();
    expect(offered()).toBe(false);
    button(el, 'Sans limite').click();
    expect(offered()).toBe(false);
    button(el, 'Peu importe').click();
    httpMock.expectOne(r => r.url === '/api/v1/portal/assistant/annonces').flush({ content: [], totalElements: 0 });
    expect(offered()).toBe(false);
  });

  it('does not offer « Être recontacté(e) » on an agency domain for another agency\'s listing', () => {
    const fixture = create({ enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'other123', agencyName: 'Immo Assist' });
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Chercher un bien').click();
    fixture.detectChanges();
    expect(button(el, 'Acheter')).toBeDefined();
    expect(button(el, CONTACT)).toBeUndefined();
  });

  it('keeps the contact form of the listing within reach instead, when its agency does not receive through the assistant', () => {
    const fixture = create(ATLAS);
    const el: HTMLElement = fixture.nativeElement;
    let asked = 0;
    fixture.componentInstance.contactFormRequested.subscribe(() => asked++);
    openPanel(fixture);
    button(el, CONTACT).click();
    fixture.detectChanges();
    receives(fixture, false);
    button(el, 'Chercher un autre bien').click();
    fixture.detectChanges();
    // Pas de passage de main qui ramènerait au même refus : le formulaire de la fiche à la place.
    expect(button(el, CONTACT)).toBeUndefined();
    button(el, 'Ouvrir le formulaire de contact').click();
    fixture.detectChanges();
    expect(asked).toBe(1);
  });

  // EX-AGT-042 (CA-AGT-021) : la case d'accord nomme l'annonceur, et la fenêtre dit au serveur
  // quelle case elle a montrée.
  const consentBox = (el: HTMLElement) => text(el.querySelector('.at-consent-label') as HTMLElement).trim();
  const PRIVATE: Listing = {
    ...LISTING, agency: null, privateSeller: true,
    agent: { name: 'Particulier', agency: 'Annonce publiée par le propriétaire', initials: 'P' },
  };

  function openForm(fixture: ReturnType<typeof create>) {
    openPanel(fixture);
    button(fixture.nativeElement, CONTACT).click();
    fixture.detectChanges();
    receives(fixture);
  }

  function inArabic(fixture: ReturnType<typeof create>) {
    const i18n = TestBed.inject(PortalI18nService);
    i18n.lang.set('ar');
    i18n.active.set(true);
    fixture.detectChanges();
    return () => { i18n.lang.set('fr'); i18n.active.set(false); };
  }

  it('names the agency in the consent box, and tells the server which text it showed (CA-AGT-021)', async () => {
    const fixture = create(ATLAS);
    openForm(fixture);
    const el: HTMLElement = fixture.nativeElement;
    expect(consentBox(el)).toBe('J’accepte d’être recontacté(e) par Agence Océan au sujet de ma demande, par téléphone, WhatsApp ou e-mail.');
    const body = await handBody(fixture);
    expect(body.consent).toBe(true);
    expect(body.consentVersion).toBe('ASSISTANT_CONTACT_V1');
    expect(body.language).toBe('fr');
  });

  it('says « le particulier qui publie cette annonce » in the consent box of a private seller, never a name (CA-AGT-021)', () => {
    const fixture = create(ATLAS, PRIVATE);
    openForm(fixture);
    const el: HTMLElement = fixture.nativeElement;
    expect(consentBox(el)).toBe('J’accepte d’être recontacté(e) par le particulier qui publie cette annonce au sujet de ma demande, par téléphone, WhatsApp ou e-mail.');
    expect(consentBox(el)).not.toContain('Particulier');
  });

  it('says « l’agence qui publie cette annonce » when the agency has no public page to name', () => {
    const fixture = create(ATLAS, { ...LISTING, agency: null, agent: { name: 'Agence', agency: 'Agence', initials: 'A' } });
    openForm(fixture);
    expect(consentBox(fixture.nativeElement)).toBe('J’accepte d’être recontacté(e) par l’agence qui publie cette annonce au sujet de ma demande, par téléphone, WhatsApp ou e-mail.');
  });

  // Mot pour mot le texte que le serveur garde en preuve (`ConsentProof.ASSISTANT_CONTACT_AR`).
  it('writes the consent box in Arabic, the agency name left as it is', () => {
    const fixture = create(ATLAS);
    openForm(fixture);
    const french = inArabic(fixture);
    expect(consentBox(fixture.nativeElement)).toBe('أوافق على أن يتواصل معي Agence Océan بخصوص طلبي، عبر الهاتف أو واتساب أو البريد الإلكتروني.');
    french();
  });

  it('writes the consent box of a private seller in Arabic', () => {
    const fixture = create(ATLAS, PRIVATE);
    openForm(fixture);
    const french = inArabic(fixture);
    expect(consentBox(fixture.nativeElement)).toBe('أوافق على أن يتواصل معي الشخص الذي نشر هذا الإعلان بخصوص طلبي، عبر الهاتف أو واتساب أو البريد الإلكتروني.');
    french();
  });

  it('asks the visitor to reload the page when the server no longer keeps the consent text shown', async () => {
    const fixture = create(ATLAS);
    openForm(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await fixture.whenStable();
    const name = el.querySelector<HTMLInputElement>('#pa-name')!;
    name.value = 'Karim E.'; name.dispatchEvent(new Event('input'));
    const phone = el.querySelector<HTMLInputElement>('#pa-phone')!;
    phone.value = '+212622334455'; phone.dispatchEvent(new Event('input'));
    el.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    button(el, 'Transmettre ma demande').click();
    httpMock.expectOne('/api/v1/portal/assistant/handoff').flush(
      { detail: 'CONSENT_TEXT_OUTDATED: le texte d\'accord a changé. Rechargez la page, puis renvoyez votre demande.' },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]') as HTMLElement)).toContain('Le texte d’accord a changé. Rechargez la page, puis renvoyez votre demande.');
    // Rien n'est parti : les coordonnées restent dans le formulaire.
    expect(el.querySelector<HTMLInputElement>('#pa-name')!.value).toBe('Karim E.');
  });

  it('counts the conversation once per visit, at the first opening', () => {
    const fixture = create(ATLAS);
    button(fixture.nativeElement, 'Une question ? L’assistant répond').click();
    const opening = httpMock.expectOne(OPENING);
    expect(opening.request.method).toBe('POST');
    expect(opening.request.body).toBeNull();
    opening.flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();

    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('button[aria-label="Fermer l’assistant"]')!.click();
    fixture.detectChanges();
    button(fixture.nativeElement, 'Une question ? L’assistant répond').click();
    fixture.detectChanges();
    httpMock.expectNone(OPENING);
    expect(fixture.nativeElement.querySelector('#pa-question')).not.toBeNull();
  });

  it('stops offering the window once the server refuses the conversation (CA-AGT-019)', () => {
    const fixture = create(ATLAS);
    const el: HTMLElement = fixture.nativeElement;
    let asked = 0;
    fixture.componentInstance.contactFormRequested.subscribe(() => asked++);
    button(el, 'Une question ? L’assistant répond').click();
    httpMock.expectOne(OPENING).flush(
      { detail: 'ASSISTANT_DAILY_CAP: le nombre de conversations du jour est atteint.' },
      { status: 429, statusText: 'Too Many Requests' },
    );
    fixture.detectChanges();

    expect(text(el)).toContain('L’assistant n’est plus disponible aujourd’hui');
    expect(text(el)).not.toContain('pas une personne');
    // Plus de saisie ni de choix : il reste le formulaire de contact de la fiche.
    expect(el.querySelector('#pa-question')).toBeNull();
    expect(button(el, 'Le prix')).toBeUndefined();
    button(el, 'Ouvrir le formulaire de contact').click();
    fixture.detectChanges();
    expect(asked).toBe(1);
    expect(el.querySelector('.pa-panel')).toBeNull();
    expect(button(el, 'Une question ? L’assistant répond')).toBeUndefined();
  });

  it('keeps the window open when the opening could not be counted', () => {
    const fixture = create(ATLAS);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Une question ? L’assistant répond').click();
    httpMock.expectOne(OPENING).flush(null, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    expect(text(el)).toContain('pas une personne');
    expect(el.querySelector('#pa-question')).not.toBeNull();
  });

  it('sends the visitor to the contact form of the listing when its agency switched the assistant off (CA-AGT-018)', () => {
    const fixture = create(ATLAS);
    const el: HTMLElement = fixture.nativeElement;
    let asked = 0;
    fixture.componentInstance.contactFormRequested.subscribe(() => asked++);
    openPanel(fixture);
    button(el, 'Être recontacté(e)').click();
    fixture.detectChanges();
    receives(fixture, false);

    expect(text(el)).toContain('Pour cette annonce, utilisez le formulaire de contact de la fiche.');
    // Aucune coordonnée n'est demandée, rien n'est promis à l'annonceur.
    expect(el.querySelector('#pa-name')).toBeNull();
    expect(text(el)).not.toContain('je transmets votre demande');
    // La fiche reste lisible : l'assistant répond encore sur elle.
    expect(button(el, 'Le prix')).toBeDefined();
    // Le menu ne repropose pas un passage de main qui ramènerait à la même phrase.
    expect(button(el, 'Être recontacté(e)')).toBeUndefined();

    button(el, 'Ouvrir le formulaire de contact').click();
    fixture.detectChanges();
    expect(asked).toBe(1);
    expect(el.querySelector('.pa-panel')).toBeNull();
    httpMock.expectNone('/api/v1/portal/assistant/handoff');
  });

  it('sends the visitor to the contact form when the agency switches off during the conversation', async () => {
    const fixture = create(ATLAS);
    const el: HTMLElement = fixture.nativeElement;
    openPanel(fixture);
    button(el, 'Être recontacté(e)').click();
    fixture.detectChanges();
    receives(fixture);
    await fixture.whenStable();
    const name = el.querySelector<HTMLInputElement>('#pa-name')!;
    name.value = 'Karim E.'; name.dispatchEvent(new Event('input'));
    const phone = el.querySelector<HTMLInputElement>('#pa-phone')!;
    phone.value = '+212622334455'; phone.dispatchEvent(new Event('input'));
    el.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    button(el, 'Transmettre ma demande').click();
    httpMock.expectOne('/api/v1/portal/assistant/handoff').flush(
      { detail: 'ASSISTANT_OFF: l\'assistant ne transmet pas de visiteur à cette agence. Utilisez le formulaire de contact de la fiche.' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();

    expect(text(el)).toContain('Pour cette annonce, utilisez le formulaire de contact de la fiche.');
    expect(text(el)).not.toContain('C’est transmis');
    expect(el.querySelector('#pa-name')).toBeNull();
    expect(button(el, 'Ouvrir le formulaire de contact')).toBeDefined();
  });

  // EX-AGT-046 et CA-AGT-023 : le badge « Vérifié Atlas » n'est cité que si l'annonce le porte.
  // L'annonce le porte quand Atlas a vérifié l'agence qui la publie ; jamais pour un particulier.
  const BADGE = 'Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l’annonceur.';
  const UNVERIFIED: Listing = { ...LISTING, agency: { ...LISTING.agency!, verified: false } };

  it.each([
    ['its agency is not verified', UNVERIFIED],
    ['a private seller publishes it', PRIVATE],
    // `verified` de la fiche et « Bien vérifié » sont d'autres mentions : aucune n'est le badge.
    ['only the listing and the property are marked verified', { ...UNVERIFIED, verified: true, propertyVerified: true }],
  ])('never says « Vérifié Atlas » on a listing without the badge: %s (CA-AGT-023)', (_, listing) => {
    const fixture = create(ATLAS, listing);
    openPanel(fixture);
    expect(text(fixture.nativeElement)).toContain('Je réponds d’après la fiche de cette annonce');
    expect(text(fixture.nativeElement)).not.toContain('Vérifié Atlas');
  });

  it('says once that the listing carries the badge, right after the greeting, when Atlas verified its agency', () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const said = Array.from(fixture.nativeElement.querySelectorAll('.pa-bubble') as NodeListOf<HTMLElement>).map(b => b.textContent!.trim());
    expect(said).toHaveLength(2);
    expect(said[0]).toContain('Bonjour, je suis l’assistant automatique d’Atlas');
    expect(said[1]).toBe(BADGE);
  });

  it.each([
    ['no listing is open', ATLAS, null],
    ['the listing is another agency\'s, on an agency domain', { enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'other123', agencyName: 'Immo Assist' } as PortalAssistantConfig, LISTING],
  ])('neither speaks of the badge nor offers to report when %s', (_, config, listing) => {
    const fixture = create(config, listing);
    openPanel(fixture);
    expect(text(fixture.nativeElement)).not.toContain('Vérifié Atlas');
    expect(button(fixture.nativeElement, 'Signaler cette annonce')).toBeUndefined();
  });

  it('marks « Vérifié Atlas » in the results only on the listings that carry the badge', () => {
    const fixture = create(ATLAS, null);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Chercher un bien').click();
    fixture.detectChanges();
    button(el, 'Acheter').click();
    fixture.detectChanges();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush(FACETS);
    fixture.detectChanges();
    button(el, 'Toutes les villes').click();
    fixture.detectChanges();
    button(el, 'Sans limite').click();
    fixture.detectChanges();
    button(el, 'Peu importe').click();
    const agency = (verified: boolean) => ({ key: 'k', path: '/agences/x', name: 'Agence Océan', verified, logoUrl: null, location: null, city: 'Rabat', phone: null, email: null, website: null });
    httpMock.expectOne(r => r.url === '/api/v1/portal/assistant/annonces').flush({
      content: [
        { id: 1, title: 'Avec badge', type: 'SALE', price: 900000, city: 'Rabat', agencyName: 'Agence Océan', agency: agency(true) },
        { id: 2, title: 'Sans badge', type: 'SALE', price: 800000, city: 'Rabat', agencyName: 'Agence Océan', agency: agency(false) },
        { id: 3, title: 'Particulier', type: 'SALE', price: 700000, city: 'Rabat', publisherKind: 'OWNER', agency: agency(true) },
      ],
      totalElements: 3,
    });
    fixture.detectChanges();
    const results = Array.from(el.querySelectorAll('.pa-links li') as NodeListOf<HTMLElement>).map(li => text(li));
    expect(results).toHaveLength(3);
    expect(results[0]).toContain('Vérifié Atlas');
    expect(results[1]).not.toContain('Vérifié Atlas');
    expect(results[2]).not.toContain('Vérifié Atlas');
  });

  // EX-AGT-046, EX-AGT-114 (CA-AGT-023) : « Signaler cette annonce » part par la route de
  // signalement du portail, avec son origine ; rien de la conversation ne l'accompagne.
  const REPORT = 'Signaler cette annonce';
  const REPORTS = '/api/v1/portal/annonces/42/reports';

  async function chooseReason(fixture: ReturnType<typeof create>, reason: string) {
    await fixture.whenStable();
    const select = fixture.nativeElement.querySelector('#pa-reason') as HTMLSelectElement;
    select.value = reason;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('reports the listing from the conversation, with its origin and nothing else (CA-AGT-023)', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Le prix').click();
    fixture.detectChanges();
    button(el, REPORT).click();
    fixture.detectChanges();
    // Rien ne part tant qu'un motif n'est pas choisi.
    expect(button(el, 'Envoyer le signalement').disabled).toBe(true);
    const reasons = Array.from(el.querySelectorAll('#pa-reason option') as NodeListOf<HTMLOptionElement>).map(o => o.value);
    // Les motifs sont ceux de la fiche : la file du modérateur n'en connaît pas d'autres.
    expect(reasons).toEqual(['', 'REPORT_FRAUD', 'REPORT_INCORRECT_INFO', 'REPORT_DUPLICATE', 'REPORT_SPAM', 'REPORT_OTHER']);
    await chooseReason(fixture, 'REPORT_FRAUD');
    button(el, 'Envoyer le signalement').click();

    const sent = httpMock.expectOne(REPORTS);
    expect(sent.request.method).toBe('POST');
    expect(sent.request.body).toEqual({ reasonCode: 'REPORT_FRAUD', origin: 'ASSISTANT' });
    sent.flush({ status: 'RECEIVED' }, { status: 201, statusText: 'Created' });
    fixture.detectChanges();

    expect(text(el)).toContain('Signalement envoyé à l’équipe de modération d’Atlas. Merci.');
    expect(el.querySelector('#pa-reason')).toBeNull();
    // Déjà signalée : le choix n'est plus proposé pour cette annonce, le reste du menu demeure.
    expect(button(el, REPORT)).toBeUndefined();
    expect(button(el, CONTACT)).toBeDefined();
  });

  it('tells nothing of the report to the advertiser when the visitor then asks to be called back', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    await type(fixture, 'Je veux signaler cette annonce');
    expect(el.querySelector('#pa-reason')).not.toBeNull();
    await chooseReason(fixture, 'REPORT_OTHER');
    button(el, 'Envoyer le signalement').click();
    httpMock.expectOne(REPORTS).flush({ status: 'RECEIVED' }, { status: 201, statusText: 'Created' });
    fixture.detectChanges();
    button(el, CONTACT).click();
    fixture.detectChanges();
    receives(fixture);
    const body = await handBody(fixture);
    expect(JSON.stringify(body.steps)).not.toContain('signaler');
    expect(body.steps).toEqual([]);
  });

  it('keeps the report form and says so when the report could not be sent', async () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    button(el, REPORT).click();
    fixture.detectChanges();
    await chooseReason(fixture, 'REPORT_SPAM');
    button(el, 'Envoyer le signalement').click();
    httpMock.expectOne(REPORTS).flush(null, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]') as HTMLElement)).toContain('Le signalement n’a pas pu être envoyé. Réessayez dans un instant.');
    expect(text(el)).not.toContain('Signalement envoyé');
    expect(el.querySelector('#pa-reason')).not.toBeNull();
    // Le visiteur peut renoncer : le menu de l'annonce revient, avec le choix de signaler.
    button(el, 'Annuler').click();
    fixture.detectChanges();
    expect(button(el, REPORT)).toBeDefined();
  });

  it('reminds the visitor to pay nothing before the visit, above the handoff form (EX-AGT-046)', () => {
    const fixture = create(ATLAS);
    openPanel(fixture);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).not.toContain('Ne payez rien');
    button(el, CONTACT).click();
    fixture.detectChanges();
    receives(fixture);
    const form = el.querySelector('.pa-form') as HTMLElement;
    const reminder = form.querySelector('strong') as HTMLElement;
    expect(reminder.textContent!.trim()).toBe('Ne payez rien avant d’avoir visité le bien.');
    // Avant les champs : le visiteur le lit avant de donner ses coordonnées.
    expect(reminder.compareDocumentPosition(form.querySelector('#pa-name')!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('says the badge, the report and the reminder in Arabic', () => {
    const fixture = create(ATLAS);
    const french = inArabic(fixture);
    const el: HTMLElement = fixture.nativeElement;
    el.querySelector<HTMLButtonElement>('.pa-launcher')!.click();
    httpMock.match(OPENING).forEach(r => r.flush(null, { status: 204, statusText: 'No Content' }));
    fixture.detectChanges();
    expect(text(el)).toContain('يحمل هذا الإعلان شارة «موثّق من Atlas»: تحققت Atlas من المعلن.');
    button(el, 'الإبلاغ عن هذا الإعلان').click();
    fixture.detectChanges();
    expect(text(el)).toContain('لأي سبب تبلّغ عن هذا الإعلان؟');
    expect(text(el)).not.toContain('Signal');
    button(el, 'إلغاء').click();
    fixture.detectChanges();
    el.querySelectorAll<HTMLButtonElement>('.pa-chip.pa-main')[1].click();
    fixture.detectChanges();
    receives(fixture);
    expect(text(el.querySelector('.pa-form strong') as HTMLElement)).toBe('لا تدفع أي مبلغ قبل زيارة العقار.');
    french();
  });
  // EX-AGT-047 : l'agence règle les langues de l'assistant sur son domaine.
  const OCEAN: PortalAssistantConfig = { enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'k3m9p2qa', agencyName: 'Agence Océan' };
  const ARABIC = /[\u0600-\u06FF]/;

  it('speaks French on the domain of an agency that removed Arabic, even on a portal read in Arabic (EX-AGT-047)', async () => {
    const i18n = TestBed.inject(PortalI18nService);
    i18n.lang.set('ar');
    i18n.active.set(true);
    try {
      const fixture = create({ ...OCEAN, languages: ['fr'] });
      const el: HTMLElement = fixture.nativeElement;
      // La fenêtre se lit de gauche à droite, dans une page qui se lit de droite à gauche.
      expect(el.getAttribute('lang')).toBe('fr');
      expect(el.getAttribute('dir')).toBe('ltr');
      openPanel(fixture);
      expect(text(el)).toContain('Bonjour, je suis l’assistant automatique de Agence Océan');
      button(el, 'Le prix').click();
      fixture.detectChanges();
      expect(text(el)).toContain('1.45 M MAD');
      button(el, CONTACT).click();
      fixture.detectChanges();
      receives(fixture);
      expect(text(el)).not.toMatch(ARABIC);
      // La preuve d'accord garde la langue que le visiteur a lue.
      expect((await handBody(fixture)).language).toBe('fr');
    } finally {
      i18n.lang.set('fr');
      i18n.active.set(false);
    }
  });

  it.each([
    ['the agency offers Arabic', { ...OCEAN, languages: ['fr', 'ar'] }],
    ['the common portal', { ...ATLAS, languages: ['fr', 'ar'] }],
    ['a server that does not say its languages', OCEAN],
  ] as [string, PortalAssistantConfig][])('speaks Arabic on a portal read in Arabic: %s', async (_case, config) => {
    const i18n = TestBed.inject(PortalI18nService);
    i18n.lang.set('ar');
    i18n.active.set(true);
    try {
      const fixture = create(config);
      const el: HTMLElement = fixture.nativeElement;
      expect(el.getAttribute('lang')).toBeNull();
      expect(el.getAttribute('dir')).toBeNull();
      button(el, 'سؤال؟ المساعد يجيب').click();
      httpMock.match(OPENING).forEach(r => r.flush(null, { status: 204, statusText: 'No Content' }));
      fixture.detectChanges();
      const log = text(el.querySelector('.pa-log') as HTMLElement);
      expect(log).toMatch(ARABIC);
      expect(log).not.toContain('Bonjour');
    } finally {
      i18n.lang.set('fr');
      i18n.active.set(false);
    }
  });
});

/** Essai depuis l'écran Agents IA de l'espace Pro (SF-33, UC-AGT2) : la même fenêtre, sans rien envoyer. */
describe('PortalAssistantComponent en essai', () => {
  let httpMock: HttpTestingController;
  const handoff = vi.fn();
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
  const button = (el: HTMLElement, label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find(b => b.textContent!.trim() === label)!;
  const trial = (mode: 'ATLAS' | 'AGENCY' = 'AGENCY'): AssistantTrial => ({ mode, agencyKey: 'k3m9p2qa', agencyName: 'Agence Océan', handoff });
  /** Ce que rend `GET /api/v1/portal/annonces/{id}`. */
  const served = (id: number, agencyKey: string) => ({
    id, title: 'Appartement Maârif', type: 'SALE', price: 1450000, city: 'Casablanca', surface: 110, rooms: 4, agencyName: 'Agence Océan',
    agency: { key: agencyKey, path: '/agences/x', name: 'Agence Océan', verified: true, logoUrl: null, location: null, city: 'Casablanca', phone: null, email: null, website: null },
  });

  function create(t: AssistantTrial) {
    const fixture = TestBed.createComponent(PortalAssistantComponent);
    fixture.componentRef.setInput('listing', null);
    fixture.componentRef.setInput('trial', t);
    fixture.detectChanges();
    // La configuration du portail est lue comme partout, mais l'essai ne s'en sert pas : même éteint, il converse.
    httpMock.expectOne('/api/v1/portal/assistant/config').flush({ enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null });
    fixture.detectChanges();
    return fixture;
  }

  /** Cherche sans critère de ville ni de budget, puis ouvre la première annonce trouvée dans la fenêtre. */
  function findAndOpen(fixture: ReturnType<typeof create>, agencyKey: string, booking = false) {
    const el: HTMLElement = fixture.nativeElement;
    button(el, text(el).includes('Chercher un bien') ? 'Chercher un bien' : 'ابحث عن عقار').click();
    fixture.detectChanges();
    el.querySelectorAll<HTMLButtonElement>('.pa-chips button')[0].click();
    fixture.detectChanges();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Casablanca'], categories: [], districts: [] });
    fixture.detectChanges();
    (button(el, 'Casablanca') ?? el.querySelectorAll<HTMLButtonElement>('.pa-chips button')[0]).click();
    fixture.detectChanges();
    const last = () => { const all = el.querySelectorAll<HTMLButtonElement>('.pa-chips button'); return all[all.length - 1]; };
    last().click();
    fixture.detectChanges();
    last().click();
    const search = httpMock.expectOne(r => r.url === '/api/v1/portal/annonces');
    search.flush({ content: [served(42, agencyKey)], totalElements: 1 });
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('.pa-log button')!.click();
    httpMock.expectOne('/api/v1/portal/annonces/42').flush(served(42, agencyKey));
    httpMock.expectOne('/api/v1/portal/annonces/42/visit-slots').flush({ enabled: booking, slotMinutes: 30, days: [] });
    fixture.detectChanges();
    return search;
  }

  beforeEach(() => {
    localStorage.removeItem('portal_lang');
    handoff.mockReset();
    handoff.mockReturnValue(of('Demande transmise par l’assistant du portail.'));
    TestBed.configureTestingModule({
      imports: [PortalAssistantComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('est posée dans la page, déjà ouverte, sans bouton pour la fermer', () => {
    const fixture = create(trial());
    const el: HTMLElement = fixture.nativeElement;
    expect(el.classList.contains('pa-embedded')).toBe(true);
    expect(el.querySelector('.pa-panel')!.getAttribute('role')).toBe('region');
    expect(text(el)).toContain('assistant automatique de Agence Océan, pas une personne');
    expect(button(el, 'Une question ? L’assistant répond')).toBeUndefined();
    expect(el.querySelector('.pa-close')).toBeNull();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    fixture.detectChanges();
    expect(el.querySelector('.pa-panel')).not.toBeNull();
  });

  it('ne cherche que dans les annonces de l’agence en mode domaine (CA-AGT-063)', () => {
    const own = create(trial('AGENCY'));
    expect(findAndOpen(own, 'k3m9p2qa').request.params.get('agency')).toBe('k3m9p2qa');
  });

  it('cherche dans toutes les annonces en mode portail commun (CA-AGT-063)', () => {
    const common = create(trial('ATLAS'));
    expect(text(common.nativeElement)).toContain('assistant automatique d’Atlas, pas une personne');
    expect(findAndOpen(common, 'k3m9p2qa').request.params.has('agency')).toBe(false);
  });

  it('ouvre l’annonce trouvée dans la fenêtre, sans changer de page', () => {
    const fixture = create(trial());
    const el: HTMLElement = fixture.nativeElement;
    findAndOpen(fixture, 'k3m9p2qa');
    expect(text(el)).toContain('Essai sur l’annonce : Appartement Maârif');
    expect(text(el)).toContain('Je réponds d’après la fiche de cette annonce');
    expect(button(el, 'Le prix')).toBeDefined();
    expect(button(el, 'Voir tous les résultats')).toBeUndefined();
  });

  it('essaie le passage de main sans envoyer ni nom, ni téléphone, ni e-mail, et montre le texte du dossier (CA-AGT-008)', async () => {
    const fixture = create(trial());
    const el: HTMLElement = fixture.nativeElement;
    findAndOpen(fixture, 'k3m9p2qa');
    button(el, 'Le prix').click();
    button(el, 'Être recontacté(e)').click();
    fixture.detectChanges();
    expect(text(el)).toContain('Essai : vos coordonnées ne quittent pas cette page');
    await fixture.whenStable();
    const name = el.querySelector<HTMLInputElement>('#pa-name')!;
    name.value = 'Karim E.'; name.dispatchEvent(new Event('input'));
    const phone = el.querySelector<HTMLInputElement>('#pa-phone')!;
    phone.value = '+212622334455'; phone.dispatchEvent(new Event('input'));
    el.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    button(el, 'Transmettre ma demande').click();
    fixture.detectChanges();

    // Aucun appel au passage de main du portail : `httpMock.verify()` le confirme après le test.
    httpMock.expectNone('/api/v1/portal/assistant/handoff');
    expect(handoff).toHaveBeenCalledTimes(1);
    const body = handoff.mock.calls[0][0];
    expect(Object.keys(body).sort()).toEqual(['annonceId', 'criteria', 'steps']);
    expect(body.annonceId).toBe(42);
    expect(body.steps).toEqual([{ kind: 'QUESTION', annonceId: 42, topic: 'PRICE', typed: false }]);
    expect(JSON.stringify(body)).not.toContain('Karim');
    expect(JSON.stringify(body)).not.toContain('622334455');
    expect(text(el)).toContain('Essai : aucun dossier n’a été créé. Voici ce que Agence Océan lirait dans le dossier :');
    expect(text(el)).toContain('Demande transmise par l’assistant du portail.');
    expect(text(el)).not.toContain('C’est transmis à');
    expect(button(el, 'Fermer')).toBeUndefined();
  });

  it('n’essaie pas le passage de main sur l’annonce d’une autre agence', () => {
    const fixture = create(trial('ATLAS'));
    const el: HTMLElement = fixture.nativeElement;
    findAndOpen(fixture, 'other123');
    button(el, 'Être recontacté(e)').click();
    fixture.detectChanges();
    expect(text(el)).toContain('Essai : le passage de main s’essaie sur une annonce de votre agence.');
    expect(el.querySelector('#pa-name')).toBeNull();
    expect(handoff).not.toHaveBeenCalled();
  });

  it('dit que la réservation s’ouvrirait, sans l’ouvrir', () => {
    const fixture = create(trial());
    const el: HTMLElement = fixture.nativeElement;
    let asked = 0;
    fixture.componentInstance.visitRequested.subscribe(() => asked++);
    findAndOpen(fixture, 'k3m9p2qa', true);
    button(el, 'Réserver une visite').click();
    fixture.detectChanges();
    expect(asked).toBe(0);
    expect(text(el)).toContain('Essai : la réservation en ligne s’ouvrirait ici. Aucune visite n’est réservée.');
    expect(el.querySelector('.pa-panel')).not.toBeNull();
  });

  it('n’envoie aucun signalement en essai, et le dit', async () => {
    const fixture = create(trial());
    findAndOpen(fixture, 'k3m9p2qa');
    const el: HTMLElement = fixture.nativeElement;
    // L'annonce trouvée est celle d'une agence vérifiée : l'essai cite le badge comme le portail.
    expect(text(el)).toContain('Cette annonce porte le badge « Vérifié Atlas »');
    button(el, 'Signaler cette annonce').click();
    fixture.detectChanges();
    await fixture.whenStable();
    const select = el.querySelector('#pa-reason') as HTMLSelectElement;
    select.value = 'REPORT_FRAUD';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    button(el, 'Envoyer le signalement').click();
    fixture.detectChanges();
    // `afterEach` vérifie qu'aucune requête n'est partie.
    httpMock.expectNone('/api/v1/portal/annonces/42/reports');
    expect(text(el)).toContain('Essai : aucun signalement n’a été envoyé.');
    expect(text(el)).not.toContain('Signalement envoyé');
  });

  it('répond en arabe quand l’essai est en arabe (CA-AGT-063)', () => {
    const i18n = TestBed.inject(PortalI18nService);
    i18n.lang.set('ar');
    i18n.active.set(true);
    const fixture = create(trial());
    const el: HTMLElement = fixture.nativeElement;
    const log = text(el.querySelector('.pa-log') as HTMLElement);
    expect(log).toMatch(/[\u0600-\u06FF]/);
    expect(log).not.toContain('Bonjour');
    expect(log).toContain('Agence Océan');
    i18n.lang.set('fr');
    i18n.active.set(false);
  });
});

describe('assistant answers', () => {
  const i18n = { t: (s: string, p?: Record<string, unknown>) => s.replace(/\{(\w+)\}/g, (_, k) => String(p?.[k] ?? '')), num: (n: number) => String(n) };
  const price = (p: number) => `${p} MAD`;

  it('says when the listing does not tell', () => {
    const bare = { ...LISTING, price: 0, surface: 0, pieces: null, district: null, city: '', facts: [], features: [] };
    expect(factAnswer('prix', bare, i18n, price)).toBe('La fiche n’indique pas de prix.');
    expect(factAnswer('surface', bare, i18n, price)).toBe('La fiche n’indique ni la surface ni le nombre de pièces.');
    expect(factAnswer('quartier', bare, i18n, price)).toBe('La fiche n’indique pas le quartier. L’adresse exacte est donnée par l’annonceur.');
    expect(factAnswer('autres', bare, i18n, price)).toBe('La fiche ne donne pas d’autres informations.');
  });

  it('never repeats the published address', () => {
    for (const topic of ['prix', 'surface', 'quartier', 'equipements', 'autres', 'negociation', 'adresse'] as const) {
      expect(factAnswer(topic, LISTING, i18n, price)).not.toContain('Ibnou Mounir');
    }
  });

  it('keeps the last 40 steps of the chosen listing, 600 characters per typed text', () => {
    const steps = [
      { kind: 'TEXT' as const, annonceId: 7, text: 'autre annonce' },
      { kind: 'TEXT' as const, annonceId: 42, text: '   ' },
      ...Array.from({ length: 45 }, (_, i) => ({ kind: 'TEXT' as const, annonceId: 42, text: `${i} ${'a'.repeat(700)}` })),
      { kind: 'QUESTION' as const, annonceId: 42, topic: 'PRICE' as const },
    ];
    const kept = stepsOf(steps, 42);
    expect(kept.length).toBe(40);
    expect(kept[0].text!.startsWith('6 ')).toBe(true);
    expect(kept.every(s => s.annonceId === 42 && (s.text ?? '').length <= 600)).toBe(true);
    expect(kept[39]).toEqual({ kind: 'QUESTION', annonceId: 42, topic: 'PRICE' });
  });
});

describe('assistant understanding', () => {
  it('reads topics, French and Arabic', () => {
    expect(topicsOf('Le prix est-il négociable ?')).toEqual(['negociation']);
    expect(topicsOf('Y a-t-il un parking ?')).toEqual(['equipements']);
    expect(topicsOf('ما هو الثمن؟')).toEqual(['prix']);
    expect(topicsOf('Bonjour')).toEqual([]);
  });

  it('reads a wish to report the listing, French and Arabic, never a plain question', () => {
    expect(['Je veux signaler cette annonce', 'C’est une arnaque', 'annonce frauduleuse', 'أريد الإبلاغ عن هذا الإعلان', 'هذا احتيال'].map(wantsReport))
      .toEqual([true, true, true, true, true]);
    expect(['Quel est le prix ?', 'Où se trouve la signalétique ?', 'ما هو الثمن؟'].map(wantsReport)).toEqual([false, false, false]);
  });

  it('reads the same kinds of property in Arabic as in French, never inside another word (EX-AGT-047)', () => {
    const named = ['شقة في طنجة', 'فيلا', 'منازل', 'ستوديو', 'أرض للبيع', 'بقعة أرضية', 'الأراضي', 'مكتب', 'محل تجاري', 'محلات', 'دوبلكس'];
    expect(named.map(namesProperty)).toEqual(named.map(() => true));
    // « طابق أرضي » est un rez-de-chaussée, « مكتبة » une bibliothèque, « محلي » veut dire local au sens de « du pays ».
    const other = ['طابق أرضي', 'قرب المكتبة', 'منتوج محلي', 'ما هو الثمن؟'];
    expect(other.map(namesProperty)).toEqual(other.map(() => false));
    expect(['appartement à Tanger', 'un terrain', 'des bureaux'].map(namesProperty)).toEqual([true, true, true]);
  });

  it('reads the kind of search, never when both are said', () => {
    expect(transactionOf('je veux louer')).toBe('location');
    expect(transactionOf('شراء شقة')).toBe('vente');
    expect(transactionOf('شقة للبيع')).toBe('vente');
    expect(transactionOf('شقة للكراء')).toBe('location');
    expect(transactionOf('acheter ou louer')).toBeNull();
  });

  it('finds a city without accents or in Arabic, never inside another word', () => {
    const ar = (c: string) => ({ Tanger: 'طنجة' })[c] ?? c;
    expect(cityOf('plutot a fes', ['Tanger', 'Fès'], ar)).toBe('Fès');
    expect(cityOf('في طنجة', ['Tanger'], ar)).toBe('Tanger');
    expect(cityOf('Salem', ['Salé', 'Sale'], ar)).toBeNull();
  });

  it('reads amounts in dirhams and refuses the unlikely ones', () => {
    expect(budgetOf('1 500 000 dh', 'vente')).toBe(1500000);
    expect(budgetOf('1.200.000 MAD', 'vente')).toBe(1200000);
    expect(budgetOf('1,5 M', 'vente')).toBe(1500000);
    expect(budgetOf('800k', 'vente')).toBe(800000);
    expect(budgetOf('8 mille', 'location')).toBe(8000);
    expect(budgetOf('150 millions', 'vente')).toBeNull();
    expect(budgetOf('3', 'vente')).toBeNull();
    expect(budgetOf('cher', 'vente')).toBeNull();
  });

  it('reads a number of rooms', () => {
    expect(roomsOf('3 pièces')).toBe(3);
    expect(roomsOf('deux')).toBe(2);
    expect(roomsOf('beaucoup')).toBeNull();
  });
});
