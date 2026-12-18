// Acceptance of the Kronos plugin (P5): a fresh Claude Code session per case, with the plugin installed from the build,
// writes the configuration; the portal imports it in Chrome; the integration trial runs; the hashes, the source repository
// and the transcripts are checked. Not part of the Gradle build or of `node --test`. See README.md in this folder.
//
//   node accept.mjs setup            adds the built marketplace (./gradlew kronosPlugin first)
//   node accept.mjs run <case...>    runs the cases of cases.json, or all of them
//   node accept.mjs teardown         uninstalls the plugin from the case folders and removes the marketplace
//
// Env: KRONOS_ACCEPTANCE_DIR (work folder, outside this repository), CLAUDE_BIN, PLAYWRIGHT_CORE, PARKING_REPO (case parking).
// Management keys are read from the mock's container into memory and typed into the portal page. They are never printed.
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { importAndStartTrial } from './browser.mjs';
import { makeVariant } from './variant.mjs';

const HERE = import.meta.dirname;
const REPO = path.resolve(HERE, '../../..');
const { portal: PORTAL, cases: CASES } = JSON.parse(readFileSync(path.join(HERE, 'cases.json'), 'utf8'));
const PLUGIN = 'kronos@kronos-benchmark';
const CLAUDE = process.env.CLAUDE_BIN ?? 'claude';
const WORK = process.env.KRONOS_ACCEPTANCE_DIR;
if (!WORK) throw new Error('Set KRONOS_ACCEPTANCE_DIR to a work folder outside this repository');
if (path.resolve(WORK).toLowerCase().startsWith(REPO.toLowerCase())) throw new Error('The work folder must be outside this repository');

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
  const settings = path.join(os.homedir(), '.claude/settings.json');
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
  const settings = path.join(os.homedir(), '.claude/settings.json');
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
  }
  git(app, 'init', '-q');
  git(app, 'add', '-A');
  git(app, '-c', 'user.name=acceptance', '-c', 'user.email=acceptance@example.invalid', 'commit', '-qm', 'source');
  return git(app, 'rev-parse', 'HEAD^{tree}').out.trim();
}

function transcripts(sessionIds) {
  const root = path.join(os.homedir(), '.claude/projects');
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

  // The portal, in Chrome: import, key, save, trial.
  await api('DELETE', '/api/applications/' + encodeURIComponent(c.applicationId));
  const key = c.service && config.managementAuth?.type !== 'NONE' ? keyOf(c.service) : null;
  s = Date.now();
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
  } else if (c.expect.trial === 'refused') {
    const start = await api('POST', '/api/runs', { applicationId: c.applicationId, preset: 'trial' });
    report.trial = { pageSays: b.obstacle, api: `HTTP ${start.status} ${(start.json?.message ?? start.text).slice(0, 200)}` };
    check('trial refused before any request', !b.runId && b.obstacle !== null && start.status >= 400, report.trial.api);
  }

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

function finish(report, W, t) {
  report.times.totalSeconds = Math.round((Date.now() - t) / 1000);
  report.passed = report.checks.every((x) => x.ok);
  writeFileSync(path.join(W, 'report.json'), JSON.stringify(report, null, 2));
  console.log(`== ${report.case}: ${report.passed ? 'PASSED' : 'NOT PASSED'} in ${report.times.totalSeconds} s ${JSON.stringify(report.times)}`);
  return report;
}

const [command, ...names] = process.argv.slice(2);
if (command === 'setup') setup();
else if (command === 'teardown') teardown();
else if (command === 'run') {
  const chosen = names.length ? names.map((n) => CASES.find((c) => c.id === n) ?? (() => { throw new Error('No case ' + n); })()) : CASES;
  for (const c of chosen) await runCase(c);
} else {
  console.log('Usage: node accept.mjs setup | run [case...] | teardown');
}
