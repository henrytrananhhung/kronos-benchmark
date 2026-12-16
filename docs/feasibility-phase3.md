# Feasibility experiment, Phase 3

**Question:** can the design handle 270,000 prepared operations and 1,500 records per second? **Answer:** yes, on this
computer and against our own mock. This is not a qualification; that is Phase 6.

Measured on 2026-12-16: Windows 11, 16 threads, Docker 29.9.3 with 7.6 GB of memory, linux/amd64, k6 2.4.0. Generator and
application ran on the same computer, so the answer times say nothing about a real system.

## Results

| Question | Result |
|---|---|
| Java: prepare 270,000 operations | 0.9 to 1.0 s. Plan 19.2 MB, login data of 5,000 users 0.4 MB |
| Java: peak memory after preparing | 381 MB |
| k6: plan loading | 0.28 to 0.37 s more until the first operation |
| k6: memory for the plan | 108 to 176 MB more, at 1,000 and at 4,000 virtual users. It does not grow with their number |
| k6: memory for virtual users | About 0.5 GB for 1,000 and 2.1 GB for 4,000, without any plan. **This is the largest cost** |
| Recording 1,500 lines/s | 51.7 instead of 48.9 CPU seconds per minute (about 5%), no drops, no missing line |
| Complete run, 1,500/s for 180 s | 270,000 of 270,000 sent (189,000 / 54,000 / 27,000), 0 dropped, 270,029 of 270,029 records |
| Load on the generator | Peak 38.7% of the CPU, 2.2 GB of memory for k6 |
| Java: from the end of k6 to the cleanup | 1.2 s, with audit and verification |

Plan loading, two measurements each:

| Virtual users | Plan | First operation after | Peak memory |
|---|---|---|---|
| 1,000 | 1 line | 208 / 132 ms | 552 / 481 MB |
| 1,000 | 270,130 lines | 492 / 451 ms | 660 / 657 MB |
| 4,000 | 1 line | 404 / 371 ms | 2,147 / 2,158 MB |
| 4,000 | 270,130 lines | 683 / 736 ms | 2,288 / 2,300 MB |

The fallbacks (`csv.parse`, a JavaScript resolver) are not needed.

## Defects that the experiment found

1. **k6 cut off the end of the load.** It fixes the end of the test first, then activates the virtual users, and starts
   its arrival clock afterwards. With 4,000 users this takes about 0.1 s, so 154 of 270,000 operations were never sent,
   and k6 did not report them as dropped. One block missed the 1% rule and the run became INVALID.
   Now the measured part begins with the real arrival clock, k6 runs one second longer, and the plan ends the load.
   The rule itself is unchanged.
2. **Lost records of our own led to FAIL.** Two rules treated unknown requests as violations of the application. Now they
   report INCOMPLETE, and violations that are proven independently still lead to FAIL.

## Not measured

The official `sustained` preset (two executions), Java's memory during the verification, an application on another
computer, and slow answers at 1,500/s, which need many open requests at the same time.

## How to repeat

```bash
docker compose run --rm worker run --config /configs/standard-seed.json --preset trial \
  --rate 1500 --duration 180 --users 5000 --pre-allocated-vus 4000 --max-vus 4000
```

Plan loading was measured with a script that loads the same files and sends nothing, recording with a copy of the k6
scripts without the record line (`KRONOS_K6_DIR`), twice each.
