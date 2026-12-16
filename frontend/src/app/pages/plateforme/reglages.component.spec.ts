import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ReglagesComponent } from './reglages.component';

describe('ReglagesComponent', () => {
  it('sépare ce qui manque de ce qui est rempli, et donne le nom du réglage', () => {
    TestBed.configureTestingModule({ imports: [ReglagesComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const fixture = TestBed.createComponent(ReglagesComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/v1/admin/settings-status').flush([
      { key: 'CARD', ready: false, settings: ['STRIPE_SECRET_KEY', 'STRIPE_WEBHOOK_SECRET'] },
      { key: 'TRANSFER', ready: true, settings: ['atlas.billing.bank.rib'] },
      { key: 'NOUVEAU', ready: true, settings: [] },
    ]);
    fixture.detectChanges();
    const [missing, ready] = [...fixture.nativeElement.querySelectorAll('section')].map((s: HTMLElement) => s.textContent!.replace(/\s+/g, ' '));
    expect(missing).toContain('Paiement par carte');
    expect(missing).toContain('STRIPE_WEBHOOK_SECRET');
    expect(ready).toContain('Paiement par virement');
    expect(ready).toContain('NOUVEAU');
    expect(ready).not.toContain('Paiement par carte');
  });
});
