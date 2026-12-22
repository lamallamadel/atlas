import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AccountingSettingsComponent, daysBefore } from './accounting-settings.component';
import { AuthService } from '../../services/auth.service';
import type { AccountingConnection, AccountingMappings } from '../../services/accounting-api.service';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

const OFF: AccountingConnection = {
  status: 'DECONNECTEE', provider: null, baseUrl: null, database: null, login: null, transport: null, serverVersion: null,
  companyName: null, companyVat: null, keyExpiresOn: null, lockDate: null, taxLockDate: null, setupReadAt: null, ready: false, warnings: [],
};

const ON: AccountingConnection = {
  ...OFF, status: 'CONNECTEE', provider: 'ODOO', baseUrl: 'https://agence.odoo.com', database: 'agence', serverVersion: '19.0',
  companyName: 'Agence du Port SARL', companyVat: '001234567000089', keyExpiresOn: null, ready: false,
};

const MAPPINGS: AccountingMappings = {
  setup: {
    taxes: [{ id: 11, name: 'TVA 20 % ventes', rate: 20, priceIncluded: false }],
    journals: [{ id: 21, name: 'Ventes', code: 'VTE', type: 'sale' }],
    products: [{ id: 31, name: 'Honoraires', reference: 'HON' }],
  },
  taxes: [{ key: '20', label: 'TVA 20 %', validFrom: null, remoteId: null, remoteLabel: null, cgncAccount: null, proposedRemoteId: 11, cgncHint: '4455' }],
  journals: [{ key: 'SALES', label: 'Journal des ventes', validFrom: null, remoteId: 21, remoteLabel: 'Ventes', cgncAccount: '7124', proposedRemoteId: null, cgncHint: '7124' }],
  fees: [{ key: 'SALE_COMMISSION', label: 'Honoraires de vente', validFrom: null, remoteId: null, remoteLabel: null, cgncAccount: null, proposedRemoteId: null, cgncHint: '7124' }],
  missing: ['SALE_COMMISSION'],
};

describe('Paramètres — logiciel comptable', () => {
  let http: HttpTestingController;

  function create(role: string, connection: AccountingConnection) {
    TestBed.configureTestingModule({
      imports: [AccountingSettingsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { hasRole: (r: string) => r === role } }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AccountingSettingsComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/integrations/accounting/connection').flush(connection);
    if (connection.status !== 'DECONNECTEE') http.expectOne('/api/v1/integrations/accounting/mappings').flush(MAPPINGS);
    fixture.detectChanges();
    return fixture;
  }

  it('lets the admin link Odoo, and never shows the key again', () => {
    const fixture = create('ADMIN', OFF);
    const cmp = fixture.componentInstance;
    cmp.form = { baseUrl: 'https://agence.odoo.com', database: 'agence', login: '', apiKey: 'secret-key', keyExpiresOn: '2027-03-01' };
    cmp.connect();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/integrations/accounting/connection');
    expect(req.request.body).toEqual({ provider: 'ODOO', baseUrl: 'https://agence.odoo.com', database: 'agence', login: null, apiKey: 'secret-key', keyExpiresOn: '2027-03-01' });
    req.flush(ON);
    http.expectOne('/api/v1/integrations/accounting/mappings').flush(MAPPINGS);
    fixture.detectChanges();
    expect(cmp.form.apiKey).toBe('');
    expect(text(fixture.nativeElement)).toContain('Agence du Port SARL');
    expect(text(fixture.nativeElement)).not.toContain('secret-key');
  });

  it('keeps the manager on reading only', () => {
    const el = create('MANAGER', OFF).nativeElement as HTMLElement;
    expect(text(el)).toContain('Seul l’administrateur de l’agence le relie.');
    expect(el.querySelector('input[name="apiKey"]')).toBeNull();
  });

  it('preselects what Atlas proposes and sends only the chosen mappings', () => {
    const fixture = create('ADMIN', ON);
    const cmp = fixture.componentInstance;
    expect(text(fixture.nativeElement)).toContain('Correspondances incomplètes');
    expect(text(fixture.nativeElement)).toContain('Proposé par Atlas d’après le logiciel, à confirmer.');
    cmp.saveMappings();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/integrations/accounting/mappings');
    expect(req.request.body).toEqual({
      taxes: [{ tvaRate: 20, validFrom: null, remoteId: 11, cgncAccount: null }],
      journals: [{ usage: 'SALES', remoteId: 21, cgncAccount: '7124' }],
      fees: [],
    });
  });

  it('counts the days left before the key expires', () => {
    expect(daysBefore('2027-01-10', new Date(2027, 0, 1))).toBe(9);
    expect(daysBefore('2026-12-31', new Date(2027, 0, 1))).toBe(-1);
    expect(daysBefore(null)).toBeNull();
  });
});
