import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { CdkDropList } from '@angular/cdk/drag-drop';
import { of, throwError } from 'rxjs';
import { KanbanBoardComponent } from './kanban-board.component';
import {
  DossierApiService,
  DossierStatus} from '../services/dossier-api.service';
import { DsToastService } from '../design-system';

/** Les états communs tels que le serveur les donne (`GET /api/v1/dossiers/facets`). */
const COMMON_STATES = [
  { status: 'NEW', statusCode: 'CRM_NEW', label: 'Nouveau', stage: 'OPEN' },
  { status: 'QUALIFYING', statusCode: 'CRM_QUALIFYING', label: 'En qualification', stage: 'OPEN' },
  { status: 'QUALIFIED', statusCode: 'CRM_QUALIFIED', label: 'Qualifié', stage: 'OPEN' },
  { status: 'APPOINTMENT', statusCode: 'CRM_VISIT_PLANNED', label: 'Rendez-vous', stage: 'OPEN' },
  { status: 'WON', statusCode: 'CRM_CLOSED_WON', label: 'Gagné', stage: 'WON' },
  { status: 'LOST', statusCode: 'CRM_CLOSED_LOST', label: 'Perdu', stage: 'LOST' },
];

describe('KanbanBoardComponent', () => {
  let component: KanbanBoardComponent;
  let fixture: ComponentFixture<KanbanBoardComponent>;
  let mockDossierService: { transitions: ReturnType<typeof vi.fn>; changeStatus: ReturnType<typeof vi.fn> };
  let mockToastService: Pick<DsToastService, 'success' | 'error' | 'warning' | 'info'>;

  beforeEach(async () => {
    mockDossierService = {
      transitions: vi.fn(),
      changeStatus: vi.fn().mockReturnValue(of({ id: 1, status: DossierStatus.QUALIFYING, orgId: 'test' } as any))};
    mockToastService = {
      success: vi.fn().mockReturnValue(''),
      error: vi.fn().mockReturnValue(''),
      warning: vi.fn().mockReturnValue(''),
      info: vi.fn().mockReturnValue('')};

    await TestBed.configureTestingModule({
      imports: [KanbanBoardComponent],
      providers: [
        { provide: DossierApiService, useValue: mockDossierService },
        { provide: DsToastService, useValue: mockToastService }]}).compileComponents();

    fixture = TestBed.createComponent(KanbanBoardComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('commonStates', COMMON_STATES);
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('défile au clavier : le tableau est une zone nommée qu’on peut atteindre avec Tab', () => {
    fixture.detectChanges();
    const board = (fixture.nativeElement as HTMLElement).querySelector('.kanban-board') as HTMLElement;
    expect(board.getAttribute('tabindex')).toBe('0');
    expect(board.getAttribute('role')).toBe('region');
    expect(board.getAttribute('aria-label')).toBe('Tableau des dossiers');
  });

  it('fait défiler le tableau quand une carte est tenue près d’un bord, quelle que soit la colonne survolée', () => {
    fixture.detectChanges();
    const board = (fixture.nativeElement as HTMLElement).querySelector('.kanban-board') as HTMLElement;
    const lists = fixture.debugElement.queryAll(By.directive(CdkDropList)).map(d => d.injector.get(CdkDropList));
    expect(lists.length).toBe(6);
    for (const list of lists) expect(list._dropListRef.getScrollableParents()).toContain(board);
  });

  it('masque les barres de défilement du tableau et des colonnes, sans couper le défilement', () => {
    const read = (p: string) => readFileSync(resolve(process.cwd(), p), 'utf8');
    const board = read('src/app/components/kanban-board.component.css');
    const column = read('src/app/design-system/patterns/kanban-column/kanban-column.component.scss');
    expect(board).toMatch(/\.kanban-board \{[^}]*overflow-x: auto;[^}]*scrollbar-width: none;/);
    expect(board).toMatch(/\.kanban-board::-webkit-scrollbar \{\s*display: none;/);
    expect(column).toMatch(/&__drop-zone \{[^}]*overflow-y: auto;[^}]*scrollbar-width: none;/);
    expect(column).toMatch(/&::-webkit-scrollbar \{ display: none; \}/);
  });

  it('should initialize columns on ngOnInit', () => {
    component.ngOnInit();
    expect(component.columns.length).toBe(6);
    expect(component.columns[0].id).toBe(DossierStatus.NEW);
    expect(component.columns[5].id).toBe(DossierStatus.LOST);
    expect(component.dsKanbanColumns.length).toBe(6);
  });

  it('should distribute dossiers to columns', () => {
    fixture.componentRef.setInput('dossiers', [
      { id: 1, status: DossierStatus.NEW, orgId: 'test' } as any,
      { id: 2, status: DossierStatus.QUALIFIED, orgId: 'test' } as any]);
    component.ngOnInit();

    const newColumn = component.columns.find((c) => c.id === DossierStatus.NEW);
    const qualifiedColumn = component.columns.find(
      (c) => c.id === DossierStatus.QUALIFIED);

    expect(newColumn?.dossiers.length).toBe(1);
    expect(qualifiedColumn?.dossiers.length).toBe(1);
    expect(
      component.dsKanbanColumns.find((c) => c.id === DossierStatus.NEW)?.cards.length).toBe(1);
  });

  it('should emit dossierClick event on kanban card click', () => {
    let emitted: unknown;
    const sub = component.dossierClick.subscribe((d) => {
      emitted = d;
    });
    fixture.componentRef.setInput('dossiers', [
      { id: 1, status: DossierStatus.NEW, orgId: 'test', leadName: 'Test' } as any]);
    component.ngOnInit();
    component.onKanbanCardClick({
      id: 1,
      title: 'Test',
      status: DossierStatus.NEW});
    expect((emitted as { id: number }).id).toBe(1);
    sub.unsubscribe();
  });

  it('CA-CRM-13 : une carte porte le repère et le libellé de son type', () => {
    fixture.componentRef.setInput('dossiers', [
      { id: 1, status: DossierStatus.NEW, orgId: 'test', leadName: 'Hind', leadPhone: '+212600000101', caseType: 'CRM_MANDATE_RENT' } as any,
      { id: 2, status: DossierStatus.NEW, orgId: 'test', leadName: 'Omar', caseType: 'CRM_LEAD_RENT' } as any,
      { id: 3, status: DossierStatus.NEW, orgId: 'test', leadName: 'Sans type' } as any]);
    component.ngOnInit();
    const cards = component.dsKanbanColumns[0].cards;
    expect(cards.map(c => [c.markIcon, c.markTone, c.subtitle])).toEqual([
      ['building', 'copper', 'Mandat de location · +212600000101'],
      ['search', 'marine', 'Location'],
      ['folder', 'neutral', undefined],
    ]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelectorAll('.dsk-card .ds-type-mark--xs')).toHaveLength(3);
    expect(el.querySelector('.dsk-card__subtitle')!.textContent).toContain('Mandat de location');
  });

  describe('EX-CRM-051 : la carte dit la recherche ou le bien, le chiffre clé et la prochaine action', () => {
    const search = { kind: 'SEARCH', title: null, categories: ['APARTMENT'], surface: 90, rooms: 3, bedrooms: null, cities: ['Tanger'], districts: ['Malabata', 'Iberia'] };
    const property = { kind: 'PROPERTY', title: 'Studio meublé', categories: ['STUDIO'], surface: 38, rooms: 1, bedrooms: 1, cities: ['Tanger'], districts: ['Centre'] };
    const DOSSIERS = [
      { id: 1, status: DossierStatus.NEW, orgId: 'test', leadName: 'Nadia', leadPhone: '+212600000101', caseType: 'CRM_LEAD_BUY', updatedAt: '2024-01-02T10:00:00' },
      { id: 2, status: DossierStatus.NEW, orgId: 'test', leadName: 'Karim', caseType: 'CRM_MANDATE_RENT', annonceTitle: 'Studio meublé' },
      { id: 3, status: DossierStatus.NEW, orgId: 'test', leadName: 'Prospect', caseType: 'CRM_LEAD' },
      { id: 4, status: DossierStatus.WON, orgId: 'test', leadName: 'Samira', caseType: 'CRM_MANDATE_SALE' },
      { id: 5, status: DossierStatus.NEW, orgId: 'test', leadName: 'Hors résumé', leadPhone: '+212600000105', caseType: 'CRM_LEAD_RENT', updatedAt: '2024-01-02T10:00:00' },
    ] as any[];
    const SUMMARIES = new Map<number, any>([
      [1, { id: 1, caseType: 'CRM_LEAD_BUY', subject: search, amount: { value: 2400000, currency: null, kind: 'BUDGET_MAX' },
        next: { kind: 'TASK', id: 7, title: 'Rappeler le client', place: null, at: '2020-03-04T00:00:00', late: true } }],
      [2, { id: 2, caseType: 'CRM_MANDATE_RENT', subject: property, amount: { value: 6500, currency: 'MAD', kind: 'ASKED_RENT' },
        next: { kind: 'APPOINTMENT', id: 9, title: null, place: 'Agence Malabata', at: '2099-05-06T14:30:00', late: false } }],
      [3, { id: 3, caseType: 'CRM_LEAD', subject: null, amount: null, next: null }],
      [4, { id: 4, caseType: 'CRM_MANDATE_SALE', subject: null, amount: null, next: null }],
    ]);
    const cardOf = (id: number) => component.dsKanbanColumns.flatMap(c => c.cards).find(c => c.id === id)!;
    const spaces = (v: string | undefined) => v?.replace(/\s/g, ' ');
    const show = (summaries: Map<number, any> | null = SUMMARIES) => {
      fixture.componentRef.setInput('dossiers', DOSSIERS);
      fixture.componentRef.setInput('summaries', summaries);
      fixture.detectChanges();
    };

    it('un acquéreur : sa recherche, ses secteurs, son budget et sa tâche en retard', () => {
      show();
      const card = cardOf(1);
      expect(card.subtitle).toBe('Achat · Appartement · 3 pièces min. · 90 m² min.');
      expect(card.detail).toBe('Malabata, Iberia · Tanger');
      expect(spaces(card.figure)).toBe('2 400 000 MAD');
      expect(card.figureLabel).toBe('Budget maximum');
      expect(card.figureNote).toBe('Budget');
      expect(card.dueDate).toBe('Rappeler le client · En retard · 4 mars 2020');
      expect(card.dueDateUrgent).toBe(true);
    });

    it('un bailleur : le bien confié, son quartier, le loyer demandé par mois et le rendez-vous', () => {
      show();
      const card = cardOf(2);
      expect(card.subtitle).toBe('Mandat de location · Studio meublé');
      expect(card.detail).toBe('Centre · Tanger');
      expect(spaces(card.figure)).toBe('6 500 MAD');
      expect(card.figureLabel).toBe('Loyer demandé');
      expect(card.figureNote).toBe('Loyer demandé, par mois');
      expect(card.dueDate).toBe('Rendez-vous · Agence Malabata · 6 mai 2099 à 14:30');
      expect(card.dueDateUrgent).toBe(false);
    });

    it('sans recherche ni chiffre : ce qui manque est dit, et rien n’est inventé', () => {
      show();
      const prospect = cardOf(3);
      expect(prospect.subtitle).toBe('Prospect · Recherche à préciser');
      expect(prospect.detail).toBeUndefined();
      expect(prospect.figure).toBeUndefined();
      expect(prospect.figureLabel).toBeUndefined();
      expect(prospect.dueDate).toBe('Aucune action prévue');
      const won = cardOf(4);
      expect(won.subtitle).toBe('Mandat de vente · Bien à préciser');
      expect(won.dueDate).toBe('Dossier clôturé');
      expect(won.dueDateUrgent).toBe(false);
    });

    it('un dossier sans résumé garde sa carte commune : type, téléphone et date de modification', () => {
      show();
      const card = cardOf(5);
      expect(card.subtitle).toBe('Location · +212600000105');
      expect(card.figure).toBeUndefined();
      expect(card.dueDate).toBe(new Date('2024-01-02T10:00:00').toLocaleDateString('fr-FR'));
      expect(card.dueDateUrgent).toBeUndefined();
    });

    it('si le résumé ne répond pas, toutes les cartes restent communes', () => {
      show(new Map());
      expect(cardOf(1).subtitle).toBe('Achat · +212600000101');
      expect(cardOf(2).subtitle).toBe('Mandat de location · Studio meublé');
      expect(component.dsKanbanColumns.flatMap(c => c.cards).some(c => c.figure)).toBe(false);
    });

    it('dans un tableau par type, la carte ne répète ni le type ni ce que mesure le montant', () => {
      fixture.componentRef.setInput('stages', [{ statusCode: 'CRM_NEW', label: 'Nouveau', stage: 'OPEN' }]);
      fixture.componentRef.setInput('dossiers', [{ ...DOSSIERS[0], statusCode: 'CRM_NEW' }]);
      fixture.componentRef.setInput('summaries', SUMMARIES);
      fixture.detectChanges();
      const card = cardOf(1);
      expect(card.subtitle).toBe('Appartement · 3 pièces min. · 90 m² min.');
      expect(card.figureNote).toBeUndefined();
      expect(card.figureLabel).toBe('Budget maximum');
    });

    it('les résumés arrivés après les dossiers complètent les cartes déjà affichées', () => {
      show(null);
      expect(cardOf(1).figure).toBeUndefined();
      fixture.componentRef.setInput('summaries', SUMMARIES);
      fixture.detectChanges();
      expect(spaces(cardOf(1).figure)).toBe('2 400 000 MAD');
    });

    it('à l’écran : le chiffre est nommé pour un lecteur d’écran, le retard s’écrit et se marque', () => {
      show();
      const el = fixture.nativeElement as HTMLElement;
      const text = (e: Element | null) => e!.textContent!.replace(/\s+/g, ' ').trim();
      const card = el.querySelector('[role="article"][aria-label="Nadia"]')!;
      expect(text(card.querySelector('.dsk-card__subtitle'))).toBe('Achat · Appartement · 3 pièces min. · 90 m² min.');
      expect(text(card.querySelector('.dsk-card__detail'))).toBe('Malabata, Iberia · Tanger');
      expect(text(card.querySelector('.dsk-card__figure'))).toBe('Budget maximum : 2 400 000 MAD Budget');
      expect(text(card.querySelector('.dsk-card__figure .sr-only'))).toBe('Budget maximum :');
      const due = card.querySelector('.dsk-card__due')!;
      expect(text(due)).toBe('Rappeler le client · En retard · 4 mars 2020');
      expect(due.classList.contains('dsk-card__due--urgent')).toBe(true);
      expect(due.querySelector('ds-icon')!.getAttribute('aria-hidden')).toBe('true');

      const prospect = el.querySelector('[role="article"][aria-label="Prospect"]')!;
      expect(prospect.querySelector('.dsk-card__figure')).toBeNull();
      expect(prospect.querySelector('.dsk-card__detail')).toBeNull();
      expect(prospect.querySelector('.dsk-card__due')!.classList.contains('dsk-card__due--urgent')).toBe(false);
    });
  });

  it('CA-CRM-14 : les colonnes portent les mêmes libellés d’étape que la liste', () => {
    component.ngOnInit();
    expect(component.dsKanbanColumns.map(c => c.label)).toEqual(['Nouveau', 'En qualification', 'Qualifié', 'Rendez-vous', 'Gagné', 'Perdu']);
  });

  describe('R-CRM-11 : les états communs se lisent sur le serveur', () => {
    it('tant que le serveur ne les a pas donnés, le tableau n’invente aucune colonne', () => {
      fixture.componentRef.setInput('commonStates', []);
      component.ngOnInit();
      expect(component.dsKanbanColumns).toEqual([]);
    });

    it('les colonnes, leur ordre et leurs libellés sont ceux du serveur, et arrivent après coup', () => {
      fixture.componentRef.setInput('commonStates', []);
      fixture.componentRef.setInput('dossiers', [{ id: 4, status: 'WAITING', statusCode: 'CRM_WAITING', orgId: 'test', leadName: 'Nadia' } as any]);
      fixture.detectChanges();
      fixture.componentRef.setInput('commonStates', [
        { status: 'WON', statusCode: 'CRM_CLOSED_WON', label: 'Signé', stage: 'WON' },
        { status: 'WAITING', statusCode: 'CRM_WAITING', label: 'En attente', stage: 'OPEN' },
      ]);
      fixture.detectChanges();
      expect(component.dsKanbanColumns.map(c => [c.id, c.label, c.color])).toEqual([
        ['WON', 'Signé', 'success'],
        // État que l'écran ne connaît pas : il a quand même sa colonne, au libellé du serveur.
        ['WAITING', 'En attente', 'neutral'],
      ]);
      expect(component.dsKanbanColumns[1].cards.map(c => c.id)).toEqual([4]);
    });

    it('un passage vise l’étape que le serveur donne pour l’état, et non un code tenu par l’écran', async () => {
      fixture.componentRef.setInput('commonStates', [
        COMMON_STATES[0],
        { status: 'APPOINTMENT', statusCode: 'CRM_MEETING_BOOKED', label: 'Rendez-vous', stage: 'OPEN' },
      ]);
      fixture.componentRef.setInput('dossiers', [{ id: 7, status: DossierStatus.NEW, statusCode: 'CRM_NEW', caseType: 'CRM_LEAD_BUY', orgId: 'test', leadName: 'Samira' } as any]);
      fixture.detectChanges();
      mockDossierService.transitions.mockReturnValue(of({ transitions: [
        { statusCode: 'CRM_VISIT_PLANNED', label: 'Visite planifiée', stage: 'OPEN', requires: [], reasons: [] },
        { statusCode: 'CRM_MEETING_BOOKED', label: 'Rendez-vous pris', stage: 'OPEN', requires: [], reasons: [] },
      ] }));
      await component.onKanbanCardDropped({ card: { id: 7, title: 'Samira' } as any, fromColumn: 'NEW', toColumn: 'APPOINTMENT', newIndex: 0 });
      expect(mockDossierService.changeStatus).toHaveBeenCalledWith(7, { statusCode: 'CRM_MEETING_BOOKED' });
    });
  });

  it('should apply quick filter', () => {
    fixture.componentRef.setInput('dossiers', [
      {
        id: 1,
        status: DossierStatus.NEW,
        leadName: 'John Doe',
        orgId: 'test'} as any,
      {
        id: 2,
        status: DossierStatus.NEW,
        leadName: 'Jane Smith',
        orgId: 'test'} as any]);
    component.ngOnInit();
    fixture.componentRef.setInput('quickFilter', 'john');
    component.ngOnChanges({
      quickFilter: {
        currentValue: 'john',
        previousValue: '',
        firstChange: false,
        isFirstChange: () => false}});

    const newColumn = component.filteredColumns.find((c) => c.id === DossierStatus.NEW);
    expect(newColumn?.dossiers.length).toBe(1);
    expect(newColumn?.dossiers[0].leadName).toBe('John Doe');
    expect(
      component.dsKanbanColumns.find((c) => c.id === DossierStatus.NEW)?.cards.length).toBe(1);
  });
  describe('EX-CRM-052 : tableau par type et dépôt d’une carte', () => {
    const STAGES = [
      { statusCode: 'CRM_MANDATE_PENDING', label: 'Mandat à signer', stage: 'OPEN' },
      { statusCode: 'CRM_MANDATE_SIGNED', label: 'Mandat signé', stage: 'OPEN' },
      { statusCode: 'CRM_NEGOTIATION', label: 'Négo en cours', stage: 'OPEN' },
      { statusCode: 'CRM_CLOSED_WON', label: 'Gagné', stage: 'WON' },
      { statusCode: 'CRM_CLOSED_LOST', label: 'Perdu', stage: 'LOST' },
      { statusCode: 'CRM_ON_HOLD', label: 'En attente', stage: null },
    ];
    const option = (statusCode: string, label: string, stage: 'OPEN' | 'WON' | 'LOST' = 'OPEN', more: object = {}) =>
      ({ statusCode, label, stage, requires: [], reasons: [], ...more });
    const moves = (...transitions: object[]) =>
      mockDossierService.transitions.mockReturnValue(of({ caseType: 'CRM_MANDATE_SALE', statusCode: 'CRM_MANDATE_PENDING', statusLabel: 'Mandat à signer', stage: 'OPEN', transitions }));
    const mandate = () => ({ id: 7, status: DossierStatus.NEW, statusCode: 'CRM_MANDATE_PENDING', caseType: 'CRM_MANDATE_SALE', orgId: 'test', leadName: 'Samira', leadPhone: '+212600000107' }) as any;
    const drop = (toColumn: string, fromColumn = 'CRM_MANDATE_PENDING') =>
      component.onKanbanCardDropped({ card: { id: 7, title: 'Samira', status: fromColumn }, fromColumn, toColumn, newIndex: 0 });
    const cardsOf = (id: string) => component.dsKanbanColumns.find(c => c.id === id)!.cards.map(c => c.id);

    const byType = (dossiers = [mandate()]) => {
      fixture.componentRef.setInput('stages', STAGES);
      fixture.componentRef.setInput('dossiers', dossiers);
      fixture.componentRef.setInput('totals', { CRM_MANDATE_PENDING: 31 });
      fixture.detectChanges();
      return dossiers[0];
    };

    it('les colonnes sont les étapes du type : ordre, libellés et compteurs du serveur', () => {
      byType();
      expect(component.dsKanbanColumns.map(c => c.label)).toEqual(['Mandat à signer', 'Mandat signé', 'Négo en cours', 'Gagné', 'Perdu', 'En attente']);
      expect(component.dsKanbanColumns.map(c => c.color)).toEqual(['marine', 'marine', 'marine', 'success', 'error', 'neutral']);
      expect(component.dsKanbanColumns[0].total).toBe(31);
      expect(cardsOf('CRM_MANDATE_PENDING')).toEqual([7]);
      const el = fixture.nativeElement as HTMLElement;
      expect(el.querySelectorAll('ds-kanban-column')).toHaveLength(6);
      expect(el.querySelector('[aria-label="Colonne Négo en cours"]')).not.toBeNull();
    });

    it('la carte ne répète pas le type, déjà dit par la puce choisie', () => {
      byType();
      const card = component.dsKanbanColumns[0].cards[0];
      expect(card.subtitle).toBe('+212600000107');
      expect(card.markIcon).toBe('building');
    });

    it('retirer le type rend les colonnes communes données par le serveur', () => {
      byType();
      fixture.componentRef.setInput('stages', []);
      fixture.detectChanges();
      expect(component.dsKanbanColumns.map(c => c.id)).toEqual(['NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON', 'LOST']);
      expect(cardsOf('NEW')).toEqual([7]);
    });

    it('un passage permis part avec le code de l’étape, et le tableau se recharge', async () => {
      byType();
      moves(option('CRM_MANDATE_SIGNED', 'Mandat signé'), option('CRM_CLOSED_LOST', 'Perdu', 'LOST'));
      const updated = vi.fn();
      component.dossierUpdated.subscribe(updated);
      await drop('CRM_MANDATE_SIGNED');
      expect(mockDossierService.transitions).toHaveBeenCalledWith(7);
      expect(mockDossierService.changeStatus).toHaveBeenCalledWith(7, { statusCode: 'CRM_MANDATE_SIGNED' });
      expect(cardsOf('CRM_MANDATE_SIGNED')).toEqual([7]);
      expect(mockToastService.success).toHaveBeenCalledWith('Dossier #7 déplacé vers « Mandat signé »');
      expect(updated).toHaveBeenCalledTimes(1);
    });

    it('CA-CRM-18 : un passage que le workflow ne permet pas est refusé, la carte revient et les étapes possibles sont dites', async () => {
      byType();
      moves(option('CRM_MANDATE_SIGNED', 'Mandat signé'), option('CRM_CLOSED_LOST', 'Perdu', 'LOST'));
      await drop('CRM_NEGOTIATION');
      expect(mockDossierService.changeStatus).not.toHaveBeenCalled();
      expect(cardsOf('CRM_MANDATE_PENDING')).toEqual([7]);
      expect(cardsOf('CRM_NEGOTIATION')).toEqual([]);
      expect(mockToastService.warning).toHaveBeenCalledWith(
        'Passage non permis : de « Mandat à signer » vers « Négo en cours ». Étapes possibles : Mandat signé, Perdu.');
    });

    it('CA-CRM-18 : un passage soumis à accord attend un manager, la carte reste à son étape', async () => {
      const dossier = byType();
      moves(option('CRM_MANDATE_SIGNED', 'Mandat signé', 'OPEN', { needsApproval: true }));
      mockDossierService.changeStatus.mockReturnValue(of({ id: 3, dossierId: 7, status: 'PENDING', toCode: 'CRM_MANDATE_SIGNED', toName: 'Mandat signé', requestedBy: 'agent-1' }));
      const updated = vi.fn();
      component.dossierUpdated.subscribe(updated);
      await drop('CRM_MANDATE_SIGNED');
      expect(dossier.statusCode).toBe('CRM_MANDATE_PENDING');
      expect(cardsOf('CRM_MANDATE_PENDING')).toEqual([7]);
      expect(mockToastService.success).toHaveBeenCalledWith('Demande envoyée : un manager doit valider le passage vers « Mandat signé »');
      expect(updated).not.toHaveBeenCalled();
    });

    it('« Gagné » se conclut sur le dossier : rien n’est envoyé depuis le tableau', async () => {
      const dossier = byType();
      moves(option('CRM_CLOSED_WON', 'Gagné', 'WON'));
      const closes: unknown[] = [];
      component.closeRequested.subscribe(c => closes.push(c));
      await drop('CRM_CLOSED_WON');
      expect(mockDossierService.changeStatus).not.toHaveBeenCalled();
      expect(closes).toEqual([{ dossier, stage: 'WON', statusCode: 'CRM_CLOSED_WON' }]);
      expect(cardsOf('CRM_MANDATE_PENDING')).toEqual([7]);
      expect(mockToastService.info).toHaveBeenCalledWith('Indiquez le bien et le prix pour conclure');
    });

    it('une perte dont l’agence propose des raisons se conclut sur le dossier ; sans raison à choisir, elle part', async () => {
      const dossier = byType();
      moves(option('CRM_CLOSED_LOST', 'Perdu', 'LOST', { reasons: [{ code: 'PRICE_TOO_HIGH', label: 'Prix trop élevé' }] }));
      const closes: unknown[] = [];
      component.closeRequested.subscribe(c => closes.push(c));
      await drop('CRM_CLOSED_LOST');
      expect(closes).toEqual([{ dossier, stage: 'LOST', statusCode: 'CRM_CLOSED_LOST' }]);
      expect(mockDossierService.changeStatus).not.toHaveBeenCalled();

      moves(option('CRM_CLOSED_LOST', 'Perdu', 'LOST'));
      await drop('CRM_CLOSED_LOST');
      expect(mockDossierService.changeStatus).toHaveBeenCalledWith(7, { statusCode: 'CRM_CLOSED_LOST' });
    });

    it('un refus du serveur ramène la carte et affiche sa consigne', async () => {
      const dossier = byType();
      moves(option('CRM_MANDATE_SIGNED', 'Mandat signé'));
      mockDossierService.changeStatus.mockReturnValue(throwError(() => ({
        error: { properties: { validationErrors: { requiredFieldsActionableMessages: ['Planifiez un rendez-vous avant de passer à cette étape.'] } } },
      })));
      await drop('CRM_MANDATE_SIGNED');
      expect(dossier.statusCode).toBe('CRM_MANDATE_PENDING');
      expect(cardsOf('CRM_MANDATE_PENDING')).toEqual([7]);
      expect(mockToastService.error).toHaveBeenCalledWith('Planifiez un rendez-vous avant de passer à cette étape.');
    });

    it('si les passages permis ne peuvent pas être lus, rien n’est envoyé et la carte revient', async () => {
      byType();
      mockDossierService.transitions.mockReturnValue(throwError(() => new Error('500')));
      await drop('CRM_MANDATE_SIGNED');
      expect(mockDossierService.changeStatus).not.toHaveBeenCalled();
      expect(cardsOf('CRM_MANDATE_PENDING')).toEqual([7]);
    });

    it('une étape sortie du workflow garde sa colonne, mais on ne peut rien y déposer', async () => {
      byType([mandate(), { ...mandate(), id: 8, statusCode: 'CRM_ON_HOLD' }]);
      expect(cardsOf('CRM_ON_HOLD')).toEqual([8]);
      moves(option('CRM_MANDATE_SIGNED', 'Mandat signé'));
      await drop('CRM_ON_HOLD');
      expect(mockDossierService.changeStatus).not.toHaveBeenCalled();
      expect(cardsOf('CRM_ON_HOLD')).toEqual([8]);
    });

    describe('EX-CRM-084 : déplacer une carte sans la souris', () => {
      const el = () => fixture.nativeElement as HTMLElement;
      const cardEl = (id: number) => el().querySelector<HTMLElement>(`[id="dsk-card-${id}"]`)!;
      const openMenu = (id = 7) => { cardEl(id).querySelector<HTMLButtonElement>('.dsk-card__move')!.click(); fixture.detectChanges(); };
      const items = () => Array.from(el().querySelectorAll<HTMLButtonElement>('[role="menuitem"]'));
      const settled = async () => { await fixture.whenStable(); await new Promise(r => setTimeout(r)); fixture.detectChanges(); };

      beforeEach(() => document.body.appendChild(fixture.nativeElement));
      afterEach(() => fixture.nativeElement.remove());

      it('« Déplacer » propose les autres étapes du type, sauf celle sortie du workflow', () => {
        byType();
        expect(cardEl(7).querySelector('.dsk-card__move')!.getAttribute('aria-label')).toBe('Déplacer Samira');
        openMenu();
        expect(items().map(i => i.textContent!.trim())).toEqual(['Mandat signé', 'Négo en cours', 'Gagné', 'Perdu']);
      });

      it('choisir une étape suit les règles d’un dépôt : le passage part, la carte change de colonne et garde le focus', async () => {
        byType();
        moves(option('CRM_MANDATE_SIGNED', 'Mandat signé'));
        mockDossierService.changeStatus.mockReturnValue(of({ id: 7, statusCode: 'CRM_MANDATE_SIGNED', orgId: 'test' }));
        // Comme dans l'application : l'écran se redessine dès que le passage est enregistré.
        fixture.autoDetectChanges(true);
        openMenu();
        items()[0].click();
        await settled();
        expect(mockDossierService.changeStatus).toHaveBeenCalledWith(7, { statusCode: 'CRM_MANDATE_SIGNED' });
        expect(cardsOf('CRM_MANDATE_SIGNED')).toEqual([7]);
        expect(document.activeElement).toBe(cardEl(7));
      });

      it('CA-CRM-46 : un passage non permis est refusé comme au dépôt, et le focus revient sur la carte restée en place', async () => {
        byType();
        moves(option('CRM_MANDATE_SIGNED', 'Mandat signé'));
        openMenu();
        items()[1].click();
        await settled();
        expect(mockDossierService.changeStatus).not.toHaveBeenCalled();
        expect(mockToastService.warning).toHaveBeenCalledWith(
          'Passage non permis : de « Mandat à signer » vers « Négo en cours ». Étapes possibles : Mandat signé.');
        expect(cardsOf('CRM_MANDATE_PENDING')).toEqual([7]);
        expect(document.activeElement).toBe(cardEl(7));
      });

      it('sans type, le menu propose les états communs donnés par le serveur', () => {
        fixture.componentRef.setInput('dossiers', [{ id: 7, status: DossierStatus.NEW, statusCode: 'CRM_NEW', caseType: 'CRM_LEAD_BUY', orgId: 'test', leadName: 'Samira' } as any]);
        fixture.detectChanges();
        openMenu();
        expect(items().map(i => i.textContent!.trim())).toEqual(['En qualification', 'Qualifié', 'Rendez-vous', 'Gagné', 'Perdu']);
      });
    });

    describe('colonnes communes', () => {
      const common = (dossier: any) => {
        fixture.componentRef.setInput('dossiers', [dossier]);
        fixture.detectChanges();
        return dossier;
      };
      const buyer = () => ({ id: 7, status: DossierStatus.NEW, statusCode: 'CRM_NEW', caseType: 'CRM_LEAD_BUY', orgId: 'test', leadName: 'Samira' }) as any;

      it('le passage part avec l’étape que la colonne représente, si le serveur la permet', async () => {
        common(buyer());
        moves(option('CRM_QUALIFYING', 'En qualification'), option('CRM_CLOSED_LOST', 'Perdu', 'LOST'));
        await drop('QUALIFYING', 'NEW');
        expect(mockDossierService.changeStatus).toHaveBeenCalledWith(7, { statusCode: 'CRM_QUALIFYING' });
        expect(cardsOf('QUALIFYING')).toEqual([7]);
      });

      it('un passage que le serveur ne permet pas est refusé sans rien envoyer', async () => {
        common(buyer());
        moves(option('CRM_QUALIFYING', 'En qualification'));
        await drop('WON', 'NEW');
        expect(mockDossierService.changeStatus).not.toHaveBeenCalled();
        expect(cardsOf('NEW')).toEqual([7]);
        expect(mockToastService.warning).toHaveBeenCalledWith(
          'Passage non permis : de « Nouveau » vers « Gagné ». Étapes possibles : En qualification.');
      });

      it('un mandat a ses propres étapes : le refus invite à choisir son type', async () => {
        common(mandate());
        moves(option('CRM_MANDATE_SIGNED', 'Mandat signé'), option('CRM_CLOSED_LOST', 'Perdu', 'LOST'));
        await drop('QUALIFYING', 'NEW');
        expect(mockDossierService.changeStatus).not.toHaveBeenCalled();
        expect(mockToastService.warning).toHaveBeenCalledWith(
          'Passage non permis : de « Nouveau » vers « En qualification ». Étapes possibles : Mandat signé, Perdu. Choisissez le type « Mandat de vente » pour voir ses étapes.');
      });

      it('« Perdu » retrouve la clôture du type, quel que soit son code', async () => {
        const dossier = common({ ...buyer(), caseType: 'CRM_LEAD_B2B_DEMO', statusCode: 'B2B_NEW' });
        moves(option('B2B_LOST', 'Perdue', 'LOST', { requires: ['lossReason'], reasons: [{ code: 'B2B_LOST_TIMING', label: 'Pas le bon moment' }] }));
        const closes: unknown[] = [];
        component.closeRequested.subscribe(c => closes.push(c));
        await drop('LOST', 'NEW');
        expect(closes).toEqual([{ dossier, stage: 'LOST', statusCode: 'B2B_LOST' }]);
      });

      it('un dossier clos ne bouge plus', async () => {
        common({ ...buyer(), status: DossierStatus.WON, statusCode: 'CRM_CLOSED_WON' });
        moves();
        await drop('NEW', 'WON');
        expect(mockToastService.warning).toHaveBeenCalledWith('Passage non permis : de « Gagné » vers « Nouveau ». Ce dossier est clos.');
      });
    });
  });
});
