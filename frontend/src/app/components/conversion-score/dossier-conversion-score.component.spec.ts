import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DossierConversionScoreComponent } from './dossier-conversion-score.component';
import { ConversionScore, outOfTen } from '../../services/conversion-score-api.service';

const READY: ConversionScore = {
  status: 'READY', availableAt: null, probability: 0.42, baseRate: 0.2, level: 'HIGH',
  factors: [
    { feature: 'appointments', label: '2 rendez-vous pris (habituel : 0)', direction: 'UP', effect: 0.18 },
    { feature: 'first_contact_minutes', label: 'Premier contact après 2 j (habituel : 30 min)', direction: 'DOWN', effect: -0.09 },
  ],
  predictedAt: '2026-12-02T10:00:00', modelVersion: 'v1', modelTrainedAt: '2026-12-01T02:00:00',
};
const EMPTY = { availableAt: null, probability: null, baseRate: null, level: null, factors: [], predictedAt: null, modelVersion: null, modelTrainedAt: null };

describe('DossierConversionScoreComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(response: ConversionScore | 'error') {
    const fixture = TestBed.createComponent(DossierConversionScoreComponent);
    fixture.componentRef.setInput('dossierId', 7);
    fixture.detectChanges();
    const req = httpMock.expectOne('/api/v1/dossiers/7/conversion-score');
    if (response === 'error') req.flush({}, { status: 403, statusText: 'Forbidden' });
    else req.flush(response);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DossierConversionScoreComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('shows the chances against the average and what weighs, for or against', () => {
    const el: HTMLElement = create(READY).nativeElement;
    expect(text(el)).toContain('Chances de conclure');
    expect(text(el)).toContain('Élevées');
    expect(text(el)).toContain('Environ 4 sur 10');
    expect(text(el)).toContain('Moyenne des dossiers comparables : 2 sur 10');
    const items = el.querySelectorAll('.cs-factor');
    expect(items.length).toBe(2);
    expect(items[0].textContent).toContain('Joue pour :');
    expect(items[1].textContent).toContain('Joue contre :');
    expect(items[1].classList).toContain('cs-factor--down');
    expect(text(el)).toContain('À croiser avec ce que vous savez du client');
  });

  it('says when the score will be available for a young dossier', () => {
    const el: HTMLElement = create({ status: 'TOO_EARLY', ...EMPTY, availableAt: '2026-12-05T09:30:00' }).nativeElement;
    expect(text(el)).toContain('Disponible le 5 déc. à 09h30');
  });

  it('shows nothing while the agency observes, without a model, for a closed dossier or when the module is off', () => {
    for (const status of ['HIDDEN', 'NO_MODEL', 'CLOSED'] as const) {
      const fixture = create({ status, ...EMPTY });
      expect(fixture.nativeElement.querySelector('ds-card')).toBeNull();
    }
    expect(create('error').nativeElement.querySelector('ds-card')).toBeNull();
  });

  it('reads a probability as a count out of ten', () => {
    expect(outOfTen(0.42)).toBe('4 sur 10');
    expect(outOfTen(0.06)).toBe('1 sur 10');
    expect(outOfTen(null)).toBe('—');
  });
});
