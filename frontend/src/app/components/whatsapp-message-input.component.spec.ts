import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { WhatsAppWindow } from '../services/dossier-whatsapp-api.service';
import { provideHttpClient } from '@angular/common/http';
import { WhatsappMessageInputComponent } from './whatsapp-message-input.component';

describe('WhatsappMessageInputComponent', () => {
  function create(window: WhatsAppWindow, refused = false) {
    TestBed.configureTestingModule({ providers: [provideHttpClient()] });
    const fixture = TestBed.createComponent(WhatsappMessageInputComponent);
    fixture.componentRef.setInput('window', window);
    fixture.componentRef.setInput('refused', refused);
    fixture.detectChanges();
    return { fixture, c: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  it('fenêtre ouverte : on écrit, jusqu’à une heure dite', () => {
    const { fixture, c, el } = create({ state: 'OPEN', until: new Date(Date.now() + 60_000).toISOString() });
    expect(el.textContent).toContain('Réponse libre possible jusqu’à');
    const sent = vi.fn();
    c.sendMessage.subscribe(sent);
    c.text.set('  Bonjour ');
    fixture.detectChanges();
    c.onEnter(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(sent).toHaveBeenCalledWith('Bonjour');
  });

  it('fenêtre fermée : pas de zone de saisie, la raison et le choix d’un modèle', () => {
    const { c, el } = create({ state: 'TEMPLATE_ONLY', until: null });
    expect(el.querySelector('textarea')).toBeNull();
    expect(el.textContent).toContain('dans les dernières 24 h');
    const choose = vi.fn();
    c.chooseTemplate.subscribe(choose);
    el.querySelector('button')!.click();
    expect(choose).toHaveBeenCalled();
  });

  it('WhatsApp non relié, sans numéro ou refusé par le client : dit pourquoi', () => {
    expect(create({ state: 'NOT_LINKED', until: null }).el.textContent).toContain('pas encore relié');
    TestBed.resetTestingModule();
    const noPhone = create({ state: 'NO_PHONE', until: null }).el;
    expect(noPhone.querySelector('button')).toBeNull();
    TestBed.resetTestingModule();
    const refused = create({ state: 'OPEN', until: null }, true).el;
    expect(refused.textContent).toContain('a refusé');
    expect(refused.querySelector('textarea, button')).toBeNull();
  });
});
