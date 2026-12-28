import { EVIDENCE_LEVELS } from '../../utils/ai-view';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { ListingMapComponent, MapPoint } from '../listing-map/listing-map.component';
import { FormsModule } from '@angular/forms';
import {
  DsBadgeStatus,
  DsBadgeComponent,
  DsButtonComponent,
  DsFilterChipComponent,
  DsInputComponent,
  DsRadioGroupComponent,
  DsRadioOption,
  DsSkeletonComponent,
  DsToastService,
} from '../../design-system';
import {
  CriteriaSuggestion,
  EvidenceLevel,
  DossierMatchingApiService,
  DossierSearchCriteria,
} from '../../services/dossier-matching-api.service';
import { WriteActionDirective } from '../../directives/write-action.directive';

export interface ChoiceOption {
  value: string;
  label: string;
}

export const TRANSACTION_OPTIONS: ChoiceOption[] = [
  { value: 'SALE', label: 'Achat' },
  { value: 'RENT', label: 'Location' },
];
export const CATEGORY_OPTIONS: ChoiceOption[] = [
  { value: 'APARTMENT', label: 'Appartement' },
  { value: 'HOUSE', label: 'Maison' },
  { value: 'STUDIO', label: 'Studio' },
  { value: 'COMMERCIAL', label: 'Commercial' },
];
/** Mêmes clés que les synonymes du brain (brain/match/engine.py). */
export const EQUIPMENT_OPTIONS: ChoiceOption[] = [
  'parking', 'climatisation', 'ascenseur', 'piscine', 'jardin', 'terrasse', 'balcon',
  'cuisine équipée', 'vue mer', 'chauffage', 'cheminée', 'concierge',
].map((e) => ({ value: e, label: e.charAt(0).toUpperCase() + e.slice(1) }));
export const CONDITION_OPTIONS: ChoiceOption[] = [
  { value: 'neuf', label: 'Neuf' },
  { value: 'bon_etat', label: 'Bon état' },
  { value: 'a_rafraichir', label: 'À rafraîchir' },
  { value: 'a_renover', label: 'À rénover' },
];
const EXCLUSION_LABELS: Record<string, string> = {
  'type de transaction': 'type de transaction',
  'catégorie': 'catégorie',
  ville: 'ville',
  budget: 'budget',
};

/** Valeurs du formulaire (les champs numériques sont saisis comme du texte). */
export interface CriteriaForm {
  transactionTypes: string[];
  categories: string[];
  cities: string;
  budgetMin: string;
  budgetMax: string;
  surfaceMin: string;
  surfaceMax: string;
  furnished: 'any' | 'yes' | 'no';
  equipments: string[];
  acceptedConditions: string[];
  roomsMin: string;
  bedroomsMin: string;
  pets: 'any' | 'yes';
  districts: string;
  centerLat: string;
  centerLng: string;
  maxDistanceKm: string;
}

export function emptyForm(): CriteriaForm {
  return {
    transactionTypes: [], categories: [], cities: '', budgetMin: '', budgetMax: '',
    surfaceMin: '', surfaceMax: '', furnished: 'any', equipments: [], acceptedConditions: [],
    roomsMin: '', bedroomsMin: '', pets: 'any', districts: '', centerLat: '', centerLng: '', maxDistanceKm: '',
  };
}

function toNumber(v: string | number | null | undefined): number | null {
  if (v === null || v === undefined || String(v).trim() === '') return null;
  const n = Number(String(v).replace(/\s/g, '').replace(',', '.'));
  return Number.isFinite(n) ? n : null;
}

export function formToCriteria(f: CriteriaForm): DossierSearchCriteria {
  return {
    transactionTypes: f.transactionTypes,
    categories: f.categories,
    cities: f.cities.split(',').map((c) => c.trim()).filter(Boolean),
    budgetMin: toNumber(f.budgetMin),
    budgetMax: toNumber(f.budgetMax),
    surfaceMin: toNumber(f.surfaceMin),
    surfaceMax: toNumber(f.surfaceMax),
    furnished: f.furnished === 'any' ? null : f.furnished === 'yes',
    equipments: f.equipments,
    acceptedConditions: f.acceptedConditions,
    roomsMin: toNumber(f.roomsMin),
    bedroomsMin: toNumber(f.bedroomsMin),
    petsRequired: f.pets === 'yes' ? true : null,
    districts: f.districts.split(',').map((d) => d.trim()).filter(Boolean),
    // Un secteur n'existe qu'avec son point ET son rayon.
    ...sector(f),
  };
}

function sector(f: CriteriaForm): Pick<DossierSearchCriteria, 'centerLat' | 'centerLng' | 'maxDistanceKm'> {
  const lat = toNumber(f.centerLat), lng = toNumber(f.centerLng), km = toNumber(f.maxDistanceKm);
  return lat !== null && lng !== null && km !== null
    ? { centerLat: lat, centerLng: lng, maxDistanceKm: km }
    : { centerLat: null, centerLng: null, maxDistanceKm: null };
}

export function criteriaToForm(c: DossierSearchCriteria): CriteriaForm {
  const str = (n: number | null | undefined) => (n === null || n === undefined ? '' : String(n));
  return {
    transactionTypes: c.transactionTypes ?? [],
    categories: c.categories ?? [],
    cities: (c.cities ?? []).join(', '),
    budgetMin: str(c.budgetMin),
    budgetMax: str(c.budgetMax),
    surfaceMin: str(c.surfaceMin),
    surfaceMax: str(c.surfaceMax),
    furnished: c.furnished === null || c.furnished === undefined ? 'any' : c.furnished ? 'yes' : 'no',
    equipments: c.equipments ?? [],
    acceptedConditions: c.acceptedConditions ?? [],
    roomsMin: str(c.roomsMin),
    bedroomsMin: str(c.bedroomsMin),
    pets: c.petsRequired ? 'yes' : 'any',
    districts: (c.districts ?? []).join(', '),
    centerLat: str(c.centerLat),
    centerLng: str(c.centerLng),
    maxDistanceKm: str(c.maxDistanceKm),
  };
}

/** Erreur à afficher avant l'envoi, ou null. */
export function validateCriteria(c: DossierSearchCriteria): string | null {
  const empty =
    !c.transactionTypes.length && !c.categories.length && !c.cities.length && c.budgetMin === null &&
    c.budgetMax === null && c.surfaceMin === null && c.surfaceMax === null && c.furnished === null &&
    !c.equipments.length && !c.acceptedConditions.length && c.roomsMin === null && c.bedroomsMin === null &&
    c.petsRequired === null && !c.districts.length && c.centerLat === null;
  if (empty) return 'Renseignez au moins un critère.';
  for (const v of [c.budgetMin, c.budgetMax, c.surfaceMin, c.surfaceMax]) {
    if (v !== null && v < 0) return 'Les montants et surfaces doivent être positifs.';
  }
  if (c.budgetMin !== null && c.budgetMax !== null && c.budgetMin > c.budgetMax) {
    return 'Le budget minimum dépasse le budget maximum.';
  }
  if (c.surfaceMin !== null && c.surfaceMax !== null && c.surfaceMin > c.surfaceMax) {
    return 'La surface minimum dépasse la surface maximum.';
  }
  for (const v of [c.roomsMin, c.bedroomsMin]) {
    if (v !== null && (v < 0 || !Number.isInteger(v))) return 'Les pièces et chambres sont des nombres entiers positifs.';
  }
  if (c.maxDistanceKm !== null && c.maxDistanceKm <= 0) return 'Le rayon doit être positif.';
  return null;
}

const FIELD_LABELS: Record<string, string> = {
  transactionTypes: 'Projet', categories: 'Type de bien', cities: 'Villes', budgetMin: 'Budget minimum',
  budgetMax: 'Budget maximum', surfaceMin: 'Surface minimum', surfaceMax: 'Surface maximum',
  furnished: 'Mobilier', equipments: 'Équipements', acceptedConditions: 'États acceptés',
  roomsMin: 'Pièces minimum', bedroomsMin: 'Chambres minimum', petsRequired: 'Animal de compagnie', districts: 'Quartiers',
};

function optionLabel(options: ChoiceOption[], value: string): string {
  return options.find((o) => o.value === value)?.label ?? value;
}

export interface SuggestionLine {
  field: string;
  label: string;
  value: string;
  evidence: string | null;
  level: EvidenceLevel | null;
}

/** Lignes lisibles d'une suggestion (champ, valeur, citation du client). */
export function suggestionLines(s: CriteriaSuggestion): SuggestionLine[] {
  const out: SuggestionLine[] = [];
  const c = s.suggestion;
  const fmt = (n: number) => new Intl.NumberFormat('fr-FR').format(n);
  const push = (field: string, value: string | null) => {
    if (value) out.push({ field, label: FIELD_LABELS[field], value, evidence: s.evidence[field] ?? null, level: s.levels?.[field] ?? null });
  };
  push('transactionTypes', c.transactionTypes?.map((v) => optionLabel(TRANSACTION_OPTIONS, v)).join(', ') || null);
  push('categories', c.categories?.map((v) => optionLabel(CATEGORY_OPTIONS, v)).join(', ') || null);
  push('cities', c.cities?.join(', ') || null);
  push('budgetMin', c.budgetMin != null ? `${fmt(c.budgetMin)} MAD` : null);
  push('budgetMax', c.budgetMax != null ? `${fmt(c.budgetMax)} MAD` : null);
  push('surfaceMin', c.surfaceMin != null ? `${fmt(c.surfaceMin)} m²` : null);
  push('surfaceMax', c.surfaceMax != null ? `${fmt(c.surfaceMax)} m²` : null);
  push('furnished', c.furnished === true ? 'Meublé' : c.furnished === false ? 'Non meublé' : null);
  push('equipments', c.equipments?.map((v) => optionLabel(EQUIPMENT_OPTIONS, v)).join(', ') || null);
  push('acceptedConditions', c.acceptedConditions?.map((v) => optionLabel(CONDITION_OPTIONS, v)).join(', ') || null);
  push('roomsMin', c.roomsMin != null ? String(c.roomsMin) : null);
  push('bedroomsMin', c.bedroomsMin != null ? String(c.bedroomsMin) : null);
  push('petsRequired', c.petsRequired ? 'Oui' : null);
  push('districts', c.districts?.join(', ') || null);
  return out;
}

/**
 * Applique une suggestion au formulaire sans rien effacer : les listes sont complétées,
 * les valeurs simples ne sont remplacées que si la suggestion en propose une.
 */
export function mergeSuggestion(form: CriteriaForm, s: Partial<DossierSearchCriteria>): CriteriaForm {
  const union = (a: string[], b?: string[]) => [...new Set([...a, ...(b ?? [])])];
  const num = (current: string, v?: number | null) => (v === null || v === undefined ? current : String(v));
  const cities = union(
    form.cities.split(',').map((c) => c.trim()).filter(Boolean),
    s.cities,
  );
  return {
    transactionTypes: union(form.transactionTypes, s.transactionTypes),
    categories: union(form.categories, s.categories),
    cities: cities.join(', '),
    budgetMin: num(form.budgetMin, s.budgetMin),
    budgetMax: num(form.budgetMax, s.budgetMax),
    surfaceMin: num(form.surfaceMin, s.surfaceMin),
    surfaceMax: num(form.surfaceMax, s.surfaceMax),
    furnished: s.furnished === true ? 'yes' : s.furnished === false ? 'no' : form.furnished,
    equipments: union(form.equipments, s.equipments),
    acceptedConditions: union(form.acceptedConditions, s.acceptedConditions),
    roomsMin: num(form.roomsMin, s.roomsMin),
    bedroomsMin: num(form.bedroomsMin, s.bedroomsMin),
    pets: s.petsRequired ? 'yes' : form.pets,
    districts: union(form.districts.split(',').map((d) => d.trim()).filter(Boolean), s.districts).join(', '),
    centerLat: form.centerLat, centerLng: form.centerLng, maxDistanceKm: form.maxDistanceKm,
  };
}

export function scoreStatus(score: number): DsBadgeStatus {
  if (score >= 80) return 'success';
  if (score >= 60) return 'info';
  return 'warning';
}

export function exclusionSummary(excluded: Record<string, number>): string | null {
  const parts = Object.entries(excluded)
    .filter(([, n]) => n > 0)
    .map(([k, n]) => `${n} (${EXCLUSION_LABELS[k] ?? k})`);
  return parts.length ? `Écartés : ${parts.join(', ')}` : null;
}

const n = (v: number) => new Intl.NumberFormat('fr-FR').format(v);

/** Projet du client en quelques lignes, pour la fiche du dossier (seulement ce qui est renseigné). */
export function projectSummary(c: DossierSearchCriteria): { label: string; value: string }[] {
  const range = (min: number | null, max: number | null, unit: string) =>
    min !== null && max !== null ? `${n(min)} à ${n(max)} ${unit}`
      : max !== null ? `Jusqu'à ${n(max)} ${unit}`
        : min !== null ? `À partir de ${n(min)} ${unit}` : null;
  const labels = (options: ChoiceOption[], v: string[]) => v.map((x) => optionLabel(options, x));
  const lines: [string, (string | null)[]][] = [
    ['Budget', [range(c.budgetMin, c.budgetMax, 'MAD')]],
    ['Bien', [
      ...labels(CATEGORY_OPTIONS, c.categories ?? []),
      c.roomsMin ? `${c.roomsMin} pièce${c.roomsMin > 1 ? 's' : ''} et plus` : null,
      c.bedroomsMin ? `${c.bedroomsMin} chambre${c.bedroomsMin > 1 ? 's' : ''} et plus` : null,
      range(c.surfaceMin, c.surfaceMax, 'm²'),
    ]],
    ['Projet', labels(TRANSACTION_OPTIONS, c.transactionTypes ?? [])],
    ['Villes', c.cities ?? []],
    ['Quartiers', [...(c.districts ?? []), c.maxDistanceKm ? `secteur de ${n(c.maxDistanceKm)} km` : null]],
    ['Souhaits', [
      ...labels(EQUIPMENT_OPTIONS, c.equipments ?? []),
      c.furnished === true ? 'Meublé' : c.furnished === false ? 'Non meublé' : null,
      c.petsRequired ? 'Animal accepté' : null,
    ]],
    ['État accepté', labels(CONDITION_OPTIONS, c.acceptedConditions ?? [])],
  ];
  return lines
    .map(([label, parts]) => ({ label, value: parts.filter(Boolean).join(', ') }))
    .filter((l) => l.value);
}

/** Critères de recherche d'un acheteur ou locataire (formulaire, et suggestion depuis les échanges). */
@Component({
  selector: 'app-dossier-criteria-form',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule,
    DsBadgeComponent,
    DsButtonComponent,
    DsFilterChipComponent,
    DsInputComponent,
    DsRadioGroupComponent,
    DsSkeletonComponent,
    ListingMapComponent,
    WriteActionDirective,
  ],
  templateUrl: './dossier-criteria-form.component.html',
  styleUrls: ['./dossier-criteria-form.component.scss'],
})
export class DossierCriteriaFormComponent implements OnInit {
  readonly dossierId = input.required<number>();
  /** Lecture déjà faite par Atlas (onglet « IA »), reprise à l'ouverture. */
  readonly prefill = input<CriteriaSuggestion | null>(null);
  readonly saved = output<DossierSearchCriteria>();

  private readonly api = inject(DossierMatchingApiService);
  private readonly toast = inject(DsToastService);

  readonly transactionOptions = TRANSACTION_OPTIONS;
  readonly categoryOptions = CATEGORY_OPTIONS;
  readonly equipmentOptions = EQUIPMENT_OPTIONS;
  readonly conditionOptions = CONDITION_OPTIONS;
  readonly petsOptions: DsRadioOption[] = [
    { value: 'any', label: 'Indifférent' },
    { value: 'yes', label: 'Oui, le client a un animal' },
  ];
  readonly furnishedOptions: DsRadioOption[] = [
    { value: 'any', label: 'Indifférent' },
    { value: 'yes', label: 'Meublé' },
    { value: 'no', label: 'Non meublé' },
  ];

  form: CriteriaForm = emptyForm();
  showSectorMap = false;

  /** Point choisi sur la carte : devient le centre du secteur recherché. */
  setSector(p: MapPoint): void {
    this.form.centerLat = String(p.latitude);
    this.form.centerLng = String(p.longitude);
  }
  get sectorLat(): number | null { const n = Number(this.form.centerLat); return this.form.centerLat !== '' && Number.isFinite(n) ? n : null; }
  get sectorLng(): number | null { const n = Number(this.form.centerLng); return this.form.centerLng !== '' && Number.isFinite(n) ? n : null; }
  clearSector(): void { this.form.centerLat = ''; this.form.centerLng = ''; this.form.maxDistanceKm = ''; this.showSectorMap = false; }
  readonly loadingCriteria = signal(true);
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);

  readonly suggesting = signal(false);
  readonly suggestion = signal<CriteriaSuggestion | null>(null);
  readonly suggestionLines = computed(() => {
    const s = this.suggestion();
    return s ? suggestionLines(s) : [];
  });

  /** Champs de la suggestion déjà dans le formulaire. */
  readonly added = signal<string[]>([]);
  readonly pendingLines = computed(() => this.suggestionLines().filter((l) => !this.added().includes(l.field)));
  readonly levels = EVIDENCE_LEVELS;

  suggest(): void {
    this.suggesting.set(true);
    this.api.suggestCriteria(this.dossierId()).subscribe({
      next: (s) => {
        this.suggesting.set(false);
        this.receive(s);
      },
      error: (err) => {
        this.suggesting.set(false);
        if (err?.status === 400) {
          this.toast.info("Ce dossier n'a encore ni note ni message du client");
        } else {
          this.toast.error('La suggestion de critères a échoué');
        }
      },
    });
  }

  applySuggestion(): void {
    const s = this.suggestion();
    if (!s) return;
    this.form = mergeSuggestion(this.form, this.only(s, this.pendingLines().map((l) => l.field)));
    this.suggestion.set(null);
    this.toast.success('Critères ajoutés au formulaire : vérifiez-les puis enregistrez');
  }

  /** Vérifié : dans le formulaire tout de suite. Le reste attend l'agent, ligne par ligne. */
  private receive(s: CriteriaSuggestion): void {
    const lines = suggestionLines(s);
    this.suggestion.set(s);
    if (!lines.length) {
      this.toast.info('Aucun critère clair trouvé dans les notes et messages du client');
      return;
    }
    const verified = lines.filter((l) => l.level === 'VERIFIED').map((l) => l.field);
    this.form = mergeSuggestion(this.form, this.only(s, verified));
    this.added.set(verified);
  }

  private only(s: CriteriaSuggestion, fields: string[]): Partial<DossierSearchCriteria> {
    return Object.fromEntries(Object.entries(s.suggestion).filter(([k]) => fields.includes(k)));
  }

  addField(field: string): void {
    const s = this.suggestion();
    if (!s) return;
    this.form = mergeSuggestion(this.form, this.only(s, [field]));
    this.added.update((a) => [...a, field]);
  }

  dismissSuggestion(): void {
    this.suggestion.set(null);
  }

  ngOnInit(): void {
    this.api.getCriteria(this.dossierId()).subscribe({
      next: (c) => {
        this.loadingCriteria.set(false);
        if (c) {
          this.form = criteriaToForm(c);
        }
        const read = this.prefill();
        if (read) this.receive(read);
      },
      error: () => {
        this.loadingCriteria.set(false);
        this.toast.error('Impossible de charger les critères de recherche');
      },
    });
  }

  isSelected(list: string[], value: string): boolean {
    return list.includes(value);
  }

  toggle(list: string[], value: string): void {
    const i = list.indexOf(value);
    if (i >= 0) list.splice(i, 1);
    else list.push(value);
  }

  saveAndSearch(): void {
    const criteria = formToCriteria(this.form);
    const error = validateCriteria(criteria);
    this.formError.set(error);
    if (error) return;
    this.saving.set(true);
    this.api.saveCriteria(this.dossierId(), criteria).subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.form = criteriaToForm(saved);
        this.saved.emit(saved);
      },
      error: (err) => {
        this.saving.set(false);
        this.formError.set(err?.error?.message || err?.error?.detail || "Les critères n'ont pas pu être enregistrés");
      },
    });
  }
}
