import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { jsPDF } from 'jspdf';
import { ReportApiService, ReportColumn } from './report-api.service';

/** Les vraies bibliothèques, sans simulation : une mise à jour qui change leur API casse ce test. */
describe('exports des rapports', () => {
  const columns: ReportColumn[] = [{ field: 'nom', header: 'Nom' }, { field: 'total', header: 'Total', format: 'number' }];
  const rows = [{ nom: 'Malabata; "vue mer"', total: 1200 }];
  const api = jsPDF.API as unknown as Record<string, (...args: unknown[]) => unknown>;
  let service: ReportApiService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient()] });
    service = TestBed.inject(ReportApiService);
  });
  afterEach(() => vi.restoreAllMocks());

  it('writes the report table in a PDF', async () => {
    let written = '';
    api['save'] = function (this: jsPDF) { written = this.output(); };
    await service.exportToPDF(rows, columns, { title: 'Ventes' }, 'ventes.pdf');
    delete api['save'];
    expect(written).toContain('(Ventes)');
    expect(written).toContain('Malabata');
  });

  it('writes a file that Excel reads, with accents and separators kept', async () => {
    const download = vi.fn();
    (service as unknown as { downloadFile: unknown }).downloadFile = download;
    await service.exportToExcel(rows, columns, 'ventes.xlsx');
    const [blob, name] = download.mock.calls[0] as [Blob, string];
    expect(name).toBe('ventes.csv');
    const bytes = await new Promise<Uint8Array>(done => {
      const reader = new FileReader();
      reader.onload = () => done(new Uint8Array(reader.result as ArrayBuffer));
      reader.readAsArrayBuffer(blob);
    });
    expect([...bytes.slice(0, 3)]).toEqual([0xef, 0xbb, 0xbf]);
    expect(new TextDecoder().decode(bytes)).toContain('""vue mer""');
  });
});
