// node --test ".claude/skills/kronos-review/*.test.mjs"
// Every test uses its own small repository in the system's temporary folder.

import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';

const SCRIPT = fileURLToPath(new URL('./review-archive.mjs', import.meta.url));
const SECRET = 'only-for-this-test-123456';

function repository(t) {
  const base = mkdtempSync(join(tmpdir(), 'kronos-review-'));
  t.after(() => rmSync(base, { recursive: true, force: true }));
  const root = join(base, 'project');
  const out = join(base, 'out');
  mkdirSync(root);
  const git = (...args) => execFileSync('git', args, { cwd: root, encoding: 'utf8' }).trim();
  const write = (file, text) => {
    mkdirSync(dirname(join(root, file)), { recursive: true });
    writeFileSync(join(root, file), text);
  };
  const commit = (message) => {
    git('add', '--all', '--force', '--', '.', ':!.env');
    git('commit', '--quiet', '--message', message);
  };
  git('init', '--quiet');
  git('config', 'core.autocrlf', 'false');
  git('config', 'user.name', 'Test');
  git('config', 'user.email', 'test@example.com');
  write('.gitignore', '.env\n');
  write('.env.example', 'KRONOS_MANAGEMENT_KEY=change-me-local-only\n');
  write('.env', `KRONOS_MANAGEMENT_KEY=${SECRET}\n`);
  write('README.md', 'Set KRONOS_MANAGEMENT_KEY, for example change-me-local-only.\n');
  commit('Start');
  git('update-ref', 'refs/remotes/origin/master', 'HEAD');
  const run = (...args) => {
    const result = spawnSync(process.execPath, [SCRIPT, '--out', out, ...args], { cwd: root, encoding: 'utf8' });
    return { status: result.status, text: result.stdout + result.stderr };
  };
  return { root, out, git, write, commit, run };
}

function refuses(result, expected) {
  assert.equal(result.status, 1, result.text);
  assert.match(result.text, expected);
  assert.ok(!result.text.includes(SECRET), 'the secret was printed');
}

test('writes the committed files and a matching checksum', (t) => {
  const { out, git, run } = repository(t);
  const result = run();
  assert.equal(result.status, 0, result.text);
  const name = `kronos-benchmark-${git('rev-parse', 'HEAD').slice(0, 7)}.zip`;
  const checksum = createHash('sha256').update(readFileSync(join(out, name))).digest('hex');
  assert.equal(readFileSync(join(out, `${name}.sha256`), 'utf8'), `${checksum} *${name}\n`);
  assert.match(result.text, /Files: {3}3\n/);
  refuses(run(), /already exists/);
});

test('only checks with --check', (t) => {
  const { out, run } = repository(t);
  assert.equal(run('--check').status, 0);
  assert.throws(() => readdirSync(out));
});

test('refuses uncommitted work', (t) => {
  const { write, run } = repository(t);
  write('new.txt', 'not committed');
  refuses(run(), /new\.txt/);
});

test('refuses the value of a local secret', (t) => {
  const { write, commit, run } = repository(t);
  write('docs/notes.md', `key: ${SECRET}`);
  commit('Notes');
  refuses(run(), /docs\/notes\.md: contains the value of KRONOS_MANAGEMENT_KEY/);
});

test('refuses a secret that only an earlier unpushed commit contains', (t) => {
  const { write, commit, run } = repository(t);
  write('notes.md', `key: ${SECRET}`);
  commit('Notes');
  write('notes.md', 'nothing');
  commit('Remove');
  refuses(run(), /commit [0-9a-f]{7}: contains the value/);
});

test('refuses a forbidden file that only an earlier unpushed commit contains', (t) => {
  const { git, write, commit, run } = repository(t);
  write('certs/tls.key', 'synthetic');
  commit('Add file');
  git('rm', '--quiet', 'certs/tls.key');
  commit('Remove file');
  refuses(run(), /commit [0-9a-f]{7}: must not be in the repository \(certs\/tls\.key\)/);
});

test('refuses a local secret with characters outside ASCII', (t) => {
  // The last letter ends with the byte A0, which is a space in Latin-1.
  const secret = 'clé-sécrète-voilà';
  const { write, commit, run } = repository(t);
  write('.env', `KRONOS_MANAGEMENT_KEY=${secret}\n`);
  write('notes.md', `key: ${secret}`);
  commit('Notes');
  write('notes.md', 'nothing');
  write('other.md', `key: ${secret}`);
  commit('Move');
  const result = run();
  refuses(result, /^ {2}other\.md: contains the value of KRONOS_MANAGEMENT_KEY/m);
  refuses(result, /commit [0-9a-f]{7}: contains the value of KRONOS_MANAGEMENT_KEY from \.env \(notes\.md\)/);
  assert.ok(!result.text.includes(secret), 'the secret was printed');
});

test('reads the committed content, not the files in the working tree', (t) => {
  const { git, write, commit, run } = repository(t);
  write('notes.md', `key: ${SECRET}`);
  commit('Notes');
  git('update-ref', 'refs/remotes/origin/master', 'HEAD');
  git('update-index', '--assume-unchanged', 'notes.md');
  write('notes.md', 'nothing');
  refuses(run(), /notes\.md: contains the value/);
});

test('refuses common secret patterns', (t) => {
  const { write, commit, run } = repository(t);
  write('a.txt', ['-----BEGIN', 'PRIVATE KEY-----'].join(' '));
  write('b.txt', `AKIA${'A'.repeat(16)}`);
  commit('Files');
  refuses(run(), /a\.txt.*private key[^]*b\.txt.*AWS/);
});

test('refuses files that do not belong in the repository', (t) => {
  const { write, commit, run } = repository(t);
  for (const file of ['sub/.env', '.env.production', 'tls.pem', '.claude/settings.local.json', 'web/dist/a.js']) write(file, 'x');
  commit('Files');
  const result = run();
  for (const file of ['sub/.env', '.env.production', 'tls.pem', '.claude/settings.local.json', 'web/dist/a.js']) {
    refuses(result, new RegExp(`${file.replaceAll('.', '\\.')}: must not be`));
  }
  assert.ok(!result.text.includes('.env.example'));
});

test('refuses attribution in an unpushed commit', (t) => {
  const { write, commit, run } = repository(t);
  write('a.txt', 'a');
  commit('Add a\n\nCo-Authored-By: Someone <someone@example.com>');
  refuses(run(), /mentions Claude or a co-author/);
});
