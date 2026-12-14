import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';

import { TrialChecklistComponent } from './trial-checklist.component';
import { TrialChecklist, TrialChecklistApiService } from '../../services/trial-checklist-api.service';
import { AuthService } from '../../services/auth.service';

function checklist(over: Partial<TrialChecklist> = {}): TrialChecklist {
  return {
    subscriptionState: 'TRIAL',
    trialEndsAt: new Date(Date.now() + 5.5 * 24 * 3600 * 1000).toISOString(),
    steps: [
      { key: 'leads', done: true },
      { key: 'whatsapp', done: false },
      { key: 'team', done: false },
      { key: 'listings', done: false },
    ],
    doneCount: 1,
    totalCount: 4,
    ...over,
  };
}

const text = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

describe('TrialChecklistComponent', () => {
  let fixture: ComponentFixture<TrialChecklistComponent>;
  let roles: string[];

  async function render(data: TrialChecklist | 'error', variant: 'card' | 'page' = 'card') {
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [TrialChecklistComponent],
      providers: [
        provideRouter([]),
        { provide: TrialChecklistApiService, useValue: { get: () => (data === 'error' ? throwError(() => new Error('x')) : of(data)) } },
        { provide: AuthService, useValue: { hasRole: (r: string) => roles.includes(r) } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(TrialChecklistComponent);
    fixture.componentRef.setInput('variant', variant);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(() => { roles = ['ADMIN']; });

  it('montre les quatre étapes, la progression et les jours d’essai restants', async () => {
    const el = await render(checklist());
    expect(text(el.querySelector('.tcl__lead'))).toBe('1 étape sur 4 faite. Il vous reste 6 jours d’essai.');
    expect(el.querySelectorAll('.tcl__step').length).toBe(4);
    expect(el.querySelector('[data-step="leads"]')!.classList).toContain('tcl__step--done');
    // Une étape faite n'a plus de lien d'action.
    expect(el.querySelector('[data-step="leads"] .tcl__action')).toBeNull();
    const leadsLink = el.querySelector('[data-step="whatsapp"] .tcl__action') as HTMLAnchorElement;
    expect(leadsLink.getAttribute('href')).toBe('/pro/parametres/integrations/whatsapp');
    expect(el.querySelector('.tcl__more')!.getAttribute('href')).toBe('/pro/bienvenue');
  });

  it('envoie l’import de leads vers les dossiers avec la fenêtre d’import', async () => {
    const el = await render(checklist({ steps: [{ key: 'leads', done: false }], doneCount: 0, totalCount: 1 }));
    expect(el.querySelector('[data-step="leads"] .tcl__action')!.getAttribute('href')).toBe('/pro/dossiers?import=1');
  });

  it('dit à un agent qui fait les étapes réservées', async () => {
    roles = ['PRO'];
    const el = await render(checklist());
    expect(el.querySelector('[data-step="whatsapp"] .tcl__action')).toBeNull();
    expect(text(el.querySelector('[data-step="whatsapp"] .tcl__other'))).toBe('L’administrateur de l’agence connecte le numéro.');
    expect(text(el.querySelector('[data-step="team"] .tcl__other'))).toBe('L’administrateur ou un manager envoie les invitations.');
    expect(el.querySelector('[data-step="listings"] .tcl__action')!.getAttribute('href')).toBe('/pro/annonces');
  });

  it('laisse un manager inviter mais pas connecter WhatsApp', async () => {
    roles = ['MANAGER'];
    const el = await render(checklist());
    expect(el.querySelector('[data-step="team"] .tcl__action')!.getAttribute('href')).toBe('/pro/parametres/equipe');
    expect(el.querySelector('[data-step="whatsapp"] .tcl__action')).toBeNull();
  });

  it('se cache sur l’accueil hors essai, quand tout est fait ou en cas d’erreur', async () => {
    expect((await render(checklist({ subscriptionState: 'ACTIVE', trialEndsAt: null }))).querySelector('.tcl')).toBeNull();
    expect((await render(checklist({ doneCount: 4 }))).querySelector('.tcl')).toBeNull();
    expect((await render('error')).querySelector('.tcl')).toBeNull();
  });

  it('reste visible sur la page de bienvenue, sans lien vers elle-même', async () => {
    const el = await render(checklist({ subscriptionState: 'ACTIVE', trialEndsAt: null, doneCount: 4 }), 'page');
    expect(el.querySelector('.tcl')).not.toBeNull();
    expect(el.querySelector('.tcl__more')).toBeNull();
    expect(text(el.querySelector('.tcl__lead'))).toBe('4 étapes sur 4 faites.');
  });
});
