import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { DossierStatusCardComponent } from './dossier-status-card.component';
import { StatusApprovalApiService } from '../services/status-approval-api.service';
import { AuthService } from '../services/auth.service';
import { DossierResponse, DossierStatus, DossierTransitions } from '../services/dossier-api.service';

const DOSSIER = { id: 7, orgId: 'ORG', status: 'QUALIFIED', statusCode: 'B2B_QUALIFIED', createdAt: '', updatedAt: '' } as unknown as DossierResponse;

const TRANSITIONS: DossierTransitions = {
  caseType: 'CRM_LEAD_B2B_DEMO',
  statusCode: 'B2B_QUALIFIED',
  statusLabel: 'Qualifiée',
  stage: 'OPEN',
  transitions: [
    { statusCode: 'B2B_SCHEDULED', label: 'Démo planifiée', stage: 'OPEN', requires: ['appointment'], reasons: [] },
    {
      statusCode: 'B2B_LOST', label: 'Perdue', stage: 'LOST', requires: ['lossReason'],
      reasons: [{ code: 'B2B_LOST_TIMING', label: 'Pas le bon moment' }, { code: 'B2B_LOST_OTHER', label: 'Autre' }],
    },
  ],
  steps: [
    { statusCode: 'B2B_NEW', label: 'Nouvelle demande', stage: 'OPEN' },
    { statusCode: 'B2B_QUALIFIED', label: 'Qualifiée', stage: 'OPEN' },
    { statusCode: 'B2B_SCHEDULED', label: 'Démo planifiée', stage: 'OPEN' },
    { statusCode: 'B2B_WON', label: 'Gagnée', stage: 'WON' },
  ],
};

describe('DossierStatusCardComponent', () => {
  let httpMock: HttpTestingController;

  function create() {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', DOSSIER);
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush(TRANSITIONS);
    fixture.detectChanges();
    return fixture;
  }

  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DossierStatusCardComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        // Pas de demande de passage en attente sur ces dossiers.
        { provide: StatusApprovalApiService, useValue: { list: () => of([]) } },
        { provide: AuthService, useValue: { hasRole: () => false, getUserId: () => 'agent-1' } },
      ],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('shows the current status and the actions allowed by the server', () => {
    const el: HTMLElement = create().nativeElement;
    expect(text(el)).toContain('Qualifiée');
    expect(text(el)).toContain('Démo planifiée');
    expect(text(el)).toContain('Marquer perdue');
    expect(text(el)).toContain('nécessite un rendez-vous planifié');
  });

  it('« Perdue » annonce les rendez-vous qui seront annulés', () => {
    const fixture = create();
    fixture.componentRef.setInput('upcoming', 2);
    const el: HTMLElement = fixture.nativeElement;
    [...el.querySelectorAll('button')].find(b => b.textContent!.includes('Marquer perdue'))!.click();
    fixture.detectChanges();
    expect(text(el)).toContain('Ses 2 rendez-vous à venir seront annulés');
  });

  it('dessine la ligne des étapes : faites, en cours, permises (boutons), à venir ; « Perdue » à part', () => {
    const el: HTMLElement = create().nativeElement;
    expect(el.querySelector('ds-card')).toBeNull();
    const steps = [...el.querySelectorAll<HTMLElement>('ol[aria-label="Étapes du dossier"] > li')];
    expect(steps.map(li => text(li).trim().replace(/^\d ?/, ''))).toEqual(
      ['Nouvelle demande (passée)', 'Qualifiée', 'Démo planifiée', 'Gagnée']);
    expect(steps.map(li => li.getAttribute('aria-current'))).toEqual([null, 'step', null, null]);
    // Seule l'étape que le serveur permet est un bouton.
    expect(steps.map(li => !!li.querySelector('button'))).toEqual([false, false, true, false]);
    // Maquette : « Marquer perdue » et le bouton principal vers l'étape suivante permise.
    const actions = text(el.querySelector<HTMLElement>('.st-actions')!);
    expect(actions).toContain('Marquer perdue');
    expect(actions).toContain('Passer à Démo planifiée →');
  });

  it('une étape sautée se lit « non faite », pas « passée »', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'B2B_WON' });
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush({
      ...TRANSITIONS, statusCode: 'B2B_WON', statusLabel: 'Gagnée', stage: 'WON', transitions: [],
      steps: TRANSITIONS.steps!.map(s => ({ ...s, reached: s.statusCode !== 'B2B_SCHEDULED' })),
    });
    fixture.detectChanges();
    const steps = [...(fixture.nativeElement as HTMLElement).querySelectorAll<HTMLElement>('ol[aria-label="Étapes du dossier"] > li')];
    expect(steps.map(li => text(li).trim())).toEqual(['Nouvelle demande (passée)', 'Qualifiée (passée)', 'Démo planifiée (non faite)', 'Gagnée']);
  });

  it('dossier perdu : la raison de ne plus avancer est visible, aucune étape en cours', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'B2B_LOST' });
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush({ ...TRANSITIONS, statusCode: 'B2B_LOST', statusLabel: 'Perdue', stage: 'LOST', transitions: [] });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[aria-current]')).toBeNull();
    expect(text(fixture.nativeElement)).toContain('Perdue');
    expect(text(fixture.nativeElement)).toContain('Dossier clôturé.');
  });

  it('garde le statut affiché quand les étapes ne se chargent pas', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', DOSSIER);
    fixture.componentRef.setInput('label', 'Qualifiée');
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush(null, { status: 500, statusText: 'KO' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Qualifiée');
    expect(text(fixture.nativeElement)).toContain('Étapes suivantes indisponibles.');
  });

  it('announces a visit that needs a completed appointment (mandates)', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'CRM_VISIT_PLANNED' });
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush({
      caseType: 'CRM_MANDATE_SALE', statusCode: 'CRM_VISIT_PLANNED', statusLabel: 'Visite planifiée', stage: 'OPEN',
      transitions: [{ statusCode: 'CRM_VISIT_DONE', label: 'Visite faite', stage: 'OPEN', requires: ['completedAppointment'], reasons: [] }],
    });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('nécessite un rendez-vous marqué effectué');
  });

  it('moves to a status that needs nothing more', () => {
    const fixture = create();
    const cmp = fixture.componentInstance;
    let emitted: DossierResponse | undefined;
    cmp.changed.subscribe(d => (emitted = d));

    cmp.choose(TRANSITIONS.transitions[0]);
    const req = httpMock.expectOne('/api/v1/dossiers/7/status');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({ statusCode: 'B2B_SCHEDULED' });
    req.flush({ ...DOSSIER, statusCode: 'B2B_SCHEDULED', status: DossierStatus.APPOINTMENT });
    expect(emitted?.statusCode).toBe('B2B_SCHEDULED');
  });

  it('asks for the loss reason before losing the dossier', () => {
    const fixture = create();
    const cmp = fixture.componentInstance;

    cmp.choose(TRANSITIONS.transitions[1]);
    httpMock.expectNone('/api/v1/dossiers/7/status');
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Raison — Perdue');

    cmp.reason = 'B2B_LOST_TIMING';
    cmp.confirm(TRANSITIONS.transitions[1]);
    expect(httpMock.expectOne('/api/v1/dossiers/7/status').request.body)
      .toEqual({ statusCode: 'B2B_LOST', lossReason: 'B2B_LOST_TIMING' });
  });

  it('asks for a loss reason on a lead too, even when the workflow does not require it', () => {
    const cmp = create().componentInstance;
    const lost = {
      statusCode: 'CRM_CLOSED_LOST', label: 'Perdu', stage: 'LOST', requires: [],
      reasons: [{ code: 'PRICE_TOO_HIGH', label: 'Prix trop élevé' }],
    } as DossierTransitions['transitions'][number];

    cmp.choose(lost);
    httpMock.expectNone('/api/v1/dossiers/7/status');
    cmp.reason = 'PRICE_TOO_HIGH';
    cmp.confirm(lost);
    expect(httpMock.expectOne('/api/v1/dossiers/7/status').request.body)
      .toEqual({ statusCode: 'CRM_CLOSED_LOST', lossReason: 'PRICE_TOO_HIGH' });
  });

  it('keeps the actions when the server refuses, and explains why', () => {
    const cmp = create().componentInstance;
    cmp.choose(TRANSITIONS.transitions[0]);
    httpMock.expectOne('/api/v1/dossiers/7/status').flush(
      { properties: { validationErrors: { requiredFieldsActionableMessages: ['Planifiez d\'abord un rendez-vous sur ce dossier.'] } } },
      { status: 400, statusText: 'Bad Request' });
    expect(cmp.busy()).toBe(false);
    expect(cmp.state()?.transitions.length).toBe(2);
  });

  const BUYER: DossierTransitions = {
    caseType: 'CRM_LEAD_BUY', statusCode: 'CRM_VISIT_PLANNED', statusLabel: 'Visite planifiée', stage: 'OPEN',
    transitions: [{ statusCode: 'CRM_CLOSED_WON', label: 'Gagné', stage: 'WON', requires: [], reasons: [] }],
    steps: [{ statusCode: 'CRM_VISIT_PLANNED', label: 'Visite planifiée', stage: 'OPEN' }, { statusCode: 'CRM_CLOSED_WON', label: 'Gagné', stage: 'WON' }],
  };

  it('« Gagné » d’un acheteur demande le bien et le prix avant de changer quoi que ce soit', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'CRM_VISIT_PLANNED' });
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush(BUYER);
    fixture.detectChanges();
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('ol button')!.click();
    fixture.detectChanges();
    httpMock.expectOne({ method: 'GET', url: '/api/v1/dossiers/7/sale' }).flush({ rental: false, suggestedAnnonceId: null, listings: [], upcoming: [] });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Prix final');
  });

  it('« Gagné » d’un mandat demande aussi le prix', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'CRM_COMPROMISE_SIGNED' });
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush({ ...BUYER, caseType: 'CRM_MANDATE_SALE' });
    fixture.componentInstance.choose(BUYER.transitions[0]);
    expect(fixture.componentInstance.sale()?.statusCode).toBe('CRM_CLOSED_WON');
  });

  it('un autre dossier gagné demande une confirmation', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'CRM_VISIT_PLANNED' });
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush({ ...BUYER, caseType: 'CRM_LEAD_B2B_DEMO' });
    fixture.componentInstance.choose(BUYER.transitions[0]);
    fixture.detectChanges();
    httpMock.expectNone(r => r.method === 'PATCH');
    fixture.componentInstance.confirm(BUYER.transitions[0]);
    expect(httpMock.expectOne(r => r.method === 'PATCH').request.body).toEqual({ statusCode: 'CRM_CLOSED_WON' });
  });

  it('dossier déposé dans « Gagné » du tableau : le formulaire s’ouvre seul, une fois', () => {
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'CRM_VISIT_PLANNED' });
    fixture.componentRef.setInput('open', 'WON');
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/7/transitions').flush(BUYER);
    expect(fixture.componentInstance.sale()?.statusCode).toBe('CRM_CLOSED_WON');
  });

  it('EX-CRM-052 : avec deux clôtures perdues, la raison demandée est celle de la colonne où la carte est déposée', () => {
    const reasons = [{ code: 'PRICE_TOO_HIGH', label: 'Prix trop élevé' }];
    const two = {
      ...BUYER,
      transitions: [
        { statusCode: 'CRM_CLOSED_LOST', label: 'Perdu', stage: 'LOST', requires: [], reasons },
        { statusCode: 'CRM_DISQUALIFIED', label: 'Disqualifié', stage: 'LOST', requires: [], reasons },
      ],
    };
    const open = (code: string | null) => {
      const fixture = TestBed.createComponent(DossierStatusCardComponent);
      fixture.componentRef.setInput('dossier', { ...DOSSIER, statusCode: 'CRM_VISIT_PLANNED' });
      fixture.componentRef.setInput('open', 'LOST');
      fixture.componentRef.setInput('openCode', code);
      fixture.detectChanges();
      httpMock.expectOne('/api/v1/dossiers/7/transitions').flush(two);
      return fixture.componentInstance.pending()?.statusCode;
    };
    expect(open('CRM_DISQUALIFIED')).toBe('CRM_DISQUALIFIED');
    // Sans étape précisée, ou avec une étape que le dossier ne peut pas atteindre : la première clôture.
    expect(open(null)).toBe('CRM_CLOSED_LOST');
    expect(open('CRM_ARCHIVED')).toBe('CRM_CLOSED_LOST');
  });
});
