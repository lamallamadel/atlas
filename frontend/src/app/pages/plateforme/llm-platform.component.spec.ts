import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { LlmPlatformComponent } from './llm-platform.component';
import { AuthService } from '../../services/auth.service';

const URL_PLATFORM = '/api/v1/admin/llm/platform';
const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

describe('Plateforme — fournisseur d’IA par défaut', () => {
  let http: HttpTestingController;

  function create(roles: string[]) {
    TestBed.configureTestingModule({
      imports: [LlmPlatformComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => roles.includes(r) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(LlmPlatformComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/admin/mcp').flush({ serverUrl: 'https://atlas.example/api/public/mcp/platform', clientId: 'atlas-mcp-platform' });
    fixture.detectChanges();
    return fixture;
  }

  it('un modérateur voit comment brancher son assistant, sans le réglage du fournisseur', () => {
    const fixture = create(['MODERATOR']);
    fixture.detectChanges();
    http.verify();
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
    expect(text(fixture.nativeElement)).toContain('atlas-mcp-platform');
    expect(text(fixture.nativeElement)).toContain('https://atlas.example/api/public/mcp/platform');
    expect(text(fixture.nativeElement)).not.toContain('Fournisseur d’IA par défaut');
  });

  it('SUPER_ADMIN save shows success and never shows the key', () => {
    const fixture = create(['SUPER_ADMIN']);
    http.expectOne(URL_PLATFORM).flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    cmp.provider = 'OPENAI';
    cmp.model = 'gpt-x';
    cmp.apiKey = 'sk-platform';
    cmp.submit();
    const req = http.expectOne(URL_PLATFORM);
    expect(req.request.method).toBe('PUT');
    req.flush({ provider: 'OPENAI', model: 'gpt-x', baseUrl: null, verifiedAt: '2026-12-22T10:00:00Z', ownedByAgency: false });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Défaut enregistré après test');
    expect(cmp.apiKey).toBe('');
    expect(fixture.nativeElement.innerHTML).not.toContain('sk-platform');
  });

  it('shows the French refusal from the server and keeps the form', () => {
    const fixture = create(['SUPER_ADMIN']);
    http.expectOne(URL_PLATFORM).flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    cmp.model = 'modele-inconnu';
    cmp.apiKey = 'sk-x';
    cmp.submit();
    http.expectOne(URL_PLATFORM).flush({ detail: 'LLM_MODEL_REFUSED' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(cmp.error()).toBe('Le fournisseur ne connaît pas ce modèle.');
    expect(cmp.model).toBe('modele-inconnu');
  });

  it('says the read failed instead of claiming no default is set', () => {
    const fixture = create(['SUPER_ADMIN']);
    http.expectOne(URL_PLATFORM).flush(null, { status: 500, statusText: 'Erreur' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('n’a pas pu être lu');
    expect(text(fixture.nativeElement)).not.toContain('aucun réglé');
  });
});
