import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { ConfirmDeleteDialogComponent } from '../components/confirm-delete-dialog.component';
import { DsDialogService, DsToastService } from '../design-system';
import { AnnonceApiService } from './annonce-api.service';
import { ListingAlert } from './listing-alert-api.service';
import { ListingAlertUnpublishService, UNPUBLISH_COMMENT } from './listing-alert-unpublish.service';

const SOLD: ListingAlert = {
  id: 37, annonceId: 7, annonceTitle: 'Duplex, Marshan', kind: 'SOLD_STILL_PUBLISHED', severity: 'HIGH', status: 'OPEN',
  detectedAt: '2027-01-01T03:30:00', detail: { dossierId: 12 },
};

const plain = (s: string) => s.replace(/[\u00a0\u202f]/g, ' ');

describe('ListingAlertUnpublishService', () => {
  let service: ListingAlertUnpublishService;
  let annonces: { applyTransition: ReturnType<typeof vi.fn> };
  let dialog: { open: ReturnType<typeof vi.fn> };
  let toast: { success: ReturnType<typeof vi.fn>; error: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    annonces = { applyTransition: vi.fn() };
    dialog = { open: vi.fn() };
    toast = { success: vi.fn(), error: vi.fn() };
    TestBed.configureTestingModule({
      providers: [
        { provide: AnnonceApiService, useValue: annonces },
        { provide: DsDialogService, useValue: dialog },
        { provide: DsToastService, useValue: toast },
      ],
    });
    service = TestBed.inject(ListingAlertUnpublishService);
  });

  const run = (alert: ListingAlert) => {
    const seen: boolean[] = [];
    service.unpublish(alert).subscribe(done => seen.push(done));
    return seen;
  };

  // CA-AGT-049 : dépublier se confirme, puis passe par la suspension habituelle de l'annonce.
  it('asks before unpublishing, then suspends the annonce and says so', () => {
    dialog.open.mockReturnValue({ closed: of(true) });
    annonces.applyTransition.mockReturnValue(of({ id: 7, status: 'SUSPENDED' }));

    expect(run(SOLD)).toEqual([true]);

    const [component, config] = dialog.open.mock.calls[0];
    expect(component).toBe(ConfirmDeleteDialogComponent);
    expect(plain(config.data.title)).toBe('Dépublier cette annonce ?');
    expect(plain(config.data.message)).toBe('« Duplex, Marshan » (n° 7) sera retirée du prochain flux vers Mubawab et Avito. Vous pourrez la republier.');
    expect(config.data.confirmLabel).toBe('Dépublier');
    expect(config.data.cancelLabel).toBe('Laisser publiée');
    expect(annonces.applyTransition).toHaveBeenCalledWith(7, 'ANN_T_SUSPEND', 'OWNER_PAUSE', UNPUBLISH_COMMENT);
    expect(toast.success).toHaveBeenCalledWith('Annonce dépubliée. Elle sort du prochain flux.');
  });

  it('names the annonce by its number when it has no title', () => {
    dialog.open.mockReturnValue({ closed: of(false) });
    run({ ...SOLD, annonceTitle: null });
    expect(plain(dialog.open.mock.calls[0][1].data.message)).toContain('L’annonce n° 7 sera retirée du prochain flux');
  });

  it('leaves the annonce published when the member gives up', () => {
    dialog.open.mockReturnValue({ closed: of(undefined) });
    expect(run(SOLD)).toEqual([false]);
    expect(annonces.applyTransition).not.toHaveBeenCalled();
    expect(toast.success).not.toHaveBeenCalled();
  });

  it('says what the server answered when it refuses', () => {
    dialog.open.mockReturnValue({ closed: of(true) });
    annonces.applyTransition.mockReturnValue(throwError(() => ({ error: { detail: 'SUBSCRIPTION_READ_ONLY: Agence en lecture seule.' } })));
    expect(run(SOLD)).toEqual([false]);
    expect(toast.error).toHaveBeenCalledWith('Agence en lecture seule.');
    expect(toast.success).not.toHaveBeenCalled();
  });

  it('does nothing for a feed alert, which has no annonce', () => {
    expect(run({ ...SOLD, kind: 'FEED_STALE', annonceId: null })).toEqual([false]);
    expect(dialog.open).not.toHaveBeenCalled();
  });
});
