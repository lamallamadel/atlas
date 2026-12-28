import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { VisitBookingPanelComponent, visitDateLabel } from './visit-booking-panel.component';
import { VisitAvailability, VisitBooking, visitBookingErrorMessage } from '../../../services/portail.service';

const SLOTS: VisitAvailability = {
  enabled: true,
  slotMinutes: 45,
  days: [
    { date: '2026-12-07', times: ['10:00', '10:45'] },
    { date: '2026-12-08', times: ['14:00'] },
  ],
};

const BOOKED: VisitBooking = {
  token: 'tok-1', status: 'BOOKED', start: '2026-12-08T14:00:00', end: '2026-12-08T14:45:00',
  annonceId: 42, annonceTitle: 'Appartement Iberia', city: 'Tanger', address: '12 rue de Fès',
  agency: 'Agence Iberia', phone: '+2126•••••44', cancellable: true, confirmation: true,
};

describe('VisitBookingPanelComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(a: VisitAvailability = SLOTS) {
    const fixture = TestBed.createComponent(VisitBookingPanelComponent);
    fixture.componentRef.setInput('annonceId', '42');
    fixture.componentRef.setInput('availability', a);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    localStorage.removeItem('portal_lang');
    TestBed.configureTestingModule({
      imports: [VisitBookingPanelComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('shows the free days and the times of the selected day', () => {
    const fixture = create();
    const el: HTMLElement = fixture.nativeElement;
    const days = el.querySelectorAll<HTMLButtonElement>('.vb-day');
    expect(days.length).toBe(2);
    expect(days[0].getAttribute('aria-checked')).toBe('true');
    expect(Array.from(el.querySelectorAll('.vb-time')).map(b => b.textContent!.trim())).toEqual(['10:00', '10:45']);

    days[1].click();
    fixture.detectChanges();
    expect(Array.from(el.querySelectorAll('.vb-time')).map(b => b.textContent!.trim())).toEqual(['14:00']);
    // Pas de formulaire tant qu'aucune heure n'est choisie.
    expect(el.querySelector('#vb-name')).toBeNull();
  });

  it('books the chosen slot and shows the confirmation with the personal link', () => {
    const fixture = create();
    const el: HTMLElement = fixture.nativeElement;
    el.querySelectorAll<HTMLButtonElement>('.vb-day')[1].click();
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('.vb-time')!.click();
    fixture.detectChanges();

    const submit = () => Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find(b => b.textContent!.includes('Réserver cette visite'))!;
    expect(submit().disabled).toBe(true);
    const type = (sel: string, value: string) => {
      const input = el.querySelector<HTMLInputElement>(sel)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    type('#vb-name', 'Yasmine B.');
    type('#vb-phone', '0611223344');
    el.querySelector<HTMLInputElement>('#vb-consent')!.click();
    fixture.detectChanges();
    expect(submit().disabled).toBe(false);
    submit().click();

    const req = httpMock.expectOne('/api/v1/portal/annonces/42/visits');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({
      start: '2026-12-08T14:00', name: 'Yasmine B.', phone: '0611223344', email: null, consent: true, lang: 'fr',
    });
    req.flush(BOOKED);
    fixture.detectChanges();

    expect(text(el)).toContain('Visite réservée');
    expect(text(el)).toContain('12 rue de Fès, Tanger');
    expect(text(el)).toContain('Vous recevez une confirmation');
    expect(el.querySelector('a')!.getAttribute('href')).toBe('/visite/tok-1');
  });

  it('ne promet pas de confirmation quand l’agence ne peut pas en envoyer', () => {
    const fixture = create();
    const el: HTMLElement = fixture.nativeElement;
    el.querySelector<HTMLButtonElement>('.vb-time')!.click();
    fixture.componentInstance.form = { name: 'Y', phone: '0611223344', email: '', consent: true };
    fixture.detectChanges();
    fixture.componentInstance.book();
    httpMock.expectOne('/api/v1/portal/annonces/42/visits').flush({ ...BOOKED, confirmation: false });
    fixture.detectChanges();
    expect(text(el)).not.toContain('Vous recevez une confirmation');
    expect(text(el)).toContain('gardez son adresse');
  });

  it('asks for another slot when it was just taken', () => {
    const fixture = create();
    const taken = vi.fn();
    fixture.componentInstance.slotTaken.subscribe(taken);
    const el: HTMLElement = fixture.nativeElement;
    el.querySelector<HTMLButtonElement>('.vb-time')!.click();
    fixture.componentInstance.form = { name: 'Y', phone: '0611223344', email: '', consent: true };
    fixture.detectChanges();
    fixture.componentInstance.book();
    httpMock.expectOne('/api/v1/portal/annonces/42/visits')
      .flush({ detail: 'SLOT_TAKEN: ce créneau vient d’être pris.' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    expect(el.querySelector('[role="alert"]')!.textContent).toContain('Choisissez-en un autre');
    expect(fixture.componentInstance.time()).toBe('');
    expect(taken).toHaveBeenCalled();
  });

  it('offers the classic request when no slot is left', () => {
    const fixture = create({ enabled: true, slotMinutes: 45, days: [] });
    const asked = vi.fn();
    fixture.componentInstance.requestInstead.subscribe(asked);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Aucun créneau libre');
    el.querySelector<HTMLButtonElement>('button')!.click();
    expect(asked).toHaveBeenCalled();
  });

  it('formats dates in French and in Arabic with latin digits', () => {
    expect(visitDateLabel('2026-12-07', 'fr', { weekday: 'long', day: 'numeric', month: 'long' })).toBe('Lundi 7 décembre');
    expect(visitDateLabel('2026-12-07', 'ar', { day: 'numeric' })).toBe('7');
  });

  it('maps server codes to visitor messages', () => {
    const err = (detail: string) => ({ error: { detail } });
    expect(visitBookingErrorMessage(err('ALREADY_BOOKED: x'))).toContain('déjà une visite');
    expect(visitBookingErrorMessage(err('TOO_MANY_BOOKINGS: x'))).toContain('3 visites');
    expect(visitBookingErrorMessage({})).toContain('Réessayez');
  });
});
