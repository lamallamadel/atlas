import { AuthService } from '../services/auth.service';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { Component } from '@angular/core';
import { AssistantPanelComponent } from './assistant-panel.component';
import { AssistantApiService, AssistantReply } from '../services/assistant-api.service';
import { AssistantService } from '../services/assistant.service';

@Component({ template: '' })
class BlankComponent {}

const reply: AssistantReply = {
  conversation: { id: 5, title: 'Mes relances', updatedAt: '2026-12-22T10:00:00' },
  question: { id: 1, role: 'USER', content: 'Mes relances ?', consulted: [], createdAt: '' },
  answer: { id: 2, role: 'ASSISTANT', content: 'Relancez [Ahmed Alami](/pro/dossiers/12).', consulted: ['vos dossiers'], createdAt: '' },
};

describe('AssistantPanelComponent', () => {
  let fixture: ComponentFixture<AssistantPanelComponent>;
  let api: { ask: ReturnType<typeof vi.fn>; mentionCandidates: ReturnType<typeof vi.fn>; list: ReturnType<typeof vi.fn>; get: ReturnType<typeof vi.fn>; rename: ReturnType<typeof vi.fn>; remove: ReturnType<typeof vi.fn>; suggest: ReturnType<typeof vi.fn> };
  let service: AssistantService;
  const el = () => fixture.nativeElement as HTMLElement;

  beforeEach(async () => {
    api = {
      ask: vi.fn().mockReturnValue(of(reply)),
      mentionCandidates: vi.fn().mockReturnValue(of([{ type: 'dossier', id: 12, label: 'Ahmed Alami' }])),
      list: vi.fn().mockReturnValue(of([reply.conversation])),
      get: vi.fn().mockReturnValue(of({ id: 5, title: 'Mes relances', messages: [reply.question, reply.answer] })),
      rename: vi.fn().mockReturnValue(of(reply.conversation)),
      remove: vi.fn().mockReturnValue(of(undefined)),
      suggest: vi.fn().mockReturnValue(of('ossier de ')),
    };
    await TestBed.configureTestingModule({
      imports: [AssistantPanelComponent],
      providers: [
        provideRouter([{ path: 'pro/dossiers/:id', component: BlankComponent }, { path: '**', component: BlankComponent }]),
        { provide: AssistantApiService, useValue: api },
        { provide: AuthService, useValue: { hasRole: (r: string) => r === 'ADMIN' } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(AssistantPanelComponent);
    service = TestBed.inject(AssistantService);
    fixture.detectChanges();
  });

  it('ne pose rien par-dessus la page tant que le panneau est fermé', () => {
    expect(el().querySelector('button')).toBeNull();
    service.openPanel();
    fixture.detectChanges();
    expect(el().querySelector('[role="dialog"]')).not.toBeNull();
  });

  it('Alt+A ouvre et ferme le panneau', () => {
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'a', altKey: true }));
    expect(service.open()).toBe(true);
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'a', altKey: true }));
    expect(service.open()).toBe(false);
  });

  it('envoie la question et affiche la réponse, ses liens et ce qui a été consulté', () => {
    service.openPanel();
    fixture.detectChanges();
    fixture.componentInstance.ask('Mes relances ?');
    fixture.detectChanges();
    expect(api.ask).toHaveBeenCalledWith('Mes relances ?', null, null, [], []);
    expect(el().querySelector('.msg-text a')?.getAttribute('href')).toBe('/pro/dossiers/12');
    expect(el().querySelector('.msg-consulted')?.textContent).toContain('vos dossiers');
    fixture.componentInstance.ask('Et demain ?');
    expect(api.ask).toHaveBeenLastCalledWith('Et demain ?', 5, null, [], []);
  });

  it('envoie la page de dossier ouverte comme contexte, sauf si on retire la pastille', async () => {
    await TestBed.inject(Router).navigateByUrl('/pro/dossiers/12');
    service.openPanel();
    fixture.detectChanges();
    expect(el().querySelector('.assistant-chip')?.textContent).toContain('Dossier n° 12');
    fixture.componentInstance.ask('Résume ce dossier');
    expect(api.ask).toHaveBeenLastCalledWith('Résume ce dossier', null, { type: 'dossier', id: 12 }, [], []);
    fixture.componentInstance.pageDismissed.set(true);
    fixture.componentInstance.ask('Et ensuite ?');
    expect(api.ask).toHaveBeenLastCalledWith('Et ensuite ?', 5, null, [], []);
  });

  it('dit que l’assistant ne répond pas et garde la question quand le service est coupé', () => {
    api.ask.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 503, error: { code: 'ASSISTANT_UNAVAILABLE' } })));
    service.openPanel();
    fixture.detectChanges();
    fixture.componentInstance.ask('Mes relances ?');
    fixture.detectChanges();
    expect(el().querySelector('[role="alert"]')?.textContent).toContain('ne répond pas');
    expect(fixture.componentInstance.text).toBe('Mes relances ?');
    expect(el().querySelectorAll('.msg').length).toBe(0);
  });

  it('IA coupée : le dit, avec le réglage pour l’administrateur', () => {
    api.ask.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 403, error: { detail: 'AI_DISABLED' } })));
    service.openPanel();
    fixture.detectChanges();
    fixture.componentInstance.ask('Mes relances ?');
    fixture.detectChanges();
    const alert = el().querySelector('[role="alert"]')!;
    expect(alert.textContent).toContain('L’IA est coupée pour votre agence');
    expect(alert.querySelector('a')?.getAttribute('href')).toBe('/pro/parametres/mcp?onglet=ia');
  });

  it('reprend une conversation depuis l’historique', () => {
    service.openPanel();
    fixture.detectChanges();
    fixture.componentInstance.toggleHistory();
    fixture.detectChanges();
    el().querySelector<HTMLButtonElement>('.history-open')!.click();
    fixture.detectChanges();
    expect(api.get).toHaveBeenCalledWith(5);
    expect(el().querySelectorAll('.msg').length).toBe(2);
  });

  it('reprend la question envoyée par la palette de commandes', () => {
    service.openPanel('Dossiers chauds');
    fixture.detectChanges();
    expect(fixture.componentInstance.text).toBe('Dossiers chauds');
  });

  it('montre les cartes d’action de la réponse et les remplace une fois traitées', () => {
    const card = { id: 9, kind: 'TACHE' as const, summary: 'Créer une tâche', text: 'Rappeler Ahmed', status: 'PROPOSEE' as const, outcome: null, link: null, editable: true };
    api.ask.mockReturnValue(of({ ...reply, answer: { ...reply.answer, actions: [card] } }));
    service.openPanel();
    fixture.detectChanges();
    fixture.componentInstance.ask('Tâche');
    fixture.detectChanges();
    expect(el().querySelector('app-assistant-action-card')?.textContent).toContain('Créer une tâche');
    fixture.componentInstance.updateCard({ ...card, status: 'FAITE', outcome: 'Tâche créée.', editable: false });
    fixture.detectChanges();
    expect(el().querySelector('app-assistant-action-card')?.textContent).toContain('Tâche créée.');
  });

  it('@ propose des dossiers, le choix devient une pastille envoyée avec la question', async () => {
    vi.useFakeTimers();
    service.openPanel();
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.text = 'Relance @Ahm';
    c.onTextChange();
    vi.advanceTimersByTime(250);
    fixture.detectChanges();
    expect(el().querySelector('[role="option"]')?.textContent).toContain('Ahmed Alami');
    c.onKeydown(new KeyboardEvent('keydown', { key: 'Enter' }));
    vi.useRealTimers();
    fixture.detectChanges();
    expect(c.text).toBe('Relance @Ahmed Alami ');
    expect(el().querySelector('.assistant-chip')?.textContent).toContain('@Ahmed Alami');
    c.ask(c.text);
    expect(api.ask).toHaveBeenLastCalledWith('Relance @Ahmed Alami', null, null, [{ type: 'dossier', id: 12, label: 'Ahmed Alami' }], []);
  });

  it('montre la suite proposée en gris, Tab l’ajoute, Échap l’efface', () => {
    vi.useFakeTimers();
    service.openPanel();
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.text = 'Résume le d';
    c.onTextChange();
    vi.advanceTimersByTime(400);
    fixture.detectChanges();
    expect(api.suggest).toHaveBeenCalledWith('Résume le d', null);
    expect(el().querySelector('.ghost-rest')?.textContent).toBe('ossier de ');
    expect(el().querySelector('#assistant-text')?.getAttribute('aria-describedby')).toBe('assistant-suggestion');

    const tab = new KeyboardEvent('keydown', { key: 'Tab', cancelable: true });
    c.onKeydown(tab);
    expect(tab.defaultPrevented).toBe(true);
    expect(c.text).toBe('Résume le dossier de ');

    vi.advanceTimersByTime(400);
    fixture.detectChanges();
    c.onKeydown(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
    fixture.detectChanges();
    expect(el().querySelector('.ghost')).toBeNull();
    expect(service.open()).toBe(true);
    // Sans suggestion, Tab garde son rôle : passer au bouton suivant.
    const plainTab = new KeyboardEvent('keydown', { key: 'Tab', cancelable: true });
    c.onKeydown(plainTab);
    expect(plainTab.defaultPrevented).toBe(false);
    vi.useRealTimers();
  });

  it('joint un PDF : il part avec la question, son nom reste affiché, un refus le rend', async () => {
    service.openPanel();
    fixture.detectChanges();
    const c = fixture.componentInstance;
    await c.addFiles([new File(['%PDF-1.7'], 'mandat.pdf', { type: 'application/pdf' })]);
    fixture.detectChanges();
    expect(el().querySelector('[aria-label="Fichiers joints à la question"]')?.textContent).toContain('mandat.pdf');

    api.ask.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 422, error: { detail: 'ATTACHMENT_UNSUPPORTED' } })));
    c.ask('');
    fixture.detectChanges();
    expect(api.ask).toHaveBeenLastCalledWith('Résume ce fichier.', null, null, [], [expect.objectContaining({ name: 'mandat.pdf', data: btoa('%PDF-1.7') })]);
    expect(el().querySelector('[role="alert"]')?.textContent).toContain('ne lit pas encore ce fichier');
    expect(c.files().length).toBe(1);

    api.ask.mockReturnValueOnce(of({
      ...reply,
      question: { ...reply.question, content: 'Résume ce fichier.', attachments: [{ name: 'mandat.pdf', kind: 'PDF', size: 8 }] },
    }));
    c.ask('');
    fixture.detectChanges();
    expect(c.files().length).toBe(0);
    expect(el().querySelector('.msg--user [aria-label="Pièces jointes"]')?.textContent).toContain('mandat.pdf');
  });

  it('refuse un quatrième fichier', async () => {
    service.openPanel();
    fixture.detectChanges();
    const c = fixture.componentInstance;
    const f = (n: string) => new File(['%PDF-1.7'], n, { type: 'application/pdf' });
    await c.addFiles([f('1.pdf'), f('2.pdf'), f('3.pdf')]);
    await c.addFiles([f('4.pdf')]);
    fixture.detectChanges();
    expect(c.files().length).toBe(3);
    expect(el().querySelector('[role="alert"]')?.textContent).toContain('Trois fichiers au plus');
  });
});
