import { vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DossierClientSpaceComponent } from './dossier-client-space.component';
import { AuthService } from '../../services/auth.service';
import { ClientSpacePro } from '../../services/client-space-api.service';

const NO_ACCESS: ClientSpacePro = {
  link: { active: false, url: null, channel: null, sentAt: null, sentBy: null, expiresAt: null, lastUsedAt: null, hasPhone: true, hasEmail: true, whatsAppReady: false },
  messages: [{ id: 1, author: 'CLIENT', body: 'Bonjour !', at: '2026-12-05T09:00:00' }],
  unread: 1,
  requests: [{ id: 4, start: '2026-12-10T10:00:00', end: '2026-12-10T11:00:00', notes: 'Pour le mandat', status: 'PENDING', agentResponse: null, appointmentId: null, createdAt: '2026-12-05T09:00:00' }],
  surveys: [],
  sharedDocuments: 2,
  coHolders: [{ contactId: 8, name: 'Karim Idrissi', url: null, expiresAt: null, lastUsedAt: null }],
};

describe('DossierClientSpaceComponent', () => {
  let httpMock: HttpTestingController;
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
  const button = (el: HTMLElement, label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find(b => b.textContent!.includes(label))!;

  function create(part: 'space' | 'requests' = 'space') {
    const fixture = TestBed.createComponent(DossierClientSpaceComponent);
    fixture.componentRef.setInput('dossierId', 12);
    fixture.componentRef.setInput('clientName', 'Salma Idrissi');
    fixture.componentRef.setInput('part', part);
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/dossiers/12/client-space').flush(NO_ACCESS);
    // Ouvrir l'onglet marque les messages du client comme lus ; voir ses demandes, non.
    if (part === 'space') httpMock.expectOne('/api/v1/dossiers/12/client-space/messages/read').flush({ ...NO_ACCESS, unread: 0 });
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DossierClientSpaceComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { getUserId: () => 'moi', hasRole: (r: string) => r === 'MANAGER' } }],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('explains why WhatsApp is unavailable and sends the link by e-mail', () => {
    const fixture = create();
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Pas d’accès');
    expect(button(el, 'Envoyer par WhatsApp').disabled).toBe(true);
    expect(text(el)).toContain('WhatsApp n’est pas configuré');
    expect(text(el)).toContain('2 documents visibles par le client');

    button(el, 'Envoyer par e-mail').click();
    const req = httpMock.expectOne('/api/v1/dossiers/12/client-space/invitations');
    expect(req.request.body).toEqual({ channel: 'EMAIL' });
    req.flush({ ...NO_ACCESS, unread: 0, link: { ...NO_ACCESS.link, active: true, channel: 'EMAIL', sentAt: '2026-12-05T10:00:00', expiresAt: '2027-03-05T10:00:00', url: 'https://afroware.app/espace-client/x' } });
    fixture.detectChanges();
    expect(text(el)).toContain('Envoyé par e-mail');
    expect(text(el)).toContain("Retirer l'accès");
  });

  it('creates then withdraws a co-holder link', () => {
    const fixture = create();
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Créer un lien').click();
    const url = 'https://afroware.app/espace-client/k';
    const holder = { contactId: 8, name: 'Karim Idrissi', url, expiresAt: '2027-03-05T10:00:00', lastUsedAt: null };
    httpMock.expectOne({ method: 'POST', url: '/api/v1/dossiers/12/client-space/co-holders/8/link' }).flush({ ...NO_ACCESS, unread: 0, coHolders: [holder] });
    fixture.detectChanges();
    expect(text(el)).toContain('Lien pas encore ouvert');
    button(el, 'Retirer').click();
    httpMock.expectOne({ method: 'DELETE', url: '/api/v1/dossiers/12/client-space/co-holders/8/link' }).flush({ ...NO_ACCESS, unread: 0 });
    fixture.detectChanges();
    expect(text(el)).toContain('Karim Idrissi');
    expect(button(el, 'Retirer')).toBeUndefined();
  });

  it('accepts a pending appointment request', () => {
    const fixture = create('requests');
    const accepted = vi.fn();
    fixture.componentInstance.accepted.subscribe(accepted);
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('« Pour le mandat »');
    button(el, 'Accepter').click();
    const req = httpMock.expectOne('/api/v1/dossiers/12/client-space/appointment-requests/4/accept');
    req.flush({ ...NO_ACCESS, unread: 0, requests: [{ ...NO_ACCESS.requests[0], status: 'ACCEPTED', appointmentId: 30 }] });
    fixture.detectChanges();
    expect(text(el)).toContain('Acceptée');
    expect(accepted).toHaveBeenCalled();
  });

  it('asks the management before accepting an unusual hour', () => {
    const fixture = create('requests');
    const el: HTMLElement = fixture.nativeElement;
    const url = '/api/v1/dossiers/12/client-space/appointment-requests/4/accept';
    button(el, 'Accepter').click();
    httpMock.expectOne(url).flush({ detail: 'AGENDA_OUTSIDE_HOURS: trop tard.' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(text(el)).toContain('sort des heures de l’agence');
    button(el, 'Garder cet horaire').click();
    const req = httpMock.expectOne(url);
    expect(req.request.body).toEqual({ confirmOutsideHours: true });
    req.flush({ ...NO_ACCESS, unread: 0 });
  });

  it('declines with a message for the client', () => {
    const fixture = create('requests');
    const el: HTMLElement = fixture.nativeElement;
    button(el, 'Refuser').click();
    fixture.detectChanges();
    const decline = el.querySelector('.dcs-item textarea') as HTMLTextAreaElement;
    decline.value = 'Je suis en visite ce jour-là.';
    decline.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(el, 'Refuser la demande').click();
    const req = httpMock.expectOne('/api/v1/dossiers/12/client-space/appointment-requests/4/decline');
    expect(req.request.body).toEqual({ message: 'Je suis en visite ce jour-là.' });
    req.flush({ ...NO_ACCESS, unread: 0 });
  });
});
