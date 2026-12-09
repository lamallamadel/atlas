import { TestBed } from '@angular/core/testing';
import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { UtilisationApiComponent } from './utilisation-api.component';
import { ApiUsageStats, DeveloperPortalApiService } from '../../services/developer-portal-api.service';

registerLocaleData(localeFr, 'fr-FR');

const text = (el: HTMLElement) => (el.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');

function stats(days: number, requests: number): ApiUsageStats {
  const daily = Array.from({ length: days }, (_, i) => ({
    date: `2026-12-${String(i + 1).padStart(2, '0')}`.slice(0, 10),
    requests: i === days - 1 ? requests : 0,
    errors: i === days - 1 && requests ? 1 : 0,
    rateLimited: 0,
  }));
  return {
    days, from: daily[0].date, to: daily[days - 1].date,
    totals: { requests, errors: requests ? 1 : 0, rateLimited: requests ? 1 : 0, avgResponseMs: requests ? 42.4 : null },
    daily,
    endpoints: requests ? [{ endpoint: 'GET /api/public/v1/dossiers/{id}', requests, errors: 1, avgResponseMs: 42.4 }] : [],
    keys: [{ id: 1, name: 'Site vitrine', prefix: 'ak_live', tier: 'FREE', status: 'ACTIVE', limitPerMinute: 60, requests, errors: 1, rateLimited: 1, lastUsedAt: requests ? '2026-12-07T10:15:00' : null }],
  };
}

describe('UtilisationApiComponent', () => {
  let api: { getUsageStats: ReturnType<typeof vi.fn> };

  function create() {
    TestBed.configureTestingModule({
      imports: [UtilisationApiComponent],
      providers: [{ provide: DeveloperPortalApiService, useValue: api }],
    });
    const fixture = TestBed.createComponent(UtilisationApiComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('shows totals, the error rate, the routes and each key with its limit', () => {
    api = { getUsageStats: vi.fn(() => of(stats(7, 8))) };
    const el: HTMLElement = create().nativeElement;
    expect(api.getUsageStats).toHaveBeenCalledWith(30);
    const tiles = Array.from(el.querySelectorAll('.us-tile')).map(t => [
      t.querySelector('.us-tile__label')!.textContent!.trim(),
      text(t.querySelector('.us-tile__value') as HTMLElement).trim(),
    ]);
    expect(tiles).toEqual([['Appels', '8'], ['En erreur', '1'], ['Refusés par la limite', '1'], ['Temps de réponse moyen', '42 ms']]);
    expect(text(el)).toContain('12,5 % des appels');
    expect(text(el)).toContain('GET /api/public/v1/dossiers/{id}');
    expect(text(el)).toContain('60 / min');
    expect(el.querySelector('[role="img"]')!.getAttribute('aria-label')).toContain('8 au total');
    // Une barre pour le seul jour avec des appels, et le tableau ne liste que ce jour-là.
    expect(el.querySelectorAll('.us-fill').length).toBe(1);
    expect(el.querySelectorAll('details tbody tr').length).toBe(1);
  });

  it('says when there was no call, never a curve of zeros', () => {
    api = { getUsageStats: vi.fn(() => of(stats(30, 0))) };
    const el: HTMLElement = create().nativeElement;
    expect(text(el)).toContain('Aucun appel de l’API sur cette période');
    expect(el.querySelector('.us-chart')).toBeNull();
    expect(text(el)).toContain('jamais');
  });

  it('reloads for another period and reports a failure', () => {
    api = { getUsageStats: vi.fn(() => of(stats(7, 3))) };
    const fixture = create();
    api.getUsageStats.mockReturnValue(throwError(() => new Error('down')));
    fixture.componentInstance.setDays('90');
    fixture.detectChanges();
    expect(api.getUsageStats).toHaveBeenLastCalledWith(90);
    expect(text(fixture.nativeElement)).toContain('Statistiques indisponibles');
  });
});
