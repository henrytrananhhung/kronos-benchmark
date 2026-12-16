# Kronos Benchmark

Kronos benchmarks parking reservation applications built in any language. It sends the same workload to each one, checks
the outcome against facts the application reports, and writes one consistent result.

**Status:** local prototype. See [docs/status.md](docs/status.md) for what works and what has been tested.

## Parts

| Part | What it does |
|---|---|
| `contract` | What a participant implements: OpenAPI, JSON Schemas, examples |
| `core` | Shared Java library: validation, mapping, request building |
| `worker` | Command line program that runs a benchmark. Uses k6 to send the load |
| `mock-app` | A small parking application, used to develop and check Kronos |
| `portal` | Web application. Only an empty shell for now |

## Requirements

Docker with Compose. To build outside Docker you also need Java 21 and Node.js 24.15 or later.

## Start

Windows PowerShell:

```powershell
Copy-Item .env.example .env    # then change KRONOS_MANAGEMENT_KEY
docker compose build mock worker
docker compose up -d --wait mock
docker compose run --rm worker --help
```

macOS or Linux:

```bash
cp .env.example .env           # then change KRONOS_MANAGEMENT_KEY
docker compose build mock worker
docker compose up -d --wait mock
docker compose run --rm worker --help
```

Only Windows on amd64 has been tested.

## Run a benchmark

```bash
docker compose run --rm worker validate --config /configs/standard-seed.json
docker compose run --rm worker run --config /configs/standard-seed.json --preset trial
docker compose run --rm worker run --config /configs/standard-seed.json --preset race
docker compose run --rm worker recover       # after a worker ended unexpectedly
```

- `/configs` is `contract/examples`. Set `KRONOS_CONFIG_DIR` in `.env` to use your own folder.
- `custom-seed.json` and `custom-api.json` need the second mock: `docker compose up -d --wait mock-custom`.
- In Git Bash on Windows, first run `export MSYS_NO_PATHCONV=1`. Otherwise it changes `/configs` to a Windows path.
- Ctrl+C stops the load, removes the test data and writes an INCOMPLETE result.

| Exit code | Meaning |
|---|---|
| 0 | PASS |
| 1 | FAIL: a violation is proven |
| 2 | Wrong command or option |
| 3 | INVALID: Kronos did not deliver the load |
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
cd portal/frontend && npm ci && npm run build && npm test
```

## More

- [Architecture](docs/architecture.md)
- [Decisions](docs/decisions.md)
- [Integration guide for participants](docs/integration-guide.md)
- [Feasibility experiment](docs/feasibility-phase3.md)
