import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { DossierBillingComponent } from './dossier-billing.component';
import { AuthService } from '../../services/auth.service';
import { feeRequest } from '../fee-request-card/fee-request-card.component.spec';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

describe('Onglet Facturation du dossier', () => {
  let http: HttpTestingController;

  function create(won: boolean, existing = [] as ReturnType<typeof feeRequest>[]) {
    TestBed.configureTestingModule({
      imports: [DossierBillingComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: AuthService, useValue: { hasRole: () => false } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DossierBillingComponent);
    fixture.componentRef.setInput('dossierId', 3);
    fixture.componentRef.setInput('won', won);
    fixture.detectChanges();
    http.expectOne('/api/v1/dossiers/3/fee-requests').flush(existing);
    fixture.detectChanges();
    return fixture;
  }

  it('prepares the request of a won dossier, with the final price in cents', () => {
    const fixture = create(true);
    expect(text(fixture.nativeElement)).toContain('Préparer la facture des honoraires');
    fixture.componentInstance.salePrice = '1 250 000';
    fixture.componentInstance.prepare();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/dossiers/3/fee-requests');
    expect(req.request.body).toEqual({ salePriceCents: 125_000_000 });
  });

  it('does not offer a second invoice, nor billing before the dossier is won', () => {
    expect(text(create(true, [feeRequest()]).nativeElement)).not.toContain('Préparer la facture des honoraires');
    TestBed.resetTestingModule();
    expect(text(create(false).nativeElement)).toContain('La facturation s’ouvre quand le dossier est gagné.');
  });
});
