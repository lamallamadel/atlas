import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { SupportBannerComponent } from './support-banner.component';
import { PAGE_LOADER, activeSupport, clearSupport, startSupport } from '../services/support-access';

describe('SupportBannerComponent', () => {
  const load = vi.fn();
  let http: HttpTestingController;
  beforeEach(() => {
    clearSupport();
    load.mockReset();
    TestBed.configureTestingModule({
      imports: [SupportBannerComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: PAGE_LOADER, useValue: load }],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => { http.verify(); vi.useRealTimers(); clearSupport(); });

  const open = () => {
    startSupport({ orgId: 'AG-A', agencyName: 'Agence A', openedAt: '', expiresAt: '', remainingSeconds: 60 });
    const fixture = TestBed.createComponent(SupportBannerComponent);
    fixture.detectChanges();
    return fixture;
  };

  it('ne montre rien sans accès', () => {
    const fixture = TestBed.createComponent(SupportBannerComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent.trim()).toBe('');
  });

  it('nomme l’agence et dit que rien n’est modifiable', () => {
    const text = open().nativeElement.textContent;
    expect(text).toContain('Agence A');
    expect(text).toContain('lecture seule');
  });

  it('quitte : ferme côté serveur puis revient à la fiche', () => {
    const fixture = open();
    fixture.nativeElement.querySelector('button').click();
    http.expectOne('/api/v1/admin/support-access/close').flush({});
    expect(activeSupport()).toBeNull();
    expect(load).toHaveBeenCalledWith('/plateforme/organisations/AG-A');
  });

  it('quitte aussi quand le serveur l’a déjà fermé', () => {
    const fixture = open();
    fixture.nativeElement.querySelector('button').click();
    http.expectOne('/api/v1/admin/support-access/close').flush({}, { status: 409, statusText: 'Conflict' });
    expect(load).toHaveBeenCalledWith('/plateforme/organisations/AG-A');
  });

  it('garde l’accès si le serveur ne répond pas : il n’est pas fermé', () => {
    const fixture = open();
    fixture.nativeElement.querySelector('button').click();
    http.expectOne('/api/v1/admin/support-access/close').flush({}, { status: 500, statusText: 'Erreur' });
    fixture.detectChanges();
    expect(load).not.toHaveBeenCalled();
    expect(activeSupport()).not.toBeNull();
    expect(fixture.nativeElement.textContent).toContain('n’a pas pu être fermé');
  });

  it('revient à la fiche à l’expiration', () => {
    vi.useFakeTimers();
    open();
    vi.advanceTimersByTime(61_000);
    expect(load).toHaveBeenCalledWith('/plateforme/organisations/AG-A?acces=expire');
  });
});
