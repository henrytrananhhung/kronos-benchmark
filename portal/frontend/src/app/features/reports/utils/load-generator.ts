import { InfrastructureResource } from '~/shared/models/monitoring.model';
import { ExecutionResult, Metrics, TransportError } from '~/shared/models/result.model';
import { count, whole } from '~/shared/utils/numbers';
import { INVALID_MEASUREMENT } from '~/shared/utils/signed';
import { deliveryOf, isLargeShortfall } from './delivery-share';

const TRANSPORT_ERRORS: Record<TransportError, string> = {
  DNS: 'name not found',
  CONNECTION: 'connection failed',
  TLS: 'secure connection failed',
  TIMEOUT: 'timeout',
  OTHER: 'other',
};

/**
 * What the evidence says about a limit on the side of Kronos. SIGNS: facts about Kronos itself, which make a limit possible
 * and never prove a cause. UNCLEAR: facts that do not even point to a side. NONE: no such fact, which proves nothing.
 */
export interface GeneratorConclusion {
  kind: 'SIGNS' | 'UNCLEAR' | 'NONE' | 'NOT_RECORDED';
  /** Whether it stands out as a warning. Iterations that k6 dropped do only with a large shortfall (decision 121). */
  alert: boolean;
  facts: string[];
}

/** Only from facts. There is no approved limit for the use of processor or memory, so they decide nothing here. */
export function generatorConclusion(
  execution: ExecutionResult,
  kronos: InfrastructureResource | null,
): GeneratorConclusion {
  const { metrics, generator, workload } = execution;
  if (!metrics && !generator) {
    return { kind: 'NOT_RECORDED', alert: false, facts: [] };
  }
  const signs: string[] = [];
  const unclear: string[] = [];
  let alert = false;
  if (generator?.k6ExitCode) {
    const code = generator.k6ExitCode;
    signs.push(`The load tool k6 ended with ${code > 0 ? `the error code ${code}` : 'an error'}.`);
    alert = true;
  }
  const natDrops = natDropsOf(kronos, workload.id);
  if (natDrops && natDrops > 0) {
    signs.push(
      `Cloud NAT, the way of Kronos to the internet, dropped ${count(natDrops, 'packet', 'packets')} in the minutes that touch the load.`,
    );
    alert = true;
  }
  if (metrics && metrics.dropped > 0) {
    const peak = generator?.peakVUs;
    if (peak !== undefined && peak >= 0 && peak < workload.maxVUs) {
      signs.push(droppedIterations(execution, metrics, peak));
      const delivery = deliveryOf(metrics);
      alert ||= delivery !== null && isLargeShortfall(delivery);
    } else {
      unclear.push(droppedIterations(execution, metrics, peak));
    }
  }
  if (metrics && Math.min(metrics.scheduled, metrics.submitted, metrics.dropped) < 0) {
    unclear.push('The numbers of planned, sent and dropped requests are invalid.');
  } else if (metrics && metrics.scheduled > metrics.submitted + metrics.dropped) {
    const missing = metrics.scheduled - metrics.submitted - metrics.dropped;
    unclear.push(
      `${count(missing, 'planned request was', 'planned requests were')} neither sent nor reported as dropped.`,
    );
  }
  const errors = transportErrors(execution);
  if (errors) {
    unclear.push(
      `Requests without a usable response in the whole test, warm-up included: ${errors}. The network, Kronos or the application can be the cause.`,
    );
  }
  if (!generator) {
    unclear.push('The use of processor, memory and network by the load generator is not recorded.');
  }
  return {
    kind: signs.length > 0 ? 'SIGNS' : unclear.length > 0 ? 'UNCLEAR' : 'NONE',
    alert,
    facts: [...signs, ...unclear],
  };
}

/**
 * What k6 says about the iterations that it did not start. They are of the whole test, unlike the shortfall of the measured
 * load. k6 drops one when no virtual user is free: then there were too few of them, or the answers came too slowly, and
 * these numbers cannot tell which. The virtual users that it reports are allocated, not busy.
 */
function droppedIterations(
  { workload }: ExecutionResult,
  metrics: Metrics,
  peak: number | undefined,
): string {
  const dropped = `k6 dropped ${count(metrics.dropped, 'iteration', 'iterations')} in the whole test, warm-up included`;
  if (workload.type === 'RACE') {
    return `${dropped}.`;
  }
  if (peak === undefined || peak < 0) {
    return `${dropped}. How many virtual users it had is not recorded.`;
  }
  if (peak >= workload.maxVUs) {
    const busy =
      workload.maxVUs === 1
        ? 'the only virtual user was'
        : `all ${whole(workload.maxVUs)} virtual users were`;
    return `${dropped}, because ${busy} busy. Too few virtual users, a limit of Kronos or slow responses can be the cause: these numbers do not show which.`;
  }
  const mostOpen = Math.max(0, ...(metrics.series ?? []).map(({ outstanding }) => outstanding));
  // Work that is finished later stays open without keeping a virtual user busy.
  const more =
    !metrics.completion && mostOpen > workload.preAllocatedVUs
      ? ` Up to ${whole(mostOpen)} operations were open at the same time, more than the ${count(workload.preAllocatedVUs, 'virtual user', 'virtual users')} prepared before the load.`
      : '';
  return `${dropped}, because no virtual user was free. It had allocated ${whole(peak)} of at most ${whole(workload.maxVUs)}.${more} Too few prepared virtual users or slow responses can be the cause: these numbers do not show which.`;
}

/** "timeout 3, connection failed 1", or null without any. */
export function transportErrors(execution: ExecutionResult): string | null {
  const errors = Object.entries(execution.generator?.transportErrors ?? {});
  return errors.length === 0
    ? null
    : errors
        .map(
          ([kind, count]) =>
            `${TRANSPORT_ERRORS[kind as TransportError] ?? kind} ${count < 0 ? INVALID_MEASUREMENT : whole(count)}`,
        )
        .join(', ');
}

/** In all minutes that touch the load. Null when Google has no value, which is not the same as zero. */
function natDropsOf(kronos: InfrastructureResource | null, executionId: string): number | null {
  return (
    kronos?.executions
      .find((execution) => execution.executionId === executionId)
      ?.metrics.find((metric) => metric.id === 'natDrops')?.overall ?? null
  );
}
