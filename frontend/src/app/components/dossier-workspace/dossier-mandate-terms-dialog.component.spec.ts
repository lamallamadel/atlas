import { TestBed } from '@angular/core/testing';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DossierMandateTermsApiService, DossierMandateTermsView } from '../../services/dossier-mandate-terms-api.service';
import { DossierMandateTermsDialogComponent } from './dossier-mandate-terms-dialog.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const labels = (el: HTMLElement) => [...el.querySelectorAll('label')].map(text);

const SALE: DossierMandateTermsView = {
  dossierId: 12, kind: 'SALE', price: 2450000, priceSource: 'LISTING', currency: 'MAD', listingId: 7, conditions: null,
  pricing: { estimateLow: null, estimateHigh: null, estimateSource: null, priceOnHighPercent: null, position: null, gapPercent: null,
    marketGap: null, marketWellAbove: false, updatedAt: null, updatedBy: null },
};
const RENT: DossierMandateTermsView = {
  dossierId: 12, kind: 'RENT', price: 8500, priceSource: 'LISTING', currency: 'MAD', listingId: 7, pricing: null,
  conditions: { editable: true, monthlyCharges: null, chargesIncluded: null, depositMonths: null, depositAmount: null, minLeaseMonths: null, availableFrom: null },
};
const SAVED = { ...SALE, dossierId: 12 };

describe('DossierMandateTermsDialogComponent (SF-03 EX-CRM-070 et 073)', () => {
  function create(terms: DossierMandateTermsView, save = vi.fn(() => of(SAVED))) {
    const ref = { close: vi.fn() };
    TestBed.configureTestingModule({
      imports: [DossierMandateTermsDialogComponent],
      providers: [
        { provide: DIALOG_DATA, useValue: { dossierId: 12, terms } },
        { provide: DialogRef, useValue: ref },
        { provide: DossierMandateTermsApiService, useValue: { save } },
      ],
    });
    const fixture = TestBed.createComponent(DossierMandateTermsDialogComponent);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, c: fixture.componentInstance, ref, save };
  }

  it('vente : une fourchette, et rien d’autre ne part', () => {
    const { el, c, ref, save } = create(SALE);
    expect(labels(el)).toEqual(['Estimation basse (MAD)', 'Estimation haute (MAD)']);
    expect(text(el)).toContain('L’estimation saisie ici reste dans le dossier : le propriétaire ne la voit pas.');
    c.estimateLow = 2317000;
    c.estimateHigh = '2583000';
    c.save();
    expect(save).toHaveBeenCalledWith(12, { estimateLow: 2317000, estimateHigh: 2583000 });
    expect(ref.close).toHaveBeenCalledWith(SAVED);
  });

  describe('honoraires d’un mandat conclu hors d’Atlas (EX-CRM-086)', () => {
    const NONE = { commissionKind: null, commissionValue: null, commissionPayer: null, source: null, editable: true, updatedAt: null, updatedBy: null };
    const PAPER: DossierMandateTermsView = { ...SALE, fees: NONE };

    it('mandat papier : la fenêtre propose les honoraires ; le taux et le payeur n’apparaissent qu’une fois le mode choisi', async () => {
      const { fixture, el, c } = create(PAPER);
      expect(text(el.querySelector('ds-dialog-header'))).toContain('Estimation et honoraires');
      expect(text(el.querySelector('legend'))).toBe('Honoraires du mandat');
      expect(labels(el)).toEqual(['Estimation basse (MAD)', 'Estimation haute (MAD)', 'Honoraires']);
      // Comme à l'écran : le mode se choisit dans la liste.
      const choose = async (label: string) => {
        const select = el.querySelector<HTMLSelectElement>('fieldset select')!;
        select.selectedIndex = [...select.options].findIndex(o => text(o) === label);
        select.dispatchEvent(new Event('change', { bubbles: true }));
        fixture.detectChanges();
        await fixture.whenStable();
        fixture.detectChanges();
      };
      await fixture.whenStable();
      await choose('Pourcentage du prix');
      expect(c.commissionKind).toBe('PERCENT');
      expect(labels(el)).toEqual(['Estimation basse (MAD)', 'Estimation haute (MAD)', 'Honoraires', 'Taux (% du prix)', 'À la charge de']);
      await choose('Montant fixe');
      expect(labels(el)).toContain('Montant (MAD)');
    });

    it('CA-CRM-48 : les trois champs partent ensemble, avec l’estimation', () => {
      const { c, save } = create(PAPER);
      c.estimateLow = 2317000;
      c.estimateHigh = 2583000;
      c.commissionKind = 'PERCENT';
      c.commissionValue = '5';
      c.commissionPayer = 'SELLER';
      c.save();
      expect(save).toHaveBeenCalledWith(12, {
        estimateLow: 2317000, estimateHigh: 2583000, commissionKind: 'PERCENT', commissionValue: 5, commissionPayer: 'SELLER',
      });
    });

    it('les honoraires saisis sont repris ; « Non renseignés » les retire tous les trois', () => {
      const { c, save } = create({ ...SALE, fees: { ...NONE, commissionKind: 'FLAT', commissionValue: 60000, commissionPayer: 'SHARED', source: 'DOSSIER' } });
      expect([c.commissionKind, c.commissionValue, c.commissionPayer]).toEqual(['FLAT', 60000, 'SHARED']);
      c.commissionKind = '';
      c.save();
      expect(save).toHaveBeenCalledWith(12, { estimateLow: null, estimateHigh: null, commissionKind: null, commissionValue: null, commissionPayer: null });
    });

    it('un taux absent, nul ou au-delà de 10 %, ou un payeur manquant, ne partent pas', () => {
      const { fixture, el, c, save } = create(PAPER);
      const check = () => { c.save(); fixture.changeDetectorRef.markForCheck(); fixture.detectChanges(); };
      c.commissionKind = 'PERCENT';
      check();
      expect(c.errors()).toEqual({ commissionValue: 'Indiquez le taux des honoraires.', commissionPayer: 'Indiquez qui paie les honoraires.' });
      expect(text(el)).toContain('Indiquez qui paie les honoraires.');
      c.commissionPayer = 'BUYER';
      c.commissionValue = 0;
      check();
      expect(c.errors()).toEqual({ commissionValue: 'Les honoraires doivent être positifs.' });
      c.commissionValue = 12;
      check();
      expect(c.errors()).toEqual({ commissionValue: 'Le taux ne peut pas dépasser 10 %.' });
      c.commissionKind = 'FLAT';
      c.commissionValue = null;
      check();
      expect(c.errors()).toEqual({ commissionValue: 'Indiquez le montant des honoraires.' });
      expect(save).not.toHaveBeenCalled();
      // Un montant fixe n'a pas le plafond du taux.
      c.commissionValue = 60000;
      check();
      expect(save).toHaveBeenCalledTimes(1);
    });

    it('mandat signé sur Atlas : aucun champ d’honoraires, et rien n’en part', () => {
      const { el, c, save } = create({ ...SALE, fees: { ...NONE, commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER', source: 'MANDATE', editable: false } });
      expect(text(el.querySelector('ds-dialog-header'))).toContain('Estimation de l’agence');
      expect(labels(el)).toEqual(['Estimation basse (MAD)', 'Estimation haute (MAD)']);
      c.estimateLow = 2317000;
      c.estimateHigh = 2583000;
      c.save();
      expect(save).toHaveBeenCalledWith(12, { estimateLow: 2317000, estimateHigh: 2583000 });
    });
  });

  it('vente : l’estimation affichée est reprise ; les deux champs vidés la retirent', () => {
    const { c, save } = create({ ...SALE, pricing: { ...SALE.pricing!, estimateLow: 2317000, estimateHigh: 2583000, estimateSource: 'PROPOSAL' } });
    expect([c.estimateLow, c.estimateHigh]).toEqual([2317000, 2583000]);
    c.estimateLow = '';
    c.estimateHigh = null;
    c.save();
    expect(save).toHaveBeenCalledWith(12, { estimateLow: null, estimateHigh: null });
  });

  it('vente : une borne seule, un montant nul ou une fourchette à l’envers ne partent pas', () => {
    const { fixture, el, c, save } = create(SALE);
    c.estimateLow = 2317000;
    c.save();
    fixture.detectChanges();
    expect(text(el)).toContain('Indiquez aussi l’estimation haute.');
    c.estimateLow = 0;
    c.estimateHigh = 2583000;
    c.save();
    expect(c.errors()).toEqual({ estimateLow: 'L’estimation basse doit être un montant positif.' });
    c.estimateLow = 2600000;
    c.save();
    expect(c.errors()).toEqual({ estimateHigh: 'L’estimation haute ne peut pas être sous l’estimation basse.' });
    c.estimateLow = null;
    c.save();
    expect(c.errors()).toEqual({ estimateLow: 'Indiquez aussi l’estimation basse.' });
    expect(save).not.toHaveBeenCalled();
  });

  it('location : les champs de l’annonce, avec ses libellés ; une valeur vide part vide', () => {
    const { el, c, save } = create(RENT);
    expect(labels(el)).toEqual(['Charges mensuelles (MAD)', 'Charges comprises', 'Dépôt de garantie (mois)', 'Durée minimale (mois)', 'Disponible à partir du']);
    expect(text(el)).toContain('Ces conditions sont celles de l’annonce du bien : elles s’affichent aussi sur le portail.');
    c.monthlyCharges = '500';
    c.chargesIncluded = 'no';
    c.depositMonths = 2;
    c.availableFrom = '2027-01-20';
    c.save();
    expect(save).toHaveBeenCalledWith(12, { monthlyCharges: 500, chargesIncluded: false, depositMonths: 2, minLeaseMonths: null, availableFrom: '2027-01-20' });
  });

  it('location : les conditions lues sont reprises', () => {
    const { c } = create({ ...RENT, conditions: { editable: true, monthlyCharges: 500, chargesIncluded: true, depositMonths: 2, depositAmount: 17000, minLeaseMonths: 12, availableFrom: '2027-01-20' } });
    expect([c.monthlyCharges, c.chargesIncluded, c.depositMonths, c.minLeaseMonths, c.availableFrom]).toEqual([500, 'yes', 2, 12, '2027-01-20']);
  });

  it('location : des mois hors bornes ou des charges négatives ne partent pas', () => {
    const { c, save } = create(RENT);
    c.monthlyCharges = -1;
    c.depositMonths = 13;
    c.minLeaseMonths = 0;
    c.save();
    expect(c.errors()).toEqual({
      monthlyCharges: 'Les charges ne peuvent pas être négatives.',
      depositMonths: 'Le dépôt de garantie se compte en mois entiers, de 0 à 12.',
      minLeaseMonths: 'La durée minimale se compte en mois entiers, de 1 à 120.',
    });
    c.monthlyCharges = 0;
    c.depositMonths = 1.5;
    c.minLeaseMonths = 121;
    c.save();
    expect(Object.keys(c.errors())).toEqual(['depositMonths', 'minLeaseMonths']);
    expect(save).not.toHaveBeenCalled();
  });

  it('Entrée dans un champ enregistre ; un second appui pendant l’envoi ne rejoue rien', () => {
    const { el, c, save } = create(SALE, vi.fn(() => of(SAVED)));
    c.estimateLow = 2317000;
    c.estimateHigh = 2583000;
    const event = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true });
    el.querySelector('input')!.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
    expect(save).toHaveBeenCalledTimes(1);
    c.saving.set(true);
    c.save();
    expect(save).toHaveBeenCalledTimes(1);
  });

  it('refus du serveur : son message s’affiche, la fenêtre reste ouverte', () => {
    const save = vi.fn(() => throwError(() => ({ error: { detail: 'L’annonce du bien est archivée : elle ne se modifie plus.' } })));
    const { fixture, el, c, ref } = create(RENT, save as never);
    c.depositMonths = 2;
    c.save();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toBe('L’annonce du bien est archivée : elle ne se modifie plus.');
    expect(ref.close).not.toHaveBeenCalled();
    expect(c.saving()).toBe(false);
  });

  it('erreur sans message : la fenêtre dit ce qui a échoué', () => {
    const { fixture, el, c } = create(SALE, vi.fn(() => throwError(() => ({}))) as never);
    c.estimateLow = 1;
    c.estimateHigh = 2;
    c.save();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toBe('Estimation de l’agence : l’enregistrement a échoué.');
  });
});
