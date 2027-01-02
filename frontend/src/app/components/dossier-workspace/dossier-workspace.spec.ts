import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService, DsToastService } from '../../design-system';
import { AgencyAccessService } from '../../services/agency-access.service';
import { BuyerMatch } from '../../services/annonce-buyer-matches-api.service';
import { DossierApiService } from '../../services/dossier-api.service';
import { DossierMatch, DossierMatchesResponse, DossierMatchingApiService, DossierSearchCriteria } from '../../services/dossier-matching-api.service';
import { DossierNotesComponent, NOTES_IDLE_MS } from './dossier-notes.component';
import { DossierProjectComponent } from './dossier-project.component';
import { DossierPropertiesComponent } from './dossier-properties.component';

const CRITERIA = {
  transactionTypes: ['SALE'], categories: ['APARTMENT'], cities: ['Tanger'], budgetMin: null, budgetMax: 1500000,
  surfaceMin: null, surfaceMax: null, furnished: null, equipments: [], acceptedConditions: [], roomsMin: 3, bedroomsMin: null,
  petsRequired: null, districts: [], centerLat: null, centerLng: null, maxDistanceKm: null,
} as DossierSearchCriteria;
const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => (b.getAttribute('aria-label') ?? b.textContent!).includes(label));

describe('DossierProjectComponent', () => {
  function create(criteria: DossierSearchCriteria | null, saved?: DossierSearchCriteria) {
    const dialogs = { open: vi.fn().mockReturnValue({ closed: of(saved) }) };
    TestBed.configureTestingModule({
      imports: [DossierProjectComponent],
      providers: [
        { provide: DossierMatchingApiService, useValue: { getCriteria: () => of(criteria) } },
        { provide: DsDialogService, useValue: dialogs },
      ],
    });
    const fixture = TestBed.createComponent(DossierProjectComponent);
    const seen: (DossierSearchCriteria | null)[] = [];
    fixture.componentInstance.criteriaChange.subscribe(c => seen.push(c));
    fixture.componentRef.setInput('dossierId', 5);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, seen, dialogs };
  }

  it('résume le projet et prévient la colonne des biens', () => {
    const { el, seen } = create(CRITERIA);
    expect(text(el)).toContain("Jusqu'à 1 500 000 MAD");
    expect(text(el)).toContain('Appartement, 3 pièces et plus');
    expect(seen).toEqual([CRITERIA]);
  });

  it('sans critère, invite à décrire le projet ; les critères enregistrés s’affichent aussitôt', () => {
    const { fixture, el, seen, dialogs } = create(null, CRITERIA);
    button(el, 'Décrire son projet')!.click();
    fixture.detectChanges();
    expect(dialogs.open.mock.calls[0][1].data).toEqual({ dossierId: 5 });
    expect(text(el)).toContain('Appartement');
    expect(seen).toEqual([null, CRITERIA]);
  });

  it('dossier précisé en Location : le projet est relu et la colonne des biens prévenue', () => {
    const { fixture, seen } = create(CRITERIA);
    const api = TestBed.inject(DossierMatchingApiService);
    const rent = { ...CRITERIA, transactionTypes: ['RENT'] } as DossierSearchCriteria;
    api.getCriteria = () => of(rent);
    fixture.componentRef.setInput('caseType', 'CRM_LEAD_RENT');
    fixture.detectChanges();
    expect(seen).toEqual([CRITERIA, rent]);
  });
});

describe('DossierNotesComponent', () => {
  const api = { updateNotes: vi.fn() };

  function create(readOnly = false) {
    api.updateNotes.mockReset().mockReturnValue(of({}));
    TestBed.configureTestingModule({
      imports: [DossierNotesComponent],
      providers: [
        { provide: DossierApiService, useValue: api },
        { provide: AgencyAccessService, useValue: { readOnly: () => readOnly, reason: () => '' } },
      ],
    });
    const fixture = TestBed.createComponent(DossierNotesComponent);
    fixture.componentRef.setInput('dossierId', 5);
    fixture.componentRef.setInput('notes', 'Financement validé.');
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('enregistre une fois, après une pause de frappe', () => {
    const fixture = create();
    fixture.componentInstance.type('Financement validé. É');
    fixture.componentInstance.type('Financement validé. Étage élevé.');
    expect(api.updateNotes).not.toHaveBeenCalled();
    vi.advanceTimersByTime(NOTES_IDLE_MS);
    expect(api.updateNotes).toHaveBeenCalledTimes(1);
    expect(api.updateNotes).toHaveBeenCalledWith(5, 'Financement validé. Étage élevé.');
    expect(fixture.componentInstance.stateLabel()).toBe('Enregistré');
  });

  it('enregistre en quittant l’écran, sans rien envoyer si rien n’a changé', () => {
    const a = create();
    a.destroy();
    expect(api.updateNotes).not.toHaveBeenCalled();
    TestBed.resetTestingModule();
    const b = create();
    b.componentInstance.type('Nouvelle note');
    b.destroy();
    expect(api.updateNotes).toHaveBeenCalledWith(5, 'Nouvelle note');
  });

  it('dit quand la note n’est pas enregistrée et garde le texte', () => {
    const fixture = create();
    api.updateNotes.mockReturnValue(throwError(() => ({ status: 500 })));
    fixture.componentInstance.type('À garder');
    fixture.componentInstance.save();
    expect(fixture.componentInstance.stateLabel()).toContain('Non enregistré');
    expect(fixture.componentInstance.text()).toBe('À garder');
  });

  it('un collègue qui écrit ne remplace pas une frappe en cours', () => {
    const fixture = create();
    fixture.componentInstance.type('Ma frappe');
    fixture.componentRef.setInput('notes', 'Texte du collègue');
    fixture.detectChanges();
    expect(fixture.componentInstance.text()).toBe('Ma frappe');
  });

  it('agence en lecture seule : le champ ne s’écrit pas', () => {
    const fixture = create(true);
    expect((fixture.nativeElement as HTMLElement).querySelector('textarea')!.readOnly).toBe(true);
  });
});

describe('DossierPropertiesComponent', () => {
  const bien = (annonceId: number, score: number): DossierMatch => ({
    annonceId, title: `Bien ${annonceId}`, city: 'Tanger', price: 1450000, currency: 'MAD', surface: 92, status: 'ACTIVE',
    score, reasons: ['Dans le budget'], alerts: ['Piscine : non trouvé'], photosAnalyzed: false, link: null,
  });
  const RESULT: DossierMatchesResponse = {
    scope: 'ALL', totalCandidates: 12, excluded: { ville: 3 }, criteriaUpdatedAt: null,
    matches: [bien(1, 94), bien(2, 88), bien(3, 81), bien(4, 70)],
  };
  const LINK = { id: 77, dossierId: 5, score: 94, status: 'SEEN', pitchedAt: null, replyIntent: null, visitAppointmentId: null } as unknown as BuyerMatch;
  const api = { matches: vi.fn(), choose: vi.fn(), readiness: vi.fn() };
  const toast = { error: vi.fn(), success: vi.fn(), info: vi.fn() };

  function create(criteria: DossierSearchCriteria | null | undefined) {
    api.matches.mockReset().mockReturnValue(of(RESULT));
    api.choose.mockReset().mockReturnValue(of(LINK));
    api.readiness.mockReset().mockReturnValue(of({ possible: true, missing: [] }));
    toast.error.mockReset();
    TestBed.configureTestingModule({
      imports: [DossierPropertiesComponent],
      providers: [provideRouter([]), { provide: DossierMatchingApiService, useValue: api }, { provide: DsToastService, useValue: toast }],
    });
    const fixture = TestBed.createComponent(DossierPropertiesComponent);
    fixture.componentRef.setInput('dossierId', 5);
    fixture.componentRef.setInput('clientName', 'Mounir Chaoui');
    fixture.componentRef.setInput('criteria', criteria);
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  it('montre les premiers biens avec score, raisons et manques, puis tous', () => {
    const { fixture, el } = create(CRITERIA);
    expect(text(el)).toContain('4 biens pour Mounir');
    expect(el.querySelectorAll('.pr-item').length).toBe(3);
    expect(text(el)).toContain('Dans le budget');
    expect(text(el)).toContain('Piscine : non trouvé');
    expect(text(el)).toContain('12 biens examinés. Écartés : 3 (ville)');
    expect(el.querySelector('.pr-item a')!.getAttribute('href')).toBe('/pro/annonces/1');
    button(el, 'Voir les 4 biens')!.click();
    fixture.detectChanges();
    expect(el.querySelectorAll('.pr-item').length).toBe(4);
  });

  it('critères relus, même identiques : les biens sont cherchés de nouveau', () => {
    const { fixture } = create(CRITERIA);
    expect(api.matches).toHaveBeenCalledTimes(1);
    fixture.componentRef.setInput('criteria', { ...CRITERIA });
    fixture.detectChanges();
    expect(api.matches).toHaveBeenCalledTimes(2);
  });

  it('sans projet : rien n’est cherché, et on dit quoi faire', () => {
    const { el } = create(null);
    expect(api.matches).not.toHaveBeenCalled();
    expect(text(el)).toContain('Décrivez d’abord son projet');
  });

  it('service indisponible : message et nouvel essai', () => {
    const { fixture, cmp, el } = create(null);
    api.matches.mockReturnValue(throwError(() => ({ status: 503 })));
    fixture.componentRef.setInput('criteria', CRITERIA);
    fixture.detectChanges();
    expect(text(el)).toContain('momentanément indisponible');
    api.matches.mockReturnValue(of(RESULT));
    cmp.retry();
    fixture.detectChanges();
    expect(text(el)).toContain('4 biens');
  });

  it('« Envoyer » et « Visite » retiennent le bien une fois, puis l’état se voit', () => {
    const { fixture, cmp, el } = create(CRITERIA);
    const wait = new Subject<BuyerMatch>();
    api.choose.mockReturnValue(wait);
    cmp.open(RESULT.matches[0], 'pitch');
    expect(api.choose).toHaveBeenCalledWith(5, 1);
    fixture.detectChanges();
    expect(button(el, 'Visite de Bien 2')!.disabled).toBe(true);

    const planned = vi.fn();
    cmp.visitPlanned.subscribe(planned);
    cmp.onSent({ ...RESULT.matches[0], link: LINK }, { outboundMessageId: 1, status: 'QUEUED', channel: 'WHATSAPP', pitchedAt: '2026-12-16T10:00:00', photosQueued: 0 });
    cmp.onPlanned(cmp.shown()[0], { appointmentId: 9, startTime: '', endTime: '', warnings: [] });
    cmp.busy.set(null);
    fixture.detectChanges();
    expect(text(el.querySelector<HTMLElement>('.pr-item')!)).toContain('Envoyé le 16');
    expect(text(el.querySelector<HTMLElement>('.pr-item')!)).toContain('Visite planifiée');
    expect(button(el, 'Visite de Bien 1')).toBeUndefined();
    expect(planned).toHaveBeenCalled();
  });

  it('bien qui ne convient plus : le dit, sans ouvrir le message', () => {
    const { cmp } = create(CRITERIA);
    api.choose.mockReturnValue(throwError(() => ({ status: 404, error: { detail: 'Ce bien ne correspond pas aux critères du client' } })));
    cmp.open(RESULT.matches[0], 'pitch');
    expect(toast.error).toHaveBeenCalledWith('Ce bien ne correspond pas aux critères du client');
    expect(cmp.panel()).toBeNull();
  });

  it('envoi impossible : dit ce qui manque et propose l’appel ou le lien, sans bouton « Envoyer »', () => {
    const { fixture, cmp, el } = create(null);
    api.readiness.mockReturnValue(of({ possible: false, missing: ['WhatsApp n’est pas relié à l’agence.'] }));
    api.matches.mockReturnValue(of({ ...RESULT, matches: [{ ...bien(1, 94), status: 'PUBLISHED' }, bien(2, 88)], excludedItems: [{ annonceId: 9, title: 'Villa Rabat', reason: 'ville' }] }));
    fixture.componentRef.setInput('clientPhone', '+33 6 12 34 56 78');
    fixture.componentRef.setInput('criteria', CRITERIA);
    fixture.detectChanges();
    expect(cmp.cannotSend()).toBe(true);
    expect(text(el)).toContain('WhatsApp n’est pas relié à l’agence.');
    expect(el.querySelector('.pr-blocked a')!.getAttribute('href')).toBe('tel:+33612345678');
    expect(button(el, 'Envoyer Bien 1')).toBeUndefined();
    expect(button(el, 'Copier le lien de Bien 1')).toBeDefined();
    expect(button(el, 'Copier le lien de Bien 2')).toBeUndefined();
    expect(button(el, 'Visite de Bien 2')).toBeDefined();
    expect(text(el.querySelector<HTMLElement>('.pr-excluded')!)).toContain('Villa Rabat : ville');
  });
});
