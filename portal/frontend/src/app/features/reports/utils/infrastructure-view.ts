import {
  GeneratorSample,
  Infrastructure,
  InfrastructureMetric,
  LoadTiming,
} from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { ChartLine, COLOURS } from '../components/time-chart/time-chart.component';
import {
  limitNumber,
  line,
  minuteWindow,
  MinuteWindow,
  resourceView,
  ResourceView,
  SAMPLE_SECONDS,
} from './resource-metrics';

/** What the sections about the resources and about the load generator have in common, for one workload. */
export interface InfrastructureView {
  timing: LoadTiming | null;
  /** Second 0 of every chart: the start of the measured load, by the clock of Kronos. Null when it is not known. */
  start: string | null;
  /** Length of the measured load in seconds. Zero when it is not known, so that only its start is marked. */
  load: number;
  /**
   * The same time axis for every chart of Google and of the load generator, so that they line up. It holds every sample
   * completely.
   */
  range: { from: number; to: number };
  resources: ResourceView[];
  /** The computer of Kronos as Google sees it. */
  kronos: ResourceView | null;
  minutes: MinuteWindow;
  samples: { second: number; values: GeneratorSample }[];
}

export interface ChartView {
  title: string;
  unit: string;
  lines: ChartLine[];
  logarithmic?: boolean;
}

export function infrastructureView(
  { workload }: ExecutionResult,
  infrastructure: Infrastructure | null,
): InfrastructureView {
  const recorded = infrastructure?.executions.find(({ id }) => id === workload.id);
  const timing = recorded?.timing ?? null;
  const load =
    timing?.measuredFrom && timing.measuredTo
      ? (Date.parse(timing.measuredTo) - Date.parse(timing.measuredFrom)) / 1_000
      : 0;
  const start = timing?.measuredFrom ?? timing?.loadStartedAt ?? null;
  const during = { load, start: start === null ? null : Date.parse(start) };
  const resources = (infrastructure?.resources ?? []).map((resource) =>
    resourceView(resource, workload.id, during),
  );
  const kronos = infrastructure?.kronos
    ? resourceView(infrastructure.kronos, workload.id, during)
    : null;
  const samples = recorded?.generator ?? [];
  const minutes = [...new Set(resources.flatMap(({ seconds }) => seconds))].sort((a, b) => a - b);
  const half = SAMPLE_SECONDS / 2;
  const edges = [
    ...minutes.flatMap((second) => [second - half, second + half]),
    ...samples.map(({ second }) => second),
  ];
  return {
    timing,
    start,
    load,
    range: { from: Math.min(0, ...edges), to: Math.max(load, 1, ...edges) },
    resources,
    kronos,
    minutes: minuteWindow(minutes, load),
    samples,
  };
}

/**
 * The same measurement of all resources that have it, one line for each. A resource keeps its colour in all charts. With
 * more resources than colours, each kind gets a chart of its own. A limit is a line when it is the same for all of them.
 */
export function comparisonCharts(
  resources: ResourceView[],
  title: string,
  unit: string,
  id: string,
): ChartView[] {
  const crowded = resources.length > COLOURS.length;
  const kinds = crowded ? [...new Set(resources.map(({ type }) => type))] : [null];
  return kinds
    .map((kind) => resources.filter(({ type }) => kind === null || type === kind))
    .map((group) => {
      const values = group.flatMap((resource, colour) => {
        const metric = metricOf(resource, id);
        return metric ? [{ resource, metric, colour }] : [];
      });
      const lines = values.flatMap(({ resource, metric, colour }) =>
        line(metric, resource.title, colour),
      );
      const limits = values.map(({ resource, metric }) => limitNumber(resource, metric));
      return {
        title: crowded ? `${title}: ${kindOf(group[0])}` : title,
        unit,
        lines: [...lines, ...limitLine(lines, limits)],
      };
    })
    .filter(({ lines }) => lines.length > 0);
}

/** Several measurements of one resource, such as its percentiles, with its limit when they share one. */
export function resourceChart(
  resource: ResourceView,
  title: string,
  unit: string,
  values: { id: string; label: string; colour: number }[],
): ChartView {
  const lines = values.flatMap(({ id, label, colour }) =>
    line(metricOf(resource, id), label, colour),
  );
  const limits = values.flatMap(({ id }) => {
    const metric = metricOf(resource, id);
    return metric ? [limitNumber(resource, metric)] : [];
  });
  return { title, unit, lines: [...lines, ...limitLine(lines, limits)] };
}

function metricOf(resource: ResourceView, id: string): InfrastructureMetric | undefined {
  return resource.metrics.find((metric) => metric.id === id);
}

/** "Cloud Run service" of "Cloud Run service 2". */
function kindOf({ label }: ResourceView): string {
  return label.replace(/ \d+$/, '');
}

/** A dashed line at the moments of the samples, so that a tooltip names it with them. */
function limitLine(lines: ChartLine[], limits: (number | null)[]): ChartLine[] {
  const limit = limits[0];
  const same = limit && limits.every((other) => other === limit);
  return same && lines.length > 0
    ? [
        {
          label: 'Configured maximum',
          target: true,
          points: lines[0].points!.map(({ x }) => ({ x, y: limit })),
        },
      ]
    : [];
}
