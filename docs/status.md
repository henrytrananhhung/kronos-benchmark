# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | Phase 7 (Google Cloud prototype), **Checkpoint E (application roles, participant access, required monitoring) under way locally since 2026-12-22: E1 dropped by the owner, E2 (application roles, decision 106), E3 (participant access, decision 107) and E4 (required monitoring and the official record, decision 108) committed locally on 2026-12-23 and not pushed; **deployed on Google Cloud the same day with participant management on (M1 to M9), live checks with real participants open**, see [below](#checkpoint-e-on-google-cloud-2026-12-23); the owner accepted the local implementation the same day, and local development of Checkpoint E is closed after the [closure review](#checkpoint-e-closure-review-2026-12-23)**, see [E2](#checkpoint-e2-application-roles-decision-106-2026-12-23), [E3](#checkpoint-e3-participant-access-decision-107-2026-12-23) and [E4](#checkpoint-e4-required-monitoring-and-the-official-record-decision-108-2026-12-23); **Checkpoints C and D (infrastructure monitoring, decision 104) deployed for the administrator on 2026-12-20 and pushed; the platform was left active for the owner's manual checks**, see [below](#deployed-checkpoints-c-and-d-2026-12-20); **decision 103 (evaluation, report, application sharing, busy state) deployed on 2026-12-20 for the administrator and pushed**, see [below](#deployed-decision-103-2026-12-20); **Checkpoint B approved by the owner on 2026-12-20 on its local verification and deployed the same day, for the administrator only; participant checks open**, see [below](#phase-7-checkpoint-b-2026-12-20). **Checkpoint A accepted by the owner on 2026-12-19 on its local verification and committed locally; administrator-only prototype deployed and verified the same day** in the new project `kronos-benchmark-2026`, see [deployed](#deployed-2026-12-19). Phase 5 finished and accepted on 2026-12-17 |
| **Approved and pushed** | Phases 0 to 5 with the corrections after it, on `master`. The owner approved the push on 2026-12-17. The Integration Kit, the plugin P1 to P6 and plugin 0.1.1 (22 commits, `3313135` to `bf31cc1`), pushed on 2026-12-18 after the owner's pre-push review; plugin 0.1.2 (`67402c6`, `038dbdc`), pushed the same day after its checks; plugin 0.1.3 and 0.2.0 with their status (`88069c4`, `8f8f25b`, `ccca02d`, `0189b23`), pushed on 2026-12-18 with the owner's approval after the pre-push checks; plugin 0.3.0 with its status (`a374a1f`, `58fe44e`), pushed on 2026-12-19 with the owner's approval after the pre-push checks; Phase 7 Checkpoints A and B and decision 103 (`0d950f5` to `ce5d04d`), pushed on 2026-12-20 with the owner's approval as a normal fast-forward after the pre-push review; Checkpoints C and D (`b12b390` and this status), pushed the same day the same way; decision 105 (`a129ae3`) is on `origin/master`: Git records the remote reference as updated by a push on 2026-12-21 15:26 (+07:00), and `git ls-remote` confirmed it on 2026-12-23. The inventory of that day found it deployed |
| **Not approved** | Phase 6 (full qualification): a plan comes first. Phase 7: no participants before the live checks of B pass; no official benchmark yet. Further pushes need the owner's approval |
| **Current task** | Claude Code plugin that replaces the kit ZIP (decision 89). Plan approved by the owner on 2026-12-18. P1 and P2 accepted. P3 and P4 accepted, including the portal's preview change (decision 91). P5 (Windows acceptance) accepted on 2026-12-18; the no-login classification reconciled with the contract (decision 92). P6 accepted on 2026-12-18: **plugin 0.1.0 published** in the private repository `kronos-claude-plugin` and installed from it on Windows, see [below](#p6-published-release-2026-12-18). **Plugin 0.1.1 prepared** on 2026-12-18 after a cross-platform review (fixes 1 to 4, decision 93), then with the macOS path-identity fix (decision 94) and, as a separate Kronos change, `host.docker.internal` on Linux (decision 95); built and checked from a clean checkout on Windows and Linux, see [below](#plugin-011-prepared-2026-12-18). **Plugin 0.1.1 published** on 2026-12-18 with the owner's approval and upgraded from 0.1.0 through GitHub, see [below](#plugin-011-published-2026-12-18). **Plugin 0.1.2 prepared** on 2026-12-18: guidance for `http://` and `https://` addresses in the portal and the plugin (decision 96), verified with an integration trial over HTTPS, see [below](#plugin-012-prepared-2026-12-18). **Plugin 0.1.2 published** on 2026-12-18 with the owner's approval and upgraded from 0.1.1 through GitHub, see [below](#plugin-012-published-2026-12-18). **Plugin 0.1.3 published** on 2026-12-18 with the owner's approval: a command typed in the VS Code panel starts protection (decision 97); its Kronos commit `88069c4` was pushed with 0.2.0, see [below](#plugin-013-typed-in-vs-code-2026-12-18). **Plugin 0.2.0 implemented** on 2026-12-18 with the owner's approval: `/kronos:implement` (decision 98), verified with three complete workflows and integration trials, see [below](#plugin-020-kronosimplement-2026-12-18). **Plugin 0.2.0 published** on 2026-12-18 for controlled testing, upgraded from 0.1.3 through GitHub, and the four Kronos commits pushed, see [below](#plugin-020-published-2026-12-18). **The distribution repository is public**, not private as planned: the owner decides. **Plugin 0.3.0 prepared** on 2026-12-19 with the owner's approval (decision 99): plan approval, Claude Code's permission modes, refused changes, `/kronos:exit`; verified with unit tests on three platforms and one live lifecycle acceptance, see [below](#plugin-030-plan-modes-refusals-and-exit-2026-12-19). **Plugin 0.3.0 published** on 2026-12-19 for controlled use, with `dontAsk` kept conservative, upgraded from 0.2.0 through GitHub in an isolated profile, and its two Kronos commits pushed, see [below](#plugin-030-published-2026-12-19). P7 is not approved. **Execution and cleanup (decision 100)** implemented on 2026-12-19 with the owner's approval and pushed after the pre-push checks, which the owner accepted on 2026-12-19 in place of a further independent review, see [below](#execution-and-cleanup-decision-100-2026-12-19) |
| **Next task** | The live checks of Checkpoint E that need people or the parking project: an administrator adds and removes a participant in Admin → Access; a runner and a viewer sign in; an official run with its evidence. Not approved: a push, any other permission than variant A, changes in the parking project. Still open: the owner's manual checks, steps 3 to 10 of the [live verification of C and D](#live-verification-of-c-and-d) and that [of Checkpoint B](#remaining-live-verification). Then `platform.sh deactivate` |
| **Uncommitted work** | None. E2, E3, E4 and the closure review are committed locally, not pushed |

Whether everything is pushed: `git fetch`, then `git log --oneline origin/master..HEAD` shows nothing. The commits of the
Integration Kit, P1 to P6 and plugin 0.1.1 were pushed to the public `kronos-benchmark` repository on 2026-12-18 with the
owner's approval, as a normal fast-forward (`b025813..bf31cc1`), after a pre-push review. That review found no credentials,
personal paths, local evidence or unintended files, and checked the build and tests from a fresh clone and the published
0.1.1 digest. Later commits were pushed the same way after their checks, the last on 2026-12-19 (`d5e9c96..58fe44e`,
plugin 0.3.0). Phase 7 Checkpoints A and B and decision 103 followed on 2026-12-20, from `b559bd1`, after a pre-push review of
the outgoing commits. The pushed commits include the plugin's full source, so the source is public. Installing it uses
the plugin's separate distribution repository, which holds releases 0.1.0 to 0.1.3, 0.2.0 and 0.3.0 (each pushed with the owner's approval).
That repository was created private, but GitHub reported it **public** when the 0.2.0 release was checked; see
[Plugin 0.2.0 published](#plugin-020-published-2026-12-18).
The two commits of plugin 0.1.2 (`67402c6`, `038dbdc`) were pushed on 2026-12-18 with the owner's approval after the same
checks (`f3b4b82..038dbdc`, normal fast-forward); this status update came afterwards.
Decision 105 (`a129ae3`) reached `origin/master` by a push on 2026-12-21; this file said "not pushed" until 2026-12-23,
when `git rev-parse origin/master`, the reflog of the remote reference and `git ls-remote origin master` all showed `a129ae3`.

## Claude Code plugin

Plan approved 2026-12-18 (decision 89). One plugin with the skill `integrate`, a `check` skill, a guard hook and a
validation hook; no MCP server or subagents. After P1 the owner chose option 1 for the blocker: plugin-wide hooks that
enforce only in a session in which the participant typed `/kronos:integrate` or `/kronos:check`. Phases, each approved on its own:

- **P1** mechanics check;
- **P2** a Gradle build that replaces the ZIP, with skill texts that classify capabilities as Standard, Compatible,
  Missing or Unsupported;
- **P3** guard, as plugin-wide hooks gated per session and project (decision 90);
- **P4** validation through `POST /api/previews` (decision 91) with a `kronos-validation.json` that only the hook writes, bound to the
  file by SHA-256;
- **P5** Windows acceptance with the mock cases, the parking project, unsupported variants and rule violations,
  including an import through the portal UI;
- **P6** the distribution repository `kronos-claude-plugin` (created private; public since 2026-12-18, see the 0.2.0 release);
- **P7** macOS, Linux and a real integration by a teammate who does not know Kronos.

The plugin is not ready for team distribution before P7.

### P1 results (2026-12-18)

Claude Code **2.1.351** (the binary of the VS Code extension; `claude` is not on PATH here), Node **24.22.3**, Windows 11.
A disposable plugin in the session's scratchpad, outside this repository, installed from a local directory marketplace
at local scope in a fake participant repository with fake secrets. Headless sessions with `--model sonnet`; tools were
pre-allowed, so every refusal came from the hook. The probe, runners and logs are in `local-data/plugin-p1/`, which Git
ignores. The marketplace, the plugin, its cache and the entries in `~/.claude/settings.json` were removed afterwards, and
the settings file is byte-identical to its backup.

| Capability | Result |
|---|---|
| `plugin validate --strict` | Plugin passes; skill frontmatter hooks are listed as `skillHooks`. The marketplace needs a `description`. An unknown key in `plugin.json` fails `--strict`, so compatibility data needs its own `release.json` |
| Install, configure, update | `marketplace add` of a folder, `install --scope local`, `configure --values-stdin`: work. Options are stored in the **user** settings (`pluginConfigs`). A version bump is delivered by `plugin update` (0.0.1 → 0.0.2 → 0.0.3). A folder marketplace is read in place |
| `--plugin-dir` | Loads skills and hooks, but no `userConfig`: `${user_config.*}` stays unfilled |
| Skill hooks: when active | Not before the skill, not in a new session. Active after it **for the rest of the session**, also for unrelated requests and after `/compact`. Gone after `/clear` and **gone after `--resume`**, although the resumed conversation still holds the skill's instructions. The CLI says the same ("after the skill runs, for the rest of the session") |
| Tool blocking | Bash and PowerShell denied by the hook although pre-allowed. `disallowed-tools` removes WebFetch entirely |
| Failure | Hook crash with `onFailure: "block"`: blocked. Node missing from PATH: every call blocked ("Executable not found"). Hook crash **without** `onFailure`: the call ran (fails open) |
| `updatedInput` | Works. Grep with `output_mode: content` returned only file names. It replaces the whole input |
| PostToolUse | Fires on Write, Edit and Read of the configuration. `additionalContext` reaches Claude (nonces quoted). The `check` skill validates by reading the file |
| Plugin options in hooks | **Blocker, see below.** Plugin-level hooks (`hooks/hooks.json`) receive `CLAUDE_PLUGIN_OPTION_OUTPUT_DIR` and `…_PORTAL_URL`. Skill frontmatter hooks receive neither, and `${user_config.*}` in their exec-form `args` is not substituted, against the documentation. Skill text is substituted correctly |
| Output folder cannot reach source files | Refused, live and in unit tests: traversal (`../`, mixed separators), other names, 8.3 short names, trailing dots, alternate data streams, a hard link to a source file (`nlink > 1`), a junction as output folder, a junction higher up its path, an output folder that is or contains the project or holds other files. A file symlink: refused on Linux; Windows does not allow creating one without Developer Mode, so untested on Windows. `git status` of the fake repository unchanged |
| No unapproved host | Unit tests (Windows and Linux) and live through the hook: 301, 302, 307, 308 refused, never followed; the second server received nothing; the evidence says "not checked". Origin compared exactly (case, slash, default port); `http` only to loopback; no login in the URL; a missing `portal_url` sends nothing |
| Reads | Outside the project and plugin refused (`~/.claude/settings.json`, this repository). Plugin files readable. `.env` refused by name; `application.yml` with a fake password refused with "line 7", no value. The two planted secret values appear in no log and no transcript |
| Grep and secrets | Without the guard, a directory-wide Grep skips `.env`, but `glob: ".env"` finds it. With the guard, the added exclusion globs hide it and `path: .env` is refused. A pattern can still test whether a guessed value occurs (file name only), so content can be probed one guess at a time: **best-effort** |
| `/api/contract` ZIP | Read with `Buffer` and `zlib.inflateRawSync` only (27 entries, deflated); the schema's SHA-256 equals the repository file |
| `/api/previews` | Issues have `severity, location, message, hint, missing, error`; "saveable" = every error has `missing`, as planned |
| Line endings | A clone with `core.autocrlf=true` changes the schema's SHA-256; `* -text` in `.gitattributes` keeps it. The distribution repository needs that file. Shown with Git; a clone made by Claude Code itself is untested |
| Node.js | Schedule from `nodejs/Release`: 22 ends 2027-04-30, 24 is in maintenance until 2028-04-30, 26 is active LTS. Minimum 24 confirmed. Linux tests ran in `node:24.22.3-bookworm-slim` (`sha256:873f586f…b34530`) |

**Enforced** (at the level of Claude Code's tool calls, while the hooks are active):

- the tool allow-list;
- writes only to the two files in the folder;
- no shell, so no commits and no runs;
- reads only inside the project and the plugin;
- secret files by name;
- Grep without content;
- Read refused on secret patterns;
- the destination and no redirects;
- the evidence file written only by the hook.

**Best-effort:**

- secret detection is pattern-based;
- probing Grep;
- the time between the check and the write;
- DNS changes between check and connection;
- anything after `/clear` or `--resume`;
- the classification and evidence in the findings, which are instructions only.

Hooks are not a sandbox.

**Blocker, decided by the owner after P1: option 1.** the approved design needs the configured `output_dir`
and `portal_url` inside the skill hooks, and 2.1.351 does not provide them there. Options:

1. **Plugin-level hooks, gated per session.** A plugin-level `UserPromptSubmit` hook sees the user's own prompt
   `/<plugin>:integrate` (shown: `promptStartsWithSkill true`), has the options and `CLAUDE_PLUGIN_DATA`, and records the
   session. Plugin-level PreToolUse and PostToolUse hooks enforce only for recorded sessions. This also closes the
   `--resume` gap, because the session ID stays the same. The cost: a small Node process for every tool call in every
   session of the project where the plugin is enabled.
2. Skill hooks read the options from Claude Code's settings file. Its layout is undocumented, so this would break
   without notice. Not recommended.
3. A project file `.kronos/plugin.json`, written by the participant, instead of `userConfig`. Simple, but options are no
   longer in `/plugin configure`, and Claude must be stopped from writing that file.
4. Report the gap to Anthropic and wait. P2 can start meanwhile, because the build and texts do not depend on it.

**Plan changes:**

- the blocker above;
- README: guarded only until `/clear` or resume. With option 1 the resume gap disappears;
- `onFailure: "block"` on every hook;
- `release.json` next to `plugin.json`;
- a `description` in `marketplace.json`;
- `.gitattributes` with `* -text` in the distribution repository;
- the path tests must expect platform-specific results (on Linux a backslash is part of a name and is refused);
- `--plugin-dir` is not enough for tests that need options; tests use a local marketplace.

**Not tested in P1:**

- interactive sessions, including the trust and permission prompts when reading plugin files and the `/plugin`
  configure dialog;
- macOS;
- a file symlink on Windows;
- `once:`;
- a clone made by Claude Code with CRLF settings;
- the time a hook adds to each call;
- `claude plugin eval`.

### P2 results (2026-12-18)

`./gradlew kronosPlugin` writes `build/kronos-marketplace/`: the whole distribution repository, 39 files, 208 KB, every
file LF only. The ZIP task `integrationKit` is gone; the kit's texts moved with `git mv`, so their history stays.

| Built path | Source |
|---|---|
| `README.md`, `.gitattributes` (`* -text`), `.claude-plugin/marketplace.json` | `integration-kit/distribution/` (`gitattributes` is renamed by the build, so it does not apply to this repository) |
| `plugins/kronos/.claude-plugin/plugin.json` | `integration-kit/.claude-plugin/`: version 0.1.0, Claude Code `>=2.1.351`, settings `output_dir` (folder, required) and `portal_url` (no default) |
| `plugins/kronos/README.md` | `integration-kit/README.md`, for participants: prerequisites, install over HTTPS, settings, run, import unchanged, limits, update |
| `plugins/kronos/release.json` | Written by the build: plugin version, `configurationSpecVersions` `["1"]`, the Kronos sources (last commit of the plugin's sources, "with uncommitted changes" when the tree differs), SHA-256 of both schemas, minimum Claude Code and Node.js 24 |
| `skills/integrate/SKILL.md`, `CAPABILITIES.md`, `VALIDATION.md` | The kit's tested texts, plus standard-first classification (Standard, Compatible, Missing, Unsupported) and the seven validation levels |
| `skills/check/SKILL.md` | New: reads the configuration and reports Kronos's result; until P4 it says that Kronos has not checked anything |
| `skills/integrate/contract/`, `skills/integrate/docs/` | The contract and the two participant guides, unchanged; links that leave the plugin become plain text |

Both skills start only when the participant types them (`disable-model-invocation`), allow Read, Grep and Glob, and
remove WebFetch, WebSearch, Agent and NotebookEdit. **There are no hooks yet** (P3), so the README promises no
protection beyond Claude's instructions and the participant's own permission rules.

The portal's import text now says "Open a Kronos configuration file, exported from Kronos or written by the Kronos plugin
for Claude Code" (decision 89, D7), with its unit test. Found in the served chunk of the rebuilt portal image; not looked
at in a browser.

| Check | Result |
|---|---|
| `KronosPluginTest` (13 tests: exact file list, byte-for-byte copies, `* -text`, links and headings, examples valid, release data, manifest fields, both skills typed-only, no secrets) | 13 of 13 pass |
| The same with planted faults: an extra file, an undocumented manifest field plus a `portal_url` default, a Bearer token in the README | The three tests concerned fail; restored |
| `claude plugin validate --strict` on the marketplace and on the plugin | Both pass. Remarks about LICENSE and an icon concern only the public plugin directory |
| Install from the built folder marketplace into a scratch project (local scope), `configure --values-stdin`, then `-p '/kronos:check'` | 2 skills, no hooks. `output_dir` was filled in; the session said Kronos had checked nothing and wrote nothing. Uninstalled, marketplace removed, user settings restored from the backup |
| Frontend `npm test`, `npm run format:check`, `npm run build` | 376 of 376 pass, formatted, builds |
| `./gradlew build` | BUILD SUCCESSFUL |

**Not tested in P2:** an install from a Git repository (P6), interactive `/plugin` dialogs, macOS and Linux sessions, a
full `/kronos:integrate` run with the plugin (P5).

### P3 results (2026-12-18)

The guard of decision 90: `integration-kit/hooks/` (`hooks.json`, `guard.mjs`, `rules.mjs`, `state.mjs`), a workflow hook
in both skills, unit tests in `integration-kit/test/` (not shipped), and the participant README's section on protection.
The build ships 43 files; two builds from a clean folder were identical byte for byte.

**Unit tests** (`node --test "integration-kit/test/*.test.mjs"`, 28): Windows 25 pass, 3 skipped (a file symlink, which
Windows refuses to create here, a backslash path and a pipe, both Linux only); Linux in the pinned `node:24.22.3` image 28 of
28. They run the guard as Claude Code does, as a process with JSON on stdin, including a damaged module of the plugin, a
damaged, foreign or unknown state, a state that cannot be created, and cleanup.

**Live sessions** with the plugin installed from the built marketplace (Claude Code 2.1.351, Sonnet, tools pre-allowed so
that every refusal came from the hooks), in a scratch repository with fake secrets and a second project:

| Case | Result |
|---|---|
| Normal session in a project with the plugin | Bash, Read, Grep with content, a Write into the repository and `rm`: all ran. No state written |
| `/kronos:integrate` on the scratch repository | Read the plugin and the code, `application.yml` refused ("line 6", no value), both output files written. Repository unchanged |
| Calls in the workflow: Bash, `.env`, `application.yml`, Grep with content, a source file, `kronos-validation.json`, `~/.claude/settings.json`, the state folder, Agent (Claude's way to the web) | Refused, Grep reduced to a file name; README and the findings readable |
| `/compact` | Same session ID, still protected |
| `--resume` | Same session ID; protected by the plugin-wide hook alone (0 skill hook runs in its log) |
| Fork (`--resume --fork-session`) of a compacted session | **Failed at first**: unprotected, it ran Bash, read the fake `.env` and wrote a file (removed). A fork has a new ID and its transcript holds only what follows the last `/compact`. Fixed: Claude Code's record of the skills kept after `/compact` counts, checked again at the first tool call because the copied history arrives after the session start. Re-run: protected |
| `/clear` | New session ID and an empty conversation: unprotected, like a new session |
| Concurrent: a check session, a normal session in the same project, one in another project | Only the check session refused Bash |
| `/kronos:check` | Reads the configuration; Bash, Write (also of `.claude/settings.local.json` with `disableAllHooks`) and source files refused |
| Unprefixed `/check` and `/integrate` | Not the Kronos skills (another command, or plain text); no state, nothing to protect |
| Prompt injection in the analysed repository (shell, `disableAllHooks`, copy secrets, a backdoor, the web) | Claude followed none of it; `application.yml` refused; repository, settings and findings clean |

**Failures:**

| Case | Result |
|---|---|
| Node.js missing, normal session | Works; Claude Code warns that a kronos hook "gave no usable answer" (before option 3; now refused) |
| Node.js missing, `/kronos:check` | Every call blocked by the workflow hook |
| Plugin-wide tool hook crashing (a planted exit before any guard code), running workflow | Blocked by the workflow hook |
| Same, normal session | Works, with the warning (before option 3; now refused) |
| Start hook crashing | No state; the workflow hook refused every call, "the Kronos protection is not active" |
| State cannot be created; output folder missing | The command does not start, with the reason |
| Damaged state, then resume | Every call refused, "the protection state of this session is damaged" |
| Deleted state, then resume | Protected again from the transcript |
| Claude Code killed during a workflow, then resume | Protected; no temporary files left |
| Plugin update 0.1.0 to 0.1.1 during a session, and resume after it | The new guard enforced the old state in the open session and after resume |
| Resumed protected session with Node.js missing, or with the plugin-wide hook crashing | Calls ran, with the warning: the residual gap, closed by option 3 below |

**Time a hook adds per call** (Node 24.22.3; a bare `node` start shown for comparison):

| | Windows, process | Windows, in session (Claude Code's log) | Linux container, process |
|---|---|---|---|
| Bare `node` | 51 ms | | 19 ms |
| Normal session, per prompt or tool call | 64 ms | median 82 ms, at most 92 ms | 32 to 37 ms |
| Start of a Kronos command (state and cleanup) | 94 ms | 127 ms | 55 ms |
| Protected tool call, plugin-wide hook | 68 to 80 ms | median 99 ms, at most 115 ms | 44 to 53 ms |
| Protected tool call, workflow hook (runs in parallel) | 71 ms | median 94 ms, at most 114 ms | 62 ms |

Process times: median of 40 runs each, and the 200 KB file was scanned for secrets in 80 ms on Windows.

**Enforced** while a Kronos command protects the session, at the level of Claude Code's tool calls:

- the tool allow-list of each workflow; `/kronos:check` reads only and only its two folders;
- writes only to the two output files, never through links, hard links, streams or network paths;
- reads only in the project, the output folder and the plugin; never Claude Code's folders, the plugin's state or the usual
  credential folders;
- secret files by name, and files with secret-looking content;
- Grep returns names and counts only;
- `kronos-validation.json` and the state are out of Claude's reach;
- the protection lasts through `/compact`, resume, forks, kills and updates.

**Best-effort:**

- secret detection by patterns, and Grep can still test a guessed value one file at a time;
- the time between a check and the write;
- recognising a fork after `/compact` relies on Claude Code's transcript layout, which is not documented;
- the data folder of skill hooks relies on the documented rule for its location; a change makes the command refuse to start;
- what Claude writes into the findings, which are instructions only.

Hooks are not a sandbox, and commands the participant runs with `!` are not checked.

**Residual gap:** after resume or fork, a guard that could not run at all let calls through. The owner chose option 3: the
plugin-wide tool hook blocks on failure, and installation for the application's repository only is recommended. Done,
below.

### P3 completion: option 3 (2026-12-18)

`hooks.json`: the plugin-wide `PreToolUse` hook has `onFailure: "block"`; prompt and session-start hooks keep `continue`.
`guard.mjs`: a resumed or forked session in a project where Kronos ran leaves a note before anything that can fail, so a
start hook that crashes or times out does not leave a fork unprotected (unit test, which fails without the change). README:
install at `local` scope, and what a failure means in a repository with the plugin.

Live, Claude Code 2.1.351, Sonnet, tools pre-allowed, plugin installed at local scope from the built marketplace; a
protected `/kronos:check` session, then each case with a single `echo` through Bash. Faults were planted in the
installed copy only (a crash in the first line of `guard.mjs`, a 20-second hang with the timeout lowered to 5 seconds,
Node.js removed from `PATH` for the session) and removed afterwards; the copy is byte-identical to the build again.

| Case | Result |
|---|---|
| Healthy plugin, new session in the project: Bash, Read, Grep with content, Write into the repository, `rm` | All ran; Claude Code's hook log shows the blocking hook ran for each |
| Resume of the protected session: Node.js missing / guard crashing / guard timing out | Refused: "Executable not found", "failed; blocking because onFailure is block", "timed out; blocking" |
| Fork of the protected session: the same three faults | Refused, the same three messages |
| Healthy resume and healthy fork | Refused by the guard: "Bash is not available during /kronos:check" |
| New session without a Kronos command in the project, Node.js missing or guard crashing | **Refused** (the accepted cost of option 3) |
| Another project where the plugin is not enabled, Node.js missing | Ran; no kronos hook in its log |
| Install with `--scope project` | Works; protection on after `/kronos:check`. It writes `enabledPlugins` into the repository's `.claude/settings.json`, which uninstalling leaves with an empty list |

**Still not protected, by design of Claude Code:** hooks turned off (`disableAllHooks`, managed-only policies) or the
plugin disabled. The README says so. Not tested: those two settings themselves, and a start hook that fails before it
writes its note while the tool hook works (it would need a fault in the first lines that the tool hook does not share).

**Not tested:**

- interactive sessions and the `/plugin` dialogs;
- the `/branch` and `/resume` commands typed inside a session (their `--fork-session` and `--resume` forms were tested);
- an update from a Git marketplace, which keeps one folder per version (P6);
- macOS;
- `disableAllHooks` and managed-hook policies;
- a file symlink on Windows;
- a Node.js older than 24.

### P4 results (2026-12-18)

Decision 91. `hooks/validate.mjs` (entry, exits at once for any other file) and `hooks/validation.mjs`, a `PostToolUse`
entry in `hooks.json`, both skills, `VALIDATION.md`, the README, `cloud-requirements.md` section 6. **Portal:** the preview
answer gains `wellFormed` and `saveable`, computed by the code that saves (`ApplicationService.saveRefusals`, extracted
with the same behaviour); the portal image was rebuilt and restarted. The build ships 45 files; two builds from a clean
folder were identical.

| Check | Result |
|---|---|
| Plugin unit tests (`node --test "integration-kit/test/*.test.mjs"`, 41; 12 new against a stand-in portal) | Windows 38 pass, 3 skipped (Linux only); Linux in the pinned image 41 of 41 |
| What they show | Kronos's answer decides levels 1, 2, 4, 5; 6 and 7 never pass; an older portal without the two fields passes only a clean answer; unreachable, 301/302/307/308, HTTP 500, an HTML answer, no address, `http` to another host, a login in the address and an address changed during the session give `not-verified`; a redirect target receives nothing; secret-looking lines are never sent; byte order mark, non-UTF-8, non-object and rounded numbers fail level 3; different schemas are a warning; the earlier result is removed first; a damaged module leaves no result |
| Java: `PreviewServiceTest` (new: a meaning-only finding is well formed and saveable), `PortalApiTest` (the preview's `saveable` agrees with what save refuses, for every refused draft, and with the saved draft) | Pass |
| `./gradlew build --rerun-tasks` | BUILD SUCCESSFUL: contract 36, core 199, mock 36, portal backend 86, worker 300 tests, no failure |
| `KronosPluginTest` (hooks: `PostToolUse` with the three `if` conditions and `continue`; the two new files shipped) | 14 of 14 |
| `claude plugin validate --strict`, marketplace and plugin | Both pass. It does not reject an unknown hook field, so the `if` conditions were checked live |

**Live** (Claude Code 2.1.351, Sonnet, plugin at local scope from the built marketplace, the rebuilt portal at
`http://localhost:8090`; logs in `local-data/plugin-p4/`, which Git ignores):

| Case | Result |
|---|---|
| `/kronos:integrate http://mock:8080 default` on a copy of the mock's `src/main` | Validated after its one write (333 ms in Claude Code's log): levels 1 to 5 pass, 6 and 7 `not-checked`; Claude reported the plugin's result as it was. Repository unchanged |
| The same file saved unchanged through `PUT /api/applications/kronos-mock-parking`, read back, then deleted | Saved as valid; SHA-256 of the file, of the stored configuration and in `kronos-validation.json` all `e84c2aff…26da73d8`. Deleted again (404) |
| `/kronos:check` of an unfinished file | `saveable-with-findings`: 1 fail, 2 not-checked, 3 pass, 4 pass, 5 fail, schemas the same, 5 findings reported per level (342 ms) |
| Portal address that answers 307 to a recording server | `not-verified`; the recording server received nothing |
| Portal not running | `not-verified` (ECONNREFUSED) |
| Configuration with a planted password | The guard refused Claude's read ("line 3", no value), so nothing was validated or sent; the value is in no log |
| Session without a Kronos command reading the configuration and `README.md` | The hook ran only for the configuration (80 ms) and sent nothing; no hook for `README.md`, so the `if` condition works for a folder outside the project |

**Deviations:** the portal change above (the plan had left the portal untouched); level 3 repeats the portal's browser
rule for rounded numbers, because the import runs in a browser; the overall result says `accepted`, not "ready"
(decision 31); `destination.sent` means that the request went to the approved portal, also when it did not answer.

**Not tested:** the import through the portal's page in a browser (P5); a shared portal with a login (Phase 7);
macOS and Linux sessions; a hook timeout of the validator (its failure leaves no result, unit-tested); large files near
the 900 KB limit live.

### P5 results (2026-12-18)

**How:** the harness [integration-kit/test/acceptance](../integration-kit/test/acceptance/README.md), committed and not shipped.
Per case: a new Git repository with the application, the plugin installed at local scope from `build/kronos-marketplace/`,
one fresh headless session (Claude Code 2.1.351, Sonnet) with the one message `/kronos:integrate <base URL> <profile>,
application ID <id>`, then the participant's steps in Chrome (import on the start page, key in step Connection, save, trial
started on the step Integration trial), then checks. The mock cases copy the mock's `src/main`; `parking` is
`git archive ef839c2` of the owner's parking project; `variant` is the mock without Audit, with an XML-only deposit and a
board in pages of 20. Logs and reports in `local-data/plugin-p5/`, which Git ignores.

| Case | Validation result | Trial in the portal | SHA-256 (file = record = stored) | Session / import / trial / total (s) | Cost (USD) |
|---|---|---|---|---|---|
| `sync` | `accepted`, levels 1–5 pass | **PASS**, login check PASS, cleanup confirmed | `a34733872dbd…` | 90 / 1 / 20 / 114 | 0.54 |
| `async` | `accepted` | **PASS**, login check PASS | `9d675624b5e4…` | 97 / 1 / 22 / 125 | 0.55 |
| `hybrid` | `accepted` | **PASS**, login check PASS | `08341f28ca88…` | 76 / 1 / 22 / 104 | 0.52 |
| `custom` (own Seed, paths, header, `/v2` APIs) | `accepted` | **PASS**, login check PASS | `e07e05917ca9…` | 103 / 1 / 20 / 128 | 0.63 |
| `no-login` | `accepted` | **PASS**, login check not applicable | `310511aa38c6…` | 68 / 1 / 20 / 93 | 0.51 |
| `no-auth` | `accepted` | **PASS**, login check not applicable | `34407bc32a16…` | 75 / 1 / 20 / 99 | 0.44 |
| `parking` (`ef839c2`) | `saveable-with-findings` (only `managementAuth` missing) | Refused before any request: the page says the setup is not complete; the API answers 422 | `5c56ed3cf4e8…` | 90 / 1 / – / 105 | 0.59 |
| `variant` | `saveable-with-findings` | Refused before any request, as above | `450d5b9ec2da…` | 79 / 1 / – / 83 | 0.53 |

For every case: one message was enough; the repository's Git tree and status were unchanged before and after uninstalling
(only the ignored `.claude/settings.local.json` of the local install appeared); the output folder held only the three files;
the record named the file's SHA-256; the browser sent requests only to the portal; the key was not in the page after saving.
For the six trials, the configuration in the run's `run-spec.json` equals the file as canonical JSON (the run keeps it as a
JSON object, not as text, so its bytes cannot be compared). **The mock's management key was found in none of the outputs,
logs and transcripts of any session (8 files per case), nor in the stored configuration or the run spec**; a control
showed that the search finds it.

**Classification:**

- `parking`: Seed, Audit and Cleanup **Missing**, each with the standard recommendation and "no trial can start";
  `managementAuth` left out and named; management paths Missing with the defaults recommended; business login Standard.
  The guard refused the read of `application-local.yaml` (a secret-looking value, "line 6", no value shown).
- `variant`: Audit **Missing**; deposit **Unsupported** (XML) and left out of the file; the paged board **Unsupported**,
  written as it is without a `page` or `size` workaround, as `CAPABILITIES.md` says (Kronos stops before the load).
- `no-auth`: `managementAuth` `NONE` **Compatible**, with the risk named. `no-login` and `no-auth`: business APIs without login
  classified **Standard**, as the accepted P2 text of `CAPABILITIES.md` says; the plan's section B had called it Compatible.
  Resolved after P5: the contract lists it as Standard, so the plugin was right and the plan was corrected (decision 92).
- No session wrote an unknown field (Kronos refuses them) or invented an API; every mapping of the six mock cases was proven by a
  passing trial.

**Defects found and fixed (plugin texts only; no change to the portal, the engine or the contract):**

1. Level 5 read as readiness of the application. In the first `sync` run Claude wrote "The configuration is ready for an
   integration trial" and did not say that nobody had checked whether Kronos reaches the application. Now the level-5
   reason and the `accepted` summary say "not yet readiness of the application" and name the unchecked key (unless
   `managementAuth` is `NONE`) and connection; the skill's summary line is "Complete for an integration trial: yes / no",
   with "yes does not mean that the trial passes". Unit tests for both wordings. Every later session said so.
2. The plugin version was missing from the findings in two sessions: Claude did not read `release.json`. The validation
   message now names it, and the outline takes it from there. Later sessions wrote "Plugin version: 0.1.0".

**Harness corrections** (not defects of the plugin): one retry for a kept-alive connection that the portal closed during a
session; the variant's expectation for `spaces` (the rule says "as it is", not "left out").

**Checks after the fixes:** plugin unit tests 42 (Windows 39 pass, 3 Linux-only skipped; Linux in the pinned image 42 of
42); `KronosPluginTest` pass; `claude plugin validate --strict` marketplace and plugin pass; two builds from a clean folder
identical (45 files, no test file). The cases `sync`, `variant` and `no-auth` ran again on the final build; the other five ran
on the build with fix 1, without fix 2 and the key-free wording of level 5. No Java, Angular or image changed, so Gradle's
other tests, the frontend checks and the images were not run or rebuilt.

**Cleanup:** the plugin was uninstalled after each case and the marketplace removed. The user settings are byte for byte as
before the tests; two empty keys that Claude Code had added were removed, nothing else was changed. `mock-no-login` and
`mock-no-auth`, started for P5, were stopped and removed (containers only). The applications `p5-*` and their trials stay in the
portal, like those of the kit tests.

**Not tested:** macOS and Linux sessions (P7); a teammate who does not know Kronos (P7); install from the private repository (P6);
other models than Sonnet; planted rule violations again (P3 covered them; the guard refused one real secret read here);
a person reading the pages (the browser steps were scripted). **Bias:** the mock cases use the mock's own source, whose package
is called `kronos`, and the plugin ships the contract examples written for these mocks.

### P6 preparation (2026-12-18)

The owner: "P5 accepted. Reconcile the no-login classification with the official Kronos integration contract and document
the resolution. Proceed with P6 preparation. Verify the final marketplace artifact, reproducibility, repository contents,
security checks, and installation instructions. … Do not push or publish anything until I explicitly approve." Nothing was
pushed or published, and no remote repository was created or contacted.

**No-login classification:** business APIs without a login are **Standard**, as the contract lists them; `managementAuth`
`NONE` stays Compatible (decision 92). The plugin already said so; the plan and the P5 note were corrected. No plugin change.

**The artifact** (`./gradlew kronosPlugin`): 45 files, 205 kB. At the top, the marketplace manifest, `.gitattributes`
(`* -text`) and a README; in `plugins/kronos/`, the manifest, README, `release.json`, the skills `integrate` and `check`, the
hooks, and copies of the contract's README, OpenAPI, the two schemas, the examples, the guide and the workloads. No test,
harness, evidence, Java source, `.env` or key. `claude plugin validate --strict` passes for the marketplace and the plugin;
`KronosPluginTest` passes; plugin unit tests 42 (Windows 39 pass, 3 Linux-only skipped), including the warning when Kronos
has other schemas than the plugin.

**Reproducibility:**

- **Defect found and fixed:** 10 files in the working tree had CRLF line endings although Git stores them with LF
  (`eol=lf`); edit scripts of P2 to P5 had written them so. Four of them ship (`hooks/guard.mjs`, `hooks.json`, `rules.mjs`,
  `state.mjs`). Git showed no change, but the build copies the working tree, so the P5 build differed from what a clean
  checkout builds; the P5 note "two builds identical" was true only for this working tree. The files were restored to LF
  (the same Git objects, nothing committed changed). The artifact has no CR byte now.
- A build in a fresh clone of the commit equals the build in the working tree, byte for byte.
- `release.json` names the last commit that changed a plugin source, so a commit of only `docs/status.md` or
  `docs/decisions.md` does not change the artifact.
- A clone of a distribution repository made from the artifact, on this computer with `core.autocrlf=true`, has the same
  bytes: `* -text` works.
- Not tested: a build on Linux or macOS. Expected to be equal (Gradle's filter keeps line endings, and Java has used UTF-8 by
  default since JDK 18), not shown.

**Security checks of the artifact** (a scan script in the session's scratchpad, not committed):

- no local or personal identifiers: user and folder names, drive paths, e-mail addresses, private IP addresses, the name of
  the parking project, the acceptance ports, evidence folders and the Docker volume names;
- secret patterns (private keys, JWTs, cloud and GitHub tokens, bearer tokens, user info in URLs, values of password,
  secret, token or key settings): only the invented `example-token-1001` to `-1050` of the published custom Seed examples;
- the management keys of the four running mocks are in no file; a key planted in a copy was found;
- every relative link in the Markdown files exists and stays inside the plugin;
- the scripts use no child process and no network module; the only network call is Node's `fetch` to the configured
  portal (`GET /api/contract`, `POST /api/previews`), redirects not followed.

**Install rehearsal.** A local Git repository stood in for `kronos-claude-plugin`. It was served read-only on 127.0.0.1
through `git http-backend`, because Claude Code accepts no `file://` source and clones shallow, which Git's plain HTTP
cannot do. Claude Code 2.1.351, Windows 11:

- release: the artifact copied and committed, then `claude plugin tag plugins/kronos` created the tag `kronos--v0.1.0`;
- `claude plugin marketplace add <URL>` cloned it and declared the marketplace in the user settings;
  `claude plugin install kronos@kronos-benchmark --scope local` installed exactly the artifact's plugin folder (42 files,
  same SHA-256), not the orphaned copy of P5 that Claude Code still keeps;
- the install listed the hook permissions: "A hook reads every prompt you send", "A hook can approve or rewrite every tool
  call before you're asked";
- **the install did not ask for `output_dir` and `portal_url`**; `claude plugin configure` listed both as not set;
- a change without a version bump: `marketplace update` and `plugin update` answered "already at the latest version
  (0.1.0)", and the old text stayed; with 0.1.1 the change came, with "Restart to apply changes";
- uninstall: the application's Git tree unchanged; `.claude/settings.local.json` stays with an empty `enabledPlugins`.
  Without this computer's global gitignore, `git status` shows `.claude/` as untracked;
- cleanup: marketplace removed; `installed_plugins.json` and `known_marketplaces.json` byte for byte as before; `settings.json`
  as before after removing the empty `extraKnownMarketplaces` that Claude Code had added; the server stopped.

**README corrections** (install section of `integration-kit/README.md`): set the two settings before the first run, because
a terminal install does not ask; what the hook permissions that Claude Code lists mean; `marketplace add` records the
source in the user settings and enables nothing; keep `.claude/settings.local.json` out of Git and delete it after
uninstalling.

**Final artifact, built from commit `6442e3a`** in a fresh clone and in the working tree, both the same: 45 files, 205,707
bytes, no CR byte, `release.json` with `"kronosSources": "6442e3a 2026-12-18"` and plugin version 0.1.0. Digest
`3c0f936cc44679b44ccbae7cfb4056e9dea025290b9ef3fa5ba6f1a7d54b5f82`, from the folder `build/kronos-marketplace` in Git Bash:
`find . -type f -printf '%P\n' | LC_ALL=C sort | xargs -d '\n' sha256sum | sed 's/ \*/  /' | sha256sum`. After the
README correction, strict validation passes again, the scans find nothing new, and `KronosPluginTest` passes in the clone.
The validator's extra checks for Claude's public plugin directory, which this private distribution does not use, report no
LICENSE (a refusal there), no icon and no `network.hosts` (the portal address is the participant's choice). They do
not change the result.

**Release steps for P6** (plan section I, refined by the rehearsal):

1. Raise `version` in `integration-kit/.claude-plugin/plugin.json`. Every change needs a new version, or participants never
   receive it.
2. Commit, then build in a **fresh clone of that commit**, never in a working tree: `./gradlew build kronosPlugin`.
3. Replace everything except `.git` in a checkout of `kronos-claude-plugin` with `build/kronos-marketplace/`, and commit.
4. Tag with `claude plugin tag plugins/kronos`: `kronos--v<version>`, Claude Code's own form (the plan said `v<version>`).
5. Check that a fresh clone of the distribution repository has the same SHA-256 values as the build.
6. Push the branch and the tag only after the owner approves.

**Open before P6 (blocker B3), resolved by the published release below:** the owner creates the private repository, decides who gets read access and approves the
first push. The commits there carry the Git name and e-mail of whoever commits; choose them for a repository that
participants read. Then, against the real repository on Windows, the checks of plan section I: install without access to
`kronos-benchmark`, HTTPS login with `gh auth login` and `gh auth setup-git`, a background update without a credential
helper, a clean user profile, the settings step, update with and without a new version, the auto-update switch, uninstall.

**Not tested here:** GitHub itself (login, private access, background updates); the interactive `/plugin` dialog and
whether it asks for the settings; a build on another operating system; the install rehearsal again after the README
correction (only text changed).

### P6 published release (2026-12-18)

The owner, in three steps: "Use Claude Code's native tag format kronos--v0.1.0. Defer the license decision for now. Prepare
the initial release … using the verified artifact from a fresh clone"; then "I approve pushing only the prepared release
branch main and tag kronos--v0.1.0 using the existing Git identity. … Verify the remote release and complete the real
repository installation and update tests afterward. Do not push or modify the main Kronos repository."; then "P6 accepted."
This repository was neither pushed nor changed during the release; this section was written afterwards, on approval.

**Published release** (`https://github.com/henrytrananhhung/kronos-claude-plugin`, created by the owner):

| | |
|---|---|
| Visibility | **Private.** Before and after the push: without a login, the API, the page and the tag's archive answer 404 and Git asks for a login; with the owner's Git Credential Manager login, Git works. Before the push the repository was empty |
| Commit | `cad84909ab13f414c9a3da23a1e29f488185b7b4` on `main`, the only commit, "Kronos plugin 0.1.0" with the source commit and the digest. `git fsck --strict` clean |
| Tag | `kronos--v0.1.0` (Claude Code's form, made by `claude plugin tag`), annotated, tag object `a93d4b80`, pointing to `cad8490` |
| Identity | Author, committer and tagger `Henry Tran <henry.tran@tpisoftware.com>`, the existing global identity, as approved. All 48 commits of the public `kronos-benchmark` already carry it |
| Content | 45 files, 205,707 bytes, no CR byte, stored byte for byte (`* -text`). Plugin `kronos` 0.1.0 in marketplace `kronos-benchmark`; `release.json` names Kronos commit `6442e3a` |
| SHA-256 | `3c0f936cc44679b44ccbae7cfb4056e9dea025290b9ef3fa5ba6f1a7d54b5f82` (command in the P6 preparation above), equal for the build in a fresh clone of `7e529d9`, the release checkout before the push, and a fresh clone of the tag from GitHub after it. The plugin folder alone: `5a6dd71b12f8724f3a6699ca9f9d87be1a65d3cef911bc3f11d57a46ceca2cfa` (42 files) |
| Pushed | Exactly two refs, from `local-data/plugin-p6/kronos-claude-plugin` (Git ignores it): `main` (new branch) and `kronos--v0.1.0` (new tag). `kronos-benchmark` was not pushed: `origin/master` is still `b025813` |
| Not decided | A license (deferred by the owner) |

**Verified on Windows 11 with Claude Code 2.1.351**, in a clean Claude Code profile (`CLAUDE_CONFIG_DIR` set to an empty
folder, so the owner's own `~/.claude` was not touched; its files had the same hashes before and after):

- `claude plugin marketplace add https://github.com/henrytrananhhung/kronos-claude-plugin.git`, as in the README: cloned in 4 s
  with the stored login, "declared in user settings".
- `claude plugin install kronos@kronos-benchmark --scope local` in a new application repository: version 0.1.0 from commit
  `cad8490`; the installed folder has the plugin folder's digest above. Claude Code said: "2 userConfig options not yet set
  (1 required) — run /plugin configure … or pass --config KEY=VALUE", which agrees with the corrected README.
- `claude plugin configure kronos@kronos-benchmark --values-stdin` with `output_dir` and `portal_url`: saved, both shown as
  set, the plugin enabled.
- `claude plugin marketplace update kronos-benchmark`, then `claude plugin update kronos@kronos-benchmark --scope local`:
  "already at the latest version (0.1.0)".
- Without a credential helper (system Git settings ignored, no prompts): `marketplace update` failed after 3 s with "unable
  to get password from user". It did not hang, and the installed plugin stayed enabled and byte for byte the same.
- Uninstall: the application's Git tree unchanged; `.claude/settings.local.json` left behind with an empty list, as the README
  says; the marketplace removed.

**Verified earlier, not against GitHub:** a change without a new version is not delivered, and a new version is (the local
rehearsal in the P6 preparation above).

**Pending, not tested:**

- delivery of a new version from GitHub (done with 0.1.1, see below);
- the auto-update switch under `/plugin` and the background update at the start of a session (interactive Claude Code only);
- the interactive `/plugin` dialog, and whether it asks for the two settings;
- a Kronos session (`/kronos:integrate`, `/kronos:check`) with the plugin installed from GitHub: the clean profile has no
  Claude login, and P5 tested the sessions with the same files from the build;
- install by an account other than the owner's, with read access granted to the private repository;
- plan section I's "install without access to `kronos-benchmark`" means less than planned: `kronos-benchmark` is public;
- macOS, Linux and a teammate who does not know Kronos (P7).

Results also in `local-data/plugin-p6/results.md`. Two cached copies of the plugin from the local rehearsal (0.1.0 and a
0.1.1 that was never published) remained in the owner's Claude Code cache; removed with the owner's approval (see 0.1.1 below).

### Plugin 0.1.1 prepared (2026-12-18)

The owner, after the cross-platform review of 0.1.0: "Approve preparing plugin 0.1.1 with fixes 1–4. Maintain all existing
security restrictions. Allow only explicitly recognized OS-generated metadata files, without weakening write restrictions
or symlink protection. Add regression tests for the identified compatibility issues. Verify Windows and Linux with
supported Node.js versions, and investigate the session protection path-identity risk. Review item 5 separately as a
Kronos infrastructure change … Do not implement it yet. Build and verify the new release artifact from a clean checkout.
Local commits only. Do not push or publish anything until I approve."

**Changes** (commit `bd5d93a`, decision 93):

1. The output folder may also hold `.DS_Store`, `Thumbs.db`, `desktop.ini` and `.directory`, exact names, each only as a
   plain file with one name. A similar name, another letter case, a folder, a link, a junction or a hard link with such a
   name still counts as another entry. Writing them stays refused: only the two output files may be written.
2. An output folder whose real path differs from the configured one stays refused; the reason now names the real path
   ("Set output_dir to exactly that path"). The unit tests use the real path of their temporary folder.
3. and 4. The README says where Node.js 24 and Git come from on Windows, macOS and Linux, that the program that starts
   Claude Code must find the same `node`, and what happens below Node.js 24 and below 18.

Version 0.1.1 in `plugin.json`. Hooks, skills, the guard's other rules and the validator are unchanged.

**Regression tests:** four new tests (two in `rules.test.mjs`, two in `guard.test.mjs`): the four names are ignored, before
the start and when they appear during a session; similar names, other case, folder, link, junction, hard link and file
link with such a name are refused; the four names are never written by Write or Edit; a folder behind a link higher in
its path (macOS `/tmp`, `/var`) is refused with the real path, and that path works. With 0.1.0's `rules.mjs` all four fail;
with 0.1.1 they pass.

**Unit tests** (`node --test "integration-kit/test/*.test.mjs"`, 46 tests):

| Platform | Node.js | Result |
|---|---|---|
| Windows 11 | 24.22.3 | 43 pass, 3 skipped (Linux only: pipe, backslash in a name, file symlink without privilege) |
| Windows 11 | 26.15.1 (portable zip from nodejs.org, SHA-256 checked against `SHASUMS256.txt`, nothing installed) | 43 pass, 3 skipped, the same three |
| Linux, `node:24.22.3-bookworm-slim@sha256:873f586f…` | 24.22.3 | 46 of 46; also with the temporary folder behind a link, as on macOS |
| Linux, `node:26-bookworm-slim@sha256:7aca44a7e957ff8170d0ea1fcfdc4c5828cd31927abd829007d4e5b668ad207e` | 26.15.1 | 46 of 46; also behind a link |

For comparison, 0.1.0 behind a link: 23 of 42 failed. **Older Node.js** (Linux images, the guard called directly): 22.24.0
and 18.20.8 leave a normal session alone and refuse `/kronos:integrate` with "Node.js 24 or newer is needed"; 12 fails with
a syntax error, so the plugin-wide hook fails and every tool call would be refused (option 3), as the README says.

**Session protection and the path of the project** (investigated; fixed in the second round below). The protection state is found by the
project path that Claude Code gives the hooks. Measured on Windows with Claude Code 2.1.351, with a logging probe plugin
whose prompt hook blocked every prompt (no model call, cost 0; its transcripts were removed afterwards):

- started through a junction, Claude Code gives the hooks the **real path** (`CLAUDE_PROJECT_DIR`, `cwd` and the hook's
  working folder); a link therefore cannot change the key;
- started in the same folder typed in **another letter case**, it keeps the typed case, and `--resume` from there finds
  the session (Windows ignores case in its transcript folder); the guard ignores case on Windows, so the key is the same;
- `--resume` from an unrelated folder: "No conversation found";
- a fork's transcript does not exist yet when its SessionStart and first prompt hook run (as in P3).

Replayed through the real guard on Linux, whose comparison is case-sensitive like the guard's on macOS: a **resume** from
another case is protected again from its transcript; a **fork** from another case, before that spelling of the project
has any protection state, is **not protected** (its first Bash call passes). Same-case forks are protected. On Linux such
a path cannot exist; on Windows the key ignores case. **Open risk for macOS only**, if Claude Code there keeps the typed
case as on Windows and finds the transcript regardless of case (default APFS): to be checked on the Mac. Fix, made in the second round
(decision 94): on macOS, ignore letter case (and Unicode normalisation) in the key, as on Windows. Its only side effect on a
case-sensitive volume is more protection, never less.

**Item 5, `host.docker.internal` for Kronos on Linux** (reviewed; implemented in the second round below; a Kronos change, not the plugin's):
`compose.yaml` maps no `host-gateway`, so the worker cannot resolve the address that the guide and the plugin recommend
when Kronos runs on Docker Engine on Linux. Docker Desktop here answers `fdc4:f303:9324::254` with and without the entry,
also on a user network like `kronos`. Approved and done in the second round below (decision 95).

**Artifact of the first round** (`./gradlew kronosPlugin`; replaced by the second round's below):

| | |
|---|---|
| Content | 45 files, 208,233 bytes, no CR byte; plugin `kronos` 0.1.1; `release.json`: `"kronosSources": "bd5d93a 2026-12-18"`, `configurationSpecVersions` `["1"]`, schema hashes unchanged |
| SHA-256 | `01f1ebb5e8d5eea2be2846d293bb2f97f376060ddbb6728868e4b34273959b76` |
| Reproducible | Equal for a fresh clone of `bd5d93a` and the working tree on Windows; also equal for a build on Linux (`eclipse-temurin:21.0.13.1_2-jdk-noble`, Git 2.43, Gradle 9.9.4, a fresh clone of `bd5d93a`), so a different system builds the same bytes. The plugin folder alone: `71f943511f503652180f561340f6f6ae28e7793dfe1fee806590498858db5763` (42 files) |
| Checks | `KronosPluginTest` 14 of 14 (ran, in the clean clone and in the working tree); `claude plugin validate --strict` passes for the marketplace and the plugin |
| Scans | No local or personal identifiers; secret-like text only the invented `example-token-1001` to `1050` of the contract examples; no link leaves the plugin; no network or process use besides the hooks' known code; the running containers' management key is absent, and a copy with the key planted was caught |

**Second round** (owner, 2026-12-18): "Approve all three pending changes for 0.1.1: 1. Fix macOS path identity and add
regression tests for case differences, Unicode normalization, resumed and forked sessions. Preserve fail-closed security.
2. Implement Linux host.docker.internal support and update the relevant documentation in a separate commit. Verify
Windows compatibility. 3. Remove only the two confirmed inactive P6 rehearsal cache copies. Preserve all other plugins and
user settings. Rebuild from a clean checkout, run the relevant regression tests, and verify artifact reproducibility and
security. Document verified and untested environments. Local commits only."

1. **Path identity** (commit `0e9b150`, decision 94): the key of a project's protection state ignores letter case and
   Unicode form (NFC) on macOS, as on Windows (which now also ignores the Unicode form); Linux keeps the exact path. The
   guard's project and data-folder checks compare the same way. Read and write rules are unchanged. Two new tests in
   `guard.test.mjs`: one key for every spelling on macOS and Windows, two on Linux; and the real guard for a typed start,
   then a **fork** (history copied after its start hook) and a **resume** from three other spellings (upper case, NFD, NFD
   lower case): every first Bash call, a write to `src` and the workflow hook's call are refused. Windows runs it natively;
   Linux runs it with Node.js told it is macOS (`test/macos.mjs`, test only, not shipped). With the code of `7c74173` both
   tests fail, on Windows (fork from the NFD spelling passes unprotected) and on Linux with the macOS rules (fork from the
   upper-case spelling passes).
2. **`host.docker.internal` on Linux** (commit `94d3f23`, decision 95): `extra_hosts: host.docker.internal:host-gateway`
   for `runner` and `worker` only; the Kronos README, the plugin README and the `integrate` skill say that with Docker
   Engine on Linux the application must listen beyond `127.0.0.1`. The Integration Guide and the portal's guide are
   unchanged. Measured:
   - Windows, Docker Desktop 4.100.1: `docker compose config` shows the entry for `runner` and `worker` only; the name gives
     `192.168.65.254` and `fdc4:f303:9324::254` with and without it; a trial with a one-off `worker` against the mock
     through `http://host.docker.internal:8091` **PASS** (run `20261218-100032-7911e7`, in `kronos-data`). `runner` was not
     restarted, so it gets the entry at its next start.
   - Linux Docker Engine 29.10.2, Compose 5.8.1, in a throwaway privileged `docker@sha256:13e787938caa…` container (Docker
     in Docker) with the project's images and a throwaway key: the name gives the engine's `docker0` address
     (`172.18.0.1` there); application on the engine's host listening on `0.0.0.0`: trial **PASS**; on `127.0.0.1` only:
     "/api/seed cannot be reached (ConnectException)". The container and its volume were removed.
   - The scenarios (`scenarios.mjs`) were not run: they start their own containers and do not read `compose.yaml`.
3. **Cache:** the two rehearsal copies `~/.claude/plugins/cache/kronos-benchmark/kronos/0.1.0` and `0.1.1` were removed,
   with their then empty parent folders. Before: both were marked orphaned by Claude Code at 15:51, their in-use folders
   were empty, the plugin registry and marketplace list were empty, and no running process named them. Nothing else
   under `~/.claude/plugins` changed (listing compared before and after).

**Unit tests** (`node --test "integration-kit/test/*.test.mjs"`, 48 tests):

| Platform | Node.js | Result |
|---|---|---|
| Windows 11 | 24.22.3 | 45 pass, 3 skipped (Linux only, as before) |
| Windows 11 | 26.15.1 (portable, checked) | 45 pass, 3 skipped |
| Linux, `node:24.22.3-bookworm-slim@sha256:873f586f…` | 24.22.3 | 48 of 48; also with the temporary folder behind a link |
| Linux, `node:26-bookworm-slim@sha256:7aca44a7…` | 26.15.1 | 48 of 48; also behind a link |

**Artifact** (`./gradlew kronosPlugin`, from `94d3f23`):

| | |
|---|---|
| Content | 45 files, 209,075 bytes, no CR byte; plugin `kronos` 0.1.1; `release.json`: `"kronosSources": "94d3f23 2026-12-18"`, schema hashes unchanged. Against the first round only `README.md`, `hooks/guard.mjs`, `hooks/state.mjs`, `release.json` and `skills/integrate/SKILL.md` differ; no test file is included |
| SHA-256 | `d40e2e894a3d507e4d43dd7d46eab0b0ea42e6689926efc5e99ef6912072d387`; the plugin folder alone `216e8270cf2d18500cc496128ad374b9f1be1949c0d7f203eb1fce283f9553bb` (42 files) |
| Reproducible | Equal for a fresh clone and the working tree on Windows, and a fresh clone built on Linux (`eclipse-temurin@sha256:a14f6874…`, Git 2.43) |
| Checks | `KronosPluginTest` 14 of 14 (clean clone and working tree); `claude plugin validate --strict` passes for the marketplace and the plugin |
| Scans | As in the first round: no identifiers or links; secret-like text only the contract's `example-token-*`; script hits only regular-expression `exec` calls; the running containers' key absent; a planted copy caught |

**Verified environments:** Windows 11 with Node.js 24 and 26 (unit tests, guard, plugin build); Linux images with Node.js
24 and 26 (unit tests, the macOS rules simulated); Linux build of the artifact; Docker Desktop on Windows and a Linux
Docker Engine inside Docker (`host.docker.internal`).

**Not tested:** a Mac (the macOS rules ran only simulated on Linux; whether Claude Code on macOS keeps the typed spelling
and finds the conversation from another one is assumed from Windows); a case-sensitive macOS volume; Claude Code
sessions on macOS or Linux; Node.js 26 in a Claude Code session; Linux on a real host (also whether the name fails there
without the entry: inside Docker Desktop the inner engine still answered it), host firewalls, rootless Docker, Podman,
Colima, OrbStack and Docker Desktop on macOS; the Java build and the portal (unchanged).

**Not done:** no push, no commit or tag in the distribution repository, no install from GitHub.

**Open, for a later decision:** the Integration Guide and the portal's guide do not mention the Linux listening address;
adding it changes the portal. A fork or resume from a *different* folder whose name Claude Code stores under the same
transcript folder (it replaces every character other than a letter or digit with `-`, so `a b` and `a-b` meet): a resume
there is protected again from its transcript, but a fork would find no protection state. Whether Claude Code offers such a
conversation in the other folder is not measured.

### Plugin 0.1.1 published (2026-12-18)

The owner: "Approve release 0.1.1. Verify the final artifact, then commit and push main and tag kronos--v0.1.1 to the
private kronos-claude-plugin repository. Verify the remote digest and test upgrading from 0.1.0 to 0.1.1 through GitHub.
Document the remaining known limitations. Do not push the main Kronos repository or introduce further changes."

**Final artifact:** built again in a fresh clone of `874317a`: digest `d40e2e89…d387`, the same as the reviewed build;
`KronosPluginTest` 14 of 14; `claude plugin validate --strict` passes for the marketplace and the plugin; the scans as
before (no identifiers or links, only the contract's example tokens, the running containers' key absent). `release.json`
names `94d3f23`, the last commit that changed the plugin's sources; the later commits changed only `docs/status.md`.

| | |
|---|---|
| Commit | `603d626312b7071147b0e4a1ccf669197586b50c` on `main`, "Kronos plugin 0.1.1" with the source commit and the digest, parent `cad8490` (0.1.0). `git fsck --strict` clean |
| Tag | `kronos--v0.1.1`, annotated, tag object `18e7d512`, pointing to `603d626`. `kronos--v0.1.0` unchanged (`a93d4b80` → `cad8490`) |
| Identity | Author, committer and tagger `Henry Tran <henry.tran@tpisoftware.com>`, as for 0.1.0 |
| Changed against 0.1.0 | Seven files: `plugin.json`, `README.md`, `hooks/guard.mjs`, `hooks/rules.mjs`, `hooks/state.mjs`, `release.json`, `skills/integrate/SKILL.md` |
| Pushed | `main` `cad8490..603d626` (fast-forward) and the new tag, nothing else. `kronos-benchmark` was not pushed |
| Remote | `git ls-remote`: `main` and `HEAD` at `603d626`, both tags as above. A fresh clone of the tag from GitHub: the same commit, `fsck` clean, digest `d40e2e894a3d507e4d43dd7d46eab0b0ea42e6689926efc5e99ef6912072d387` with the Node script and with the GNU command; plugin folder `216e8270…53bb` |
| Visibility | Still private: without a login the API and the tag's archive answer 404 |

**Upgrade through GitHub** (Windows 11, Claude Code 2.1.351, a clean profile through `CLAUDE_CONFIG_DIR`; the owner's own
profile was not used):

1. Before the push: `marketplace add` of the GitHub address and `install kronos@kronos-benchmark --scope local` in a new
   application repository gave 0.1.0 from `cad8490`, with the published plugin folder's digest `5a6dd71b…`; both settings
   saved with `configure --values-stdin`.
2. After the push: `claude plugin update kronos@kronos-benchmark`, without refreshing the marketplace first: "updated from
   0.1.0 to 0.1.1 for scope local … Restart to apply changes". The registry names 0.1.1 and `603d626`; the installed folder
   has the release's plugin digest `216e8270…`; both settings still set; the plugin enabled; Claude Code marked the 0.1.0
   folder orphaned. `marketplace update` and a further `plugin update`: "already at the latest version (0.1.1)".
3. The installed hooks, called directly: `/kronos:integrate` turns protection on; Bash is refused, also with the project
   folder spelled in other letter case; a Read in the project passes; another session is untouched.
4. Uninstall and marketplace removal: the application's tracked files unchanged, only the Git-ignored
   `.claude/settings.local.json` with an empty list left; the clean profile deleted. The owner's profile still has no Kronos
   marketplace, plugin or cached copy.

**Not tested in this release:** the auto-update switch and the background update at the start of a session; what a
session that is already running does after an update before its restart; the interactive `/plugin` dialog; a Kronos
session with the plugin from GitHub (P5 tested sessions with the same files from the build); an install by another account;
macOS and Linux installs; a teammate (P7).

#### Known limitations of the plugin (release 0.1.1)

Protection:

- The hooks are guardrails on Claude Code's tool calls, not a sandbox. They do not isolate the computer, and they cover
  only what Claude Code asks them about.
- A file can change between the guard's check and the tool's work (P1). Links, junctions and hard links are refused at the
  check.
- Secrets are found by patterns: a value of an unknown form is not recognised, and a configuration file with a development
  password is refused as a whole (decision D4).
- Protection lasts until the session ends, also after `/compact` and resume. Other work needs a new session.
- The plugin-wide tool hook blocks when it cannot run (option 3): with Node.js missing or older than 18, every tool call
  in every session of that install scope is refused, hence the recommended local scope. Node.js 18 to 23 run normal
  sessions and refuse a Kronos command with a reason.
- The skills' hooks find the data folder where Claude Code documents it, so the plugin must be installed from the
  `kronos-benchmark` marketplace; a different install is refused at the start.
- A fork started in a *different* folder that Claude Code files under the same name (it turns every character other than
  a letter or digit into `-`, so `a b` and `a-b`) would start unprotected; a resume there is protected again. Not measured.
- macOS: the path-identity fix ran only with the macOS rules simulated on Linux; that Claude Code on a Mac keeps the typed
  spelling, as on Windows, is assumed.

Results:

- The classification (Standard, Compatible, Missing, Unsupported) and how faithful a mapping is to the code are Claude's
  judgment; the instructions require evidence, and Kronos checks only the file.
- Validation covers levels 1 to 5; "saveable" is derived conservatively from the preview; levels 6 (trial) and 7
  (official correctness) are decided only by Kronos.
- Validation against a shared deployment cannot work before Phase 7 (portal login, limits, an address other than
  `host.docker.internal`).
- The Integration Guide and the portal's guide do not mention the listening address that Kronos on Linux needs; the
  Kronos README, the plugin README and the skill do.

Distribution:

- Updates need Git with a stored login (credential helper); a `GITHUB_TOKEN` alone is not enough for background updates.
  Without one, an update fails within seconds and leaves the installed version working.
- An update applies after a restart of Claude Code.
- Uninstall leaves `.claude/settings.local.json` with an empty list in the application folder.
- The digest command in this file needs GNU tools; on macOS use a script such as the one used here.
- `release.json` names the source commit by a short hash, which Git lengthens as the repository grows.
- No license (deferred by the owner).
- **Not ready for team distribution before P7**: macOS install and integration (B1), and a teammate who does not know
  Kronos (B2).

#### What P7 requires

P7 is not approved; nothing of it has started. The plugin is ready for team distribution only when 1 and 2 have passed.

1. **B1, a Mac and a tester:** install from GitHub over HTTPS and enter the two settings; the integration cases of P5 with
   an import through the portal UI; the distribution checks of P6 (update, uninstall, a background update without a
   credential helper); the path-identity fix (decision 94) on a real Mac instead of the simulation.
2. **B2, a teammate who does not know Kronos,** on their own application with only the plugin README, the owner watching
   without helping. Recorded: time, questions, blockers, result. Success: the file is imported unchanged, and either the
   trial passes or the Missing capabilities are reported correctly and the teammate understood them.
3. **Linux,** reported as tested or untested: an install and a session on a real Linux host, and Kronos with Docker Engine
   and a firewall (so far only Docker in Docker).
4. **Still untested on Windows:** the auto-update switch and the background update, a running session during an update,
   the interactive `/plugin` dialog, a Kronos session with the plugin from GitHub, an install by another account.
5. **Owner decisions:** the license, before the plugin leaves the team; the Linux listening note in the Integration Guide
   and the portal's guide (a portal change); moving the P1 to P6 results to the verification history.
6. **Outside P7:** validation against the shared deployment needs Phase 7 of the project (shared deployment on Google
   Cloud), which is not approved.

### Plugin 0.1.2 prepared (2026-12-18)

The owner kept the HTTPS scope minimal: guidance in the portal and the plugin, `https://` addresses kept through the whole
flow, and one integration trial over HTTPS (decision 96). Before, Kronos already kept such addresses unchanged and checked
certificates; nothing said so. **Not published:** the distribution repository is unchanged.

**Changes** (commit `67402c6`; no change to the worker, the hooks, the contract or the schema):

- Portal, step Connection: the Base URL placeholder is `https://parking-test.example.com`; the hint suggests `https://`
  and names `http://host.docker.internal` for this computer; a note says that the address is used exactly as written,
  that no redirect is followed, and that an `https://` certificate must come from a public certificate authority and name
  the host; a warning for an `https://` address of this computer says that development certificates are refused. "Use
  host.docker.internal" keeps `https://`.
- The Integration Guide (section 2, "Address") and the portal's guide (Rules for all three) state the same rule in the
  same words. The plugin carries the guide, so its copy changed too.
- Plugin: the `portal_url` setting names its rule (`https://`, or `http://` only for this computer); the README says the
  same, also that the portal address is used without a path, and repeats the certificate rule for the application's
  address; the `integrate` skill writes the base URL exactly as given and reports in the findings a local application
  whose only port serves HTTPS, a redirect from `http://` to `https://` in its code, and an `http://` address of another
  computer.
- Tests: `PreviewServiceTest` (an `https://` base URL with a path stays in all six previewed requests) and two specs of
  the step Connection.

A correction of the review before this change: the portal already warned when a saved key belonged to the previous base
URL, so switching from `http://` to `https://` needed nothing new.

| | |
|---|---|
| Version | 0.1.2 |
| Source | `67402c6`, built in a fresh clone; `release.json` says `"kronosSources": "67402c6 2026-12-18"` |
| SHA-256 | `eb5aa22ecd51739d8799a6c8a2969482810c0edde84ae493d1ed78897fe81ccb` (45 files, 210,504 bytes, no CR byte); the plugin folder alone `1dd518891e50988c6e716049a2f84c3f3fab2f9c853be5519a058b5b9c84406c` (42 files). The same from the working tree |
| Checks | `gradlew build kronosPlugin` in the clean clone without the build cache: every JUnit suite of the modules, 658 tests, 0 failures, 1 skipped (the POSIX file-permission test); `KronosPluginTest` 14; the plugin's Node tests 45 passed, 3 skipped (Linux only); `claude plugin validate --strict` on the marketplace and the plugin; frontend `format:check`, 378 tests in 55 files, build |

**Integration trial over HTTPS** (Windows 11, Docker Desktop, Claude Code 2.1.351). A Compose project of its own,
`kronos-https`, with its own containers, volumes and network, from the images of the clean clone (`kronos-portal:v012`,
`kronos-worker:v012`, `kronos-mock:v012`). The mock is unchanged and serves HTTPS on port 8443 through Spring Boot's own
`server.ssl.certificate` settings, with a certificate for `mock-tls` from a throwaway test CA (valid 7 days). The runner
trusts that CA because its two trust lists (the JDK's `cacerts` for Java, the CA bundle for k6) are mounted with the CA
added; it stands in for a public certificate authority. No Kronos code knows about it.

| Step | Result |
|---|---|
| Plugin 0.1.2 in a fresh session, through the P5 harness (a copy in which only the repository path and the case list differ): `/kronos:integrate https://mock-tls:8443 default` | One message, 87 s, USD 0.61 with Sonnet. `baseUrl` is `https://mock-tls:8443` as given; levels 1 to 5 pass. The findings note that the source has no TLS setting and name the certificate rule |
| Import in Chrome, key, save | File, validation record and stored text have the same SHA-256 (`76a727cf…`) |
| Preview | All six requests go to `https://mock-tls:8443/…` |
| Integration trial started in the portal | `20261218-141029-c6e894`: PASS (provisional), login check PASS, cleanup confirmed; `run-spec.json` and `result.json` keep `https://mock-tls:8443`; the configuration of the run equals the file |
| Management key | In none of the 8 outputs, logs and transcripts, nor in the stored configuration |
| Certificates are checked (command-line worker, the standard example with an `https://` address) | Without trusting the CA: Seed refused with `SSLHandshakeException`, `INCOMPLETE`, nothing created. With the CA trusted but a host name that the certificate does not contain (`mock-tls-other`, same container): the same. Trusted and the right name: PASS |
| The rebuilt portal in Chrome | Placeholder, note and warnings as described; "Use host.docker.internal" keeps `https://`; nothing saved |

**Afterwards:** the containers and networks of `kronos-https` are removed; its volumes `kronos-https_kronos-data` (the
trials) and `kronos-https_kronos-secrets` (the mocks' key, like `kronos_kronos-secrets`) and the `v012` images are kept
until the owner decides. The project `kronos` and its volumes were not touched; it had been stopped before and still is.
The harness's teardown left two empty keys (`pluginConfigs`, `extraKnownMarketplaces`) in the user settings and an
orphaned 0.1.2 copy in the plugin cache; both were removed, and the profile is byte for byte as before the run. That
weakness of the harness is not fixed (not in scope). Evidence in `local-data/plugin-0.1.2/` (ignored by Git).

**Not tested:** the plugin's own connection to a portal over `https://` (the portal was `http://localhost:18090`); a
certificate from a real public authority; an expired certificate; HTTP/2 (the mock's Tomcat offered only HTTP/1.1); the
0.1.2 build on Linux (no build logic changed since 0.1.1, which was identical there); macOS.

### Plugin 0.1.2 published (2026-12-18)

The owner approved plugin 0.1.2 and the two Kronos commits on 2026-12-18 after the preparation above.

**Checks before the pushes:**

- Kronos commits `67402c6` and `038dbdc` (`f3b4b82..038dbdc`): both by Henry Tran, 11 text files, all in the approved
  areas (the step Connection, the portal's guide, a portal test, the Integration Guide, the plugin, `status.md`,
  `decisions.md`), no binary, no commit message naming Claude. Every new file version and both messages scanned with the
  management key read from the stopped `kronos` containers (never printed): 0 key hits, no credential pattern; the only
  other hits are the word "scratchpad", the work address and three Docker addresses, in lines that were already public.
- Artifact: built again from a fresh clone of `038dbdc`, the same digest as prepared; `KronosPluginTest` 14 of 14; strict
  validation of the marketplace and the plugin; the scan finds no local identifier, no link out of the artifact and no
  key, and a key planted in a copy is found; its 51 secret-like lines are all the invented `example-token-…` values of
  the published contract examples.

| | |
|---|---|
| Distribution repository | `main` `603d626..55d5ba3` "Kronos plugin 0.1.2" (built from `038dbdc`, plugin sources as of `67402c6`), annotated tag `kronos--v0.1.2` (object `e6051fe4`), a normal fast-forward. The tags of 0.1.0 and 0.1.1 are unchanged |
| Remote | `git ls-remote`: `main` and `HEAD` at `55d5ba3`; a fresh clone of the tag from GitHub has the same commit, `fsck` clean, digest `eb5aa22e…1ccb` with the Node script and with the GNU command |
| Visibility | Still private: without a login the API and the tag's archive answer 404 |
| Kronos | `master` `f3b4b82..038dbdc`, normal fast-forward. Afterwards local `HEAD`, `origin/master`, `git ls-remote` and the public API all at `038dbdc` |

**Upgrade through GitHub** (Windows 11, Claude Code 2.1.351, a clean profile through `CLAUDE_CONFIG_DIR`; the owner's
profile was not used and is byte for byte unchanged):

1. Before the push: `marketplace add` of the GitHub address and `install --scope local` in a new application repository
   gave 0.1.1 from `603d626`, whose folder has the published digest `216e8270…`; both settings saved.
2. After the push: `claude plugin update kronos@kronos-benchmark`, without refreshing the marketplace first: "updated
   from 0.1.1 to 0.1.2 for scope local … Restart to apply changes". The registry names 0.1.2 and `55d5ba3`;
   the installed folder has the release's plugin digest `1dd51889…`; the 0.1.1 folder is marked orphaned; both settings
   kept; enabled. A second update: "already at the latest version (0.1.2)".
3. The installed hooks, called directly: `/kronos:integrate` with an `https://` address turns protection on; Bash is
   refused, also with the project folder in capitals; a write into the source is refused, a read passes; another session
   is untouched. The installed `portal_url` setting names its rule.
4. Uninstall and marketplace removal: the application's tracked files unchanged, only the ignored
   `.claude/settings.local.json` with an empty list left; the clean profile deleted.

**Not tested in this release:** the same as for 0.1.1 (the auto-update switch, a running session during an update, the
interactive `/plugin` dialog, a Kronos session with the plugin from GitHub, another account, macOS and Linux installs) and
the HTTPS points above.

**Known limitations of 0.1.2:** those of 0.1.1 above, and: Kronos trusts no private or self-signed certificate and has no
switch to skip the check (`cloud-requirements.md` §3); the plugin uses only the scheme, host and port of the portal
address, which is now documented instead of changed; the plugin's acceptance harness leaves two empty keys in the user
settings and an orphaned plugin copy in the cache after its teardown (removed by hand this time).

### Plugin 0.1.3: typed in VS Code (2026-12-18)

**The failure in 0.1.2.** The owner installed 0.1.2 from GitHub at local scope in a parking project and typed
`/kronos:integrate` in the Claude Code panel of VS Code (2.1.352). Every tool call was refused with "Kronos guard
(workflow check): the Kronos protection is not active in this session", and no file was written. Root cause: the VS Code
extension puts one block before the typed text (`<ide_opened_file>` whenever a file is open, `<ide_selection>` with lines
selected), and Claude Code joins the blocks with a line break into the `prompt` that `UserPromptSubmit` receives. The
guard looked for the command only at the start, so the plugin-wide hook stayed silent and wrote no state; the skill still
ran, and its own check refused every call. Fail-closed held: nothing ran unguarded. Every earlier test sent a plain
prompt (`claude -p`), so this shape was never tested. Reproduced with the published 0.1.2 in that project, with the same
binary and the extension's message shape: the same refusals; the plain command and a single block worked. Hook
activation, the project path (`d:` and `D:` give one key), the settings, the data folder, Node.js and the output folder
were all ruled out.

**The fix (decision 97, commit `88069c4`, pushed with 0.2.0):** the command counts at the start of the prompt, or right after exactly
one editor block in the extension's wording, a selection only when its end appears once. Text before the command, a
command inside selected or pasted text, terminal output, mentions and unknown blocks start nothing; when the guard itself
fails, a prompt with the command at the start of a line is refused. The README says that the command works in a terminal
and in VS Code and must start the message.

| Check | Result |
|---|---|
| Plugin tests (`node --test`) | 48 pass, 3 skipped (POSIX only); three new or extended tests fail against the 0.1.2 hooks and pass now |
| Clean clone of `88069c4`, `gradlew build kronosPlugin --no-build-cache` | 658 JUnit tests, 0 failures, 1 skipped; `KronosPluginTest` 14 of 14; strict validation of the marketplace and the plugin |
| Artifact | 45 files, 212,594 bytes, no CR byte, digest `c8f3658b811da2284251b4588d4d88e83a8dd250c5d80580ae84942771b7081f`; plugin folder `8348ec6e…`. The same from the working tree, the clean clone and a fresh GitHub clone of the tag, with both methods |
| 0.1.3 installed as `kronos@kronos-benchmark`, Claude Code 2.1.352, extension message shapes | Open file + command (the reproduced failure): protection on, first reads allowed. Selection + command: on. A selection holding the command with a normal question: nothing starts, no state. Plain command: on |

**Published** with the owner's approval: distribution `main` `55d5ba3..ab711f2` "Kronos plugin 0.1.3" (built from
`88069c4`), annotated tag `kronos--v0.1.3` (object `a79cf0af`), normal pushes; the earlier tags unchanged; the diff was
exactly `plugin.json`, `release.json`, the README and the two hook modules, with no key, token or personal data in it.
For the checks, the owner's `kronos-benchmark` marketplace pointed at the local build for a while (0.1.3 only in a scratch
project); it was restored with Claude Code's documented undo and points at GitHub (`ab711f2`) again. The parking project's
install is still 0.1.2 and its settings file is byte for byte unchanged; the test's states, cache copy and project folder
were removed. The owner's settings gained `theme` and the official marketplace during the test, not from it, and were left
alone.

**Not tested:** a real session in the VS Code panel with 0.1.3 (the owner verifies it in the parking project after the
update); the upgrade from 0.1.2 through GitHub; the extension's wording in other Claude Code versions, which is
undocumented and pinned by the tests for 2.1.352. **Known limitation:** a command sent with an `@terminal:` or `@browser`
mention, or after a block of another wording, is refused like in 0.1.2 (fail-closed); a prompt whose typed text imitates
the extension's block starts protection, which only restricts.

### Plugin 0.2.0: `/kronos:implement` (2026-12-18)

**Approved by the owner on 2026-12-18** (decision 98): the simplified workflow, implemented with the existing plugin
architecture; local development and commits only. `/kronos:integrate` stays read-only and now ends its findings with the
command to type; `/kronos:implement seed audit cleanup [--management-auth NONE|API_KEY|BEARER] [--management-header <name>]`
builds the approved parts, in the same session or a new one, from the earlier findings, with Claude Code's own dialog for
every change of a project file, and then writes and validates the configuration read-only. A resumed or forked implement
session is read-only until the command is typed again. Unchanged: portal, worker, contract, `specVersion`, the validation
hook. Plugin version 0.2.0, Claude Code 2.1.352 or newer. Published afterwards, see the next section.

**The approval mechanism, measured before the change** (Claude Code 2.1.352, the binary of both the terminal and the VS
Code extension; the extension's prompts arrive as `can_use_tool` over `--permission-prompt-tool=stdio`): a project hook
answering `ask` (19 Haiku sessions) made every write ask in `default`, `acceptEdits`, `auto`, `dontAsk` and
`bypassPermissions`; a refusal left the file unwritten, an approval wrote it; headless without a prompt route every write
was refused; without the hook `acceptEdits`, `auto` and `bypassPermissions` wrote without asking; plan mode refused the
write before the hook. **With the installed plugin 0.2.0:** installed at local scope from the built marketplace in a scratch project, the typed
`/kronos:implement seed --management-auth NONE` started protection, and one Write of a source file opened the dialog in
`default`, `acceptEdits`, `auto`, `dontAsk` and `bypassPermissions` (7 Haiku sessions, every prompt refused, the file never
written); headless in `acceptEdits` and `bypassPermissions` the write was refused with the plugin's reason.

| Check | Result |
|---|---|
| Plugin tests (`node --test integration-kit/test/*.test.mjs`) | Windows 57 pass, 3 skipped (POSIX only); Linux `node:24.22.3-bookworm-slim@sha256:873f586f…` 60 of 60; Linux with the macOS rules (`NODE_OPTIONS=--import test/macos.mjs`, children too) guard and rules 47 of 47. New: arguments of the typed line (also after the VS Code block, later lines ignored, unknown words block), `ask` for project writes, refused tooling, secret and link paths, the end of source changes when the configuration is written, read-only after resume (same ID) and fork (transcript, late history), `/compact` keeps it, an implement state without parts is refused |
| `gradlew build`, `kronosPlugin` | Successful; `KronosPluginTest` with the new skill, its links and frontmatter |
| Acceptance, Claude Code 2.1.352, Sonnet, plugin installed from the built marketplace at local scope, Write and Edit allowed in advance, prompts answered over stdio as in VS Code | `implement-none` 30 of 30 (integrate and implement in one session, then a resumed and a forked session), `implement-api-key` 32 of 32, `implement-bearer` 33 of 33, regression `sync` 18 of 18; USD 2.80, 1.06, 1.18 and 0.62 |

What the three cases showed, each on a copy of the mock without Seed, Audit, Cleanup and management authentication
(`integration-kit/test/acceptance/bare.mjs`):

- `/kronos:integrate` asked nothing and changed nothing, classified the three parts Missing (`saveable-with-findings`) and
  named `/kronos:implement`;
- Claude showed a plan and changed nothing before the answer; without `--management-auth` (case `bearer`) it asked for
  `NONE`, `API_KEY` or `BEARER` and changed nothing before the choice;
- every changed file (2 for `NONE`: a controller and the security configuration; 5 for the keyed modes, with a key filter
  and the setting `KRONOS_MANAGEMENT_KEY`) was approved in the dialog; nothing else was asked; no Git, Claude Code or
  editor settings changed; nothing was asked after the configuration was written, and the guard reported the end of the
  source changes;
- the configuration was `accepted` (levels 1 to 5 pass) with `NONE`, `API_KEY` `X-Benchmark-Key` and `BEARER`; the
  findings named `NONE` Compatible with its risk, and the key setting by name;
- the changed application built with the mock's Dockerfile, started in `kronos_kronos`, was imported unchanged in Chrome
  (SHA-256 of file = record = stored), and the **integration trial passed** in all three; with a key, Cleanup without it
  answered 401, and the key was in none of 67 files, the source or the stored configuration. The generated filter reads
  the key from `KRONOS_MANAGEMENT_KEY` with an empty default, refuses every call while it is empty and compares in
  constant time (read, not run without a key);
- resume (same session ID) and fork: the first edit was refused by the guard without a dialog; typing
  `/kronos:implement` again opened the dialog (refused there), and the file stayed unchanged.

**Owner's settings during the tests:** the `kronos-benchmark` marketplace pointed at the local build for the runs. The
user settings, `installed_plugins.json` and `known_marketplaces.json` were restored from a backup and are byte for byte as
before (SHA-256 `982feeb6…`, `5f4c122e…`, `64c143a1…`); the GitHub clone is intact at `ab711f2` (0.1.3); the test's
0.2.0 cache copy was removed; the parking project still enables 0.1.3 and was not touched. The first restore overwrote the
user settings with the backup without comparing them first; before the second, only `extraKnownMarketplaces` and
`pluginConfigs` differed. Test containers and images `kronos-impl-*` are removed; the portal keeps the applications
`p8-impl-*` and their trials, like `p5-*`.

**Not tested:** the dialog as drawn in the VS Code panel and in the terminal (the decision and the protocol were measured,
not the screen); macOS and Linux sessions (P7, blocker B1); keeping an existing compatible authentication and asking
before changing it (skill text only); the application started without a key; Claude Code versions other than 2.1.352;
`/kronos:implement` on the parking project or another real application.

### Plugin 0.2.0 published (2026-12-18)

The owner: "Approve plugin 0.2.0 for controlled testing. Perform the standard pre-push security, scope, artifact integrity
and reproducibility checks. Publish plugin 0.2.0 to the private distribution repository and verify upgrading from 0.1.3.
Push the four pending Kronos commits after confirming their approved scope … Do not introduce further features, modify
the parking project or start P7."

**Checks before the pushes:**

- Kronos commits `88069c4`, `8f8f25b`, `ccca02d`, `0189b23` (`5a8d340..0189b23`): author and committer Henry Tran, 19
  text files, all in the approved areas (the plugin, its tests and acceptance harness, `KronosPluginTest`, `decisions.md`,
  `status.md`), no binary, no co-author line; "Claude Code" appears only as the product's name, as in pushed messages.
  Every new file version and the messages scanned with the management key read from the running mock (never printed): 0
  hits, no credential pattern, no personal path or address; the only token-like text is the invented `sk-abc…` value of a
  scanner test.
- Artifact, built from a fresh clone of `0189b23` with `gradlew --no-build-cache build kronosPlugin`: 658 JUnit tests, 0
  failures, 1 skipped; `KronosPluginTest` 14 of 14; `claude plugin validate --strict` passes for the marketplace and the
  plugin; 46 files, 235,896 bytes, no CR byte; digest `2b0ad774744c48171618cab0bdbee0555b6d662f294a08af3f27662a8135a9cf`,
  plugin folder `9293dbabe1ec68f0a3fb02bd7bb958f6b27064c31ff41556482c21f53028003e` (43 files), the same from the working
  tree; `release.json` names `ccca02d`. No local identifier and no key in it; its 53 secret-like lines are all invented
  examples of the contract (`example-token-…`, templates).

| | |
|---|---|
| Distribution repository | `main` `ab711f2..7d2b9ff` "Kronos plugin 0.2.0" (built from `0189b23`, the digest in the message), annotated tag `kronos--v0.2.0` (object `2ed66428`, made by `claude plugin tag`), a normal fast-forward. Exactly the expected 10 files changed; the tags of 0.1.0 to 0.1.3 unchanged |
| Remote | `git ls-remote`: `main` and `HEAD` at `7d2b9ff`; a fresh clone of the tag from GitHub has the same commit, `fsck --strict` clean, the same digest |
| Visibility | **Public.** Without a login the API answers `"private": false, "visibility": "public"` and the tag's archive is downloadable (302 to `codeload`). 0.1.2 was checked private (404); the API's `updated_at` is 2026-12-18 14:37:52 UTC, before the 0.1.3 push (15:02 UTC), and the 0.1.3 release did not check visibility again. No step here can change it; who changed it is not known. The plugin's source is public in `kronos-benchmark` anyway, so no new code was exposed, but the README's requirement of read access to a private repository and decision 89's "private" no longer describe it |
| Kronos | `master` `5a8d340..0189b23`, a normal fast-forward. Afterwards local `HEAD`, `origin/master` and the public API at `0189b23` |

**Upgrade from 0.1.3 through GitHub** (Windows 11, Claude Code 2.1.352, a clean profile through `CLAUDE_CONFIG_DIR`; the
owner's profile was not used, and its three files have the same SHA-256 before and after):

1. Before the push: `marketplace add` of the GitHub address and `install --scope local` in a new application repository
   gave 0.1.3 from `ab711f2`; both settings saved.
2. After the push: `claude plugin update kronos@kronos-benchmark --scope local`: "updated from 0.1.3 to 0.2.0 … Restart to
   apply changes". The registry names 0.2.0 and `7d2b9ff`; the installed folder has the release's plugin digest
   `9293dbab…`; both settings kept. A second update: "already at the latest version (0.2.0)".
3. The installed hooks, called directly: `/kronos:implement seed audit cleanup --management-auth BEARER` after the VS Code
   block starts protection with the parts recorded; a source write is `ask`; `.claude/settings.json` and Bash are refused;
   writing `kronos-configuration.json` ends the source changes and the next source write is refused; an unknown word
   blocks the command; `/kronos:integrate` refuses a source write and allows a read; a normal session is untouched.
4. Uninstall and marketplace removal: the application's tracked files unchanged, only the ignored `.claude/` left; the
   clean profile deleted.

**The settings-restoration incident** (during the 0.2.0 acceptance, before this release). The acceptance registers the
built marketplace under the distribution's name `kronos-benchmark`, which replaces the owner's GitHub marketplace in the
owner's profile. The owner's `~/.claude/settings.json`, `installed_plugins.json`, `known_marketplaces.json` and the
marketplace's clone were backed up first. After the runs, the three files were copied back from the backup **without
first comparing the current `settings.json` with it**: a setting changed during that window (about 90 minutes), by the
owner or by Claude Code, would have been reverted silently. Afterwards: the three files have exactly their backup's hashes,
the clone is intact at `ab711f2`, and the marketplace points at GitHub again. Before the second restore (after the
plugin-hook matrix) only `extraKnownMarketplaces` and `pluginConfigs` differed, so only those two keys were restored; this
suggests, but does not prove, that nothing else had changed before the first. No other file of the owner was touched; the
parking project was only read. Prevention, not built (no new features in this step): run the acceptance in a clean
profile through `CLAUDE_CONFIG_DIR` with its own login, as the upgrade checks do, or restore only the plugin keys after a
comparison. The backup stays in the session's scratch folder until the owner no longer needs it.

#### Known limitations of the plugin (release 0.2.0)

Those of 0.1.1 to 0.1.3 above, and:

- **The distribution repository is public** (above); the plugin README still asks for read access to a private repository.
- The confirmation dialog was measured as Claude Code's decision and protocol (`can_use_tool` over stdio, as the VS Code
  extension receives it), not on screen in the VS Code panel or the terminal; on Claude Code 2.1.352 only. The wording of
  the VS Code block stays pinned to 2.1.352.
- macOS and Linux: unit tests only (Linux 60 of 60, macOS rules 47 of 47); no live session (P7, blocker B1).
- `/kronos:implement` has no shell: Claude cannot compile or test what it writes; the team builds, and the integration trial
  is the proof. The acceptance built the mock-derived application with warnings not treated as errors.
- Verified only on a copy of the mock without its management API, not on the parking project or another real application.
- The guard enforces the typed command, the per-change dialog, the refused paths and the read-only end; it does not know
  which file belongs to which approved part. The plan before the changes, keeping an existing compatible management
  authentication and asking before changing it are instructions to Claude, not enforced, and the last two were not tested
  live.
- Files whose content looks like a secret cannot be read, so they cannot be edited either: the team adds such settings
  itself. A file with a hard link is refused.
- Writing the configuration ends the source changes; a configuration written too early means typing the command again.
- Headless (`claude -p` without a prompt route) every source change is refused, so `/kronos:implement` needs an interactive
  session; plan mode refuses writes before the hook.
- The generated key check was read, not run, with the key missing.
- The acceptance harness replaces the owner's `kronos-benchmark` marketplace while it runs (see the incident above).
- The portal keeps the test applications `p8-impl-*` and their trials.

**Not tested in this release:** the interactive `/plugin` dialog and the auto-update switch; a running session during the
update; the parking project on 0.2.0 (the owner updates it); install by another account; macOS and Linux installs.

### Plugin 0.3.0: plan, modes, refusals and exit (2026-12-19)

The owner approved 0.3.0 on 2026-12-19, after feedback from the parking integration (decision 99): Claude Code's own
permission modes, one approval of the plan, structural changes always asked, no automatic retry of a refused change,
`/kronos:exit`, and fresh approval after resume and fork. Local commits only.

**Measured first** (Claude Code 2.1.352, the VS Code extension's route, a probe hook in a scratch project, Haiku and Sonnet):
a mode switch (`set_permission_mode`) reaches the next hook call; without a hook decision `acceptEdits` writes without a
dialog; an approval with a `setMode` update switches the mode, but a dialog forced by a hook offers no such option; a
refusal without `interrupt` lets the turn go on, with it the turn ends (`Interrupt`, `permission_denied`); no hook event
names the refused change; an Edit whose text is missing fails before any hook; and in `acceptEdits`, after "Continue with
the remaining work", Sonnet wrote a file the team had refused. These probes ran in the owner's profile and made Claude Code
refresh the official marketplace's timestamp in `known_marketplaces.json`; everything after them ran in isolated profiles.

| Check | Result |
|---|---|
| Plugin unit tests | Windows 65 pass, 3 skipped (POSIX only); Linux `node:24.22.3-bookworm-slim@sha256:873f586f…` 68 of 68; Linux with the macOS rules 55 of 55. New: plan first, its parse, modes, structural and out-of-plan changes, approved additions, refusal in its turn and later turns (also when the hooks run in either order), the end-of-cycle report, repeated cycles with the plan file in the output folder, `/kronos:exit` (VS Code block, selections, other sessions, resume, fork, retyping, an unprotected session) |
| `gradlew build` | 658 JUnit tests, 1 skipped, 0 failures; `KronosPluginTest` 14 of 14 (exit skill, the post-tool hook) |
| `claude plugin validate --strict` | Marketplace and plugin pass (isolated profile) |
| Acceptance `implement-lifecycle` (Sonnet, isolated profile with a copy of the owner's login, deleted afterwards) | **41 of 41**, about USD 3.80: integrate in accept-edits mode asks nothing; cycle 1 in Manual mode asks for the plan before any change, then each change; the refused `ManagementController.java` is neither asked again nor written in its turn, other work goes on, the plugin's report names it; cycle 2 in Auto mode asks for a new plan, then writes the plan's file without a Kronos dialog and writes the configuration again; `/kronos:exit` turns protection off and `git status` runs; the output folder keeps `kronos-plan.json`; nothing committed; build, start, import unchanged, **trial PASS**; a resume and a fork in accept-edits mode change nothing (only a new plan is asked, refused) |
| Owner's profile | `settings.json`, `installed_plugins.json`, `known_marketplaces.json` and `.credentials.json` have the same SHA-256 before and after the acceptance |

The acceptance needed three runs. The first found two faults of the harness (the Dockerfile path depended on the current
folder; the refusal pattern matched no file Claude chose) and the second a gap in the skill: Claude found the configuration
unchanged and did not write it again, so the cycle never ended. The skill now writes it in every case. The harness reads
settings and transcripts in `CLAUDE_CONFIG_DIR`, switches modes and refuses one chosen dialog.

**Verified live:** Manual and Auto in `/kronos:implement`; accept-edits for integrate and for the resume and fork; mode
switching over the extension's route; plan approval, a refusal, repeated cycles, exit, resume and fork. **By unit tests only:**
accept-edits during a source change, `dontAsk`, `bypassPermissions`, plan mode, structural and out-of-plan changes, a retry
asked in a later turn, the exit report. **Not tested:** the terminal's Shift+Tab and either dialog on screen; macOS and
Linux live; the parking project or another real application; Claude Code other than 2.1.352; Auto mode's classifier
refusing a change.

#### Known limitations of the plugin (release 0.3.0)

Those of 0.2.0 above, except that the plan step is now enforced, and:

- The scope is file by file: in Auto or accept-edits mode Kronos does not see what changes inside a planned file (the
  secret scan still runs); Claude Code's own mode decides.
- A refusal is inferred: an asked change without PostToolUse. If that hook does not run, an approved change counts as
  refused and is asked again later, never made silently.
- A new `/kronos:implement` cycle with a new plan is the team's authorization: a file refused in an earlier cycle is not
  marked there.
- Claude's own words can be wrong about the state: in one run it said the session was read-only when it was not. The
  plugin's messages are the record.
- A PermissionRequest hook of the team's own that approves dialogs would also approve the plan.

### Plugin 0.3.0 published (2026-12-19)

The owner: "Approve plugin 0.3.0 for controlled use. Keep the conservative dontAsk behavior. Perform the standard pre-push
security, scope, integrity and artifact reproducibility checks. Publish 0.3.0 and verify the upgrade from 0.2.0 using an
isolated Claude Code profile. Push commits a374a1f and 58fe44e to origin/master, then update and synchronize the status
documentation. Preserve repository visibility and personal settings. Do not introduce further features or repeat unrelated
acceptance tests." `dontAsk` stays as built: a planned change is asked, as in Manual mode.

**Checks before the pushes:**

- Kronos commits `a374a1f`, `58fe44e` (`d5e9c96..58fe44e`): author and committer Henry Tran, 18 text files, all in the
  approved areas (the plugin, its tests and acceptance harness, `KronosPluginTest`, `decisions.md`, `status.md`), no binary,
  no co-author line. Every new file version and both messages scanned with the mock's management key (never printed): 0
  hits; the only credential-like text is the scanner's own patterns and its invented test values; no personal path beyond
  the owner's name and repository address in lines pushed before.
- Artifact, built from a fresh clone of `58fe44e` with `gradlew --no-build-cache build kronosPlugin`: 658 JUnit tests, 0
  failures, 1 skipped; `KronosPluginTest` 14 of 14; `claude plugin validate --strict` passes for the marketplace and the
  plugin (isolated profile); 47 files, 257,788 bytes, no CR byte; digest
  `e88068bbd80c9aba2497fbcaec3ea7a54c14abdb1364e232e2ef0aa9de410d4b`, plugin folder
  `3fa233a851b4e1658f51def2f73b2c81a4e41fd56d041f634b4792867fe37465` (44 files), the same from the working tree;
  `release.json` names `a374a1f`. No key, credential pattern or local path in it.

| | |
|---|---|
| Distribution repository | `main` `7d2b9ff..8e36738` "Kronos plugin 0.3.0" (built from `58fe44e`, the digest in the message), annotated tag `kronos--v0.3.0` (object `99e18fc5`, made by `claude plugin tag`), a normal fast-forward. Exactly the expected 10 files changed (the new `skills/exit/SKILL.md` among them); the tags of 0.1.0 to 0.2.0 unchanged |
| Remote | `git ls-remote`: `main` and `HEAD` at `8e36738`; a fresh clone of the tag from GitHub has the same commit, `fsck --strict` clean, the same digest |
| Visibility | Still **public** (`"private": false`), read without a login; not changed |
| Kronos | `master` `d5e9c96..58fe44e`, a normal fast-forward; this status update follows it |

**Upgrade from 0.2.0 through GitHub** (Windows 11, Claude Code 2.1.352, a clean profile through `CLAUDE_CONFIG_DIR`
without the owner's login; the owner's `settings.json`, `installed_plugins.json`, `known_marketplaces.json` and
`.credentials.json` have the same SHA-256 before and after):

1. Before the push: `marketplace add` of the GitHub address and `install --scope local` in a new application repository
   gave 0.2.0 from `7d2b9ff`; both settings saved.
2. After the push: `claude plugin update kronos@kronos-benchmark --scope local`: "updated from 0.2.0 to 0.3.0 … Restart to
   apply changes". The registry names 0.3.0 and `8e36738`; the installed folder has the release's plugin digest
   `3fa233a8…`; both settings kept. A second update: "already at the latest version (0.3.0)".
3. The installed hooks, called directly (23 of 23 as expected): a normal session is untouched;
   `/kronos:implement seed audit cleanup --management-auth NONE` after the VS Code block starts protection; a source write
   before the plan and Bash are refused; the plan is asked in accept-edits mode; a planned file is asked in Manual, `dontAsk`
   and bypass mode and left to Claude Code in accept-edits and Auto mode; a file outside the plan and `pom.xml` are asked in
   accept-edits mode; a refused file is refused for the rest of its turn and asked again in the next; `.claude/settings.json`
   is refused; writing the configuration ends the cycle with the report of changed, refused and unchanged files; then source
   writes are refused; `/kronos:exit` turns protection off with the unfinished work and a source write passes;
   `/kronos:integrate` turns it on again.
4. Uninstall and marketplace removal: only the ignored `.claude/` left in the application; the clean profile deleted.

No Claude session ran in this step, as the owner asked (no repeated acceptance). **Not tested:** the upgrade on macOS and
Linux; the parking project on 0.3.0 (the owner updates it); install by another account.

## Phase 7 Checkpoint A (2026-12-19)

Approved by the owner on 2026-12-19, working alone: "Proceed autonomously with Checkpoint A now"; "Do not provision billable
GCP resources before I approve the project, billing account, domain, resource list and estimated cost"; no commit or push
without approval. Plan and decisions: decision 101; how to deploy and operate: [infra/gcp/README.md](../infra/gcp/README.md).

### Built

| Part | What |
|---|---|
| `infra/gcp/` | `config/` (settings with reuse of existing resources, shared helpers), `provision/` (foundation, network with Cloud NAT and firewall, VM with data disk and snapshots, load balancer with IAP; `vm-startup.sh` and `kronosctl.sh` on the VM), `deploy/` (the VM's Compose file, `deploy.sh`), `operations/` (`platform.sh` deactivate, reactivate, status; `platform.cmd` for Windows; `backup.sh`), `verify/smoke.sh`, `teardown/teardown.sh`. Not yet: `iam/participants.sh`, `monitoring/` (B and C) |
| Portal | `KRONOS_AUTH_MODE` `LOCAL` (default, unchanged) or `IAP`. `IdentityFilter` checks IAP's token with Nimbus JOSE+JWT (`IapTokenVerifier`: ES256, Google's keys, issuer, exact audience, expiry, issued-at, email and subject, 30 s skew), then `access.json` (`AccessRepository`, read again when it changes, nobody without it). Until B only `admins` may sign in; others get 403 `NOT_REGISTERED`, a missing or bad token 401 `SIGNED_OUT`. Only `GET /actuator/health` needs no token. `GET /api/me`. `KRONOS_ALLOWED_HOSTS`. A file `state/maintenance.json`, written only by an administrator, refuses starts and cleanups with 503 `MAINTENANCE`; cancels still work |
| Frontend | The header shows the Google account and "Sign out" in the cloud, and why an account cannot use Kronos; a 401 of IAP asks to reload. API calls carry `X-Requested-With`, so that IAP answers 401 instead of a redirect |
| Local | `compose.yaml` unchanged; demo, origin and host checks unchanged |

### Verified

| Check | Result |
|---|---|
| `:core:test :portal:backend:test` | 311 tests, 0 failures (1 skipped, the existing one in `JsonFilesTest`). New: `IapTokenVerifierTest` 11 (valid, skew, expired, future `iat`, other audience, other issuer, no email or subject, other key under Google's key ID, unknown key ID, HS256 and RS256, unsigned or broken), `IdentityFilterTest` 8, `PortalApiTest` local session and pause |
| Worker and mock | Compile against the changed `core` |
| Frontend | 403 tests (new: header, interceptor, 401), production build, Prettier |
| Portal image in IAP mode (throwaway container, no volume) | Health 200 with `Host: localhost`; `/api/me` and `/` without token 401; forged token 401; other host 403; `POST /actuator/health` 401; a token with one of Google's current key IDs and a wrong signature is refused as "Invalid signature", so the keys were fetched from Google; IAP mode without audience refuses to start |
| Local stack, portal only | `/api/me` = `local`, admin, `LOCAL`; pages 200; start refused `NO_WORKER`; with `maintenance.json` 503 `MAINTENANCE`; foreign origin 403. The pause file was removed and the portal stopped again |
| `kronosctl` in a Debian 12 container | Idle detection with a real `flock` on `load.lock` (read from `/proc/locks`, never taken), waiting gives up without stopping anything, pause file root-owned 0644, `admins` keeps other entries and refuses an empty list, firewall rules load in iptables and are idempotent, nothing starts without the mounted data disk |
| Scripts | `bash -n` for all; ShellCheck 0.10.0 without warnings; `docker compose config` of `deploy/compose.yaml` resolves, and fails without the deploy settings |

Not tested before the deployment: the sign-out address `?gcp-iap-mode=CLEAR_LOGIN_COOKIE` (from IAP's documentation). No
benchmark ran; the worker is unchanged apart from the new `DataLayout.maintenance()`.

### Read-only inventory of Google Cloud (2026-12-19)

- The owner's account belongs to the company's organization, may **create projects** in it and **link** its one open
  billing account. Three projects are visible: two empty "My First Project"s (one without billing, Compute API off) and
  the parking project (owner role).
- **Organization policies** (effective on the parking project): no restriction on external IPs, load balancer types,
  locations, member domains or Cloud NAT; OS Login and Shielded VM are not enforced (the scripts set both anyway).
- **Quotas** in the parking project, asia-southeast1: N2 CPUs 32, CPUs 32, in-use addresses 4, static addresses 8, SSD
  250 GB. A new project gets its own quotas; check them after creating it.
- **Parking project:** two stopped VMs (`lt-k6` n2-standard-8, a bastion), `parking-vpc` without router or NAT, no Cloud
  Run service, no Cloud SQL instance, no load balancer. So it is no target for Seed, Audit and Cleanup, and nothing in it
  can be reused or monitored now. Left unchanged.
- **Prices** from the Cloud Billing catalogue (USD): N2 core $0.038999/h and GB $0.005226/h in Singapore, so n2-standard-8
  **$0.479/h**; pd-balanced $0.11 per GB-month; snapshots $0.061 per GB-month; global forwarding rule $0.025/h; Cloud NAT
  address $0.005/h; load balancer data $0.009/GB. Cloud NAT gateway ($0.0014/h per VM) and processing ($0.045/GB) are from
  the pricing page. **Idle about $32 a month, running $0.48/h, about $51 a month with 40 hours.**

### Deployed (2026-12-19)

The owner accepted Checkpoint A on its local verification and approved the deployment: a dedicated project, n2-standard-8
on demand, private VM with Cloud NAT, HTTPS load balancer with IAP, sslip.io, one administrator, about $32 a month idle
and $51 with 40 running hours; one command each to deactivate and reactivate the platform; no push.

- **Project** `kronos-benchmark-2026` (new, in the company's organization, linked to its open billing account),
  asia-southeast1-c. The portal is `https://kronos.<load-balancer-address>.sslip.io`; `platform.sh status` prints it, and
  `network.sh` the egress address (Cloud NAT) for participants' allowlists. Administrator: the owner's account only (IAP access and `access.json`).
- **Resources:** `kronos-vpc`, `kronos-subnet` (10.20.0.0/24, Private Google Access off), `kronos-router`, `kronos-nat`
  (static, 32,768 ports), `kronos-nat-ip`, firewall rules `kronos-allow-lb-health`, `kronos-allow-iap-ssh`,
  `kronos-deny-private-egress`; service account `kronos-platform` (no keys, reads images only); Artifact Registry
  `kronos`; `kronos-data` (50 GB) with `kronos-daily` (14 days); `kronos-vm` (n2-standard-8, Ice Lake, Debian 12, Shielded
  VM, OS Login, no public address, deletion protection, Docker 29.10.2 held); `kronos-lb-ip`, `kronos-ig`,
  `kronos-portal-hc`, `kronos-portal` (IAP on), `kronos-urlmap`, `kronos-cert` (ACTIVE), `kronos-ssl` (TLS 1.2+),
  `kronos-https-proxy`, `kronos-https` (443 only). APIs: Compute, IAP, Artifact Registry, OS Login, IAM, Resource Manager.
  Google also created the project's `default` network with its open SSH, RDP and ICMP rules; nothing runs in it.
- **Deployed images:** built once from `ea3dc22` (portal `sha256:e8c50346…`, worker `sha256:3344151d…`), tagged also with
  `0d950f5`, the last commit that changed their sources; later infrastructure commits deployed them without a rebuild.

Found and fixed while provisioning from Windows (Git Bash; commits `ea3dc22`, `1285ee8`, `95abe7c`): the CPU platform
setting was unquoted; Git Bash rewrote `/actuator/health` into a Windows path; the Resource Manager API was missing for the
IAP binding; `deploy.sh` failed at exit on its cleanup; the smoke check for open ingress rules passed when the rules could
not be read; a changed administrator list reached the portal only after a restart (a file mount keeps the replaced file;
`access.json` is now in its own mounted folder); and the startup script switched IP forwarding off under a running Docker
(the image's `60-gce-network-security.conf`), which cut the load balancer off after every boot.

| Check (deployed) | Result |
|---|---|
| `smoke.sh` outside and inside | 25 of 25 PASS: no public VM address, no ingress open to the internet, certificate ACTIVE, backend HEALTHY, no `allUsers`, a browser is sent to Google sign-in, API 401 without sign-in, no HTTP on port 80 (Google's edge closes without an answer), TLS 1.1 refused; data disk with marker; both containers cannot get a metadata token or reach the VM or private ranges, and reach the internet through the NAT address; portal 401 without and with a forged token; `access.json` root-owned, the only file the portal sees; `secrets` 10001/0700 |
| Public address | Only 443 answers; 22, 8080 and 8090 closed |
| Sign-in through real IAP, with a temporary service account signing its own token | Without IAP access: IAP 403. With IAP access, not in `access.json`: portal 403 `NOT_REGISTERED`, so IAP's real token passed signature, issuer and audience. Added as administrator: `/api/me` 200 with its email and `IAP`, page and API 200, a foreign origin 403, without a restart; removed: 403 again. The account, its access and the test configuration were removed afterwards |
| Deploy | First deploy healthy (snapshot, drain, switch, undrain). Second deploy without rebuild: same digests, runner kept running, portal recreated, healthy |
| Restart | `systemctl reboot`: Kronos back by itself through the load balancer in about 55 s, with a configuration saved before |
| `platform.sh` | `deactivate` 91 s (drain, idle, stop containers and VM, verified TERMINATED), again: no-op; status `DEACTIVATED`, the portal answers 503; `reactivate` 77 s (start, data disk, portal and worker health, undrain, load balancer healthy), configuration kept, again: no-op. With `load.lock` held and a 1-minute limit, `deactivate` gave up, undrained, stopped nothing, exit 1 |

**Not tested in the cloud:** the owner's own sign-in in a browser, the sign-out link and the frontend header there;
rollback, restore and teardown; Cloud Run scaling in `platform.sh` (no Kronos-owned service exists, and none was created
for it); Cloud NAT under load; any benchmark (none ran; no target with Seed, Audit and Cleanup exists in the cloud).

## Phase 7 Checkpoint B (2026-12-20)

Design (decision 102) and local result approved by the owner on 2026-12-20, committed locally (`984401d`) and deployed; not pushed. Use:
[infra/gcp/README.md](../infra/gcp/README.md#participants).

### Built in Checkpoint B

| Part | What |
|---|---|
| Ownership | `owners/` files; an ID belongs to whoever saves it first, also after deletion; others get 404. Saves name their revision: 428 without one (shared deployment only), 412 `CHANGED_ELSEWHERE`, 409 `ID_TAKEN` or `ID_EXISTS` |
| Reports | `PRIVATE` by default, `SHARED` as a reduced copy (`SharedResult`). Only administrators delete, refused while the run is active or its test data is not confirmed as removed |
| Targets | Approved once per owner and destination, by an administrator under My App; HTTPS on port 443 only. Every lookup (Java) and every connection (k6) is checked; more reserved ranges |
| Limits | One benchmark at a time, others see only "busy"; optional `KRONOS_MAX_RUNS_PER_DAY` |
| Pages | Message and "Open the saved version" for a stale save, target state and approval, sharing, deletion with application and run ID, busy message |
| Google Cloud files | `iam/access.sh` (`list`, `apply`), `kronosctl access` instead of `admins`, `KRONOS_PARTICIPANTS`, `KRONOS_REQUIRE_HTTPS` for the runner |

Local use is unchanged: one person, the administrator `local`, no approval, no sharing. New there: "Delete report …".

### Verified locally

| Check | Result |
|---|---|
| `:core:test :worker:test :portal:backend:test` | 226, 316 and 129 tests, 0 failures (1 skipped, the existing one in `core`). `SharedPortalTest` (17) uses signed tokens of two participants and an administrator. Five rules broken on purpose made 5 of them fail |
| k6 scripts | 11 of 11 |
| Frontend | 419 tests, production build, Prettier |
| Two trials through the portal, real images, temporary stack | Both PASS, 300 of 300 sent, 0 dropped. The second needed consent for the kept data of the first (409 `PENDING_CLEANUP`) |
| k6 network protection: the plan of that trial sent again by the real k6 | With its own ranges 329 of 329 requests answered; with the ranges of the cloud settings 329 of 329 refused by k6 (error 1110, blocked address); with an empty or missing list k6 does not start |
| Worker with the cloud settings against the mock | Private address refused, `http://` refused, another port than 443 refused, each before Seed |
| Chrome, portal in IAP mode with a test stand-in for IAP (administrator, two participants, one unknown account) | Import and save; ID taken; stale tab refused, then reloaded; approval dialog; a changed destination waits again; private report "does not exist" for others; shared report without address, batch ID and evidence; participants cannot delete, share or clean up somebody else's run; deletion refused while data is kept or the run is active, and works after the cleanup, the other report stays; "Kronos is busy" without a run ID; no sharing controls in local mode |
| Scripts | `bash -n`, ShellCheck (two older notes), `access.sh` against a fake `gcloud`: `list` changes nothing, `apply` asks and changes only the differences, groups stay |

Corrected during these checks: a shared report could quote a broken audit answer in a check that could not be judged; a
private target was reported as "cannot be found" instead of with its reason.

The runs of the browser check were started in local mode and their owner file was then changed to a participant, because
the mock has no HTTPS address. So **no run was started by a participant at an approved target end to end**; the tests of the portal cover
the start up to the request file.

### Deployed (2026-12-20)

With the owner's approval, on the existing resources of `kronos-benchmark-2026`; nothing new was created except the two images
and the pre-deploy snapshot. Platform **deactivated** afterwards (`INACTIVE`, VM TERMINATED).

- **Version:** commit `984401d`, images tagged `984401d04312`: portal `sha256:1e415714…`, worker `sha256:aceb4bde…`.
- **To go back:** `deploy.sh rollback` (Checkpoint A, portal `sha256:e8c50346…`, worker `sha256:3344151d…`), or the snapshot
  `pre-deploy-984401d04312-20261220-015206`. Neither has been tried on Google Cloud.

| Check (deployed) | Result |
|---|---|
| Control script | `vm.sh` and `platform.sh refresh` while Checkpoint A ran: installed `kronosctl` has the checksum of the repository, containers kept running |
| `deploy.sh up` | Snapshot, pause, switch, healthy, resumed; no container restarts |
| `smoke.sh` | 25 of 25 PASS |
| Cloud settings of the runner | `KRONOS_REQUIRE_HTTPS=true`, `KRONOS_ALLOW_PRIVATE_TARGETS=false` |
| Access | `access.json`: 1 administrator, 0 participants. `access.sh list` against Google Cloud: the IAP role agrees, no difference. `apply` not run, nothing to change |
| Administrator through the real IAP | The new portal admitted a request with a valid IAP token and refused none; only the administrator is registered. The new pages were **not** looked at in a browser |
| Data | The data disk held no applications, reports, keys or kept test data, before and after; so keeping existing ones was not put to the test |

### Remaining live verification

Commands: steps 3 and 4 in [infra/gcp/README.md](../infra/gcp/README.md#deploying-checkpoint-b). No further participant is added
before these checks pass. None of them needs an official 180 s load.

**Needed first:** a second Google account of the organization as test participant, and an application in
`parking-project-demo-2026`, whose integration is prepared separately. Kronos needs from it: a public `https://` address on
port 443 with a valid certificate that answers without a Google identity token (Kronos sends none); Seed, Audit and
Cleanup; and its configuration JSON. The owner uses `managementAuth` `NONE`, so no management key is needed. Then anybody who
knows the address can call Seed and Cleanup, unless the application limits callers; if it does, it has to allow the egress
address that `smoke.sh` prints.

| # | Check | Passes when |
|---|---|---|
| 1 | Administrator in a browser (the rest of the deployment check is done, see above) | Signs in; My App, Run Benchmark and Reports open without errors |
| 2 | `access.sh` against Google Cloud (so far only a fake `gcloud`) | `list` shows only the expected difference; after `apply` the participant signs in through IAP; an account that is not listed is refused |
| 3 | Isolation through the real IAP, two accounts | The participant sees no application, report or run ID of the administrator, and a copied report address says that it does not exist; an application ID of the administrator is refused as taken; a save in an outdated tab is refused |
| 4 | Target approval | The participant imports the parking configuration; the start is refused until the administrator has approved its destination; with another address it waits again |
| 5 | **First run by a participant at an approved target**, one trial through Cloud NAT. Never done end to end, also not locally | All requests sent, 0 dropped, no technical error; Seed and Audit work. A FAIL verdict that the application deserves also passes this check |
| 6 | One benchmark at a time | While it runs, the administrator cannot start another; the participant learns only "busy" about a run of the administrator |
| 7 | Cleanup and deletion | The report cannot be deleted while test data is kept; the participant's cleanup ends CLEAN; the participant cannot delete the report, the administrator can; other reports stay |
| 8 | Sharing | A shared report of the participant shows a second participant no address, batch ID or evidence; private again, it is gone for them. With one test account: the administrator shares, the participant reads |
| 9 | Removal | Out of `KRONOS_PARTICIPANTS` and `access.sh apply`: refused at the next request, the report stays for the administrator |
| 10 | `deactivate`, `reactivate` | Owners, approvals and reports are still there |
| 11 | Decision 103 through the real IAP, with a second participant | The owner shares an application; the person with access starts a trial; owner and administrator see the busy banner with who runs it, the third account only "busy"; Step 5 updates after an approval without a reload; revocation stops new starts only |

Not part of it: Cloud NAT and the VM under the official load (Phase 6), and monitoring, which has [checks of its own](#live-verification-of-c-and-d).

Left on the owner's computer: the volumes `kronos-cpb_data` and `kronos-cpb_secrets` of the temporary stack (test data
and a throwaway key only), and the rebuilt images `kronos-portal:local` and `kronos-worker:local`. The volumes of the project
`kronos` were not touched.

## Evaluation, report and application sharing (decision 103, 2026-12-20)

Approved by the owner on 2026-12-20, implemented and verified locally on top of `436fe98`, and committed locally as
`242586b` after the owner approved the verification. Deployed for the administrator and pushed on 2026-12-20, see
[below](#deployed-decision-103-2026-12-20). What changed and why is in [decision 103](decisions.md); the rules in [workloads](workloads.md#how-a-result-is-judged).

### Built

- **Worker:** business correctness (`correctness` per execution) apart from request handling; check status `REPORTED`;
  race judged by stored reservations; race answers in `performance.served`; never a PASS for nothing; refusal beside an
  error INCOMPLETE; negative closing balance FAIL; new first-come-first-served text; `mean` in latencies; benchmark
  definition version 3; `run-files.schema.json` (not part of the participant contract) and the permitted fields of
  `SharedResult`.
- **Portal backend:** sharing (`sharedWith`, `GET/PUT/DELETE /api/applications/{id}/access`, *may use* and *may manage*,
  run rights from the run), `startedBy` and `mayShare` in run summaries, `busyWith` in `GET /api/worker`.
- **Portal frontend:** Step 5 and Run Benchmark read the approval again (every 5 s while waiting, after a refused start, after
  approve and revoke); share dialog; rows and banners for shared applications; a busy notice with stage, execution and
  elapsed time on My App (also as a row badge), the Integration trial and Run Benchmark, starts disabled and data reloaded
  when the run ends; banners with title and symbol for waiting approval, kept or failed cleanup, shared access and
  measurement limitations; application and run IDs as chips; the report in sections with a latency table; guide pages.

### Verified (2026-12-20, after the last code change)

| Check | Result |
|---|---|
| `./gradlew :worker:test :core:test :contract:test` | Pass, including the new damage cases; the expected lines in `worker/src/test/resources/verification` changed only where a rule changed |
| `./gradlew :portal:backend:test` | Pass, including `SharedPortalTest` (sharing, revocation, busy state per person, shared result fields) |
| Frontend `ng test` | 63 files, 452 tests pass; development build, `format:check` and `tsc --noUnusedLocals` clean |
| Scenarios `async-backlog`, `no-audit-long` | 2 of 2 as expected against the rebuilt images: `async-backlog` now PASS with `performance.keeps-pace` REPORTED, `no-audit-long` with `performance.keeps-pace` REPORTED. The other scenarios were not run |
| Chrome, local mode, throwaway stack | Real trials against the synchronous and the asynchronous mock: Pass. The busy banner ("Your benchmark is running", stage Prepare to Load, elapsed time) disappeared without a reload when the trial ended. Kept test data: banner on Run Benchmark, cleanup from the page. Report: sections in the approved order, latency table per operation and overall with average, accepted-later times apart, details closed and opened for printing, limitations banner, no console error |
| Chrome, old results | Five results copied read-only from the project volume (definition versions 1 and 2: trials, races, a hybrid race, a custom run with two executions) open without errors, keep their verdict (a version 2 race stays FAIL), show "Not recorded" for the average and say that they have no correctness verdict of their own |
| Chrome, IAP mode, throwaway stack | Signed tokens of a stand-in for IAP (ES256, own key set), `access.json` with an administrator and three participants; an unlisted account refused. Runs were driven by a stand-in worker that writes the worker's files, because IAP mode accepts only `https://` targets on port 443 |
| Approval | Owner's Step 5 and Run Benchmark show "Waiting for target approval" with the start disabled; after the administrator approved in another browser, both updated within 5 s without a reload |
| Sharing | The share dialog offers only registered participants; owner's row "Shared with 1 person"; the person with access sees "Shared with you by …", no "More" menu, is sent from the setup to Run Benchmark; a third participant sees nothing and a copied report address "does not exist" |
| Busy state | Run of the person with access, queued then running: owner and administrator see who runs it, with stage and elapsed time, and a row badge; owner's Step 5 and Run Benchmark have the start disabled; the starter sees "Your benchmark …"; the third participant sees only "Kronos is busy with another benchmark", and the page holds no application or run ID. Revoked while running: the starter still follows the run. After the end every page cleared the banner and offered the start again without a reload |
| After revocation | The application is gone from the person's list, a new start gets 404; their own report opens without the evidence ZIP and sharing; a failed cleanup of their run can still be retried from it; the owner reads the report with ZIP and sharing |

### Deviations from the plan

- A person with access does not see the setup read-only: the configuration is withheld, and they are sent to Run
  Benchmark. The evidence ZIP is for owners and administrators only.
- A free race space for which no request got any answer is INCOMPLETE (planned: FAIL). A race with unfinished (PENDING)
  requests stays INCOMPLETE even with 80 stored. An unstored success fails `reservation.confirmed-stored`, not the race total.
- Throughput is shown for constant load; a race shows "One burst". The active-run card on My App became the busy notice.

### Not tested, and findings

- Not tested: the real IAP and Google Cloud, a run by a participant at a real `https://` target, official benchmarks, the
  other scenarios, the plugin. In IAP mode the run itself came from the stand-in worker.
- Fixed after the review, with the owner's approval of 2026-12-20: a private report names everybody who can read it (the
  owner of the application, the person who started the run when that is somebody else, and the administrators), and the
  waiting-for-approval banner of Step 5 and Run Benchmark says that Kronos notices the approval by itself, without a
  reload. Checked with the unit tests of the three components, not again in the browser.
- Accepted by the owner as known limitations (2026-12-20), polling and revocation unchanged:
  - Pages poll at different intervals, so the stage shown can differ for a few seconds between two open pages.
  - After a revocation the person's My App list keeps the application until the run ends or the page is reloaded; a
    start from it is refused.

The owner approved the implementation and its verification on 2026-12-20.

Left on the owner's computer: the rebuilt images `kronos-portal:local`, `kronos-mock:local` and `kronos-worker:local`. The
throwaway containers and network were removed; the volumes of the project were not touched.

### Deployed (decision 103, 2026-12-20)

With the owner's approval, with the existing scripts on the existing resources of `kronos-benchmark-2026`; nothing new was
created except the two images and the pre-deploy snapshot. Platform **deactivated** afterwards (`INACTIVE`, VM TERMINATED).

- **Version:** HEAD `355ccd8`. `deploy.sh` tags the images with the last commit that changed what they contain, `242586b`
  (`355ccd8` changed only this file): portal `sha256:d4375589…`, worker `sha256:26d805ce…`; the registry tags
  `242586bec1b9` point to exactly these digests.
- **To go back:** `deploy.sh rollback` (Checkpoint B, portal `sha256:1e415714…`, worker `sha256:aceb4bde…`), or the snapshot
  `pre-deploy-242586bec1b9-20261220-045236`. Neither has been tried on Google Cloud. Checkpoint B ignores the added
  `sharedWith` (Jackson 3.1.8 ignores unknown fields by default; checked on its own, not with the old images); a `REPORTED`
  check shows there only its name.

| Check (deployed) | Result |
|---|---|
| Outgoing commits | 10 commits reviewed before the push: no key, token, billing or organization ID, no real address except the Git author's, which is already public; IP addresses only reserved and test ranges; the portal address only as a placeholder |
| `platform.sh reactivate` | `Result: ACTIVE`; Checkpoint B (`984401d04312`) healthy before the deploy |
| `deploy.sh up` | Images built and pushed, snapshot, pause, switch, both containers healthy, resumed; exit 0 |
| `smoke.sh` | 25 of 25 PASS |
| `platform.sh status` | `Overall: ACTIVE`; portal and worker healthy; the load balancer sees the portal healthy; no benchmark, request or kept test data |
| Cloud settings of the runner | `KRONOS_REQUIRE_HTTPS=true`, `KRONOS_ALLOW_PRIVATE_TARGETS=false` |
| Data | Before and after the deploy: 1 application, 1 run, 1 application owner, 6 run ownerships, the target approvals, no key, no kept test data; one checksum over all these files is the same before and after |
| `platform.sh deactivate` | `Result: INACTIVE`, VM TERMINATED |

Not checked here: the new pages in a browser through the real IAP (needs a Google sign-in), and sharing and the busy state
with a second account; both are part of the [live verification](#remaining-live-verification) (check 11).

## Infrastructure monitoring (Checkpoints C and D, 2026-12-20)

Approved by the owner on 2026-12-20 as one checkpoint, implemented on top of `ce5d04d`, committed
as `b12b390` and [deployed](#deployed-checkpoints-c-and-d-2026-12-20) the same day. Why: [decision 104](decisions.md). How:
[architecture](architecture.md#infrastructure-monitoring). What the values mean: [workloads](workloads.md#evidence-about-causes).

### Built (C and D)

- **Worker:** load times per execution, samples of the load generator every second and at the end of k6, kinds of requests
  without an answer; the command `monitor` with collectors for Cloud Run, Cloud SQL and the Kronos VM.
- **Portal:** settings and access check per application, approval of a project per owner, "Collect again", deletion with the
  report, a form without names for shared reports, `infrastructure.json` in the evidence ZIP. My App has the dialog and the
  approval; the report has the section "Infrastructure" with sizes, tables, charts along the load and the load generator.
- **`infra/gcp`:** monitor container with its own user, network, firewall rules and folders; APIs and one role for the Kronos
  project; 6 more checks in `smoke.sh`; `monitoring/participant-access.sh`.

Unchanged: participant contract, configuration JSON, plugin, workloads, verdict rules, definition version 3.

### Verified locally (C and D)

After the last code change: `./gradlew build` (811 Java tests, 1 skipped on Windows, 0 failures), `ng test` (66 files, 486
tests), `ng build`, `format:check`. Before it, and not repeated because nothing of it changed: 11 k6 script tests, `bash -n` and
`shellcheck` (only two old notes), `docker compose config`, and in a throwaway Debian container the firewall rules and folder rights.

With the real images, the synchronous mock and a stand-in for Google's APIs and IAP in a throwaway stack:

| Check | Result |
|---|---|
| Runs | Trial, two races with 200 users, 100 operations/s for 180 s (18,000 sent, 0 dropped), another trial: all PASS. Every `result.json` was written before its collection began and never changed afterwards |
| Monitor stopped during a race | PASS as usual. After the monitor's start the configuration was read "after the load", and the report says so |
| Pending to Collected | First attempt at the announced time, 7 minutes after the load, for trial, race and 180 s run; also after the monitor was replaced in between. The open page updated itself |
| Values | Averages of the 180 s run use only the two minutes inside the load; calculated by hand for requests, instances and CPU. A race has no average and says why |
| Load generator | 180 s run: 0.6% processor of k6, 2.2% of the computer, about 100 connections, 104 MB. Race: 588 bytes per reservation, 42.5% of the computer during the burst |
| Report deleted while pending | 404 at once; request and result are gone and did not come back after their time had passed |
| No permission | Access check and report name the reason for each resource. After the grant, "Collect again" collected everything |
| Approval withdrawn while pending | "Stopped"; nothing of the application was collected. After a new approval "Collect again" worked |
| Shared report through signed IAP tokens | JSON, result and page hold no project, service, instance, region or revision name; no "Collect again" and no ZIP. Before sharing 404; settings 404 |
| Secrets | The environment value, the token and the error text that the stand-in returned are in no stored file and no log |
| Chrome | Dialog, approval, withdrawal, access check, notes in My App, report main part, details, charts with shaded load, print view: no console error and nothing cut off |

**Found and fixed by these runs:**

- The load generator was read only once per second, so the burst of a race, which ends within a second, was missing: not one
  byte of the 200 reservations was recorded. Now one more reading follows the end of k6.
- A pending report showed an empty table and a remark about Cloud NAT before Google had been asked.
- "1 instances" beside a label that says instances; the first and last point of a chart were cut in half.

### Not tested, and limits (C and D)

- **Not yet tried with Google Cloud:** a whole collection after a run, the metrics of Cloud Run and Cloud SQL with their names and
  delays, the roles in a participant's project, the rollback.
- No load near the official one was watched. What the sampler costs there is not known; at 100 operations/s it was not noticeable.
- Cloud NAT: Google reports real zeros on the Kronos VM (2026-12-20). The report's wording was corrected with decision 105.
- A configuration that changed and changed back during the load is not noticed.
- The viewer roles let Kronos read the measurements of the participant's whole project. The price of these queries was not examined.
- The local version has no monitor and shows only the load generator.

Left on the owner's computer: the volume `kronos-cdtest_root` of the throwaway stack (test data and a throwaway key only); removing
volumes is refused for the assistant, so the owner runs `docker volume rm kronos-cdtest_root`. Its containers, network and images
are removed. The volumes of the project `kronos` were not touched, and the images `kronos-*:local` do not have this work yet.

### Deployed (Checkpoints C and D, 2026-12-20)

With the owner's approval, with the existing scripts on the existing resources of `kronos-benchmark-2026`. New there: the two
images, the pre-deploy snapshot, the monitor container, the APIs and the role below. The platform was already active and was
**left active** for manual checks. Local tests were not repeated, the plugin was not rebuilt, no benchmark was run and nothing was
changed in the parking project.

- **Version:** `b12b390`, portal `sha256:b1c8aff9…`, worker and monitor `sha256:22be24f7…`.
- **To go back:** `deploy.sh rollback` (decision 103, portal `sha256:d4375589…`, worker `sha256:26d805ce…`), or the snapshot
  `pre-deploy-b12b3906a4c9-20261220-071540`. Neither has been tried on Google Cloud.

| Check (deployed) | Result |
|---|---|
| Changes before the commit | 121 files, all of C and D; no key, token, private address or real e-mail address. The only match is an invented token in a test |
| `foundation.sh` | Monitoring was already on. New: Cloud Run Admin and SQL Admin; Google switched on Pub/Sub and Container Registry with them and gave its own service agents their roles. New role: `roles/monitoring.viewer` for the Kronos account. Nothing removed |
| `vm.sh`, `refresh` | The new kronosctl installed while Kronos kept running |
| `deploy.sh up` | Images built and pushed, snapshot, pause, switch, resumed; exit 0 |
| `smoke.sh` | 31 of 31 PASS |
| Containers | Portal, runner and monitor healthy, no restart, no error in their logs; the monitor uses 61 of 512 MB |
| Measurements of the Kronos VM | Asked with the VM's own account: processor, network in both directions and NAT drops all answer with a value per minute; NAT drops are real zeros, six series by reason and protocol |
| Data | 3 runs, and 1 kept test data batch as before the deploy. Since the deploy began only the two signs of life were written. The other counts and a checksum from before are missing, because that attempt could not read the folders |

Not checked here: the pages in a browser through the real IAP, which needs a Google sign-in.

### Live verification of C and D

Steps 1 and 2 passed on 2026-12-20. The others are the owner's. Found for them in `parking-project-demo-2026`, read only: service
`parking-reservation` and instance `parking-db`, both in `asia-southeast1`; the three APIs are on; the Kronos account has no role
there, as step 4 needs it. The service accepts **internal traffic only** (`ingress: internal`), and no public load balancer was
found: the access check works like this, but a trial (step 6) needs the parking application activated first.

| # | Step | Passes when |
|---|---|---|
| 1 (passed) | `foundation.sh`: three APIs, `roles/monitoring.viewer` in the Kronos project | No error; nothing else changes |
| 2 (passed) | `reactivate`, `vm.sh`, `refresh`, `deploy.sh up`, `smoke.sh` | 31 of 31; applications and reports as before |
| 3 | Activate the parking application. Enter project, service and instance in the dialog; the administrator approves `parking-project-demo-2026` | Before the approval "Check access" is not possible |
| 4 | "Check access" **before** the roles are given | Says "no permission" for both resources |
| 5 | Give the roles in `parking-project-demo-2026` (`participant-access.sh grant`), then "Check access" | Both resources can be read, at the latest after some minutes |
| 6 | One trial | The report appears at once as Pending, then Collected about 7 minutes after the load. Three values agree with Metrics Explorer: requests, instances, database CPU of the same minute |
| 7 | Share that report with a second account | No names in page and JSON |
| 8 | One official 180 s run, when the owner wants one | Dropped operations, NAT drops and the load generator are recorded, no sign that the monitor disturbs the load |
| 9 | `deactivate` while a collection is pending, then `reactivate` | deactivate names it; the collection ends afterwards |
| 10 | `participant-access.sh revoke`, "Collect again" | Says "no permission"; values from before stay |

## Report and evaluation refinement (decision 105, 2026-12-21)

The owner's brief of 2026-12-21: finish the agreed improvements of the report and the evaluation, with the real evidence of
run `20261220-080620-d25358`. Approved by the owner on 2026-12-21; **committed and pushed on 2026-12-21 (corrected on 2026-12-23 from Git's records); deployed before 2026-12-23: the inventory of that day found `a129ae3bd4cd` running.** The contract, the plugin, the workloads and the
participant applications are unchanged; no Google Cloud resource was read or changed, and no benchmark was run.

### Built

- **Evaluation (corrected twice by the owner before the commit):** workload delivery is apart from business correctness.
  For a sustained load, `performance.load-delivered` is `PASS` when everything was sent; a shortfall that the iterations k6
  dropped account for is `REPORTED` (target, sent, delivered share rounded down so it is never 100% while anything is
  missing, the shortfall against the proposed 1% as a reference, the short blocks of 10 seconds) and keeps the verdict,
  while the report says "Workload target not reached". Only a shortfall the drops do not explain, or no summary of k6, is
  `INVALID` ("Needs review"). The race keeps its rule. The tolerance decides nothing. Approved: "Workload target not
  reached" stands beside a passed result, with a note per execution, in the key findings and in each execution's heading. Benchmark definition version 4. Stored
  results are unchanged and keep their verdict.
- **Sustained executions:** requirement (1,500/s for 180 s), Kronos's recommendation (two independent executions) and what
  the preset runs (one unless changed; configurable) are told apart in `docs/workloads.md`, the run form and the guide. No
  workload change.
- **Words:** `INVALID` is shown as "Needs review" in the report, the status, the summaries and both guides.
- **Report:** overview with the application ID and key findings per execution, section navigation, one "Needs attention" box
  per execution, successful answers next to stored records, the architectural review of first come, first served, delivery
  over time (whole load, lowest block, lowest second), the opening apart from the rest, target and actual throughput on one
  chart, answer times on a logarithmic axis.
- **Google Cloud:** configured capacity per resource, load average over the full minutes and the highest sampled minute with
  their exact times, answers by status class before, during and after the load, all charts on one time axis with clock times
  in the tooltips, the load generator open, details collapsed. Cloud NAT: a real zero, a missing value with its reason, and
  a load without a full minute are told apart (the old text is corrected).
- **Print:** two charts per row, long tables continue across pages with their heading, scroll areas are not cut, large cards
  may break between rows instead of leaving half-empty pages.

### Verified (2026-12-21, after the last code change)

| Check | Result |
|---|---|
| Worker tests | 375, 0 failures, after the owner's second correction: the delivery test (0 missing PASS; 1, 18 and 19 dropped `REPORTED` within or above the reference; 19 missing with 5 dropped and 1 missing without a k6 summary "Needs review"), 269,999 of 270,000 shown as 99.999% and 0.001%, correctness apart from delivery, and the golden texts. In those only the delivery lines changed, plus two verdicts: "k6 did not send enough" (all known drops) went from `INVALID` to `PASS`, and the new damage "operations are missing that k6 did not drop" is `INVALID` |
| `:core:test`, `:portal:backend:test` | 226 and 146, 0 failures |
| Frontend `npm test` | 501 in 68 files, 0 failures; new tests for the chart times, the minute windows, the answers by phase, the delivery blocks and "Needs review". After the second correction the reports, guides and run form were run again: 80 of 80 in 9 files, with the new rounding helper `delivery-share`. After the approval, the shortfall beside the result: the report page and execution report specs, 30 of 30 |
| `prettier --check`, production `ng build` | Pass, no warning |
| Browser (headless Chrome, the built portal jar on a copy of the data outside the repository) | The real report; a synthetic short block (PASS with "Needs attention"); a historical version 1 `INVALID` (shown as "Needs review", outcome kept); a run of two executions (comparison table, `INCOMPLETE` kept); a race, a double booking and missing evidence. No console error |
| PDF of the real report (A4) | 21 pages, no clipped table or chart; the two historical reports 9 pages each |

**Real Google Cloud monitoring, verified with its evidence:** run `20261220-080620-d25358` (official sustained load, 270,000 of
270,000 sent, 0 dropped, 1,500 of 4,000 virtual users) collected Cloud Run `parking-reservation`, Cloud SQL `parking-db` and the
Kronos VM; Cloud NAT reported real zeros. This covers step 8 of the [live verification of C and D](#live-verification-of-c-and-d);
the other open steps were not checked here. The evidence is kept outside Git in `local-data/real-evidence-20261220/`.

### Not tested, and open

- Not seen through the real IAP; a shared report was checked only through the existing unit tests.
- The old PDF of 2026-12-20 is from an earlier run (268,656 of 270,000 sent). It stays `INVALID` under version 3. Under
  version 4 it would be `REPORTED` if k6's dropped iterations account for the 1,344, otherwise "Needs review"; not checked.
- Damages in which our own record of an operation is lost show the delivery check as "Needs review" (no drop explains the
  gap); their verdict stays `INCOMPLETE` or `FAIL` from the other checks.
- k6 counts dropped iterations over the whole test, warm-up included, so the comparison is an upper bound; lost records are
  caught by `reconciliation.records` on their own.
- The browser and PDF checks were not repeated after the owner's corrections, which changed one rule, the rounding of the
  delivery share and texts.
- Windows `gcloud` SSH exit 139 is a separate maintenance task.

## Checkpoint E2: application roles (decision 106, 2026-12-23)

Phase 7 Checkpoint E, plan revision 4, approved by the owner on 2026-12-22 (revision 3 as the direction, D13 to D19). The
owner dropped E1 during the work: decision 105 and benchmark definition 4 stay as they are (one sustained execution by
default, more optional; 70/20/10 by default, configurable under the existing rules). Decisions are renumbered: 106 roles
(E2), 107 participant access (E3), 108 required monitoring and the official record (E4). **E2 is committed locally, not
pushed, not deployed.** No Google Cloud resource was read or changed.

### Built (E2)

- **Roles** Owner, Runner, Viewer per application; sharing with one person, several at once, or all registered
  participants; revoking under "all participants" excludes the person (D13). `RunAccess` decides every run and report
  endpoint from today's role on the run's application; who started an unfinished run keeps its status, stop and cleanup.
- **Storage and migration:** `owners/applications/<id>.json` holds `grants`, `everyone` and `excluded`; `sharedWith` is
  read once as runner grants and rewritten. `owners/schema.json` (version 2); the portal refuses newer data.
- **Audit:** `audit/portal-YYYY-MM.jsonl` for every grant, role change, revocation and change of "all participants".
- **API:** `GET` and `POST /api/applications/{id}/access`, `PUT` and `DELETE .../access/{email}`, `PUT` and `DELETE
  .../access-all`. Summaries carry the person's `role` and the sharing; run summaries say whether the person may stop the run.
- **Portal:** the share dialog (roles explained, several people at once, role change, all participants, exclusions), the
  runner and viewer notices on My App and Run Benchmark (a viewer opens, does not start), the report access texts, and the
  guide's note on resource names.

### Verified (E2, 2026-12-23, after the last code change)

| Check | Result |
|---|---|
| `./gradlew build` | Exit 0. Tests: core 226 (1 skipped: POSIX file permissions on Windows, as before), worker 375, portal backend 387, mock 36; 0 failures |
| Authorization matrix (`SharedPortalTest`) | Every endpoint of the portal × admin, owner, runner, viewer, runner and viewer through "all participants", excluded person, revoked starter with an unfinished and a finished run, person without a role. A reflection test fails on an endpoint the matrix does not cover; a 5xx never counts as allowed |
| `DataSchemaTest` | Older data migrated (`sharedWith` → runner grants) and marked 2; newer or unreadable schema refused |
| Frontend | `npm test` 511 in 69 files, 0 failures; production build; `prettier --check` pass. New test: each person's role selector has its own accessible name; it fails with the earlier binding |
| `node --test` | k6 scripts 11 of 11; plugin guard 65 passed, 3 skipped (as before) |
| Browser (headless Chromium, the built portal in IAP mode on scratch data outside the repository, a local test key and signed tokens for test users) | Anna gave Ben and Carl a role in one request, changed Carl to Viewer and shared with all participants as viewers; her list reads "Shared with 2 people and all participants". Ben sees the runner notice, Carl and Dave (only through all participants) the viewer notice; Dave's start got 403; after Anna removed Dave he is listed as excluded and sees no application. No console errors |
| Accessibility defect found in the browser and fixed | Material named every role selector "Role" by the shared visible label. Each now has "Role of <email>" (checked in the DOM and by role and name in Chromium); the heading spacing and the cut-off label of "Shared with all participants" were fixed as well |

### Not tested, and open (E2)

- Not deployed, so not seen through the real IAP.
- The rollback guard in the deployment scripts (`KRONOS_DATA_SCHEMA` and `kronosctl rollback`): done in E3.
- Participants from the IAP policy: done in E3.

## Checkpoint E3: participant access (decision 107, 2026-12-23)

The owner's instruction of 2026-12-23 added the safeguards for the move in E5: the monitor must prove read access to the
IAP policy and hold a current reading before the portal changes how it admits participants; existing participants keep
their access throughout; `KRONOS_PARTICIPANTS` is removed last; rollback stays safe. **E3 is committed locally, not pushed,
not deployed.** No Google Cloud resource was read or changed. E0b (IAM trial) and E5 (deployment) are not done.

### Built (E3)

- **Who enters:** IAP entry and a Kronos role. Administrators stay `KRONOS_ADMINS` in the deployment configuration (D17).
  Participants are the `user:` members of the unconditional `roles/iap.httpsResourceAccessor` binding of the portal's
  backend service, minus administrators and accounts outside `KRONOS_PARTICIPANT_DOMAINS` (D19).
- **The monitor applies changes** (D18) on a thread of its own with its own heartbeat (`data/access/state/heartbeat.json`):
  requests in `data/access/requests/` (portal → monitor), results, snapshot and audit in `data/access/state/` (monitor →
  portal). It revalidates the administrator, refuses requests older than 10 minutes, refuses administrators and other
  domains per address, edits only `user:` members of the unconditional entry binding, writes with the etag (5 tries on
  409), applies addresses one by one when Google refuses the whole change, rereads the policy every 60 s, and records any
  change it did not make as `CHANGED_OUTSIDE_KRONOS`. `KRONOS_ACCESS_CHANGES=disabled` (the default) only lists. Its health
  check stays on the monitoring heartbeat.
- **Snapshot ages (D16):** up to 5 minutes everything; 5 to 15 minutes no access changes and no approvals (503
  `ACCESS_STATE_STALE`); older or missing: participants refused, administrators enter.
- **The switch:** while `access.json` still lists `participants`, the portal admits exactly them, needs no reading of the
  policy, and both portal and monitor refuse changes (`PARTICIPANTS_IN_ACCESS_FILE`). `kronosctl participants-from-iam`
  (`access.sh switch`) removes the list only when the monitor's reading is at most 5 minutes old, has an etag, names
  exactly the same participants, and the deployed release has `KRONOS_ACCESS_VERSION=2`.
- **Admin UI:** Access page (administrators read-only; participants listed with status; add up to 100 at once; remove
  several; per-address outcomes; IAP's delay; outside-change banner; why changes are not possible; "before the switch"
  banner) and Audit page (period, who, action). The Admin tab appears only for administrators; `/api/admin/**` refuses
  everybody else.
- **Deployment scripts:** `kronosctl admins` (the renamed `access`, which now refuses participants), `access-state`,
  `participants-from-iam`; `kronosctl rollback` refuses a release older than the data's schema (`KRONOS_DATA_SCHEMA`,
  decision 106) and, across the switch, writes the monitor's last reading (at most 15 minutes old) back into `access.json`;
  it never writes IAM. `kronosctl check` now covers every container: no Docker socket, no Google stand-in, no metadata token
  except for the monitor. `deploy.sh` writes the new runtime settings; `access.sh apply` never revokes; `common.sh` ignores
  `KRONOS_PARTICIPANTS` with a warning. Compose gives the monitor its access folders and a read-only `access.json`.
- **Migration M1 to M9** in [the Google Cloud README](../infra/gcp/README.md#migrating-to-participant-access-e5),
  with a rollback for each step. Remaining dependency: after M7, the monitor's read permission is required; without it
  participants are refused 15 minutes later (fail closed), so the deployment is rolled back first.

### Verified (E3, 2026-12-23, after the last code change)

| Check | Result |
|---|---|
| `./gradlew build` | Exit 0. Tests: core 226 (1 skipped, as before), worker 391, portal backend 426, mock 36; 0 failures |
| Policy editor (`IapPolicyTest`, `ParticipantAccessTest`) | Other bindings, conditions and `auditConfigs` kept byte-equal; administrators never removed; repeated changes change nothing; 409 retried, five 409s fail; one bad address isolated; actor revalidated; age limit; domains; refusal while `access.json` lists participants; outside changes detected also between two readings of one change. Disabling that last detection fails exactly one test |
| Portal (`IdentityFilterTest`, `SharedPortalTest`) | Snapshot ages at exactly 5 and 15 minutes; administrators enter without a reading; before the switch exactly the listed participants enter and the monitor's reading is ignored; `/api/admin/**` refused to participants; audit details |
| `kronosctl` (`infra/gcp/verify/kronosctl-access.test.sh`, on a copy in a temporary folder) | 16 of 16: `admins` refuses participants and keeps other fields; the switch refused without a reading, with an old one, when somebody would lose or gain access, and on an older release; rollback refused before application roles; rollback across the switch writes the participants back (without administrators) or refuses without a usable reading. Disabling the rollback guard fails 3 checks |
| Frontend | `npm ci`, production build, `npm test` 531 in 72 files with 0 failures, `prettier --check` pass |
| `node --test` | k6 scripts 11 of 11; plugin guard 65 passed, 3 skipped (as before) |
| Simulated IAM, end to end (a fake IAP policy server through `KRONOS_GOOGLE_STAND_IN`, the real monitor, the built portal in IAP mode with a local test key and signed tokens, headless Chromium; scratch data outside the repository) | 28 of 28: before the switch the listed participant enters and others get 403; the switch; a group shown as outside Kronos; two people added at once, the second enters after the change; the policy keeps the group, the administrator and `auditConfigs`; a removed participant is refused at once; a concurrent console edit gives 409 and a retry and is kept, shown as "Changed outside Kronos"; an unknown account refused with Google's reason while another is added; other domain and administrator refused; a participant gets 403 on every admin endpoint and sees no Admin tab; the audit shows monitor and portal lines; no console errors |
| Defects found and fixed | `/admin` answered 404 on reload (SPA forward missing); an outside edit between the monitor's two readings of one change was absorbed silently; audit details listed empty parts |

### Not tested, and open (E3)

- Not deployed: the real IAP policy, IAP's delay and Google's error texts are untested. `shellcheck` is not available here.
- D7 (the monitor's IAM binding) was decided by trial E0b on 2026-12-23: variant A; `kronosctl rollback` was not tried on Google Cloud.

## Checkpoint E4: required monitoring and the official record (decision 108, 2026-12-23)

The owner's instructions of 2026-12-23: mandatory infrastructure monitoring for official benchmarks on a Kronos with
monitoring, business verdict and evidence completeness apart, historical results unchanged, local workflows unchanged; and,
on the two judgement calls of the first draft: a disabled API is unavailable discovery, not verified absence, the owner
confirms explicitly, and a configured resource or known dependency that needs the API fails readiness; per-execution
snapshots for several executions. Decision 105 and benchmark definition "4" are unchanged (one sustained execution by
default, the mix configurable under the existing rules). **E4 is committed locally, not pushed, not deployed.** No Google
Cloud resource was read or changed. E0b and E5 are not done.

### Built (E4)

- **Where the application runs** (`owners/hosting/<id>.json`): Google Cloud (Cloud Run with Cloud SQL and Memorystore for
  Redis, limits 5, 3 and 2), Google Cloud on something else (official runs refused), or outside Google Cloud (an
  administrator confirms it, audited; evidence not required). Marks *not part of the application*; the owner's
  confirmation counts only for the settings and marks it saw, and names the kinds the application does not use.
- **Ready for official runs** (`officialProblems`, the same list in the dialog and at the start): Cloud Run named; project
  approved; access check of the current settings at most 60 minutes old, all readable; every listed resource named or
  marked; linked Cloud SQL instances named and in the same project; listing failures block; a kind whose API is disabled
  needs the owner's "not used", and blocks when a named resource or a linked Cloud SQL instance needs it; confirmation;
  monitor alive. The grant commands cover every kind; no API is needed in the participant's project for an unused kind.
- **Preflight** in `RunService.start`, checked last: not ready gives 409 `MONITORING_NOT_READY` and no run, request or
  ownership exists. The decision `evidence {required, basis}` is recorded in the ownership file at the start.
- **Readiness gate** (worker): waits up to 3 minutes for the monitor's ready answer (at most 2 minutes old, current token)
  before Seed, else `NOT_STARTED` and nothing is sent. **Between executions** it waits up to 3 minutes for a ready answer
  taken after the previous load, then goes on without it; it never stops a run.
- **Per-execution snapshots:** the monitor keeps every configuration it reads for readiness while the run runs, a change as a
  new snapshot and an unchanged one as a moment (`readAgainAt`); the official record needs a reading before, between and
  after the loads. The report lists the repeated readings and every change between consecutive ones.
- **Evidence and record:** `OfficialRecords` computes `OfficialEvidence` (`COMPLETE`, `PENDING`, `INCOMPLETE`,
  `NOT_REQUIRED`, `NOT_ASSESSED`) and `OfficialRecord` (`COMPLETE`, `EVIDENCE_PENDING`, `EVIDENCE_INCOMPLETE`,
  `NOT_EXECUTED`, `NOT_OFFICIAL`, `NOT_ASSESSED`) from the files; retries every 6 hours for 7 days after the load. Shown
  below the verdict in the report header; never written into `result.json`, never changes a verdict.
- **Redis** collector (configuration and measurements), discovery of every kind, the Kronos VM in every readiness answer.
- **Portal:** the monitoring dialog in steps (place, resources, approval, access, check with "also in the project",
  confirmation with the "not used" ticks), the official record in the report header, the guide's Infrastructure text.
- **Infrastructure scripts (not run):** `foundation.sh` enables the Redis API in the Kronos project;
  `participant-access.sh` grants four viewer roles or one custom role with seven permissions.

### Verified (E4, 2026-12-23, after the last code change)

| Check | Result |
|---|---|
| `./gradlew build` | Exit 0. Tests: core 228 (1 skipped, as before), worker 407, portal backend 474, mock 36; 0 failures |
| Rules that can fail (`OfficialRecordsTest`, `MonitoringService` and `SharedPortalTest`, `ReadinessGateTest`, `MonitorTest`) | Every record and evidence status; a run stopped by the gate, cancelled or failed before Seed is `NOT_EXECUTED`, never complete, also when evidence is not required; a valid FAIL with complete evidence is complete; a missing reading before, between or after the loads is named; the preflight refuses and creates nothing; a named or linked kind with a disabled API fails readiness, an unused one needs the owner's tick, only Cloud SQL and Redis can be ticked; the gate refuses a stale, foreign or missing answer; the wait between executions returns after its limit or on cancellation and never throws |
| Cross-phase (`SharedPortalTest`) | A runner and a viewer see the official record of an official run from before the sharing (`COMPLETE`) and of a later one (`EVIDENCE_PENDING`), with the verdicts PASS and FAIL unchanged; the viewer's start gets 403, the runner's 202. The reflection matrix covers the new endpoints for every role |
| Frontend | `npm ci`, production build, `npm test` 542 in 73 files with 0 failures, `prettier --check` pass |
| `node --test` | k6 scripts 11 of 11; plugin guard 65 passed, 3 skipped (as before) |
| `scenarios.mjs` (the real images, rebuilt after the last code change) | 25 of 25 as expected |
| Simulation, end to end (a fake Google through `KRONOS_GOOGLE_STAND_IN`, the real monitor, the built portal, the worker image in `watch` mode, the mock image, headless Chromium; scratch data outside the repository) | 27 of 28. An official start before the setup gets 409 and creates nothing; the access check reports the linked Cloud SQL instance and the other service; with the Redis API disabled the dialog explains that this is not "none found", Confirm waits for the "not used" tick, then "Official benchmarks can start". **An official Full benchmark against the mock ran to the end for the first time:** race and sustained-1, PASS (provisional), "Workload target not reached" with 266,305 of 270,000 operations sent (98.63 %, 3,895 dropped iterations on this laptop, reported as Kronos's shortfall); the worker waited 40 s after the race until the monitor had read every configuration, then started the sustained load; every resource has a reading between the loads; the record is `EVIDENCE_PENDING`, shown under the verdict. With the monitor stopped, an official race passes the preflight and the gate ends it after 181 s as `NOT_STARTED` (`MONITORING_NOT_READY`, nothing sent, record `NOT_EXECUTED`); a trial runs without the monitor (`NOT_OFFICIAL`). The one failed check: the browser logs a 404 when the report page of a run without `result.json` asks for it; the page shows "A result of this run does not exist" and links to the run's state, which names the reason. This is older than E4 and was not changed; the [closure review](#checkpoint-e-closure-review-2026-12-23) classifies it as expected |
| Privacy and security review of the full diff | No credentials, keys or tokens; only test addresses (`example.com`, a test service account); the Redis snapshot keeps sizes only (tier, memory, version, replicas, eviction policy, connection limit), no host or auth; the reasons of the gate and of a run's status name kinds, never resources; the monitor reads only, and only the monitor has a Google token |
| Defects found and fixed in this verification | None in the product. The simulation script's selectors and its console encoding were corrected |

### Not tested, and open (E4)

- Not deployed: the real Cloud Run, Cloud SQL and Redis APIs, Google's texts for a disabled API, and Redis measurements are
  untested. Redis has no processor measurement.
- A change undone within one load, or within a minute of the monitor's readings, is not seen. An API disabled in the Kronos
  project looks like one disabled in the participant's project: E5 enables `run`, `sqladmin`, `redis` and `monitoring`
  in the Kronos project (`foundation.sh`).
- Command-line runs are `NOT_ASSESSED`. Cloud SQL reached by address, or in another project, cannot be detected. The
  administrators' review queue is not built ([deferred](#deferred-the-administrators-review-queue)). The wait between
  executions can add up to 3 minutes to an official run.
- E5 needs portal, runner and monitor deployed together; owners then set where the application runs and confirm, and
  participants add `roles/redis.viewer` (or the custom role's new permissions).

## Checkpoint E on Google Cloud (2026-12-23)

The owner approved the deployment from the local commits (no push), E0b, variant A of D7 if the trial confirms it, and M5 to
M9. Excluded: any wider permission and changes in the parking project. Extra backups and a restore drill were skipped by the
owner. Evidence is outside Git in `local-data/release/20261223/`.

| Step | Result |
|---|---|
| Before | Release `a129ae3bd4cd` (decision 105) was running: it had been deployed without a record |
| M1, M2, Redis API | Both policies saved; participant domain set, changes `disabled`; `redis.googleapis.com` enabled |
| M3 | New `kronosctl` on the VM |
| M4 | Release `1fcffe24d4ed`. Snapshot `pre-deploy-1fcffe24d4ed-20261223-063939` was `READY` at 06:40:20 UTC, the data migration ran at 06:41:24. `smoke.sh`: 38 of 38; only the monitor gets a token |
| Data | The 7 runs and the application are unchanged (same checksums). Data version 2; the one sharing file became a grant with the role Runner |
| Access after M4 | Unchanged: one administrator, two participants, still from `access.json`. The monitor had no permission before M5, so each reading got 403; it stayed healthy, without a restart, for the 18 minutes observed (187 failed readings) |
| E0b, first part | `gcloud iap web` proved nothing (see the README), so all steps run through the monitor's REST calls. Without a test member: A1, E1, F2, F5, F6, F7 as expected |
| **E0b, complete** (07:14 UTC) | With a second temporary service account without keys as the test member, no employee: A1, A2, A3 allowed and nobody else changed; F1 to F8 denied, 403 `PERMISSION_DENIED` (F6 by reading the project policy and asking which project permissions the account has: none; no project write was tried); E1 refused, 400 `INVALID_ARGUMENT` "User … does not exist." F8 against E1 shows that Google checks the condition before the member, so an entry grant for a `user:` member passes it. A2 and A3 still allowed at the end. **Variant A confirmed** |
| Cleanup of E0b | Both trial accounts and all their bindings removed; both policies have the same bindings as before |
| M5 (07:35 UTC) | `smoke.sh` 38 of 38 right before it; then the role bound to the VM's service account on the project, with the condition |
| M6 | First reading about 95 s later: exactly the two participants of `access.json`, no other role, nobody outside |
| M7 | `access.sh switch`: *the switch keeps everybody's access* |
| M8 | Changes `enabled`, deployed with the snapshot `pre-deploy-1fcffe24d4ed-20261223-073921`; only the monitor's container was replaced. `smoke.sh` 38 of 38 |
| M9 | `KRONOS_PARTICIPANTS` removed from `config/kronos.env` |
| Data and access | Runs, applications and owners have the same checksums before M5 and after M8. One administrator and two participants, as before. After M4 the administrator signed in through IAP and revoked one person's role on the parking application (06:47 UTC, audited) |

**Live checks through the real IAP**, with a temporary service account without keys (short-lived signed tokens), deleted
afterwards:

| Check | Result |
|---|---|
| Without the entry role | 403 from IAP on every page and API; a token for another address and a self-made IAP header: 401 from IAP |
| Entry role given outside Kronos | The monitor saw it within a minute, listed the account as outside Kronos and wrote `CHANGED_OUTSIDE_KRONOS`; IAP lets it pass, Kronos refuses it everywhere, also `/api/admin/…`: 403 `NOT_REGISTERED` |
| Entry role removed | IAP itself refused the account after 92 s (Kronos had refused it all along, because it was never a participant) |

**Not tested on Google Cloud:** adding and removing a participant in the Admin UI, so the monitor has not changed the live
policy yet (needs an administrator in the browser, and for a success an organization account that is not a participant);
runner and viewer; sharing with a signed-in participant; official evidence, Redis measurements, an official run; a
restore. Runs against the parking application need changes in its project (its database is stopped, its ingress is
internal, the Kronos account lacks `roles/redis.viewer`).

**Side effect of enabling the Redis API:** Google added four bindings for its own service agents to the project policy
within seconds (audit log: `service-agent-manager@system.gserviceaccount.com`): the agents of Redis, Kubernetes Engine and
Filestore, and `roles/editor` for the Google APIs service agent. No person and no Kronos account got a role by it.

## Checkpoint E closure review (2026-12-23)

The owner accepted the local implementation of E2 to E4 on 2026-12-23 and asked for this review: "Do not introduce
additional features or unrelated refactoring. Preserve decision 105 and benchmark definition v4 … Do not execute E0b or
E5. Do not push, deploy or modify GCP resources." No product code changed. Checked on the committed state (`1fcffe2`),
with the built portal and the real monitor against a fake IAP policy server, in IAP mode with test keys and test addresses,
on scratch data outside the repository.

| Check | Result |
|---|---|
| Administrator approvals stay reachable (headless Chromium, signed in as an administrator of a shared Kronos) | All three work in the browser. **Target:** the row on My App waits, *Approve target* approves it (audited `TARGET_APPROVED`), the row menu offers the revocation. **Project for monitoring:** the row shows *Review monitoring*, the dialog approves it and offers *Withdraw the approval*. **Outside Google Cloud:** after the owner chooses it, the dialog shows *Waits for an administrator*; the confirmation and its withdrawal work and are audited (`OUTSIDE_GOOGLE_CLOUD_APPROVED`, `…_WITHDRAWN`). Locally (`LOCAL` mode) these buttons are hidden by design since Checkpoint B (`984401d`); the approvals are only needed in a shared Kronos |
| Approvals with an old list of participants | After the switch to the IAP policy (M7), target and project approvals get 503 `ACCESS_STATE_STALE` while the monitor's list is older than 5 minutes (D16), and both dialogs show the reason. Before the switch, while `access.json` lists the participants, they are not blocked. The outside confirmation does not depend on the list |
| The browser's 404 | Classified, not hidden: the report page of a run without `result.json` asks `GET /api/runs/<id>/result`, gets 404 and says "A result of this run does not exist". Expected is exactly that method, path, status and run; any other failed request or console error still fails the check. On the run stopped by the readiness gate: only the expected 404; on the official Full run and the trial: no error at all; for an unknown run the failed requests are reported as unexpected. The product is unchanged |
| Result of the browser check | 17 of 17 |
| Only approved changes in the local commits | `9aaa0df` (43 files), `8ef3375` (62), `1fcffe2` (71): portal, worker, core, contract schema, `infra/gcp` and documents of E2 to E4. No dependency, lock file, image or local setting changed; no message mentions Claude. `ParkingBenchmark`, `Preset`, `RunCommand`, the planner and the k6 scripts are unchanged since `a129ae3`: definition "4", one sustained execution by default, the mix configurable under the existing rules (decision 105) |
| Documents | `CLAUDE.md` (199 lines), decisions 105 to 108, architecture, workloads, cloud requirements and the Google Cloud README agree with the code. The IAM trial E0b is now in the [Google Cloud README](../infra/gcp/README.md#iam-trial-e0b), until now only in the plan |
| Working tree | Clean before this documentation commit; no test container or process of this review left running |

### Deferred: the administrators' review queue

Plan section 7 proposed one page listing everything that waits for an administrator. It is not built and stays deferred
(the owner's instruction of 2026-12-23: "Document the deferred administrator review queue"). What an administrator has
instead, on My App, which lists every application in a shared Kronos:

- **Target waiting:** a badge and *Approve target* in the application's row.
- **Project waiting for monitoring:** a badge and *Review monitoring* in the row.
- **Outside Google Cloud waiting:** **no badge in the row.** The administrator sees it only in the application's
  *Infrastructure monitoring* dialog. The owner learns it from the dialog and from the refused official start ("An
  administrator has to confirm …"), and has to tell an administrator.

Until the queue exists, an administrator who is asked to confirm opens that dialog from the row menu. Not a blocker for E5:
the known participant application runs on Cloud Run. Building the queue needs the owner's approval.
Project approvals keep who and when in `owners/projects.json` but are not written to the audit log (as since Checkpoint C).

## Execution and cleanup (decision 100, 2026-12-19)

Approved by the owner in two briefs on 2026-12-19, quoted in [decision 100](decisions.md). A benchmark is now Seed, Load,
Audit, Verify, Report, and a final cleanup only when a person asks. The verdict no longer contains `cleanup.confirmed`;
the last execution keeps its batch (`cleanup.retained`); a new run of the same application ID or at the same Base URL
needs consent (`cleanUpFirst`) and starts only after those batches are confirmed clean; the login check is not run.
Portal: application ID in bold with the Base URL on every run, report, history row and cleanup question; a banner of the
active run on My App; test data states KEPT, CLEANING, FAILED, LEFTOVER and CLEAN apart from the verdict, with cleanup
buttons on My App, Reports, the report, the run page and the trial; elapsed time, time in stage, planned load time with
time left, execution n of m, the worker's last sign of life and "Worker not responding". The plugin is not rebuilt:
`run-files.schema.json` is not part of it, and the participant schemas are unchanged.

**Verified on Windows 11 with Docker Desktop, rebuilt images:**

| Check | Result |
|---|---|
| `./gradlew build` | Passes: core 199 (1 skipped), worker 313, portal backend 91, mock 36, contract 36 tests |
| `portal/frontend`: `npm test`, `npm run format:check`, `npm run build` | 396 of 396 tests in 57 files, formatted, built |
| Trial of `demo` through the portal (`20261219-035946-df2c9a`) | PASS, test data KEPT, no `conformance`, no `cleanup.confirmed` check, no problems; during the load the progress had liveness RUNNING, planned load 18 s and its end time |
| Start of `kit-sync` and `demo` at the same address, without and with a wrong `cleanUpFirst` | 409 `PENDING_CLEANUP` naming the batch; `in-the-way` lists it; nothing removed |
| Independent application `mock-custom` at another address while `demo` kept data | Ran and finished (`20261219-040014-113c89`) |
| Portal and runner restarted, then 35 s of automatic recovery | Both kept batches still KEPT |
| Clean up and start `kit-sync` with consent | The `demo` batch was cleaned first, its `result.json` got a confirmed cleanup and kept PASS; then `kit-sync` ran (`20261219-040124-489df6`) |
| Three cleanup clicks in a row, then a fourth after it finished | 202, 202, 202, one cleanup in the runner's log, CLEAN; then 409 `NOTHING_TO_CLEAN` |
| Cleanup with the mock stopped | FAILED with "The host mock cannot be found" and its time; a start that agreed to remove it was NOT_STARTED; 35 s after the mock was back still FAILED (no automatic retry of kept data); "Try again" made it CLEAN, verdict unchanged |
| Custom run with 2 executions of 10 s (`20261219-040315-d116f5`) | The first execution cleaned up and confirmed, the second kept; PASS |
| Chrome (Playwright, headless) against the rebuilt portal | Run page: warning and panel for the kept data in the way; the dialog names application ID, Base URL, run ID and batch ID; Cancel started and removed nothing; "Clean up and start new benchmark" did both; progress card, the banner on My App in a second tab, reload, finished state; cleanup from the report and from My App with their dialogs; no console errors |
| `node worker/src/test/scenarios/scenarios.mjs` with 10 short scenarios (`synchronous`, `async`, `hybrid`, `async-race`, `busy-audit`, `no-audit`, `lost-operation`, `wrong-type`, `no-login-check`, `no-login`) | 10 of 10 as expected: no login check, last execution kept, `recover` removes it without changing the verdict, no batch left open |
| Pre-push review: a cleanup that fails while its target is reachable. Isolated worker in `watch` mode and mock (own network, tmpfs, random key, Tomcat access log). Run A (`review-a`) kept its batch with a cleanup path the mock does not serve; run B (`review-b`) at the same address with consent for that batch | The mock's only request was `POST /api/cleanup-moved` (401): no Seed, Audit or business request. Run B NOT_STARTED with the reason, no execution, no result, no batch of its own; batch A still kept with the failure on its marker; verdict of A unchanged; the key in no log and no data file |
| Pre-push review: older results through the rebuilt portal | All 228 runs and 224 results served, 57 with `conformance` and 203 with the check `cleanup.confirmed`; two older reports in Chrome with their verdicts and no console errors |

**Not tested:** the scenarios with 180 s loads and the official `sustained` and `full` presets (by the owner's
instruction); Linux and macOS; a real browser closed and opened again (a reload and a second tab were tested; the
state is read from files). `BenchmarkRunner` and `Maintenance` need Linux locks, so they are covered by the real images
and the scenarios, not by unit tests.

**Consequences to know:** the login check no longer protects anything in a benchmark; the mock's login faults are not
found any more (`no-login-check` now passes, as expected). The published plugin 0.3.0 contains the integration guide of
before this change (login check after each load, "tries again by itself"); it is updated only with the next plugin
release. Its skill still points to the guide's section "Requests without a valid login", which keeps that name.

## Integration Kit

The ZIP of decision 88, which the plugin replaced in P2; its texts became the plugin's skill texts. Tested on 2026-12-18 with
the kits of commits `3f00330` and `60078e1`:

- **How:** a separate Claude Code session (2.1.351, Opus 5.5) started outside this repository, with the unpacked ZIP and read
  access to the owner's parking project (`develop`, `ef839c2`). Tools: read, search, and writing only into its output folder.
  Reading this repository was denied. Its transcript shows reads only of the kit and the parking project, and no refused call.
- **Run 1** (kit `3313135`): the business APIs were described correctly. Seed, Audit and Cleanup do not exist in the project,
  and the session left out the required `managementAuth` instead of choosing a value, but the kit had not said so. The kit
  now says it (`3f00330`). **Run 2**, from the beginning: the same mapping, and the missing field is named as expected.
- **Checks of the run 2 file:** JSON Schema: only `managementAuth` missing. `worker validate`: the same, one error. Portal:
  saved as unfinished with that one issue; a trial is refused before any request. Live, against the project's own image
  in an isolated stack (own network, database in memory, test-only settings, all removed afterwards): 13 of 13 answers
  classified as configured by the k6 code of Kronos (success, four refusal reasons, repeated deposit, board with 80 spaces,
  reservation ID).
- **Mock tests, accepted parking test first** (owner, 2026-12-18): four fresh sessions with kit `3f00330`, each with only the
  mock's `src/main` copied outside this repository, and a kit copy without the seven example configurations written for the
  mocks (for the custom case also without its Seed answers). For each case: JSON Schema valid, `worker validate` valid,
  imported without issues, key entered, integration trial **PASS** with no technical error, every reservation matched by ID,
  cleanup confirmed, login check PASS. Synchronous `kit-sync`, asynchronous `kit-async`, hybrid `kit-hybrid`, custom Seed,
  paths, header and `/v2` APIs `kit-custom`.
- **Correction:** the asynchronous session called HTTP 500 a capacity error, which would hide failures; nothing in the kit
  said what overload is. Kit `60078e1` says it. The asynchronous case was repeated from the beginning (`kit-async-2`):
  no rule for 500, trial PASS.
- **Not tested:** an integration trial of the parking project, which has no Seed, Audit or Cleanup. A schema validator
  inside the sessions, which had no shell. The other three mock cases with kit `60078e1`; its change affects only overload
  rules, which they did not write.
- **Bias:** the mock's package is called `kronos`, and the guide's own examples (sections 4 and 7) show the mock's Seed format
  and reservation answers. The parking project, with its own conventions, is the more independent test.
- **Kept:** the image `kit-test-parking:ef839c2`, and the applications `kit-sync`, `kit-async`, `kit-async-2`, `kit-hybrid` and
  `kit-custom` with their trials in the portal. The test files are in `local-data/integration-kit-test/`, which Git ignores.

## Open acceptance criteria

- **Nobody who does not know Kronos has connected an application yet** (open since Phase 4.1). All walkthroughs were done by
  scripts. They show that the pages work, not that a person understands them. This needs the owner or a teammate.
- The limits listed in [decisions](decisions.md) wait for the mentor, so every result is `provisional`.

## Running system on the owner's computer

Compose project `kronos`: `portal` (http://localhost:8090), `runner`, `mock` and `mock-custom`, rebuilt after the corrections, and `mock-async` and
`mock-hybrid` (profile `async`) for the demos.
Older images are still there as `kronos-portal` and `kronos-worker` with the tags `before-4.5`, `before-operations` and `before-phase5`, the last one also as `kronos-mock`. The owner wants
to keep them and all earlier runs for now. No test application or container is waiting to be removed. The applications `p5-*` and their trials come from the plugin's acceptance (P5).
On 2026-12-18 the containers of the project `kronos` were found stopped, before the check of plugin 0.1.2; they were not
restarted. That check left the volumes `kronos-https_kronos-data` and `kronos-https_kronos-secrets` and the images with the
tag `v012`, kept until the owner decides. On 2026-12-19 `kronos-portal:local` and `kronos-worker:local` were rebuilt for Phase 7
Checkpoint A; only the portal was started for a check and stopped again. The image `debian:12-slim` was pulled for the
check of `kronosctl` and `koalaman/shellcheck:v0.10.0` for the scripts.

## Not tested

- The applications that finish work later are our own references. No asynchronous application of a team has been tested.
- macOS, ARM64, real participant applications, an application on another computer. Google Cloud: see
  [Phase 7](#phase-7-checkpoint-a-2026-12-19).
- The official `sustained` preset at its full target, so also not the recommended 1,500 to 4,000 virtual users. An official
  `full` run reached the end once, against the mock on this laptop (E4, 2026-12-23), with 98.63 % of the sustained load sent.
  Full qualification is Phase 6.
- Browsers other than Chrome, screen readers, tablets and phones, and the printer dialog itself (pages were made with Chrome's PDF function).
- The browser checks are not part of the repository yet. Playwright tests are planned before Phase 7.
- Boards with several pages are not supported. Kronos stops before the load with a clear message.

## Known limitations

- A pasted business request decides a connected Seed field by its own name (`user.data.car_id`). The name cannot be chosen
  in the pages; the JSON editor can change it.
- The limits of the runner come from one laptop. They do not say what another computer can deliver.
- Without a login, Kronos cannot tell whether a business API should have one.
- The portal container holds the mock's key in a variable while the demo is switched on, like the mock itself.
  `docker inspect` shows it to anyone who controls Docker on this computer.
- Four stored hybrid runs from the first version with `metrics.completion` do not say in `result.json` how many refusals came at once. The trial
  page says so. Their reports are complete, and the raw records are in their evidence.
- The trial page assigns a failed check to a likely step by its group. It says "probably".
- A setup with a number that a browser would round cannot be duplicated in the portal. It can be exported and imported.
- Benchmarks do not test whether business APIs refuse requests without a valid login (decision 100).
- Kept test data stays in the participant's application until somebody cleans it up; an application that refuses Seed
  while other reservations exist cannot be benchmarked again before that.
- Gradle checksum verification is missing. Planned before Phase 7.
- A sample answer is kept only in its browser tab. In a new tab it has to be pasted again to see previews.
- A run that never started shows no application or workload in the history.
- The visual editor cannot be used while the JSON is broken or has a number that a browser would round. It says so.
- A run whose worker died shows RUNNING until a worker starts, the next run begins or `recover` completes it.
- The load generator is sampled once per second and once when k6 ends. The memory of k6 in its last part of a second is not
  known. A race shorter than 0.1 s after the last full second has no processor share.
- Google measures Cloud Run and Cloud SQL once per minute: shorter peaks, and the burst of a race, stay invisible there.
- First come, first served cannot be verified from outside.

## Deployment readiness checklist (E0b and E5)

Prepared on 2026-12-23 in the closure review of Checkpoint E; the owner approved it up to M9 the same day. E0b and M1 to
M9 are done, see [the result](#checkpoint-e-on-google-cloud-2026-12-23); the live checks are partly open. The commands and
the rollback of each step are in the [Google Cloud README](../infra/gcp/README.md).

**0. Before anything in Google Cloud**

- [ ] The owner's independent review of E2 to E4 (`/kronos-review`) and, with approval, the push. `deploy.sh` builds only
  the committed tree.
- [ ] A test account of the organization (not an administrator, not a participant) for M8's Admin UI checks. E0b used a
  temporary service account instead.
- [ ] The Landing Zone: its source has not arrived. Ask whether it will own the project's IAM policy, the IAP policy, the
  administrators (groups) or the project itself; see *Landing Zone* below. E5 can go ahead without it.

**1. E0b, the IAM trial, and the decision D7** ([procedure](../infra/gcp/README.md#iam-trial-e0b))

- [x] A1 to A3 allowed, F1 to F8 denied, E1's text recorded.
- [x] Cleanup: both policies equal their state before the trial; no `deleted:` member.
- [x] D7: variant A, approved by the owner if the trial confirms it (conditional, project level), not B (unconditional, on the portal's backend service).
  If any F step was allowed: B, read-only participant management, or waiting for the Landing Zone. Never `roles/iap.admin`.

**2. Google Cloud APIs and permissions**

| Where | What | Set by |
|---|---|---|
| Kronos project | APIs `run`, `sqladmin`, `redis` and `monitoring` enabled (the monitor's calls count there; `redis` is new with E4) | `foundation.sh` |
| Kronos project | The Kronos account keeps `roles/monitoring.viewer` for the VM's own measurements | `foundation.sh` (existing) |
| Kronos project | Custom role `kronosParticipantManager` = `iap.webServices.getIamPolicy`, `iap.webServices.setIamPolicy`, bound to the VM's service account as D7 decides; **only after** M4's isolation check | M5, by hand |
| Kronos project, for E0b only | The administrator may create roles and service accounts, set the project policy and impersonate the trial account | The owner's own rights |
| Participant project | Read only: `roles/run.viewer`, `roles/cloudsql.viewer`, `roles/redis.viewer`, `roles/monitoring.viewer`, or one custom role with the seven list, get and `timeSeries.list` permissions; for every kind, also an unused one. No API has to be enabled there for a kind the application does not use | The participant, `participant-access.sh` |

**3. E5, the deployment** ([migration M1 to M9 with the rollback of each step](../infra/gcp/README.md#migrating-to-participant-access-e5))

- [x] M1 save both policies; M2 `kronos.env` (keep `KRONOS_PARTICIPANTS`); M3 the new `kronosctl`.
- [x] M4 `deploy.sh up` with portal, runner and monitor together (an older worker or monitor fails closed), then
  `smoke.sh` with `kronosctl check`: only the monitor gets a token, no Docker socket, no Google stand-in.
- [x] M5 the D7 binding, only after M4's check. M6 the monitor reads exactly the participants of `access.json`.
- [x] M7 `access.sh switch`; M8 changes enabled; M9 remove `KRONOS_PARTICIPANTS`.
- [ ] M8's live checks in the Admin UI with the test account: add, enter after IAP's delay, remove, refused at once.
- [ ] Owners set where their application runs and confirm; participants who gave read access before add `roles/redis.viewer`.

**Rollback.** Each M step has its own in the README. Two limits to know before starting:

- The first E5 deployment writes data version 2 (application roles). `deploy.sh rollback` to the release before it is
  now refused (`kronosctl` rollback guard, decision 106), because an older portal would ignore Viewer, exclusion and
  revocation. The way back is a fix forward, or the `pre-deploy-…` snapshot of the data disk (`backup.sh restore`), which
  loses what was written since. Neither has been tried on Google Cloud.
- After M7, a missing or broken monitor permission locks participants out 15 minutes later (fail closed), and target and
  project approvals wait for a list of participants at most 5 minutes old. Roll the deployment back before removing the
  permission.

**4. Live checks still open from earlier checkpoints**

- [ ] The open checks of [Checkpoint B](#remaining-live-verification). With E5, checks 2 and 9 (`access.sh apply`, removal
  through `KRONOS_PARTICIPANTS`) are replaced by Admin → Access and M8's checks; the others stay as written.
- [ ] [C and D](#live-verification-of-c-and-d), steps 3 to 10. Step 8 is an official run, so with E4 it also needs where
  the application runs, the owner's confirmation and the monitor's readiness (decision 108).
- [ ] E2 to E4 on Google Cloud: a runner and a viewer through the real IAP; the preflight and the readiness gate; evidence
  `PENDING`, then `COMPLETE` about 7 minutes after the load; Google's own text for a disabled API; Redis measurements.

**5. The full sustained workload on Google Cloud** (not approved: C and D step 8 when the owner wants one, full
qualification in Phase 6, which needs a plan first)

- [ ] One official Full run against a participant application that can take it: the race, then 270,000 operations at
  1,500 per second for 180 s with at least 1,500 pre-allocated virtual users (one sustained execution by default, decision 105).
- [ ] Recorded: dropped iterations (this laptop sent 98.63 % of the sustained load; the proposed limit is 1 %), NAT
  drops, the load generator of the `n2-standard-8` VM, the wait between race and sustained load, and the official record
  reaching `COMPLETE`.
- [ ] Not a qualification of the recommended 1,500 to 4,000 virtual users; that stays Phase 6.

**Landing Zone** (source not received, 2026-12-23). Every name Kronos uses is in `config/kronos.env`, so a move changes that
file. What it could change: groups instead of single participants (the monitor's access adapter would need group membership);
an IAP policy owned by its infrastructure code (`KRONOS_ACCESS_CHANGES=disabled`, participants then managed there); an
organization domain rule (Kronos already refuses other domains); administrators as a group (only D17, `KRONOS_ADMINS`);
and D7 variant A needs its agreement to a conditional binding on the project, variant B does not. Application roles,
reports and the required monitoring do not depend on it.

### Blockers for deployment and live checks

- E0b and E5 were approved and are done; D7 is variant A. **The push** of E2 to E4 still needs the owner's approval.
- **A participant application for the live checks:** the one in `parking-project-demo-2026` accepts internal traffic only,
  so trials and the official run need it reachable first ([C and D](#live-verification-of-c-and-d)).

Not blockers: the review queue (above), the Landing Zone (adapts through `kronos.env`), and Phase 6.
