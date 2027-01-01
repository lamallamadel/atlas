import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { MarketplaceValuationComponent, TakenRange } from './marketplace-valuation.component';
import { ValuationPdfDialogComponent } from '../../components/valuation-pdf-dialog.component';
import { DsDialogService, DsToastService } from '../../design-system';
import { FeatureService } from '../../services/feature.service';
import { AgencyRequest } from '../../services/marketplace-api.service';
import { Valuation, ValuationApiService, ValuationPage } from '../../services/valuation-api.service';

const REQUEST: AgencyRequest = {
  id: 7, direct: false, objective: 'SALE', propertyType: 'Appartement', city: 'Tanger', district: 'Malabata', surface: 92, rooms: 3,
  expectedPrice: 1450000, deadline: '3_MONTHS', mandateTypes: ['EXCLUSIVE'], services: [], commissionNote: null, availability: null,
  languages: null, message: null, ownerName: 'Nadia I.', status: 'MREQ_OPEN', openedAt: null, expiresAt: '2027-01-28T09:00:00',
  canPropose: true, cannotProposeReason: null, myProposal: null, relevance: 78, compatibleBuyers: 3, invited: false, ownerVerified: true,
  propertyVerified: false, answerBefore: '2027-01-28T09:00:00', declined: false,
};
const GOOD: Valuation = {
  id: 9, annonceId: null, mandateRequestId: 7, createdAt: '2027-01-01T10:35:00', createdByName: 'Youssef El Amrani', rulesVersion: 1,
  category: 'Appartement', transaction: 'SALE', city: 'Tanger', district: 'Malabata', surface: 92, floorBand: 'LOW', condition: 'bon_etat',
  scope: 'DISTRICT', comparablesCount: 9, low: 1320000, median: 1440000, high: 1560000, pricePerM2: 15652, currency: 'MAD',
  reliability: 'GOOD', corrections: [], comparables: [],
};
const NONE: Valuation = { ...GOOD, id: 10, comparablesCount: 2, low: null, median: null, high: null, pricePerM2: null, reliability: null };
const DEFAULTS = { category: 'Appartement', transaction: 'SALE' as const, city: 'Tanger', district: 'Malabata', surface: 92 };

const page = (over: Partial<ValuationPage> = {}): ValuationPage => ({ running: true, readable: true, defaults: DEFAULTS, latest: null, count: 0, ...over });

describe('MarketplaceValuationComponent', () => {
  let api: { requestPage: ReturnType<typeof vi.fn>; estimateRequest: ReturnType<typeof vi.fn>; pdfContent: ReturnType<typeof vi.fn> };
  let dialog: { open: ReturnType<typeof vi.fn> };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn>; info: ReturnType<typeof vi.fn> };
  let moduleOpen: boolean;

  function create(p: ValuationPage | null) {
    api.requestPage.mockReturnValue(p ? of(p) : throwError(() => ({ status: 403 })));
    const fixture = TestBed.createComponent(MarketplaceValuationComponent);
    fixture.componentRef.setInput('request', REQUEST);
    fixture.detectChanges();
    return fixture;
  }

  const textOf = (fixture: { nativeElement: HTMLElement }) => (fixture.nativeElement.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const labels = (fixture: { nativeElement: HTMLElement }) =>
    Array.from(fixture.nativeElement.querySelectorAll('label')).map(l => (l.textContent ?? '').trim());
  const buttons = (fixture: { nativeElement: HTMLElement }) =>
    Array.from(fixture.nativeElement.querySelectorAll('button')).map(b => (b.textContent ?? '').trim());
  const click = (fixture: { nativeElement: HTMLElement }, label: string) =>
    Array.from(fixture.nativeElement.querySelectorAll('button')).find(b => (b.textContent ?? '').trim() === label)!.click();

  beforeEach(() => {
    api = { requestPage: vi.fn(), estimateRequest: vi.fn(), pdfContent: vi.fn() };
    dialog = { open: vi.fn() };
    toast = { success: vi.fn(), error: vi.fn(), info: vi.fn() };
    moduleOpen = true;
    TestBed.configureTestingModule({
      imports: [MarketplaceValuationComponent],
      providers: [
        provideRouter([]),
        { provide: ValuationApiService, useValue: api },
        { provide: FeatureService, useValue: { isEnabled: () => moduleOpen } },
        { provide: DsToastService, useValue: toast },
        { provide: DsDialogService, useValue: dialog },
      ],
    });
  });

  it('shows the property given by the request and asks only for the floor and the condition', () => {
    const fixture = create(page());

    expect(api.requestPage).toHaveBeenCalledWith(7);
    expect(textOf(fixture)).toContain('Appartement · à vendre · 92 m²');
    expect(textOf(fixture)).toContain('Malabata, Tanger');
    expect(labels(fixture)).toEqual(['Étage', 'État']);
    expect(textOf(fixture)).toContain('Le type, la transaction, la ville, le quartier et la surface viennent de la demande du propriétaire.');
    expect(buttons(fixture)).toEqual(['Estimer ce bien']);
  });

  it('asks for the district and the surface when the request lacks them, and refuses an empty surface', () => {
    const fixture = create(page({ defaults: { ...DEFAULTS, district: null, surface: null } }));
    const c = fixture.componentInstance;

    expect(labels(fixture)).toEqual(['Quartier', 'Surface, en m²', 'Étage', 'État']);
    c.estimate();
    expect(api.estimateRequest).not.toHaveBeenCalled();
    expect(c.surfaceError()).toBe('Indiquez la surface pour estimer ce bien.');

    api.estimateRequest.mockReturnValue(of(GOOD));
    c.district = ' Malabata ';
    c.surface = 92;
    c.floorBand = 'LOW';
    c.estimate();
    expect(api.estimateRequest).toHaveBeenCalledWith(7, { floorBand: 'LOW', condition: '', surface: 92, district: 'Malabata' });
  });

  it('estimates, shows the range with the mention, and hands the range over on request', () => {
    const fixture = create(page());
    const taken: TakenRange[] = [];
    fixture.componentInstance.rangeTaken.subscribe(r => taken.push(r));
    api.estimateRequest.mockReturnValue(of(GOOD));

    click(fixture, 'Estimer ce bien');
    fixture.detectChanges();

    expect(api.estimateRequest).toHaveBeenCalledWith(7, { floorBand: '', condition: '' });
    expect(textOf(fixture)).toContain('Fourchette de prix, en MAD');
    expect(textOf(fixture)).toContain('1 320 000Basse');
    expect(textOf(fixture)).toContain('1 440 000Médiane');
    expect(textOf(fixture)).toContain('1 560 000Haute');
    expect(textOf(fixture)).toContain('Fiabilité Bonne');
    expect(textOf(fixture)).toContain('9 annonces comparables dans le quartier Malabata · règles version 1');
    expect(textOf(fixture)).toContain('Calculé sur des prix affichés, pas sur des prix de vente.');
    expect(textOf(fixture)).toContain('Le propriétaire ne lit rien de cette estimation tant que vous n’avez pas envoyé votre proposition.');
    expect(buttons(fixture)).toEqual(['Estimer à nouveau', 'Reprendre la fourchette', 'Aperçu de l’avis de valeur en PDF']);
    expect(taken).toEqual([]);

    click(fixture, 'Reprendre la fourchette');
    fixture.detectChanges();

    expect(taken).toEqual([{ valuationId: 9, low: 1320000, high: 1560000 }]);
    expect(textOf(fixture)).toContain('Fourchette reprise dans votre proposition. Vous pouvez encore changer les montants.');
  });

  it('gives no figure under three comparables and offers to widen to the city', () => {
    const fixture = create(page({ latest: NONE, count: 1 }));

    expect(textOf(fixture)).toContain('Pas assez d’annonces comparables pour donner un chiffre.');
    expect(textOf(fixture)).toContain('Deux annonces comparables dans le quartier Malabata. Il en faut au moins trois');
    expect(textOf(fixture)).not.toContain('Basse');
    expect(buttons(fixture)).toEqual(['Estimer à nouveau', 'Élargir à la ville']);

    api.estimateRequest.mockReturnValue(of({ ...GOOD, id: 11, scope: 'CITY', comparablesCount: 5, reliability: 'LOW' }));
    click(fixture, 'Élargir à la ville');
    fixture.detectChanges();

    expect(api.estimateRequest).toHaveBeenCalledWith(7, { floorBand: 'LOW', condition: 'bon_etat', scope: 'CITY' });
    expect(textOf(fixture)).toContain('5 annonces comparables dans la ville de Tanger');
    expect(textOf(fixture)).toContain('Fiabilité Faible');
  });

  it('keeps the past estimation readable when the agent is off, without any way to estimate', () => {
    const fixture = create(page({ running: false, latest: GOOD, count: 1 }));

    expect(textOf(fixture)).toContain('Estimation du bien est éteint pour votre agence. Les estimations déjà faites restent lisibles.');
    expect(textOf(fixture)).toContain('1 440 000Médiane');
    expect(labels(fixture)).toEqual([]);
    expect(buttons(fixture)).toEqual(['Reprendre la fourchette']);
  });

  it('shows nothing when the agent is off and the request has no estimation', () => {
    const fixture = create(page({ running: false }));

    expect(textOf(fixture).trim()).toBe('');
  });

  it('shows nothing when the module is closed, without asking the server', () => {
    moduleOpen = false;
    const fixture = create(page());

    expect(api.requestPage).not.toHaveBeenCalled();
    expect(textOf(fixture).trim()).toBe('');
  });

  it('shows nothing when the server refuses the block', () => {
    const fixture = create(null);

    expect(textOf(fixture).trim()).toBe('');
  });

  it('says why the estimation failed and reloads the block when the agent was switched off meanwhile', () => {
    const fixture = create(page());
    api.estimateRequest.mockReturnValue(throwError(() => ({ status: 409, error: { detail: 'Estimation du bien est éteint pour votre agence.' } })));
    api.requestPage.mockReturnValue(of(page({ running: false })));

    click(fixture, 'Estimer ce bien');
    fixture.detectChanges();

    expect(toast.error).toHaveBeenCalledWith('Estimation du bien est éteint pour votre agence.');
    expect(api.requestPage).toHaveBeenCalledTimes(2);
    expect(textOf(fixture).trim()).toBe('');
  });

  it('opens the preview of the valuation notice, a document the agency hands over itself', () => {
    const fixture = create(page({ latest: GOOD, count: 1 }));
    const content = { valuation: GOOD };
    api.pdfContent.mockReturnValue(of(content));

    click(fixture, 'Aperçu de l’avis de valeur en PDF');

    expect(api.pdfContent).toHaveBeenCalledWith(9);
    expect(dialog.open).toHaveBeenCalledWith(ValuationPdfDialogComponent, { data: { content }, width: '720px' });
  });
});
