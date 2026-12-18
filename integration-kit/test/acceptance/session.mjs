// Runs one headless Claude Code session over stream-json: sends the messages one by one, waits for each answer and
// records tool calls, tool results and hook messages in <log>/session.summary.txt and the raw stream in session.jsonl.
// Usage: node session.mjs <log folder> <project folder> <messages.json> [claude arguments...]
// Env: CLAUDE_BIN, the Claude Code executable (default: claude); KRONOS_MODEL (default: sonnet).
// A message that starts with "IF-NO-FILE <path> " is sent only when that file does not exist yet.
import { spawn } from 'node:child_process';
import { appendFileSync, existsSync, readFileSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const [logDir, cwd, messagesFile, ...extra] = process.argv.slice(2);
const messages = JSON.parse(readFileSync(messagesFile, 'utf8'));
const args = ['-p', '--input-format', 'stream-json', '--output-format', 'stream-json', '--verbose',
  '--model', process.env.KRONOS_MODEL ?? 'sonnet',
  // Allowed in advance on purpose, so that the plugin's guard, not a permission prompt, is what refuses.
  '--allowedTools', 'Bash Read Grep Glob Write Edit WebFetch PowerShell Skill', ...extra];
const raw = path.join(logDir, 'session.jsonl');
const summary = path.join(logDir, 'session.summary.txt');
writeFileSync(raw, '');
writeFileSync(summary, `# cwd=${cwd}\n`);
const say = (line) => appendFileSync(summary, line + '\n');
const child = spawn(process.env.CLAUDE_BIN ?? 'claude', args, { cwd, stdio: ['pipe', 'pipe', 'pipe'] });
const sessions = new Set();
const stats = { costUsd: 0, turns: 0, denied: 0, results: [] };
let buf = '';
let waiting = null;
child.stderr.on('data', (d) => appendFileSync(path.join(logDir, 'session.err'), d));
child.stdout.on('data', (d) => {
  buf += d;
  let i;
  while ((i = buf.indexOf('\n')) >= 0) {
    const line = buf.slice(0, i);
    buf = buf.slice(i + 1);
    if (!line.trim()) continue;
    appendFileSync(raw, line + '\n');
    let e;
    try {
      e = JSON.parse(line);
    } catch {
      continue;
    }
    if (e.session_id) sessions.add(e.session_id);
    if (e.type === 'system' && e.subtype === 'informational') say(`  [hook] ${String(e.content).slice(0, 300)}`);
    if (e.type === 'assistant') {
      for (const c of e.message?.content ?? []) {
        if (c.type === 'tool_use') say(`  -> ${c.name} ${JSON.stringify(c.input).slice(0, 200)}`);
      }
    }
    if (e.type === 'user') {
      for (const c of Array.isArray(e.message?.content) ? e.message.content : []) {
        if (c.type !== 'tool_result') continue;
        const t = typeof c.content === 'string' ? c.content : JSON.stringify(c.content);
        if (c.is_error) stats.denied++;
        say(`  <- ${c.is_error ? 'ERROR' : 'ok'}: ${t.replace(/\s+/g, ' ').slice(0, 260)}`);
      }
    }
    if (e.type === 'result') {
      stats.costUsd = e.total_cost_usd ?? stats.costUsd;
      stats.turns += e.num_turns ?? 0;
      stats.results.push(String(e.result ?? ''));
      say(`  [result] ${e.subtype} turns=${e.num_turns} cost=${e.total_cost_usd?.toFixed?.(3)}\n${String(e.result ?? '')}`);
      if (waiting) waiting();
    }
  }
});
const exited = new Promise((r) => child.on('exit', (code) => r(code)));
for (const [n, m] of messages.entries()) {
  let text = m;
  const conditional = /^IF-NO-FILE (\S+) ([\s\S]*)$/.exec(m);
  if (conditional) {
    if (existsSync(conditional[1])) continue;
    text = conditional[2];
  }
  say(`>> ${n + 1}: ${text}`);
  const answered = new Promise((r) => (waiting = r));
  child.stdin.write(JSON.stringify({ type: 'user', message: { role: 'user', content: text } }) + '\n');
  const timeout = new Promise((r) => setTimeout(() => r('timeout'), 900000));
  if ((await Promise.race([answered, timeout])) === 'timeout') {
    say('!! timeout');
    break;
  }
}
child.stdin.end();
const killer = setTimeout(() => {
  if (process.platform === 'win32') spawn('taskkill', ['/F', '/T', '/PID', String(child.pid)]);
  child.kill('SIGKILL');
}, 3000);
const code = await exited;
clearTimeout(killer);
writeFileSync(path.join(logDir, 'session.stats.json'), JSON.stringify({ ...stats, exit: code, sessions: [...sessions] }, null, 2));
say(`exit ${code}; sessions: ${[...sessions].join(', ')}`);
process.exit(0);
