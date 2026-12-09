import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CompromisClausesComponent } from './compromis-clauses.component';
import { DossierClosingComponent } from './dossier-closing.component';
import { Closing, CompromisDraft, draftParts, dueLabel } from '../../services/closing-api.service';

const EMPTY: Closing = { dossierId: 5, compromiseSigned: true, pending: 0, overdue: 0, conditions: [] };

const LIST: Closing = {
  dossierId: 5,
  compromiseSigned: true,
  pending: 2,
  overdue: 1,
  conditions: [
    { id: 1, code: 'LOAN', label: 'Obtention du prêt immobilier par l’acquéreur', party: 'BUYER', dueDate: '2026-11-30', daysLeft: -2,
      overdue: true, status: 'PENDING', remindClient: true, lastReminderAt: null, reminderCount: 0, reminderIssue: 'NO_CONSENT', note: null, taskId: 10 },
    { id: 2, code: 'LAND_TITLE', label: 'Certificat de propriété récent', party: 'SELLER', dueDate: '2026-12-20', daysLeft: 18,
      overdue: false, status: 'PENDING', remindClient: true, lastReminderAt: '2026-12-01T09:30:00', reminderCount: 1, reminderIssue: null, note: null, taskId: 11 },
    { id: 3, code: 'DEED', label: 'Signature de l’acte définitif', party: 'AGENCY', dueDate: '2027-01-30', daysLeft: 59,
      overdue: false, status: 'MET', remindClient: false, lastReminderAt: null, reminderCount: 0, reminderIssue: null, note: null, taskId: 12 },
  ],
};

const DRAFT: CompromisDraft = {
  title: 'Projet de compromis de vente',
  notice: 'Brouillon préparé par Atlas. À faire relire et compléter par le notaire ou l’adoul.',
  sections: [{ heading: 'Prix et modalités de paiement', paragraphs: ['Le prix de 3 850 000 MAD, versé par [à compléter].'] }],
  missing: ['Nom de l’acquéreur', 'Notaire ou adoul'],
  warnings: ['Acquéreur non inscrit au dossier.'],
};

@Component({ selector: 'app-compromis-clauses', standalone: true, template: '' })
class ClausesStub {
  @Input() dossierId!: number;
  @Output() saved = new EventEmitter<void>();
}

describe('DossierClosingComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  function create(closing: Closing) {
    const fixture = TestBed.createComponent(DossierClosingComponent);
    fixture.componentRef.setInput('dossierId', 5);
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/5/closing').flush(closing);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DossierClosingComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    // Les conditions particulières ont leur propre spec.
    TestBed.overrideComponent(DossierClosingComponent, {
      remove: { imports: [CompromisClausesComponent] },
      add: { imports: [ClausesStub] },
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('offers to set the starting list, with or without a loan', () => {
    const fixture = create(EMPTY);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Le compromis est signé');
    fixture.componentInstance.includeLoan = false;
    fixture.componentInstance.startDate = '2026-12-01';
    fixture.componentInstance.initialize();
    const req = httpMock.expectOne('/api/v1/dossiers/5/closing/init');
    expect(req.request.body).toEqual({ compromiseDate: '2026-12-01', includeLoan: false });
    req.flush(LIST);
    fixture.detectChanges();
    expect(el.querySelectorAll('.cl-item').length).toBe(3);
  });

  it('shows deadlines, overdue items and why a reminder could not be sent', () => {
    const el: HTMLElement = create(LIST).nativeElement;
    expect(text(el)).toContain('2 en attente');
    expect(text(el)).toContain('1 en retard');
    expect(text(el)).toContain('en retard de 2');
    expect(text(el)).toContain('le client n’a pas donné son accord au suivi du dossier');
    expect(text(el)).toContain('1 rappel, le dernier le 1 décembre 2026');
    // L'acte est une étape de l'agence : pas de rappel client.
    const items = el.querySelectorAll('.cl-item');
    expect(items[2].querySelector('ds-switch')).toBeNull();
    expect(text(items[2] as HTMLElement)).toContain('Rouvrir');
  });

  it('marks a condition as met', () => {
    const fixture = create(LIST);
    const met = Array.from(fixture.nativeElement.querySelectorAll('ds-button button') as NodeListOf<HTMLButtonElement>)
      .find(b => b.textContent!.trim() === 'Levée')!;
    met.click();
    const req = httpMock.expectOne('/api/v1/closing/conditions/1');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({ status: 'MET' });
    req.flush(LIST);
  });

  it('previews the draft, highlighting what is missing, when the header button asks for it', () => {
    const fixture = create(LIST);
    fixture.componentRef.setInput('draftRequest', 1);
    fixture.detectChanges();
    httpMock.expectOne(r => r.url === '/api/v1/dossiers/5/closing/draft' && r.params.get('depositPercent') === '10').flush(DRAFT);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('À compléter (2)');
    expect(text(el)).toContain('Acquéreur non inscrit au dossier.');
    expect(el.querySelector('.cl-doc mark')!.textContent).toBe('[à compléter]');
    expect(el.querySelector('.cl-doc script')).toBeNull();
  });

  it('labels deadlines and splits placeholders', () => {
    expect(dueLabel(LIST.conditions[1])).toBe('dans 18\u00a0j');
    expect(dueLabel(LIST.conditions[2])).toBe('');
    expect(draftParts('a [à compléter] b')).toEqual([
      { text: 'a ', missing: false },
      { text: '[à compléter]', missing: true },
      { text: ' b', missing: false },
    ]);
  });
});
