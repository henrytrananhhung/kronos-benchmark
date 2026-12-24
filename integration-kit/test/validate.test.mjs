// The Kronos validation hook against a stand-in portal on this computer, and the hook as Claude Code runs it.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, realpathSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { after, before, beforeEach, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { deflateRawSync } from 'node:zlib';
import { newState, statePath, writeState } from '../hooks/state.mjs';
import { approvedTarget, hasInexactNumber, importCheck, levelsOf, validate, zipEntries } from '../hooks/validation.mjs';

const kit = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const repo = path.dirname(kit);
const schemaFile = (name) => readFileSync(path.join(repo, 'contract', 'schemas', name));
const sha = (b) => createHash('sha256').update(b).digest('hex');
const example = readFileSync(path.join(repo, 'contract', 'examples', 'standard-seed.json'));

let base, proj, out, plugin, portal, second, portalUrl, secondUrl;
const seen = []; // requests the stand-in portal received
const secondSeen = [];
let answer; // how the stand-in portal answers POST /api/previews
let contractAnswer; // how it answers GET /api/contract

/** A ZIP with the given entries, deflated, as the portal's contract download. */
function zip(entries) {
  const locals = [];
  const central = [];
  let offset = 0;
  for (const [name, data] of Object.entries(entries)) {
    const packed = deflateRawSync(data);
    const n = Buffer.from(name);
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(8, 8);
    local.writeUInt32LE(packed.length, 18);
    local.writeUInt32LE(data.length, 22);
    local.writeUInt16LE(n.length, 26);
    const dir = Buffer.alloc(46);
    dir.writeUInt32LE(0x02014b50, 0);
    dir.writeUInt16LE(8, 10);
    dir.writeUInt32LE(packed.length, 20);
    dir.writeUInt32LE(data.length, 24);
    dir.writeUInt16LE(n.length, 28);
    dir.writeUInt32LE(offset, 42);
    locals.push(local, n, packed);
    central.push(dir, n);
    offset += 30 + n.length + packed.length;
  }
  const size = central.reduce((s, b) => s + b.length, 0);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(Object.keys(entries).length, 8);
  end.writeUInt16LE(Object.keys(entries).length, 10);
  end.writeUInt32LE(size, 12);
  end.writeUInt32LE(offset, 16);
  return Buffer.concat([...locals, ...central, end]);
}
let contract;

const listen = (handler) => new Promise((resolve) => {
  const server = createServer(handler);
  server.listen(0, '127.0.0.1', () => resolve(server));
});
const body = (req) => new Promise((resolve) => {
  let b = '';
  req.on('data', (d) => (b += d));
  req.on('end', () => resolve(b));
});

before(async () => {
  base = realpathSync.native(mkdtempSync(path.join(os.tmpdir(), 'kronos-validate-'))); // macOS: the temporary folder lies behind /var -> /private/var
  proj = path.join(base, 'app');
  out = path.join(base, 'kronos-out');
  plugin = path.join(base, 'plugin');
  for (const d of [proj, out, plugin]) mkdirSync(d, { recursive: true });
  const schemas = ['participant-configuration.schema.json', 'management-api.schema.json'];
  writeFileSync(path.join(plugin, 'release.json'), JSON.stringify({
    pluginVersion: '9.9.9', configurationSpecVersions: ['1'], kronosSources: 'test',
    schemas: Object.fromEntries(schemas.map((s) => [s, sha(schemaFile(s))])),
  }));
  contract = zip(Object.fromEntries([...schemas.map((s) => [`schemas/${s}`, schemaFile(s)]), ['README.md', Buffer.from('x')]]));
  second = await listen(async (req, res) => {
    secondSeen.push(`${req.method} ${req.url} ${await body(req)}`);
    res.writeHead(200, { 'Content-Type': 'application/json' }).end('{"issues":[],"wellFormed":true,"saveable":true}');
  });
  secondUrl = `http://127.0.0.1:${second.address().port}`;
  portal = await listen(async (req, res) => {
    const text = await body(req);
    seen.push({ method: req.method, url: req.url, body: text });
    if (req.method === 'GET' && req.url === '/api/contract') return contractAnswer(res);
    if (req.method === 'POST' && req.url === '/api/previews') return answer(res, JSON.parse(text));
    res.writeHead(404).end();
  });
  portalUrl = `http://localhost:${portal.address().port}`;
});
after(() => {
  portal.close();
  second.close();
  rmSync(base, { recursive: true, force: true });
});
beforeEach(() => {
  seen.length = 0;
  secondSeen.length = 0;
  answer = (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({ issues: [], wellFormed: true, saveable: true }));
  contractAnswer = (res) => res.writeHead(200, { 'Content-Type': 'application/zip' }).end(contract);
  for (const f of ['kronos-configuration.json', 'kronos-validation.json']) rmSync(path.join(out, f), { force: true });
});

const put = (content) => writeFileSync(path.join(out, 'kronos-configuration.json'), content);
const evidence = () => JSON.parse(readFileSync(path.join(out, 'kronos-validation.json'), 'utf8'));
const statuses = (record) => record.levels.map((l) => `${l.level}:${l.status}`).join(' ');
const check = (opts = {}) => validate({ outputDir: out, projectDir: proj, portalUrl, configuredUrl: portalUrl, pluginRoot: plugin, workflow: 'integrate', ...opts });
const issue = (location, message, missing = null) => ({ severity: 'ERROR', location, message, hint: null, missing });

test('the destination is the configured portal only: https unless loopback, no login, its own origin', () => {
  assert.equal(approvedTarget('http://localhost:8090', '/api/previews').url, 'http://localhost:8090/api/previews');
  assert.equal(approvedTarget('https://kronos.example.org/some/path', '/api/contract').url, 'https://kronos.example.org/api/contract');
  assert.equal(approvedTarget('http://127.0.0.1:8090', '/api/previews').ok, true);
  for (const bad of [null, '', 'not a url', 'http://kronos.example.org', 'https://user:pw@kronos.example.org', 'ftp://localhost']) {
    assert.equal(approvedTarget(bad, '/api/previews').ok, false, String(bad));
  }
  assert.equal(approvedTarget('http://localhost:8090', '//evil.example/api').ok, false);
});

test('a configuration that Kronos accepts: all of levels 1 to 5 pass, 6 and 7 are left to Kronos, and the record binds the bytes', async () => {
  put(example);
  const { record, message } = await check();
  assert.equal(record.result, 'accepted');
  assert.equal(record.verified, true);
  assert.equal(statuses(record), '1:pass 2:pass 3:pass 4:pass 5:pass 6:not-checked 7:not-checked');
  assert.equal(record.configuration.sha256, sha(example));
  assert.equal(record.destination.portal, portalUrl);
  assert.equal(record.compatibility.status, 'same');
  assert.deepEqual(evidence(), JSON.parse(JSON.stringify(record)));
  assert.match(message, /Kronos accepts it/);
  assert.match(message, /Plugin version: 9\.9\.9\./);
  // A pass at level 5 never reads as readiness: the key and the connection are checked only by the trial.
  assert.match(message, /Not checked yet: the management key, if one is used, and whether Kronos can reach the application/);
  assert.match(record.levels[4].reason, /not yet readiness of the application: Kronos has not checked the management key/);
  assert.match(record.levels[4].reason, /whether it can reach the application at its base URL/);
  // Exactly the file's text went to Kronos, and only to the two endpoints.
  assert.deepEqual(seen.map((r) => `${r.method} ${r.url}`), ['GET /api/contract', 'POST /api/previews']);
  assert.equal(JSON.parse(seen[1].body).configuration, example.toString('utf8'));
});

test('Kronos\'s findings decide each level: structure, meaning, save', async () => {
  put(example);
  answer = (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({
    issues: [issue('', '"managementAuth" is missing', '/managementAuth')], wellFormed: false, saveable: true,
  }));
  let { record } = await check();
  assert.equal(record.result, 'saveable-with-findings');
  assert.equal(statuses(record), '1:fail 2:not-checked 3:pass 4:pass 5:fail 6:not-checked 7:not-checked');
  assert.match(record.levels[3].reason, /unfinished/);
  assert.equal(record.issues[0].missing, '/managementAuth');
  answer = (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({
    issues: [issue('/managementPaths/audit', 'This is also the path of seed')], wellFormed: true, saveable: true,
  }));
  ({ record } = await check());
  assert.equal(statuses(record), '1:pass 2:fail 3:pass 4:pass 5:fail 6:not-checked 7:not-checked');
  answer = (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({
    issues: [issue('/apiKey', '"apiKey" is not a known field')], wellFormed: false, saveable: false,
  }));
  ({ record } = await check());
  assert.equal(record.result, 'not-saveable');
  assert.equal(statuses(record), '1:fail 2:not-checked 3:pass 4:fail 5:fail 6:not-checked 7:not-checked');
  // A warning is no error.
  answer = (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({
    issues: [{ ...issue('/operations/reserve/outcomes', 'No rule for already has a space'), severity: 'WARNING' }], wellFormed: true, saveable: true,
  }));
  ({ record } = await check());
  assert.equal(record.result, 'accepted');
});

test('an older Kronos without wellFormed and saveable: only a clean answer passes, nothing is guessed', async () => {
  put(example);
  answer = (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({ issues: [issue('/x', 'y')] }));
  let { record } = await check();
  assert.equal(statuses(record), '1:not-checked 2:not-checked 3:pass 4:not-checked 5:fail 6:not-checked 7:not-checked');
  assert.equal(record.result, 'has-findings');
  answer = (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({ issues: [] }));
  ({ record } = await check());
  assert.equal(record.result, 'accepted');
});

test('never a pass without Kronos\'s answer: unreachable, redirect, error, not a result, no address, changed address', async () => {
  put(example);
  const cases = [
    [{ portalUrl: 'http://127.0.0.1:9', configuredUrl: 'http://127.0.0.1:9' }, /did not answer/],
    [{ portalUrl: null, configuredUrl: null }, /no portal address/],
    [{ portalUrl: 'http://kronos.example.org', configuredUrl: 'http://kronos.example.org' }, /must use https/],
    [{ configuredUrl: 'https://other.example.org' }, /changed after this Kronos command started/],
  ];
  for (const [opts, reason] of cases) {
    const { record, message } = await check(opts);
    assert.equal(record.verified, false);
    assert.equal(record.result, 'not-verified');
    assert.match(record.summary, reason);
    assert.match(message, /NOT VERIFIED/);
    assert.ok(record.levels.every((l) => l.level === 3 || l.status === 'not-checked'), statuses(record));
  }
  for (const [status, reason] of [[301, /redirect \(HTTP 301\); it was not followed/], [302, /redirect/], [307, /redirect/], [308, /redirect/], [500, /HTTP 500/]]) {
    answer = (res) => res.writeHead(status, { Location: `${secondUrl}/api/previews` }).end('{"issues":[]}');
    const { record } = await check();
    assert.equal(record.result, 'not-verified', String(status));
    assert.match(record.summary, reason);
  }
  assert.deepEqual(secondSeen, [], 'a redirect target never receives anything');
  answer = (res) => res.writeHead(200, { 'Content-Type': 'text/html' }).end('<html>login</html>');
  assert.match((await check()).record.summary, /not a validation result/);
});

const json = (value) => (res) => res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(value));

test('a portal that asks for a sign-in never receives the configuration, and the team is sent to the portal\'s import', async () => {
  put(example);
  const refusals = [
    // Google's Identity-Aware Proxy: a redirect to the sign-in for a page, 401 for an API call.
    [(res) => res.writeHead(302, { Location: 'https://accounts.google.com/o/oauth2/v2/auth?client_id=x', 'X-Goog-IAP-Generated-Response': 'true' }).end(),
      /redirect \(HTTP 302\); it was not followed\. It asks for a sign-in, which the plugin cannot do/],
    [(res) => res.writeHead(401).end('Invalid IAP credentials'), /HTTP 401: it asks for a sign-in, which the plugin cannot do/],
    [(res) => res.writeHead(403).end(), /HTTP 403: it refuses the plugin/],
    [(res) => res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }).end('<html>Sign in</html>'), /a web page instead of its contract, for example a sign-in/],
    [(res) => res.writeHead(301, { Location: '/elsewhere' }).end(), /redirect \(HTTP 301\); it was not followed(?!.*sign-in)/],
  ];
  for (const [refusal, reason] of refusals) {
    seen.length = 0;
    contractAnswer = refusal;
    const { record, message } = await check();
    assert.deepEqual(seen.map((r) => `${r.method} ${r.url}`), ['GET /api/contract'], 'the configuration was sent after the refusal');
    assert.equal(record.destination.sent, false);
    assert.equal(record.result, 'not-verified');
    assert.equal(statuses(record), '1:not-checked 2:not-checked 3:pass 4:not-checked 5:not-checked 6:not-checked 7:not-checked');
    assert.match(record.summary, reason);
    assert.match(record.summary, /The configuration was not sent/);
    assert.match(record.nextStep, /My App, "Import a configuration": the portal runs the same check/);
    assert.ok(message.includes(record.nextStep));
    assert.equal(message.split(record.levels[0].reason).length, 2, 'the reason is told once, not for every level');
  }
  // Refused only at the second request: the record says that it was sent, and still nothing passes.
  contractAnswer = (res) => res.writeHead(200, { 'Content-Type': 'application/zip' }).end(contract);
  answer = (res) => res.writeHead(401).end();
  const { record } = await check();
  assert.equal(record.destination.sent, true);
  assert.equal(record.result, 'not-verified');
  assert.match(record.summary, /HTTP 401: it asks for a sign-in/);
  // Another failure of the contract download is no refusal: Kronos still decides.
  answer = json({ issues: [], wellFormed: true, saveable: true });
  contractAnswer = (res) => res.writeHead(500).end();
  assert.equal((await check()).record.result, 'accepted');
});

test('the import in the portal is offered only when it helps, not for a fault of the file or a changed address', async () => {
  put(example);
  assert.match((await check({ portalUrl: null, configuredUrl: null })).record.nextStep, /Import a configuration/);
  assert.match((await check({ portalUrl: 'http://127.0.0.1:9', configuredUrl: 'http://127.0.0.1:9' })).record.nextStep, /Import a configuration/);
  assert.equal((await check({ configuredUrl: 'https://other.example.org' })).record.nextStep, null);
  assert.equal((await check()).record.nextStep, null, 'Kronos checked it');
  put(example.toString().replace('"specVersion": "1",', '"specVersion": "1",\n  "password": "hunter2-real-value",'));
  assert.equal((await check()).record.nextStep, null);
});

/** What can keep Kronos from checking a file without the file being the reason. Each entry prepares it for the next check. */
const notAsked = {
  'no portal address': () => ({ portalUrl: null, configuredUrl: null }),
  'an address that is not allowed': () => ({ portalUrl: 'http://kronos.example.org', configuredUrl: 'http://kronos.example.org' }),
  'no answer': () => ({ portalUrl: 'http://127.0.0.1:9', configuredUrl: 'http://127.0.0.1:9' }),
  'a sign-in': () => void (contractAnswer = (res) => res.writeHead(401).end()),
  'an error after the configuration was sent': () => void (answer = (res) => res.writeHead(500).end()),
  'an answer in another form': () => void (answer = json('ok')),
};
/** Checks each file once for every entry of notAsked. */
async function whenNotAsked(files, verify) {
  const normal = [contractAnswer, answer];
  for (const [file, [content, ...expected]] of Object.entries(files)) {
    for (const [cause, prepare] of Object.entries(notAsked)) {
      seen.length = 0;
      [contractAnswer, answer] = normal;
      put(content);
      const { record, message } = await check(prepare());
      assert.equal(record.result, 'not-verified', `${file}, ${cause}`);
      verify({ record, message, name: `${file}, ${cause}` }, ...expected);
    }
  }
}

test('a file that must not be sent is named as the reason before the portal is, and the import is not offered for it', async () => {
  await whenNotAsked({
    'a line that looks like a secret': [example.toString().replace('"specVersion": "1",', '"specVersion": "1",\n  "password": "hunter2-real-value",'),
      'line 3 looks like a secret, so nothing was sent. A configuration never holds secrets: remove it', 'pass'],
    'too large': [Buffer.concat([example, Buffer.alloc(900 * 1024, ' ')]), 'the file is larger than Kronos accepts', 'fail'],
    'not UTF-8, as Windows PowerShell writes it': [Buffer.from('\uFEFF' + example, 'utf16le'), 'the file is not UTF-8 text', 'fail'],
  }, ({ record, message, name }, reason, level3) => {
    assert.ok(record.summary.includes(reason), `${name}: ${record.summary}`);
    assert.equal(message.split(reason).length, 2, `${name}: the reason is told once`);
    assert.equal(record.nextStep, null, name);
    assert.equal(record.levels[2].status, level3, name);
    assert.doesNotMatch(message, /Import a configuration|hunter2/, name);
    assert.equal(record.destination.sent, false, name);
    assert.equal(seen.length, 0, `${name}: nothing was sent`);
  });
});

test('a file that the portal cannot import unchanged is to be corrected first; only a file without that fault is to be imported', async () => {
  await whenNotAsked({
    'a byte order mark': [Buffer.concat([Buffer.from([0xef, 0xbb, 0xbf]), example]), /byte order mark/],
    'broken JSON': ['{"specVersion": "1",', /^the file is not valid JSON$/],
    'not an object': ['["1"]', /not a JSON object/],
    'a number that a browser would round': ['{"id": 9007199254740993}', /round it/],
  }, ({ record, message, name }, reason) => {
    assert.equal(record.levels[2].status, 'fail', name);
    assert.match(record.levels[2].reason, reason, name);
    assert.match(record.nextStep, /^Correct the file first/, name);
    assert.ok(message.includes(`What the team can do: ${record.nextStep}.`), name);
    assert.doesNotMatch(message, /Import a configuration/, name);
  });
  await whenNotAsked({ 'a file without a fault': [example] }, ({ record, name }) => {
    assert.equal(record.levels[2].status, 'pass', name);
    assert.match(record.nextStep, /My App, "Import a configuration": the portal runs the same check/, name);
  });
});

test('only a WARNING is no error: an unknown, renamed or missing severity never passes', async () => {
  put(example);
  const finding = { location: '/operations', message: 'Something is wrong', hint: null, missing: null };
  for (const [name, i] of Object.entries({
    unknown: { ...finding, severity: 'FATAL' }, 'other case': { ...finding, severity: 'Error' }, 'lower case warning': { ...finding, severity: 'warning' },
    renamed: { ...finding, level: 'ERROR' }, null: { ...finding, severity: null }, number: { ...finding, severity: 1 },
  })) {
    answer = json({ issues: [i], wellFormed: true, saveable: true });
    const { record, message } = await check();
    assert.equal(record.result, 'saveable-with-findings', name);
    assert.equal(statuses(record), '1:pass 2:fail 3:pass 4:pass 5:fail 6:not-checked 7:not-checked', name);
    assert.match(message, /at \/operations: Something is wrong/);
    assert.doesNotMatch(message, /undefined|null at/);
  }
});

test('an answer in another form is no result, so nothing passes', async () => {
  put(example);
  const clean = { issues: [], wellFormed: true, saveable: true };
  const wrong = {
    'no findings': { wellFormed: true, saveable: true }, 'findings as an object': { ...clean, issues: {} },
    'a finding that is text': { ...clean, issues: ['broken'] }, 'a finding that is null': { ...clean, issues: [null] },
    'wellFormed as text': { ...clean, wellFormed: 'false' }, 'saveable missing': { issues: [], wellFormed: true },
    'wellFormed null': { ...clean, wellFormed: null }, 'not well formed without a finding': { ...clean, wellFormed: false },
    'not saveable without a finding': { ...clean, saveable: false },
    'not saveable with a warning only': { ...clean, saveable: false, issues: [{ ...issue('/x', 'y'), severity: 'WARNING' }] },
    list: [], text: 'ok', nothing: null,
  };
  for (const [name, value] of Object.entries(wrong)) {
    answer = json(value);
    const { record } = await check();
    assert.equal(record.verified, false, name);
    assert.equal(record.result, 'not-verified', name);
    assert.match(record.summary, /not a validation result/, name);
    assert.ok(record.levels.every((l) => l.level === 3 || l.status === 'not-checked'), name);
  }
  // An answer that breaks off in the middle.
  answer = (res) => {
    res.writeHead(200, { 'Content-Type': 'application/json', 'Content-Length': '1000' });
    res.write('{"issues":[]');
    setTimeout(() => res.destroy(), 20);
  };
  const { record } = await check();
  assert.equal(record.result, 'not-verified');
  assert.match(record.summary, /answer of Kronos at .* broke off/);
});

test('a file with secret-looking lines is not sent at all', async () => {
  put(example.toString().replace('"specVersion": "1",', '"specVersion": "1",\n  "password": "hunter2-real-value",'));
  const { record } = await check();
  assert.equal(record.destination.sent, false);
  assert.equal(seen.length, 0);
  assert.match(record.summary, /line 3 looks like a secret, so nothing was sent/);
  assert.doesNotMatch(JSON.stringify(record), /hunter2/);
});

test('level 3 follows the portal\'s import: UTF-8, no byte order mark, a JSON object, no number a browser would round', () => {
  assert.equal(importCheck(example).status, 'pass');
  assert.match(importCheck(Buffer.concat([Buffer.from([0xef, 0xbb, 0xbf]), example])).reason, /byte order mark/);
  assert.match(importCheck(Buffer.from([0xff, 0xfe, 0x7b])).reason, /not UTF-8/);
  assert.match(importCheck(Buffer.from('[1]')).reason, /not a JSON object/);
  assert.match(importCheck(Buffer.from('{"a":')).reason, /not valid JSON/);
  assert.match(importCheck(example).reason, /asks before replacing it when it is yours, and refuses to save when it belongs to somebody else/);
  assert.match(importCheck(Buffer.from('{"id": 9007199254740993}')).reason, /round/);
  assert.equal(hasInexactNumber('{"a": 10.00, "b": 1e1, "c": "9007199254740993", "d": 9007199254740992}'), false);
  assert.equal(hasInexactNumber('{"a": 0.1000000000000000055511151231257827}'), true);
});

test('level 5 without a management key names only the connection as unchecked', () => {
  const clean = { issues: [], wellFormed: true, saveable: true };
  const reason = (auth) => levelsOf({ status: 'pass', reason: null }, clean, null, { managementAuth: { type: auth } })[4].reason;
  assert.match(reason('NONE'), /Kronos has not checked whether it can reach the application at its base URL\. Only the integration trial \(level 6\) shows that$/);
  assert.doesNotMatch(reason('NONE'), /management key/);
  assert.match(reason('BEARER'), /management key, entered in step Connection, nor whether .* shows both$/);
});

test('a configuration the portal cannot import unchanged is reported so, even when Kronos accepts its text', async () => {
  put(Buffer.concat([Buffer.from([0xef, 0xbb, 0xbf]), example]));
  const { record } = await check();
  assert.equal(record.result, 'not-importable');
  assert.equal(record.levels[2].status, 'fail');
});

test('different schemas in Kronos are a warning; Kronos\'s findings still decide', async () => {
  const saved = contract;
  contract = zip({ 'schemas/participant-configuration.schema.json': Buffer.from('{}'), 'schemas/management-api.schema.json': Buffer.from('{}') });
  put(example);
  try {
    const { record, message } = await check();
    assert.equal(record.compatibility.status, 'different');
    assert.equal(record.result, 'accepted');
    assert.match(message, /Warning: this plugin and Kronos use different schemas/);
  } finally {
    contract = saved;
  }
});

test('the ZIP reader finds the schemas of the contract download', () => {
  const entries = zipEntries(contract);
  assert.equal(sha(entries.get('schemas/participant-configuration.schema.json')()), sha(schemaFile('participant-configuration.schema.json')));
  assert.throws(() => zipEntries(Buffer.from('not a zip at all, but long enough to search')), /not a ZIP/);
});

test('an earlier result is removed first, and nothing is written into an unusable output folder', async () => {
  put(example);
  await check();
  answer = (res) => res.writeHead(503).end();
  put(example.toString().replace('Parking', 'Parking 2'));
  const { record } = await check();
  assert.equal(evidence().configuration.sha256, record.configuration.sha256);
  assert.equal(evidence().verified, false);
  writeFileSync(path.join(out, 'other.txt'), 'x');
  try {
    const r = await check();
    assert.equal(r.record, null);
    assert.match(r.message, /NOT validated/);
  } finally {
    rmSync(path.join(out, 'other.txt'));
  }
});

/** The hook as Claude Code runs it: a process with JSON on stdin. */
function hook(input, env) {
  return new Promise((resolve) => {
    const child = spawn(process.execPath, [path.join(plugin, 'hooks', 'validate.mjs')], { env: { ...process.env, ...env } });
    let stdout = '';
    child.stdout.on('data', (d) => (stdout += d));
    child.on('exit', (code) => resolve({ code, out: stdout ? JSON.parse(stdout) : null }));
    child.stdin.end(JSON.stringify(input));
  });
}

test('the hook validates only the configuration of a protected session, and stays silent everywhere else', async () => {
  const data = path.join(base, 'data');
  const env = { CLAUDE_PLUGIN_ROOT: plugin, CLAUDE_PLUGIN_DATA: data, CLAUDE_PROJECT_DIR: proj, CLAUDE_PLUGIN_OPTION_PORTAL_URL: portalUrl, CLAUDE_CONFIG_DIR: path.join(base, 'claude') };
  // The plugin root needs its modules; the test copies the hooks next to its release.json.
  mkdirSync(path.join(plugin, 'hooks'), { recursive: true });
  for (const f of ['validate.mjs', 'state.mjs', 'rules.mjs', 'validation.mjs']) writeFileSync(path.join(plugin, 'hooks', f), readFileSync(path.join(kit, 'hooks', f)));
  put(example);
  const configFile = path.join(out, 'kronos-configuration.json');
  const session = '11111111-2222-3333-4444-555555555555';
  const call = (tool, file, sid = session) => hook({ session_id: sid, tool_name: tool, tool_input: { file_path: file }, cwd: proj, hook_event_name: 'PostToolUse' }, env);
  // No Kronos command in this session: nothing is sent and nothing is written.
  assert.equal((await call('Write', configFile)).out, null);
  assert.equal(seen.length, 0);
  assert.equal(existsSync(path.join(out, 'kronos-validation.json')), false);
  writeState(statePath(data, proj, session), newState({ workflow: 'check', sessionId: session, projectDir: proj, outputDir: out, portalUrl, how: 'test' }));
  assert.equal((await call('Read', path.join(proj, 'README.md'))).out, null);
  assert.equal((await call('Read', path.join(proj, 'kronos-configuration.json'))).out, null, 'another file of the same name');
  const r = await call('Read', configFile);
  assert.match(r.out.hookSpecificOutput.additionalContext, /Kronos accepts it/);
  assert.equal(r.out.hookSpecificOutput.hookEventName, 'PostToolUse');
  assert.equal(evidence().workflow, 'check');
  // A damaged module: no result, and the earlier one is gone.
  writeFileSync(path.join(plugin, 'hooks', 'validation.mjs'), 'export const = ;');
  const broken = await call('Edit', configFile);
  assert.match(broken.out.hookSpecificOutput.additionalContext, /NOT validated/);
  assert.equal(existsSync(path.join(out, 'kronos-validation.json')), false);
});
