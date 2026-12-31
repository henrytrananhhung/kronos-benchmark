import {
  ConfigurationSnapshot,
  ConfiguredValue,
  InfrastructureMetric,
  InfrastructureResource,
  MISSING_REASONS,
} from '~/shared/models/monitoring.model';
import { decimal } from '~/shared/utils/numbers';
import { INVALID_MEASUREMENT, signsInWords } from '~/shared/utils/signed';
import { ChartLine } from '../components/time-chart/time-chart.component';

/**
 * What a reader needs first, in this order: traffic and answers, instances, processor, memory, database connections, the
 * commands and clients of a Redis instance, and disk. Everything else is in the details, and latency has a place of its own.
 */
const MAIN = [
  'requests',
  'answers2xx',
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
  'commands',
  'clients',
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
const HALF_MINUTE = SAMPLE_SECONDS / 2;
/** Answers of a Cloud Run service by status class, as Kronos derives them per second from Google's count per minute. */
const ANSWER_CLASSES = ['2xx', '3xx', '4xx', '5xx'];
const MOMENTS = {
  BEFORE_LOAD: 'before the load',
  DURING_LOAD: 'during the load',
  AFTER_LOAD: 'after the load',
};
/** The only limit that Google does not name when it was not set. */
const DEFAULT_CONNECTIONS = 'Default of Cloud SQL, not set';

export interface MetricRow {
  id: string;
  label: string;
  unit: string;
  kind: string;
  /** "average", "percentile" or "total": what the value over the full minutes is. */
  aggregation: string;
  overall: string;
  highest: string;
  configured: string;
  /** Why there is no value, in words. */
  missing: string | null;
  /** In the order of the seconds of the resource. */
  minutes: string[];
}

export interface ResourceView {
  id: string;
  title: string;
  /** Monitoring it is the choice of the owner: an official benchmark does not need it. */
  optional: boolean;
  /** Something of it was not collected. */
  incomplete: boolean;
  /** Project, region and revision, only for those who may see them. */
  place: string | null;
  sizes: { label: string; value: string }[];
  /** "Read before the load", or why there is no configuration. */
  sizesNote: string;
  /** The same resource had another configuration at the last reading. */
  changes: string[];
  main: MetricRow[];
  latency: MetricRow[];
  details: MetricRow[];
  /** Middle of each minute, in seconds since the start of the measured load. */
  seconds: number[];
  metrics: InfrastructureMetric[];
  /** Every reading of the configuration, in order. */
  configurations: InfrastructureResource['configurations'];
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
    full: seconds.filter((second) => second >= HALF_MINUTE && second + HALF_MINUTE <= load),
    touching: seconds.filter(
      (second) => second + HALF_MINUTE > 0 && second - HALF_MINUTE < Math.max(load, 0),
    ),
  };
}

/** Answers of each status class before, during and after the measured load. */
export interface AnswersByPhase {
  label: string;
  /** Whole minutes that end before the measured load starts: Seed, warm-up and anything else. */
  before: number | null;
  /** Minutes that touch the measured load. Their edges may also hold warm-up or Audit. */
  during: number | null;
  /** Minutes that start after the measured load ended: Audit and anything else. */
  after: number | null;
}

/**
 * About how many answers of each class Google counted in each phase. Kronos stores them per second, as the count of
 * the minute divided by 60, so the count is that rate times 60, rounded. Null where Google has no value: never zero. NaN
 * when a rate is below zero: a sum with it would hide the fault.
 */
export function answersByPhase(resource: ResourceView, load: number): AnswersByPhase[] {
  return ANSWER_CLASSES.flatMap((name) => {
    const metric = resource.metrics.find(({ id }) => id === `answers${name}`);
    if (!metric || metric.missing || metric.points.length === 0) {
      return [];
    }
    const count = (inPhase: (second: number) => boolean) => {
      const values = metric.points
        .filter(({ second, value }) => inPhase(second) && value !== null)
        .map(({ value }) => value! * SAMPLE_SECONDS);
      if (values.some((value) => value < 0)) {
        return NaN;
      }
      return values.length === 0 ? null : Math.round(values.reduce((sum, value) => sum + value, 0));
    };
    return [
      {
        label: name,
        before: count((second) => second + HALF_MINUTE <= 0),
        during: count(
          (second) => second + HALF_MINUTE > 0 && second - HALF_MINUTE < Math.max(load, 0),
        ),
        after: count((second) => second - HALF_MINUTE >= Math.max(load, 0)),
      },
    ];
  });
}

export function resourceView(resource: InfrastructureResource, executionId: string): ResourceView {
  const metrics =
    resource.executions.find((execution) => execution.executionId === executionId)?.metrics ?? [];
  const first = resource.configurations[0];
  const last = resource.configurations.at(-1);
  const settings = first?.settings ?? [];
  const seconds = [
    ...new Set(metrics.flatMap((metric) => metric.points.map(({ second }) => second))),
  ].sort((a, b) => a - b);
  const rows = (chosen: InfrastructureMetric[]) =>
    chosen.map((metric) => row(metric, settings, seconds, resource));
  return {
    id: resource.id,
    title: resource.names?.name ?? resource.label,
    optional: resource.optional,
    incomplete: resource.status === 'PARTIAL' || resource.status === 'UNAVAILABLE',
    place: resource.names
      ? [
          resource.label,
          `project ${resource.names.projectId}`,
          resource.names.region,
          resource.names.revision && `revision ${resource.names.revision}`,
        ]
          .filter(Boolean)
          .join(' · ')
      : null,
    sizes: settings.map((setting) => ({ label: setting.label, value: configured(setting) })),
    sizesNote: first
      ? `Read ${MOMENTS[first.moment]}${last !== first ? ` and ${MOMENTS[last!.moment]}` : ''}`
      : `Not available: ${
          resource.configurationProblem
            ? MISSING_REASONS[resource.configurationProblem]
            : 'not read yet'
        }`,
    changes: resource.configurationChanged ? changes(resource.configurations) : [],
    main: rows(
      MAIN.map((id) => metrics.find((metric) => metric.id === id)).filter(
        (metric) => metric !== undefined,
      ),
    ),
    configurations: resource.configurations,
    latency: rows(metrics.filter(({ group }) => group === 'LATENCY')),
    details: rows(metrics.filter(({ id, group }) => group !== 'LATENCY' && !MAIN.includes(id))),
    seconds,
    metrics,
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

/** Enough digits to compare values, and no more. Nothing measured here can be below zero. */
export function amount(value: number | null | undefined, unit = ''): string | null {
  if (value === null || value === undefined) {
    return null;
  }
  if (value < 0) {
    return INVALID_MEASUREMENT;
  }
  const digits = value < 10 ? 2 : value < 100 ? 1 : 0;
  const text = decimal(value, digits);
  return unit === '%' ? `${text}%` : unit ? `${text} ${unit}` : text;
}

function row(
  metric: InfrastructureMetric,
  settings: ConfiguredValue[],
  seconds: number[],
  resource: InfrastructureResource,
): MetricRow {
  const limit = settings.find(({ id }) => id === metric.setting);
  const values = new Map(metric.points.map(({ second, value }) => [second, value]));
  return {
    id: metric.id,
    label: metric.label,
    unit: metric.unit,
    kind: KINDS[metric.kind],
    aggregation: metric.aggregation ? AGGREGATIONS[metric.aggregation] : '',
    overall: amount(metric.overall, metric.unit) ?? 'No full minute',
    highest: amount(metric.highestMinute, metric.unit) ?? '–',
    configured: limit
      ? limitOf(limit, settings)
      : metric.setting === 'maxConnections' && resource.configurations.length > 0
        ? DEFAULT_CONNECTIONS
        : metric.setting
          ? 'Not available'
          : '–',
    missing: metric.missing ? MISSING_REASONS[metric.missing] : null,
    minutes: seconds.map((second) => amount(values.get(second)) ?? '–'),
  };
}

/** Instances are limited at both ends, so both are shown. */
function limitOf(limit: ConfiguredValue, settings: ConfiguredValue[]): string {
  const minimum = settings.find(({ id }) => id === 'minInstances');
  return limit.id === 'maxInstances' && minimum
    ? `${minimum.value} to ${limit.value} (minimum to maximum)`
    : configured(limit);
}

function configured({ id, value, unit }: ConfiguredValue): string {
  const text = id === 'cpuAllocation' ? value.replaceAll('-', ' ') : signsInWords(value);
  return unit ? `${text} ${unit}` : text;
}

/** Every change from one reading to the next, so that a change that was undone later is seen too. */
function changes(configurations: ConfigurationSnapshot[]): string[] {
  const found = configurations
    .slice(1)
    .flatMap((now, index) => differences(configurations[index].settings, now.settings));
  return found.length > 0 ? [...new Set(found)] : ['Another revision was set, with the same sizes'];
}

function differences(before: ConfiguredValue[], after: ConfiguredValue[]): string[] {
  const ids = [...new Set([...before, ...after].map(({ id }) => id))];
  return ids.flatMap((id) => {
    const old = before.find((setting) => setting.id === id);
    const now = after.find((setting) => setting.id === id);
    return old?.value === now?.value
      ? []
      : [
          `${(old ?? now)!.label}: ${old ? configured(old) : 'not set'} → ${now ? configured(now) : 'not set'}`,
        ];
  });
}
