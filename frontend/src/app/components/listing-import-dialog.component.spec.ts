import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { of, throwError } from 'rxjs';
import { ListingImportDialogComponent } from './listing-import-dialog.component';
import {
  ImportReport,
  ListingImportApiService,
  ListingImportPreview,
  reportCsv
} from '../services/listing-import-api.service';
import { DsToastService } from '../design-system';
import { AuthService } from '../services/auth.service';

const PREVIEW: ListingImportPreview = {
  filename: 'annonces.xlsx',
  totalRows: 2,
  columns: [
    { index: 0, header: 'Titre', samples: ['Appartement Gauthier'], suggestedField: 'TITLE' },
    { index: 1, header: 'Ville', samples: ['Casablanca'], suggestedField: 'CITY' },
    { index: 2, header: 'Réf', samples: ['R-1'], suggestedField: null }
  ],
  fields: [
    { key: 'TITLE', label: 'Titre', required: false },
    { key: 'TYPE', label: 'Transaction', required: false },
    { key: 'CITY', label: 'Ville', required: true }
  ],
  sheet: 'Annonces',
  sheets: [{ name: 'Annonces', filledRows: 3 }, { name: 'Notes', filledRows: 0 }]
};

function report(simulation: boolean, extra: Partial<ImportReport> = {}): ImportReport {
  return {
    kind: 'LISTINGS', filename: 'annonces.xlsx', sheet: 'Annonces', simulation,
    totalRows: 3, created: 1, completed: 1, ignored: 0, refused: 1,
    lines: [
      { row: 2, outcome: 'CREATED', reason: 'Nouvelle annonce en brouillon.' },
      { row: 3, outcome: 'COMPLETED', reason: 'Annonce déjà présente (n° 4) : prix ajouté.' },
      { row: 4, outcome: 'REFUSED', reason: 'Ville : Ville manquante.' }
    ],
    errors: [], warnings: [], changed: [], ownersCreated: 1, ownersLinked: 0,
    importJobId: simulation ? null : 7,
    ...extra
  };
}

function text(el: HTMLElement): string {
  return (el.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('ListingImportDialogComponent', () => {
  let fixture: ComponentFixture<ListingImportDialogComponent>;
  let component: ListingImportDialogComponent;
  let api: { preview: ReturnType<typeof vi.fn>; simulate: ReturnType<typeof vi.fn>; run: ReturnType<typeof vi.fn> };
  let toast: { error: ReturnType<typeof vi.fn> };
  let close: ReturnType<typeof vi.fn>;
  let admin: boolean;

  async function setup(data: unknown = null): Promise<void> {
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [ListingImportDialogComponent],
      providers: [
        { provide: ListingImportApiService, useValue: api },
        { provide: DsToastService, useValue: toast },
        { provide: DialogRef, useValue: { close } },
        { provide: AuthService, useValue: { hasRole: (r: string) => admin && r === 'ADMIN' } },
        ...(data ? [{ provide: DIALOG_DATA, useValue: data }] : [])
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(ListingImportDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  beforeEach(async () => {
    admin = false;
    api = {
      preview: vi.fn(() => of(PREVIEW)),
      simulate: vi.fn(() => of(report(true))),
      run: vi.fn(() => of(report(false)))
    };
    toast = { error: vi.fn() };
    close = vi.fn();
    await setup();
  });

  it('explique ce que fait l’import avant le choix du fichier', () => {
    const body = text(fixture.nativeElement);
    expect(body).toContain('Glissez un fichier Excel ou CSV ici');
    expect(body).toContain('Les annonces arrivent en brouillon');
    expect(body).toContain('Aucun accord n\'est déduit du fichier');
  });

  it('refuse les anciens .xls et les autres formats sans appeler le serveur', () => {
    component.choose(new File(['x'], 'vieux.xls'));
    component.choose(new File(['x'], 'photo.png'));
    expect(toast.error).toHaveBeenCalledTimes(2);
    expect(api.preview).not.toHaveBeenCalled();
  });

  it('demande la feuille d’un classeur et relit celle qui est choisie (EX-QDD-004)', () => {
    const file = new File(['x'], 'annonces.xlsx');
    component.choose(file);
    fixture.detectChanges();
    expect(component.hasSeveralSheets()).toBe(true);
    expect(text(fixture.nativeElement)).toContain('Ce classeur a 2 feuilles. Laquelle importer ?');
    expect(component.sheetOptions()).toEqual([
      { value: 'Annonces', label: 'Annonces', disabled: false },
      { value: 'Notes', label: 'Notes (vide)', disabled: true }
    ]);
    component.changeSheet('Autre');
    expect(api.preview).toHaveBeenLastCalledWith(file, 'listings', 'Autre');
  });

  it('simule avant d’importer, puis importe avec la simulation pour repérer les changements', () => {
    const file = new File(['x'], 'annonces.xlsx');
    component.choose(file);
    component.defaultType = 'RENT';
    component.simulate();
    fixture.detectChanges();
    expect(api.simulate).toHaveBeenCalledWith(file, 'listings',
      { sheet: 'Annonces', mapping: { TITLE: 0, CITY: 1 }, duplicates: 'COMPLETE', defaultType: 'RENT' });
    expect(component.step).toBe('simulation');
    const body = text(fixture.nativeElement);
    expect(body).toContain('rien n\'est encore écrit');
    expect(body).toContain('1 seront créées');
    expect(body).toContain('1 seront refusées');
    expect(body).toContain('Ville : Ville manquante.');
    expect(api.run).not.toHaveBeenCalled();

    component.startImport();
    expect(api.run).toHaveBeenCalledWith(file, 'listings', expect.objectContaining({ duplicates: 'COMPLETE' }), component.simulation, []);
    fixture.detectChanges();
    expect(component.step).toBe('result');
    expect(text(fixture.nativeElement)).toContain('1 complétées');
    component.close();
    expect(close).toHaveBeenCalledWith(report(false));
  });

  it('propose les propriétaires déjà connus sans rien cocher, et ne rattache que ceux cochés (EX-QDD-013)', () => {
    const proposals = [{ row: 3, contactId: 41, name: 'Rachid Connu' }, { row: 5, contactId: 42, name: 'Salma Connue' }];
    api.simulate.mockReturnValue(of(report(true, { ownerProposals: proposals })));
    const file = new File(['x'], 'annonces.xlsx');
    component.choose(file);
    component.defaultType = 'SALE';
    component.simulate();
    fixture.detectChanges();
    const body = text(fixture.nativeElement);
    expect(body).toContain('Propriétaires déjà connus de l\'agence');
    expect(body).toContain('Ligne 3 : Rachid Connu');
    expect(body).toContain('Sans coche, un nouveau propriétaire est créé.');
    expect(component.linkedRows.size).toBe(0);

    component.toggleOwner(5, true);
    component.toggleOwner(3, true);
    component.toggleOwner(3, false);
    component.startImport();
    expect(api.run).toHaveBeenCalledWith(file, 'listings', expect.anything(), component.simulation, [proposals[1]]);
  });

  it('dit quelles lignes ont changé de case depuis la simulation (R-QDD-04)', () => {
    api.run.mockReturnValue(of(report(false, { changed: [{ row: 2, expected: 'CREATED', actual: 'COMPLETED' }] })));
    component.choose(new File(['x'], 'annonces.xlsx'));
    component.simulate();
    component.startImport();
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Ligne 2 : créée à la simulation, complétée à l\'import.');
  });

  it('bloque la simulation sans ville ou avec un champ pris deux fois', () => {
    component.choose(new File(['x'], 'annonces.xlsx'));
    component.columnField = ['TITLE', '', ''];
    expect(component.missingRequired()).toEqual(['Ville']);
    expect(component.canSimulate()).toBe(false);
    component.columnField = ['CITY', 'CITY', ''];
    expect(component.duplicatedFields()).toEqual(['Ville']);
    expect(component.canSimulate()).toBe(false);
    component.columnField = ['TITLE', 'CITY', ''];
    expect(component.canSimulate()).toBe(true);
  });

  it('ne propose « Remplacer » qu’à l’administrateur', async () => {
    expect(component.duplicateOptions.map(o => o.value)).toEqual(['COMPLETE', 'IGNORE']);
    admin = true;
    await setup();
    expect(component.duplicateOptions.map(o => o.value)).toEqual(['COMPLETE', 'IGNORE', 'REPLACE']);
  });

  it('importe des leads, avec un nom et un téléphone', async () => {
    await setup({ kind: 'leads' });
    expect(text(fixture.nativeElement)).toContain('Importer des leads');
    component.choose(new File(['x'], 'clients.csv'));
    expect(api.preview).toHaveBeenCalledWith(expect.any(File), 'leads', null);
    component.columnField = ['NAME', '', ''];
    expect(component.missingRequired()).toEqual(['Téléphone']);
  });

  it('importe des contacts seuls, avec un nom et un moyen de les joindre', async () => {
    await setup({ contacts: true });
    expect(text(fixture.nativeElement)).toContain('Importer des contacts');
    expect(text(fixture.nativeElement)).not.toContain('brouillon');
    component.choose(new File(['x'], 'contacts.csv'));
    component.columnField = ['NAME', '', ''];
    expect(component.missingRequired()).toEqual(['Téléphone ou e-mail']);
  });

  it('affiche le message du serveur si le fichier est illisible', () => {
    api.preview.mockReturnValue(throwError(() => ({ error: { detail: 'Fichier vide.' } })));
    component.choose(new File([''], 'vide.csv'));
    expect(toast.error).toHaveBeenCalledWith('Fichier vide.');
    expect(component.step).toBe('file');
  });

  it('écrit le bilan en CSV avec la raison de chaque ligne (EX-QDD-005)', () => {
    const csv = reportCsv(report(false, { lines: [{ row: 2, outcome: 'REFUSED', reason: 'Nom ; manquant' }] }));
    expect(csv).toContain('Ligne;Résultat;Raison');
    expect(csv).toContain('2;Refusée;"Nom ; manquant"');
  });
});
