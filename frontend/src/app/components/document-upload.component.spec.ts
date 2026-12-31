import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';
import { DocumentUploadComponent } from './document-upload.component';
import { DocumentApiService } from '../services/document-api.service';
import { provideHttpClient, withInterceptorsFromDi } from '@angular/common/http';

describe('DocumentUploadComponent', () => {
  let component: DocumentUploadComponent;
  let fixture: ComponentFixture<DocumentUploadComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({
    imports: [CommonModule,
        FormsModule,
        DocumentUploadComponent],
    providers: [DocumentApiService, provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]
});
    fixture = TestBed.createComponent(DocumentUploadComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('dossierId', 1);
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const input = () => el().querySelector<HTMLInputElement>('input[type=file]')!;
  const bouton = (nom: string) => [...el().querySelectorAll('button')].find(b => b.textContent!.trim() === nom)!;
  const choisir = (...files: File[]) => {
    Object.defineProperty(input(), 'files', { value: files, configurable: true });
    input().dispatchEvent(new Event('change'));
    fixture.detectChanges();
  };

  it('le bouton ouvre le choix de fichier', () => {
    const ouvre = vi.spyOn(input(), 'click').mockImplementation(() => undefined);
    bouton('Sélectionner des fichiers').click();
    expect(ouvre).toHaveBeenCalledTimes(1);
  });

  it('un fichier choisi s’affiche, s’envoie, puis quitte la liste', () => {
    choisir(new File(['a'], 'cin.pdf', { type: 'application/pdf' }));
    expect(el().textContent).toContain('cin.pdf');
    bouton('Envoyer le fichier').click();
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.method === 'POST').flush({ id: 1 });
    fixture.detectChanges();
    expect(component.selectedFiles()).toEqual([]);
    expect(el().textContent).toContain('Envoyé');
  });

  it('sans pièce attendue pour le dossier, le choix de la pièce n’est pas proposé', () => {
    expect([...el().querySelectorAll('label')].map(l => l.textContent!.trim())).toEqual(['Catégorie du document']);
  });

  it('la pièce choisie part avec chaque fichier ; « Aucune pièce » n’envoie rien (SF-03 EX-CRM-060)', () => {
    fixture.componentRef.setInput('pieces', [{ value: 'ID_CARD', label: 'Carte d’identité' }, { value: 'PAYSLIPS', label: 'Bulletins de paie' }]);
    fixture.detectChanges();
    const select = [...el().querySelectorAll('select')].find(s => el().querySelector(`label[for="${s.id}"]`)?.textContent!.trim() === 'Pièce attendue')!;
    expect([...select.options].map(o => o.textContent!.trim())).toEqual(['Aucune pièce', 'Carte d’identité', 'Bulletins de paie']);
    const http = TestBed.inject(HttpTestingController);

    choisir(new File(['a'], 'sans-piece.pdf', { type: 'application/pdf' }));
    bouton('Envoyer le fichier').click();
    const sans = http.expectOne(r => r.method === 'POST');
    expect((sans.request.body as FormData).has('pieceCode')).toBe(false);
    sans.flush({ id: 1 });

    component.selectedPiece = 'PAYSLIPS';
    choisir(new File(['a'], 'paie-1.pdf', { type: 'application/pdf' }), new File(['b'], 'paie-2.pdf', { type: 'application/pdf' }));
    bouton('Envoyer les 2 fichiers').click();
    const avec = http.match(r => r.method === 'POST');
    expect(avec.map(r => (r.request.body as FormData).get('pieceCode'))).toEqual(['PAYSLIPS', 'PAYSLIPS']);
    avec.forEach((r, i) => r.flush({ id: 2 + i, pieceCode: 'PAYSLIPS' }));
  });

  it('une pièce retirée de la liste entre-temps ne part pas avec l’envoi', () => {
    fixture.componentRef.setInput('pieces', [{ value: 'ID_CARD', label: 'Carte d’identité' }]);
    component.selectedPiece = 'PAYSLIPS';
    fixture.detectChanges();
    choisir(new File(['a'], 'paie.pdf', { type: 'application/pdf' }));
    bouton('Envoyer le fichier').click();
    const req = TestBed.inject(HttpTestingController).expectOne(r => r.method === 'POST');
    expect((req.request.body as FormData).has('pieceCode')).toBe(false);
    req.flush({ id: 3 });
  });
});
