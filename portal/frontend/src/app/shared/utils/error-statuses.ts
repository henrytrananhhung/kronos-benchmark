import { OperationMetrics } from '~/shared/models/result.model';

/** The errors that came with an answer, so with an HTTP status. */
export type AnsweredError = 'CAPACITY_ERROR' | 'TECHNICAL_ERROR';

export interface StatusCount {
  status: string;
  count: number;
}

/** How often each HTTP status was the answer for one kind of error, the most frequent first. Empty when not recorded. */
export function statusesOf(
  metrics: OperationMetrics | undefined,
  error: AnsweredError,
): StatusCount[] {
  return Object.entries(metrics?.errorStatuses?.[error] ?? {})
    .map(([status, count]) => ({ status, count }))
    .sort((a, b) => b.count - a.count || a.status.localeCompare(b.status));
}
