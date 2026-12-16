// A constant number of operations per second, whatever the application's speed.
import exec from 'k6/execution';
import { commonOptions, planned, send, settings } from './lib/load.js';

export { handleSummary } from './lib/load.js';

const workload = settings.workload;
// k6 fixes the end of the test before it activates the virtual users, and starts the arrival clock afterwards. With
// 4,000 users it would cut off the last 0.1 s without reporting it. The plan ends the load, not the clock.
const EXTRA_SECONDS = 1;

// Warm-up and load are one scenario, because k6 does not share connections between scenarios.
export const options = Object.assign({}, commonOptions, {
  scenarios: {
    sustained: {
      executor: 'ramping-arrival-rate',
      startRate: workload.warmUpRatePerSecond,
      timeUnit: '1s',
      preAllocatedVUs: workload.preAllocatedVUs,
      maxVUs: workload.maxVUs,
      stages: [
        { target: workload.warmUpRatePerSecond, duration: `${workload.warmUpSeconds}s` },
        { target: workload.ratePerSecond, duration: '0s' },
        { target: workload.ratePerSecond, duration: `${workload.durationSeconds + EXTRA_SECONDS}s` },
      ],
      // Open requests may finish, so that every request gets a record.
      gracefulStop: `${settings.requestTimeoutMillis + 5000}ms`,
    },
  },
});

export default function () {
  // Counts started iterations. A dropped iteration takes no index, so no operation is skipped or used twice.
  const index = exec.scenario.iterationInTest;
  if (index < planned) {
    send(index);
  }
}
