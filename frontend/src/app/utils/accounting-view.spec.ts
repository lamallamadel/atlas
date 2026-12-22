import { feeStatusLabel, formatCents, isIssued, parseAmount } from './accounting-view';

describe('accounting-view', () => {
  it('formats cents like the server', () => {
    expect(formatCents(1_200_000)).toBe('12 000,00 MAD');
    expect(formatCents(5)).toBe('0,05 MAD');
    expect(formatCents(null)).toBe('—');
  });

  it('reads a typed amount into cents', () => {
    expect(parseAmount('1 234,50')).toBe(123_450);
    expect(parseAmount('12000')).toBe(1_200_000);
    expect(parseAmount('12,345')).toBeNull();
    expect(parseAmount('abc')).toBeNull();
  });

  it('never calls a request an invoice before the software issued it', () => {
    expect(feeStatusLabel({ status: 'READY', kind: 'INVOICE' })).toBe('En attente d’émission');
    expect(feeStatusLabel({ status: 'ISSUING', kind: 'INVOICE' })).toBe('En attente d’émission');
    expect(feeStatusLabel({ status: 'ISSUED', kind: 'CREDIT_NOTE' })).toBe('Avoir émis');
    expect(isIssued('READY')).toBe(false);
    expect(isIssued('PARTIALLY_PAID')).toBe(true);
  });
});
