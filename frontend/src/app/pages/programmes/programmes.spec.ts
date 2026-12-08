import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { ProgrammesComponent } from './programmes.component';
import { ProgrammeDetailComponent, reservationLabel } from './programme-detail.component';
import { ProgramApiService, Program, ProgramLot, LotReservation, ProgramStats } from '../../services/program-api.service';
import { DossierApiService } from '../../services/dossier-api.service';
import { NAV_GROUPS, NavContext, visibleGroups } from '../../layout/navigation';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const program: Program = { id: 5, name: 'Résidence Marina', city: 'Tanger', location: 'Malabata', deliveryDate: '2027-06-30', totalLots: 2, availableLots: 1, minPrice: 750000, currency: 'MAD' };
const lots: ProgramLot[] = [
  { id: 11, programId: 5, lotNumber: 'A1', type: 'APARTMENT', surface: 82, floorNumber: 3, bedrooms: 2, price: 900000, status: 'RESERVED' },
  { id: 12, programId: 5, lotNumber: 'A2', type: 'APARTMENT', surface: 64, floorNumber: 1, bedrooms: 1, price: 750000, status: 'AVAILABLE' },
];
const stats: ProgramStats = { views: 42, onlineReservations: 1, agencyReservations: 2, pendingReservations: 1, confirmedSales: 1, cancelledReservations: 1, lotsSold: 1, lotsTotal: 2, lotsAvailable: 1, salesAmount: 900000 };
const pending: LotReservation = { id: 30, lotId: 11, dossierId: 77, dossierName: 'Samira B.', status: 'PENDING', depositAmount: 20000, reservationDate: '2026-12-05T10:00:00', expiryDate: '2099-12-12T10:00:00' };

function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`« ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}
function fill(el: HTMLElement, name: string, value: string) {
  const i = el.querySelector(`[name="${name}"]`) as HTMLInputElement | HTMLSelectElement;
  i.value = value;
  i.dispatchEvent(new Event(i.tagName === 'SELECT' ? 'change' : 'input'));
}

describe('Programmes neufs', () => {
  it('appears in the menu when the « neuf » module is on', () => {
    const ctx: NavContext = { agencyMember: true, manager: false, admin: false, superAdmin: false, hasCoop: false, hasB2bDemos: false, feature: () => true };
    const ids = (c: NavContext) => visibleGroups(NAV_GROUPS, c).flatMap((g) => g.items.map((i) => [i.id, i.label, i.route]));
    expect(ids(ctx)).toContainEqual(['programmes', 'Programmes neufs', '/pro/programmes']);
    expect(ids({ ...ctx, feature: (k: string) => k !== 'module.neuf' }).map((i) => i[0])).not.toContain('programmes');
  });

  it('lists programmes with their real counts and creates one', async () => {
    const api = { list: vi.fn(() => of([program])), create: vi.fn(() => of({ ...program, id: 6, name: 'Les Jardins' })) };
    TestBed.configureTestingModule({ imports: [ProgrammesComponent], providers: [provideRouter([]), { provide: ProgramApiService, useValue: api }] });
    const fixture = TestBed.createComponent(ProgrammesComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const card = text(el.querySelector('[data-testid="programme"]'));
    expect(card).toContain('Résidence Marina');
    expect(card).toContain('Tanger');
    expect(card).toContain('1 lot disponible sur 2');
    expect(card).toMatch(/à partir de 750\s000 MAD/);
    expect(card).toContain('Livraison juin 2027');

    button(el, 'Nouveau programme').click();
    fixture.detectChanges();
    await fixture.whenStable();
    button(el, 'Créer le programme').click();
    fixture.detectChanges();
    expect(api.create).not.toHaveBeenCalled();
    expect(text(el)).toContain('Le nom est obligatoire.');
    fill(el, 'name', 'Les Jardins');
    fill(el, 'city', 'Tanger');
    fixture.detectChanges();
    button(el, 'Créer le programme').click();
    expect(api.create).toHaveBeenCalledWith({ name: 'Les Jardins', city: 'Tanger' });
  });
});

describe('Programme : lots et réservations', () => {
  function setup() {
    const api = {
      get: vi.fn(() => of(program)),
      lots: vi.fn(() => of(lots)),
      addLot: vi.fn(() => of({ ...lots[1], id: 13, lotNumber: 'B1' })),
      reservations: vi.fn((lotId: number) => of(lotId === 11 ? [pending] : [])),
      reserve: vi.fn(() => of(pending)),
      confirm: vi.fn(() => of({ ...pending, status: 'CONFIRMED' })),
      cancel: vi.fn(() => of({ ...pending, status: 'CANCELLED' })),
      stats: vi.fn(() => of(stats)),
      update: vi.fn((_id: number, c: object) => of({ ...program, ...c })),
      publish: vi.fn(() => of({ ...program, status: 'ACTIVE' })),
      unpublish: vi.fn(() => of({ ...program, status: 'DRAFT' })),
      updateLot: vi.fn(() => of(lots[1])),
    };
    const dossiers = { list: vi.fn(() => of({ content: [{ id: 91, leadName: 'Karim T.', leadPhone: '+212600000001' }], totalElements: 1 })) };
    TestBed.configureTestingModule({
      imports: [ProgrammeDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ProgramApiService, useValue: api },
        { provide: DossierApiService, useValue: dossiers },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: '5' }) } } },
      ],
    });
    const fixture = TestBed.createComponent(ProgrammeDetailComponent);
    fixture.detectChanges();
    return { fixture, api, dossiers, el: fixture.nativeElement as HTMLElement };
  }

  it('shows lots in French with who holds a reservation and until when', () => {
    const { el } = setup();
    const rows = Array.from(el.querySelectorAll('tbody tr')).map((r) => text(r));
    expect(rows[0]).toContain('A1');
    expect(rows[0]).toContain('Appartement');
    expect(rows[0]).toContain('82 m²');
    expect(rows[0]).toContain('Réservé');
    expect(rows[0]).toContain('Samira B.');
    expect(rows[1]).toContain('Disponible');
    expect(text(el)).not.toMatch(/APARTMENT|AVAILABLE|RESERVED|PENDING/);
    expect(reservationLabel({ ...pending, expiryDate: '2000-01-01T00:00:00' })).toBe('Expirée');
  });

  it('reserves an available lot for a dossier found by name', async () => {
    const { el, fixture, api, dossiers } = setup();
    const row = Array.from(el.querySelectorAll('tbody tr'))[1] as HTMLElement;
    button(row, 'Réserver').click();
    fixture.detectChanges();
    await fixture.whenStable();
    fill(el, 'dossierQuery', 'Karim');
    fixture.detectChanges();
    button(el, 'Chercher').click();
    fixture.detectChanges();
    expect(dossiers.list).toHaveBeenCalledWith({ q: 'Karim', size: 8 });
    button(el, 'Karim T. · +212600000001').click();
    fill(el, 'deposit', '20000');
    fixture.detectChanges();
    button(el, 'Réserver le lot A2').click();
    expect(api.reserve).toHaveBeenCalledWith(12, { dossierId: 91, depositAmount: 20000 });
  });

  it('confirms the sale or cancels the reservation, after asking', () => {
    const { el, fixture, api } = setup();
    const row = Array.from(el.querySelectorAll('tbody tr'))[0] as HTMLElement;
    button(row, 'Confirmer la vente').click();
    expect(api.confirm).toHaveBeenCalledWith(11, 30);
    button(row, 'Annuler la réservation').click();
    fixture.detectChanges();
    expect(api.cancel).not.toHaveBeenCalled();
    button(el, 'Oui, libérer le lot').click();
    expect(api.cancel).toHaveBeenCalledWith(11, 30);
  });

  it('adds a lot, price and type required', async () => {
    const { el, fixture, api } = setup();
    button(el, 'Ajouter un lot').click();
    fixture.detectChanges();
    await fixture.whenStable();
    fill(el, 'lotNumber', 'B1');
    fixture.detectChanges();
    button(el, 'Enregistrer le lot').click();
    fixture.detectChanges();
    expect(api.addLot).not.toHaveBeenCalled();
    expect(text(el)).toContain('Le prix est obligatoire.');
    fill(el, 'price', '980000');
    fill(el, 'surface', '95');
    fixture.detectChanges();
    button(el, 'Enregistrer le lot').click();
    expect(api.addLot).toHaveBeenCalledWith(5, { lotNumber: 'B1', type: 'APARTMENT', price: 980000, surface: 95 });
  });

  it('shows the programme statistics and an online reservation as such', () => {
    const { el, api } = setup();
    expect(api.stats).toHaveBeenCalledWith(5);
    const card = Array.from(el.querySelectorAll('.prg-stats div')).map((d) => `${text(d.querySelector('dt'))} ${text(d.querySelector('dd'))}`).join(' | ');
    expect(card).toContain('Consultations de la page publique 42');
    expect(card).toContain('Réservations en ligne 1');
    expect(card).toContain('Réservations par l’agence 2');
    expect(card).toContain('Lots vendus 1 sur 2');
    expect(card).toMatch(/Montant des ventes 900\s000 MAD/);
    expect(text(el)).toContain('1 réservation annulée ou expirée.');
  });

  it('publishes the programme, then links to its public page', () => {
    const { el, fixture, api } = setup();
    expect(text(el)).toContain('Non publié');
    button(el, 'Publier sur le portail').click();
    fixture.detectChanges();
    expect(api.publish).toHaveBeenCalledWith(5);
    expect(text(el)).toContain('En ligne sur le portail');
    expect(el.querySelector('a[href="/programmes/5"]')?.textContent).toContain('Voir la page publique');
    button(el, 'Retirer du portail').click();
    expect(api.unpublish).toHaveBeenCalledWith(5);
  });

  it('saves the public presentation and a lot 3D tour; shows the server refusal', async () => {
    const { el, fixture, api } = setup();
    await fixture.whenStable();
    fill(el, 'description', 'Vue mer, piscine.');
    fill(el, 'virtualTourUrl', 'https://my.matterport.com/show/?m=abc');
    fixture.detectChanges();
    button(el, 'Enregistrer la présentation').click();
    expect(api.update).toHaveBeenCalledWith(5, { description: 'Vue mer, piscine.', virtualTourUrl: 'https://my.matterport.com/show/?m=abc' });

    const row = Array.from(el.querySelectorAll('tbody tr'))[1] as HTMLElement;
    button(row, 'Ajouter une visite 3D').click();
    fixture.detectChanges();
    await fixture.whenStable();
    api.updateLot.mockReturnValueOnce(throwError(() => ({ error: { detail: 'VIRTUAL_TOUR_REFUSED: lien https d’un hébergeur de visites 3D attendu.' } })));
    fill(el, 'lotTour', 'http://exemple.ma/tour');
    fixture.detectChanges();
    button(el, 'Enregistrer la visite').click();
    fixture.detectChanges();
    expect(api.updateLot).toHaveBeenCalledWith(5, 12, { virtualTourUrl: 'http://exemple.ma/tour' });
    expect(text(el.querySelector('[role="alert"]'))).toBe('lien https d’un hébergeur de visites 3D attendu.');
  });
});
