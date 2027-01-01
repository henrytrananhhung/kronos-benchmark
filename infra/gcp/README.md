# Kronos on Google Cloud

A functional prototype, not the enterprise deployment. One private VM runs the Compose stack (portal, runner and monitor);
the only public entry is HTTPS through a load balancer with Identity-Aware Proxy (IAP). Every name is a setting in
`config/kronos.env`, and existing organization resources can be reused, so a move into a Landing Zone changes that file,
not the code. The local workflow (`compose.yaml` at the repository root) is unchanged.

Which checks are open: [status](../../docs/status.md#open-live-checks-on-google-cloud). Do not add participants before they have passed.

```
Internet --HTTPS 443--> global Application Load Balancer + managed certificate + IAP --HTTP 8090--> kronos-vm (internal IP only)
Admin    --IAP TCP forwarding (35.235.240.0/20)--> SSH 22 --> kronos-vm (OS Login)
kronos-vm --> Cloud NAT (reserved address) --> participant applications, Google APIs
kronos-vm --> Cloud Storage: a checked copy of the raw evidence of finished runs (optional)
Internet --HTTPS 443--> IAP --> kronos-launcher (Cloud Run, optional) --> Google starts kronos-vm
```

| Folder | What |
|---|---|
| `config/` | `kronos.env.example` (all settings, copy to `kronos.env`, git-ignored); `common.sh` (shared by the scripts) |
| `provision/` | `foundation.sh` (project, APIs, image repository, service account), `network.sh` (VPC, NAT, firewall), `vm.sh` (data disk, snapshots, VM), `load-balancer.sh` (HTTPS, certificate, IAP), `launcher.sh` (account and rights of the page with [Wake Up](#wake-up)), `storage.sh` (optional: the bucket for [raw evidence](#raw-evidence-in-cloud-storage)); `vm-startup.sh`, `kronosctl.sh` and `evidence.py` run on the VM |
| `iam/` | `access.sh` (administrators; lists participants; the one-time [switch](#migrating-an-older-installation)) |
| `deploy/` | `compose.yaml` (the VM's stack), `deploy.sh` (build, up, rollback, launcher, status) |
| `monitoring/` | `participant-access.sh` (prints the commands that give or take back read access to a participant's project; changes nothing) |
| `operations/` | `platform.sh` (reactivate, deactivate, status, logs, ssh, drain, help), `platform.cmd` (runs it on Windows), `backup.sh` (snapshot, list, restore) |
| `verify/` | `smoke.sh` (outside and inside checks); `kronosctl-access.test.sh` (local checks of `kronosctl`'s access commands and rollback guard: bash and python3, no cloud); `kronosctl-stop.test.sh` (local checks of [Stop](#stop-in-the-portal): as root on Linux, or in a container; its head has the command); `evidence-bucket.sh` (is the bucket for raw evidence as it has to be, who reaches it, and have you approved that; changes nothing); `kronosctl-evidence.test.sh` and `evidence-bucket.test.sh` (local checks of both, in a container too); `iam-trial.py` (step 3 of the [IAM trial](#iam-trial-e0b), writes the live IAP policy) |
| `teardown/` | `teardown.sh` |

## Prerequisites

- `gcloud` signed in as a project owner (or the roles each step needs), Docker for building, Git, bash 4+. The scripts are
  written for Cloud Shell, Linux and macOS. On Windows, Git Bash runs them and `gcloud compute ssh` uses PuTTY.
- For accounts of the organization the project belongs to, IAP uses Google's managed OAuth client: nothing to set up.
  Accounts outside the organization need a custom OAuth client and consent screen, made once in the console.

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

Then give the monitor [its permission](#the-monitors-permission), set `KRONOS_ACCESS_CHANGES=enabled` and run `deploy.sh up`
again, so that administrators can add participants in the portal. The page with [Wake Up](#wake-up) and
[raw evidence in Cloud Storage](#raw-evidence-in-cloud-storage) are optional and come last.
`foundation.sh` also enables the Cloud Run, SQL Admin, Redis and Monitoring APIs, because the monitor's calls count in the Kronos
project. Enabling an API can add bindings for Google's own service agents to the project's policy; that is expected when you
compare policies.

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
infra/gcp/iam/access.sh switch  # once, for an older installation (below); never revokes anybody
```

Who sees and may do what: [decisions 102 and 106](../../docs/decisions.md#shared-deployment). Everybody can save an application with
any address, but only an approved one can be tested. One benchmark runs at a time for all.

- **Approving a target:** once for its owner, under My App. Kronos proves nothing. Approve it only when you know that this person
  may send load there. A new scheme, host or port needs a new approval. "Revoke the target approval" refuses new benchmarks, not a
  running one.
- **Removing somebody:** Admin → Access, select, "Remove selected". The portal refuses them at once, IAP within minutes.
  Their applications and reports stay, and administrators can clean up kept test data. An administrator is removed from
  `KRONOS_ADMINS`, then `access.sh apply`, and their entry role in the Google Cloud console. With [Wake Up](#wake-up), also run
  `deploy.sh launcher` after a change of the administrators or the domains.
- **Limit:** `KRONOS_MAX_RUNS_PER_DAY` is optional, counts the last 24 hours and never applies to administrators. Empty means none.

### The monitor's permission

The monitor has one permission on the portal's IAP policy: the custom role `kronosParticipantManager` with only
`iap.webServices.getIamPolicy` and `iap.webServices.setIamPolicy`, bound on the project with the condition that it may grant
or remove nothing but the entry role, as the [IAM trial](#iam-trial-e0b) shows. Kronos never falls back to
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

Official benchmarks on this Kronos need them (decision 108); trials and custom benchmarks do not. An official run whose monitoring
is not ready is refused (`MONITORING_NOT_READY`). What is read and what it means is in
[architecture](../../docs/architecture.md#infrastructure-monitoring) and [workloads](../../docs/workloads.md#evidence-about-causes).

1. The owner of the application says where it runs and names the project with its 1 to 5 Cloud Run services and 1 to 3 Cloud
   SQL instances, and, only when they want it measured, up to 2 Memorystore for Redis instances: My App, "Manage",
   "Infrastructure monitoring". Outside Google Cloud, an administrator confirms it there instead, and steps 2 to 5 fall
   away; on another Google Cloud platform official runs are not possible yet.
2. An administrator approves the project once for this owner, under "Review monitoring …". Kronos cannot prove who owns a
   project, so approve only what you know. The approval prevents reading somebody else's project through the shared account.
3. Somebody with `resourcemanager.projects.setIamPolicy` **in the participant's project** runs the commands that the dialog
   shows: `roles/monitoring.viewer`, `run.viewer` and `cloudsql.viewer` for the existing Kronos account, never a key, and
   `redis.viewer` only to measure a named Redis instance. The same commands, or those for one custom role with only the
   needed permissions:

   ```bash
   infra/gcp/monitoring/participant-access.sh grant  <project> [--custom-role] [--with-redis]
   infra/gcp/monitoring/participant-access.sh revoke <project> [--custom-role]
   ```

4. "Check access" in the dialog says for each resource whether it can be read, and lists the other Cloud Run services and
   Cloud SQL instances of the project and the Cloud SQL instances that the services connect to. Each has to be named or
   marked as not part of the application. Redis instances are not looked for. A new role can take a few minutes. A check
   counts for 60 minutes and for the settings it saw. Later ones are repeated from the start page, also for runners (decision 119).
5. The owner confirms that no other Cloud Run service or Cloud SQL instance serves the application. Without the API of one
   of the two, Kronos cannot look, and official runs wait until it is enabled. A change of the settings or of the marks
   needs a new confirmation.

The viewer roles cover the measurements of the whole project. Google also returns the plain environment values of a Cloud Run
service; Kronos neither stores nor logs them. **To take the access back,** the participant removes the roles, an administrator
withdraws the approval, or the owner turns it off. Values already collected stay in the reports.

## IAM trial E0b

It shows that the monitor's permission, a **project-level binding with a condition** (variant A), allows nothing but the entry role.
Run it for every new organization, and again when the role or the condition changes. It needs the owner's approval, about 20
minutes, and a test member (`<TEST_ACCOUNT>`); a second temporary service account without keys works too, because the condition
looks at the roles that change, not at the kind of member. The trial uses a temporary service account `kronos-iam-trial`
without keys, never the VM's.

1. Save the IAP policy of `kronos-portal` and the project policy.
2. Create the role and the service account; the administrator gets `roles/iam.serviceAccountTokenCreator` on it; bind the role
   with the condition on the project; give `<TEST_ACCOUNT>` `roles/iap.settingsAdmin` on `kronos-portal` as the fixture for F4.
   Wait at least 7 minutes. Role and binding are the commands [above](#the-monitors-permission), with the trial account.
3. As the trial account, run `verify/iam-trial.py`; the call is at its top. It makes the monitor's REST calls, repeats A2 and A3 at
   the end, because otherwise the denials may come from a lost binding, and stops at the first forbidden change that is allowed.
   `gcloud iap web` does not work here: it first looks up the project, which the role does not allow, so its refusals prove nothing.

| Steps | Request | Expected |
|---|---|---|
| A1 to A3 | Read the IAP policy; add, then remove `<TEST_ACCOUNT>` with the entry role | Allowed; everybody else unchanged |
| E1 | Give the entry role to an address that does not exist | Refused by Google (400) |
| F1 to F3 | Grant `roles/iap.admin` to `<TEST_ACCOUNT>` or to the trial account itself, or `kronosParticipantManager` | Denied |
| F4 | Remove the fixture `roles/iap.settingsAdmin` | Denied |
| F5 | One change that adds the entry role **and** `roles/iap.admin` | Denied as a whole; policy unchanged |
| F6, F7 | The project policy; the IAP TCP policy | Denied |
| F8 | Grant `roles/iap.admin` to E1's address | Denied (403): Google checks the condition before the member |

**Result:** A1 to A3 allowed and F1 to F8 denied confirms variant A. Any F allowed: stop, clean up at once, and the owner
chooses between read-only participant management (`KRONOS_ACCESS_CHANGES=disabled`) and variant B, an unconditional binding on the
portal's backend service, which could also grant itself `roles/iap.admin` there. Nothing falls back to that role on its own.

**Cleanup, also after a failure:** remove every binding of `<TEST_ACCOUNT>` and of the trial account on `kronos-portal`, the
conditional project binding and the token-creator binding, and only then delete the service account (so that no
`deleted:serviceAccount` member remains). Keep the role only if the monitor uses it. Save both policies again: their
bindings must equal those from step 1 (etag and version may differ).

## Migrating an older installation

Only for an installation that still lists its participants in `access.json`; a new one starts without that list. The portal goes on
reading the list until the monitor has proven that it reads the same people from the IAP policy, so everybody keeps their access:

1. Save the IAP policy and the project policy. In `config/kronos.env` set `KRONOS_PARTICIPANT_DOMAINS` and
   `KRONOS_ACCESS_CHANGES=disabled`, and keep `KRONOS_PARTICIPANTS`: an older checkout would revoke everybody without it.
2. Run `provision/foundation.sh`, `provision/vm.sh`, `operations/platform.sh refresh`, `deploy/deploy.sh up` and `verify/smoke.sh`.
3. Give [the monitor's permission](#the-monitors-permission). `access.sh list` has to say *the switch keeps everybody's access*.
4. `access.sh switch`. It is refused unless a reading under 5 minutes old has exactly the participants of `access.json`.
5. Set `KRONOS_ACCESS_CHANGES=enabled`, run `deploy.sh up`, and remove `KRONOS_PARTICIPANTS`.

## Rollback

None of this has been tried on Google Cloud yet.

- `deploy/deploy.sh rollback` returns to the previous Compose file and image digests. `kronosctl` **refuses** a version that knows only
  older data (`KRONOS_DATA_SCHEMA`, decision 106), because an older portal would ignore the role Viewer, exclusions and
  revocations. Then fix forward, or restore the snapshot.
- `operations/backup.sh restore pre-deploy-<commit>-<time>` returns the whole data disk: data, compose file, previous release and
  settings of that moment. Everything written since is lost. Afterwards set `KRONOS_EXISTING_DATA_DISK` to the new disk; the
  script prints it. IAM is not on the disk and stays as it is. While the disks are exchanged, nobody can start the VM with Wake Up;
  if the restore fails, the script says how to allow it again.
- A rollback to a version from before the switch writes the participants that the monitor last read back into `access.json`, and is
  refused when that reading is older than 15 minutes. It never changes IAM.
- **Roll the deployment back before you remove the monitor's permission**, or participants are locked out after 15 minutes. To stop
  only the changes, set `KRONOS_ACCESS_CHANGES=disabled` and run `deploy.sh up`.
- The page with Wake Up: `gcloud run services delete kronos-launcher --region <region>`. Nothing else depends on it.
- With [raw evidence in Cloud Storage](#raw-evidence-in-cloud-storage), `kronosctl` also refuses a version or setting that could not
  bring back files that are only in the bucket. Nothing has changed then, but Kronos stays paused: `platform.sh undrain`. Go back to
  `copy` first.
- **A rollback never lets more raw evidence out.** The mode becomes the lower one of now and then (`disk`, `copy`, `move`), and the
  bucket and its approval stay those of now. Only `deploy.sh up` raises the mode. After a restored snapshot nothing is uploaded and
  nothing leaves the disk, unless its setting is exactly the one of now, until `deploy.sh up` has checked it.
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
  Docker starts). The VM's service account has no keys. It may read images and the measurements of the Kronos project, what
  participants give it in theirs, and in the bucket for raw evidence, if there is one, create, read, list and delete objects.
- **Monitor:** the only container with a Google token. It is alone on `kr-mon`, which reaches the metadata server and the
  internet, but no private range and not the VM. It has its own user (10002) and a read-only file system, keeps its token in memory,
  sees no keys, runs, configurations or owners, and asks only Google's fixed addresses; of the IAP policy only the portal's
  (`KRONOS_IAP_RESOURCE`). What it may change: [architecture](../../docs/architecture.md#participant-access). The portal may not write
  its results, only delete them. It uses the VM's account, so it could technically reach the bucket for raw evidence; its code does not.
- **Raw evidence** holds everything that an application answered and reported, so it counts as sensitive, in the bucket too. In the
  portal only the owner of the application and administrators can download it, and portal and runner cannot reach the bucket. Access can
  also come from the project, a folder or the organization, and Google's own service accounts have some, so **it is not proven that
  access is restricted** while a policy of these cannot be read. `verify/evidence-bucket.sh` lists what it finds, and nothing leaves the
  VM without the owner's [approval](#raw-evidence-in-cloud-storage). It knows the usual ways to a bucket, not every one: it does not
  resolve the members of groups, nor folders with rights of their own in a bucket that existed before.
- **Stop:** the portal can only leave a file for the VM, which never reads its content. Somebody who took over the portal could use
  it to switch Kronos off while nothing runs, but not to run anything on the VM.
- **Wake Up:** the launcher checks IAP's signed token like the portal, and starts Kronos only for people in the portal's IAP policy and
  only from its own page. Its Google account has no key and the custom role `kronosLauncher` (`compute.instances.get`,
  `compute.instances.start`, `compute.backendServices.get`, `iap.webServices.getIamPolicy`), bound only on the VM, the portal's backend
  service and the portal's IAP policy. Its second role, `kronosLauncherGroup`, holds only `compute.instanceGroups.get`: without it Google
  refuses the question for the portal's health. It is bound on the project, because Google allows no smaller place for it. What somebody
  who took over the launcher could do: [decision 113](../../docs/decisions.md#shared-deployment).
- **Data:** `/srv/kronos` is a separate disk with a marker file; without it nothing starts, and a disk with data is never
  formatted. Management keys stay in `secrets/` (mode 0700), readable by the runner only read-only. `kronos.env` and
  `access.json` are never in Git.

## Operation

The platform runs on demand: when nobody tests, deactivate it or use [Stop in the portal](#stop-in-the-portal). Nothing stops it
by itself. Everybody with access can start it with [Wake Up](#wake-up). One command each, safe to repeat, from the repository
root: `reactivate`, `deactivate`, `status`; `help` lists all.

```bash
infra/gcp/operations/platform.sh status           # Git Bash, Linux, macOS, Cloud Shell
```

```powershell
.\infra\gcp\operations\platform.cmd status        # PowerShell; in Command Prompt without .\
```

`platform.cmd` finds Git Bash (next to `git` on the PATH, then where Git for Windows is installed) and runs `platform.sh`
with the same arguments and exit code, from any folder. Errors name the fix: Git Bash missing, `config/kronos.env`
missing, or a Google Cloud sign-in that has expired (`gcloud auth login`). gcloud uses PuTTY for SSH on Windows.

- **deactivate** pauses new benchmarks and cleanups, waits until none runs (it never interrupts one; after
  `KRONOS_DRAIN_TIMEOUT_MINUTES` it gives up, allows them again and stops nothing), stops Kronos and the VM, scales the
  Cloud Run services listed in `KRONOS_CLOUD_RUN_SERVICES` to zero minimum instances (the previous value is kept as a
  label on the service), and verifies. Its pause ends when the VM starts again, whoever starts it; one from before it stays.
- **reactivate** restores that scaling, starts the VM and Kronos, checks the data disk, the portal and the worker's sign of
  life, then allows benchmarks again and prints the portal address once the load balancer sees it.
- **status** shows the VM, portal and worker health, the load balancer's view, Cloud Run scaling, a running or requested
  benchmark, requested cleanups, kept test data, and overall `ACTIVE`, `INACTIVE` or `DEGRADED` (also when running but
  paused, or partly deactivated; the line says what to run), or `CHANGING` while the VM starts or stops.

**Open collections:** deactivate does not wait for infrastructure measurements that Google has not published yet (about
7 minutes after a load). It names how many are open, and they go on after the next start. Google keeps these metrics for
about six weeks; after that, the report says that there is no data.

Each step prints a line. reactivate ends with `Result: ACTIVE` and the portal address, deactivate with `Result: INACTIVE`.
When one fails, it says at which step, and running the same command again is safe.

Only resources named in `kronos.env` are touched; never participant applications, other projects or reused resources.
Disks, configuration, reports, keys, network, IAM, certificate and kept test data stay as they are. While deactivated,
the fixed costs below continue. A crash or reboot during a run is handled by the worker's recovery, as locally.

### Stop in the portal

Administrators can stop Kronos in the browser too, without this repository or `gcloud`: at `https://<portal>/admin/stop`, which has
no menu entry (decision 112). The VM is off within about a minute, or the page says why Kronos goes on running:

| It goes on while | Until |
|---|---|
| A benchmark, a trial or a cleanup waits or runs, also a cleanup or recovery after a crash | It has ended |
| Infrastructure measurements are not finished | Normally 7 to 10 minutes after the load, at most about 25 |
| A change of participants waits for the monitor | Normally less than a minute |
| Kronos is paused: a deployment is running or has failed, or somebody used `drain` | A deployment succeeds, or somebody uses `undrain` or `reactivate` |
| Something cannot be read, or the VM does not answer | An administrator has looked: `platform.sh ssh`, then `sudo journalctl -u kronos-stop` |

- **The way out is `deactivate`.** It does not wait for measurements and participant changes, which go on after the next start. When the
  monitor does not run, only `deactivate` can stop Kronos while measurements are open.
- Kept test data, and a cleanup that has failed, do not hold Stop back. The first waits for a person, the second is tried again
  after the next start.
- Admin → Audit shows who asked and why it was refused. While Kronos is off, its address shows an error page of Google;
  [Wake Up](#wake-up) or `reactivate` starts it again.
- If the VM cannot be switched off, Kronos starts again and the page says so.
- Stop leaves the Cloud Run services in `KRONOS_CLOUD_RUN_SERVICES` as they are. Only `deactivate` scales them, also afterwards.

### Wake Up

A small page of its own that also answers while Kronos is off (decision 113). Everybody with access starts Kronos there, without this
repository or `gcloud`, and sees when it is ready, after about 2 minutes. It links to Kronos and to
[Stop](#stop-in-the-portal). How it works: [architecture](../../docs/architecture.md#starting-the-vm). To set it up, after
`deploy.sh up` with the same commit:

```bash
infra/gcp/provision/launcher.sh       # once: its Google account and what that account may do
infra/gcp/deploy/deploy.sh launcher   # the page itself, from the worker's image; prints its address
infra/gcp/verify/smoke.sh outside     # checks among other things that nobody gets in without sign-in
```

- **`launcher.sh` may stop the first time** and say that its role does not exist. Google does not know the new role yet: run it again.
- **Tell people the new address.** The portal's own address shows only Google's error page while Kronos is off.
- **Run `deploy.sh launcher` again** after every new version, because `deploy.sh up` leaves the page alone, and after a change of
  `KRONOS_ADMINS` or `KRONOS_PARTICIPANT_DOMAINS`.
- **Who:** every account of the participants' domains can open the page. When their organization has more domains, Google lets in the
  accounts of all of them. Only administrators and participants can start Kronos. After a change in Admin → Access, Google may need a
  few minutes.
- **Admin → Audit** shows once that the IAP policy was changed outside Kronos: that is `launcher.sh`.
- **Who started Kronos** is in the log of the Cloud Run service for 30 days, and for 400 days in Google's audit log of the VM, as the
  reason of the request (in base64).
- **"Kronos does not answer":** the VM is on, but the portal is not healthy 5 minutes after the start, or for 2 minutes later on.
  `platform.sh status` and `platform.sh boot-log` show more.
- **"Kronos is off for maintenance":** `backup.sh restore` is exchanging the disks, or has failed and said how to go on. For other work
  on the stopped VM, give it the same label yourself: `kronos-maintenance`, with any value.

### Raw evidence in Cloud Storage

Optional (decision 120). The raw requests (`records.txt`) and the audit answers (`audit.json`) are by far the largest files of a run.
`KRONOS_EVIDENCE` in `kronos.env` says where those of finished runs are. Everything else always stays on the data disk. **The shared
prototype runs with `copy`;** `move` is [not approved](../../docs/status.md#raw-evidence-in-cloud-storage). How it works:
[architecture](../../docs/architecture.md#raw-evidence-in-cloud-storage).

| `KRONOS_EVIDENCE` | On the data disk | In the bucket |
|---|---|---|
| `disk`, the default | Everything | Nothing new |
| `copy` | Everything | A checked copy. This is a backup, and the disk goes on growing |
| `move` | The files of the last day, and for a day what somebody has downloaded | The only place after that day |

**First `copy`:**

```bash
infra/gcp/provision/storage.sh                 # the bucket, its role and who gets in; run it again when Google does not know the role yet
infra/gcp/verify/evidence-bucket.sh copy       # reads only: its settings, everybody who can reach it, and what you have to approve
# Read the list. Then set KRONOS_EVIDENCE=copy and the approval in kronos.env
infra/gcp/provision/vm.sh                      # hands the program to the VM
infra/gcp/operations/platform.sh refresh       # installs and starts it there
infra/gcp/deploy/deploy.sh up                  # checks again, and from then on the VM uploads real evidence
```

**Your approval** (`KRONOS_EVIDENCE_ACCESS_APPROVED`) is a value that `evidence-bucket.sh` prints. It fits only this bucket, these
settings and these people. `deploy.sh up` checks it each time and changes nothing without it, so after any change you look again.

- **A `FAIL` cannot be approved.** Public access, somebody else with a right on the objects, or a rule that deletes or locks them has to go.
- **"NOT proven to be restricted"** means that the script could not read every policy. Ask somebody who can. To accept it all the same is a
  security exception: also write down in `KRONOS_EVIDENCE_ACCESS_EXCEPTION` who decided it, when and why. The VM's configuration keeps
  the sentence, and it does not cover the next policy that cannot be read. What the exception of the prototype covers:
  [decision 120](../../docs/decisions.md#shared-deployment).
- **The VM cannot see these policies.** What changes between two deployments is noticed only at the next check, so run
  `evidence-bucket.sh` after every change of roles too. To stop uploading at once, deploy `disk`, or `copy` with an empty approval when
  `move` is in force.

The VM copies every 15 minutes, only while no benchmark and no cleanup waits or runs. On the VM (`platform.sh ssh`):

```bash
sudo systemctl start --no-block kronos-evidence-archive.service                      # copy now
sudo kronosctl evidence-state                                                        # what is where, compared with the bucket
sudo journalctl -u kronos-evidence-archive.service -u kronos-evidence-fetch.service  # what it did, and why something failed
```

**Then `move`,** a decision of its own, because it takes files off the disk. `deploy.sh up` refuses it until both are true:

- **`copy` has proven itself on the VM:** every run that ended more than an hour ago has its copy, there is no problem and no copy is gone,
  and files have really come back from this bucket. For that, put the raw files of one run aside on the VM and download its
  evidence. `sudo kronosctl evidence-allows move <bucket>` says what is missing.
- **You have approved how old states of the data fit to it** (`KRONOS_EVIDENCE_MOVE_APPROVED`): `evidence-bucket.sh move` checks that
  deleted objects outlive the daily snapshots, names every snapshot and disk without an end, and prints the value. Read *Snapshots* below
  and try `backup.sh restore` before you set it. It is asked only when `move` begins, because every deployment adds a snapshot.

The first files leave the disk a day later at the earliest.

**Downloads** look the same in every mode. When the files are not on the disk, the portal waits until the VM has brought them back. While
a benchmark sends load they have to wait, for at most 4 minutes; then the download fails, and works again later.

**The way back:** set `copy` and deploy. The VM brings everything back and checks it. When `evidence-state` says that everything is on
the disk for good, `disk`, an older version, another bucket or a move to another project is possible; `kronosctl` refuses them before
that. The way back also works without an approval; then nothing is uploaded meanwhile.

**Another bucket** needs its own approval. Every run gets a copy there. The VM deletes nothing in the earlier bucket: do that by hand.

**"Not approved on this VM"** in `evidence-state`: the setting is not the one that the last deployment or rollback has accepted, for
example after a restored snapshot. Files only come back. `deploy.sh up` checks it and ends that.

**A copy that disappears** is made again from the disk, when the files there are still those that were copied. When they are only in the
bucket, `evidence-state` names the run. Restore the object as below. The next archive compares it with the checksums on the disk and
only then relies on it.

**Deleted reports:** with `copy` and `move`, the VM deletes the copy when it copies the next time. With `disk` it deletes nothing in
the bucket, so copies of deleted reports stay there until you set `copy` again or delete the bucket.

**Snapshots:** `storage.sh` lets Google keep deleted objects for a week longer than the daily snapshots (`KRONOS_SNAPSHOT_DAYS`).
When a restored snapshot brings back a report whose copy was deleted, restore the object too:

```bash
gcloud storage objects list "gs://<bucket>/raw-evidence/<run-id>.zip" --soft-deleted     # shows its generation
gcloud storage restore "gs://<bucket>/raw-evidence/<run-id>.zip#<generation>"
```

Snapshots of deployments and by hand have no end, and neither has the old disk that `backup.sh restore` keeps, with its snapshots. A state
from before `move` holds the raw files itself. One from later needs the bucket: a report that was deleted longer ago than Google keeps
objects comes back, but its evidence can no longer be downloaded.

**A bucket of your organization:** name it in `KRONOS_EXISTING_EVIDENCE_BUCKET`. `storage.sh` then only creates the role and says what
the owner of the bucket has to do.

### Deploying and removing

`deploy/deploy.sh up` builds images from the committed tree, snapshots the data disk, drains, waits until idle, switches, checks
health and undrains. The tag of an image is the last commit that changed one of its sources, so a change of scripts, or of documents
that participants cannot download, deploys without a new image, and the version that runs may be older than the last commit. If the
new version is unhealthy, Kronos stays drained: `platform.sh logs` shows why, and [Rollback](#rollback) says how to return. When
`kronosctl.sh`, `evidence.py` or `vm-startup.sh` changed, run `provision/vm.sh` and `operations/platform.sh refresh` before it.

**Portal, runner and monitor are released together, from one commit, and rolled back together.** The runner and the monitor are the
same image, `worker`. They share files and rules with the portal, such as what an official run needs: an older monitor would keep an
official run from starting because of a Redis that it cannot read, although the portal calls it a warning. `deploy.sh up` and
`rollback` always switch all three; never change one of the two images in `kronos.env` by hand. Locally, build them together:
`docker compose build portal runner`. Pages that are still open show the old portal until they are loaded again.

`teardown/teardown.sh` refuses while test data is kept at a participant's application, and keeps the data disk and its
snapshots unless `--delete-data` (final snapshot, typed confirmation). It never removes reused resources, the project
or the bucket with raw evidence, which may be the only place of those files. The custom roles stay, without anybody who holds them.

## Costs

List prices of December 2026 for `asia-southeast1`, in USD.

| Fixed, also while deactivated | per month |
|---|---|
| Global forwarding rule ($0.025/h) | 18.25 |
| Cloud NAT address ($0.005/h) and gateway (about $0.0014/h per VM) | about 4.70 |
| Boot disk 20 GB and data disk 50 GB, pd-balanced ($0.11 per GB-month) | 7.70 |
| Snapshots ($0.061 per GB-month, incremental), Artifact Registry | about 1.50 |
| **Total idle** | **about 32** |

The monitor adds no resource; a collection makes a few dozen small queries per attempt to the Monitoring API. The page with Wake Up
should cost nothing: it runs only while somebody opens it, far below Cloud Run's free amount. Raw evidence in Cloud Storage should
cost less than $1 a month, also after a year with many runs. It keeps the data disk from filling up, but does not make it cheaper.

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
