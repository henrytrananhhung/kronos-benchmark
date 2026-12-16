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

## Develop

```bash
./gradlew build                          # Windows: gradlew.bat build
cd portal/frontend && npm ci && npm run build && npm test
```

## More

- [Architecture](docs/architecture.md)
- [Decisions](docs/decisions.md)
