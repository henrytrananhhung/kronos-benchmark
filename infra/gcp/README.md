# Kronos on Google Cloud (Phase 7 prototype)

A functional prototype, not the enterprise deployment. One private VM runs the Compose stack (portal, runner and monitor);
the only public entry is HTTPS through a load balancer with Identity-Aware Proxy (IAP). Every name is a setting in
`config/kronos.env`, and existing organization resources can be reused, so a move into a Landing Zone changes that file,
not the code. The local workflow (`compose.yaml` at the repository root) is unchanged.

What is deployed today, and which checks are open: [status](../../docs/status.md#open-live-checks-on-google-cloud). Do not add
participants before these checks have passed.

```
Internet --HTTPS 443--> global Application Load Balancer + managed certificate + IAP --HTTP 8090--> kronos-vm (internal IP only)
Admin    --IAP TCP forwarding (35.235.240.0/20)--> SSH 22 --> kronos-vm (OS Login)
kronos-vm --> Cloud NAT (reserved address) --> participant applications, Google APIs
```

| Folder | What |
|---|---|
| `config/` | `kronos.env.example` (all settings, copy to `kronos.env`, git-ignored); `common.sh` (shared by the scripts) |
| `provision/` | `foundation.sh` (project, APIs, image repository, service account), `network.sh` (VPC, NAT, firewall), `vm.sh` (data disk, snapshots, VM), `load-balancer.sh` (HTTPS, certificate, IAP); `vm-startup.sh` and `kronosctl.sh` run on the VM |
| `iam/` | `access.sh` (administrators; lists participants; the one-time switch of an older installation) |
| `deploy/` | `compose.yaml` (the VM's stack), `deploy.sh` (build, up, rollback, status) |
| `monitoring/` | `participant-access.sh` (prints the commands that give or take back read access to a participant's project; changes nothing) |
| `operations/` | `platform.sh` (reactivate, deactivate, status, logs, ssh, drain, help), `platform.cmd` (runs it on Windows), `backup.sh` (snapshot, list, restore) |
| `verify/` | `smoke.sh` (outside and inside checks); `kronosctl-access.test.sh` (local checks of `kronosctl`'s access commands and rollback guard: bash and python3, no cloud); `iam-trial.py` (step 3 of the [IAM trial](#iam-trial-e0b), writes the live IAP policy) |
| `teardown/` | `teardown.sh` |

## Prerequisites

- `gcloud` signed in as a project owner (or the roles each step needs), Docker for building, Git, bash 4+. The scripts are
  written for Cloud Shell, Linux and macOS. On Windows, Git Bash runs them and `gcloud compute ssh` uses PuTTY; the
  prototype was deployed this way.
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

Then give the monitor [its permission](#the-monitors-permission), set `KRONOS_ACCESS_CHANGES=enabled` and run `deploy.sh up` again,
so that administrators can add participants in the portal. `foundation.sh` also enables the Cloud Run, SQL Admin, Redis and
Monitoring APIs, because the monitor's calls count in the Kronos project. Enabling an API can add bindings for Google's own
service agents to the project's policy; that is expected when you compare policies.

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
infra/gcp/iam/access.sh switch  # once, in the migration of an older installation (below); never revokes anybody
```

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

### The monitor's permission

The monitor has one permission on the portal's IAP policy: the custom role `kronosParticipantManager` with only
`iap.webServices.getIamPolicy` and `iap.webServices.setIamPolicy`, bound on the project with the condition that it may grant
or remove nothing but the entry role (D7, variant A, confirmed by the [IAM trial](#iam-trial-e0b)). Kronos never falls back to
`roles/iap.admin`. **Without the permission participants are refused 15 minutes later**, and only administrators enter.

Give it by hand, once per project, and only after `smoke.sh` has shown that no container but the monitor gets a token:

```bash
P=<project>; CONDITION=$(mktemp)
SA=<prefix>-platform@$P.iam.gserviceaccount.com    # the account of the VM, or KRONOS_EXISTING_SERVICE_ACCOUNT
gcloud iam roles create kronosParticipantManager --project=$P --title="Kronos participant manager" --stage=GA \
  --permissions=iap.webServices.getIamPolicy,iap.webServices.setIamPolicy
cat > "$CONDITION" <<'YAML'
title: kronos-participants-only
expression: "api.getAttribute('iam.googleapis.com/modifiedGrantsByRole', []).hasOnly(['roles/iap.httpsResourceAccessor'])"
YAML
gcloud projects add-iam-policy-binding $P --member=serviceAccount:$SA \
  --role=projects/$P/roles/kronosParticipantManager --condition-from-file="$CONDITION"
infra/gcp/iam/access.sh list                       # within about 2 minutes it shows a reading of the monitor
```

The condition contains commas, so it has to come from a file, not from `--condition=`. To take the permission back:
`gcloud projects remove-iam-policy-binding $P --member=serviceAccount:$SA --role=projects/$P/roles/kronosParticipantManager --all`.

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
   shows: `roles/monitoring.viewer`, `run.viewer`, `cloudsql.viewer` and `redis.viewer` for the existing Kronos account, never a
   key. All four, also for a kind the application does not use, because the check lists what the project holds; no API has to be
   enabled for such a kind. The same commands, or those for one custom role with only the seven needed permissions:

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
service; Kronos neither stores nor logs them. **To take the access back,** the participant removes the roles, an administrator
withdraws the approval, or the owner turns it off. Values already collected stay in the reports.

## IAM trial E0b

It shows that the monitor's permission allows nothing but the entry role. Passed in `kronos-benchmark-2026` on 2026-12-23, every
step as expected: variant A. Run it again for another organization, or when the role or the condition changes.

Needs the owner's approval and a test member (`<TEST_ACCOUNT>`). No employee is needed: a second temporary service account
without keys works, because the condition looks at the roles that change, not at the kind of member. It decides whether
the monitor's permission on the IAP policy can be a **project-level binding with the condition**
`api.getAttribute('iam.googleapis.com/modifiedGrantsByRole', []).hasOnly(['roles/iap.httpsResourceAccessor'])` (variant A,
recommended) or has to be an **unconditional binding on the portal's backend service** (variant B, which could also grant
itself `roles/iap.admin` there). It uses a temporary service account `kronos-iam-trial` without keys, never the VM's, and the
custom role `kronosParticipantManager` with only `iap.webServices.getIamPolicy` and `iap.webServices.setIamPolicy`. About
20 minutes, no cost.

1. Save the IAP policy of `kronos-portal` and the project policy.
2. Create the role and the service account; the administrator gets `roles/iam.serviceAccountTokenCreator` on it; bind the role
   with the condition on the project; give `<TEST_ACCOUNT>` `roles/iap.settingsAdmin` on `kronos-portal` as the fixture for F4.
   Wait at least 7 minutes. Role and binding are the commands [above](#the-monitors-permission), with the trial account.
3. As the trial account, run `verify/iam-trial.py`; the call is at its top. It makes the monitor's REST calls for all steps
   below, repeats A2 and A3 at the end, and stops at the first forbidden change that is allowed. `gcloud iap web` does not
   work here: it first looks up the project, which the role does not allow, so it refuses every step before IAP is asked,
   and those refusals prove nothing:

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

A2 and A3 at the end must still be allowed, or the denials may come from a lost binding.

**Result:** A1 to A3 allowed and F1 to F8 denied confirms variant A. Any F allowed: stop, clean up at once, and the owner
chooses between variant B, read-only participant management (`KRONOS_ACCESS_CHANGES=disabled`) or waiting for the Landing
Zone. Nothing falls back to `roles/iap.admin` on its own.

**Cleanup, also after a failure:** remove every binding of `<TEST_ACCOUNT>` and of the trial account on `kronos-portal`, the
conditional project binding and the token-creator binding, and only then delete the service account (so that no
`deleted:serviceAccount` member remains). Keep the role only if the monitor uses it. Save both policies again: their
bindings must equal those from step 1 (etag and version may differ).

## Migrating an older installation

Only for an installation from before decision 107, which lists its participants in `access.json`; `kronos-benchmark-2026` is
done. A new installation starts without that list and skips this chapter. The order keeps everybody's access: the
portal goes on reading `access.json` until the monitor has proven that it reads the same people from the IAP policy.

1. Save the IAP policy and the project policy (`gcloud iap web get-iam-policy …`, `gcloud projects get-iam-policy …`).
2. In `config/kronos.env` add `KRONOS_PARTICIPANT_DOMAINS` and `KRONOS_ACCESS_CHANGES=disabled`. **Keep `KRONOS_PARTICIPANTS`**: these
   scripts ignore it with a warning, but an older checkout's `access.sh apply` would revoke everybody without it.
3. `provision/foundation.sh` (APIs), `provision/vm.sh`, then `operations/platform.sh refresh`: the new `kronosctl`. Ignore
   the "Next:" line of `vm.sh`.
4. `deploy/deploy.sh up`, then `verify/smoke.sh`. Portal, runner and monitor change together: with an older worker or monitor,
   official runs that need evidence do not start. `access.sh list` says *participants come from: access.json*.
5. Give [the monitor's permission](#the-monitors-permission). `access.sh list` has to say *the switch keeps everybody's access*.
6. **The switch:** `access.sh switch`. Refused unless the reading is under 5 minutes old and has exactly the participants of
   `access.json`.
7. `KRONOS_ACCESS_CHANGES=enabled`, `deploy.sh up`. Then remove `KRONOS_PARTICIPANTS` from `config/kronos.env`.

Participants who gave read access before decision 108 add `roles/redis.viewer`, or the list permissions of the custom role.

## Rollback

None of this has been tried on Google Cloud yet.

- `deploy/deploy.sh rollback` returns to the previous Compose file and image digests. `kronosctl` **refuses** a version that knows only
  older data (`KRONOS_DATA_SCHEMA`, decision 106), because an older portal would ignore the role Viewer, exclusions and
  revocations. Then fix forward, or restore the snapshot.
- `operations/backup.sh restore pre-deploy-<commit>-<time>` returns the whole data disk: data, compose file, previous release and
  settings of that moment. Everything written since is lost. Afterwards set `KRONOS_EXISTING_DATA_DISK` to the new disk; the
  script prints it. IAM is not on the disk and stays as it is.
- A rollback to a version from before the switch writes the participants that the monitor last read back into `access.json`, and is
  refused when that reading is older than 15 minutes. It never changes IAM.
- **Roll the deployment back before you remove the monitor's permission**, or participants are locked out after 15 minutes. To stop
  only the changes, set `KRONOS_ACCESS_CHANGES=disabled` and run `deploy.sh up`.
- A monitor that does not start is only a warning: benchmarks and reports work without it, but official runs that
  need evidence do not start.

To look into a snapshot without touching the live disk: create a disk from it, attach it to the VM with `--mode=ro`, mount it
with `-o ro,noload` outside `/srv/kronos`, compare, unmount, detach and delete it. Detach it before any reboot, because the copy
has the same file system UUID that `/etc/fstab` mounts.

## Security

- **Sign-in:** IAP lets in only accounts with `roles/iap.httpsResourceAccessor` on the backend service. The portal checks
  IAP's signed token itself (ES256, Google's keys, issuer, exactly this backend's audience, expiry; Nimbus JOSE+JWT), then
  whether the person is an administrator (`/srv/kronos/access/access.json`, written by `deploy.sh` and `access.sh` from
  `config/kronos.env`) or a participant in the monitor's reading of the IAP policy; everybody else gets 403 `NOT_REGISTERED`.
- **Targets:** only destinations that an administrator approved, only HTTPS on port 443 (`KRONOS_REQUIRE_HTTPS`), no redirects,
  and a valid certificate: no switch may ever ignore certificate errors. `KRONOS_ALLOW_PRIVATE_TARGETS` stays off, so loopback,
  private, link-local, metadata, multicast, carrier-grade NAT and other reserved addresses are refused, also when IPv6 hides them.
- **DNS rebinding:** Java checks the addresses at every lookup of the name and k6 at every connection; without the list of
  refused ranges k6 does not start. So a name that changes cannot lead to an internal address. Against a change to another
  public address only the certificate protects.
- **A participant without a management key** (`managementAuth` `NONE`) is allowed, and the portal explains the risk: only their
  network then protects Seed, Audit and Cleanup.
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
idle, switches, checks health and undrains. If the new version is unhealthy, Kronos stays drained: `platform.sh logs` shows
why, and [Rollback](#rollback) says how to return. When `kronosctl.sh` or `vm-startup.sh` changed, run `provision/vm.sh` and
`operations/platform.sh refresh` before it.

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

## Not built yet

Each point needs the owner's approval first.

**Validation by the Claude Code plugin.** It cannot pass IAP, and there are no public validation endpoints. Participants validate
against a local portal, or leave `portal_url` empty, and import `kronos-configuration.json` in the cloud portal, which runs the
same validation. To build it:

- The plugin's hook gets the login itself, either from `gcloud auth print-identity-token` or from a portal token kept as a
  `sensitive` plugin setting. It never reaches Claude's context or a command line.
- Previews need a size limit and a rate limit per participant, because every write of the configuration calls Kronos.
- Participants have to be told which address Kronos reaches: `host.docker.internal` means nothing here.

**Participant services behind Cloud Run IAM.** Such a service refuses every request without a Google-signed ID token before the
application sees it:

- IAM comes on top of `applicationAuth` and `managementAuth`; `NONE` for either does not switch it off.
- The participant gives the worker's service account the role Cloud Run Invoker on that one service. Never a JSON key file.
- The worker asks the metadata server for an ID token for the URL of the service, and Java and k6 send it with every request, in
  `X-Serverless-Authorization` when the application uses `Authorization` itself. The metadata server stays blocked as a target.
- A token lives for about an hour. It has to be renewed in time without Java calls during the load.

**Limits.** There is no largest size for a configuration, an answer or an audit, and no rule for how long results are kept.
`Workloads.LIMITS` was measured on a laptop and has to be measured again for this VM.

**Separation.** Management keys in Secret Manager instead of the data disk, and a virtual machine for each worker.
