import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PortalI18nService } from '../../i18n/portal-i18n.service';
import { AgentPreview } from '../../services/agents-api.service';
import { AgentPortalTrialComponent } from './agent-portal-trial.component';

const PREVIEW = '/api/v1/agents/portal/preview';
const served = (p: Partial<AgentPreview> = {}): AgentPreview => ({
  agent: 'PORTAL', mode: 'ATLAS', language: 'fr', agencyKey: 'k3m9p2qa', agencyName: 'Agence Océan', ai: false, handoff: null, ...p,
});

describe('AgentPortalTrialComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<AgentPortalTrialComponent>;
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const box = () => el().querySelector<HTMLElement>('[dir]')!;

  /** Le serveur ouvre l'essai ; la fenêtre lit aussi la configuration du portail, dont l'essai ne se sert pas. */
  function answer(p: Partial<AgentPreview> = {}) {
    const req = http.expectOne({ method: 'POST', url: PREVIEW });
    req.flush(served({ mode: req.request.body.mode, language: req.request.body.language, ...p }));
    f.detectChanges();
    // Lue une fois puis gardée : la deuxième fenêtre ne la redemande pas.
    http.match('/api/v1/portal/assistant/config').forEach((r) => r.flush({ enabled: false, mode: null, ai: false, agencyKey: null, agencyName: null }));
    f.detectChanges();
    return req.request.body;
  }

  beforeEach(() => {
    localStorage.removeItem('portal_lang');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(AgentPortalTrialComponent);
    f.detectChanges();
  });
  afterEach(() => http.verify());

  it('annonce que rien n’est envoyé et ouvre l’essai sur le portail commun, en français', () => {
    expect(text()).toContain('Essai : rien n’est envoyé, aucun dossier n’est créé. L’essai ne compte dans aucun chiffre.');
    expect(answer()).toEqual({ mode: 'ATLAS', language: 'fr' });
    expect(text()).toContain('Sur le portail commun, l’assistant cherche parmi toutes les annonces publiées, des plus récentes aux plus anciennes, sans favoriser une agence.');
    expect(text()).toContain('assistant automatique d’Atlas, pas une personne');
    expect(box().getAttribute('lang')).toBe('fr');
    expect(box().getAttribute('dir')).toBe('ltr');
  });

  it('recommence la conversation au nom de l’agence quand on passe au domaine de l’agence (CA-AGT-063)', () => {
    answer();
    f.componentInstance.setMode('AGENCY');
    f.detectChanges();
    expect(answer()).toEqual({ mode: 'AGENCY', language: 'fr' });
    expect(text()).toContain('Sur votre domaine, l’assistant ne cherche que parmi les annonces de Agence Océan.');
    expect(text()).toContain('assistant automatique de Agence Océan, pas une personne');
  });

  it('répond en arabe, de droite à gauche, sans changer la langue du reste de l’espace Pro (CA-AGT-063)', () => {
    answer();
    f.componentInstance.setLang('ar');
    f.detectChanges();
    expect(answer()).toEqual({ mode: 'ATLAS', language: 'ar' });
    expect(box().getAttribute('lang')).toBe('ar');
    expect(box().getAttribute('dir')).toBe('rtl');
    const log = el().querySelector('.pa-log')!.textContent!;
    expect(log).toMatch(/[\u0600-\u06FF]/);
    expect(log).not.toContain('Bonjour');
    // Le service de traduction partagé par le portail et la page n'ont pas bougé.
    expect(TestBed.inject(PortalI18nService).isArabic()).toBe(false);
    expect(document.documentElement.getAttribute('dir')).not.toBe('rtl');
    // Les réglages de l'essai restent en français.
    expect(text()).toContain('Conversez comme un visiteur');
  });

  it('répond en français sur le domaine de l’agence quand elle a retiré l’arabe, et le dit (EX-AGT-047)', () => {
    answer();
    f.componentInstance.setMode('AGENCY');
    f.detectChanges();
    answer();
    f.componentInstance.setLang('ar');
    f.detectChanges();
    // Le serveur rend la langue dans laquelle l'assistant répond sur le domaine de l'agence.
    expect(answer({ language: 'fr' })).toEqual({ mode: 'AGENCY', language: 'ar' });
    expect(box().getAttribute('lang')).toBe('fr');
    expect(box().getAttribute('dir')).toBe('ltr');
    const log = el().querySelector('.pa-log')!.textContent!;
    expect(log).toContain('Bonjour');
    expect(log).not.toMatch(/[\u0600-\u06FF]/);
    expect(text()).toContain('L’arabe est décoché dans les réglages : sur votre domaine, l’assistant répond en français.');

    // Sur le portail commun, l'arabe reste.
    f.componentInstance.setMode('ATLAS');
    f.detectChanges();
    answer();
    expect(box().getAttribute('dir')).toBe('rtl');
    expect(text()).not.toContain('L’arabe est décoché');
  });

  it('demande le passage de main au serveur de l’essai, avec le mode et la langue choisis', () => {
    answer();
    const trial = f.componentInstance.sessions()[0];
    let got = '';
    trial.handoff({ annonceId: 42, criteria: null, steps: [] }).subscribe((t) => (got = t));
    const req = http.expectOne({ method: 'POST', url: PREVIEW });
    expect(req.request.body).toEqual({ mode: 'ATLAS', language: 'fr', annonceId: 42, criteria: null, steps: [] });
    req.flush(served({ handoff: { publisher: 'Agence Océan', text: 'Demande transmise par l’assistant du portail.' } }));
    expect(got).toBe('Demande transmise par l’assistant du portail.');
  });

  it('recommence la conversation sur demande', () => {
    answer();
    const first = f.componentInstance.sessions()[0];
    f.componentInstance.restart();
    f.detectChanges();
    answer();
    expect(f.componentInstance.sessions()[0]).not.toBe(first);
  });

  it('dit pourquoi l’essai ne démarre pas', () => {
    http.expectOne({ method: 'POST', url: PREVIEW }).flush({ detail: 'AGENT_PREVIEW_UNAVAILABLE: no agency page' }, { status: 409, statusText: 'Conflict' });
    f.detectChanges();
    expect(text()).toContain('L’essai ne peut pas démarrer');
    expect(text()).toContain('Votre agence n’a pas encore de page publique');
    expect(el().querySelector('app-portal-assistant')).toBeNull();
  });
});
