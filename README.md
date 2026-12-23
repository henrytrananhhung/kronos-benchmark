# Kronos Benchmark

Kronos benchmarks parking reservation applications built in any language. It sends the same workload to each one, checks
the outcome against facts the application reports, and writes one consistent result.

It runs on one computer with Docker Compose, and as a shared prototype on Google Cloud. What works today,
what is open and what has not been tested: [docs/status.md](docs/status.md).

## Parts

| Part | What it does |
|---|---|
| `contract` | What a participant implements: OpenAPI, JSON Schemas, examples |
| `core` | Shared Java library: validation, mapping, request building |
| `worker` | Command line program that runs a benchmark. Uses k6 to send the load |
| `mock-app` | A small parking application, used to develop and check Kronos |
| `portal` | Web application: describe an application, run benchmarks, read reports. `backend` is Spring Boot, `frontend` Angular |
| `integration-kit` | Claude Code plugin that helps participants write their configuration |
| `infra/gcp` | Scripts and instructions for the shared deployment on Google Cloud |
| `docs` | Architecture, decisions, workloads, participant guide, cloud requirements, status |

## Requirements

Docker with Compose. To build outside Docker you also need Java 21 and Node.js 24.15 or later.

## Start

Windows PowerShell:

```powershell
Copy-Item .env.example .env    # then change KRONOS_MANAGEMENT_KEY
docker compose build
docker compose up -d --wait mock portal runner
```

macOS or Linux:

```bash
cp .env.example .env           # then change KRONOS_MANAGEMENT_KEY
docker compose build
docker compose up -d --wait mock portal runner
```

Then open http://localhost:8090.

Only Windows on amd64 has been tested.

## Run a benchmark in the browser

1. **My App:** choose *Connect an application*. Five steps lead from the address to a small integration trial. You can stop
   and continue later. New to Kronos? Read the *Integration Guide* at the top of every page. *Explore a working demo* opens a finished setup with the
   mock, with its key and without an import. Choose whether it answers synchronously, asynchronously or as a mixture (hybrid).
   The last two need an application that does not start by itself:
   `docker compose --profile async up -d --wait mock-async mock-hybrid`.
2. **Run Benchmark:** choose the integration trial, an official benchmark or a custom one, and start. The page shows each
   step, and you can cancel.
3. **Reports:** read, print or download the result.

- An application on your own computer has the address `http://host.docker.internal:<port>`, because Kronos runs in a container.
  With Docker Engine on Linux the name leads to the host's bridge address (`172.17.0.1` unless the daemon sets another):
  the application must listen on it or on `0.0.0.0`, not only on `127.0.0.1`, and a firewall such as `ufw` or `firewalld`
  must let the containers in. `0.0.0.0` also opens the application to your network, so keep it a test environment.
  Docker Desktop on Windows and macOS needs none of this.
- `portal` is the web application. `runner` is the worker that waits for its requests. No benchmark starts without it.
- The local portal has no login, so it listens only on this computer.

## Run a benchmark on the command line

This works without the portal.

```bash
docker compose run --rm worker validate --config /configs/standard-seed.json
docker compose run --rm worker run --config /configs/standard-seed.json --preset trial
docker compose run --rm worker run --config /configs/standard-seed.json --preset race
docker compose run --rm worker run --config /configs/standard-seed.json --preset custom --shape race --users 100
docker compose run --rm worker recover       # after a worker ended unexpectedly
```

- All presets, options and limits: [docs/workloads.md](docs/workloads.md).
- `/configs` is `contract/examples`. Set `KRONOS_CONFIG_DIR` in `.env` to use your own folder.
- `custom-seed.json` and `custom-api.json` need the second mock: `docker compose up -d --wait mock-custom`.
- `no-login.json` needs a third one: `docker compose --profile no-login up -d --wait mock-no-login`.
- `no-authentication.json` needs a fourth one, which checks no key and no login:
  `docker compose --profile no-auth up -d --wait mock-no-auth`.
- `mock-async.json` and `mock-hybrid.json` need the applications that accept work and finish it later:
  `docker compose --profile async up -d --wait mock-async mock-hybrid`.
- In Git Bash on Windows, first run `export MSYS_NO_PATHCONV=1`. Otherwise it changes `/configs` to a Windows path.
- Ctrl+C stops the load, removes the test data and writes an INCOMPLETE result.

| Exit code | Meaning |
|---|---|
| 0 | PASS |
| 1 | FAIL: a violation is proven |
| 2 | Wrong command or option |
| 3 | INVALID, shown as "Needs review": the evidence of what Kronos sent is unreliable, or a race did not send every user |
| 4 | INCOMPLETE: evidence is missing, or cancelled |
| 5 | Refused or internal error |

Results are on the volume `kronos_kronos-data`. To read one:

```bash
docker compose run --rm --entrypoint cat worker /data/runs/<run-id>/result.json
```

To see how a fault is found, start the mock with one, then run a trial. Values: `DOUBLE_BOOKING`, `DOUBLE_CHARGE`,
`LOST_DEPOSIT`, `MISSING_AUDIT_EVIDENCE`. Set `KRONOS_MOCK_FAULTS` in `.env` and repeat `docker compose up -d --wait mock`.

## Develop

```bash
./gradlew build                          # Windows: gradlew.bat build
node --test "worker/src/test/k6/*.test.mjs"
node --test "integration-kit/test/*.test.mjs"
cd portal/frontend && npm ci && npm run build && npm test && npm run lint && npm run format:check
```

The rules of the project, for people and for Claude Code, are in [CLAUDE.md](CLAUDE.md).

### Release the Claude Code plugin

`./gradlew kronosPlugin` writes `build/kronos-marketplace/`, the exact content of the separate repository
`kronos-claude-plugin`, from which participants install. Which changes need a release says
[decision 90](docs/decisions.md).

1. Raise `version` in `integration-kit/.claude-plugin/plugin.json`. Without a new version, participants never receive the
   change.
2. Commit, then build in a **fresh clone of that commit**, never in a working tree: `./gradlew build kronosPlugin`.
3. Replace everything except `.git` in a checkout of `kronos-claude-plugin` with `build/kronos-marketplace/`, and commit.
4. Tag with `claude plugin tag plugins/kronos`, which gives `kronos--v<version>`.
5. Compare a fresh clone of that repository with the build: this digest has to be the same in both folders (GNU tools, for
   example Git Bash; in a clone, add `-not -path './.git/*'` after `-type f`):
   `find . -type f -printf '%P\n' | LC_ALL=C sort | xargs -d '\n' sha256sum | sed 's/ \*/  /' | sha256sum`
6. Push the branch and the tag only after the owner approves.

## More

- [Architecture](docs/architecture.md)
- [Workloads: official, recommended and custom](docs/workloads.md)
- [Decisions](docs/decisions.md)
- [Integration guide for participants](docs/integration-guide.md), also in the portal at http://localhost:8090/my-app/guide
- [Google Cloud: deployment and operation](infra/gcp/README.md), and the [requirements for it](docs/cloud-requirements.md)
- [Current state, open checks and known limitations](docs/status.md)
