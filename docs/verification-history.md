# Verification history

What was tested in each approved phase, newest first, as it was recorded at that time. This is evidence, not a to-do list:
later phases changed some of it, and "not tested" here means not tested then. What is true now is in [status](status.md).
Read this file only when you need earlier results.

When a phase is approved, move its results from `status.md` to the top of this file.

## After Phase 5: display corrections, demo modes, version label, verified on 2026-12-17

Approved by the owner after the [walkthrough](evidence/phase5/walkthrough/README.md), which now has new pictures. Decisions 84 to 87. Commits:
`git log --oneline 99e660a..cac524e`, and the correction for earlier results after it (decision 87).

| What | Change |
|---|---|
| Page of an API | An API that accepts requests for later no longer asks for "Reserved" or "Deposited". Found during the verification and corrected too: the ID of such requests was shown as optional, although the backend requires it |
| Trial page | Accepted requests are listed as having occurred. Immediate answers and later results are counted apart |
| Demo | "Open the demo" offers synchronous, asynchronous and hybrid, each with its configuration and key. The start command is shown where the application may not run |
| Trial page, earlier results | Accepted requests are no longer counted twice. What such a result does not say is shown as not available |
| Report | Names the version of the benchmark definition, version 1 for results without one |

| Check | Result |
|---|---|
| `gradlew build --rerun-tasks` | 642 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 376 tests in 55 files |
| k6 and review scripts | 11 and 11 tests, 0 failed |
| Regression tests before the corrections | Failed: 5 for the two display errors, 1 for the ID, 3 for the label, 1 for the start command after a run that sent nothing, 5 for trials of an earlier version |
| All three demos in the browser, from the selection to the report | 3 trials and 3 races PASS, login check PASS. No wrong open point. Opening started no run |
| Demo without its application, trial and race | No load sent, start command shown, application not blocked |
| Search for the management key in browser storage, API answers, exports, logs, frontend files and `/data` | Not found. A control search found it |
| 29 scenarios, real images | 29 as expected |
| Answers of the portal about 179 earlier runs; 356 stored files | Identical; unchanged byte for byte |
| 16 stored results with accepted work on the trial page, against the raw records of k6 | 12 from the earlier version: 8 exact, 4 show two refusals as not available. The 4 current ones show every number |
| Version label | 151 earlier results show 1, 33 show 2 |
| All stored files against the new schema | 184 `run-spec.json` and 184 `result.json` valid |

## Phase 5: verified on 2026-12-17

Decisions 75 to 83. One commit per step: `git log --oneline 59f0395..99e660a`. Evidence: [`evidence/phase5/`](evidence/phase5), with every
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

## Phase 4.6: verified on 2026-12-17

Decisions 71 to 74. One commit per step: `git log --oneline e410f53..6ea4907`. Evidence: [`evidence/phase4.6/`](evidence/phase4.6).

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

**Accepted by the owner on 2026-12-17**, with the stricter mix validation and the limitations in [architecture](architecture.md).

## Phase 4.5: verified on 2026-12-17

Decisions 66 to 70. One commit per step: `git log --oneline 1694e8b..e410f53`. Step 4 came first, so that the expected verification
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

**Accepted by the owner on 2026-12-17.** The brief asked to keep "both sustained executions". The owner's answer: decision 51 stays. One
execution is required and the default, more can be chosen.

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

## Phase 4.3: verified on 2026-12-17

Decisions 58 to 62. Desktop screenshots of the rebuilt portal at 1440 pixels: [`evidence/phase4.3/`](evidence/phase4.3).

- **Integration Guide** in the portal (`/my-app/guide`): 16 sections from "What Kronos does" to the technical references. It can be
  opened from every page and from the matching place of each setup step, and leads back without losing unsaved work.
- **Requests and responses:** address, headers, body, every field and the required behaviour of Seed, Audit and Cleanup, all
  with a copy button. Seed has a shortened and a complete response (50 users, 80 spaces), for the standard format, without a
  login and for a custom format. The whole contract can be downloaded as a ZIP of 25 files.
- **Setup:** each step says what it is for, what you need, what your application must do and when it is finished. Larger
  text, clearer headings, and the same words in the guide, the setup and the documents.
- **Management authentication `NONE`:** no key is needed, read or sent. It is independent of the login of the business
  APIs. Nothing is switched to `NONE` automatically.
- **Recommended sustained settings:** 1,500 pre-allocated and at most 4,000 virtual users. **Not proven under a full
  official load**; Run Benchmark and the guide say so.

| What | Result |
|---|---|
| `gradlew build --rerun-tasks` | 480 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 322 tests in 49 files |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |

**Three walkthroughs in the browser**, each from an empty application to a passed integration trial, with scripts in Chrome (not part of the
repository). No console message. Each trial sent 300 operations, and every PASS is provisional:

| Application | Setup | Trial |
|---|---|---|
| Standard Seed, key as Bearer, users with a login (`mock`) | 6 of 6 previews | PASS: 45 reserved, 14 taken, 151 already had one, 60 reads, 30 deposits (`20261217-013837-fd01c4`) |
| Custom Seed, paths and APIs, key in `X-Benchmark-Key`, login in `X-Session-Token` (`mock-custom`) | 8 request and 11 response values mapped, 6 of 6 previews | PASS: 44 / 15 / 151, 60, 30 (`20261217-014309-22a9b1`) |
| No management key and no login, user named by `X-User-Id` (`mock-no-auth`) | No key field, no key stored, 6 of 6 previews | PASS: 47 / 27 / 136, 60, 30 (`20261217-014425-5026a5`) |

**Further checks:**

| What | Result |
|---|---|
| Command line: trials of `standard-seed`, `custom-seed`, `custom-api` and `no-authentication`; race of 100 users without authentication | 5 of 5 PASS. The race: 80 reservations, spread 2.0 ms |
| Headers as received by a test server | `NONE`: no key header, although a key was available. Bearer and own header as configured. Bearer without a key: refused before sending |
| Guide: contents, next and previous, every link, copied text against the published files, ZIP, way back, unsaved name, address and typed key | 34 of 34 |
| Run Benchmark: defaults 1 / 1,500 / 4,000 and 70/20/10, limits and messages, Restore recommended, plans of all presets | 19 of 19. 1,499 pre-allocated users, a maximum below them, 69% reservations and a mix of 110% are refused |
| Custom run with only space reads through the portal | PASS, 12 checks not applicable, "never official" (`20261217-014904-ad9edf`) |
| All 128 finished reports, from Phase 3 until now | All open and show their stored verdict |
| Demo | All five steps and Run Benchmark open, nothing written. Its trial of 12:59 (UTC) is outdated because the demo was saved at 14:23, before this phase |

The only console message came from a plan that the check made invalid on purpose (422).

**Preservation and secrets:** of the 832 files that `kronos-data` had before, none is missing and only the heartbeat of the
runner changed. The five stored keys are identical. The management key is in none of the 904 files now, no log of the four
services, no file of the repository and no unpushed commit. No login token was found either. The three
synthetic applications and the container `mock-no-auth` are removed; their runs stay as evidence.

**Defects found and fixed:** published Seed examples were shortened without saying so, and Kronos would have refused them ·
previews did not show the `Accept` header that the worker sends · spaces between some words were missing on guide pages ·
with no login, "Login" and "Logins are valid until" stood there without a value.

**Not tested:** `sustained` and `full` with real load, so also not the new recommended virtual users. A person who does not know Kronos.
Real participant applications. Browsers other than Chrome, screen readers, tablets and phones. An asynchronous application.
Google Cloud identities, which are [planned](cloud-requirements.md) for Phase 5.

## Phase 4.2: verified on 2026-12-16

Decisions 51 to 57. What each preset requires, recommends and allows: [`workloads.md`](workloads.md). Desktop screenshots
of the rebuilt portal at 1440 pixels: [`evidence/phase4.2/`](evidence/phase4.2).

- **Three categories:** a fixed integration trial, official benchmarks with requirements and changeable recommended settings,
  and custom benchmarks that are never official.
- **Any mix**, including a single operation, with exact counts. Checks of excluded operations are not applicable, and a trace
  of an excluded operation is a violation. The k6 scripts did not change.
- **Business APIs without login** (`applicationAuth` `NONE`). The management key stayed required until Phase 4.3.
- **Trial findings** use the cases that the trial tested, also for older trials.
- **Changed behaviour:** `sustained` and `full` now run one constant load by default, not two. `trial` no longer accepts
  its own numbers; use `custom`.

| What | Result |
|---|---|
| `gradlew build --rerun-tasks` | 417 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 268 tests in 45 files |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |
| Plans with 70/20/10, compared with fingerprints of the planner before this phase | Identical for the same seed |

**Real runs** on the mocks. Every PASS is provisional:

| Run | Result |
|---|---|
| Official race, command line | PASS: 1,000 sent, 80 successes, 920 refusals, launch spread 23 ms |
| Custom race with 30, 100 and 200 users | PASS: 30/0, 80/20 and 80/120 |
| Constant load, 200 operations: only reservations, only space reads, only deposits | PASS. 3, 12 and 11 checks not applicable |
| Custom 50/30/20, two executions | PASS, two separate results of 250 operations |
| Custom 33/33/34 on `mock-custom` | PASS, planned 66/66/68 |
| Without login on `mock-no-login`: two trials, race, 50/30/20 | PASS |
| Trials of `mock-standard`, `mock-custom` and `mock-custom-api`, which have logins | PASS |
| Race of 100 with the fault `DOUBLE_BOOKING` | FAIL: 84 reservations for 80 spaces |
| Only deposits with the fault `LOST_DEPOSIT` | FAIL: deposits not counted once |
| Five settings that a preset does not allow | Exit code 2, nothing sent |

**In the browser** (Chrome, 1440 pixels, script not part of the repository): 19 of 19 checks passed. The only console message
is the 422 answer for a load above the runner's limit, which the check causes on purpose.

**Preservation and secrets:** none of the files of the 102 earlier runs and none of the saved configurations changed. The
management key is in none of the 832 files of `kronos-data`, no log of the four services and no file of the repository.

**Defects found and fixed:** an older trial was never shown as outdated and was explained with the current setup · a custom
run appeared as "undefined" in the official statement · the help of `--mix` printed a format warning.

**Not tested:** the official `sustained` and `full` presets with real load, in any setting. Custom loads near the runner's
limits. Real participant applications. Google Cloud IAM, which is only [described](cloud-requirements.md).

## Phase 4.1, Parts 4 to 6: verified on 2026-12-16

Part 4: Business APIs by pasting. Part 5: Review with four statements, the integration trial, labels on Run Benchmark and
Reports, and the demo with one click (B5). Part 6: verification. Decisions 44 to 50. Desktop screenshots of the rebuilt
portal at 1440 pixels: [`evidence/phase4.1/parts4-6/`](evidence/phase4.1/parts4-6).

- **Business APIs:** an overview with three cards (request and responses state, address, up to three problems). Each API
  has a request (method and address, JSON body, the decision table), its responses as cases, and the reservation or
  deposit ID or the reading of the spaces. Own headers, conditions on headers and the order of rules stay available.
- **Suggestions** only for a UUID, the only date, and, with a real Seed answer, exactly one equal value. Space ID versus
  number becomes a question. Amounts are never suggested; each amount form shows the value that Kronos sends.
- **Review:** setup, request previews, integration trial and official benchmark are four separate statements, each with
  what it means and does not mean, and a link to the place to continue. A preview that cannot be built links to its step.
- **Integration trial:** explained first; nothing is sent before "Start the trial". It uses the run API, worker, k6 and
  `result.json`. The result shows, per API, the cases that occurred and those that did not occur ("not tested"),
  answers that fit no case and requests without an answer, with a link to the likely place.
- **Run Benchmark** shows the statements and advises a trial when none passed with the current setup. It is not required.
- **Reports** marks each run "Official" or "Trial, not official", and shows the planned size of a trial.
- **B5:** "Open the demo" lets the portal create the application `demo` for `http://mock:8080` with the mock's key, then
  opens Review. The key stays in the backend. Off by default; only the local `compose.yaml` switches it on.

| What | Result |
|---|---|
| `gradlew build --rerun-tasks` | 367 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 252 tests in 43 files |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |
| New backend tests | Demo off by default; key never in a response or in the settings' text; no application or key replaced; `official` and trial size in the history |
| New frontend tests | Reading a request line; suggestions and questions; replacing keeps headers, responses and ID; rule order; response cases; safe business drafts; untouched overview; trial findings; statements; trial step; Run Benchmark advice |

**In the browser**, scripts with Chrome at 1440 pixels against the rebuilt portal on port 8090 (not part of the repository):

| What | Result |
|---|---|
| CityPark of the proposal, section 5, from an empty application: Connection, own Test data, reservation, spaces, deposit, Review, trial | Complete only by typing, pasting, choosing and accepting. Review: setup complete, 6 of 6 previews |
| Comparison with `custom-api.json` | All six requests that Java builds are equal. Configuration and understood test data are equal except one name: the vehicle ID is `user.data.car_id`, named after the Seed field, where the example says `vehicleId` |
| Questions on the way | Space ID or number for `12` in the path: asked. Amount in `cents`: not suggested |
| Packets received by `mock-custom` from the start of the journey to "Start the trial" | 20 before and 20 after: nothing reached it. 997 after the trial |
| Integration trial of CityPark | Passed. Reservations: 46 reserved, 30 taken, 134 already had one; "Too much load" did not occur and is listed as not tested |
| Change one value after the trial, then undo it | "Passed, before the last change" with its time, then "Passed" again |
| Race through the portal: CityPark on `mock-custom`, demo on `mock` | Both PASS, provisional: 1,000 attempts, 80 reserved, 920 "space taken", launch spread 22 and 34 ms, cleanup confirmed. First come, first served: not verified, as always |
| Demo with one click, trial, Run Benchmark, Reports | Demo created and opened at Review; trial passed; no trial advice afterwards; runs labelled |
| Import, open every step and API page, export: four examples and the difficult configuration of Phase 4 with unknown fields | Same text, before and after looking |
| Pasting a request over a described one, without accepting the suggestions | Two suggestions offered, nothing written; no "Accept all" |
| A broken deposit | Reserve and spaces previews are still built |
| Requests other than previews, saves, key and demo before a Start | None. No console message |
| Management key | In none of the 677 files of `kronos-data`, none of the logs of mock, mock-custom, portal and runner, no tracked file and no screenshot |

**Defects found and fixed:** a new response of an own Seed format said "All required values are mapped" and hid the
paste field while values were missing (from Parts 1 to 3) · the label of a statement ran into the next card · a recommended
response case was shown as an error · default ID fields were guessed (`/id`, `X-Request-Id`) · the first Compose setting
for the demo key could not start the read-only portal container; the key now comes as a variable (decision 50).

**Not tested:** tablets and phones (out of scope for Parts 4 to 6), screen readers, browsers other than Chrome. The
`sustained` and `full` presets. **A person who does not know Kronos has not connected an application yet: this needs the
owner or a teammate.**

## Phase 4.1, refinement of Parts 1 to 3: verified on 2026-12-16

The owner asked for clearer organisation of Connection and Test data, safe drafts and no visible credentials. The backend
and the configuration format did not change. Decisions 38 to 43. Screenshots of the rebuilt portal at 1440, 820 and 390
pixels: [`evidence/phase4.1/refined/`](evidence/phase4.1/refined).

- Connection has four sections (Application, Authentication, Endpoints, Help) and Test data has four or five (format,
  amounts, request, response, or the standard format). One is open at a time; closed ones show a summary and a state.
- Request mapping: API field, sample value, value to fill, status. Response mapping: required information, response field,
  example value, status. Kronos values are grouped (test run, users in this call, each test user, parking spaces …).
- Only open choices are highlighted. Suggestions show their reason behind "Why?" and are used after "Accept".
- A pasted body collapses into a short masked view with "Edit JSON". The request that Kronos will send opens on demand.
- Back, Save draft and Continue stay at the bottom of the window. Step markers show ✓ or a number, and text only for open steps.
- The standard Seed format is first and marked "Recommended".
- Credentials: values of fields that look like secrets or logins are shown as ••• in collapsed bodies and previews. A draft
  of the pasted seed request survives a closed tab in `localStorage`, without such values.

| What | Result |
|---|---|
| `npm run build`, `npm test`, `npm run format:check` | Successful, 196 tests in 36 files (new: sections, value groups, masking, safe draft, decision rows, action bar) |
| `gradlew build` | Successful, up to date: no Java code changed |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |

**In the browser**, scripts with Chrome against the rebuilt portal on port 8090 (not part of the repository):

| What | Result |
|---|---|
| Invented application "CityPark" from an empty start to the end of Test data, at 1440, 820 and 390 pixels | Complete. 7 request and 8 response suggestions accepted one by one; the saved seed section is correct |
| Tab closed with an unused pasted request, page opened again | Draft back with 2 decisions; no secret in browser storage; the fixed value is not offered for the field that was not kept |
| Saved text after entering the key and a secret-looking sample | Key saved apart; no secret in the saved text |
| Untouched application, standard format, changed base URL, unsaved work, invalid JSON, 20-digit number, secret confirmation, reload, second browser, duplicate, delete, demo | 32 checks, all as expected |
| Import, look at every step, export: the four examples | Same text |
| Console messages; requests other than previews, saves and deletes | None |

**Not tested:** screen readers; a person who does not know Kronos; browsers other than Chrome. The JSON editor shows the
pasted text unmasked while it is being edited, because people have to see what they change.

**Defects found in the browser and fixed:** the first save of a new application closed the open section · the base URL
warning about the key was hidden in a closed section · the "Enter a name" error appeared twice · on phones, response rows
had no column names · a few texts still said "answer" instead of "response".

## Phase 4.1, Parts 1 to 3: verified on 2026-12-16

Part 1: backend for drafts, partial previews, earlier runs and deletion. Part 2: start page and setup in five steps.
Part 3: Connection and Test data by pasting. Screenshots of the running portal: [`evidence/phase4.1/`](evidence/phase4.1).

| What | Result |
|---|---|
| `gradlew build` | 361 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 170 tests in 33 files |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |
| 12 faults put into the new frontend code on purpose | Each one made at least one test fail |

**In the browser.** Scripts used Chrome and the rebuilt portal on port 8090. They are not part of the repository.

| What | Result |
|---|---|
| Invented application "CityPark" from an empty start to the end of Test data, only by typing, pasting and confirming | Connection and Test data complete. The saved format, paths and login equal those of `custom-api.json` |
| Suggestions on the way | 7 for the request, 8 for the answer. None for the amount, and none for space ID and number, which had the same value |
| Standard format from an empty start | Complete without any mapping |
| Untouched application | No step is complete. Review lists 7 open points |
| Import, look at the steps, export: the four examples | Same text |
| Reload in the middle of the decisions; continue in another browser | Decisions are still there; the saved part is there |
| Secret in a pasted request, wrong JSON, 20-digit number, changed address, duplicate, delete, demo | As described in the decisions |
| Management key and logins | Not in the saved text, the export or the portal log |
| 390, 820 and 1440 pixels wide, 12 pages each | Nothing wider than the screen, no message in the console |
| The four applications that existed before | Unchanged, with their keys and earlier results |

The browser sent requests only to the portal, and the portal has no code that calls another server. No benchmark was
started in this phase: worker, k6 scripts and verification did not change.

**Defects found in the browser and fixed:** inner pages gave 404 after a reload, because the backend knew only the old
addresses · titles of panels were cut off on phones, and steps 4 and 5 were hidden · a refused secret still looked chosen ·
a message stayed visible in the next step · before anything was pasted, the page showed eleven questions.

**Limitations until Parts 4 and 5** (resolved by Parts 4 and 5, struck out)

- ~~The Business APIs still use the editor of Phase 4 inside the new step.~~ Pasting since Part 4; the editor stays under "Edit fields directly".
- ~~The trial starts on the page Run Benchmark. The demo needs the key from `.env`.~~ Trial in the setup and demo with one click since Part 5.
- ~~An undecided seed request is kept only in its browser tab.~~ Since the refinement, a draft without secrets survives a closed tab.
- A setup with a number that a browser would round cannot be duplicated in the portal. It can be exported and imported.
- No person without knowledge of Kronos has tried it yet. That is the real test of this phase.

## Phase 4: verified on 2026-12-16

Windows 11, Docker 29.9.3, Chrome, images built from this state. Screenshots, one printed report and the files of the
visual editor test are in [`evidence/phase4/`](evidence/phase4).

**Builds and tests**

| What | Result |
|---|---|
| `gradlew clean build` | 328 tests, 0 failed, 1 skipped (file permissions, Linux only) |
| `npm run build`, `npm test`, `npm run format:check` | Successful, 93 tests in 23 files |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |

**In the browser.** A script used the real pages with Chrome. It never set a configuration as JSON, except in the import tests.

| What | Run | Result |
|---|---|---|
| Standard example changed into the custom one with the visual editor only | | Same content as `custom-api.json`, except name and ID. Valid |
| Trial with that configuration | `074135-1ec269`, `075356-cf0f84` | PASS, 300 of 300 sent, all reservations matched by ID |
| Race with that configuration | `074826-2983c7` | PASS, 80 and 920, sent within 18 ms |
| Trial, standard mock | `074224-feabcf` | PASS, 300 of 300 |
| Cancelled during the load, standard and custom | `074248-569da8`, `074259-2e9aeb` | INCOMPLETE, cleanup confirmed, 2.2 s |
| Worker killed during the load, then started again | `074744-f59662` | Warning after 17 s, start blocked; then INCOMPLETE and cleaned up |
| Second start during a run, wrong numbers, page reload | | Refused, explained, progress kept |
| Import and export of all examples, and of one with nested lists, empty values, unusual names and a 24-digit number | | Same text; same content after visual changes |
| Report compared with the downloaded `result.json` | | Same numbers, all checks shown |
| Downloads of result and evidence, printing | | Work; printed pages checked one by one for PASS, FAIL and several workloads |
| 390 and 820 pixels wide, every page and section | | Nothing wider than the page. Large tables scroll |

That configuration has own management paths and key header, a nested seed request, seed fields with other names, an own
login header, the space in the path, a nested body, a URL parameter, refusals with status 200 and an ID in a header.

Runs through the portal API, with standard, custom seed and custom APIs, wrong key, wrong cleanup path, `docker stop`, and
command line and portal together, gave the expected results (`065154` to `065503`).

**Credentials:** 300 login tokens of six runs and the management key were searched for in all 596 files of the volume, the
logs of all four containers, the API answers and evidence of 91 runs, and the downloads; the key also in the repository and
the printed reports: no match. No login file was left in the worker after the runs.

**Defects found in the browser and fixed**

- A new condition could replace an existing one.
- A saved application that was still loading could replace an example or a file opened in the meantime.
- After inserting a value, typing went nowhere, because the cursor had left the field.
- Without a sample answer, the preview showed a misleading error.
- Printed reports contained buttons and a coloured background, and charts were too wide.
- Select boxes had no name for screen readers.

## Fixes after the review of Phase 3

Verified on 2026-12-16 with rebuilt images. `gradlew build`: 259 tests, 0 failed (core 86, contract 24, mock 17, worker 132).

| What | Run | Result |
|---|---|---|
| Race against a mock that charges USD 9 everywhere | `062449-eb7c08` | Refused before any load, INCOMPLETE, names both prices |
| Trial against the same mock | | PASS, 300 of 300. Trials accept any price |
| Race with USD 10 | | PASS, 80 and 920 |
| `full`, container killed in `sustained-1`, then `recover` | `062552-06e5d9` | INCOMPLETE. The race keeps its PASS with all 25 checks and its metrics ([result](evidence/phase3/recovered-full.json)) |
| Java killed after the cleanup, before the result was written | `062654-a35836` | The next run, of another application, completed it: FINISHED, PASS, with a note |

Wrong space numbers and IDs, different spaces between seed pages, and death at five more moments have unit tests.

## Phase 3: verified on 2026-12-16

Windows 11, Docker 29.9.3, linux/amd64. All benchmark rows used one worker image and unchanged k6 scripts. Example results
are in [`evidence/phase3/`](evidence/phase3); the complete runs are on the volume `kronos_kronos-data` under `/data/runs`.

**Builds and tests**

| What | Result |
|---|---|
| `gradlew build` | 232 tests, 0 failed: contract 24, core 86, mock 17, worker 105 |
| `node --test "worker/src/test/k6/*.test.mjs"` | 6 tests, 0 failed |
| `npm run build`, `npm test` in `portal/frontend` | Successful, 4 tests |
| `docker compose build` | Worker and mock built |

**Benchmarks**

| What | Run | Result |
|---|---|---|
| Trial, standard seed, twice without a restart | `050005-b7633c`, `050026-e5082d` | PASS, 300 of 300 sent each; 46 and 48 reservations |
| Trial, custom seed format | `050048-d4ce44` | PASS, 300 of 300; 45 reservations |
| Trial, other business APIs | `050109-ba8fc2` | PASS, 300 of 300; 46 reservations |
| Race, 1,000 users | `050130-ae928e` | PASS, 80 successes and 920 refusals, sent within 35 ms |
| Race, other business APIs | `050153-b3b804` | PASS, 80 and 920, sent within 15 ms |
| 5 users who repeat spaces and amounts | `050216-f418c3` | PASS; 56 of 60 deposits reported as ambiguous |
| 270,000 operations in 180 s, as a trial | `050611-9db32e` | PASS, see [feasibility](feasibility-phase3.md) |

(Run IDs start with `20261216-`.)

**Faults and missing evidence**

| What | Result |
|---|---|
| Double booking, trial and race | FAIL, names the spaces and users |
| Double charge | FAIL in two rules, names reservations and users |
| Lost deposit | FAIL, names the users |
| Missing audit evidence | INCOMPLETE |
| Records of k6 lost | INCOMPLETE |
| Too few virtual users (4 for 50/s, answers after 200 ms) | INVALID, 275 of 750 sent; indexes 0 to 320 without a gap or repetition; every second agrees with the raw records |

**Locks, recovery, cancellation**

| What | Result |
|---|---|
| Second `run`, or `recover`, during a run | Refused, exit 5 |
| The same with the worker paused and `mustEndBy` in the past | Refused, exit 5 |
| Worker container killed during load | The next run cleans the old batch, reports it as INCOMPLETE and passes |
| The same, then the application restarts and loses its data | `recover` succeeds |
| Recovery while the application does not answer | Marker stays, new run refused, exit 5 |
| Only Java killed, container alive | k6 gone within 0.3 s, no further packets at the mock |
| The same without the parent-death signal | k6 survives; `run` and `recover` refused until it has ended |
| Ctrl+C and `docker stop` during load | k6 stops, cleanup confirmed, INCOMPLETE, exit 4 |
| Wrong management key | Clear error, no load, exit 4. The marker stays until `recover` runs with the right key |

**Credentials:** 1,200 login tokens of six runs and the management key were searched for in all 317 files of the volume, in
the logs of worker and mock, and the key in the repository: no match. k6 gets no key in its environment or arguments.
