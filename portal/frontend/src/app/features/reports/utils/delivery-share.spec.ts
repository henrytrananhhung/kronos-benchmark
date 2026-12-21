import { deliveryShare } from './delivery-share';

describe('deliveryShare', () => {
  it('never shows a shortfall as the whole target', () => {
    expect(deliveryShare(269_999, 270_000)).toBe(99.99);
    expect(deliveryShare(286, 300)).toBe(95.33);
  });

  it('shows a complete load as it is, and nothing without a plan', () => {
    expect(deliveryShare(300, 300)).toBe(100);
    expect(deliveryShare(9, 6)).toBe(150);
    expect(deliveryShare(0, 0)).toBeNull();
  });
});
