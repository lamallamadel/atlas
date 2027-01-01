import { TestBed } from '@angular/core/testing';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DossierFinance, DossierFinanceApiService } from '../../services/dossier-finance-api.service';
import { DossierFinanceDialogComponent, DossierFinanceDialogData } from './dossier-finance-dialog.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const labels = (el: HTMLElement) => [...el.querySelectorAll('label')].map(text);

const SAVED = { dossierId: 12, kind: 'FINANCING', filled: true } as DossierFinance;
const FINANCING = {
  dossierId: 12, kind: 'FINANCING', filled: true, solvency: null, updatedAt: null, updatedBy: null,
  financing: { downPayment: 400000, loanAmount: 1200000, bankAgreement: 'OBTAINED', capacity: 1600000, budget: null, downPaymentShare: null, coversBudget: null, shortfall: null },
} as DossierFinance;

describe('DossierFinanceDialogComponent (SF-03 EX-CRM-064)', () => {
  function create(data: DossierFinanceDialogData, save = vi.fn(() => of(SAVED))) {
    const ref = { close: vi.fn() };
    TestBed.configureTestingModule({
      imports: [DossierFinanceDialogComponent],
      providers: [
        { provide: DIALOG_DATA, useValue: data },
        { provide: DialogRef, useValue: ref },
        { provide: DossierFinanceApiService, useValue: { save } },
      ],
    });
    const fixture = TestBed.createComponent(DossierFinanceDialogComponent);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, c: fixture.componentInstance, ref, save };
  }

  it('achat : apport, crédit envisagé, accord de principe ; seuls ces champs partent', () => {
    const { el, c, ref, save } = create({ dossierId: 12, kind: 'FINANCING', finance: null });
    expect(labels(el)).toEqual(['Apport (MAD)', 'Crédit envisagé (MAD)', 'Accord de principe']);
    expect(text(el)).toContain('Ces données restent réservées à l’agent du dossier et aux managers.');
    c.downPayment = 400000;
    c.loanAmount = '1200000';
    c.bankAgreement = 'IN_PROGRESS';
    c.save();
    expect(save).toHaveBeenCalledWith(12, { downPayment: 400000, loanAmount: 1200000, bankAgreement: 'IN_PROGRESS' });
    expect(ref.close).toHaveBeenCalledWith(SAVED);
  });

  it('location : situation, profession, revenu ; la profession est nettoyée de ses espaces', () => {
    const { el, c, save } = create({ dossierId: 12, kind: 'SOLVENCY', finance: null });
    expect(labels(el)).toEqual(['Situation professionnelle', 'Profession', 'Revenu mensuel net (MAD)']);
    c.employmentStatus = 'CIVIL_SERVANT';
    c.occupation = '  Enseignante  ';
    c.monthlyNetIncome = 9500;
    c.save();
    expect(save).toHaveBeenCalledWith(12, { employmentStatus: 'CIVIL_SERVANT', occupation: 'Enseignante', monthlyNetIncome: 9500 });
  });

  it('modification : les valeurs lues sont reprises ; un champ vidé part vide', () => {
    const { c, save } = create({ dossierId: 12, kind: 'FINANCING', finance: FINANCING });
    expect([c.downPayment, c.loanAmount, c.bankAgreement]).toEqual([400000, 1200000, 'OBTAINED']);
    c.loanAmount = '';
    c.bankAgreement = '';
    c.save();
    expect(save).toHaveBeenCalledWith(12, { downPayment: 400000, loanAmount: null, bankAgreement: null });
  });

  it('montant négatif ou profession trop longue : rien ne part, l’erreur est sous le champ', () => {
    const { fixture, el, c, save } = create({ dossierId: 12, kind: 'SOLVENCY', finance: null });
    c.monthlyNetIncome = -1;
    c.occupation = 'x'.repeat(81);
    c.save();
    fixture.detectChanges();
    expect(save).not.toHaveBeenCalled();
    expect([...el.querySelectorAll('[role="alert"]')].map(text)).toEqual([
      'La profession tient en 80 caractères.', 'Le revenu mensuel net ne peut pas être négatif.']);
  });

  it('refus du serveur : le message reste dans la fenêtre, qui ne se ferme pas', () => {
    const save = vi.fn(() => throwError(() => ({ error: { detail: 'Le crédit envisagé dépasse le montant accepté.' } })));
    const { fixture, el, c, ref } = create({ dossierId: 12, kind: 'FINANCING', finance: null }, save as never);
    c.loanAmount = 1;
    c.save();
    fixture.detectChanges();
    expect(text(el.querySelector('.df-error'))).toBe('Le crédit envisagé dépasse le montant accepté.');
    expect(ref.close).not.toHaveBeenCalled();
    expect(c.saving()).toBe(false);
  });
});
