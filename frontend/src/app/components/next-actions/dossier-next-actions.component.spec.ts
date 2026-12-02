import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DossierNextActionsComponent } from './dossier-next-actions.component';
import { FeatureService } from '../../services/feature.service';
import { NextAction } from '../../services/next-actions-api.service';

const ACTIONS: NextAction[] = [
  { id: 7, rule: 'LEAD_UNANSWERED', title: 'Rappeler ce contact', message: 'Arrivé il y a 40 min, sans appel ni message noté.', detectedAt: '2026-12-02T10:00:00' },
  { id: 8, rule: 'STAGE_STALLED', title: 'Faire avancer le dossier (« Qualifié »)', message: 'À cette étape depuis 12 j.', detectedAt: '2026-12-02T10:00:00' },
];

describe('DossierNextActionsComponent', () => {
  let httpMock: HttpTestingController;
  let enabled: boolean;

  function create() {
    const fixture = TestBed.createComponent(DossierNextActionsComponent);
    fixture.componentRef.setInput('dossierId', 42);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    enabled = true;
    TestBed.configureTestingModule({
      imports: [DossierNextActionsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: FeatureService, useValue: { isEnabled: () => enabled } }],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('lists the suggestions and removes one once answered', () => {
    const fixture = create();
    httpMock.expectOne(r => r.url === '/api/v1/next-actions' && r.params.get('dossierId') === '42').flush(ACTIONS);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).toContain('À faire maintenant');
    expect(el.querySelectorAll('.na-item').length).toBe(2);

    (el.querySelector('.na-actions ds-button button') as HTMLButtonElement).click();
    const req = httpMock.expectOne('/api/v1/next-actions/7/feedback');
    expect(req.request.body).toEqual({ value: 'DONE' });
    req.flush(null);
    fixture.detectChanges();
    expect(el.querySelectorAll('.na-item').length).toBe(1);
  });

  it('shows nothing in observation mode (empty list)', () => {
    const fixture = create();
    httpMock.expectOne(r => r.url === '/api/v1/next-actions').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent.trim()).toBe('');
  });

  it('does not call the API when the module is off', () => {
    enabled = false;
    create();
    httpMock.expectNone(r => r.url === '/api/v1/next-actions');
  });
});
