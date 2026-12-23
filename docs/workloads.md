# Workloads

Three kinds of benchmark exist. Java plans each of them (`Workloads`, `OperationMix`) with the official numbers in
`ParkingBenchmark`, and the portal shows the plan of the same code before the start.

| Category | Presets | What its result says |
|---|---|---|
| Integration trial | `trial` | Whether the setup works. No proof of performance, and not required before other runs |
| Official | `race`, `sustained`, `full` | The official result, with the settings written in it |
| Custom | `custom` | Whatever you want to find out. **Never official**, also when its numbers match an official benchmark |

Three kinds of numbers are kept apart: **requirements** of an official benchmark, **recommended** settings that you may
change, and **limits of the runner**, which protect the computer that sends the load and are no business rule.

## Integration trial

Always 50 users, 20 operations per second for 15 s, mix 70/20/10. For other numbers use `custom`.

## Official race

Everything is required: 1,000 distinct users, 1,000 virtual users, one reservation each, all launched together, 80 spaces,
one execution. Expected: 80 successes and 920 business refusals. The race is judged by what was stored: exactly 80
reservations, one per space, user and vehicle. How many users got a space or a business refusal is reported, not judged
(decision 103). The launch spread is recorded and not judged. First come, first served is never claimed as verified: the
application may order requests with locks, queues or the database, and Kronos's send times do not show that order, so it
needs a separate review of the application's design.

## How a result is judged

| Kind of finding | Checks | Effect on the verdict |
|---|---|---|
| Business correctness | `reservation.*`, `financial.*`, `reconciliation.*` | Decides: `FAIL` for a proven violation, `INCOMPLETE` for missing evidence. Also given per execution as `correctness` |
| Delivery by Kronos | `performance.load-delivered` | Sustained: `PASS` when the whole planned load was sent. A shortfall that k6 reports as dropped iterations is `REPORTED`: target, sent operations, delivered share (rounded down, never shown as 100%), the shortfall against the proposed 1% as a reference, and the short blocks of 10 seconds; it does not change the verdict, and "Workload target not reached" stands beside the result, in the key findings and in the execution's heading. `INVALID`, shown as **"Needs review"**, only when the evidence is unreliable: operations missing that the dropped iterations do not explain, or no summary of k6 (decision 105). Race: unchanged, every one of the 1,000 users must send |
| Request handling | `performance.served`, `performance.keeps-pace` | `REPORTED`, never changes the verdict: errors, missing answers, growing open work |

The words in the report: **Pass**, **Fail**, **Needs review** (`INVALID`: a limit of the workload or of the measurement must
be investigated; not a failure of the application, and the cause is not yet known), **Incomplete**, **Not verified**
(first come, first served, for an architectural review) and **Reported** (shown, not judged).

| | Original requirement | Proposed diagnostic reference, not approved |
|---|---|---|
| Workloads | Race: 1,000 users, 80 spaces. Sustained: 1,500 operations/s for 180 s, mix 70/20/10 | – |
| Business rules | The parking rules of the checks above | – |
| Delivery | The workload is sent as planned | 1% loss, named only to say how large a shortfall is; delivery overall, per 10 s block and per second is shown beside it |
| Requests | – | Request timeout 30 s; open work must not keep growing |
| Infrastructure | – | None: no limit for CPU, memory, instances or connections |

- Only requirements decide. The 1% and the rule for open work are **proposals** and decide nothing until the mentor
  approves them. Workload delivery is kept apart from business correctness: a known shortfall, such as 269,999 of 270,000
  with one dropped iteration, is shown and keeps the verdict, but the full target is never claimed. Known dropped
  iterations are told apart from missing or damaged measurement evidence; only the latter is "Needs review", which says
  that a person has to look first: it neither fails the application nor confirms its performance. Lost records are also
  judged by `reconciliation.records`.
- **Never a PASS for nothing:** when not one request of a planned operation was served correctly, `performance.served` is
  `INCOMPLETE`.
- A refusal such as "space taken" beside an error for the same space or user is `INCOMPLETE`, not `FAIL`. A negative closing
  balance is `FAIL`.
- The report starts with the key findings of every execution, then per execution: what needs attention, business
  correctness, the delivery of the workload and the performance of the application (counts, target and actual
  throughput, error rate, average, p50, p95, p99 per operation and overall, the first 10 seconds apart from the rest,
  delivery of the whole load, its lowest block of 10 seconds and its lowest second, without warm-up, Seed, Audit and
  Cleanup; for accepted-later work the answer and the completion apart), Google Cloud, the load generator, and the details.
  Results before definition version 3 show their own verdict, and an average they lack as "Not recorded". Results of
  version 3 keep their verdict: a run that a short block made `INVALID` stays so, shown as "Needs review".

## Evidence about causes

Recorded to find a cause, shown under "Infrastructure" in the report, and **never judged**: no limit for CPU, memory,
instances or connections exists (decision 104). Whether it is *complete* decides only the official record of a run, never
its verdict (decision 108, [architecture](architecture.md#infrastructure-monitoring)).

| Evidence | When | What it can say |
|---|---|---|
| Load generator (`generator.json`, `generator` in `result.json`) | Every run, also locally | Every second: processor and memory of the computer and of k6, network bytes, TCP segments sent again, failed connections, open connections. Per execution: the most virtual users and the kinds of requests without an answer (DNS, connection, TLS, timeout) |
| Load times (`timing`) | Every run | Start and end of the load and of its measured part, by the clock of Kronos |
| Cloud Run, Cloud SQL and Memorystore for Redis | Only in the shared deployment, when the owner set it up and the project is approved; required for official runs there | Configuration before and after each execution's load; use per minute |
| The computer of Kronos as Google sees it | Every run in the shared deployment | Processor, network and packets dropped by Cloud NAT per minute |

- **The last entry of `generator.json` is shorter than a second:** it ends with k6. The burst of a race lies there. It has no
  memory of k6, and no processor share when it is shorter than 0.1 s, where Linux's steps of 10 ms would only be rounding.
- **Google has one value per minute.** The "Load average" uses only the minutes completely inside the measured load, the
  "Highest sampled minute" every minute that touches it; it is not an instantaneous peak. A race, or a trial, usually
  contains no full minute: then there is no average, and the highest minute also contains Seed and Audit. Only the load
  generator's values show the burst. Answers of each status class are also shown before, during and after the load, so that
  errors during Seed or warm-up are not taken for errors of the measured load.
- **Cloud NAT:** Google reports a real zero when nothing was dropped. A missing value is shown as missing, with its reason.
- **The report names a sign of a limit on the side of Kronos only from facts:** dropped operations although virtual users
  were free, packets dropped by Cloud NAT, or an error of k6 itself. "No sign" does not prove that there was none.
- Two high values at the same time make a cause likely. They do not prove it.

## Official sustained load

| Setting | Required | Recommended default |
|---|---|---|
| Operations per second | 1,500 | |
| Measured seconds | 180 | |
| Operations per execution | 270,000 | |
| Test users | 5,000 | |
| Pre-allocated virtual users | At least 1,500 | 1,500 |
| Largest number of virtual users | At least the pre-allocated number | 4,000 |
| Reservations | At least 70% | 70% |
| Space reads and deposits | The rest, together 100% | 20% and 10% |
| Executions | At least 1 | 1 at first; two independent executions recommended for reproducibility |

**The default numbers of virtual users are not proven yet.** The only run that sent all 270,000 operations, against the mock on
one laptop, used 4,000 from the start. k6 adds virtual users up to the largest number while it runs. If it is too slow,
operations are dropped: the report shows "Workload target not reached" with the size of the shortfall
([above](#how-a-result-is-judged)); then set a higher pre-allocated number.

Valid mixes are, for example, 70/15/15, 80/10/10, 90/5/5 and 100/0/0. `full` is the race, followed by these executions.

Executions run one after the other, each with fresh test data. Each has its own result. Nothing is averaged, and the worst
execution decides the overall result. **Do not rank applications that were measured with different settings.**

**Requirement, recommendation and preset are three things** (decision 105):

- *Original probation requirement:* 1,500 operations per second for 180 seconds: 270,000 operations.
- *Kronos's recommendation for reproducibility:* two independent executions of it, each with its own test data and result.
  A second execution shows whether the first was typical; it is no requirement.
- *What the official `sustained` preset runs:* one execution, unless the person who starts it sets another number (up to the
  runner's limit). `full` runs the race and then the same executions. The number stays configurable, and a run with one
  execution is as official as one with two.

## Custom

- **Race:** only the number of users. Each has one virtual user and one attempt. Expected: `min(users, 80)` successes and
  refusals for the rest, for example 30 → 30/0, 100 → 80/20, 500 → 80/420.
- **Constant load:** users, rate, seconds, virtual users, mix and executions. There is no smallest share of reservations:
  0/100/0 tests only the space reads. Defaults: 50 users, 20 per second, 15 s, 70/20/10, 1 execution.

## Limits of the local runner

5,000 users, 1,500 operations per second, 600 s, 270,000 operations per execution, 10,000 virtual users, 5 executions.

They come from measurements on one laptop (16 threads, 7.6 GB of memory for Docker) and say nothing about another computer.
**Virtual users cost the most memory:** k6 needs about 0.5 GB for 1,000 and 2.1 GB for 4,000, and the plan of 270,000
operations adds 0.1 to 0.2 GB, whatever their number. Choose the largest number of virtual users to fit the memory of the
computer that sends the load.

## How a mix becomes operations

1. The shares are reduced to their smallest group: 70/20/10 is 7 reservations, 2 reads and 1 deposit.
2. Every full group contains exactly these numbers, in an order that the random seed decides.
3. The operations left at the end are divided by the largest remainder. Equal remainders go to reservations first, then
   reads, then deposits. The three numbers always add up to the total: 200 operations with 33/33/34 are 66, 66 and 68.

A mix names every operation of the benchmark, `reserve`, `spaces` and `deposit`, in any order. Portal and worker refuse a
missing or unknown name, a fraction, a text, a share outside 0 to 100 and a total other than 100. The order in the benchmark
decides the plan, not the order in the request.

An operation with 0% is never planned. The same random seed gives the same plan, and plans with 70/20/10 are the same as
before Phase 4.2.

## Operations that are left out

- A check that needs an operation outside the mix is `NOT_APPLICABLE`, never `PASS`, and only while the audit is complete and
  shows no trace of that operation.
- "Operations outside the workload left no trace" fails when the audit has a reservation, charge or deposit that nobody
  asked for. Balances and isolation are always checked. The cleanup is reported apart and never changes the verdict
  (decision 100).
- An operation that was **planned but not sent** is something else: its checks stay, and the delivery rule reports it.

**Warm-up:** every execution first reads the parking spaces to open connections, also when the mix has no reads: once per
user in a race, 1,999 times in an official sustained load. These reads are not measured and not in the counts, and
the report says so when reads are outside the mix.

## Files written before Phase 4.2

They stay as they are. A missing mix means reservations only for a race and 70/20/10 for a constant load, the only
mixes at that time. The report says that the mix was not recorded.

## Command line

```bash
W="docker compose run --rm worker run --config /configs/standard-seed.json"
$W --preset trial
$W --preset race
$W --preset sustained                                          # 1 execution, 70/20/10, 1,500 to 4,000 virtual users
$W --preset sustained --executions 2 --mix 80,10,10 --pre-allocated-vus 3000 --max-vus 5000
$W --preset custom --shape race --users 100
$W --preset custom --shape sustained --users 60 --rate 25 --duration 10 --mix 0,100,0
```

`--mix` is reservations, space reads, deposits. A setting that the preset does not allow ends with exit code 2 before
anything is sent.

The management key comes from `KRONOS_MANAGEMENT_KEY` in `.env`, never from the command. A configuration with
`managementAuth` `NONE` needs no key and never sends one, also when one is set.
