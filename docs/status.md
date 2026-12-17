# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | Phase 5, in progress |
| **State** | Phases 4.5 and 4.6 are accepted by the owner and pushed |
| **Approved and pushed** | Phases 0 to 4.6, commit `6ea4907` on `master` |
| **Approved, in progress** | Phase 5, revised plan below. Local commits only, no push |
| **Not approved** | Phase 6 (full qualification), Phase 7 (shared deployment on Google Cloud), and full generalization. Do not start them |
| **Next task** | The first unfinished step of Phase 5 below |
| **Uncommitted work** | Possible while a step of Phase 5 is in progress |

All commits that are not pushed: `git log --oneline origin/master..HEAD`.

## Open acceptance criteria

- **Nobody who does not know Kronos has connected an application yet** (open since Phase 4.1). All walkthroughs were done by
  scripts. They show that the pages work, not that a person understands them. This needs the owner or a teammate.
- The limits listed in [decisions](decisions.md) wait for the mentor, so every result is `provisional`.

## Phase 5: approved on 2026-12-17, in progress

The investigation before the approval found:

The worker of `6ea4907`, unchanged, ran against a throwaway asynchronous application outside the repository. Its runs are not in the
history. None of the 119 stored audits before that had any background work.

| Scenario | Result | Right? |
|---|---|---|
| Trial, everything asynchronous, and trial, hybrid | PASS, PASS | Yes |
| Official race, asynchronous, 1,000 users | PASS, 80 and 920, all 1,000 accepted operations explained | Yes |
| 50/s for 180 s, steady | PASS, 7,200 accepted operations explained | Yes |
| The same, 40/s accepted and 32/s processed | FAIL, open work grows by 8.0 per second | Yes |
| One accepted operation missing in the audit | INCOMPLETE | Yes |
| Clock of the application 60 s ahead | PASS, difference measured within about 10 ms | Yes |
| Board shows only 50 of 80 spaces | INCOMPLETE before the load, clear message | Yes |
| Two status calls answered 503 and were repeated | **No result at all.** The run stays RUNNING for ever | **No, 1** |
| Audit does not answer, or work is not finished after 120 s | **FAIL** (`performance.served`, and from 180 s `performance.keeps-pace`) | **No, 2** |
| Audit names another type or another user for an accepted operation | PASS, not noticed | **No, 3** |
| Audit lists one ID twice with different outcomes | PASS, not noticed | **No, 3** |
| `settled: true` together with `outstanding: 5` | PASS, not noticed | **No, 3** |

1. Repeated calls falsify the measured clock difference, so work seems to finish before it was sent. Open work becomes negative, and
   `result.json` breaks its own schema. A wrong `completedAt` of the application could do the same. Later runs are not blocked.
2. Missing evidence must be INCOMPLETE. The rules count every accepted operation without an outcome as not served.
3. `EvidenceBuilder.background` uses only the correlation ID and keeps the first entry.

Applications that answer at once are not affected by 1 and 2. Also missing: the **completion latency** (work took at least 2 s, the report
says "95% answered within 3.14 ms"), the number of accepted operations in the metrics, **authentication conformance**, an asynchronous
mode of the mock, and k6 tests for PENDING.

**Approved plan:** (1) asynchronous and hybrid mode of the mock with faults, tests for PENDING; (2) the three corrections;
(3) completion latency in result and report; (4) authentication conformance; (5) full verification, also through
the portal, and the guides. Moved out by the owner: boards with several pages wait for the mentor, the full official sustained load is
Phase 6, Playwright tests and Gradle checksum verification come before Phase 7.

**Done:** step 1. `mock-async` and `mock-hybrid` (profile `async`), their example configurations and nine deliberate faults for background work. Step 2. The three corrections, see [architecture](architecture.md#work-that-is-finished-later). Before them, 25 of the new unit tests
failed and 13 of the 23 scenarios in `worker/src/test/scenarios` ended wrongly. Step 3. Completion metrics in `result.json` and in the report.
Step 4. The login check: `conformance` in `result.json`, apart from the verdict, with four deliberate login faults in the mock.

## Running system on the owner's computer

Compose project `kronos`: `portal` (http://localhost:8090), `runner`, `mock` and `mock-custom`, rebuilt from the sources of Phase 4.6.
Older images are still there as `kronos-portal` and `kronos-worker` with the tags `before-4.5` and `before-operations`. The owner wants
to keep them and all earlier runs for now. No test application or container is waiting to be removed.

## Not tested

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
