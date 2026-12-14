import {
  AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, EventEmitter, Input, NgZone, OnChanges,
  OnDestroy, Output, SimpleChanges, ViewChild, inject
} from '@angular/core';

export interface MapPoint { latitude: number; longitude: number; }

/** Un point exploitable : deux nombres dans les bornes terrestres. */
export function isValidPoint(lat: unknown, lng: unknown): boolean {
  return typeof lat === 'number' && typeof lng === 'number' && isFinite(lat) && isFinite(lng)
    && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;
}

/**
 * Carte OpenStreetMap d'un bien. Lecture seule, ou `editable` : clic ou déplacement du repère
 * (alternative au clavier : les champs latitude/longitude de l'écran appelant). En précision
 * « approximative » on dessine une zone au lieu d'un repère précis. Leaflet n'est chargé que
 * quand un point existe.
 */
@Component({
  selector: 'app-listing-map',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<div #host class="lm-host" role="img" [attr.aria-label]="label"></div>`,
  styles: [`
    :host { display: block; }
    .lm-host { height: var(--lm-height, 320px); width: 100%; border-radius: var(--ds-radius-md); overflow: hidden; background: var(--ds-bg-subtle); }
    :host ::ng-deep .lm-pin { width: 18px; height: 18px; border-radius: 50%; background: var(--ds-marine); border: 3px solid var(--ds-surface-1); box-shadow: 0 1px 4px rgba(0,0,0,.4); }
  `],
})
export class ListingMapComponent implements AfterViewInit, OnChanges, OnDestroy {
  @Input() latitude: number | null = null;
  @Input() longitude: number | null = null;
  @Input() precision: 'EXACT' | 'APPROXIMATE' | string | null = 'APPROXIMATE';
  @Input() radiusMeters = 300;
  @Input() editable = false;
  /** Texte alternatif : adresse ou quartier du bien. */
  @Input() label = 'Carte du bien';
  @Output() positionChange = new EventEmitter<MapPoint>();

  @ViewChild('host', { static: true }) host!: ElementRef<HTMLDivElement>;

  private readonly zone = inject(NgZone);
  private L: typeof import('leaflet') | null = null;
  private map: import('leaflet').Map | null = null;
  private layer: import('leaflet').Layer | null = null;
  private destroyed = false;

  ngAfterViewInit(): void { void this.render(); }

  ngOnChanges(changes: SimpleChanges): void {
    // Le premier rendu est fait par ngAfterViewInit.
    if (changes['latitude']?.firstChange && changes['longitude']?.firstChange) return;
    void this.render();
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    this.map?.remove();
    this.map = null;
  }

  private async render(): Promise<void> {
    if (!isValidPoint(this.latitude, this.longitude)) {
      if (!this.editable) return;
    }
    if (!this.L) {
      const mod = await import('leaflet');
      this.L = ((mod as unknown as { default?: typeof import('leaflet') }).default ?? mod) as typeof import('leaflet');
    }
    if (this.destroyed) return;
    const has = isValidPoint(this.latitude, this.longitude);
    const center: [number, number] = has ? [this.latitude as number, this.longitude as number] : [31.7917, -7.0926]; // Maroc
    this.zone.runOutsideAngular(() => {
      if (!this.map) {
        this.map = this.L!.map(this.host.nativeElement, { scrollWheelZoom: false, attributionControl: true })
          .setView(center, has ? 15 : 6);
        this.L!.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
          maxZoom: 19,
          attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
        }).addTo(this.map);
        if (this.editable) {
          this.map.on('click', (e: import('leaflet').LeafletMouseEvent) => this.emit(e.latlng.lat, e.latlng.lng));
        }
      } else if (has) {
        this.map.setView(center, Math.max(this.map.getZoom(), 15));
      }
      if (this.layer) { this.map.removeLayer(this.layer); this.layer = null; }
      if (!has) return;
      if (this.precision === 'APPROXIMATE' && !this.editable) {
        this.layer = this.L!.circle(center, { radius: this.radiusMeters, weight: 2 }).addTo(this.map);
      } else {
        const icon = this.L!.divIcon({ className: '', html: '<div class="lm-pin"></div>', iconSize: [18, 18], iconAnchor: [9, 9] });
        const marker = this.L!.marker(center, { icon, draggable: this.editable, keyboard: this.editable, alt: this.label });
        if (this.editable) {
          marker.on('dragend', () => { const p = marker.getLatLng(); this.emit(p.lat, p.lng); });
        }
        this.layer = marker.addTo(this.map);
      }
    });
  }

  private emit(lat: number, lng: number): void {
    const point = { latitude: Math.round(lat * 1e6) / 1e6, longitude: Math.round(lng * 1e6) / 1e6 };
    this.zone.run(() => this.positionChange.emit(point));
  }
}
