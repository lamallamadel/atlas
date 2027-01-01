import { Valuation, ValuationPdfContent } from '../services/valuation-api.service';
import { VALUATION_DISPLAYED_PRICES, pdfSafe, valuationPdfModel } from './valuation-pdf';

const VALUATION: Valuation = {
  id: 9, annonceId: 7, createdAt: '2026-12-28T10:35:00', createdByName: 'Youssef El Amrani', rulesVersion: 1,
  category: 'Appartement', transaction: 'SALE', city: 'Tanger', district: 'Malabata', surface: 100,
  floorBand: 'HIGH_LIFT', condition: 'bon_etat', scope: 'DISTRICT', comparablesCount: 9,
  low: 1320000, median: 1440000, high: 1560000, pricePerM2: 14400, currency: 'MAD', reliability: 'GOOD',
  corrections: [],
  comparables: [
    { district: 'Malabata', surface: 96, pricePerM2: 14900, own: true, annonceId: 4321, title: 'Duplex vue mer, réf. interne' },
    { district: 'Malabata', surface: 104, pricePerM2: 14100, own: false },
    { district: null, surface: 88, pricePerM2: 15200, own: false },
  ],
  pitch: 'Le bien est estimé entre 1\u00a0320\u00a0000 et 1\u00a0560\u00a0000 MAD.',
  pitchByAi: false,
};
const CONTENT: ValuationPdfContent = {
  valuation: VALUATION,
  annonceTitle: 'Appartement 3 pièces, Malabata',
  agency: { name: 'Agence du Détroit', brandColor: '#1B4D3E', addressLine: '12 avenue Mohammed VI', city: 'Tanger', phone: '05 39 00 00 00', email: 'contact@detroit.ma', website: 'detroit.ma' },
};
const flat = (v: unknown) => JSON.stringify(v).replace(/[\u00a0\u202f]/g, ' ');

describe('avis de valeur : contenu du PDF', () => {
  it('builds the sheet from the calculation: agency, property, range, text and the mention (CA-AGT-044)', () => {
    const m = valuationPdfModel(CONTENT);

    expect(m.filename).toBe('avis-de-valeur-9.pdf');
    expect(m.agencyName).toBe('Agence du Détroit');
    expect(m.color).toBe('#1b4d3e');
    expect(m.heading).toBe('Avis de valeur · 28/12/2026');
    expect(m.title).toBe('Appartement 3 pièces, Malabata');
    expect(m.property).toBe('100 m² · 4e et plus, avec ascenseur · Bon état · Malabata, Tanger');
    expect(m.rangeHead).toEqual(['Fourchette basse', 'Médiane', 'Fourchette haute', 'Prix au m²']);
    expect(flat(m.rangeRow)).toBe(flat(['1 320 000 MAD', '1 440 000 MAD', '1 560 000 MAD', '14 400 MAD']));
    expect(m.pitch).toBe(VALUATION.pitch);
    expect(m.mention).toBe(VALUATION_DISPLAYED_PRICES);
    expect(m.mention).toBe('Calculé sur des prix affichés, pas sur des prix de vente.');
    expect(m.basis).toBe('Fiabilité Bonne : 9 comparables dans le quartier. Règles version 1.');
    expect(m.contact).toBe('Agence du Détroit, 12 avenue Mohammed VI, Tanger · 05 39 00 00 00 · contact@detroit.ma · detroit.ma');
  });

  it('keeps only the district, the surface and the price per m² of a comparable, even for the agency’s own (CA-AGT-043)', () => {
    const m = valuationPdfModel(CONTENT);

    expect(m.comparablesTitle).toBe('Annonces comparables (9)');
    expect(m.comparablesHead).toEqual(['Quartier', 'Surface', 'Prix au m²']);
    expect(flat(m.comparablesRows)).toBe(flat([['Malabata', '96 m²', '14 900 MAD'], ['Malabata', '104 m²', '14 100 MAD'], ['—', '88 m²', '15 200 MAD']]));
    const all = flat(m);
    expect(all).not.toContain('Duplex vue mer');
    expect(all).not.toContain('4321');
    expect(all).not.toContain('Autre annonceur');
    expect(all).not.toContain('http');
    expect(all).not.toContain('Youssef');
  });

  it('falls back on the Atlas colour, the type and the city, and speaks of rent for a rental', () => {
    const m = valuationPdfModel({
      valuation: { ...VALUATION, transaction: 'RENT', district: null, floorBand: null, condition: null, scope: 'CITY', reliability: 'LOW', comparablesCount: 5, pitch: null },
      annonceTitle: '  ',
      agency: { name: 'Agence du Détroit', brandColor: 'rouge', logoDataUri: 'data:image/png;base64,AAAA' },
    });

    expect(m.color).toBe('#0d2c4a');
    expect(m.logo).toBe('data:image/png;base64,AAAA');
    expect(m.title).toBe('Appartement, Tanger');
    expect(m.property).toBe('100 m² · Tanger');
    expect(m.rangeHead).toEqual(['Loyer bas', 'Loyer médian', 'Loyer haut', 'Loyer au m²']);
    expect(m.comparablesHead[2]).toBe('Loyer au m²');
    expect(m.pitch).toBe('');
    expect(m.basis).toBe('Fiabilité Faible : 5 comparables : calcul à l’échelle de la ville. Règles version 1.');
    expect(m.contact).toBe('Agence du Détroit');
  });

  it('leaves the name and the contact line empty for an agency with no name on record', () => {
    const m = valuationPdfModel({ valuation: VALUATION, annonceTitle: 'Appartement 3 pièces, Malabata', agency: { name: null } });

    expect(m.agencyName).toBe('');
    expect(m.contact).toBe('');
    expect(m.color).toBe('#0d2c4a');
    expect(m.logo).toBeNull();
  });

  it('rewrites what the PDF fonts cannot print', () => {
    expect(pdfSafe('1\u202f320\u00a0000 MAD')).toBe('1 320 000 MAD');
    expect(pdfSafe('L’étage : −\u00a00,5\u00a0% … cœur')).toBe("L'étage : - 0,5 % ... coeur");
    expect(pdfSafe('Agence الدار Tanger')).toBe('Agence Tanger');
  });
});
