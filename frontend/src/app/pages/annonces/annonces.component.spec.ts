import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BreakpointObserver } from '@angular/cdk/layout';
import { Router, provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { AnnoncesComponent, TO_CHECK } from './annonces.component';
import { AnnonceApiService, AnnonceResponse, ListingWork } from '../../services/annonce-api.service';
import { AnnonceBuyerMatchesApiService } from '../../services/annonce-buyer-matches-api.service';
import { AnnonceMediaApiService } from '../../services/annonce-media-api.service';

const VIEW_KEY = 'atlas.annonces.affichage';
const annonce = (id: number, o: Partial<AnnonceResponse> = {}) =>
  ({ id, title: `Bien ${id}`, city: 'Tanger', price: 1450000, currency: 'MAD', status: 'PUBLISHED', surface: 92, photos: ['https://cdn.example.ma/1.jpg'], ...o }) as AnnonceResponse;
const pageOf = (content: AnnonceResponse[], o = {}) =>
  ({ content, totalElements: content.length, totalPages: 1, number: 0, first: true, last: true, ...o });
const work = (annonceId: number, o: Partial<ListingWork> = {}): ListingWork => ({ annonceId, buyers: 0, toNotify: 0, repliesToHandle: 0, ...o });

describe('AnnoncesComponent', () => {
  let fixture: ComponentFixture<AnnoncesComponent>;
  let component: AnnoncesComponent;
  let wide: boolean;
  const api = { list: vi.fn(), work: vi.fn(), getDistinctCities: vi.fn() };
  const buyers = { list: vi.fn() };
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  const all = (selector: string) => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLElement>(selector));
  const button = (label: string) => all('button').find(b => b.textContent!.trim().startsWith(label))!;
  const lastQuery = () => api.list.mock.calls.filter(c => c[0].size !== 1).at(-1)![0];

  beforeEach(async () => {
    localStorage.removeItem(VIEW_KEY);
    wide = true;
    vi.resetAllMocks();
    api.list.mockImplementation((p: { size?: number }) =>
      of(p.size === 1 ? pageOf([], { totalElements: 2 }) : pageOf([annonce(1), annonce(2, { status: 'DRAFT' as never, toCheck: true, duplicateStatut: 'DOUBLON_CERTAIN', duplicateOfId: 1 })])));
    api.work.mockReturnValue(of([work(1, { buyers: 5, repliesToHandle: 2 }), work(2)]));
    api.getDistinctCities.mockReturnValue(of(['Asilah', 'Tanger']));
    buyers.list.mockReturnValue(of([{ id: 9, dossierId: 4, leadName: 'Mounir Chaoui', score: 94, status: 'NEW', reasons: ['Dans le budget'], alerts: [] }]));
    await TestBed.configureTestingModule({
      imports: [AnnoncesComponent],
      providers: [
        provideRouter([]),
        { provide: AnnonceApiService, useValue: api },
        { provide: AnnonceBuyerMatchesApiService, useValue: buyers },
        { provide: AnnonceMediaApiService, useValue: { content: vi.fn().mockReturnValue(of(new Blob())) } },
        { provide: BreakpointObserver, useValue: { observe: () => of({ matches: wide }) } },
      ],
    }).compileComponents();
  });

  const start = () => {
    fixture = TestBed.createComponent(AnnoncesComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  };

  it('opens on the list with the preview of the first listing', () => {
    start();
    expect(button('Liste').getAttribute('aria-pressed')).toBe('true');
    expect(all('.pro-row')).toHaveLength(2);
    expect(text()).toContain('5 acheteurs');
    expect(text()).toContain('2 réponses à traiter');
    expect(text()).toContain('Comparer avec l’annonce n° 1');
    const preview = all('app-listing-preview')[0].textContent!;
    expect(preview).toContain('Bien 1');
    expect(preview).toContain('Mounir Chaoui');
    // Un aperçu ne fait pas passer les nouveaux acheteurs en « vus ».
    expect(buyers.list).toHaveBeenCalledWith(1, false);
  });

  it('keeps the view the user chose, for the next visit too', () => {
    start();
    button('Cartes').click();
    fixture.detectChanges();
    expect(all('.an-card')).toHaveLength(2);
    expect(all('app-listing-preview')).toHaveLength(0);
    expect(localStorage.getItem(VIEW_KEY)).toBe('cards');

    start();
    expect(all('.an-card')).toHaveLength(2);
    button('Liste').click();
    fixture.detectChanges();
    expect(all('.pro-row')).toHaveLength(2);
    expect(localStorage.getItem(VIEW_KEY)).toBe('list');
  });

  it('shows another listing in the preview without leaving the page', () => {
    start();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    all('.pro-row')[1].click();
    fixture.detectChanges();
    expect(all('app-listing-preview')[0].textContent).toContain('Bien 2');
    expect(all('app-listing-preview')[0].textContent).toContain('Vérifier l’annonce');
    expect(navigate).not.toHaveBeenCalled();
  });

  it('opens the sheet directly when there is no room for the preview', () => {
    wide = false;
    start();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    expect(all('app-listing-preview')).toHaveLength(0);
    all('.pro-row')[0].click();
    expect(navigate).toHaveBeenCalledWith(['/pro/annonces', 1]);
  });

  it('sends every filter, names the active ones and removes them one by one', () => {
    start();
    component.filters = { city: 'Tanger', type: 'SALE', category: 'VILLA', roomsMin: '3', priceMin: '', priceMax: '2000000' };
    component.pageIndex = 2;
    component.apply();
    fixture.detectChanges();
    expect(lastQuery()).toMatchObject({ city: 'Tanger', type: 'SALE', category: 'VILLA', roomsMin: 3, priceMin: undefined, priceMax: 2000000, page: 0 });
    expect(all('.pro-chip').map(c => c.textContent!.trim().replace(/\s/g, ' '))).toEqual(['Tanger', 'Vente', 'Villa', '3 pièces et plus', 'Jusqu’à 2 000 000 MAD']);

    all('.pro-chip')[1].click();
    expect(lastQuery().type).toBeUndefined();
    expect(lastQuery().city).toBe('Tanger');
    component.reset();
    expect(component.active).toEqual([]);
  });

  it('filters the listings to check and shows how many there are', () => {
    start();
    expect(component.toCheckCount()).toBe(2);
    component.onScope(TO_CHECK);
    expect(lastQuery()).toMatchObject({ toCheck: true, status: undefined });
    component.onScope('DRAFT');
    expect(lastQuery()).toMatchObject({ toCheck: undefined, status: 'DRAFT' });
  });

  it('waits for the end of typing, and ignores the answer of an older search', () => {
    vi.useFakeTimers();
    start();
    const slow = new Subject<unknown>();
    const before = api.list.mock.calls.length;
    api.list.mockReturnValueOnce(slow).mockReturnValueOnce(of(pageOf([annonce(7)])));
    component.onSearch('mal');
    component.onSearch('malabata');
    vi.advanceTimersByTime(300);
    expect(api.list.mock.calls.length).toBe(before + 1);
    component.onSearch('malabata 3');
    vi.advanceTimersByTime(300);
    slow.next(pageOf([annonce(8)]));
    expect(component.annonces().map(a => a.id)).toEqual([7]);
    vi.useRealTimers();
  });

  it('tells an empty search from an empty portfolio', () => {
    api.list.mockReturnValue(of(pageOf([])));
    start();
    expect(text()).toContain('Ajoutez votre premier bien');
    component.search = 'introuvable';
    component.apply();
    fixture.detectChanges();
    expect(text()).toContain('Aucune annonce ne correspond');
    button('Voir toutes les annonces').click();
    expect(component.search).toBe('');
  });

  it('offers to retry when loading fails, and still lists when the figures fail', () => {
    api.list.mockReturnValue(throwError(() => new Error('500')));
    start();
    expect(text()).toContain('n’ont pas pu être chargées');
    api.list.mockReturnValue(of(pageOf([annonce(1)])));
    api.work.mockReturnValue(throwError(() => new Error('500')));
    button('Réessayer').click();
    fixture.detectChanges();
    expect(all('.pro-row')).toHaveLength(1);
  });
});
