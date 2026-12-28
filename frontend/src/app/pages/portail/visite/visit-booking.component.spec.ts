import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { VisitBookingComponent } from './visit-booking.component';
import { VisitBooking } from '../../../services/portail.service';

const BOOKED: VisitBooking = {
  token: 'tok-1', status: 'BOOKED', start: '2026-12-08T14:00:00', end: '2026-12-08T14:45:00',
  annonceId: 42, annonceTitle: 'Appartement Iberia', city: 'Tanger', address: '12 rue de Fès',
  agency: 'Agence Iberia', phone: '+2126•••••44', cancellable: true, confirmation: true,
};

describe('VisitBookingComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
  const button = (el: HTMLElement, label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find(b => b.textContent!.includes(label))!;

  function create(v: VisitBooking | null) {
    const fixture = TestBed.createComponent(VisitBookingComponent);
    fixture.detectChanges();
    const req = httpMock.expectOne('/api/v1/portal/visits/tok-1');
    if (v) req.flush(v); else req.flush({}, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    localStorage.removeItem('portal_lang');
    TestBed.configureTestingModule({
      imports: [VisitBookingComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ token: 'tok-1' }) } } },
      ],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('shows the visit and cancels it after confirmation', () => {
    const fixture = create(BOOKED);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Appartement Iberia');
    expect(text(el)).toContain('Confirmée');
    expect(text(el)).toContain('12 rue de Fès, Tanger');
    expect(text(el)).toContain('Avec Agence Iberia · Numéro +2126•••••44');

    button(el, 'Annuler la visite').click();
    fixture.detectChanges();
    expect(text(el)).toContain('Le créneau sera proposé');
    button(el, 'Oui, annuler').click();
    const req = httpMock.expectOne('/api/v1/portal/visits/tok-1');
    expect(req.request.method).toBe('DELETE');
    req.flush({ ...BOOKED, status: 'CANCELLED', cancellable: false, address: null });
    fixture.detectChanges();

    expect(text(el)).toContain('Annulée');
    expect(text(el)).toContain('Cette visite est annulée');
    expect(button(el, 'Oui, annuler')).toBeUndefined();
  });

  it('keeps the visit when the visitor changes their mind', () => {
    const fixture = create(BOOKED);
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Annuler la visite').click();
    fixture.detectChanges();
    button(el, 'Garder ma visite').click();
    fixture.detectChanges();
    expect(button(el, 'Annuler la visite')).toBeDefined();
  });

  it('says when the link is unknown', () => {
    const fixture = create(null);
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('introuvable');
  });
});
