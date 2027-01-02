import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import type { FollowUpPlan } from '../../services/follow-up-plans-api.service';
import { plan } from '../../testing/follow-up-plan.fixtures';
import { FollowUpPlanCardComponent } from './follow-up-plan-card.component';
import { FollowUpPlanDismissService } from './follow-up-plan-dismiss.service';

describe('FollowUpPlanCardComponent', () => {
  const dismissal = { dismiss: vi.fn() };
  it('réserve la validation au manager sans empêcher la préparation du texte', () => {
    const {text} = create(plan({canManage: true, canEdit: true, canValidate: false}));
    expect(text()).toContain('Validation réservée');
    expect(text()).not.toContain('Valider le plan');
    expect(text()).toContain('Modifier');
  });
  it('masque les actions sur le plan actif d’un autre membre', () => {
    const {text} = create(plan({status: 'ACTIVE', canManage: false, canEdit: false}));
    expect(text()).not.toContain('Arrêter le plan');
    expect(text()).not.toContain('Modifier');
  });

  function create(p: FollowUpPlan, enabled = true) {
    dismissal.dismiss.mockReset().mockReturnValue(of('dismissed'));
    TestBed.configureTestingModule({
      imports: [FollowUpPlanCardComponent],
      providers: [provideHttpClient(), provideRouter([]), { provide: FollowUpPlanDismissService, useValue: dismissal }],
    });
    const fixture = TestBed.createComponent(FollowUpPlanCardComponent);
    fixture.componentRef.setInput('plan', p);
    fixture.componentRef.setInput('enabled', enabled);
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const button = () => [...el.querySelectorAll('button')].find((b) => b.textContent!.trim() === 'Écarter');
    return { fixture, el, changed, button, text: () => (el.textContent ?? '').replace(/\s+/g, ' ') };
  }

  it('plan proposé : chaque étape dit son jour, son canal, son accord, son modèle et son texte', () => {
    const { el, text } = create(plan());
    expect(text()).toContain('Plan de suivi');
    expect(text()).toContain('Proposé');
    expect(text()).toContain('Salma Berrada n’a pas répondu depuis le lundi 28 décembre.');
    expect(text()).toContain('Langue des messages : français.');
    const steps = [...el.querySelectorAll('.fp__step')].map((s) => (s.textContent ?? '').replace(/\s+/g, ' '));
    expect(steps).toHaveLength(4);
    expect(steps[0]).toContain('J+1');
    expect(steps[0]).toContain('Prévue');
    expect(steps[0]).toContain('WhatsApp');
    expect(steps[0]).toContain('Accord : suivi de la demande');
    expect(steps[0]).toContain('Modèle lead_follow_up_1');
    expect(steps[0]).toContain('Bonjour Salma, texte 1');
    expect(steps[2]).toContain('Accord : prospection');
    expect(steps[2]).toContain('Propose d’autres biens');
    expect(steps[3]).toContain('E-mail');
    expect(text()).toContain('Rien ne part avant la validation du plan entier.');
    expect(el.querySelector('ds-stage-stepper [role="list"]')?.getAttribute('aria-label')).toBe('Étapes du plan');
  });

  it('écarter : passe par la confirmation, puis demande à la page de relire', () => {
    const { button, changed } = create(plan());
    button()!.click();
    expect(dismissal.dismiss).toHaveBeenCalledWith(expect.objectContaining({ id: 7 }));
    expect(changed).toHaveBeenCalledTimes(1);
  });

  it('renoncer ne relit rien', () => {
    const { fixture, changed } = create(plan());
    dismissal.dismiss.mockReturnValue(of('kept'));
    fixture.componentInstance.dismiss();
    expect(changed).not.toHaveBeenCalled();
  });

  it('agent IA éteint : le plan reste lisible, sans action (CA-AGT-062)', () => {
    const { button, text } = create(plan(), false);
    expect(text()).toContain('Suivi des leads est éteint pour votre agence.');
    expect(text()).toContain('Ce plan reste lisible ; plus aucune étape ne part.');
    expect(text()).toContain('Bonjour Salma, texte 1');
    expect(button()).toBeUndefined();
  });

  it('plan écarté : dit par qui, et que rien n’est parti', () => {
    const dismissed = plan({ status: 'DISMISSED', stopReason: 'MEMBER', stoppedByName: 'Nadia Tazi', stoppedAt: '2027-01-02T09:30:00' });
    const { button, text } = create(dismissed);
    expect(text()).toContain('Écarté');
    expect(text()).toContain('Plan écarté par Nadia Tazi le 2 janvier à 09:30. Rien n’est parti.');
    expect(text()).not.toContain('Rien ne part avant la validation');
    expect(button()).toBeUndefined();
    TestBed.resetTestingModule();
    expect(create(plan({ status: 'DISMISSED', stopReason: 'CASE_CLOSED' })).text()).toContain('Plan écarté : le dossier est clos. Rien n’est parti.');
  });

  it('texte arabe : écrit de droite à gauche', () => {
    const { el } = create(plan({ language: 'ar' }));
    const p = el.querySelector('.fp__text')!;
    expect(p.getAttribute('dir')).toBe('rtl');
    expect(p.getAttribute('lang')).toBe('ar');
  });
});
