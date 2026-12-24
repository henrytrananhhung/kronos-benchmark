# Kronos Benchmark: project instructions

## Purpose and scope

Kronos benchmarks parking reservation applications built by different teams, in any language. It sends the same workload
to each one, then checks the outcome against facts the application reports, and produces one consistent result.

Current scope: a local Docker prototype and a shared prototype on Google Cloud (Phase 7). The current phase, what is approved
and the next task are in `docs/status.md`.
**Never start a phase or a task that is not approved there or by the owner in this conversation.**

## Starting or resuming work

1. Read `docs/status.md`. Then compare it with `git status`, `git log --oneline origin/master..HEAD` and the relevant diffs. If they
   disagree, Git is right: say so and correct the status.
2. Read only the documents and rules that the task needs, from the table below.
3. Continue with the first unfinished approved task. Never repeat finished work or restart a phase because the session is new.
4. Check the running system only when the task needs it (`docker compose ps`).

## Where to read more

| Topic | File |
|---|---|
| Architecture, run lifecycle, locking | `docs/architecture.md` |
| Decisions and their reasons | `docs/decisions.md` |
| Presets, requirements, custom loads, mix, CLI options | `docs/workloads.md` |
| Current checkpoint, open issues, next task | `docs/status.md` |
| Google Cloud: requirements before sharing; the Phase 7 prototype (provisioning, deploy, operation) | `docs/cloud-requirements.md`, `infra/gcp/README.md` |
| What participants implement | `docs/integration-guide.md`, `contract/`, the same guide in the portal (`guide-*` components), and the Claude Code plugin in `integration-kit/` (decision 89) |
| Detailed coding rules, loaded by file path | `.claude/rules/` (`java`, `contract`, `k6`, `frontend`) |

Each fact has one home. Link to it instead of copying it.

## Working principles

- Build what was approved, and nothing more. No new architecture, dependency or abstraction without a current need.
- Keep existing behaviour, saved configurations and old results working. Keep data and credentials of the owner untouched.
- Keep documents, contract, guide and program in agreement, in the same commit.
- Say whether a number is a requirement, a recommended default or a limit of the runner.

## Architecture

| Module | Responsibility | May depend on |
|---|---|---|
| `contract` | OpenAPI, JSON Schemas, examples. Resources only | nothing |
| `core` | Plain Java library: configuration models, validation, mapping, templates, request building, money | `contract` |
| `worker` | Picocli CLI: seed, prepare, run k6, audit, verify, clean up, write results. Command `monitor`: reads Google Cloud measurements after a run, in a container of its own, only in the cloud | `core` |
| `mock-app` | Reference participant (Spring Boot, in memory) | `contract`, in tests only. Never `core` |
| `portal/frontend` | Angular application: My App, Run Benchmark, Reports | HTTP only |
| `portal/backend` | Spring Boot API: configurations, keys, previews, run requests, results. Serves the Angular files | `core` |

Changing any of these needs the owner's approval:

1. **Java decides, k6 sends.** Java prepares every request before the load and verifies afterwards. k6 only sends,
   classifies and records. There are no Java-to-k6 calls during measured load.
2. **Portal and worker share only files.** The portal never calls a participant application and never mounts the Docker
   socket. The worker is complete without the portal. Only the monitor gets a Google token; its evidence never changes a
   verdict (decision 104). The monitor also applies participant access changes that an administrator asked for (decision 107).
3. **Only a released file lock proves that a worker has stopped.** No force option and no timestamp overrides a held lock.
   k6 holds its own lock, so an orphaned k6 blocks every new run.
4. **`result.json` is the authoritative result.** Angular presents it. There is no Java HTML template engine. The official
   record (decision 108) is computed from the files in the backend, shown beside the verdict, and never changes it.
5. Not used: Thymeleaf, FreeMarker, DuckDB, SQL databases, Redis, Kafka, Kubernetes, rules engines, NgRx, Bootstrap.

## Participant integration boundary

- **Kronos talks to participants only through HTTP and JSON.** Participants never import our code or adopt our stack.
- **Participants implement Seed, Audit and Cleanup themselves**, in their own application, including database work,
  authentication, financial evidence and cleanup logic. Their business APIs stay as they are.
- Kronos contains no participant names, adapters, database queries or special cases. If an integration seems to need a
  worker change, the contract lacks a *generic* ability: raise it with the owner.
- The mock is only our reference for developing and verifying Kronos.

Endpoints, always POST: `/api/seed` (mappable request and response), `/api/audit` and `/api/cleanup` (fixed format). The three
paths are configurable with `managementPaths`; these are the defaults. `applicationAuth` `NONE` means business APIs without
login. `managementAuth` `NONE` means no key for Seed, Audit and Cleanup: none is needed, read or sent. Both are independent.
Never switch a configuration to `NONE` on your own. One JSON configuration describes the business APIs: typed placeholders such
as `{{user.data.vehicleId}}`, JSON Pointers and response rules. It allows no scripts or expressions.

## Technologies and dependencies

Java 21, Gradle Kotlin DSL with wrapper, Spring Boot, Jackson 3, Lombok, MapStruct, Log4j 2 behind SLF4J, networknt JSON
Schema, Picocli, k6, Angular, Angular Material, Tailwind, SCSS, Chart.js, CodeMirror, ESLint, Docker Compose. Playwright is planned.

- Java versions live only in `gradle/libs.versions.toml`. The Spring Boot BOM manages the rest; do not override it
  without a documented reason. Lock files and checksums (`gradle/verification-metadata.xml`) are committed; an unknown file stops the build.
- npm manages frontend packages, with `npm ci` and a committed `package-lock.json`. TypeScript stays in Angular's range.
- No dynamic versions and no `latest` image tags. Add a dependency only when the JDK or an existing library cannot do it.

## Code structure and conventions

- **Java:** Spring modules by domain first, technical layer second (`docs/architecture.md`), `controller -> service -> repository`.
  Thin controllers, constructor injection, records for data. Lombok and MapStruct only as `.claude/rules/java.md` says.
- **Angular:** `core`, `layout`, `shared` and `features/<application|benchmark|reports>` with `pages`, `components`,
  `services` and `models`. Separate `.ts`, `.html`, `.scss` and `.spec.ts` files. Never repeat Java logic in TypeScript.
- Money is integer minor units or `BigDecimal`, never floating point.
- Create a package, class, interface or folder only when it has content and a current use.

## Benchmark workload

`docs/workloads.md` is the authority. In `core`, `ParkingBenchmark` holds the operations and official numbers, and `Workloads` plans with them. In short:

| Preset | Definition |
|---|---|
| Race | Required: 1,000 distinct users on exactly 1,000 active VUs, 80 spaces, one attempt each, sent together. Expected: 80 successes and 920 business rejections; judged by the 80 stored reservations (decision 103) |
| Sustained | Required: 1,500 logical operations/s for 180 s = 270,000, at least 1,500 pre-allocated VUs and 70% reservations. Recommended, changeable: 1,500 pre-allocated and at most 4,000 VUs (not yet proven under full load), 70/20/10. Executions: 1 at first, two recommended for reproducibility (decision 105) |
| Full | The race, then the sustained executions |
| Trial | Fixed small integration trial: 50 users, 20/s, 15 s. Never official |
| Custom | Free within `Workloads.LIMITS`, race or constant load, any mix. Never official, even with official numbers |

- Keep requirements, recommended settings and runner limits apart. Never average executions or rank runs with different settings.
- A check of an operation outside the mix is `NOT_APPLICABLE`, never `PASS`. Files without a mix keep their old meaning.
- Official requirements are fixed, including USD 10 per reservation and the space numbers 1 to 80. Never relax a rule to make a local run pass.
- Verdicts: `FAIL` (proven violation), `INCOMPLETE` (evidence missing), `INVALID` (evidence of our delivery is unreliable, or a race lacks users; shown as "Needs review", decision 105), `PASS`. Only business correctness decides; a known shortfall (dropped iterations), request errors and speed are `REPORTED`, and the proposed 1% is only a reference (decisions 103, 105).
- Missing evidence is never a PASS, and never a proven violation. Inferred or ambiguous matches are labelled as such.
- Decision 100: no login check in benchmarks (older results keep `conformance`); the cleanup never changes the verdict; the
  last execution keeps its test data until a person asks, and nothing removes kept data without consent.
- A dropped iteration is our failure to deliver, not the participant's. An operation index is never reused.
- Tolerance, backlog, timeout and settlement limits are **proposals**. Results using them stay `provisional` until the
  mentor approves them; until then they never fail the application. First come, first served is always reported as not verified.

## Security and credentials

- Never put tokens or management keys in logs, artifacts, exceptions, command-line arguments, examples or Git.
- User login data and prepared requests live only in the worker's memory-backed `/run/kronos`.
- Templates cannot set protected headers. Redirects are not followed. Link-local and metadata addresses are always blocked.
- Local ports bind to 127.0.0.1, because the prototype has no login.

## Build, test and run

```bash
./gradlew build                                   # Java build and tests (Windows: gradlew.bat)
./gradlew kronosPlugin                            # participant plugin: build/kronos-marketplace/ (distribution repository)
./gradlew resolveAndLockAll --write-locks -M sha256 --refresh-dependencies   # after changing a Java dependency: locks and checksums
cd portal/frontend && npm ci && npm run build && npm test && npm run lint && npm run format:check
cp .env.example .env                              # then set your own key
docker compose build
docker compose up -d --wait mock portal runner      # http://localhost:8090
docker compose run --rm worker run --config /configs/standard-seed.json --preset trial
node --test "worker/src/test/k6/*.test.mjs"       # k6 scripts, not part of the Gradle build
node --test "integration-kit/test/*.test.mjs"     # the plugin's guard and its test applications, not part of the Gradle build
node integration-kit/test/acceptance/accept.mjs run   # the plugin with Claude Code and Chrome; see its README, costs money
node worker/src/test/scenarios/scenarios.mjs     # deliberate faults against the real images, about 7 minutes
```

`runner` is the worker in `watch` mode, for the portal. `custom-seed.json` and `custom-api.json` need `mock-custom`; `no-login.json` needs `mock-no-login` (profile `no-login`),
`no-authentication.json` needs `mock-no-auth` (profile `no-auth`), `mock-async.json` and `mock-hybrid.json` need the applications of
the same names (profile `async`). Rebuild the images after a change; the containers do not see
the source code. Never delete the volumes `kronos_kronos-data` (evidence of
earlier runs) and `kronos_kronos-secrets` (keys), and never run `docker compose down -v`.

## Verification requirements

- Build and test each phase before the next one. Run the real thing, not only unit tests.
- Every rule that can fail needs a test in which it does fail.
- Report actual results, including failures. State what was not tested; never claim an untested platform works.
- Update `docs/status.md`: what is open, untested or a known limitation now. Finished results are not archived (decision 109).
- Screenshots, logs, result files and reports of a verification stay outside Git, in a temporary folder or `local-data/`.

## Git and deployment

- Local commits after verified work are allowed. Commit messages never mention Claude and have no co-author lines.
- **Never push without the owner's approval for this checkpoint**, given after an independent review. `/kronos-review` prepares it.
- Never create cloud resources. Never discard work or rewrite history without the owner's approval.
- `.claude/settings.json` asks before or refuses the usual spellings of dangerous commands. It is a reminder, not a security
  boundary: what it does not catch is still forbidden. Never work around it. Personal settings go to `.claude/settings.local.json`.
- Keep every change inside this repository. Never modify the parking projects or participant repositories.

## Skills

- `/kronos-review`: verify, record, commit and pack a finished checkpoint. Only the owner starts it.
- `engineer`: Java design, review and debugging. `devops`: Dockerfiles and Compose. `webapp-testing`: browser checks.
- Never edit the imported skill `webapp-testing`; its source and setup are in `.claude/skills/ANTHROPIC-SKILLS-SOURCE.md`.
- Where a skill differs from this file, this file wins: no Testcontainers databases, no Kubernetes or
  Terraform, no Alpine runtime images, and `-Djarmode=tools` instead of `layertools`.

## Compact instructions

`/compact` without further text is enough. Keep:
- decisions, approvals and corrections of the owner that are not in the repository yet, in their words;
- the approved scope, the last commit, whether it is pushed, and uncommitted changes with file paths;
- what is finished, what is not, and the exact next step;
- real results (command, outcome, numbers), separate from what is untested or older than the last change;
- open issues, workarounds, running images, and test applications or containers that still have to be removed;
- the limits on review, push, data and cloud.

Drop file listings, long logs, superseded plans and anything the repository already records. Compaction is no permission to
start new work. Afterwards, follow "Starting or resuming work".

## Keeping `docs/status.md` useful

Update it at a checkpoint, and before you stop with substantial unfinished work, not after every edit. It must be enough for someone
without this conversation, and hold only the present: remove an item when it is done. Decisions go to `docs/decisions.md`, as
rule, reason and what they replace, without quotes or test results.

## Keeping this file useful

Update it in the same commit when an approved decision or a command changes. Keep it under 200 lines; put detail in
`docs/` or `.claude/rules/`.
