import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { DsDialogService, DsToastService } from '../../design-system';
import { FollowUpPlansApiService } from '../../services/follow-up-plans-api.service';
import { plan } from '../../testing/follow-up-plan.fixtures';
import { DismissOutcome, FollowUpPlanDismissService } from './follow-up-plan-dismiss.service';

describe('FollowUpPlanDismissService', () => {
  const api = { dismiss: vi.fn() };
  const dialog = { open: vi.fn() };
  const toast = { success: vi.fn(), error: vi.fn() };
  let service: FollowUpPlanDismissService;

  function run(answer: boolean | undefined): DismissOutcome | undefined {
    dialog.open.mockReturnValue({ closed: of(answer) });
    let outcome: DismissOutcome | undefined;
    service.dismiss(plan()).subscribe((o) => (outcome = o));
    return outcome;
  }

  beforeEach(() => {
    [api.dismiss, dialog.open, toast.success, toast.error].forEach((f) => f.mockReset());
    api.dismiss.mockReturnValue(of(undefined));
    TestBed.configureTestingModule({
      providers: [
        { provide: FollowUpPlansApiService, useValue: api },
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toast },
      ],
    });
    service = TestBed.inject(FollowUpPlanDismissService);
  });

  it('demande confirmation, avec ce que la décision entraîne', () => {
    run(true);
    const data = dialog.open.mock.calls[0][1].data;
    expect(data.title).toBe('Écarter ce plan de suivi\u00a0?');
    expect(data.message).toContain('Rien ne partira.');
    expect(data.message).toContain('tant que le client n’a pas reçu de nouveau message de votre part');
    expect(data.confirmLabel).toBe('Écarter le plan');
    expect(data.cancelLabel).toBe('Garder le plan');
  });

  it('confirmé : écarte le plan et le dit', () => {
    expect(run(true)).toBe('dismissed');
    expect(api.dismiss).toHaveBeenCalledWith(7);
    expect(toast.success).toHaveBeenCalledWith('Plan écarté. Rien n’est parti.');
  });

  it('renoncé ou fermé : rien n’est appelé', () => {
    expect(run(false)).toBe('kept');
    expect(run(undefined)).toBe('kept');
    expect(api.dismiss).not.toHaveBeenCalled();
    expect(toast.success).not.toHaveBeenCalled();
  });

  it('refusé par le serveur : dit pourquoi, sans annoncer un plan écarté', () => {
    api.dismiss.mockReturnValue(throwError(() => ({ status: 409 })));
    expect(run(true)).toBe('refused');
    expect(toast.error).toHaveBeenCalledWith('Ce plan n’attend plus de décision. La page est rechargée.');
    api.dismiss.mockReturnValue(throwError(() => ({ status: 402 })));
    run(true);
    expect(toast.error).toHaveBeenLastCalledWith('Votre abonnement est en lecture seule : le plan n’a pas été écarté.');
    api.dismiss.mockReturnValue(throwError(() => ({ status: 500 })));
    run(true);
    expect(toast.error).toHaveBeenLastCalledWith('Le plan n’a pas pu être écarté. Réessayez dans un instant.');
    expect(toast.success).not.toHaveBeenCalled();
  });
});
