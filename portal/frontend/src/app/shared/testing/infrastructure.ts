import {
  Infrastructure,
  InfrastructureMetric,
  InfrastructureResource,
} from '../models/monitoring.model';

/** A measurement with three minutes: one before, one in and one after the load. For tests. */
export function metricOf(changes: Partial<InfrastructureMetric> = {}): InfrastructureMetric {
  return {
    id: 'cpu',
    label: 'CPU per instance, mean',
    group: 'CPU',
    unit: '%',
    setting: 'cpu',
    kind: 'OBSERVED',
    essential: true,
    aggregation: 'AVERAGE',
    overall: 41.26,
    highestMinute: 63.5,
    points: [
      { second: -30, value: 2 },
      { second: 30, value: 63.5 },
      { second: 90, value: null },
    ],
    ...changes,
  };
}

export function resourceOf(changes: Partial<InfrastructureResource> = {}): InfrastructureResource {
  return {
    id: 'cloud-run-1',
    type: 'CLOUD_RUN',
    optional: false,
    label: 'Cloud Run service 1',
    names: null,
    status: 'COLLECTED',
    configurations: [
      {
        capturedAt: '2026-12-20T09:59:00Z',
        moment: 'BEFORE_LOAD',
        settings: [
          { id: 'cpu', label: 'CPU per instance', value: '2', unit: 'vCPU' },
          { id: 'cpuAllocation', label: 'CPU allocation', value: 'only-during-requests' },
        ],
        readAgainAt: [],
      },
    ],
    configurationChanged: null,
    configurationProblem: null,
    executions: [{ executionId: 'sustained-1', metrics: [metricOf()] }],
    ...changes,
  };
}

export function infrastructureOf(changes: Partial<Infrastructure> = {}): Infrastructure {
  return {
    status: 'COLLECTED',
    pending: false,
    expectedAt: null,
    monitorRunning: true,
    collectable: false,
    resources: [resourceOf()],
    kronos: null,
    official: null,
    executions: [
      {
        id: 'sustained-1',
        timing: {
          loadStartedAt: '2026-12-20T10:00:00Z',
          measuredFrom: '2026-12-20T10:00:10Z',
          measuredTo: '2026-12-20T10:03:10Z',
          loadEndedAt: '2026-12-20T10:03:15Z',
        },
        generator: [],
      },
    ],
    ...changes,
  };
}
