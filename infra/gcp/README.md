# Kronos on Google Cloud (Phase 7 prototype)

A functional prototype, not the enterprise deployment. One private VM runs the existing Compose stack (portal and runner);
the only public entry is HTTPS through a load balancer with Identity-Aware Proxy (IAP). Every name is a setting in
`config/kronos.env`, and existing organization resources can be reused, so a move into a Landing Zone changes that file,
not the code. The local workflow (`compose.yaml` at the repository root) is unchanged.

**Checkpoint A** (this state): deployment, Google sign-in, administrators only. Participants are not added before
Checkpoint B (ownership, target approval, DNS pinning) is accepted.

```
Internet --HTTPS 443--> global Application Load Balancer + managed certificate + IAP --HTTP 8090--> kronos-vm (internal IP only)
Admin    --IAP TCP forwarding (35.235.240.0/20)--> SSH 22 --> kronos-vm (OS Login)
kronos-vm --> Cloud NAT (reserved address) --> participant applications, Google APIs
```

| Folder | What |
|---|---|
| `config/` | `kronos.env.example` (all settings, copy to `kronos.env`, git-ignored); `common.sh` (shared by the scripts) |
| `provision/` | `foundation.sh` (project, APIs, image repository, service account), `network.sh` (VPC, NAT, firewall), `vm.sh` (data disk, snapshots, VM), `load-balancer.sh` (HTTPS, certificate, IAP); `vm-startup.sh` and `kronosctl.sh` run on the VM |
| `deploy/` | `compose.yaml` (the VM's stack), `deploy.sh` (build, up, rollback, status) |
| `operations/` | `platform.sh` (reactivate, deactivate, status, logs, ssh, drain, help), `platform.cmd` (runs it on Windows), `backup.sh` (snapshot, list, restore) |
| `verify/` | `smoke.sh` (outside and inside checks) |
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

## Security

- **Sign-in:** IAP lets in only accounts with `roles/iap.httpsResourceAccessor` on the backend service. The portal checks
  IAP's signed token itself (ES256, Google's keys, issuer, exactly this backend's audience, expiry; Nimbus JOSE+JWT), then
  `/srv/kronos/access/access.json`. Until Checkpoint B only its `admins` may use the portal; others get 403
  `NOT_REGISTERED`. `deploy.sh` writes the administrators from `KRONOS_ADMINS` and keeps any other entry.
- **Network:** no public VM address. Ingress only from the load balancer and health check ranges to port 8090, and from
  IAP's range to SSH. Egress to private ranges is denied in the VPC. On the VM, the containers on `kr-app` cannot reach
  the metadata server (no service account token), private ranges or the VM itself (`kronosctl firewall`, applied before
  Docker starts). The VM's service account has no keys and may only read images.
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

Running: n2-standard-8 = 8 vCPU × $0.038999 + 32 GB × $0.005226 = **$0.479/h**, plus NAT data processing
($0.045/GB, about $0.05 per sustained run). 40 hours a month: about $19, so about $51 in total. Around the clock: about
$350 a month for the VM.

## Claude Code plugin

The plugin's automatic validation cannot reach a portal behind IAP; there are no public validation endpoints. Participants
validate with the plugin against a local portal, or leave `portal_url` empty, and then import
`kronos-configuration.json` in the cloud portal, which runs the same validation. Authenticated plugin validation is a
later decision.
