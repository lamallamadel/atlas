import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { ExportDonneesSettingsComponent } from './export-donnees-settings.component';
import { DataExportService, DataExportRequest } from '../../services/data-export.service';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const req = (over: Partial<DataExportRequest>): DataExportRequest => ({
  id: 1, orgId: 'A', requestType: 'full', requesterEmail: 'admin@agence.ma', requesterUserId: 'u', exportFormat: 'json',
  includeDocuments: true, includeAuditLogs: false, status: 'completed', downloadCount: 1, maxDownloads: 3,
  createdAt: '2026-12-08T10:00:00', updatedAt: '2026-12-08T10:00:10', downloadUrlExpiresAt: '2099-12-15T10:00:00', exportFileSizeBytes: 20480, ...over,
});

function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`« ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}

describe('Paramètres → Export des données', () => {
  function setup(list: DataExportRequest[]) {
    const api = {
      getExportRequests: vi.fn(() => of(list)),
      requestExport: vi.fn(() => of(req({ id: 2, status: 'pending' }))),
      downloadExport: vi.fn(() => of(new Blob(['{}']))),
    };
    TestBed.configureTestingModule({ imports: [ExportDonneesSettingsComponent], providers: [{ provide: DataExportService, useValue: api }] });
    const fixture = TestBed.createComponent(ExportDonneesSettingsComponent);
    fixture.detectChanges();
    return { fixture, api, el: fixture.nativeElement as HTMLElement };
  }

  it('says what the export holds and lists past exports in French', () => {
    const { el } = setup([req({}), req({ id: 3, status: 'failed', errorMessage: 'disk' })]);
    expect(text(el)).toContain('dossiers');
    expect(text(el)).toContain('fichiers des documents ne sont pas inclus');
    const rows = Array.from(el.querySelectorAll('tbody tr')).map((r) => text(r));
    expect(rows[0]).toContain('Prêt');
    expect(rows[0]).toContain('2 téléchargements restants');
    expect(rows[1]).toContain('Échec');
    expect(text(el)).not.toMatch(/completed|failed|pending/);
  });

  it('asks for a JSON export, with the audit log only when chosen', () => {
    const { el, fixture, api } = setup([]);
    (el.querySelector('input[type="checkbox"]') as HTMLInputElement).click();
    fixture.detectChanges();
    button(el, 'Demander un export').click();
    expect(api.requestExport).toHaveBeenCalledWith('full', 'json', true, true);
  });

  it('downloads a ready export', () => {
    const { el, api } = setup([req({})]);
    const url = vi.fn(() => 'blob:x');
    (URL as unknown as { createObjectURL: unknown }).createObjectURL = url;
    (URL as unknown as { revokeObjectURL: unknown }).revokeObjectURL = vi.fn();
    button(el.querySelector('tbody tr') as HTMLElement, 'Télécharger').click();
    expect(api.downloadExport).toHaveBeenCalledWith(1);
  });
});
