import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService } from '../../design-system';
import { AgencyAccessService } from '../../services/agency-access.service';
import { AuthService } from '../../services/auth.service';
import { FeatureService } from '../../services/feature.service';
import { AbsenceDialogComponent } from './absence-dialog.component';
import { MeetingFormDialogComponent } from './meeting-form-dialog.component';
import { ReunionsComponent } from './reunions.component';

const meeting = (id: number, p = {}) => ({
  id, title: `Réunion ${id}`, startTime: '2030-01-07T09:30:00', endTime: '2030-01-07T10:00:00', status: 'PLANNED',
  hostId: 'moi', hostName: 'Moi', participantCount: 3, myReply: 'ACCEPTED', canEdit: true, canEnter: false, weekly: false, ...p,
});
const page = (content: unknown[], p = {}) => ({ content, page: 0, totalPages: 1, totalElements: content.length, videoReady: false, ...p });

describe('ReunionsComponent', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<ReunionsComponent>;
  let query: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  const dialog = { open: vi.fn() };
  const el = () => f.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const button = (name: string) => [...el().querySelectorAll('button')].find((b) => (b.getAttribute('aria-label') ?? b.textContent!).trim() === name)!;
  const list = () => http.expectOne((r) => r.url === '/api/v1/meetings');
  const absences = () => http.expectOne((r) => r.url === '/api/v1/absences');

  function open(tab = 'a-venir', role = 'AGENT', enabled = true) {
    vi.clearAllMocks();
    dialog.open.mockReturnValue({ closed: of(true) });
    query = new BehaviorSubject(convertToParamMap({ onglet: tab }));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: (r: string) => r === role } },
        { provide: ActivatedRoute, useValue: { queryParamMap: query } },
        { provide: DsDialogService, useValue: dialog },
        { provide: FeatureService, useValue: { load: () => undefined, ready: () => true, isEnabled: () => enabled } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(ReunionsComponent);
    f.detectChanges();
  }
  afterEach(() => http.verify());

  it('liste les réunions à venir et dit que la visio manque, sans proposer de salle', () => {
    open();
    list().flush(page([meeting(1, { status: 'LIVE' }), meeting(2, { myReply: 'PENDING', hostId: 'omar', hostName: 'Omar' })]));
    f.detectChanges();
    expect([...el().querySelectorAll('h2')].map((h) => h.textContent!.trim())).toEqual(['Réunion 1', 'Réunion 2']);
    expect(text()).toContain('En cours');
    expect(text()).toContain('Vous êtes invité');
    expect(text()).toContain('organisée par Omar');
    expect(text()).toContain('La visio n’est pas disponible');
    expect(text()).not.toMatch(/Rejoindre|instantanée/);
    expect(el().querySelector('a[href="/pro/reunions/2"]')).not.toBeNull();
  });

  it('propose de planifier quand il n’y a rien', () => {
    open();
    list().flush(page([]));
    f.detectChanges();
    expect(text()).toContain('Aucune réunion prévue');
    button('Planifier').click();
    expect(dialog.open.mock.calls[0][0]).toBe(MeetingFormDialogComponent);
    list().flush(page([meeting(3)]));
  });

  it('dit l’échec et recommence', () => {
    open('passees');
    const r = list();
    expect(r.request.params.get('view')).toBe('PAST');
    r.flush(null, { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Les réunions n’ont pas pu être chargées.');
    button('Réessayer').click();
    list().flush(page([]));
    f.detectChanges();
    expect(text()).toContain('Aucune réunion passée');
  });

  it('relit les absences même si le dialogue est fermé par Échap', () => {
    open('absences');
    absences().flush([]);
    f.detectChanges();
    dialog.open.mockReturnValue({ closed: of(undefined) });
    button('Déclarer une absence').click();
    absences().flush([]);
  });

  it('ignore la réponse d’un onglet quitté', () => {
    open();
    const late = list();
    query.next(convertToParamMap({ onglet: 'passees' }));
    list().flush(page([meeting(9)]));
    expect(late.cancelled).toBe(true);
    f.detectChanges();
    expect(text()).toContain('Réunion 9');
  });

  it('« Passées » ouvre le compte rendu, sauf celui d’une réunion annulée', () => {
    open('passees');
    list().flush(page([{ ...meeting(1), status: 'ENDED' }, { ...meeting(2), status: 'CANCELLED' }] as never));
    f.detectChanges();
    const links = [...el().querySelectorAll('a[href$="/compte-rendu"]')];
    expect(links.map((a) => a.getAttribute('href'))).toEqual(['/pro/reunions/1/compte-rendu']);
    expect(links[0].getAttribute('aria-label')).toBe('Compte rendu : Réunion 1');
  });

  it('change de page dans l’adresse', () => {
    open();
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    list().flush(page([meeting(1)], { totalPages: 2 }));
    f.detectChanges();
    button('Suivant').click();
    expect(go.mock.calls[0][1]!.queryParams).toEqual({ page: 1 });
  });

  const nadia = { id: 4, userId: 'nadia', userName: 'Nadia', startDate: '2030-01-02', endDate: '2030-01-05', canRemove: false };

  it('un agent lit « Absent » sans motif et ne retire pas l’absence d’un collègue', () => {
    open('absences');
    absences().flush([nadia, { ...nadia, id: 5, userId: 'moi', userName: 'Moi', reason: 'LEAVE', canRemove: true }]);
    f.detectChanges();
    const rows = [...el().querySelectorAll('li')].map((l) => l.textContent!);
    expect(rows[0]).toContain('Absent');
    expect(rows[0]).not.toContain('Retirer');
    expect(rows[1]).toContain('Congé');
    expect(text()).toContain('Vos collègues voient seulement « Absent »');
  });

  it('la direction retire une absence après confirmation', () => {
    open('absences', 'MANAGER');
    absences().flush([{ ...nadia, reason: 'TRAINING', canRemove: true }]);
    f.detectChanges();
    expect(text()).toContain('Vos agents voient seulement « Absent ».');
    button('Retirer l’absence de Nadia').click();
    expect(dialog.open.mock.calls[0][1].data.message).toContain('Du 2 janvier 2030 au 5 janvier 2030');
    http.expectOne('/api/v1/absences/4').flush(null);
    absences().flush([]);
    f.detectChanges();
    expect(text()).toContain('Aucune absence déclarée');
  });

  it('déclare une absence depuis son onglet', () => {
    open('absences');
    absences().flush([]);
    f.detectChanges();
    button('Déclarer une absence').click();
    expect(dialog.open.mock.calls[0][0]).toBe(AbsenceDialogComponent);
    absences().flush([]);
  });

  it('module coupé : un message, aucun appel', () => {
    open('a-venir', 'AGENT', false);
    expect(text()).toContain('Atlas Meeting n’est pas activé');
    expect(button('Planifier')).toBeUndefined();
  });

  it('agence en lecture seule : le code d’accès est bloqué comme les autres boutons', () => {
    open();
    list().flush(page([], { videoReady: true }));
    TestBed.inject(AgencyAccessService).markReadOnly({ hasRole: () => false });
    f.detectChanges();
    const code = [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === 'Rejoindre avec un code')!;
    expect(code.getAttribute('aria-disabled')).toBe('true');
    code.click();
    expect(dialog.open).not.toHaveBeenCalled();
  });

  it('visio prête : rejoindre, entrer un code, réunion instantanée sans doublon', () => {
    open();
    list().flush(page([meeting(1, { status: 'LIVE', canEnter: true }), meeting(2)], { videoReady: true }));
    f.detectChanges();
    const links = [...el().querySelectorAll('a')].filter((a) => a.textContent!.trim() === 'Rejoindre');
    expect(links.map((a) => a.getAttribute('href'))).toEqual(['/pro/reunions/1']);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    dialog.open.mockReturnValue({ closed: of(7) });
    button('Rejoindre avec un code').click();
    expect(navigate).toHaveBeenLastCalledWith(['/pro/reunions', 7]);
    button('Réunion instantanée').click();
    f.detectChanges();
    button('Réunion instantanée').click();
    http.expectOne({ method: 'POST', url: '/api/v1/meetings/instant' }).flush({ meeting: { id: 9 } });
    expect(navigate).toHaveBeenLastCalledWith(['/pro/reunions', 9]);
  });

  it('réunion instantanée refusée : la raison s’affiche et le bouton revient', () => {
    open();
    list().flush(page([], { videoReady: true }));
    f.detectChanges();
    button('Réunion instantanée').click();
    http.expectOne('/api/v1/meetings/instant').flush({ detail: 'MEETING_TEAM_TOO_LARGE: votre équipe dépasse 30 personnes.' }, { status: 400, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('[role="alert"]')!.textContent).toContain('Votre équipe dépasse 30 personnes.');
    expect(button('Réunion instantanée').disabled).toBe(false);
  });
});
