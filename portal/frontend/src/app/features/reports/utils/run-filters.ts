import { ParamMap } from '@angular/router';
import { statusLabel } from '~/shared/components/status-indicator/status-indicator.component';
import { RunCategory, RunSummary } from '~/shared/models/run.model';

export type Period = 'ALL' | 'TODAY' | 'YESTERDAY' | 'LAST_7_DAYS' | 'LAST_30_DAYS' | 'CUSTOM';
/** A custom benchmark is a race or a sustained load, but it never counts as the official one of this name. */
export type WorkloadFilter =
  'trial' | 'race' | 'sustained' | 'full' | 'custom-race' | 'custom-sustained';

interface Option<T extends string> {
  value: T;
  label: string;
}

/** The periods with one click. Every other range is typed as its first and last day. */
export const PERIODS: Option<Period>[] = [
  { value: 'TODAY', label: 'Today' },
  { value: 'YESTERDAY', label: 'Yesterday' },
  { value: 'LAST_7_DAYS', label: 'Last 7 days' },
  { value: 'LAST_30_DAYS', label: 'Last 30 days' },
  { value: 'ALL', label: 'All time' },
];
export const CATEGORIES: Option<RunCategory>[] = [
  { value: 'OFFICIAL', label: 'Official' },
  { value: 'TRIAL', label: 'Trial' },
  { value: 'CUSTOM', label: 'Custom' },
];
export const WORKLOADS: Option<WorkloadFilter>[] = [
  { value: 'trial', label: 'trial' },
  { value: 'race', label: 'race' },
  { value: 'sustained', label: 'sustained' },
  { value: 'full', label: 'full' },
  { value: 'custom-race', label: 'custom race' },
  { value: 'custom-sustained', label: 'custom sustained' },
];
/** The verdicts, then the states that stand in their column while a run has none. */
export const VERDICTS: Option<string>[] = [
  'PASS',
  'FAIL',
  'INCOMPLETE',
  'INVALID',
  'QUEUED',
  'RUNNING',
  'NOT_STARTED',
].map((value) => ({ value, label: statusLabel(value) }));

/** Instead of an email address: a run from the command line, or from before owners were recorded. */
export const UNKNOWN_OWNER = 'unknown';

/** What the list of runs shows. An empty text leaves this filter out; all others have to fit together. */
export interface RunFilters {
  /** A part of the name or the ID of the application, or of the run ID. */
  search: string;
  applicationId: string;
  /** Of the application when the run was started, or UNKNOWN_OWNER. */
  owner: string;
  /** The verdict, or the state of a run that has none yet. */
  verdict: string;
  category: RunCategory | '';
  workload: WorkloadFilter | '';
  /** When the run was started, in the time zone of the browser, like every time on the page. */
  period: Period;
  /**
   * Only for the period CUSTOM: "2026-12-31" for the whole day, or "2026-12-31T18:30" for a minute of it. Both ends
   * belong to the range. Empty: no limit on this side.
   */
  from: string;
  to: string;
}

export const NO_FILTERS: RunFilters = {
  search: '',
  applicationId: '',
  owner: '',
  verdict: '',
  category: '',
  workload: '',
  period: 'ALL',
  from: '',
  to: '',
};

const NAMES = Object.keys(NO_FILTERS) as (keyof RunFilters)[];

function narrowing(filters: RunFilters): (keyof RunFilters)[] {
  return NAMES.filter((name) => filters[name] !== NO_FILTERS[name]);
}

/**
 * The filters as parameters of the address. Only what narrows the list is there, and never the owner: an address is
 * copied, kept and logged, and the owner is the email address of a person.
 */
export function queryOf(filters: RunFilters): Partial<Record<keyof RunFilters, string>> {
  return Object.fromEntries(
    narrowing(filters)
      .filter((name) => name !== 'owner')
      .map((name) => [name, filters[name]]),
  );
}

export function isFiltered(filters: RunFilters): boolean {
  return narrowing(filters).length > 0;
}

/**
 * The filters in an address, which never names an owner. Somebody may have changed it by hand, so what is not known is
 * left out.
 */
export function filtersOf(query: ParamMap): RunFilters {
  const text = (name: keyof RunFilters) => query.get(name) ?? '';
  const one = <T extends string>(name: keyof RunFilters, options: Option<T>[]) =>
    options.find(({ value }) => value === text(name))?.value;
  const end = (name: 'from' | 'to') =>
    /^\d{4}-\d\d-\d\d(T\d\d:\d\d)?$/.test(text(name)) && !Number.isNaN(Date.parse(text(name)))
      ? text(name)
      : '';
  const period = one('period', PERIODS);
  const range = period ? NO_RANGE : customRange(end('from'), end('to'));
  return {
    search: text('search'),
    applicationId: text('applicationId'),
    owner: NO_FILTERS.owner,
    verdict: one('verdict', VERDICTS) ?? '',
    category: one('category', CATEGORIES) ?? '',
    workload: one('workload', WORKLOADS) ?? '',
    ...range,
    period: period ?? range.period,
  };
}

const NO_RANGE = { period: 'ALL', from: '', to: '' } as const;

/** The filters for a typed range. Without any end it is all time. */
export function customRange(from: string, to: string): Pick<RunFilters, 'period' | 'from' | 'to'> {
  return from || to ? { period: 'CUSTOM', from, to } : NO_RANGE;
}

/** From the first moment up to, but without, the second. Null: no limit on this side. */
export interface TimeRange {
  from: Date | null;
  before: Date | null;
}

const MINUTE = 60_000;

/** Midnight that begins the day so many days after today. A day with a clock change has 23 or 25 hours. */
function midnight(now: Date, days: number): Date {
  return new Date(now.getFullYear(), now.getMonth(), now.getDate() + days);
}

/** The first moment after the day or the minute, which belongs to the range as a whole. */
function after(end: string): Date {
  return end.includes('T')
    ? new Date(new Date(end).getTime() + MINUTE)
    : midnight(new Date(`${end}T00:00`), 1);
}

/** Whole days for the fixed periods, today included. */
export function rangeOf({ period, from, to }: RunFilters, now: Date): TimeRange {
  switch (period) {
    case 'ALL':
      return { from: null, before: null };
    case 'TODAY':
      return { from: midnight(now, 0), before: midnight(now, 1) };
    case 'YESTERDAY':
      return { from: midnight(now, -1), before: midnight(now, 0) };
    case 'LAST_7_DAYS':
      return { from: midnight(now, -6), before: midnight(now, 1) };
    case 'LAST_30_DAYS':
      return { from: midnight(now, -29), before: midnight(now, 1) };
    case 'CUSTOM':
      return {
        // A date without a time would count as UTC.
        from: from ? new Date(from.includes('T') ? from : `${from}T00:00`) : null,
        before: to ? after(to) : null,
      };
  }
}

/** The last minute that belongs to the range. */
export function lastMinute({ before }: TimeRange): Date | null {
  return before && new Date(before.getTime() - MINUTE);
}

/** How the filter names the owner of a run. */
export function ownerOf({ owner }: RunSummary): string {
  return owner ?? UNKNOWN_OWNER;
}

function workloadOf({ preset, shape }: RunSummary): string | null {
  return preset === 'custom' ? shape && `custom-${shape.toLowerCase()}` : preset;
}

/** The runs that fit every filter, in their order. */
export function filterRuns(
  runs: readonly RunSummary[],
  filters: RunFilters,
  { from, before }: TimeRange,
): RunSummary[] {
  const text = filters.search.trim().toLowerCase();
  return runs.filter((run) => {
    const started = Date.parse(run.requestedAt);
    return (
      (!filters.applicationId || run.applicationId === filters.applicationId) &&
      (!filters.owner || ownerOf(run) === filters.owner) &&
      (!filters.verdict || (run.verdict ?? run.state) === filters.verdict) &&
      (!filters.category || run.category === filters.category) &&
      (!filters.workload || workloadOf(run) === filters.workload) &&
      (!from || started >= from.getTime()) &&
      (!before || started < before.getTime()) &&
      (!text ||
        [run.applicationName, run.applicationId, run.runId].some((value) =>
          value?.toLowerCase().includes(text),
        ))
    );
  });
}
