import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AiOverview, AiProposal, AiProposalsApiService } from '../../services/ai-proposals-api.service';
import { AuthService } from '../../services/auth.service';
import { DossierMatchingApiService } from '../../services/dossier-matching-api.service';
import { DossierAiComponent } from './dossier-ai.component';

const criteria: AiProposal = {
  id: 3, kind: 'CRITERIA', status: 'PROPOSED', reason: 'Critères lus dans les derniers messages du client', annonceId: null,
  createdAt: '2026-12-28T10:00:00', decidedBy: null, decidedAt: null,
  content: { suggestion: { cities: ['Tanger'], budgetMax: 900000 }, evidence: { cities: 'à Tanger' }, levels: { cities: 'VERIFIED', budgetMax: 'LIKELY' }, engine: 'regles', notesUsed: 0, messagesUsed: 2 },
};
const reminder: AiProposal = { ...criteria, id: 4, kind: 'FOLLOW_UP', reason: 'Sans nouvelles', content: {} };

describe('DossierAiComponent', () => {
  const api = { list: vi.fn(), decide: vi.fn() };

  function create(o: AiOverview, admin = false) {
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
});
