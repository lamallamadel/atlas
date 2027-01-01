import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AnnonceValuationPanelComponent, valuationPercent } from './annonce-valuation-panel.component';
import { Valuation, ValuationApiService, ValuationPage } from '../services/valuation-api.service';
import { DsDialogService, DsToastService } from '../design-system';
import { ValuationPdfDialogComponent } from './valuation-pdf-dialog.component';

const GOOD: Valuation = {
  id: 9, annonceId: 7, createdAt: '2026-12-28T10:35:00', createdByName: 'Youssef El Amrani', rulesVersion: 1,
  category: 'Appartement', transaction: 'SALE', city: 'Tanger', district: 'Malabata', surface: 100,
  floorBand: 'HIGH_LIFT', condition: 'bon_etat', scope: 'DISTRICT', comparablesCount: 9,
  low: 1320000, median: 1440000, high: 1560000, pricePerM2: 14400, currency: 'MAD', reliability: 'GOOD',
  corrections: [
    { code: 'SURFACE', percent: -0.5, reference: 98 },
    { code: 'FLOOR', percent: 1.5, value: 'HIGH_LIFT' },
    { code: 'CONDITION', percent: 0, value: 'bon_etat' },
  ],
  comparables: [
    { district: 'Malabata', surface: 96, pricePerM2: 14900, own: true, annonceId: 4, title: 'Appartement, Malabata' },
    { district: 'Malabata', surface: 104, pricePerM2: 14100, own: false },
    { district: 'Malabata', surface: 88, pricePerM2: 15200, own: false },
  ],
};
const NONE: Valuation = {
  ...GOOD, id: 10, comparablesCount: 2, low: null, median: null, high: null, pricePerM2: null, reliability: null,
  corrections: [], comparables: GOOD.comparables.slice(1),
};
const PLAIN = 'Le bien est estimé entre 1\u00a0320\u00a0000 et 1\u00a0560\u00a0000 MAD, avec une médiane de 1\u00a0440\u00a0000 MAD.';
const WITH_TEXT: Valuation = { ...GOOD, pitch: PLAIN, pitchByAi: false, pitchRejection: null };
const CITY: Valuation = { ...GOOD, id: 11, scope: 'CITY', comparablesCount: 5, reliability: 'LOW' };
const DEFAULTS = { category: 'Appartement', transaction: 'SALE' as const, city: 'Tanger', district: 'Malabata', surface: 100, floorBand: 'HIGH_LIFT' as const, condition: 'bon_etat' };

const page = (over: Partial<ValuationPage> = {}): ValuationPage => ({ running: true, readable: true, defaults: DEFAULTS, latest: null, count: 0, ...over });

describe('AnnonceValuationPanelComponent', () => {
  let api: { page: ReturnType<typeof vi.fn>; estimate: ReturnType<typeof vi.fn>; pdfContent: ReturnType<typeof vi.fn> };
  let dialog: { open: ReturnType<typeof vi.fn> };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn>; info: ReturnType<typeof vi.fn> };

  function create(p: ValuationPage) {
    api.page.mockReturnValue(of(p));
    const fixture = TestBed.createComponent(AnnonceValuationPanelComponent);
    fixture.componentRef.setInput('annonceId', 7);
    fixture.detectChanges();
    return fixture;
  }

  const textOf = (fixture: { nativeElement: HTMLElement }) => (fixture.nativeElement.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const buttons = (fixture: { nativeElement: HTMLElement }) =>
    Array.from(fixture.nativeElement.querySelectorAll('button')).map(b => (b.textContent ?? '').trim());
  const click = (fixture: { nativeElement: HTMLElement }, label: string) =>
    Array.from(fixture.nativeElement.querySelectorAll('button')).find(b => (b.textContent ?? '').trim() === label)!.click();
  const rows = (fixture: { nativeElement: HTMLElement }) =>
    Array.from(fixture.nativeElement.querySelectorAll('tbody tr')).map(tr =>
      Array.from(tr.querySelectorAll('td')).map(td => (td.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ').trim()));

  beforeEach(() => {
    api = { page: vi.fn(), estimate: vi.fn(), pdfContent: vi.fn() };
    dialog = { open: vi.fn() };
    toast = { success: vi.fn(), error: vi.fn(), info: vi.fn() };
    TestBed.configureTestingModule({
      imports: [AnnonceValuationPanelComponent],
      providers: [provideRouter([]), { provide: ValuationApiService, useValue: api }, { provide: DsToastService, useValue: toast }, { provide: DsDialogService, useValue: dialog }],
    });
  });

  it('fills the form from the annonce and says that nothing has been estimated yet', () => {
    const fixture = create(page());
    const c = fixture.componentInstance;

    expect(api.page).toHaveBeenCalledWith(7);
    expect([c.category, c.transaction, c.city, c.district, c.surface, c.floorBand, c.condition])
      .toEqual(['APARTMENT', 'SALE', 'Tanger', 'Malabata', 100, 'HIGH_LIFT', 'bon_etat']);
    expect(textOf(fixture)).toContain('Le bien');
    expect(textOf(fixture)).toContain('Aucune estimation pour cette annonce');
    expect(buttons(fixture)).toContain('Estimer ce bien');
    expect(fixture.nativeElement.querySelector('table')).toBeNull();
  });

  it('shows the range, the reliability, the corrections and the rules version (CA-AGT-041)', () => {
    const fixture = create(page({ latest: GOOD, count: 1 }));
    const text = textOf(fixture);

    expect(text).toContain('Fiabilité Bonne');
    expect(text).toContain('9 comparables dans le quartier');
    expect(text).toContain('Fourchette de prix, en MAD');
    expect(text).toContain('1 320 000');
    expect(text).toContain('1 440 000');
    expect(text).toContain('1 560 000');
    expect(text).toContain('14 400 MAD par m²');
    expect(text).toContain('Calculé sur des prix affichés, pas sur des prix de vente.');
    expect(text).toContain('100 m² pour une médiane de 98 m² : − 0,5 %');
    expect(text).toContain('4e et plus, avec ascenseur : + 1,5 %');
    expect(text).toContain('Bon état : aucune correction');
    expect(text).toContain('Règles version 1 · 9 comparables gardés avec l’estimation');
    expect(text).toContain('par Youssef El Amrani');
  });

  it('shows only the district, the surface and the price per square metre of another advertiser (CA-AGT-044)', () => {
    const fixture = create(page({ latest: GOOD, count: 1 }));

    expect(Array.from(fixture.nativeElement.querySelectorAll('thead th')).map(th => (th as HTMLElement).textContent!.trim()))
      .toEqual(['Quartier', 'Surface', 'Prix au m²', 'Annonceur']);
    expect(rows(fixture)).toEqual([
      ['Malabata', '96 m²', '14 900 MAD', 'Votre agence'],
      ['Malabata', '104 m²', '14 100 MAD', 'Autre annonceur'],
      ['Malabata', '88 m²', '15 200 MAD', 'Autre annonceur'],
    ]);
    // Seule l'annonce de l'agence mène quelque part.
    const links = Array.from(fixture.nativeElement.querySelectorAll('tbody a')) as HTMLAnchorElement[];
    expect(links.map(a => a.getAttribute('href'))).toEqual(['/pro/annonces/4']);
    expect(textOf(fixture)).toContain('Pour une annonce d’un autre annonceur, Atlas ne montre que le quartier, la surface et le prix au m².');
  });

  it('shows the text built without a model and says so', () => {
    const fixture = create(page({ latest: WITH_TEXT, count: 1 }));
    const text = textOf(fixture);

    expect(text).toContain('Argumentaire');
    expect(text).toContain('Texte sans IA');
    expect(text).toContain('Le bien est estimé entre 1 320 000 et 1 560 000 MAD, avec une médiane de 1 440 000 MAD.');
    expect(text).toContain('Texte construit par Atlas à partir du calcul, sans appel à un modèle.');
    expect(text).not.toContain('Rédigé par l’IA');
    expect(text).not.toContain('a été écarté');
  });

  it('says that the model wrote the text, never a figure', () => {
    const fixture = create(page({ latest: { ...WITH_TEXT, pitch: 'Un bien bien placé à Malabata.', pitchByAi: true }, count: 1 }));
    const text = textOf(fixture);

    expect(text).toContain('Rédigé par l’IA à partir du calcul');
    expect(text).toContain('Un bien bien placé à Malabata.');
    expect(text).toContain('L’IA rédige le texte, jamais un chiffre : chaque montant vient du calcul.');
    expect(text).not.toContain('Texte sans IA');
  });

  it('says why the text of the model was discarded and keeps the text without a model (CA-AGT-045)', () => {
    const shown = (rejection: Valuation['pitchRejection']) => {
      const fixture = create(page({ latest: { ...WITH_TEXT, pitchRejection: rejection }, count: 1 }));
      const text = textOf(fixture);
      expect(text).toContain('Texte sans IA');
      expect(text).toContain('Le bien est estimé entre 1 320 000');
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        imports: [AnnonceValuationPanelComponent],
        providers: [provideRouter([]), { provide: ValuationApiService, useValue: api }, { provide: DsToastService, useValue: toast }, { provide: DsDialogService, useValue: dialog }],
      });
      return text;
    };

    expect(shown('AMOUNT')).toContain('Le texte de l’IA a été écarté : il citait un montant absent du calcul. Le texte sans IA est gardé.');
    expect(shown('ADVERTISER')).toContain('Le texte de l’IA a été écarté : il citait un autre annonceur. Le texte sans IA est gardé.');
    expect(shown('CONTACT')).toContain('Le texte de l’IA a été écarté : il contenait un lien, une adresse ou un numéro de téléphone. Le texte sans IA est gardé.');
    expect(shown('LENGTH')).toContain('Le texte de l’IA a été écarté : il était trop long. Le texte sans IA est gardé.');
  });

  it('opens the preview of the PDF with what the server gives for it', () => {
    const fixture = create(page({ latest: WITH_TEXT, count: 1 }));
    const content = { valuation: WITH_TEXT, annonceTitle: 'Appartement 3 pièces, Malabata', agency: { name: 'Agence du Détroit' } };
    api.pdfContent.mockReturnValue(of(content));

    click(fixture, 'Aperçu de l’avis de valeur en PDF');

    expect(api.pdfContent).toHaveBeenCalledWith(9);
    expect(dialog.open).toHaveBeenCalledWith(ValuationPdfDialogComponent, expect.objectContaining({ data: { content } }));
  });

  it('says so when the preview cannot be prepared, and opens nothing', () => {
    const fixture = create(page({ latest: WITH_TEXT, count: 1 }));
    api.pdfContent.mockReturnValue(throwError(() => ({ status: 409, error: { detail: 'VALUATION_NO_FIGURE: cette estimation n’a pas de chiffre.' } })));

    click(fixture, 'Aperçu de l’avis de valeur en PDF');

    expect(toast.error).toHaveBeenCalledWith('cette estimation n’a pas de chiffre.');
    expect(dialog.open).not.toHaveBeenCalled();
    expect(fixture.componentInstance.opening()).toBe(false);
  });

  it('offers no PDF without a figure', () => {
    const fixture = create(page({ latest: NONE, count: 1 }));

    expect(buttons(fixture)).not.toContain('Aperçu de l’avis de valeur en PDF');
    expect(textOf(fixture)).not.toContain('Argumentaire');
  });

  it('gives no figure under three comparables and offers to widen to the city (CA-AGT-042)', () => {
    const fixture = create(page({ latest: NONE, count: 1 }));
    const text = textOf(fixture);

    expect(text).toContain('Pas assez d’annonces comparables pour donner un chiffre.');
    expect(text).toContain('Deux annonces comparables dans le quartier Malabata. Il en faut au moins trois');
    expect(text).not.toContain('Fiabilité');
    expect(text).not.toContain('Fourchette');
    expect(text).not.toContain('Médiane');

    api.estimate.mockReturnValue(of(CITY));
    click(fixture, 'Élargir à la ville');
    fixture.detectChanges();

    expect(api.estimate).toHaveBeenCalledWith(7, expect.objectContaining({ scope: 'CITY', city: 'Tanger', surface: 100 }));
    expect(textOf(fixture)).toContain('Fiabilité Faible');
    expect(textOf(fixture)).toContain('5 comparables : calcul à l’échelle de la ville');
    expect(buttons(fixture)).not.toContain('Élargir à la ville');
  });

  it('sends what the agent confirmed and shows the estimation that comes back', () => {
    const fixture = create(page());
    const c = fixture.componentInstance;
    c.surface = 120;
    c.floorBand = '';
    c.district = ' Iberia ';
    api.estimate.mockReturnValue(of(GOOD));

    c.estimate();
    fixture.detectChanges();

    expect(api.estimate).toHaveBeenCalledWith(7, {
      category: 'APARTMENT', transaction: 'SALE', city: 'Tanger', district: 'Iberia', surface: 120, floorBand: '', condition: 'bon_etat',
    });
    expect(toast.success).toHaveBeenCalledWith('Estimation calculée. Ses comparables et la version des règles sont gardés.');
    expect(textOf(fixture)).toContain('Fiabilité Bonne');
  });

  it('says so without a success when the estimation has no figure', () => {
    const fixture = create(page());
    api.estimate.mockReturnValue(of(NONE));

    fixture.componentInstance.estimate();

    expect(toast.success).not.toHaveBeenCalled();
    expect(toast.info).toHaveBeenCalledWith('Pas assez d’annonces comparables pour donner un chiffre.');
  });

  it('asks for the surface before anything is sent', () => {
    const fixture = create(page({ defaults: { ...DEFAULTS, surface: null } }));

    fixture.componentInstance.estimate();
    fixture.detectChanges();

    expect(api.estimate).not.toHaveBeenCalled();
    expect(textOf(fixture)).toContain('Indiquez la surface pour estimer ce bien.');

    fixture.componentInstance.surface = 0;
    fixture.componentInstance.estimate();
    expect(api.estimate).not.toHaveBeenCalled();
  });

  it('keeps the last estimation readable and hides the form when the agent is off (CA-AGT-047)', () => {
    const fixture = create(page({ running: false, latest: GOOD, count: 1 }));
    const text = textOf(fixture);

    expect(text).toContain('Estimation du bien est éteint pour votre agence. Les estimations déjà faites restent lisibles.');
    expect(text).toContain('Dernière estimation');
    expect(text).toContain('1 440 000');
    expect(buttons(fixture)).not.toContain('Estimer ce bien');
    expect(buttons(fixture)).not.toContain('Aperçu de l’avis de valeur en PDF');
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
  });

  it('does not offer to widen when the agent is off', () => {
    const fixture = create(page({ running: false, latest: NONE, count: 1 }));

    expect(textOf(fixture)).toContain('Pas assez d’annonces comparables pour donner un chiffre.');
    expect(buttons(fixture)).toEqual([]);
  });

  it('tells an agent that the estimation of a colleague is not his to read', () => {
    const fixture = create(page({ readable: false, defaults: null }));

    expect(textOf(fixture)).toContain('L’estimation de cette annonce est visible par son agent, un manager ou l’administrateur.');
    expect(buttons(fixture)).toEqual([]);
  });

  it('shows what the server answered when it refuses, and reads again when the agent went off', () => {
    const fixture = create(page());
    api.estimate.mockReturnValue(throwError(() => ({ status: 409, error: { detail: 'AGENT_OFF: Estimation du bien est éteint pour votre agence.' } })));
    api.page.mockReturnValue(of(page({ running: false })));

    fixture.componentInstance.estimate();
    fixture.detectChanges();

    expect(toast.error).toHaveBeenCalledWith('Estimation du bien est éteint pour votre agence.');
    expect(api.page).toHaveBeenCalledTimes(2);
    expect(buttons(fixture)).not.toContain('Estimer ce bien');
  });

  it('offers to try again when the estimation cannot be read', () => {
    api.page.mockReturnValue(throwError(() => ({ status: 500 })));
    const fixture = TestBed.createComponent(AnnonceValuationPanelComponent);
    fixture.componentRef.setInput('annonceId', 7);
    fixture.detectChanges();

    expect(textOf(fixture)).toContain('L’estimation n’a pas pu être chargée.');
    api.page.mockReturnValue(of(page()));
    click(fixture, 'Réessayer');
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Le bien');
  });

  it('writes a percentage with its sign, and nothing for zero', () => {
    expect(valuationPercent(0).replace(/[\u00a0\u202f]/g, ' ')).toBe('aucune correction');
    expect(valuationPercent(-5).replace(/[\u00a0\u202f]/g, ' ')).toBe('− 5 %');
    expect(valuationPercent(1.5).replace(/[\u00a0\u202f]/g, ' ')).toBe('+ 1,5 %');
  });
});
