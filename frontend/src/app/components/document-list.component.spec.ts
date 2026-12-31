import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { CommonModule } from '@angular/common';
import { NO_ERRORS_SCHEMA } from '@angular/core';
import { DocumentListComponent } from './document-list.component';
import { DocumentApiService } from '../services/document-api.service';
import { provideHttpClient, withInterceptorsFromDi } from '@angular/common/http';

describe('DocumentListComponent', () => {
  let component: DocumentListComponent;
  let fixture: ComponentFixture<DocumentListComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({
    schemas: [NO_ERRORS_SCHEMA],
    imports: [CommonModule,
        DocumentListComponent],
    providers: [DocumentApiService, provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]
});
    fixture = TestBed.createComponent(DocumentListComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('dossierId', 1);
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  describe('pièce attendue d’un document (SF-03 EX-CRM-060)', () => {
    const doc = (over: Record<string, unknown> = {}) => ({
      id: 7, orgId: 'o', dossierId: 1, fileName: 'cin.pdf', fileType: 'pdf', fileSize: 2048, uploadedBy: 'u', contentType: 'application/pdf',
      createdAt: '2026-12-30T10:00:00', updatedAt: '2026-12-30T10:00:00', ...over,
    });
    const piece = (code: string, label: string) =>
      ({ code, label, received: false, source: null, documents: [], seenOnSite: false, seenBy: null, seenAt: null, signedAt: null });
    const el = () => fixture.nativeElement as HTMLElement;
    const select = () => el().querySelector<HTMLSelectElement>('select[aria-label="Pièce attendue : cin.pdf"]');
    const choose = (value: string) => {
      select()!.value = value;
      select()!.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    };

    function load(documents: unknown[], pieces: unknown[]) {
      const http = TestBed.inject(HttpTestingController);
      http.expectOne(r => r.url.endsWith('/dossier/1')).flush({ content: documents, totalElements: documents.length, totalPages: 1, size: 100, number: 0 });
      http.expectOne('/api/v1/dossiers/1/pieces').flush({ dossierId: 1, caseType: 'CRM_LEAD_BUY', total: pieces.length, received: 0, pieces });
      fixture.detectChanges();
      return http;
    }

    it('chaque document propose les pièces du dossier ; en choisir une le rattache, « Aucune pièce » le détache', async () => {
      const http = load([doc()], [piece('ID_CARD', 'Carte d’identité'), piece('BANK_AGREEMENT', 'Accord de principe de la banque')]);
      await fixture.whenStable();
      expect([...select()!.options].map(o => o.textContent!.trim())).toEqual(['Aucune pièce', 'Carte d’identité', 'Accord de principe de la banque']);

      choose('ID_CARD');
      const attach = http.expectOne('/api/v1/documents/7/piece');
      expect(attach.request.method).toBe('PATCH');
      expect(attach.request.body).toEqual({ pieceCode: 'ID_CARD' });
      attach.flush(doc({ pieceCode: 'ID_CARD' }));
      fixture.detectChanges();
      expect(component.documents[0].pieceCode).toBe('ID_CARD');

      await fixture.whenStable();
      choose('');
      const detach = http.expectOne('/api/v1/documents/7/piece');
      expect(detach.request.body).toEqual({ pieceCode: null });
      detach.flush(doc({ pieceCode: null }));
      expect(component.documents[0].pieceCode).toBeNull();
    });

    it('dossier sans pièce attendue : aucun choix n’est proposé', () => {
      load([doc()], []);
      expect(select()).toBeNull();
    });

    it('pièce retirée de la liste de l’agence : elle reste nommée sur le document, sans pouvoir être choisie', () => {
      load([doc({ pieceCode: 'AG_old' })], [piece('ID_CARD', 'Carte d’identité')]);
      expect(component.pieceOptions(component.documents[0])).toEqual([
        { value: '', label: 'Aucune pièce' }, { value: 'ID_CARD', label: 'Carte d’identité' },
        { value: 'AG_old', label: 'Pièce retirée de la liste', disabled: true },
      ]);
    });

    it('refus du serveur : le document garde sa pièce', () => {
      const http = load([doc()], [piece('ID_CARD', 'Carte d’identité')]);
      component.setPiece(component.documents[0], 'ID_CARD');
      http.expectOne('/api/v1/documents/7/piece').flush({ detail: 'Cette pièce n’est pas attendue pour ce type de dossier.' }, { status: 400, statusText: 'Bad Request' });
      expect(component.documents[0].pieceCode ?? null).toBeNull();
      expect(component.attaching).toBeNull();
    });
  });
});
