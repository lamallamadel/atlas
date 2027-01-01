import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BreakpointObserver } from '@angular/cdk/layout';
import { Router, provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { AnnoncesComponent, TO_CHECK } from './annonces.component';
import { AnnonceApiService, AnnonceResponse, ListingWork } from '../../services/annonce-api.service';
import { AnnonceBuyerMatchesApiService } from '../../services/annonce-buyer-matches-api.service';
import { AnnonceMediaApiService } from '../../services/annonce-media-api.service';
import { AuthService } from '../../services/auth.service';
import { FeatureService } from '../../services/feature.service';
import { ListingAlert, ListingAlertApiService, ListingAlertView } from '../../services/listing-alert-api.service';
import { ListingAlertUnpublishService } from '../../services/listing-alert-unpublish.service';
import { TeamApiService } from '../../services/team-api.service';
import { DsDialogService, DsToastService } from '../../design-system';

const VIEW_KEY = 'atlas.annonces.affichage';
const annonce = (id: number, o: Partial<AnnonceResponse> = {}) =>
  ({ id, title: `Bien ${id}`, city: 'Tanger', price: 1450000, currency: 'MAD', status: 'PUBLISHED', surface: 92, photos: ['https://cdn.example.ma/1.jpg'], ...o }) as AnnonceResponse;
const pageOf = (content: AnnonceResponse[], o = {}) =>
  ({ content, totalElements: content.length, totalPages: 1, number: 0, first: true, last: true, ...o });
const work = (annonceId: number, o: Partial<ListingWork> = {}): ListingWork => ({ annonceId, buyers: 0, toNotify: 0, repliesToHandle: 0, ...o });

const SOLD: ListingAlert = {
  id: 1, annonceId: 2012, annonceTitle: 'Duplex 4 pièces, Marshan', annonceCreatedBy: 'u-agent', kind: 'SOLD_STILL_PUBLISHED', severity: 'HIGH',
  status: 'OPEN', detectedAt: '2027-01-01T03:30:00', detail: { dossierId: 12 },
};
const FEED: ListingAlert = {
  id: 2, annonceId: null, portal: 'AVITO', kind: 'FEED_STALE', severity: 'HIGH', status: 'OPEN', detectedAt: '2027-01-01T03:30:00',
  detail: { portal: 'AVITO', lastFetchedAt: '2026-12-26T09:40:00', hours: 48 },
};
const alertsView = (alerts: ListingAlert[], over: Partial<ListingAlertView> = {}): ListingAlertView => ({
  running: true, readable: true, alerts,
  feeds: [{ portal: 'MUBAWAB', lastFetchedAt: '2026-12-28T08:12:00', stale: false }, { portal: 'AVITO', lastFetchedAt: '2026-12-26T09:40:00', stale: true }],
  ...over,
});

describe('AnnoncesComponent', () => {
  let fixture: ComponentFixture<AnnoncesComponent>;
  let component: AnnoncesComponent;
  let wide: boolean;
  let roles: string[];
  let moduleOpen: boolean;
  const api = { list: vi.fn(), work: vi.fn(), getDistinctCities: vi.fn() };
  const buyers = { list: vi.fn() };
  const alerts = { list: vi.fn(), ignore: vi.fn() };
  const unpublisher = { unpublish: vi.fn() };
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  const all = (selector: string) => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLElement>(selector));
  const button = (label: string) => all('button').find(b => b.textContent!.trim().startsWith(label))!;
  const lastQuery = () => api.list.mock.calls.filter(c => c[0].size !== 1).at(-1)![0];

  beforeEach(async () => {
    localStorage.removeItem(VIEW_KEY);
    wide = true;
    roles = ['ADMIN'];
    moduleOpen = true;
    vi.resetAllMocks();
    alerts.list.mockReturnValue(of(alertsView([])));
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
        { provide: ListingAlertApiService, useValue: alerts },
        { provide: ListingAlertUnpublishService, useValue: unpublisher },
        { provide: AuthService, useValue: { hasRole: (r: string) => roles.includes(r) } },
        { provide: FeatureService, useValue: { isEnabled: () => moduleOpen } },
        { provide: TeamApiService, useValue: { members: () => of([{ userId: 'u-agent', name: 'Salma Idrissi' }]) } },
        { provide: DsDialogService, useValue: { open: vi.fn() } },
        { provide: DsToastService, useValue: { success: vi.fn(), error: vi.fn() } },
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

  describe('alertes de diffusion (SF-33, lot 3)', () => {
    const tabLabels = () => all('[role="tab"]').map(t => t.textContent!.replace(/\s+/g, ' ').trim());
    const tab = (label: string) => all('[role="tab"]').find(t => t.textContent!.trim().startsWith(label))!;
    /** Arrive par un lien qui demande l'onglet des alertes. */
    const startOnAlerts = async () => {
      await TestBed.inject(Router).navigateByUrl('/?onglet=alertes');
      start();
    };

    it('adds a tab with the number of alerts to handle, and keeps the listings first', () => {
      alerts.list.mockReturnValue(of(alertsView([SOLD, FEED])));
      start();
      expect(alerts.list).toHaveBeenCalledWith({ status: 'OPEN' });
      expect(tabLabels()).toEqual(['Toutes les annonces', 'Alertes de diffusion 2']);
      expect(tab('Toutes les annonces').getAttribute('aria-selected')).toBe('true');
      expect(all('.pro-row')).toHaveLength(2);
      expect(all('app-listing-alerts-list')).toHaveLength(0);
    });

    it('opens the alerts from a link, and keeps the tab in the address', async () => {
      alerts.list.mockReturnValue(of(alertsView([SOLD, FEED])));
      await startOnAlerts();
      expect(tab('Alertes de diffusion').getAttribute('aria-selected')).toBe('true');
      expect(all('.pro-row')).toHaveLength(0);
      expect(text()).toContain('Ce bien est vendu ou loué et son annonce est encore publiée.');

      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      tab('Toutes les annonces').click();
      fixture.detectChanges();
      expect(navigate).toHaveBeenLastCalledWith([], expect.objectContaining({ queryParams: { onglet: null }, queryParamsHandling: 'merge' }));
      expect(all('.pro-row')).toHaveLength(2);

      tab('Alertes de diffusion').click();
      expect(navigate).toHaveBeenLastCalledWith([], expect.objectContaining({ queryParams: { onglet: 'alertes' } }));
    });

    it('shows no tab when the module is closed for the agency, and asks the server nothing', async () => {
      moduleOpen = false;
      await startOnAlerts();
      expect(alerts.list).not.toHaveBeenCalled();
      expect(tabLabels()).toEqual([]);
      expect(all('.pro-row')).toHaveLength(2);
    });

    it('shows no tab when the server refuses the list', async () => {
      alerts.list.mockReturnValue(throwError(() => ({ status: 403 })));
      await startOnAlerts();
      expect(tabLabels()).toEqual([]);
      expect(all('.pro-row')).toHaveLength(2);
    });

    it('offers to retry when the alerts cannot be read', async () => {
      alerts.list.mockReturnValue(throwError(() => ({ status: 500 })));
      await startOnAlerts();
      expect(text()).toContain('Les alertes de diffusion n’ont pas pu être chargées.');
      alerts.list.mockReturnValue(of(alertsView([SOLD])));
      button('Réessayer').click();
      fixture.detectChanges();
      expect(text()).toContain('Duplex 4 pièces, Marshan');
    });

    it('reads the alerts and the listings again once an annonce is unpublished', async () => {
      alerts.list.mockReturnValue(of(alertsView([SOLD])));
      await startOnAlerts();
      const listed = api.list.mock.calls.length;
      unpublisher.unpublish.mockReturnValue(of(true));
      alerts.list.mockReturnValue(of(alertsView([])));

      button('Dépublier').click();
      fixture.detectChanges();

      expect(unpublisher.unpublish).toHaveBeenCalledWith(SOLD);
      expect(alerts.list).toHaveBeenCalledTimes(2);
      expect(api.list.mock.calls.length).toBe(listed + 1);
      expect(tabLabels()).toEqual(['Toutes les annonces', 'Alertes de diffusion']);
      expect(text()).toContain('Aucune alerte de diffusion');
    });
  });
});
