import {
  ConditionKind,
  ConditionState,
  StartCondition,
  StartReadiness,
} from '~/shared/models/run.model';

const BLOCKING: ConditionState[] = ['MISSING', 'INVALID', 'WAITING'];

/** Symbol and word of each state, see kronos-status-indicator. */
export const CONDITION_STATES: Record<ConditionState, { status: string; label: string }> = {
  READY: { status: 'OK', label: 'Ready' },
  MISSING: { status: 'MISSING', label: 'Missing' },
  INVALID: { status: 'MISSING', label: 'Needs a correction' },
  WAITING: { status: 'WAITING', label: 'Waiting' },
  WARNING: { status: 'WARNING', label: 'Warning' },
  OPTIONAL: { status: 'OPTIONAL', label: 'Optional' },
};

/** What the infrastructure monitoring is about. Only official benchmarks need it. */
const MONITORING: ConditionKind[] = [
  'HOSTING',
  'PROJECT',
  'CLOUD_RUN',
  'CLOUD_SQL',
  'ACCESS_CHECK',
  'CONFIRMATION',
  'MONITOR',
  'REDIS',
];

export function isMonitoring({ kind }: StartCondition): boolean {
  return MONITORING.includes(kind);
}

/** What stops the start. */
export function blockers(readiness: StartReadiness): StartCondition[] {
  return readiness.conditions.filter(({ state }) => BLOCKING.includes(state));
}

/** Whether nobody has to do anything, because Kronos itself is finishing what stops the start. */
export function endsByItself(open: StartCondition[]): boolean {
  return open.length > 0 && open.every(({ state, who }) => state === 'WAITING' && who === null);
}

/** What is known about the setup of the application. */
const SETUP: ConditionKind[] = ['ROLE', 'CONFIGURATION', 'PRICE', 'KEY', 'TARGET'];

/** Changes when somebody has corrected or changed the setup, such as the owner while a runner waits. */
export function setupState({ conditions }: StartReadiness): string {
  return conditions
    .filter(({ kind }) => SETUP.includes(kind))
    .map(({ kind, state }) => `${kind} ${state}`)
    .join();
}

export function inState(readiness: StartReadiness, state: ConditionState): StartCondition[] {
  return readiness.conditions.filter((condition) => condition.state === state);
}

/** Where something can be corrected: in the monitoring dialog, or on a page of My App. */
export type Place = 'MONITORING' | { route: string[]; label: string };

/** Null when this person cannot change it, or when there is nothing to open. */
export function placeOf(condition: StartCondition): Place | null {
  if (condition.who !== 'YOU') {
    return null;
  }
  switch (condition.kind) {
    case 'CONFIGURATION':
    case 'PRICE':
      return { route: ['/my-app/setup', 'review'], label: 'Open the setup' };
    case 'KEY':
      return { route: ['/my-app/setup', 'connection'], label: 'Enter the key' };
    case 'TARGET':
      // Waiting means that this person is the administrator who approves it.
      return condition.state === 'WAITING'
        ? { route: ['/my-app'], label: 'Approve it in My App' }
        : { route: ['/my-app/setup', 'connection'], label: 'Change the address' };
    case 'HOSTING':
    case 'PROJECT':
    case 'CLOUD_RUN':
    case 'CLOUD_SQL':
    case 'ACCESS_CHECK':
    case 'CONFIRMATION':
    case 'REDIS':
      return 'MONITORING';
    default:
      return null;
  }
}
