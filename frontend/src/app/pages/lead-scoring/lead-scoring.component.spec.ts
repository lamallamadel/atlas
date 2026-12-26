import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { LeadScoringComponent } from './lead-scoring.component';
import { LeadScoringConfig } from '../../services/lead-scoring-api.service';
import { AuthService } from '../../services/auth.service';

const CONFIG: LeadScoringConfig = {
  id: 4, configName: 'Barème', isActive: true, autoQualificationThreshold: 70, autoQualificationEnabled: false,
  sourceWeights: { referral: 25, web: 15 }, engagementWeights: { inboundMessage: 5 }, propertyMatchWeights: { noProperty: 0, hasProperty: 10 },
  responseTimeWeight: 20, fastResponseMinutes: 60, mediumResponseMinutes: 240,
};
const lead = (id: number, leadName: string, totalScore: number) => ({
  dossier: { id, leadName, leadSource: 'PORTAIL', source: 'WEB' }, urgencyLevel: 'low',
  score: { id, dossierId: id, totalScore, sourceScore: 15, responseTimeScore: 20, engagementScore: 10, propertyMatchScore: 20, scoreBreakdown: {}, lastCalculatedAt: '2026-12-25T10:00:00' },
});

describe('Score des leads', () => {
  let http: HttpTestingController;

  async function create(role = 'ADMIN', config: LeadScoringConfig = CONFIG) {
    TestBed.configureTestingModule({
      imports: [LeadScoringComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(LeadScoringComponent);
    http.expectOne('/api/lead-scoring/config/active').flush(config);
    http.expectOne((r) => r.url === '/api/lead-scoring/priority-queue').flush([lead(1, 'Yasmine', 75), lead(2, 'Karim', 40)]);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  it('classe les dossiers avec le détail des points, sans code brut', async () => {
    const el = (await create()).nativeElement as HTMLElement;
    const rows = Array.from(el.querySelectorAll('.ls-rows li')) as HTMLElement[];
    expect(text(rows[0])).toContain('75 points');
    expect(text(rows[0])).toContain('Portail Atlas');
    expect(text(rows[0])).toContain('Provenance 15 · Délai 20 · Échanges 10 · Bien 20');
    expect(text(rows[0])).toContain('Seuil atteint');
    expect(text(rows[1])).not.toContain('Seuil atteint');
    expect(rows[0].querySelector('a')!.getAttribute('href')).toBe('/pro/dossiers/1');
    expect(text(el)).not.toMatch(/PORTAIL|[Ii]ntelligence artificielle/);
  });

  it('enregistre le barème et le passage automatique, coupé au départ', async () => {
    const fixture = await create();
    const cmp = fixture.componentInstance;
    expect(cmp.auto).toBe(false);
    cmp.auto = true;
    cmp.values['sourceWeights-web'] = '30';
    cmp.save();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/lead-scoring/config/4');
    expect(req.request.body.autoQualificationEnabled).toBe(true);
    expect(req.request.body.sourceWeights).toMatchObject({ referral: 25, web: 30, email: 10 });
    expect(req.request.body.propertyMatchWeights.noProperty).toBe(0);
    req.flush({ ...CONFIG, autoQualificationEnabled: true });
    expect(cmp.auto).toBe(true);
  });

  it('crée le barème d’une agence qui n’a rien réglé', async () => {
    const fixture = await create('ADMIN', { ...CONFIG, id: undefined });
    fixture.componentInstance.save();
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/lead-scoring/config').flush(CONFIG);
  });

  it('refuse une valeur hors limites avant tout envoi', async () => {
    const fixture = await create();
    fixture.componentInstance.values['general-autoQualificationThreshold'] = '140';
    fixture.componentInstance.save();
    fixture.detectChanges();
    http.expectNone((r) => r.method === 'PUT');
    expect(text(fixture.nativeElement)).toContain('Un nombre entier de 0 à 100.');
  });

  it('montre le barème à un manager sans le laisser le changer', async () => {
    const el = (await create('MANAGER')).nativeElement as HTMLElement;
    expect(text(el)).toContain('L’administrateur de l’agence règle ce barème.');
    expect(text(el)).not.toContain('Recalculer');
    expect((Array.from(el.querySelectorAll('form input')) as HTMLInputElement[]).every((i) => i.disabled)).toBe(true);
  });
});
