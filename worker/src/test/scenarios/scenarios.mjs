// Runs the real worker image against the real mock image, with and without deliberate mistakes, and compares verdicts
// and checks with the expectation below. Needs the images: docker compose build mock worker
//
//   node worker/src/test/scenarios/scenarios.mjs                 all scenarios, about 7 minutes
//   node worker/src/test/scenarios/scenarios.mjs async hybrid    only these
//   ... --worker kronos-worker:before   another worker image     --out <folder>   keep result.json and log of each
//
// Every scenario has its own mock and its own data in memory. Nothing is written to the volumes of the project.
import { execFile } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';

const PARALLEL = 4;
const NETWORK = 'kronos-scenarios';
const EXAMPLES = fileURLToPath(new URL('../../../../contract/examples', import.meta.url));
// Only for these mocks. The programs get it as a variable, so it is in no command line.
const KEY = randomBytes(24).toString('hex');

const LONG = '--preset custom --shape sustained --users 200 --rate 50 --duration 180';
const PENDING = 'reconciliation.pending';
const MATCHED = 'reconciliation.operations-match';
const SETTLED = 'reconciliation.settled';
const SERVED = 'performance.served';
const PACE = 'performance.keeps-pace';
const RACE = 'reservation.race-total';
const NO_TRACE = 'authentication.no-trace';

/**
 * name: application, mistakes and settings of the mock, worker options, expected verdict and checks.
 * login: what the separate login check says, as a whole and for single checks. It never changes the verdict.
 */
const SCENARIOS = {
  'synchronous': { app: 'standard-seed', verdict: 'PASS', checks: { [PENDING]: 'NOT_APPLICABLE' }, login: { status: 'PASS' } },
  'async': {
    app: 'mock-async', verdict: 'PASS', checks: { [PENDING]: 'PASS', [MATCHED]: 'PASS' }, login: { status: 'PASS' },
  },
  'hybrid': {
    app: 'mock-hybrid', verdict: 'PASS', checks: { [PENDING]: 'PASS', [MATCHED]: 'PASS' }, login: { status: 'PASS' },
  },
  'async-race': { app: 'mock-async', run: '--preset race', verdict: 'PASS', checks: { [RACE]: 'PASS' } },
  'hybrid-race': { app: 'mock-hybrid', run: '--preset race', verdict: 'PASS', checks: { [RACE]: 'PASS' } },
  'async-steady': { app: 'mock-async', run: LONG, verdict: 'PASS', checks: { [PACE]: 'PASS' } },
  // 40 of the 50 operations per second are accepted work, and only 32 are finished.
  'async-backlog': {
    app: 'mock-async', set: { MOCK_PROCESSING_PER_SECOND: '32' }, run: LONG,
    verdict: 'FAIL', checks: { [PACE]: 'FAIL', [SETTLED]: 'PASS', [PENDING]: 'PASS', [SERVED]: 'PASS' },
  },
  'clock-ahead': { app: 'mock-async', set: { MOCK_CLOCK_OFFSET: '60s' }, verdict: 'PASS', checks: {} },
  'clock-behind': { app: 'mock-async', set: { MOCK_CLOCK_OFFSET: '-60s' }, verdict: 'PASS', checks: {} },
  // Evidence that is missing, contradicts itself or cannot be true: never a pass, and never a proven violation.
  'busy-audit': { app: 'mock-async', faults: 'BUSY_AUDIT', verdict: 'PASS', checks: { [SETTLED]: 'PASS' } },
  'no-audit': {
    app: 'mock-async', faults: 'NO_AUDIT', verdict: 'INCOMPLETE',
    checks: { [SETTLED]: 'INCOMPLETE', [PENDING]: 'INCOMPLETE', [SERVED]: 'INCOMPLETE' },
  },
  'no-audit-long': {
    app: 'mock-async', faults: 'NO_AUDIT', run: LONG, verdict: 'INCOMPLETE',
    checks: { [SERVED]: 'INCOMPLETE', [PACE]: 'INCOMPLETE' },
  },
  'work-never-ends': {
    app: 'mock-async', faults: 'WORK_NEVER_ENDS', verdict: 'INCOMPLETE',
    checks: { [SETTLED]: 'INCOMPLETE', [SERVED]: 'INCOMPLETE' },
  },
  'lost-operation': {
    app: 'mock-async', faults: 'LOST_OPERATION', verdict: 'INCOMPLETE', checks: { [PENDING]: 'INCOMPLETE' },
  },
  'lost-operation-race': {
    app: 'mock-async', faults: 'LOST_OPERATION', run: '--preset race', verdict: 'INCOMPLETE',
    checks: { [PENDING]: 'INCOMPLETE', [RACE]: 'INCOMPLETE' },
  },
  'contradicting-operation': {
    app: 'mock-async', faults: 'CONTRADICTING_OPERATION', verdict: 'INCOMPLETE',
    checks: { [MATCHED]: 'INCOMPLETE', [PENDING]: 'INCOMPLETE' },
  },
  'contradicting-status': {
    app: 'mock-async', faults: 'CONTRADICTING_STATUS', verdict: 'INCOMPLETE', checks: { [SETTLED]: 'INCOMPLETE' },
  },
  'impossible-completion': {
    app: 'mock-async', faults: 'IMPOSSIBLE_COMPLETION', verdict: 'INCOMPLETE',
    checks: { [MATCHED]: 'INCOMPLETE', [PENDING]: 'PASS' },
  },
  // Proven violations, also when other evidence is missing.
  'wrong-type': {
    app: 'mock-async', faults: 'WRONG_OPERATION_TYPE', verdict: 'FAIL',
    checks: { [MATCHED]: 'FAIL', [PENDING]: 'INCOMPLETE' },
  },
  'wrong-user': {
    app: 'mock-async', faults: 'WRONG_OPERATION_USER', verdict: 'FAIL',
    checks: { [MATCHED]: 'FAIL', [PENDING]: 'INCOMPLETE' },
  },
  'double-booking-and-lost-operation': {
    app: 'mock-async', faults: 'DOUBLE_BOOKING,LOST_OPERATION', verdict: 'FAIL',
    checks: { 'reservation.unique-space': 'FAIL', [PENDING]: 'INCOMPLETE' },
  },
  'double-charge-and-contradicting-status': {
    app: 'mock-async', faults: 'DOUBLE_CHARGE,CONTRADICTING_STATUS', verdict: 'FAIL',
    checks: { 'financial.one-charge': 'FAIL', [SETTLED]: 'INCOMPLETE' },
  },
  'lost-deposit': {
    app: 'mock-async', faults: 'LOST_DEPOSIT', verdict: 'FAIL', checks: { 'financial.deposits': 'FAIL' },
  },
  // Mistakes with the login. The load has valid logins only, so the verdict stays a pass.
  'no-login-check': {
    app: 'standard-seed', faults: 'NO_LOGIN_CHECK', verdict: 'PASS', checks: {},
    login: { status: 'FAIL', 'authentication.deposit': 'FAIL', 'authentication.spaces': 'FAIL', [NO_TRACE]: 'FAIL' },
  },
  'no-login-check-async': {
    app: 'mock-async', faults: 'NO_LOGIN_CHECK', verdict: 'PASS', checks: {},
    login: { status: 'FAIL', 'authentication.reserve': 'FAIL', 'authentication.deposit': 'FAIL', [NO_TRACE]: 'FAIL' },
  },
  'token-not-checked': {
    app: 'standard-seed', faults: 'TOKEN_NOT_CHECKED', verdict: 'PASS', checks: {},
    login: { status: 'FAIL', 'authentication.deposit': 'FAIL', 'authentication.spaces': 'FAIL' },
  },
  'unclear-refusal': {
    app: 'standard-seed', faults: 'UNCLEAR_REFUSAL', verdict: 'PASS', checks: {},
    login: { status: 'INCOMPLETE', 'authentication.reserve': 'INCOMPLETE', [NO_TRACE]: 'PASS' },
  },
  'refused-but-stored': {
    app: 'standard-seed', faults: 'REFUSED_BUT_STORED', verdict: 'PASS', checks: {},
    login: { status: 'FAIL', 'authentication.deposit': 'PASS', [NO_TRACE]: 'FAIL' },
  },
  'no-login': { app: 'no-login', verdict: 'PASS', checks: {}, login: { status: 'NOT_APPLICABLE' } },
};

const PROFILES = { 'standard-seed': ['mock', ''], 'mock-async': ['mock-async', 'async'], 'mock-hybrid': ['mock-hybrid', 'hybrid'],
  'no-login': ['mock-no-login', 'no-login'] };
const run = promisify(execFile);
const docker = (args, variables = {}) =>
  run('docker', args, { env: { ...process.env, ...variables, MSYS_NO_PATHCONV: '1' }, maxBuffer: 1e8 });

const options = process.argv.slice(2);
const option = (name, fallback) => {
  const at = options.indexOf(name);
  return at < 0 ? fallback : options.splice(at, 2)[1];
};
const workerImage = option('--worker', 'kronos-worker:local');
const out = option('--out', null);
const unknown = options.filter((name) => !(name in SCENARIOS));
if (unknown.length > 0) {
  console.error(`Unknown scenario: ${unknown.join(', ')}. Known: ${Object.keys(SCENARIOS).join(', ')}`);
  process.exit(2);
}

async function play(name) {
  const scenario = SCENARIOS[name];
  const [host, profile] = PROFILES[scenario.app];
  const network = `${NETWORK}-${name}`;
  const mock = `${network}-mock`;
  const variables = { MOCK_MANAGEMENT_KEY: KEY, KRONOS_MANAGEMENT_KEY: KEY };
  try {
    await docker(['network', 'create', network]);
    const settings = Object.entries({
      SPRING_PROFILES_ACTIVE: profile, MOCK_FAULTS: scenario.faults ?? '', ...scenario.set,
    }).flatMap(([key, value]) => ['-e', `${key}=${value}`]);
    await docker(['run', '-d', '--name', mock, '--network', network, '--network-alias', host,
      '-e', 'MOCK_MANAGEMENT_KEY', ...settings, 'kronos-mock:local'], variables);
    for (let i = 0; i < 120; i++) {
      const { stdout } = await docker(['inspect', '-f', '{{.State.Health.Status}}', mock]);
      if (stdout.trim() === 'healthy') break;
      await new Promise((resolve) => setTimeout(resolve, 500));
    }
    const command = `java -cp '/opt/kronos/lib/*' com.kronos.benchmark.worker.cli.WorkerApplication run `
      + `--config /configs/${scenario.app}.json --random-seed 7 ${scenario.run ?? '--preset trial'} >&2; `
      + `cat /data/runs/*/status.json; echo; echo ---; cat /data/runs/*/result.json`;
    const { stdout, stderr } = await docker(['run', '--rm', '--name', `${network}-worker`, '--network', network,
      '-e', 'KRONOS_MANAGEMENT_KEY', '-e', 'KRONOS_ALLOW_PRIVATE_TARGETS=true',
      '--tmpfs', '/data:mode=0700,uid=10001,gid=10001', '--tmpfs', '/run/kronos:mode=0700,uid=10001,gid=10001',
      '-v', `${EXAMPLES}:/configs:ro`, '--entrypoint', 'sh', workerImage, '-c', command], variables)
      .catch((error) => error);
    const [status, result] = (stdout ?? '').split('---');
    if (out !== null) {
      mkdirSync(out, { recursive: true });
      writeFileSync(join(out, `${name}.json`), (result ?? '').trimStart());
      writeFileSync(join(out, `${name}.log`), stderr ?? '');
    }
    return judge(scenario, status, result);
  } finally {
    await docker(['rm', '-f', mock]).catch(() => {});
    await docker(['network', 'rm', network]).catch(() => {});
  }
}

function judge(scenario, status, text) {
  const problems = [];
  const state = /"state"\s*:\s*"(\w+)"/.exec(status ?? '')?.[1];
  if (state !== 'FINISHED') problems.push(`the run is ${state ?? 'not there'} instead of FINISHED`);
  if (!text?.trim()) return [...problems, 'no result.json'];
  const result = JSON.parse(text);
  if (result.verdict !== scenario.verdict) problems.push(`verdict ${result.verdict} instead of ${scenario.verdict}`);
  const execution = result.executions[0];
  const found = Object.fromEntries(execution.checks.map((check) => [check.id, check]));
  for (const [id, expected] of Object.entries(scenario.checks)) {
    const check = found[id];
    if (check?.status !== expected) problems.push(`${id} ${check?.status ?? 'missing'} instead of ${expected}`);
  }
  const login = Object.fromEntries((result.conformance?.checks ?? []).map((check) => [check.id, check.status]));
  login.status = result.conformance?.status;
  for (const [id, expected] of Object.entries(scenario.login ?? {})) {
    if (login[id] !== expected) problems.push(`login check: ${id} ${login[id] ?? 'missing'} instead of ${expected}`);
  }
  if (result.problems.length > 0) problems.push(...result.problems);
  const negative = (execution.metrics?.series ?? []).filter((second) => second.outstanding < 0);
  if (negative.length > 0) problems.push('open operations are negative');
  if (!execution.cleanup.confirmed) problems.push('the test data was not removed');
  return problems;
}

const waiting = options.length > 0 ? options : Object.keys(SCENARIOS);
const total = waiting.length;
const failed = [];
const queue = [...waiting];
await Promise.all(Array.from({ length: PARALLEL }, async () => {
  for (let name = queue.shift(); name !== undefined; name = queue.shift()) {
    const problems = await play(name).catch((error) => [error.message.split('\n')[0]]);
    if (problems.length > 0) failed.push(name);
    console.log(`${problems.length === 0 ? 'as expected' : 'DIFFERENT  '}  ${name}${problems.map((text) => `\n               ${text}`).join('')}`);
  }
}));
console.log(`\n${total - failed.length} of ${total} scenarios as expected`);
process.exitCode = failed.length === 0 ? 0 : 1;
