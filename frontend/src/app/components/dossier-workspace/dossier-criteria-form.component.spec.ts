import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';

import {
  DossierCriteriaFormComponent,
  criteriaToForm,
  emptyForm,
  exclusionSummary,
  formToCriteria,
  mergeSuggestion,
  projectSummary,
  scoreStatus,
  suggestionLines,
  validateCriteria,
} from './dossier-criteria-form.component';
import {
  CriteriaSuggestion,
  DossierMatchingApiService,
  DossierSearchCriteria,
} from '../../services/dossier-matching-api.service';
import { DsToastService } from '../../design-system';

const CRITERIA: DossierSearchCriteria = {
  transactionTypes: ['SALE'], categories: ['APARTMENT'], cities: ['Tanger', 'Tétouan'],
  budgetMin: 800000, budgetMax: 1200000, surfaceMin: 80, surfaceMax: null,
  furnished: true, equipments: ['piscine'], acceptedConditions: ['neuf'],
  roomsMin: null, bedroomsMin: null, petsRequired: null, districts: [],
  centerLat: null, centerLng: null, maxDistanceKm: null,
};

describe('conversion des critères', () => {
  it('formulaire -> critères', () => {
    const f = emptyForm();
    f.cities = ' Tanger, , Tétouan ';
    f.budgetMax = '1 200 000';
    f.surfaceMin = '80,5';
    f.furnished = 'no';
    expect(formToCriteria(f)).toEqual({
      transactionTypes: [], categories: [], cities: ['Tanger', 'Tétouan'], budgetMin: null,
      budgetMax: 1200000, surfaceMin: 80.5, surfaceMax: null, furnished: false, equipments: [],
      acceptedConditions: [], roomsMin: null, bedroomsMin: null, petsRequired: null, districts: [],
      centerLat: null, centerLng: null, maxDistanceKm: null,
    });
  });

  it('pièces, animal, quartiers et secteur', () => {
    const f = emptyForm();
    f.roomsMin = '3'; f.bedroomsMin = '2'; f.pets = 'yes'; f.districts = ' Malabata, ,Marshan ';
    f.centerLat = '35.76'; f.centerLng = '-5.83'; f.maxDistanceKm = '4';
    const c = formToCriteria(f);
    expect(c).toMatchObject({ roomsMin: 3, bedroomsMin: 2, petsRequired: true, districts: ['Malabata', 'Marshan'],
      centerLat: 35.76, centerLng: -5.83, maxDistanceKm: 4 });
    expect(formToCriteria(criteriaToForm(c))).toEqual(c);
    // Un point sans rayon n'est pas un secteur : rien n'est envoyé.
    f.maxDistanceKm = '';
    expect(formToCriteria(f)).toMatchObject({ centerLat: null, centerLng: null, maxDistanceKm: null });
    // Seuls pièces / animal / quartiers comptent comme critère.
    const only = emptyForm(); only.pets = 'yes';
    expect(validateCriteria(formToCriteria(only))).toBeNull();
    expect(validateCriteria({ ...c, roomsMin: 2.5 })).toContain('entiers');
  });

  it('aller-retour', () => {
    expect(formToCriteria(criteriaToForm(CRITERIA))).toEqual(CRITERIA);
    expect(criteriaToForm({ ...CRITERIA, furnished: null }).furnished).toBe('any');
  });

  it('validation', () => {
    expect(validateCriteria(formToCriteria(emptyForm()))).toBe('Renseignez au moins un critère.');
    expect(validateCriteria({ ...CRITERIA, budgetMin: 2000000 })).toContain('budget minimum');
    expect(validateCriteria({ ...CRITERIA, surfaceMax: 50 })).toContain('surface minimum');
    expect(validateCriteria({ ...CRITERIA, budgetMax: -1, budgetMin: null })).toContain('positifs');
    expect(validateCriteria(CRITERIA)).toBeNull();
  });

  it('score et exclusions', () => {
    expect(scoreStatus(85)).toBe('success');
    expect(scoreStatus(65)).toBe('info');
    expect(scoreStatus(40)).toBe('warning');
    expect(exclusionSummary({ ville: 3, budget: 0 })).toBe('Écartés : 3 (ville)');
    expect(exclusionSummary({})).toBeNull();
  });
});

const SUGGESTION: CriteriaSuggestion = {
  suggestion: { cities: ['Tanger'], budgetMax: 1200000, furnished: true, equipments: ['parking'] },
  evidence: { cities: 'à Tanger', budgetMax: '120 millions max', furnished: 'meublé', equipments: 'avec parking' },
  engine: 'openai',
  notesUsed: 1,
  messagesUsed: 3,
};

describe('projet du client en quelques lignes', () => {
  it('ne montre que ce qui est renseigné', () => {
    const lines = projectSummary({ ...CRITERIA, roomsMin: 3, districts: ['Malabata'], petsRequired: true });
    const flat = lines.map((l) => `${l.label} : ${l.value}`.replace(/\s/g, ' '));
    expect(flat).toEqual([
      'Budget : 800 000 à 1 200 000 MAD',
      'Bien : Appartement, 3 pièces et plus, À partir de 80 m²',
      'Projet : Achat',
      'Villes : Tanger, Tétouan',
      'Quartiers : Malabata',
      'Souhaits : Piscine, Meublé, Animal accepté',
      'État accepté : Neuf',
    ]);
    expect(projectSummary(formToCriteria(emptyForm()))).toEqual([]);
  });
});

describe('suggestion de critères', () => {
  it('lignes lisibles avec la citation du client', () => {
    const lines = suggestionLines(SUGGESTION);
    expect(lines.map((l) => l.field)).toEqual(['cities', 'budgetMax', 'furnished', 'equipments']);
    const budget = lines.find((l) => l.field === 'budgetMax')!;
    expect(budget.label).toBe('Budget maximum');
    expect(budget.value.replace(/\s/g, ' ')).toBe('1 200 000 MAD');
    expect(budget.evidence).toBe('120 millions max');
  });

  it("complète le formulaire sans rien effacer", () => {
    const form = criteriaToForm({ ...CRITERIA, equipments: ['piscine'], furnished: null });
    const merged = mergeSuggestion(form, { ...SUGGESTION.suggestion, cities: ['Tanger', 'Asilah'] });
    expect(merged.cities).toBe('Tanger, Tétouan, Asilah');
    expect(merged.equipments).toEqual(['piscine', 'parking']);
    expect(merged.budgetMax).toBe('1200000');
    expect(merged.budgetMin).toBe('800000');       // conservé
    expect(merged.furnished).toBe('yes');
    expect(merged.categories).toEqual(['APARTMENT']); // conservé
  });
});

describe('DossierCriteriaFormComponent', () => {
  let fixture: ComponentFixture<DossierCriteriaFormComponent>;
  let api: Record<string, ReturnType<typeof vi.fn>>;
  let toast: Record<string, ReturnType<typeof vi.fn>>;

  async function create(criteria: DossierSearchCriteria | null) {
    api = {
      getCriteria: vi.fn().mockReturnValue(of(criteria)),
      saveCriteria: vi.fn().mockImplementation((_id, c) => of(c)),
      suggestCriteria: vi.fn().mockReturnValue(of(SUGGESTION)),
    };
    toast = { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [DossierCriteriaFormComponent],
      providers: [
        provideRouter([]),
        { provide: DossierMatchingApiService, useValue: api },
        { provide: DsToastService, useValue: toast },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(DossierCriteriaFormComponent);
    fixture.componentRef.setInput('dossierId', 5);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('avec critères : formulaire prérempli', async () => {
    await create(CRITERIA);
    expect(fixture.componentInstance.form.cities).toBe('Tanger, Tétouan');
  });

  it('refuse un formulaire vide sans appeler le serveur', async () => {
    await create(null);
    fixture.componentInstance.saveAndSearch();
    expect(fixture.componentInstance.formError()).toBe('Renseignez au moins un critère.');
    expect(api['saveCriteria']).not.toHaveBeenCalled();
  });

  it('choisir une puce ne valide pas le formulaire', async () => {
    const el = await create(null);
    const puce = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.includes('Appartement'))!;
    puce.click();
    expect(fixture.componentInstance.form.categories).toEqual(['APARTMENT']);
    expect(puce.type).toBe('button');
    expect(api['saveCriteria']).not.toHaveBeenCalled();
  });

  it('enregistre puis prévient la fiche', async () => {
    await create(null);
    const c = fixture.componentInstance;
    c.toggle(c.form.categories, 'HOUSE');
    c.form.budgetMax = '900000';
    const saved = vi.fn();
    c.saved.subscribe(saved);
    c.saveAndSearch();
    expect(saved).toHaveBeenCalledWith(expect.objectContaining({ budgetMax: 900000 }));
    expect(api['saveCriteria']).toHaveBeenCalledWith(5, expect.objectContaining({ categories: ['HOUSE'], budgetMax: 900000 }));
  });

  it('suggère, affiche les citations puis applique sans enregistrer', async () => {
    const el = await create(null);
    const c = fixture.componentInstance;
    c.suggest();
    fixture.detectChanges();
    const box = el.querySelector('[data-testid="dm-suggestion"]')?.textContent ?? '';
    expect(box).toContain('Tanger');
    expect(box).toContain('120 millions max');
    expect(box).toContain('3 message(s)');

    c.applySuggestion();
    expect(c.form.cities).toBe('Tanger');
    expect(c.form.furnished).toBe('yes');
    expect(c.suggestion()).toBeNull();
    expect(api['saveCriteria']).not.toHaveBeenCalled();
  });

  it('dossier sans note ni message', async () => {
    await create(null);
    api['suggestCriteria'].mockReturnValue(throwError(() => ({ status: 400 })));
    fixture.componentInstance.suggest();
    expect(toast['info']).toHaveBeenCalledWith("Ce dossier n'a encore ni note ni message du client");
  });
});
