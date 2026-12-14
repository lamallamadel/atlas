import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ListingMapComponent, isValidPoint } from './listing-map.component';

describe('isValidPoint', () => {
  it('accepts real coordinates only', () => {
    expect(isValidPoint(33.57, -7.58)).toBe(true);
    expect(isValidPoint(133, 0)).toBe(false);
    expect(isValidPoint(null, 3)).toBe(false);
    expect(isValidPoint(NaN, 3)).toBe(false);
    expect(isValidPoint('33', '7')).toBe(false);
  });
});

describe('ListingMapComponent', () => {
  let fixture: ComponentFixture<ListingMapComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ListingMapComponent] });
    fixture = TestBed.createComponent(ListingMapComponent);
  });

  it('draws nothing and loads no map without a point (read-only)', async () => {
    fixture.componentInstance.latitude = null;
    fixture.componentInstance.longitude = null;
    fixture.detectChanges();
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('.leaflet-container')).toBeNull();
  });

  it('exposes the address as the accessible name and draws a map when a point exists', async () => {
    fixture.componentInstance.latitude = 33.5731;
    fixture.componentInstance.longitude = -7.5898;
    fixture.componentInstance.label = 'Maârif, Casablanca';
    fixture.detectChanges();
    await new Promise(r => setTimeout(r, 200));
    const host = fixture.nativeElement.querySelector('.lm-host') as HTMLElement;
    expect(host.getAttribute('aria-label')).toBe('Maârif, Casablanca');
    expect(host.classList.contains('leaflet-container')).toBe(true);
  });
});
