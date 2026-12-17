# Decisions

The architecture comes from Revision 4 of the design and the owner's later corrections. This file records what changed
and choices made while building. Newest last.

| # | Decision | Reason |
|---|---|---|
| 1 | `result.json` replaces the HTML report made in Java; Angular presents it | Owner's brief. One report implementation |
| 2 | `core` is separate from `contract` | Worker and portal must share one request builder |
| 3 | The official worker will run on a Compute Engine VM | Owner's brief. Closes the "VM or Cloud Run Job" question |
| 4 | One global worker lock, plus one marker per batch | A full benchmark uses one batch per execution under one lock. It had three until decision 51 |
| 5 | Only a released operating-system lock proves that a worker stopped. No `--force`, and deadlines never override it | Owner's correction |
| 6 | k6 holds its own lock | When a process dies, Linux can release its file locks shortly before it ends the child processes |
| 7 | Users may repeat spaces and deposit amounts. Match quality is reported | Owner's correction. Realistic load without hidden requirements |
| 8 | Operation index and arrival slot are separate | Iterations can be dropped at any time; an index is taken only when an iteration starts |
| 9 | The mock does not depend on `core` | Participants cannot either. The boundary is HTTP and JSON |
| 10 | Each execution has its own evidence folder | A full benchmark has the race and one or more sustained executions. It had three until decision 51 |
| 11 | Spring Boot 4.1.3 instead of 4.2.0 | 4.2.0 is the first release of its line. Both use Jackson 3.1.8, the version networknt 3.0.9 is built with |
| 12 | TypeScript stays at 6.0 | Angular 22.3 supports 6.0 only |
| 13 | Tailwind without Preflight | Preflight resets borders and headings that Angular Material needs |
| 14 | Gradle checksum verification is added in Phase 5 | Dependencies are still changing. Versions are locked already |
| 15 | The measured part starts with k6's real arrival clock. k6 runs one second longer, and the plan ends the load | k6 cuts off about 0.1 s with 4,000 virtual users and does not report it. See [feasibility](feasibility-phase3.md) |
| 16 | Missing evidence gives INCOMPLETE, also when the records we lost are our own. A proven violation still gives FAIL | Our gap must not accuse an application, and a gap must not hide a violation |
| 17 | The mock offers a second set of business APIs | Shows with a real run that paths, names, types, login header and answers are only configuration |
| 18 | After a successful recovery, `active-run.json` of the dead worker is removed | It would describe a run that no longer exists |
| 19 | Official presets check USD 10 themselves, before the load. A trial accepts any price and currency | Seed and audit of an application that charges a wrong price everywhere agree with each other |
| 20 | Space numbers must be 1 to 80, each once. Space IDs stay free | Review of Phase 3. IDs belong to the participant, the numbers are the common language |
| 21 | Every execution is saved before its batch marker is removed, and any run without a result is completed once both locks are held | Review of Phase 3. Finished executions were lost, and a run could stay RUNNING forever |
| 22 | ~~The paths of seed, audit and cleanup are fixed~~ Replaced by 23 | |
| 23 | The paths of seed, audit and cleanup are configurable (`managementPaths`), with the old ones as defaults. POST and the audit and cleanup formats stay fixed | Owner's request. Participants may already use these paths, or have rules for internal ones |
| 24 | Recovery uses the paths with which the batch was created. If they fail, a new run tries the paths and key header of its own configuration, at the same address only | Otherwise one typing error in the cleanup path would block an application forever |
| 25 | A management key that was entered in the portal counts only for the address it was entered for | Changing the address must not send the key somewhere else |
| 26 | The worker service holds no lock between runs | The command line stays usable while the portal is running |
| 27 | The portal saves a configuration with missing parts or mistakes in its meaning, but not with unknown fields, wrong types or login headers in a request | Unfinished work can be kept (Phase 4.1). Unknown fields and login headers could hold credentials |
| 28 | Pasted answers, and a pasted seed request until it is used, stay in the browser tab. They are not saved or exported. Changed by 38 for the seed request | They can contain real logins of test users |
| 29 | The editor shows `window.day` and names such as "Vehicle ID" instead of JSON Pointers and placeholders | Participants should not have to learn the syntax of Kronos |
| 30 | A new application starts empty. Only Bearer, USD and two digits are set, and no format is preselected | An untouched application must never look complete |
| 31 | Setup, previews, integration trial and official benchmark are four separate statements. There is no "ready" | Saved is not valid, valid is not working, and a passed trial says nothing about performance |
| 32 | An earlier run counts as outdated when the configuration or the management key has changed since | A result belongs to the setup that was tested |
| 33 | Kronos suggests a field only when exactly one fits by type or usual name, and uses it only after a click. There is no "accept all" | Two possible fields are a question for people. A wrong guess would be found only in the benchmark |
| 34 | The unit of amounts and the meaning of answers are never suggested. The portal asks "How does your Seed API write an amount of USD 10?" before the mapping | 100 can be one dollar or one hundred. The answer decides which amounts Kronos sends |
| 35 | Requests can be previewed while other parts are missing, with invented values until an answer is pasted. The page says so | People see early whether a request looks right, and never take an invented value for a real one |
| 36 | A fixed value whose name looks like a secret is saved only after a second question | Fixed values are part of the saved setup and of every export |
| 37 | An application can be deleted with its key, but not during a run or while test data may be left. Reports stay | Cleanup needs the address and the key. Results are evidence |
| 38 | An unused pasted seed request is also kept as a draft in this browser (`localStorage`). Values of fields whose names look like secrets or logins are replaced by "••• not kept", and fixed-value decisions for them are dropped. Pasted response bodies stay in the tab only | Closing the tab lost unfinished work. Browser storage outlives the tab, so it must never hold a secret |
| 39 | Pasted bodies, when not being edited, and request previews show the values of such fields as •••. The text is masked as it is, so no number is rounded. Kronos still sends the real value | Screens are shared and photographed. The backend already redacts protected headers |
| 40 | Each step is divided into sections that can be opened and closed. One is open at a time: at first the first one with something left to do. Closed sections show a summary and their state | Long forms hid what was left to do |
| 41 | Only fields that need a choice are highlighted. A suggestion shows its reason only behind "Why?", and is used only after "Accept" | Highlighting every suggestion hid the open questions |
| 42 | The standard Seed format is listed first and marked "Recommended" for teams whose Seed API does not exist yet. The custom format keeps every capability | Building the standard format needs no mapping at all |
| 43 | A short save error is shown once, in the action bar beside the button. An error with a list of reasons, and every error in the JSON editor, is shown at the top of the page | The same message appeared twice |
| 44 | Business APIs are described by pasting a request line and body and deciding each value. Suggestions are made only for a UUID (unique request ID), the only date in a request (booking date), and, with a real Seed answer, exactly one equal value. Two candidates become a question. Amounts, space ID versus number, meanings and "always the same" are never suggested | A wrong guess about money or spaces changes every result. Section 6 of the Phase 4.1 proposal |
| 45 | Pasting over a described request asks first and replaces only method, path, URL parameters and body. Headers, response rules and the ID rule stay | They are often described with care, and the paste does not contain them |
| 46 | Responses are described as cases (required, recommended, optional) that write the existing `outcomes` rules. A new rule goes before the rule that would catch all of its responses, otherwise before the load rule. The full list of rules and their order stays available | No second outcome model; k6 still applies the first matching rule |
| 47 | A field value that contains a Kronos placeholder and other literal text counts as literal for secret checks. Such a value in a field whose name looks like a secret is never kept in browser storage, and using it in the setup asks first | `Bearer abc-{{batch.id}}` still contains a secret |
| 48 | The integration trial is started in the setup with an explicit button and uses the run API, worker, k6 and `result.json` like any run. Its page lists, per API, the cases that occurred and those that did not occur as "not tested". It is advised on Run Benchmark, never required | Proposal decision 5: a lock would be a new rule |
| 49 | Run summaries carry `official` (from `Preset.isOfficial`) and, for a trial, its planned size from `run-spec.json`. Reports labels each run "Official" or "Trial, not official" and shows a trial's size. The chosen run options are not kept after the worker takes a request, so a trial with its own numbers is recognised by its size | Official and other results must never look alike |
| 50 | **B5, approved by the owner:** "Handle demo credentials in the backend. Restrict credentials to the trusted local mock target. Never expose demo credentials to the browser. Do not automatically start a benchmark. Disable the capability by default for future shared cloud deployment." `POST /api/demo` creates the application `demo` from the standard example for `http://mock:8080` and stores the mock's key only for that address. It never replaces an application or a key, and starts nothing. `portal.demo.enabled` is false by default; only the local `compose.yaml` switches it on | Compose cannot place a secret from a variable in the read-only portal container, so the portal receives the key as a variable, like the mock. Its settings never print the key |
| 51 | **Phase 4.2, owner's brief:** three categories. The trial is fixed, official presets have requirements and changeable recommended settings, `custom` is free within the runner's limits and never official | Replaces "sustained runs twice" and the adjustable trial. The default is now one execution |
| 52 | `Workloads` in `core` turns a preset and its options into executions. CLI, worker and portal all use it, and the portal shows its plan before the start | One planner. The page cannot promise other numbers than the worker sends |
| 53 | A mix is reduced to its smallest group and shuffled group by group; the rest uses the largest remainder, ties in the order reservations, reads, deposits | Exact totals for every mix. Plans with 70/20/10 stay identical for the same seed, proven with fingerprints of the old planner |
| 54 | Checks of an excluded operation are `NOT_APPLICABLE` only when the audit is complete and shows none of it. A new rule fails on any trace of an excluded operation | Leaving out an operation must not hide a side effect. Planned but unsent operations keep their checks |
| 55 | `applicationAuth: {"type": "NONE"}` for business APIs without login. Missing means `LOGIN_HEADERS`. With `NONE`, a mapped login header is an error | Old configurations keep their meaning, and a forgotten login is still found. The management key is separate. It was always required until decision 58 |
| 56 | Findings of a trial use the cases it tested, from `GET /api/runs/<id>/cases`, with only outcome and reason of each case | An older trial was explained with today's setup. The full configuration could contain sensitive literal values |
| 57 | Missing `mix` and `planned` in older files are read with their old meaning and never written back | Historical results stay evidence. No migration |
| 58 | **Phase 4.3, owner's brief:** `managementAuth: {"type": "NONE"}`. Kronos then needs, reads and sends no management key. The contract-version header and all three endpoints stay required. An existing configuration without the choice is not valid, as before, so nothing is ever switched off silently | Some test environments are protected by the network. The guide names this risk and does not recommend it |
| 59 | Recommended official sustained settings: 1,500 pre-allocated and at most 4,000 virtual users. Required stays at least 1,500 | Owner's brief. Not yet proven under a full official load, which every page that shows the numbers says |
| 60 | One Integration Guide with 16 sections, each with an address, inside the portal. Its examples are read from the published contract and built by the Java code, and tests compare its field tables with the JSON Schema | A copy of the contract in words becomes outdated. A test finds it |
| 61 | Published Seed examples exist twice: shortened for reading, and complete with 50 users and 80 spaces. Every page and file says which one it shows | A shortened response looked valid, but Kronos would refuse it |
| 62 | Every setup step begins with the same four answers: what it is for, what you need, what your application must do, when it is finished | New users did not know why a step exists or whether it was done |
| 63 | **Phase 4.4, owner's brief:** `docs/status.md` holds only the current checkpoint. Results of approved phases are in `docs/verification-history.md`, unchanged | Every new session had to read the results of all phases to find the next task |
| 64 | Shared `.claude/settings.json`: refuses removal of Docker volumes and forced pushes, asks before a push, destructive Git commands and cloud tools, hides `.env` from the file tools, and allows nothing in advance | A safeguard for the usual spellings of these commands. No security boundary: scripts and other spellings pass |
| 65 | `/kronos-review` gives one order of work for checking, recording, committing and packing a checkpoint, and stops before the push. One small Node script checks for secrets and writes the archive with its checksum | These steps were repeated by hand, and one earlier archive has no checksum. Node is already needed for the frontend and the k6 tests |
| 66 | **Extensibility preparation, owner's brief:** "Kronos administrators define standardized benchmark projects. Each project defines its operations, scenarios and correctness requirements. Participants only configure how Kronos communicates with their application. Participants do not design their own official test scenarios." Parking Reservation stays the only project, and full generalization is deferred, see [architecture](architecture.md#generic-and-parking-parts) | A platform without a second project would be built on guesses |
| 67 | `ParkingBenchmark` in `core` is the only place of the official numbers, the price, the 80 spaces, the opening balance and the size of the trial. Recommended settings and limits of the runner stay in `Workloads`. A plain class: no interface, registry or file | They were in five classes, and the request preview had its own copies that could have drifted from the real run |
| 68 | `run-spec.json` and `result.json` carry an optional `benchmark` with ID and version, today `parking-reservation` version 1. Missing means version 1, and `schemaVersion` stays 1. It is not part of a participant configuration | Which rules judged a run cannot be found out later. A recovered result takes the definition of its own specification, not that of the newer worker |
| 69 | `shared/models/operations.ts` is the only place where the portal names the operations and the refusal reasons, with their texts, colours and properties. The cases of each API stay in `response-cases.ts` with words of their own. Nothing visible changed | Labels were repeated in four places and reasons in three. Presentation only: rules stay in Java |
| 70 | **Phase 7, owner's brief:** the shared deployment on Google Cloud, planned after the full qualification of Phase 6. Not started and not approved. Its requirements are in [cloud-requirements](cloud-requirements.md) | The phase had no description in the repository |

## Waiting for the mentor

Until these are approved, results that use them are marked `provisional`:
loss tolerance (proposed 1% per 10 s block) · backlog growth rule · request timeout (proposed 30 s, affects the score) ·
settlement wait · minimum financial evidence · status of paged space APIs.

**Launch spread of the race:** the time between the first and the last request is measured and reported in every race.
There is no limit for it and it does not change the verdict until the mentor decides on one.

Requirements before a shared cloud deployment are in [cloud-requirements](cloud-requirements.md).
