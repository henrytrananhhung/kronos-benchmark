# Requirements before a shared deployment on Google Cloud

The local prototype is safe because only its owner can reach it: no login, ports on 127.0.0.1, private targets allowed.
A shared service accepts addresses from other people and sends credentials and load to them. Each point says whether it is
built. **All of it must be done and tested before anyone else can use a shared deployment.**

The shared deployment is **Phase 7** (decision 101), brought forward before Phase 6. Checkpoint A (deployment, Google
sign-in through IAP, administrators only) is deployed, see [infra/gcp](../infra/gcp/README.md). Checkpoint B (decision 102)
is deployed too, so far for the administrator only. No participants before its live checks pass ([status](status.md#remaining-live-verification)).

## 1. Target validation

| Requirement | State |
|---|---|
| `KRONOS_ALLOW_PRIVATE_TARGETS` is never on | Off by default and in `infra/gcp/deploy/compose.yaml`; on in the local `compose.yaml` |
| Refuse loopback, private, link-local, metadata, multicast and unspecified addresses | Done for IPv4 and IPv6 in `TargetPolicy` |
| Also refuse carrier-grade NAT (100.64.0.0/10), other reserved ranges, and IPv4 addresses hidden in IPv6 | Done in `TargetPolicy`; k6 gets the same ranges |
| Only allow targets that an administrator has approved for that participant, so that nobody can send load to a third party | Done in the portal. The administrator checks by hand that the participant may test the target; Kronos proves nothing |
| Only allow agreed ports | Done: HTTPS on port 443, with `KRONOS_REQUIRE_HTTPS` in the worker and always in the portal of a shared deployment |
| Decide whether `managementAuth` `NONE` is allowed. Without a key, only the network or IAM protects Seed, Audit and Cleanup of a participant | Allowed; the portal explains the risk |
| Network rules (VPC firewall, egress) that block internal ranges even if the program has an error | Done in Checkpoint A |

## 2. DNS rebinding

A name that changes after the check could lead requests and credentials to an internal address. Done, without fixing the
name to one address, because that would change how the load reaches the participant (decision 102):

- **Java** checks the addresses at every lookup of the target's name (`GuardedLookup`), not only before the run.
- **k6** checks the address of every connection (`blacklistIPs`). The plan names the ranges; without them k6 does not start.
- The certificate has to match the host name, and the network rules of Checkpoint A block internal ranges besides.
- Not prevented: a name that changes to another *public* address. The certificate check is the protection there.

## 3. HTTPS

- Refuse `http://` targets outside local development. Login data and the management key would be readable on the way. Done
  (`KRONOS_REQUIRE_HTTPS`).
- Certificates must be valid. There is no switch to ignore errors.
- Redirects are not followed. Done.
- The portal itself is reachable only through HTTPS and a login.

## 4. Resource limits

| Limit | Why |
|---|---|
| Who may start a run, and how many per participant and day. Done: the owner of the application at an approved target; an optional number (`KRONOS_MAX_RUNS_PER_DAY`), without a default | Load costs money on both sides |
| One run at a time for each worker. Done through the global lock | Two runs would disturb each other's measurements |
| Largest users, rate, duration, virtual users and executions. Done in `Workloads.LIMITS` for the local runner | The numbers were measured on a laptop and must be set again for the cloud worker |
| Largest size of a configuration, an answer and an audit | A huge answer could exhaust the worker's memory |
| CPU, memory and disk of the containers, and how long results are kept | One run must not harm the machine |
| Longest time of a run. Done through `mustEndBy` | A hanging run must end |

## 5. Participants behind Google Cloud IAM

Not built. Phase 5 at the earliest, and only with the owner's approval. A Cloud Run service that is not public refuses every
request without a Google-signed ID token, before the application sees it.

- **Two separate logins.** IAM decides whether Kronos may reach the service. The application's own login (`applicationAuth`)
  and its management authentication (`managementAuth`) decide what it may do there. Both must work in the same request.
  Neither `applicationAuth` `NONE` nor `managementAuth` `NONE` switches IAM off.
- **An attached service account is not enough.** It authenticates no request by itself. The worker has to ask the metadata
  server for an ID token whose audience is the URL of the service, and send it with every request of Java and k6.
- **Permission:** the participant gives the worker's service account the role Cloud Run Invoker on that one service.
- **Two logins in one header:** when the application itself uses `Authorization`, the IAM token has to travel in
  `X-Serverless-Authorization`. This needs a test with both.
- **Renewal:** an ID token lives for about one hour. A run must get a new one in time without Java calls during the load.
- **No JSON key files.** Kronos never asks participants for service account keys and never stores any.
- The metadata server stays blocked as a target. Only the worker's own code for tokens may call it.

## 6. Validation by the Claude Code plugin

Not built for a shared portal; the plugin validates against a local one (decision 91). It calls `GET /api/contract` and
`POST /api/previews` of the address the participant configures, from the participant's computer, and never follows a
redirect. Before it can use a shared portal:

- **Login.** The cloud portal uses IAP (decision 101); the plugin cannot pass it, and there are no public validation
  endpoints. Until a later decision, participants validate against a local portal and import the configuration in the cloud
  portal. The designs considered before: an identity-aware proxy or Cloud Run IAM in front
  of the portal, with the plugin's hook asking `gcloud auth print-identity-token` itself; or a portal API token for each
  participant, kept as a `sensitive` plugin setting in the system's credential store and given to the hook as an
  environment variable. Either way the credential stays in the hook process, never in Claude's context or a command line.
- **Limits:** the size limit of section 4 for previews, and a rate limit per participant, because every write of the
  configuration calls Kronos.
- **Addresses:** a configuration for a shared deployment cannot name `host.docker.internal`; participants need to be told
  which address Kronos reaches.

Until then, validation against a shared deployment cannot be tested.

## 7. Already planned elsewhere

Keys in Secret Manager instead of a volume, a virtual machine for each worker, and a check that every business API really
requires the login (Phase 5).

## 8. Reading a participant's infrastructure measurements

Built (decision 104), required for official runs since decision 108; not yet deployed or tried with a real project.

| Requirement | State |
|---|---|
| No service account keys, and no broad roles | Done: the participant gives the existing Kronos account `roles/monitoring.viewer`, `roles/run.viewer`, `roles/cloudsql.viewer` and `roles/redis.viewer`, or a custom role with `monitoring.timeSeries.list` and `list` and `get` of Cloud Run services, Cloud SQL and Redis instances. All kinds, because the access check lists what the project holds. No API has to be enabled for a kind the application does not use: when Google says that it is disabled, the owner confirms that the application uses none, and a named or connected resource of that kind blocks |
| Nothing that serves the application is left out | Done for what Google lists: every Cloud Run service, Cloud SQL and Redis instance of the project is named or marked as not part, and linked Cloud SQL instances are named; the owner confirms the rest. Not detectable: a database reached by address instead of the Cloud SQL connection, or a resource in another project |
| An official run never counts without its evidence | Done: refused before it exists when not ready; the worker waits for the monitor's confirmation before Seed; the official record says what is missing. It never changes a verdict |
| Nobody reads another participant's project through the shared account | Done: an administrator approves each project once per owner. Kronos cannot prove who owns a project |
| Only the container that needs it gets a Google token | Done: only the monitor reaches the metadata server; portal and runner stay blocked |
| No secrets from a service's configuration | Done: Google returns the plain environment values of a Cloud Run service with its configuration. Kronos keeps only the named sizes and limits, and neither stores nor logs the rest. Secrets belong in Secret Manager anyway |
| No names for readers of a published report | Done: numbers only, also in error texts and charts. People with a role on the application see the names (decision 106) |
| Taking the access back | The participant removes the roles; an administrator withdraws the approval; the owner turns it off. Values already collected stay in the reports |

The viewer roles allow reading the measurements of the **whole project**, not only of the named resources, and listing
its Cloud Run services, Cloud SQL and Redis instances. The Kronos project needs the Redis API enabled for the monitor.

## 9. Who may enter the shared portal

Built (decision 107) and deployed on 2026-12-23. Adding and removing a participant in the Admin UI is simulated locally, not yet done on Google Cloud.

| Requirement | State |
|---|---|
| One source of truth for participants | Done: the entry role in the portal's IAP policy. Administrators stay in the deployment configuration until the Landing Zone decides otherwise |
| The browser and the portal never hold a Google credential | Done: the portal writes a request; only the monitor talks to Google |
| Nothing else in the policy changes | Done: only `user:` members of the unconditional entry binding; other bindings, conditions and settings stay as they are; writes use the etag |
| No escalation through the monitor | Done (D7, variant A): a custom role with only the two IAP policy permissions, on the project with the condition that it grants nothing but the entry role. The trial E0b on Google Cloud confirmed that every other change is denied. Never `roles/iap.admin`. Metadata isolation was checked right before the permission was given |
| Removal takes effect at once in Kronos | Done: a pending removal is refused at the next request; IAP follows within minutes |
| A stale list never admits anybody | Done: older than 15 minutes, only administrators enter; older than 5, changes and approvals wait |
| Changes outside Kronos are visible | Done: every reading compares the etag; the access page and the audit say what changed |
| The migration and a rollback lock nobody out | Done: participants of `access.json` stay admitted until the monitor read the same people; a rollback across the switch writes them back from the last reading. Tested locally, not on Google Cloud |
