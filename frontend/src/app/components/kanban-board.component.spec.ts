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

  it('CA-CRM-14 : les colonnes portent les mêmes libellés d’étape que la liste', () => {
    component.ngOnInit();
    expect(component.dsKanbanColumns.map(c => c.label)).toEqual(['Nouveau', 'En qualification', 'Qualifié', 'Rendez-vous', 'Gagné', 'Perdu']);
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

    it('retirer le type rend les six colonnes communes', () => {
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
