import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DsToastService } from '../design-system';
import { AuthService } from '../services/auth.service';
import { DossierWhatsAppApiService, WhatsAppTemplateOption } from '../services/dossier-whatsapp-api.service';
import { WhatsappTemplateSenderComponent } from './whatsapp-template-sender.component';

const o = (p: Partial<WhatsAppTemplateOption>): WhatsAppTemplateOption => ({
  id: 1, name: 'client_follow_up', title: 'Relance d’un client', language: 'fr', category: 'MARKETING', status: 'APPROVED',
  text: 'Bonjour Salma, votre projet ?', blockers: [], ...p,
});
const OPTIONS = [
  o({}),
  o({ id: 2, language: 'ar', text: 'مرحبا سلمى', status: 'PENDING', blockers: ['Ce modèle n’est pas encore approuvé par Meta.'] }),
  o({ id: 3, name: 'papiers', title: 'Papiers à fournir', status: 'DRAFT', text: null, blockers: ['Aucun rendez-vous prévu.'] }),
];

describe('WhatsappTemplateSenderComponent', () => {
  const api = { templates: vi.fn(), sendTemplate: vi.fn() };
  const toast = { success: vi.fn(), error: vi.fn() };
  let role = 'AGENT';

  function create() {
    const fixture = TestBed.createComponent(WhatsappTemplateSenderComponent);
    fixture.componentRef.setInput('dossierId', 7);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, c: fixture.componentInstance, el, button: () => el.querySelector('.ts-actions button') as HTMLButtonElement };
  }

  beforeEach(() => {
    vi.resetAllMocks();
    role = 'AGENT';
    api.templates.mockReturnValue(of(OPTIONS));
    TestBed.configureTestingModule({
      imports: [WhatsappTemplateSenderComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
        { provide: DossierWhatsAppApiService, useValue: api },
        { provide: DsToastService, useValue: toast },
      ],
    });
  });

  it('range les modèles de l’agence : prêts d’abord, les autres avec leur raison', () => {
    const { el } = create();
    const groups = Array.from(el.querySelectorAll('fieldset.ts-group'));
    expect(groups.map((g) => g.querySelector('legend')!.textContent)).toEqual(['Prêts à envoyer', 'Pas encore disponibles']);
    expect(groups[0].textContent).toContain('Relance d’un client');
    expect(groups[1].textContent).toContain('Papiers à fournir');
    expect(groups[1].textContent).toContain('Aucun rendez-vous prévu.');
  });

  it('montre le texte complété du premier modèle prêt et l’envoie', () => {
    const { c, el, button } = create();
    expect(el.querySelector('[data-testid="wa-template-text"]')!.textContent).toContain('Bonjour Salma');
    const sent = vi.fn();
    c.sent.subscribe(sent);
    api.sendTemplate.mockReturnValue(of({ outboundMessageId: 1, messageId: 2, status: 'QUEUED' }));
    button().click();
    expect(api.sendTemplate).toHaveBeenCalledWith(7, 'client_follow_up', 'fr', null);
    expect(sent).toHaveBeenCalled();
  });

  it('en arabe : texte de droite à gauche, raison du blocage et envoi impossible', () => {
    const { fixture, c, el, button } = create();
    c.language.set('ar');
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="wa-template-text"]')!.getAttribute('dir')).toBe('rtl');
    expect(el.querySelector('[data-testid="wa-template-blockers"]')!.textContent).toContain('approuvé par Meta');
    expect(button().disabled).toBe(true);
    c.send();
    expect(api.sendTemplate).not.toHaveBeenCalled();
  });

  it('donnée manquante : pas de texte, la raison est dite', () => {
    const { fixture, c, el } = create();
    c.pick(c.choices()[1]);
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="wa-template-text"]')).toBeNull();
    expect(el.querySelector('[data-testid="wa-template-blockers"]')!.textContent).toContain('Aucun rendez-vous prévu');
  });

  it('sans modèle, dit à l’agent à qui le demander et mène le manager à la page', () => {
    api.templates.mockReturnValue(of([]));
    expect(create().el.textContent).toContain('L’administrateur ou un manager les écrit');
    role = 'MANAGER';
    expect(create().el.querySelector('a')!.getAttribute('href')).toBe('/pro/parametres/modeles-whatsapp');
  });

  it('dit le refus du serveur, et propose de relire en cas de panne', () => {
    const { c } = create();
    api.sendTemplate.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 409, error: { detail: 'Déjà envoyé' } })));
    c.send();
    expect(toast.error).toHaveBeenCalledWith('Déjà envoyé');
    api.templates.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    expect(create().el.textContent).toContain('Réessayer');
  });
});
