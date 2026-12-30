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
});
