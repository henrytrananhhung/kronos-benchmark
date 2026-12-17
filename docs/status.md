# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | Phase 5, finished locally |
| **State** | All five steps of Phase 5 are implemented and verified, and provisionally accepted by the owner. The approved corrections after it are finished too, see below |
| **Approved and pushed** | Phases 0 to 4.6, commit `6ea4907` on `master` |
| **Approved, not pushed** | Phase 5, one local commit per step, and the corrections after it. The owner has not approved a push |
| **Not approved** | Phase 6 (full qualification), Phase 7 (shared deployment on Google Cloud), and full generalization. Do not start them |
| **Next task** | None. The owner reviews the corrections and decides about the push. The mentor decides the open questions |
| **Uncommitted work** | None |

All commits that are not pushed: `git log --oneline origin/master..HEAD`.

## Open acceptance criteria

- **Nobody who does not know Kronos has connected an application yet** (open since Phase 4.1). All walkthroughs were done by
  scripts. They show that the pages work, not that a person understands them. This needs the owner or a teammate.
- The limits listed in [decisions](decisions.md) wait for the mentor, so every result is `provisional`.

## Phase 5: verified on 2026-12-17

Decisions 75 to 83. One commit per step: `git log --oneline 59f0395..HEAD`. Evidence: [`evidence/phase5/`](evidence/phase5), with every
[scenario before and after](evidence/phase5/scenarios.md).

| Step | What changed |
|---|---|
| 1 | `mock-async` and `mock-hybrid` (profile `async`), their example configurations, nine deliberate faults, k6 tests for PENDING |
| 2 | Missing evidence is INCOMPLETE and never a proven violation. Audit entries count only for the request they describe. Elapsed time is measured without a clock. A result always appears. See [architecture](architecture.md#work-that-is-finished-later) |
| 3 | `metrics.completion` and the report: when accepted work was finished, apart from the answer times |
| 4 | Login check: `conformance` in `result.json`, apart from the verdict. Optional `publicAccess`. Four deliberate login faults |
| 5 | Verification below, corrected guides |

| What | Result |
|---|---|
| `gradlew build --rerun-tasks` | 634 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 345 tests in 54 files |
| k6 and review scripts | 11 and 11 tests, 0 failed |
| New tests of step 2 against the old code | 25 of 255 worker tests failed. With the corrections, none |
| 29 scenarios, real images | 29 as expected. The worker before Phase 5 ended wrongly in 11 of the 23 about background work |
| Trial and official race through the pages of the portal: `demo`, `mock-async`, `mock-hybrid` | 6 PASS, login check PASS. All 1,000 accepted operations of each race explained |
| 50/s for 180 s through the portal, `mock-async` and `mock-hybrid` | 2 PASS. 7,200 of 7,200 and 95 of 95 accepted operations finished. Async: 95% answered within 1.9 ms, finished within 502 ms |
| Faults through the portal | Wrong type and no login check: FAIL, login check FAIL (`20261217-135042-87c400`). Lost operation: INCOMPLETE (`20261217-135113-0ec0f1`) |
| Cancelled during the load; runner killed during the load | Both INCOMPLETE with a result, test data removed |
| Recovery: old worker killed, new one took over, and the reverse | Both INCOMPLETE, execution 1 kept its PASS. Each result keeps the definition of its own run, version 1 and 2 |
| Command line: trials of `standard-seed`, `custom-seed`, `custom-api`, `no-authentication`, and a run with reads only | 5 PASS |
| Plan fingerprints | All 8 unchanged, the test was not touched |
| Recorded verification output | Unchanged except for one added line: the new completion numbers of the run with accepted work |
| Answers of the portal about 151 earlier runs | Identical, old against new portal, and again after all new runs |
| 33 plans and previews, old against new portal | Identical |
| All stored files against the new schema | 169 `run-spec.json` and 169 `result.json` valid |
| 145 page texts, old against new portal | Only the intended changes: login check in guide and setup, and one sentence in reports without measurements |

**Changed on purpose, no regressions:** runs with missing or contradicting evidence that ended as FAIL, PASS or without a result now end as
INCOMPLETE. A proven wrong association is now a FAIL. The benchmark definition is version 2 (decision 78). The only changed expectation
of an existing test is that version. `EvidenceBuilderTest` had audit entries of a wrong user, which the old code accepted: its data now
names the right one. Other edits of existing tests follow changed constructors.

## After Phase 5: display corrections, demo modes, version label, verified on 2026-12-17

Approved by the owner after the [walkthrough](evidence/phase5/walkthrough/README.md), which now has new pictures. Decisions 84 to 86. Commits:
`git log --oneline 99e660a..HEAD`.

| What | Change |
|---|---|
| Page of an API | An API that accepts requests for later no longer asks for "Reserved" or "Deposited". Found during the verification and corrected too: the ID of such requests was shown as optional, although the backend requires it |
| Trial page | Accepted requests are listed as having occurred. Immediate answers and later results are counted apart |
| Demo | "Open the demo" offers synchronous, asynchronous and hybrid, each with its configuration and key. The start command is shown where the application may not run |
| Report | Names the version of the benchmark definition, version 1 for results without one |

| Check | Result |
|---|---|
| `gradlew build --rerun-tasks` | 642 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 368 tests in 55 files |
| k6 and review scripts | 11 and 11 tests, 0 failed |
| Regression tests before the corrections | Failed: 5 for the two display errors, 1 for the ID, 3 for the label, 1 for the start command after a run that sent nothing |
| All three demos in the browser, from the selection to the report | 3 trials and 3 races PASS, login check PASS. No wrong open point. Opening started no run |
| Demo without its application, trial and race | No load sent, start command shown, application not blocked |
| Search for the management key in browser storage, API answers, exports, logs, frontend files and `/data` | Not found. A control search found it |
| 29 scenarios, real images | 29 as expected |
| Answers of the portal about 179 earlier runs; 356 stored files | Identical; unchanged byte for byte |
| Version label | 151 earlier results show 1, 33 show 2 |
| All stored files against the new schema | 184 `run-spec.json` and 184 `result.json` valid |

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
