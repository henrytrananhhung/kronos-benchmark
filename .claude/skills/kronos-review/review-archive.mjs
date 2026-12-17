// Checks the committed project for secrets and packs it for an independent review.
//
//   node .claude/skills/kronos-review/review-archive.mjs            check, then write the ZIP and its checksum
//   node .claude/skills/kronos-review/review-archive.mjs --check    only check
//   ... --out <folder>                                              default: ../kronos-review beside the repository
//
// It changes nothing in the repository, sends nothing, and never prints a secret: only where one was found.
// It knows the secrets of the local .env and some common patterns. It is no proof that no other secret exists.

import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

const git = (...args) => execFileSync('git', args, { encoding: 'utf8', maxBuffer: 1 << 30 }).trimEnd();

const FORBIDDEN_PATHS = [
  /(^|\/)\.env(\.(?!example$)[^/]*)?$/,
  /\.(pem|key|p12|pfx|jks|keystore)$/i,
  /(^|\/)settings\.local\.json$/,
  /(^|\/)(node_modules|build|out|dist|\.gradle|\.angular|\.idea|__pycache__)\//,
];

const PATTERNS = {
  'private key': /-----BEGIN [A-Z ]*PRIVATE KEY-----/,
  'AWS access key': /\bAKIA[0-9A-Z]{16}\b/,
  'GitHub token': /\b(gh[pousr]_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{40})/,
  'Google API key': /\bAIza[0-9A-Za-z_-]{35}/,
  'Anthropic key': /\bsk-ant-[A-Za-z0-9_-]{20}/,
  'Slack token': /\bxox[abprs]-[A-Za-z0-9-]{10}/,
  'JSON Web Token': /\beyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}\./,
};

/** Values of secret-looking names in .env, without the public placeholders of .env.example. */
function localSecrets() {
  const read = (file) =>
    new Map(
      (existsSync(file) ? readFileSync(file, 'utf8') : '')
        .split(/\r?\n/)
        .map((line) => line.match(/^\s*(?:export\s+)?(\w+)\s*=\s*(.*?)\s*$/))
        .filter(Boolean)
        .map(([, name, value]) => [name, value.replace(/^(["'])(.*)\1$/, '$2')]),
    );
  const placeholders = read('.env.example');
  return [...read('.env')].filter(
    ([name, value]) =>
      /KEY|TOKEN|SECRET|PASSWORD/i.test(name) && value.length >= 8 && placeholders.get(name) !== value,
  );
}

function findProblems(files, secrets) {
  const problems = [];
  const scan = (text, place) => {
    for (const [name, value] of secrets) {
      if (text.includes(value)) problems.push(`${place}: contains the value of ${name} from .env`);
    }
    for (const [name, pattern] of Object.entries(PATTERNS)) {
      if (pattern.test(text)) problems.push(`${place}: looks like it contains a secret (${name})`);
    }
  };

  for (const file of files) {
    if (FORBIDDEN_PATHS.some((pattern) => pattern.test(file))) problems.push(`${file}: must not be in the repository`);
    scan(readFileSync(file, 'latin1'), file);
  }

  // A push publishes every commit, so a secret that a later commit removed still counts.
  if (git('branch', '--remotes', '--list', 'origin/master')) {
    for (const commit of git('rev-list', 'origin/master..HEAD').split('\n').filter(Boolean)) {
      const place = `commit ${commit.slice(0, 7)}`;
      scan(git('show', '--format=%B', '--text', commit), place);
      if (/claude|co-authored-by/i.test(git('show', '--no-patch', '--format=%an %ae %B', commit))) {
        problems.push(`${place}: the message or author mentions Claude or a co-author`);
      }
    }
  } else {
    console.log('Note: origin/master is unknown here, so unpushed commits were not checked.');
  }
  return problems;
}

function main() {
  const args = process.argv.slice(2);
  const checkOnly = args.includes('--check');
  process.chdir(git('rev-parse', '--show-toplevel'));

  const changes = git('status', '--porcelain');
  if (changes) return fail('The archive holds only committed files. Commit or set aside these first:', changes.split('\n'));

  const commit = git('rev-parse', 'HEAD');
  const files = git('-c', 'core.quotePath=false', 'ls-tree', '-r', '--name-only', 'HEAD').split('\n');
  const secrets = localSecrets();
  const problems = findProblems(files, secrets);
  if (problems.length) return fail('Not safe to share:', problems);
  console.log(`Checked ${files.length} files: ${secrets.length} local secret(s) and ${Object.keys(PATTERNS).length} common patterns, none found.`);
  if (checkOnly) return;

  const folder = resolve(args.includes('--out') ? args[args.indexOf('--out') + 1] : '../kronos-review');
  const name = `kronos-benchmark-${commit.slice(0, 7)}.zip`;
  const archive = join(folder, name);
  if (existsSync(archive)) return fail('This archive already exists. Nothing was replaced:', [archive]);

  mkdirSync(folder, { recursive: true });
  git('archive', '--format=zip', '--prefix=kronos-benchmark/', `--output=${archive}`, 'HEAD');
  const content = readFileSync(archive);
  const checksum = createHash('sha256').update(content).digest('hex');
  writeFileSync(`${archive}.sha256`, `${checksum} *${name}\n`);

  console.log(`Commit:  ${commit}\nArchive: ${archive}\nFiles:   ${files.length}\nBytes:   ${content.length}\nSHA-256: ${checksum}`);
}

function fail(title, lines) {
  console.error([title, ...lines.map((line) => `  ${line}`)].join('\n'));
  process.exitCode = 1;
}

main();
