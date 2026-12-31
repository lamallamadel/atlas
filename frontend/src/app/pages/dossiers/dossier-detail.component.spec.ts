import type { Mock } from 'vitest';
import { Component, NO_ERRORS_SCHEMA, input } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router } from '@angular/router';
import { NEVER, of, throwError, EMPTY } from 'rxjs';
import { DsToastService, DsDialogService } from '../../design-system';

import { DossierDetailComponent } from './dossier-detail.component';
import { CallsApiService } from '../../services/calls-api.service';
import { DossierListStateService } from '../../services/dossier-list-state.service';
import { RecentNavigationService } from '../../services/recent-navigation.service';
import { CollaborationService } from '../../services/collaboration.service';
import {
  DossierApiService,
  DossierResponse,
  DossierStatus} from '../../services/dossier-api.service';
import { PartiePrenanteApiService } from '../../services/partie-prenante-api.service';
import { MessageApiService } from '../../services/message-api.service';
import { AppointmentApiService } from '../../services/appointment-api.service';
import { ConsentementApiService } from '../../services/consentement-api.service';
import { AuditEventApiService } from '../../services/audit-event-api.service';
import { CommonTestingModule } from '../../testing/common-testing.module';
import { PhoneFormatPipe } from '../../pipes/phone-format.pipe';
import { AuthService } from '../../services/auth.service';

@Component({
  selector: 'app-badge-status',
  template: '',
  imports: [
    CommonTestingModule, // centralized: animations + forms + http testing
  ]})
class BadgeStatusStubComponent {
  readonly status = input<any>();
}

describe('DossierDetailComponent', () => {
  let component: DossierDetailComponent;
  let fixture: ComponentFixture<DossierDetailComponent>;

  let dossierApiService: AngularVitestPartialMock<DossierApiService>;
  let partiePrenanteApiService: AngularVitestPartialMock<PartiePrenanteApiService>;
  let messageApiService: AngularVitestPartialMock<MessageApiService>;
  let appointmentApiService: AngularVitestPartialMock<AppointmentApiService>;
  let consentementApiService: AngularVitestPartialMock<ConsentementApiService>;
  let auditEventApiService: AngularVitestPartialMock<AuditEventApiService>;
  let router: AngularVitestPartialMock<Router>;
  let toastService: AngularVitestPartialMock<DsToastService>;

  let activatedRouteStub: {
    snapshot: {
      paramMap: {
        get: Mock;
      };
    };
  };

  const mockDossier: DossierResponse = {
    id: 1,
    orgId: 'ORG123',
    annonceId: 10,
    leadPhone: '+33612345678',
    leadName: 'John Doe',
    leadSource: 'Website',
    status: DossierStatus.NEW,
    createdAt: '2024-01-15T10:00:00Z',
    updatedAt: '2024-01-15T10:00:00Z',
    createdBy: 'user1',
    updatedBy: 'user1',
    parties: []};

  const mockMessagesPage: any = {
    content: [],
    pageable: {
      sort: { empty: true, sorted: false, unsorted: true },
      offset: 0,
      pageNumber: 0,
      pageSize: 100,
      paged: true,
      unpaged: false},
    last: true,
    totalPages: 1,
    totalElements: 0,
    size: 100,
    number: 0,
    sort: { empty: true, sorted: false, unsorted: true },
    first: true,
    numberOfElements: 0,
    empty: true};

  const mockAppointmentsPage: any = {
    content: [],
    pageable: {
      sort: { empty: true, sorted: false, unsorted: true },
      offset: 0,
      pageNumber: 0,
      pageSize: 100,
      paged: true,
      unpaged: false},
    last: true,
    totalPages: 1,
    totalElements: 0,
    size: 100,
    number: 0,
    sort: { empty: true, sorted: false, unsorted: true },
    first: true,
    numberOfElements: 0,
    empty: true};

  const mockConsentementsPage: any = {
    content: [],
    pageable: {
      sort: { empty: true, sorted: false, unsorted: true },
      offset: 0,
      pageNumber: 0,
      pageSize: 100,
      paged: true,
      unpaged: false},
    last: true,
    totalPages: 1,
    totalElements: 0,
    size: 100,
    number: 0,
    sort: { empty: true, sorted: false, unsorted: true },
    first: true,
    numberOfElements: 0,
    empty: true};

  const mockAuditEventsPage: any = {
    content: [],
    pageable: {
      sort: { empty: true, sorted: false, unsorted: true },
      offset: 0,
      pageNumber: 0,
      pageSize: 10,
      paged: true,
      unpaged: false},
    last: true,
    totalPages: 1,
    totalElements: 0,
    size: 10,
    number: 0,
    sort: { empty: true, sorted: false, unsorted: true },
    first: true,
    numberOfElements: 0,
    empty: true};

  beforeEach(async () => {
    dossierApiService = {
      getById: vi.fn().mockName('DossierApiService.getById'),
      patchStatus: vi.fn().mockName('DossierApiService.patchStatus'),
      patchLead: vi.fn().mockName('DossierApiService.patchLead'),
      // Fiche par type (SF-03 lot 5) : chiffre clé, prochaine échéance, fiche du mandat.
      summaries: vi.fn().mockName('DossierApiService.summaries').mockReturnValue(of([])),
      mandateSheet: vi.fn().mockName('DossierApiService.mandateSheet').mockReturnValue(NEVER),
      specifyCaseType: vi.fn().mockName('DossierApiService.specifyCaseType'),
      // SF-31 : avis « même personne » sur la fiche.
      checkDuplicates: vi.fn().mockName('DossierApiService.checkDuplicates').mockReturnValue(of([])),
      // Carte « Statut » : transitions servies par le workflow du dossier.
      transitions: vi.fn().mockName('DossierApiService.transitions').mockReturnValue(
        of({ caseType: 'CRM_LEAD', statusCode: 'CRM_NEW', statusLabel: 'Nouveau', stage: 'OPEN', transitions: [] }))};
    partiePrenanteApiService = {
      list: vi.fn().mockName('PartiePrenanteApiService.list'),
      create: vi.fn().mockName('PartiePrenanteApiService.create'),
      update: vi.fn().mockName('PartiePrenanteApiService.update'),
      delete: vi.fn().mockName('PartiePrenanteApiService.delete')};
    messageApiService = {
      list: vi.fn().mockName('MessageApiService.list'),
      create: vi.fn().mockName('MessageApiService.create')};
    appointmentApiService = {
      list: vi.fn().mockName('AppointmentApiService.list'),
      create: vi.fn().mockName('AppointmentApiService.create'),
      update: vi.fn().mockName('AppointmentApiService.update'),
      delete: vi.fn().mockName('AppointmentApiService.delete')};
    consentementApiService = {
      list: vi.fn().mockName('ConsentementApiService.list'),
      create: vi.fn().mockName('ConsentementApiService.create'),
      update: vi.fn().mockName('ConsentementApiService.update'),
      delete: vi.fn().mockName('ConsentementApiService.delete')};
    auditEventApiService = {
      list: vi.fn().mockName('AuditEventApiService.list'),
      listByDossier: vi.fn().mockName('AuditEventApiService.listByDossier'),
      create: vi.fn().mockName('AuditEventApiService.create')};
    router = {
      navigate: vi.fn().mockName('Router.navigate'),
      createUrlTree: vi.fn().mockName('Router.createUrlTree'),
      serializeUrl: vi.fn().mockName('Router.serializeUrl'),
      events: EMPTY};
    router.createUrlTree.mockReturnValue({} as any);
    router.serializeUrl.mockReturnValue('');
    toastService = {
      success: vi.fn().mockName('DsToastService.success'),
      error: vi.fn().mockName('DsToastService.error'),
      info: vi.fn().mockName('DsToastService.info'),
      warning: vi.fn().mockName('DsToastService.warning')};

    activatedRouteStub = {
      snapshot: {
        paramMap: { get: vi.fn().mockReturnValue('1') }}};

    await TestBed.configureTestingModule({
      imports: [
        CommonTestingModule, // centralized: animations + forms + http testing
        DossierDetailComponent,
        BadgeStatusStubComponent,
        PhoneFormatPipe],
      providers: [
        { provide: DossierApiService, useValue: dossierApiService },
        // Carte « Agent » : rôles de l'utilisateur (agent simple ici).
        { provide: AuthService, useValue: { hasRole: () => false, getUserId: () => 'agent-1' } },
        {
          provide: PartiePrenanteApiService,
          useValue: partiePrenanteApiService},
        { provide: MessageApiService, useValue: messageApiService },
        { provide: AppointmentApiService, useValue: appointmentApiService },
        { provide: ConsentementApiService, useValue: consentementApiService },
        { provide: AuditEventApiService, useValue: auditEventApiService },
        { provide: Router, useValue: router },
        { provide: ActivatedRoute, useValue: activatedRouteStub },
        { provide: DsToastService, useValue: toastService },
        { provide: DsDialogService, useValue: { open: vi.fn().mockReturnValue({ closed: EMPTY }) } },
        {
          provide: RecentNavigationService,
          useValue: {
            addRecentItem: vi
              .fn()
              .mockName('RecentNavigationService.addRecentItem')}},
        {
          provide: CollaborationService,
          useValue: {
            initializeForDossier: vi.fn().mockResolvedValue(undefined),
            leaveDossier: vi.fn(),
            getEditUpdates: vi.fn().mockReturnValue(EMPTY),
            getActivityUpdates: vi.fn().mockReturnValue(EMPTY),
            updateCursor: vi.fn(),
            broadcastEdit: vi.fn()}}],
      // If more unknown components appear in template, this prevents NG0304 noise.
      schemas: [NO_ERRORS_SCHEMA]}).compileComponents();

    fixture = TestBed.createComponent(DossierDetailComponent);
    component = fixture.componentInstance;
  });

  it('n’a plus de colonne de gauche : le contenu prend toute la largeur', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('.ds-detail__left')).toBeNull();
    expect(el.querySelector('.ds-detail--wide .ds-detail__center')).not.toBeNull();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('les messages de l’espace client sont dans les échanges et la chronologie', () => {
    component.messages = [];
    component.spaceMessages = [
      { id: 4, author: 'CLIENT', body: 'Je préfère samedi.', at: '2026-12-28T10:00:00' },
      { id: 5, author: 'AGENT', body: 'C’est noté.', at: '2026-12-28T11:00:00' },
    ];
    expect(component.exchanges.map(m => [m.content, m.inbound])).toEqual([['C’est noté.', false], ['Je préfère samedi.', true]]);
    expect(component.receivedMessages).toMatchObject([{ content: 'Je préfère samedi.', channelLabel: 'Espace client' }]);
    expect(component.spaceReceived).toBe(1);
  });

  it('pendant le chargement, le titre ne montre pas « #null »', () => {
    dossierApiService.getById.mockReturnValue(NEVER);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('h1').textContent.trim()).toBe('Dossier');
  });

  it('should load dossier on init (ngOnInit -> loadDossier)', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    expect(dossierApiService.getById).toHaveBeenCalledWith(1);
    expect(component.dossier).toEqual(mockDossier);
    expect(component.selectedStatus).toEqual(DossierStatus.NEW);
    expect(component.loading).toBe(false);
  });

  it('should handle invalid dossier ID (NaN)', () => {
    activatedRouteStub.snapshot.paramMap.get.mockReturnValue('invalid');

    fixture.detectChanges();

    expect(component.error).toBe('ID invalide');
    expect(dossierApiService.getById).not.toHaveBeenCalled();
  });

  it('should handle 404 on load', () => {
    dossierApiService.getById.mockReturnValue(
      throwError(() => ({ status: 404 }))
    );
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    expect(component.error).toBe('Dossier introuvable');
    expect(component.loading).toBe(false);
  });

  it('should not call patchStatus if selectedStatus equals current dossier status', () => {
    component.dossier = { ...mockDossier, status: DossierStatus.NEW };
    component.selectedStatus = DossierStatus.NEW;

    component.updateStatus();

    expect(dossierApiService.patchStatus).not.toHaveBeenCalled();
  });

  it('should patch status and reload dossier on success', () => {
    const afterReload: DossierResponse = {
      ...mockDossier,
      status: DossierStatus.QUALIFIED};

    dossierApiService.getById
      .mockReturnValueOnce(of(mockDossier))
      .mockReturnValueOnce(of(afterReload));
    dossierApiService.patchStatus.mockReturnValue(of(afterReload));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    component.dossier = mockDossier;
    component.selectedStatus = DossierStatus.QUALIFIED;

    component.updateStatus();

    expect(dossierApiService.patchStatus).toHaveBeenCalledWith(
      1,
      DossierStatus.QUALIFIED
    );
    expect(toastService.success).toHaveBeenCalled();
    expect(dossierApiService.getById).toHaveBeenCalledTimes(2);
  });

  it('should show snackbar error if patchStatus fails', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    dossierApiService.patchStatus.mockReturnValue(
      throwError(() => ({ error: { message: 'Update failed' } }))
    );
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    component.dossier = mockDossier;
    component.selectedStatus = DossierStatus.QUALIFIED;
    component.updateStatus();

    expect(dossierApiService.patchStatus).toHaveBeenCalledWith(
      1,
      DossierStatus.QUALIFIED
    );
    expect(toastService.error).toHaveBeenCalledWith('Update failed');
    expect(component.updatingStatus).toBe(false);
  });

  it('should navigate back to dossiers list', () => {
    component.goBack();
    expect(router.navigate).toHaveBeenCalledWith(['/pro/dossiers'], { queryParams: {} });
  });

  it('revient à la liste avec le type et l’étape qu’on y avait choisis (SF-03 EX-CRM-049)', () => {
    TestBed.inject(DossierListStateService).remember({ type: 'CRM_MANDATE_SALE', etape: 'CRM_OFFER_RECEIVED' });
    const filtered = TestBed.createComponent(DossierDetailComponent).componentInstance;
    expect(filtered.listQuery).toEqual({ type: 'CRM_MANDATE_SALE', etape: 'CRM_OFFER_RECEIVED' });

    filtered.goBack();
    expect(router.navigate).toHaveBeenLastCalledWith(['/pro/dossiers'], {
      queryParams: { type: 'CRM_MANDATE_SALE', etape: 'CRM_OFFER_RECEIVED' },
    });
  });

  it('should render tabs in the template', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    // Angular Material MDC tabs render labels with role="tab"
    const tabs = compiled.querySelectorAll('[role="tab"]');
    expect(tabs.length).toBeGreaterThan(0);
  });

  it('should call MessageApiService.list on component initialization', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    expect(messageApiService.list).toHaveBeenCalledWith({
      dossierId: 1,
      size: 100,
      sort: 'timestamp,desc'});
  });

  it('should call AppointmentApiService.list on component initialization', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    expect(appointmentApiService.list).toHaveBeenCalledWith({
      dossierId: 1,
      size: 100,
      sort: 'startTime,desc'});
  });

  it('should call ConsentementApiService.list on component initialization', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    expect(consentementApiService.list).toHaveBeenCalledWith({
      dossierId: 1,
      size: 100,
      sort: 'updatedAt,desc'});
  });

  it('should call AuditEventApiService.listByDossier on component initialization', () => {
    dossierApiService.getById.mockReturnValue(of(mockDossier));
    messageApiService.list.mockReturnValue(of(mockMessagesPage));
    appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
    consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
    auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));

    fixture.detectChanges();

    expect(auditEventApiService.listByDossier).toHaveBeenCalledWith(1, {
      page: 0,
      size: 10,
      sort: 'createdAt,desc'});
  });
  describe('consentements : saisie agent et confirmation client', () => {
    const at = (iso: string) => iso;
    function consent(p: any) {
      return { id: p.id ?? 1, orgId: 'ORG', dossierId: 1, channel: 'WHATSAPP', consentType: 'MARKETING', status: 'GRANTED',
        meta: {}, createdAt: at('2026-11-20T10:00:00'), updatedAt: at('2026-11-20T10:00:00'), ...p };
    }

    it('accord de prospection noté par l’agent : à confirmer par le client', () => {
      component.consentements = [consent({ meta: { source: 'AGENT', method: 'PHONE_CALL', recordedBy: 'adel' } })] as any;
      expect(component.needsClientConfirmation('WHATSAPP' as any)).toBe(true);
      expect(component.consentSourceLabel(component.latestConsent('WHATSAPP' as any, 'MARKETING'))).toBe('noté par adel — au téléphone');
    });

    it('accord confirmé par le lien : plus rien à confirmer', () => {
      component.consentements = [consent({ meta: { source: 'CLIENT_LINK', doubleOptInConfirmed: true } })] as any;
      expect(component.needsClientConfirmation('WHATSAPP' as any)).toBe(false);
      expect(component.consentSourceLabel(component.latestConsent('WHATSAPP' as any, 'MARKETING'))).toBe('confirmé par le client');
    });

    it('le dernier consentement l’emporte ; seul un refus ou un retrait bloque la réponse WhatsApp', () => {
      component.consentements = [
        consent({ id: 1, consentType: 'TRANSACTIONNEL', status: 'GRANTED', updatedAt: '2026-11-19T10:00:00' }),
        consent({ id: 2, consentType: 'TRANSACTIONNEL', status: 'REVOKED', updatedAt: '2026-11-20T10:00:00' }),
      ] as any;
      expect(component.canReplyOnWhatsApp()).toBe(false); // retrait explicite : bloqué
      component.consentements = [] as any;
      expect(component.canReplyOnWhatsApp()).toBe(true);  // client qui écrit en premier : réponse possible
      component.consentements = [consent({ id: 4, consentType: 'TRANSACTIONNEL' })] as any;
      expect(component.canReplyOnWhatsApp()).toBe(true);
    });

    it('la saisie agent envoie la finalité, la source et le mode', () => {
      component.dossier = { ...mockDossier, id: 7 } as any;
      consentementApiService.create.mockReturnValue(of({} as any));
      consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
      component.recordForm = { channel: 'WHATSAPP' as any, purpose: 'TRANSACTIONNEL', decision: 'GRANTED' as any, method: 'IN_PERSON', note: ' visite du 20/11 ' };
      component.saveAgentConsent();
      expect(consentementApiService.create).toHaveBeenCalledWith({
        dossierId: 7, channel: 'WHATSAPP', consentType: 'TRANSACTIONNEL', status: 'GRANTED',
        meta: { source: 'AGENT', method: 'IN_PERSON', note: 'visite du 20/11' },
      });
      expect(toastService.success).toHaveBeenCalledWith('Consentement enregistré');
    });
  });
  describe('onglets regroupés', () => {
    it('7 onglets, et les anciens noms ouvrent la bonne vue', () => {
      expect(component.dossierTabs.map(t => t.value)).toEqual(['suivi', 'rendezvous', 'compromis', 'client', 'espace', 'ia', 'activite']);
      component.selectTab('messages-sortants');
      expect(component.activeTab).toBe('suivi');
      expect(component.exchangeView).toBe('messages-sortants');
      component.selectTab('historique');
      expect(component.activeTab).toBe('activite');
      expect(component.activityView).toBe('historique');
      for (const [ancien, nouveau] of [['informations', 'suivi'], ['echanges', 'suivi'], ['matching', 'suivi'], ['documents', 'compromis'],
        ['compromis', 'compromis'], ['parties', 'client'], ['consentements', 'client'], ['espace-client', 'espace'], ['rendezvous', 'rendezvous'], ['inconnu', 'suivi']]) {
        component.selectTab(ancien);
        expect([ancien, component.activeTab]).toEqual([ancien, nouveau]);
      }
    });

    it('en-tête : numéro, agent, origine', () => {
      component.dossier = { ...mockDossier, id: 42, assignedToName: 'Salma Idrissi', caseType: 'CRM_LEAD_BUY' };
      expect(component.headMeta).toContain('Dossier #42 · suivi par Salma Idrissi');
      component.dossier = { ...mockDossier, assignedToName: null, caseType: 'CRM_MANDATE_SALE' };
      expect(component.headMeta).toContain('à attribuer');
      // Une origine inconnue ne s'affiche pas (dossier né d'un mandat papier, par exemple).
      component.dossier = { ...mockDossier, id: 7, assignedToName: null, leadSource: undefined, source: 'UNKNOWN' as never };
      expect(component.headMeta).toBe('Dossier #7 · à attribuer');
    });

    it('accords : une ligne par canal et finalité, « non renseigné » sans réponse', () => {
      component.consentements = [
        { id: 1, dossierId: 1, channel: 'WHATSAPP', consentType: 'TRANSACTIONNEL', status: 'GRANTED', updatedAt: '2026-12-12T10:00:00' },
        { id: 2, dossierId: 1, channel: 'EMAIL', consentType: 'MARKETING', status: 'DENIED', updatedAt: '2026-12-12T10:00:00' },
      ] as any[];
      const rows = component.consentRows;
      expect(rows.length).toBe(6);
      const wa = rows.find(r => r.key === 'WHATSAPP-TRANSACTIONNEL')!;
      expect(wa.state).toBe('granted');
      expect(wa.text).toContain('accordé le 12');
      expect(rows.find(r => r.key === 'EMAIL-MARKETING')!.state).toBe('denied');
      expect(rows.find(r => r.key === 'SMS-TRANSACTIONNEL')).toEqual(expect.objectContaining({ state: 'none', text: 'non renseigné' }));
    });

    it('accords : montre la preuve, texte lu, version et langue (SF-31, EX-QDD-033)', () => {
      const proof = component.consentProof({
        id: 3, dossierId: 1, channel: 'WHATSAPP', consentType: 'TRANSACTIONNEL', status: 'GRANTED', updatedAt: '2026-12-12T10:00:00',
        meta: { source: 'PORTAIL_FORM', consentText: 'أوافق', consentTextVersion: 'PUBLIC_CONTACT_V1', consentLanguage: 'ar' }
      } as any);
      expect(proof).toEqual({ text: 'أوافق', details: 'version PUBLIC_CONTACT_V1 · lu en arabe' });
      expect(component.consentSourceLabel({ meta: { source: 'PORTAIL_FORM' } } as any)).toBe('formulaire du portail');
      expect(component.consentProof({ meta: {} } as any)).toBeNull();
    });

    it('montre la personne principale du dossier, une seule fois', () => {
      const d = { ...mockDossier, leadName: 'Salma Bennani', leadPhone: '+212 6 12 34 56 78', caseType: 'CRM_LEAD_BUY', parties: [] as any[] };
      component.dossier = d;
      expect(component.mainClient).toEqual({ name: 'Salma Bennani', phone: '+212 6 12 34 56 78', role: 'Acheteur' });
      component.dossier = { ...d, caseType: 'CRM_LEAD_RENT' };
      expect(component.mainClient?.role).toBe('Locataire');
      component.dossier = { ...d, parties: [{ id: 1, role: 'BUYER', firstName: 'S.', phone: '0612345678' }] as any[] };
      expect(component.mainClient).toBeNull();
      component.dossier = { ...d, leadName: undefined, leadPhone: undefined };
      expect(component.mainClient).toBeNull();
    });

    it('en-tête : le type de dossier puis le client ; « Archiver » seulement une fois clôturé', () => {
      component.dossier = { ...mockDossier, leadName: 'Salma Bennani', caseType: 'CRM_LEAD_BUY', status: DossierStatus.QUALIFIED };
      expect([component.titleKind, component.titleName, component.closed]).toEqual(['Achat', 'Salma Bennani', false]);
      component.dossier = { ...mockDossier, leadName: 'Salma Bennani', caseType: 'CRM_MANDATE_SALE', status: DossierStatus.WON };
      expect([component.titleKind, component.closed]).toEqual(['Mandat de vente', true]);
      component.dossier = { ...mockDossier, status: DossierStatus.LOST };
      expect(component.closed).toBe(true);
    });

    it('personnes et accords : une liste pour Suivi et « Personnes et accords », le client choisi par défaut', () => {
      const d = { ...mockDossier, leadName: 'Salma Bennani', leadPhone: '0612345678', caseType: 'CRM_LEAD_BUY',
        parties: [{ id: 3, role: 'NOTARY', name: 'Me Alaoui', contactId: 9 }, { id: 4, role: 'BANK', name: 'Banque X' }] as any[] };
      component.dossier = d;
      expect(component.people.map(p => [p.key, p.name, p.main, p.contactId])).toEqual(
        [['main', 'Salma Bennani', true, null], ['p3', 'Me Alaoui', false, 9], ['p4', 'Banque X', false, null]]);
      expect(component.people).toBe(component.people);
      expect(component.selectedPerson?.key).toBe('main');
      expect(component.clientName).toBe('Salma Bennani');
      component.selectedPersonKey = 'p3';
      expect(component.selectedPerson?.name).toBe('Me Alaoui');
      // Le client déjà ajouté parmi les personnes reste la personne principale, une seule fois.
      component.dossier = { ...d, parties: [{ id: 5, role: 'BUYER', name: 'Salma Bennani', phone: '0612345678' }] as any[] };
      component.selectedPersonKey = null;
      expect(component.people.map(p => [p.key, p.main])).toEqual([['p5', true]]);
      expect(component.selectedPerson?.key).toBe('p5');
    });

    it('appel lancé depuis un autre onglet : la fiche revient sur Suivi pour noter l’appel', () => {
      const calls = TestBed.inject(CallsApiService);
      dossierApiService.getById.mockReturnValue(NEVER);
      fixture.detectChanges();
      component.dossier = { ...mockDossier, id: 1 };
      component.activeTab = 'client';
      component.pane = 'client';
      calls.logRequested.set(2);
      fixture.detectChanges();
      expect(component.activeTab).toBe('client');
      calls.logRequested.set(1);
      fixture.detectChanges();
      expect([component.activeTab, component.pane]).toEqual(['suivi', 'echanges']);
      calls.logRequested.set(null);
    });

    it('l’onglet s’appelle « Personnes et accords » ; un clic sur une personne dans Suivi y montre ses accords', () => {
      expect(component.dossierTabs.find(t => t.value === 'client')?.label).toBe('Personnes et accords');
      component.dossier = { ...mockDossier, leadName: 'Salma Bennani', leadPhone: '0612345678', caseType: 'CRM_LEAD_BUY',
        parties: [{ id: 3, role: 'NOTARY', name: 'Me Alaoui', contactId: 9 }] as any[] };
      component.activeTab = 'suivi';
      component.openPersonAccords({ key: 'p3', contactId: 9, main: false, name: 'Me Alaoui' });
      expect([component.activeTab, component.selectedPerson?.name]).toEqual(['client', 'Me Alaoui']);
      // Après l'affaire, la carte ne connaît que la fiche contact : on retrouve la personne par elle.
      component.openPersonAccords({ key: null, contactId: 9, main: false, name: 'Me Alaoui' });
      expect(component.selectedPerson?.key).toBe('p3');
      component.openPersonAccords({ key: null, contactId: 77, main: true, name: 'Salma Bennani' });
      expect(component.selectedPerson?.key).toBe('main');
      // Copropriétaire lié à l'affaire, absent des personnes ajoutées : ses propres accords, jamais ceux du client.
      component.openPersonAccords({ key: null, contactId: 55, main: false, name: 'Karim Tazi' });
      expect(component.selectedPerson).toEqual(expect.objectContaining({ name: 'Karim Tazi', contactId: 55, main: false }));
    });

    it('CA-CRM-13 : le titre et le rôle viennent du référentiel de type, jamais d’un morceau du code', () => {
      const of = (caseType: string | undefined) => {
        component.dossier = { ...mockDossier, id: 42, caseType, assignedToName: undefined, leadSource: undefined, source: undefined };
        return [component.titleKind, component.headRole || component.headMeta.split(' · ')[0], component.type.tone];
      };
      expect(of('CRM_MANDATE_RENT')).toEqual(['Mandat de location', 'Bailleur', 'copper']);
      expect(of('CRM_LEAD_RENT')).toEqual(['Location', 'Locataire', 'marine']);
      expect(of('CRM_MANDATE_SALE')).toEqual(['Mandat de vente', 'Vendeur', 'copper']);
      expect(of('CRM_LEAD_BUY')).toEqual(['Achat', 'Acquéreur', 'marine']);
      expect(of('CRM_LEAD')).toEqual(['Prospect', 'Client', 'neutral']);
      // Type absent : le nom seul, et aucun rôle affirmé.
      expect(of(undefined)).toEqual(['', 'Dossier #42', 'neutral']);
    });

    it('CA-CRM-19 : l’onglet des documents porte le nom du type, sans changer d’identifiant', () => {
      const load = (caseType: string) => {
        dossierApiService.getById.mockReturnValue(of({ ...mockDossier, caseType }));
        component.loadDossier();
        return component.dossierTabs.find(t => t.value === 'compromis')?.label;
      };
      messageApiService.list.mockReturnValue(of(mockMessagesPage));
      appointmentApiService.list.mockReturnValue(of(mockAppointmentsPage));
      consentementApiService.list.mockReturnValue(of(mockConsentementsPage));
      auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));
      expect(load('CRM_LEAD_RENT')).toBe('Bail et documents');
      // Un lien existant vers l'onglet documents ouvre toujours le même onglet.
      component.selectTab('documents');
      expect(component.activeTab).toBe('compromis');
      expect(load('CRM_MANDATE_SALE')).toBe('Mandat et documents');
      expect(load('CRM_LEAD_BUY')).toBe('Compromis et documents');
      expect(load('CRM_LEAD_B2B_DEMO')).toBe('Documents');
      expect(component.dossierTabs.map(t => t.value).slice(0, 7)).toEqual(['suivi', 'rendezvous', 'compromis', 'client', 'espace', 'ia', 'activite']);
    });

    it('EX-CRM-053 : chiffre clé du type et accès direct au client dans l’en-tête', () => {
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD_RENT', leadPhone: '0612345678', leadEmail: ' salma@example.ma ' };
      component.summary = { id: 1, caseType: 'CRM_LEAD_RENT', subject: null, amount: { value: 9000, currency: 'MAD', kind: 'BUDGET' }, next: null } as any;
      expect(component.keyFigure).toEqual({ label: 'Loyer maximum', amount: expect.stringMatching(/^9\s000 MAD$/), perMonth: true });
      expect([component.telHref, component.whatsAppHref, component.mailHref])
        .toEqual(['tel:0612345678', 'https://wa.me/212612345678', 'mailto:salma@example.ma']);
      // Sans montant connu, ou pour un prospect sans projet arrêté : aucun chiffre affiché.
      component.summary = { ...component.summary!, amount: null } as any;
      expect(component.keyFigure).toBeNull();
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD', leadPhone: undefined, leadEmail: null };
      component.summary = { id: 1, caseType: 'CRM_LEAD', subject: null, amount: { value: 1, currency: 'MAD', kind: 'BUDGET' }, next: null } as any;
      expect([component.keyFigure, component.telHref, component.whatsAppHref, component.mailHref]).toEqual([null, null, null, null]);
      // « Appeler » demande la fiche d'appel du dossier.
      const calls = TestBed.inject(CallsApiService);
      component.dossier = { ...mockDossier, id: 7 };
      component.noteCall();
      expect(calls.logRequested()).toBe(7);
      calls.logRequested.set(null);
    });

    it('EX-CRM-056 : la prochaine échéance est relue avec les rendez-vous, une tâche faite la remplace', () => {
      const next = { kind: 'TASK', id: 31, title: 'Rappeler le client', place: null, at: '2027-01-04T09:00:00', late: false };
      dossierApiService.summaries.mockReturnValue(of([{ id: 1, caseType: 'CRM_LEAD_BUY', subject: null, amount: null, next }]));
      appointmentApiService.list.mockReturnValue(of({ ...mockAppointmentsPage, content: [{ id: 5, notes: ' Clés chez le gardien ', status: 'SCHEDULED', startTime: '2027-01-05T10:00:00' }] }));
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD_BUY' };
      component.loadAppointments();
      expect(dossierApiService.summaries).toHaveBeenCalledWith([1]);
      expect(component.summary?.next).toEqual(next);
      // Les notes n'accompagnent que le rendez-vous qui est la prochaine échéance.
      expect(component.nextNote).toBeNull();
      component.summary = { ...component.summary!, next: { kind: 'APPOINTMENT', id: 5, title: null, place: 'Malabata', at: '2027-01-05T10:00:00', late: false } } as any;
      expect(component.nextNote).toBe('Clés chez le gardien');
    });

    it('EX-CRM-057 : seul un prospect ouvert se précise ; le dossier précisé garde son numéro et prend l’écran du type', () => {
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD', status: DossierStatus.QUALIFIED };
      expect(component.canSpecifyType).toBe(true);
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD', status: DossierStatus.LOST };
      expect(component.canSpecifyType).toBe(false);
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD_BUY', status: DossierStatus.QUALIFIED };
      expect(component.canSpecifyType).toBe(false);

      auditEventApiService.listByDossier.mockReturnValue(of(mockAuditEventsPage));
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD', status: DossierStatus.QUALIFIED, notes: 'Rappeler après 18 h' };
      component.onTypeSpecified({ ...mockDossier, caseType: 'CRM_LEAD_RENT', status: DossierStatus.QUALIFIED });
      expect([component.dossier!.id, component.dossier!.status, component.type.label, component.seeksProperty, component.canSpecifyType])
        .toEqual([1, DossierStatus.QUALIFIED, 'Location', true, false]);
      expect(component.dossierTabs.find(t => t.value === 'compromis')?.label).toBe('Bail et documents');
      expect(dossierApiService.summaries).toHaveBeenCalledWith([1]);
      expect(toastService.success).toHaveBeenCalledWith('Dossier Location');
      // La réponse d'un autre dossier (fiche changée entre-temps) est ignorée.
      component.onTypeSpecified({ ...mockDossier, id: 99, caseType: 'CRM_LEAD_BUY' });
      expect(component.type.label).toBe('Location');
    });

    it('EX-CRM-055 : la fiche du mandat n’est lue que pour un bien confié, avec sa colonne de clients', () => {
      const sheet = { property: null, mandate: null, listings: [], visits: 0, offers: 0, matchAnnonceId: null };
      dossierApiService.mandateSheet.mockReturnValue(of(sheet));
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD_BUY' };
      component.loadMandateSheet();
      expect(dossierApiService.mandateSheet).not.toHaveBeenCalled();
      expect([component.isMandate, component.rightPaneLabel]).toEqual([false, 'Biens']);

      component.dossier = { ...mockDossier, caseType: 'CRM_MANDATE_RENT' };
      component.loadMandateSheet();
      expect(dossierApiService.mandateSheet).toHaveBeenCalledWith(1);
      expect([component.isMandate, component.mandateSheet, component.rightPaneLabel]).toEqual([true, sheet, 'Locataires']);
      component.dossier = { ...mockDossier, caseType: 'CRM_MANDATE_SALE' };
      expect(component.rightPaneLabel).toBe('Acquéreurs');
      // Mandat papier : le résumé n'a pas le bien, le chiffre clé vient du bien confié.
      component.summary = null;
      component.mandateSheet = { ...sheet, property: { id: 3, title: 'Villa', category: null, surface: null, rooms: null, city: null, district: null, address: null, landTitleNumber: null, price: 1150000, currency: 'MAD' } };
      expect(component.keyFigure).toMatchObject({ label: 'Prix affiché', perMonth: false });
      expect(component.keyFigure?.amount.replace(/\s/g, ' ')).toBe('1 150 000 MAD');
      // Lecture refusée ou en panne : la fiche le dit au lieu de rester sur son squelette.
      dossierApiService.mandateSheet.mockReturnValue(throwError(() => ({ status: 500 })));
      component.loadMandateSheet();
      expect(component.mandateSheetFailed).toBe(true);
      // Prospect ou démo : ni biens, ni clients à droite.
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD_B2B_DEMO' };
      expect(component.rightPaneLabel).toBe('');
    });

    it('projet et biens seulement pour un client qui cherche', () => {
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD_BUY' };
      expect(component.seeksProperty).toBe(true);
      component.dossier = { ...mockDossier, caseType: 'CRM_MANDATE_SALE' };
      expect(component.seeksProperty).toBe(false);
      component.dossier = { ...mockDossier, caseType: 'CRM_LEAD_B2B_DEMO' };
      expect(component.seeksProperty).toBe(false);
    });

    it('rendez-vous : prévus du plus proche au plus lointain, les autres à part', () => {
      const rdv = (id: number, startTime: string, status: string) => ({ id, startTime, status }) as any;
      component.appointments = [rdv(3, '2026-12-20T10:00:00', 'SCHEDULED'), rdv(2, '2026-12-17T15:00:00', 'SCHEDULED'), rdv(1, '2026-12-14T11:00:00', 'COMPLETED')];
      expect(component.upcomingAppointments.map(a => a.id)).toEqual([2, 3]);
      expect(component.pastAppointments.map(a => a.id)).toEqual([1]);
      expect(component.pastAppointmentsTitle).toBe('Passés');
      // Annulé d'avance : pas « passé ».
      component.appointments = [rdv(4, '2099-03-01T10:00:00', 'CANCELLED')];
      expect(component.pastAppointmentsTitle).toBe('Passés ou annulés');
    });

    it('la chronologie reçoit les messages du client, pas les nôtres', () => {
      component.messages = [
        { id: 1, direction: 'INBOUND', channel: 'WHATSAPP', content: 'Bonjour', timestamp: '2026-12-14T10:40:00' },
        { id: 2, direction: 'OUTBOUND', channel: 'WHATSAPP', content: 'Oui', timestamp: '2026-12-14T10:52:00' },
      ] as any;
      expect(component.receivedMessages).toEqual([{ id: 1, content: 'Bonjour', at: '2026-12-14T10:40:00', channelLabel: 'WhatsApp' }]);
      expect(component.receivedMessages).toBe(component.receivedMessages);
    });
  });
});
