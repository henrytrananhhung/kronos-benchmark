# Status

Only what is open: the next work, what is not tested, and the current limitations. What exists is in
[architecture](architecture.md) and [infra/gcp](../infra/gcp/README.md), the reasons are in [decisions](decisions.md), and finished
work is in the Git history.

| | |
|---|---|
| **Next task** | The [open live checks](#open-live-checks-on-google-cloud), first those of [Stop](#stop) and [Wake Up](#wake-up), then those of roles, access and required monitoring. They need people in a browser and, in part, a reachable participant application |
| **Waiting for the owner** | The independent review of Stop and Wake Up ([decisions 112 and 113](decisions.md#shared-deployment)) |
| **Not approved** | The full qualification, which needs a plan first. Giving the plugin to other teams. Changes in the parking project. Any wider permission for the monitor. Caching the list of runs in the portal. Creating the bucket for raw evidence and using it with `copy`, and after that, separately, `move` ([decision 120](decisions.md#shared-deployment)). Letting runners clean up test data that somebody else has kept (106). More participants before the live checks have passed |

## Open live checks on Google Cloud

How to operate the platform: [infra/gcp](../infra/gcp/README.md).

### Needed first

- **A participant application that Kronos can reach:** a public `https://` address on port 443 with a valid certificate, which
  answers without a Google identity token, with Seed, Audit and Cleanup, and its configuration JSON.
- **The parking application** in `parking-project-demo-2026` is not reachable yet. Its service `parking-reservation` accepts
  internal traffic only, and its database `parking-db` is stopped. Do not open it with `--ingress=all` alone: only Kronos may
  reach Seed and Cleanup. Recommended: a load balancer with Cloud Armor that admits only the egress address that `smoke.sh`
  prints (about $23 a month while it exists).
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
| Wake Up as an administrator and as a participant | "On" after about 2 minutes, and they can enter Kronos at once. Note the time |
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
| Hosting and confirmation | The owner of the application says where it runs and confirms Cloud Run and Cloud SQL. Without `roles/redis.viewer`, a named Redis instance gives a warning and nothing else |
| Official run | The start page lists everything that is missing while monitoring is not ready, and nothing starts; the readiness gate lets it start; the evidence is `PENDING`, then `COMPLETE` about 7 minutes after the load |
| Automatic renewal of the access check ([decision 119](decisions.md#shared-deployment)). **Completed: implementation and deployment.** Open is only this look behind the real sign-in, with the real Google; so far it was shown with stand-ins for both | With a check older than 60 minutes, a runner opens an official benchmark: "Kronos is checking the access", then ready within about 20 seconds, without the owner and without a reload. An open window "Show what is missing" follows by itself |
| Google's own answers | The text for a disabled API, and the names and values of the Redis measurements |

### Ownership and targets

| Check | Passes when |
|---|---|
| Administrator in a browser | My App, Run Benchmark and Reports open without errors |
| Isolation, two accounts | The participant sees no application, report or run ID of the administrator; a copied report address says that it does not exist; the administrator's application ID is refused as taken; a save in an outdated tab is refused |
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
| `participant-access.sh grant`, then "Check access" | Every resource can be read, at the latest after some minutes |
| One trial | The report shows Pending at once, then Collected about 7 minutes after the load. Requests, instances and database CPU of one minute agree with Metrics Explorer |
| Publish that report | No resource names in page and JSON for a second account without a role |
| `deactivate` while a collection is pending, then `reactivate` | deactivate names it; the collection ends afterwards |
| `participant-access.sh revoke`, "Collect again" | Says "no permission"; values from before stay |

### Raw evidence in Cloud Storage

Needs the owner's approval for the bucket, its role and a deployment with `copy`. How:
[infra/gcp](../infra/gcp/README.md#raw-evidence-in-cloud-storage). The order is fixed:

1. **Before any real evidence is uploaded:** who can reach the bucket is reviewed, also through the project, its folders and the
   organization, and the owner approves it in `kronos.env`. The scripts cannot read the organization's policy, so somebody who can has to
   look, or the owner writes an exception.
2. **With `copy`:** the real systemd units and the real operations in Cloud Storage have passed the checks below.
3. **Before `move` is approved,** separately: the snapshots of deployments and by hand, which have no end, fit the time that Google keeps
   deleted objects. Either they get an end, or the owner accepts what an old one cannot bring back.

| Check | Passes when |
|---|---|
| Before the first copy: `storage.sh`, then `evidence-bucket.sh copy` | Google accepts the four rights in a custom role, and there is no `FAIL`. Somebody who can read the organization's policy has looked at what the script names as `NOT VERIFIED`, and the owner accepts every account in its list. `deploy.sh up` refuses before the approval is set, and goes on with it |
| The units on the VM, after `platform.sh refresh` and after a restart | `kronos-evidence-archive.timer` and `kronos-evidence-fetch.path` are active, the services end without an error as the user 10001 on processors 0 and 1, and `gcloud` leaves nothing on the data disk |
| First copy | `evidence-state`: every finished run with raw files has a copy, sizes agree, 0 problems. The portal stays as fast as before |
| Put the raw files of one old run aside on the VM, without deleting them, and download its evidence | The files come back with the SHA-256 of the note. Note the time. Two people at once both get them |
| **The largest evidence that exists**, also of a full official run once there is one: download it while its files are only in the bucket, and once more while a benchmark has just sent load | The ZIP is complete. Note how long the files took to come back and how long the ZIP took to send: both together have to stay below the 5 minutes of the load balancer |
| The same as a runner or viewer | 403, and no request on the VM |
| One trial while files are being copied | The copy ends at once and goes on after the run; the trial is as usual |
| Delete the report of a test run | The next copy deletes its object, and it can be restored |
| With two test runs whose files are on the disk: delete the object of one. Delete that of the other too, and restore it with `gcloud storage restore` before the next copy | The first is copied again. The restored one is compared and accepted. `evidence-state` names neither |
| Stop, then Wake Up | The timer runs again; `kronosctl check` shows no FAIL |
| Before `move`: `backup.sh restore`, which has never been tried | Reports, notes and objects fit together. Until `deploy.sh up` has run, `evidence-state` says "not approved on this VM" when the setting is another one |

### The full official load

Not approved yet. One official Full run against an application that can take it. To record: dropped iterations, packets dropped
by Cloud NAT, the load generator on the VM, whether the monitor disturbs the load, the wait between race and sustained load, and
the official record reaching `COMPLETE`. It does not qualify the recommended 1,500 to 4,000 virtual users; that is part of the
full qualification.

## Not tested

- **On Google Cloud:** `deploy.sh rollback`, `backup.sh restore`, `teardown.sh`, Cloud Run scaling in `platform.sh`, the sign-out
  link, Cloud NAT under load, any official benchmark, Wake Up as a participant, and Stop during a real benchmark: on the VM only
  its locks and a pause were held by hand.
- **Raw evidence in Cloud Storage** has never run with a real bucket, a real `gcloud` upload or real systemd units: the checks of the
  scripts use stand-ins for `gcloud`, `systemctl` and Docker, with real files, locks and processes. Nor with files as large as those of
  a full official run.
- **Six scenarios of `worker/src/test/scenarios` since the packages of the backend changed:** `async-race`, `hybrid-race`,
  `lost-operation-race`, `async-steady`, `async-backlog` and `no-audit-long`, the ones with a race or a load of 3 minutes. The other
  19 ran as expected on built images. The HTTP status of an error without any answer, or with 429 or 503, has only been shown
  from tests and prepared results; 401 and 409 came from a real trial.
- The official `sustained` load at its full target, slow answers at that rate, which need many open requests at once, and Java's
  memory during the verification of a full run.
- Applications of teams that finish work later; the asynchronous and hybrid ones are our own references.
- HTTP/2, and an application whose certificate comes from a real public authority.
- macOS, ARM64, a real Linux host, and an application on another computer.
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
- **Snapshots of deployments and by hand have no end.** The owner decides how long they stay, at the latest before
  [`move`](#raw-evidence-in-cloud-storage): one taken after it needs the bucket, where deleted objects stay only for a limited time.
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
- **Reports reads and sends every run,** also those that it does not draw yet, and asks for all of them again every 5 seconds, so it
  gets slower with each run. My App and Run Benchmark read every run too, for the last results of the applications.

Runs and results:

- Without a login, Kronos cannot tell whether a business API should have one, and benchmarks do not test it.
- An application that refuses Seed while other reservations exist cannot be benchmarked again before its kept data is cleaned up.
- A run whose worker died shows RUNNING until a worker starts, the next run begins or `recover` completes it. A run that never
  started shows no application or workload in the history.
- First come, first served cannot be verified from outside.
- k6 counts dropped iterations over the whole test, warm-up included, so the share of a shortfall that they explain is an upper
  bound. Lost records are caught separately (`reconciliation.records`).
- The load generator is sampled once per second and once when k6 ends. A race shorter than 0.1 s after the last full second has
  no processor share.
- The limits of the runner come from one laptop. They do not say what another computer can deliver.

Raw evidence in Cloud Storage:

- A download whose files are in the bucket shows no progress. While a benchmark sends load it waits for up to 4 minutes, and then the
  browser only says that the download failed.
- **A large download could be cut off.** The load balancer ends every request after 5 minutes, and waiting for the files may take 4 of them,
  so little may be left to send the ZIP. Trying again helps, because the files are on the disk then. Not measured yet, see the
  [live checks](#raw-evidence-in-cloud-storage).
- When the files are not on the disk and their copy is gone or damaged, the evidence of that run cannot be downloaded at all. Its report
  and verdict stay.
- The monitor uses the same Google account as the VM, so it could technically read and delete these objects. Its code does not.
- **It is not proven that access is restricted.** The account that runs the scripts cannot read the organization's policy, and some of
  Google's own service accounts have rights on all objects of the project. As long as the policy stays unreadable, every upload needs a
  written exception of the owner.
- The check knows the usual ways to the bucket, not every one. It does not resolve the members of groups, nor folders with rights of their
  own in a bucket that existed before.
- Access that changes between two deployments is noticed only when somebody runs the check. Until then the VM goes on uploading.

Infrastructure measurements:

- Google measures once per minute: shorter peaks and the burst of a race stay invisible there. Redis has no processor value.
- A configuration that changed and changed back within one load, or within a minute of the monitor's readings, is not seen.
- A database reached by address, or a resource in another project, cannot be detected; the owner's confirmation covers it.
- An API disabled in the Kronos project looks like one disabled in the participant's; `foundation.sh` enables all four.
- Runs of the command line are `NOT_ASSESSED`. What Google charges for the monitoring queries was not examined.

Local setup:

- The portal container holds the mock's key in a variable while the demo is switched on. `docker inspect` shows it to anyone who
  controls Docker on this computer.

## Cleanup on the owner's computer

Only the owner removes these leftovers of tests: the volumes `kronos-cpb_data`, `kronos-cpb_secrets`, `kronos-cdtest_root`,
`kronos-stoptest-data` and those of the Compose projects `kronos-https`, `kronos-dm` and `kronos-accept031`; the images tagged
`v012` and `before-*` and the image `kit-test-parking`; and the applications `kit-*`, `p5-*` and `p8-impl-*` in the local portal.
