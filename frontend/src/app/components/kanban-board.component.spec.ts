import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { KanbanBoardComponent } from './kanban-board.component';
import {
  DossierApiService,
  DossierStatus} from '../services/dossier-api.service';
import { DsToastService } from '../design-system';

describe('KanbanBoardComponent', () => {
  let component: KanbanBoardComponent;
  let fixture: ComponentFixture<KanbanBoardComponent>;
  let mockDossierService: Pick<DossierApiService, 'patchStatus'>;
  let mockToastService: Pick<DsToastService, 'success' | 'error' | 'warning' | 'info'>;

  beforeEach(async () => {
    mockDossierService = {
      patchStatus: () =>
        of({ id: 1, status: DossierStatus.QUALIFYING, orgId: 'test' } as any)};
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

  it('should validate workflow transitions', () => {
    component.ngOnInit();
    const isAllowed = (component as any).isTransitionAllowed(
      DossierStatus.NEW,
      DossierStatus.QUALIFYING);
    expect(isAllowed).toBe(true);
  });

  it('should reject invalid workflow transitions', () => {
    component.ngOnInit();
    const isAllowed = (component as any).isTransitionAllowed(
      DossierStatus.WON,
      DossierStatus.NEW);
    expect(isAllowed).toBe(false);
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
});
