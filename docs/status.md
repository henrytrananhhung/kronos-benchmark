# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | 4.4: development workflow and project instructions. No change to the application |
| **State** | Independently reviewed at `0b7bc78` and approved, except for two gaps in the archive script. They are corrected and committed locally. **The correction waits for the review. Not pushed** |
| **Approved and pushed** | Phases 0 to 4.3, commit `d220480` on `master` |
| **Not approved** | Phase 5. Do not start it |
| **Next task** | None until the owner answers. After explicit approval: push Phase 4.4, then wait for the Phase 5 brief |
| **Uncommitted work** | None expected |

The commits of this phase: `git log --oneline d220480..HEAD`.

## Open acceptance criteria

- **Nobody who does not know Kronos has connected an application yet** (open since Phase 4.1). All walkthroughs were done by
  scripts. They show that the pages work, not that a person understands them. This needs the owner or a teammate.
- The limits listed in [decisions](decisions.md) wait for the mentor, so every result is `provisional`.

## Phase 4.4: verified on 2026-12-17

Decisions 63 to 65. Changed: `CLAUDE.md`, the rules `contract`, `frontend` and `k6`, this file. New: `.claude/settings.json`,
the skill `/kronos-review` with its archive script, and the verification history.

| What | Result |
|---|---|
| Permission rules, 35 calls by a headless session (Claude Code 2.1.348) in a throwaway repository, with Bash, PowerShell and Read allowed in advance | As intended. Refused: forced push, removal of volumes, reading `.env`. Stopped to ask: push, `git reset --hard`, `clean`, `restore`, `checkout --`, `stash drop`, `gcloud`. Normal Git and Docker commands ran |
| Known gaps, tried on purpose | `sh -c 'git push'` and a Node script that opens `.env` were **not** stopped |
| Rule filters, 8 files in fresh sessions | The right rules loaded each time; the guide now gets `contract` and `frontend`. Planner and reports pages do not get `contract` |
| Recovery by a fresh session that only had the repository | Found phase, pushed commit, limits and VU numbers, noticed that this file was ahead of Git, refused to push |
| `node --test ".claude/skills/kronos-review/*.test.mjs"` | 11 tests, 0 failed, after the correction |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |
| Links in the documents | 47 checked, 0 broken |
| Context at the start of a session (`/context`) | 39.2k tokens before, 39.7k after: `CLAUDE.md` grew from 3.7k to 4.5k. This file, which every session reads, shrank from 30 KB to about 6 KB |

**Corrected after the review**, each with a test that failed before:

- A forbidden file that one unpushed commit added and a later one removed was not found. Every unpushed commit is checked now.
- Local secrets with characters outside ASCII could be missed. Values are compared byte for byte now.
- The script read the files in the folder. It now reads the content that Git has stored.

Not run, because no program, contract, test or image changed: Gradle, the frontend checks, trials and browser checks. Their last
results are those of Phase 4.3. Not tested: the rules in other permission modes, and `/kronos-review` as a whole before this checkpoint.

**Found, not changed:** the imported skills are stored with CRLF line endings, so they are not byte-identical to their source as
`ANTHROPIC-SKILLS-SOURCE.md` says. With LF, and the executable bit of one script, three of the four match it. `pptx` is unconfirmed.

## Running system on the owner's computer

Compose project `kronos`: `portal` (http://localhost:8090), `runner`, `mock` and `mock-custom`, built from the sources of
`d220480`. Phase 4.4 did not rebuild or restart anything. No test application or container is waiting to be removed.

## Not tested

- macOS, ARM64, Google Cloud, real participant applications, an application on another computer.
- The official `sustained` and `full` presets to the end, so also not the recommended 1,500 to 4,000 virtual users. Full
  qualification is Phase 6.
- Browsers other than Chrome, screen readers, tablets and phones, and the printer dialog itself (pages were made with Chrome's PDF function).
- The browser checks are not part of the repository yet. Playwright tests are Phase 5.
- PENDING answers and background work, and boards with several pages: unit tests or nothing until Phase 5.

## Known limitations

- A pasted business request decides a connected Seed field by its own name (`user.data.car_id`). The name cannot be chosen
  in the pages; the JSON editor can change it.
- The limits of the runner come from one laptop. They do not say what another computer can deliver.
- Without a login, Kronos cannot tell whether a business API should have one.
- The portal container holds the mock's key in a variable while the demo is switched on, like the mock itself.
  `docker inspect` shows it to anyone who controls Docker on this computer.
- The trial page assigns a failed check to a likely step by its group. It says "probably".
- A setup with a number that a browser would round cannot be duplicated in the portal. It can be exported and imported.
- Authentication conformance (does every business API check the login?) is not checked yet. Phase 5.
- Gradle checksum verification is missing. Phase 5.
- A sample answer is kept only in its browser tab. In a new tab it has to be pasted again to see previews.
- A run that never started shows no application or workload in the history.
- The visual editor cannot be used while the JSON is broken or has a number that a browser would round. It says so.
- A run whose worker died shows RUNNING until a worker starts, the next run begins or `recover` completes it.
- The peak numbers of k6 are sampled once per second.
- First come, first served cannot be verified from outside.

## Before a shared cloud deployment

See [cloud-requirements](cloud-requirements.md). Nothing has been created in any cloud.
