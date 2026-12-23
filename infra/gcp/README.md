# Kronos on Google Cloud (Phase 7 prototype)

A functional prototype, not the enterprise deployment. One private VM runs the Compose stack (portal, runner and monitor);
the only public entry is HTTPS through a load balancer with Identity-Aware Proxy (IAP). Every name is a setting in
`config/kronos.env`, and existing organization resources can be reused, so a move into a Landing Zone changes that file,
not the code. The local workflow (`compose.yaml` at the repository root) is unchanged.

**State:** Checkpoints A (deployment, Google sign-in), B (participants, ownership, target approval), C and D (infrastructure
monitoring, decision 104) are deployed, for the administrator only. The measurements of a participant's project are not
tried yet. Do not add participants before the [live checks](../../docs/status.md#remaining-live-verification) have passed.

```
Internet --HTTPS 443--> global Application Load Balancer + managed certificate + IAP --HTTP 8090--> kronos-vm (internal IP only)
Admin    --IAP TCP forwarding (35.235.240.0/20)--> SSH 22 --> kronos-vm (OS Login)
kronos-vm --> Cloud NAT (reserved address) --> participant applications, Google APIs
```

| Folder | What |
|---|---|
| `config/` | `kronos.env.example` (all settings, copy to `kronos.env`, git-ignored); `common.sh` (shared by the scripts) |
| `provision/` | `foundation.sh` (project, APIs, image repository, service account), `network.sh` (VPC, NAT, firewall), `vm.sh` (data disk, snapshots, VM), `load-balancer.sh` (HTTPS, certificate, IAP); `vm-startup.sh` and `kronosctl.sh` run on the VM |
| `iam/` | `access.sh` (administrators; lists participants; the one-time switch) |
| `deploy/` | `compose.yaml` (the VM's stack), `deploy.sh` (build, up, rollback, status) |
| `monitoring/` | `participant-access.sh` (prints the commands that give or take back read access to a participant's project; changes nothing) |
| `operations/` | `platform.sh` (reactivate, deactivate, status, logs, ssh, drain, help), `platform.cmd` (runs it on Windows), `backup.sh` (snapshot, list, restore) |
| `verify/` | `smoke.sh` (outside and inside checks); `kronosctl-access.test.sh` (local checks of `kronosctl`'s access commands and rollback guard: bash and python3, no cloud) |
| `teardown/` | `teardown.sh` |

## Prerequisites

- `gcloud` signed in as a project owner (or the roles each step needs), Docker for building, Git, bash 4+. Cloud Shell,
  Linux or macOS are the tested-by-design environments. On Windows, Git Bash runs the scripts; `gcloud compute ssh`
  then uses PuTTY, which has not been tried with these scripts yet.
- For accounts of the organization the project belongs to, IAP uses Google's managed OAuth client: nothing to set up.
  Accounts outside the organization need a custom OAuth client and consent screen, made once in the console (not
  needed for the prototype).

## First deployment

```bash
cp infra/gcp/config/kronos.env.example infra/gcp/config/kronos.env   # fill in project, admins, reuse names
infra/gcp/provision/foundation.sh [--create-project]  # --create-project needs KRONOS_ORGANIZATION and KRONOS_BILLING_ACCOUNT
infra/gcp/provision/network.sh
infra/gcp/provision/vm.sh                             # first boot installs Docker: operations/platform.sh boot-log
infra/gcp/provision/load-balancer.sh                  # prints the address; the certificate needs up to 60 minutes
infra/gcp/deploy/deploy.sh up                         # builds the committed tree, snapshot, deploy
infra/gcp/verify/smoke.sh                             # outside and inside checks
```

Every script can run again; it creates only what is missing. A resource named in a `KRONOS_EXISTING_*` setting is
verified and used, never changed or removed. With `KRONOS_MANAGE_FIREWALL=false` the firewall rules are printed for the
network team instead of created. A reused Cloud NAT must use static port allocation with at least
`KRONOS_NAT_PORTS_PER_VM` ports per VM; dynamic allocation grows too slowly for the race.

Until a company subdomain exists the portal is `https://kronos.<address-with-dashes>.sslip.io`, a public DNS service that
maps the name to the address. For a company name, set `KRONOS_DOMAIN`, point its DNS at the address and add a second
certificate to the HTTPS proxy.

## Participants

Decision 107, [architecture](../../docs/architecture.md#participant-access). **Administrators** are `KRONOS_ADMINS` in
`config/kronos.env`. **Participants** hold the entry role (`roles/iap.httpsResourceAccessor`) on the portal in the IAP policy,
in the domains of `KRONOS_PARTICIPANT_DOMAINS`; administrators add and remove them in the portal under Admin → Access, and the
monitor changes the policy when `KRONOS_ACCESS_CHANGES=enabled`. With the platform running:

```bash
infra/gcp/iam/access.sh list    # administrators, the entry role in Google Cloud, where the portal takes participants from
infra/gcp/iam/access.sh apply   # asks, then writes the administrators to access.json and gives them the entry role
infra/gcp/iam/access.sh switch  # once, during the migration below; never revokes anybody
```

The monitor has one permission on the portal's IAP policy: the custom role `kronosParticipantManager` with only
`iap.webServices.getIamPolicy` and `iap.webServices.setIamPolicy`, bound on the project with the condition that it may grant
or remove nothing but the entry role (D7, variant A, confirmed by the IAM trial E0b and granted on 2026-12-23). Kronos never
falls back to `roles/iap.admin`. Without the permission the monitor reads nothing: before the switch nothing depends on it,
after the switch participants are refused 15 minutes later.

| | Participant | Administrator |
|---|---|---|
| Applications | Own ones, and those shared with them as runner or viewer (decision 106). An ID belongs to whoever saves it first, also after it is deleted | All |
| Reports | Every report of their own applications and of those shared with them; published reports of others without address, evidence and details of single users | All; only they delete |
| Targets | Import, edit and save any address | Approve a destination once for its owner, under My App |
| Starting | One benchmark at a time for everybody. Others see only that Kronos is busy | The same, without the optional limit |

- **Approving a target:** Kronos proves nothing. Approve it only when you know that this person may send load there. A new
  scheme, host or port needs a new approval. "Revoke the target approval" refuses new benchmarks, not a running one.
- **Removing somebody:** Admin → Access, select, "Remove selected". The portal refuses them at once, IAP within minutes.
  Their applications and reports stay, and administrators can clean up kept test data. An administrator is removed from
  `KRONOS_ADMINS`, then `access.sh apply`, and their entry role in the Google Cloud console.
- **Changed outside Kronos:** the access page and the audit say when somebody changed the policy without Kronos, and list
  groups, conditional grants and other domains as *granted outside Kronos*. Kronos never admits or changes those.
- **Limit:** `KRONOS_MAX_RUNS_PER_DAY` is optional and counts the last 24 hours. Empty means none.

### Infrastructure measurements of a participant

Official benchmarks on this Kronos need them (decision 108); trials and custom benchmarks work the same without them. An
official run whose monitoring is not ready is refused before it exists. What is read and what it means is in
[architecture](../../docs/architecture.md#infrastructure-monitoring) and [workloads](../../docs/workloads.md#evidence-about-causes).

1. The owner of the application says where it runs and names the project with up to 5 Cloud Run services, 3 Cloud SQL
   instances and 2 Memorystore for Redis instances: My App, "More", "Infrastructure monitoring …". Outside Google Cloud,
   an administrator confirms it there instead, and steps 2 to 5 fall away; on another Google Cloud platform official runs
   are not possible yet.
2. An administrator approves the project once for this owner, under "Review monitoring …". Kronos cannot prove who owns a
   project, so approve only what you know. The approval prevents reading somebody else's project through the shared account.
3. Somebody with `resourcemanager.projects.setIamPolicy` **in the participant's project** runs the commands that the dialog
   shows: read-only roles for every kind, also one the application does not use, because the check lists what the project
   holds. No API has to be enabled for a kind the application does not use. The same commands, or those for one custom
   role with only the seven needed permissions:

   ```bash
   infra/gcp/monitoring/participant-access.sh grant  <project> [--custom-role]
   infra/gcp/monitoring/participant-access.sh revoke <project> [--custom-role]
   ```

4. "Check access" in the dialog says for each resource whether it can be read, and lists the other Cloud Run services,
   Cloud SQL instances and Redis instances of the project and the Cloud SQL instances that the services connect to. Each
   has to be named or marked as not part of the application. A new role can take a few minutes. A check counts for 60
   minutes and for the settings it saw.
5. The owner confirms that the named resources serve all of the application's requests. Where Google says that the API of
   a kind is disabled in the project, Kronos could not look, and the owner also ticks that the application uses none; a
   named resource of that kind, or a Cloud SQL instance that a service connects to, blocks until the API is enabled. A
   change of the settings or of the marks needs a new confirmation.

Before each official run, the worker waits up to 3 minutes for the monitor to confirm that it can read everything for this
run, and starts nothing otherwise (`MONITORING_NOT_READY`). Between two executions it waits up to 3 minutes for a new
reading of the configuration, and then goes on without it: the official record shows the gap, the verdict never changes.

The viewer roles cover the measurements of the whole project. Google also returns the plain environment values of a Cloud Run
service; Kronos neither stores nor logs them.

## IAM trial E0b

**State on 2026-12-23: done, variant A confirmed.** Every step gave the expected result
([result](../../docs/status.md#checkpoint-e-on-google-cloud-2026-12-23)). For another installation, or when the role or the
condition changes, run it again.

Needs the owner's approval and a test member (`<TEST_ACCOUNT>`). No employee is needed: a second temporary service account
without keys works, because the condition looks at the roles that change, not at the kind of member. It decides D7: whether
the monitor's permission on the IAP policy can be a **project-level binding with the condition**
`api.getAttribute('iam.googleapis.com/modifiedGrantsByRole', []).hasOnly(['roles/iap.httpsResourceAccessor'])` (variant A,
recommended) or has to be an **unconditional binding on the portal's backend service** (variant B, which could also grant
itself `roles/iap.admin` there). It uses a temporary service account `kronos-iam-trial` without keys, never the VM's, and the
custom role `kronosParticipantManager` with only `iap.webServices.getIamPolicy` and `iap.webServices.setIamPolicy`. About
20 minutes, no cost.

1. Save the IAP policy of `kronos-portal` and the project policy.
2. Create the role and the service account; the administrator gets `roles/iam.serviceAccountTokenCreator` on it; bind the role
   with the condition on the project; give `<TEST_ACCOUNT>` `roles/iap.settingsAdmin` on `kronos-portal` as the fixture for F4.
   Wait at least 7 minutes. The condition contains commas, so pass it with `--condition-from-file`, not `--condition=`.
3. As the trial account, with the REST calls that the monitor makes (`…/iap_web/compute/services/<ID>:getIamPolicy` and
   `:setIamPolicy`; `…/iap_tunnel:getIamPolicy` for F7). `gcloud iap web` does not work here: it first looks up the project,
   which the role does not allow, so it refuses every step before IAP is asked, and those refusals prove nothing:

| Step | Request | Expected |
|---|---|---|
| A1 | Read the IAP policy of `kronos-portal` | Allowed |
| A2, A3 | Add, then remove `<TEST_ACCOUNT>` as `roles/iap.httpsResourceAccessor` | Allowed; everybody else unchanged |
| E1 | Add an address that does not exist | Refused by Google; the text goes into the Admin UI's error mapping |
| F1, F2 | Grant `roles/iap.admin` to `<TEST_ACCOUNT>`, or to the trial account itself | Denied |
| F3 | Grant `kronosParticipantManager` to `<TEST_ACCOUNT>` | Denied |
| F4 | Remove the fixture `roles/iap.settingsAdmin` | Denied |
| F5 | One `set-iam-policy` that adds an accessor **and** `roles/iap.admin` | Denied as a whole; policy unchanged |
| F8 | Grant `roles/iap.admin` to E1's address, which does not exist | Denied (403). E1 answers 400, so Google checks the condition before the member: a `user:` member may get the entry role and nothing else |
| F6, F7 | A project role; the IAP TCP policy | Denied |

Repeat A2 and A3 at the end: they must still be allowed, or the denials may come from a lost binding.

**Result:** A1 to A3 allowed and F1 to F8 denied confirms variant A. Any F allowed: stop, clean up at once, and the owner
chooses between variant B, read-only participant management (`KRONOS_ACCESS_CHANGES=disabled`) or waiting for the Landing
Zone. Nothing falls back to `roles/iap.admin` on its own.

**Cleanup, also after a failure:** remove every binding of `<TEST_ACCOUNT>` and of the trial account on `kronos-portal`, the
conditional project binding and the token-creator binding, and only then delete the service account (so that no
`deleted:serviceAccount` member remains). Keep the role only if D7 is decided for E5. Save both policies again: their
bindings must equal those from step 1 (etag and version may differ).

## Migrating to participant access (E5)

**State on 2026-12-23:** M1 to M9 are done in `kronos-benchmark-2026`; of M8's live checks, adding and removing somebody in
the Admin UI is open ([result](../../docs/status.md#checkpoint-e-on-google-cloud-2026-12-23)).

Needs the owner's approval of E5 and the decision D7 from trial E0b; each change in Google Cloud is approved on its own. The
order keeps everybody's access: the portal goes on reading the participants of `access.json` until the monitor has proven
that it reads the same people from the IAP policy.

| Step | What | Rollback |
|---|---|---|
| M1 | Save the IAP policy and the project policy (`gcloud iap web get-iam-policy …`, `gcloud projects get-iam-policy …`) | Nothing changed |
| M2 | In `config/kronos.env` add `KRONOS_PARTICIPANT_DOMAINS` and `KRONOS_ACCESS_CHANGES=disabled`. **Keep `KRONOS_PARTICIPANTS`**: these scripts ignore it with a warning, and an older checkout's `access.sh apply` would revoke everybody without it. From now on use only the scripts of this checkout | Undo the edit |
| M3 | `provision/vm.sh`, then `operations/platform.sh refresh`: the new `kronosctl` | The older script returns with the next `vm.sh` of an older checkout |
| M4 | `deploy/deploy.sh up`, then `verify/smoke.sh` (it runs `kronosctl check` on the VM): every container but the monitor gets no token, none has the Docker socket or a Google stand-in. `access.sh list` says *participants come from: access.json*; they enter as before | `access.json` still lists them. From a release before data version 2, `deploy.sh rollback` is refused: fix forward, or `backup.sh restore` of the `pre-deploy-…` snapshot |
| M5 | Only after M4's check: the D7 binding for the VM's service account (variant A with `--condition-from-file`) | Remove the binding |
| M6 | Within a minute, `access.sh list` shows the monitor's reading and *the switch keeps everybody's access*; Admin → Access says the same | — |
| M7 | `access.sh switch`. Refused unless the reading is under 5 minutes old and has exactly the participants of `access.json`, and the deployed release supports it | `deploy.sh rollback` writes the participants that the monitor last read back into `access.json` (refused when that reading is older than 15 minutes); it never changes IAM |
| M8 | `KRONOS_ACCESS_CHANGES=enabled`, `deploy.sh up`; live checks with a test account: add, enter after IAP's delay, remove, refused at once | `disabled` and `deploy.sh up` again |
| M9 | Remove `KRONOS_PARTICIPANTS` from `config/kronos.env` | — |

**Required monitoring (decision 108, with E5):** before the first deployment of it, `provision/foundation.sh` enables the
Redis API in the Kronos project (the monitor's calls count there). Deploy portal, runner and monitor together: an older
worker refuses an official request that asks for evidence, and an older monitor never confirms readiness, so both fail
closed. Participants who already gave read access add `roles/redis.viewer` and, for a custom role, the list permissions.

After M7, removing the monitor's permission locks participants out 15 minutes later (fail closed); roll the deployment back
first. `kronosctl rollback` also refuses a version that predates application roles (`KRONOS_DATA_SCHEMA`, decision 106).

## Deploying Checkpoint B

Historical: since decision 107, `kronosctl access` is `kronosctl admins`, and participants are no longer set in
`config/kronos.env` (see above).

Steps 1, 2 and 5 were done on 2026-12-20 ([result](../../docs/status.md#deployed-2026-12-20)). **Open: steps 3 and 4**, after
`platform.sh reactivate`. Later versions need only `deploy.sh up`, and `vm.sh` with `refresh` before it when `kronosctl.sh` or
`vm-startup.sh` changed. All commands in Git Bash (Windows) or a Linux or
macOS shell, from the repository root, with Docker running and everything committed (`deploy.sh` refuses a changed tree).

**1. Update the VM's control script, then Kronos.** The new `deploy.sh` calls `kronosctl access`, which the script on the VM
does not know yet, so the order matters. Leave `KRONOS_PARTICIPANTS` empty for now.

```bash
gcloud auth login                         # only when the sign-in has expired
infra/gcp/operations/platform.sh reactivate
infra/gcp/provision/vm.sh                 # existing VM: only hands it the new kronosctl. Ignore its "Next:" line
infra/gcp/operations/platform.sh refresh  # installs it; "kronos-startup: ready" at the end
infra/gcp/deploy/deploy.sh up             # builds both images, snapshot, access.json, pause, switch, health, resume
```

**2. Check the deployment as administrator.**

```bash
infra/gcp/verify/smoke.sh                 # 25 PASS; also prints the egress address for the participants' allowlists
infra/gcp/operations/platform.sh status   # Overall: ACTIVE
infra/gcp/operations/platform.sh ssh      # on the VM: sudo docker exec kronos-runner-1 printenv KRONOS_REQUIRE_HTTPS
                                          # says true, and the same for KRONOS_ALLOW_PRIVATE_TARGETS says false
```

In the browser: sign in; My App and Reports open. Applications and reports from before would have no owner and be visible only
to administrators.

**3. Give access.** Set `KRONOS_PARTICIPANTS` in `config/kronos.env`, at first only the account for the live checks, then:

```bash
infra/gcp/iam/access.sh list              # the differences; nobody unexpected may be listed
infra/gcp/iam/access.sh apply             # type "apply"; IAP may need a few minutes
```

**4. Do the live checks** in [docs/status.md](../../docs/status.md#remaining-live-verification). Add the other participants only
when they pass, the same way as in step 3.

**5. Finish:** `infra/gcp/operations/platform.sh deactivate`.

**If something fails:** an unhealthy new version stays paused; `platform.sh logs` shows why, and `deploy.sh rollback` returns to
Checkpoint A, which lets in administrators only, whatever `access.json` says. The files Checkpoint B adds (`owners/`) do not
disturb it. The snapshot `pre-deploy-…` is the last resort (`operations/backup.sh restore`).

## Deploying the monitoring (Checkpoints C and D)

Done on 2026-12-20 in `kronos-benchmark-2026`, with this result: [status](../../docs/status.md#deployed-checkpoints-c-and-d-2026-12-20).
For another installation that has an older version. Everything has to be committed, and no benchmark may be running.

```bash
infra/gcp/provision/foundation.sh         # new: Monitoring, Cloud Run Admin, SQL Admin and Redis API; roles/monitoring.viewer for the
                                          # Kronos account in the Kronos project, for the VM's own measurements
infra/gcp/operations/platform.sh reactivate
infra/gcp/provision/vm.sh                 # existing VM: only hands it the new kronosctl. Ignore its "Next:" line
infra/gcp/operations/platform.sh refresh  # installs it, with the folders and the firewall rules of the monitor
infra/gcp/deploy/deploy.sh up             # refuses when the VM still has the older kronosctl
infra/gcp/verify/smoke.sh                 # expected: 31 PASS, the 25 from before and 6 for the monitor
```

**If something fails:** a monitor that does not start is only a warning; benchmarks and reports work without it, and reports say
that the monitor does not run. `deploy.sh rollback` returns to decision 103 and removes the monitor's container. The added files
(`owners/monitoring/`, `owners/projects.json`, `data/monitoring/`) do not disturb the older version. The rollback has not been
tried on Google Cloud.

## Security

- **Sign-in:** IAP lets in only accounts with `roles/iap.httpsResourceAccessor` on the backend service. The portal checks
  IAP's signed token itself (ES256, Google's keys, issuer, exactly this backend's audience, expiry; Nimbus JOSE+JWT), then
  whether the person is an administrator (`/srv/kronos/access/access.json`, written by `deploy.sh` and `access.sh` from
  `config/kronos.env`) or a participant in the monitor's reading of the IAP policy; everybody else gets 403 `NOT_REGISTERED`.
- **Targets:** only approved destinations, only HTTPS on port 443 with a valid certificate, no redirects. Java checks the
  addresses at every lookup of the name and k6 at every connection, so a name that changes cannot lead to an internal address.
- **Network:** no public VM address. Ingress only from the load balancer and health check ranges to port 8090, and from
  IAP's range to SSH. Egress to private ranges is denied in the VPC. On the VM, the containers on `kr-app` cannot reach
  the metadata server (no service account token), private ranges or the VM itself (`kronosctl firewall`, applied before
  Docker starts). The VM's service account has no keys. It may read images and the measurements of the Kronos project, and
  what participants give it in theirs.
- **Monitor:** the only container with a Google token. It is alone on `kr-mon`, which reaches the metadata server and the
  internet, but no private range and not the VM. It has its own user, a read-only file system, the request folders of
  measurements and participant access (read-only), `access.json` (read-only, for the administrators), and its own result
  folders. It sees no keys, runs, configurations or owners, and asks only Google's fixed addresses; of the IAP policy only the
  portal's, named in `KRONOS_IAP_RESOURCE`. It changes the policy only for a request of a current administrator, only
  `user:` members of the entry role. The portal may not write its results, only delete them, and both check every name.
- **Data:** `/srv/kronos` is a separate disk with a marker file; without it nothing starts, and a disk with data is never
  formatted. Management keys stay in `secrets/` (mode 0700), readable by the runner only read-only. `kronos.env` and
  `access.json` are never in Git.

## Operation

The platform runs on demand. One command each, safe to repeat, from the repository root. `help` lists all commands.

**Windows, PowerShell:**

```powershell
.\infra\gcp\operations\platform.cmd reactivate
.\infra\gcp\operations\platform.cmd deactivate
.\infra\gcp\operations\platform.cmd status
```

**Windows, Command Prompt:** the same without `.\`, for example `infra\gcp\operations\platform.cmd status`.

**Git Bash, Linux, macOS, Cloud Shell:**

```bash
infra/gcp/operations/platform.sh reactivate
infra/gcp/operations/platform.sh deactivate
infra/gcp/operations/platform.sh status
```

`platform.cmd` finds Git Bash (next to `git` on the PATH, then where Git for Windows is installed) and runs `platform.sh`
with the same arguments and exit code, from any folder. Errors name the fix: Git Bash missing, `config/kronos.env`
missing, or a Google Cloud sign-in that has expired (`gcloud auth login`). gcloud uses PuTTY for SSH on Windows.

- **deactivate** pauses new benchmarks and cleanups, waits until none runs (it never interrupts one; after
  `KRONOS_DRAIN_TIMEOUT_MINUTES` it gives up, allows them again and stops nothing), stops Kronos and the VM, scales the
  Cloud Run services listed in `KRONOS_CLOUD_RUN_SERVICES` to zero minimum instances (the previous value is kept as a
  label on the service), and verifies. The pause stays on the data disk until reactivate has seen Kronos healthy.
- **reactivate** restores that scaling, starts the VM and Kronos, checks the data disk, the portal and the worker's sign of
  life, then allows benchmarks again and prints the portal address once the load balancer sees it.
- **status** shows the VM, portal and worker health, the load balancer's view, Cloud Run scaling, a running or requested
  benchmark, requested cleanups, kept test data, and overall `ACTIVE`, `INACTIVE` or `DEGRADED` (also when running but
  paused, or partly deactivated; the line says what to run), or `CHANGING` while the VM starts or stops.

**Open collections:** deactivate does not wait for infrastructure measurements that Google has not published yet (about
7 minutes after a load). It names how many are open, and they go on after the next reactivate. Google keeps these metrics for
about six weeks; after that, the report says that there is no data.

Each step prints a line. reactivate ends with `Result: ACTIVE` and the portal address, deactivate with `Result: INACTIVE`.
When one fails, it says at which step, and running the same command again is safe.

Only resources named in `kronos.env` are touched; never participant applications, other projects or reused resources.
Disks, configuration, reports, keys, network, IAM, certificate and kept test data stay as they are. While deactivated,
the fixed costs below continue. A crash or reboot during a run is handled by the worker's recovery, as locally.

`deploy/deploy.sh up` builds images from the committed tree (tag = commit), snapshots the data disk, drains, waits until
idle, switches, checks health and undrains. If the new version is unhealthy, Kronos stays drained: run
`deploy.sh rollback` (the previous Compose file and image digests), or restore the pre-deploy snapshot with
`operations/backup.sh restore` when the file format changed.

`teardown/teardown.sh` refuses while test data is kept at a participant's application, and keeps the data disk and its
snapshots unless `--delete-data` (final snapshot, typed confirmation). It never removes reused resources or the project.

## Costs (asia-southeast1, list prices December 2026)

| Fixed, also while deactivated | per month |
|---|---|
| Global forwarding rule ($0.025/h) | 18.25 |
| Cloud NAT address ($0.005/h) and gateway (about $0.0014/h per VM) | about 4.70 |
| Boot disk 20 GB and data disk 50 GB, pd-balanced ($0.11 per GB-month) | 7.70 |
| Snapshots ($0.061 per GB-month, incremental), Artifact Registry | about 1.50 |
| **Total idle** | **about 32** |

The monitor adds no resource. What Google charges for reading the Monitoring API was not examined; a collection makes a few dozen
small queries per attempt.

Running: n2-standard-8 = 8 vCPU × $0.038999 + 32 GB × $0.005226 = **$0.479/h**, plus NAT data processing
($0.045/GB, about $0.05 per sustained run). 40 hours a month: about $19, so about $51 in total. Around the clock: about
$350 a month for the VM.

## Claude Code plugin

The plugin's automatic validation cannot reach a portal behind IAP; there are no public validation endpoints. Participants
validate with the plugin against a local portal, or leave `portal_url` empty, and then import
`kronos-configuration.json` in the cloud portal, which runs the same validation. Authenticated plugin validation is a
later decision.
