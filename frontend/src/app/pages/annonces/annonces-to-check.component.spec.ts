import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AnnoncesToCheckComponent } from './annonces-to-check.component';
import { AnnonceApiService, AnnonceResponse } from '../../services/annonce-api.service';
import { AnnonceMediaApiService } from '../../services/annonce-media-api.service';
import { AuthService } from '../../services/auth.service';

const annonce = (id: number, o: Partial<AnnonceResponse> = {}) =>
  ({ id, title: `Bien ${id}`, city: 'Tanger', type: 'SALE', category: 'RIAD', price: 300000, surface: 180, currency: 'MAD', status: 'DRAFT', toCheck: true, ...o }) as AnnonceResponse;
const double = annonce(44, { duplicateStatut: 'DOUBLON_CERTAIN', duplicateOfId: 27, duplicateSimilarity: 96.2, fraudScore: 0, fraudStatut: 'SAIN', price: 890000, surface: 61 });
const riad = annonce(46, { fraudScore: 60, fraudStatut: 'FRAUDULEUX', fraudAlertes: ['Prix au m² très bas'] });

describe('AnnoncesToCheckComponent', () => {
  let fixture: ComponentFixture<AnnoncesToCheckComponent>;
  let component: AnnoncesToCheckComponent;
  let role = 'MANAGER';
  const api = { list: vi.fn(), getById: vi.fn(), work: vi.fn(), checks: vi.fn(), update: vi.fn(), applyTransition: vi.fn(), overrideTrust: vi.fn() };
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  const button = (label: string) =>
    Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.trim().startsWith(label));

  const start = async (id?: number) => {
    await TestBed.configureTestingModule({
      imports: [AnnoncesToCheckComponent],
      providers: [
        provideRouter([]),
        { provide: AnnonceApiService, useValue: api },
        { provide: AnnonceMediaApiService, useValue: { content: vi.fn().mockReturnValue(of(new Blob())) } },
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(id ? { id } : {}) } } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(AnnoncesToCheckComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  };

  beforeEach(() => {
    role = 'MANAGER';
    vi.resetAllMocks();
    api.list.mockReturnValue(of({ content: [double, riad] }));
    api.work.mockReturnValue(of([]));
    api.getById.mockReturnValue(of(annonce(27, { title: 'Bien 27', price: 920000, surface: 61, status: 'DRAFT' as never })));
    api.checks.mockReturnValue(of({ fraud: { score: 0, statut: 'SAIN', alertes: [], pricePerM2: 16667 } }));
  });

  it('puts the two listings side by side and points at what differs', async () => {
    await start();
    expect(api.list).toHaveBeenCalledWith(expect.objectContaining({ toCheck: true }));
    expect(text()).toContain('96 %');
    expect(text()).toContain('L’autre, n° 27');
    const rows = component.compare(double, component.twin()!);
    expect(rows.find(r => r.label === 'Prix')!.differs).toBe(true);
    expect(rows.find(r => r.label === 'Surface')!.differs).toBe(false);
    expect(text()).not.toContain('Corriger les chiffres');
  });

  it('opens the listing asked for by the link', async () => {
    await start(46);
    expect(text()).toContain('60 sur 100');
    expect(text()).toContain('Prix au m² très bas');
    expect(api.getById).not.toHaveBeenCalled();
  });

  it('computes the score again while the price is corrected, then leaves the list once it is normal', async () => {
    vi.useFakeTimers();
    await start(46);
    expect(button('Enregistrer')!.disabled).toBe(true);
    component.price = '3000000';
    component.onEdit();
    vi.advanceTimersByTime(400);
    fixture.detectChanges();
    expect(api.checks).toHaveBeenCalledWith(expect.objectContaining({ price: 3000000, surface: 180, type: 'SALE', category: 'RIAD' }));
    expect(text()).toContain('0 sur 100');
    expect(text()).toContain('Aucune anomalie');

    api.update.mockReturnValue(of(annonce(46, { price: 3000000 })));
    component.saveFigures();
    expect(api.update).toHaveBeenCalledWith(46, { price: 3000000, surface: 180 });
    expect(component.list()!.map(a => a.id)).toEqual([44]);
    vi.useRealTimers();
  });

  it('keeps the listing when the corrected price is still suspicious', async () => {
    await start(46);
    api.checks.mockReturnValue(of({ fraud: { score: 35, statut: 'SUSPECT', alertes: ['Encore bas'], pricePerM2: 1900 } }));
    api.update.mockReturnValue(of(annonce(46, { price: 342000 })));
    component.price = '342000';
    component.saveFigures();
    expect(component.list()!.find(a => a.id === 46)).toMatchObject({ fraudScore: 35, price: 342000 });
  });

  it('archives the duplicate and frees the other one', async () => {
    api.list.mockReturnValue(of({ content: [double, annonce(27, { duplicateStatut: 'DOUBLON_CERTAIN', duplicateOfId: 44, duplicateSimilarity: 96 }), riad] }));
    api.applyTransition.mockReturnValue(of({}));
    await start();
    button('Archiver celle-ci')!.click();
    expect(api.applyTransition).toHaveBeenCalledWith(44, 'ANN_T_ARCHIVE');
    expect(component.list()!.map(a => a.id)).toEqual([46]);
  });

  it('asks a manager for a reason before approving', async () => {
    await start(46);
    expect(button('Valider malgré tout')!.disabled).toBe(true);
    component.reason = 'Vente entre proches';
    api.overrideTrust.mockReturnValue(of({}));
    component.approve();
    expect(api.overrideTrust).toHaveBeenCalledWith(46, 'Vente entre proches');
    expect(component.list()!.map(a => a.id)).toEqual([44]);
  });

  it('does not offer the approval to an agent', async () => {
    role = 'AGENT';
    await start();
    expect(button('Valider malgré tout')).toBeUndefined();
    expect(text()).toContain('Un manager peut la valider');
  });

  it('says so when nothing is left, when loading fails, and when the other listing is gone', async () => {
    api.getById.mockReturnValue(throwError(() => ({ status: 404 })));
    await start();
    expect(text()).toContain('n’existe plus');
    api.list.mockReturnValue(of({ content: [] }));
    component.load();
    fixture.detectChanges();
    expect(text()).toContain('Rien à vérifier');
    api.list.mockReturnValue(throwError(() => new Error('500')));
    component.load();
    fixture.detectChanges();
    expect(text()).toContain('n’ont pas pu être chargées');
  });
});
