import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { OwnerPropertyComponent } from './owner-property.component';

describe('OwnerPropertyComponent', () => {
  let http: HttpTestingController;

  function page(mandateStatus: string, transactionType = 'SALE', annonce: object | null = { id: 1, status: 'SUSPENDED', photos: [], blockers: ['Ajoutez 3 photos'] }): string {
    const f = TestBed.createComponent(OwnerPropertyComponent);
    f.detectChanges();
    http.match(() => true).forEach(r => {
      const url = r.request.url;
      if (url.endsWith('/price-reference')) r.flush({ available: false });
      else if (url.includes('/properties/7')) r.flush({ id: 7, title: 'Villa Marshan', city: 'Tanger', transactionType, annonce });
      else r.flush([{ id: 3, propertyId: 7, status: 'MREQ_AWARDED', proposals: [], mandates: [{ id: 9, status: mandateStatus, agencyName: 'Agence du Détroit', mandateType: 'EXCLUSIVE' }] }]);
    });
    f.detectChanges();
    return (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [OwnerPropertyComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: '7' }) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('après la vente : dit qu’elle est conclue, n’invite plus à republier', () => {
    const text = page('MANDATE_COMPLETED');
    expect(text).toContain('Vente conclue');
    expect(text).toContain('Mandat avec Agence du Détroit terminé.');
    expect(text).not.toContain('Republiez-la quand vous voulez');
    expect(text).not.toContain('Avant de publier');
  });

  it('bien vendu sans annonce : ne demande pas d’en rédiger une', () => {
    expect(page('MANDATE_COMPLETED', 'SALE', null)).not.toContain('Rédigez l’annonce et ajoutez 3 photos');
  });

  it('location conclue : l’annonce pourra revenir quand le bien sera libre', () => {
    expect(page('MANDATE_COMPLETED', 'RENT')).toContain('quand le bien sera libre');
  });

  it('mandat résilié : l’annonce retirée se republie comme avant', () => {
    expect(page('MANDATE_TERMINATED')).toContain('Republiez-la quand vous voulez');
  });
});
