# Scenarios before and after Phase 5

Made by `node worker/src/test/scenarios/scenarios.mjs --out <folder>` on 2026-12-17, with the same random seed. "Before" is the worker
of Phase 4.6 (`kronos-worker:before-phase5`), "after" is the worker of Phase 5. Both tested the same reference applications. Only rules with
FAIL or INCOMPLETE are named.

## Background work

| Scenario | Before | After |
|---|---|---|
| synchronous | PASS | the same |
| async | PASS | the same |
| hybrid | PASS | the same |
| async-race | PASS | the same |
| hybrid-race | PASS | the same |
| async-steady | PASS | the same |
| async-backlog | FAIL: `performance.keeps-pace` FAIL | the same |
| clock-ahead | PASS | the same |
| clock-behind | PASS | the same |
| busy-audit | **no result, RUNNING for ever** | PASS |
| no-audit | FAIL: `performance.served` FAIL, 17 rules INCOMPLETE, no usable audit | INCOMPLETE: 18 rules INCOMPLETE, no usable audit |
| no-audit-long | FAIL: `performance.served` FAIL, `performance.keeps-pace` FAIL, 17 rules INCOMPLETE, no usable audit | INCOMPLETE: 19 rules INCOMPLETE, no usable audit |
| work-never-ends | FAIL: `performance.served` FAIL, 17 rules INCOMPLETE, no usable audit | INCOMPLETE: 18 rules INCOMPLETE, no usable audit |
| lost-operation | INCOMPLETE: `reconciliation.pending` INCOMPLETE | the same |
| lost-operation-race | FAIL: `reservation.race-total` FAIL, `reconciliation.pending` INCOMPLETE | INCOMPLETE: `reservation.race-total` INCOMPLETE, `reconciliation.pending` INCOMPLETE |
| contradicting-operation | PASS | INCOMPLETE: `reconciliation.pending` INCOMPLETE, `reconciliation.operations-match` INCOMPLETE |
| contradicting-status | PASS | INCOMPLETE: `reconciliation.settled` INCOMPLETE |
| impossible-completion | PASS | INCOMPLETE: `reconciliation.operations-match` INCOMPLETE |
| wrong-type | PASS | FAIL: `reconciliation.operations-match` FAIL, `reconciliation.pending` INCOMPLETE |
| wrong-user | PASS | FAIL: `reconciliation.operations-match` FAIL, `reconciliation.pending` INCOMPLETE |
| double-booking-and-lost-operation | FAIL: `reservation.unique-space` FAIL, `reconciliation.pending` INCOMPLETE | the same |
| double-charge-and-contradicting-status | FAIL: `financial.one-charge` FAIL, `financial.charged-total` FAIL | FAIL: `financial.one-charge` FAIL, `financial.charged-total` FAIL, `reconciliation.settled` INCOMPLETE |
| lost-deposit | FAIL: `financial.deposits` FAIL | the same |

## Login check

The verdict of the run stays PASS in all of them. The worker before Phase 5 had no such check.

| Scenario | Login check | Reservations | Spaces | Deposits | Nothing left behind |
|---|---|---|---|---|---|
| synchronous | PASS | PASS | PASS | PASS | PASS |
| async | PASS | PASS | PASS | PASS | PASS |
| hybrid | PASS | PASS | PASS | PASS | PASS |
| no-login-check | FAIL | FAIL | FAIL | FAIL | FAIL |
| no-login-check-async | FAIL | FAIL | FAIL | FAIL | FAIL |
| token-not-checked | FAIL | PASS | FAIL | FAIL | FAIL |
| unclear-refusal | INCOMPLETE | INCOMPLETE | INCOMPLETE | INCOMPLETE | PASS |
| refused-but-stored | FAIL | PASS | PASS | PASS | FAIL |
| no-login | NOT_APPLICABLE | NOT_APPLICABLE | NOT_APPLICABLE | NOT_APPLICABLE | – |
