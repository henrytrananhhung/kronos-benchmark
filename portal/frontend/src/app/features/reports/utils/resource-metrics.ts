import {
  ConfiguredValue,
  InfrastructureMetric,
  InfrastructureResource,
  MISSING_REASONS,
} from '../../../shared/models/monitoring.model';
import { ChartLine } from '../components/time-chart/time-chart.component';

/** What a reader needs first. Everything else is in the details, and latency has a place of its own. */
const MAIN = ['requests', 'errorShare', 'instances', 'concurrency', 'cpu', 'memory', 'connections'];
const KINDS: Record<InfrastructureMetric['kind'], string> = {
  OBSERVED: 'Observed',
  ESTIMATED: 'Estimated',
  DERIVED: 'Derived',
};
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
    changes: resource.configurationChanged ? changes(settings, last?.settings ?? []) : [],
    main: rows(
      MAIN.map((id) => metrics.find((metric) => metric.id === id)).filter(
        (metric) => metric !== undefined,
      ),
    ),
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

/** Enough digits to compare values, and no more. */
export function amount(value: number | null | undefined, unit = ''): string | null {
  if (value === null || value === undefined) {
    return null;
  }
  const size = Math.abs(value);
  const digits = size < 10 ? 2 : size < 100 ? 1 : 0;
  const text = value.toLocaleString('en-US', { maximumFractionDigits: digits });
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
    overall: amount(metric.overall, metric.unit) ?? 'No full minute',
    highest: amount(metric.highestMinute, metric.unit) ?? '–',
    configured: limit
      ? configured(limit)
      : metric.setting === 'maxConnections' && resource.configurations.length > 0
        ? DEFAULT_CONNECTIONS
        : metric.setting
          ? 'Not available'
          : '–',
    missing: metric.missing ? MISSING_REASONS[metric.missing] : null,
    minutes: seconds.map((second) => amount(values.get(second)) ?? '–'),
  };
}

function configured({ id, value, unit }: ConfiguredValue): string {
  const text = id === 'cpuAllocation' ? value.replaceAll('-', ' ') : value;
  return unit ? `${text} ${unit}` : text;
}

function changes(before: ConfiguredValue[], after: ConfiguredValue[]): string[] {
  const ids = [...new Set([...before, ...after].map(({ id }) => id))];
  const found = ids.flatMap((id) => {
    const old = before.find((setting) => setting.id === id);
    const now = after.find((setting) => setting.id === id);
    return old?.value === now?.value
      ? []
      : [
          `${(old ?? now)!.label}: ${old ? configured(old) : 'not set'} → ${now ? configured(now) : 'not set'}`,
        ];
  });
  return found.length > 0 ? found : ['Another revision was set, with the same sizes'];
}
