import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { DossierEmailsComponent, emailDate, fileSize } from './dossier-emails.component';
import type { DossierEmail } from '../services/mail-api.service';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

function email(extra: Partial<DossierEmail> = {}): DossierEmail {
  return {
    id: 1, dossierId: 5, direction: 'INBOUND', from: 'salma@client.ma', to: ['agent@agence.ma'], cc: [],
    subject: 'Visite samedi', preview: 'Bonjour, samedi 10 h ?', text: 'Bonjour,\nsamedi 10 h ?',
    at: '2026-12-20T10:05:00', attachments: [], attachedByHand: false, canRemove: true, ...extra,
  };
}

describe('Dossier — e-mails rattachés (SF-17)', () => {
  let http: HttpTestingController;

  function create(list: DossierEmail[]) {
    TestBed.configureTestingModule({
      imports: [DossierEmailsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DossierEmailsComponent);
    fixture.componentRef.setInput('dossierId', 5);
    fixture.detectChanges();
    http.expectOne('/api/v1/dossiers/5/emails').flush(list);
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => http.verify());

  it('montre expéditeur, objet, aperçu et pièces jointes, puis le texte entier', () => {
    const fixture = create([
      email({ attachments: [{ name: 'offre.pdf', type: 'application/pdf', size: 2048 }] }),
      email({ id: 2, direction: 'OUTBOUND', from: 'agent@agence.ma', to: ['salma@client.ma'], subject: 'Re: Visite', attachedByHand: true, canRemove: false }),
    ]);
    const el = fixture.nativeElement as HTMLElement;
    expect(text(el)).toContain('Reçu');
    expect(text(el)).toContain('salma@client.ma → agent@agence.ma');
    expect(text(el)).toContain('Visite samedi');
    expect(text(el)).toContain('Bonjour, samedi 10 h ?');
    expect(text(el)).toContain('offre.pdf');
    expect(text(el)).toContain('rattaché à la main');
    // Un seul « Retirer du dossier » : celui que le membre peut retirer.
    const removes = [...el.querySelectorAll('ds-button')].filter((b) => b.textContent!.includes('Retirer du dossier'));
    expect(removes.length).toBe(1);
  });

  it('dit quoi faire quand aucun e-mail n’est rattaché', () => {
    const el = create([]).nativeElement as HTMLElement;
    expect(text(el)).toContain('Aucun e-mail rattaché');
    expect(text(el)).toContain('Relier ma boîte e-mail');
  });

  it('retire un e-mail du dossier après confirmation', () => {
    const fixture = create([email()]);
    const c = fixture.componentInstance;
    c.confirming.set(1);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Il n’y reviendra pas');
    c.remove(c.emails()![0]);
    http.expectOne((r) => r.method === 'DELETE' && r.url === '/api/v1/emails/1/dossiers/5').flush(null);
    fixture.detectChanges();
    expect(c.emails()).toEqual([]);
  });

  it('cherche dans sa boîte et rattache une conversation', () => {
    const fixture = create([]);
    const c = fixture.componentInstance;
    c.toggleSearch();
    c.query = 'benjelloun';
    c.search();
    http.expectOne((r) => r.url === '/api/v1/integrations/mail/search' && r.params.get('q') === 'benjelloun').flush([
      { connectionId: 3, mailbox: 'agent@gmail.test', id: 'n1', threadId: 'tn', from: 'etude@notaire.ma', to: [], subject: 'Compromis', at: '2026-12-20T10:00:00', privateSender: false, inDossier: false },
      { connectionId: 3, mailbox: 'agent@gmail.test', id: 'p1', threadId: 'tp', from: 'rdv@clinique.ma', to: [], subject: 'RDV', at: '2026-12-19T10:00:00', privateSender: true, inDossier: false },
    ]);
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Adresse privée');
    c.attach(c.hits()![0]);
    const req = http.expectOne('/api/v1/dossiers/5/emails/attach');
    expect(req.request.body).toEqual({ connectionId: 3, threadId: 'tn' });
    req.flush({ attached: 2, alreadyThere: 0, privateSkipped: 0 });
    http.expectOne('/api/v1/dossiers/5/emails').flush([email()]);
    expect(c.hits()![0].inDossier).toBe(true);
  });

  it('écrit les dates et les tailles en français', () => {
    expect(emailDate('2026-12-20T10:05:00')).toContain('2026');
    expect(fileSize(2048)).toBe('2 ko');
    expect(fileSize(1572864)).toBe('1,5 Mo');
  });
});
