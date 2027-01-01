import {
  ConfiguredValue,
  InfrastructureMetric,
  ResourceType,
} from '~/shared/models/monitoring.model';

/**
 * The names of measurements and settings, by the ID that the worker stores. The worker stores a label as well, which an old
 * report keeps: a name here comes first, so that old and new reports use the same words. What has no name here, for example
 * of a kind of resource that comes later, shows its stored label.
 */
const METRICS: Partial<Record<string, string>> = {
  requests: 'Requests',
  answers2xx: 'HTTP 2xx',
  answers3xx: 'HTTP 3xx',
  answers4xx: 'HTTP 4xx',
  answers5xx: 'HTTP 5xx',
  errorShare: 'HTTP 5xx rate',
  latencyMean: 'Request latency, avg',
  latencyP50: 'Request latency, p50',
  latencyP95: 'Request latency, p95',
  latencyP99: 'Request latency, p99',
  instances: 'Instance count',
  activeInstances: 'Active instances',
  // Google records the most simultaneous requests of each instance in a minute, so even its mean is one of peaks.
  concurrency: 'Peak concurrency per instance',
  concurrencyP99: 'Peak concurrency per instance, p99',
  cpu: 'CPU utilization',
  cpuP99: 'CPU utilization, p99',
  memory: 'Memory utilization',
  memoryP99: 'Memory utilization, p99',
  connections: 'Connections',
  activeConnections: 'Active connections',
  disk: 'Disk space utilization',
  diskRead: 'Disk read throughput',
  diskWritten: 'Disk write throughput',
  diskReads: 'Disk reads',
  diskWrites: 'Disk writes',
  network: 'Network throughput',
  received: 'Network received',
  sent: 'Network sent',
};
const SETTINGS: Partial<Record<string, string>> = {
  concurrency: 'Max concurrency per instance',
  minInstances: 'Min instances',
  maxInstances: 'Max instances',
  maxConnections: 'Max connections',
  maxClients: 'Max clients',
  machineType: 'Machine type',
  memorySize: 'Memory size',
};
/** A tier of Cloud SQL is a machine. One of Redis is not. */
const DATABASE_MACHINE = 'Machine type';

/** Units in the words of this report. Every other unit stays as the worker stored it. */
const UNITS: Partial<Record<string, string>> = {
  'requests/s': 'req/s',
  'operations/s': 'IOPS',
  // These only repeat what the name says: "Instance count 4", not "4 instances".
  requests: '',
  instances: '',
  connections: '',
};

/** "CPU utilization, p99 (est.)": an estimated value says so wherever it stands. */
export function metricLabel({
  id,
  label,
  kind,
}: Pick<InfrastructureMetric, 'id' | 'label' | 'kind'>): string {
  const name = METRICS[id] ?? label;
  return kind === 'ESTIMATED' ? `${name} (est.)` : name;
}

export function settingLabel(type: ResourceType, { id, label }: ConfiguredValue): string {
  return type === 'CLOUD_SQL' && id === 'tier' ? DATABASE_MACHINE : (SETTINGS[id] ?? label);
}

/** The unit behind a value. Empty where the name of the value already says what is counted. */
export function unitLabel(unit: string): string {
  return UNITS[unit] ?? unit;
}
