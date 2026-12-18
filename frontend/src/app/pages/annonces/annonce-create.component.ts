import { Component, DestroyRef, ElementRef, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, catchError, debounceTime, filter, map, merge, of, switchMap, tap } from 'rxjs';
import { AbstractControl, FormBuilder, FormGroup, Validators, FormArray, FormControl, FormsModule, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { CdkDragDrop, CdkDropList, CdkDrag, CdkDragPlaceholder } from '@angular/cdk/drag-drop';
import {
  AnnonceApiService,
  AnnonceCreateRequest,
  AnnonceUpdateRequest,
  AnnonceStatus,
  AnnonceResponse,
  GeocodeCandidate,
  ListingChecks,
  ListingDraft
} from '../../services/annonce-api.service';
import { AnnonceVisionPanelComponent } from '../../components/annonce-vision-panel.component';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { AnnonceMediaApiService, VisionProfile } from '../../services/annonce-media-api.service';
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
  DsBadgeComponent,
  DsCardComponent,
  DsTextareaComponent,
  DsToastService,
  PageHeaderComponent,
  StageStepperComponent,
  DsStage
} from '../../design-system';
import {
  CATEGORY_OPTIONS, CONDITION_OPTIONS, FEATURE_OPTIONS, TYPE_OPTIONS, categoryCode, conditionLabel, featureCodeFromVisionLabel, featureLabel,
  isRentType, showsBedrooms, showsFurnished, showsRooms
} from '../../utils/annonce-referentials';

/** Caractéristiques que la modification peut effacer (voir `clearFields` côté serveur). */
const CLEARABLE_FIELDS = [
  'rooms', 'bedrooms', 'bathrooms', 'floor', 'totalFloors', 'yearBuilt', 'landSurface', 'furnished', 'propertyCondition',
] as const;

const PHOTO_TYPES = ['image/jpeg', 'image/png', 'image/webp'];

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
      RouterLink,
      DsBadgeComponent,
      DsCardComponent,
      DsTextareaComponent,
      PageHeaderComponent,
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
  private mediaApi = inject(AnnonceMediaApiService);
  private destroyRef = inject(DestroyRef);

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

  ngOnInit(): void {
    this.initForms();
    this.watchChecks();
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
        this.status = annonce.status;
        this.step1FormGroup.patchValue({
          category: categoryCode(annonce.category),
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

  // ── Création par étapes ; la modification garde tout sur une page
  readonly stepLabels = ['Infos de base', 'Localisation', 'Caractéristiques', 'Photos', 'Description et publication'];
  readonly step = signal(0);
  /** Étape la plus avancée déjà ouverte : on revient librement jusque-là. */
  private readonly reached = signal(0);
  private readonly stepTitle = viewChild<ElementRef<HTMLElement>>('stepTitle');
  readonly stages = computed<DsStage[]>(() => this.stepLabels.map((label, i) => ({
    label,
    state: i === this.step() ? 'current' : i <= this.reached() ? 'done' : 'upcoming',
  })));

  /** Champs propres à chaque étape (la description, dans le premier groupe, se saisit à la dernière). */
  private stepControls(index: number): AbstractControl[] {
    const one = this.step1FormGroup.controls;
    return [
      [one['annonceType'], one['category'], one['title']],
      [this.step2FormGroup], [this.stepFeaturesGroup], [this.step3FormGroup], [one['description']],
    ][index];
  }

  private stepInvalid(index: number): boolean {
    return this.stepControls(index).some(c => c.invalid);
  }

  nextStep(): void { this.goToStep(this.step() + 1); }

  /** Revenir est toujours possible ; avancer demande que les étapes traversées soient correctes. */
  goToStep(index: number): void {
    if (index < 0 || index >= this.stepLabels.length || index === this.step()) return;
    for (let i = this.step(); i < index; i++) {
      if (!this.stepInvalid(i)) continue;
      this.stepControls(i).forEach(c => c.markAllAsTouched());
      this.toastService.warning('Complétez les champs en rouge.');
      this.show(i);
      return;
    }
    this.show(index);
  }

  private show(index: number): void {
    if (index === this.step()) return;
    this.step.set(index);
    if (index === 3) this.moreOpen = this.step3FormGroup.invalid || !!this.videoLink || !!this.tourLink || this.photos.length > 0;
    this.reached.update(r => Math.max(r, index));
    // Le clavier et le lecteur d'écran suivent l'étape ouverte.
    setTimeout(() => {
      const title = this.stepTitle()?.nativeElement;
      title?.focus({ preventScroll: true });
      title?.scrollIntoView?.({ block: 'center' });
    });
  }

  /** Ouvre la première étape dont un champ est refusé, à l'écran ou par le serveur. */
  private showFirstError(): void {
    if (this.isEditMode) return;
    const refused = Object.keys(this.validationErrors).map(f => (f === 'type' ? 'annonceType' : f));
    const groups = [this.step2FormGroup, this.stepFeaturesGroup, this.step3FormGroup];
    const index = this.stepLabels.findIndex((_, i) => this.stepInvalid(i) || refused.some(f =>
      i === 0 ? ['annonceType', 'category', 'title'].includes(f) : i === 4 ? f === 'description' : !!groups[i - 1].get(f)));
    if (index >= 0) this.show(index);
  }

  // ── Photos : l'annonce existe en brouillon dès la première photo importée
  uploading = false;

  onPhotoFiles(event: Event): void {
    const field = event.target as HTMLInputElement;
    const files = Array.from(field.files ?? []).filter(f => PHOTO_TYPES.includes(f.type));
    const refused = (field.files?.length ?? 0) - files.length;
    field.value = '';
    if (refused > 0) this.toastService.warning(`Formats acceptés : JPEG, PNG, WebP (${refused} fichier(s) ignoré(s))`);
    if (!files.length || this.uploading) return;
    this.uploading = true;
    this.draftId().pipe(
      switchMap(id => this.mediaApi.upload(id, files).pipe(map(() => id))),
    ).subscribe({
      next: id => {
        this.uploading = false;
        this.annonceId = id;
        this.toastService.success(files.length > 1 ? `${files.length} photos importées` : 'Photo importée');
      },
      error: err => {
        this.uploading = false;
        // Le brouillon a pu être créé avant l'échec : le panneau des photos permet de réessayer.
        if (this.savedDraft) this.annonceId = this.pendingDraft;
        this.toastService.error(serverMessage(err, 'Les photos n’ont pas pu être importées'));
      },
    });
  }

  private pendingDraft: number | null = null;

  /** L'annonce en cours, créée en brouillon au besoin ; le titre se complète ensuite. */
  private draftId(): Observable<number> {
    if (this.annonceId !== null) return of(this.annonceId);
    if (this.pendingDraft !== null) return of(this.pendingDraft);
    const title = (this.step1FormGroup.value.title ?? '').trim() || `Nouvelle annonce du ${new Date().toLocaleString('fr-FR', { dateStyle: 'short', timeStyle: 'short' })}`;
    return this.annonceApiService.create({ ...this.createRequest(), title }).pipe(
      tap(created => {
        this.pendingDraft = created.id;
        this.savedDraft = true;
        this.hadLocation = this.hasPoint;
      }),
      map(created => created.id),
    );
  }

  // ── Vérifications et texte proposé pendant la saisie (rien n'est enregistré)
  readonly checks = signal<ListingChecks | null>(null);
  readonly checking = signal(false);
  readonly suggestion = signal<{ text: string; ai: boolean } | null>(null);
  readonly suggesting = signal(false);
  brief = false;

  private watchChecks(): void {
    merge(this.step1FormGroup.valueChanges, this.step2FormGroup.valueChanges).pipe(
      tap(() => this.checking.set(true)),
      debounceTime(800),
      map(() => this.draft()),
      tap(d => { if (!this.checkable(d)) { this.checks.set(null); this.checking.set(false); } }),
      filter(d => this.checkable(d)),
      switchMap(d => this.annonceApiService.checks(d).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(r => {
      this.checks.set(r);
      this.checking.set(false);
    });
  }

  private checkable(d: ListingDraft): boolean {
    return (!!d.price && !!d.surface) || (d.title ?? '').length >= 5;
  }

  /** Ce qui est déjà saisi, pour les vérifications et le texte proposé. */
  private draft(): ListingDraft {
    const one = this.step1FormGroup.value;
    const two = this.step2FormGroup.value;
    const { features, rooms, bedrooms, bathrooms, floor, totalFloors, yearBuilt, landSurface, furnished, propertyCondition } = this.featuresPayload();
    return {
      annonceId: this.annonceId ?? this.pendingDraft,
      title: (one.title ?? '').trim() || undefined,
      description: one.description || undefined,
      category: one.category || undefined,
      type: one.annonceType || undefined,
      city: two.city || undefined,
      district: two.district || undefined,
      surface: this.numOrNull(two.surface),
      price: this.numOrNull(two.price),
      features, rooms, bedrooms, bathrooms, floor, totalFloors, yearBuilt, landSurface, furnished, propertyCondition,
    };
  }

  suggestText(brief = false): void {
    this.brief = brief;
    this.suggesting.set(true);
    this.annonceApiService.suggestDescription({ ...this.draft(), brief }).subscribe({
      next: s => {
        this.suggesting.set(false);
        this.suggestion.set(s);
      },
      error: err => {
        this.suggesting.set(false);
        this.toastService.error(serverMessage(err, 'Le texte n’a pas pu être proposé. Réessayez plus tard.'));
      },
    });
  }

  useSuggestion(): void {
    const s = this.suggestion();
    if (!s) return;
    this.step1FormGroup.patchValue({ description: s.text });
    this.suggestion.set(null);
  }

  get fraudBlocks(): boolean { return this.checks()?.fraud?.statut === 'FRAUDULEUX'; }
  get duplicateBlocks(): boolean { return this.checks()?.duplicate?.statut === 'DOUBLON_CERTAIN'; }
  readonly thousands = (n: number): string => new Intl.NumberFormat('fr-FR').format(n);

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
    this.toastService.success('Ajouté à la fiche');
  }

  /** Statut en base : « Publier » n'est proposé que pour une annonce hors ligne. */
  status: AnnonceStatus = AnnonceStatus.DRAFT;
  private publishAfter = false;

  /** Les détails s'ouvrent seuls quand l'un de leurs champs est à corriger. */
  moreOpen = false;

  get canPublish(): boolean {
    return this.status === AnnonceStatus.DRAFT || this.status === AnnonceStatus.SUSPENDED;
  }

  onSubmit(publish = false): void {
    this.publishAfter = publish;
    if (this.annonceId === null) this.annonceId = this.pendingDraft;
    this.markAllFormGroupsTouched();

    if (
      this.step1FormGroup.invalid ||
      this.step2FormGroup.invalid ||
      this.stepFeaturesGroup.invalid ||
      this.step3FormGroup.invalid
    ) {
      this.moreOpen = this.step3FormGroup.invalid || this.step2FormGroup.get('latitude')!.invalid || this.step2FormGroup.get('longitude')!.invalid
        || ['totalFloors', 'yearBuilt', 'minLeaseMonths', 'depositMonths', 'monthlyCharges'].some(k => this.stepFeaturesGroup.get(k)!.invalid);
      this.toastService.error('Complétez les champs en rouge.');
      this.showFirstError();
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

  private createRequest(): AnnonceCreateRequest {
    const step1Value = this.step1FormGroup.value;
    const step2Value = this.step2FormGroup.value;
    return {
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
  }

  createAnnonce(): void {
    this.annonceApiService.create(this.createRequest()).subscribe({
      next: (created) => this.finish(created, 'Annonce enregistrée en brouillon'),
      error: (err) => {
        this.submitting = false;
        this.handleError(err);
      }
    });
  }

  /** Publie si c'est demandé, puis ouvre la fiche. */
  private finish(saved: AnnonceResponse, message: string): void {
    const open = () => {
      this.submitting = false;
      this.router.navigate(['/pro/annonces', saved?.id ?? this.annonceId]);
    };
    if (!this.publishAfter) {
      this.toastService.success(message);
      open();
      return;
    }
    this.annonceApiService.applyTransition(saved.id, 'ANN_T_PUBLISH').subscribe({
      next: () => {
        this.toastService.success('Annonce publiée sur le portail');
        open();
      },
      error: err => {
        // L'annonce est enregistrée : la fiche montre ce qui manque pour la publier.
        this.toastService.warning(`Annonce enregistrée, pas encore publiée. ${serverMessage(err, 'Voyez ce qui manque sur sa fiche.')}`);
        open();
      },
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
      next: (saved) => this.finish({ ...saved, id: this.annonceId! }, this.savedDraft ? 'Annonce enregistrée en brouillon' : 'Annonce modifiée'),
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
      this.showFirstError();
    } else if (err.status === 404) {
      this.error = 'Annonce introuvable.';
    } else if (err.error && err.error.message) {
      this.error = err.error.message;
    } else {
      this.error = 'Échec de l\'enregistrement de l\'annonce. Veuillez réessayer.';
    }
  }

  onCancel(): void {
    const id = this.annonceId ?? this.pendingDraft;
    this.router.navigate(id ? ['/pro/annonces', id] : ['/pro/annonces']);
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
}
