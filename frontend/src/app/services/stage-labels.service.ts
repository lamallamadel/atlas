import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { setAgencyStageLabels } from '../utils/dossier-stages';

/** Une ligne du référentiel de l'agence (GET /api/referentials?category=…). */
interface ReferentialItem {
  code: string;
  label: string | null;
}

/**
 * Libellés des étapes tels que l'agence les a écrits (référentiel `CASE_STATUS`, SF-03 EX-CRM-048).
 * Chargés une fois par session ; en cas d'échec, les écrans gardent les libellés par défaut du serveur.
 */
@Injectable({ providedIn: 'root' })
export class StageLabelsService {
  private readonly http = inject(HttpClient);
  private loaded = false;

  load(): void {
    if (this.loaded) return;
    this.loaded = true;
    this.http.get<ReferentialItem[]>('/api/referentials', { params: { category: 'CASE_STATUS', activeOnly: 'false' } }).subscribe({
      next: items => setAgencyStageLabels(items ?? []),
      error: () => { this.loaded = false; },
    });
  }
}
