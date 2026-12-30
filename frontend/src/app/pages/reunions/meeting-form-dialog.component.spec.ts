import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { DsToastService } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { MeetingView } from '../../services/meetings-api.service';
import { MeetingFormDialogComponent } from './meeting-form-dialog.component';

const TEAM = [
  { userId: 'moi', name: 'Moi', role: 'AGENT' }, { userId: 'nadia', name: 'Nadia', role: 'AGENT' },
  { userId: 'chef', name: 'Chef', role: 'ADMIN' }, { userId: 'compta', name: 'Compta', role: 'ACCOUNTANT' },
];
const EXISTING = {
  meeting: { id: 7, title: 'Revue', startTime: '2030-01-07T09:30:00', endTime: '2030-01-07T10:15:00', status: 'PLANNED', hostId: 'moi' },
  participants: [{ userId: 'moi', name: 'Moi' }, { userId: 'nadia', name: 'Nadia' }, { userId: 'parti', name: 'Karim' }],
  agenda: [{ id: 3, title: 'Mandats', done: true }, { id: 4, title: 'Visites', done: false }],
  link: { kind: 'DOSSIER', id: 12, title: null },
} as unknown as MeetingView;

describe('MeetingFormDialogComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<MeetingFormDialogComponent>;
  const close = vi.fn();
  const ref = { close, disableClose: false as boolean | undefined };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const click = (name: string) => { [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === name)!.click(); f.detectChanges(); };
  const availability = () => http.match((r) => r.url === '/api/v1/meetings/availability');

  function open(meeting?: MeetingView) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(),
        { provide: DialogRef, useValue: ref },
        { provide: DIALOG_DATA, useValue: { meeting } },
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: (r: string) => r === 'AGENT' } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(MeetingFormDialogComponent);
    f.detectChanges();
    http.expectOne('/api/v1/team').flush(TEAM);
    f.detectChanges();
    return f.componentInstance;
  }
  beforeEach(() => { vi.useFakeTimers(); vi.clearAllMocks(); });
  afterEach(() => { vi.useRealTimers(); http.verify(); });

  it('n’invite ni soi-même ni le comptable et signale qui est pris', () => {
    open();
    vi.advanceTimersByTime(300);
    availability()[0].flush([{ userId: 'nadia', state: 'ABSENT' }, { userId: 'chef', state: 'BUSY' }]);
    f.detectChanges();
    const boxes = [...el().querySelectorAll('ds-checkbox')].map((b) => b.textContent!.replace(/\s+/g, ' ').trim());
    expect(boxes).toEqual(['NadiaAbsent ce jour-là', 'ChefOccupé à cette heure']);
  });

  it('« Planifier » sans titre : le refus se voit sans descendre', () => {
    open();
    vi.advanceTimersByTime(300);
    availability();
    click('Planifier');
    const alerte = el().querySelector('[role=alert]')!;
    expect(alerte.textContent).toContain('Donnez un titre');
    expect(alerte.closest('ds-dialog-content')).toBeNull();
  });

  it('demande les disponibilités une fois l’heure posée et oublie la réponse en retard', () => {
    const c = open();
    vi.advanceTimersByTime(300);
    const [late] = availability();
    c.time.set('15:00'); c.moved();
    vi.advanceTimersByTime(100);
    c.time.set('16:00'); c.moved();
    vi.advanceTimersByTime(300);
    const next = availability();
    expect(next.length).toBe(1);
    expect(next[0].request.params.get('start')).toContain('T16:00:00');
    expect(late.cancelled).toBe(true);
    next[0].flush([]);
  });

  it('dit ce qui manque avant d’appeler le serveur', () => {
    const c = open();
    click('Planifier');
    expect(text()).toContain('Donnez un titre à la réunion.');
    c.title.set('Point');
    click('Planifier');
    expect(text()).toContain('Invitez au moins un collègue.');
    c.toggle('nadia', true);
    c.day.set('2020-01-01');
    click('Planifier');
    expect(text()).toContain('Choisissez une date et une heure à venir.');
    http.expectNone('/api/v1/meetings');
  });

  it('planifie, un point par ligne, et garde la saisie en cas de refus', () => {
    const c = open();
    c.title.set(' Point '); c.day.set('2030-01-07'); c.time.set('09:30'); c.duration.set(45);
    c.toggle('nadia', true); c.agenda.set('Mandats\n\n Visites ');
    click('Planifier');
    // Échap pendant l'envoi ferait croire que rien n'est parti.
    expect(ref.disableClose).toBe(true);
    const r = http.expectOne('/api/v1/meetings');
    expect(r.request.body).toEqual({
      title: 'Point', startTime: '2030-01-07T09:30:00', endTime: '2030-01-07T10:15:00', participants: ['nadia'],
      agenda: [{ id: null, title: 'Mandats' }, { id: null, title: 'Visites' }], linkedKind: null, linkedId: null, weeks: null,
    });
    r.flush({ detail: 'MEETING_TOO_FAR: une réunion se planifie 3 mois à l’avance au plus.' }, { status: 400, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Une réunion se planifie 3 mois');
    expect(close).not.toHaveBeenCalled();
    expect(ref.disableClose).toBe(false);
    click('Planifier');
    http.expectOne('/api/v1/meetings').flush({});
    expect(close).toHaveBeenCalledWith(true);
  });

  it('répète chaque semaine, sans dépasser 3 mois', () => {
    vi.setSystemTime(new Date('2030-01-02T08:00:00'));
    const c = open();
    const options = () => c.repeats().map((o) => o.value);
    c.day.set('2030-01-07'); c.moved();
    expect(options()).toEqual(['', '2', '3', '4', '5', '6', '7', '8', '9', '10', '11', '12']);
    c.weeks.set('12');
    f.detectChanges();
    expect(c.repeats().at(-1)!.label).toBe('Chaque semaine, pendant 12 semaines');
    expect(text()).toContain('12 réunions, jusqu’au 25 mars. Un collègue pris une des semaines est signalé.');
    // Plus loin, les dernières semaines sortiraient des 3 mois : le choix se réduit avec la date.
    c.day.set('2030-03-20'); c.moved();
    expect(options()).toEqual(['', '2']);
    expect(c.weeks()).toBe('2');
    f.detectChanges();
    expect(el().querySelector('.mf-repeat')!.textContent).toContain('Répétition ramenée à 2 semaines : une réunion se planifie 3 mois à l’avance au plus.');
    // Une date effacée le temps de la retaper ne change pas le choix.
    c.day.set(''); c.moved();
    expect(c.weeks()).toBe('2');
    expect(options()).toContain('2');
    c.day.set('2030-04-01'); c.moved();
    expect(c.weeks()).toBe('');
    f.detectChanges();
    expect(el().querySelector('.mf-repeat')!.textContent).toContain('Répétition retirée');
    c.day.set('2030-03-20'); c.moved();
    c.repeat('2');
    f.detectChanges();
    expect(text()).not.toContain('Répétition retirée');
    c.title.set('Point'); c.time.set('09:30'); c.toggle('nadia', true);
    const toast = vi.spyOn(TestBed.inject(DsToastService), 'success');
    click('Planifier');
    const r = http.expectOne('/api/v1/meetings');
    expect(r.request.body.weeks).toBe(2);
    r.flush({});
    expect(toast).toHaveBeenCalledWith('2 réunions planifiées, les participants sont prévenus');
    availability();
  });

  it('réunion répétée : signale un collègue pris une autre semaine', () => {
    vi.setSystemTime(new Date('2030-01-02T08:00:00'));
    const c = open();
    c.day.set('2030-01-07'); c.moved();
    c.repeat('2');
    vi.advanceTimersByTime(300);
    const [r] = availability();
    expect(r.request.params.get('weeks')).toBe('2');
    r.flush([{ userId: 'nadia', state: 'FREE', later: [{ date: '2030-01-14', state: 'ABSENT' }] }, { userId: 'chef', state: 'FREE' }]);
    c.toggle('nadia', true);
    f.detectChanges();
    const boxes = [...el().querySelectorAll('ds-checkbox')].map((b) => b.textContent!.replace(/\s+/g, ' ').trim());
    expect(boxes).toEqual(['NadiaAbsent le 14 janvier', 'Chef']);
    expect(c.someTaken()).toBe(true);
    // Une seule fois : la semaine suivante ne compte plus.
    c.repeat('');
    f.detectChanges();
    expect(text()).not.toContain('Absent le');
    vi.advanceTimersByTime(300);
    const [once] = availability();
    expect(once.request.params.has('weeks')).toBe(false);
    once.flush([]);
  });

  it('une réunion hebdomadaire se modifie seule', () => {
    open({ ...EXISTING, meeting: { ...EXISTING.meeting, weekly: true } } as MeetingView);
    expect(text()).toContain('Seule cette réunion change, les autres semaines restent comme prévu.');
    expect(text()).not.toContain('Répétition');
    availability();
  });

  it('modifie sans perdre les points, les invités ni le lien hors de ses droits', () => {
    const c = open(EXISTING);
    vi.advanceTimersByTime(300);
    const [a] = availability();
    expect(a.request.params.get('except')).toBe('7');
    a.flush([]);
    f.detectChanges();
    expect(text()).toContain('Karim');
    expect(text()).toContain('Élément hors de vos droits');
    c.agenda.set('Visites\nMandats\nNouveau');
    click('Enregistrer');
    const r = http.expectOne('/api/v1/meetings/7');
    expect(r.request.method).toBe('PUT');
    expect(r.request.body.participants).toEqual(['nadia', 'parti']);
    expect(r.request.body.agenda).toEqual([{ id: 4, title: 'Visites' }, { id: 3, title: 'Mandats' }, { id: null, title: 'Nouveau' }]);
    expect([r.request.body.linkedKind, r.request.body.linkedId]).toEqual(['DOSSIER', 12]);
    const toast = vi.spyOn(TestBed.inject(DsToastService), 'success');
    r.flush({});
    // Changer l'ordre du jour ne prévient personne.
    expect(toast).toHaveBeenCalledWith('Réunion enregistrée');
  });

  it('une réunion commencée ne change que sa durée, même si personne n’est entré', async () => {
    open({ ...EXISTING, meeting: { ...EXISTING.meeting, status: 'PLANNED', startTime: '2020-01-07T09:30:00', endTime: '2020-01-07T10:15:00' } } as MeetingView);
    await Promise.resolve();
    expect((el().querySelector('input[type="date"]') as HTMLInputElement).disabled).toBe(true);
    click('Enregistrer');
    http.expectOne('/api/v1/meetings/7').flush({});
    expect(close).toHaveBeenCalledWith(true);
  });

  it('relie un dossier trouvé par son nom', () => {
    const c = open();
    c.chooseKind('DOSSIER');
    c.search('ley');
    vi.advanceTimersByTime(300);
    http.expectOne((r) => r.url === '/api/v1/dossiers').flush({ content: [{ id: 5, leadName: 'Leyla' }] });
    f.detectChanges();
    click('Leyla');
    expect(c.link()).toEqual({ kind: 'DOSSIER', id: 5, title: 'Leyla' });
    availability();
  });
});
