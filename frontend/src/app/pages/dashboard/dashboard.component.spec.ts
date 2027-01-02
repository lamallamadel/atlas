import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DashboardComponent } from './dashboard.component';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { provideRouter, Router } from '@angular/router';
import { Observable, of } from 'rxjs';
import { vi } from 'vitest';
import {
  DashboardKpiService,
  TrendsResponse} from '../../services/dashboard-kpi.service';
import { DossierResponse } from '../../services/dossier-api.service';
import { AnnonceApiService } from '../../services/annonce-api.service';
import { TrialChecklistApiService } from '../../services/trial-checklist-api.service';
import { AgencyFeedbackApiService } from '../../services/agency-feedback-api.service';
import { AuthService } from '../../services/auth.service';
import { AccountApiService } from '../../services/account-api.service';
import { BuyerInboxApiService, BuyerInboxResponse } from '../../services/buyer-inbox-api.service';
import {
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';

const text = (el: Element | null | undefined) =>
  (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

describe('DashboardComponent', () => {
  let component: DashboardComponent;
  let fixture: ComponentFixture<DashboardComponent>;
  let trendPeriods: (string | undefined)[];
  let recentFilters: (string | undefined)[];
  let annonceParams: unknown[];
  let trends: TrendsResponse;
  let dossiers: DossierResponse[];
  let inbox: BuyerInboxResponse;

  beforeEach(async () => {
    trendPeriods = [];
    recentFilters = [];
    annonceParams = [];
    trends = {
      annoncesPubliees: { currentValue: 12, previousValue: 12, percentageChange: null },
      dossiersATraiter: { currentValue: 4, previousValue: 4, percentageChange: null },
      nouveauxDossiers: { currentValue: 6, previousValue: 4, percentageChange: 50 }};
    dossiers = [];
    const day = new Date().toLocaleDateString('sv-SE');
    inbox = {
      items: [], counts: { UNANSWERED: 1, TASK: 2 },
      unanswered: [{ dossierId: 4, name: 'Imane', phone: '0611', source: null, since: `${day}T08:00:00`, unassigned: true }],
      silent: [],
      appointments: [
        { id: 1, dossierId: 5, name: 'Mehdi', phone: null, startTime: `${day}T15:00:00`, location: 'Maârif' },
        { id: 2, dossierId: 6, name: 'Plus tard', phone: null, startTime: '2099-01-01T10:00:00', location: null },
      ],
    };

    const mockDashboardKpiService: Pick<DashboardKpiService, 'getTrends' | 'getRecentDossiers'> = {
      getTrends: (period?: string): Observable<TrendsResponse> => {
        trendPeriods.push(period);
        return of(trends);
      },
      getRecentDossiers: (filter?: string): Observable<DossierResponse[]> => {
        recentFilters.push(filter);
        return of(dossiers);
      }};
    const mockAnnonceApi = {
      list: (params: unknown) => {
        annonceParams.push(params);
        return of({ content: [
          { id: 1, title: 'Villa Malabata', city: 'Tanger', status: 'PUBLISHED', price: 1, currency: 'MAD' },
          { id: 2, title: 'Studio centre', city: 'Tanger', status: 'DRAFT', price: 1, currency: 'MAD' },
        ], totalElements: 2 });
      }};

    await TestBed.configureTestingModule({
      imports: [NoopAnimationsModule, DashboardComponent],
      providers: [
        provideRouter([]),
        { provide: DashboardKpiService, useValue: mockDashboardKpiService },
        { provide: AnnonceApiService, useValue: mockAnnonceApi },
        // Liste de démarrage de l'essai : agence payante, la carte reste cachée.
        { provide: TrialChecklistApiService, useValue: { get: () => of({ subscriptionState: 'ACTIVE', trialEndsAt: null, steps: [], doneCount: 0, totalCount: 4 }) } },
        // Demande d'avis : rien à demander ici.
        { provide: AgencyFeedbackApiService, useValue: { prompt: () => of({ due: false, consentText: '', review: null }) } },
        { provide: AuthService, useValue: { hasRole: () => true } },
        { provide: AccountApiService, useValue: { me: () => of({ firstName: 'Salma', name: 'Salma Idrissi' }) } },
        { provide: BuyerInboxApiService, useValue: { inbox: () => of(inbox) } },
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]}).compileComponents();

    fixture = TestBed.createComponent(DashboardComponent);
    component = fixture.componentInstance;
  });

  function kpiTexts(): string[] {
    return Array.from(fixture.nativeElement.querySelectorAll('ds-kpi-card')).map(e => text(e as Element));
  }

  it('shows three KPIs named after what they count, with no invented figure', async () => {
    fixture.detectChanges();
    await new Promise(r => setTimeout(r, 1100));
    fixture.detectChanges();

    const cards = kpiTexts();
    expect(cards.length).toBe(3);
    expect(cards[0]).toContain('12');
    expect(cards[0]).toContain('Annonces publiées');
    expect(cards[1]).toContain('4');
    expect(cards[1]).toContain('Dossiers à traiter');
    expect(cards[2]).toContain('6');
    expect(cards[2]).toContain('Nouveaux dossiers');
    expect(cards[2]).toContain('+50%');
    const all = cards.join(' | ');
    expect(all).not.toContain('WhatsApp');
    expect(all).not.toContain('Leads');
    expect(all).not.toContain('Portefeuille');
    // Pas de courbe inventée
    expect(fixture.nativeElement.querySelector('.ds-kpi__spark')).toBeNull();
  });

  it('shows no trend on stock figures and no percentage when there is nothing to compare', async () => {
    trends['nouveauxDossiers'] = { currentValue: 3, previousValue: 0, percentageChange: null };
    fixture.detectChanges();
    await new Promise(r => setTimeout(r, 1100));
    fixture.detectChanges();

    const deltas = fixture.nativeElement.querySelectorAll('.ds-kpi__delta');
    expect(deltas.length).toBe(0);
  });

  it('says which period the new dossiers cover and asks the API for it', () => {
    fixture.detectChanges();
    expect(trendPeriods[0]).toBe('TODAY');
    expect(kpiTexts()[2]).toContain("comparé à hier à la même heure");

    component.onPeriodChange('LAST_7_DAYS');
    fixture.detectChanges();
    expect(trendPeriods.at(-1)).toBe('LAST_7_DAYS');
    expect(kpiTexts()[2]).toContain('7 derniers jours');
  });

  it('opens the list matching each KPI', () => {
    fixture.detectChanges();
    const router = TestBed.inject(Router);
    const nav = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    component.onKpiCardClick('annoncesPubliees');
    expect(nav).toHaveBeenLastCalledWith(['/pro/annonces'], { queryParams: { status: 'PUBLISHED' } });
    component.onKpiCardClick('dossiersATraiter');
    expect(nav).toHaveBeenLastCalledWith(['/pro/dossiers'], { queryParams: { status: 'NEW' } });
    component.onKpiCardClick('nouveauxDossiers');
    expect(nav).toHaveBeenLastCalledWith(['/pro/dossiers']);
  });

  it('shows the latest listings, whatever their AI score', () => {
    fixture.detectChanges();
    const rows = Array.from(fixture.nativeElement.querySelectorAll('.annonce-row')).map(e => text(e as Element));
    expect(rows.length).toBe(2);
    expect(rows[0]).toContain('Villa Malabata');
    expect(annonceParams[0]).toEqual({ size: 5, sort: 'updatedAt,desc' });
  });

  it('labels dossier statuses in French with the matching badge', () => {
    dossiers = [
      { id: 1, leadName: 'Samira', status: 'QUALIFYING', createdAt: '2026-12-01T10:00:00' } as DossierResponse,
      { id: 2, leadName: 'Karim', status: 'APPOINTMENT', createdAt: '2026-12-01T10:00:00' } as DossierResponse,
    ];
    fixture.detectChanges();
    const rows = Array.from(fixture.nativeElement.querySelectorAll('.dossier-row')).map(e => text(e as Element));
    expect(rows[0]).toContain('En qualification');
    expect(rows[1]).toContain('Rendez-vous');
    expect(rows.join(' ')).not.toContain('QUALIFYING');
    expect(component.getDossierBadgeStatus('QUALIFYING')).toBe('qualification');
    expect(component.getDossierBadgeStatus('QUALIFIED')).toBe('qualification');
    expect(component.getDossierBadgeStatus('APPOINTMENT')).toBe('rdv');
  });

  it('sends the chosen filter for the latest dossiers', () => {
    fixture.detectChanges();
    expect(recentFilters[0]).toBe('A_TRAITER');
    component.onDossierFilterChange('ASSIGNES');
    expect(recentFilters.at(-1)).toBe('ASSIGNES');
  });

  it('opens the lead import from the empty state, not the new dossier form', () => {
    const router = TestBed.inject(Router);
    const nav = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const action = component.getEmptyStateSecondaryAction();
    expect(action.label).toBe('Importer des leads');
    action.handler();
    expect(nav).toHaveBeenCalledWith(['/pro/dossiers'], { queryParams: { import: '1' } });
  });

  it('salue par le prénom et montre la journée : rendez-vous du jour et clients qui attendent', () => {
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el.querySelector('h1'))).toContain('Bonjour Salma');
    expect(component.daySummary()).toBe('3 actions attendent sur la page Relances et 1 rendez-vous est prévu aujourd’hui.');
    const agenda = Array.from(el.querySelectorAll('.day-agenda__item')).map(e => text(e));
    expect(agenda.length).toBe(1);
    expect(agenda[0]).toContain('15:00');
    expect(agenda[0]).toContain('Mehdi');
    expect(agenda[0]).toContain('Maârif');
    const waiting = Array.from(el.querySelectorAll('.waiting-list__item')).map(e => text(e));
    expect(waiting[0]).toContain('Imane');
    expect(waiting[0]).toContain('personne ne s’en occupe');
    expect(el.querySelector('.waiting-list__item .waiting-list__icon')).not.toBeNull();
  });

  it('dessine la courbe des cartes et mène à tous les dossiers', () => {
    trends['nouveauxDossiers'] = { currentValue: 3, previousValue: 1, percentageChange: 200, series: [0, 1, 0, 2, 0, 0, 1] };
    component.loadKpis();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(component.kpiCards.nouveauxDossiers.series).toEqual([0, 1, 0, 2, 0, 0, 1]);
    expect(el.querySelectorAll('.ds-kpi__spark').length).toBeGreaterThan(0);
    const all = Array.from(el.querySelectorAll('a')).find(a => text(a).includes('Voir tous les dossiers'));
    expect(all?.getAttribute('href')).toBe('/pro/dossiers');
    expect(el.querySelector('[aria-label="Exporter les derniers dossiers en CSV"]')).not.toBeNull();
  });
});
