import { Check, ExecutionResult } from '~/shared/models/result.model';
import { deliveryOf, deliveryShare, warnedShortfall } from './delivery-share';

function execution(
  planned: number,
  sent: number,
  status: Check['status'] | null = 'REPORTED',
  dropped = planned - sent,
): ExecutionResult {
  return {
    metrics: { scheduled: planned, submitted: sent, dropped },
    checks: status ? [{ id: 'performance.load-delivered', status }] : [],
  } as unknown as ExecutionResult;
}

describe('deliveryShare', () => {
  it('is rounded to the nearest of two decimals', () => {
    expect(deliveryShare(57, 100)).toBe(57);
    expect(deliveryShare(113, 200)).toBe(56.5);
    expect(deliveryShare(286, 300)).toBe(95.33);
    expect(deliveryShare(181, 500)).toBe(36.2);
    expect(deliveryShare(2, 3)).toBe(66.67);
  });

  it('never shows a shortfall as the whole load, or a single request as nothing', () => {
    expect(deliveryShare(269_999, 270_000)).toBe(99.9996);
    expect(deliveryShare(1, 270_000)).toBe(0.0004);
  });

  it.each([
    [256_486, 94.99],
    [256_499, 94.9996],
    [256_500, 95],
    [256_501, 95.0004],
    [256_513, 95.005],
    [256_514, 95.01],
  ])(
    'keeps the decimals that show on which side of the limit it is: %i of 270,000',
    (sent, share) => {
      expect(deliveryShare(sent, 270_000)).toBe(share);
    },
  );

  it.each([300, 1_000, 15_000, 268_321, 270_000])(
    'shows a shortfall of 5% exactly when the report warns, with %i planned',
    (planned) => {
      const limit = Math.floor(planned / 20);
      for (let missing = limit - 30 < 0 ? 0 : limit - 30; missing <= limit + 30; missing++) {
        const shown = 100 - deliveryShare(planned - missing, planned)!;
        const warned = warnedShortfall(execution(planned, planned - missing)) !== null;
        expect({ missing, warned: shown >= 5 }).toEqual({ missing, warned });
      }
    },
  );

  it('shows a complete load as it is, and nothing without a plan', () => {
    expect(deliveryShare(300, 300)).toBe(100);
    expect(deliveryShare(9, 6)).toBe(150);
    expect(deliveryShare(255_002, 255_000)).toBe(100.001);
    expect(deliveryShare(0, 0)).toBeNull();
  });
});

describe('deliveryOf', () => {
  it('counts what is missing from the measured load, never the iterations that k6 dropped in the whole test', () => {
    const { metrics } = execution(270_000, 268_942, 'REPORTED', 1_072);

    expect(deliveryOf(metrics)).toEqual({
      planned: 270_000,
      sent: 268_942,
      missing: 1_058,
      share: 99.61,
    });
  });

  it('has no numbers for a load that was not measured', () => {
    expect(deliveryOf(null)).toBeNull();
  });

  it('calculates nothing from a count below zero', () => {
    expect(deliveryOf(execution(1_000, -5).metrics)?.missing).toBeNaN();
    expect(deliveryOf(execution(-10, 0).metrics)?.missing).toBeNaN();
  });
});

describe('warnedShortfall', () => {
  it.each([
    ['nothing is missing', 270_000, 270_000],
    ['less than 1% is missing', 270_000, 268_942],
    ['one request fewer than 5% is missing', 270_000, 256_501],
  ])('does not warn when %s', (_, planned, sent) => {
    expect(warnedShortfall(execution(planned, sent))).toBeNull();
  });

  it.each([
    ['exactly 5% is missing', 270_000, 256_500, 13_500],
    ['more than 5% is missing', 270_000, 200_000, 70_000],
    ['nothing was sent', 300, 0, 300],
  ])('warns when %s', (_, planned, sent, missing) => {
    expect(warnedShortfall(execution(planned, sent))?.missing).toBe(missing);
  });

  it('ignores the iterations that k6 dropped outside the measured load', () => {
    expect(warnedShortfall(execution(1_000, 999, 'REPORTED', 400))).toBeNull();
    expect(warnedShortfall(execution(1_000, 900, 'REPORTED', 0))?.missing).toBe(100);
  });

  it('leaves a shortfall that needs a review to the findings, and does not warn without a check', () => {
    expect(warnedShortfall(execution(1_000, 500, 'INVALID'))).toBeNull();
    expect(warnedShortfall(execution(1_000, 500, null))).toBeNull();
  });

  it('does not warn about missing or invalid numbers', () => {
    expect(warnedShortfall({ ...execution(1, 1), metrics: null })).toBeNull();
    expect(warnedShortfall(execution(0, 0))).toBeNull();
    expect(warnedShortfall(execution(1_000, -5))).toBeNull();
    expect(warnedShortfall(execution(-10, -20))).toBeNull();
  });
});
