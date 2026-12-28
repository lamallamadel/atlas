import { NO_ERRORS_SCHEMA } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { BaseChartDirective } from 'ng2-charts';
import { of, throwError } from 'rxjs';

import { ReportsDashboardComponent } from './reports-dashboard.component';
import { ScheduledReportsComponent } from './scheduled-reports.component';
import { ReportingApiService } from '../services/reporting-api.service';
import { ANALYTICS, KPI } from '../utils/report-view.fixtures';

describe('ReportsDashboardComponent', () => {
  let fixture: ComponentFixture<ReportsDashboardComponent>;
  const api = { getKpiReport: vi.fn(), getAnalyticsData: vi.fn() };
  const el = () => fixture.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');

  function open(): void {
    fixture = TestBed.createComponent(ReportsDashboardComponent);
    fixture.detectChanges();
  }

  beforeEach(() => {
    api.getKpiReport.mockReset().mockReturnValue(of(KPI));
    api.getAnalyticsData.mockReset().mockReturnValue(of(ANALYTICS));
    TestBed.configureTestingModule({ imports: [ReportsDashboardComponent], providers: [provideRouter([]), { provide: ReportingApiService, useValue: api }] });
    // Le dessin (canvas) n'existe pas dans jsdom : on vérifie les données et les textes.
    TestBed.overrideComponent(ReportsDashboardComponent, { remove: { imports: [BaseChartDirective, ScheduledReportsComponent] }, add: { schemas: [NO_ERRORS_SCHEMA] } });
  });

  it('affiche tout en français, sans code ni devise étrangère', () => {
    open();
    for (const t of ['Première réponse', 'Rendez-vous honorés', 'Délai moyen d’un gain', 'Dossiers gagnés',
      'Dossiers par étape', 'Nouveaux dossiers', 'Dossiers par agent', 'Origine des dossiers', 'Portail Atlas', 'Sans agent']) {
      expect(text()).toContain(t);
    }
    expect(text()).not.toMatch(/Average|Agent Performance|Funnel|Revenue|Rate|Count|€|QUALIF|UNKNOWN/);
  });

  it('change de période d’un clic', () => {
    open();
    const chip = [...el().querySelectorAll('button')].find(b => b.textContent!.trim() === '12 mois')!;
    chip.click();
    const [from, to] = api.getKpiReport.mock.calls.at(-1)!;
    expect((Date.parse(to) - Date.parse(from)) / 86_400_000).toBe(365);
  });

  it('refuse une période à l’envers sans interroger le serveur', () => {
    open();
    api.getKpiReport.mockClear();
    el().querySelector<HTMLButtonElement>('[aria-controls=rpt-dates]')!.click();
    fixture.componentInstance.setDates('2026-12-10', '2026-12-01');
    fixture.detectChanges();
    expect(api.getKpiReport).not.toHaveBeenCalled();
    expect(text()).toContain('La date de fin est avant la date de début.');
  });

  it('dit quand les chiffres n’ont pas pu être lus, et propose de réessayer', () => {
    api.getKpiReport.mockReturnValue(throwError(() => new Error('500')));
    open();
    expect(el().querySelector('[role=alert]')!.textContent).toContain('n’ont pas pu être chargés');
    expect(text()).not.toContain('Dossiers par étape');
    api.getKpiReport.mockReturnValue(of(KPI));
    [...el().querySelectorAll('button')].find(b => b.textContent!.includes('Réessayer'))!.click();
    fixture.detectChanges();
    expect(text()).toContain('Dossiers par étape');
  });

  it('ouvre les dossiers de l’étape ou de l’origine choisie', () => {
    open();
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.componentInstance.openStage('NEW');
    expect(go).toHaveBeenLastCalledWith(['/pro/dossiers'], { queryParams: { status: 'NEW' } });
    fixture.componentInstance.openSource('PORTAIL');
    expect(go).toHaveBeenLastCalledWith(['/pro/dossiers'], { queryParams: { source: 'PORTAIL' } });
    go.mockClear();
    fixture.componentInstance.openSource('UNKNOWN');
    expect(go).not.toHaveBeenCalled();
  });

  it('sans dossier sur la période, le dit au lieu d’afficher des zéros', () => {
    api.getAnalyticsData.mockReturnValue(of({ ...ANALYTICS, agentPerformance: [], leadSources: [], conversionFunnel: [{ stage: 'NEW', count: 0, percentage: 0 }] }));
    open();
    expect(text()).toContain('Aucun dossier reçu sur la période');
  });
});
