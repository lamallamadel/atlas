import { TestBed } from '@angular/core/testing';
import { ValuationPdfService } from './valuation-pdf.service';
import { ValuationPdfModel } from '../utils/valuation-pdf';

const MODEL: ValuationPdfModel = {
  filename: 'avis-de-valeur-9.pdf',
  agencyName: 'Agence du Détroit',
  logo: null,
  color: '#1b4d3e',
  heading: 'Avis de valeur · 28/12/2026',
  title: 'Appartement 3 pièces, Malabata',
  property: '100 m² · 4e et plus, avec ascenseur · Bon état · Malabata, Tanger',
  rangeHead: ['Fourchette basse', 'Médiane', 'Fourchette haute', 'Prix au m²'],
  rangeRow: ['1\u202f320\u202f000 MAD', '1\u202f440\u202f000 MAD', '1\u202f560\u202f000 MAD', '14\u202f400 MAD'],
  pitch: 'Le bien est estimé entre 1\u00a0320\u00a0000 et 1\u00a0560\u00a0000 MAD.',
  comparablesTitle: 'Annonces comparables (2)',
  comparablesHead: ['Quartier', 'Surface', 'Prix au m²'],
  comparablesRows: [['Malabata', '96 m²', '14\u202f900 MAD'], ['Malabata', '104 m²', '14\u202f100 MAD']],
  mention: 'Calculé sur des prix affichés, pas sur des prix de vente.',
  basis: 'Fiabilité Bonne : 9 comparables dans le quartier. Règles version 1.',
  contact: 'Agence du Détroit, Tanger',
};

/** Les vraies bibliothèques, sans simulation : une mise à jour qui change leur API casse ce test. */
describe('ValuationPdfService', () => {
  let service: ValuationPdfService;
  /** Ce que le fichier écrit, tel que `jspdf` le code : Latin-1, parenthèses échappées. */
  const written = async (model: ValuationPdfModel) => (await service.build(model)).output();

  beforeEach(() => {
    TestBed.configureTestingModule({});
    service = TestBed.inject(ValuationPdfService);
  });

  it('writes the agency, the property, the range, the text, the comparables and the mention (CA-AGT-044)', async () => {
    const pdf = await written(MODEL);

    expect(pdf).toContain('Agence du D\u00e9troit');
    expect(pdf).toContain('Avis de valeur');
    expect(pdf).toContain('Appartement 3 pi\u00e8ces, Malabata');
    expect(pdf).toContain('1 440 000 MAD');
    expect(pdf).toContain('Le bien est estim\u00e9 entre 1 320 000 et 1 560 000 MAD.');
    expect(pdf).toContain('Annonces comparables \\(2\\)');
    expect(pdf).toContain('14 900 MAD');
    expect(pdf).toContain('Calcul\u00e9 sur des prix affich\u00e9s, pas sur des prix de vente.');
    expect(pdf).toContain('R\u00e8gles version 1.');
  });

  it('writes nothing but the sheet: no other advertiser, no link (CA-AGT-043)', async () => {
    const pdf = await written(MODEL);

    expect(pdf).not.toContain('Autre annonceur');
    expect(pdf).not.toContain('Votre agence');
    expect(pdf).not.toContain('http');
    expect(pdf).not.toContain('/URI');
  });

  it('builds the file for an agency with no name on record', async () => {
    const pdf = await written({ ...MODEL, agencyName: '', contact: '' });

    expect(pdf.startsWith('%PDF-')).toBe(true);
    expect(pdf).not.toContain('Agence du D\u00e9troit');
    expect(pdf).toContain('Appartement 3 pi\u00e8ces, Malabata');
  });

  it('keeps the name alone for a logo it cannot read, and still builds the file', async () => {
    const pdf = await written({ ...MODEL, logo: 'data:image/svg+xml;base64,PHN2Zy8+' });
    expect(pdf).toContain('Agence du D\u00e9troit');
    expect(pdf).not.toContain('/Subtype /Image');

    const broken = await written({ ...MODEL, logo: 'data:image/png;base64,AAAA' });
    expect(broken).toContain('Agence du D\u00e9troit');
  });

  it('draws the logo of the agency when it is a PNG', async () => {
    const png = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==';
    const pdf = await written({ ...MODEL, logo: png });
    expect(pdf).toContain('/Subtype /Image');
  });

  it('saves the file under its name', async () => {
    const { jsPDF } = await import('jspdf');
    const api = jsPDF.API as unknown as Record<string, unknown>;
    let name = '';
    api['save'] = function (file: string) { name = file; };
    await service.download(MODEL);
    delete api['save'];
    expect(name).toBe('avis-de-valeur-9.pdf');
  });
});
