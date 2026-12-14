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
});
