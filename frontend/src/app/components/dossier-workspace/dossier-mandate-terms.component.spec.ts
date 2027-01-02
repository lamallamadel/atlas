import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService } from '../../design-system';
import { AgencyAccessService } from '../../services/agency-access.service';
import type { DossierMandateTerms } from '../../services/dossier-api.service';
import { DossierMandateTermsApiService, DossierMandateTermsView, MandateConditions, MandateFees, MandatePricing } from '../../services/dossier-mandate-terms-api.service';
import { DossierMandateTermsDialogComponent } from './dossier-mandate-terms-dialog.component';
import { DossierMandateTermsComponent } from './dossier-mandate-terms.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => text(b) === label);
const facts = (el: HTMLElement) => [...el.querySelectorAll('dl > div')].map(d => [text(d.querySelector('dt')), text(d.querySelector('dd'))]);

const pricing = (over: Partial<MandatePricing> = {}): MandatePricing => ({
  estimateLow: 2317000, estimateHigh: 2583000, estimateSource: 'DOSSIER', priceOnHighPercent: 94.9, position: 'WITHIN', gapPercent: null,
  marketGap: null, marketWellAbove: false, updatedAt: '2026-12-30T10:00:00', updatedBy: 'Amine Tazi', ...over,
});
const EMPTY = pricing({ estimateLow: null, estimateHigh: null, estimateSource: null, priceOnHighPercent: null, position: null, updatedAt: null, updatedBy: null });
const sale = (p: MandatePricing = pricing(), over: Partial<DossierMandateTermsView> = {}): DossierMandateTermsView =>
  ({ dossierId: 12, kind: 'SALE', price: 2450000, priceSource: 'LISTING', currency: 'MAD', listingId: 7, pricing: p, conditions: null, ...over });
const rent = (c: Partial<MandateConditions> = {}, over: Partial<DossierMandateTermsView> = {}): DossierMandateTermsView => ({
  dossierId: 12, kind: 'RENT', price: 8500, priceSource: 'LISTING', currency: 'MAD', listingId: 7, pricing: null,
  conditions: { editable: true, monthlyCharges: null, chargesIncluded: null, depositMonths: null, depositAmount: null, minLeaseMonths: null, availableFrom: null, ...c },
  ...over,
});
const ATLAS = { origin: 'ATLAS', commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER' } as DossierMandateTerms;
const PAPER = { origin: 'PAPER', commissionKind: null, commissionValue: null, commissionPayer: null } as DossierMandateTerms;

describe('DossierMandateTermsComponent (SF-03 EX-CRM-070 à 074)', () => {
  function create(opts: { terms?: DossierMandateTermsView; read?: unknown; mandate?: DossierMandateTerms | null; caseType?: string; readOnly?: boolean } = {}) {
    const api = { read: opts.read ?? vi.fn(() => of(opts.terms ?? sale())), save: vi.fn() };
    const closed = new Subject<unknown>();
    const dialogs = { open: vi.fn(() => ({ closed })) };
    TestBed.configureTestingModule({
      imports: [DossierMandateTermsComponent],
      providers: [
        provideRouter([]),
        { provide: DossierMandateTermsApiService, useValue: api },
        { provide: DsDialogService, useValue: dialogs },
        { provide: AgencyAccessService, useValue: { readOnly: () => opts.readOnly ?? false, reason: () => 'Abonnement en lecture seule' } },
      ],
    });
    const fixture = TestBed.createComponent(DossierMandateTermsComponent);
    fixture.componentRef.setInput('dossierId', 12);
    fixture.componentRef.setInput('caseType', opts.caseType ?? 'CRM_MANDATE_SALE');
    fixture.componentRef.setInput('mandate', opts.mandate === undefined ? ATLAS : opts.mandate);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, api, dialogs, closed };
  }

  it('vente : prix affiché, net vendeur, estimation, jauge dans la fourchette, qui a renseigné', () => {
    const { el, api } = create();
    expect(api.read).toHaveBeenCalledWith(12);
    expect(text(el.querySelector('h2'))).toBe('Prix et positionnement');
    expect(facts(el)).toEqual([
      ['Prix affiché', expect.stringMatching(/^2\s450\s000 MAD$/)],
      ['Net vendeur', expect.stringMatching(/^2\s388\s750 MAD$/)],
      ['Estimation de l’agence', expect.stringMatching(/^2\s317\s000 MAD à 2\s583\s000 MAD$/)],
    ]);
    expect(text(el)).toMatch(/Après 61\s250 MAD d’honoraires à sa charge, hors impôts et frais de notaire\./);
    const bar = el.querySelector('[role="progressbar"]')!;
    expect(bar.getAttribute('aria-label')).toBe('Prix affiché sur l’estimation haute : 94,9 %');
    expect(bar.getAttribute('aria-valuenow')).toBe('94.9');
    expect(text(el)).toContain('Dans la fourchette de l’estimation.');
    expect(text(el)).toContain('Estimation renseignée par Amine Tazi le 30 décembre 2026.');
    expect(el.querySelector('button[aria-label="Modifier l’estimation"]')).not.toBeNull();
  });

  it('vente au-dessus de l’estimation haute : jauge pleine, phrase d’alerte, repère de prix mis en avant', () => {
    const { el } = create({ terms: sale(pricing({ position: 'ABOVE', priceOnHighPercent: 105.1, gapPercent: 5.1, marketGap: 0.2, marketWellAbove: true })) });
    expect(el.querySelector('[role="progressbar"]')!.getAttribute('aria-valuenow')).toBe('100');
    const warnings = [...el.querySelectorAll('.dt-warning')].map(text);
    expect(warnings).toEqual([
      '5,1 % au-dessus de l’estimation haute : à revoir si les visites ne donnent pas d’offre.',
      'Repère de prix : 20 % au-dessus du prix au m² des annonces comparables.',
    ]);
  });

  it('repère de prix sous le seuil : écrit, sans alerte', () => {
    const { el } = create({ terms: sale(pricing({ marketGap: 0.08 })) });
    expect(text(el)).toContain('Repère de prix : 8 % au-dessus du prix au m² des annonces comparables.');
    expect(el.querySelector('.dt-warning')).toBeNull();
  });

  it('vente sans estimation : le prix, ce que la carte apporte, et le bouton pour la renseigner', () => {
    const { el } = create({ terms: sale(EMPTY), mandate: PAPER });
    expect(facts(el)).toEqual([['Prix affiché', expect.stringMatching(/^2\s450\s000 MAD$/)]]);
    expect(el.querySelector('[role="progressbar"]')).toBeNull();
    expect(text(el)).toContain('L’estimation de l’agence situe le prix : sous la fourchette, dedans ou au-dessus.');
    expect(button(el, 'Renseigner l’estimation')).toBeDefined();
    expect(button(el, 'Modifier')).toBeUndefined();
  });

  it('mandat papier : pas de net vendeur, ses honoraires ne sont pas enregistrés', () => {
    const { el } = create({ mandate: PAPER });
    expect(facts(el).map(f => f[0])).toEqual(['Prix affiché', 'Estimation de l’agence']);
  });

  describe('honoraires d’un mandat papier ou verbal (EX-CRM-086)', () => {
    const fees = (over: Partial<MandateFees> = {}): MandateFees => ({
      commissionKind: 'PERCENT', commissionValue: 5, commissionPayer: 'SELLER', source: 'DOSSIER', editable: true,
      updatedAt: '2027-01-12T09:00:00', updatedBy: 'Amine Tazi', ...over,
    });
    const NONE = fees({ commissionKind: null, commissionValue: null, commissionPayer: null, source: null, updatedAt: null, updatedBy: null });

    it('pas encore saisis : la carte dit ce qui manque et propose de modifier l’estimation et les honoraires', () => {
      const { el } = create({ terms: sale(pricing(), { fees: NONE }), mandate: PAPER });
      expect(facts(el).map(f => f[0])).toEqual(['Prix affiché', 'Estimation de l’agence']);
      expect(text(el)).toContain('Honoraires non renseignés : sans eux, le net vendeur ne se calcule pas.');
      expect(button(el, 'Modifier')!.getAttribute('aria-label')).toBe('Modifier l’estimation et les honoraires');
    });

    it('ni estimation ni honoraires : un seul bouton pour renseigner les deux', () => {
      const { el } = create({ terms: sale(EMPTY, { fees: NONE }), mandate: PAPER });
      expect(button(el, 'Renseigner l’estimation et les honoraires')).toBeDefined();
      expect(button(el, 'Modifier')).toBeUndefined();
    });

    it('CA-CRM-48 : saisis, ils s’affichent avec le net vendeur, et qui les a renseignés', () => {
      const { el } = create({ terms: sale(pricing(), { fees: fees() }), mandate: PAPER });
      expect(facts(el)).toEqual([
        ['Prix affiché', expect.stringMatching(/^2\s450\s000 MAD$/)],
        ['Honoraires', '5 % · Propriétaire'],
        ['Net vendeur', expect.stringMatching(/^2\s327\s500 MAD$/)],
        ['Estimation de l’agence', expect.stringMatching(/^2\s317\s000 MAD à 2\s583\s000 MAD$/)],
      ]);
      expect(text(el)).toContain('Honoraires renseignés par Amine Tazi le 12 janvier 2027.');
      expect(text(el)).not.toContain('Honoraires non renseignés');
    });

    it('honoraires saisis sans estimation : le bouton devient « Modifier »', () => {
      const { el } = create({ terms: sale(EMPTY, { fees: fees() }), mandate: PAPER });
      expect(button(el, 'Modifier')).toBeDefined();
      expect(facts(el).map(f => f[0])).toEqual(['Prix affiché', 'Honoraires', 'Net vendeur']);
    });

    it('mandat signé sur Atlas : rien à saisir, la carte garde ses libellés', () => {
      const { el } = create({ terms: sale(pricing(), { fees: fees({ commissionValue: 2.5, source: 'MANDATE', editable: false, updatedAt: null, updatedBy: null }) }) });
      expect(facts(el).map(f => f[0])).toEqual(['Prix affiché', 'Net vendeur', 'Estimation de l’agence']);
      expect(button(el, 'Modifier')!.getAttribute('aria-label')).toBe('Modifier l’estimation');
      expect(text(el)).not.toContain('Honoraires');
    });
  });

  it('estimation de la proposition acceptée : dite telle, sans « renseignée par »', () => {
    const { el } = create({ terms: sale(pricing({ estimateSource: 'PROPOSAL', updatedAt: null, updatedBy: null })) });
    expect(text(el)).toContain('Celle de la proposition que le propriétaire a acceptée.');
    expect(text(el)).not.toContain('Estimation renseignée');
    expect(button(el, 'Modifier')).toBeDefined();
  });

  it('estimation sans prix : la carte dit où indiquer le prix', () => {
    const { el } = create({ terms: sale(pricing({ position: null, priceOnHighPercent: null }), { price: null, priceSource: null }), mandate: null });
    expect(text(el)).toContain('Indiquez le prix sur le bien ou sur son annonce pour le situer dans l’estimation.');
    expect(el.querySelector('[role="progressbar"]')).toBeNull();
  });

  it('location : les conditions de l’annonce, le lien vers elle, le bouton « Modifier »', () => {
    const { el } = create({
      caseType: 'CRM_MANDATE_RENT',
      terms: rent({ monthlyCharges: 500, chargesIncluded: false, depositMonths: 2, depositAmount: 17000, minLeaseMonths: 12, availableFrom: '2027-01-20' }),
    });
    expect(text(el.querySelector('h2'))).toBe('Conditions de location');
    expect(facts(el)).toEqual([
      ['Charges', expect.stringMatching(/^500 MAD \/ mois, en sus du loyer$/)],
      ['Dépôt de garantie', expect.stringMatching(/^2 mois \(17\s000 MAD\)$/)],
      ['Durée minimale du bail', '12 mois'],
      ['Disponible à partir du', '20 janvier 2027'],
    ]);
    expect(text(el)).toContain('Ces conditions sont celles de l’annonce du bien.');
    expect(el.querySelector('a')!.getAttribute('href')).toBe('/pro/annonces/7');
    expect(el.querySelector('button[aria-label="Modifier les conditions de location"]')).not.toBeNull();
    expect(el.querySelector('[role="progressbar"]')).toBeNull();
  });

  it('location sans condition : ce que la carte apporte, et le bouton pour les renseigner', () => {
    const { el } = create({ caseType: 'CRM_MANDATE_RENT', terms: rent() });
    expect(el.querySelector('dl')).toBeNull();
    expect(text(el)).toContain('Charges, dépôt de garantie, durée minimale et date de disponibilité');
    expect(button(el, 'Renseigner les conditions')).toBeDefined();
    expect(el.querySelector('a')).toBeNull();
  });

  it('location sans annonce : la carte dit où elles se renseignent, sans bouton', () => {
    const { el } = create({ caseType: 'CRM_MANDATE_RENT', terms: rent({ editable: false }, { listingId: null, price: null }) });
    expect(text(el)).toContain('Les conditions de location se renseignent sur l’annonce du bien : aucune annonce de location n’existe encore pour ce bien.');
    expect(el.querySelector('button')).toBeNull();
  });

  it('location, annonce archivée : les conditions restent lisibles, plus modifiables', () => {
    const { el } = create({ caseType: 'CRM_MANDATE_RENT', terms: rent({ editable: false, depositMonths: 2, depositAmount: 17000 }) });
    expect(facts(el)).toHaveLength(1);
    expect(text(el)).toContain('L’annonce du bien est archivée : ses conditions ne se modifient plus.');
    expect(el.querySelector('button')).toBeNull();
  });

  it('« Modifier » ouvre la saisie avec ce que la carte affiche ; enregistré, la carte se met à jour et prévient la fiche', () => {
    const { fixture, el, dialogs, closed, api } = create();
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    button(el, 'Modifier')!.click();
    expect(dialogs.open).toHaveBeenCalledWith(DossierMandateTermsDialogComponent, { width: '520px', data: { dossierId: 12, terms: sale() } });
    closed.next(sale(pricing({ estimateLow: 2400000, estimateHigh: 2600000, priceOnHighPercent: 94.2 })));
    fixture.detectChanges();
    expect(facts(el)[2][1]).toMatch(/^2\s400\s000 MAD à 2\s600\s000 MAD$/);
    expect(changed).toHaveBeenCalledTimes(1);
    expect(api.read).toHaveBeenCalledTimes(1);
  });

  it('saisie annulée : rien ne change', () => {
    const { fixture, el, closed } = create();
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    button(el, 'Modifier')!.click();
    closed.next(undefined);
    fixture.detectChanges();
    expect(changed).not.toHaveBeenCalled();
    expect(facts(el)).toHaveLength(3);
  });

  it('abonnement en lecture seule : le bouton de saisie est désactivé', () => {
    const { el } = create({ terms: sale(EMPTY), readOnly: true });
    const b = button(el, 'Renseigner l’estimation')!;
    expect(b.disabled || b.getAttribute('aria-disabled') === 'true').toBe(true);
  });

  it('chargement en échec : la carte le dit sous le titre du type, « Réessayer » relit', () => {
    const read = vi.fn().mockReturnValueOnce(throwError(() => ({ status: 500 }))).mockReturnValue(of(rent({ depositMonths: 2 })));
    const { fixture, el } = create({ read, caseType: 'CRM_MANDATE_RENT' });
    expect(text(el.querySelector('h2'))).toBe('Conditions de location');
    expect(text(el.querySelector('[role="alert"]'))).toBe('Cette carte n’a pas pu être chargée.');
    button(el, 'Réessayer')!.click();
    fixture.detectChanges();
    expect(read).toHaveBeenCalledTimes(2);
    expect(facts(el)).toEqual([['Dépôt de garantie', '2 mois']]);
  });

  it('autre dossier : la carte se relit', () => {
    const { fixture, api } = create();
    fixture.componentRef.setInput('dossierId', 13);
    fixture.detectChanges();
    expect(api.read).toHaveBeenLastCalledWith(13);
  });
});
