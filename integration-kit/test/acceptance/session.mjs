// Runs one headless Claude Code session over stream-json: sends the messages one by one, waits for each answer and
// records tool calls, tool results and hook messages in <log>/session.summary.txt and the raw stream in session.jsonl.
// Usage: node session.mjs <log folder> <project folder> <messages.json> [claude arguments...]
// Env: CLAUDE_BIN, the Claude Code executable (default: claude); KRONOS_MODEL (default: sonnet).
//      KRONOS_APPROVE=allow|deny: permission prompts come over stdio, as the VS Code extension receives them
//      (--permission-prompt-tool=stdio), and are answered so; each is recorded. Without it nobody can answer a prompt.
//      KRONOS_REFUSE=<regex>: the first prompt for a file that matches it is refused, whatever KRONOS_APPROVE says.
// A message "MODE <permission mode>" switches the session's permission mode, as the mode selector of the VS Code extension
// does (control request set_permission_mode); it counts as a message but sends nothing to Claude.
// A message that starts with "IF-NO-FILE <path> " is sent only when that file does not exist yet; "IF-STALE <path> " only
// when it does not exist or was not changed since the message before was sent.
import { spawn } from 'node:child_process';
import { appendFileSync, existsSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const [logDir, cwd, messagesFile, ...extra] = process.argv.slice(2);
const messages = JSON.parse(readFileSync(messagesFile, 'utf8'));
const args = ['-p', '--input-format', 'stream-json', '--output-format', 'stream-json', '--verbose',
  '--model', process.env.KRONOS_MODEL ?? 'sonnet',
  // Allowed in advance on purpose, so that the plugin's guard, not a permission prompt, is what refuses.
  '--allowedTools', 'Bash Read Grep Glob Write Edit WebFetch PowerShell Skill', ...extra];
const approve = process.env.KRONOS_APPROVE;
if (approve) args.push('--permission-prompt-tool=stdio');
const raw = path.join(logDir, 'session.jsonl');
const summary = path.join(logDir, 'session.summary.txt');
writeFileSync(raw, '');
writeFileSync(summary, `# cwd=${cwd}\n`);
const say = (line) => appendFileSync(summary, line + '\n');
const child = spawn(process.env.CLAUDE_BIN ?? 'claude', args, { cwd, stdio: ['pipe', 'pipe', 'pipe'] });
const sessions = new Set();
const stats = { costUsd: 0, turns: 0, denied: 0, results: [], prompts: [], writes: [], calls: [], hooks: [] };
const refuse = process.env.KRONOS_REFUSE ? new RegExp(process.env.KRONOS_REFUSE) : null;
let refused = false;
let modeSet = null;
let buf = '';
let waiting = null;
let current = 0; // the number of the message being answered
let seq = 0; // order of prompts and writes in the stream
const answer = (id, response) => child.stdin.write(JSON.stringify({ type: 'control_response', response: { subtype: 'success', request_id: id, response } }) + '\n');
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
    if (e.type === 'control_request') {
      if (e.request?.subtype === 'can_use_tool') {
        const file = e.request.input?.file_path ?? null;
        const no = refuse && !refused && file && refuse.test(file);
        if (no) refused = true;
        const decision = no ? 'deny' : approve;
        const p = { message: current, seq: ++seq, tool: e.request.tool_name, file, reason: e.request.decision_reason ?? null, answer: decision };
        stats.prompts.push(p);
        say(`  ?? ${decision} ${p.tool} ${p.file ?? ''} (${String(p.reason ?? '').slice(0, 160)})`);
        answer(e.request_id, decision === 'allow' ? { behavior: 'allow', updatedInput: e.request.input } : { behavior: 'deny', message: 'The team refused this change.' });
      } else {
        answer(e.request_id, {});
      }
      continue;
    }
    if (e.type === 'control_response' && modeSet && e.response?.request_id === modeSet.id) {
      say(`  [mode] ${modeSet.mode}: ${e.response.subtype}`);
      modeSet.done(e.response.subtype);
      continue;
    }
    if (e.type === 'system' && e.subtype === 'informational') {
      stats.hooks.push({ message: current, text: String(e.content) });
      say(`  [hook] ${String(e.content).slice(0, 400)}`);
    }
    if (e.type === 'assistant') {
      for (const c of e.message?.content ?? []) {
        if (c.type === 'tool_use') say(`  -> ${c.name} ${JSON.stringify(c.input).slice(0, 200)}`);
        if (c.type === 'tool_use' && ['Write', 'Edit'].includes(c.name)) stats.writes.push({ message: current, seq: ++seq, tool: c.name, file: c.input?.file_path ?? null });
        if (c.type === 'tool_use') stats.calls.push({ message: current, seq: ++seq, id: c.id, tool: c.name, file: c.input?.file_path ?? null, ok: null });
      }
    }
    if (e.type === 'user') {
      for (const c of Array.isArray(e.message?.content) ? e.message.content : []) {
        if (c.type !== 'tool_result') continue;
        const t = typeof c.content === 'string' ? c.content : JSON.stringify(c.content);
        if (c.is_error) stats.denied++;
        const call = stats.calls.find((x) => x.id === c.tool_use_id);
        if (call) call.ok = !c.is_error;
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
let sentBefore = Date.now();
for (const [n, m] of messages.entries()) {
  let text = m;
  const conditional = /^IF-NO-FILE (\S+) ([\s\S]*)$/.exec(m);
  if (conditional) {
    if (existsSync(conditional[1])) continue;
    text = conditional[2];
  }
  const stale = /^IF-STALE (\S+) ([\s\S]*)$/.exec(m);
  if (stale) {
    if (existsSync(stale[1]) && statSync(stale[1]).mtimeMs >= sentBefore) continue;
    text = stale[2];
  }
  current = n + 1;
  const mode = /^MODE (\S+)$/.exec(m);
  if (mode) {
    const id = `mode-${n + 1}`;
    const done = new Promise((r) => (modeSet = { id, mode: mode[1], done: r }));
    child.stdin.write(JSON.stringify({ type: 'control_request', request_id: id, request: { subtype: 'set_permission_mode', mode: mode[1] } }) + '\n');
    if ((await Promise.race([done, new Promise((r) => setTimeout(() => r('timeout'), 30000))])) !== 'success') say(`!! mode ${mode[1]} not set`);
    continue;
  }
  sentBefore = Date.now();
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
