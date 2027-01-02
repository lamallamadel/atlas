import type { DossierMandateTermsView, MandateConditions, MandateFees, MandatePricing } from '../services/dossier-mandate-terms-api.service';
import { conditionFacts, feesFact, feesOf, marketNote, positionNote, pricingFacts, pricingGauge, sellerNetFact } from './dossier-mandate-terms-view';

const flat = (s: string) => s.replace(/\s+/g, ' ');

const pricing = (over: Partial<MandatePricing> = {}): MandatePricing => ({
  estimateLow: 2317000, estimateHigh: 2583000, estimateSource: 'DOSSIER', priceOnHighPercent: 94.9, position: 'WITHIN', gapPercent: null,
  marketGap: null, marketWellAbove: false, updatedAt: '2026-12-30T10:00:00', updatedBy: 'Amine Tazi', ...over,
});
const sale = (over: Partial<DossierMandateTermsView> = {}, p: Partial<MandatePricing> = {}): DossierMandateTermsView => ({
  dossierId: 12, kind: 'SALE', price: 2450000, priceSource: 'LISTING', currency: 'MAD', listingId: 7, pricing: pricing(p), conditions: null, ...over,
});
const conditions = (over: Partial<MandateConditions> = {}): MandateConditions => ({
  editable: true, monthlyCharges: null, chargesIncluded: null, depositMonths: null, depositAmount: null, minLeaseMonths: null, availableFrom: null, ...over,
});
const SELLER_PAYS = { commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER' };

describe('dossier-mandate-terms-view (SF-03 EX-CRM-070 à 074)', () => {
  it('net vendeur : le prix moins les honoraires à la charge du vendeur, hors impôts et frais de notaire', () => {
    const fact = sellerNetFact(sale(), SELLER_PAYS)!;
    expect(flat(fact.value)).toBe('2 388 750 MAD');
    expect(flat(fact.note!)).toBe('Après 61 250 MAD d’honoraires à sa charge, hors impôts et frais de notaire.');
  });

  it('net vendeur : honoraires partagés, la moitié ; à la charge de l’acquéreur, rien à retirer', () => {
    expect(flat(sellerNetFact(sale(), { ...SELLER_PAYS, commissionPayer: 'SHARED' })!.value)).toBe('2 419 375 MAD');
    const buyer = sellerNetFact(sale(), { ...SELLER_PAYS, commissionPayer: 'BUYER' })!;
    expect(flat(buyer.value)).toBe('2 450 000 MAD');
    expect(buyer.note).toBe('Sans honoraires à sa charge, hors impôts et frais de notaire.');
  });

  it('net vendeur : sans prix, il se calcule sur le milieu de l’estimation et le dit', () => {
    const fact = sellerNetFact(sale({ price: null, priceSource: null }), SELLER_PAYS)!;
    expect(flat(fact.value)).toBe('2 388 750 MAD');
    expect(flat(fact.note!)).toBe('Sur le milieu de l’estimation, après 61 250 MAD d’honoraires à sa charge, hors impôts et frais de notaire.');
  });

  it('net vendeur : absent quand les honoraires ne sont pas enregistrés (mandat papier ou verbal)', () => {
    expect(sellerNetFact(sale(), null)).toBeNull();
    expect(sellerNetFact(sale(), { commissionKind: null, commissionValue: null, commissionPayer: null })).toBeNull();
    expect(sellerNetFact(sale({ price: null }, { estimateLow: null, estimateHigh: null }), SELLER_PAYS)).toBeNull();
  });

  describe('honoraires d’un mandat conclu hors d’Atlas (EX-CRM-086)', () => {
    const fees = (over: Partial<MandateFees> = {}): MandateFees => ({
      commissionKind: 'PERCENT', commissionValue: 5, commissionPayer: 'SELLER', source: 'DOSSIER', editable: true,
      updatedAt: '2027-01-12T09:00:00', updatedBy: 'Amine Tazi', ...over,
    });
    const NONE = fees({ commissionKind: null, commissionValue: null, commissionPayer: null, source: null, updatedAt: null, updatedBy: null });

    it('CA-CRM-48 : saisis dans le dossier, ils donnent le net vendeur d’un mandat papier', () => {
      const t = sale({ fees: fees() });
      expect(pricingFacts(t, null).map(f => [f.label, flat(f.value)])).toEqual([
        ['Prix affiché', '2 450 000 MAD'],
        ['Honoraires', '5 % · Propriétaire'],
        ['Net vendeur', '2 327 500 MAD'],
        ['Estimation de l’agence', '2 317 000 MAD à 2 583 000 MAD'],
      ]);
      expect(feesFact(t)!.note).toBe('Saisis dans le dossier : le mandat a été conclu hors d’Atlas.');
      expect(flat(sellerNetFact(t, null)!.note!)).toBe('Après 122 500 MAD d’honoraires à sa charge, hors impôts et frais de notaire.');
    });

    it('un montant fixe partagé : la moitié à la charge du vendeur', () => {
      const t = sale({ fees: fees({ commissionKind: 'FLAT', commissionValue: 60000, commissionPayer: 'SHARED' }) });
      expect(flat(feesFact(t)!.value)).toBe('60 000 MAD · Partagée');
      expect(flat(sellerNetFact(t, null)!.value)).toBe('2 420 000 MAD');
    });

    it('ceux que le serveur donne priment sur ceux du mandat de la fiche ; sans eux, ceux de la fiche servent', () => {
      expect(feesOf(sale({ fees: fees() }), SELLER_PAYS)).toEqual(expect.objectContaining({ commissionValue: 5 }));
      expect(feesOf(sale({ fees: NONE }), SELLER_PAYS)).toBe(SELLER_PAYS);
      expect(feesOf(sale(), SELLER_PAYS)).toBe(SELLER_PAYS);
    });

    it('mandat signé sur Atlas : le net vendeur se calcule, sans répéter les honoraires de la carte du mandat', () => {
      const t = sale({ fees: fees({ commissionValue: 2.5, source: 'MANDATE', editable: false, updatedAt: null, updatedBy: null }) });
      expect(feesFact(t)).toBeNull();
      expect(pricingFacts(t, null).map(f => f.label)).toEqual(['Prix affiché', 'Net vendeur', 'Estimation de l’agence']);
    });

    it('pas encore saisis : ni honoraires ni net vendeur', () => {
      const t = sale({ fees: NONE });
      expect(feesFact(t)).toBeNull();
      expect(sellerNetFact(t, null)).toBeNull();
    });
  });

  it('faits d’une vente : prix affiché ou demandé selon sa source, net vendeur, fourchette', () => {
    expect(pricingFacts(sale(), SELLER_PAYS).map(f => [f.label, flat(f.value)])).toEqual([
      ['Prix affiché', '2 450 000 MAD'],
      ['Net vendeur', '2 388 750 MAD'],
      ['Estimation de l’agence', '2 317 000 MAD à 2 583 000 MAD'],
    ]);
    expect(pricingFacts(sale({ priceSource: 'PROPERTY' }), null).map(f => f.label)).toEqual(['Prix demandé', 'Estimation de l’agence']);
  });

  it('estimation reprise de la proposition acceptée : la carte le dit ; une seule valeur, pas de fourchette', () => {
    const fromProposal = pricingFacts(sale({}, { estimateSource: 'PROPOSAL' }), null).at(-1)!;
    expect(fromProposal.note).toBe('Celle de la proposition que le propriétaire a acceptée.');
    expect(pricingFacts(sale({}, { estimateSource: 'DOSSIER' }), null).at(-1)!.note).toBeUndefined();
    expect(flat(pricingFacts(sale({}, { estimateLow: 2500000, estimateHigh: 2500000 }), null).at(-1)!.value)).toBe('2 500 000 MAD');
  });

  it('jauge : dans la fourchette, au-dessus (alerte), en dessous ; plafonnée à 100', () => {
    expect(pricingGauge(sale())).toEqual({
      label: 'Prix affiché sur l’estimation haute', value: '94,9 %', percent: 94.9, variant: 'success', note: 'Dans la fourchette de l’estimation.',
    });
    const above = pricingGauge(sale({}, { position: 'ABOVE', priceOnHighPercent: 105.1, gapPercent: 5.1 }))!;
    expect([above.percent, above.variant, above.value]).toEqual([100, 'warning', '105,1 %']);
    expect(above.note).toBe('5,1 % au-dessus de l’estimation haute : à revoir si les visites ne donnent pas d’offre.');
    const below = pricingGauge(sale({ priceSource: 'PROPERTY' }, { position: 'BELOW', priceOnHighPercent: 85.2, gapPercent: 5 }))!;
    expect([below.label, below.variant, below.note]).toEqual(['Prix demandé sur l’estimation haute', 'success', '5 % sous l’estimation basse.']);
  });

  it('jauge absente tant que le prix ou l’estimation manque', () => {
    expect(pricingGauge(sale({}, { position: null, priceOnHighPercent: null }))).toBeNull();
    expect(pricingGauge(sale({ pricing: null }))).toBeNull();
    expect(positionNote(pricing({ position: null }))).toBe('');
  });

  it('repère de prix : le chiffre de la suggestion, arrondi à l’entier ; absent sans repère', () => {
    expect(marketNote(pricing({ marketGap: 0.2 }))).toBe('Repère de prix : 20 % au-dessus du prix au m² des annonces comparables.');
    expect(marketNote(pricing({ marketGap: -0.084 }))).toBe('Repère de prix : 8 % sous le prix au m² des annonces comparables.');
    expect(marketNote(pricing({ marketGap: 0.004 }))).toBe('Repère de prix : au prix au m² des annonces comparables.');
    expect(marketNote(pricing())).toBe('');
    expect(marketNote(null)).toBe('');
  });

  it('conditions de location : charges, dépôt en mois et en dirhams, durée minimale, disponibilité', () => {
    const facts = conditionFacts(conditions({
      monthlyCharges: 500, chargesIncluded: false, depositMonths: 2, depositAmount: 17000, minLeaseMonths: 12, availableFrom: '2027-01-20',
    }));
    expect(facts.map(f => [f.label, flat(f.value)])).toEqual([
      ['Charges', '500 MAD / mois, en sus du loyer'],
      ['Dépôt de garantie', '2 mois (17 000 MAD)'],
      ['Durée minimale du bail', '12 mois'],
      ['Disponible à partir du', '20 janvier 2027'],
    ]);
  });

  it('conditions de location : charges comprises sans montant, aucun dépôt, rien d’autre', () => {
    expect(conditionFacts(conditions({ chargesIncluded: true, depositMonths: 0 })).map(f => [f.label, f.value])).toEqual([
      ['Charges', 'Comprises dans le loyer'],
      ['Dépôt de garantie', 'Aucun'],
    ]);
    expect(conditionFacts(conditions({ chargesIncluded: false })).map(f => f.value)).toEqual(['En sus du loyer']);
    expect(flat(conditionFacts(conditions({ monthlyCharges: 300 }))[0].value)).toBe('300 MAD / mois');
    expect(conditionFacts(conditions())).toEqual([]);
  });
});
