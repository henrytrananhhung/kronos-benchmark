import { ExecutionResult, Metrics } from '~/shared/models/result.model';

/** The check of the delivery of the load, written by the worker. */
const DELIVERY_CHECK = 'performance.load-delivered';

/**
 * From this share of the planned requests on, a shortfall of the load gets a warning. It decides only what the report
 * emphasizes (decision 121): the verdict, the check of the worker and its proposed tolerance know nothing of it.
 */
const WARNING_PERCENT = 5;

/** Nothing, the limit of the warning and the whole load: the shares that say more than a number. */
const TELLING_SHARES = [0, 100 - WARNING_PERCENT, 100];

/**
 * A share of the planned load in percent, rounded to two decimals. Where that would make it one of the telling shares
 * that it is not, it keeps as many decimals as it takes: 269,999 of 270,000 is 99.9996% and never claims the whole load,
 * and 256,501 is 95.0004%. With 95.00% the report would show a shortfall of 5% and not warn about it. The templates show
 * every decimal that is left.
 */
export function deliveryShare(part: number, total: number): number | null {
  if (total <= 0) {
    return null;
  }
  const rounded = (scale: number) => Math.round((part * 100 * scale) / total) / scale;
  const misleading = (share: number) =>
    TELLING_SHARES.includes(share) && part * 100 !== total * share;
  let scale = 100;
  while (misleading(rounded(scale))) {
    scale *= 10;
  }
  return rounded(scale);
}

/** What Kronos sent of the planned requests of the measured load. Warm-up and dropped iterations of k6 are not in it. */
export interface Delivery {
  planned: number;
  sent: number;
  /** Planned and not sent. Zero when everything was sent. NaN when a count is below zero, a fault of the measurement. */
  missing: number;
  /** Sent of planned in percent, see deliveryShare. Null when nothing was planned. */
  share: number | null;
}

export function deliveryOf(metrics: Metrics | null): Delivery | null {
  if (!metrics) {
    return null;
  }
  const { scheduled: planned, submitted: sent } = metrics;
  return {
    planned,
    sent,
    missing: planned < 0 || sent < 0 ? NaN : Math.max(0, planned - sent),
    share: deliveryShare(sent, planned),
  };
}

/** Whether 5% or more of the planned requests are missing. In whole numbers, so that exactly 5% counts. */
export function isLargeShortfall({ planned, missing }: Delivery): boolean {
  return planned > 0 && missing * 100 >= planned * WARNING_PERCENT;
}

/**
 * The shortfall that the report warns about: a large one that the worker reported. One that needs a review is a finding
 * of its own, whatever its size, and stands with the other findings.
 */
export function warnedShortfall({ metrics, checks }: ExecutionResult): Delivery | null {
  const delivery = deliveryOf(metrics);
  const reported = checks.some(({ id, status }) => id === DELIVERY_CHECK && status === 'REPORTED');
  return delivery && reported && isLargeShortfall(delivery) ? delivery : null;
}
