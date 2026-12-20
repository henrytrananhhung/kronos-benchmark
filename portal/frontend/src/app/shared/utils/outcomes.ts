import { OperationMetrics, Outcome, RunResult } from '../models/result.model';

/** Answers that are neither a success nor a business refusal, and requests without any answer. */
export const ERROR_OUTCOMES: readonly Outcome[] = ['CAPACITY_ERROR', 'TECHNICAL_ERROR', 'UNKNOWN'];

/** How many requests ended in an error or without an answer. Counted from result.json, not judged. */
export function errorCount(metrics: OperationMetrics | null | undefined): number {
  return ERROR_OUTCOMES.reduce((sum, outcome) => sum + (metrics?.outcomes?.[outcome] ?? 0), 0);
}

/** Errors of all executions of a run. */
export function runErrors(result: RunResult): number {
  return result.executions.reduce(
    (sum, execution) => sum + errorCount(execution.metrics?.total),
    0,
  );
}
