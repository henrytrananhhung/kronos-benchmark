# Status

Where the project stands now and what comes next. Finished work is not archived here (decision 109): what was built and why
is in [decisions](decisions.md) and the Git history.

| | |
|---|---|
| **Current phase** | Phase 7, the Google Cloud prototype. Checkpoints A (deployment and Google sign-in), B (owners and approved targets), C and D (infrastructure measurements) and E (application roles, participant access, required monitoring; decisions 106 to 108) are built and deployed. The live checks below are open |
| **Deployed** | Project `kronos-benchmark-2026`, release `1fcffe24d4ed`, since 2026-12-23. One administrator and two participants. Participants come from the IAP policy, and Admin → Access may change it (`KRONOS_ACCESS_CHANGES=enabled`). Last recorded state: active. When nobody tests, run `platform.sh deactivate` |
| **Pushed** | Everything up to the dependency modernization (decision 110), on 2026-12-24. `git log --oneline origin/master..HEAD` lists what is newer and only local. The repository is public |
| **Claude Code plugin** | 0.3.0 is published in the separate repository `kronos-claude-plugin` |
| **Waiting for the owner** | The review of the Java packages (decision 111): local commits on `master`, not pushed. The deployed release is older than decision 110 and still has Spring Boot 4.1.3 with Tomcat 11.0.27 (CVE-2026-118028, fixed in the new version) |
| **Next task** | The [open live checks](#open-live-checks-on-google-cloud), first those of Checkpoint E. They need people in a browser and a reachable participant application |
| **Not approved** | Pushing anything newer. Phase 6 (full qualification), which needs a plan first. Plugin phase P7. Changes in the parking project. Any wider permission for the monitor than the one granted. More participants before the live checks have passed |

Phases 0 to 5 are finished and accepted.

## Open live checks on Google Cloud

How to operate the platform: [infra/gcp](../infra/gcp/README.md).

### Needed first

- **A participant application that Kronos can reach:** a public `https://` address on port 443 with a valid certificate, which
  answers without a Google identity token, with Seed, Audit and Cleanup, and its configuration JSON.
- **The parking application** in `parking-project-demo-2026` is not reachable yet, and changes there are not approved. Its service
  `parking-reservation` accepts internal traffic only, its database `parking-db` is stopped, and the Kronos account has no
  `roles/redis.viewer` there. Do not open it with `--ingress=all` alone: only Kronos may reach Seed and Cleanup.
  Recommended: a load balancer with Cloud Armor that admits only the egress address that `smoke.sh` prints (about $23 a
  month while it exists).
- **A test account** of the organization that is neither administrator nor participant, and a second participant.

### Checkpoint E: roles, access and required monitoring

| Check | Passes when |
|---|---|
| Admin → Access with the test account | Added; enters after IAP's delay; removed; refused by Kronos at once. The monitor has not changed the live policy yet |
| Runner and viewer sign in through IAP | Each sees and may do what decision 106 says |
| Hosting and confirmation | The owner of the application says where it runs and confirms. Whoever gave read access before adds `roles/redis.viewer` |
| Official run | Refused while monitoring is not ready; the readiness gate lets it start; the evidence is `PENDING`, then `COMPLETE` about 7 minutes after the load |
| Google's own answers | The text for a disabled API, and the names and values of the Redis measurements |

### Checkpoint B: ownership and targets

| # | Check | Passes when |
|---|---|---|
| 1 | Administrator in a browser | My App, Run Benchmark and Reports open without errors |
| 2 | Isolation, two accounts | The participant sees no application, report or run ID of the administrator; a copied report address says that it does not exist; the administrator's application ID is refused as taken; a save in an outdated tab is refused |
| 3 | Target approval | The start is refused until the administrator has approved the destination; with another address it waits again |
| 4 | First run by a participant at an approved target, one trial through Cloud NAT | All requests sent, 0 dropped, no technical error; Seed and Audit work. A FAIL that the application deserves also passes |
| 5 | One benchmark at a time | While it runs, nobody else can start one; without a role on the application a person learns only "busy" |
| 6 | Cleanup and deletion | No deletion while test data is kept; the participant's cleanup ends CLEAN; only the administrator can delete the report |
| 7 | Published report | A second participant sees no address, batch ID or evidence; private again, it is gone for them |
| 8 | `deactivate`, then `reactivate` | Owners, approvals and reports are still there |
| 9 | Application sharing | A person with the role Runner starts a trial; the setup's Step 5 updates after an approval without a reload |

### Checkpoints C and D: infrastructure measurements

| # | Step | Passes when |
|---|---|---|
| 1 | Enter project, service and instance in the dialog; the administrator approves the project | "Check access" is not possible before the approval |
| 2 | "Check access" before the roles are given | Says "no permission" for every resource |
| 3 | `participant-access.sh grant`, then "Check access" | Every resource can be read, at the latest after some minutes |
| 4 | One trial | The report shows Pending at once, then Collected about 7 minutes after the load. Requests, instances and database CPU of one minute agree with Metrics Explorer |
| 5 | Publish that report | No resource names in page and JSON for a second account without a role |
| 6 | `deactivate` while a collection is pending, then `reactivate` | deactivate names it; the collection ends afterwards |
| 7 | `participant-access.sh revoke`, "Collect again" | Says "no permission"; values from before stay |

### The full official load

Not approved yet. One official Full run against an application that can take it: the race, then 270,000 operations at 1,500
per second for 180 s with at least 1,500 pre-allocated virtual users. To record: dropped iterations, packets dropped by Cloud
NAT, the load generator on the `n2-standard-8` VM, whether the monitor disturbs the load, the wait between race and
sustained load, and the official record reaching `COMPLETE`. This is no qualification of the recommended 1,500 to 4,000
virtual users; that is Phase 6.

## Not tested

- **On Google Cloud:** `deploy.sh rollback`, `backup.sh restore`, `teardown.sh`, Cloud Run scaling in `platform.sh`, the sign-out
  link, Cloud NAT under load, any official benchmark, and any version with the libraries of decision 110 or the
  packages of decision 111.
- **The official `sustained` load at its full target.** The one official Full run so far, against the mock on a laptop,
  sent 98.63% of it.
- Slow answers at 1,500 operations per second, which need many open requests at once, and Java's memory during the
  verification of a full run. Both belong to Phase 6.
- Applications of teams that finish work later; the asynchronous and hybrid ones are our own references.
- HTTP/2, and an application whose certificate comes from a real public authority.
- macOS, ARM64, a real Linux host, and an application on another computer.
- Browsers other than Chrome, screen readers, tablets and phones, and the printer dialog.
- The browser checks are not in the repository yet. Playwright tests are planned.

## Open acceptance criteria and decisions

- **Nobody who does not know Kronos has connected an application yet.** Scripts show that the pages work, not that a person
  understands them. This needs the owner or a teammate.
- **The mentor** decides on the limits listed in [decisions](decisions.md#waiting-for-the-mentor); until then every result is
  `provisional`.
- **The Landing Zone's** infrastructure code has not arrived. A move changes `config/kronos.env`. Open questions: will it own the
  project's IAM policy, the portal's IAP policy (then `KRONOS_ACCESS_CHANGES=disabled`), the administrators as a group, or
  the project itself? Groups instead of single participants would need a change in the monitor's access adapter.
- **Deferred: one page for everything that waits for an administrator.** Today My App shows a badge for a waiting target and a
  waiting project. An application *outside Google Cloud* has **no badge**: the administrator sees it only in the
  *Infrastructure monitoring* dialog, so its owner has to tell them. Project approvals are not in the audit log.
- `gcloud` SSH on Windows sometimes ends with exit code 139. Not examined yet.

## Claude Code plugin

`integration-kit/` is its source; how to release it is in the [README](../README.md#release-the-claude-code-plugin). The
published 0.3.0 still contains the integration guide and the workloads from before decision 100 (login check after each load,
cleanup by itself). The next release corrects that.

The acceptance with Claude Code has not run since the packages of the mock changed (decision 111). `sources.test.mjs` proves only that its
scripts can change the current mock.

### Before the plugin goes to other teams (P7, not approved)

1. **A Mac and a tester:** install from GitHub, enter the two settings, run the integration cases with an import through the
   portal, update, uninstall, and check the path identity of decision 94 on a real Mac. So far only simulated on Linux.
2. **A teammate who does not know Kronos,** on their own application with only the plugin README, while the owner watches without
   helping. Record time, questions, blockers and result. Success: the file is imported unchanged, and either the trial
   passes, or the missing capabilities are reported correctly and understood.
3. **Linux:** an install and a session on a real host, and Kronos with Docker Engine and a firewall; rootless Docker and
   Podman are untested too.
4. **Windows:** a Kronos session with the plugin installed from GitHub, the auto-update switch and the background update, an
   update during a running session, the interactive `/plugin` dialog, the approval dialogs as drawn in VS Code and the
   terminal, an install by another account.
5. **Decisions of the owner:** a license; whether the distribution repository stays **public**, because the plugin README asks
   for access to a private one; the note about the listening address on Linux in the Integration Guide and the portal's guide.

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
- Tested with Claude Code 2.1.352 only, and the wording of the VS Code extension's block (decision 97) is pinned to it. The
  acceptance ran only with the model Sonnet. A command sent with an `@terminal:` or `@browser` mention is refused. Some permission modes (accept-edits during a source change,
  `dontAsk`, `bypassPermissions`, plan mode) are covered by unit tests only.
- A portal behind `https://` was not tried with the plugin.
- Validation cannot reach a portal behind IAP ([requirements](cloud-requirements.md#6-validation-by-the-claude-code-plugin)).
- `integration-kit/test/acceptance` replaces an installed `kronos-benchmark` marketplace while it runs: use a separate
  `CLAUDE_CONFIG_DIR`.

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

Runs and results:

- Without a login, Kronos cannot tell whether a business API should have one, and benchmarks do not test it (decision 100).
- Kept test data stays in the application until somebody cleans it up. An application that refuses Seed while other
  reservations exist cannot be benchmarked again before that.
- A run whose worker died shows RUNNING until a worker starts, the next run begins or `recover` completes it. A run that never
  started shows no application or workload in the history.
- First come, first served cannot be verified from outside.
- k6 counts dropped iterations over the whole test, warm-up included, so the share of a shortfall that they explain is an upper
  bound. Lost records are caught separately (`reconciliation.records`).
- The load generator is sampled once per second and once when k6 ends. A race shorter than 0.1 s after the last full second has
  no processor share.
- The limits of the runner come from one laptop. They do not say what another computer can deliver.

Infrastructure measurements:

- Google measures once per minute: shorter peaks and the burst of a race stay invisible there. Redis has no processor value.
- A configuration that changed and changed back within one load, or within a minute of the monitor's readings, is not seen.
- A database reached by address, or a resource in another project, cannot be detected; the owner's confirmation covers it.
- An API disabled in the Kronos project looks like one disabled in the participant's; `foundation.sh` enables all four.
- Runs of the command line are `NOT_ASSESSED`. What Google charges for the monitoring queries was not examined.

Local setup:

- The portal container holds the mock's key in a variable while the demo is switched on. `docker inspect` shows it to anyone who
  controls Docker on this computer.

## Left on the owner's computer

Only the owner removes these; the assistant may not remove volumes. No longer needed: the volumes `kronos-cpb_data`,
`kronos-cpb_secrets`, `kronos-cdtest_root`, `kronos-https_kronos-data`, `kronos-https_kronos-secrets`, `kronos-dm_kronos-data` and
`kronos-dm_kronos-secrets` (test data and throwaway keys), and the images tagged `v012`. Kept so far at the owner's wish: the
images tagged `before-*` and all earlier runs. Also still there from tests of the plugin: the image `kit-test-parking:ef839c2`,
and the applications `kit-*`, `p5-*` and `p8-impl-*` in the local portal. **Never delete** `kronos_kronos-data` and `kronos_kronos-secrets`.
