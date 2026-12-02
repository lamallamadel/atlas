import { TestBed } from '@angular/core/testing';
import { HttpRequest, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { WinLossComponent } from './win-loss.component';
import { WinLoss, formatDays, formatRate, smallSampleNote } from '../../services/win-loss-api.service';
import { NextActionReport } from '../../services/next-actions-api.service';

const URL = (months: number) => (r: HttpRequest<unknown>) =>
  r.url === '/api/v1/learning/win-loss' && r.params.get('months') === String(months);

const DATA: WinLoss = {
  months: 12,
  since: '2025-12-02',
  closed: 9,
  won: 5,
  lost: 4,
  winRate: 0.556,
  medianDaysToWin: 10,
  medianDaysToLoss: 10,
  reasonCoverage: 0.556,
  minSample: 5,
  bySource: [
    { key: 'WEB', label: 'Site et portail', closed: 6, won: 4, winRate: 0.667 },
    { key: 'PHONE', label: 'Téléphone', closed: 3, won: 1, winRate: null },
  ],
  byFirstContact: [
    { key: 'UNDER_15_MIN', label: 'Moins de 15 min', closed: 5, won: 4, winRate: 0.8 },
    { key: 'NONE', label: 'Aucun contact noté', closed: 4, won: 1, winRate: null },
  ],
  byPriceGap: [],
  withoutPriceReference: 9,
  stages: [
    { code: 'CRM_NEW', label: 'Nouveau', wonCount: 5, wonMedianDays: 2, lostCount: 4, lostMedianDays: null },
  ],
  wonReasons: [{ code: 'PRICE_AGREED', label: 'Accord sur le prix', count: 5, share: 1 }],
  lostReasons: [
    { code: 'PRICE_TOO_HIGH', label: 'Prix trop élevé', count: 3, share: 0.75 },
    { code: null, label: 'Sans raison indiquée', count: 1, share: 0.25 },
  ],
};

const REPORT: NextActionReport = {
  mode: 'SHADOW',
  months: 12,
  minSample: 5,
  rules: [
    { rule: 'LEAD_UNANSWERED', label: 'Contact sans réponse après 15\u00a0min', raised: 12, open: 2, cleared: 8, closedWhileOpen: 2,
      shown: 0, done: 0, notRelevant: 0, wonAfterClearedRate: 0.6, clearedClosed: 5, wonWhileOpenRate: null, openClosed: 2 },
  ],
};
const REPORT_URL = (r: HttpRequest<unknown>) => r.url === '/api/v1/next-actions/report';

describe('WinLossComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(data: WinLoss = DATA) {
    const fixture = TestBed.createComponent(WinLossComponent);
    fixture.detectChanges();
    httpMock.expectOne(URL(12)).flush(data);
    httpMock.expectOne(REPORT_URL).flush(REPORT);
    fixture.detectChanges();
    // Section « Chances de conclure » : testée à part (module désactivé ici).
    httpMock.match(r => r.url === '/api/v1/learning/conversion-score/report')
      .forEach(r => r.flush({}, { status: 403, statusText: 'Forbidden' }));
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [WinLossComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('shows rates only above the minimum sample, counts below it', () => {
    const el: HTMLElement = create().nativeElement;
    const t = text(el);
    expect(t).toContain('56 %');
    expect(t).toContain('Site et portail');
    expect(t).toContain('67 %');
    expect(t).toContain('4 / 6');
    expect(t).toContain('3 dossiers clos, 1 gagné : trop peu pour un taux (5 au moins)');
    expect(t).toContain('9 dossiers sans repère');
    expect(t).toContain('Sans raison indiquée');
  });

  it('asks for reasons when too many closures have none', () => {
    const el: HTMLElement = create().nativeElement;
    expect(text(el)).toContain('4 dossiers clos sans raison');
  });

  it('compares stage durations with a legend and screen-reader labels', () => {
    const el: HTMLElement = create().nativeElement;
    const stage = el.querySelector('.wl-stage')!;
    expect(text(stage as HTMLElement)).toContain('Gagnés : 2 j');
    expect(text(stage as HTMLElement)).toContain('Perdus : 4 dossiers, trop peu');
    expect(el.querySelector('.wl-legend')).not.toBeNull();
  });

  it('reloads for another period', () => {
    const fixture = create();
    const chips = fixture.nativeElement.querySelectorAll('ds-filter-chip button');
    (chips[0] as HTMLButtonElement).click();
    httpMock.expectOne(URL(3)).flush({ ...DATA, months: 3, closed: 0, won: 0, lost: 0 });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Aucun dossier clos sur la période');
  });

  it('measures the suggestions and lets a manager show them', () => {
    const fixture = create();
    const el: HTMLElement = fixture.nativeElement;
    const table = el.querySelector('.wl-table') as HTMLElement;
    expect(text(table)).toContain('Contact sans réponse après 15 min');
    expect(text(table)).toContain('60 %');
    expect(text(el)).toContain('calculées et mesurées, sans être montrées');

    const chips = Array.from(el.querySelectorAll('#suggestions ds-filter-chip button')) as HTMLButtonElement[];
    chips.find(b => b.textContent!.includes('Affichées'))!.click();
    const req = httpMock.expectOne('/api/v1/next-actions/mode');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ mode: 'ON' });
    req.flush({ ...REPORT, mode: 'ON' });
    fixture.detectChanges();
    expect(text(el)).toContain('apparaissent sur la fiche des dossiers');
  });

  it('formats rates and durations', () => {
    expect(formatRate(null)).toBe('—');
    expect(formatRate(0.5)).toBe('50 %');
    expect(formatDays(3.46)).toBe('3,5 j');
    expect(formatDays(12.4)).toBe('12 j');
    expect(smallSampleNote({ key: 'x', label: 'x', closed: 1, won: 0, winRate: null }, 5)).toBe(
      '1 dossier clos, 0 gagné : trop peu pour un taux (5 au moins)',
    );
  });
});
