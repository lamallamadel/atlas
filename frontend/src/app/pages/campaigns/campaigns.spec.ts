import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../../services/auth.service';
import { campaignDates, campaignFigures, campaignState, initials, statusBadge } from '../../utils/people-view';
import { CampaignsComponent } from './campaigns.component';
import { CampaignMessageComponent } from './campaign-message.component';
import { CampaignDetailComponent } from './campaign-detail.component';

const campaign = { id: 7, name: 'Salon', startsOn: '2026-11-01', endsOn: null, leads: 2, qualified: 1, won: 0 };

describe('campagnes', () => {
  let http: HttpTestingController;
  function detail(role: string) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '7' })) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(CampaignDetailComponent);
    http.expectOne('/api/v1/campaigns/7').flush(campaign);
    http.expectOne((r) => r.url === '/api/v1/campaigns/7/contacts').flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    f.detectChanges();
    return f;
  }

  it('écrit les chiffres et les dates en français', () => {
    expect(campaignFigures(campaign)).toBe('2 leads · 1 qualifié · 0 gagné');
    expect(campaignDates(campaign)).toBe('depuis le 01/11/2026');
  });

  it('dit où en est une campagne et colore les étapes', () => {
    expect(campaignState(campaign, '2026-12-27')).toEqual({ label: 'En cours', badge: 'active' });
    expect(campaignState({ startsOn: '2027-01-05', endsOn: null }, '2026-12-27')!.label).toBe('À venir');
    expect(campaignState({ startsOn: null, endsOn: '2026-11-30' }, '2026-12-27')!.label).toBe('Terminée');
    expect(campaignState({ startsOn: null, endsOn: null }, '2026-12-27')).toBeNull();
    expect(statusBadge('CRM_NEW')).toBe('new');
    expect(statusBadge('CRM_QUALIFIED')).toBe('qualification');
    expect(statusBadge('CRM_VISIT_PLANNED')).toBe('rdv');
    expect(statusBadge('CRM_OFFER_RECEIVED')).toBe('info');
    expect(statusBadge('CRM_CLOSED_WON')).toBe('won');
    expect(statusBadge('CRM_CLOSED_LOST')).toBe('lost');
    expect(initials('Nadia Benali')).toBe('NB');
    expect(initials('  ')).toBe('');
  });

  it('montre chaque campagne avec ses leads, qualifiés et gagnés', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: AuthService, useValue: { hasRole: () => false } }],
    });
    http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(CampaignsComponent);
    f.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/campaigns').flush({ content: [{ ...campaign, leads: 4, qualified: 2, won: 1 }], page: 0, size: 20, totalElements: 1, totalPages: 1 });
    f.detectChanges();
    const row = (f.nativeElement as HTMLElement).querySelector('.cp-row')!;
    expect(row.querySelector('a')!.getAttribute('href')).toBe('/pro/campagnes/7');
    const cells = Array.from(row.querySelectorAll('td')).map((td) => td.textContent?.trim());
    expect(cells.slice(1, 4)).toEqual(['4', '2', '1']);
    expect(row.textContent).toContain('25 %');
    expect(Array.from(row.querySelectorAll('td')).map((td) => td.getAttribute('data-label'))).toEqual(['Période', 'Leads', 'Qualifiés', 'Gagnés', 'Leads gagnés', 'État']);
  });

  it('un agent inscrit un contact mais ne règle pas la campagne', () => {
    const f = detail('AGENT');
    expect(f.nativeElement.textContent).not.toContain('Réglages');
    f.componentInstance.add({ id: 3, label: 'Nadia' });
    const put = http.expectOne('/api/v1/campaigns/7/contacts/3');
    expect(put.request.method).toBe('PUT');
    put.flush(null);
    http.expectOne((r) => r.url === '/api/v1/campaigns/7/contacts');
  });

  it('un manager règle la campagne', () => {
    expect(detail('MANAGER').nativeElement.textContent).toContain('Réglages');
  });

  it('annonce les destinataires, puis envoie à ce nombre exact après confirmation', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(CampaignMessageComponent);
    f.componentRef.setInput('campaignId', 7);
    f.componentRef.setInput('contacts', 3);
    f.detectChanges();
    f.componentInstance.check();
    const audience = () => http.expectOne((r) => r.url === '/api/v1/campaigns/7/messages/audience');
    audience().flush({ total: 3, ready: 2, example: 'Bonjour Salma', excluded: [{ text: 'Pas d’accord.', count: 1 }] });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('2 contacts sur 3');
    expect(f.nativeElement.textContent).toContain('Pas d’accord.');
    f.componentInstance.confirming.set(true);
    f.componentInstance.send();
    const post = http.expectOne('/api/v1/campaigns/7/messages');
    expect(post.request.body).toEqual({ language: 'fr', expected: 2 });
    post.flush({ sent: 2, failed: 0 });
    audience();
  });
});
