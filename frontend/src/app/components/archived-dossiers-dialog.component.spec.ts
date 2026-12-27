import { TestBed } from '@angular/core/testing';
import { DialogRef } from '@angular/cdk/dialog';
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DsToastService } from '../design-system';
import { ArchivedDossiersDialogComponent, archiveRefusal } from './archived-dossiers-dialog.component';

describe('ArchivedDossiersDialogComponent', () => {
  it('liste les dossiers archivés, les restaure et prévient la page à la fermeture', () => {
    const close = vi.fn();
    TestBed.configureTestingModule({
      imports: [ArchivedDossiersDialogComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: DialogRef, useValue: { close } },
        { provide: DsToastService, useValue: { success: vi.fn(), error: vi.fn() } }
      ]
    });
    const fixture = TestBed.createComponent(ArchivedDossiersDialogComponent);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.url.endsWith('/dossiers/archived')).flush([
      { id: 7, leadName: 'Salma Idrissi', caseType: 'CRM_LEAD_BUY', archivedAt: '2026-12-27T10:00:00' },
      { id: 8, leadName: null, caseType: 'CRM_MANDATE_SALE', archivedAt: '2026-12-26T10:00:00' }
    ]);
    fixture.detectChanges();
    const text = () => fixture.nativeElement.textContent as string;
    expect(text()).toContain('Salma Idrissi');
    expect(text()).toContain('Dossier n° 8');

    const button = [...fixture.nativeElement.querySelectorAll('button')].find(b => b.textContent.includes('Restaurer')) as HTMLButtonElement;
    button.click();
    http.expectOne(r => r.method === 'POST' && r.url.endsWith('/dossiers/7/restore')).flush(null);
    fixture.detectChanges();
    expect(text()).not.toContain('Salma Idrissi');

    fixture.componentInstance.close();
    expect(close).toHaveBeenCalledWith(true);
  });

  it('dit en clair pourquoi un dossier ne peut pas être archivé', () => {
    const refusal = (detail: string) => archiveRefusal(new HttpErrorResponse({ status: 409, error: { detail } }));
    expect(refusal('DOSSIER_HAS_APPOINTMENTS: …')).toContain('rendez-vous à venir');
    expect(refusal('DOSSIER_HAS_PROOFS: …')).toContain('facture');
    expect(refusal('autre')).toBe('Le dossier n’a pas pu être archivé.');
  });
});
