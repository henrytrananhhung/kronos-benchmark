# Walkthrough: the three demo modes in the portal

Made on 2026-12-17 by clicking through the pages, each time from the selection of the demo. All pictures are real.

| Mode | How the application answers | Application in the portal |
|---|---|---|
| Synchronous | Every response already contains the result | `demo`, with `mock`, which always runs |
| Asynchronous | Reservations and deposits are accepted first, the result follows later | `demo-async`, with `mock-async` |
| Hybrid | Reservations are accepted first. Deposits and refusals are answered at once | `demo-hybrid`, with `mock-hybrid` |

No import and no key: the portal loads the published example and stores the key itself.

## 1. Choose a demo

Open <http://localhost:8090>, **My App**. Under "Explore a working demo", choose a mode and press **Open the demo**. Nothing is sent.

![Synchronous](01-choose-demo.png)

The applications of the asynchronous and the hybrid demo do not start by themselves. The page shows the command, for the folder of the project.

![Asynchronous, with the command](02-choose-asynchronous.png)
![The demo is open](03-demo-opened.png)

If you forget it, no load is sent, and the trial page and Run Benchmark show the command again.

![Trial without the application](06-demo-not-running.png)
![Benchmark without the application](09-run-not-running.png)

## 2. Look at the responses and the ID

Step **Business APIs**, **Edit configuration** beside an API.

- **Responses: what they mean.** "Accepted, the result follows later" is the case that Kronos calls PENDING. With it, the immediate results
  are optional.
- **Reservation ID** or **Deposit ID.** It connects an accepted request with its result, so it is required there. `mock-async` uses both ways: a
  field of the response, and the unique request ID that Kronos sends.

| Synchronous | Asynchronous | Hybrid |
|---|---|---|
| ![](04-responses-sync.png) | ![](04-responses-async.png) | ![](04-responses-hybrid.png) |

![ID of a reservation](05-id-reservation.png)
![ID of a deposit](05-id-deposit.png)

## 3. Start a trial, then a benchmark

Step **Integration trial**, **Start the trial**. About half a minute. The table shows what your application really answered.

![Synchronous](07-trial-sync.png)
![Asynchronous](07-trial-async.png)
![Hybrid](07-trial-hybrid.png)

A hybrid trial of an earlier version does not record which refusals came at once, so the page says that they are not available:

![Trial of an earlier version](12-trial-of-an-older-version.png)

Then **Run Benchmark**, choose the application and a workload such as **Race**, and **Start benchmark**.

![Run Benchmark](08-run-benchmark.png)

## 4. Read the report

- **Operations:** the time until your HTTP answer.
- **Work that was accepted first and finished later:** the time until the work was really finished. Only when something was accepted for later.
- **Login check: not part of the result** is the last section.
- **Benchmark definition version** is in the line below the title. A result that does not name one shows version 1.

Reports of the race: [synchronous](10-report-sync.png), [asynchronous](10-report-async.png), [hybrid](10-report-hybrid.png), and
[an earlier run with version 1](11-version-1-old-report.png).

## The runs in these pictures

All PASS, login check PASS, definition version 2.

| Mode | Trial | Race | Race: 95% answered within | Race: 95% finished within |
|---|---|---|---|---|
| Synchronous | `20261217-143553-6d4c39` | `20261217-143623-ffbefe` | 53.9 ms | the same |
| Asynchronous | `20261217-143730-5bc199` | `20261217-143801-5cc8bc` | 229.2 ms | 727 ms |
| Hybrid | `20261217-143910-8b1b2f` | `20261217-143940-91db7b` | 192.4 ms | 690 ms |

A race lasts a moment on one laptop, so the times differ from run to run. They are no comparison of the modes.

Without their application, nothing was sent: `20261217-143329-3f4785` (trial) and `20261217-144258-b106cf` (race).
