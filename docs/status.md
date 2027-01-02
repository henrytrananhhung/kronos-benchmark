# Status

Only what is open: the next work, what is not tested, and the current limitations. What exists is in
[architecture](architecture.md) and [infra/gcp](../infra/gcp/README.md), the reasons are in [decisions](decisions.md), and finished
work is in the Git history.

| | |
|---|---|
| **Next task** | The [open live checks](#open-live-checks-on-google-cloud), first those of [Stop](#stop) and [Wake Up](#wake-up), then those of roles, access and required monitoring. They need more people in a browser: a participant, a runner, a viewer and a test account |
| **Waiting for the owner** | The independent review of Stop and Wake Up ([decisions 112 and 113](decisions.md#shared-deployment)). How long the snapshots of deployments and by hand stay: today they have no end |
| **Not approved** | The full qualification, which needs a plan first. Giving the plugin to other teams. Changes in the parking project. Any wider permission for the monitor. Caching the list of runs in the portal. Raw evidence with [`move`](#raw-evidence-in-cloud-storage), which takes files off the disk ([decision 120](decisions.md#shared-deployment)). Letting runners clean up test data that somebody else has kept (106). More participants before the live checks have passed |

## Open live checks on Google Cloud

How to operate the platform: [infra/gcp](../infra/gcp/README.md).

### Needed first

- **A participant application that Kronos can reach:** a public `https://` address on port 443 with a valid certificate, which
  answers without a Google identity token, with Seed, Audit and Cleanup, and its configuration JSON.
- **The parking application** in `parking-project-demo-2026` runs only while its owner has started it.
- **Only Kronos should reach Seed, Audit and Cleanup** of a participant application. Either the application asks for a management key, or a
  load balancer with Cloud Armor admits only the egress address that `smoke.sh` prints (about $23 a month while it exists).
- **A test account** of the organization that is neither administrator nor participant, and a second participant.

### Stop

| Check | Passes when |
|---|---|
| Stop during a trial, and again right after it | Refused both times, with the reasons |
| Stop with the page with Wake Up open in another tab | That page goes from "on" over "stopping" to "off" by itself. After the next start Admin → Audit names the administrator |
| Stop as a participant | The page has no button |

### Wake Up

| Check | Passes when |
|---|---|
| Wake Up as a participant | "On" after about 2 minutes, and they can enter Kronos at once. Note the time |
| Wake Up with the test account, and with a participant who was just removed | Refused, the second within a few minutes |
| Two people press at once | One start |
| Label `kronos-maintenance` on the stopped VM | "Off for maintenance", and no button |
| Wake Up on a page that was left open for longer than the sign-in | One more sign-in at most, then the page. Google does not document what IAP does with the button's request |
| The page's Google account tries to stop the VM | Google refuses it |

### Roles, access and required monitoring

| Check | Passes when |
|---|---|
| Admin → Access with the test account | Added; enters after IAP's delay; removed; refused by Kronos at once. The monitor has not changed the live policy yet |
| Runner and viewer sign in through IAP | Each sees and may do what [decision 106](decisions.md#shared-deployment) says |
| Name a Redis instance without giving `roles/redis.viewer` | A warning and nothing else |
| Official run while monitoring is not ready | The start page lists everything that is missing, and nothing starts |
| Automatic renewal of the access check ([decision 119](decisions.md#shared-deployment)) as a runner. As an administrator it works, also behind the real sign-in and with the real Google | With a check older than 60 minutes, a runner opens an official benchmark: "Kronos is checking the access", then ready within about 20 seconds, without the owner and without a reload. An open window "Show what is missing" follows by itself |
| Google's own answers | The text for a disabled API, and the names and values of the Redis measurements |

### Ownership and targets

| Check | Passes when |
|---|---|
| Isolation, two accounts | The participant sees no application, report or run ID of the administrator, and under "Owner" in the filters of Reports only owners of reports in their list; a copied report address says that it does not exist; the administrator's application ID is refused as taken; a save in an outdated tab is refused. After a sign-in with the other account in a second tab, a Reports page that is still open shows the runs of that account within seconds, and no longer the owner that was chosen before |
| Target approval | The start is refused until the administrator has approved the destination; with another address it waits again |
| First run by a participant at an approved target, one trial through Cloud NAT | All requests sent, 0 dropped, no technical error; Seed and Audit work. A FAIL that the application deserves also passes |
| One benchmark at a time | While it runs, nobody else can start one; without a role on the application a person learns only "busy" |
| Cleanup and deletion | No deletion while test data is kept; the participant's cleanup ends CLEAN; only the administrator can delete the report |
| Published report | A second participant sees no address, batch ID or evidence; private again, it is gone for them |
| `deactivate`, then `reactivate` | Owners, approvals and reports are still there |
| Application sharing | A person with the role Runner starts a trial; the setup's Step 5 updates after an approval without a reload |

### Infrastructure measurements, in this order

| Step | Passes when |
|---|---|
| Enter project, service and instance in the dialog; the administrator approves the project | "Check access" is not possible before the approval |
| "Check access" before the roles are given | Says "no permission" for every resource |
| Compare a collected report with Metrics Explorer | Requests, instances and database CPU of one minute agree |
| Publish that report | No resource names in page and JSON for a second account without a role |
| `deactivate` while a collection is pending, then `reactivate` | deactivate names it; the collection ends afterwards |
| `participant-access.sh revoke`, "Collect again" | Says "no permission"; values from before stay |

### Raw evidence in Cloud Storage

It runs with `copy`: everything stays on the disk, and the bucket holds a checked copy. How:
[infra/gcp](../infra/gcp/README.md#raw-evidence-in-cloud-storage).

| Check | Passes when |
|---|---|
| Put the raw files of one old run aside on the VM, without deleting them, and let two people download its evidence at once | Both get the complete ZIP |
| Download evidence as a runner and as a viewer, behind the real sign-in. So far only shown on a local copy | 403, and no request on the VM |
| Start a benchmark while files are being copied. So far only shown with a pause | The copy ends at once and goes on after the run; the run is as usual |
| Download evidence that is only in the bucket while a benchmark sends load, and again right after the load | The first waits, and then it is complete or says that it is not ready. The second is complete. Both stay below the 5 minutes of the load balancer |
| Delete the object of a test run whose files are on the disk, and restore it with `gcloud storage restore` before the next copy | It is compared and accepted, and `evidence-state` does not name it |

**Before `move` is approved,** separately:

- `backup.sh restore`, which has never been tried: reports, notes and objects fit together. Until `deploy.sh up` has run,
  `evidence-state` says "not approved on this VM" when the setting is another one.
- The snapshots without an end fit the time that Google keeps deleted objects. Either they get an end, or the owner accepts what an old
  one cannot bring back.

### The full official load

Not approved yet. One official Full run against an application that can take it. To record: dropped iterations, packets dropped
by Cloud NAT, the load generator on the VM, whether the monitor disturbs the load, the wait between race and sustained load, and
the official record reaching `COMPLETE`. It does not qualify the recommended 1,500 to 4,000 virtual users; that is part of the
full qualification.

## Not tested

- **On Google Cloud,** besides the open live checks: `deploy.sh rollback`, `teardown.sh`, Cloud Run scaling in `platform.sh`, and the
  sign-out link.
- **Raw evidence in Cloud Storage** with files larger than those of an official sustained load.
- **Six scenarios of `worker/src/test/scenarios` since the packages of the backend changed:** `async-race`, `hybrid-race`,
  `lost-operation-race`, `async-steady`, `async-backlog` and `no-audit-long`, the ones with a race or a load of 3 minutes. The other
  19 ran as expected on built images. The HTTP status of an error without any answer, or with 429 or 503, has only been shown
  from tests and prepared results; 401 and 409 came from a real trial.
- The report page with measurements that come straight from Google. So far only with the values of one real run, taken from its
  printed report, and with prepared ones for Redis, several resources and missing values.
- Slow answers at the rate of the official `sustained` load, which need many open requests at once, and Java's memory during the
  verification of a full run.
- Applications of teams that finish work later; the asynchronous and hybrid ones are our own references.
- HTTP/2.
- Kronos on macOS, ARM64 or a real Linux host, and the local Kronos with an application on another computer.
- Browsers other than Chrome, screen readers, tablets and phones, and the printer dialog. The repository has no browser tests yet.

## Open acceptance criteria and decisions

- **Nobody who does not know Kronos has connected an application yet.** Scripts show that the pages work, not that a person
  understands them. This needs the owner or a teammate.
- **The mentor** decides on the limits listed in [decisions](decisions.md#waiting-for-the-mentor); until then every result is
  `provisional`.
- **The Landing Zone's** infrastructure code has not arrived. A move changes `config/kronos.env`. Open questions: will it own the
  project's IAM policy, the portal's IAP policy (then `KRONOS_ACCESS_CHANGES=disabled`), the administrators as a group, or
  the project itself? Groups instead of single participants would need a change in the monitor's access adapter.
- **What the shared deployment still lacks** is in [infra/gcp](../infra/gcp/README.md#not-built-yet).
- **No page shows everything that waits for an administrator.** My App shows a badge for a waiting target and a waiting project, but
  none for an application *outside Google Cloud*: its owner has to tell the administrator. Project approvals are not in the audit log.
- `gcloud` SSH on Windows sometimes ends with exit code 139. Not examined yet.

## Claude Code plugin

- **A release after 0.3.1 is due** ([decision 90](decisions.md#claude-code-plugin)) and not approved: the shipped integration guide and
  workloads now say that Cloud Run and Cloud SQL are required for official runs, that Redis is optional, how the report is built, when
  Kronos really calls Cleanup, where to look when something fails (sections 9 to 11), why first come, first served is not
  verified, and that Kronos renews the access check by itself. Until then, teams with the plugin read the older text. The portal's
  answers to the plugin did not change.
- **The acceptance with Claude Code** ran on 0.3.1 with `sync`, `async`, `hybrid`, `async-audit`, `variant` and
  `implement-lifecycle`: the last two before the last changes of the skills, and all of them before the types and the rule for
  `null` in section 5 of the integration guide and before the packages of the mock changed. No case has run against its current
  source.

### Before the plugin goes to other teams (not approved)

1. **A Mac and a tester:** install from GitHub, enter the two settings, run the integration cases with an import through the
   portal, update, uninstall, and check the path identity of decision 94 on a real Mac. So far only simulated on Linux.
2. **A teammate who does not know Kronos,** on their own application with only the plugin README, while the owner watches without
   helping. Success: the file is imported unchanged, and either the trial passes, or the missing capabilities are reported
   correctly and understood.
3. **Linux:** an install and a session on a real host, and Kronos with Docker Engine and a firewall, rootless Docker and Podman.
4. **Windows:** a Kronos session with the plugin installed from GitHub, the auto-update switch and the background update, an
   update during a running session, the interactive `/plugin` dialog, the approval dialogs as drawn in VS Code and the
   terminal, an install by another account.
5. **Decisions of the owner:** a license; whether the distribution repository stays public; the note about the listening address on
   Linux in the Integration Guide and the portal's guide.

### Known limitations of the plugin

What the protection does and does not do is in the [plugin README](../integration-kit/README.md#protection-while-a-kronos-command-runs).
Besides:

- A file can change between the guard's check and the tool's work. A configuration file with a development password is
  refused as a whole, so the team adds such settings itself.
- The guard works file by file: in Auto and accept-edits mode it does not see what changes inside a planned file.
- A refusal is inferred from a missing `PostToolUse`. If that hook does not run, an approved change is asked again.
- A `PermissionRequest` hook of the team that approves dialogs would also approve the plan.
- Keeping an existing management authentication, and asking before changing it, are instructions to Claude and not enforced.
- `/kronos:implement` needs an interactive session and was verified only on a copy of the mock, not on a real application. That
  the code it writes refuses every call when the key is missing was read, not run.
- It works only when installed from the marketplace named `kronos-benchmark`; another install is refused at the start.
- A fork started in a different folder that Claude Code files under the same name (it turns every character other than a
  letter or digit into `-`, so `a b` and `a-b`) would start unprotected. Not measured.
- The classification of capabilities is Claude's judgment; Kronos checks only the file.
- Tested with Claude Code 2.1.352 and the model Sonnet only; the wording of the VS Code extension's block (decision 97) is pinned to
  that version. A command sent with an `@terminal:` or `@browser` mention is refused. Accept-edits during a source change,
  `dontAsk`, `bypassPermissions` and plan mode are covered by unit tests only.
- Validation cannot reach a portal behind IAP: the team imports the file there instead. Over `https://` only that refusal was tried,
  never a validation.

## Known limitations

Integration and portal:

- Boards with several pages are not supported. Kronos stops before the load with a clear message.
- A pasted business request decides a connected Seed field by its own name (`user.data.car_id`). Only the JSON editor can
  change that name.
- A setup with a number that a browser would round cannot be duplicated or opened in the visual editor. It can be exported
  and imported.
- A sample answer is kept only in its browser tab.
- The trial page assigns a failed check to a likely step by its group. It says "probably".
- Pages poll at different intervals, so two open pages can show different stages for a few seconds. After a revocation
  a person's list keeps the application until the page is reloaded; a start from it is refused.
- Whoever goes from the progress of a running benchmark back to the form can press Start for up to 2 seconds, until the page has
  asked for the state of the worker. Such a start is refused.
- Kronos knows a person only by the e-mail address. So the filter "Owner" of Reports offers no display names, and a link or a bookmark
  never carries the chosen owner.
- **Reports reads and sends every run,** also those that it does not draw yet, and asks for all of them again every 5 seconds, so it
  gets slower with each run. My App and Run Benchmark read every run too, for the last results of the applications.

Runs and results:

- Without a login, Kronos cannot tell whether a business API should have one, and benchmarks do not test it.
- An application that refuses Seed while other reservations exist cannot be benchmarked again before its kept data is cleaned up.
- A run whose worker died shows RUNNING until a worker starts, the next run begins or `recover` completes it. A run that never
  started shows no application or workload in the history.
- The worker stores a request without a response as ended in the numbers of each second, and with its time, 0 ms when no
  connection was made, in the latencies. `result.json` does not say which requests never left Kronos; only `records.txt` has their
  error codes. The report marks these numbers ([workloads](workloads.md#how-a-result-is-judged)). Exact ones need a change of the
  worker, which is not decided.
- k6 counts dropped iterations over the whole test, warm-up included, so the share of a shortfall that they explain is an upper
  bound. Lost records are caught separately (`reconciliation.records`).
- Older results call a shortfall "a limit of the load generator", which their numbers do not show. The report leaves that out
  ([decision 121](decisions.md#portal)); their `result.json` and the downloads keep it.

Raw evidence in Cloud Storage:

- **A download whose files are only in the bucket** shows no progress, and the browser only says when it has failed. Trying again helps,
  because the files are on the disk then.
- **While a benchmark sends load, it could be cut off.** It may wait 4 minutes for the files, and the load balancer ends every request after
  5. Otherwise the evidence of an official sustained load comes back and is sent within seconds.
- **When it fails, the VM has been asked twice,** so the person waits twice as long. Probably the load balancer repeats the request after
  the 503; that is not proven. After a wait of 4 minutes the person would then see the load balancer's error instead of ours.
- When the files are not on the disk and their copy is gone or damaged, the evidence of that run cannot be downloaded at all. Its report
  and verdict stay.
- It is not proven that access to the bucket is restricted, and the monitor could technically reach it:
  [infra/gcp](../infra/gcp/README.md#security). The owner accepted that only within the limits of
  [decision 120](decisions.md#shared-deployment).
- Access that changes between two deployments is noticed only when somebody runs the check. Until then the VM goes on uploading.

Infrastructure measurements:

- Redis has no processor value.
- A configuration that changed and changed back within one load, or within a minute of the monitor's readings, is not seen.
- A database reached by address, or a resource in another project, cannot be detected; the owner's confirmation covers it.
- An API disabled in the Kronos project looks like one disabled in the participant's; `foundation.sh` enables all four.
- Runs of the command line are `NOT_ASSESSED`. What Google charges for the monitoring queries was not examined.

Local setup:

- The portal container holds the mock's key in a variable while the demo is switched on. `docker inspect` shows it to anyone who
  controls Docker on this computer.

## Cleanup on the owner's computer

Only the owner removes these leftovers of tests: the applications `kit-*`, `p5-*` and `p8-impl-*` in the local portal, and the volumes
`kronos-check_data` and `kronos-check_secrets`.
