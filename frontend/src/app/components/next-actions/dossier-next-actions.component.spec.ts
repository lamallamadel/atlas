import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DossierNextActionsComponent } from './dossier-next-actions.component';
import { AgencyAccessService } from '../../services/agency-access.service';
import { FeatureService } from '../../services/feature.service';
import { NextAction } from '../../services/next-actions-api.service';

const ACTIONS: NextAction[] = [
  { id: 7, rule: 'LEAD_UNANSWERED', title: 'Rappeler ce contact', message: 'Arrivé il y a 40 min, sans appel ni message noté.', detectedAt: '2026-12-02T10:00:00' },
  { id: 8, rule: 'STAGE_STALLED', title: 'Faire avancer le dossier (« Qualifié »)', message: 'À cette étape depuis 12 j.', detectedAt: '2026-12-02T10:00:00' },
];

describe('DossierNextActionsComponent', () => {
  let httpMock: HttpTestingController;
  let enabled: boolean;

  function create() {
    const fixture = TestBed.createComponent(DossierNextActionsComponent);
    fixture.componentRef.setInput('dossierId', 42);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => {
    enabled = true;
    TestBed.configureTestingModule({
      imports: [DossierNextActionsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: FeatureService, useValue: { isEnabled: () => enabled } },
        { provide: AgencyAccessService, useValue: { readOnly: () => false, reason: () => '' } }],
    });
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ').trim();
  const button = (el: HTMLElement, label: string) =>
    [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => (b.getAttribute('aria-label') ?? b.textContent!).includes(label));

  it('lists the suggestions under the card and removes one once answered', () => {
    const fixture = create();
    httpMock.expectOne(r => r.url === '/api/v1/next-actions' && r.params.get('dossierId') === '42').flush(ACTIONS);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('h2')!.textContent).toBe('Prochaine action');
    expect(text(el)).toContain('Suggestions');
    expect(text(el)).toContain('D’après les dossiers clos de l’agence sur 12 mois.');
    expect(el.querySelectorAll('.na-item').length).toBe(2);

    button(el, 'C’est fait : Rappeler ce contact')!.click();
    const req = httpMock.expectOne('/api/v1/next-actions/7/feedback');
    expect(req.request.body).toEqual({ value: 'DONE' });
    req.flush(null);
    fixture.detectChanges();
    expect(el.querySelectorAll('.na-item').length).toBe(1);

    button(el, 'Pas pertinent')!.click();
    expect(httpMock.expectOne('/api/v1/next-actions/8/feedback').request.body).toEqual({ value: 'NOT_RELEVANT' });
  });

  it('EX-CRM-056 : la prochaine échéance planifiée passe avant les suggestions', () => {
    const fixture = create();
    const at = new Date(); at.setDate(at.getDate() + 1); at.setHours(9, 0, 0, 0);
    const next = { kind: 'TASK', id: 31, title: 'Envoyer le compromis', place: null, at: at.toISOString(), late: false };
    fixture.componentRef.setInput('next', next);
    httpMock.expectOne(r => r.url === '/api/v1/next-actions').flush(ACTIONS);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    const all = text(el);
    expect(all).toContain('Demain à 09:00');
    expect(all.indexOf('Envoyer le compromis')).toBeLessThan(all.indexOf('Suggestions'));
    expect(all).not.toContain('Aucune action prévue');

    const done: unknown[] = [];
    fixture.componentInstance.done.subscribe(n => done.push(n));
    button(el, 'Marquer comme faite')!.click();
    expect(done).toEqual([next]);
  });

  it('un rendez-vous en retard le dit, avec son lieu et ses notes ; il s’ouvre dans ses rendez-vous', () => {
    const fixture = create();
    httpMock.expectOne(r => r.url === '/api/v1/next-actions').flush([]);
    const next = { kind: 'APPOINTMENT', id: 5, title: null, place: 'Malabata', at: '2026-01-05T10:00:00', late: true };
    fixture.componentRef.setInput('next', next);
    fixture.componentRef.setInput('note', 'Clés chez le gardien');
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('En retard · ');
    expect(text(el)).toContain('Rendez-vous · Malabata');
    expect(text(el)).toContain('Clés chez le gardien');
    expect(button(el, 'Marquer comme faite')).toBeUndefined();
    const opened: unknown[] = [];
    fixture.componentInstance.open.subscribe(n => opened.push(n));
    button(el, 'Voir les rendez-vous')!.click();
    expect(opened).toEqual([next]);
  });

  it('sans rien de prévu : la carte le dit et propose une tâche ou un rendez-vous', () => {
    const fixture = create();
    httpMock.expectOne(r => r.url === '/api/v1/next-actions').flush([]);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(text(el)).toContain('Aucune action prévue. Un dossier ouvert sans prochaine action finit par être oublié.');
    expect(text(el)).not.toContain('Suggestions');
    const asked: string[] = [];
    fixture.componentInstance.task.subscribe(() => asked.push('task'));
    fixture.componentInstance.appointment.subscribe(() => asked.push('appointment'));
    button(el, 'Nouvelle tâche')!.click();
    button(el, 'Nouveau rendez-vous')!.click();
    expect(asked).toEqual(['task', 'appointment']);
  });

  it('dossier clôturé : plus rien à prévoir', () => {
    const fixture = create();
    httpMock.expectOne(r => r.url === '/api/v1/next-actions').flush([]);
    fixture.componentRef.setInput('closed', true);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('.na-muted')!.textContent).toBe('Dossier clôturé.');
    expect(button(el, 'Nouvelle tâche')).toBeUndefined();
  });

  it('module des suggestions arrêté : la carte reste, sans appel au serveur', () => {
    enabled = false;
    const fixture = create();
    httpMock.expectNone(r => r.url === '/api/v1/next-actions');
    expect(text(fixture.nativeElement)).toContain('Aucune action prévue');
  });
});
