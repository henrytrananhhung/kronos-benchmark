import {
  ConfigurationSnapshot,
  ConfiguredValue,
  InfrastructureMetric,
  InfrastructureResource,
  MISSING_REASONS,
  ResourceStatus,
  ResourceType,
} from '~/shared/models/monitoring.model';
import { decimal, whole } from '~/shared/utils/numbers';
import { INVALID_MEASUREMENT, signsInWords } from '~/shared/utils/signed';
import { ChartLine } from '../components/time-chart/time-chart.component';
import { UsageRow } from '../components/usage-table/usage-table.component';
import { metricLabel, settingLabel, unitLabel } from './metric-labels';
import { exactMiddle, Phase, phaseOf, secondsInside } from './report-time';

/** What a reader compares first, in this order, for every kind of resource that has it. */
const OVERVIEW = [
  'cpu',
  'memory',
  'instances',
  'concurrency',
  'connections',
  'clients',
  'commands',
];
/** Essential for a complete collection, but shown with the HTTP responses, beside the counts of Kronos. */
const WITH_RESPONSES = ['requests'];
/** The order of all measurements in the appendix. What is not named here follows in its own order. */
const ORDER = [
  'requests',
  'answers2xx',
  'answers3xx',
  'answers4xx',
  'answers5xx',
  'errorShare',
  'instances',
  'activeInstances',
  'concurrency',
  'concurrencyP99',
  'cpu',
  'cpuP99',
  'memory',
  'memoryP99',
  'connections',
  'activeConnections',
  'clients',
  'commands',
  'disk',
  'diskWrites',
  'diskReads',
  'diskWritten',
  'diskRead',
];
const KINDS: Record<InfrastructureMetric['kind'], string> = {
  OBSERVED: 'Observed',
  ESTIMATED: 'Estimated',
  DERIVED: 'Derived',
};
const AGGREGATIONS: Record<NonNullable<InfrastructureMetric['aggregation']>, string> = {
  AVERAGE: 'average',
  PERCENTILE: 'percentile',
  TOTAL: 'total',
};
/** Google publishes one value per minute; a point stands for the minute around it. */
export const SAMPLE_SECONDS = 60;
/** Responses of a Cloud Run service by status class, as Kronos derives them per second from Google's count per minute. */
const RESPONSE_CLASSES = ['2xx', '3xx', '4xx', '5xx'];
const MOMENTS = {
  BEFORE_LOAD: 'before the load',
  DURING_LOAD: 'during the load',
  AFTER_LOAD: 'after the load',
};
const NO_DATA = 'No data';
const NO_FULL_MINUTE = 'No full minute';
/** The configuration was read, and this limit is not in it: the default of Google counts, which is never guessed. */
const NOT_SET = 'Default, not set';
/** "db-custom-2-7680": a machine of Cloud SQL that is named by its processors and its megabytes. */
const CUSTOM_MACHINE = /^db-custom-(\d+)-(\d+)$/;
/** "1536Mi": a size as Kubernetes writes it. */
const BINARY_SIZE = /^(\d+)([MG]i)$/;
const COUNT = /^\d+$/;

export interface MetricRow {
  id: string;
  label: string;
  unit: string;
  kind: string;
  /** "average" or "percentile" of the full minutes, or "total" of all minutes that touch the load. */
  aggregation: string;
  overall: string;
  highest: string;
  configured: string | null;
  /** Why there is no value, in words. */
  missing: string | null;
  /** In the order of the seconds of the resource. Null where Google has no value. */
  minutes: (string | null)[];
}

export interface ResourceView {
  id: string;
  type: ResourceType;
  title: string;
  /** "Cloud Run service 1", beside the name that only some people may see. */
  label: string;
  /** Monitoring it is the choice of the owner: an official benchmark does not need it. */
  optional: boolean;
  status: ResourceStatus;
  /** Project, region and revision, only for those who may see them. */
  place: string | null;
  /** "Read before the load", or why there is no configuration. */
  sizesNote: string;
  /** The same resource had another configuration at the last reading. */
  changes: string[];
  /** The few values that say how much of its capacity the resource used. */
  overview: UsageRow[];
  /** Every measurement except the latency. */
  details: MetricRow[];
  latency: MetricRow[];
  /** Middle of each minute, in seconds since the start of the measured load. */
  seconds: number[];
  /** With the same exact middles as the seconds. */
  metrics: InfrastructureMetric[];
  settings: ConfiguredValue[];
  /** Every reading of the configuration, in order. */
  configurations: InfrastructureResource['configurations'];
  /** What each of them read, in the words of the report. Null when it was the same as before. */
  readings: (NamedValue[] | null)[];
}

export interface NamedValue {
  label: string;
  value: string;
}

/** Which minutes of Google lie completely inside the measured load, and which touch it, as the monitor counts them. */
export interface MinuteWindow {
  /** Middles of the minutes that lie completely inside, in seconds since the start of the measured load. */
  full: number[];
  /** Middles of the minutes that touch the measured load, including the full ones. */
  touching: number[];
}

export function minuteWindow(seconds: number[], load: number): MinuteWindow {
  return {
    full: seconds.filter(
      (second) => secondsInside(second, load, SAMPLE_SECONDS) === SAMPLE_SECONDS,
    ),
    touching: seconds.filter((second) => phaseOf(second, load, SAMPLE_SECONDS) === 'BENCHMARK'),
  };
}

/** HTTP responses of each status class before, during and after the measured load. */
export interface ResponsesByPhase {
  label: string;
  /** Whole minutes that end before the measured load starts: Seed, warm-up and anything else. */
  before: number | null;
  /** Minutes that touch the measured load. Their edges may also hold warm-up or Audit. */
  during: number | null;
  /** Minutes that start after the measured load ended: Audit and anything else. */
  after: number | null;
}

/**
 * About how many responses of each class Google counted in each phase. Kronos stores them per second, as the count of
 * the minute divided by 60, so the count is that rate times 60, rounded. Null where Google has no value: never zero. NaN
 * when a rate is below zero: a sum with it would hide the fault.
 */
export function responsesByPhase(resource: ResourceView, load: number): ResponsesByPhase[] {
  return RESPONSE_CLASSES.flatMap((name) => {
    const metric = resource.metrics.find(({ id }) => id === `answers${name}`);
    if (!metric || metric.missing || metric.points.length === 0) {
      return [];
    }
    const count = (phase: Phase) => {
      const values = metric.points
        .filter(
          ({ second, value }) => value !== null && phaseOf(second, load, SAMPLE_SECONDS) === phase,
        )
        .map(({ value }) => value! * SAMPLE_SECONDS);
      if (values.some((value) => value < 0)) {
        return NaN;
      }
      return values.length === 0 ? null : Math.round(values.reduce((sum, value) => sum + value, 0));
    };
    return [
      {
        label: name,
        before: count('PRE_LOAD'),
        during: count('BENCHMARK'),
        after: count('POST_LOAD'),
      },
    ];
  });
}

/**
 * A resource during one workload. Needs the length of the measured load in seconds, and its start in milliseconds or null
 * when nobody knows it.
 */
export function resourceView(
  resource: InfrastructureResource,
  executionId: string,
  { load, start }: { load: number; start: number | null },
): ResourceView {
  const execution = resource.executions.find((one) => one.executionId === executionId);
  const metrics = (execution?.metrics ?? []).map((metric) => ({
    ...metric,
    points: metric.points.map(({ second, value }) => ({
      second: exactMiddle(second, start, SAMPLE_SECONDS),
      value,
    })),
  }));
  const first = resource.configurations[0];
  const last = resource.configurations.at(-1);
  const settings = first?.settings ?? [];
  const seconds = [
    ...new Set(metrics.flatMap((metric) => metric.points.map(({ second }) => second))),
  ].sort((a, b) => a - b);
  // A full minute for which Google has no value is missing data, not a missing minute.
  const noAverage = minuteWindow(seconds, load).full.length > 0 ? NO_DATA : NO_FULL_MINUTE;
  const rows = (chosen: InfrastructureMetric[]) =>
    chosen.map((metric) => row(metric, settings, seconds, resource, noAverage));
  const named = resource.configurations.map(({ settings: read }) =>
    read.map((setting) => ({
      label: settingLabel(resource.type, setting),
      value: valueOf(setting),
    })),
  );
  return {
    id: resource.id,
    type: resource.type,
    title: resource.names?.name ?? resource.label,
    label: resource.label,
    optional: resource.optional,
    status: resource.status,
    place: resource.names
      ? [
          `Project ${resource.names.projectId}`,
          resource.names.region,
          resource.names.revision && `revision ${resource.names.revision}`,
        ]
          .filter(Boolean)
          .join(' · ')
      : null,
    sizesNote: first
      ? `Read ${MOMENTS[first.moment]}${last !== first ? ` and ${MOMENTS[last!.moment]}` : ''}`
      : `Not available: ${
          resource.configurationProblem
            ? MISSING_REASONS[resource.configurationProblem]
            : 'not read yet'
        }`,
    changes: resource.configurationChanged ? changes(resource) : [],
    overview: overviewOf(metrics, settings, resource, noAverage),
    details: rows(inOrder(metrics.filter(({ group }) => group !== 'LATENCY'))),
    latency: rows(metrics.filter(({ group }) => group === 'LATENCY')),
    seconds,
    metrics,
    settings,
    configurations: resource.configurations,
    readings: named.map((values, index) =>
      index > 0 && JSON.stringify(values) === JSON.stringify(named[index - 1]) ? null : values,
    ),
  };
}

/** One line of one resource, or nothing when it has no value. */
export function line(
  metric: InfrastructureMetric | undefined,
  label: string,
  colour: number,
): ChartLine[] {
  return metric && !metric.missing && metric.points.length > 0
    ? [
        {
          label,
          colour,
          points: metric.points.map(({ second, value }) => ({ x: second, y: value })),
        },
      ]
    : [];
}

/**
 * The configured limit of a counted value, for a line in a chart. Null for a share, which has its whole as the limit, when
 * the limit is not known, and when it changed during the run.
 */
export function limitNumber(resource: ResourceView, metric: InfrastructureMetric): number | null {
  const limit = resource.settings.find(({ id }) => id === metric.setting);
  const value = limit && metric.unit !== '%' && resource.changes.length === 0 ? +limit.value : NaN;
  return value > 0 ? value : null;
}

/**
 * A value with one decimal, so that a column can be compared. A large count needs none, and a value below 1 keeps two
 * digits, so that it never looks like zero. Nothing measured here can be below zero.
 */
export function amount(value: number | null | undefined, unit = ''): string | null {
  if (value === null || value === undefined) {
    return null;
  }
  if (!(value >= 0)) {
    return INVALID_MEASUREMENT;
  }
  const name = unitLabel(unit);
  const text = digits(value, unit);
  return name === '%' ? `${text}%` : name ? `${text} ${name}` : text;
}

function digits(value: number, unit: string): string {
  if (value > 0 && value < 1) {
    return value.toLocaleString('en-US', { maximumSignificantDigits: 2 });
  }
  if (value === 0 || (value >= 100 && unit !== '%')) {
    return whole(value);
  }
  return unit === '%' || unit === 'ms' ? value.toFixed(1) : decimal(value, 1);
}

/** The known values that say how full a resource was, then what its collector calls essential and nobody here knows. */
function overviewOf(
  metrics: InfrastructureMetric[],
  settings: ConfiguredValue[],
  resource: InfrastructureResource,
  noAverage: string,
): UsageRow[] {
  const others = metrics.filter(
    ({ id, essential }) => essential && !OVERVIEW.includes(id) && !WITH_RESPONSES.includes(id),
  );
  return [...OVERVIEW.flatMap((id) => metrics.filter((metric) => metric.id === id)), ...others].map(
    (metric) => {
      const estimated = metrics.find(({ id }) => id === `${metric.id}P99`);
      return {
        id: metric.id,
        label: metricLabel(metric),
        average: averageOf(metric, noAverage),
        highest: amount(metric.highestMinute, metric.unit) ?? NO_DATA,
        p99: estimated ? (amount(estimated.highestMinute, estimated.unit) ?? NO_DATA) : null,
        configured: limitOf(metric, settings, resource),
        missing: metric.missing ? MISSING_REASONS[metric.missing] : null,
      };
    },
  );
}

/** For a column of averages. A percentile or a total is none, and stands in the appendix. */
function averageOf(
  { aggregation, overall, unit }: InfrastructureMetric,
  noAverage: string,
): string | null {
  return aggregation === 'PERCENTILE' || aggregation === 'TOTAL'
    ? null
    : (amount(overall, unit) ?? noAverage);
}

function inOrder(metrics: InfrastructureMetric[]): InfrastructureMetric[] {
  const place = ({ id }: InfrastructureMetric) =>
    ORDER.includes(id) ? ORDER.indexOf(id) : ORDER.length;
  return [...metrics].sort((a, b) => place(a) - place(b));
}

function row(
  metric: InfrastructureMetric,
  settings: ConfiguredValue[],
  seconds: number[],
  resource: InfrastructureResource,
  noAverage: string,
): MetricRow {
  const values = new Map(metric.points.map(({ second, value }) => [second, value]));
  return {
    id: metric.id,
    label: metricLabel(metric),
    unit: unitLabel(metric.unit),
    kind: KINDS[metric.kind],
    aggregation: metric.aggregation ? AGGREGATIONS[metric.aggregation] : '',
    overall: amount(metric.overall, metric.unit) ?? noAverage,
    highest: amount(metric.highestMinute, metric.unit) ?? NO_DATA,
    configured: limitOf(metric, settings, resource),
    missing: metric.missing ? MISSING_REASONS[metric.missing] : null,
    minutes: seconds.map((second) => {
      const value = values.get(second);
      return value === null || value === undefined
        ? null
        : value >= 0
          ? digits(value, metric.unit)
          : INVALID_MEASUREMENT;
    }),
  };
}

/** What a value is measured against. Null when nothing limits it. */
function limitOf(
  metric: InfrastructureMetric,
  settings: ConfiguredValue[],
  resource: InfrastructureResource,
): string | null {
  if (!metric.setting) {
    return null;
  }
  const limit = settings.find(({ id }) => id === metric.setting);
  if (!limit) {
    return resource.configurations.length > 0 ? NOT_SET : 'Not available';
  }
  // Instances are limited at both ends, so both are shown.
  const minimum = settings.find(({ id }) => id === 'minInstances');
  if (limit.id === 'maxInstances' && minimum) {
    return `${counted(minimum.value)} to ${counted(limit.value)}`;
  }
  const [, processors, megabytes] = CUSTOM_MACHINE.exec(limit.value) ?? [];
  if (processors && metric.group === 'CPU') {
    return `${processors} vCPU`;
  }
  if (megabytes && metric.group === 'MEMORY') {
    return `${whole(+megabytes)} MB`;
  }
  const shared = limit.id === 'cpu' || limit.id === 'memory' ? ' per instance' : '';
  return `${valueOf(limit)}${shared}`;
}

function valueOf({ id, value, unit }: ConfiguredValue): string {
  const [, size, binary] = BINARY_SIZE.exec(value) ?? [];
  if (size) {
    return `${whole(+size)} ${binary}B`;
  }
  const text = id === 'cpuAllocation' ? value.replaceAll('-', ' ') : signsInWords(counted(value));
  const name = unit && unitLabel(unit);
  return name ? `${text} ${name}` : text;
}

/** "65000" as "65,000". Every other setting stays as it was read. */
function counted(value: string): string {
  return COUNT.test(value) ? whole(+value) : value;
}

/** Every change from one reading to the next, so that a change that was undone later is seen too. */
function changes(resource: InfrastructureResource): string[] {
  const configurations: ConfigurationSnapshot[] = resource.configurations;
  const found = configurations
    .slice(1)
    .flatMap((now, index) => differences(resource, configurations[index].settings, now.settings));
  return found.length > 0 ? [...new Set(found)] : ['Another revision was set, with the same sizes'];
}

function differences(
  { type }: InfrastructureResource,
  before: ConfiguredValue[],
  after: ConfiguredValue[],
): string[] {
  const ids = [...new Set([...before, ...after].map(({ id }) => id))];
  return ids.flatMap((id) => {
    const old = before.find((setting) => setting.id === id);
    const now = after.find((setting) => setting.id === id);
    return old?.value === now?.value
      ? []
      : [
          `${settingLabel(type, (old ?? now)!)}: ${old ? valueOf(old) : 'not set'} → ${now ? valueOf(now) : 'not set'}`,
        ];
  });
}
