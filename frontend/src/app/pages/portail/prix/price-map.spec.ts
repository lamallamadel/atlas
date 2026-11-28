import { priceScale } from './price-map.component';

describe('priceScale', () => {
  it('spans the ranges shown, with a small margin, never below zero', () => {
    const s = priceScale([
      { area: 'A', median: 15000, q1: 14000, q3: 16000, sample: 4 },
      { area: 'B', median: 18000, q1: 17000, q3: 19000, sample: 3 },
    ]);
    expect(s.lo).toBe(14000 - 380);
    expect(s.hi).toBe(19000 + 380);
    expect(priceScale([])).toEqual({ lo: 0, hi: 1 });
    expect(priceScale([{ area: 'C', median: 50, q1: 50, q3: 50, sample: 3 }]).lo).toBeGreaterThanOrEqual(0);
  });
});
