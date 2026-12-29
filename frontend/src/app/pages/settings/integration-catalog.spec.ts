import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { IntegrationCatalogComponent } from './integration-catalog.component';
import type { IntegrationApp } from '../../services/integration-connections-api.service';
import type { FeedIntegration, Integrations } from '../../services/integrations-api.service';
import { CatalogItem, catalogItems, categoriesOf, filterItems, monogram } from '../../utils/integration-catalog';

const text = (el: Element) => el.textContent!.replace(/\s+/g, ' ').trim();

function feed(kind: FeedIntegration['kind'], extra: Partial<FeedIntegration> = {}): FeedIntegration {
  return { kind, state: 'OFF', url: null, listings: 2, lastFetchedAt: null, fetchCount: 0, canManage: true, ...extra };
}

const GOOGLE: IntegrationApp = {
  product: 'CALENDAR', provider: 'GOOGLE', label: 'Google Agenda', scope: 'USER', usable: true, suspended: false,
  earlyAccess: false, tester: false,
  connection: { id: 1, status: 'A_RECONNECTER', statusSince: null, accountLabel: null, lastSyncAt: null, lastErrorCode: null, missingScopes: [] },
};
const OUTLOOK: IntegrationApp = { ...GOOGLE, provider: 'MICROSOFT', label: 'Outlook', connection: null };
const STATUS: Integrations = {
  whatsapp: { state: 'CONNECTED', phone: '•••• 1', sent7d: 1, failed7d: 0, lastSentAt: null, lastReceivedAt: null, templates: [] },
  mubawab: feed('MUBAWAB', { state: 'STALE' }),
  avito: feed('AVITO'),
  calendar: feed('ICAL', { state: 'ACTIVE', listings: 1 }),
};

describe('Paramètres — intégrations : catalogue', () => {
  const items = catalogItems({ apps: [GOOGLE, OUTLOOK], status: STATUS, voice: { on: false, number: null }, accounting: null });

  it('tire chaque tuile d’un état lu sur le serveur', () => {
    expect(items.map((i) => i.key)).toEqual(['calendar-google', 'calendar-microsoft', 'ical', 'whatsapp', 'telephonie', 'mubawab', 'avito']);
    const google = items[0];
    expect(google).toMatchObject({ category: 'Agenda', audience: 'moi', monogram: 'GA', linked: true, editor: 'Google', oauth: true });
    expect(google.status).toEqual({ tone: 'err', label: 'À reconnecter' });
    expect(items.find((i) => i.key === 'mubawab')!.status).toEqual({ tone: 'warn', label: 'Plus lu depuis 48 h' });
    expect(items.find((i) => i.key === 'telephonie')!.linked).toBe(false);
    expect(items.find((i) => i.key === 'whatsapp')!.meta).toBe('1 envoi et 0 échec sur 7 jours');
  });

  it('cache WhatsApp et le logiciel comptable à qui ne les lit pas', () => {
    const agent = catalogItems({ apps: [], status: { ...STATUS, whatsapp: null }, voice: null, accounting: null });
    expect(agent.map((i) => i.key)).toEqual(['ical', 'mubawab', 'avito']);
  });

  it('compte les catégories et filtre par recherche, catégorie, public et état', () => {
    expect(categoriesOf(items)).toEqual([
      { label: 'Agenda', count: 3 }, { label: 'Messages aux clients', count: 2 }, { label: 'Annonces', count: 2 },
    ]);
    const f = { query: '', category: null, audience: null, state: null } as const;
    expect(filterItems(items, { ...f, query: 'telephonie' }).map((i) => i.key)).toEqual(['telephonie']);
    expect(filterItems(items, { ...f, category: 'Annonces' }).map((i) => i.key)).toEqual(['mubawab', 'avito']);
    expect(filterItems(items, { ...f, audience: 'moi' }).map((i) => i.key)).toEqual(['calendar-google', 'calendar-microsoft', 'ical']);
    expect(filterItems(items, { ...f, state: 'disponibles' }).map((i) => i.key)).toEqual(['calendar-microsoft', 'telephonie', 'avito']);
  });

  it('fait des initiales à la place des logos', () => {
    expect(monogram('Google Agenda')).toBe('GA');
    expect(monogram('Outlook (e-mail)')).toBe('Ou');
    expect(monogram('Mubawab')).toBe('Mu');
  });

  function render(list: CatalogItem[]) {
    TestBed.configureTestingModule({ imports: [IntegrationCatalogComponent], providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(IntegrationCatalogComponent);
    fixture.componentRef.setInput('items', list);
    fixture.detectChanges();
    return fixture;
  }

  it('affiche les filtres sur une ligne au-dessus des tuiles et filtre à la volée', () => {
    const fixture = render(items);
    const el = fixture.nativeElement as HTMLElement;
    expect([...el.querySelectorAll('ds-filter-chip button')].map(text)).toEqual(['Toutes7', 'Agenda3', 'Messages aux clients2', 'Annonces2']);
    expect(el.querySelector('ds-filter-chip button')!.getAttribute('aria-pressed')).toBe('true');
    expect(el.querySelectorAll('section[aria-labelledby="ic-reliees"] .ic-tile')).toHaveLength(4);
    expect(el.querySelectorAll('section[aria-labelledby="ic-disponibles"] .ic-tile')).toHaveLength(3);

    (el.querySelectorAll('ds-filter-chip button')[3] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect([...el.querySelectorAll('.ic-tile__name')].map(text)).toEqual(['Mubawab', 'Avito Immobilier']);
    // Recliquer la pastille active la garde active.
    (el.querySelectorAll('ds-filter-chip button')[3] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el.querySelectorAll('ds-filter-chip button')[3].getAttribute('aria-pressed')).toBe('true');
    expect([...el.querySelectorAll('.ic-tile__name')].map(text)).toEqual(['Mubawab', 'Avito Immobilier']);

    fixture.componentInstance.category.set(null);
    fixture.componentInstance.query.set('zzz');
    fixture.detectChanges();
    expect(text(el.querySelector('.ic-empty')!)).toBe('Aucune intégration ne correspond à ces filtres.');
  });
});
