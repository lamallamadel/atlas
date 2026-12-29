import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ContactsAppImportComponent, reportSentence } from './contacts-app-import.component';
import type { AppContactsReport, ContactBook } from '../../services/app-contacts-api.service';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
const BASE = '/api/v1/integrations/contacts';

const BOOK: ContactBook = {
  connectionId: 7, label: 'Contacts Google', account: 'agent@gmail.test', truncated: false, total: 4,
  groups: [{ id: 'g1', name: 'Clients 2026', size: 2, followed: false, followId: null, proposed: 0 }],
  people: [
    { id: 'c1', name: 'Karim A.', phone: '+212600000000', email: null, groups: [], state: 'NEW', contactId: null },
    { id: 'c2', name: 'Salma Idrissi', phone: '+212661112233', email: 'salma@exemple.ma', groups: ['g1'], state: 'NEW', contactId: null },
    { id: 'c3', name: 'Maman', phone: null, email: null, groups: [], state: 'NO_DETAILS', contactId: null },
    { id: 'c4', name: 'Notaire', phone: null, email: 'etude@notaire.ma', groups: ['g1'], state: 'IMPORTED', contactId: 9 },
  ],
};

function report(extra: Partial<AppContactsReport> = {}): AppContactsReport {
  return {
    simulated: true, created: 1, completed: 1, ignored: 0, alreadyImported: 0, withoutDetails: 0,
    lines: [
      { id: 'c1', name: 'Karim A.', phone: '+212600000000', email: null, outcome: 'COMPLETED', reason: '', match: { id: 3, name: 'Karim Alaoui', sameName: false }, contactId: null },
      { id: 'c2', name: 'Salma Idrissi', phone: '+212661112233', email: 'salma@exemple.ma', outcome: 'CREATED', reason: '', match: null, contactId: null },
    ],
    followedGroups: [], importJobId: null, ...extra,
  };
}

describe('Contacts — import depuis Google ou Outlook (SF-18)', () => {
  let http: HttpTestingController;

  function create(connections = [{ id: 7, provider: 'GOOGLE', label: 'Contacts Google', account: 'agent@gmail.test', status: 'CONNECTEE' }]) {
    TestBed.configureTestingModule({
      imports: [ContactsAppImportComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ContactsAppImportComponent);
    fixture.detectChanges();
    http.expectOne(`${BASE}/connections`).flush(connections);
    fixture.detectChanges();
    if (connections.length) {
      http.expectOne(`${BASE}/7/candidates`).flush(BOOK);
      fixture.detectChanges();
    }
    return fixture;
  }

  afterEach(() => http.verify());

  it('sans carnet relié, renvoie aux paramètres', () => {
    const el = create([]).nativeElement as HTMLElement;
    expect(text(el)).toContain('Reliez d’abord vos contacts Google ou Outlook');
  });

  it('liste le carnet avec l’état de chaque contact, sans rien importer', () => {
    const el = create().nativeElement as HTMLElement;
    expect(text(el)).toContain('agent@gmail.test · 4 contacts');
    expect(text(el)).toContain('Sans téléphone ni e-mail');
    expect(text(el)).toContain('Déjà importé');
    const boxes = [...el.querySelectorAll<HTMLInputElement>('tbody input[type=checkbox]')];
    // Ni le contact sans coordonnées ni celui déjà importé ne se cochent.
    expect(boxes.map((b) => b.disabled)).toEqual([false, false, true, true]);
    http.expectNone(`${BASE}/7/import`);
  });

  it('cocher un groupe coche ses contacts et le fait suivre ; la vérification n’écrit rien', () => {
    const fixture = create();
    const cmp = fixture.componentInstance;
    cmp.toggleGroup('g1', true);
    expect([...cmp.selected()]).toEqual(['c2']);
    cmp.toggle('c1', true);
    cmp.run(true);
    const req = http.expectOne(`${BASE}/7/import`);
    expect(req.request.body).toEqual({ ids: ['c2', 'c1'], simulate: true, modes: {}, follow: ['g1'] });
    req.flush(report());
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('1 contact à créer, 1 fiche existante à compléter.');
    expect(text(el)).toContain('= « Karim Alaoui » , autre nom');
  });

  it('importe avec le choix de l’agent, puis crée un dossier pour un contact importé', () => {
    const fixture = create();
    const cmp = fixture.componentInstance;
    cmp.toggle('c1', true);
    cmp.toggle('c2', true);
    cmp.run(true);
    http.expectOne(`${BASE}/7/import`).flush(report());
    cmp.setMode('c1', 'IGNORE');
    cmp.run(false);
    const req = http.expectOne(`${BASE}/7/import`);
    expect(req.request.body.modes).toEqual({ c1: 'IGNORE' });
    expect(req.request.body.simulate).toBe(false);
    req.flush(report({
      simulated: false, created: 1, completed: 0, ignored: 1,
      lines: [{ ...report().lines[1], contactId: 12 }, { ...report().lines[0], outcome: 'IGNORED' }],
    }));
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Import terminé');
    expect(text(el)).toContain('Créer un dossier dans la foulée');
    cmp.setKind(12, 'BUYER');
    cmp.dossier(cmp.imported()[0]);
    const d = http.expectOne(`${BASE}/dossiers`);
    expect(d.request.body).toEqual({ contactId: 12, kind: 'BUYER' });
    d.flush({ dossierId: 55, contactId: 12, caseType: 'CRM_LEAD_BUY' });
    fixture.detectChanges();
    expect(text(el)).toContain('Dossier n° 55');
  });

  it('écrit le bilan au futur pour la vérification, au passé après l’import', () => {
    expect(reportSentence({ simulated: true, created: 2, completed: 0, ignored: 0, alreadyImported: 0, withoutDetails: 2 }))
      .toBe('2 contacts à créer. 2 contacts sans téléphone ni e-mail ne seront pas importés.');
    expect(reportSentence({ simulated: false, created: 1, completed: 0, ignored: 0, alreadyImported: 1, withoutDetails: 1 }))
      .toBe('1 contact créé, 1 déjà importé. 1 contact sans téléphone ni e-mail n’a pas été importé.');
  });
});
