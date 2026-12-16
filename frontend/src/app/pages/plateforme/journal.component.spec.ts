import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { JournalComponent } from './journal.component';
import { actionLabel } from './journal-actions';
import { JournalEntry } from '../../services/platform-api.service';

const entry = (o: Partial<JournalEntry>): JournalEntry => ({
  id: 1, occurredAt: '2026-12-15T09:30:00', actorId: 'super-1', actorName: 'Équipe Atlas',
  action: 'ORG_SUSPENDED', orgId: 'ORG-A', target: null, reason: 'Fraude présumée', ...o,
});

describe('JournalComponent', () => {
  let http: HttpTestingController;
  const URL = '/api/v1/admin/journal';
  const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [JournalComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('affiche un libellé français pour chaque action, et le code brut s’il est inconnu', () => {
    expect(actionLabel('INVOICE_PAID')).toBe('Virement validé');
    expect(actionLabel('FUTUR_CODE')).toBe('FUTUR_CODE');

    const fixture = TestBed.createComponent(JournalComponent);
    fixture.detectChanges();
    http.expectOne((r) => r.url === URL).flush({
      content: [entry({}), entry({ id: 2, action: 'FUTUR_CODE', reason: null, target: '12' })], totalElements: 2, totalPages: 1, number: 0 });
    fixture.detectChanges();
    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')).map((r) => text(r as HTMLElement));
    expect(rows[0]).toContain('Organisation suspendue');
    expect(rows[0]).toContain('Fraude présumée');
    expect(rows[0]).toContain('Équipe Atlas');
    expect(rows[1]).toContain('FUTUR_CODE');
  });

  it('filtre par organisation et par action, et change de page', () => {
    const fixture = TestBed.createComponent(JournalComponent);
    fixture.detectChanges();
    http.expectOne((r) => r.url === URL).flush({ content: [entry({})], totalElements: 120, totalPages: 3, number: 0 });
    const cmp = fixture.componentInstance;
    cmp.orgId = ' ORG-A ';
    cmp.action = 'ORG_SUSPENDED';
    cmp.search();
    let req = http.expectOne((r) => r.url === URL);
    expect(req.request.params.get('orgId')).toBe('ORG-A');
    expect(req.request.params.get('action')).toBe('ORG_SUSPENDED');
    expect(req.request.params.get('page')).toBe('0');
    req.flush({ content: [entry({})], totalElements: 120, totalPages: 3, number: 0 });
    cmp.go(1);
    req = http.expectOne((r) => r.url === URL);
    expect(req.request.params.get('page')).toBe('1');
    req.flush({ content: [], totalElements: 120, totalPages: 3, number: 1 });
  });

  it('montre un état vide et un état d’erreur avec « Réessayer »', () => {
    const fixture = TestBed.createComponent(JournalComponent);
    fixture.detectChanges();
    http.expectOne((r) => r.url === URL).flush({ content: [], totalElements: 0, totalPages: 0, number: 0 });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Aucune action');
    fixture.componentInstance.search();
    http.expectOne((r) => r.url === URL).flush('', { status: 500, statusText: 'Erreur' });
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Réessayer');
  });
});
