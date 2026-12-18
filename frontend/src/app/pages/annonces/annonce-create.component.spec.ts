import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';

import { AnnonceCreateComponent } from './annonce-create.component';
import { AnnonceApiService } from '../../services/annonce-api.service';
import { AnnonceMediaApiService } from '../../services/annonce-media-api.service';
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

  it('goes step by step, refuses to advance with a missing field, and comes back with what was typed', () => {
    const page = fixture.nativeElement as HTMLElement;
    const title = () => page.querySelector('h2')!.textContent!.trim();
    const click = (name: string) => {
      const b = Array.from(page.querySelectorAll('button')).find(x => x.textContent!.trim() === name);
      if (!b) throw new Error(`Bouton absent : ${name}`);
      b.click();
      fixture.detectChanges();
    };
    expect(title()).toBe('1. Infos de base');
    expect(page.textContent).toContain('Vérifications');
    expect(page.textContent).not.toContain('JSON');

    click('Suivant');
    expect(title()).toBe('1. Infos de base');
    expect(page.textContent).toContain('Titre est requis');

    component.step1FormGroup.patchValue({ title: 'Appartement Malabata', category: 'APARTMENT', annonceType: 'SALE' });
    click('Suivant');
    expect(title()).toBe('2. Localisation');
    component.step2FormGroup.patchValue({ city: 'Tanger', address: 'Malabata', surface: 82, price: -1 });
    click('Suivant');
    expect(title()).toBe('2. Localisation');
    component.step2FormGroup.patchValue({ price: 1150000 });
    click('Suivant');
    expect(title()).toBe('3. Caractéristiques');
    click('Suivant');
    expect(title()).toBe('4. Photos');
    click('Suivant');
    expect(title()).toBe('5. Description et publication');

    click('Infos de base');
    expect(title()).toBe('1. Infos de base');
    expect(component.step1FormGroup.value.title).toBe('Appartement Malabata');
    click('Description et publication');
    click('Enregistrer le brouillon');
    expect(annonceApiService.create).toHaveBeenCalledTimes(1);
    expect(annonceApiService.create.mock.calls[0][0]).toMatchObject({ city: 'Tanger', price: 1150000 });
    expect(annonceApiService.create.mock.calls[0][0]).not.toHaveProperty('rulesJson');
  });

  it('opens the step of the field the server refuses', () => {
    component.step1FormGroup.patchValue({ title: 'Villa', category: 'VILLA', annonceType: 'SALE' });
    component.goToStep(4);
    expect(component.step()).toBe(4);
    annonceApiService.create.mockReturnValue(throwError(() => ({ status: 400, error: { errors: [{ field: 'city', message: 'Ville inconnue' }] } })));
    component.onSubmit();
    fixture.detectChanges();
    expect(component.step()).toBe(1);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Ville inconnue');
  });
});

describe('AnnonceCreateComponent features step', () => {
  /** Formulaire neuf, serveur simulé (l'annonce créée porte le n° 11). */
  async function setup() {
    const create = vi.fn().mockReturnValue(of({ id: 11 } as any));
    const update = vi.fn().mockReturnValue(of({ id: 11 } as any));
    const checks = vi.fn().mockReturnValue(of({}));
    const suggest = vi.fn();
    const transition = vi.fn().mockReturnValue(of({} as any));
    const upload = vi.fn().mockReturnValue(of([]));
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById: vi.fn(), create, update, checks, suggestDescription: suggest, applyTransition: transition, geocode: vi.fn() } },
        { provide: AnnonceMediaApiService, useValue: { upload, status: vi.fn().mockReturnValue(of({ status: 'EMPTY', media: [], total: 0, done: 0, failed: 0, rejected: 0, result: null })) } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => null } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    const c = f.componentInstance;
    const navigate = vi.spyOn((c as any).router, 'navigate').mockResolvedValue(true);
    f.detectChanges();
    return { f, c, create, update, checks, suggest, transition, upload, navigate };
  }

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

  it('saves a draft with the first photos, even without a title, then finishes on the same listing', async () => {
    const { c, create, update, upload, navigate } = await setup();
    const files = [new File(['a'], 'salon.jpg', { type: 'image/jpeg' }), new File(['b'], 'plan.pdf', { type: 'application/pdf' })];
    c.onPhotoFiles({ target: { files, value: 'x' } } as unknown as Event);

    expect(create.mock.calls[0][0].title).toMatch(/^Nouvelle annonce du /);
    expect(upload).toHaveBeenCalledWith(11, [files[0]]);
    expect(c.annonceId).toBe(11);
    expect(navigate).not.toHaveBeenCalled();

    // Sans titre, rien n'est terminé.
    c.onSubmit();
    expect(update).not.toHaveBeenCalled();
    c.step1FormGroup.patchValue({ title: 'Villa avec piscine', category: 'VILLA', annonceType: 'SALE' });
    c.onSubmit();
    expect(create).toHaveBeenCalledTimes(1);
    expect(update).toHaveBeenCalledWith(11, expect.objectContaining({ title: 'Villa avec piscine' }));
    expect(navigate).toHaveBeenCalledWith(['/pro/annonces', 11]);
  });

  it('does not create a second draft when the photos fail to upload', async () => {
    const { c, create, upload } = await setup();
    upload.mockReturnValue(throwError(() => ({ error: { detail: 'FILE_TOO_BIG: photo trop lourde' } })));
    const event = () => ({ target: { files: [new File(['a'], 'salon.jpg', { type: 'image/jpeg' })], value: 'x' } }) as unknown as Event;
    c.onPhotoFiles(event());
    expect(c.uploading).toBe(false);
    expect(c.annonceId).toBe(11);
    c.onPhotoFiles(event());
    expect(create).toHaveBeenCalledTimes(1);
  });

  it('checks fraud and duplicates while typing, and blocks publishing when they say so', async () => {
    vi.useFakeTimers();
    const { c, f, checks } = await setup();
    const text = () => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
    checks.mockReturnValue(of({ fraud: { score: 60, statut: 'FRAUDULEUX', alertes: ['Prix au m² très bas'], pricePerM2: 150 }, duplicate: { annonceId: null } }));
    c.step1FormGroup.patchValue({ title: 'Appartement Marshan', annonceType: 'SALE', category: 'APARTMENT' });
    c.step2FormGroup.patchValue({ price: 16800, surface: 112, city: 'Tanger' });
    c.goToStep(4);
    vi.advanceTimersByTime(800);
    f.detectChanges();
    expect(checks).toHaveBeenCalledTimes(1);
    expect(checks).toHaveBeenCalledWith(expect.objectContaining({ price: 16800, surface: 112, type: 'SALE', category: 'APARTMENT', city: 'Tanger' }));
    expect(text()).toContain('60 sur 100');
    expect(text()).toContain('Publication bloquée : vérifiez le prix');
    expect(text()).not.toContain('Enregistrer et publier');

    checks.mockReturnValue(of({ fraud: { score: 0, statut: 'SAIN', alertes: [], pricePerM2: 15000 }, duplicate: { annonceId: 38, title: 'Appartement 4 pièces', similarity: 88, statut: 'DOUBLON_PROBABLE' } }));
    c.step2FormGroup.patchValue({ price: 1680000 });
    vi.advanceTimersByTime(800);
    f.detectChanges();
    expect(text()).toContain('MAD par m², rien à signaler');
    expect(text()).toContain('Appartement 4 pièces, n° 38');
    expect(text()).toContain('Enregistrer et publier');

    // Service arrêté : la saisie continue, la vérification se dit indisponible.
    checks.mockReturnValue(of({ fraud: null, duplicate: null }));
    c.step2FormGroup.patchValue({ price: 1700000 });
    vi.advanceTimersByTime(800);
    f.detectChanges();
    expect(text()).toContain('Service indisponible pour le moment');
    vi.useRealTimers();
  });

  it('proposes a text and never replaces what the agent wrote without a click', async () => {
    const { c, f, suggest } = await setup();
    suggest.mockReturnValue(of({ text: 'À Marshan, appartement de 112 m².', ai: true }));
    c.step1FormGroup.patchValue({ title: 'Villa', category: 'VILLA', annonceType: 'SALE', description: 'Mon texte' });
    c.goToStep(4);
    c.toggleFeature('terrasse', true);
    c.suggestText();
    f.detectChanges();
    expect(suggest).toHaveBeenCalledWith(expect.objectContaining({ description: 'Mon texte', features: ['terrasse'], brief: false }));
    expect(c.step1FormGroup.value.description).toBe('Mon texte');
    expect((f.nativeElement as HTMLElement).textContent).toContain('Remplacer mon texte');
    c.suggestText(true);
    expect(suggest).toHaveBeenLastCalledWith(expect.objectContaining({ brief: true }));
    c.useSuggestion();
    expect(c.step1FormGroup.value.description).toBe('À Marshan, appartement de 112 m².');
    expect(c.suggestion()).toBeNull();
    suggest.mockReturnValue(throwError(() => ({ status: 503 })));
    c.suggestText();
    expect(c.suggesting()).toBe(false);
  });

  it('saves then publishes, and still opens the sheet when something is missing', async () => {
    const { c, transition, navigate } = await setup();
    c.step1FormGroup.patchValue({ title: 'Villa avec piscine', category: 'VILLA', annonceType: 'SALE' });
    c.onSubmit(true);
    expect(transition).toHaveBeenCalledWith(11, 'ANN_T_PUBLISH');
    transition.mockReturnValue(throwError(() => ({ error: { detail: 'PUBLICATION_BLOCKED: Manque : Au moins 3 photos' } })));
    c.onSubmit(true);
    expect(navigate).toHaveBeenCalledTimes(2);
    expect(c.submitting).toBe(false);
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
    c.createAnnonce();
    expect(create.mock.calls[0][0].clearFields).toBeUndefined();

    c.annonceId = 12;
    c.savedDraft = true;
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

  it('keeps the edit screen on one page', async () => {
    TestBed.resetTestingModule();
    const getById = vi.fn().mockReturnValue(of({ id: 7, title: 'Villa', category: 'Villa', type: 'SALE', status: 'DRAFT' } as any));
    await TestBed.configureTestingModule({
      imports: [RouterTestingModule, NoopAnimationsModule, AnnonceCreateComponent],
      providers: [
        { provide: AnnonceApiService, useValue: { getById, create: vi.fn(), update: vi.fn(), checks: vi.fn().mockReturnValue(of({})), geocode: vi.fn() } },
        { provide: AnnonceMediaApiService, useValue: { status: vi.fn().mockReturnValue(of({ status: 'EMPTY', media: [], total: 0, done: 0, failed: 0, rejected: 0, result: null })) } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => '7' } } } },
        provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]}).compileComponents();
    const f = TestBed.createComponent(AnnonceCreateComponent);
    f.detectChanges();
    const page = f.nativeElement as HTMLElement;
    expect(page.querySelector('ds-stage-stepper')).toBeNull();
    expect(f.componentInstance.step1FormGroup.value.category).toBe('VILLA'); // nom français d'une ancienne annonce
    const text = page.textContent!;
    for (const part of ['2. Le bien', '3. Description', 'Vérifications', 'Plus de détails', 'Enregistrer le brouillon']) expect(text).toContain(part);
  });
});
