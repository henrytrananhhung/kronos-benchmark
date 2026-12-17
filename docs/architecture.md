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

The mock does not depend on `core`. If it did, it could pass because of shared code rather than because of the contract.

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

**Rules for new code:** loop over the operations of the benchmark, and use the constants in `ParkingBenchmark` only in parking rules. A check of a new kind
gets a verification class of its own and is not added to the parking classes. A component asks for a property of an operation,
such as `hasBoard` or `usesAmount`, instead of comparing its name. Check IDs are in stored results and never change.

**Adding an operation** takes an entry in `ParkingBenchmark` and one in `operations.ts`, its response cases, the schema and the guide for
participants, the counts and sentences that name three operations (trial page, setup), its verification rules, and a new version of
the definition. Planning, k6, metrics, run files, the mix fields, the
plan table and the reports follow without a change. `InventedOperationsTest` proves the Java part with two and four operations that
do not exist.

**Limits that remain:** a race has one operation, and it competes for the spaces. A new kind of value needs code in `BenchmarkOperation.Input`,
the planner, the variables and the Seed format. Presets, validation and portal read `ParkingBenchmark` directly, so a second project
also needs a way to choose between definitions. `--mix` takes the shares by position, and its help text names the parking operations.

**Deferred until a second project has a brief:** choosing a definition, refusal reasons per benchmark, generic Seed and Audit records, a
rule language, definitions loaded from files, API journeys with several steps, pages for administrators, and neutral names for
check groups. `VerificationOutputTest` and the plan fingerprints in `OperationPlannerTest` notice when such a change alters what
parking runs do today.

## Portal

- **The configuration text is the only state of the editor.** The forms and the JSON editor change the same text, so a
  field without a place in the forms is kept.
- **Previews come from the backend**, built by the same classes as in the worker. Angular never fills in a template, and
  nothing is sent to the participant.
- **The setup has five steps, and each has an address** (`/my-app/setup/<step>?app=<id>`), so a page can be reloaded. What
  is complete comes from the findings of the backend, never from a rule in Angular.
- **Pasted text becomes part of the configuration only when people confirm it.** Until then, it is in the browser tab.
- **`GET /api/integration-examples`** returns the calls and correct answers for Seed, Audit and Cleanup. The worker's own
  classes build the requests, and a test checks the answers against the schemas, so the guide cannot become outdated.
- **Workloads are planned in `core`.** `GET /api/workloads` and `POST /api/workloads/preview` return requirements, defaults,
  limits and the exact plan from the same classes that the worker uses. Angular calculates no operation counts.
- **`GET /api/runs/<id>/cases`** returns the response cases a run tested, only their meaning, so an older trial is never
  explained with the setup of today.
- **Starting a run writes a request file.** The worker service (`runner`, command `watch`) takes it and runs the same
  code as the command line. Cancelling is a file too.
- **Keys** are on a volume of their own. The portal can replace a key, but never returns it. A key counts only for the
  address it was entered for. With `managementAuth` `NONE`, worker and portal need no key, and the worker does not even
  read a stored one, so it cannot be sent by accident.
- **The Integration Guide is part of the portal** (`/my-app/guide/<section>`). Its messages come from the published examples,
  its requests from the code that the worker uses, its numbers from `GET /api/workloads`. `GET /api/contract` returns the
  contract files as a ZIP. An open configuration with unsaved changes stays open while somebody reads.
- **Reports show `result.json`.** Angular calculates no verdict and no percentile.
- The run page asks for the current step every two seconds. It shows no live numbers, because collecting them would
  disturb the measurement.

## A run

| Step | What happens | If it fails |
|---|---|---|
| Validate | Configuration, target address | Nothing starts |
| Lock | Take the worker lock, check that no k6 is alive, recover an unfinished batch | Refused |
| Seed | Write the batch marker, then create users page by page | Clean up, INCOMPLETE |
| Prepare | Build every request, check that all spaces are free | Clean up, INCOMPLETE |
| Execute | k6 sends the load | Continue with the evidence that exists |
| Audit | Wait until the application has settled, then read its facts | INCOMPLETE |
| Verify | Compare plan, records and audit | |
| Clean up | Always. Delete the marker only when the batch is confirmed empty | The application stays blocked |
| Login check | After the last execution: a few requests without a valid login, with a batch of their own | The check is INCOMPLETE. The verdict stays |
| Publish | Write `result.json` | |

## Locks and recovery

| File | Meaning |
|---|---|
| `state/worker.lock` | Held by the worker process for its whole life. Released by the operating system when the process ends |
| `state/load.lock` | Held by k6 itself for its whole life |
| `state/active-run.json` | Describes the current run. Information only, not a lock |
| `state/open-batches/<batch>.json` | Written before seeding, deleted after confirmed cleanup. Blocks new runs of that application |

- A new run or a recovery needs both locks. Nothing can override them: there is no force option, and the run's deadline
  is only a limit that the worker applies to itself.
- **No orphaned k6.** k6 gets a parent-death signal, Java is the container's main process, and k6 holds its own lock. The
  first two stop k6 quickly. The lock is the guarantee: while any k6 lives, no new run or recovery can start.

- **A dead worker loses nothing that was finished.** The next run or `recover` holds both locks, so every run without a
  result must be dead. After the cleanup, it combines the saved `execution.json` files into `result.json`. A violation
  that was already proven stays a FAIL.

## Constant load

- An arrival slot is a moment when an operation is due. An operation index is taken only when an operation starts, so a
  dropped slot never skips or repeats an operation.
- The warm-up shows when k6's arrival clock really started. From there, Java counts what was sent in every second.
- k6 runs one second longer than measured and stops at the last planned operation. After drops, a few operations follow
  the measured part: they are verified, but not counted as delivered load.

## Work that is finished later

An application may answer "accepted" and decide later. The audit then names the final outcome of each of these requests.

- **An entry counts only when it clearly belongs to the request** (`BackgroundWork`): the ID, the type, the user, and the space and
  amount where the audit names them. Everything else leaves the request open.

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
  of accepted, finished, unfinished and untimed operations, the open work at the end of the load, its growth and the settlement. It is
  missing when every answer was final. There is no limit for these times.
- **A result always appears.** If the numbers of an execution break the schema, they are left out, the run says so, and its verdict
  is at least INCOMPLETE. The checks stay.

## Files of a run

```
runs/<run-id>/
├── run-spec.json     what was requested, without credentials
├── status.json       current step, replaced atomically
├── result.json       the authoritative result
└── executions/<race | sustained-1, sustained-2, ... | trial>/
    ├── records.txt         one line per operation that k6 finished
    ├── summary.json        k6 totals
    ├── audit.json          facts reported by the application
    ├── verification.json   every check with its evidence
    └── execution.json      the finished part of result.json, saved before the batch marker is removed
```

`run-spec.json` and `result.json` name the benchmark, today `{"id": "parking-reservation", "version": "2"}`
(`ParkingBenchmark.DEFINITION`). The version increases when an operation, an official number or a correctness rule changes, not
with a release of Kronos, and results of different versions are not comparable. Files from before this was recorded have no such
field. They mean version 1 and are never rewritten. Participant configurations do not name it: they describe an application, and
a new field there would mark every earlier run as outdated.

Login data and prepared requests exist only in the worker's memory-backed `/run/kronos`.
