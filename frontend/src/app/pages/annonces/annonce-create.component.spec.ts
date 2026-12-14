import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { AnnonceCreateComponent } from './annonce-create.component';
import { AnnonceApiService } from '../../services/annonce-api.service';
import {
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';

describe('AnnonceCreateComponent', () => {
  let component: AnnonceCreateComponent;
  let fixture: ComponentFixture<AnnonceCreateComponent>;
  let annonceApiService: AngularVitestPartialMock<AnnonceApiService>;

  beforeEach(async () => {
    const annonceApiServiceSpy = {
      getById: vi.fn().mockName('AnnonceApiService.getById'),
      create: vi.fn().mockName('AnnonceApiService.create'),
      update: vi.fn().mockName('AnnonceApiService.update')};
    annonceApiServiceSpy.getById.mockReturnValue(of(undefined as any));
    annonceApiServiceSpy.create.mockReturnValue(of(undefined as any));
    annonceApiServiceSpy.update.mockReturnValue(of(undefined as any));

    await TestBed.configureTestingModule({
      imports: [
        RouterTestingModule,
        FormsModule, // required because template uses [(ngModel)] for photo URL input
        ReactiveFormsModule,
        NoopAnimationsModule,
        AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: annonceApiServiceSpy },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              paramMap: {
                get: () => null}}}},
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]}).compileComponents();

    annonceApiService = TestBed.inject(
      AnnonceApiService
    ) as AngularVitestPartialMock<AnnonceApiService>;
    fixture = TestBed.createComponent(AnnonceCreateComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should not call getById when no id is present in route', () => {
    expect(annonceApiService.getById).not.toHaveBeenCalled();
    expect(component.isEditMode).toBe(false);
  });

  it('has no step asking agents to type JSON: four steps, and the photos step creates the listing', () => {
    expect(component.stages().map(st => st.label)).toEqual(['Infos de base', 'Localisation', 'Caractéristiques', 'Photos']);
    expect(fixture.nativeElement.textContent).not.toContain('JSON');

    component.step1FormGroup.patchValue({ title: 'Appartement Malabata', description: 'Trois pièces lumineux, vue mer.', category: 'APARTMENT', annonceType: 'SALE' });
    component.step2FormGroup.patchValue({ city: 'Tanger', address: 'Malabata', surface: 82, price: 1150000 });
    component.activeStepIndex.set(3);
    fixture.detectChanges();
    const buttons = Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[];
    const create = buttons.find(b => (b.textContent ?? '').includes('Créer l\'annonce'));
    expect(create).toBeTruthy();
    create!.click();

    expect(annonceApiService.create).toHaveBeenCalledTimes(1);
    const request = annonceApiService.create.mock.calls[0][0];
    expect(request).not.toHaveProperty('rulesJson');
  });
});

describe('AnnonceCreateComponent features step', () => {
  it('sends only the declared features and hides rooms for land', async () => {
    const create = vi.fn().mockReturnValue(of({ id: 1 } as any));
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, FormsModule, ReactiveFormsModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create, update: vi.fn() } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    const c = f.componentInstance;
    f.detectChanges();

    c.step1FormGroup.patchValue({ title: 'Terrain constructible', category: 'LAND', annonceType: 'SALE' });
    expect(c.showRooms).toBe(false);
    c.stepFeaturesGroup.patchValue({ rooms: 5, landSurface: 800, floor: null });
    c.toggleFeature('jardin', true);
    c.createAnnonce();

    const req = create.mock.calls[0][0];
    expect(req.rooms).toBeUndefined();
    expect(req.landSurface).toBe(800);
    expect(req.features).toEqual(['jardin']);
    expect(req.furnished).toBeUndefined();
  });

  it('sends rental conditions as structured values only for a rental, never JSON text', async () => {
    const create = vi.fn().mockReturnValue(of({ id: 2 } as any));
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, FormsModule, ReactiveFormsModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create, update: vi.fn() } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    const c = f.componentInstance;
    f.detectChanges();

    c.step1FormGroup.patchValue({ title: 'Appartement à louer', category: 'APARTMENT', annonceType: 'RENT' });
    c.stepFeaturesGroup.patchValue({ petsAllowed: 'no', depositMonths: 2, availableFrom: '2027-03-01' });
    c.createAnnonce();
    const rent = create.mock.calls[0][0];
    expect(rent.rulesJson).toMatchObject({ petsAllowed: false, depositMonths: 2, availableFrom: '2027-03-01' });
    expect(rent.rulesJson.smokingAllowed).toBeNull();

    c.step1FormGroup.patchValue({ annonceType: 'SALE' });
    c.createAnnonce();
    expect(create.mock.calls[1][0].rulesJson).toBeUndefined();
  });

  it('sends video and 3D tour links, refuses a link that cannot be embedded, and sends nothing when empty', async () => {
    const create = vi.fn().mockReturnValue(of({ id: 3 } as any));
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, FormsModule, ReactiveFormsModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create, update: vi.fn() } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    const c = f.componentInstance;
    f.detectChanges();
    c.step1FormGroup.patchValue({ title: 'Villa', category: 'VILLA', annonceType: 'SALE' });

    c.createAnnonce();
    expect(create.mock.calls[0][0].videoUrl).toBeUndefined();
    expect(create.mock.calls[0][0].virtualTourUrl).toBeUndefined();

    c.step3FormGroup.patchValue({ videoUrl: 'https://evil.example.com/v', virtualTourUrl: 'https://my.matterport.com/show/?m=x' });
    expect(c.step3FormGroup.get('videoUrl')!.invalid).toBe(true);
    expect(c.step3FormGroup.get('virtualTourUrl')!.invalid).toBe(false);

    c.step3FormGroup.patchValue({ videoUrl: 'https://www.youtube.com/watch?v=abc12345' });
    expect(c.step3FormGroup.get('videoUrl')!.invalid).toBe(false);
    c.createAnnonce();
    expect(create.mock.calls[1][0]).toMatchObject({
      videoUrl: 'https://www.youtube.com/watch?v=abc12345',
      virtualTourUrl: 'https://my.matterport.com/show/?m=x',
    });
  });

  it('sends the chosen map point with its precision, and lets the agent pick a geocoded address', async () => {
    const create = vi.fn().mockReturnValue(of({ id: 3 } as any));
    const geocode = vi.fn().mockReturnValue(of([{ label: 'Maârif, Casablanca', latitude: 33.5731, longitude: -7.5898, district: 'Maârif' }]));
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, FormsModule, ReactiveFormsModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create, update: vi.fn(), geocode } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    const c = f.componentInstance;
    f.detectChanges();

    c.step1FormGroup.patchValue({ title: 'Appartement Maârif', category: 'APARTMENT', annonceType: 'SALE' });
    c.step2FormGroup.patchValue({ city: 'Casablanca', address: 'Maârif' });
    c.createAnnonce();
    expect(create.mock.calls[0][0].latitude).toBeUndefined(); // pas de point : rien d'envoyé

    c.locateAddress();
    expect(geocode).toHaveBeenCalledWith('Maârif', 'Casablanca');
    expect(c.candidates).toHaveLength(1);
    c.chooseCandidate(c.candidates[0]);
    expect(c.candidates).toHaveLength(0);
    expect(c.step2FormGroup.value.district).toBe('Maârif');
    c.createAnnonce();
    expect(create.mock.calls[1][0]).toMatchObject({ latitude: 33.5731, longitude: -7.5898, locationPrecision: 'APPROXIMATE' });

    c.step2FormGroup.patchValue({ locationPrecision: 'EXACT' });
    c.createAnnonce();
    expect(create.mock.calls[2][0].locationPrecision).toBe('EXACT');
  });

  it('saves a draft without leaving the wizard so photos can be imported, then finishes on the sheet', async () => {
    const create = vi.fn().mockReturnValue(of({ id: 11 } as any));
    const update = vi.fn().mockReturnValue(of({ id: 11 } as any));
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, FormsModule, ReactiveFormsModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create, update, geocode: vi.fn() } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    const c = f.componentInstance;
    const navigate = vi.spyOn((c as any).router, 'navigate').mockResolvedValue(true);
    f.detectChanges();

    // étapes incomplètes : rien n'est enregistré
    c.saveDraftForMedia();
    expect(create).not.toHaveBeenCalled();

    c.step1FormGroup.patchValue({ title: 'Villa avec piscine', category: 'VILLA', annonceType: 'SALE' });
    c.saveDraftForMedia();
    expect(create).toHaveBeenCalledTimes(1);
    expect(c.annonceId).toBe(11);
    expect(c.savedDraft).toBe(true);
    expect(navigate).not.toHaveBeenCalled();

    // la suite met à jour le même brouillon et ouvre la fiche
    c.onSubmit();
    expect(update).toHaveBeenCalledWith(11, expect.any(Object));
    expect(navigate).toHaveBeenCalledWith(['/pro/annonces', 11]);
  });

  it('names the emptied characteristics on update so the server clears them, and empties the district', async () => {
    const create = vi.fn().mockReturnValue(of({ id: 12 } as any));
    const update = vi.fn().mockReturnValue(of({ id: 12 } as any));
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, FormsModule, ReactiveFormsModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create, update, geocode: vi.fn() } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    const c = f.componentInstance;
    vi.spyOn((c as any).router, 'navigate').mockResolvedValue(true);
    f.detectChanges();
    c.step1FormGroup.patchValue({ title: 'Appartement', category: 'APARTMENT', annonceType: 'SALE' });
    c.stepFeaturesGroup.patchValue({ rooms: 4, furnished: 'yes' });
    c.saveDraftForMedia();
    expect(create.mock.calls[0][0].clearFields).toBeUndefined();

    c.stepFeaturesGroup.patchValue({ rooms: null, furnished: '' });
    c.step2FormGroup.patchValue({ district: '' });
    c.onSubmit();
    const req = update.mock.calls[0][1];
    expect(req.clearFields).toEqual(expect.arrayContaining(['rooms', 'furnished']));
    expect(req.rooms).toBeUndefined();
    expect(req.district).toBe('');
  });

  it('proposes only what the photos show and is not already declared, and applies it on request', async () => {
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, FormsModule, ReactiveFormsModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create: vi.fn(), update: vi.fn(), geocode: vi.fn() } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const c = TestBed.createComponent(AnnonceCreateComponent).componentInstance;
    c.initForms();
    c.step1FormGroup.patchValue({ category: 'APARTMENT' });
    c.toggleFeature('balcon', true);
    expect(c.hasSuggestions).toBe(false);

    c.onVisionProfile({
      equipements: [{ label: 'Piscine', photos: 2 }, { label: 'Balcon', photos: 1 }, { label: 'Canapé', photos: 3 }],
      etat_general: 'bon_etat', meuble: true,
    } as any);
    expect(c.suggestedFeatures).toEqual(['piscine']); // balcon déjà déclaré, canapé n'est pas un équipement
    expect(c.suggestedCondition).toBe('bon_etat');
    expect(c.suggestedFurnished).toBe('yes');
    expect(c.selectedFeatures.has('piscine')).toBe(false); // rien de coché d'office

    c.applySuggestions();
    expect(c.selectedFeatures.has('piscine')).toBe(true);
    expect(c.stepFeaturesGroup.value.propertyCondition).toBe('bon_etat');
    expect(c.stepFeaturesGroup.value.furnished).toBe('yes');
    expect(c.hasSuggestions).toBe(false);
  });
});
