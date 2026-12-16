# Architecture

```
 Browser ─► PORTAL (Angular + Spring Boot, Phase 4)
               │ run request, cancel request
               ▼
        kronos-data volume  (state · runs)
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
worker, portal/backend (Phase 4)
```

The mock does not depend on `core`. If it did, it could pass because of shared code rather than because of the contract.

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

## Files of a run

```
runs/<run-id>/
├── run-spec.json     what was requested, without credentials
├── status.json       current step, replaced atomically
├── result.json       the authoritative result
└── executions/<race | sustained-1 | sustained-2 | trial>/
    ├── records.txt         one line per operation that k6 finished
    ├── summary.json        k6 totals
    ├── audit.json          facts reported by the application
    ├── verification.json   every check with its evidence
    └── execution.json      the finished part of result.json, saved before the batch marker is removed
```

Login data and prepared requests exist only in the worker's memory-backed `/run/kronos`.
