import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MailSettingsComponent, privateList } from './mail-settings.component';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

describe('Paramètres — boîte e-mail reliée (SF-17)', () => {
  let http: HttpTestingController;

  function create(phase: 'INITIAL' | 'LIVE', percent: number | null, values: string[]) {
    TestBed.configureTestingModule({
      imports: [MailSettingsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MailSettingsComponent);
    fixture.componentRef.setInput('connectionId', 7);
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/mail/mailboxes').flush([
      { connectionId: 7, app: 'Gmail', account: 'agent@gmail.test', status: 'CONNECTEE', phase, percent, read: 120 },
    ]);
    http.expectOne('/api/v1/integrations/mail/private-senders').flush({ values });
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => http.verify());

  it('montre l’avancement de la lecture des 90 jours', () => {
    const el = create('INITIAL', 60, []).nativeElement as HTMLElement;
    expect(text(el)).toContain('Lecture en cours : 60 %');
    expect(text(el)).toContain('Aucune adresse privée');
  });

  it('enregistre les adresses privées du membre', () => {
    const fixture = create('LIVE', 100, ['clinique.ma']);
    expect(text(fixture.nativeElement)).toContain('1 adresse privée : clinique.ma');
    const c = fixture.componentInstance;
    c.edit();
    c.draft = 'clinique.ma\nmaman@famille.ma; banque.ma';
    c.save();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/integrations/mail/private-senders');
    expect(req.request.body).toEqual({ values: ['clinique.ma', 'maman@famille.ma', 'banque.ma'] });
    req.flush({ values: ['banque.ma', 'clinique.ma', 'maman@famille.ma'] });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('3 adresses privées');
  });

  it('découpe la liste saisie', () => {
    expect(privateList(' a@b.ma ,\n\nclinique.ma;')).toEqual(['a@b.ma', 'clinique.ma']);
  });
});
