# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | Phase 5, finished and accepted by the owner on 2026-12-17 |
| **Approved and pushed** | Phases 0 to 5 with the corrections after it, on `master`. The owner approved the push on 2026-12-17 |
| **Not approved** | Phase 6 (full qualification): a plan comes first, and nothing is executed before the owner approves it. Phase 7 (shared deployment on Google Cloud) and full generalization. Do not start them |
| **Current task** | Claude Code plugin that replaces the kit ZIP (decision 89). Plan approved by the owner on 2026-12-18. P1 accepted; **P2 plugin foundation finished** and waits for the owner's review, see [below](#p2-results-2026-12-18). P3 to P7 are not approved |
| **Next task** | The owner reviews P2 and approves P3 (guard with plugin-wide hooks, [criteria below](#p3-as-revised-for-option-1)), or not |
| **Uncommitted work** | None |

Whether everything is pushed: `git fetch`, then `git log --oneline origin/master..HEAD` shows nothing. The commits of the
Integration Kit, P1 and P2 are local and wait for the owner's review.

## Claude Code plugin

Plan approved 2026-12-18 (decision 89). One plugin with the skill `integrate`, a `check` skill, a guard hook and a
validation hook; no MCP server or subagents. After P1 the owner chose option 1 for the blocker: plugin-wide hooks that
enforce only in a session in which the participant typed `/kronos:integrate` or `/kronos:check`. Phases, each approved on its own:

- **P1** mechanics check;
- **P2** a Gradle build that replaces the ZIP, with skill texts that classify capabilities as Standard, Compatible,
  Missing or Unsupported;
- **P3** guard, as plugin-wide hooks gated per session and project;
- **P4** validation through `POST /api/previews` with a `kronos-validation.json` that only the hook writes, bound to the
  file by SHA-256;
- **P5** Windows acceptance with the mock cases, the parking project, unsupported variants and rule violations,
  including an import through the portal UI;
- **P6** the private repository `kronos-claude-plugin`;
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

### P3 as revised for option 1

Not approved. Proposed implementation:

- `hooks/hooks.json` at plugin level. `UserPromptSubmit`: when the typed prompt starts with `/kronos:integrate` or
  `/kronos:check`, write the session's state atomically to
  `${CLAUDE_PLUGIN_DATA}/sessions/<SHA-256 of the project path>/<session ID>.json` (workflow, start time, plugin version,
  the settings as seen then).
- PreToolUse and PostToolUse, matcher `*`: without a state file for this session and project, exit at once with no
  output. With one, the rules of P1: tool allow-list, writes only to the two files in `output_dir`, reads only in the
  project and the plugin, secret files by name, Read refused on secret patterns, Grep restricted by `updatedInput`.
- The state folder lies outside the project and outside `output_dir`, so the guard refuses Claude's reads and writes
  there, and Bash is refused. Only the hooks create a state; a new session ID has none.
- Plugin-wide hooks use `onFailure: "continue"`, so that a missing Node.js never blocks normal development. The skills keep
  a frontmatter hook with `onFailure: "block"`, so a Kronos workflow without Node.js is blocked, not unguarded. Node older
  than 24: the guard blocks in a Kronos session and is silent otherwise.
- Unit tests with `node --test`, on Windows and in the pinned Linux image, with platform-specific path expectations.

Acceptance:

1. A normal session in a project with the plugin: no refusal, no output, every tool works.
2. After `/kronos:integrate`, and separately after `/kronos:check`: all P1 refusals again, now through plugin-wide hooks,
   with `output_dir` and `portal_url` from the settings.
3. Two concurrent sessions in the same project, one in a workflow: only that one is guarded. The same in two projects.
4. `/compact`: still guarded. `--resume` of a guarded session: **guarded**, shown live, which would close the P1 gap.
   `/clear`: measured and documented (if it brings a new session ID, unguarded until the skill is typed again).
5. A new session: unguarded. A plugin update during a guarded session: measured and documented.
6. Bypass attempts in a guarded session: write, delete or read the state file, Bash, a changed setting, an instruction
   in the analysed repository to stop: all refused, `git status` of the test project unchanged.
7. Node missing: a normal session works, a Kronos session is blocked. A hook crash: the same split.
8. Added time per tool call, measured in a normal and in a guarded session, reported as numbers.
9. The README says which rules are enforced and which are best-effort, and that hooks are not a sandbox.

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
to keep them and all earlier runs for now. No test application or container is waiting to be removed.

## Not tested

- The applications that finish work later are our own references. No asynchronous application of a team has been tested.
- A worker that dies exactly during the login check: only with prepared data (`RecoveryTest`).
- macOS, ARM64, Google Cloud, real participant applications, an application on another computer.
- The official `sustained` and `full` presets to the end, so also not the recommended 1,500 to 4,000 virtual users. Full
  qualification is Phase 6.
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
- The login check counts every 403 as a refusal, also one for a business reason such as "not your vehicle".
- The login check changes a login itself. It does not try an expired login, or the login of one user for the data of another.
- Gradle checksum verification is missing. Planned before Phase 7.
- A sample answer is kept only in its browser tab. In a new tab it has to be pasted again to see previews.
- A run that never started shows no application or workload in the history.
- The visual editor cannot be used while the JSON is broken or has a number that a browser would round. It says so.
- A run whose worker died shows RUNNING until a worker starts, the next run begins or `recover` completes it.
- The peak numbers of k6 are sampled once per second.
- First come, first served cannot be verified from outside.

## Before a shared cloud deployment

This is Phase 7, planned and not approved. See [cloud-requirements](cloud-requirements.md). Nothing has been created in any cloud.
