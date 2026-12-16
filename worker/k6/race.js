// Every user sends one reservation at the same moment.
import { sleep } from 'k6';
import exec from 'k6/execution';
import { commonOptions, recordStart, send, settings } from './lib/load.js';

export { handleSummary } from './lib/load.js';

const workload = settings.workload;
const readyMillis = workload.warmUpSeconds * 1000;

export const options = Object.assign({}, commonOptions, {
  scenarios: {
    race: {
      executor: 'per-vu-iterations',
      vus: workload.users,
      iterations: 1,
      maxDuration: `${readyMillis + 2 * settings.requestTimeoutMillis + 5000}ms`,
      gracefulStop: '5s',
    },
  },
});

export function setup() {
  const startAt = Date.now() + readyMillis;
  recordStart(startAt);
  return startAt;
}

export default function (startAt) {
  const position = exec.scenario.iterationInTest;
  // A read opens the connection. It is spread over half of the ready phase to avoid a first rush.
  sleep((readyMillis / 2000) * (position / workload.users));
  send(position);
  const wait = startAt - Date.now();
  if (wait > 0) {
    sleep(wait / 1000);
  }
  send(settings.warmUpOperations + position);
}
