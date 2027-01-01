import { TestBed } from '@angular/core/testing';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { of, throwError } from 'rxjs';
import { ValuationPdfDialogComponent } from './valuation-pdf-dialog.component';
import { Valuation, ValuationApiService, ValuationPdfContent } from '../services/valuation-api.service';
import { ValuationPdfService } from '../services/valuation-pdf.service';
import { DsToastService } from '../design-system';

const VALUATION: Valuation = {
  id: 9, annonceId: 7, createdAt: '2026-12-28T10:35:00', createdByName: 'Youssef El Amrani', rulesVersion: 1,
  category: 'Appartement', transaction: 'SALE', city: 'Tanger', district: 'Malabata', surface: 100,
  floorBand: 'HIGH_LIFT', condition: 'bon_etat', scope: 'DISTRICT', comparablesCount: 9,
  low: 1320000, median: 1440000, high: 1560000, pricePerM2: 14400, currency: 'MAD', reliability: 'GOOD',
  corrections: [],
  comparables: [
    { district: 'Malabata', surface: 96, pricePerM2: 14900, own: true, annonceId: 4321, title: 'Duplex vue mer' },
    { district: 'Malabata', surface: 104, pricePerM2: 14100, own: false },
  ],
  pitch: 'Le bien est estimé entre 1\u00a0320\u00a0000 et 1\u00a0560\u00a0000 MAD.',
};
const CONTENT: ValuationPdfContent = {
  valuation: VALUATION,
  annonceTitle: 'Appartement 3 pièces, Malabata',
  agency: { name: 'Agence du Détroit', brandColor: '#1b4d3e', city: 'Tanger' },
};

describe('ValuationPdfDialogComponent', () => {
  let api: { recordPdf: ReturnType<typeof vi.fn> };
  let pdf: { build: ReturnType<typeof vi.fn> };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn> };
  let ref: { close: ReturnType<typeof vi.fn> };
  let doc: { save: ReturnType<typeof vi.fn> };
  let order: string[];

  function create() {
    const fixture = TestBed.createComponent(ValuationPdfDialogComponent);
    fixture.detectChanges();
    return fixture;
  }
  const textOf = (fixture: { nativeElement: HTMLElement }) => (fixture.nativeElement.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const cells = (fixture: { nativeElement: HTMLElement }, table: number, selector: string) =>
    Array.from(fixture.nativeElement.querySelectorAll('table')[table].querySelectorAll(selector)).map(c => (c.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ').trim());

  beforeEach(() => {
    order = [];
    doc = { save: vi.fn(() => order.push('save')) };
    api = { recordPdf: vi.fn(() => { order.push('record'); return of({ id: 1, valuationId: 9, createdAt: '2027-01-01T10:00:00' }); }) };
    pdf = { build: vi.fn(async () => { order.push('build'); return doc; }) };
    toast = { success: vi.fn(), error: vi.fn() };
    ref = { close: vi.fn() };
    TestBed.configureTestingModule({
      imports: [ValuationPdfDialogComponent],
      providers: [
        { provide: DIALOG_DATA, useValue: { content: CONTENT } },
        { provide: DialogRef, useValue: ref },
        { provide: ValuationApiService, useValue: api },
        { provide: ValuationPdfService, useValue: pdf },
        { provide: DsToastService, useValue: toast },
      ],
    });
  });

  it('previews the sheet: the agency, the property, the range, the text and the mention (CA-AGT-044)', () => {
    const fixture = create();
    const text = textOf(fixture);

    expect(text).toContain('Avis de valeur en PDF');
    expect(text).toContain('Agence du Détroit');
    expect(text).toContain('Avis de valeur · 28/12/2026');
    expect(text).toContain('Appartement 3 pièces, Malabata');
    expect(text).toContain('100 m² · 4e et plus, avec ascenseur · Bon état · Malabata, Tanger');
    expect(cells(fixture, 0, 'thead th')).toEqual(['Fourchette basse', 'Médiane', 'Fourchette haute', 'Prix au m²']);
    expect(cells(fixture, 0, 'tbody td')).toEqual(['1 320 000 MAD', '1 440 000 MAD', '1 560 000 MAD', '14 400 MAD']);
    expect(text).toContain('Le bien est estimé entre 1 320 000 et 1 560 000 MAD.');
    expect(text).toContain('Calculé sur des prix affichés, pas sur des prix de vente.');
    expect(text).toContain('Fiabilité Bonne : 9 comparables dans le quartier. Règles version 1.');
    expect(text).toContain('Le PDF reprend le logo et les couleurs de Agence du Détroit. Il ne cite aucun autre annonceur : ni nom, ni référence, ni lien.');
  });

  it('lets the keyboard reach the two tables, which scroll on a narrow screen', () => {
    const frames = Array.from(create().nativeElement.querySelectorAll('[role="group"]')) as HTMLElement[];

    expect(frames.map(f => f.getAttribute('aria-label'))).toEqual(['Fourchette de l’estimation', 'Annonces comparables (9)']);
    expect(frames.map(f => f.tabIndex)).toEqual([0, 0]);
  });

  it('says that the file has no agency heading when the agency has no name on record', () => {
    TestBed.overrideProvider(DIALOG_DATA, { useValue: { content: { ...CONTENT, agency: { name: null } } } });
    const text = textOf(create());

    expect(text).toContain('Votre agence n’a pas de nom enregistré : le PDF sort sans en-tête d’agence. Il ne cite aucun autre annonceur : ni nom, ni référence, ni lien.');
    expect(text).not.toContain('Le PDF reprend le logo');
  });

  it('shows of a comparable its district, its surface and its price per m², and nothing else (CA-AGT-043)', () => {
    const fixture = create();

    expect(cells(fixture, 1, 'thead th')).toEqual(['Quartier', 'Surface', 'Prix au m²']);
    expect(cells(fixture, 1, 'tbody td')).toEqual(['Malabata', '96 m²', '14 900 MAD', 'Malabata', '104 m²', '14 100 MAD']);
    expect(textOf(fixture)).not.toContain('Duplex vue mer');
    expect(textOf(fixture)).not.toContain('4321');
    expect(textOf(fixture)).not.toContain('Autre annonceur');
    expect(fixture.nativeElement.querySelector('a')).toBeNull();
  });

  it('builds the file, has the download recorded, then hands the file over', async () => {
    const fixture = create();

    await fixture.componentInstance.download();

    expect(order).toEqual(['build', 'record', 'save']);
    expect(pdf.build).toHaveBeenCalledWith(fixture.componentInstance.m);
    expect(api.recordPdf).toHaveBeenCalledWith(9);
    expect(doc.save).toHaveBeenCalledWith('avis-de-valeur-9.pdf');
    expect(toast.success).toHaveBeenCalledWith('Avis de valeur téléchargé.');
    expect(ref.close).toHaveBeenCalledWith(true);
  });

  it('hands no file over when the server refuses to record it', async () => {
    api.recordPdf.mockReturnValue(throwError(() => ({ status: 409, error: { detail: 'AGENT_OFF: Estimation du bien est éteint pour votre agence.' } })));
    const fixture = create();

    await fixture.componentInstance.download();

    expect(doc.save).not.toHaveBeenCalled();
    expect(toast.error).toHaveBeenCalledWith('Estimation du bien est éteint pour votre agence.');
    expect(ref.close).not.toHaveBeenCalled();
    expect(fixture.componentInstance.busy()).toBe(false);
  });

  it('records nothing when the file cannot be built', async () => {
    pdf.build.mockRejectedValue(new Error('jspdf'));
    const fixture = create();

    await fixture.componentInstance.download();

    expect(api.recordPdf).not.toHaveBeenCalled();
    expect(toast.error).toHaveBeenCalledWith('Le PDF n’a pas pu être fabriqué. Réessayez.');
    expect(ref.close).not.toHaveBeenCalled();
  });

  it('closes without a download', () => {
    const fixture = create();
    (Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[]).find(b => (b.textContent ?? '').trim() === 'Fermer')!.click();

    expect(ref.close).toHaveBeenCalledWith(false);
    expect(api.recordPdf).not.toHaveBeenCalled();
  });
});
