// Checks the committed project for secrets and packs it for an independent review.
//
//   node .claude/skills/kronos-review/review-archive.mjs            check, then write the ZIP and its checksum
//   node .claude/skills/kronos-review/review-archive.mjs --check    only check
//   ... --out <folder>                                              default: ../kronos-review beside the repository
//
// It changes nothing in the repository, sends nothing, and never prints a secret: only where one was found.
// It reads what Git has stored, for HEAD and for every commit that a push would publish, not the files in the folder.
// It knows the secrets of the local .env and some common patterns. It is no proof that no other secret exists.

import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

const gitBytes = (args, input) => execFileSync('git', args, { input, maxBuffer: 1 << 30 });
const git = (...args) => gitBytes(args).toString('utf8').trimEnd();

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

/**
 * Values of secret-looking names in .env, without the public placeholders of .env.example.
 * Latin-1 keeps every byte as one character, so a value is compared byte for byte, whatever its encoding is.
 */
function localSecrets() {
  const read = (file) =>
    new Map(
      (existsSync(file) ? readFileSync(file, 'latin1') : '')
        .replace(/^\xEF\xBB\xBF/, '')
        .split(/\r?\n/)
        .map((line) => line.match(/^[ \t]*(?:export[ \t]+)?(\w+)[ \t]*=[ \t]*(.*?)[ \t]*$/))
        .filter(Boolean)
        .map(([, name, value]) => [name, value.replace(/^(["'])(.*)\1$/, '$2')]),
    );
  const placeholders = read('.env.example');
  return [...read('.env')].filter(
    ([name, value]) =>
      /KEY|TOKEN|SECRET|PASSWORD/i.test(name) && value.length >= 8 && placeholders.get(name) !== value,
  );
}

/** All files of HEAD, as { path, id }. */
function filesOfHead() {
  return git('ls-tree', '-r', '-z', 'HEAD')
    .split('\0')
    .filter(Boolean)
    .map((line) => line.match(/^\d+ \w+ (\w+)\t([^]+)$/))
    .map(([, id, path]) => ({ path, id }));
}

/** Files that one commit adds or changes, as { path, id }. Merges are compared with each parent. */
function filesOfCommit(commit) {
  const fields = git('diff-tree', '-r', '-m', '-z', '--root', '--no-commit-id', '--no-renames', '--diff-filter=d', commit).split('\0');
  const files = [];
  for (let i = 0; i + 1 < fields.length; i += 2) files.push({ id: fields[i].split(' ')[3], path: fields[i + 1] });
  return files;
}

/** Contents of stored files by ID, each byte as one character. */
function readBlobs(ids) {
  const unique = [...new Set(ids)];
  const output = gitBytes(['cat-file', '--batch'], unique.join('\n') + '\n');
  const contents = new Map();
  let position = 0;
  for (const id of unique) {
    const end = output.indexOf(10, position);
    const [, type, size] = output.toString('latin1', position, end).split(' ');
    if (type !== 'blob') throw new Error(`Git has no file content for ${id}`);
    contents.set(id, output.toString('latin1', end + 1, end + 1 + Number(size)));
    position = end + 1 + Number(size) + 1;
  }
  return contents;
}

function findProblems(files, commits, secrets) {
  const secretsIn = (text) => [
    ...secrets.filter(([, value]) => text.includes(value)).map(([name]) => `contains the value of ${name} from .env`),
    ...Object.entries(PATTERNS)
      .filter(([, pattern]) => pattern.test(text))
      .map(([name]) => `looks like it contains a secret (${name})`),
  ];
  const changes = commits.map((commit) => ({ commit, files: filesOfCommit(commit) }));
  const contents = readBlobs([...files, ...changes.flatMap((change) => change.files)].map((file) => file.id));
  const problemsOf = ({ path, id }) => [
    ...(FORBIDDEN_PATHS.some((pattern) => pattern.test(path)) ? ['must not be in the repository'] : []),
    ...secretsIn(contents.get(id)),
  ];

  const problems = files.flatMap((file) => problemsOf(file).map((problem) => `${file.path}: ${problem}`));
  // A push publishes every commit, so a file or secret that a later commit removed still counts.
  for (const change of changes) {
    const place = `commit ${change.commit.slice(0, 7)}`;
    for (const file of change.files) problems.push(...problemsOf(file).map((problem) => `${place}: ${problem} (${file.path})`));
    const message = gitBytes(['cat-file', 'commit', change.commit]).toString('latin1');
    problems.push(...secretsIn(message).map((problem) => `${place}: ${problem} (message)`));
    if (/claude|co-authored-by/i.test(git('show', '--no-patch', '--format=%an %ae %B', change.commit))) {
      problems.push(`${place}: the message or author mentions Claude or a co-author`);
    }
  }
  return [...new Set(problems)];
}

/** The commits that a push to origin/master would publish. */
function unpushedCommits() {
  if (git('branch', '--remotes', '--list', 'origin/master')) return git('rev-list', 'origin/master..HEAD').split('\n').filter(Boolean);
  console.log('Note: origin/master is unknown here, so unpushed commits were not checked.');
  return [];
}

function main() {
  const args = process.argv.slice(2);
  const checkOnly = args.includes('--check');
  process.chdir(git('rev-parse', '--show-toplevel'));

  const changes = git('status', '--porcelain');
  if (changes) return fail('The archive holds only committed files. Commit or set aside these first:', changes.split('\n'));

  const commit = git('rev-parse', 'HEAD');
  const files = filesOfHead();
  const commits = unpushedCommits();
  const secrets = localSecrets();
  const problems = findProblems(files, commits, secrets);
  if (problems.length) return fail('Not safe to share:', problems);
  console.log(
    `Checked ${files.length} files and ${commits.length} unpushed commit(s): ${secrets.length} local secret(s) and ` +
      `${Object.keys(PATTERNS).length} common patterns, none found.`,
  );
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
