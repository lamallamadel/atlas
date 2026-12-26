import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Entrustment } from '../../services/people-api.service';
import { EntrustedPropertyComponent } from './entrusted-property.component';

describe('EntrustedPropertyComponent', () => {
  const URL = '/api/v1/annonces/7/entrustment';
  let http: HttpTestingController;

  function create(data: Entrustment) {
    TestBed.configureTestingModule({
      imports: [EntrustedPropertyComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(EntrustedPropertyComponent);
    fixture.componentRef.setInput('annonceId', 7);
    fixture.detectChanges();
    http.expectOne(URL).flush(data);
    fixture.detectChanges();
    return fixture;
  }

  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  it('asks how the property is entrusted, then opens its dossier', () => {
    const fixture = create({ entrusted: false, origin: null, agent: null, dossierId: null, owners: [] });
    fixture.componentInstance.entrust('VERBAL');
    const req = http.expectOne(URL);
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ origin: 'VERBAL' });
    req.flush({ entrusted: true, origin: 'VERBAL', agent: 'Amine', dossierId: 3, owners: [] });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Confié à l’agence · suivi par Amine');
    expect(text(fixture.nativeElement)).toContain('Accord verbal');
  });

  it('never invents a name for a hidden or anonymous owner', () => {
    const fixture = create({
      entrusted: true, origin: 'PAPER', agent: 'Amine', dossierId: 3,
      owners: [
        { id: 1, contactId: null, name: null, confidential: true, share: 60 },
        { id: 2, contactId: null, name: null, confidential: false, share: 40 },
      ],
    });
    expect(text(fixture.nativeElement)).toContain('Propriétaire confidentiel');
    expect(text(fixture.nativeElement)).toContain('Propriétaire anonyme');
    expect(fixture.nativeElement.querySelectorAll('.ep-list a').length).toBe(0);
  });
});
