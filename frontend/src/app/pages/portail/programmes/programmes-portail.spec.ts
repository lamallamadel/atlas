import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { PortalProgramApiService, PublicProgram, embeddableTour, monthlyPayment } from '../../../services/portal-program-api.service';
import { ProgrammePageComponent, reservationError } from './programme-page.component';
import { ProgrammesListComponent } from './programmes-list.component';
import { CreditSimulatorComponent } from './credit-simulator.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ').trim();
const PROGRAM: PublicProgram = {
  id: 5, name: 'Résidence Marina', description: 'Vue mer.', location: 'Malabata', city: 'Tanger', deliveryDate: '2027-06-30',
  minPrice: 750000, currency: 'MAD', availableLots: 1, totalLots: 2, virtualTourUrl: 'https://my.matterport.com/show/?m=prog',
  agency: { key: 'k1', path: '/agences/port-k1', name: 'Agence du Port', verified: true, logoUrl: null, location: null, city: 'Tanger', phone: null, email: null, website: null },
  lots: [
    { id: 11, lotNumber: 'A1', type: 'APARTMENT', surface: 82, floorNumber: 3, bedrooms: 2, price: 900000, status: 'RESERVED', virtualTourUrl: null, planImageUrl: null },
    { id: 12, lotNumber: 'A2', type: 'APARTMENT', surface: 64, floorNumber: 1, bedrooms: 1, price: 750000, status: 'AVAILABLE', virtualTourUrl: 'https://kuula.co/share/lotA2', planImageUrl: null },
  ],
};

function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`« ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}
function fill(el: HTMLElement, sel: string, value: string) {
  const i = el.querySelector(sel) as HTMLInputElement;
  if (i.type === 'checkbox') { i.checked = value === 'on'; i.dispatchEvent(new Event('change')); return; }
  i.value = value;
  i.dispatchEvent(new Event('input'));
}

describe('Calculs : visite 3D et crédit', () => {
  it('accepts only https tours from the known hosts, and embeds YouTube/Vimeo links', () => {
    expect(embeddableTour('https://my.matterport.com/show/?m=abc')).toBe('https://my.matterport.com/show/?m=abc');
    expect(embeddableTour('https://www.youtube.com/watch?v=xyz')).toBe('https://www.youtube-nocookie.com/embed/xyz');
    expect(embeddableTour('https://vimeo.com/123')).toBe('https://player.vimeo.com/video/123');
    expect(embeddableTour('http://my.matterport.com/show')).toBeNull();
    expect(embeddableTour('https://evil.com/?matterport.com')).toBeNull();
    expect(embeddableTour('https://matterport.com.evil.com/')).toBeNull();
    expect(embeddableTour('javascript:alert(1)')).toBeNull();
  });

  it('computes a fixed-rate monthly payment', () => {
    // 1 000 000 MAD, 4,5 %, 20 ans : 6 326,49 MAD par mois.
    expect(monthlyPayment(1_000_000, 4.5, 20)).toBeCloseTo(6326.49, 1);
    expect(monthlyPayment(240_000, 0, 20)).toBe(1000);
    expect(monthlyPayment(0, 4, 20)).toBe(0);
  });

  it('shows the simulator result only once the rate is entered', () => {
    TestBed.configureTestingModule({ imports: [CreditSimulatorComponent] });
    const fixture = TestBed.createComponent(CreditSimulatorComponent);
    fixture.componentRef.setInput('price', 1_100_000);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect((el.querySelector('#cs-price') as HTMLInputElement).value).toBe('1100000');
    expect(el.querySelector('dl')).toBeNull();
    fill(el, '#cs-down', '100000');
    fill(el, '#cs-rate', '4,5');
    fixture.detectChanges();
    const r = Array.from(el.querySelectorAll('dl div')).map((d) => `${text(d.querySelector('dt'))} ${text(d.querySelector('dd'))}`).join(' | ');
    expect(r).toContain('Montant emprunté 1 000 000 MAD');
    expect(r).toContain('Mensualité 6 326 MAD');
    expect(text(el)).toContain('Simulation indicative');
  });
});

describe('Portail : programmes neufs', () => {
  function setup(api: Partial<Record<keyof PortalProgramApiService, unknown>>) {
    TestBed.configureTestingModule({
      imports: [ProgrammePageComponent],
      providers: [
        provideRouter([]),
        { provide: PortalProgramApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: '5' }) } } },
      ],
    });
    const fixture = TestBed.createComponent(ProgrammePageComponent);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('lists published programmes', () => {
    TestBed.configureTestingModule({
      imports: [ProgrammesListComponent],
      providers: [provideRouter([]), { provide: PortalProgramApiService, useValue: { list: () => of([PROGRAM]) } }],
    });
    const fixture = TestBed.createComponent(ProgrammesListComponent);
    fixture.detectChanges();
    const card = text(fixture.nativeElement.querySelector('a[href="/programmes/5"]'));
    expect(card).toContain('Résidence Marina');
    expect(card).toContain('À partir de 750 000 MAD');
    expect(card).toContain('1 lot disponible sur 2');
    expect(card).toContain('Proposé par Agence du Port');
  });

  it('shows the programme tour, switches to a lot tour, and lists the lots in French', () => {
    const { el, fixture } = setup({ get: vi.fn(() => of(PROGRAM)) });
    let frame = el.querySelector('iframe')!;
    expect(frame.getAttribute('title')).toBe('Visite 3D du programme');
    expect(frame.src).toBe('https://my.matterport.com/show/?m=prog');
    const rows = Array.from(el.querySelectorAll('tbody tr')).map((r) => text(r));
    expect(rows[0]).toContain('Réservé');
    expect(rows[0]).not.toContain('Réserver le lot');
    expect(rows[1]).toContain('Disponible');
    button(el, 'Visite 3D du lot A2').click();
    fixture.detectChanges();
    frame = el.querySelector('iframe')!;
    expect(frame.getAttribute('title')).toBe('Visite 3D du lot A2');
    expect(frame.src).toBe('https://kuula.co/share/lotA2');
    expect(text(el)).not.toMatch(/APARTMENT|AVAILABLE|RESERVED/);
  });

  it('reserves an available lot with name, contact and consent', async () => {
    const reserve = vi.fn(() => of({ reservationId: 9, programName: 'Résidence Marina', lotNumber: 'A2', expiryDate: '2026-12-15T10:00:00' }));
    const { el, fixture } = setup({ get: vi.fn(() => of(PROGRAM)), reserve });
    button(el, 'Réserver le lot A2').click();
    fixture.detectChanges();
    await fixture.whenStable();
    // le simulateur prend le prix du lot choisi
    expect((el.querySelector('#cs-price') as HTMLInputElement).value).toBe('750000');
    button(el, 'Confirmer la réservation').click();
    fixture.detectChanges();
    expect(reserve).not.toHaveBeenCalled();
    expect(text(el.querySelector('[role="alert"]'))).toBe('Indiquez votre nom.');
    fill(el, '#pp-name', 'Nadia K.');
    fill(el, '#pp-phone', '+212600000002');
    fixture.detectChanges();
    button(el, 'Confirmer la réservation').click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toContain('Cochez la case');
    fill(el, 'input[name="consent"]', 'on');
    fixture.detectChanges();
    button(el, 'Confirmer la réservation').click();
    fixture.detectChanges();
    expect(reserve).toHaveBeenCalledWith(5, 12, { name: 'Nadia K.', phone: '+212600000002', email: undefined, message: undefined, consent: true, language: 'fr' });
    expect(text(el.querySelector('[role="status"]'))).toContain('Lot A2 réservé');
    expect(text(el.querySelector('[role="status"]'))).toContain('15 décembre');
  });

  it('says so when the lot was just taken, and marks it taken', async () => {
    const get = vi.fn(() => of(PROGRAM));
    const { el, fixture } = setup({ get, reserve: vi.fn(() => throwError(() => ({ status: 409, error: { detail: 'LOT_TAKEN: x' } }))) });
    button(el, 'Réserver le lot A2').click();
    fixture.detectChanges();
    await fixture.whenStable();
    fill(el, '#pp-name', 'Nadia');
    fill(el, '#pp-email', 'n@ex.ma');
    fill(el, 'input[name="consent"]', 'on');
    fixture.detectChanges();
    button(el, 'Confirmer la réservation').click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toContain('Ce lot vient d’être réservé');
    expect(get).toHaveBeenCalledTimes(1);
    expect(text(Array.from(el.querySelectorAll('tbody tr'))[1])).toContain('Réservé');
    expect(reservationError({ status: 404 })).toContain('n’est plus en ligne');
  });

  it('shows « introuvable » for a programme that is not online', () => {
    const { el } = setup({ get: vi.fn(() => throwError(() => ({ status: 404 }))) });
    expect(text(el.querySelector('h1'))).toBe('Programme introuvable');
  });
});
