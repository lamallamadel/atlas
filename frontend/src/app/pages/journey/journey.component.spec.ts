import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpRequest } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { JourneyComponent } from './journey.component';
import { Journey, JourneyStep, formatMinutes, pointsDelta } from '../../services/journey-api.service';

const STEP = { base: 10, lostHere: 0, openHere: 0, medianDays: null, previousShare: null, fromPrevious: null };

const DATA: Journey = {
  months: 3, since: '2026-09-03', minSample: 5, arrived: 10, previousArrived: 8, open: 3, recent: 2,
  medianFirstContactMinutes: 10, previousMedianFirstContactMinutes: 45, bookedOnline: 1,
  steps: [
    { ...STEP, key: 'ARRIVED', label: 'Arrivés', reached: 10, shareOfBase: 1, lostHere: 2, openHere: 1, previousShare: 1 },
    { ...STEP, key: 'CONTACTED', label: 'Contactés', reached: 7, shareOfBase: 0.7, fromPrevious: 0.7, medianDays: 0.01, openHere: 2, previousShare: 0.5 },
    { ...STEP, key: 'QUALIFIED', label: 'Qualifiés', reached: 5, shareOfBase: 0.5, fromPrevious: 0.714, medianDays: 2, lostHere: 2, previousShare: 0.5 },
    { ...STEP, key: 'VISIT', label: 'Visite', reached: 3, shareOfBase: 0.3, fromPrevious: 0.6, previousShare: 0.375 },
    { ...STEP, key: 'WON', label: 'Gagnés', reached: 3, shareOfBase: 0.3, previousShare: 0.25 },
  ],
  biggestDrop: 'VISIT',
  bySource: [
    { key: 'WEB', label: 'Site et portail', arrived: 5, contactedRate: 1, visitRate: 0.6, wonRate: 0.6, medianFirstContactMinutes: 10, open: 0 },
    { key: 'PHONE', label: 'Téléphone', arrived: 5, contactedRate: 0.4, visitRate: 0, wonRate: 0, medianFirstContactMinutes: null, open: 3 },
  ],
  byAgent: [
    { key: 'agent-1', label: 'Salma', arrived: 10, contactedRate: 0.7, visitRate: 0.3, wonRate: 0.3, medianFirstContactMinutes: 10, open: 3 },
  ],
};

const URL = (months: number, source?: string) => (r: HttpRequest<unknown>) =>
  r.url === '/api/v1/learning/journey' && r.params.get('months') === String(months) && r.params.get('source') === (source ?? null);

describe('JourneyComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(data: Journey = DATA) {
    const fixture = TestBed.createComponent(JourneyComponent);
    fixture.detectChanges();
    httpMock.expectOne(URL(3)).flush(data);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [JourneyComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('shows the cohort step by step against the previous period, with the biggest drop', () => {
    const el: HTMLElement = create().nativeElement;
    expect(text(el)).toContain('Dossiers arrivés');
    expect(text(el)).toContain('période précédente : 8');
    expect(text(el)).toContain('avant : 45 min');
    const steps = el.querySelectorAll('.jr-step');
    expect(steps.length).toBe(5);
    expect(steps[3].classList).toContain('jr-step--drop');
    expect(text(steps[3] as HTMLElement)).toContain('Plus gros décrochage');
    expect(text(steps[3] as HTMLElement)).toContain('60 % de l’étape précédente');
    expect(text(steps[3] as HTMLElement)).toContain('\u22128 pts vs période précédente');
    expect(text(steps[4] as HTMLElement)).toContain('+5 pts vs période précédente');
    expect(text(el)).toContain('2 dossiers sur 10 arrivés depuis moins de 30 jours');
    expect(text(el)).toContain('Dont 1 dossier avec une visite réservée en ligne');
  });

  it('lists where dossiers stop and breaks down by source and agent', () => {
    const el: HTMLElement = create().nativeElement;
    const tables = el.querySelectorAll('table');
    expect(tables.length).toBe(3);
    const cells = (t: number, r: number) => Array.from(tables[t].querySelectorAll('tbody tr')[r].querySelectorAll('th, td')).map(c => c.textContent!.trim());
    expect(cells(0, 0)).toEqual(['Arrivés', '10', '100 %', '', '', '1', '2']);
    expect(cells(0, 2)).toEqual(['Qualifiés', '5', '50 %', '71 %', '2\u00a0j', '0', '2']);
    expect(cells(1, 1)).toEqual(['Téléphone', '5', '40 %', '0 %', '0 %', '—', '3']);
    expect(cells(2, 0)[0]).toBe('Salma');
  });

  it('filters on a source and keeps every source chip', () => {
    const fixture = create();
    fixture.componentInstance.selectSource('PHONE');
    httpMock.expectOne(URL(3, 'PHONE')).flush({ ...DATA, arrived: 5, bySource: [DATA.bySource[1]] });
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(fixture.componentInstance.sources().length).toBe(2);
    // Sans le découpage par source quand une source est choisie.
    expect(el.querySelectorAll('table').length).toBe(2);
    fixture.componentInstance.selectPeriod(12);
    httpMock.expectOne(URL(12, 'PHONE')).flush(DATA);
  });

  it('EX-CRM-090 : chaque parcours a ses étapes, la vente comme la location', () => {
    const none: HTMLElement = create().nativeElement;
    expect(text(none)).not.toContain('seulement');
    const sale: JourneyStep[] = [
      { ...STEP, key: 'OFFER', label: 'Offre', base: 4, reached: 2, shareOfBase: 0.5 },
      { ...STEP, key: 'COMPROMISE', label: 'Compromis', base: 4, reached: 1, shareOfBase: 0.25 },
    ];
    const rent: JourneyStep[] = [
      { ...STEP, key: 'APPLICATION', label: 'Candidature', base: 6, reached: 3, shareOfBase: 0.5 },
      { ...STEP, key: 'LANDLORD_APPROVAL', label: 'Accord du bailleur', base: 6, reached: 1, shareOfBase: 0.167 },
    ];
    const withSteps = (...branch: JourneyStep[]) => ({ ...DATA, steps: [...DATA.steps.slice(0, 4), ...branch, DATA.steps[4]] });

    const both: HTMLElement = create(withSteps(...sale, ...rent)).nativeElement;
    expect(text(both)).toContain('Offre et compromis : suivis dans les mandats de vente seulement (4 sur la période).');
    expect(text(both)).toContain('Candidature et accord du bailleur : suivis dans les mandats de location seulement (6 sur la période).');
    expect(text(both)).toContain('Les dossiers d’achat ou de location passent de la visite à la signature.');
    expect(Array.from(both.querySelectorAll('.jr-step__label')).map(l => l.textContent!.trim()))
      .toEqual(['Arrivés', 'Contactés', 'Qualifiés', 'Visite', 'Offre', 'Compromis', 'Candidature', 'Accord du bailleur', 'Gagnés']);

    // Location seule : rien n'est dit de l'offre ni du compromis.
    const rentOnly: HTMLElement = create(withSteps(...rent)).nativeElement;
    expect(text(rentOnly)).toContain('Candidature et accord du bailleur');
    expect(text(rentOnly)).not.toContain('Offre et compromis');
    expect(rentOnly.querySelectorAll('.jr-step').length).toBe(7);
  });

  it('shows an empty state when nothing arrived', () => {
    const el: HTMLElement = create({ ...DATA, arrived: 0, steps: [], bySource: [], byAgent: [] }).nativeElement;
    expect(text(el)).toContain('Aucun dossier arrivé sur la période');
  });

  it('formats delays and point differences', () => {
    expect(formatMinutes(25)).toBe('25\u00a0min');
    expect(formatMinutes(180)).toBe('3\u00a0h');
    expect(formatMinutes(4320)).toBe('3\u00a0j');
    expect(pointsDelta(0.3, 0.375)).toBe('\u22128\u00a0pts');
    expect(pointsDelta(0.31, 0.3)).toBe('+1\u00a0pt');
    expect(pointsDelta(0.3, 0.3)).toBe('=');
    expect(pointsDelta(0.3, null)).toBeNull();
  });
});
