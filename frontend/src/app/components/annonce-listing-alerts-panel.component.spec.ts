import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AnnonceListingAlertsPanelComponent } from './annonce-listing-alerts-panel.component';
import { ListingAlert, ListingAlertApiService, ListingAlertView } from '../services/listing-alert-api.service';
import { DsDialogService, DsToastService } from '../design-system';
import { ListingAlertIgnoreDialogComponent } from './listing-alert-ignore-dialog.component';
import { ListingAlertUnpublishService } from '../services/listing-alert-unpublish.service';

const PRICE: ListingAlert = {
  id: 31, annonceId: 7, kind: 'PRICE_OUTLIER', severity: 'MEDIUM', status: 'OPEN', detectedAt: '2027-01-01T09:00:00',
  detail: { direction: 'ABOVE', price: 1950000, low: 620000, high: 790000, area: 'Malabata', comparables: 5, percent: 40 },
};
const PHOTOS: ListingAlert = {
  id: 32, annonceId: 7, kind: 'PHOTOS', severity: 'MEDIUM', status: 'OPEN', detectedAt: '2027-01-01T09:00:00', detail: { count: 0, min: 3 },
};
const TWIN: ListingAlert = {
  id: 33, annonceId: 7, kind: 'DUPLICATE', severity: 'MEDIUM', status: 'OPEN', detectedAt: '2027-01-01T09:00:00',
  detail: { annonceId: 4, title: 'Appartement, Malabata' },
};
const FIELD: ListingAlert = {
  id: 34, annonceId: 7, kind: 'MISSING_FIELD', severity: 'MEDIUM', status: 'OPEN', detectedAt: '2027-01-01T09:00:00',
  detail: { portals: [{ portal: 'MUBAWAB', fields: ['SURFACE'] }] },
};
const IGNORED: ListingAlert = {
  ...PRICE, id: 35, status: 'IGNORED', ignoreReason: 'Prix voulu par le propriétaire.', closedByName: 'Leïla Berrada', closedAt: '2026-12-30T10:00:00',
};
const SOLD: ListingAlert = {
  id: 37, annonceId: 7, annonceTitle: 'Duplex, Marshan', kind: 'SOLD_STILL_PUBLISHED', severity: 'HIGH', status: 'OPEN',
  detectedAt: '2027-01-01T03:30:00', detail: { dossierId: 12 },
};
const QUIET: ListingAlert = {
  id: 38, annonceId: 7, kind: 'NO_REQUEST_30D', severity: 'LOW', status: 'OPEN', detectedAt: '2027-01-01T03:30:00',
  detail: { publishedAt: '2026-11-12', days: 30 },
};
const FIXED: ListingAlert = { ...PHOTOS, id: 36, status: 'FIXED', closedAt: '2026-12-29T10:00:00' };

const view = (alerts: ListingAlert[], over: Partial<ListingAlertView> = {}): ListingAlertView => ({ running: true, readable: true, alerts, ...over });

describe('AnnonceListingAlertsPanelComponent', () => {
  let api: { list: ReturnType<typeof vi.fn>; ignore: ReturnType<typeof vi.fn> };
  let dialog: { open: ReturnType<typeof vi.fn> };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn> };
  let router: { navigate: ReturnType<typeof vi.fn> };
  let unpublisher: { unpublish: ReturnType<typeof vi.fn> };

  function create(v: ListingAlertView) {
    api.list.mockReturnValue(of(v));
    const fixture = TestBed.createComponent(AnnonceListingAlertsPanelComponent);
    fixture.componentRef.setInput('annonceId', 7);
    fixture.detectChanges();
    return fixture;
  }

  const textOf = (fixture: { nativeElement: HTMLElement }) => (fixture.nativeElement.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const buttons = (fixture: { nativeElement: HTMLElement }) =>
    Array.from(fixture.nativeElement.querySelectorAll('button')).map(b => (b.textContent ?? '').trim());
  const click = (fixture: { nativeElement: HTMLElement }, label: string) =>
    Array.from(fixture.nativeElement.querySelectorAll('button')).find(b => (b.textContent ?? '').trim() === label)!.click();

  beforeEach(() => {
    api = { list: vi.fn(), ignore: vi.fn() };
    dialog = { open: vi.fn() };
    toast = { success: vi.fn(), error: vi.fn() };
    router = { navigate: vi.fn() };
    unpublisher = { unpublish: vi.fn() };
    TestBed.configureTestingModule({
      imports: [AnnonceListingAlertsPanelComponent],
      providers: [
        { provide: ListingAlertApiService, useValue: api },
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toast },
        { provide: Router, useValue: router },
        { provide: ListingAlertUnpublishService, useValue: unpublisher },
      ],
    });
  });

  it('reads every alert of the annonce, whatever its status', () => {
    create(view([]));
    expect(api.list).toHaveBeenCalledWith({ annonceId: 7, status: 'ALL' });
  });

  it('shows each open alert with its severity, its figures and the way to fix it', () => {
    const fixture = create(view([PRICE, PHOTOS, TWIN, FIELD, FIXED]));
    const text = textOf(fixture);
    expect(text).toContain('Alertes à traiter');
    expect(text).toContain('À corriger');
    expect(text).toContain('Prix hors fourchette');
    expect(text).toContain('1 950 000 MAD affichés ; fourchette du quartier (Malabata, 5 annonces comparables) : 620 000 MAD à 790 000 MAD.');
    expect(text).toContain('Cette annonce n’a aucune photo.');
    expect(text).toContain('Doublon probable de l’annonce n° 4 de votre agence.');
    expect(text).toContain('Mubawab : la surface.');
    expect(text).toContain('Aucune alerte ne modifie ni ne dépublie une annonce d’elle-même.');
    expect(buttons(fixture)).toEqual([
      'Corriger le prix', 'Ignorer', 'Ajouter des photos', 'Ignorer', 'Comparer', 'Ignorer', 'Corriger', 'Ignorer',
    ]);
    // Une alerte refermée par le contrôle ne reste pas à l'écran.
    expect(fixture.nativeElement.querySelectorAll('li')).toHaveLength(4);
  });

  it('leads to the edit page, to the photos tab, or to the other annonce', () => {
    const fixture = create(view([PRICE, PHOTOS, TWIN]));
    const tabs: string[] = [];
    fixture.componentInstance.openTab.subscribe(t => tabs.push(t));

    click(fixture, 'Corriger le prix');
    expect(router.navigate).toHaveBeenLastCalledWith(['/pro/annonces', 7, 'edit']);
    click(fixture, 'Ajouter des photos');
    expect(tabs).toEqual(['photos']);
    click(fixture, 'Comparer');
    expect(router.navigate).toHaveBeenLastCalledWith(['/pro/annonces', 4]);
  });

  // CA-AGT-049 : l'alerte propose de dépublier ; rien n'est retiré sans le clic et sa confirmation.
  it('offers to unpublish a property sold or let, and reads the annonce again once it is done', () => {
    const fixture = create(view([SOLD, QUIET]));
    const text = textOf(fixture);
    expect(text).toContain('Grave');
    expect(text).toContain('Ce bien est vendu ou loué et son annonce est encore publiée.');
    expect(text).toContain('À surveiller');
    expect(text).toContain('Aucune demande depuis 30 jours. Publiée le 12 nov. 2026.');
    expect(buttons(fixture)).toEqual(['Dépublier', 'Ignorer', 'Revoir l’annonce', 'Ignorer']);
    expect(unpublisher.unpublish).not.toHaveBeenCalled();

    let unpublished = 0;
    fixture.componentInstance.unpublished.subscribe(() => unpublished++);
    unpublisher.unpublish.mockReturnValue(of(true));
    api.list.mockReturnValue(of(view([])));
    click(fixture, 'Dépublier');
    fixture.detectChanges();

    expect(unpublisher.unpublish).toHaveBeenCalledWith(SOLD);
    expect(unpublished).toBe(1);
    expect(api.list).toHaveBeenCalledTimes(2);
  });

  it('changes nothing when the member gives up unpublishing', () => {
    const fixture = create(view([SOLD]));
    let unpublished = 0;
    fixture.componentInstance.unpublished.subscribe(() => unpublished++);
    unpublisher.unpublish.mockReturnValue(of(false));

    click(fixture, 'Dépublier');

    expect(unpublished).toBe(0);
    expect(api.list).toHaveBeenCalledTimes(1);
    expect(buttons(fixture)).toEqual(['Dépublier', 'Ignorer']);
  });

  it('says that nothing was found when the annonce has no alert', () => {
    const fixture = create(view([]));
    const text = textOf(fixture);
    expect(text).toContain('Aucune alerte de diffusion');
    expect(text).not.toContain('Alertes à traiter');
    expect(buttons(fixture)).toEqual([]);
  });

  it('says so when the agent is off, and promises no check', () => {
    const fixture = create(view([], { running: false }));
    const text = textOf(fixture);
    expect(text).toContain('L’agent de diffusion est éteint pour votre agence.');
    expect(text).toContain('Les annonces ne sont plus contrôlées');
    expect(text).not.toContain('Aucune alerte de diffusion');
  });

  it('keeps the alerts already raised readable when the agent is off', () => {
    const text = textOf(create(view([PRICE], { running: false })));
    expect(text).toContain('L’agent de diffusion est éteint pour votre agence.');
    expect(text).toContain('Prix hors fourchette');
  });

  it('tells an agent that the alerts of a colleague are not his to read', () => {
    const fixture = create(view([], { readable: false }));
    const text = textOf(fixture);
    expect(text).toContain('Les alertes de cette annonce sont visibles par son agent, un manager ou l’administrateur.');
    expect(text).not.toContain('Aucune alerte de diffusion');
    expect(buttons(fixture)).toEqual([]);
  });

  it('shows an ignored alert with its reason, who ignored it and when', () => {
    const text = textOf(create(view([IGNORED])));
    expect(text).toContain('Alertes ignorées');
    expect(text).toContain('Ignorée par Leïla Berrada le 30/12/2026');
    expect(text).toContain('Motif : Prix voulu par le propriétaire.');
    // Le contrôle a bien relevé quelque chose : l'écran ne dit pas le contraire.
    expect(text).toContain('Aucune alerte à traiter');
    expect(text).not.toContain('Le contrôle n’a rien relevé');
  });

  it('ignores an alert with the reason typed, then reads the list again', () => {
    const fixture = create(view([PRICE]));
    dialog.open.mockReturnValue({ closed: of('Prix voulu par le propriétaire.') });
    api.ignore.mockReturnValue(of(undefined));
    api.list.mockReturnValue(of(view([IGNORED])));
    let changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);

    click(fixture, 'Ignorer');
    fixture.detectChanges();

    expect(dialog.open).toHaveBeenCalledWith(ListingAlertIgnoreDialogComponent, expect.objectContaining({
      data: { title: 'Prix à plus de 40 % au-dessus du haut de la fourchette du quartier.' },
    }));
    expect(api.ignore).toHaveBeenCalledWith(31, 'Prix voulu par le propriétaire.');
    expect(toast.success).toHaveBeenCalledWith('Alerte ignorée. Le motif est gardé.');
    expect(changed).toBe(1);
    expect(api.list).toHaveBeenCalledTimes(2);
    expect(textOf(fixture)).toContain('Motif : Prix voulu par le propriétaire.');
    expect(buttons(fixture)).toEqual([]);
  });

  it('sends nothing when the dialog is closed without a reason', () => {
    const fixture = create(view([PRICE]));
    dialog.open.mockReturnValue({ closed: of(undefined) });
    click(fixture, 'Ignorer');
    expect(api.ignore).not.toHaveBeenCalled();
    expect(toast.success).not.toHaveBeenCalled();
  });

  it('shows what the server answered when it refuses, and reads the list again', () => {
    const fixture = create(view([PRICE]));
    dialog.open.mockReturnValue({ closed: of('Motif') });
    api.ignore.mockReturnValue(throwError(() => ({ error: { detail: 'ALERT_ALREADY_CLOSED: Cette alerte est déjà close.' } })));
    let changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);

    click(fixture, 'Ignorer');

    expect(toast.error).toHaveBeenCalledWith('Cette alerte est déjà close.');
    expect(toast.success).not.toHaveBeenCalled();
    expect(changed).toBe(0);
    expect(api.list).toHaveBeenCalledTimes(2);
  });

  it('offers to try again when the alerts cannot be read', () => {
    api.list.mockReturnValue(throwError(() => ({ status: 500 })));
    const fixture = TestBed.createComponent(AnnonceListingAlertsPanelComponent);
    fixture.componentRef.setInput('annonceId', 7);
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Les alertes n’ont pas pu être chargées.');

    api.list.mockReturnValue(of(view([PHOTOS])));
    click(fixture, 'Réessayer');
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Cette annonce n’a aucune photo.');
  });

  // CA-AGT-065 : l'écran ne dit jamais qu'une annonce est « publiée sur » un portail.
  it('never says that the annonce is published on a portal', () => {
    const text = textOf(create(view([PRICE, PHOTOS, TWIN, FIELD, IGNORED]))).toLowerCase();
    expect(text).not.toMatch(/publiée? sur/);
  });
});
