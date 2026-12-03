import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of } from 'rxjs';
import { SettingsShellComponent, settingsGroups } from './settings-shell.component';
import { ProfileSettingsComponent } from './profile-settings.component';
import { SecuritySettingsComponent } from './security-settings.component';
import { AgencyInfoSettingsComponent, verificationBadge, zonesLabel } from './agency-info-settings.component';
import { TeamComponent } from '../team/team.component';
import { SettingsPageComponent } from '../../components/settings-page.component';
import { Account, AccountApiService, initialsOf } from '../../services/account-api.service';
import { AuthService } from '../../services/auth.service';
import { UserPreferencesService } from '../../services/user-preferences.service';
import { ThemeService } from '../../services/theme.service';
import { NotificationService } from '../../services/notification.service';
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
    expect(settingsGroups(false).map((g) => g.label)).toEqual(['Compte']);
    expect(settingsGroups(false)[0].links.map((l) => l.path)).toEqual(['profil', 'preferences', 'notifications', 'securite']);
    const manager = settingsGroups(true);
    expect(manager.map((g) => g.label)).toEqual(['Compte', 'Agence']);
    expect(manager[1].links.map((l) => l.path)).toEqual(['agence', 'equipe']);
  });

  async function shell(roles: string[], url: string) {
    TestBed.configureTestingModule({
      providers: [
        { provide: AuthService, useValue: authAs(roles) },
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
    expect(el.querySelectorAll('.set-nav__link').length).toBe(6);
  });

  it('ne montre pas l’agence à un agent', async () => {
    const el = await shell(['AGENT'], '/p/profil');
    expect(el.querySelector('h1')!.textContent).toContain('compte.');
    expect(el.querySelectorAll('.set-nav__link').length).toBe(4);
    expect(text(el)).not.toContain('Équipe');
  });
});

describe('Paramètres — profil', () => {
  function create(accountUrl: string | null, roles = ['MANAGER']) {
    TestBed.configureTestingModule({
      imports: [ProfileSettingsComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authAs(roles, accountUrl) },
        { provide: AccountApiService, useValue: { me: () => of(SAMIRA) } },
      ],
    });
    const fixture = TestBed.createComponent(ProfileSettingsComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('affiche l’identité, le rôle et l’agence', () => {
    const el = create(null);
    expect(text(el)).toContain('Samira Bennis');
    expect(text(el)).toContain('Manager · Agence du Port');
    expect(text(el)).toContain('samira@port.ma');
    expect(el.querySelector('bdi[dir="ltr"]')!.textContent).toBe('+212 6 61 00 00 00');
  });

  it('explique qu’un compte de démonstration ne se modifie pas', () => {
    const el = create(null);
    expect(text(el)).toContain('Un compte de démonstration ne peut pas les modifier');
    expect(el.querySelector('a[target="_blank"]')).toBeNull();
  });

  it('renvoie vers la console du compte en connexion réelle', () => {
    const el = create('https://identity.afroware.app/realms/atlas/account');
    const link = el.querySelector('a[target="_blank"]') as HTMLAnchorElement;
    expect(link.href).toBe('https://identity.afroware.app/realms/atlas/account');
    expect(link.rel).toBe('noopener');
  });

  it('dit à un agent qui fixe son rôle', () => {
    expect(text(create(null, ['AGENT']))).toContain('fixé par son administrateur');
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

  function create() {
    TestBed.configureTestingModule({
      imports: [AgencyInfoSettingsComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: authAs(['MANAGER']) },
        { provide: AccountApiService, useValue: { me: () => of(SAMIRA) } },
      ],
    });
    const fixture = TestBed.createComponent(AgencyInfoSettingsComponent);
    fixture.detectChanges();
    return { fixture, http: TestBed.inject(HttpTestingController) };
  }

  it('regroupe identité, vérification et profil public', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/agency/marketplace-profile').flush({
      orgId: 'ORG-PORT', verified: true, displayName: 'Agence du Port — Tanger', description: 'Résidentiel en centre-ville.',
      languages: ['français', 'darija'], propertyTypes: ['Appartement'], transactions: ['SALE', 'RENT'],
      zones: [{ city: 'Tanger', district: 'Malabata' }, { city: 'Tétouan', district: null }],
      rating: null, reviews: 0, recentReviews: [],
    });
    http.expectOne('/api/v1/agency/marketplace-profile/verification').flush({
      status: 'VERIFIED', rc: 'RC 123456 Tanger', ice: '001234567000089', contact: null, requestedAt: null, note: null, missing: [], openRequestsInZones: 0,
    });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Agence du Port — Tanger');
    expect(text(el)).toContain('Agence vérifiée');
    expect(text(el)).toContain('RC 123456 Tanger');
    expect(text(el)).toContain('Vente, Location');
    expect(text(el)).toContain('Tanger : Malabata · Tétouan');
    expect(el.querySelector('a[href="/pro/mandats/profil"]')).not.toBeNull();
    expect(el.querySelector('app-agency-verification-panel')).toBeNull();
    http.verify();
  });

  it('sans le module de la bourse, garde l’identité seule', () => {
    const { fixture, http } = create();
    http.expectOne('/api/v1/agency/marketplace-profile').flush({ code: 'FEATURE_DISABLED' }, { status: 403, statusText: 'Forbidden' });
    http.expectOne('/api/v1/agency/marketplace-profile/verification').flush({}, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Agence du Port');
    expect(text(el)).toContain('Non vérifiée');
    expect(text(el)).not.toContain('Profil public');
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
