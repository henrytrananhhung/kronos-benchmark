# Walkthrough: the three reference applications in the portal

Made on 2026-12-17 with the portal of Phase 5, by clicking through the pages. All pictures are real.

| Mode | Reference application | How it gets into the portal today |
|---|---|---|
| Synchronous | `mock`, always running | My App, "Open the demo". One click, the key is set |
| Asynchronous | `mock-async` | Start it once, import `contract/examples/mock-async.json`, enter the key |
| Hybrid: reservations that are accepted first, everything else answered at once | `mock-hybrid` | The same with `contract/examples/mock-hybrid.json` |

## 1. Start the two applications that are not running by default

In the folder of the project:

```bash
docker compose --profile async up -d --wait mock-async mock-hybrid
```

## 2. Load a mode

Open <http://localhost:8090> and choose **My App**.

- **Synchronous:** "Explore a working demo", **Open the demo**.
- **Asynchronous or hybrid:** "Import a configuration", **Choose a file**, and take `mock-async.json` or `mock-hybrid.json` from
  `contract/examples`. The step "Connection" opens. Under **Management key**, enter the value of `KRONOS_MANAGEMENT_KEY` from your file
  `.env`. Then **Continue: Test data**, which saves the application and the key.

![My App](01-my-app.png)
![The imported application needs its key](03-imported-enter-key.png)

Do this once for each. After that, they are under "Your applications".

![All modes saved](04-three-modes-saved.png)

## 3. Look at requests and responses

**My App**, **Open** beside the application, step **Business APIs**, **Edit configuration** beside an API.

- **Request: what Kronos sends to this API.** "Show the request that Kronos will send" shows the finished request.
- **Responses: what they mean.** One line for each case, with its status code.

![Request mapping](05-request-mapping.png)

## 4. PENDING and the ID that connects a request with its result

- **PENDING** is the case **"Accepted, the result follows later"** under "Responses: what they mean", with status 202. "All rules, in the
  order Kronos checks them" below shows every rule.
- **The ID** is the last section, **"Reservation ID"** or **"Deposit ID"**. `mock-async` uses both ways: a reservation has the field
  `requestId` of the response, a deposit has the unique request ID that Kronos sends.

![PENDING in the hybrid application](06-pending-and-all-rules-hybrid.png)
![ID of a reservation](08-correlation-reservation.png)
![ID of a deposit](09-correlation-deposit.png)

**Known error of this page:** it marks "Reserved" and "Space already taken" as "Needs your input", also when the application answers with
"Accepted" instead. Ignore it here. Do not add these cases: the setup is complete, as the steps on the left say.

![Wrong "2 to do"](07-responses-asynchronous-wrong-to-do.png)

## 5. Start a benchmark

1. A small trial first: step **Integration trial**, **Start the trial**. About half a minute.
2. Then **Run Benchmark**. Choose the application, choose a workload such as **Race**, **Start benchmark**.

![Choose the application](11-choose-application.png)
![Start a race](12-start-race.png)

**Known error of the trial page:** it lists "Accepted, the result follows later" under "Not tested: did not occur", although it did. The
report has the right numbers.

![Wrong "did not occur"](10-trial-wrong-not-tested.png)

## 6. Read the report

**Open report** after the run, or **Reports**.

- **Operations:** the time until your HTTP answer.
- **Work that was accepted first and finished later:** the time until the work was really finished. Only when something was accepted for later.

In this race, 95% were answered within 160.9 ms and finished within 658 ms:

![Two latencies](13-two-latencies.png)

The synchronous application has only the first table:

![One latency](14-synchronous-one-latency.png)

- **Login check: not part of the result** is the last section of every report.

![Login check](15-login-check.png)

## The runs in these pictures

| Mode | Trial | Official race |
|---|---|---|
| Synchronous | PASS `20261217-141307-264264` | PASS `20261217-141336-168958` |
| Asynchronous | PASS `20261217-141409-4aa098` | PASS `20261217-141439-1c8adf` |
| Hybrid | PASS `20261217-141514-6c840f` | PASS `20261217-141545-c1b758` |

The reports are still under Reports. The applications were removed afterwards, so that the steps can be repeated from the start. After
the import, earlier runs of the same application appear as "before the last change".
