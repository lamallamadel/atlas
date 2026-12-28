import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';

import { DsToastService } from '../design-system';
import { AnalyticsApiService, ScheduledReportResponse } from '../services/analytics-api.service';
import { TeamApiService } from '../services/team-api.service';
import { ScheduledReportsComponent } from './scheduled-reports.component';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';

const REPORT: ScheduledReportResponse = {
  id: 4, name: 'Point direction', frequency: 'WEEKLY', dayOfWeek: 'MONDAY', dayOfMonth: 1, hour: 8, enabled: true,
  recipients: ['u-mgr', 'u-parti'], nextRunAt: '2026-12-28T08:00:00', lastRunAt: '2026-12-21T08:00:00', lastStatus: 'FAILED',
  lastError: 'L’e-mail n’est pas parti : le serveur d’envoi l’a refusé.', createdAt: '', updatedAt: '',
};
const TEAM = [
  { userId: 'u-mgr', name: 'Nadia Idrissi', email: 'n@agence.ma', role: 'MANAGER', enabled: true },
  { userId: 'u-agent', name: 'Omar Tazi', email: 'o@agence.ma', role: 'AGENT', enabled: true },
];

describe('ScheduledReportsComponent', () => {
  let fixture: ComponentFixture<ScheduledReportsComponent>;
  const api = {
    getScheduledReports: vi.fn(), createScheduledReport: vi.fn(), updateScheduledReport: vi.fn(), runScheduledReport: vi.fn(),
    deleteScheduledReport: vi.fn(),
  };
  const team = { members: vi.fn() };
  const toast = { success: vi.fn(), error: vi.fn() };
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  function open(list: ScheduledReportResponse[] = [REPORT]): ScheduledReportsComponent {
    api.getScheduledReports.mockReturnValue(of({ content: list }));
    fixture = TestBed.createComponent(ScheduledReportsComponent);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  beforeEach(() => {
    vi.resetAllMocks();
    team.members.mockReturnValue(of(TEAM));
    TestBed.configureTestingModule({
      imports: [ScheduledReportsComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AnalyticsApiService, useValue: api }, { provide: TeamApiService, useValue: team }, { provide: DsToastService, useValue: toast },
      ],
    });
  });

  it('montre le rythme, les destinataires, le prochain envoi et la raison d’un échec', () => {
    open();
    expect(text()).toContain('Chaque lundi à 8 h · Nadia Idrissi et 1 autre');
    expect(text()).toContain('Prochain envoi : 28 décembre 2026');
    expect(text()).toContain('le serveur d’envoi l’a refusé');
  });

  it('ne propose que les managers et administrateurs, et demande un destinataire', () => {
    const cmp = open([]);
    cmp.edit(null);
    fixture.detectChanges();
    expect(text()).toContain('Nadia Idrissi');
    expect(text()).not.toContain('Omar Tazi');
    cmp.save();
    fixture.detectChanges();
    expect(text()).toContain('Choisissez au moins un destinataire.');
    expect(api.createScheduledReport).not.toHaveBeenCalled();
  });

  it('enregistre des nombres et retire un membre parti', () => {
    const cmp = open();
    api.updateScheduledReport.mockReturnValue(of(REPORT));
    cmp.edit(REPORT);
    cmp.form.update(f => ({ ...f!, frequency: 'MONTHLY', dayOfMonth: '31', hour: '9' }));
    cmp.save();
    expect(api.updateScheduledReport).toHaveBeenCalledWith(4, expect.objectContaining({ frequency: 'MONTHLY', dayOfMonth: 31, hour: 9, recipients: ['u-mgr'] }));
    expect(cmp.form()).toBeNull();
  });

  it('garde la saisie et dit pourquoi le serveur a refusé', () => {
    const cmp = open([]);
    api.createScheduledReport.mockReturnValue(throwError(() => ({ error: { detail: 'TEAM_UNAVAILABLE: La liste des membres ne répond pas.' } })));
    cmp.edit(null);
    cmp.form()!.recipients['u-mgr'] = true;
    cmp.save();
    fixture.detectChanges();
    expect(text()).toContain('La liste des membres ne répond pas.');
    expect(cmp.form()).not.toBeNull();
  });

  it('n’annonce pas un envoi réussi quand il a échoué', () => {
    const cmp = open();
    api.runScheduledReport.mockReturnValue(of(REPORT));
    cmp.run(REPORT);
    expect(toast.success).not.toHaveBeenCalled();
    expect(toast.error).toHaveBeenCalledWith(REPORT.lastError);
  });

  it('demande confirmation avant de supprimer', () => {
    const cmp = open();
    api.deleteScheduledReport.mockReturnValue(of(undefined));
    cmp.removing.set(4);
    fixture.detectChanges();
    expect(text()).toContain('Supprimer cet envoi programmé ? Les rapports déjà envoyés restent chez leurs destinataires.');
    cmp.remove(REPORT);
    fixture.detectChanges();
    expect(text()).toContain('Aucun envoi programmé.');
  });

  it('dit quand la liste des membres n’est pas disponible', () => {
    team.members.mockReturnValue(of([{ userId: 'u', name: 'Vu dans un dossier', role: null }]));
    open([]).edit(null);
    fixture.detectChanges();
    expect(text()).toContain('n’est pas disponible pour le moment');
  });
});
