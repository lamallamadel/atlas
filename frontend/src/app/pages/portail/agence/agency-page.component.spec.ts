import { TestBed } from '@angular/core/testing';
import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AgencyPageComponent } from './agency-page.component';
import { AgencyPage } from '../../../services/portail.service';
import { PortalAssistantConfig } from '../../../services/portal-assistant.service';

const ASSISTANT_OFF: PortalAssistantConfig = { enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null };

const PAGE: AgencyPage = {
  agency: {
    key: 'k3m9p2qa', path: '/agences/agence-du-port-k3m9p2qa', name: 'Agence du Port', verified: true,
    logoUrl: '/api/v1/portal/agences/k3m9p2qa/logo?v=1', location: '12, avenue Mohammed VI, Tanger', city: 'Tanger',
    phone: '0539 00 11 22', email: 'contact@port.ma', website: 'https://port.ma/',
  },
  path: '/agences/agence-du-port-k3m9p2qa',
  description: 'Agence de quartier depuis 2012.',
  languages: ['français', 'darija'],
  propertyTypes: [],
  transactions: ['SALE', 'RENT'],
  zones: [{ city: 'Tanger', district: 'Malabata' }, { city: 'Tanger', district: 'Marshan' }, { city: 'Tétouan', district: null }],
  rating: 4.5,
  reviews: 2,
};

const annonce = (id: number) => ({
  id, title: `Appartement ${id}`, type: 'SALE', price: 1250000, city: 'Tanger', address: 'Malabata', surface: 95,
  rooms: 3, photos: ['/p.jpg'], publisherKind: 'AGENCY', agency: PAGE.agency, createdAt: '2026-12-01T10:00:00',
});

describe('AgencyPageComponent', () => {
  let http: HttpTestingController;
  const replaceState = vi.fn();
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ').replace(/\u00a0/g, ' ');

  function create(slug = 'ancien-nom-k3m9p2qa', assistant: PortalAssistantConfig = ASSISTANT_OFF) {
    TestBed.configureTestingModule({
      imports: [AgencyPageComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ slug })) } },
        { provide: Location, useValue: { path: () => `/agences/${slug}`, replaceState } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AgencyPageComponent);
    fixture.detectChanges();
    // La page demande au serveur si elle est l'accueil du domaine propre de cette agence.
    http.expectOne('/api/v1/portal/assistant/config').flush(assistant);
    return fixture;
  }

  beforeEach(() => {
    localStorage.removeItem('portal_lang');
    replaceState.mockReset();
  });
  afterEach(() => http.verify());

  it("montre l'agence, ses coordonnées et ses annonces, à l'adresse à jour", () => {
    const fixture = create();
    http.expectOne('/api/v1/portal/agences/ancien-nom-k3m9p2qa').flush(PAGE);
    const list = http.expectOne(r => r.url === '/api/v1/portal/annonces');
    expect(list.request.params.get('agency')).toBe('ancien-nom-k3m9p2qa');
    list.flush({ content: [annonce(1), annonce(2)], totalElements: 3 });
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    expect(replaceState).toHaveBeenCalledWith('/agences/agence-du-port-k3m9p2qa');
    expect(el.querySelector('h1')!.textContent).toContain('Agence du Port');
    expect(el.querySelector<HTMLImageElement>('img.ag-logo')!.getAttribute('src')).toBe(PAGE.agency.logoUrl);
    expect(text(el)).toContain('Agence vérifiée');
    expect(text(el)).toContain('4,5/5 · 2 avis vérifiés');
    expect(el.querySelector('a[href="tel:0539001122"]')).not.toBeNull();
    expect(el.querySelector('a[href="mailto:contact@port.ma"]')).not.toBeNull();
    expect(text(el)).toContain('port.ma');
    expect(text(el)).toContain('Vente · Location');
    expect(text(el)).toContain('Tanger : Malabata, Marshan · Tétouan');
    expect(text(el)).toContain('Français, Darija');
    expect(text(el)).toContain('3 annonces en ligne');
    expect(el.querySelectorAll('a.ag-card').length).toBe(2);

    // Afficher plus : la page suivante s'ajoute, le bouton disparaît une fois tout chargé.
    const more = Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Afficher plus'))!;
    more.click();
    const next = http.expectOne(r => r.url === '/api/v1/portal/annonces');
    expect(next.request.params.get('page')).toBe('1');
    next.flush({ content: [annonce(3)], totalElements: 3 });
    fixture.detectChanges();
    expect(el.querySelectorAll('a.ag-card').length).toBe(3);
    expect(Array.from(el.querySelectorAll('button')).some(b => b.textContent!.includes('Afficher plus'))).toBe(false);
  });

  it('dit quand une agence est inconnue', () => {
    const fixture = create('zzzz');
    http.expectOne('/api/v1/portal/agences/zzzz').flush({}, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Agence introuvable');
    expect(replaceState).not.toHaveBeenCalled();
  });
  it('prend les couleurs de l’agence en thème clair', () => {
    localStorage.setItem('app-theme', 'light');
    const fixture = create();
    http.expectOne('/api/v1/portal/agences/ancien-nom-k3m9p2qa')
      .flush({ ...PAGE, agency: { ...PAGE.agency, brandColor: '#1b4d3e', accentColor: '#8a2be2' } });
    http.expectOne(r => r.url === '/api/v1/portal/annonces').flush({ content: [], totalElements: 0 });
    fixture.detectChanges();
    const page = (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('.ag-page')!;
    expect(page.style.getPropertyValue('--ds-marine')).toBe('#1b4d3e');
    expect(page.style.getPropertyValue('--ds-primary')).toBe('#8a2be2');
    localStorage.removeItem('app-theme');
  });

  // SF-33, EX-AGT-041 : sur le domaine propre d'une agence, l'accueil est sa page (SF-13).
  describe('assistant du portail', () => {
    const launcher = (el: HTMLElement) =>
      Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find(b => b.textContent!.trim() === 'Une question ? L’assistant répond');

    function shown(assistant: PortalAssistantConfig) {
      const fixture = create('agence-du-port-k3m9p2qa', assistant);
      http.expectOne('/api/v1/portal/agences/agence-du-port-k3m9p2qa').flush(PAGE);
      http.expectOne(r => r.url === '/api/v1/portal/annonces').flush({ content: [annonce(1)], totalElements: 1 });
      fixture.detectChanges();
      return fixture;
    }

    it("sur le domaine propre de l'agence, sa page porte son assistant", () => {
      const fixture = shown({ enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'k3m9p2qa', agencyName: 'Agence du Port' });
      const el: HTMLElement = fixture.nativeElement;
      launcher(el)!.click();
      http.expectOne('/api/v1/portal/assistant/conversations').flush(null, { status: 204, statusText: 'No Content' });
      fixture.detectChanges();
      expect(el.querySelector('[role="dialog"] h2')!.textContent!.trim()).toBe('Assistant de Agence du Port');
      expect(text(el)).toContain('Je vous aide à trouver un bien parmi ses annonces.');
    });

    it("sur le portail commun, la page d'une agence n'a pas l'assistant du portail, qui citerait les annonces des autres", () => {
      const fixture = shown({ enabled: true, mode: 'ATLAS', ai: false, agencyKey: null, agencyName: null });
      expect(launcher(fixture.nativeElement)).toBeUndefined();
    });

    it("sur le domaine d'une autre agence, la page de celle-ci n'a pas l'assistant du voisin", () => {
      const fixture = shown({ enabled: true, mode: 'AGENCY', ai: false, agencyKey: 'autre123', agencyName: 'Agence Voisine' });
      expect(launcher(fixture.nativeElement)).toBeUndefined();
    });

    it("assistant éteint par l'agence : sa page reste la même, sans fenêtre", () => {
      const fixture = shown(ASSISTANT_OFF);
      expect(launcher(fixture.nativeElement)).toBeUndefined();
      expect(fixture.nativeElement.querySelector('h1')!.textContent).toContain('Agence du Port');
    });
  });
});
