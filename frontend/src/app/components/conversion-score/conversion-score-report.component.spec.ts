import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ConversionScoreReportComponent } from './conversion-score-report.component';
import { ConversionScoreReport } from '../../services/conversion-score-api.service';

const URL = '/api/v1/learning/conversion-score/report?months=12';

const BASE: ConversionScoreReport = {
  mode: 'SHADOW', minSample: 5, months: 12,
  model: {
    state: 'NOT_ENOUGH_DATA', learnableWon: 12, learnableLost: 24, minSamples: 300, minPerClass: 30,
    version: null, trainedAt: null, trainingDataSize: null, auc: null, brierSkill: null, baseRate: null, reliability: [], lastRejected: null,
  },
  production: { closed: 0, brier: null, brierBaseline: null, levels: [] },
};

const ACTIVE: ConversionScoreReport = {
  ...BASE,
  model: {
    ...BASE.model, state: 'ACTIVE', learnableWon: 120, learnableLost: 260, version: 'v1', trainedAt: '2026-12-01T02:00:00',
    trainingDataSize: 380, auc: 0.74, brierSkill: 0.12, baseRate: 0.31,
    reliability: [{ from: 0, to: 0.2, count: 30, predicted: 0.11, observed: 0.1 }, { from: 0.4, to: 0.6, count: 3, predicted: 0.48, observed: 0.5 }],
  },
  production: {
    closed: 14, brier: 0.16, brierBaseline: 0.22,
    levels: [
      { level: 'HIGH', closed: 6, won: 5, winRate: 0.833, meanPredicted: 0.7 },
      { level: 'MEDIUM', closed: 2, won: 0, winRate: null, meanPredicted: null },
      { level: 'LOW', closed: 6, won: 1, winRate: 0.167, meanPredicted: 0.1 },
    ],
  },
};

describe('ConversionScoreReportComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(r: ConversionScoreReport) {
    const fixture = TestBed.createComponent(ConversionScoreReportComponent);
    fixture.detectChanges();
    httpMock.expectOne(URL).flush(r);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ConversionScoreReportComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('says how far the platform is from a first model', () => {
    const el: HTMLElement = create(BASE).nativeElement;
    expect(text(el)).toContain('Pas encore entraîné : 36 dossiers clos exploitables sur la plateforme, il en faut 300');
    expect(text(el)).toContain('Aucun dossier noté n\'est encore clos');
  });

  it('explains a model refused by the quality gate', () => {
    const el: HTMLElement = create({
      ...BASE,
      model: { ...BASE.model, state: 'REJECTED', lastRejected: { version: 'v2', trainedAt: '2026-11-01T02:00:00', reasons: 'Refusé par la barrière de qualité : AUC 0.55 < 0.65' } },
    }).nativeElement;
    expect(text(el)).toContain('ne faisait pas mieux que la moyenne : il n\'est pas utilisé');
    expect(text(el)).toContain('AUC 0.55 < 0.65');
  });

  it('shows the active model, its reliability and the real outcomes in the agency', () => {
    const el: HTMLElement = create(ACTIVE).nativeElement;
    expect(text(el)).toContain('appris sur 380 dossiers clos');
    expect(text(el)).toContain('74 fois sur 100');
    expect(text(el)).toContain('12 % plus justes que la moyenne seule');
    const rows = el.querySelectorAll('tbody tr');
    expect(rows.length).toBe(5);
    const cells = (i: number) => Array.from(rows[i].querySelectorAll('th, td')).map(c => c.textContent!.trim());
    expect(cells(2)).toEqual(['Élevées', '6', '70 %', '83 %']);
    expect(cells(3)).toEqual(['Moyennes', '2', '—', '—']);
    // Tranche de contrôle sous le seuil : pas de taux.
    expect(cells(0)).toEqual(['0\u00a0sur\u00a010 à 2\u00a0sur\u00a010', '30', '11 %', '10 %']);
    expect(cells(1)).toEqual(['4\u00a0sur\u00a010 à 6\u00a0sur\u00a010', '3', '—', '—']);
    expect(text(el)).toContain('les notes sont plus justes que la moyenne seule');
  });

  it('lets a manager show the score', () => {
    const fixture = create(ACTIVE);
    fixture.componentInstance.setMode('ON');
    const req = httpMock.expectOne('/api/v1/learning/conversion-score/mode?months=12');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ mode: 'ON' });
    req.flush({ ...ACTIVE, mode: 'ON' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('La carte « Chances de conclure » apparaît');
  });
});
