import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { AssistantActionCardComponent } from './assistant-action-card.component';
import { AssistantAction, AssistantApiService } from '../services/assistant-api.service';

const proposed: AssistantAction = {
  id: 7, kind: 'WHATSAPP', summary: 'Envoyer un WhatsApp à Ahmed Alami', text: 'Bonjour Ahmed',
  status: 'PROPOSEE', outcome: null, link: '/pro/dossiers/12', editable: true,
};

describe('AssistantActionCardComponent', () => {
  let fixture: ComponentFixture<AssistantActionCardComponent>;
  let api: { confirm: ReturnType<typeof vi.fn>; cancel: ReturnType<typeof vi.fn> };
  const el = () => fixture.nativeElement as HTMLElement;
  const button = (name: string) =>
    [...el().querySelectorAll('button')].find((b) => b.textContent?.trim() === name) as HTMLButtonElement;

  function render(action: AssistantAction): void {
    fixture = TestBed.createComponent(AssistantActionCardComponent);
    fixture.componentRef.setInput('action', action);
    fixture.detectChanges();
  }

  beforeEach(async () => {
    api = {
      confirm: vi.fn().mockReturnValue(of({ ...proposed, status: 'FAITE', outcome: 'Message WhatsApp envoyé.', editable: false })),
      cancel: vi.fn().mockReturnValue(of({ ...proposed, status: 'ANNULEE', editable: false })),
    };
    await TestBed.configureTestingModule({
      imports: [AssistantActionCardComponent],
      providers: [provideRouter([]), { provide: AssistantApiService, useValue: api }],
    }).compileComponents();
  });

  it('montre ce qui sera fait, le texte modifiable, et rien n’est envoyé sans clic', () => {
    render(proposed);
    expect(el().textContent).toContain('Envoyer un WhatsApp à Ahmed Alami');
    expect(el().querySelector('textarea')).not.toBeNull();
    expect(el().textContent).toContain('Rien n’est fait avant votre confirmation.');
    expect(api.confirm).not.toHaveBeenCalled();
  });

  it('envoie le texte corrigé à la confirmation et annonce le résultat', () => {
    render(proposed);
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    fixture.componentInstance.text = 'Bonjour M. Alami';
    fixture.componentInstance.confirm();
    expect(api.confirm).toHaveBeenCalledWith(7, 'Bonjour M. Alami');
    expect(changed).toHaveBeenCalledWith(expect.objectContaining({ status: 'FAITE' }));
  });

  it('n’envoie pas de texte quand rien n’a été corrigé', () => {
    render(proposed);
    fixture.componentInstance.confirm();
    expect(api.confirm).toHaveBeenCalledWith(7, null);
  });

  it('dit pourquoi une agence en lecture seule ne peut pas confirmer', () => {
    api.confirm.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 402 })));
    render(proposed);
    fixture.componentInstance.confirm();
    fixture.detectChanges();
    expect(el().querySelector('[role="alert"]')?.textContent).toContain('lecture seule');
  });

  it('garde la carte ouverte avec la raison d’un refus', () => {
    render({ ...proposed, outcome: 'Le client ne vous a pas écrit depuis plus de 24 h.' });
    expect(el().querySelector('[role="alert"]')?.textContent).toContain('24 h');
    expect(button('Confirmer')).toBeTruthy();
  });

  it('une carte faite montre le résultat et un lien, sans boutons', () => {
    render({ ...proposed, status: 'FAITE', outcome: 'Rendez-vous planifié.', editable: false, link: '/pro/dossiers/12?onglet=rendezvous' });
    expect(el().querySelector('[role="status"]')?.textContent).toContain('Rendez-vous planifié.');
    expect(el().querySelector('a')?.getAttribute('href')).toBe('/pro/dossiers/12?onglet=rendezvous');
    expect(button('Confirmer')).toBeUndefined();
  });

  it('annuler ne fait rien d’autre', () => {
    render(proposed);
    fixture.componentInstance.cancel();
    expect(api.cancel).toHaveBeenCalledWith(7);
    expect(api.confirm).not.toHaveBeenCalled();
  });
});
