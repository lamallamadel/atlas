import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AccueilComponent } from './accueil.component';
import { TodoItem } from '../../services/platform-api.service';

const URL = '/api/v1/admin/todo';
const item = (o: Partial<TodoItem>): TodoItem => ({
  kind: 'REPORT', orgId: 'OWN-1', targetId: 8, title: 'Villa Achakar', detail: 'Nadia I.', since: new Date(Date.now() - 3 * 86_400_000).toISOString(),
  deadline: null, amountCents: null, reference: null, ...o,
});
const TRANSFER = item({ kind: 'TRANSFER', orgId: 'AG-V', targetId: 3, title: 'Agence V', detail: null, amountCents: 154_800, reference: '2026-004', deadline: '2026-12-20T10:00:00' });
const TRIAL = item({ kind: 'TRIAL_ENDING', orgId: 'AG-E', targetId: null, title: 'Agence E', detail: null, deadline: '2020-01-01T10:00:00' });

describe('AccueilComponent', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [AccueilComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  function create(body: unknown, status = 200) {
    const fixture = TestBed.createComponent(AccueilComponent);
    fixture.detectChanges();
    http.expectOne(URL).flush(body as object, { status, statusText: 'x' });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, cmp: fixture.componentInstance, el, text: () => { fixture.detectChanges(); return el.textContent!.replace(/\s+/g, ' '); } };
  }

  it('garde l’ordre du serveur et mène à l’écran où chaque ligne se traite', () => {
    const { el, text } = create({ items: [item({}), TRANSFER, TRIAL], counts: { REPORT: 1, TRANSFER: 1, TRIAL_ENDING: 1, LISTING_REVIEW: 0 } });
    expect([...el.querySelectorAll('li a')].map((a) => a.getAttribute('href'))).toEqual([
      '/plateforme/signalements', '/plateforme/abonnements', '/plateforme/organisations/AG-E',
    ]);
    expect(text()).toContain('depuis 3 jours');
    expect(text()).toMatch(/1\s548\sMAD/);
    expect(text()).toContain('Essai terminé le 1 janvier 2020');
  });

  it('écart de neutralité : la ligne nomme l’annonceur, donne les deux parts et mène à l’assistant du portail', () => {
    const GAP = item({
      kind: 'NEUTRALITY_GAP', orgId: 'AG-A', targetId: null, title: 'Agence Détroit',
      detail: '60 % des visiteurs transmis pour 20 % des annonces, soit 40 points d’écart sur 30 jours',
    });
    const { el, text } = create({ items: [GAP], counts: { NEUTRALITY_GAP: 1 } });
    expect(text()).toContain('60 % des visiteurs transmis pour 20 % des annonces, soit 40 points d’écart sur 30 jours');
    expect(text()).toContain('Écart de neutralité');
    const link = el.querySelector('.pf-todo a')!;
    expect(link.textContent).toContain('Agence Détroit');
    expect(link.getAttribute('href')).toBe('/plateforme/assistant-portail');
  });

  it('filtre par type, avec les nombres du serveur', () => {
    const { cmp, el, text } = create({ items: [item({}), TRANSFER], counts: { REPORT: 1, TRANSFER: 1, LISTING_REVIEW: 0 } });
    expect(cmp.filters().map((f) => `${f.label} ${f.count}`)).toEqual(['Tout 2', 'Signalements 1', 'Virements à valider 1']);
    cmp.kind.set('TRANSFER');
    expect(text()).not.toContain('Villa Achakar');
    expect(el.querySelectorAll('li')).toHaveLength(1);
  });

  it('dit quand la liste est coupée', () => {
    expect(create({ items: [item({})], counts: { REPORT: 130 } }).text()).toContain('Les 1 plus anciennes sur 130');
  });

  it('dit quand il n’y a rien, et quand le chargement échoue', () => {
    expect(create({ items: [], counts: { REPORT: 0 } }).text()).toContain('Rien à traiter');
    expect(create({}, 500).text()).toContain('n’a pas pu être chargée');
  });
});
