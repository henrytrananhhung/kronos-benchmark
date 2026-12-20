// Shared by both workloads: loads the prepared plan, sends one operation and records it.
import http from 'k6/http';
import { SharedArray } from 'k6/data';
import { classify, needsBody } from './classify.js';

const directory = __ENV.KRONOS_EXECUTION_DIR;

export const settings = JSON.parse(open(`${directory}/settings.json`));

// One copy for all VUs. The plan stays text, and every VU reads only the line it needs.
const lines = (name) => () => open(`${directory}/${name}`).split('\n').filter((line) => line !== '');
const users = new SharedArray('users', lines('users.txt'));
const plan = new SharedArray('plan', lines('plan.txt'));

/** Number of prepared operations, warm-up included. */
export const planned = plan.length;

const bodyNeeded = {};
for (const name in settings.operations) {
  bodyNeeded[name] = needsBody(settings.operations[name]);
}

/** The addresses that Java refuses too, such as metadata services. Without them, nothing may be sent. */
function blockedRanges() {
  if (!Array.isArray(settings.blockedRanges) || settings.blockedRanges.length === 0) {
    throw new Error('The plan names no blocked addresses');
  }
  return settings.blockedRanges;
}

/** Options that are the same for both workloads. */
export const commonOptions = {
  maxRedirects: 0,
  // k6 checks the address of every connection it opens, so a host name that changes during the load cannot lead it there.
  blacklistIPs: blockedRanges(),
  userAgent: 'kronos-benchmark',
  systemTags: ['scenario', 'name', 'status'],
  summaryTrendStats: ['max'],
  setupTimeout: '60s',
};

/** Sends the operation with this index and writes one record. */
export function send(index) {
  const [name, user, path, body, ownHeaders] = JSON.parse(plan[index]);
  const operation = settings.operations[name];
  // The login headers come last, so nothing in the plan can replace them.
  const headers = Object.assign({ Accept: 'application/json' }, ownHeaders);
  if (body !== null) {
    headers['Content-Type'] = 'application/json';
  }
  Object.assign(headers, JSON.parse(users[user]));

  const sent = Date.now();
  const response = http.request(operation.method, settings.baseUrl + path, body, {
    headers,
    timeout: settings.requestTimeoutMillis,
    responseType: bodyNeeded[name] ? 'text' : 'none',
    tags: { name },
  });
  const ended = Date.now();

  const result = classify(operation, response.status, response.headers, response.body);
  console.log(JSON.stringify([
    index, sent, ended, response.status, result.outcome, result.reason,
    Math.round(response.timings.duration * 100) / 100, result.correlationId, response.error_code || 0,
  ]));
}

/** Writes the common start of a race. */
export function recordStart(millis) {
  console.log(JSON.stringify(['START', millis]));
}

/** Writes k6's own totals. Nothing else from the summary is kept. */
export function handleSummary(data) {
  const count = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
  return {
    [__ENV.KRONOS_SUMMARY_FILE]: JSON.stringify({
      iterations: count('iterations'),
      droppedIterations: count('dropped_iterations'),
      httpRequests: count('http_reqs'),
      peakVUs: data.metrics.vus_max ? data.metrics.vus_max.values.max : 0,
    }),
  };
}
