import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { VisitSettingsCardComponent } from './visit-settings-card.component';
import { AuthService } from '../../services/auth.service';
import { VisitSettings, slotsPerDay } from '../../services/visits-api.service';

const DEFAULTS: VisitSettings = {
  enabled: false, days: [1, 2, 3, 4, 5, 6], start: '10:00', end: '18:00', slotMinutes: 45, minNoticeHours: 3, horizonDays: 14,
};

describe('VisitSettingsCardComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(roles: string[], response: VisitSettings | 'forbidden' = DEFAULTS) {
    TestBed.configureTestingModule({
      imports: [VisitSettingsCardComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { getUserRoles: () => roles, getRoles: () => roles, hasRole: (r: string) => roles.includes(r), getUserId: () => 'u1' } },
      ],
    });
    httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VisitSettingsCardComponent);
    fixture.detectChanges();
    const req = httpMock.expectOne('/api/v1/visits/settings');
    if (response === 'forbidden') req.flush({ detail: 'FEATURE_DISABLED' }, { status: 403, statusText: 'Forbidden' });
    else req.flush(response);
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => httpMock?.verify());

  it('counts the visits a day holds', () => {
    expect(slotsPerDay(DEFAULTS)).toBe(10);
    expect(slotsPerDay({ start: '10:00', end: '10:30', slotMinutes: 45 })).toBe(0);
  });

  it('lets a manager open online booking and saves the whole setting', () => {
    const fixture = create(['MANAGER']);
    const el: HTMLElement = fixture.nativeElement;
    const c = fixture.componentInstance;
    expect(c.canManage).toBe(true);
    expect(text(el)).toContain('10 visites de 45');
    expect(c.dirty()).toBe(false);

    c.patch({ enabled: true });
    c.toggleDay(6, false);
    fixture.detectChanges();
    expect(c.dirty()).toBe(true);
    expect(text(el)).toContain('(du lundi au vendredi)');
    c.toggleDay(3, false);
    expect(c.summary()).toContain('(lundi, mardi, jeudi, vendredi)');
    c.toggleDay(3, true);
    c.save();

    const req = httpMock.expectOne('/api/v1/visits/settings');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ ...DEFAULTS, enabled: true, days: [1, 2, 3, 4, 5] });
    req.flush({ ...DEFAULTS, enabled: true, days: [1, 2, 3, 4, 5] });
    expect(c.dirty()).toBe(false);
  });

  it('warns when the hours hold no visit', () => {
    const fixture = create(['ADMIN']);
    fixture.componentInstance.patch({ start: '17:30', end: '18:00' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('aucune visite');
  });

  it('shows the setting read-only to agents', () => {
    const fixture = create(['AGENT'], { ...DEFAULTS, enabled: true });
    const el: HTMLElement = fixture.nativeElement;
    expect(fixture.componentInstance.canManage).toBe(false);
    expect(el.querySelector('ds-switch')).toBeNull();
    expect(text(el)).toContain('10 visites');
  });

  it('stays hidden when the module is off', () => {
    const fixture = create(['ADMIN'], 'forbidden');
    expect(fixture.nativeElement.querySelector('ds-card')).toBeNull();
  });
});
