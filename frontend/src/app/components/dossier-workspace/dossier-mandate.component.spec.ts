import { Component, input } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AnnonceBuyerMatchesComponent } from '../annonce-buyer-matches.component';
import { DossierMandateSheet } from '../../services/dossier-api.service';
import { dossierType } from '../../utils/dossier-types';
import { DossierMandateClientsComponent, DossierMandateComponent, mandateSeeker } from './dossier-mandate.component';

const text = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const facts = (el: HTMLElement, id: string) =>
  [...el.querySelectorAll(`section[aria-labelledby="${id}"] dl > div`)].map(d => [text(d.querySelector('dt')), text(d.querySelector('dd'))]);

const SHEET: DossierMandateSheet = {
  property: { id: 3, title: 'Villa à Malabata', category: 'VILLA', surface: 320, rooms: 7, city: 'Tanger', district: 'Malabata',
    address: '12 rue des Orangers', landTitleNumber: 'TF 12345/06', price: 4200000, currency: 'MAD' },
  mandate: { id: 9, origin: 'ATLAS', mandateType: 'EXCLUSIVE', durationMonths: 3, status: 'MANDATE_ACTIVE', startsAt: '2026-12-01T10:00:00',
    endsAt: '2027-03-01T10:00:00', signedAt: '2026-12-01T10:00:00', commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER' },
  listings: [{ id: 44, title: 'Villa vue mer', status: 'PUBLISHED', price: 4200000, currency: 'MAD' }],
  visits: 2, offers: 1, matchAnnonceId: 44,
};

@Component({ selector: 'app-annonce-buyer-matches', standalone: true, template: '{{ annonceId() }} {{ seeker().many }}' })
class MatchesStubComponent {
  readonly annonceId = input.required<number>();
  readonly seeker = input<{ one: string; many: string }>({ one: 'acheteur', many: 'acheteurs' });
}

describe('DossierMandateComponent (SF-03 EX-CRM-055)', () => {
  function create(sheet: DossierMandateSheet | null, caseType = 'CRM_MANDATE_SALE', failed = false) {
    TestBed.configureTestingModule({ imports: [DossierMandateComponent], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(DossierMandateComponent);
    fixture.componentRef.setInput('sheet', sheet);
    fixture.componentRef.setInput('failed', failed);
    fixture.componentRef.setInput('type', dossierType(caseType));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('mandat signé sur Atlas : bien confié, conditions du mandat, annonces, visites et offres', () => {
    const el = create(SHEET);
    expect([...el.querySelectorAll('h2')].map(h => h.textContent)).toEqual(['Bien confié', 'Mandat', 'Diffusion']);
    expect([...el.querySelectorAll('section[aria-labelledby="dm-good"] p')].map(text)).toEqual(['Villa à Malabata', 'Villa · 320 m² · 7 pièces']);
    expect(facts(el, 'dm-good')).toEqual([
      ['Prix affiché', expect.stringMatching(/^4\s200\s000 MAD$/)], ['Secteur', 'Malabata, Tanger'], ['Adresse', '12 rue des Orangers']]);
    expect(facts(el, 'dm-mandate')).toEqual([
      ['Type', 'Mandat exclusif'], ['Durée', '3 mois'], ['Échéance', '1 mars 2027'], ['Honoraires', '2,5 % · Propriétaire'], ['Titre foncier', 'TF 12345/06']]);
    expect(text(el.querySelector('section[aria-labelledby="dm-mandate"] ds-badge'))).toBe('Actif');
    const link = el.querySelector<HTMLAnchorElement>('section[aria-labelledby="dm-listings"] a')!;
    expect([text(link), link.getAttribute('href')]).toEqual(['Villa vue mer', '/pro/annonces/44']);
    expect(text(el.querySelector('section[aria-labelledby="dm-listings"] li'))).toMatch(/En ligne · 4\s200\s000 MAD$/);
    expect(facts(el, 'dm-listings')).toEqual([['Visites planifiées', '2'], ['Offres reçues', '1']]);
  });

  it('mandat de location : le loyer se lit par mois', () => {
    const el = create({ ...SHEET, property: { ...SHEET.property!, price: 9000 } }, 'CRM_MANDATE_RENT');
    expect(facts(el, 'dm-good')[0]).toEqual(['Loyer demandé', expect.stringMatching(/^9\s000 MAD par mois$/)]);
  });

  it('bien confié hors Atlas : l’origine est dite, aucune condition inventée', () => {
    const el = create({ ...SHEET, mandate: { ...SHEET.mandate!, origin: 'PAPER', mandateType: null, durationMonths: null, status: null, endsAt: null,
      commissionKind: null, commissionValue: null, commissionPayer: null }, property: { ...SHEET.property!, landTitleNumber: null } });
    expect(facts(el, 'dm-mandate')).toEqual([['Type', 'Mandat papier'], ['Titre foncier', 'Non renseigné']]);
    expect(text(el)).toContain('Conclu hors d’Atlas : sa durée et ses honoraires ne sont pas enregistrés ici.');
    expect(el.querySelector('section[aria-labelledby="dm-mandate"] ds-badge')).toBeNull();
    TestBed.resetTestingModule();
    expect(facts(create({ ...SHEET, mandate: { ...SHEET.mandate!, origin: 'VERBAL' } }), 'dm-mandate')[0]).toEqual(['Type', 'Accord verbal']);
  });

  it('mandat pas encore signé : l’échéance se fixe à la signature', () => {
    const el = create({ ...SHEET, mandate: { ...SHEET.mandate!, status: 'MANDATE_PENDING_SIGNATURE', signedAt: null, startsAt: null, endsAt: null } });
    expect(facts(el, 'dm-mandate')[2]).toEqual(['Échéance', 'Fixée à la signature']);
    expect(text(el.querySelector('section[aria-labelledby="dm-mandate"] ds-badge'))).toBe('À signer');
  });

  it('adresse et titre foncier absents (mandat terminé) : la fiche ne les montre pas', () => {
    const el = create({ ...SHEET, property: { ...SHEET.property!, address: null, landTitleNumber: null } });
    expect(facts(el, 'dm-good').map(f => f[0])).toEqual(['Prix affiché', 'Secteur']);
    expect(facts(el, 'dm-mandate')[4]).toEqual(['Titre foncier', 'Non renseigné']);
  });

  it('sans bien, sans mandat, sans annonce : chaque carte le dit', () => {
    const el = create({ property: null, mandate: null, listings: [], visits: 0, offers: 0, matchAnnonceId: null });
    expect(text(el)).toContain('Bien à préciser : aucun bien n’est encore rattaché à ce dossier.');
    expect(text(el)).toContain('Aucun mandat enregistré pour ce dossier.');
    expect(text(el)).toContain('Aucune annonce pour ce bien : il n’est pas encore diffusé.');
    expect(facts(el, 'dm-listings')).toEqual([['Visites planifiées', '0'], ['Offres reçues', '0']]);
  });

  it('lecture en cours puis en échec', () => {
    expect(create(null).querySelector('ds-skeleton')).not.toBeNull();
    TestBed.resetTestingModule();
    const el = create(null, 'CRM_MANDATE_SALE', true);
    expect(el.querySelector('[role="alert"]')!.textContent).toBe('Le bien et le mandat n’ont pas pu être chargés.');
  });
});

describe('DossierMandateClientsComponent (SF-03 EX-CRM-055, CA-CRM-20)', () => {
  function create(sheet: DossierMandateSheet | null, caseType = 'CRM_MANDATE_SALE') {
    TestBed.configureTestingModule({ imports: [DossierMandateClientsComponent], providers: [provideRouter([])] });
    TestBed.overrideComponent(DossierMandateClientsComponent, {
      remove: { imports: [AnnonceBuyerMatchesComponent] }, add: { imports: [MatchesStubComponent] },
    });
    const fixture = TestBed.createComponent(DossierMandateClientsComponent);
    fixture.componentRef.setInput('sheet', sheet);
    fixture.componentRef.setInput('type', dossierType(caseType));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('annonce en ligne : l’appariement de cette annonce, nommé selon le mandat', () => {
    expect(text(create(SHEET).querySelector('app-annonce-buyer-matches'))).toBe('44 acquéreurs');
    TestBed.resetTestingModule();
    expect(text(create(SHEET, 'CRM_MANDATE_RENT').querySelector('app-annonce-buyer-matches'))).toBe('44 locataires');
  });

  it('CA-CRM-20 : sans annonce en ligne, la carte dit qu’il faut d’abord publier l’annonce', () => {
    const el = create({ ...SHEET, listings: [], matchAnnonceId: null });
    expect(el.querySelector('app-annonce-buyer-matches')).toBeNull();
    expect(text(el.querySelector('h2'))).toBe('Acquéreurs pour ce bien');
    expect(text(el)).toContain('Publiez d’abord l’annonce : les acquéreurs de l’agence se rapprochent d’un bien en ligne.');
    expect(el.querySelector('a')).toBeNull();
  });

  it('annonce en brouillon : la carte y mène ; bailleur : ce sont des locataires', () => {
    const el = create({ ...SHEET, listings: [{ id: 51, title: 'Brouillon', status: 'DRAFT', price: null, currency: null }], matchAnnonceId: null }, 'CRM_MANDATE_RENT');
    expect(text(el.querySelector('h2'))).toBe('Locataires pour ce bien');
    expect(el.querySelector('a')!.getAttribute('href')).toBe('/pro/annonces/51');
  });

  it('pendant la lecture : rien, plutôt qu’une carte fausse', () => {
    expect(text(create(null))).toBe('');
  });

  it('le nom des clients suit le type du mandat', () => {
    expect(mandateSeeker(dossierType('CRM_MANDATE_SALE'))).toEqual({ one: 'acquéreur', many: 'acquéreurs' });
    expect(mandateSeeker(dossierType('CRM_MANDATE_RENT'))).toEqual({ one: 'locataire', many: 'locataires' });
  });
});
