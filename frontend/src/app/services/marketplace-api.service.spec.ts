import { compareToPeers, formatDelay, formatIndicator, performanceSummary } from './marketplace-api.service';

describe('formatDelay', () => {
  it('reads hours under two days, days beyond', () => {
    expect(formatDelay(null)).toBe('—');
    expect(formatDelay(5)).toBe('5 h');
    expect(formatDelay(30.25)).toBe('30,3 h');
    expect(formatDelay(60)).toBe('2,5 j');
  });
});

describe('performance indicators', () => {
  const ind = (metric: any, value: number | null, peerMedian: number | null = null, reliable = true) =>
    ({ metric, value, sample: reliable ? 5 : 1, peerMedian, reliable });

  it('formats each metric in its unit', () => {
    expect(formatIndicator('LEAD_RESPONSE_MINUTES', 14)).toBe('14 min');
    expect(formatIndicator('LEAD_RESPONSE_MINUTES', 150)).toBe('2,5 h');
    expect(formatIndicator('PROPOSAL_HOURS', 5.5)).toBe('5,5 h');
    expect(formatIndicator('PRICE_GAP_PERCENT', -2.5)).toBe('−2,5 %');
    expect(formatIndicator('COMPLETION_RATE', 80)).toBe('80 %');
    expect(formatIndicator('FIRST_OFFER_DAYS', null)).toBe('—');
  });

  it('compares to the peer median in the right direction', () => {
    expect(compareToPeers(ind('LEAD_RESPONSE_MINUTES', 14, 35))).toBe('better');
    expect(compareToPeers(ind('COMPLETION_RATE', 50, 80))).toBe('worse');
    expect(compareToPeers(ind('PRICE_GAP_PERCENT', -1, -4))).toBe('better');
    expect(compareToPeers(ind('PROPOSAL_HOURS', 10, 10.5))).toBe('even');
    expect(compareToPeers(ind('PROPOSAL_HOURS', 10, null))).toBeNull();
  });

  it('summarises only reliable indicators for owners', () => {
    const p = { indicators: [ind('LEAD_RESPONSE_MINUTES', 14), ind('COMPLETION_RATE', 100, null, false)] } as any;
    expect(performanceSummary(p)).toBe('Mesuré par Atlas : répond aux contacts en 14 min');
    expect(performanceSummary({ indicators: [] } as any)).toBeNull();
  });
});
