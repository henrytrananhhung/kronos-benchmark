# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | 4.5: minimum preparation for later benchmark projects (steps 1 to 4) |
| **State** | Finished, verified and committed locally. **Waits for the independent review. Not pushed** |
| **Approved and pushed** | Phases 0 to 4.4, commit `1694e8b` on `master` |
| **Not approved** | Phase 5, Phase 6 (full qualification), Phase 7 (shared deployment on Google Cloud), and full generalization. Do not start them |
| **Next task** | None until the owner answers. After explicit approval: push Phase 4.5, then wait for the Phase 5 brief |
| **Uncommitted work** | None expected |

The commits of this phase: `git log --oneline 1694e8b..HEAD`.

## Open acceptance criteria

- **Nobody who does not know Kronos has connected an application yet** (open since Phase 4.1). All walkthroughs were done by
  scripts. They show that the pages work, not that a person understands them. This needs the owner or a teammate.
- The limits listed in [decisions](decisions.md) wait for the mentor, so every result is `provisional`.

## Phase 4.5: verified on 2026-12-17

Decisions 66 to 70. One commit per step: `git log --oneline 1694e8b..HEAD`. Step 4 came first, so that the expected verification
output was recorded from unchanged code. Evidence: [`evidence/phase4.5/`](evidence/phase4.5).

| Step | What changed |
|---|---|
| 1 | `ParkingBenchmark` in `core` is the only place of the official numbers. The request preview lost its own copies |
| 2 | `run-spec.json` and `result.json` name the benchmark and its version. Optional in the schema; missing means version 1 |
| 3 | `shared/models/operations.ts` holds names, texts and properties of the operations. Nothing visible changed |
| 4 | `VerificationOutputTest` compares the whole verification output of 10 runs and 50 single damages with recorded files |

| What | Result |
|---|---|
| `gradlew build --rerun-tasks` | 500 tests, 0 failed, 1 skipped (file permissions, Linux only). The four plan fingerprints are unchanged |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 328 tests in 50 files. The new specs with literal texts also pass with the Angular code of `1694e8b` |
| k6 and review scripts | 6 and 11 tests, 0 failed |
| 145 screenshots and 145 page texts, old against new portal with the same data | All 290 files identical, byte for byte. No console message |
| Answers of the portal about the 129 earlier runs, 5 applications, 25 plans and previews | Identical, and no run became outdated. Only the order of seed values in two previews differs, see below |
| All 138 stored runs against the new schema | Every `run-spec.json` and `result.json` is valid, with and without the new field |
| Recovery: the **old** worker was killed during the load of `20261217-081337-7dc3c4`, the new one took over | Cleaned up, result INCOMPLETE with parking version 1, `run-spec.json` unchanged |
| Trials with `standard-seed`, `custom-seed`, `custom-api` (command line) and `browser-custom` (portal) | 4 PASS, 300 of 300 sent each |
| Custom runs: reads only; 50/30/20 with 2 executions | 2 PASS |
| Official race, 1,000 users | PASS (`20261217-081701-7b8913`) |

Of 48 pictures and texts of old reports, taken again after these runs, one picture differed once while its text was identical. Three
repeats were identical.

**Found, not changed:** the order of mapped seed values in a preview can change with every start of the portal (`Map.copyOf`). The image
from before this phase does the same. The values are right.

**For the owner:** the brief of this phase asks to keep "both sustained executions". Since decision 51 the official sustained
benchmark has **one** recommended execution, and at least one is required. Nothing was changed. Two can be chosen.

## Running system on the owner's computer

Compose project `kronos`: `portal` (http://localhost:8090), `runner`, `mock` and `mock-custom`, rebuilt from the sources of Phase 4.5.
The images from before are still there as `kronos-portal:before-4.5` and `kronos-worker:before-4.5` and can be removed. No test
application or container is waiting to be removed. The 9 runs of this phase stay in the history.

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

This is Phase 7, planned and not approved. See [cloud-requirements](cloud-requirements.md). Nothing has been created in any cloud.
