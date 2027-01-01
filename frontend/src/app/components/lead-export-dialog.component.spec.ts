import { of, throwError } from 'rxjs';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { LeadExportDialogComponent } from './lead-export-dialog.component';
import { LeadApiService } from '../services/lead-api.service';
import { DossierApiService } from '../services/dossier-api.service';
import {
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';

describe('LeadExportDialogComponent', () => {
  let component: LeadExportDialogComponent;
  let fixture: ComponentFixture<LeadExportDialogComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [LeadExportDialogComponent],
      providers: [
        { provide: DialogRef, useValue: { close: vi.fn() } },
        LeadApiService,
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]}).compileComponents();
  });

  beforeEach(() => {
    fixture = TestBed.createComponent(LeadExportDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should select all columns', () => {
    component.deselectAllColumns();
    component.selectAllColumns();
    expect(component.columns.every((col) => col.selected)).toBe(true);
  });

  it('should deselect all columns', () => {
    component.selectAllColumns();
    component.deselectAllColumns();
    expect(component.columns.every((col) => !col.selected)).toBe(true);
  });

  it('should count selected columns', () => {
    component.selectAllColumns();
    const count = component.getSelectedColumnsCount();
    expect(count).toBe(component.columns.length);
  });

  it('should allow export when columns are selected', () => {
    component.selectAllColumns();
    expect(component.canExport()).toBe(true);
  });

  it('should not allow export when no columns are selected', () => {
    component.deselectAllColumns();
    expect(component.canExport()).toBe(false);
  });
});

describe('LeadExportDialogComponent — type et étape de la liste (SF-03 EX-CRM-083)', () => {
  const SALE = 'CRM_MANDATE_SALE';
  const common = [
    { status: 'NEW', statusCode: 'CRM_NEW', label: 'Nouveau', stage: 'OPEN', count: 3 },
    { status: 'APPOINTMENT', statusCode: 'CRM_VISIT_PLANNED', label: 'Rendez-vous', stage: 'OPEN', count: 1 },
    { status: 'LOST', statusCode: 'CRM_CLOSED_LOST', label: 'Perdu', stage: 'LOST', count: 0 },
  ];
  const saleStages = [
    { statusCode: 'CRM_MANDATE_SIGNED', label: 'Mandat signé', stage: 'OPEN', count: 2 },
    { statusCode: 'CRM_LISTED', label: 'En commercialisation', stage: 'OPEN', count: 1 },
  ];
  let facets: ReturnType<typeof vi.fn>;
  let exportLeads: ReturnType<typeof vi.fn>;
  let fixture: ComponentFixture<LeadExportDialogComponent>;
  let component: LeadExportDialogComponent;

  const open = async (data: object | null) => {
    facets = vi.fn().mockImplementation((p: { caseType?: string }) =>
      of({ total: 4, types: [], statuses: common, stages: p.caseType === SALE ? saleStages : [] }));
    exportLeads = vi.fn().mockReturnValue(of(new Blob(['id'])));
    await TestBed.configureTestingModule({
      imports: [LeadExportDialogComponent],
      providers: [
        { provide: DialogRef, useValue: { close: vi.fn() } },
        { provide: DIALOG_DATA, useValue: data },
        { provide: LeadApiService, useValue: { exportLeads } },
        { provide: DossierApiService, useValue: { facets } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(LeadExportDialogComponent);
    component = fixture.componentInstance;
    (component as any).downloadFile = vi.fn();
    fixture.detectChanges();
  };
  const sent = () => exportLeads.mock.calls.at(-1)![0];
  const values = () => component.stageOptions.map(o => o.value);

  it('CA-CRM-45 : ouverte depuis une liste filtrée, la fenêtre reprend son type et son étape', async () => {
    await open({ caseType: SALE, statusCode: 'CRM_LISTED' });
    expect(component.typeFilter).toBe(SALE);
    expect(component.stageFilter).toBe('CRM_LISTED');
    expect(facets).toHaveBeenCalledWith({ caseType: SALE });
    expect(component.stageOptions.map(o => o.label)).toEqual(['Toutes les étapes', 'Mandat signé', 'En commercialisation']);

    component.exportLeads();
    expect(sent()).toEqual(expect.objectContaining({ caseType: SALE, statusCode: 'CRM_LISTED' }));
    expect(sent().status).toBeUndefined();
  });

  it('à l’écran : « Type de dossier » propose les cinq types de la liste, et « Étape » remplace « Filtrer par statut »', async () => {
    await open({ caseType: SALE });
    const labels = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('ds-select label')).map(l => l.textContent!.trim());
    expect(labels).toEqual(expect.arrayContaining(['Type de dossier', 'Étape']));
    expect(labels).not.toContain('Filtrer par statut');
    expect(component.typeOptions.map(o => o.label)).toEqual(
      ['Tous les types', 'Achat', 'Location', 'Mandat de vente', 'Mandat de location', 'Prospect']);
  });

  it('sans type : les états communs sont ceux du serveur, et l’export filtre sur l’état', async () => {
    await open({ status: 'APPOINTMENT' });
    expect(facets).toHaveBeenCalledWith({ caseType: undefined });
    expect(values()).toEqual(['', 'NEW', 'APPOINTMENT', 'LOST']);
    expect(component.stageFilter).toBe('APPOINTMENT');

    component.exportLeads();
    expect(sent()).toEqual(expect.objectContaining({ status: 'APPOINTMENT' }));
    expect(sent().caseType).toBeUndefined();
    expect(sent().statusCode).toBeUndefined();
  });

  it('changer de type remplace les étapes et retire celle qui était choisie', async () => {
    await open({ status: 'APPOINTMENT' });
    component.onTypeChange(SALE);
    expect(component.stageFilter).toBe('');
    expect(values()).toEqual(['', 'CRM_MANDATE_SIGNED', 'CRM_LISTED']);
    component.stageFilter = 'CRM_MANDATE_SIGNED';
    component.exportLeads();
    expect(sent()).toEqual(expect.objectContaining({ caseType: SALE, statusCode: 'CRM_MANDATE_SIGNED' }));

    component.onTypeChange('');
    expect(values()).toEqual(['', 'NEW', 'APPOINTMENT', 'LOST']);
    component.exportLeads();
    expect(sent().caseType).toBeUndefined();
    expect(sent().statusCode).toBeUndefined();
    expect(sent().status).toBeUndefined();
  });

  it('un type sans étapes propres propose les états communs, et l’export filtre alors sur l’état', async () => {
    await open({ caseType: 'CRM_LEAD', statusCode: 'CRM_OLD_STEP' });
    // Le code d'étape venu de la liste ne vaut pas pour un état commun : il est retiré.
    expect(component.stageFilter).toBe('');
    expect(values()).toEqual(['', 'NEW', 'APPOINTMENT', 'LOST']);
    component.stageFilter = 'NEW';
    component.exportLeads();
    expect(sent()).toEqual(expect.objectContaining({ caseType: 'CRM_LEAD', status: 'NEW' }));
    expect(sent().statusCode).toBeUndefined();
  });

  it('une étape choisie que le serveur ne liste pas garde son option', async () => {
    await open({ caseType: SALE, statusCode: 'CRM_COMPROMISE_SIGNED' });
    expect(component.stageOptions.at(-1)).toEqual({ value: 'CRM_COMPROMISE_SIGNED', label: 'Compromis signé' });
    expect(component.stageFilter).toBe('CRM_COMPROMISE_SIGNED');
  });

  it('si les étapes ne peuvent pas être lues, l’export part quand même du type et de l’étape de la liste', async () => {
    await open(null);
    facets.mockReturnValue(throwError(() => new Error('500')));
    (component as any).data = { caseType: SALE, statusCode: 'CRM_LISTED' };
    component.ngOnInit();
    expect(component.stageOptions).toEqual([
      { value: '', label: 'Toutes les étapes' }, { value: 'CRM_LISTED', label: 'En commercialisation' }]);
    component.exportLeads();
    expect(sent()).toEqual(expect.objectContaining({ caseType: SALE, statusCode: 'CRM_LISTED' }));
  });

  it('ouverte sans contexte, la fenêtre n’applique aucun filtre de type ni d’étape', async () => {
    await open(null);
    expect(component.typeFilter).toBe('');
    expect(component.stageFilter).toBe('');
    component.exportLeads();
    expect(sent().caseType).toBeUndefined();
    expect(sent().status).toBeUndefined();
  });
});
