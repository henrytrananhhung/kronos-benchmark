import { InfrastructureResource } from '~/shared/models/monitoring.model';
import { ExecutionResult, TransportError } from '~/shared/models/result.model';
import { whole } from '~/shared/utils/numbers';
import { INVALID_MEASUREMENT } from '~/shared/utils/signed';

const TRANSPORT_ERRORS: Record<TransportError, string> = {
  DNS: 'name not found',
  CONNECTION: 'connection failed',
  TLS: 'secure connection failed',
  TIMEOUT: 'timeout',
  OTHER: 'other',
};

/**
 * What the evidence says about a limit on the side of Kronos. SIGNS: facts that can only come from Kronos. UNCLEAR: facts
 * with more than one possible cause. NONE: no such fact, which proves nothing.
 */
export interface GeneratorConclusion {
  kind: 'SIGNS' | 'UNCLEAR' | 'NONE' | 'NOT_RECORDED';
  facts: string[];
}

/** Only from facts. There is no approved limit for the use of processor or memory, so they decide nothing here. */
export function generatorConclusion(
  execution: ExecutionResult,
  kronos: InfrastructureResource | null,
): GeneratorConclusion {
  const { metrics, generator, workload } = execution;
  if (!metrics && !generator) {
    return { kind: 'NOT_RECORDED', facts: [] };
  }
  const signs: string[] = [];
  const unclear: string[] = [];
  if (generator?.k6ExitCode) {
    const code = generator.k6ExitCode;
    signs.push(`The load tool k6 ended with ${code > 0 ? `the error code ${code}` : 'an error'}.`);
  }
  const natDrops = natDropsOf(kronos, workload.id);
  if (natDrops && natDrops > 0) {
    signs.push(
      `Cloud NAT, the way of Kronos to the internet, dropped ${whole(natDrops)} packets in the minutes of the load.`,
    );
  }
  if (metrics && metrics.dropped > 0) {
    const dropped = `Kronos did not send ${whole(metrics.dropped)} planned operations`;
    const peak = generator?.peakVUs;
    if (peak === undefined || peak < 0) {
      unclear.push(`${dropped}. How many virtual users were busy is not recorded.`);
    } else if (peak < workload.maxVUs) {
      signs.push(
        `${dropped}, although it had used only ${whole(peak)} of ${whole(workload.maxVUs)} virtual users.`,
      );
    } else {
      unclear.push(
        `${dropped}, because all ${whole(workload.maxVUs)} virtual users were in use. Too few virtual users, a limit of Kronos and slow answers of the application all look like this.`,
      );
    }
  }
  if (metrics && Math.min(metrics.scheduled, metrics.submitted, metrics.dropped) < 0) {
    unclear.push('The numbers of planned, sent and dropped operations are invalid.');
  } else if (metrics && metrics.scheduled > metrics.submitted + metrics.dropped) {
    const missing = metrics.scheduled - metrics.submitted - metrics.dropped;
    unclear.push(`${whole(missing)} planned operations were neither sent nor reported as dropped.`);
  }
  const errors = transportErrors(execution);
  if (errors) {
    unclear.push(
      `Requests without a usable answer: ${errors}. The network, Kronos or the application can be the cause.`,
    );
  }
  if (!generator) {
    unclear.push('The use of processor, memory and network by the load generator is not recorded.');
  }
  return {
    kind: signs.length > 0 ? 'SIGNS' : unclear.length > 0 ? 'UNCLEAR' : 'NONE',
    facts: [...signs, ...unclear],
  };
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

/** Null when Google has no value, which is not the same as zero. */
export function natDropsOf(
  kronos: InfrastructureResource | null,
  executionId: string,
): number | null {
  return (
    kronos?.executions
      .find((execution) => execution.executionId === executionId)
      ?.metrics.find((metric) => metric.id === 'natDrops')?.overall ?? null
  );
}
