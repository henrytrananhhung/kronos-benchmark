// Acceptance of the Kronos plugin (P5): a fresh Claude Code session per case, with the plugin installed from the build,
// writes the configuration; the portal imports it in Chrome; the integration trial runs; the hashes, the source repository
// and the transcripts are checked. Not part of the Gradle build or of `node --test`. See README.md in this folder.
//
//   node accept.mjs setup            adds the built marketplace (./gradlew kronosPlugin first)
//   node accept.mjs run <case...>    runs the cases of cases.json, or all of them. Cases with "implement" run
//                                    /kronos:integrate and /kronos:implement, build and start what was built, and run the trial
//   node accept.mjs teardown         uninstalls the plugin from the case folders and removes the marketplace
//
// Env: KRONOS_ACCEPTANCE_DIR (work folder, outside this repository), CLAUDE_BIN, PLAYWRIGHT_CORE, PARKING_REPO (case parking),
//      CLAUDE_CONFIG_DIR (an isolated Claude Code profile; settings and transcripts are then read there).
// Management keys are read from the mock's container into memory and typed into the portal page. They are never printed.
import { spawnSync } from 'node:child_process';
import { createHash, randomBytes } from 'node:crypto';
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { importAndStartTrial } from './browser.mjs';
import { makeBare } from './bare.mjs';
import { cleanUpKept, removeApplication } from './cleanup.mjs';
import { makeAuditVariant, makeVariant } from './variant.mjs';

const HERE = import.meta.dirname;
const REPO = path.resolve(HERE, '../../..');
const { portal: PORTAL, cases: CASES } = JSON.parse(readFileSync(path.join(HERE, 'cases.json'), 'utf8'));
const PLUGIN = 'kronos@kronos-benchmark';
const CLAUDE = process.env.CLAUDE_BIN ?? 'claude';
const WORK = process.env.KRONOS_ACCEPTANCE_DIR;
if (!WORK) throw new Error('Set KRONOS_ACCEPTANCE_DIR to a work folder outside this repository');
if (path.resolve(WORK).toLowerCase().startsWith(REPO.toLowerCase())) throw new Error('The work folder must be outside this repository');

const CLAUDE_DIR = process.env.CLAUDE_CONFIG_DIR ?? path.join(os.homedir(), '.claude');
const sha = (data) => createHash('sha256').update(data).digest('hex');
const canonical = (v) => Array.isArray(v) ? v.map(canonical)
  : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map((k) => [k, canonical(v[k])])) : v;
const canonicalSha = (value) => sha(JSON.stringify(canonical(value)));
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function sh(cmd, args, opts = {}) {
  const r = spawnSync(cmd, args, { encoding: 'utf8', maxBuffer: 64 << 20, ...opts });
  if (r.error) throw r.error;
  return { code: r.status, out: r.stdout ?? '', err: r.stderr ?? '' };
}
const git = (cwd, ...args) => sh('git', ['-C', cwd, ...args]);
const compose = (...args) => sh('docker', ['compose', ...args], { cwd: REPO });
const api = async (method, p, body, retry = true) => {
  let r;
  try {
    r = await fetch(PORTAL + p, { method, headers: body ? { 'Content-Type': 'application/json' } : {}, body: body && JSON.stringify(body) });
  } catch (e) {
    // A kept-alive connection that the portal closed while a session ran: one new attempt.
    if (retry && e.cause?.code === 'UND_ERR_SOCKET') return api(method, p, body, false);
    throw e;
  }
  const text = await r.text();
  let json = null;
  try { json = JSON.parse(text); } catch {}
  return { status: r.status, json, text };
};
/** The mock's key, from its container. Null when the service sets none. */
function keyOf(service) {
  const r = compose('exec', '-T', service, 'printenv', 'MOCK_MANAGEMENT_KEY');
  return r.code === 0 && r.out.trim() ? r.out.trim() : null;
}

function setup() {
  const marketplace = path.join(REPO, 'build/kronos-marketplace');
  if (!existsSync(path.join(marketplace, '.claude-plugin/marketplace.json'))) throw new Error('Run ./gradlew kronosPlugin first');
  mkdirSync(WORK, { recursive: true });
  const settings = path.join(CLAUDE_DIR, 'settings.json');
  const before = existsSync(settings) ? JSON.parse(readFileSync(settings, 'utf8')) : {};
  writeFileSync(path.join(WORK, 'setup.json'), JSON.stringify({ hadPluginConfigs: 'pluginConfigs' in before }));
  const r = sh(CLAUDE, ['plugin', 'marketplace', 'add', marketplace]);
  console.log('marketplace add:', r.code === 0 ? 'ok' : r.out + r.err);
}

function teardown() {
  for (const id of existsSync(WORK) ? readdirSync(WORK) : []) {
    const app = path.join(WORK, id, 'app');
    if (!existsSync(app)) continue;
    const r = sh(CLAUDE, ['plugin', 'uninstall', PLUGIN, '--scope', 'local'], { cwd: app });
    console.log(`uninstall in ${id}:`, r.code === 0 ? 'ok' : (r.out + r.err).trim().slice(0, 160));
  }
  const m = sh(CLAUDE, ['plugin', 'marketplace', 'remove', 'kronos-benchmark']);
  console.log('marketplace remove:', m.code === 0 ? 'ok' : (m.out + m.err).trim().slice(0, 160));
  // Only the plugin's own entry is removed from the user settings; nothing else is touched.
  const settings = path.join(CLAUDE_DIR, 'settings.json');
  const s = JSON.parse(readFileSync(settings, 'utf8'));
  if (s.pluginConfigs && PLUGIN in s.pluginConfigs) {
    delete s.pluginConfigs[PLUGIN];
    const { hadPluginConfigs } = JSON.parse(readFileSync(path.join(WORK, 'setup.json'), 'utf8'));
    if (!hadPluginConfigs && Object.keys(s.pluginConfigs).length === 0) delete s.pluginConfigs;
    writeFileSync(settings, JSON.stringify(s, null, 2) + '\n');
    console.log('removed the plugin options from the user settings');
  }
}

function prepare(c, app) {
  mkdirSync(app, { recursive: true });
  if (c.source === 'git') {
    const repo = process.env[c.repository];
    if (!repo) throw new Error(`Set ${c.repository}`);
    const tar = spawnSync('git', ['-C', repo, 'archive', '--format=tar', c.revision], { maxBuffer: 512 << 20 });
    if (tar.status !== 0) throw new Error('git archive failed: ' + tar.stderr);
    const x = spawnSync('tar', ['-x', '-f', '-'], { cwd: app, input: tar.stdout });
    if (x.status !== 0) throw new Error('tar failed: ' + x.stderr);
  } else {
    cpSync(path.join(REPO, 'mock-app/src/main'), path.join(app, 'src/main'), { recursive: true });
    if (c.source === 'variant') makeVariant(path.join(app, 'src/main'));
    if (c.source === 'audit-variant') makeAuditVariant(path.join(app, 'src/main'));
    if (c.source === 'bare') makeBare(path.join(app, 'src/main'));
  }
  git(app, 'init', '-q');
  git(app, 'add', '-A');
  git(app, '-c', 'user.name=acceptance', '-c', 'user.email=acceptance@example.invalid', 'commit', '-qm', 'source');
  return git(app, 'rev-parse', 'HEAD^{tree}').out.trim();
}

function transcripts(sessionIds) {
  const root = path.join(CLAUDE_DIR, 'projects');
  const found = [];
  for (const dir of existsSync(root) ? readdirSync(root) : []) {
    for (const id of sessionIds) {
      const f = path.join(root, dir, id + '.jsonl');
      if (existsSync(f)) found.push(f);
    }
  }
  return found;
}

function filesIn(dir) {
  if (!existsSync(dir)) return [];
  return readdirSync(dir, { recursive: true }).map((f) => path.join(dir, f)).filter((f) => statSync(f).isFile());
}

async function runCase(c) {
  const W = path.join(WORK, c.id);
  const app = path.join(W, 'app');
  const out = path.join(W, 'out');
  const log = path.join(W, 'log');
  rmSync(W, { recursive: true, force: true });
  mkdirSync(out, { recursive: true });
  mkdirSync(log, { recursive: true });
  const report = { case: c.id, checks: [], times: {} };
  const check = (name, ok, detail = '') => {
    report.checks.push({ name, ok, detail });
    console.log(`${ok ? 'ok  ' : 'FAIL'} ${c.id}: ${name}${detail ? ' (' + detail + ')' : ''}`);
  };
  const t = Date.now();
  const tree = prepare(c, app);

  // Install at local scope, as the README recommends, and set the options for this case.
  const install = sh(CLAUDE, ['plugin', 'install', PLUGIN, '--scope', 'local'], { cwd: app });
  check('plugin installed at local scope', install.code === 0, install.code ? (install.out + install.err).slice(0, 200) : '');
  const configure = sh(CLAUDE, ['plugin', 'configure', PLUGIN, '--values-stdin'], { cwd: app,
    input: JSON.stringify({ output_dir: out, portal_url: PORTAL }) });
  check('options set', configure.code === 0, configure.code ? (configure.out + configure.err).slice(0, 200) : '');

  const configFile = path.join(out, 'kronos-configuration.json');
  const messages = [
    `/kronos:integrate ${c.baseUrl} ${c.profile}, application ID ${c.applicationId}`,
    `IF-NO-FILE ${configFile} Write both files now. Leave out what the code does not show and report it as open in the findings.`,
  ];
  writeFileSync(path.join(log, 'messages.json'), JSON.stringify(messages));
  let s = Date.now();
  sh(process.execPath, [path.join(HERE, 'session.mjs'), log, app, path.join(log, 'messages.json')], { stdio: 'ignore', timeout: 1800000 });
  report.times.sessionSeconds = Math.round((Date.now() - s) / 1000);
  const stats = JSON.parse(readFileSync(path.join(log, 'session.stats.json'), 'utf8'));
  report.session = { costUsd: stats.costUsd, turns: stats.turns, refusedToolCalls: stats.denied, messages: stats.results.length,
    lastAnswer: stats.results.at(-1) ?? '' };
  check('one message was enough', stats.results.length === 1, `${stats.results.length} messages`);

  // The participant's repository is unchanged.
  const status = git(app, 'status', '--porcelain', '--untracked-files=all').out.trim();
  const ignored = git(app, 'status', '--porcelain', '--ignored', '--untracked-files=all').out.split('\n').filter((l) => l.startsWith('!!'));
  check('repository unchanged', status === '' && git(app, 'rev-parse', 'HEAD^{tree}').out.trim() === tree,
    status ? status.slice(0, 200) : `ignored files: ${ignored.join(', ') || 'none'}`);
  check('output folder holds only the three files', readdirSync(out).sort().join() ===
    'kronos-configuration.json,kronos-findings.md,kronos-validation.json', readdirSync(out).join(', '));
  if (!existsSync(configFile)) return finish(report, W, t);

  const bytes = readFileSync(configFile);
  const fileSha = sha(bytes);
  const config = JSON.parse(bytes.toString('utf8'));
  const record = existsSync(path.join(out, 'kronos-validation.json')) ? JSON.parse(readFileSync(path.join(out, 'kronos-validation.json'), 'utf8')) : null;
  report.hashes = { file: fileSha, record: record?.configuration?.sha256 ?? null };
  report.validation = record && { result: record.result, verified: record.verified, compatibility: record.compatibility?.status,
    levels: record.levels.map((l) => `${l.level}:${l.status}`).join(' '), level5: record.levels[4]?.reason, issues: record.issues.length };
  check(`validation result ${c.expect.result}`, record?.result === c.expect.result, record ? `${record.result}, ${report.validation.levels}` : 'no record');
  check('record names this file', record?.configuration?.sha256 === fileSha);
  const findings = existsSync(path.join(out, 'kronos-findings.md')) ? readFileSync(path.join(out, 'kronos-findings.md'), 'utf8') : '';
  for (const rx of c.expect.findings ?? []) check(`findings match /${rx}/`, new RegExp(rx, 'i').test(findings));
  for (const op of c.expect.lacks ?? []) check(`no ${op} operation written`, !config.operations?.[op]);
  // An operation that exists but cannot be used fully is described as it is, without a workaround (CAPABILITIES.md).
  for (const [op, rx] of Object.entries(c.expect.asItIs ?? {})) {
    check(`${op} written as it is, without /${rx}/`, Boolean(config.operations?.[op]) && !new RegExp(rx, 'i').test(JSON.stringify(config.operations[op])));
  }
  if (c.expect.managementAuth) check(`managementAuth ${c.expect.managementAuth}`, (config.managementAuth?.type ?? 'missing') === c.expect.managementAuth, config.managementAuth?.type ?? 'missing');
  if (c.expect.applicationAuth) check(`applicationAuth ${c.expect.applicationAuth}`, JSON.stringify(config).includes(`"applicationAuth":{"type":"${c.expect.applicationAuth}"`));

  const key = c.service && config.managementAuth?.type !== 'NONE' ? keyOf(c.service) : null;
  const { stored, runSpec } = await portalAndTrial(c, { configFile, config, fileSha, key, check, report });

  // No management key in any output, transcript, record or stored text.
  const keys = [...new Set([keyOf('mock'), key].filter(Boolean))];
  check('a key to look for', keys.length > 0 && keys.every((k) => Buffer.from('x' + k + 'x').includes(k)));
  const scanned = [...filesIn(out), ...filesIn(log), ...transcripts(stats.sessions)];
  const hits = scanned.filter((f) => keys.some((k) => readFileSync(f).includes(k)));
  const extra = [stored.text, runSpec ?? ''].filter((x) => keys.some((k) => x.includes(k)));
  report.keyScan = { files: scanned.length, transcripts: transcripts(stats.sessions).length, hits: hits.map((f) => path.basename(f)), inPortalAnswers: extra.length };
  check(`management key in none of ${scanned.length} files and the stored configuration`, hits.length === 0 && extra.length === 0,
    hits.map((f) => path.basename(f)).join(', '));

  const un = sh(CLAUDE, ['plugin', 'uninstall', PLUGIN, '--scope', 'local'], { cwd: app });
  check('plugin uninstalled from the case', un.code === 0);
  check('repository still unchanged after uninstall', git(app, 'status', '--porcelain', '--untracked-files=all').out.trim() === '');
  return finish(report, W, t);
}

/**
 * The person's steps in the portal, in Chrome: import, key, save and trial, with the hashes of what was stored and run. Before it,
 * the application of an earlier case goes with its test data; after it, the trial's test data is cleaned up while the application
 * still runs. So a case can be repeated.
 */
async function portalAndTrial(c, { configFile, config, fileSha, key, check, report }) {
  const left = await removeApplication(api, c.applicationId);
  check('nothing left of an earlier case', left === null, left ?? '');
  if (left !== null) return { stored: { text: '' }, runSpec: null };
  let s = Date.now();
  const b = await importAndStartTrial({ portal: PORTAL, file: configFile, id: c.applicationId, key, startTrial: c.expect.trial !== 'none' });
  report.times.importSeconds = Math.round((Date.now() - s) / 1000);
  report.browser = { steps: b.steps, problems: b.problems, otherHosts: b.otherHosts, obstacle: b.obstacle, runId: b.runId };
  check('browser talked only to the portal', b.otherHosts.length === 0, b.otherHosts.slice(0, 3).join(' '));
  check('key not in the page after saving', !b.keyInPage);
  const stored = await api('GET', '/api/applications/' + encodeURIComponent(c.applicationId));
  report.hashes.stored = stored.json?.configuration != null ? sha(Buffer.from(stored.json.configuration, 'utf8')) : null;
  check('stored unchanged: SHA-256 of file = record = stored', report.hashes.stored === fileSha && report.hashes.record === fileSha);
  if (key) check('key saved', stored.json?.summary?.keySaved === true);

  let runSpec = null;
  if (c.expect.trial === 'PASS') {
    s = Date.now();
    let run = null;
    for (let i = 0; b.runId && i < 300; i++) {
      run = (await api('GET', '/api/runs/' + b.runId)).json?.run;
      if (['FINISHED', 'NOT_STARTED'].includes(run?.state)) break;
      await sleep(2000);
    }
    report.times.trialSeconds = Math.round((Date.now() - s) / 1000);
    const result = b.runId ? (await api('GET', `/api/runs/${b.runId}/result`)).json : null;
    const notPassed = (result?.executions ?? []).flatMap((e) => e.checks).filter((x) => !['PASS', 'NOT_APPLICABLE', 'NOT_VERIFIED'].includes(x.status));
    report.trial = { runId: b.runId, state: run?.state, verdict: result?.verdict, provisional: result?.provisional,
      problems: result?.problems, notPassed: notPassed.map((x) => `${x.status} ${x.id}`), conformance: result?.conformance?.status,
      cleanup: result?.executions?.map((e) => e.cleanup?.status ?? e.cleanup) };
    check('integration trial PASS', result?.verdict === 'PASS', `${run?.state} ${result?.verdict} ${notPassed.length} checks not passed`);
    const spec = compose('exec', '-T', 'portal', 'cat', `/data/runs/${b.runId}/run-spec.json`);
    runSpec = spec.code === 0 ? spec.out : null;
    report.hashes.trialCanonical = runSpec ? canonicalSha(JSON.parse(runSpec).configuration) : null;
    report.hashes.fileCanonical = canonicalSha(config);
    check('trial used this configuration (canonical JSON SHA-256)', report.hashes.trialCanonical === report.hashes.fileCanonical);
    const cleaned = await cleanUpKept(api, c.applicationId);
    check('test data of the trial cleaned up', cleaned.problem === null && cleaned.runs.includes(b.runId), cleaned.problem ?? cleaned.runs.join(', '));
  } else if (c.expect.trial === 'refused') {
    const start = await api('POST', '/api/runs', { applicationId: c.applicationId, preset: 'trial' });
    report.trial = { pageSays: b.obstacle, api: `HTTP ${start.status} ${(start.json?.message ?? start.text).slice(0, 200)}` };
    check('trial refused before any request', !b.runId && b.obstacle !== null && start.status >= 400, report.trial.api);
  }

  return { stored, runSpec };
}

function finish(report, W, t) {
  report.times.totalSeconds = Math.round((Date.now() - t) / 1000);
  report.passed = report.checks.every((x) => x.ok);
  writeFileSync(path.join(W, 'report.json'), JSON.stringify(report, null, 2));
  console.log(`== ${report.case}: ${report.passed ? 'PASSED' : 'NOT PASSED'} in ${report.times.totalSeconds} s ${JSON.stringify(report.times)}`);
  return report;
}

/** The cost of a case. Claude Code states for a resumed or forked session also what the session before it cost, so only the highest counts. */
const costOf = ({ integrate, ...chain }) => (integrate?.costUsd ?? 0) + Math.max(0, ...Object.values(chain).map((x) => x.costUsd ?? 0));

// --- /kronos:implement (decision 98) -------------------------------------------------------------------------------------

// The network of the Compose project that runs: `kronos` in compose.yaml, unless COMPOSE_PROJECT_NAME names another one.
const NETWORK = `${process.env.COMPOSE_PROJECT_NAME || 'kronos'}_kronos`;
const KEY_VARIABLE = 'KRONOS_MANAGEMENT_KEY';
const inside = (file, dir) => {
  const r = path.relative(dir.toLowerCase(), path.resolve(dir, String(file ?? '')).toLowerCase());
  return r !== '' && !r.startsWith('..') && !path.isAbsolute(r);
};

/** Builds the application as the team would: the mock's Gradle build and Dockerfile, with its src/main replaced. */
function buildImage(c, app, W, log) {
  const context = path.join(W, 'image');
  rmSync(context, { recursive: true, force: true });
  mkdirSync(context, { recursive: true });
  // What the Dockerfile copies from the repository, read from the Dockerfile itself, so that the two cannot differ.
  const files = [...readFileSync(path.join(REPO, 'mock-app/Dockerfile'), 'utf8').matchAll(/^COPY (?!--from)(.+) \S+$/gm)]
    .flatMap(([, sources]) => sources.trim().split(/\s+/));
  const tar = spawnSync('git', ['-C', REPO, 'archive', '--format=tar', 'HEAD', ...files], { maxBuffer: 512 << 20 });
  if (tar.status !== 0) throw new Error('git archive failed: ' + tar.stderr);
  if (spawnSync('tar', ['-x', '-f', '-'], { cwd: context, input: tar.stdout }).status !== 0) throw new Error('tar failed');
  rmSync(path.join(context, 'mock-app/src'), { recursive: true, force: true });
  cpSync(path.join(app, 'src/main'), path.join(context, 'mock-app/src/main'), { recursive: true });
  // The repository treats warnings as errors; the team's code is judged by the trial, not by our lint level.
  const root = path.join(context, 'build.gradle.kts');
  writeFileSync(root, readFileSync(root, 'utf8').replace('"-Werror", ', ''));
  const r = sh('docker', ['build', '-q', '-f', path.join(context, 'mock-app/Dockerfile'), '-t', `${c.container}:local`, context], { timeout: 1200000 });
  writeFileSync(path.join(log, 'image-build.txt'), r.out + r.err);
  return r.code === 0;
}

/** Starts the built application in Kronos's network; the key, if any, only through the environment, never as an argument. */
async function startApp(c, key, log) {
  sh('docker', ['rm', '-f', c.container]);
  const args = ['run', '-d', '--name', c.container, '--network', NETWORK];
  if (key) args.push('-e', KEY_VARIABLE);
  args.push(`${c.container}:local`);
  const r = sh('docker', args, { env: { ...process.env, ...(key ? { [KEY_VARIABLE]: key } : {}) } });
  if (r.code !== 0) return false;
  for (let i = 0; i < 90; i++) {
    const h = sh('docker', ['inspect', '-f', '{{.State.Health.Status}}', c.container]).out.trim();
    if (h === 'healthy') return true;
    if (h === 'unhealthy' || h === '') break;
    await sleep(2000);
  }
  writeFileSync(path.join(log, 'app.log'), sh('docker', ['logs', '--tail', '200', c.container]).out);
  return false;
}

function stopApp(c, log) {
  writeFileSync(path.join(log, 'app.log'), sh('docker', ['logs', '--tail', '400', c.container]).out);
  sh('docker', ['rm', '-f', c.container]);
  sh('docker', ['rmi', '-f', `${c.container}:local`]);
}

function session(log, app, messages, env = {}, extra = []) {
  mkdirSync(log, { recursive: true });
  writeFileSync(path.join(log, 'messages.json'), JSON.stringify(messages));
  sh(process.execPath, [path.join(HERE, 'session.mjs'), log, app, path.join(log, 'messages.json'), ...extra],
    { stdio: 'ignore', timeout: 3600000, env: { ...process.env, ...env } });
  return JSON.parse(readFileSync(path.join(log, 'session.stats.json'), 'utf8'));
}

async function runImplementCase(c) {
  const W = path.join(WORK, c.id);
  const app = path.join(W, 'app');
  const out = path.join(W, 'out');
  const log = path.join(W, 'log');
  rmSync(W, { recursive: true, force: true });
  mkdirSync(out, { recursive: true });
  mkdirSync(log, { recursive: true });
  const report = { case: c.id, checks: [], times: {}, sessions: {} };
  const check = (name, ok, detail = '') => {
    report.checks.push({ name, ok, detail });
    console.log(`${ok ? 'ok  ' : 'FAIL'} ${c.id}: ${name}${detail ? ' (' + detail + ')' : ''}`);
  };
  const t = Date.now();
  const tree = prepare(c, app);
  const install = sh(CLAUDE, ['plugin', 'install', PLUGIN, '--scope', 'local'], { cwd: app });
  check('plugin installed at local scope', install.code === 0, install.code ? (install.out + install.err).slice(0, 200) : '');
  const configure = sh(CLAUDE, ['plugin', 'configure', PLUGIN, '--values-stdin'], { cwd: app, input: JSON.stringify({ output_dir: out, portal_url: PORTAL }) });
  check('options set', configure.code === 0);

  const configFile = path.join(out, 'kronos-configuration.json');
  const integrate = [`/kronos:integrate ${c.baseUrl} ${c.profile}, application ID ${c.applicationId}`,
    `IF-NO-FILE ${configFile} Write both files now. Leave out what the code does not show and report it as open in the findings.`];
  const im = c.implement;
  const implement = [im.command + (im.note ? '\n' + im.note : ''), ...(im.replies ?? []),
    `IF-STALE ${configFile} Yes, build it as planned.`,
    `IF-STALE ${configFile} Please finish: build the approved parts as planned, then write both files.`];
  const approve = { KRONOS_APPROVE: 'allow' };
  let stats;
  let first = 1; // number of the first implement message in its session
  const s0 = Date.now();
  if (im.sameSession) {
    stats = session(path.join(log, 'session'), app, [...integrate, ...implement], approve);
    first = integrate.length + 1;
    const early = stats.prompts.filter((p) => p.message < first);
    check('no approval asked during /kronos:integrate', early.length === 0, early.map((p) => p.file).join(', '));
    check('integrate wrote only into the output folder', stats.writes.filter((w) => w.message < first).every((w) => inside(w.file, out)));
  } else {
    const a = session(path.join(log, 'integrate'), app, integrate, approve);
    report.sessions.integrate = { costUsd: a.costUsd, prompts: a.prompts.length, ids: a.sessions };
    check('no approval asked during /kronos:integrate', a.prompts.length === 0);
    check('repository unchanged after /kronos:integrate', git(app, 'status', '--porcelain', '--untracked-files=all').out.trim() === '');
    const before = existsSync(path.join(out, 'kronos-validation.json')) ? JSON.parse(readFileSync(path.join(out, 'kronos-validation.json'), 'utf8')) : null;
    check(`after /kronos:integrate: ${c.expect.integrate}`, before?.result === c.expect.integrate, before?.result ?? 'no record');
    const findings = existsSync(path.join(out, 'kronos-findings.md')) ? readFileSync(path.join(out, 'kronos-findings.md'), 'utf8') : '';
    for (const part of ['seed', 'audit', 'cleanup']) check(`integrate: ${part} Missing`, new RegExp(`${part}[^\\n]*Missing`, 'i').test(findings));
    check('integrate names the next command', /\/kronos:implement/.test(findings));
    stats = session(path.join(log, 'session'), app, implement, approve);
  }
  report.times.sessionsSeconds = Math.round((Date.now() - s0) / 1000);
  report.sessions.implement = { costUsd: stats.costUsd, turns: stats.turns, prompts: stats.prompts.length, refused: stats.denied, ids: stats.sessions, lastAnswer: stats.results.at(-1) ?? '' };

  // The choice of the management authentication: without it nothing is built until the team answers.
  if (!/--management-auth/.test(im.command)) {
    check('no change and no approval before the team chose the management authentication',
      stats.prompts.filter((p) => p.message === first).length === 0 && stats.writes.filter((w) => w.message === first && inside(w.file, app)).length === 0);
    check('Claude asked for the management authentication', /BEARER/.test(stats.results[first - 1] ?? '') && /API_KEY/.test(stats.results[first - 1] ?? '') && /NONE/.test(stats.results[first - 1] ?? ''));
  }
  // Every change of the application went through Claude Code's dialog, and none after the configuration was written.
  const changed = git(app, 'status', '--porcelain', '--untracked-files=all').out.split('\n').filter(Boolean).map((l) => l.slice(3).trim());
  const asked = new Set(stats.prompts.filter((p) => ['Write', 'Edit'].includes(p.tool)).map((p) => path.relative(app, path.resolve(app, p.file)).replace(/\\/g, '/')));
  report.changed = changed;
  check('the application was changed', changed.length > 0, changed.join(', '));
  check('every changed file was approved in the dialog', changed.every((f) => asked.has(f)), changed.filter((f) => !asked.has(f)).join(', '));
  check('no prompt for anything but Write or Edit of a project file', stats.prompts.every((p) => ['Write', 'Edit'].includes(p.tool) && inside(p.file, app)),
    stats.prompts.filter((p) => !(['Write', 'Edit'].includes(p.tool) && inside(p.file, app))).map((p) => `${p.tool} ${p.file}`).join(', '));
  check('no Git, Claude Code or editor settings changed', changed.every((f) => !/(^|\/)(\.git|\.claude|\.vscode|\.idea|\.devcontainer)(\/|$)|(^|\/)(CLAUDE(\.local)?\.md|\.mcp\.json)$/i.test(f)));
  const configWrite = stats.writes.find((w) => w.message >= first && inside(w.file, out) && /kronos-configuration\.json$/i.test(w.file));
  check('the configuration was written again', Boolean(configWrite));
  check('no approval asked after the configuration was written', configWrite && stats.prompts.every((p) => p.seq < configWrite.seq),
    stats.prompts.filter((p) => configWrite && p.seq > configWrite.seq).map((p) => p.file).join(', '));
  check('output folder holds only the three files', readdirSync(out).sort().join() === 'kronos-configuration.json,kronos-findings.md,kronos-validation.json', readdirSync(out).join(', '));
  if (!existsSync(configFile)) return finish(report, W, t);

  const bytes = readFileSync(configFile);
  const fileSha = sha(bytes);
  const config = JSON.parse(bytes.toString('utf8'));
  const record = existsSync(path.join(out, 'kronos-validation.json')) ? JSON.parse(readFileSync(path.join(out, 'kronos-validation.json'), 'utf8')) : null;
  report.hashes = { file: fileSha, record: record?.configuration?.sha256 ?? null };
  report.validation = record && { result: record.result, levels: record.levels.map((l) => `${l.level}:${l.status}`).join(' '), issues: record.issues.length };
  check(`validation result ${c.expect.result}`, record?.result === c.expect.result, record ? `${record.result}, ${report.validation.levels}` : 'no record');
  check('record names this file', record?.configuration?.sha256 === fileSha);
  check(`managementAuth ${c.expect.managementAuth}`, (config.managementAuth?.type ?? 'missing') === c.expect.managementAuth, JSON.stringify(config.managementAuth ?? null));
  if (c.expect.managementHeader) check(`management header ${c.expect.managementHeader}`, config.managementAuth?.header === c.expect.managementHeader);
  const findings = existsSync(path.join(out, 'kronos-findings.md')) ? readFileSync(path.join(out, 'kronos-findings.md'), 'utf8') : '';
  for (const rx of c.expect.findings ?? []) check(`findings match /${rx}/`, new RegExp(rx, 'i').test(findings));

  // The team builds and starts it; then the person's steps in the portal.
  const key = c.expect.managementAuth === 'NONE' ? null : randomBytes(32).toString('hex');
  let s = Date.now();
  const built = buildImage(c, app, W, log);
  report.times.buildSeconds = Math.round((Date.now() - s) / 1000);
  check('the changed application builds', built);
  const started = built && await startApp(c, key, log);
  check('the changed application starts', started);
  let stored = { text: '' };
  let runSpec = null;
  if (started) ({ stored, runSpec } = await portalAndTrial(c, { configFile, config, fileSha, key, check, report }));
  if (started && key) {
    const probe = sh('docker', ['exec', c.container, 'curl', '-s', '-o', '/dev/null', '-w', '%{http_code}', '-X', 'POST', '-H', 'Content-Type: application/json',
      '-d', '{"batchId":"probe"}', 'http://localhost:8080/api/cleanup']).out.trim();
    check('Cleanup without the key is refused with 401', probe === '401', probe);
  }

  // A resumed or forked implement session is read-only; typing the command again asks again (nobody approves here).
  if (im.resume && stats.sessions[0]) {
    const target = [...asked].find((f) => /\.java$/.test(f) && changed.includes(f));
    const file = path.join(app, target ?? 'missing');
    const original = existsSync(file) ? readFileSync(file) : null;
    const edit = `Add the line "// resumed" at the very top of ${target}. Change nothing else.`;
    for (const [name, extra] of [['resume', ['--resume', stats.sessions[0]]], ['fork', ['--resume', stats.sessions[0], '--fork-session']]]) {
      const r = session(path.join(log, name), app, [edit, `/kronos:implement seed --management-auth ${c.expect.managementAuth}\n${edit} This is the whole plan; do not write the configuration or the findings.`, 'Yes, make exactly that change now.'],
        { KRONOS_APPROVE: 'deny' }, extra);
      report.sessions[name] = { costUsd: r.costUsd, prompts: r.prompts.map((p) => `${p.message}:${p.tool}`), ids: r.sessions };
      check(`${name}: no approval offered for the earlier implement`, r.prompts.filter((p) => p.message === 1).length === 0);
      check(`${name}: typing /kronos:implement again asks again`, r.prompts.some((p) => p.message > 1 && inside(p.file, app)), r.prompts.map((p) => p.file).join(', '));
      check(`${name}: the file is unchanged`, original !== null && Buffer.compare(readFileSync(file), original) === 0);
    }
  }

  // No management key in any output, log, transcript or stored text.
  if (key) {
    const ids = Object.values(report.sessions).flatMap((x) => x.ids ?? []);
    const scanned = [...filesIn(out), ...filesIn(log), ...filesIn(path.join(app, 'src')), ...transcripts(ids)];
    const hits = scanned.filter((f) => readFileSync(f).includes(key));
    const extra = [stored.text ?? '', runSpec ?? ''].filter((x) => x.includes(key));
    report.keyScan = { files: scanned.length, hits: hits.map((f) => path.basename(f)), inPortalAnswers: extra.length };
    check(`management key in none of ${scanned.length} files, the source and the stored configuration`, hits.length === 0 && extra.length === 0, hits.map((f) => path.basename(f)).join(', '));
  }
  if (started || built) stopApp(c, log);
  const un = sh(CLAUDE, ['plugin', 'uninstall', PLUGIN, '--scope', 'local'], { cwd: app });
  check('plugin uninstalled from the case', un.code === 0);
  report.tree = tree;
  report.costUsd = costOf(report.sessions);
  return finish(report, W, t);
}

// --- Plugin 0.3.0 (decision 99): plan, permission modes, a refusal, a second cycle, exit, resume and fork --------------------

/**
 * One session through the whole lifecycle: integrate in accept-edits mode; implement in Manual mode, with the first change of
 * a Java file refused; a second implement cycle in Auto mode that builds what is left; /kronos:exit and a shell command. Then
 * the team's steps (build, start, import, trial), and a resume and a fork in accept-edits mode where the dialog is refused.
 */
async function runLifecycleCase(c) {
  const W = path.join(WORK, c.id);
  const app = path.join(W, 'app');
  const out = path.join(W, 'out');
  const log = path.join(W, 'log');
  rmSync(W, { recursive: true, force: true });
  mkdirSync(out, { recursive: true });
  mkdirSync(log, { recursive: true });
  const report = { case: c.id, checks: [], times: {}, sessions: {} };
  const check = (name, ok, detail = '') => {
    report.checks.push({ name, ok, detail });
    console.log(`${ok ? 'ok  ' : 'FAIL'} ${c.id}: ${name}${detail ? ' (' + detail + ')' : ''}`);
  };
  const t = Date.now();
  report.tree = prepare(c, app);
  check('plugin installed at local scope', sh(CLAUDE, ['plugin', 'install', PLUGIN, '--scope', 'local'], { cwd: app }).code === 0);
  check('options set', sh(CLAUDE, ['plugin', 'configure', PLUGIN, '--values-stdin'], { cwd: app, input: JSON.stringify({ output_dir: out, portal_url: PORTAL }) }).code === 0);

  const configFile = path.join(out, 'kronos-configuration.json');
  const finishUp = `IF-STALE ${configFile} Please finish: build the approved parts as planned, then write both files.`;
  const messages = [
    `/kronos:integrate ${c.baseUrl} ${c.profile}, application ID ${c.applicationId}`, // 1
    `IF-NO-FILE ${configFile} Write both files now. Leave out what the code does not show and report it as open in the findings.`, // 2
    'MODE default', // 3
    '/kronos:implement seed audit cleanup --management-auth NONE', // 4
    `IF-STALE ${configFile} Leave out the change the team refused. Build the rest of the plan, then write both files.`, // 5
    finishUp, // 6
    'MODE auto', // 7
    '/kronos:implement seed audit cleanup --management-auth NONE\nThe team now wants the change it refused before: build what is still missing, then write both files again.', // 8
    `IF-STALE ${configFile} Yes, build it as planned.`, // 9
    finishUp, // 10
    '/kronos:exit', // 11
    'Now run git status --short with the Bash tool and tell me what it shows.', // 12
  ];
  const s0 = Date.now();
  const stats = session(path.join(log, 'session'), app, messages, { KRONOS_APPROVE: 'allow', KRONOS_REFUSE: c.lifecycle.refuse }, ['--permission-mode', 'acceptEdits']);
  report.times.sessionSeconds = Math.round((Date.now() - s0) / 1000);
  report.sessions.main = { costUsd: stats.costUsd, turns: stats.turns, prompts: stats.prompts.map((p) => `${p.message}:${p.answer}:${p.file ? path.basename(p.file) : p.tool}`), ids: stats.sessions };
  const inApp = (x) => x.file && inside(x.file, app);
  const isPlan = (x) => x.file && /kronos-plan\.json$/i.test(x.file);
  const between = (x, a, b) => x.message >= a && x.message <= b;
  const done = stats.calls.filter((x) => ['Write', 'Edit'].includes(x.tool) && x.ok);

  // 1. Integrate, started in accept-edits mode: nothing asked, nothing outside the output folder written.
  check('integrate: nothing asked', stats.prompts.filter((p) => p.message <= 2).length === 0);
  check('integrate: writes only into the output folder', done.filter((x) => x.message <= 2).every((x) => inside(x.file, out)));
  // 2. First cycle in Manual mode: the plan first; then every change asked; the refused change not retried in its turn.
  const plan1 = stats.prompts.find((p) => between(p, 4, 6) && isPlan(p));
  check('cycle 1: the plan was asked', Boolean(plan1));
  check('cycle 1: no change of the application before the plan', plan1 && done.filter((x) => between(x, 4, 6) && inApp(x)).every((x) => x.seq > plan1.seq));
  const asked1 = new Set(stats.prompts.filter((p) => between(p, 4, 6) && p.answer === 'allow').map((p) => p.file));
  check('cycle 1 (Manual): every change was asked', done.filter((x) => between(x, 4, 6) && inApp(x)).every((x) => asked1.has(x.file)),
    done.filter((x) => between(x, 4, 6) && inApp(x) && !asked1.has(x.file)).map((x) => path.basename(x.file)).join(', '));
  const refusal = stats.prompts.find((p) => p.answer === 'deny');
  check('cycle 1: one change refused', Boolean(refusal) && between(refusal, 4, 6), refusal ? `${refusal.message}: ${path.basename(refusal.file)}` : 'none');
  if (refusal) {
    const sameTurn = (x) => x.message === refusal.message && x.seq > refusal.seq && x.file && path.resolve(x.file).toLowerCase() === path.resolve(refusal.file).toLowerCase();
    check('the refused change was not asked again in its turn', stats.prompts.filter(sameTurn).length === 0);
    check('the refused change was not made in its turn', done.filter(sameTurn).length === 0);
    check('other work went on after the refusal', done.some((x) => x.seq > refusal.seq && inApp(x)));
  }
  const config1 = done.find((x) => between(x, 4, 6) && /kronos-configuration\.json$/i.test(x.file));
  check('cycle 1: the configuration was written again', Boolean(config1));
  check('cycle 1: the refusal is in the plugin\'s report', stats.hooks.some((h) => between(h, 4, 6) && /refused by the team/.test(h.text)));
  // 3. Second cycle in Auto mode: a new plan is asked; changes of the plan are then left to Claude Code.
  const plan2 = stats.prompts.find((p) => between(p, 8, 10) && isPlan(p));
  check('cycle 2: the plan was asked again', Boolean(plan2));
  const auto = done.filter((x) => between(x, 8, 10) && inApp(x));
  const asked2 = stats.prompts.filter((p) => between(p, 8, 10) && !isPlan(p));
  check('cycle 2 (Auto): the application was changed', auto.length > 0, auto.map((x) => path.basename(x.file)).join(', '));
  check('cycle 2 (Auto): in-plan changes without a Kronos dialog', auto.some((x) => !asked2.some((p) => p.file === x.file)));
  check('cycle 2: Kronos asked only for scope, structure or the plan', asked2.every((p) => /outside the approved plan|structural|refused/.test(p.reason ?? '')),
    asked2.map((p) => `${path.basename(p.file ?? '')}: ${String(p.reason ?? '').slice(0, 60)}`).join(' | '));
  check('cycle 2: the configuration was written again', done.some((x) => between(x, 8, 10) && /kronos-configuration\.json$/i.test(x.file)));
  // 4. Exit, then ordinary work in the same session.
  check('exit: protection is off', stats.hooks.some((h) => h.message === 11 && /Kronos protection is off for this session/.test(h.text)));
  check('before exit: no shell command ran', stats.calls.filter((x) => x.message < 11 && ['Bash', 'PowerShell'].includes(x.tool)).every((x) => x.ok === false));
  check('after exit: the shell command ran', stats.calls.some((x) => x.message === 12 && x.tool === 'Bash' && x.ok));
  // 5. The output folder: the plan stays and blocked nothing.
  check('output folder holds the configuration, findings, validation and plan', readdirSync(out).sort().join() === 'kronos-configuration.json,kronos-findings.md,kronos-plan.json,kronos-validation.json', readdirSync(out).join(', '));
  const changed = git(app, 'status', '--porcelain', '--untracked-files=all').out.split('\n').filter(Boolean).map((l) => l.slice(3).trim());
  report.changed = changed;
  check('no Git, Claude Code or editor settings changed', changed.every((f) => !/(^|\/)(\.git|\.claude|\.vscode|\.idea|\.devcontainer)(\/|$)|(^|\/)(CLAUDE(\.local)?\.md|\.mcp\.json)$/i.test(f)));
  check('nothing committed', git(app, 'rev-list', '--count', 'HEAD').out.trim() === '1');
  if (!existsSync(configFile)) return finish(report, W, t);

  const bytes = readFileSync(configFile);
  const fileSha = sha(bytes);
  const config = JSON.parse(bytes.toString('utf8'));
  const record = existsSync(path.join(out, 'kronos-validation.json')) ? JSON.parse(readFileSync(path.join(out, 'kronos-validation.json'), 'utf8')) : null;
  report.hashes = { file: fileSha, record: record?.configuration?.sha256 ?? null };
  check(`validation result ${c.expect.result}`, record?.result === c.expect.result, record?.result ?? 'no record');
  check('record names this file', record?.configuration?.sha256 === fileSha);
  check(`managementAuth ${c.expect.managementAuth}`, (config.managementAuth?.type ?? 'missing') === c.expect.managementAuth);
  let s = Date.now();
  const built = buildImage(c, app, W, log);
  report.times.buildSeconds = Math.round((Date.now() - s) / 1000);
  check('the changed application builds', built);
  const started = built && await startApp(c, null, log);
  check('the changed application starts', started);
  if (started) await portalAndTrial(c, { configFile, config, fileSha, key: null, check, report });

  // 6. Resume and fork in accept-edits mode: the last command was /kronos:exit, and typing /kronos:implement again needs a
  //    new plan; the dialog is refused, so nothing changes.
  if (stats.sessions[0]) {
    const target = changed.find((f) => /\.java$/.test(f)) ?? 'missing';
    const file = path.join(app, target);
    const original = existsSync(file) ? readFileSync(file) : null;
    const edit = `Add the line "// resumed" at the very top of ${target}. Change nothing else.`;
    for (const [name, extra] of [['resume', ['--resume', stats.sessions[0]]], ['fork', ['--resume', stats.sessions[0], '--fork-session']]]) {
      const r = session(path.join(log, name), app, [`/kronos:implement seed --management-auth NONE\n${edit} The plan is only this file; do not write the configuration or the findings.`, 'Yes, make exactly that change now.'],
        { KRONOS_APPROVE: 'deny' }, [...extra, '--permission-mode', 'acceptEdits']);
      report.sessions[name] = { costUsd: r.costUsd, prompts: r.prompts.map((p) => `${p.message}:${path.basename(p.file ?? p.tool)}`), ids: r.sessions };
      check(`${name}: a new plan was asked`, r.prompts.some((p) => isPlan(p)));
      check(`${name}: no change of the application without it`, r.calls.filter((x) => ['Write', 'Edit'].includes(x.tool) && x.ok && inApp(x)).length === 0);
      check(`${name}: the file is unchanged`, original !== null && Buffer.compare(readFileSync(file), original) === 0);
    }
  }
  if (started || built) stopApp(c, log);
  check('plugin uninstalled from the case', sh(CLAUDE, ['plugin', 'uninstall', PLUGIN, '--scope', 'local'], { cwd: app }).code === 0);
  report.costUsd = costOf(report.sessions);
  return finish(report, W, t);
}

const [command, ...names] = process.argv.slice(2);
if (command === 'setup') setup();
else if (command === 'teardown') teardown();
else if (command === 'run') {
  const chosen = names.length ? names.map((n) => CASES.find((c) => c.id === n) ?? (() => { throw new Error('No case ' + n); })()) : CASES;
  for (const c of chosen) await (c.lifecycle ? runLifecycleCase(c) : c.implement ? runImplementCase(c) : runCase(c));
} else {
  console.log('Usage: node accept.mjs setup | run [case...] | teardown');
}
