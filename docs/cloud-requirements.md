# Requirements before a shared deployment on Google Cloud

The local prototype is safe because only its owner can reach it: no login, ports on 127.0.0.1, private targets allowed.
A shared service accepts addresses from other people and sends credentials and load to them. Nothing below is built yet
unless it says so. **All of it must be done and tested before anyone else can use a shared deployment.**

The shared deployment is **Phase 7** (decision 101), brought forward before Phase 6. Checkpoint A (deployment, Google
sign-in through IAP, administrators only) is implemented in [infra/gcp](../infra/gcp/README.md); nothing has been created in any
cloud yet. The points below belong to Checkpoint B and must be done before any participant uses the deployment.

## 1. Target validation

| Requirement | Today |
|---|---|
| `KRONOS_ALLOW_PRIVATE_TARGETS` is never set | Off by default; on in `compose.yaml` |
| Refuse loopback, private, link-local, metadata, multicast and unspecified addresses | Done for IPv4 and IPv6 in `TargetPolicy` |
| Also refuse carrier-grade NAT (100.64.0.0/10), other reserved ranges, and IPv4 addresses hidden in IPv6 | Missing |
| Only allow targets that an administrator has approved for that participant, so that nobody can send load to a third party | Missing |
| Only allow agreed ports | Missing |
| Decide whether `managementAuth` `NONE` is allowed. Without a key, only the network or IAM protects Seed, Audit and Cleanup of a participant | Allowed; the portal explains the risk |
| Network rules (VPC firewall, egress) that block internal ranges even if the program has an error | Missing |

## 2. DNS rebinding

Java resolves the name and checks every address once, before the run. The Java HTTP client and k6 then resolve the name
again, so a name that changes in between could lead requests and credentials to an internal address.

- Resolve once per run, check the addresses, and use exactly those for every connection of Java and k6. The host name
  stays in the `Host` header and for checking the certificate. k6 offers the `hosts` and `blacklistIPs` options for this.
- Needs a test with a name whose address changes after the check.

## 3. HTTPS

- Refuse `http://` targets outside local development. Login data and the management key would be readable on the way.
- Certificates must be valid. There is no switch to ignore errors.
- Redirects are not followed. Done.
- The portal itself is reachable only through HTTPS and a login.

## 4. Resource limits

| Limit | Why |
|---|---|
| Who may start a run, and how many per participant and day | Load costs money on both sides |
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
