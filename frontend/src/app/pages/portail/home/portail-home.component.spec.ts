import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { PortailHomeComponent } from './portail-home.component';
import { PortalOverview } from '../../../services/portail.service';

/** L'accueil du portail n'affiche que des chiffres lus en base, et se tait plutôt que d'en inventer. */
describe('PortailHomeComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(overview: PortalOverview | null) {
    const fixture = TestBed.createComponent(PortailHomeComponent);
    fixture.detectChanges();
    httpMock.expectOne(r => r.url === '/api/v1/portal/facets').flush({ cities: ['Tanger', 'Ifrane'], categories: [], districts: [] });
    const req = httpMock.expectOne('/api/v1/portal/overview');
    if (overview) req.flush(overview);
    else req.flush({}, { status: 500, statusText: 'Server Error' });
    httpMock.match(() => true).forEach(r => r.flush({ content: [], totalElements: 0, totalPages: 0 }));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [PortailHomeComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  it('montre les villes et leurs nombres réels, au singulier comme au pluriel', () => {
    const el = create({
      listings: 3,
      verifiedAgencies: 2,
      cities: [{ name: 'Tanger', count: 2 }, { name: 'Ifrane', count: 1 }],
    });
    const cards = Array.from(el.querySelectorAll('.ph-city-card')).map(c => text(c as HTMLElement));
    expect(cards).toEqual(['🌊Tanger2 annonces', '🏠Ifrane1 annonce']);
  });

  it("ne met pas en avant un petit nombre d'annonces ou d'agences", () => {
    const el = create({ listings: 3, verifiedAgencies: 2, cities: [] });
    expect(text(el)).toContain('Agences et particuliers. Vente et location au Maroc.');
    expect(text(el)).toContain('Diffusez et gérez vos annonces immobilières sur Atlas Immobilier.');
    expect(text(el)).not.toMatch(/1 200|150\+/);
    expect(text(el)).not.toContain('Villes populaires');
  });

  it('donne les vrais nombres quand ils sont parlants', () => {
    const el = create({ listings: 1240, verifiedAgencies: 37, cities: [] });
    expect(text(el)).toMatch(/1[\s\u202f.]?240 annonces en ligne/);
    expect(text(el)).toContain('Rejoignez les 37 agences vérifiées');
  });

  it("sans réponse de l'API, n'affiche aucun chiffre", () => {
    const el = create(null);
    expect(text(el)).not.toContain('Villes populaires');
    expect(text(el)).not.toMatch(/\d+ annonces en ligne/);
  });

  it("garde la place des villes pendant le chargement, puis l'enlève s'il n'y en a pas", () => {
    const fixture = TestBed.createComponent(PortailHomeComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelectorAll('.ph-city-card--waiting').length).toBe(6);
    httpMock.expectOne('/api/v1/portal/overview').flush({ listings: 0, verifiedAgencies: 0, cities: [] });
    fixture.detectChanges();
    expect(el.querySelector('.ph-city-card')).toBeNull();
  });

  it('chaque annonce est un vrai lien, sans faux bouton', () => {
    const fixture = TestBed.createComponent(PortailHomeComponent);
    fixture.componentInstance.recentListings = [{ id: 12, title: 'Riad en médina', price: 900000, tx: 'vente', zone: 'Médina', city: 'Tanger', surface: 120, imgs: [] } as never];
    fixture.detectChanges();
    const card = (fixture.nativeElement as HTMLElement).querySelector('.ph-listing-card')!;
    expect(card.getAttribute('role')).toBeNull();
    expect(card.querySelector('a')!.getAttribute('href')).toBe('/annonces/12');
  });
});
