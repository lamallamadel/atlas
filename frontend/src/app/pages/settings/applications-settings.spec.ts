import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { ApplicationsSettingsComponent, parseRedirectUris, redirectUriError } from './applications-settings.component';
import { AuthorizedAppsSettingsComponent } from './authorized-apps-settings.component';
import { OAuthAppView, OAuthAppsApiService, OAuthGrantView } from '../../services/oauth-apps-api.service';
import { TeamApiService } from '../../services/team-api.service';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

const READ = { value: 'dossiers.read', label: 'Lire les dossiers' };
const WRITE = { value: 'dossiers.write', label: 'Créer des leads et des notes' };

function app(id: number): OAuthAppView {
  return {
    id, clientId: `atlas-app-${id}`, name: `Mon CRM ${id}`, description: null,
    redirectUris: ['https://crm.example.com/retour'], scopes: [READ], activeGrants: 1,
    createdAt: '2026-12-01T10:00:00', createdBy: 'admin-1', secretRotatedAt: null,
    previousSecretUntil: null, membersAllowed: false,
  };
}
function grant(id: number, subject: string | null, appId = 1): OAuthGrantView {
  return {
    id, appId, appName: `Mon CRM ${appId}`, subject, scopes: [READ], grantedAt: '2026-12-02T10:00:00', lastUsedAt: null,
    requestsLast30Days: 3, paused: false,
  };
}

function api(over: Partial<Record<keyof OAuthAppsApiService, unknown>> = {}) {
  return {
    scopes: vi.fn(() => of([READ, WRITE, { value: 'offline_access', label: 'Rester connectée' }])),
    list: vi.fn(() => of([app(1)])),
    create: vi.fn(() => of({ app: app(2), clientSecret: 'secret-montre-une-fois' })),
    update: vi.fn(() => of(app(1))),
    rotateSecret: vi.fn(() => of({ app: app(1), clientSecret: 'nouveau-secret' })),
    remove: vi.fn(() => of(undefined)),
    agencyGrants: vi.fn(() => of([grant(10, 'agent-1')])),
    revokeGrant: vi.fn(() => of(undefined)),
    allowAgency: vi.fn(() => of(grant(11, null))),
    endPreviousSecret: vi.fn(() => of(app(1))),
    policy: vi.fn(() => of({ memberPolicy: 'ALLOWED_ONLY' })),
    setPolicy: vi.fn((p: string) => of({ memberPolicy: p })),
    allowForMembers: vi.fn(() => of({ ...app(1), membersAllowed: true })),
    myGrants: vi.fn(() => of([grant(20, 'me')])),
    revokeMine: vi.fn(() => of(undefined)),
    ...over,
  };
}

function setupAdmin(over: Partial<Record<keyof OAuthAppsApiService, unknown>> = {}) {
  const mock = api(over);
  TestBed.configureTestingModule({
    imports: [ApplicationsSettingsComponent],
    providers: [
      provideRouter([]),
      { provide: OAuthAppsApiService, useValue: mock },
      { provide: TeamApiService, useValue: { members: () => of([{ userId: 'agent-1', name: 'Nadia Agent' }]) } },
    ],
  });
  const fixture = TestBed.createComponent(ApplicationsSettingsComponent);
  fixture.detectChanges();
  return { fixture, api: mock, el: fixture.nativeElement as HTMLElement, cmp: fixture.componentInstance };
}

function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`bouton « ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}

describe('Paramètres → Applications (administrateur)', () => {
  it('checks redirect addresses like the server', () => {
    expect(redirectUriError('https://crm.example.com/retour')).toBeNull();
    expect(redirectUriError('http://localhost:3000/cb')).toBeNull();
    expect(redirectUriError('http://crm.example.com/cb')).toContain('https');
    expect(redirectUriError('https://*.example.com/cb')).toContain('joker');
    expect(redirectUriError('https://crm.example.com/cb#x')).toContain('fragment');
    expect(parseRedirectUris(' https://a.example.com/x \n\nhttps://a.example.com/x\nhttps://b.example.com/y')).toEqual([
      'https://a.example.com/x', 'https://b.example.com/y',
    ]);
  });

  it('lists the apps and names the member of each grant, never his identifier', () => {
    const { el } = setupAdmin();
    expect(el.querySelectorAll('[data-testid="oauth-app"]').length).toBe(1);
    expect(text(el)).toContain('atlas-app-1');
    const row = el.querySelector('[data-testid="oauth-grant"]');
    expect(text(row)).toContain('Nadia Agent');
    expect(text(row)).not.toContain('agent-1');
    // Pas d'accès d'agence en cours : l'administrateur peut l'ouvrir.
    expect(button(el, 'Ouvrir l’accès pour l’agence')).toBeTruthy();
    expect(text(el.querySelector('[data-testid="agency-access"]'))).toContain('pas d’accès');
    expect(text(row)).toContain('3');
  });

  it('creates an app and shows its secret once', () => {
    const { el, api: mock, fixture, cmp } = setupAdmin();
    button(el, 'Créer une application').click();
    fixture.detectChanges();
    cmp.name = 'Mon outil';
    cmp.redirects = 'https://outil.example.com/retour';
    cmp.toggleScope('dossiers.write');
    cmp.save();
    fixture.detectChanges();
    expect(mock.create).toHaveBeenCalledWith({
      name: 'Mon outil', description: null,
      redirectUris: ['https://outil.example.com/retour'], scopes: ['dossiers.read', 'dossiers.write'],
      membersAllowed: false, agencyScopes: ['dossiers.read', 'dossiers.write'],
    });
    expect(text(el.querySelector('[data-testid="app-secret"]'))).toContain('secret-montre-une-fois');
    button(el, 'J’ai copié le secret').click();
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="app-secret"]')).toBeNull();
  });

  it('refuses a form without data access or with a wildcard address, before calling the server', () => {
    const { el, api: mock, fixture, cmp } = setupAdmin();
    button(el, 'Créer une application').click();
    cmp.name = 'Mon outil';
    cmp.redirects = 'https://*.example.com/retour';
    cmp.save();
    fixture.detectChanges();
    expect(text(el.querySelector('.ap-error'))).toContain('joker');
    cmp.redirects = 'https://outil.example.com/retour';
    cmp.toggleScope('dossiers.read');
    cmp.toggleScope('offline_access');
    cmp.save();
    fixture.detectChanges();
    expect(text(el.querySelector('.ap-error'))).toContain('au moins un accès');
    expect(mock.create).not.toHaveBeenCalled();
  });

  it('asks before replacing the secret, keeps the old one 24 h by default, then shows the new one', () => {
    const { el, api: mock, fixture } = setupAdmin();
    button(el, 'Nouveau secret').click();
    fixture.detectChanges();
    expect(text(el)).toContain('L’ancien secret vaut encore 24 heures');
    button(el, 'Remplacer le secret').click();
    fixture.detectChanges();
    expect(mock.rotateSecret).toHaveBeenCalledWith(1, true);
    expect(text(el.querySelector('[data-testid="app-secret"]'))).toContain('nouveau-secret');
  });

  it('cuts the old secret at once when asked', () => {
    const { el, api: mock, fixture } = setupAdmin({ list: vi.fn(() => of([{ ...app(1), previousSecretUntil: '2026-12-29T10:00:00' }])) });
    expect(text(el.querySelector('[data-testid="previous-secret"]'))).toContain('L’ancien secret vaut encore');
    button(el, 'Couper l’ancien secret').click();
    fixture.detectChanges();
    expect(mock.endPreviousSecret).toHaveBeenCalledWith(1);
    button(el, 'Nouveau secret').click();
    fixture.detectChanges();
    button(el, 'Remplacer et couper l’ancien').click();
    expect(mock.rotateSecret).toHaveBeenCalledWith(1, false);
  });

  it('lets the admin choose what members may authorize, and allow one app (EX-OAU-009)', () => {
    const { el, api: mock, fixture } = setupAdmin();
    expect(text(el)).toContain('Réservée aux administrateurs');
    const none = el.querySelector('input[name="memberPolicy"][value="NONE"]') as HTMLInputElement;
    none.click();
    fixture.detectChanges();
    expect(mock.setPolicy).toHaveBeenCalledWith('NONE');
    button(el, 'Permettre aux membres').click();
    expect(mock.allowForMembers).toHaveBeenCalledWith(1, true);
  });

  it('opens the agency access with narrower scopes (EX-OAU-011)', () => {
    const scoped = { ...app(1), scopes: [READ, WRITE] };
    const { el, api: mock, fixture, cmp } = setupAdmin({ list: vi.fn(() => of([scoped])) });
    button(el, 'Ouvrir l’accès pour l’agence').click();
    fixture.detectChanges();
    cmp.toggleAgencyScope('dossiers.write');
    button(el, 'Enregistrer l’accès').click();
    expect(mock.allowAgency).toHaveBeenCalledWith(1, ['dossiers.read']);
  });

  it('revokes a grant after confirmation', () => {
    const { el, api: mock, fixture } = setupAdmin();
    (el.querySelector('[data-testid="oauth-grant"] button') as HTMLButtonElement).click();
    fixture.detectChanges();
    button(el, 'Confirmer le retrait').click();
    expect(mock.revokeGrant).toHaveBeenCalledWith(10);
  });

  it('says so when the public API module is off', () => {
    const off = new HttpErrorResponse({ status: 403, error: { detail: 'FEATURE_DISABLED: « API publique »' } });
    const { el } = setupAdmin({ list: vi.fn(() => throwError(() => off)) });
    expect(text(el)).toContain('L’API publique est coupée');
    expect(el.querySelector('[data-testid="oauth-app"]')).toBeNull();
  });
});

describe('Paramètres → Applications autorisées (membre)', () => {
  function setupMember(over: Partial<Record<keyof OAuthAppsApiService, unknown>> = {}) {
    const mock = api(over);
    TestBed.configureTestingModule({
      imports: [AuthorizedAppsSettingsComponent],
      providers: [provideRouter([]), { provide: OAuthAppsApiService, useValue: mock }],
    });
    const fixture = TestBed.createComponent(AuthorizedAppsSettingsComponent);
    fixture.detectChanges();
    return { fixture, api: mock, el: fixture.nativeElement as HTMLElement };
  }

  it('lists the member’s apps and withdraws one after confirmation', () => {
    const { el, api: mock, fixture } = setupMember();
    expect(text(el.querySelector('[data-testid="authorized-app"]'))).toContain('Mon CRM 1');
    expect(text(el)).toContain('Lire les dossiers');
    button(el, 'Retirer l’accès').click();
    fixture.detectChanges();
    expect(text(el)).toContain('elle devra vous redemander votre accord');
    const confirm = Array.from(el.querySelectorAll('button')).filter((b) => text(b) === 'Retirer l’accès');
    confirm[0].click();
    expect(mock.revokeMine).toHaveBeenCalledWith(20);
  });

  it('says when the administrator no longer allows an app', () => {
    const { el } = setupMember({ myGrants: vi.fn(() => of([{ ...grant(20, 'me'), paused: true }])) });
    expect(text(el.querySelector('[data-testid="authorized-app-paused"]'))).toContain('ne permet plus');
    expect(text(el)).toContain('3 appels sur 30 jours');
  });

  it('shows an empty state', () => {
    const { el } = setupMember({ myGrants: vi.fn(() => of([])) });
    expect(text(el)).toContain('Vous n’avez autorisé aucune application');
  });
});
