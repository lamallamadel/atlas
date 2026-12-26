import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { WhatsAppTemplateApiService } from './whatsapp-template-api.service';

describe('Modèles WhatsApp — adresses', () => {
  it('appelle les routes du serveur, sans doubler /api', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const api = TestBed.inject(WhatsAppTemplateApiService);
    const http = TestBed.inject(HttpTestingController);
    api.getTemplateById(4).subscribe();
    http.expectOne('/api/whatsapp/templates/4').flush({});
    api.prepareTemplate('atlas_ia_page').subscribe();
    http.expectOne('/api/whatsapp/templates/prepare').flush([]);
    http.verify();
  });
});
