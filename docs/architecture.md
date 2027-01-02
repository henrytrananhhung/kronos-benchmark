# Architecture

```
 Browser ─► PORTAL (Angular + Spring Boot) ───► kronos-secrets volume  (management keys)
               │ run request, cancel request
               ▼
        kronos-data volume  (configs · requests · state · runs)
               ▲ status, results
               │
            WORKER (Java CLI + k6, one image) ─── HTTP and JSON ──► PARTICIPANT APPLICATION
              seed · audit · cleanup  (Java)                        own language, database, cloud
              measured load           (k6)
```

In the shared deployment a third container, the **monitor** (the worker's image, command `monitor`), reads measurements from
Google Cloud after a run, see [Infrastructure monitoring](#infrastructure-monitoring), and the participants from the portal's
IAP policy, see [Participant access](#participant-access). Outside the VM, the **launcher** (same image, command `launcher`) starts it,
see [Starting the VM](#starting-the-vm). After a run, the VM itself puts a checked copy of the raw evidence into **Cloud Storage**, see
[Raw evidence](#raw-evidence-in-cloud-storage). The local version has none of this.

- **Java makes every decision.** It prepares all requests before the load and verifies afterwards.
- **k6 only sends, classifies and records.** It never talks to Java during the load.
- **Portal and worker share only files**, so the worker is complete without the portal.
- **The participant is a black box.** Kronos sees its HTTP answers and the facts it reports in the audit.

## Modules

```
contract (resources only)
   ▲                         ▲ tests only
core (plain Java)         mock-app
   ▲
worker, portal/backend ◄── HTTP ── portal/frontend
```

`core` is apart from `contract` because worker and portal share one request builder. The mock does not depend on `core`: it could then
pass because of shared code rather than because of the contract.

### Packages

| Module | Packages |
|---|---|
| `core` | By responsibility: `model` by subject, `json` (the one JSON setup, reading fields), `mapper` (configuration and seed answer), `resolver` (templates and their variables), `builder` (requests), `validator`, `money`, `storage` (files and their places), `security` (IAP's signed token), `exception` |
| `worker` | By the steps of a run: `cli`, `watch`, `run`, `plan`, `load`, `client`, `verify`, `result`, beside `state`, `lock`, `config`, `model`, `exception`, `monitoring` for the monitor and `launcher` for the page with Wake Up, which uses the Google client of `monitoring` |
| `mock-app` | By technical layer. No layer is divided, because parking is the only feature |
| `portal/backend` | By technical layer. The large ones, `dto`, `model` and `service`, are divided by feature: `application`, `run`, `monitoring`, `access` (sign-in, participants, administrators), `workload` and `integration` (preview, examples, contract, demo) |

**The layers** in `mock-app` and `portal/backend`:

| Package | Content |
|---|---|
| `controller` | HTTP endpoints |
| `service` | Business logic, and what only a service needs, such as `SharedResult` |
| `repository` | Reading and writing stored data, also its version (`DataSchema`) |
| `mapper` | MapStruct and the conversions that it uses |
| `dto` | Requests and answers of the HTTP API |
| `model` | Domain data, such as stored records and roles, what a service hands to other classes, and values that settings and answers share, such as `AuthMode` |
| `security` | Filters, security chains, and who may do what (`RunAccess`) |
| `config`, `exception` | Settings and beans; errors and their translation into answers |

**Layer first, feature second** ([decision 114](decisions.md#code-and-documents)). A layer is divided by feature only when it has
several features and is large; more than about ten classes is a guideline, not a limit. Small features and what several share stay
directly in the layer, such as `ApplicationService` in `service`.

In no module do two packages use each other, directly or in a circle. In `mock-app` and `portal/backend` neither do two layers, and
`PackagesTest` checks both there; nothing checks the circles in `core` and `worker`.

**A type that others use has a file of its own** ([decision 115](decisions.md#code-and-documents)): `RunState` and `RunStage` beside
`RunStatus`, `CheckRule` and `CheckStatus` beside `Check`. What is still nested is a detail of its class or a part of its document.

**The services of the portal** use each other in one direction: `service.run`, then `service.monitoring`, then `ApplicationService`.
A run start asks for its monitoring, and changes of access go through `RunService`, because they take the lock of a run start.
`service.integration` uses only `ApplicationService`.

**A further business specification of the mock** divides the layers by specification, such as `service.parking`, and gets settings and
a security chain of its own. All settings begin with `mock`: `MockProperties` reads the common ones, `ParkingProperties` those of
parking. One running mock serves one specification, because each has its own `/api/seed`.

## Generic and parking parts

Kronos has one benchmark project, Parking Reservation. This is where its rules are, so that a second project can be added
without searching for them. Nothing here is a plug-in system: a second project starts with a brief of the owner.

| Part | Generic | Only parking |
|---|---|---|
| Requirements | `BenchmarkDefinition` (ID and version in every run), `BenchmarkOperation(s)`, `OperationMix`, `OperationCounts`. Planning, recommended settings and limits in `Workloads` | `ParkingBenchmark` with the list of its operations; the names in `RejectionReason` |
| Load | All k6 scripts, `OperationPlanner` and `PlanWriter`, for any number of operations | The two values that an operation can need, a space and an amount, and how they are chosen |
| Run | Locks, cancellation, recovery, run files, cleanup | The check of a free board in `ExecutionRunner`, and `BoardReader` |
| Verification | `PerformanceVerifier`, `MetricsCalculator`, `Verifier.verdict`, and in `ReconciliationVerifier` the checks `records`, `settled` and `pending` | `ReservationVerifier`, `FinancialVerifier`, `Matcher`, `AuthenticationVerifier.noTrace`, and in `ReconciliationVerifier` the checks `audit-complete`, `operations-match` and `excluded-untouched` |
| Pages | Editors for requests, responses, fields and conditions, the JSON editor, the report tables | `shared/models/operations.ts` (names, texts and properties of the operations), the cases in `response-cases.ts`, the spaces board, the guide, sentences such as "three APIs" |
| Integration | Paths, login, placeholders, response rules, batches and pages | The records of Seed and the sections of Audit |

Two links between performance and parking are wanted: an answer counts as served when its refusal reason was expected
(`Attempt.servedCorrectly`), and PENDING work ends when the audit says so.

**Rules for new code:** loop over the operations of the benchmark, and use the constants in `ParkingBenchmark` only in parking rules.
A check of a new kind gets a verification class of its own and is not added to the parking classes. A component asks for a
property of an operation, such as `hasBoard` or `usesAmount`, instead of comparing its name. Check IDs are in stored results and
never change.

**Adding an operation** takes an entry in `ParkingBenchmark` and one in `operations.ts` (`OperationCatalogueTest` compares them), its
response cases, the schema and the guide for participants, the counts and sentences that name three operations (trial page, setup),
its verification rules, and a new version of the definition. The schema of the participant configuration names exactly the three
operations, so that participants get exact messages; `run-files.schema.json` accepts any name, and Java refuses unknown ones. Planning,
k6, metrics, run files, the mix fields, the plan table and the reports follow without a change. `InventedOperationsTest` proves the
Java part with two and four operations that do not exist.

**Limits that remain:** a race has one operation, and it competes for the spaces. A new kind of value needs code in `OperationInput`, the
planner, the variables and the Seed format. Presets, validation and portal read `ParkingBenchmark` directly, so a second project
also needs a way to choose between definitions. `--mix` takes the shares by position, and its help text names the parking operations.

**Deferred until a second project has a brief:** choosing a definition, choosing the specification that a mock serves, refusal
reasons per benchmark, generic Seed and Audit records, a rule language, definitions loaded from files, API journeys with several
steps, pages for administrators, and neutral names for check groups. `VerificationOutputTest` and the plan fingerprints in
`OperationPlannerTest` notice when such a change alters what parking runs do today.

## Portal

- **The configuration text is the only state of the editor.** The forms and the JSON editor change the same text, so a
  field without a place in the forms is kept.
- **Previews come from the backend**, built by the same classes as in the worker. Angular never fills in a template, and
  nothing is sent to the participant.
- **The setup has five steps, and each has an address** (`/my-app/setup/<step>?app=<id>`), so a page can be reloaded. What
  is complete comes from the findings of the backend, never from a rule in Angular.
- **Pasted text becomes part of the configuration only when people confirm it.** Until then, it is in the browser tab.
- **Workloads are planned in `core`.** `GET /api/workloads` and `POST /api/workloads/preview` return requirements, defaults,
  limits and the exact plan from the same classes that the worker uses. Angular calculates no operation counts.
- **`GET /api/runs/<id>/cases`** returns the response cases a run tested, only their meaning, so an older trial is never
  explained with the setup of today. The trial page lists a case that did not occur as not tested, and a number that the stored
  result cannot tell apart as "not available", never as a guess.
- **Starting a run writes a request file.** The worker service (`runner`, command `watch`) takes it and runs the same
  code as the command line. Cancelling and cleaning up are files too. Between runs it holds no lock, so the command line stays usable.
- **Run state is read from files**, so it survives reloads, closed browsers and restarts: the run's `status.json`, the
  worker's heartbeat (`state/heartbeat.json`, every 5 s) and the batch markers. A queued or running run whose heartbeat
  is older than 20 s is shown as "Worker not responding". Times come from the plan (warm-up and measured seconds), never
  from live measurements.
- **Test data has a state of its own, apart from the verdict:** KEPT, CLEANING (request file waiting), FAILED (the marker
  has a problem), LEFTOVER (not kept on purpose) or CLEAN. `GET /api/runs/in-the-way?applicationId=` lists what a start
  of that application would remove; `POST /api/runs/<id>/cleanup` asks for the cleanup. A start that does not name every
  kept batch in the way is answered 409 `PENDING_CLEANUP`. The application ID and Base URL shown for a run come from the
  configuration of that run.
- **A click on a tab shows at once.** The code of Run Benchmark and Reports is loaded in advance, after the first page. Both paint
  their heading, then the last lists that the browser has read (`core/services/latest.ts`), and ask again at every visit. What is
  remembered is only shown: nothing starts before this visit has its own list, because the setup, an approval or a role may have
  changed.
- **Reports draws the newest 50 runs, and 50 more with each click,** because drawing many of them takes long. The browser has
  every run that the person may see, so filters and search work there, cover those that are not drawn yet, and ask the portal
  nothing. The time range is the start of a run in the time zone of the browser, like every time on the page, in whole days, or in
  whole minutes where a time is typed. The filters are in the address of the page and of a report opened from it, so a reload and a
  bookmark keep them; `ReportFilters` keeps them while another page is open. Whether a custom benchmark was a race comes from the
  workloads that the worker planned (`shape` of a run), not from its text. Where several people use Kronos, the owners to choose
  from are those of the runs that the portal has sent, so nobody is named whose reports the person may not see. The chosen owner is
  an e-mail address, and Kronos has no other name for a person, so it is the one filter that no address holds: the session storage
  of the browser tab keeps it for a reload, and only for the person who chose it. Reports asks who is signed in together with each
  new list, so the choice is gone within seconds when somebody signs in with another account, also in another tab.
- **The portal compresses its answers itself** (`server.compression`), because nothing in front of it does, also not in the cloud.
- **Every page load gets the version that runs, also after a deployment or a rollback.** No browser keeps the entry page
  (`WebConfiguration`), because it names the files of one release. Those may be kept: a changed file gets another name. A page
  that was open before and needs code that is gone says so and offers "Load the current version". Nothing reloads by itself,
  because that could lose a setup that is not saved, and repeat forever.
- **Keys** are on a volume of their own. The portal can replace a key, but never returns it. A key counts only for the
  address it was entered for. With `managementAuth` `NONE`, worker and portal need no key, and the worker does not even
  read a stored one, so it cannot be sent by accident.
- **The Integration Guide is part of the portal** (`/my-app/guide/<section>`) and cannot become outdated: its messages are the
  published examples, which a test checks against the schemas, its requests come from the worker's own classes
  (`GET /api/integration-examples`), its numbers from `GET /api/workloads`. `GET /api/contract` returns the contract as a ZIP.
- **What goes wrong and why has one source,** `troubleshooting.json` in the frontend: for the page Troubleshooting, for the hints of a
  trial, and for `docs/troubleshooting.md` in the documentation to download, which the backend writes from it.
- **The documentation to download** (`GET /api/documentation`) is the guides for participants and the contract, from the
  resources of the program, so it always fits the version that runs. The Gradle task `participantGuides` prepares the guides once,
  for the download and for the plugin: a link to a document that participants do not get becomes plain text. `deploy.sh`
  therefore counts these two files among the sources of the images. Nothing else of `docs/` is in an image.
- **Links to the guide open a new tab,** because a pasted text, a filter or an open dialog has no place in a store.
- **Who is asking** (`IdentityFilter`): locally nobody logs in, and the one person is the administrator `local`. In the cloud
  (`KRONOS_AUTH_MODE=IAP`) the portal checks the token of Identity-Aware Proxy itself, then whether the person is an
  administrator (`access.json`) or a participant ([Participant access](#participant-access)); `GET /api/me` tells the page.
  Only the health check needs no token. See [infra/gcp](../infra/gcp/README.md#security).
- **Who owns what** (decision 102) is in `owners/`, written only by the portal: `applications/<id>.json` (stays after the
  application is deleted, so the ID stays reserved), `runs/<run>.json` (owner, who started it, `PRIVATE` or `SHARED`, and
  when an administrator deleted the report) and `targets.json` (approved destinations). Data without an owner belongs to the
  administrators. Whatever adds files to a finished run later must skip a run that is marked as deleted.
- **A shared report** is a reduced copy of `result.json`, made for each request from a list of permitted fields
  (`SharedResult`): no address, batch ID, offender, quoted answer or evidence.
- **Application roles:** `owners/applications/<id>.json` holds the owner, `grants` (Runner or Viewer per person), `everyone` (the
  role of all registered participants, if shared with them) and `excluded`. `RunAccess` is the one place that turns them into
  the rights of [decision 106](decisions.md#shared-deployment), always from today's role, so a grant covers all runs and a
  revocation ends them all. Roles count only in IAP mode; locally the one person is the administrator. Grant and revoke take
  the same lock as a start, and each change is appended to `audit/portal-YYYY-MM.jsonl`.
- **Data schema** (decision 106): `owners/schema.json` records the version of the ownership files. At start the portal migrates
  older files and refuses data newer than it knows, so an older release cannot read newer access rules more loosely.
- **The busy state** (`GET /api/worker`) adds `busyWith`, the active run or else the oldest waiting one, only for whoever
  has a role on its application or started it; `startedBy` in it only for owners and administrators. Everybody else gets `busy`
  alone. The pages poll it and reload their data when the run has ended.
- **Updates never interrupt a run.** An administrator's `state/maintenance.json` makes the portal refuse starts and cleanups
  (503 `MAINTENANCE`); the deploy waits until no request file is left and nobody holds `load.lock`.
- **Stop** (`/admin/stop`, decision 112, only in the cloud): the portal leaves an empty file, `platform/stop-request`, and waits up
  to 10 s for the VM's `platform/stop-answer.json`. Without an answer it takes the request back. Whoever deletes the file decides,
  so a request never works later. What the VM does is in [Stopping the VM](#stopping-the-vm).
- **The evidence of a run** is one ZIP, built at each download from the files of the run. In the shared deployment the raw files may be in
  Cloud Storage: then the portal leaves a request and waits for the VM, see [below](#raw-evidence-in-cloud-storage).
- **Reports show `result.json`** with the version of the benchmark definition that judged it, and mark each run as official, not
  official or custom. Angular calculates no verdict and no percentile. A measurement gets its name by its ID
  (`metric-labels.ts`), and the stored label only when the ID is unknown, so reports of every age use the same words. The stored text
  of a check stays as it is, except for its numbers and for the cause that older results name for a shortfall of the load
  (`check-text.ts`, decision 121). A resource is shown because somebody named it for the monitoring, never because Kronos expects it.
- **The browser prints a report,** also as a PDF, with the same four parts and everything that the page holds: details are open, each
  check stands once, in the appendix, and the appendix begins on a page of its own. The rules are in `_print.scss` and in the
  styles of the components. Paper has no scroll bar: a table that is wider than a page would lose its last columns, so the minutes
  of a long load are divided among several tables.
- The run page asks for the current step every two seconds. It shows no live numbers, because collecting them would
  disturb the measurement.

## Participant access

Decision 107. Entry needs both: IAP lets the person through, and Kronos knows them as administrator or participant.

```
PORTAL ─► data/access/requests ─► MONITOR ─► metadata server, then the IAP policy of the portal (get, set with etag)
   ▲                                  │
   └────── data/access/state ◄────────┘   participants.json, changes/<id>.json, audit-YYYY-MM.jsonl, heartbeat.json
```

- **Administrators** come from `KRONOS_ADMINS` in the deployment configuration, which `kronosctl admins` writes to
  `access.json`. Nothing in the portal changes them.
- **Participants** are the `user:` members of the unconditional `roles/iap.httpsResourceAccessor` binding on the portal's
  IAP policy, minus administrators, in the domains of `KRONOS_PARTICIPANT_DOMAINS`. Groups, conditional grants, service
  accounts and other domains are listed as *granted outside Kronos* and never admitted or changed.
- **The monitor reads, and changes only when asked.** Every 60 s, and after each change, it writes `participants.json`.
  Admin → Access writes a request (actor from the verified token); the monitor refuses it when it is older than 10 minutes,
  when the actor is no longer an administrator, when `KRONOS_ACCESS_CHANGES` is not `enabled`, or before the switch.
  It edits only `user:` members of that binding, keeps every other binding, condition and setting, writes with the etag,
  reads again after a conflict (at most 5 tries), and on a refusal of the whole change applies the addresses one by one.
  Every reading compares the etag with the last one Kronos read or wrote; a difference is recorded as
  `CHANGED_OUTSIDE_KRONOS`, also when it happened while a change of Kronos waited.
- **Its own thread** with its own heartbeat: a failing or slow IAP call never delays measurements, and the container's
  health check stays on the measurement heartbeat.
- **Age of the list:** up to 5 minutes, everything works; 5 to 15 minutes, participants still enter but changes and
  approvals wait (503 `ACCESS_STATE_STALE`); older or missing, only administrators enter. A pending removal refuses the
  person at once; IAP follows within minutes.
- **An installation that still lists participants in `access.json`** admits exactly those people, and nobody changes the policy
  through Kronos (409 `PARTICIPANTS_IN_ACCESS_FILE`), until the [switch](../infra/gcp/README.md#migrating-an-older-installation).
- **Locally** there are no participants; the access page says so. The audit page shows the portal's and the monitor's
  audit together.

## Infrastructure monitoring

Supporting evidence (decision 104), **required for official runs** on a Kronos with monitoring (decision 108).

```
PORTAL ─► data/monitoring/requests ─► MONITOR ─► metadata server, then Monitoring, Cloud Run Admin, SQL Admin, Redis API
   ▲                                     │
   └────── data/monitoring/results ◄─────┘
```

- **The portal decides, the monitor reads.** `MonitoringService` keeps the settings (`owners/monitoring/<application>.json`)
  and the approvals (`owners/projects.json`). At a start it writes a request with a copy of the target. When the run has
  ended, it adds the load times of each execution from `result.json`. The worker and the run files know nothing about it.
- **The monitor sees only these two folders:** requests read-only, results read-write. What else separates it:
  [infra/gcp](../infra/gcp/README.md#security). Both sides check every name against strict patterns, because it becomes part of a filter
  or an address.
- **A collection:** the configuration is read when the request appears (normally before the load) and again after it. The
  first attempt is 7 minutes after the end of the load, because Google publishes up to 4 minutes late. It is repeated
  every 2 minutes, at most 10 times, while an essential value is not visible yet. What is open when the monitor stops
  goes on after its next start.
- **A token per request** (a random ID) belongs to each result. "Collect again", "Turn off" and a withdrawn approval write a new one, so the
  portal ignores an older answer. "Collect again" keeps values that a worse attempt cannot read again.
- **A deleted report** loses its request and result. The monitor deletes every result without a request, so nothing comes back.
- **Measurement window:** `timing` in `result.json` has the start and end of the load and of its measured part. Metrics are
  read from 3 minutes before to 3 minutes after it, as one value per minute; what they mean is in
  [workloads](workloads.md#evidence-about-causes).
- **What a value is:** Configured, Observed (measured by Google), Derived (calculated from it) or Estimated (a percentile
  from merged buckets). A missing value has a reason: not yet visible, no permission, not found, no data, API disabled, error.
- **Who sees what:** owner and administrators change the settings. Everybody with a role on the application sees the
  resources with their names (decision 106). The published `SHARED` copy, and who started a run without a role any more,
  get a reduced form with "Cloud Run service 1" instead of names. The evidence ZIP contains `infrastructure.json`.
- **Adding another service** takes one `ResourceCollector`, one `ResourceType` and its fields in the dialog.
  `ResourceType.required` says whether official runs need it; the portal, the monitor and the worker read it from there.

### Required monitoring and the official record (decision 108)

- **Where the application runs** (`owners/hosting/<application>.json`, portal only): `GOOGLE_CLOUD` (Cloud Run, with Cloud
  SQL and Memorystore for Redis; limits 5, 3 and 2), `GOOGLE_CLOUD_UNSUPPORTED` (official runs refused: "not supported for
  GKE yet") or `OUTSIDE_GOOGLE_CLOUD` (an administrator confirms it; no evidence is possible). The file also holds what the
  owner marked as *not part of the application*, and the owner's confirmation, which counts only for the exact settings
  and marks it saw.
- **Ready for official runs** (`OfficialReadiness`, one answer for the dialog, the start page and the start): for
  `GOOGLE_CLOUD` the approved project, at least one Cloud Run service and one Cloud SQL instance, an access check of the
  current settings at most 60 minutes old in which both kinds could be listed and read and every service and instance of
  them that Google lists is named or marked, every Cloud SQL instance that a named service connects to named and in the
  same project, the confirmation, and a monitor that gave a sign of life within 5 minutes.
- **Memorystore for Redis is optional:** the monitor does not look for instances. A named one is checked and measured; when
  that fails, the dialog, the start page and the report only warn.
- **What a start needs** (`GET /api/runs/readiness`, decision 116): `StartChecks` lists every condition with its state, the
  reasons and who can fix it. `MISSING`, `INVALID` and `WAITING` block; `READY`, `WARNING` and `OPTIONAL` do not.
  `RunService.start` runs the same checks and refuses with the codes it always had. A viewer gets only the condition `ROLE`.
  A runner reads the names of the application's own resources, but only that others in the project are not assigned.
- **Renewing the access check** (decision 119): `accessCheck` in that answer says whether a check is needed, when Google was read
  last and for how long that counts. `GET` only reads. When it is needed, the start page sends `POST /api/runs/readiness`, which owners,
  administrators and runners may do. `OfficialReadiness.mayCheckAgain` decides: no usable answer, or a failure at least 30 seconds
  old, in an approved project, with a running monitor and no check under way. The request has a new token, so an answer for
  earlier settings never counts. While it runs, `ACCESS_CHECK` is `WAITING` and speaks for the unchecked kinds. The page and its window
  "Show what is missing" share one state. A page that says "ready" asks again only when the check behind it expires, and only
  while it is visible.
- **Preflight:** `RunService.start` asks `MonitoringService.evidence` last, before anything is written. Not ready: 409
  `MONITORING_NOT_READY` and no run exists. The decision (`required`, `basis`, and `kinds`, the kinds of resources that the
  run needs) goes into the run's ownership file and never changes. Only when evidence is required, `request.json` carries
  `evidence: {required: true}` and the monitoring request `evidenceRequired`; other requests stay as before, so an older
  worker reads them.
- **Readiness gate:** while an evidence-required request has no load times, the monitor writes
  `results/readiness/<run>.json` every 60 s, ready only when every required resource and the computer of Kronos can be read for
  the request's current token. The worker waits up to 3 minutes for a ready answer at most 2 minutes old before Seed. Else
  the run is `NOT_STARTED` with `MONITORING_NOT_READY` and nothing is sent. An older worker refuses such a request by its
  schema; an older monitor never answers. Both fail closed. The configuration it reads for each answer goes into the run's
  monitoring result while the run runs: a new snapshot when something changed, otherwise only the moment (`readAgainAt`).
  Before each execution after the first, the worker waits up to 3 minutes for a ready answer taken after the previous
  load, so that each execution has a reading before and after it; without one it goes on, and the record shows the gap.
- **Evidence complete** (`OfficialRecords.gaps`): for every resource that the run needs by its own `kinds`, the computer of
  Kronos included, a configuration from before each execution's load and one from after it (a reading between two loads
  serves both); every essential measurement of every execution; for a constant load a value for every full minute of the
  measured load (zero is a value; the race is context only); generator samples of every execution. Missing evidence is asked
  for again every 6 hours for 7 days after the load, with a new token; until then it is `PENDING`.
- **The official record** is computed by the backend from the files at each request, never stored, and never changes
  `result.json`: `COMPLETE` (official, executed, evidence complete or not required; a valid FAIL counts),
  `EVIDENCE_PENDING`, `EVIDENCE_INCOMPLETE`, `NOT_EXECUTED` (ended before or during the load without every execution,
  never complete, also without required evidence), `NOT_OFFICIAL`, `NOT_ASSESSED` (no recorded decision: older runs and those of
  the command line). The report header shows it below the verdict, with reasons without names. A run without `kinds` was
  started before Redis became optional: every measured resource counts there, so its record stays what it was.

## A run

| Step | What happens | If it fails |
|---|---|---|
| Validate | Configuration, target address | Nothing starts |
| Lock | Take the worker lock, check that no k6 is alive, remove the batches in the way (below) | Refused |
| Seed | Write the batch marker, then create users page by page | Clean up, INCOMPLETE |
| Prepare | Build every request, check that all spaces are free | Clean up, INCOMPLETE |
| Execute | k6 sends the load | Continue with the evidence that exists |
| Audit | Wait until the application has settled, then read its facts | INCOMPLETE |
| Verify | Compare plan, records and audit | |
| Clean up | Between executions, and after a cancelled or failed execution. Delete the marker only when the batch is confirmed empty | The run stops. The batch stays open |
| Keep | The last execution keeps its batch for investigation: `cleanup.retained`, marker with `retained` | |
| Publish | Write `result.json`. The verdict does not depend on the cleanup | |
| Final cleanup | Only when a person asks, later: portal button or `recover`. Updates `cleanup` in `execution.json` and `result.json`, never the verdict | The marker gets `problem`; the batch stays open |

The login check (`AuthenticationRunner`, decisions 80 to 83) is not part of a run.

### Kept test data

- **The batches in the way** of a run are those of the same application ID and those of any application at the same
  Base URL (`BenchmarkRunner.inTheWay`). A kept batch is removed only when its ID is in `cleanUpFirst` of the run
  request, which the portal writes after "Clean up and start new benchmark". Without that consent the run is refused,
  and nothing is removed. A failed cleanup refuses the run too: nothing starts before every batch in the way is clean.
- **Each batch is cleaned up with the configuration it was created with.** Today's settings are a second chance only for
  the same application at the same address (decision 24).
- **Automatic recovery never touches kept data.** `watch` retries leftovers every 30 s (`Leftovers`), and skips
  `retained` markers; a dead run's result is completed without them.
- **A cleanup request is a file**, `requests/<run>.cleanup`, taken by `watch` between runs with both locks
  (`Maintenance.cleanUpRun`). A second click finds the same file. A failure is written to the marker (`problem`,
  `problemAt`) and the request is done; the next click tries again.
- Kept data holds no lock. Other applications at other addresses can run meanwhile.

## Locks and recovery

| File | Meaning |
|---|---|
| `state/worker.lock` | Held by the worker process for its whole life. Released by the operating system when the process ends |
| `state/load.lock` | Held by k6 itself for its whole life |
| `state/active-run.json` | Describes the current run. Information only, not a lock. A recovery removes that of a dead worker |
| `state/open-batches/<batch>.json` | Written before seeding, deleted after confirmed cleanup. Blocks new runs of that application and at that address. `retained`: kept on purpose; `problem`: why the last cleanup failed |

- A new run or a recovery needs both locks. Nothing can override them: there is no force option, and the run's deadline
  is only a limit that the worker applies to itself.
- **No orphaned k6.** k6 gets a parent-death signal, Java is the container's main process, and k6 holds its own lock. The
  first two stop k6 quickly. The lock is the guarantee: when a process dies, Linux can release its locks shortly before it ends the
  child processes, but while any k6 lives, no new run or recovery can start.
- **A dead worker loses nothing that was finished.** The next run or `recover` holds both locks, so every run without a
  result must be dead. After the cleanup, it combines the saved `execution.json` files into `result.json`. A violation
  that was already proven stays a FAIL.

### Stopping the VM

In the shared deployment, systemd sees `platform/stop-request` (`kronos-stop.path`, no timer) and runs `kronosctl stop-idle`:

1. **Look.** Delete the request, then search the data folder for [unfinished work](../infra/gcp/README.md#stop-in-the-portal). A file
   that cannot be read counts as unfinished.
2. **Lock.** Take `worker.lock` and `load.lock` and keep them until the VM is off, so no run, cleanup or recovery can begin. A lock
   that somebody holds, or that is missing, refuses the stop.
3. **Close.** Answer, and stop the portal, so nobody can ask for anything new.
4. **Look again.** What the portal accepted at the last moment is done first.
5. **Stop** the runner and the monitor, and switch the VM off.

When something is found or fails from step 3 on, `kronos-stop.service` runs `kronosctl up`: Kronos starts again, does the work, and
the answer says why. The first `kronosctl up` after a boot removes an old request, an old answer and the pause of a `deactivate`,
and only then starts to watch for the file.

### Starting the VM

The launcher (decision 113) is one page. It runs on Cloud Run, because it is needed while the portal is off.

- **Sign-in:** IAP lets in the accounts of the participants' domains. The launcher checks IAP's signed token itself, with the same
  `IapTokenVerifier` as the portal.
- **State:** it asks Google for the state of the VM, and whether the load balancer sees the portal as healthy. "On" with its buttons
  needs both. All open pages share one reading for 2 s. In a stop, the portal closes about 20 s before Google says that the VM stops.
  Until then the page says only what is known: the machine is on, and Kronos does not answer right now. After 2 minutes of that it is a
  problem.
- **Looking again:** the server makes the whole page, and a short script only loads it again: every 4 s while something changes, every
  30 s in a problem while somebody sees the page, and at once when somebody comes back to its tab. "On" and "off" ask nothing, except
  for 2 minutes after a visit to Stop, which is confirmed in another tab. The browser may run only this one script.
- **Start:** only a `POST` from the page itself counts. The launcher then reads the portal's IAP policy, and only somebody who holds the
  entry role as a `user:` without a condition goes on; when the policy cannot be read, nobody does. It starts the VM only when that is off
  and has no label `kronos-maintenance`. It handles one press at a time, so two people make one start.
- **After that** the VM runs `kronosctl up` as after every boot. Without a healthy portal 5 minutes later, the page says that Kronos does
  not answer.
- **It keeps no data.** Its log names who started Kronos, and Google's audit log gets the same as the reason of the request.

### Raw evidence in Cloud Storage

Only in the shared deployment, and only with `KRONOS_EVIDENCE` `copy` or `move` (decision 120). The prototype runs with `copy`, so
every original stays on the data disk. On one computer none of these files exists. `evidence.py` on the VM does the work, called by
`kronosctl`, as the user of the portal and only on its two processors:

| File in `data/evidence/` | Meaning |
|---|---|
| `archived/<run-id>.json` | Written by the VM: the files of the copy with size and SHA-256, its bucket and generation, until when the files stay on the disk (`keptUntil`), when they last came back from there (`restoredAt`), and the last problem |
| `requests/<run-id>` | Written by the portal: somebody waits for these files |
| `lock` | Archive and fetch never work at the same time; each holds it for one run |

- **Archive** (`kronos-evidence-archive.timer`): packs `records.txt` and `audit.json` of each finished run into
  `raw-evidence/<run-id>.zip`, never over an object that exists, reads the copy back and compares it, and only then writes the note.
  With `move` it deletes the files from the disk after `keptUntil`, when they are still those of the note and the copy is still there.
- **Fetch** (`kronos-evidence-fetch.path`): brings back what is missing, checks it, writes the new `keptUntil` and puts each file in its
  place in one step. It never creates the folder of a run.
- **A benchmark comes first.** The archive does nothing while a benchmark or a cleanup waits or runs, or Kronos is paused, and ends a
  transfer at once when that begins. Fetch stops only for load. Both read `/proc/locks` and never take `worker.lock` or `load.lock`:
  k6 would fail if its lock were taken for a moment.
- **Downloads at the same time** share one request, and only the last one who waits takes it back. The portal uses files on the disk only
  while `keptUntil` is more than an hour away, so none disappears during a download. It checks the person's rights before and after.
- **Only what is approved leaves the VM.** `deploy.sh` checks the bucket at each deployment and writes the approval into the
  configuration. `apply` and `rollback` note mode, bucket and approval on the boot disk, in `/var/lib/kronos/evidence-approved`. Without
  an approval, or when the two differ, as after a restored snapshot, files only come back. The VM itself cannot read the policies.
- **A lost or restored copy.** The note decides. A missing copy is made again, but only from files with its checksums. An object
  with another generation is read and compared first, and then the note gets its generation. Until then nothing leaves the disk.
- **One run never holds up the others.** A problem belongs to its run. Only after three runs in a row without an answer of Cloud
  Storage the rest waits for the next start. What costs no transfer or may well succeed is tried again then, the rest after 6 hours.
- **Deleted reports.** The mark of the deletion decides, never a missing folder. Fetch looks at it before each file, the portal deletes
  again what arrived at the last moment, and the next archive deletes the copy and the note.
- **An interruption at any point** leaves the files on the disk or a checked copy with its note. The next start goes on from there. What
  cannot be decided is a problem in the note, and nothing is deleted.

## Constant load

- An arrival slot is a moment when an operation is due. An operation index is taken only when an operation starts, so a
  dropped slot never skips or repeats an operation.
- The warm-up shows when k6's arrival clock really started. From there, Java counts what was sent in every second.
- k6 runs one second longer than measured, because it cuts off about 0.1 s with 4,000 virtual users without reporting it, and
  stops at the last planned operation. After drops, a few operations follow the measured part: they are verified, but not counted as
  delivered load.

## Work that is finished later

An application may answer "accepted" and decide later. The audit then names the final outcome of each of these requests.

- **An entry counts only when it clearly belongs to the request** (`BackgroundWork`): the ID, the type, the user, and the space and
  amount where the audit names them. Everything else leaves the request open. Reservations and deposits may use the same numbers as IDs.
  `reconciliation.operations-match` appears only when requests were accepted for later and the audit lists operations.

| The audit | Check | Status |
|---|---|---|
| Names another type, user, space or amount under the ID of a request | `reconciliation.operations-match` | FAIL: the application contradicts itself |
| Has different entries for one ID, or two requests got the same ID | `reconciliation.operations-match` | INCOMPLETE: nobody can say which is right |
| Names a completion before the request was sent or after everything was settled | `reconciliation.operations-match` | INCOMPLETE. The outcome counts, the time is not used |
| Does not mention a request | `reconciliation.pending` | INCOMPLETE |
| Says settled and names open operations, or never settles | `reconciliation.settled` | INCOMPLETE. Facts that came with "settled" are still checked |
| Has entries that belong to no accepted request | none | Only mentioned. They confirm nothing |

- **The load rules count open requests in both directions.** `performance.served`, `performance.keeps-pace` and
  `reservation.race-total` are FAIL only when they fail for every possible end of the open requests, and PASS only when they pass
  for every possible end. In between they are INCOMPLETE. A violation that other evidence proves stays a FAIL.
- **Clocks:** each audit status gives the time of the application. The status with the shortest round trip decides how far its clock is ahead,
  and half of that round trip is the uncertainty. Waiting is measured as elapsed time, not with a clock. A completion may lie up to one second
  before the request, because applications may store whole seconds; it then counts as the moment of sending.
- **Two kinds of latency.** `latency` is the time until the HTTP answer, for every operation. `metrics.completion` is the time from sending
  a request until the application had finished it, only for accepted operations and only with a usable time. It also has the numbers
  of accepted, finished, unfinished and untimed operations with their outcomes and refusal reasons, the open work at the end of the
  load, its growth and the settlement. It is missing when every answer was final. There is no limit for these times.
- **A result always appears.** If the numbers of an execution break the schema, they are left out, the run says so, and its verdict
  is at least INCOMPLETE. The checks stay.

## Files of a run

```
runs/<run-id>/
├── run-spec.json     what was requested, without credentials
├── status.json       current step, replaced atomically
├── result.json       the authoritative result, with the load times (`timing`) and the load generator of each execution
└── executions/<race | sustained-1, sustained-2, ... | trial>/
    ├── records.txt         one line per operation that k6 finished
    ├── summary.json        k6 totals
    ├── generator.json      the load generator in every second, see workloads
    ├── audit.json          facts reported by the application
    ├── verification.json   every check with its evidence
    └── execution.json      the finished part of result.json, saved before the batch marker is removed
```

With `KRONOS_EVIDENCE=move`, `records.txt` and `audit.json` of a finished run are only in Cloud Storage after a day
([rules](#raw-evidence-in-cloud-storage)). Nothing is ever added to this folder for that.

`run-spec.json` and `result.json` name the benchmark, today `{"id": "parking-reservation", "version": "4"}`
(`ParkingBenchmark.DEFINITION`). The version increases when an operation, an official number or a correctness rule changes, not
with a release of Kronos, and results of different versions are not comparable. A file without this field means version 1 and is
never rewritten. Participant configurations do not name it: they describe an application, and a new field there would mark every
earlier run as outdated.

Login data and prepared requests exist only in the worker's memory-backed `/run/kronos`.
