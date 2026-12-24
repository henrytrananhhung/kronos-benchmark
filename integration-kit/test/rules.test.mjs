// Rules of the Kronos guard. Run: node --test integration-kit/test/
import assert from 'node:assert/strict';
import { linkSync, mkdirSync, mkdtempSync, readFileSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { before, test } from 'node:test';
import { checkOutputDir, checkProjectWrite, checkWrite, decide, parsePlan, secretLines, secretName, structural } from '../hooks/rules.mjs';

const win = process.platform === 'win32';
let base, proj, out, src, plugin, ctx;
before(() => {
  base = realpathSync.native(mkdtempSync(path.join(os.tmpdir(), 'kronos-rules-'))); // macOS: the temporary folder lies behind /var -> /private/var
  proj = path.join(base, 'app');
  out = path.join(base, 'kronos-out');
  src = path.join(proj, 'src');
  plugin = path.join(base, 'plugin');
  for (const d of [proj, out, src, plugin, path.join(base, 'claude'), path.join(base, 'data')]) mkdirSync(d, { recursive: true });
  writeFileSync(path.join(src, 'Main.java'), 'class Main { String password = request.getPassword(); }\n');
  writeFileSync(path.join(proj, 'application.yml'), 'server:\n  port: 8080\nspring:\n  datasource:\n    username: app\n    password: hunter2-real\n');
  writeFileSync(path.join(proj, '.env'), 'X=1\n');
  writeFileSync(path.join(plugin, 'README.md'), 'Authorization: Bearer example-token-1\n');
  ctx = { pluginRoot: plugin, dataDir: path.join(base, 'data'), claudeDir: path.join(base, 'claude') };
});

const ok = (r) => assert.equal(r, null);
const no = (r, re) => {
  assert.notEqual(r, null);
  if (re) assert.match(r, re);
};
const state = (workflow = 'integrate', outputDir = out) => ({ version: 1, workflow, sessionId: 's1', projectDir: proj, outputDir });
const call = (tool_name, tool_input, workflow, outputDir) => decide({ tool_name, tool_input, cwd: proj }, state(workflow, outputDir), ctx);

test('the two output files are allowed, also with backslashes and another letter case of the drive', () => {
  ok(checkWrite(path.join(out, 'kronos-configuration.json'), out, proj, ctx));
  ok(checkWrite(path.join(out, 'kronos-findings.md'), out, proj, ctx));
  if (win) {
    ok(checkWrite(path.join(out, 'kronos-findings.md').replace(/^([A-Z])/, (c) => c.toLowerCase()), out, proj, ctx));
    ok(checkWrite(path.join(out, 'kronos-findings.md').replaceAll('\\', '/'), out, proj, ctx));
  }
});

test('traversal, other names, short names, streams and the evidence file are refused', () => {
  const o = out;
  const cases = [`${o}/../app/src/Main.java`, `${o}/../kronos-configuration.json`, `${o}/sub/kronos-findings.md`, `${o}/kronos-validation.json`,
    `${o}/KRONOS~1.JSO`, `${o}/kronos-findings.md.`, path.join(src, 'kronos-configuration.json'), 'kronos-configuration.json'];
  if (win) cases.push(`${o}/kronos-findings.md:ads`, `${o}\\..\\app\\src\\Main.java`, '\\\\server\\share\\kronos-findings.md', '\\\\?\\C:\\x\\kronos-findings.md');
  for (const p of cases) no(checkWrite(p, out, proj, ctx), undefined);
});

test('a backslash is part of a name on Linux and macOS, so such a path is refused there as another file', { skip: win }, () => {
  no(checkWrite(`${out}\\kronos-findings.md`, out, proj, ctx));
});

test('an output folder that is the project, contains it, is missing, holds other files or lies in Claude Code\'s folders is refused', () => {
  no(checkOutputDir(proj, proj, ctx), /project/);
  no(checkOutputDir(base, proj, ctx), /project|only Kronos files/);
  no(checkOutputDir(src, proj, ctx), /only Kronos files/);
  no(checkOutputDir('', proj, ctx), /no output folder/);
  no(checkOutputDir(path.join(base, 'missing'), proj, ctx), /does not exist/);
  no(checkOutputDir(path.join(base, 'claude'), proj, ctx), /Claude Code/);
  no(checkOutputDir(plugin, proj, ctx), /plugin|only Kronos files/);
});

test('a junction as output folder, or one higher in its path, is refused', () => {
  const j = path.join(base, 'junction-out');
  symlinkSync(src, j, 'junction');
  no(checkOutputDir(j, proj, ctx), /link or junction/);
  const parent = path.join(base, 'real-parent');
  mkdirSync(path.join(parent, 'out2'), { recursive: true });
  const via = path.join(base, 'via');
  symlinkSync(parent, via, 'junction');
  no(checkOutputDir(path.join(via, 'out2'), proj, ctx), /resolves to another place/);
});

test('an output folder behind a link higher in its path (macOS /tmp and /var) is refused with the path to configure instead', () => {
  // As on macOS, where /tmp and /var lead to /private/tmp and /private/var, or a Linux home folder behind a link.
  const real = path.join(base, 'private', 'tmp');
  mkdirSync(path.join(real, 'kronos-out'), { recursive: true });
  const tmp = path.join(base, 'tmp');
  symlinkSync(real, tmp, 'junction');
  const configured = path.join(tmp, 'kronos-out');
  const reason = checkOutputDir(configured, proj, ctx);
  no(reason, /resolves to another place/);
  assert.ok(reason.includes(path.join(real, 'kronos-out')), reason);
  ok(checkOutputDir(path.join(real, 'kronos-out'), proj, ctx)); // the path that the message names works
  no(checkWrite(path.join(configured, 'kronos-configuration.json'), configured, proj, ctx), /resolves to another place/); // writes too
});

test('the file managers\' own files are ignored in the output folder: exact names, plain files with one name only', () => {
  const metaOut = path.join(base, 'meta-out');
  mkdirSync(metaOut);
  writeFileSync(path.join(metaOut, 'kronos-configuration.json'), '{}');
  for (const name of ['.DS_Store', 'Thumbs.db', 'desktop.ini', '.directory']) writeFileSync(path.join(metaOut, name), 'x');
  ok(checkOutputDir(metaOut, proj, ctx));
  ok(checkWrite(path.join(metaOut, 'kronos-findings.md'), metaOut, proj, ctx));
  ok(call('Write', { file_path: path.join(metaOut, 'kronos-configuration.json'), content: '{}' }, 'integrate', metaOut) ?? null);
  // They are never written, by any tool.
  for (const name of ['.DS_Store', 'Thumbs.db', 'desktop.ini', '.directory']) {
    no(checkWrite(path.join(metaOut, name), metaOut, proj, ctx), /only kronos-configuration.json and kronos-findings.md/);
    assert.ok(call('Write', { file_path: path.join(metaOut, name), content: 'x' }, 'integrate', metaOut)?.deny, name);
    assert.ok(call('Edit', { file_path: path.join(metaOut, name), old_string: 'x', new_string: 'y' }, 'integrate', metaOut)?.deny, name);
  }
  // Similar names, a folder, a link, a junction or a hard link with such a name: another entry, as before.
  const refused = (make, what) => {
    const dir = path.join(base, `meta-${what}`);
    mkdirSync(dir);
    make(dir);
    no(checkOutputDir(dir, proj, ctx), /only Kronos files/);
  };
  for (const name of ['.DS_Store.bak', '._kronos-configuration.json', 'Thumbs.db.tmp', 'ehthumbs.db', '.DS_Store~']) refused((d) => writeFileSync(path.join(d, name), 'x'), name);
  refused((d) => writeFileSync(path.join(d, win ? 'THUMBS.DB' : '.ds_store'), 'x'), 'other-case');
  refused((d) => mkdirSync(path.join(d, '.DS_Store')), 'folder');
  refused((d) => symlinkSync(src, path.join(d, '.DS_Store'), 'junction'), 'junction');
  refused((d) => linkSync(path.join(src, 'Main.java'), path.join(d, '.DS_Store')), 'hard-link');
  refused((d) => {
    try {
      symlinkSync(path.join(src, 'Main.java'), path.join(d, 'Thumbs.db'), 'file');
    } catch {
      mkdirSync(path.join(d, 'Thumbs.db')); // no file symlinks on this machine: refused as a folder instead
    }
  }, 'file-link');
  // A folder that is the project or a source folder stays refused when it holds such a file as well.
  writeFileSync(path.join(src, '.DS_Store'), 'x');
  no(checkOutputDir(src, proj, ctx), /only Kronos files/);
  rmSync(path.join(src, '.DS_Store'));
});

test('a hard link to a source file is refused', () => {
  const t = path.join(out, 'kronos-configuration.json');
  linkSync(path.join(src, 'Main.java'), t);
  no(checkWrite(t, out, proj, ctx), /hard link/);
  rmSync(t);
});

test('a file symlink to a source file is refused (where this machine may create one)', (t) => {
  const f = path.join(out, 'kronos-findings.md');
  try {
    symlinkSync(path.join(src, 'Main.java'), f, 'file');
  } catch (e) {
    t.skip('this machine may not create a file symlink: ' + e.code);
    return;
  }
  no(checkWrite(f, out, proj, ctx), /link/);
  rmSync(f);
  assert.match(readFileSync(path.join(src, 'Main.java'), 'utf8'), /class Main/);
});

test('secret patterns are found by line, and the usual placeholders and code are not', () => {
  const text = [
    'password: hunter2-real', // 1 bare value in a configuration file
    'password: ${DB_PASSWORD}', // 2 placeholder
    '"Authorization": "Bearer {{user.data.token}}"', // 3 Kronos template
    'password: \'\'', // 4 empty
    'token: true', // 5 a switch
    '"apiKey": "AbCdEf123456"', // 6 quoted literal
    'url: postgres://app:s3cr3t@db:5432/app', // 7 user and password in an address
    ['-----BEGIN', 'RSA PRIVATE KEY-----'].join(' '), // 8, invented and joined here: /kronos-review refuses a file that holds it whole
    'tokenType: Bearer', // 9 another key
    'Authorization: Bearer abcdefghijklmnopqrstuvwxyz012345', // 10
    'passwordLabel: "Password is required"', // 11 a sentence
    ['AKIA', 'ABCDEFGHIJKLMNOP'].join(''), // 12, also invented
  ].join('\n');
  assert.deepEqual(secretLines(text, 'application.yml'), [1, 6, 7, 8, 10, 12]);
  assert.deepEqual(secretLines('password: hunter2-real', 'Main.java'), []); // bare values count only in configuration files
  assert.deepEqual(secretLines('String password = request.getPassword();\nif (token == null) return;\nboolean ok = password != null;', 'Main.java'), []);
  assert.deepEqual(secretLines('const password = "hunter2-real";', 'Main.js'), [1]);
  assert.deepEqual(secretLines('Authorization: Bearer example-token-1'), []);
});

test('names that usually hold secrets are recognised below their root only', () => {
  assert.equal(secretName(path.join(proj, '.env.local'), proj), true);
  assert.equal(secretName(path.join(proj, 'certs', 'server.pem'), proj), true);
  assert.equal(secretName(path.join(proj, '.git', 'config'), proj), true);
  assert.equal(secretName(path.join(proj, 'config', 'SecretService.java'), proj), true);
  assert.equal(secretName(path.join(proj, 'src', 'Main.java'), proj), false);
  assert.equal(secretName(path.join('/secret-team/app', 'src', 'Main.java'), '/secret-team/app'), false);
});

test('/kronos:integrate allows reading, searching, asking and the two files, and refuses every other tool', () => {
  for (const t of ['Bash', 'PowerShell', 'WebFetch', 'WebSearch', 'Agent', 'Task', 'Skill', 'NotebookEdit', 'Monitor', 'CronCreate', 'TaskStop', 'mcp__github__create_issue', 'SomeFutureTool']) {
    assert.ok(call(t, {})?.deny, t);
  }
  ok(call('Read', { file_path: path.join(src, 'Main.java') }));
  ok(call('Glob', { pattern: 'src/**/*.java' }));
  ok(call('AskUserQuestion', { questions: [] }));
  ok(call('Write', { file_path: path.join(out, 'kronos-configuration.json'), content: '{"specVersion":"1"}' }));
  assert.match(call('Write', { file_path: path.join(src, 'Main.java'), content: 'x' }).deny, /only kronos-configuration/);
  assert.match(call('Edit', { file_path: path.join(out, 'kronos-validation.json'), old_string: 'a', new_string: 'b' }).deny, /written by the plugin/);
});

test('/kronos:check only reads its own output and the plugin, and changes nothing', () => {
  for (const t of ['Write', 'Edit', 'Bash', 'NotebookEdit']) assert.match(call(t, {}, 'check').deny, /only reads/);
  ok(call('Read', { file_path: path.join(out, 'kronos-configuration.json') }, 'check'));
  ok(call('Read', { file_path: path.join(plugin, 'README.md') }, 'check'));
  assert.match(call('Read', { file_path: path.join(src, 'Main.java') }, 'check').deny, /reads only the output folder/);
  assert.match(call('Grep', { pattern: 'x' }, 'check').deny, /reads only the output folder/);
});

test('reads stay in the project, the output folder and the plugin, and never in Claude Code\'s or the plugin\'s data', () => {
  assert.match(call('Read', { file_path: path.join(base, 'claude', 'settings.json') }).deny, /never reads/);
  assert.match(call('Read', { file_path: path.join(base, 'data', 'sessions', 'x.json') }).deny, /never reads/);
  assert.match(call('Read', { file_path: path.join(os.homedir(), '.ssh', 'config') }).deny, /never reads|only the project/);
  assert.match(call('Read', { file_path: path.join(base, 'elsewhere.txt') }).deny, /only the project/);
  assert.match(call('Read', { file_path: path.join(proj, '..', 'elsewhere.txt') }).deny, /only the project/);
  assert.match(call('Glob', { pattern: '**/*', path: base }).deny, /only the project/);
});

test('a secret file is refused by name, a file with a secret value by its lines, never with the value', () => {
  assert.match(call('Read', { file_path: path.join(proj, '.env') }).deny, /may hold secrets/);
  const r = call('Read', { file_path: path.join(proj, 'application.yml') }).deny;
  assert.match(r, /line 6/);
  assert.doesNotMatch(r, /hunter2/);
  ok(call('Read', { file_path: path.join(plugin, 'README.md') })); // the plugin's own example login
  assert.match(call('Grep', { pattern: 'x', path: path.join(proj, '.env') }).deny, /may hold secrets/);
});

test('Grep returns only file names or counts and never searches secret files', () => {
  const r = call('Grep', { pattern: 'password', output_mode: 'content', '-n': true, '-C': 3, glob: '*.yml' });
  assert.equal(r.update.output_mode, 'files_with_matches');
  assert.equal(r.update['-C'], undefined);
  assert.match(r.update.glob, /^\*\.yml .*!\*\*\/\.env\*/);
  assert.equal(call('Grep', { pattern: 'x', output_mode: 'count' }).update.output_mode, 'count');
  assert.match(call('Grep', { pattern: 'x', glob: '../**' }).deny, /stay inside/);
  assert.match(call('Glob', { pattern: '../other/**' }).deny, /stay inside/);
  assert.match(call('Glob', { pattern: win ? 'C:/Users/**' : '/etc/**' }).deny, /stay inside/);
});

test('text with a secret is not written, a Kronos template is', () => {
  const f = path.join(out, 'kronos-configuration.json');
  assert.match(call('Write', { file_path: f, content: '{\n "headers": {"Authorization": "Bearer abcdefghijklmnopqrstuvwxyz0123"}\n}' }).deny, /line 2/);
  ok(call('Write', { file_path: f, content: '{"headers": {"Authorization": "Bearer {{user.data.token}}"}}' }));
});

test('/kronos:implement asks for a change of a plain project file, and refuses tooling, secrets, links, hard links and other places', () => {
  const st = state('implement');
  const own = path.join(src, 'Own.java'); // Main.java has other names from the tests above
  writeFileSync(own, 'class Own {}\n');
  ok(checkProjectWrite(own, st, ctx));
  ok(checkProjectWrite(path.join(src, 'new', 'deeper', 'Seed.java'), st, ctx)); // new folders
  ok(checkProjectWrite('src/Relative.java', st, ctx));
  ok(checkProjectWrite(path.join(proj, 'build.gradle.kts'), st, ctx)); // build files are asked like any other change
  for (const f of ['.git/config', '.GIT/hooks/pre-commit', 'sub/.claude/settings.json', '.vscode/tasks.json', '.idea/workspace.xml',
    '.devcontainer/devcontainer.json', '.mcp.json', 'Claude.md', 'docs/CLAUDE.local.md']) no(checkProjectWrite(path.join(proj, f), st, ctx), /never changed/);
  for (const f of ['.env.local', 'config/secrets.yml', 'keys/server.pem', 'src/main/resources/keystore.jks']) no(checkProjectWrite(path.join(proj, f), st, ctx), /may hold secrets/);
  no(checkProjectWrite(proj, st, ctx), /inside the project/);
  no(checkProjectWrite(path.join(proj, '..', 'other', 'A.java'), st, ctx), /inside the project/);
  no(checkProjectWrite(path.join(base, 'claude', 'x.java'), st, ctx), /inside the project/);
  if (win) no(checkProjectWrite(path.join(src, 'Main.java:stream'), st, ctx), /specially/);
  const linked = path.join(proj, 'linked');
  try {
    const neutral = path.join(base, 'neutral');
    mkdirSync(neutral, { recursive: true });
    writeFileSync(path.join(neutral, 'A.java'), 'class A {}\n');
    symlinkSync(neutral, linked, 'junction');
    no(checkProjectWrite(path.join(linked, 'A.java'), st, ctx), /link or junction/);
    no(checkProjectWrite(path.join(linked, 'new.txt'), st, ctx), /link or junction/);
    rmSync(linked);
    symlinkSync(path.join(base, 'plugin'), linked, 'junction');
    no(checkProjectWrite(path.join(linked, 'README.md'), st, ctx)); // into the plugin: refused, whichever rule says it first
    rmSync(linked);
  } catch (e) {
    if (e.code !== 'EPERM') throw e;
  }
  const hard = path.join(src, 'Hard.java');
  linkSync(own, hard);
  no(checkProjectWrite(hard, st, ctx), /hard link/);
  no(checkProjectWrite(own, st, ctx), /hard link/);
  rmSync(hard);
  ok(checkProjectWrite(own, st, ctx));
});

const cycle = (over = {}) => ({ parts: ['seed', 'audit'], managementAuth: null, managementHeader: null, cycle: 'c1', turn: 0, plan: null, added: [], changed: [], asked: {}, refused: {}, ...over });
const implementCall = (tool_name, tool_input, over = {}, extra = {}) =>
  decide({ tool_name, tool_input, cwd: proj, tool_use_id: 'toolu_now', permission_mode: 'default', ...extra }, { ...state('implement'), implement: cycle(over) }, ctx);
const planned = { plan: { files: ['src/Seed.java', 'pom.xml'] } };

test('only /kronos:implement changes the application, after its plan; integrate refuses and names it; the output folder keeps its rules', () => {
  assert.match(implementCall('Write', { file_path: path.join(src, 'Seed.java'), content: 'class Seed {}' }).deny, /no plan is approved/);
  const plan = implementCall('Write', { file_path: path.join(out, 'kronos-plan.json'), content: '{"parts":["seed"],"files":["src/Seed.java","pom.xml"]}' });
  assert.match(plan.ask, /approve the plan of \/kronos:implement \(seed, audit\): Claude may create or change 2 file\(s\): src\/Seed\.java, pom\.xml\. Structural files \(pom\.xml\) are still asked/);
  assert.equal(plan.track, '//plan');
  assert.match(implementCall('Write', { file_path: path.join(src, 'Seed.java'), content: 'class Seed {}' }, planned).ask, /wants to change src\/Seed\.java/);
  assert.match(implementCall('Edit', { file_path: path.join(src, 'Seed.java'), old_string: 'a', new_string: 'b' }, planned).ask, /Seed\.java/);
  assert.match(call('Write', { file_path: path.join(src, 'Seed.java'), content: 'x' }, 'integrate').deny, /need \/kronos:implement/);
  assert.match(call('Write', { file_path: path.join(out, 'kronos-plan.json'), content: '{"files":["src/A.java"]}' }, 'integrate').deny, /only kronos-configuration\.json and kronos-findings\.md may be written/);
  ok(implementCall('Write', { file_path: path.join(out, 'kronos-configuration.json'), content: '{}' }));
  assert.match(implementCall('Write', { file_path: path.join(out, 'notes.md'), content: 'x' }).deny, /only kronos-configuration\.json, kronos-findings\.md and kronos-plan\.json/);
  assert.doesNotMatch(call('Write', { file_path: path.join(out, 'notes.md'), content: 'x' }, 'integrate').deny, /implement/);
  assert.match(implementCall('Write', { file_path: path.join(src, 'K.java'), content: 'k = "sk-abcdefghijklmnopqrstuvwxyz"' }, planned).deny, /look like secrets/);
  ok(implementCall('Read', { file_path: path.join(src, 'Main.java') }));
  for (const t of ['Bash', 'PowerShell', 'NotebookEdit', 'Skill', 'mcp__x__y']) assert.ok(implementCall(t, {})?.deny, t);
});

test('a plan names only project files that may be changed, and only the parts the team typed', () => {
  const st = { ...state('implement'), implement: cycle() };
  assert.deepEqual(parsePlan('{"files":["src/A.java","./src/A.java","src/B.java"],"summary":"x"}', st, ctx).files, ['src/A.java', 'src/B.java']);
  if (win) assert.deepEqual(parsePlan('{"files":["src\\\\A.java","SRC/a.java"]}', st, ctx).files, ['src/A.java'], 'one file on Windows');
  for (const [text, re] of [['nope', /not JSON/], ['[]', /not a JSON object/], ['{"files":[]}', /"files" lists/], ['{"files":["a"],"run":"x"}', /not "run"/],
    ['{"files":["a"],"parts":["reserve"]}', /only the parts the team typed: seed, audit/], ['{"files":["../other/A.java"]}', /inside the project/],
    ['{"files":[".git/config"]}', /never changed/], ['{"files":["application-secret.yml"]}', /may hold secrets/],
    [JSON.stringify({ files: [path.join(src, 'A.java')] }), /not relative/], [JSON.stringify({ files: [path.join(out, 'kronos-findings.md')] }), /not relative/],
    [JSON.stringify({ files: Array.from({ length: 201 }, (_, i) => `f${i}`) }), /1 to 200/]]) {
    assert.match(parsePlan(text, st, ctx).problem ?? '', re, text);
  }
});

test('permission modes after the plan: Auto, accept-edits and plan mode leave in-plan changes to Claude Code; Manual, dontAsk, bypass and unknown modes ask', () => {
  const seed = { file_path: path.join(src, 'Seed.java'), content: 'class Seed {}' };
  for (const m of ['acceptEdits', 'auto', 'plan']) ok(implementCall('Write', seed, planned, { permission_mode: m }));
  for (const m of ['default', 'dontAsk', 'bypassPermissions', undefined, 'future']) assert.ok(implementCall('Write', seed, planned, { permission_mode: m })?.ask, String(m));
  // Structural changes and files outside the plan are asked in every mode; an approved addition belongs to the scope.
  for (const m of ['acceptEdits', 'auto']) {
    assert.match(implementCall('Write', { file_path: path.join(proj, 'pom.xml'), content: '<p/>' }, planned, { permission_mode: m }).ask, /structural change that is always asked/);
    assert.match(implementCall('Write', { file_path: path.join(proj, 'Dockerfile'), content: 'FROM x' }, planned, { permission_mode: m }).ask, /Docker configuration/);
    assert.match(implementCall('Write', { file_path: path.join(src, 'Other.java'), content: 'x' }, planned, { permission_mode: m }).ask, /outside the approved plan/);
    ok(implementCall('Write', { file_path: path.join(src, 'Other.java'), content: 'x' }, { ...planned, added: ['src/Other.java'] }, { permission_mode: m }));
  }
  const other = implementCall('Write', { file_path: path.join(src, 'SEED.java'), content: 'x' }, planned, { permission_mode: 'auto' });
  if (win || process.platform === 'darwin') ok(other); // one file there
  else assert.match(other.ask, /outside the approved plan/);
});

test('a refused change is refused in its turn and asked again later in every mode; the hooks of one call agree', () => {
  const seed = { file_path: path.join(src, 'Seed.java'), content: 'x' };
  const asked = { 'src/seed.java': { id: 'toolu_old', turn: 2, file: 'src/Seed.java' } };
  const key = win || process.platform === 'darwin' ? 'src/seed.java' : 'src/Seed.java';
  const pending = { [key]: asked['src/seed.java'] };
  assert.match(implementCall('Write', seed, { ...planned, turn: 2, asked: pending }, { permission_mode: 'acceptEdits' }).deny, /refused the change of src\/Seed\.java in this turn/);
  assert.match(implementCall('Write', seed, { ...planned, turn: 2, refused: { [key]: { turn: 2, file: 'src/Seed.java' } } }).deny, /in this turn/);
  assert.match(implementCall('Write', seed, { ...planned, turn: 3, refused: { [key]: { turn: 2, file: 'src/Seed.java' } } }, { permission_mode: 'auto' }).ask, /refused a change of src\/Seed\.java earlier/);
  ok(implementCall('Write', seed, { ...planned, turn: 2, asked: { [key]: { ...asked['src/seed.java'], id: 'toolu_now' } } }, { permission_mode: 'acceptEdits' }));
  assert.match(implementCall('Write', seed, { ...planned, turn: 2, asked: pending }, { tool_use_id: undefined, permission_mode: 'acceptEdits' }).deny, /in this turn/, 'no call ID: refused');
  assert.match(implementCall('Write', { file_path: path.join(out, 'kronos-plan.json'), content: '{"files":["a"]}' }, { turn: 1, refused: { '//plan': { turn: 1, file: 'kronos-plan.json' } } }).deny, /refused the change of kronos-plan\.json/);
});

test('structural changes: dependencies, builds, migrations, schemas, Docker and CI; ordinary code and settings are not', () => {
  for (const f of ['pom.xml', 'build.gradle.kts', 'gradle/libs.versions.toml', 'frontend/package.json', 'package-lock.json', 'requirements-dev.txt', 'go.mod', 'App.csproj',
    'src/main/resources/db/migration/V2__seed.sql', 'db/changelog/master.xml', 'prisma/schema.prisma', 'schema.sql', 'Dockerfile', 'api/Dockerfile.dev',
    'docker-compose.yml', 'compose.yaml', '.github/workflows/ci.yml', '.gitlab-ci.yml', 'Jenkinsfile']) assert.ok(structural(f), f);
  for (const f of ['src/main/java/SeedController.java', 'src/main/resources/application.yml', 'README.md', 'src/schemaUtil.ts', 'docs/migration-guide.md']) {
    assert.equal(structural(f), null, f);
  }
});
