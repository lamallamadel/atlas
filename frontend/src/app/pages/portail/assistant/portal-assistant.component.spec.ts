import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { PortalAssistantComponent } from './portal-assistant.component';
import { Listing } from '../../../services/portail.service';
import { PortalAssistantConfig } from '../../../services/portal-assistant.service';
import { factAnswer, transcriptOf } from './assistant-answers';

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

  function openPanel(fixture: ReturnType<typeof create>) {
    button(fixture.nativeElement, 'Une question ? L’assistant répond').click();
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

  it('shows nothing while the server keeps the assistant off', () => {
    const fixture = create({ enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null });
    expect(fixture.nativeElement.querySelector('button')).toBeNull();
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
    expect(text(el)).toContain('seront transmises à Agence Océan');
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

    const req = httpMock.expectOne('/api/v1/portal/assistant/handoff');
    expect(req.request.body).toEqual(expect.objectContaining({
      annonceId: 42, name: 'Karim E.', phone: '+212622334455', email: null, consent: true, language: 'fr', criteria: null,
    }));
    expect(req.request.body.transcript).toEqual(expect.arrayContaining([
      { from: 'VISITOR', text: 'Le prix' },
      { from: 'ASSISTANT', text: 'Prix affiché sur la fiche : 1.45 M MAD.' },
    ]));
    req.flush({ status: 'RECEIVED', agency: 'Agence Océan' }, { status: 201, statusText: 'Created' });
    fixture.detectChanges();
    expect(text(el)).toContain('C’est transmis à Agence Océan');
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
    const search = httpMock.expectOne(r => r.url === '/api/v1/portal/annonces');
    expect(search.request.params.get('agency')).toBe('other123');
    expect(search.request.params.get('type')).toBe('RENT');
    expect(search.request.params.get('city')).toBe('Rabat');
    search.flush({ content: [], totalElements: 0 });
    fixture.detectChanges();
    expect(text(el)).toContain('Aucune annonce ne correspond');
    // Sur le domaine de l'agence, la recherche complète montrerait encore toutes les agences.
    expect(button(el, 'Voir tous les résultats')).toBeUndefined();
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

  it('keeps the last 40 lines of 600 characters', () => {
    const lines = Array.from({ length: 45 }, (_, i) => ({ from: 'VISITOR' as const, text: `${i} ${'a'.repeat(700)}` }));
    const t = transcriptOf(lines);
    expect(t.length).toBe(40);
    expect(t[0].text.startsWith('5 ')).toBe(true);
    expect(t.every(l => l.text.length <= 600)).toBe(true);
  });
});
