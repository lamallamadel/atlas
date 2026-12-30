import { TestBed } from '@angular/core/testing';
import { DialogRef } from '@angular/cdk/dialog';
import { of } from 'rxjs';
import { RecentImportsDialogComponent } from './recent-imports-dialog.component';
import { ListingImportApiService, RecentImport } from '../services/listing-import-api.service';
import { DsToastService } from '../design-system';

function text(el: HTMLElement): string {
  return (el.textContent ?? '').replace(/\s+/g, ' ').trim();
}

const RECENT: RecentImport = {
  id: 9, kind: 'LEADS', filename: 'clients.xlsx', importedAt: '2026-12-28T10:00:00',
  importedByName: 'Sara Alami', created: 3, completed: 1, ignored: 0, refused: 1,
  cancellableUntil: '2027-01-11T10:00:00', cancelledAt: null
};

describe('RecentImportsDialogComponent (SF-03, EX-CRM-045)', () => {
  it('liste les imports récents et annule en un clic', async () => {
    const api = {
      recent: vi.fn().mockReturnValueOnce(of([RECENT])).mockReturnValue(of([{ ...RECENT, cancelledAt: '2026-12-28T11:00:00' }])),
      cancel: vi.fn(() => of({ id: 9, contacts: 0, dossiers: 3, companies: 0, kept: ['Dossier n° 5 : il porte une pièce ou un rendez-vous à venir.'] }))
    };
    const toast = { success: vi.fn(), error: vi.fn() };
    const close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [RecentImportsDialogComponent],
      providers: [
        { provide: ListingImportApiService, useValue: api },
        { provide: DsToastService, useValue: toast },
        { provide: DialogRef, useValue: { close } }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(RecentImportsDialogComponent);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Leads · clients.xlsx');
    expect(text(fixture.nativeElement)).toContain('par Sara Alami');

    fixture.componentInstance.cancel(RECENT);
    fixture.detectChanges();
    expect(api.cancel).toHaveBeenCalledWith(9);
    // L'heure d'annulation est relue sur le serveur.
    expect(fixture.componentInstance.imports()[0].cancelledAt).toBe('2026-12-28T11:00:00');
    expect(toast.success).toHaveBeenCalledWith('Import annulé : 3 dossier(s) archivé(s).');
    expect(text(fixture.nativeElement)).toContain('Gardé : Dossier n° 5');
    expect(text(fixture.nativeElement)).not.toContain('Annuler l’import');
    fixture.componentInstance.close();
    expect(close).toHaveBeenCalledWith(true);
  });
});
