import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DossierSaleFormComponent } from './dossier-sale-form.component';
import { DossierTransitionOption } from '../services/dossier-api.service';
import { SaleForm } from '../services/dossier-sale-api.service';

const WON = { statusCode: 'CRM_CLOSED_WON', label: 'Gagné', stage: 'WON', requires: [], reasons: [] } as unknown as DossierTransitionOption;
const FORM: SaleForm = {
  rental: false, suggestedAnnonceId: 5,
  listings: [{ id: 5, title: 'Villa Achakar', city: 'Tanger', price: 1_000_000, currency: 'MAD', online: true }],
  upcoming: [{ id: 9, startTime: '2099-01-05T14:00:00', location: null }],
};

describe('DossierSaleFormComponent', () => {
  let http: HttpTestingController;

  function create(form: SaleForm = FORM) {
    const f = TestBed.createComponent(DossierSaleFormComponent);
    f.componentRef.setInput('dossierId', 7);
    f.componentRef.setInput('option', WON);
    f.detectChanges();
    http.expectOne('/api/v1/dossiers/7/sale').flush(form);
    f.detectChanges();
    return f;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [DossierSaleFormComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('ne conclut rien sans prix, puis envoie le bien, le prix, l’annonce et la visite', () => {
    const f = create();
    const c = f.componentInstance;
    const done: unknown[] = [];
    c.concluded.subscribe(r => done.push(r));
    expect(c.ready()).toBe(false);
    c.conclude();
    c.price.set(950_000);
    expect(c.ready()).toBe(true);
    c.conclude();
    const req = http.expectOne(r => r.method === 'POST');
    expect(req.request.body).toMatchObject({ annonceId: 5, finalPrice: 950_000, closedOn: c.today, withdrawListing: true, cancelAppointments: true });
    req.flush(null, { status: 204, statusText: 'No Content' });
    expect(done).toEqual([null]);
  });

  it('mandat : le prix de l’offre acceptée est déjà rempli', () => {
    const c = create({ ...FORM, suggestedPrice: 670_000 }).componentInstance;
    expect(c.price()).toBe(670_000);
    expect(c.ready()).toBe(true);
  });

  it('un bien hors d’Atlas : rien à retirer du portail', () => {
    const c = create({ ...FORM, suggestedAnnonceId: null, upcoming: [] }).componentInstance;
    c.price.set(1);
    expect(c.ready()).toBe(false);
    c.listing.set(c.elsewhere);
    c.conclude();
    const req = http.expectOne(r => r.method === 'POST');
    expect(req.request.body).toMatchObject({ annonceId: null, withdrawListing: false, cancelAppointments: false });
    req.flush({ message: 'x' }, { status: 409, statusText: 'Conflict' });
    expect(c.error()).toBeTruthy();
  });
});
