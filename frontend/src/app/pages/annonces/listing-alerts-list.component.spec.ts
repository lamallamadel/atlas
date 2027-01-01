import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { ListingAlertsListComponent } from './listing-alerts-list.component';
import { ListingAlertIgnoreDialogComponent } from '../../components/listing-alert-ignore-dialog.component';
import { DsDialogService, DsToastService } from '../../design-system';
import { ListingAlert, ListingAlertApiService, ListingAlertView } from '../../services/listing-alert-api.service';
import { ListingAlertUnpublishService } from '../../services/listing-alert-unpublish.service';
import { TeamApiService } from '../../services/team-api.service';

const at = '2027-01-01T03:30:00';
const SOLD: ListingAlert = {
  id: 1, annonceId: 2012, annonceTitle: 'Duplex 4 pièces, Marshan', annonceCreatedBy: 'u-salma', kind: 'SOLD_STILL_PUBLISHED', severity: 'HIGH',
  status: 'OPEN', detectedAt: at, detail: { dossierId: 12 },
};
const FEED: ListingAlert = {
  id: 2, annonceId: null, portal: 'AVITO', kind: 'FEED_STALE', severity: 'HIGH', status: 'OPEN', detectedAt: at,
  detail: { portal: 'AVITO', lastFetchedAt: '2026-12-26T09:40:00', hours: 48 },
};
const PRICE: ListingAlert = {
  id: 3, annonceId: 2077, annonceTitle: 'Studio, Centre-ville', annonceCreatedBy: 'u-salma', kind: 'PRICE_OUTLIER', severity: 'MEDIUM', status: 'OPEN',
  detectedAt: at, detail: { direction: 'ABOVE', price: 1950000, low: 620000, high: 790000, percent: 40 },
};
const PHOTOS: ListingAlert = {
  id: 5, annonceId: 1987, annonceTitle: 'Villa 5 pièces, Cap Spartel', annonceCreatedBy: 'u-youssef', kind: 'PHOTOS', severity: 'MEDIUM', status: 'OPEN',
  detectedAt: at, detail: { count: 2, min: 3 },
};
const QUIET: ListingAlert = {
  id: 7, annonceId: 1902, annonceTitle: 'Terrain 400 m², Boubana', annonceCreatedBy: 'u-youssef', kind: 'NO_REQUEST_30D', severity: 'LOW', status: 'OPEN',
  detectedAt: at, detail: { publishedAt: '2026-11-12', days: 30 },
};

const FEEDS: ListingAlertView['feeds'] = [
  { portal: 'MUBAWAB', lastFetchedAt: '2026-12-28T08:12:00', stale: false },
  { portal: 'AVITO', lastFetchedAt: '2026-12-26T09:40:00', stale: true },
];
const view = (alerts: ListingAlert[], over: Partial<ListingAlertView> = {}): ListingAlertView => ({ running: true, readable: true, alerts, feeds: FEEDS, ...over });

describe('ListingAlertsListComponent', () => {
  let fixture: ComponentFixture<ListingAlertsListComponent>;
  let api: { ignore: ReturnType<typeof vi.fn> };
  let unpublisher: { unpublish: ReturnType<typeof vi.fn> };
  let dialog: { open: ReturnType<typeof vi.fn> };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn> };
  let changed: number;

  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  const all = (selector: string) => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLElement>(selector));
  const buttons = () => all('button').map(b => b.textContent!.trim());
  const button = (label: string, nth = 0) => all('button').filter(b => b.textContent!.trim() === label)[nth];
  /** Texte de chaque enfant d'un bloc, séparé par une espace : « terme valeur », « badge compte ». */
  const parts = (selector: string) =>
    all(selector).map(el => Array.from(el.querySelectorAll<HTMLElement>(':scope > *, :scope > dd > *'))
      .filter(c => c.tagName !== 'DD' || !c.children.length)
      .map(c => c.textContent!.replace(/[\s\u00a0\u202f]+/g, ' ').trim()).filter(Boolean).join(' '));
  const rows = () => all('li').map(li => li.textContent!.replace(/[\s\u00a0\u202f]+/g, ' ').trim());

  function create(v: ListingAlertView | null, inputs: { direction?: boolean; admin?: boolean; failed?: boolean } = {}) {
    fixture = TestBed.createComponent(ListingAlertsListComponent);
    fixture.componentRef.setInput('view', v);
    fixture.componentRef.setInput('direction', inputs.direction ?? true);
    fixture.componentRef.setInput('admin', inputs.admin ?? false);
    fixture.componentRef.setInput('failed', inputs.failed ?? false);
    changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);
    fixture.detectChanges();
  }

  beforeEach(() => {
    api = { ignore: vi.fn() };
    unpublisher = { unpublish: vi.fn() };
    dialog = { open: vi.fn() };
    toast = { success: vi.fn(), error: vi.fn() };
    TestBed.configureTestingModule({
      imports: [ListingAlertsListComponent],
      providers: [
        provideRouter([]),
        { provide: ListingAlertApiService, useValue: api },
        { provide: ListingAlertUnpublishService, useValue: unpublisher },
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toast },
        { provide: TeamApiService, useValue: { members: () => of([{ userId: 'u-salma', name: 'Salma Idrissi' }, { userId: 'u-youssef', name: 'Youssef Tazi' }]) } },
      ],
    });
  });

  // CA-AGT-065 : l'écran dit quand chaque portail a lu le flux, et rien de ce qu'il en a fait.
  it('shows when each portal last read its feed, and nothing about what the portal did with it', () => {
    create(view([FEED]));
    expect(parts('dl div')).toEqual(['Mubawab lun. 28 déc. 2026 à 08:12', 'Avito sam. 26 déc. 2026 à 09:40 Plus de 48 heures']);
    expect(text()).toContain('Atlas sait quand un portail a lu votre flux, rien de plus : ce que le portail en a fait se vérifie sur le portail.');
    expect(text()).toContain('Avito n’a pas lu votre flux depuis 48 heures.');
    expect(text()).toContain('Dernière lecture : sam. 26 déc. 2026 à 09:40.');
    expect(text().toLowerCase()).not.toMatch(/publiée? sur|en ligne sur|accepté|refus/);
  });

  it('says that a portal has not read the feed yet, without a date', () => {
    create(view([], { feeds: [{ portal: 'MUBAWAB', lastFetchedAt: null, stale: false }] }));
    expect(parts('dl div')).toEqual(['Mubawab Pas encore lu']);
    // Rien n'est dit d'une lecture qui n'a pas eu lieu.
    expect(text()).toContain('Le contrôle n’a rien relevé sur les annonces publiées de l’agence.');
    expect(text()).not.toContain('depuis moins de 48 heures');
  });

  it('lists the alerts by severity, with the annonce, its agent and the kind of finding', () => {
    create(view([QUIET, PRICE, SOLD, PHOTOS, FEED]));
    expect(parts('.al-sev')).toEqual(['Grave 2 alertes', 'À corriger 2 alertes', 'À surveiller 1 alerte']);
    const lines = rows();
    expect(lines).toHaveLength(5);
    expect(lines[0]).toContain('Ce bien est vendu ou loué et son annonce est encore publiée.');
    expect(lines[0]).toContain('Duplex 4 pièces, Marshan · n° 2012 · Salma Idrissi · Bien conclu encore publié');
    expect(lines[1]).toContain('Flux Avito · Toutes les annonces · Flux non lu');
    expect(lines[2]).toContain('Studio, Centre-ville · n° 2077 · Salma Idrissi · Prix hors fourchette');
    expect(lines[3]).toContain('Villa 5 pièces, Cap Spartel · n° 1987 · Youssef Tazi · Photos');
    expect(lines[4]).toContain('Aucune demande depuis 30 jours.');
    expect(lines[4]).toContain('Publiée le 12 nov. 2026.');
    expect(buttons()).toEqual([
      'Dépublier', 'Ignorer', 'Vérifier le flux', 'Ignorer', 'Corriger le prix', 'Ignorer', 'Ajouter des photos', 'Ignorer', 'Revoir l’annonce', 'Ignorer',
    ]);
    expect(text()).toContain('Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même : chaque action demande votre clic.');
    // Chaque annonce mène à son onglet « Alertes ».
    expect(all('li a').map(a => a.getAttribute('href'))).toEqual([
      '/pro/annonces/2012?onglet=alertes', '/pro/annonces/2077?onglet=alertes', '/pro/annonces/1987?onglet=alertes', '/pro/annonces/1902?onglet=alertes',
    ]);
  });

  // EX-AGT-104 : un agent lit les alertes de ses annonces ; l'écran le lui dit et ne nomme pas d'agent.
  it('tells an agent that he sees the alerts of his own annonces', () => {
    create(view([PRICE]), { direction: false });
    expect(text()).toContain('Vous voyez les alertes de vos annonces. Le manager et l’administrateur voient celles de toute l’agence.');
    expect(rows()[0]).toContain('Studio, Centre-ville · n° 2077 · Prix hors fourchette');
    expect(text()).not.toContain('Salma Idrissi');
  });

  it('does not say it to a manager', () => {
    create(view([PRICE]));
    expect(text()).not.toContain('Vous voyez les alertes de vos annonces');
  });

  it('gives each button a name that says which annonce or which feed it acts on', () => {
    create(view([SOLD, FEED]));
    expect(button('Dépublier').getAttribute('aria-label')).toBe('Dépublier : Duplex 4 pièces, Marshan (n° 2012)');
    expect(button('Ignorer', 1).getAttribute('aria-label')).toBe('Ignorer l’alerte : flux Avito');
  });

  // CA-AGT-049 : « Dépublier » demande la dépublication ; la liste se relit quand elle est faite.
  it('unpublishes from the alert of a property sold or let, and asks to read the list again', () => {
    create(view([SOLD]));
    expect(unpublisher.unpublish).not.toHaveBeenCalled();
    unpublisher.unpublish.mockReturnValue(of(true));
    button('Dépublier').click();
    expect(unpublisher.unpublish).toHaveBeenCalledWith(SOLD);
    expect(changed).toBe(1);
  });

  it('keeps the list as it is when the member gives up unpublishing', () => {
    create(view([SOLD]));
    unpublisher.unpublish.mockReturnValue(of(false));
    button('Dépublier').click();
    expect(changed).toBe(0);
  });

  it('leads to the feeds, to the edit page or to the photos of the annonce', () => {
    create(view([FEED, PRICE, PHOTOS, QUIET]));
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    button('Vérifier le flux').click();
    expect(navigate).toHaveBeenLastCalledWith(['/pro/parametres/integrations']);
    button('Corriger le prix').click();
    expect(navigate).toHaveBeenLastCalledWith(['/pro/annonces', 2077, 'edit']);
    button('Ajouter des photos').click();
    expect(navigate).toHaveBeenLastCalledWith(['/pro/annonces', 1987], { queryParams: { onglet: 'photos' } });
    button('Revoir l’annonce').click();
    expect(navigate).toHaveBeenLastCalledWith(['/pro/annonces', 1902, 'edit']);
  });

  it('ignores an alert with the reason typed, then asks to read the list again', () => {
    create(view([FEED]));
    dialog.open.mockReturnValue({ closed: of('Avito est en maintenance cette semaine.') });
    api.ignore.mockReturnValue(of(undefined));
    button('Ignorer').click();
    expect(dialog.open).toHaveBeenCalledWith(ListingAlertIgnoreDialogComponent, expect.objectContaining({
      data: { title: 'Avito n’a pas lu votre flux depuis 48 heures.' },
    }));
    expect(api.ignore).toHaveBeenCalledWith(2, 'Avito est en maintenance cette semaine.');
    expect(toast.success).toHaveBeenCalledWith('Alerte ignorée. Le motif est gardé.');
    expect(changed).toBe(1);
  });

  it('sends nothing when the dialog is closed without a reason', () => {
    create(view([FEED]));
    dialog.open.mockReturnValue({ closed: of(undefined) });
    button('Ignorer').click();
    expect(api.ignore).not.toHaveBeenCalled();
    expect(changed).toBe(0);
  });

  it('shows what the server answered when it refuses to ignore, and asks to read the list again', () => {
    create(view([PRICE]));
    dialog.open.mockReturnValue({ closed: of('Motif') });
    api.ignore.mockReturnValue(throwError(() => ({ error: { detail: 'ALERT_ALREADY_CLOSED: Cette alerte est déjà close.' } })));
    button('Ignorer').click();
    expect(toast.error).toHaveBeenCalledWith('Cette alerte est déjà close.');
    expect(toast.success).not.toHaveBeenCalled();
    expect(changed).toBe(1);
  });

  it('says that nothing was found, and that the feeds were read in time when they were', () => {
    create(view([], { feeds: [FEEDS![0], { portal: 'AVITO', lastFetchedAt: '2026-12-28T07:55:00', stale: false }] }));
    expect(text()).toContain('Aucune alerte de diffusion');
    expect(text()).toContain('Le contrôle n’a rien relevé sur les annonces publiées de l’agence. Mubawab et Avito ont lu leur flux depuis moins de 48 heures.');
    expect(buttons()).toEqual([]);
  });

  it('does not tell an agent that the feeds are fine when one is late', () => {
    create(view([]), { direction: false });
    expect(text()).toContain('Le contrôle n’a rien relevé sur vos annonces publiées.');
    expect(text()).not.toContain('depuis moins de 48 heures');
    expect(text()).toContain('Plus de 48 heures');
  });

  it('says so when the agent is off, promises no check, and sends the admin to Agents IA', () => {
    create(view([], { running: false }), { admin: true });
    expect(text()).toContain('L’agent de diffusion est éteint pour votre agence. Les annonces ne sont plus contrôlées et les flux ne sont plus surveillés.');
    expect(text()).not.toContain('Aucune alerte de diffusion');
    expect(text()).not.toContain('Dernière lecture des flux');
    expect(all('a').map(a => [a.textContent!.trim(), a.getAttribute('href')])).toEqual([['Ouvrir Agents IA', '/pro/agents-ia']]);
  });

  it('does not offer Agents IA to someone who cannot set it', () => {
    create(view([], { running: false }), { admin: false });
    expect(all('a')).toHaveLength(0);
  });

  it('keeps the alerts already raised readable when the agent is off', () => {
    create(view([PRICE], { running: false }));
    expect(text()).toContain('L’agent de diffusion est éteint pour votre agence.');
    expect(rows()).toHaveLength(1);
  });

  it('shows a placeholder while loading, and a way to retry when it fails', () => {
    create(null);
    expect(all('[aria-busy="true"]')).toHaveLength(1);
    expect(buttons()).toEqual([]);

    create(null, { failed: true });
    let reloads = 0;
    fixture.componentInstance.reload.subscribe(() => reloads++);
    expect(text()).toContain('Les alertes de diffusion n’ont pas pu être chargées.');
    button('Réessayer').click();
    expect(reloads).toBe(1);
  });
});
