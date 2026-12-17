# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | 4.6: operations from the benchmark definition (steps 1 to 4) |
| **State** | Finished, verified and committed locally. **Waits for the independent review. Not pushed** |
| **Approved and pushed** | Phases 0 to 4.4, commit `1694e8b` on `master`. Phase 4.5 is accepted by the owner, but not pushed |
| **Not approved** | Phase 5, Phase 6 (full qualification), Phase 7 (shared deployment on Google Cloud), and full generalization. Do not start them |
| **Next task** | None until the owner answers. After explicit approval: push Phases 4.5 and 4.6, then wait for the Phase 5 brief |
| **Uncommitted work** | None expected |

All commits that are not pushed: `git log --oneline 1694e8b..HEAD`.

## Open acceptance criteria

- **Nobody who does not know Kronos has connected an application yet** (open since Phase 4.1). All walkthroughs were done by
  scripts. They show that the pages work, not that a person understands them. This needs the owner or a teammate.
- The limits listed in [decisions](decisions.md) wait for the mentor, so every result is `provisional`.

## Phase 4.6: verified on 2026-12-17

Decisions 71 to 74. One commit per step: `git log --oneline e410f53..HEAD`. Evidence: [`evidence/phase4.6/`](evidence/phase4.6).

| Step | What changed |
|---|---|
| 1 | Tests only, recorded with the old code: the JSON of mix and counts, the order of names, wrong shares, 4 more plan fingerprints |
| 2 | `ParkingBenchmark.OPERATIONS` replaces the enum `OperationType`. Planner, plan writer and metrics receive the list |
| 3 | `OperationMix` and `OperationCounts` hold numbers by name. The run file schema accepts any names, Java checks them |
| 4 | Mix fields, plan table and reports follow the catalogue in `operations.ts` |

| What | Result |
|---|---|
| `gradlew build --rerun-tasks` | 544 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| Plan fingerprints | All 8 unchanged. The test writes the type in capitals itself, because the enum that did it is gone |
| Recorded verification output, 10 runs and 50 damages | Identical. The recorded files were not touched |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 338 tests in 53 files |
| k6 and review scripts | 6 and 11 tests, 0 failed |
| Benchmarks with two and four invented operations, only in `InventedOperationsTest` | Mix, counts, plan, k6 files, metrics and a valid result file. The real k6 sent their plans to a small server: exactly the planned 55/36, 9/41/32/9 and 91 |
| 145 screenshots and 145 page texts, old against new portal with the same data | All 290 files identical, byte for byte. No console message |
| Answers of the portal about 138 earlier runs and 5 applications | Identical, and no run became outdated |
| 33 plans and previews, old against new portal | 25 identical, 4 differ only in the known order of seed values (see Phase 4.5), 4 changed on purpose, see below |
| All 147 stored runs against the new schema, and against the old strict one | Every `run-spec.json` and `result.json` is valid in both |
| Recovery: **old** worker killed in execution 2 of 2, the new one took over (`20261217-091309-af602a`) | Cleaned up, INCOMPLETE, execution 1 kept its PASS, `run-spec.json` unchanged |
| Recovery: **new** worker killed in execution 2 of 2, the old one took over (`20261217-091401-5b066a`) | The same |
| Trials with `standard-seed`, `custom-seed`, `custom-api` (command line) and `browser-custom` (portal) | 4 PASS |
| Custom runs: reads only; 0/30/70; 50/30/20 with 2 executions, names in another order | 3 PASS |
| Official race, 1,000 users | PASS (`20261217-091143-02de03`) |

**Changed on purpose:** the portal accepted an unknown name with any share, cut 70.5 to 70 and converted the text "10". It refuses them
now, as the worker always did. A missing share is refused as before, with a message that names it. The pages never send any of these.

## Correctness issue to solve before the full qualification

**The type of an audit operation is never checked.** The Audit contract requires `type` (`RESERVE` or `DEPOSIT`) for work that was finished
in the background. Kronos finds such an operation by its correlation ID and uses its outcome, but never compares the type with
the operation that was sent (`EvidenceBuilder.background`). An application could answer DEPOSIT for a reservation, and this alone would
not be noticed. Applications that answer at once report no such operations and are not affected. Not fixed on purpose: it changes the
verification, so it needs the owner's approval, a new rule and a test in which it fails.

## Running system on the owner's computer

Compose project `kronos`: `portal` (http://localhost:8090), `runner`, `mock` and `mock-custom`, rebuilt from the sources of Phase 4.6.
Older images are still there as `kronos-portal` and `kronos-worker` with the tags `before-4.5` and `before-operations`, and can be
removed. No test application or container is waiting to be removed. The 10 runs of this phase stay in the history.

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
