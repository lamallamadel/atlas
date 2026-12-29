import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { SILENT_HTTP_ERRORS } from '../../interceptors/correlation-id.interceptor';
import { MeetingLinkedItemComponent } from './meeting-linked-item.component';

describe('MeetingLinkedItemComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<MeetingLinkedItemComponent>;
  const text = () => f.nativeElement.textContent.replace(/\s+/g, ' ');

  function open(kind: 'ANNONCE' | 'DOSSIER', id = 12) {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(MeetingLinkedItemComponent);
    f.componentRef.setInput('kind', kind);
    f.componentRef.setInput('itemId', id);
    f.componentRef.setInput('by', 'Omar');
    f.detectChanges();
  }
  afterEach(() => http.verify());

  it('annonce lue avec mes droits, ouverte dans un autre onglet', () => {
    open('ANNONCE');
    const r = http.expectOne('/api/v1/annonces/12');
    expect(r.request.context.get(SILENT_HTTP_ERRORS)).toBe(true);
    r.flush({ id: 12, title: '<b>Villa</b>', type: 'SALE', price: 1450000, currency: 'MAD', surface: 92, city: 'Tanger' });
    f.detectChanges();
    expect(text()).toContain('Présenté par Omar');
    expect(text()).toContain('<b>Villa</b>');
    expect(text()).toMatch(/1\s450\s000 MAD · 92 m² · Tanger/);
    const link = f.nativeElement.querySelector('a');
    expect(link.getAttribute('href')).toBe('/pro/annonces/12');
    expect(link.target).toBe('_blank');
  });

  it.each([403, 404])('%s : hors de vos droits, sans lien', (status) => {
    open('DOSSIER', 4);
    http.expectOne('/api/v1/dossiers/4').flush(null, { status, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Élément hors de vos droits');
    expect(f.nativeElement.querySelector('a')).toBeNull();
  });

  it('panne : on peut réessayer, et changer d’élément jette la réponse tardive', () => {
    open('ANNONCE');
    http.expectOne('/api/v1/annonces/12').flush(null, { status: 500, statusText: 'x' });
    f.detectChanges();
    f.nativeElement.querySelector('button').click();
    f.detectChanges();
    const late = http.expectOne('/api/v1/annonces/12');
    f.componentRef.setInput('kind', 'DOSSIER');
    f.componentRef.setInput('itemId', 4);
    f.detectChanges();
    expect(late.cancelled).toBe(true);
    http.expectOne('/api/v1/dossiers/4').flush({ id: 4, leadName: 'Sara', annonceTitle: 'Studio', statusCode: 'CRM_QUALIFIED', caseType: 'CRM_LEAD_BUY', status: 'QUALIFIED' });
    f.detectChanges();
    expect(text()).toContain('Sara');
    expect(text()).not.toContain('n’a pas pu');
  });
});
