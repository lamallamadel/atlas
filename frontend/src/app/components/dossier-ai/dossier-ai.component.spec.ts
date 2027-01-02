import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AiOverview, AiProposal, AiProposalsApiService } from '../../services/ai-proposals-api.service';
import { AuthService } from '../../services/auth.service';
import { DossierMatchingApiService } from '../../services/dossier-matching-api.service';
import { FollowUpOverview, FollowUpPlansApiService } from '../../services/follow-up-plans-api.service';
import { plan } from '../../testing/follow-up-plan.fixtures';
import { FollowUpPlanDismissService } from '../follow-up-plan/follow-up-plan-dismiss.service';
import { DossierAiComponent } from './dossier-ai.component';

const criteria: AiProposal = {
  id: 3, kind: 'CRITERIA', status: 'PROPOSED', reason: 'Critères lus dans les derniers messages du client', annonceId: null,
  createdAt: '2026-12-28T10:00:00', decidedBy: null, decidedAt: null,
  content: { suggestion: { cities: ['Tanger'], budgetMax: 900000 }, evidence: { cities: 'à Tanger' }, levels: { cities: 'VERIFIED', budgetMax: 'LIKELY' }, engine: 'regles', notesUsed: 0, messagesUsed: 2 },
};
const reminder: AiProposal = { ...criteria, id: 4, kind: 'FOLLOW_UP', reason: 'Sans nouvelles', content: {} };

describe('DossierAiComponent', () => {
  const api = { list: vi.fn(), decide: vi.fn() };
  const plans = { of: vi.fn() };
  const dismissal = { dismiss: vi.fn() };

  /** `followUp` absent : module « Suivi des leads » fermé pour l'agence, la lecture est refusée. */
  function create(o: AiOverview, admin = false, followUp?: FollowUpOverview) {
    plans.of.mockReset().mockReturnValue(followUp ? of(followUp) : throwError(() => ({ status: 403 })));
    dismissal.dismiss.mockReset().mockReturnValue(of('dismissed'));
    api.list.mockReset().mockReturnValue(of(o));
    api.decide.mockReset().mockImplementation((_d: number, id: number, accept: boolean) =>
      of({ ...o.proposals.find((p) => p.id === id)!, status: accept ? 'ACCEPTED' : 'DISMISSED' }));
    TestBed.configureTestingModule({
      imports: [DossierAiComponent],
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AiProposalsApiService, useValue: api },
        { provide: DossierMatchingApiService, useValue: { getCriteria: () => of(null), choose: vi.fn() } },
        { provide: AuthService, useValue: { hasRole: () => admin } },
        { provide: FollowUpPlansApiService, useValue: plans },
        { provide: FollowUpPlanDismissService, useValue: dismissal },
      ],
    });
    const fixture = TestBed.createComponent(DossierAiComponent);
    fixture.componentRef.setInput('dossierId', 12);
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, text: () => (fixture.nativeElement as HTMLElement).textContent ?? '' };
  }

  it('montre la valeur, sa solidité et la phrase du client', () => {
    const { text } = create({ enabled: true, proposals: [criteria], actions: [] });
    expect(text()).toContain('Tanger');
    expect(text()).toContain('Vérifié');
    expect(text()).toContain('Probable');
    expect(text()).toContain('à Tanger');
  });

  it('reprise : ouvre le formulaire, où seul le vérifié est rempli', () => {
    const { fixture, cmp, text } = create({ enabled: true, proposals: [criteria], actions: [] });
    cmp.decide(criteria, true);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(api.decide).toHaveBeenCalledWith(12, 3, true);
    expect(text()).toContain('Dans le formulaire');
    expect(text()).toContain('Reprise');
  });

  it('écartée : rien ne s’ouvre', () => {
    const { fixture, cmp, text } = create({ enabled: true, proposals: [reminder], actions: [] });
    cmp.decide(reminder, false);
    fixture.detectChanges();
    expect(cmp.composer()).toBeNull();
    expect(text()).toContain('Écartée');
  });

  it('IA coupée : le dit, avec le réglage pour l’administrateur', () => {
    const o = { enabled: false, proposals: [], actions: [] };
    expect(create(o).text()).toContain('Votre administrateur peut l’allumer');
    TestBed.resetTestingModule();
    expect(create(o, true).text()).toContain('Régler l’IA de l’agence');
  });
  describe('plan de suivi (SF-33, UC-AGT4)', () => {
    const none = { enabled: true, proposals: [], actions: [] };

    it('module fermé : pas de carte, et l’onglet garde son texte d’avant', () => {
      const { fixture, text } = create(none);
      expect(plans.of).toHaveBeenCalledWith(12);
      expect(fixture.nativeElement.querySelector('app-follow-up-plan-card')).toBeNull();
      expect(text()).toContain('une relance après 3 jours sans nouvelles');
    });

    it('montre le plan du dossier en tête de l’onglet', () => {
      const { fixture, text } = create(none, false, { enabled: true, plan: plan() });
      expect(fixture.nativeElement.querySelector('app-follow-up-plan-card')).not.toBeNull();
      expect(text()).toContain('Plan de suivi');
      expect(text()).toContain('Bonjour Salma, texte 1');
      expect(text()).toContain('un plan de suivi après 3 jours sans nouvelles');
    });

    it('dossier sans plan : pas de carte', () => {
      const { fixture } = create(none, false, { enabled: true, plan: null });
      expect(fixture.nativeElement.querySelector('app-follow-up-plan-card')).toBeNull();
    });

    it('plan écarté : l’onglet relit le plan du dossier', () => {
      const { fixture } = create(none, false, { enabled: true, plan: plan() });
      plans.of.mockReturnValue(of({ enabled: true, plan: plan({ status: 'DISMISSED', stopReason: 'MEMBER', stoppedByName: 'Nadia' }) }));
      const button = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].find((b) => b.textContent!.trim() === 'Écarter')!;
      button.click();
      fixture.detectChanges();
      expect(plans.of).toHaveBeenCalledTimes(2);
      expect((fixture.nativeElement as HTMLElement).textContent).toContain('Plan écarté par Nadia');
    });
  });
});
