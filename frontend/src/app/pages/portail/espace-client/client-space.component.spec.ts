import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { ClientSpaceComponent } from './client-space.component';
import { ClientSpace } from '../../../services/client-space-api.service';

const SPACE: ClientSpace = {
  firstName: 'Salma',
  agency: { name: 'Agence Iberia', logoUrl: null, phone: '+212539000000', email: 'contact@iberia.ma', website: null, pageUrl: '/agences/agence-iberia-k3m9' },
  agent: { name: 'Youssef Alami', phone: '+212661223344', email: 'youssef@iberia.ma' },
  progress: {
    kind: "Projet d'achat", headline: 'Une visite est prévue', stage: 'OPEN',
    steps: [
      { label: 'Demande reçue', state: 'DONE' }, { label: 'Projet précisé', state: 'DONE' },
      { label: 'Visites', state: 'CURRENT' }, { label: 'Signature', state: 'TODO' },
    ],
  },
  listing: null,
  appointments: [{ id: 3, start: '2026-12-10T10:00:00', end: '2026-12-10T11:00:00', location: 'Agence', status: 'SCHEDULED' }],
  updates: [{ at: '2026-12-01T09:00:00', text: 'Mandat de recherche signé.' }],
  documents: [{ id: 9, name: 'offre.pdf', contentType: 'application/pdf', size: 2048, at: '2026-12-02T09:00:00' }],
  messages: [],
  requests: [],
  recommendations: [{
    listing: { id: 77, title: 'Appartement Malabata', city: 'Tanger', price: 1200000, currency: 'MAD', surface: 95, type: 'SALE', photo: null, published: true },
    score: 82, reasons: ['Budget respecté'], interest: null,
  }],
  surveys: [{ id: 5, title: 'Votre avis sur notre accompagnement', createdAt: '2026-12-03T09:00:00' }],
  consents: [
    { channel: 'EMAIL', type: 'TRANSACTIONNEL', granted: true },
    { channel: 'EMAIL', type: 'MARKETING', granted: false },
  ],
  linkExpiresAt: '2027-03-01T10:00:00',
  dossiers: [],
  accounts: [],
  coHolder: false,
};

describe('ClientSpaceComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
  const button = (el: HTMLElement, label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find(b => b.textContent!.includes(label))!;

  function create(space: ClientSpace | null) {
    const fixture = TestBed.createComponent(ClientSpaceComponent);
    fixture.detectChanges();
    const req = httpMock.expectOne('/api/v1/portal/espace-client');
    expect(req.request.headers.get('X-Client-Token')).toBe('tok-1');
    if (space) req.flush(space); else req.flush({ detail: "Ce lien n'existe pas ou n'est plus valable." }, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    return fixture;
  }

  function openTab(fixture: ReturnType<typeof create>, label: string) {
    const tab = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLElement>('[role="tab"]')).find(t => t.textContent!.includes(label))!;
    tab.click();
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ClientSpaceComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ token: 'tok-1' }), queryParamMap: convertToParamMap({}) } } },
      ],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('shows a co-holder the follow-up and documents only', () => {
    const fixture = create({ ...SPACE, coHolder: true, firstName: 'Karim', recommendations: [], surveys: [], consents: [] });
    const el: HTMLElement = fixture.nativeElement;
    const tabs = Array.from(el.querySelectorAll('[role="tab"]')).map(t => t.textContent!.replace(/[\d\s]+/g, ''));
    expect(tabs).toEqual(['Suivi', 'Documents']);
    expect(text(el)).toContain('Bonjour Karim');
    expect(button(el, 'Écrire un message')).toBeUndefined();
    expect(button(el, 'Demander un rendez-vous')).toBeUndefined();
  });

  it('opens another dossier of the same person, and later actions stay on it', () => {
    const two = (currentId: number): ClientSpace => ({
      ...SPACE,
      dossiers: [
        { id: 12, kind: 'Vente de votre bien', stage: 'WON', createdAt: '2026-06-01T09:00:00', current: currentId === 12 },
        { id: 11, kind: "Projet d'achat", stage: 'OPEN', createdAt: '2026-05-01T09:00:00', current: currentId === 11 },
      ],
      accounts: [{ id: 4, kind: 'SALE', status: 'ACTIVE', openedAt: '2026-06-20T09:00:00', closedAt: null }],
    });
    const fixture = create(two(11));
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Vos comptes');
    expect(el.querySelector('.cs-dossier[aria-current]')!.textContent).toContain("Projet d'achat");

    button(el, 'Vente de votre bien').click();
    const opened = httpMock.expectOne('/api/v1/portal/espace-client');
    expect(opened.request.headers.get('X-Client-Dossier')).toBe('12');
    opened.flush(two(12));
    fixture.detectChanges();
    expect(el.querySelector('.cs-dossier[aria-current]')!.textContent).toContain('Vente de votre bien');

    fixture.componentInstance.sendMessage('Bonjour');
    const sent = httpMock.expectOne('/api/v1/portal/espace-client/messages');
    expect(sent.request.headers.get('X-Client-Dossier')).toBe('12');
    sent.flush(two(12));
  });

  it('shows where the dossier stands, the next appointment and the adviser', () => {
    const el: HTMLElement = create(SPACE).nativeElement;
    expect(text(el)).toContain('Bonjour Salma');
    expect(text(el)).toContain('Une visite est prévue');
    expect(el.querySelector('[aria-current="step"]')!.textContent).toContain('Visites');
    expect(text(el)).toContain('Youssef Alami');
    expect(el.querySelector<HTMLAnchorElement>('a[href^="https://wa.me/"]')!.href).toBe('https://wa.me/212661223344');
    expect(text(el)).toContain('Mandat de recherche signé.');
    expect(text(el)).toContain('Votre conseiller aimerait votre avis');
  });

  it('explains an invalid link without showing anything else', () => {
    const el: HTMLElement = create(null).nativeElement;
    expect(text(el)).toContain('Lien non valable');
    expect(text(el)).not.toContain('Bonjour');
  });

  it('sends a message with the token header', () => {
    const fixture = create(SPACE);
    openTab(fixture, 'Messages');
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Échanges avec Youssef Alami');
    // Le fil (partagé avec l'espace propriétaire) a ses propres tests : on part de son événement.
    fixture.componentInstance.sendMessage('Bonjour, des nouvelles ?');
    const req = httpMock.expectOne('/api/v1/portal/espace-client/messages');
    expect(req.request.headers.get('X-Client-Token')).toBe('tok-1');
    expect(req.request.body).toEqual({ body: 'Bonjour, des nouvelles ?' });
    req.flush({ ...SPACE, messages: [{ id: 1, author: 'CLIENT', body: 'Bonjour, des nouvelles ?', at: '2026-12-05T10:00:00' }] });
    fixture.detectChanges();
    expect(text(el)).toContain('Bonjour, des nouvelles ?');
  });

  it('marks interest in a recommended listing', () => {
    const fixture = create(SPACE);
    openTab(fixture, 'Biens pour vous');
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Appartement Malabata');
    expect(text(el)).toContain('1 200 000 MAD');
    button(el, "Ça m'intéresse").click();
    const req = httpMock.expectOne('/api/v1/portal/espace-client/recommendations/77/interest');
    expect(req.request.body).toEqual({ interested: true });
    req.flush({ ...SPACE, recommendations: [{ ...SPACE.recommendations[0], interest: 'INTERESTED' }] });
    fixture.detectChanges();
    expect(text(el)).toContain('Intéressé(e)');
  });

  it('asks for an appointment on the chosen slot', () => {
    const fixture = create(SPACE);
    openTab(fixture, 'Rendez-vous');
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Envoyer la demande').click();
    const req = httpMock.expectOne('/api/v1/portal/espace-client/appointment-requests');
    const body = req.request.body as { start: string; end: string };
    expect(new Date(body.end).getTime() - new Date(body.start).getTime()).toBe(60 * 60 * 1000);
    req.flush({ ...SPACE, requests: [{ id: 1, start: body.start, end: body.end, notes: null, status: 'PENDING', agentResponse: null, appointmentId: null, createdAt: '2026-12-05T10:00:00' }] });
    fixture.detectChanges();
    expect(text(el)).toContain('En attente');
  });

  it('lets the client change a contact preference', () => {
    const fixture = create(SPACE);
    openTab(fixture, 'Préférences');
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Nouveaux biens et offres');
    const switches = el.querySelectorAll<HTMLInputElement>('input[type="checkbox"]');
    expect(switches.length).toBe(2);
    switches[1].click();
    const req = httpMock.expectOne('/api/v1/portal/espace-client/consents');
    expect(req.request.body).toEqual({ channel: 'EMAIL', type: 'MARKETING', granted: true });
    req.flush(SPACE);
  });
});
