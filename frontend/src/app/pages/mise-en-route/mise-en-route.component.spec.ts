import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { of, throwError, Subject } from 'rxjs';
import { MiseEnRouteComponent } from './mise-en-route.component';
import { Account, AccountApiService } from '../../services/account-api.service';
import { AgencyIdentity, AgencyIdentityApiService } from '../../services/agency-identity-api.service';
import { AuthService } from '../../services/auth.service';
import { ONBOARDING_RETURN_KEY } from '../../guards/onboarding.guard';

const account = (pending: string[], extra: Partial<Account> = {}): Account => ({
  userId: 'u1', name: null, firstName: null, lastName: null, email: null, phone: null, bio: 'Bio',
  hasPhoto: false, role: 'ADMIN', roleLabel: null, orgId: 'ORG-1', agencyName: null, agencyVerified: false,
  onboarding: { persona: 'AGENCY_ADMIN', pending: pending as never, next: pending.length ? '/pro/mise-en-route' : null },
  ...extra,
});

const identity: AgencyIdentity = {
  orgId: 'ORG-1', name: 'Agence du Port', addressLine: '12 av.', city: null, phone: null,
  email: 'contact@port.ma', website: 'port.ma', hasLogo: false, verified: false, canEdit: true,
  publicPath: null, brandColor: '#112233', accentColor: null,
};

describe('MiseEnRouteComponent', () => {
  let fixture: ComponentFixture<MiseEnRouteComponent>;
  let accounts: { me: ReturnType<typeof vi.fn>; forget: ReturnType<typeof vi.fn>; update: ReturnType<typeof vi.fn> };
  let identities: { identity: ReturnType<typeof vi.fn>; update: ReturnType<typeof vi.fn> };
  let router: { navigateByUrl: ReturnType<typeof vi.fn> };

  const create = () => {
    fixture = TestBed.createComponent(MiseEnRouteComponent);
    fixture.detectChanges();
    return fixture.componentInstance;
  };
  const text = () => (fixture.nativeElement as HTMLElement).textContent ?? '';

  beforeEach(() => {
    sessionStorage.clear();
    accounts = { me: vi.fn(), forget: vi.fn(), update: vi.fn() };
    identities = { identity: vi.fn().mockReturnValue(of(identity)), update: vi.fn() };
    router = { navigateByUrl: vi.fn().mockResolvedValue(true) };
    TestBed.configureTestingModule({
      imports: [MiseEnRouteComponent],
      providers: [
        { provide: AccountApiService, useValue: accounts },
        { provide: AgencyIdentityApiService, useValue: identities },
        { provide: AuthService, useValue: { homeUrl: () => '/pro/dashboard' } },
        { provide: Router, useValue: router },
      ],
    });
  });

  afterEach(() => sessionStorage.clear());

  it('affiche l’étape « coordonnées de l’agence », pré-remplie', () => {
    accounts.me.mockReturnValue(of(account(['AGENCY_INFO'])));
    const c = create();

    expect(text()).toContain('Les coordonnées de votre agence');
    expect(c.agency.name).toBe('Agence du Port');
  });

  it('ne déclenche rien tant que ville et téléphone manquent', () => {
    accounts.me.mockReturnValue(of(account(['AGENCY_INFO'])));
    const c = create();

    c.saveAgency();

    expect(identities.update).not.toHaveBeenCalled();
    expect(c.agencyPhoneErr()).toContain('téléphone');
  });

  it('enregistre en gardant les autres coordonnées, puis rouvre la page demandée', () => {
    sessionStorage.setItem(ONBOARDING_RETURN_KEY, '/pro/annonces');
    accounts.me.mockReturnValueOnce(of(account(['AGENCY_INFO']))).mockReturnValue(of(account([])));
    identities.update.mockReturnValue(of({ ...identity, city: 'Tanger', phone: '+212 5 39 00 00 00' }));
    const c = create();
    c.agency.city = 'Tanger';
    c.agency.phone = '+212 5 39 00 00 00';

    c.saveAgency();

    expect(identities.update).toHaveBeenCalledWith(expect.objectContaining({
      name: 'Agence du Port', city: 'Tanger', phone: '+212 5 39 00 00 00',
      addressLine: '12 av.', email: 'contact@port.ma', website: 'port.ma', brandColor: '#112233',
    }));
    expect(router.navigateByUrl).toHaveBeenCalledWith('/pro/annonces', { replaceUrl: true });
  });

  it('un seul envoi pendant l’enregistrement (double clic)', () => {
    accounts.me.mockReturnValue(of(account(['AGENCY_INFO'])));
    identities.update.mockReturnValue(new Subject());
    const c = create();
    c.agency.city = 'Tanger';
    c.agency.phone = '+212 5 39 00 00 00';

    c.saveAgency();
    c.saveAgency();

    expect(identities.update).toHaveBeenCalledTimes(1);
  });

  it('refus du serveur : message affiché, l’étape reste', () => {
    accounts.me.mockReturnValue(of(account(['AGENCY_INFO'])));
    identities.update.mockReturnValue(throwError(() => ({ error: { detail: 'Le téléphone de l’agence est invalide.' } })));
    const c = create();
    c.agency.city = 'Tanger';
    c.agency.phone = '+212 5 39 00 00 00';

    c.saveAgency();
    fixture.detectChanges();

    expect(c.saveError()).toBe('Le téléphone de l’agence est invalide.');
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('étape téléphone : garde la présentation du profil', () => {
    accounts.me.mockReturnValueOnce(of(account(['PROFILE_PHONE']))).mockReturnValue(of(account([])));
    accounts.update.mockReturnValue(of(account([], { phone: '+212 6 61 23 45 67' })));
    const c = create();
    expect(text()).toContain('Votre téléphone professionnel');
    c.phone = '+212 6 61 23 45 67';

    c.savePhone();

    expect(accounts.update).toHaveBeenCalledWith({ phone: '+212 6 61 23 45 67', bio: 'Bio' });
    expect(router.navigateByUrl).toHaveBeenCalledWith('/pro/dashboard', { replaceUrl: true });
  });

  it('rien à faire (onglet resté ouvert) : retour à l’accueil', () => {
    accounts.me.mockReturnValue(of(account([])));
    create();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/pro/dashboard', { replaceUrl: true });
  });
});
