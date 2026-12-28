import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { LoginComponent } from './login.component';
import { AuthService } from '../../services/auth.service';

describe('LoginComponent', () => {
  let auth: { isAuthenticated: ReturnType<typeof vi.fn>; loginWithKeycloak: ReturnType<typeof vi.fn>; homeUrl: () => string };

  const create = (params: Record<string, string> = {}) => {
    TestBed.overrideProvider(ActivatedRoute, { useValue: { snapshot: { queryParamMap: convertToParamMap(params) } } });
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();
    return fixture;
  };

  beforeEach(() => {
    auth = { isAuthenticated: vi.fn().mockReturnValue(false), loginWithKeycloak: vi.fn(), homeUrl: () => '/pro/dashboard' };
    TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: auth }],
    });
  });

  it('Keycloak injoignable : message affiché et bouton rendu', async () => {
    auth.loginWithKeycloak.mockResolvedValue(false);
    const fixture = create();
    const c = fixture.componentInstance;

    await c.loginWithKeycloak();
    fixture.detectChanges();

    expect(c.isLoading).toBe(false);
    expect(c.errorMessage).toContain('ne répond pas');
    const button = (fixture.nativeElement as HTMLElement).querySelector('button.login-btn--marine') as HTMLButtonElement;
    expect(button.disabled).toBe(false);
  });

  it('motif de session dans l’adresse : affiché comme information', () => {
    const fixture = create({ state: 'inactivite' });
    expect(fixture.componentInstance.noticeMessage).toContain('30 minutes');
  });

  it('parle à l’agent : ni code d’agence, ni « Keycloak »', () => {
    const el = create().nativeElement as HTMLElement;
    expect(el.querySelector('button.login-btn--marine')?.textContent?.trim()).toBe('Se connecter');
    expect(el.textContent).not.toContain('Keycloak');
    expect(el.textContent).not.toContain('Trouvez le bien');
    expect(el.querySelector('#orgId')?.closest('details')?.open ?? false).toBe(false);
  });

  it('venu de l’espace propriétaire : on lui demande son téléphone, pas un e-mail', () => {
    const el = create({ espace: 'proprietaire' }).nativeElement as HTMLElement;
    expect(el.textContent).toContain('numéro de téléphone (06…)');
    expect(el.textContent).not.toContain('Espace Pro');
    expect(el.querySelector('.login-owner-help a')?.getAttribute('href')).toBe('/proprietaire/inscription');
  });

  it('lien « mot de passe oublié » des propriétaires', () => {
    const link = (create().nativeElement as HTMLElement).querySelector('.login-owner-help a');
    expect(link?.getAttribute('href')).toBe('/proprietaire/mot-de-passe');
  });
});
