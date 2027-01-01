import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DsDialogService } from '../../design-system';
import { AgencyAccessService } from '../../services/agency-access.service';
import { DossierFinance, DossierFinanceApiService, DossierFinanceState } from '../../services/dossier-finance-api.service';
import { FeatureService } from '../../services/feature.service';
import { financingNote, solvencyNote } from '../../utils/dossier-finance-view';
import { DossierFinanceDialogComponent } from './dossier-finance-dialog.component';
import { DossierFinanceComponent } from './dossier-finance.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => text(b) === label);
const facts = (el: HTMLElement) => [...el.querySelectorAll('dl > div')].map(d => [text(d.querySelector('dt')), text(d.querySelector('dd'))]);

const state = (over: Partial<DossierFinanceState> = {}): DossierFinanceState =>
  ({ dossierId: 12, kind: 'FINANCING', canView: true, filled: true, updatedAt: '2026-12-30T10:00:00', updatedBy: 'Amine Tazi', ...over });

const FINANCING: DossierFinance = {
  dossierId: 12, kind: 'FINANCING', filled: true, solvency: null, updatedAt: '2026-12-30T10:00:00', updatedBy: 'Amine Tazi',
  financing: { downPayment: 400000, loanAmount: 1200000, bankAgreement: 'IN_PROGRESS', capacity: 1600000, budget: 1800000,
    downPaymentShare: 22.2, coversBudget: false, shortfall: 200000 },
};
const SOLVENCY: DossierFinance = {
  dossierId: 12, kind: 'SOLVENCY', filled: true, financing: null, updatedAt: '2026-12-30T10:00:00', updatedBy: 'Amine Tazi',
  solvency: { employmentStatus: 'PERMANENT', occupation: 'Ingénieure portuaire', monthlyNetIncome: 18000, rent: 7000, effortRate: 38.9,
    thresholdPercent: 33, aboveThreshold: true },
};

describe('DossierFinanceComponent (SF-03 EX-CRM-064 à 068)', () => {
  function create(opts: {
    state?: DossierFinanceState; api?: Partial<Record<keyof DossierFinanceApiService, unknown>>; enabled?: boolean; ready?: boolean; readOnly?: boolean;
  } = {}) {
    const api = { state: vi.fn(() => of(opts.state ?? state())), read: vi.fn(() => of(FINANCING)), save: vi.fn(), erase: vi.fn(), ...opts.api };
    const ready = signal(opts.ready ?? true);
    const features = { ready, load: vi.fn(), isEnabled: vi.fn(() => opts.enabled ?? true) };
    const closed = new Subject<unknown>();
    const dialogs = { open: vi.fn(() => ({ closed })) };
    TestBed.configureTestingModule({
      imports: [DossierFinanceComponent],
      providers: [
        { provide: DossierFinanceApiService, useValue: api },
        { provide: FeatureService, useValue: features },
        { provide: DsDialogService, useValue: dialogs },
        { provide: AgencyAccessService, useValue: { readOnly: () => opts.readOnly ?? false, reason: () => 'Abonnement en lecture seule' } },
      ],
    });
    const fixture = TestBed.createComponent(DossierFinanceComponent);
    fixture.componentRef.setInput('dossierId', 12);
    fixture.componentRef.setInput('caseType', 'CRM_LEAD_BUY');
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, api, features, dialogs, closed, ready };
  }

  it('masquée par défaut : qui a renseigné et quand, aucun montant, aucune lecture tracée', () => {
    const { el, api } = create();
    expect(api.state).toHaveBeenCalledWith(12);
    expect(api.read).not.toHaveBeenCalled();
    expect(text(el.querySelector('h2'))).toBe('Financement');
    expect(text(el)).toContain('Renseigné par Amine Tazi le 30 décembre 2026. Les montants sont masqués.');
    expect(text(el)).toContain('Chaque affichage est noté dans le journal de l’agence.');
    expect(text(el)).not.toMatch(/MAD|%/);
    expect(el.querySelector('dl')).toBeNull();
    expect(el.querySelector('button[aria-label="Afficher le financement"]')).not.toBeNull();
  });

  it('« Afficher » lit les montants une fois : apport et sa part, crédit, accord, jauge et ce qui manque', () => {
    const { fixture, el, api } = create();
    button(el, 'Afficher')!.click();
    fixture.detectChanges();
    expect(api.read).toHaveBeenCalledTimes(1);
    expect(facts(el)).toEqual([
      ['Apport', expect.stringMatching(/^400\s000 MAD \(22,2 % du budget\)$/)],
      ['Crédit envisagé', expect.stringMatching(/^1\s200\s000 MAD$/)],
      ['Accord de principe', 'En cours'],
    ]);
    const bar = el.querySelector('[role="progressbar"]')!;
    expect(bar.getAttribute('aria-label')).toBe('Part de l’apport dans le budget : 22,2 %');
    expect(bar.getAttribute('aria-valuenow')).toBe('22.2');
    expect(text(el.querySelector('.df-gauge'))).toMatch(/Il manque 200\s000 MAD pour atteindre le budget de 1\s800\s000 MAD\./);
    expect(button(el, 'Afficher')).toBeUndefined();
  });

  it('« Masquer » retire les montants de l’écran sans rien relire', () => {
    const { fixture, el, api } = create();
    button(el, 'Afficher')!.click();
    fixture.detectChanges();
    button(el, 'Masquer')!.click();
    fixture.detectChanges();
    expect(text(el)).not.toMatch(/MAD/);
    expect(text(el)).toContain('Les montants sont masqués.');
    expect(api.read).toHaveBeenCalledTimes(1);
  });

  it('location : « Solvabilité », taux d’effort au-dessus du seuil de l’agence', () => {
    const { fixture, el } = create({ state: state({ kind: 'SOLVENCY' }), api: { read: vi.fn(() => of(SOLVENCY)) } });
    expect(text(el.querySelector('h2'))).toBe('Solvabilité');
    el.querySelector<HTMLButtonElement>('button[aria-label="Afficher la solvabilité"]')!.click();
    fixture.detectChanges();
    expect(facts(el)).toEqual([
      ['Situation', 'Salarié en CDI'], ['Profession', 'Ingénieure portuaire'], ['Revenu mensuel net', expect.stringMatching(/^18\s000 MAD$/)]]);
    const bar = el.querySelector('[role="progressbar"]')!;
    expect(bar.getAttribute('aria-label')).toBe('Taux d’effort : loyer sur revenu net : 38,9 %');
    expect(text(el.querySelector('.df-gauge'))).toContain('Au-dessus du seuil de confort de 33 % : prévoir un garant.');
  });

  it('phrases de la jauge : budget couvert, seuil respecté, donnée manquante', () => {
    expect(financingNote({ ...FINANCING.financing!, coversBudget: true, shortfall: null })).toMatch(/^Apport et crédit couvrent le budget de 1\s800\s000 MAD\.$/);
    expect(financingNote({ ...FINANCING.financing!, budget: null, coversBudget: null, shortfall: null }))
      .toBe('Indiquez le budget maximum dans son projet pour le comparer à l’apport et au crédit.');
    expect(solvencyNote({ ...SOLVENCY.solvency!, effortRate: 30, aboveThreshold: false })).toBe('Sous le seuil de confort de 33 %.');
    expect(solvencyNote({ ...SOLVENCY.solvency!, rent: null, effortRate: null, aboveThreshold: null }))
      .toBe('Indiquez le loyer maximum dans son projet pour calculer le taux d’effort.');
    expect(solvencyNote({ ...SOLVENCY.solvency!, monthlyNetIncome: null, effortRate: null, aboveThreshold: null }))
      .toBe('Indiquez le revenu mensuel net pour calculer le taux d’effort.');
  });

  it('rien de renseigné : l’invitation ouvre la saisie, puis la carte montre ce qui vient d’être enregistré', () => {
    const { fixture, el, api, dialogs, closed } = create({ state: state({ filled: false, updatedAt: null, updatedBy: null }) });
    expect(text(el)).toContain('Apport, crédit envisagé et accord de la banque : ce qui dit si le budget tient.');
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    button(el, 'Renseigner le financement')!.click();
    expect(dialogs.open).toHaveBeenCalledWith(DossierFinanceDialogComponent, { width: '520px', data: { dossierId: 12, kind: 'FINANCING', finance: null } });
    closed.next(FINANCING);
    fixture.detectChanges();
    expect(facts(el).map(f => f[0])).toEqual(['Apport', 'Crédit envisagé', 'Accord de principe']);
    expect(changed).toHaveBeenCalledTimes(1);
    // Ce que l'agent vient de saisir s'affiche sans lecture supplémentaire.
    expect(api.read).not.toHaveBeenCalled();
  });

  it('ni agent du dossier ni manager : la carte le dit, sans bouton ni appel aux montants', () => {
    const { el, api } = create({ state: state({ canView: false, filled: false, updatedAt: null, updatedBy: null }) });
    expect(text(el.querySelector('h2'))).toBe('Financement');
    expect(text(el)).toContain('Réservé à l’agent du dossier et aux managers.');
    expect(el.querySelectorAll('button').length).toBe(0);
    expect(api.read).not.toHaveBeenCalled();
  });

  it('module éteint : aucune carte, aucun appel', () => {
    const { fixture, el, api } = create({ enabled: false });
    expect(api.state).not.toHaveBeenCalled();
    expect(el.querySelector('ds-card')).toBeNull();
    expect((fixture.nativeElement as HTMLElement).style.display).toBe('none');
  });

  it('tant que la liste des modules n’a pas répondu, la carte n’appelle rien', () => {
    const { fixture, el, api, ready } = create({ ready: false });
    expect(api.state).not.toHaveBeenCalled();
    expect(el.style.display).toBe('none');
    ready.set(true);
    fixture.detectChanges();
    expect(api.state).toHaveBeenCalledWith(12);
    expect(text(el.querySelector('h2'))).toBe('Financement');
  });

  it('type sans financement ni solvabilité : la carte ne prend aucune place', () => {
    const { el } = create({ state: state({ kind: null, canView: false, filled: false }) });
    expect(el.querySelector('ds-card')).toBeNull();
    expect(el.style.display).toBe('none');
  });

  it('autre dossier : la carte repart masquée', () => {
    const { fixture, el, api } = create();
    button(el, 'Afficher')!.click();
    fixture.detectChanges();
    expect(el.querySelector('dl')).not.toBeNull();
    fixture.componentRef.setInput('dossierId', 13);
    fixture.detectChanges();
    expect(api.state).toHaveBeenLastCalledWith(13);
    expect(el.querySelector('dl')).toBeNull();
    expect(api.read).toHaveBeenCalledTimes(1);
  });

  it('le budget du projet change : les ratios affichés sont relus ; masquée, la carte ne lit rien', () => {
    const { fixture, el, api } = create();
    fixture.componentRef.setInput('budget', 1800000);
    fixture.detectChanges();
    expect(api.read).not.toHaveBeenCalled();
    button(el, 'Afficher')!.click();
    fixture.detectChanges();
    fixture.componentRef.setInput('budget', 2000000);
    fixture.detectChanges();
    expect(api.read).toHaveBeenCalledTimes(2);
  });

  it('« Effacer » demande confirmation, puis la carte revient à son invitation', () => {
    const erased = state({ filled: false, updatedAt: null, updatedBy: null });
    const { fixture, el, api, dialogs, closed } = create({ api: { erase: vi.fn(() => of(erased)) } });
    button(el, 'Afficher')!.click();
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('button[aria-label="Effacer le financement"]')!.click();
    expect(dialogs.open).toHaveBeenCalledTimes(1);
    expect(api.erase).not.toHaveBeenCalled();
    closed.next(true);
    fixture.detectChanges();
    expect(api.erase).toHaveBeenCalledWith(12);
    expect(button(el, 'Renseigner le financement')).toBeDefined();
    expect(text(el)).not.toMatch(/MAD/);
  });

  it('refus du serveur à l’affichage : le message est montré, la carte reste masquée', () => {
    const refusal = { error: { detail: 'FINANCE_RESTRICTED: le financement et la solvabilité sont réservés à l\'agent du dossier et aux managers.' } };
    const { fixture, el } = create({ api: { read: vi.fn(() => throwError(() => refusal)) } });
    button(el, 'Afficher')!.click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toBe('Le financement et la solvabilité sont réservés à l\'agent du dossier et aux managers.');
    expect(el.querySelector('dl')).toBeNull();
  });

  it('chargement en échec : message et « Réessayer »', () => {
    const calls = vi.fn().mockReturnValueOnce(throwError(() => new Error('réseau'))).mockReturnValue(of(state()));
    const { fixture, el } = create({ api: { state: calls } });
    expect(text(el.querySelector('[role="alert"]'))).toBe('Cette carte n’a pas pu être chargée.');
    button(el, 'Réessayer')!.click();
    fixture.detectChanges();
    expect(text(el.querySelector('h2'))).toBe('Financement');
  });

  it('abonnement en lecture seule : afficher reste possible, modifier et effacer ne font rien', () => {
    const { fixture, el, api, dialogs } = create({ readOnly: true });
    button(el, 'Afficher')!.click();
    fixture.detectChanges();
    expect(api.read).toHaveBeenCalledTimes(1);
    button(el, 'Modifier')!.click();
    button(el, 'Effacer')!.click();
    expect(dialogs.open).not.toHaveBeenCalled();
  });
});
