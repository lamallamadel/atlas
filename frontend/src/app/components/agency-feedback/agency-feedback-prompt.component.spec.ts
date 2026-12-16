import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';

import { AgencyFeedbackPromptComponent } from './agency-feedback-prompt.component';
import { AgencyFeedbackApiService, AgencyFeedbackPrompt } from '../../services/agency-feedback-api.service';
import { clearSupport, startSupport } from '../../services/support-access';
import { AuthService } from '../../services/auth.service';

const CONSENT = 'J’accepte la publication.';
const text = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

describe('AgencyFeedbackPromptComponent', () => {
  let fixture: ComponentFixture<AgencyFeedbackPromptComponent>;
  let api: { prompt: ReturnType<typeof vi.fn>; submit: ReturnType<typeof vi.fn>; dismiss: ReturnType<typeof vi.fn> };
  let roles: string[];

  async function render(prompt: AgencyFeedbackPrompt) {
    api = {
      prompt: vi.fn(() => of(prompt)),
      submit: vi.fn(() => of({ status: 'ANSWERED', rating: 4, comment: null, publicationConsent: false, answeredAt: '' })),
      dismiss: vi.fn(() => of({ due: false, consentText: CONSENT, review: null })),
    };
    await TestBed.configureTestingModule({
      imports: [AgencyFeedbackPromptComponent],
      providers: [
        { provide: AgencyFeedbackApiService, useValue: api },
        { provide: AuthService, useValue: { hasRole: (r: string) => roles.includes(r) } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(AgencyFeedbackPromptComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(() => { roles = ['ADMIN']; });

  it('asks the admin once 30 days have passed, with the consent box unticked', async () => {
    const el = await render({ due: true, consentText: CONSENT, review: null });
    expect(text(el.querySelector('.afb__title'))).toBe('Votre avis sur Atlas Immobilier');
    expect(el.querySelectorAll('.afb__stars input[type="radio"]').length).toBe(5);
    const consent = el.querySelector('.afb__consent input') as HTMLInputElement;
    expect(consent.checked).toBe(false);
    expect(text(el.querySelector('.afb__consent'))).toBe(CONSENT);
  });

  it('shows nothing when not due, and never asks a non-admin', async () => {
    expect((await render({ due: false, consentText: CONSENT, review: null })).querySelector('.afb')).toBeNull();
    TestBed.resetTestingModule();
    roles = ['MANAGER'];
    const el = await render({ due: true, consentText: CONSENT, review: null });
    expect(api.prompt).not.toHaveBeenCalled();
    expect(el.querySelector('.afb')).toBeNull();
  });

  it('ne demande rien à l’équipe Atlas entrée par un accès support', async () => {
    startSupport({ orgId: 'AG-A', agencyName: 'A', openedAt: '', expiresAt: '', remainingSeconds: 60 });
    await render({ due: true, consentText: CONSENT, review: null });
    expect(api.prompt).not.toHaveBeenCalled();
    clearSupport();
  });

  it('needs a rating before sending', async () => {
    const el = await render({ due: true, consentText: CONSENT, review: null });
    fixture.componentInstance.send();
    fixture.detectChanges();
    expect(api.submit).not.toHaveBeenCalled();
    expect(text(el.querySelector('.afb__error'))).toBe('Choisissez une note de 1 à 5 étoiles.');
  });

  it('sends the rating, the trimmed comment and the consent as chosen, then thanks', async () => {
    const el = await render({ due: true, consentText: CONSENT, review: null });
    const c = fixture.componentInstance;
    c.rating = 4;
    c.comment = '  Bien  ';
    c.send();
    fixture.detectChanges();
    expect(api.submit).toHaveBeenCalledWith(4, 'Bien', false);
    expect(text(el.querySelector('.afb--thanks'))).toBe('Merci pour votre avis.');
  });

  it('keeps the form and says so when sending fails', async () => {
    const el = await render({ due: true, consentText: CONSENT, review: null });
    api.submit.mockReturnValue(throwError(() => new Error('x')));
    const c = fixture.componentInstance;
    c.rating = 5;
    c.consent = true;
    c.send();
    fixture.detectChanges();
    expect(api.submit).toHaveBeenCalledWith(5, null, true);
    expect(el.querySelector('.afb__title')).not.toBeNull();
    expect(text(el.querySelector('.afb__error'))).toContain('n’a pas pu être envoyé');
  });

  it('« Plus tard » postpones and hides the card', async () => {
    const el = await render({ due: true, consentText: CONSENT, review: null });
    fixture.componentInstance.later();
    fixture.detectChanges();
    expect(api.dismiss).toHaveBeenCalled();
    expect(el.querySelector('.afb')).toBeNull();
  });
});
