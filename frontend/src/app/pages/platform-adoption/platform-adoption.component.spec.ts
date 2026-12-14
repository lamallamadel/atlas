import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';

import { PlatformAdoptionComponent } from './platform-adoption.component';
import { AgencyFeedbackApiService } from '../../services/agency-feedback-api.service';

const text = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

describe('PlatformAdoptionComponent', () => {
  async function render(api: Partial<AgencyFeedbackApiService>) {
    await TestBed.configureTestingModule({
      imports: [PlatformAdoptionComponent],
      providers: [{ provide: AgencyFeedbackApiService, useValue: api }],
    }).compileComponents();
    const fixture = TestBed.createComponent(PlatformAdoptionComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('lists usage per agency and reviews with their consent', async () => {
    const el = await render({
      usage: () => of([{
        orgId: 'A', agencyName: 'Agence Rabat', agencySince: '2026-11-01T10:00:00', members: 3, dossiers: 40,
        dossiersLast30Days: 12, publishedListings: 7, messagesLast30Days: 55, lastDossierActivity: '2026-12-13T09:00:00',
      }]),
      reviews: () => of([
        { orgId: 'A', agencyName: 'Agence Rabat', rating: 4, comment: 'Simple', publicationConsent: true,
          consentText: 'x', consentAt: '2026-12-12T10:30:00', answeredAt: '2026-12-12T10:30:00' },
        { orgId: 'B', agencyName: 'Agence Fès', rating: 2, comment: null, publicationConsent: false,
          consentText: null, consentAt: null, answeredAt: '2026-12-11T10:30:00' },
      ]),
    });
    const cells = Array.from(el.querySelectorAll('tbody tr:first-child th, tbody tr:first-child td')).map(c => text(c));
    expect(cells).toEqual(['Agence Rabat', '01/11/2026', '3', '40', '12', '7', '55', '13/12/2026']);
    const reviews = el.querySelectorAll('.pad__review');
    expect(reviews.length).toBe(2);
    expect(text(reviews[0].querySelector('.pad__stars'))).toBe('★★★★☆');
    expect(text(reviews[0].querySelector('.pad__consent'))).toBe('Publication acceptée le 12/12/2026 à 10:30.');
    expect(text(reviews[1].querySelector('.pad__consent'))).toBe('Pas d’accord de publication : avis interne seulement.');
  });

  it('says when the measures cannot be loaded', async () => {
    const el = await render({ usage: () => throwError(() => new Error('x')), reviews: () => of([]) });
    expect(text(el.querySelector('.pad__error'))).toBe('Les mesures n’ont pas pu être chargées.');
  });
});
