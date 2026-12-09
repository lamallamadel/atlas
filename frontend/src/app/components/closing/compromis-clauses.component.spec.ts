import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { CompromisClausesComponent } from './compromis-clauses.component';

const text = (el: HTMLElement) => (el.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
const BASE = '/api/v1/dossiers/5/closing/clauses';

describe('CompromisClausesComponent', () => {
  let httpMock: HttpTestingController;

  function create(aiAvailable: boolean, clauses = [] as { text: string; aiDrafted: boolean }[]) {
    const fixture = TestBed.createComponent(CompromisClausesComponent);
    fixture.componentRef.setInput('dossierId', 5);
    fixture.detectChanges();
    httpMock.expectOne(BASE).flush({ clauses, aiAvailable });
    fixture.detectChanges();
    return fixture;
  }

  function button(el: HTMLElement, label: string): HTMLButtonElement {
    const b = Array.from(el.querySelectorAll('ds-button button') as NodeListOf<HTMLButtonElement>)
      .find(x => x.textContent!.trim() === label);
    if (!b) throw new Error('Bouton absent : ' + label);
    return b;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [CompromisClausesComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('without an LLM, says so and lets the agent write the clauses', () => {
    const fixture = create(false, [{ text: 'Clause écrite à la main.', aiDrafted: false }]);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('La rédaction par l’IA n’est pas configurée');
    expect(text(el)).not.toContain('Rédiger les clauses avec l’IA');
    expect(text(el)).toContain('Clause 1');
    expect(text(el)).not.toContain('Rédigée par l’IA');
  });

  it('shows the proposals, flags numbers not in the points, and saves only what the agent keeps', () => {
    const fixture = create(true);
    const el: HTMLElement = fixture.nativeElement;
    const c = fixture.componentInstance;
    const saved = vi.fn();
    c.saved.subscribe(saved);
    c.points = 'cuisine laissée\ndépart sous 2 mois';
    c.suggest();
    const req = httpMock.expectOne(`${BASE}/suggestions`);
    expect(req.request.body).toEqual({ points: 'cuisine laissée\ndépart sous 2 mois' });
    req.flush({
      engine: 'openai',
      suggestions: [
        { text: 'Le vendeur laisse la cuisine équipée.', unsupportedNumbers: [] },
        { text: 'Le vendeur libère les lieux sous 3 mois.', unsupportedNumbers: ['3'] },
      ],
    });
    fixture.detectChanges();
    expect(text(el)).toContain('Propositions de l’IA (2)');
    expect(text(el)).toContain('À vérifier : 3 ne figure pas dans vos points.');

    // Garder la première, écarter la seconde.
    c.keep(c.suggestions()[0], 0);
    c.dismiss(0);
    fixture.detectChanges();
    expect(text(el)).not.toContain('Propositions de l’IA');
    expect(text(el)).toContain('Rédigée par l’IA, relue');
    expect(text(el)).toContain('Modifications non enregistrées.');

    button(el, 'Enregistrer les clauses').click();
    const put = httpMock.expectOne(r => r.url === BASE && r.method === 'PUT');
    expect(put.request.body).toEqual({ clauses: [{ text: 'Le vendeur laisse la cuisine équipée.', aiDrafted: true }] });
    put.flush({ clauses: [{ text: 'Le vendeur laisse la cuisine équipée.', aiDrafted: true }], aiAvailable: true });
    fixture.detectChanges();
    expect(saved).toHaveBeenCalled();
    expect(text(el)).not.toContain('Modifications non enregistrées.');
  });

  it('explains when the AI cannot draft, without inventing anything', () => {
    const fixture = create(true);
    const c = fixture.componentInstance;
    c.points = 'cuisine laissée';
    c.suggest();
    httpMock.expectOne(`${BASE}/suggestions`).flush({ detail: 'AI_UNAVAILABLE' }, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('L’IA n’a pas pu rédiger les clauses');
    expect(c.rows()).toEqual([]);
  });

  it('reorders, removes and drops empty clauses on save', () => {
    const fixture = create(false, [
      { text: 'A.', aiDrafted: false },
      { text: 'B.', aiDrafted: true },
    ]);
    const c = fixture.componentInstance;
    c.move(1, -1);
    c.addEmpty();
    c.save();
    const put = httpMock.expectOne(r => r.url === BASE && r.method === 'PUT');
    expect(put.request.body).toEqual({ clauses: [{ text: 'B.', aiDrafted: true }, { text: 'A.', aiDrafted: false }] });
    put.flush({ clauses: [], aiAvailable: false });
  });
});
