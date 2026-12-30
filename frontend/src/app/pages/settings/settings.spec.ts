import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of } from 'rxjs';
import { SettingsShellComponent, settingsGroups } from './settings-shell.component';
import { ProfileSettingsComponent, phoneError } from './profile-settings.component';
import { SecuritySettingsComponent } from './security-settings.component';
import { AgencyInfoSettingsComponent, emailError, verificationBadge, zonesLabel } from './agency-info-settings.component';
import { AgencyIdentity } from '../../services/agency-identity-api.service';
import { TeamComponent } from '../team/team.component';
import { SettingsPageComponent } from '../../components/settings-page.component';
import { Account, AccountApiService, initialsOf } from '../../services/account-api.service';
import { AuthService } from '../../services/auth.service';
import { UserPreferencesService } from '../../services/user-preferences.service';
import { ThemeService } from '../../services/theme.service';
import { AgencyThemeService } from '../../services/agency-theme.service';
import { NotificationService } from '../../services/notification.service';
import { REFERRAL_ENABLED } from '../../services/referral-api.service';
import { DEFAULT_PREFERENCES } from '../../models/user-preferences.model';

const SAMIRA: Account = {
  userId: 'u-samira',
  name: 'Samira Bennis',
  firstName: 'Samira',
  lastName: 'Bennis',
  email: 'samira@port.ma',
  phone: '+212 6 61 00 00 00',
  role: 'MANAGER',
  roleLabel: 'Manager',
  orgId: 'ORG-PORT',
  agencyName: 'Agence du Port',
  agencyVerified: false,
  bio: null,
  hasPhoto: false,
};

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

function authAs(roles: string[], accountUrl: string | null = null, token = 'jeton-1') {
  return {
    hasRole: (r: string) => roles.includes(r),
    getUserRoles: () => roles,
    getUserId: () => 'u-samira',
    getToken: () => token,
    accountConsoleUrl: () => accountUrl,
    logout: vi.fn(),
  };
}

@Component({ standalone: true, template: '<p>rubrique</p>' })
class StubSectionComponent {}

describe('Paramètres — menu des rubriques', () => {
  it('montre le compte à tous et l’agence aux managers', () => {
    expect(settingsGroups(false).map((g) => g.label)).toEqual(['Compte', 'Plateforme']);
    // Comptable seul (SF-25) : ni agenda, ni notifications, ni intégrations.
    const accountant = settingsGroups(false, false, false, true);
    expect(accountant.map((g) => g.label)).toEqual(['Compte']);
    expect(accountant[0].links.map((l) => l.path)).toEqual(['profil', 'preferences', 'securite']);
    expect(settingsGroups(false)[0].links.map((l) => l.path)).toEqual(['profil', 'preferences', 'notifications', 'agenda', 'securite', 'applications-autorisees']);
    // Chaque membre branche son assistant (SF-29).
    expect(settingsGroups(false)[1].links.map((l) => l.path)).toEqual(['integrations', 'mcp']);
    const manager = settingsGroups(true);
    expect(manager.map((g) => g.label)).toEqual(['Compte', 'Agence', 'Plateforme']);
    expect(manager[1].links.map((l) => l.path)).toEqual(['agence', 'equipe', 'modeles-whatsapp', 'abonnement']);
    expect(manager[2].links.map((l) => l.path)).toEqual(['integrations', 'mcp']);
    // Accès API (palier Réseau) : clés et webhooks, réservé à l'administrateur.
    const admin = settingsGroups(true, true);
    expect(admin[1].links.map((l) => l.path)).toEqual(['agence', 'equipe', 'modeles-whatsapp', 'abonnement', 'export']);
    expect(admin[2].links.map((l) => [l.path, l.label])).toEqual([
      ['integrations', 'Intégrations'], ['mcp', 'MCP et IA'], ['api', 'Accès API'], ['applications', 'Applications'],
    ]);
  });

  it('route l’accès API, réservé à l’administrateur', async () => {
    const { routes } = await import('../../app.routes');
    const pro = routes.find((r) => r.path === 'pro');
    const params = pro?.children?.find((r) => r.path === 'parametres');
    const api = params?.children?.find((r) => r.path === 'api');
    expect(api).toBeTruthy();
    expect(api?.data?.['roles']).toEqual(['ADMIN', 'SUPER_ADMIN']);
    expect(api?.data?.['title']).toBe('Accès API');
    const component = await (api!.loadComponent as () => Promise<unknown>)();
    expect((component as { name: string }).name).toContain('ApiAccessSettingsComponent');
  });

  async function shell(roles: string[], url: string) {
    TestBed.configureTestingModule({
      providers: [
        { provide: AuthService, useValue: authAs(roles) },
        { provide: REFERRAL_ENABLED, useValue: false },
        provideRouter([
          {
            path: 'p',
            component: SettingsShellComponent,
            children: [
              { path: 'profil', component: StubSectionComponent, data: { title: 'Profil', description: 'Votre identité.' } },
              { path: 'equipe', component: StubSectionComponent, data: { title: 'Équipe' } },
            ],
          },
        ]),
      ],
    });
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    harness.detectChanges();
    return harness.routeNativeElement as HTMLElement;
  }

  it('titre la rubrique ouverte et marque son lien comme page courante', async () => {
    const el = await shell(['MANAGER'], '/p/profil');
    expect(el.querySelector('h1')!.textContent).toContain('agence.');
    expect(el.querySelector('#set-section-title')!.textContent).toBe('Profil');
    expect(text(el.querySelector('.set-section__desc')!)).toContain('Votre identité.');
    const current = el.querySelector('a[aria-current="page"]')!;
    expect(text(current as HTMLElement)).toContain('Profil');
    expect(el.querySelectorAll('.set-nav__link').length).toBe(12);
  });

  it('ne montre pas l’agence à un agent', async () => {
    const el = await shell(['AGENT'], '/p/profil');
    expect(el.querySelector('h1')!.textContent).toContain('compte.');
    expect(el.querySelectorAll('.set-nav__link').length).toBe(8);
    expect(text(el)).not.toContain('Équipe');
    expect(text(el)).toContain('Intégrations');
  });
});

describe('Paramètres — profil', () => {
  let http: HttpTestingController;

  function create(accountUrl: string | null, roles = ['MANAGER'], account: Account = SAMIRA) {
    TestBed.configureTestingModule({
      imports: [ProfileSettingsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authAs(roles, accountUrl) },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ProfileSettingsComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/me').flush(account);
    fixture.detectChanges();
    return fixture;
  }

  it('affiche l’identité, le rôle, l’agence et le profil professionnel', () => {
    const el = create(null).nativeElement as HTMLElement;
    expect(text(el)).toContain('Samira Bennis');
    expect(text(el)).toContain('Manager · Agence du Port');
    expect(text(el)).toContain('samira@port.ma');
    expect(text(el)).toContain('Téléphone professionnel');
    expect(text(el)).toContain('Ajouter une photo');
    http.verify();
  });

  it('explique qu’un compte de démonstration ne change ni nom ni e-mail', () => {
    const el = create(null).nativeElement as HTMLElement;
    expect(text(el)).toContain('un compte de démonstration ne peut pas les modifier');
    expect(el.querySelector('a[target="_blank"]')).toBeNull();
  });

  it('renvoie vers la console du compte en connexion réelle', () => {
    const el = create('https://identity.afroware.app/realms/atlas/account').nativeElement as HTMLElement;
    const link = el.querySelector('a[target="_blank"]') as HTMLAnchorElement;
    expect(link.href).toBe('https://identity.afroware.app/realms/atlas/account');
    expect(link.rel).toBe('noopener');
  });

  it('dit à un agent qui fixe son rôle', () => {
    expect(text(create(null, ['AGENT']).nativeElement)).toContain('fixé par son administrateur');
  });

  it('enregistre le téléphone et la présentation, seulement après une modification valide', () => {
    const fixture = create(null);
    const cmp = fixture.componentInstance;
    expect(cmp.dirty()).toBe(false);
    cmp.phone = '06';
    expect(cmp.phoneErr()).toContain('non valide');
    cmp.save();
    http.expectNone('/api/v1/me');
    cmp.phone = ' +212 6 61 00 00 00 ';
    cmp.bio = '  Résidentiel à Malabata. ';
    expect(cmp.dirty()).toBe(true);
    cmp.save();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/me');
    expect(req.request.body).toEqual({ phone: '+212 6 61 00 00 00', bio: 'Résidentiel à Malabata.' });
    req.flush({ ...SAMIRA, bio: 'Résidentiel à Malabata.' });
    expect(cmp.dirty()).toBe(false);
    http.verify();
  });

  it('charge la photo existante et refuse un fichier qui n’est pas une image', () => {
    const fixture = create(null, ['MANAGER'], { ...SAMIRA, hasPhoto: true });
    http.expectOne('/api/v1/me/photo').flush(new Blob(['x'], { type: 'image/png' }));
    expect(fixture.componentInstance.photoUrl()).toMatch(/^blob:/);
    expect(text(fixture.nativeElement)).toContain('Changer la photo');
    const input = { files: [new File(['<svg/>'], 'logo.svg', { type: 'image/svg+xml' })], value: 'x' };
    fixture.componentInstance.onPhoto({ target: input } as unknown as Event);
    http.expectNone('/api/v1/me/photo');
    http.verify();
  });

  it('valide un numéro de téléphone', () => {
    expect(phoneError('')).toBeNull();
    expect(phoneError('+212 6 61 23 45 67')).toBeNull();
    expect(phoneError('0539-00-11-22')).toBeNull();
    expect(phoneError('06 12')).not.toBeNull();
    expect(phoneError('appelez-moi')).not.toBeNull();
  });
});

describe('Paramètres — sécurité', () => {
  it('propose la console du compte et la déconnexion', () => {
    const auth = authAs(['AGENT'], 'https://id.example/realms/atlas/account');
    TestBed.configureTestingModule({ imports: [SecuritySettingsComponent], providers: [{ provide: AuthService, useValue: auth }] });
    const fixture = TestBed.createComponent(SecuritySettingsComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect((el.querySelector('a[target="_blank"]') as HTMLAnchorElement).href).toBe('https://id.example/realms/atlas/account');
    (el.querySelector('ds-button button') as HTMLButtonElement).click();
    expect(auth.logout).toHaveBeenCalled();
  });

  it('dit qu’un compte de démonstration n’a pas de mot de passe', () => {
    TestBed.configureTestingModule({ imports: [SecuritySettingsComponent], providers: [{ provide: AuthService, useValue: authAs(['AGENT']) }] });
    const fixture = TestBed.createComponent(SecuritySettingsComponent);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('compte de démonstration');
    expect((fixture.nativeElement as HTMLElement).querySelector('a[target="_blank"]')).toBeNull();
  });
});

describe('Paramètres — informations de l’agence', () => {
  it('donne le statut de vérification', () => {
    expect(verificationBadge(true, null).label).toBe('Agence vérifiée');
    expect(verificationBadge(false, null).label).toBe('Non vérifiée');
    const base = { rc: null, ice: null, contact: null, requestedAt: null, note: null, missing: [], openRequestsInZones: 0 };
    expect(verificationBadge(false, { ...base, status: 'PENDING' })).toEqual({ status: 'info', label: 'Vérification en cours' });
    expect(verificationBadge(false, { ...base, status: 'REJECTED' }).status).toBe('error');
  });

  it('regroupe les zones par ville', () => {
    expect(zonesLabel([
      { city: 'Tanger', district: 'Centre' }, { city: 'Tétouan', district: null }, { city: 'Tanger', district: ' Malabata ' },
    ])).toBe('Tanger : Centre, Malabata · Tétouan');
    expect(zonesLabel([])).toBe('');
  });

  it('valide l’e-mail de l’agence', () => {
    expect(emailError('')).toBeNull();
    expect(emailError('contact@port.ma')).toBeNull();
    expect(emailError('contact@port')).not.toBeNull();
  });

  const IDENTITY: AgencyIdentity = {
    orgId: 'ORG-PORT', name: 'Agence du Port', addressLine: '12, avenue Mohammed VI', city: 'Tanger',
    phone: '0539 00 11 22', email: 'contact@port.ma', website: 'https://port.ma', hasLogo: false, verified: true, canEdit: true, publicPath: '/agences/agence-du-port-k3m9p2qa',
  };

  function create(identity: AgencyIdentity = IDENTITY, roles = ['MANAGER']) {
    const forget = vi.fn();
    TestBed.configureTestingModule({
      imports: [AgencyInfoSettingsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: authAs(roles) },
        { provide: AccountApiService, useValue: { forget } },
      ],
    });
    const fixture = TestBed.createComponent(AgencyInfoSettingsComponent);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/agency/identity').flush(identity);
    return { fixture, http, forget };
  }

  it('ne demande pas le domaine propre pour un manager', () => {
    const { fixture, http } = create();
    fixture.detectChanges();
    http.expectNone('/api/v1/custom-domains');
    http.expectNone('/api/v1/agency/email-sender');
    expect(text(fixture.nativeElement)).not.toContain('Domaine propre');
    expect(text(fixture.nativeElement)).not.toContain('Expéditeur des e-mails');
  });

  it('regroupe coordonnées, vérification et profil public', () => {
    const { fixture, http } = create(IDENTITY, ['ADMIN']);
    http.expectOne('/api/v1/agency/marketplace-profile').flush({
      orgId: 'ORG-PORT', verified: true, displayName: 'Agence du Port', description: 'Résidentiel en centre-ville.',
      languages: ['français', 'darija'], propertyTypes: ['Appartement'], transactions: ['SALE', 'RENT'],
      zones: [{ city: 'Tanger', district: 'Malabata' }, { city: 'Tétouan', district: null }],
      rating: null, reviews: 0, recentReviews: [],
    });
    http.expectOne('/api/v1/agency/marketplace-profile/verification').flush({
      status: 'VERIFIED', rc: 'RC 123456 Tanger', ice: '001234567000089', contact: null, requestedAt: null, note: null, missing: [], openRequestsInZones: 0,
    });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(fixture.componentInstance.form.city).toBe('Tanger');
    expect(text(el)).toContain('Agence vérifiée');
    expect(text(el)).toContain('RC 123456 Tanger');
    expect(text(el)).toContain('Vente, Location');
    expect(text(el)).toContain('Tanger : Malabata · Tétouan');
    expect(el.querySelector('a[href="/pro/mandats/profil"]')).not.toBeNull();
    // Lot 4 : lien vers la page publique, ouverte dans un nouvel onglet.
    const page = el.querySelector<HTMLAnchorElement>('a.ai-public');
    expect(page?.getAttribute('href')).toBe('/agences/agence-du-port-k3m9p2qa');
    expect(page?.target).toBe('_blank');
    expect(el.querySelector('app-agency-verification-panel')).toBeNull();
    // Marque blanche : l'administrateur voit son domaine propre et les enregistrements à créer.
    http.expectOne('/api/v1/custom-domains').flush([{
      domain: 'immo.port.ma', isPrimary: true, dnsConfigured: false, cnameTarget: 'domaines.atlas.example',
      txtVerificationCode: 'atlas-verify-123', status: 'pending_verification',
    }]);
    http.expectOne('/api/v1/custom-domains/availability').flush({ available: true, cnameTarget: 'domaines.atlas.example', certificates: true });
    // Expéditeur des e-mails (EX-MB-006) : carte de l'administrateur.
    http.expectOne('/api/v1/agency/email-sender').flush({
      configured: false, fromName: null, fromEmail: null, replyTo: null, smtpHost: null, smtpPort: null,
      security: 'STARTTLS', username: null, passwordSet: false,
    });
    fixture.detectChanges();
    expect(text(el)).toContain('Domaine propre');
    expect(text(el)).toContain('immo.port.ma → domaines.atlas.example');
    expect(text(el)).toContain('atlas-verify-123');
    expect(text(el)).toContain('Expéditeur des e-mails');
    expect(text(el)).toContain('Aucun e-mail client ne part');
    http.verify();
  });

  it('enregistre les couleurs de l’agence et refuse une couleur trop claire', () => {
    localStorage.setItem('app-theme', 'light');
    const { fixture, http } = create();
    http.match(() => true).forEach((r) => r.flush({}, { status: 403, statusText: 'Forbidden' }));
    const cmp = fixture.componentInstance;
    cmp.form.brandColor = '#ffd54f';
    cmp.touch();
    expect(cmp.brandErr()).toContain('Trop claire');
    expect(cmp.invalid()).toBe(true);
    cmp.form.brandColor = '1B4D3E';
    cmp.form.accentColor = '#8a2be2';
    cmp.touch();
    expect(cmp.invalid()).toBe(false);
    expect(cmp.previewVars()['--ds-marine']).toBe('#1b4d3e');
    cmp.save();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/agency/identity');
    expect(req.request.body.brandColor).toBe('#1b4d3e');
    expect(req.request.body.accentColor).toBe('#8a2be2');
    req.flush({ ...IDENTITY, brandColor: '#1b4d3e', accentColor: '#8a2be2' });
    expect(document.documentElement.style.getPropertyValue('--ds-marine')).toBe('#1b4d3e');
    cmp.resetColors();
    expect(cmp.form.brandColor).toBe('');
    TestBed.inject(AgencyThemeService).clear();
    expect(document.documentElement.style.getPropertyValue('--ds-marine')).toBe('');
    localStorage.removeItem('app-theme');
    http.verify();
  });

  it('enregistre les coordonnées modifiées et oublie le nom en cache', () => {
    const { fixture, http, forget } = create();
    http.match(() => true).forEach((r) => r.flush({}, { status: 403, statusText: 'Forbidden' }));
    const cmp = fixture.componentInstance;
    expect(cmp.dirty()).toBe(false);
    cmp.form.name = '';
    cmp.touch();
    expect(cmp.invalid()).toBe(true);
    cmp.form.name = 'Agence du Port — Tanger';
    cmp.form.website = ' ';
    cmp.touch();
    cmp.save();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/agency/identity');
    expect(req.request.body.name).toBe('Agence du Port — Tanger');
    expect(req.request.body.website).toBeNull();
    req.flush({ ...IDENTITY, name: 'Agence du Port — Tanger', website: null });
    expect(cmp.dirty()).toBe(false);
    expect(forget).toHaveBeenCalled();
    http.verify();
  });

  it('montre les coordonnées en lecture à qui ne peut pas les modifier, sans le module de la bourse', () => {
    const { fixture, http } = create({ ...IDENTITY, canEdit: false, verified: false });
    http.expectOne('/api/v1/agency/marketplace-profile').flush({ code: 'FEATURE_DISABLED' }, { status: 403, statusText: 'Forbidden' });
    http.expectOne('/api/v1/agency/marketplace-profile/verification').flush({}, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('form')).toBeNull();
    expect(text(el)).toContain('12, avenue Mohammed VI, Tanger');
    expect(text(el)).toContain('Non vérifiée');
    expect(text(el)).not.toContain('Profil public');
    expect(text(el)).not.toContain('Ajouter un logo');
    http.verify();
  });
});

describe('Paramètres — rubriques reprises', () => {
  it('Équipe intégrée : pas d’en-tête de page, l’invitation reste là', () => {
    TestBed.configureTestingModule({
      imports: [TeamComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authAs(['ADMIN']) },
        { provide: ActivatedRoute, useValue: { snapshot: { data: { embedded: true } } } },
      ],
    });
    const fixture = TestBed.createComponent(TeamComponent);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne((r) => r.url === '/api/v1/team').flush([]);
    http.expectOne('/api/v1/team/settings').flush({ restrictAgentsToOwnDossiers: false });
    http.expectOne('/api/v1/visits/settings').flush({}, { status: 403, statusText: 'Forbidden' });
    http.expectOne('/api/v1/agency/members/summary').flush([]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('ds-page-header')).toBeNull();
    expect(el.querySelector('.pro-page')).toBeNull();
    expect(text(el.querySelector('.team-toolbar')!)).toContain('Inviter un membre');
  });

  it('Préférences intégrées : les rubriques de la route, sans onglets', () => {
    TestBed.configureTestingModule({
      imports: [NoopAnimationsModule, SettingsPageComponent],
      providers: [
        { provide: AuthService, useValue: authAs(['AGENT']) },
        { provide: ActivatedRoute, useValue: { snapshot: { data: { sections: ['preferences', 'shortcuts'] } } } },
        { provide: UserPreferencesService, useValue: { getPreferences: () => of(DEFAULT_PREFERENCES), updatePreferences: () => of({}), resetToDefaults: () => of(DEFAULT_PREFERENCES) } },
        { provide: ThemeService, useValue: { setTheme: vi.fn() } },
        { provide: NotificationService, useValue: { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() } },
      ],
    });
    const fixture = TestBed.createComponent(SettingsPageComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('ds-tabs')).toBeNull();
    expect(el.querySelector('h1')).toBeNull();
    expect(text(el)).toContain('Préférences générales');
    expect(text(el)).toContain('Raccourcis clavier');
    expect(text(el)).not.toContain('Canaux de notification');
    expect(fixture.componentInstance.currencies[0].value).toBe('MAD');
    expect(fixture.componentInstance.timezones[0].value).toBe('Africa/Casablanca');
  });
});

describe('Compte connecté', () => {
  it('donne les initiales d’un nom', () => {
    expect(initialsOf('Samira Bennis')).toBe('SB');
    expect(initialsOf('  hassan  el amrani ')).toBe('HA');
    expect(initialsOf('Leïla')).toBe('L');
    expect(initialsOf(null)).toBe('?');
  });

  it('relit le compte quand le jeton change', () => {
    let token = 'jeton-1';
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { getToken: () => token } },
      ],
    });
    const api = TestBed.inject(AccountApiService);
    const http = TestBed.inject(HttpTestingController);
    api.me().subscribe();
    api.me().subscribe();
    http.expectOne('/api/v1/me').flush(SAMIRA);
    api.me().subscribe();
    http.expectNone('/api/v1/me');
    token = 'jeton-2';
    api.me().subscribe();
    http.expectOne('/api/v1/me').flush({ ...SAMIRA, name: 'Hassan Amrani' });
    http.verify();
  });

  it('réessaie après un échec', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { getToken: () => 'j' } }],
    });
    const api = TestBed.inject(AccountApiService);
    const http = TestBed.inject(HttpTestingController);
    api.me().subscribe({ error: () => undefined });
    http.expectOne('/api/v1/me').flush({}, { status: 500, statusText: 'Erreur' });
    api.me().subscribe();
    http.expectOne('/api/v1/me').flush(SAMIRA);
    http.verify();
  });
});
