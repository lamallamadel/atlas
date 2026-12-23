import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../../services/auth.service';
import { AgencyAccessService } from '../../services/agency-access.service';
import type { BillingStatus } from '../../services/billing-api.service';
import { claudeCodeCommand } from '../../utils/mcp-view';
import { McpConnectionComponent } from './mcp-connection.component';
import { McpGrantsComponent } from './mcp-grants.component';
import { McpSettingsComponent } from './mcp-settings.component';

const URL_MCP = '/api/v1/integrations/mcp';
const SERVER = 'https://atlas.example/api/public/mcp';
const CLAUDE = { id: 4, assistant: 'CLAUDE', name: 'Claude', clientId: 'atlas-mcp-abc', members: 1, createdAt: '2026-12-23T10:00:00' };
const CODE = { ...CLAUDE, id: 5, assistant: 'CLAUDE_CODE', name: 'Claude Code', clientId: 'atlas-mcp-def' };
const grant = (id: number, subject: string) => ({
  id, appId: 4, appName: 'Claude', subject, scopes: [{ value: 'dossiers.read', label: 'Lire les dossiers' }],
  grantedAt: '2026-12-23T10:00:00', lastUsedAt: null,
});
const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

describe('Paramètres — MCP et IA', () => {
  let http: HttpTestingController;

  function setup(roles: string[], onglet?: string) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => roles.includes(r) } },
        ...(onglet
          ? [{ provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({ onglet })), snapshot: { queryParamMap: convertToParamMap({ onglet }) } } }]
          : []),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  }

  function connection(roles: string[], connections: unknown[]) {
    setup(roles);
    const fixture = TestBed.createComponent(McpConnectionComponent);
    http.expectOne(URL_MCP).flush({ serverUrl: SERVER, connections });
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => http.verify());

  it('exige l’accord sur la sortie des données avant de connecter', () => {
    const fixture = connection(['ADMIN'], []);
    const cmp = fixture.componentInstance;
    cmp.connect();
    http.expectNone((r) => r.method === 'POST');
    expect(cmp.error()).toContain('Acceptez l’envoi des données');
    expect(text(fixture.nativeElement)).toContain('hors du Maroc');

    cmp.transferAccepted = true;
    cmp.connect();
    cmp.connect();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === URL_MCP);
    expect(req.request.body).toEqual({ assistant: 'CLAUDE', redirectUri: null, transferAccepted: true });
    req.flush(CLAUDE);
    http.expectOne(URL_MCP).flush({ serverUrl: SERVER, connections: [CLAUDE] });
    fixture.detectChanges();
    expect(cmp.choices().map((c) => c.value)).toEqual(['CHATGPT', 'CLAUDE_CODE']);
    expect(cmp.transferAccepted).toBe(false);
  });

  it('montre à un agent quoi coller, sans bouton pour connecter ni couper', () => {
    const el = connection(['PRO'], [CLAUDE]).nativeElement as HTMLElement;
    expect(text(el)).toContain(SERVER);
    expect(text(el)).toContain('atlas-mcp-abc');
    expect(text(el)).toContain('Connecteurs');
    expect(el.querySelector('form')).toBeNull();
    expect(text(el)).not.toContain('Couper');
  });

  it('dit à un agent que rien n’est connecté', () => {
    expect(text(connection(['PRO'], []).nativeElement)).toContain('L’administrateur peut en connecter un');
  });

  it('donne à chaque assistant ses propres étapes', () => {
    const el = connection(['PRO'], [CODE]).nativeElement as HTMLElement;
    expect(text(el)).toContain(claudeCodeCommand(SERVER, 'atlas-mcp-def'));
    expect(text(el)).toContain('/mcp');
    expect(text(el)).not.toContain('Connecteurs');
  });

  it('demande confirmation avant de couper pour toute l’agence', () => {
    const fixture = connection(['ADMIN'], [CLAUDE]);
    fixture.componentInstance.removing.set(4);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Tous les membres perdent aussitôt l’accès');
    fixture.componentInstance.disconnect(CLAUDE as never);
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${URL_MCP}/4`).flush(null);
    http.expectOne(URL_MCP).flush({ serverUrl: SERVER, connections: [] });
  });

  it('affiche le refus du serveur et garde la saisie', () => {
    const cmp = connection(['ADMIN'], []).componentInstance;
    cmp.assistant = 'CHATGPT';
    cmp.redirectUri = 'https://ailleurs.example';
    cmp.transferAccepted = true;
    cmp.connect();
    http.expectOne((r) => r.method === 'POST').flush({ detail: 'MCP_REDIRECT_URI: non' }, { status: 400, statusText: 'Bad Request' });
    expect(cmp.error()).toContain('https://chatgpt.com/connector');
    expect(cmp.redirectUri).toBe('https://ailleurs.example');
  });

  it('dit que la lecture a échoué, ou que le module est coupé', () => {
    setup(['ADMIN']);
    const failed = TestBed.createComponent(McpConnectionComponent);
    http.expectOne(URL_MCP).flush(null, { status: 500, statusText: 'Erreur' });
    failed.detectChanges();
    expect(text(failed.nativeElement)).toContain('n’ont pas pu être lues');
    const off = TestBed.createComponent(McpConnectionComponent);
    http.expectOne(URL_MCP).flush({ code: 'FEATURE_DISABLED' }, { status: 403, statusText: 'Forbidden' });
    off.detectChanges();
    expect(text(off.nativeElement)).toContain('coupée pour votre agence');
  });

  it('bloque la connexion quand l’agence est en lecture seule', async () => {
    const fixture = connection(['ADMIN'], []);
    TestBed.inject(AgencyAccessService).set({ state: 'READ_ONLY' } as BillingStatus, { hasRole: () => true });
    await fixture.whenStable();
    fixture.detectChanges();
    const submit = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find((b) => b.textContent!.includes('Connecter à l’agence'))!;
    expect(submit.closest('[aria-disabled="true"]') ?? (submit.getAttribute('aria-disabled') === 'true' ? submit : null)).not.toBeNull();
  });

  it('laisse couper un assistant quand l’agence est en lecture seule', async () => {
    const fixture = connection(['ADMIN'], [CLAUDE]);
    TestBed.inject(AgencyAccessService).set({ state: 'READ_ONLY' } as BillingStatus, { hasRole: () => true });
    await fixture.whenStable();
    fixture.detectChanges();
    const cut = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('button[aria-label="Couper Claude pour l’agence"]')!;
    expect(cut.closest('[aria-disabled="true"]')).toBeNull();
    cut.click();
    expect(fixture.componentInstance.removing()).toBe(4);
  });

  it('un membre retire son propre accès', () => {
    setup(['PRO']);
    const fixture = TestBed.createComponent(McpGrantsComponent);
    http.expectOne(`${URL_MCP}/grants/mine`).flush([grant(9, 'moi')]);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Claude · vous');
    fixture.componentInstance.revoke(fixture.componentInstance.rows()[0]);
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${URL_MCP}/grants/mine/9`).flush(null);
    http.expectOne(`${URL_MCP}/grants/mine`).flush([]);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Vous n’avez branché aucun assistant');
  });

  it('l’administrateur voit et retire l’accès d’un membre, par son nom', () => {
    setup(['ADMIN']);
    const fixture = TestBed.createComponent(McpGrantsComponent);
    http.expectOne(`${URL_MCP}/grants/mine`).flush([grant(9, 'moi')]);
    http.expectOne(`${URL_MCP}/grants`).flush([grant(9, 'moi'), grant(10, 'u-nadia')]);
    http.expectOne((r) => r.url.includes('/api/v1/team')).flush([{ userId: 'u-nadia', name: 'Nadia' }]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[data-testid="mcp-grant"]')).toHaveLength(2);
    expect(text(fixture.nativeElement)).toContain('Claude · Nadia');
    fixture.componentInstance.revoke(fixture.componentInstance.rows()[1]);
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${URL_MCP}/grants/10`).flush(null, { status: 500, statusText: 'Erreur' });
    expect(fixture.componentInstance.rows()).toHaveLength(2);
  });

  it('réserve l’onglet du fournisseur d’IA à l’administrateur et au manager', () => {
    setup(['PRO'], 'fournisseur');
    const fixture = TestBed.createComponent(McpSettingsComponent);
    expect(fixture.componentInstance.tabs.map((t) => t.label)).toEqual(['Connexion', 'Mes accès']);
    expect(fixture.componentInstance.tab()).toBe('connexion');
  });

  it('ouvre le fournisseur d’IA depuis l’adresse', () => {
    setup(['PRO', 'MANAGER'], 'fournisseur');
    expect(TestBed.createComponent(McpSettingsComponent).componentInstance.tab()).toBe('fournisseur');
  });
});
