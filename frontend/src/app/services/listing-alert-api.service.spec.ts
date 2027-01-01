import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import {
  LISTING_ALERT_KIND_LABELS,
  ListingAlert,
  ListingAlertApiService,
  ListingAlertKind,
  listingAlertAction,
  listingAlertDate,
  listingAlertText,
} from './listing-alert-api.service';

/** Les montants sortent avec des espaces insécables : le test compare avec des espaces simples. */
const plain = (s: string) => s.replace(/[\u00a0\u202f]/g, ' ');

const alert = (kind: ListingAlertKind, detail: ListingAlert['detail']): ListingAlert => ({
  id: 1, annonceId: 7, kind, severity: 'MEDIUM', status: 'OPEN', detail, detectedAt: '2027-01-01T09:00:00',
});

describe('ListingAlertApiService', () => {
  let service: ListingAlertApiService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(ListingAlertApiService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('asks for the alerts of one annonce, in the status wanted', () => {
    service.list({ annonceId: 7, status: 'ALL' }).subscribe();
    const req = httpMock.expectOne(r => r.url === '/api/v1/listing-alerts');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('annonceId')).toBe('7');
    expect(req.request.params.get('status')).toBe('ALL');
    req.flush({ running: true, readable: true, alerts: [] });
  });

  it('sends no filter when none is given', () => {
    service.list().subscribe();
    const req = httpMock.expectOne('/api/v1/listing-alerts');
    expect(req.request.params.keys()).toEqual([]);
    req.flush({ running: true, readable: true, alerts: [] });
  });

  it('ignores an alert with its reason', () => {
    service.ignore(12, 'Bien atypique').subscribe();
    const req = httpMock.expectOne('/api/v1/listing-alerts/12/ignore');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ reason: 'Bien atypique' });
    req.flush(null);
  });
});

describe('listingAlertText', () => {
  it('says how far the price is from the range of the district, with the figures read', () => {
    const t = listingAlertText(alert('PRICE_OUTLIER', {
      direction: 'ABOVE', price: 1950000, low: 620000, high: 790000, area: 'Malabata', comparables: 5, percent: 40,
    }));
    expect(t.title).toBe('Prix à plus de 40 % au-dessus du haut de la fourchette du quartier.');
    expect(plain(t.body)).toBe('1 950 000 MAD affichés ; fourchette du quartier (Malabata, 5 annonces comparables) : 620 000 MAD à 790 000 MAD.');

    const below = listingAlertText(alert('PRICE_OUTLIER', { direction: 'BELOW', price: 100000, low: 620000, high: 790000, percent: 40 }));
    expect(below.title).toBe('Prix à plus de 40 % en dessous du bas de la fourchette du quartier.');
  });

  it('counts the photos against the number Atlas asks for', () => {
    expect(listingAlertText(alert('PHOTOS', { count: 0, min: 3 })).title).toBe('Cette annonce n’a aucune photo.');
    expect(listingAlertText(alert('PHOTOS', { count: 1, min: 3 })).title).toBe('Cette annonce n’a qu’une photo.');
    const two = listingAlertText(alert('PHOTOS', { count: 2, min: 3 }));
    expect(two.title).toBe('Cette annonce n’a que 2 photos.');
    expect(two.body).toBe('Atlas en demande au moins 3 pour publier une annonce.');
  });

  it('names the older annonce of the agency for a duplicate', () => {
    const t = listingAlertText(alert('DUPLICATE', { annonceId: 1820, title: 'Appartement 3 pièces, Malabata' }));
    expect(t.title).toBe('Doublon probable de l’annonce n° 1820 de votre agence.');
    expect(t.body).toBe('Même adresse, même surface et même type de transaction que « Appartement 3 pièces, Malabata ».');
  });

  it('lists the empty fields feed by feed', () => {
    const one = listingAlertText(alert('MISSING_FIELD', { portals: [{ portal: 'MUBAWAB', fields: ['SURFACE'] }] }));
    expect(one.title).toBe('Un champ envoyé dans votre flux est vide.');
    expect(one.body).toBe('Mubawab : la surface.');

    const many = listingAlertText(alert('MISSING_FIELD', {
      portals: [{ portal: 'MUBAWAB', fields: ['DESCRIPTION', 'CATEGORY', 'SURFACE'] }, { portal: 'AVITO', fields: ['DESCRIPTION'] }],
    }));
    expect(many.title).toBe('Des champs envoyés dans vos flux sont vides.');
    expect(many.body).toBe('Mubawab : la description, la catégorie et la surface ; Avito : la description.');
  });

  it('falls back on the kind itself for a finding this screen does not know yet', () => {
    expect(listingAlertText(alert('LATER' as ListingAlertKind, null))).toEqual({ title: 'LATER', body: '' });
  });

  // CA-AGT-065 : d'un flux, l'écran dit la date de sa dernière lecture par le portail, rien d'autre.
  it('says which portal stopped reading the feed, and when it last read it', () => {
    const read = listingAlertText({
      ...alert('FEED_STALE', { portal: 'AVITO', lastFetchedAt: '2026-12-26T09:40:00', hours: 48 }), annonceId: null, portal: 'AVITO',
    });
    expect(read.title).toBe('Avito n’a pas lu votre flux depuis 48 heures.');
    expect(plain(read.body)).toBe('Dernière lecture : sam. 26 déc. 2026 à 09:40.');

    const never = listingAlertText({ ...alert('FEED_STALE', { portal: 'MUBAWAB', lastFetchedAt: null, hours: 48 }), annonceId: null, portal: 'MUBAWAB' });
    expect(never.title).toBe('Mubawab n’a pas lu votre flux depuis 48 heures.');
    expect(never.body).toBe('Il ne l’a encore jamais lu.');
  });

  it('says that a property sold or let is still published', () => {
    const t = listingAlertText(alert('SOLD_STILL_PUBLISHED', { dossierId: 12 }));
    expect(t.title).toBe('Ce bien est vendu ou loué et son annonce est encore publiée.');
    expect(t.body).toBe('Un dossier gagné a été conclu sur cette annonce.');
  });

  it('says since when a published annonce has received no request', () => {
    const t = listingAlertText(alert('NO_REQUEST_30D', { publishedAt: '2026-11-12', days: 30 }));
    expect(t.title).toBe('Aucune demande depuis 30 jours.');
    expect(plain(t.body)).toBe('Publiée le 12 nov. 2026.');
  });

  // CA-AGT-065 : Atlas ne sait pas si un portail a repris l'annonce, aucune phrase ne le dit.
  it('never says that an annonce is published on a portal, nor that a portal refuses it', () => {
    const texts = [
      ...Object.values(LISTING_ALERT_KIND_LABELS),
      ...[
        alert('PRICE_OUTLIER', { direction: 'ABOVE', price: 1, low: 1, high: 1, area: 'X', comparables: 3, percent: 40 }),
        alert('PHOTOS', { count: 0, min: 3 }),
        alert('DUPLICATE', { annonceId: 2, title: 'T' }),
        alert('MISSING_FIELD', { portals: [{ portal: 'MUBAWAB', fields: ['SURFACE'] }, { portal: 'AVITO', fields: ['TITLE'] }] }),
        alert('FEED_STALE', { portal: 'AVITO', lastFetchedAt: '2026-12-26T09:40:00', hours: 48 }),
        alert('FEED_STALE', { portal: 'MUBAWAB', lastFetchedAt: null, hours: 48 }),
        alert('SOLD_STILL_PUBLISHED', { dossierId: 12 }),
        alert('NO_REQUEST_30D', { publishedAt: '2026-11-12', days: 30 }),
      ].flatMap(a => [listingAlertText(a).title, listingAlertText(a).body]),
    ].join(' ').toLowerCase();
    expect(texts).not.toMatch(/publiée? sur/);
    expect(texts).not.toMatch(/refus|exig|accept|en ligne sur/);
  });
});

describe('listingAlertDate', () => {
  it('writes the day and the time, or the day alone', () => {
    expect(plain(listingAlertDate('2026-12-26T09:40:00'))).toBe('sam. 26 déc. 2026 à 09:40');
    expect(plain(listingAlertDate('2026-11-12', false))).toBe('12 nov. 2026');
  });

  it('writes nothing for a date missing or unreadable', () => {
    expect(listingAlertDate(null)).toBe('');
    expect(listingAlertDate(undefined)).toBe('');
    expect(listingAlertDate('hier')).toBe('');
  });
});

describe('listingAlertAction', () => {
  it('offers one action per kind: correct, unpublish, or check the feed', () => {
    expect(listingAlertAction(alert('SOLD_STILL_PUBLISHED', { dossierId: 12 }))).toEqual({ label: 'Dépublier', unpublish: true, write: true });
    expect(listingAlertAction(alert('PRICE_OUTLIER', null))).toEqual({ label: 'Corriger le prix', link: ['/pro/annonces', 7, 'edit'], write: true });
    expect(listingAlertAction(alert('MISSING_FIELD', null))).toEqual({ label: 'Corriger', link: ['/pro/annonces', 7, 'edit'], write: true });
    expect(listingAlertAction(alert('PHOTOS', null))).toEqual({ label: 'Ajouter des photos', tab: 'photos', write: true });
    expect(listingAlertAction(alert('DUPLICATE', { annonceId: 4 }))).toEqual({ label: 'Comparer', link: ['/pro/annonces', 4] });
    expect(listingAlertAction(alert('DUPLICATE', null))).toBeNull();
    expect(listingAlertAction(alert('NO_REQUEST_30D', null))).toEqual({ label: 'Revoir l’annonce', link: ['/pro/annonces', 7, 'edit'], write: true });
  });

  it('sends a feed alert, which has no annonce, to the page of the feeds', () => {
    expect(listingAlertAction({ ...alert('FEED_STALE', null), annonceId: null })).toEqual({ label: 'Vérifier le flux', link: ['/pro/parametres/integrations'] });
  });
});
