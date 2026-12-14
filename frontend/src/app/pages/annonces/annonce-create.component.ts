import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { FormBuilder, FormGroup, Validators, FormArray, FormControl, FormsModule, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { CdkDragDrop, CdkDropList, CdkDrag, CdkDragPlaceholder } from '@angular/cdk/drag-drop';
import {
  AnnonceApiService,
  AnnonceCreateRequest,
  AnnonceUpdateRequest,
  AnnonceStatus,
  AnnonceResponse,
  GeocodeCandidate
} from '../../services/annonce-api.service';
import { AnnonceVisionPanelComponent } from '../../components/annonce-vision-panel.component';
import { VisionProfile } from '../../services/annonce-media-api.service';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { ListingMapComponent, MapPoint, isValidPoint } from '../../components/listing-map/listing-map.component';
import { MediaEmbedComponent, mediaLinkValidator } from '../../components/media-embed/media-embed.component';
import { LoadingSkeletonComponent } from '../../components/loading-skeleton.component';
import { CommonModule } from '@angular/common';
import {
  DsSelectComponent,
  DsSelectOption,
  DsButtonComponent,
  DsIconComponent,
  DsInputComponent,
  DsToastService,
  StageStepperComponent,
  DsStage
} from '../../design-system';
import {
  CATEGORY_OPTIONS, CONDITION_OPTIONS, FEATURE_OPTIONS, TYPE_OPTIONS, conditionLabel, featureCodeFromVisionLabel, featureLabel,
  isRentType, showsBedrooms, showsFurnished, showsRooms
} from '../../utils/annonce-referentials';

/** Caractéristiques que la modification peut effacer (voir `clearFields` côté serveur). */
const CLEARABLE_FIELDS = [
  'rooms', 'bedrooms', 'bathrooms', 'floor', 'totalFloors', 'yearBuilt', 'landSurface', 'furnished', 'propertyCondition',
] as const;

@Component({
    selector: 'app-annonce-create',
    standalone: true,
    templateUrl: './annonce-create.component.html',
    styleUrls: ['./annonce-create.component.css'],
    imports: [
      CommonModule,
      LoadingSkeletonComponent, 
      FormsModule, 
      ReactiveFormsModule, 
      CdkDropList, 
      CdkDrag, 
      CdkDragPlaceholder, 
      DsSelectComponent,
      DsButtonComponent,
      DsIconComponent,
      DsInputComponent,
      StageStepperComponent,
      ListingMapComponent,
      MediaEmbedComponent,
      AnnonceVisionPanelComponent,
      WriteActionDirective
    ]
})
export class AnnonceCreateComponent implements OnInit {
  private fb = inject(FormBuilder);
  private annonceApiService = inject(AnnonceApiService);
  private router = inject(Router);
  private route = inject(ActivatedRoute);
  private toastService = inject(DsToastService);

  activeStepIndex = signal(0);
  
  step1FormGroup!: FormGroup;
  step2FormGroup!: FormGroup;
  step3FormGroup!: FormGroup;
  stepFeaturesGroup!: FormGroup;

  isEditMode = false;
  /** Brouillon enregistré depuis l'assistant pour pouvoir importer et analyser des photos. */
  savedDraft = false;
  annonceId: number | null = null;
  loading = false;
  submitting = false;
  error: string | null = null;
  validationErrors: { [key: string]: string } = {};

  AnnonceStatus = AnnonceStatus;
  
  readonly statusOptions: DsSelectOption[] = [
    // Suspendre ou archiver se fait depuis le bloc « Publication » de la fiche (raison exigée).
    // Publier n'aboutit que si l'annonce est complète (description, surface, photos…).
    { value: AnnonceStatus.DRAFT, label: 'Brouillon' },
    { value: AnnonceStatus.PUBLISHED, label: 'En ligne (publier)' },
    { value: AnnonceStatus.SUSPENDED, label: 'Suspendue' },
    { value: AnnonceStatus.ARCHIVED, label: 'Archivée' }
  ];

  readonly categoryOptions: DsSelectOption[] = CATEGORY_OPTIONS;
  readonly typeOptions: DsSelectOption[] = TYPE_OPTIONS;
  readonly featureOptions = FEATURE_OPTIONS;
  readonly conditionOptions: DsSelectOption[] = [{ value: '', label: 'Non précisé' }, ...CONDITION_OPTIONS];
  readonly triOptions: DsSelectOption[] = [
    { value: '', label: 'Non précisé' },
    { value: 'yes', label: 'Oui' },
    { value: 'no', label: 'Non' }
  ];
  readonly furnishedOptions: DsSelectOption[] = [
    { value: '', label: 'Non précisé' },
    { value: 'yes', label: 'Meublé' },
    { value: 'no', label: 'Non meublé' }
  ];

  dragDropActive = false;
  previewUrls: { [key: number]: string } = {};
  photoLoadErrors: { [key: number]: boolean } = {};

  readonly stages = computed<DsStage[]>(() => [
    { label: 'Infos de base', state: this.getStageState(0) },
    { label: 'Localisation', state: this.getStageState(1) },
    { label: 'Caractéristiques', state: this.getStageState(2) },
    { label: 'Photos', state: this.getStageState(3) }
  ]);

  private getStageState(index: number): 'done' | 'current' | 'upcoming' {
    if (this.activeStepIndex() === index) return 'current';
    if (this.isStepCompleted(index)) return 'done';
    return 'upcoming';
  }

  ngOnInit(): void {
    this.initForms();
    this.checkEditMode();
  }

  initForms(): void {
    this.step1FormGroup = this.fb.group({
      category: ['', Validators.required],
      annonceType: ['', Validators.required],
      title: ['', [Validators.required, Validators.maxLength(500)]],
      description: ['', Validators.maxLength(10000)]
    });

    this.step2FormGroup = this.fb.group({
      price: [null, [Validators.min(0)]],
      city: ['', Validators.maxLength(255)],
      address: ['', Validators.maxLength(500)],
      surface: [null, [Validators.min(0)]],
      district: ['', Validators.maxLength(255)],
      latitude: [null, [Validators.min(-90), Validators.max(90)]],
      longitude: [null, [Validators.min(-180), Validators.max(180)]],
      locationPrecision: ['APPROXIMATE']
    });

    this.stepFeaturesGroup = this.fb.group({
      rooms: [null, [Validators.min(0), Validators.max(100)]],
      bedrooms: [null, [Validators.min(0), Validators.max(100)]],
      bathrooms: [null, [Validators.min(0), Validators.max(100)]],
      floor: [null, [Validators.min(-5), Validators.max(200)]],
      totalFloors: [null, [Validators.min(0), Validators.max(200)]],
      yearBuilt: [null, [Validators.min(1800), Validators.max(2100)]],
      landSurface: [null, [Validators.min(0)]],
      furnished: [''],
      propertyCondition: [''],
      // Conditions de location (affichées pour une location seulement)
      petsAllowed: [''],
      smokingAllowed: [''],
      guarantorRequired: [''],
      chargesIncluded: [''],
      minLeaseMonths: [null, [Validators.min(1), Validators.max(120)]],
      depositMonths: [null, [Validators.min(0), Validators.max(12)]],
      monthlyCharges: [null, [Validators.min(0)]],
      availableFrom: ['']
    });

    this.step3FormGroup = this.fb.group({
      photos: this.fb.array([]),
      videoUrl: ['', [mediaLinkValidator('video')]],
      virtualTourUrl: ['', [mediaLinkValidator('tour')]]
    });
  }

  readonly precisionOptions: DsSelectOption[] = [
    { value: 'APPROXIMATE', label: 'Zone approximative (recommandé)' },
    { value: 'EXACT', label: 'Position exacte' }
  ];

  geocoding = false;
  geocodeError: string | null = null;
  candidates: GeocodeCandidate[] = [];
  private hadLocation = false;

  get hasPoint(): boolean {
    const v = this.step2FormGroup?.value;
    return !!v && isValidPoint(this.numOrNull(v.latitude), this.numOrNull(v.longitude));
  }

  get mapLabel(): string {
    const v = this.step2FormGroup?.value ?? {};
    return [v.address, v.district, v.city].filter(Boolean).join(', ') || 'Position du bien';
  }

  private numOrNull(x: unknown): number | null {
    return x === null || x === undefined || x === '' ? null : Number(x);
  }

  /** « Situer l'adresse » : propose des points, l'agent choisit (rien n'est enregistré). */
  locateAddress(): void {
    const v = this.step2FormGroup.value;
    if (!v.address && !v.city) {
      this.geocodeError = 'Saisissez d\'abord une adresse ou une ville.';
      return;
    }
    this.geocoding = true;
    this.geocodeError = null;
    this.candidates = [];
    this.annonceApiService.geocode(v.address || '', v.city || '').subscribe({
      next: (found) => {
        this.geocoding = false;
        this.candidates = found;
        if (found.length === 0) this.geocodeError = 'Aucun résultat : placez le repère à la main sur la carte.';
      },
      error: (err) => {
        this.geocoding = false;
        this.geocodeError = err?.status === 503
          ? 'La recherche d\'adresse est indisponible : placez le repère à la main ou saisissez les coordonnées.'
          : 'La recherche d\'adresse a échoué.';
      }
    });
  }

  chooseCandidate(c: GeocodeCandidate): void {
    this.setPoint({ latitude: c.latitude, longitude: c.longitude });
    if (c.district && !this.step2FormGroup.value.district) this.step2FormGroup.patchValue({ district: c.district });
    this.candidates = [];
  }

  setPoint(p: MapPoint): void {
    this.step2FormGroup.patchValue({ latitude: p.latitude, longitude: p.longitude });
    this.step2FormGroup.markAsDirty();
  }

  removePoint(): void {
    this.step2FormGroup.patchValue({ latitude: null, longitude: null, locationPrecision: 'APPROXIMATE' });
  }

  /** Point à envoyer ; en modification, un point retiré est effacé côté serveur. */
  private locationPayload(editing = false): Partial<AnnonceUpdateRequest> {
    const v = this.step2FormGroup.value;
    // À la modification, un quartier vidé part vide (= effacé) ; absent le laisserait inchangé.
    const out: Partial<AnnonceUpdateRequest> = { district: v.district || (editing ? '' : undefined) };
    if (this.hasPoint) {
      out.latitude = Number(v.latitude);
      out.longitude = Number(v.longitude);
      out.locationPrecision = v.locationPrecision || 'APPROXIMATE';
    } else if (this.hadLocation) {
      out.clearLocation = true;
    }
    return out;
  }

  /** Équipements cochés (codes). */
  selectedFeatures = new Set<string>();

  get category(): string {
    return this.step1FormGroup?.get('category')?.value ?? '';
  }
  get showRooms(): boolean { return showsRooms(this.category); }
  get showBedrooms(): boolean { return showsBedrooms(this.category); }
  get showFurnished(): boolean { return showsFurnished(this.category); }
  get isRent(): boolean { return isRentType(this.step1FormGroup?.get('annonceType')?.value); }
  /** Clés d'un ancien JSON que l'écran ne gère pas : conservées telles quelles. */
  private legacyRules: Record<string, unknown> = {};
  private static readonly KNOWN_RULES = ['petsAllowed', 'smokingAllowed', 'guarantorRequired', 'chargesIncluded',
    'minLeaseMonths', 'depositMonths', 'monthlyCharges', 'availableFrom'];

  /** Pour une location : les conditions renseignées ; null efface une condition vidée. */
  private rulesPayload(): Record<string, unknown> | undefined {
    if (!this.isRent) return undefined;
    const v = this.stepFeaturesGroup.value;
    const tri = (x: string): boolean | null => (x === 'yes' ? true : x === 'no' ? false : null);
    const num = (x: unknown): number | null => (x === null || x === '' || x === undefined ? null : Number(x));
    return {
      ...this.legacyRules,
      petsAllowed: tri(v.petsAllowed),
      smokingAllowed: tri(v.smokingAllowed),
      guarantorRequired: tri(v.guarantorRequired),
      chargesIncluded: tri(v.chargesIncluded),
      minLeaseMonths: num(v.minLeaseMonths),
      depositMonths: num(v.depositMonths),
      monthlyCharges: num(v.monthlyCharges),
      availableFrom: v.availableFrom || null
    };
  }

  get showLand(): boolean { return ['LAND', 'HOUSE', 'VILLA', 'FARM'].includes(this.category); }

  isFeatureChecked(code: string): boolean { return this.selectedFeatures.has(code); }

  toggleFeature(code: string, checked: boolean): void {
    if (checked) this.selectedFeatures.add(code); else this.selectedFeatures.delete(code);
  }

  /** Seuls les champs renseignés (et pertinents pour la catégorie) partent au serveur. */
  private featuresPayload(editing = false): Partial<AnnonceUpdateRequest> {
    const v = this.stepFeaturesGroup.value;
    const num = (x: unknown): number | undefined => (x === null || x === '' || x === undefined ? undefined : Number(x));
    const out: Partial<AnnonceCreateRequest> = {
      floor: num(v.floor),
      totalFloors: num(v.totalFloors),
      yearBuilt: num(v.yearBuilt),
      landSurface: this.showLand ? num(v.landSurface) : undefined,
      propertyCondition: v.propertyCondition || undefined,
      features: [...this.selectedFeatures]
    };
    if (this.showRooms) out.rooms = num(v.rooms);
    if (this.showBedrooms) {
      out.bedrooms = num(v.bedrooms);
      out.bathrooms = num(v.bathrooms);
    }
    if (this.showFurnished && v.furnished) out.furnished = v.furnished === 'yes';
    if (editing) {
      // Absent = inchangé côté serveur : un champ vidé doit être nommé pour être effacé.
      const empty = (x: unknown) => x === null || x === '' || x === undefined;
      const cleared = CLEARABLE_FIELDS.filter((k) => empty(v[k]));
      if (cleared.length) (out as Partial<AnnonceUpdateRequest>).clearFields = cleared;
    }
    return out;
  }

  /** Liens vidéo et visite 3D. À la modification, un champ vide est envoyé tel quel (= effacer). */
  private mediaLinksPayload(editing: boolean): Partial<AnnonceCreateRequest> {
    const v = this.step3FormGroup.value;
    const link = (x: unknown): string | undefined => {
      const t = typeof x === 'string' ? x.trim() : '';
      return t || (editing ? '' : undefined);
    };
    return { videoUrl: link(v.videoUrl), virtualTourUrl: link(v.virtualTourUrl) };
  }

  get videoLink(): string { return this.step3FormGroup.get('videoUrl')?.value ?? ''; }
  get tourLink(): string { return this.step3FormGroup.get('virtualTourUrl')?.value ?? ''; }

  newPhotoUrl = '';
  photoErrors: { [key: number]: boolean } = {};

  get photos(): FormArray {
    return this.step3FormGroup.get('photos') as FormArray;
  }

  getPhotoControl(index: number): FormControl {
    return this.photos.at(index) as FormControl;
  }

  addPhoto(): void {
    if (this.newPhotoUrl.trim()) {
      const url = this.newPhotoUrl.trim();
      this.photos.push(
        this.fb.control(url, [Validators.required, Validators.maxLength(1000)])
      );
      const index = this.photos.length - 1;
      this.previewUrls[index] = url;
      this.newPhotoUrl = '';
    }
  }

  removePhoto(index: number): void {
    this.photos.removeAt(index);
    delete this.photoErrors[index];
    delete this.previewUrls[index];
    delete this.photoLoadErrors[index];
    this.reindexPreviews();
  }

  reindexPreviews(): void {
    const newPreviewUrls: { [key: number]: string } = {};
    const newPhotoLoadErrors: { [key: number]: boolean } = {};
    this.photos.controls.forEach((control, index) => {
      newPreviewUrls[index] = control.value;
      if (this.photoLoadErrors[index]) {
        newPhotoLoadErrors[index] = true;
      }
    });
    this.previewUrls = newPreviewUrls;
    this.photoLoadErrors = newPhotoLoadErrors;
  }

  onPhotoError(index: number): void {
    this.photoErrors[index] = true;
    this.photoLoadErrors[index] = true;
  }

  onPhotoLoad(index: number): void {
    this.photoErrors[index] = false;
    this.photoLoadErrors[index] = false;
  }

  onDragEnter(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.dragDropActive = true;
  }

  onDragOver(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.dragDropActive = true;
  }

  onDragLeave(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.dragDropActive = false;
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.dragDropActive = false;

    const text = event.dataTransfer?.getData('text');
    if (text && this.isValidUrl(text)) {
      this.newPhotoUrl = text;
      this.addPhoto();
    }
  }

  isValidUrl(string: string): boolean {
    try {
      new URL(string);
      return true;
    } catch {
      return false;
    }
  }

  dropPhoto(event: CdkDragDrop<string[]>): void {
    const photosArray = this.photos;
    const item = photosArray.at(event.previousIndex);
    photosArray.removeAt(event.previousIndex);
    photosArray.insert(event.currentIndex, item);
    this.reindexPreviews();
  }

  checkEditMode(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (id) {
      this.isEditMode = true;
      this.annonceId = parseInt(id, 10);
      this.loadAnnonce();
    }
  }

  loadAnnonce(): void {
    if (this.annonceId === null) return;

    this.loading = true;
    this.error = null;

    this.annonceApiService.getById(this.annonceId).subscribe({
      next: (annonce: AnnonceResponse) => {
        this.step1FormGroup.patchValue({
          category: annonce.category || '',
          annonceType: annonce.type || '',
          title: annonce.title,
          description: annonce.description || ''
        });

        this.step2FormGroup.patchValue({
          price: annonce.price,
          city: annonce.city || '',
          address: annonce.address || '',
          surface: annonce.surface,
          district: annonce.district || '',
          latitude: annonce.latitude ?? null,
          longitude: annonce.longitude ?? null,
          locationPrecision: annonce.locationPrecision || 'APPROXIMATE'
        });
        this.hadLocation = annonce.latitude != null && annonce.longitude != null;

        this.stepFeaturesGroup.patchValue({
          rooms: annonce.rooms ?? null,
          bedrooms: annonce.bedrooms ?? null,
          bathrooms: annonce.bathrooms ?? null,
          floor: annonce.floor ?? null,
          totalFloors: annonce.totalFloors ?? null,
          yearBuilt: annonce.yearBuilt ?? null,
          landSurface: annonce.landSurface ?? null,
          furnished: annonce.furnished === true ? 'yes' : annonce.furnished === false ? 'no' : '',
          propertyCondition: annonce.propertyCondition || ''
        });
        this.step3FormGroup.patchValue({ videoUrl: annonce.videoUrl ?? '', virtualTourUrl: annonce.virtualTourUrl ?? '' });
        this.selectedFeatures = new Set(annonce.features ?? []);
        const rules = (annonce.rulesJson ?? {}) as Record<string, any>;
        const triOf = (x: unknown): string => (x === true ? 'yes' : x === false ? 'no' : '');
        this.stepFeaturesGroup.patchValue({
          petsAllowed: triOf(rules['petsAllowed']),
          smokingAllowed: triOf(rules['smokingAllowed']),
          guarantorRequired: triOf(rules['guarantorRequired']),
          chargesIncluded: triOf(rules['chargesIncluded']),
          minLeaseMonths: rules['minLeaseMonths'] ?? null,
          depositMonths: rules['depositMonths'] ?? null,
          monthlyCharges: rules['monthlyCharges'] ?? null,
          availableFrom: rules['availableFrom'] ?? ''
        });
        this.legacyRules = Object.fromEntries(
          Object.entries(rules).filter(([k]) => !AnnonceCreateComponent.KNOWN_RULES.includes(k)));

        if (annonce.photos && annonce.photos.length > 0) {
          const photosArray = this.step3FormGroup.get('photos') as FormArray;
          photosArray.clear();
          annonce.photos.forEach((photo, index) => {
            photosArray.push(this.fb.control(photo, [Validators.required, Validators.maxLength(1000)]));
            this.previewUrls[index] = photo;
          });
        }

        this.loading = false;
      },
      error: (err) => {
        this.error = 'Échec du chargement de l\'annonce. Veuillez réessayer.';
        this.loading = false;
        console.error('Error loading annonce:', err);
      }
    });
  }

  /** Enregistre le brouillon (étapes 1 à 3 valides) sans quitter l'assistant. */
  saveDraftForMedia(): void {
    this.markAllFormGroupsTouched();
    if (this.step1FormGroup.invalid || this.step2FormGroup.invalid || this.stepFeaturesGroup.invalid) {
      this.toastService.error('Complétez d\'abord les champs obligatoires des étapes précédentes.');
      return;
    }
    this.submitting = true;
    this.error = null;
    this.validationErrors = {};
    this.createAnnonce(true);
  }

  // ── Suggestions tirées de la lecture des photos (rien n'est coché sans l'accord de l'agent)
  visionProfile: VisionProfile | null = null;
  readonly featureLabel = featureLabel;
  readonly conditionLabel = conditionLabel;

  onVisionProfile(p: VisionProfile | null): void { this.visionProfile = p; }

  onDescriptionApplied(text: string): void {
    this.step1FormGroup.patchValue({ description: text });
  }

  /** Équipements vus sur les photos et pas encore déclarés. */
  get suggestedFeatures(): string[] {
    const found = new Set<string>();
    for (const e of this.visionProfile?.equipements ?? []) {
      const code = featureCodeFromVisionLabel(e.label);
      if (code && !this.selectedFeatures.has(code)) found.add(code);
    }
    return [...found];
  }

  get suggestedCondition(): string | null {
    const c = this.visionProfile?.etat_general ?? null;
    return c && CONDITION_OPTIONS.some(o => o.value === c) && !this.stepFeaturesGroup.value.propertyCondition ? c : null;
  }

  get suggestedFurnished(): 'yes' | 'no' | null {
    const m = this.visionProfile?.meuble;
    if (typeof m !== 'boolean' || !this.showFurnished || this.stepFeaturesGroup.value.furnished) return null;
    return m ? 'yes' : 'no';
  }

  get hasSuggestions(): boolean {
    return this.suggestedFeatures.length > 0 || !!this.suggestedCondition || !!this.suggestedFurnished;
  }

  applySuggestions(): void {
    this.suggestedFeatures.forEach(code => this.selectedFeatures.add(code));
    this.selectedFeatures = new Set(this.selectedFeatures);
    const patch: Record<string, string> = {};
    if (this.suggestedCondition) patch['propertyCondition'] = this.suggestedCondition;
    if (this.suggestedFurnished) patch['furnished'] = this.suggestedFurnished;
    this.stepFeaturesGroup.patchValue(patch);
    this.toastService.success('Suggestions ajoutées à l\'étape Caractéristiques');
  }

  nextStep(): void {
    const currentGroup = this.getCurrentFormGroup();
    if (currentGroup.valid) {
      this.activeStepIndex.update(i => i + 1);
    } else {
      this.markFormGroupTouched(currentGroup);
      this.toastService.warning('Veuillez remplir correctement tous les champs obligatoires.');
    }
  }

  prevStep(): void {
    if (this.activeStepIndex() > 0) {
      this.activeStepIndex.update(i => i - 1);
    }
  }

  goToStep(index: number): void {
    if (index < this.activeStepIndex()) {
      this.activeStepIndex.set(index);
    } else if (index > this.activeStepIndex()) {
      // Logic for skipping steps could be added here
      if (this.isStepCompleted(this.activeStepIndex())) {
        this.activeStepIndex.set(index);
      }
    }
  }

  private getCurrentFormGroup(): FormGroup {
    switch (this.activeStepIndex()) {
      case 0: return this.step1FormGroup;
      case 1: return this.step2FormGroup;
      case 2: return this.stepFeaturesGroup;
      case 3: return this.step3FormGroup;
      default: return this.step1FormGroup;
    }
  }

  onSubmit(): void {
    this.markAllFormGroupsTouched();

    if (
      this.step1FormGroup.invalid ||
      this.step2FormGroup.invalid ||
      this.stepFeaturesGroup.invalid ||
      this.step3FormGroup.invalid
    ) {
      this.toastService.error('Certaines étapes contiennent des erreurs.');
      return;
    }

    this.submitting = true;
    this.error = null;
    this.validationErrors = {};

    if ((this.isEditMode || this.savedDraft) && this.annonceId !== null) {
      this.updateAnnonce();
    } else {
      this.createAnnonce();
    }
  }

  createAnnonce(stay = false): void {
    const step1Value = this.step1FormGroup.value;
    const step2Value = this.step2FormGroup.value;

    const request: AnnonceCreateRequest = {
      title: step1Value.title,
      description: step1Value.description || undefined,
      category: step1Value.category || undefined,
      type: step1Value.annonceType || undefined,

      city: step2Value.city || undefined,
      address: step2Value.address || undefined,
      surface: step2Value.surface !== null && step2Value.surface !== '' ? step2Value.surface : undefined,
      price: step2Value.price !== null && step2Value.price !== '' ? step2Value.price : undefined,

      currency: 'MAD', // marché marocain : dirham
      photos: this.step3FormGroup.value.photos,
      ...this.mediaLinksPayload(false),
      ...this.featuresPayload(),
      ...this.locationPayload(),
      ...(this.isRent ? { rulesJson: this.rulesPayload() } : {}),
      meta: { source: 'wizard' }
    };

    this.annonceApiService.create(request).subscribe({
      next: (created) => {
        this.submitting = false;
        if (stay) {
          // Brouillon enregistré : on reste dans l'assistant pour importer et analyser les photos.
          this.annonceId = created.id;
          this.savedDraft = true;
          this.hadLocation = this.hasPoint;
          this.toastService.success('Brouillon enregistré : vous pouvez importer vos photos');
          return;
        }
        // Elle naît en brouillon : la suite (photos, publication) se fait sur sa fiche.
        this.toastService.success('Annonce créée en brouillon');
        this.router.navigate(['/pro/annonces', created.id]);
      },
      error: (err) => {
        this.submitting = false;
        this.handleError(err);
      }
    });
  }

  updateAnnonce(): void {
    if (this.annonceId === null) return;

    const step1Value = this.step1FormGroup.value;
    const step2Value = this.step2FormGroup.value;

    const request: AnnonceUpdateRequest = {
      title: step1Value.title,
      description: step1Value.description || undefined,
      category: step1Value.category || undefined,
      type: step1Value.annonceType || undefined,

      city: step2Value.city || undefined,
      address: step2Value.address || undefined,
      surface: step2Value.surface !== null && step2Value.surface !== '' ? step2Value.surface : undefined,
      price: step2Value.price !== null && step2Value.price !== '' ? step2Value.price : undefined,

      photos: this.step3FormGroup.value.photos,
      ...this.mediaLinksPayload(true),
      ...this.featuresPayload(true),
      ...this.locationPayload(true),
      ...(this.isRent ? { rulesJson: this.rulesPayload() } : {}),
      meta: { source: 'wizard-edit' }
    };

    this.annonceApiService.update(this.annonceId, request).subscribe({
      next: () => {
        this.submitting = false;
        if (this.savedDraft) {
          this.toastService.success('Annonce enregistrée en brouillon');
          this.router.navigate(['/pro/annonces', this.annonceId]);
          return;
        }
        this.toastService.success('Annonce modifiée avec succès');
        this.router.navigate(['/pro/annonces']);
      },
      error: (err) => {
        this.submitting = false;
        this.handleError(err);
      }
    });
  }

  handleError(err: {
    status?: number;
    error?: {
      errors?: { field?: string; message?: string; defaultMessage?: string }[];
      message?: string;
    };
  }): void {
    console.error('Error submitting annonce:', err);

    if (err.status === 400 && err.error && err.error.errors) {
      this.validationErrors = {};
      err.error.errors.forEach((error: { field?: string; message?: string; defaultMessage?: string }) => {
        const field = error.field || 'general';
        this.validationErrors[field] = error.message || error.defaultMessage || 'Valeur invalide';
      });
      this.error = 'Veuillez corriger les erreurs de validation ci-dessous.';
    } else if (err.status === 404) {
      this.error = 'Annonce introuvable.';
    } else if (err.error && err.error.message) {
      this.error = err.error.message;
    } else {
      this.error = 'Échec de l\'enregistrement de l\'annonce. Veuillez réessayer.';
    }
  }

  onCancel(): void {
    this.router.navigate(['/pro/annonces']);
  }

  markAllFormGroupsTouched(): void {
    this.markFormGroupTouched(this.step1FormGroup);
    this.markFormGroupTouched(this.step2FormGroup);
    this.markFormGroupTouched(this.stepFeaturesGroup);
    this.markFormGroupTouched(this.step3FormGroup);
  }

  markFormGroupTouched(formGroup: FormGroup): void {
    Object.keys(formGroup.controls).forEach(key => {
      const control = formGroup.get(key);
      control?.markAsTouched();

      if (control instanceof FormGroup) {
        this.markFormGroupTouched(control);
      } else if (control instanceof FormArray) {
        control.controls.forEach(c => {
          c.markAsTouched();
        });
      }
    });
  }

  getFieldError(formGroup: FormGroup, fieldName: string): string | null {
    const control = formGroup.get(fieldName);

    if (this.validationErrors[fieldName]) {
      return this.validationErrors[fieldName];
    }

    if (control && control.touched && control.invalid) {
      if (control.errors?.['required']) {
        return `${this.getFieldLabel(fieldName)} est requis`;
      }
      if (control.errors?.['maxlength']) {
        const maxLength = control.errors['maxlength'].requiredLength;
        return `${this.getFieldLabel(fieldName)} ne doit pas dépasser ${maxLength} caractères`;
      }
      if (control.errors?.['min']) {
        return `${this.getFieldLabel(fieldName)} doit être supérieur ou égal à 0`;
      }
      if (control.errors?.['invalidJson']) {
        const position = control.errors['jsonErrorPosition'];
        if (position !== null && position !== undefined) {
          return `JSON invalide : vérifiez les virgules et guillemets (erreur près de la position ${position})`;
        }
        return `JSON invalide : vérifiez les virgules et guillemets`;
      }
    }

    return null;
  }

  getFieldLabel(fieldName: string): string {
    const labels: { [key: string]: string } = {
      category: 'Catégorie',
      annonceType: 'Type d\'annonce',
      title: 'Titre',
      description: 'Description',
      price: 'Prix',
      city: 'Ville',
      address: 'Adresse',
      surface: 'Surface',
      latitude: 'La latitude',
      longitude: 'La longitude',
      rooms: 'Le nombre de pièces',
      bedrooms: 'Le nombre de chambres',
      bathrooms: 'Le nombre de salles de bain',
      floor: 'L\'étage',
      totalFloors: 'Le nombre d\'étages',
      yearBuilt: 'L\'année de construction',
      landSurface: 'La surface du terrain',
      minLeaseMonths: 'La durée minimale',
      depositMonths: 'Le dépôt de garantie',
      monthlyCharges: 'Les charges'
    };
    return labels[fieldName] || fieldName;
  }

  isFieldInvalid(formGroup: FormGroup, fieldName: string): boolean {
    const control = formGroup.get(fieldName);
    return !!(control && control.touched && (control.invalid || this.validationErrors[fieldName]));
  }

  isStepCompleted(stepIndex: number): boolean {
    switch (stepIndex) {
      case 0:
        return this.step1FormGroup.valid;
      case 1:
        return this.step2FormGroup.valid;
      case 2:
        return this.stepFeaturesGroup.valid;
      case 3:
        return this.step3FormGroup.valid;
      default:
        return false;
    }
  }
}

