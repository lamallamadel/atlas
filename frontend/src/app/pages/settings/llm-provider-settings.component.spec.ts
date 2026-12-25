import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { LlmProviderSettingsComponent } from './llm-provider-settings.component';
import { AgencyAccessService } from '../../services/agency-access.service';
import { AuthService } from '../../services/auth.service';
import { BillingStatus } from '../../services/billing-api.service';
import { LlmProviderView } from '../../services/llm-provider-api.service';
import { cleanApiKey, llmErrorMessage } from '../../utils/llm-view';

const URL_LLM = '/api/v1/integrations/llm/agency';
const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

const OWN: LlmProviderView = {
  provider: 'OPENAI', model: 'gpt-x', baseUrl: null, verifiedAt: '2026-12-22T10:00:00Z', ownedByAgency: true,
};

describe('Paramètres — fournisseur d’IA', () => {
  let http: HttpTestingController;

  function create(roles: string[], first: LlmProviderView | null) {
    TestBed.configureTestingModule({
      imports: [LlmProviderSettingsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => roles.includes(r) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(LlmProviderSettingsComponent);
    fixture.detectChanges();
    if (first === null) {
      http.expectOne(URL_LLM).flush(null, { status: 204, statusText: 'No Content' });
    } else {
      http.expectOne(URL_LLM).flush(first);
    }
    fixture.detectChanges();
    return fixture;
  }

  it('montre le défaut d’Atlas quand l’agence n’a pas de configuration', () => {
    const fixture = create(['ADMIN'], null);
    expect(text(fixture.nativeElement)).toContain('Atlas (défaut)');
  });

  it('ne préremplit jamais la clé, même quand une configuration existe', () => {
    const fixture = create(['ADMIN'], OWN);
    expect(fixture.componentInstance.apiKey).toBe('');
    expect(fixture.componentInstance.model).toBe('gpt-x');
    expect(text(fixture.nativeElement)).toContain('Votre clé');
  });

  it('vide la clé après un enregistrement réussi', () => {
    const fixture = create(['ADMIN'], null);
    const cmp = fixture.componentInstance;
    cmp.provider = 'ANTHROPIC';
    cmp.model = 'claude-test';
    cmp.apiKey = ' sk-ant-1\n23 ';
    cmp.transferAccepted = true;
    cmp.submit();
    const req = http.expectOne(URL_LLM);
    expect(req.request.method).toBe('PUT');
    expect(req.request.body.apiKey).toBe('sk-ant-123');
    req.flush({ ...OWN, provider: 'ANTHROPIC', model: 'claude-test', ownedByAgency: true });
    expect(cmp.apiKey).toBe('');
  });

  it('propose Cerebras avec un exemple de modèle et sans adresse à saisir', () => {
    const fixture = create(['ADMIN'], { ...OWN, provider: 'CEREBRAS', model: 'qwen-3.8-27b' });
    const cmp = fixture.componentInstance;
    expect(text(fixture.nativeElement)).toContain('Cerebras, modèle qwen-3.8-27b');
    expect(cmp.modelExample('CEREBRAS')).toContain('qwen-3.8-27b');
    expect(cmp.modelExample('OPENAI')).toBe('');
    expect(text(fixture.nativeElement)).not.toContain('Adresse du service');
    cmp.apiKey = 'csk-1';
    cmp.baseUrl = 'https://reste-d-un-autre-choix.example.com';
    cmp.transferAccepted = true;
    cmp.submit();
    const req = http.expectOne(URL_LLM);
    expect(req.request.body).toMatchObject({ provider: 'CEREBRAS', model: 'qwen-3.8-27b', baseUrl: null });
  });

  it('ne renvoie pas deux fois pendant un enregistrement en cours', () => {
    const fixture = create(['ADMIN'], null);
    const cmp = fixture.componentInstance;
    cmp.model = 'claude-test';
    cmp.apiKey = 'sk-1';
    cmp.transferAccepted = true;
    cmp.submit();
    cmp.submit();
    http.expectOne(URL_LLM).flush({ ...OWN, ownedByAgency: true });
    http.verify();
  });

  it('affiche en français le motif de refus renvoyé par le serveur', () => {
    const fixture = create(['ADMIN'], null);
    const cmp = fixture.componentInstance;
    cmp.model = 'claude-test';
    cmp.apiKey = 'sk-bad';
    cmp.transferAccepted = true;
    cmp.submit();
    http.expectOne(URL_LLM).flush({ detail: 'LLM_KEY_REFUSED' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(cmp.error()).toBe('Le fournisseur a refusé cette clé.');
    expect(text(fixture.nativeElement)).toContain('Le fournisseur a refusé cette clé.');
  });

  it('distingue une clé mal copiée, un réseau coupé et une panne du fournisseur', () => {
    const message = (detail: string) => llmErrorMessage({ error: { detail } });
    expect(message('LLM_KEY_INVALID')).toContain('caractère invalide');
    expect(message('LLM_UNREACHABLE')).toContain('n’arrive pas à joindre');
    expect(message('LLM_UNAVAILABLE')).toContain('en panne');
  });

  it('n’enregistre pas sans l’accord sur l’envoi des données', () => {
    const fixture = create(['ADMIN'], null);
    const cmp = fixture.componentInstance;
    cmp.model = 'claude-test';
    cmp.apiKey = 'sk-1';
    cmp.submit();
    http.verify();
    expect(cmp.error()).toContain('Acceptez l’envoi des données');
  });

  it('dit que la lecture a échoué au lieu d’annoncer le défaut d’Atlas, et réessaie', () => {
    const fixture = create(['ADMIN'], null);
    fixture.componentInstance.load();
    http.expectOne(URL_LLM).flush(null, { status: 500, statusText: 'Erreur' });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('n’a pas pu être lu');
    expect(text(el)).not.toContain('Atlas (défaut)');
    fixture.componentInstance.load();
    http.expectOne(URL_LLM).flush(OWN);
    fixture.detectChanges();
    expect(text(el)).toContain('Votre clé');
  });

  it('montre le réglage sans formulaire à l’équipe plateforme', () => {
    const fixture = create(['SUPER_ADMIN'], OWN);
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
    expect(text(fixture.nativeElement)).toContain('Votre clé');
  });

  it('bloque l’enregistrement quand l’agence est en lecture seule', async () => {
    const fixture = create(['ADMIN'], null);
    TestBed.inject(AgencyAccessService).set({ state: 'READ_ONLY' } as BillingStatus, { hasRole: () => true });
    await fixture.whenStable();
    fixture.detectChanges();
    TestBed.tick();
    const cmp = fixture.componentInstance;
    cmp.model = 'claude-test';
    cmp.apiKey = 'sk-1';
    cmp.transferAccepted = true;
    const button = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
      .find((b) => b.textContent!.includes('Tester et enregistrer'))!;
    expect(button.getAttribute('aria-disabled')).toBe('true');
    button.click();
    http.verify();
  });

  it('n’affiche pas le formulaire au manager, seulement ce qui sert', () => {
    const fixture = create(['MANAGER'], OWN);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('form')).toBeNull();
    expect(text(el)).toContain('Seul l’administrateur');
  });

  it('utils : nettoie la clé collée et traduit les codes inconnus en message générique', () => {
    expect(cleanApiKey('  sk-a \n b\t')).toBe('sk-ab');
    expect(llmErrorMessage({ error: { detail: 'SOMETHING_ELSE' } })).toContain('Enregistrement impossible');
  });
});
