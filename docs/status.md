# Status

The current checkpoint: where the project stands and what comes next. Results of approved phases are in the
[verification history](verification-history.md), decisions in [decisions](decisions.md).

| | |
|---|---|
| **Current phase** | Phase 5, finished and accepted by the owner on 2026-12-17 |
| **Approved and pushed** | Phases 0 to 5 with the corrections after it, on `master`. The owner approved the push on 2026-12-17 |
| **Not approved** | Phase 6 (full qualification): a plan comes first, and nothing is executed before the owner approves it. Phase 7 (shared deployment on Google Cloud) and full generalization. Do not start them |
| **Current task** | Integration Kit for the Claude Code of participants (decision 88), approved by the owner on 2026-12-18. Built, tested and handed over; see [below](#integration-kit). Local commits, not pushed |
| **Next task** | The owner's own test of the kit in a fresh Claude Code session. The mentor decides the open questions |
| **Uncommitted work** | None |

Whether everything is pushed: `git fetch`, then `git log --oneline origin/master..HEAD` shows nothing. The commits of the
Integration Kit are local and wait for the owner's review.

## Integration Kit

`./gradlew integrationKit` writes `build/distributions/kronos-integration-kit.zip` (decision 88). Tested on 2026-12-18 with the
kits of commits `3f00330` and `60078e1`:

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
