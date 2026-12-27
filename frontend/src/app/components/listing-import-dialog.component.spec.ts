import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { of, throwError } from 'rxjs';
import { ListingImportDialogComponent } from './listing-import-dialog.component';
import {
  ListingImportApiService,
  ListingImportPreview,
  ListingImportResult
} from '../services/listing-import-api.service';
import { DsToastService } from '../design-system';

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
  ]
};

const RESULT: ListingImportResult = {
  totalRows: 2,
  listingsCreated: 1,
  ownersCreated: 1,
  skippedDuplicates: 0,
  errors: [{ row: 3, column: 'Ville', message: 'Ville manquante.' }],
  warnings: [{ row: 2, column: null, message: 'Propriétaire sans téléphone.' }]
};

function text(el: HTMLElement): string {
  return (el.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('ListingImportDialogComponent', () => {
  let fixture: ComponentFixture<ListingImportDialogComponent>;
  let component: ListingImportDialogComponent;
  let api: { preview: ReturnType<typeof vi.fn>; importListings: ReturnType<typeof vi.fn> };
  let toast: { error: ReturnType<typeof vi.fn> };
  let close: ReturnType<typeof vi.fn>;

  beforeEach(async () => {
    api = { preview: vi.fn(() => of(PREVIEW)), importListings: vi.fn(() => of(RESULT)) };
    toast = { error: vi.fn() };
    close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [ListingImportDialogComponent],
      providers: [
        { provide: ListingImportApiService, useValue: api },
        { provide: DsToastService, useValue: toast },
        { provide: DialogRef, useValue: { close } }
      ]
    }).compileComponents();
    fixture = TestBed.createComponent(ListingImportDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('importe des contacts seuls, avec un nom et un moyen de les joindre', async () => {
    const importContacts = vi.fn(() => of({ ...RESULT, listingsCreated: 2, skippedDuplicates: 1 }));
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [ListingImportDialogComponent],
      providers: [
        { provide: ListingImportApiService, useValue: { ...api, importContacts } },
        { provide: DsToastService, useValue: toast },
        { provide: DialogRef, useValue: { close } },
        { provide: DIALOG_DATA, useValue: { contacts: true } }
      ]
    }).compileComponents();
    const f = TestBed.createComponent(ListingImportDialogComponent);
    f.detectChanges();
    expect(text(f.nativeElement)).toContain('Importer des contacts');
    expect(text(f.nativeElement)).not.toContain('brouillon');
    f.componentInstance.choose(new File(['x'], 'contacts.csv'));
    f.componentInstance.columnField = ['NAME', '', ''];
    expect(f.componentInstance.missingRequired()).toEqual(['Téléphone ou e-mail']);
    f.componentInstance.columnField = ['NAME', 'PHONE', ''];
    f.componentInstance.startImport();
    expect(importContacts).toHaveBeenCalledWith(expect.any(File), { NAME: 0, PHONE: 1 });
    f.detectChanges();
    expect(text(f.nativeElement)).toContain('2 contact(s) ajouté(s)');
    expect(text(f.nativeElement)).toContain('1 personne(s) déjà connue(s)');
  });

  it('explique ce que fait l’import avant le choix du fichier', () => {
    const body = text(fixture.nativeElement);
    expect(body).toContain('Glissez un fichier Excel ou CSV ici');
    expect(body).toContain('Les annonces arrivent en brouillon');
    expect(body).toContain('Aucun message ne lui est envoyé');
  });

  it('refuse les anciens .xls et les autres formats sans appeler le serveur', () => {
    component.choose(new File(['x'], 'vieux.xls'));
    component.choose(new File(['x'], 'photo.png'));
    expect(toast.error).toHaveBeenCalledTimes(2);
    expect(api.preview).not.toHaveBeenCalled();
  });

  it('reprend la correspondance proposée et envoie { CHAMP: colonne }', () => {
    const file = new File(['x'], 'annonces.xlsx');
    component.choose(file);
    fixture.detectChanges();
    expect(component.step).toBe('mapping');
    expect(component.columnField).toEqual(['TITLE', 'CITY', '']);
    expect(text(fixture.nativeElement)).toContain('Appartement Gauthier');

    component.defaultType = 'RENT';
    component.startImport();
    expect(api.importListings).toHaveBeenCalledWith(file, { TITLE: 0, CITY: 1 }, 'RENT');
  });

  it('bloque l’import sans ville ou avec un champ pris deux fois', () => {
    component.choose(new File(['x'], 'annonces.xlsx'));
    component.columnField = ['TITLE', '', ''];
    expect(component.missingRequired()).toEqual(['Ville']);
    expect(component.canImport()).toBe(false);

    component.columnField = ['CITY', 'CITY', ''];
    expect(component.duplicatedFields()).toEqual(['Ville']);
    expect(component.canImport()).toBe(false);

    component.columnField = ['TITLE', 'CITY', ''];
    expect(component.canImport()).toBe(true);
  });

  it('montre le résultat ligne par ligne et le rend à la fermeture', () => {
    component.choose(new File(['x'], 'annonces.xlsx'));
    component.startImport();
    fixture.detectChanges();
    const body = text(fixture.nativeElement);
    expect(body).toContain('1 annonce(s) importée(s) en brouillon sur 2 ligne(s)');
    expect(body).toContain('Non importée : Ville manquante.');
    expect(component.messages().map(m => m.row)).toEqual([2, 3]);

    component.close();
    expect(close).toHaveBeenCalledWith(RESULT);
  });

  it('affiche le message du serveur si le fichier est illisible', () => {
    api.preview.mockReturnValue(throwError(() => ({ error: { detail: 'Fichier vide.' } })));
    component.choose(new File([''], 'vide.csv'));
    expect(toast.error).toHaveBeenCalledWith('Fichier vide.');
    expect(component.step).toBe('file');
  });
});
