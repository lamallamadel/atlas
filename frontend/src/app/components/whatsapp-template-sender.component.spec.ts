import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DsToastService } from '../design-system';
import { DossierWhatsAppApiService, WhatsAppTemplateOption } from '../services/dossier-whatsapp-api.service';
import { WhatsappTemplateSenderComponent } from './whatsapp-template-sender.component';

const OPTIONS: WhatsAppTemplateOption[] = [
  { name: 'client_follow_up', language: 'fr', text: 'Bonjour Salma, votre projet ?', blockers: [] },
  { name: 'client_follow_up', language: 'ar', text: 'مرحبا سلمى', blockers: ['Ce modèle n\'est pas encore approuvé par Meta.'] },
  { name: 'visit_feedback', language: 'fr', text: null, blockers: ['Aucune visite passée d\'un bien dans ce dossier.'] },
];

describe('WhatsappTemplateSenderComponent', () => {
  const api = { templates: vi.fn(), sendTemplate: vi.fn() };
  const toast = { success: vi.fn(), error: vi.fn() };

  function create() {
    const fixture = TestBed.createComponent(WhatsappTemplateSenderComponent);
    fixture.componentRef.setInput('dossierId', 7);
    fixture.componentRef.setInput('names', ['client_follow_up', 'visit_feedback']);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, c: fixture.componentInstance, el, button: () => el.querySelector('.ts-actions button') as HTMLButtonElement };
  }

  beforeEach(() => {
    vi.resetAllMocks();
    api.templates.mockReturnValue(of(OPTIONS));
    TestBed.configureTestingModule({
      imports: [WhatsappTemplateSenderComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: DossierWhatsAppApiService, useValue: api },
        { provide: DsToastService, useValue: toast },
      ],
    });
  });

  it('montre le texte complété et l’envoie', () => {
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

  it('sans visite passée : pas de texte, la raison est dite', () => {
    const { fixture, c, el } = create();
    c.name.set('visit_feedback');
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="wa-template-text"]')).toBeNull();
    expect(el.textContent).toContain('Aucune visite passée');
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
