# Kronos Benchmark: project instructions

## Purpose and scope

Kronos benchmarks parking reservation applications built by different teams, in any language. It sends the same workload
to each one, then checks the outcome against facts the application reports, and produces one consistent result. It exists as a
local Docker prototype and as a shared prototype on Google Cloud.

What is open, what is approved and the next task are in `docs/status.md`.
**Never start a task that is not approved there or by the owner in this conversation.**

## Starting or resuming work

1. Read `docs/status.md`, `git status`, `git log --oneline origin/master..HEAD` and the relevant diffs. If they disagree, Git is
   right: say so and correct the status.
2. Read only the documents and rules that the task needs, from the table below.
3. Continue with the first unfinished approved task. Never repeat finished work because the session is new.
4. Check the running system only when the task needs it (`docker compose ps`).

## Where to read more

| Topic | File |
|---|---|
| Architecture, packages, run lifecycle, locking | `docs/architecture.md` |
| Decisions and their reasons | `docs/decisions.md` |
| Presets, requirements, verdicts, custom loads, mix, CLI options | `docs/workloads.md` |
| Next task, open checks, known limitations | `docs/status.md` |
| Google Cloud: provisioning, deploy, operation, security, what is not built yet | `infra/gcp/README.md` |
| What participants implement | `docs/integration-guide.md`, `contract/`, the same guide in the portal (`guide-*` components), and the Claude Code plugin in `integration-kit/` |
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
| `worker` | Picocli CLI: seed, prepare, run k6, audit, verify, clean up, write results. Command `monitor`: reads Google Cloud measurements after a run, in a container of its own, only in the cloud. Command `launcher`: the page that starts the VM, on Cloud Run | `core` |
| `mock-app` | Reference participant (Spring Boot, in memory) | `contract`, in tests only. Never `core` |
| `portal/frontend` | Angular application: My App, Run Benchmark, Reports | HTTP only |
| `portal/backend` | Spring Boot API: configurations, keys, previews, run requests, results. Serves the Angular files | `core` |

Changing any of these needs the owner's approval:

1. **Java decides, k6 sends.** Java prepares every request before the load and verifies afterwards. k6 only sends,
   classifies and records. There are no Java-to-k6 calls during measured load.
2. **Portal and worker share only files.** The portal never calls a participant application and never mounts the Docker
   socket. The worker is complete without the portal. Only the monitor gets a Google token; its evidence never changes a
   verdict (decision 104). It also applies the access changes that an administrator asked for (decision 107).
   Two exceptions, outside the containers: the launcher's own Google account may read and start the VM, never stop it
   (decision 113), and the VM's `kronosctl` keeps raw evidence of finished runs in Cloud Storage (decision 120).
3. **Only a released file lock proves that a worker has stopped.** No force option and no timestamp overrides a held lock.
   k6 holds its own lock, so an orphaned k6 blocks every new run.
4. **`result.json` is the authoritative result.** Angular presents it. There is no Java HTML template engine. The official
   record (decision 108) stands beside the verdict and never changes it.
5. Not used: Thymeleaf, FreeMarker, DuckDB, SQL databases, Redis, Kafka, Kubernetes, Terraform, rules engines, NgRx, Bootstrap.

## Participant integration boundary

- **Kronos talks to participants only through HTTP and JSON.** Participants never import our code or adopt our stack. They implement
  Seed, Audit and Cleanup themselves, and their business APIs stay as they are.
- Kronos contains no participant names, adapters, database queries or special cases. If an integration seems to need a
  worker change, the contract lacks a *generic* ability: raise it with the owner. The mock is only our reference.
- One JSON configuration describes the business APIs with typed placeholders, JSON Pointers and response rules. It allows no
  scripts or expressions.
- `applicationAuth` and `managementAuth` are independent. Never switch a configuration to `NONE` on your own.

## Technologies and dependencies

Java 21, Gradle Kotlin DSL with wrapper, Spring Boot, Jackson 3, Lombok, MapStruct, Log4j 2 behind SLF4J, networknt JSON
Schema, Picocli, k6, Angular, Angular Material, Tailwind, SCSS, Chart.js, CodeMirror, ESLint, Docker Compose. Playwright is planned.

- Java versions live only in `gradle/libs.versions.toml`. The Spring Boot BOM manages the rest; do not override it
  without a documented reason. Lock files and checksums (`gradle/verification-metadata.xml`) are committed; an unknown file stops the build.
- npm manages frontend packages, with `npm ci` and a committed `package-lock.json`. TypeScript stays in Angular's range.
- No dynamic versions and no `latest` image tags. Add a dependency only when the JDK or an existing library cannot do it.
- Images: built in stages, on `eclipse-temurin` for Ubuntu and never Alpine, run as the user `kronos` (10001) and hold no secret.
  Spring Boot layers come from `-Djarmode=tools`, not `layertools`.

## Code structure and conventions

- **Java:** Spring modules by technical layer first, a large layer by feature second (`docs/architecture.md`),
  `controller -> service -> repository`.
- **Angular:** `core`, `layout`, `shared` and `features/<application|benchmark|reports>` with `pages`, `components`,
  `services` and `models`. Never repeat Java logic in TypeScript.
- Money is integer minor units or `BigDecimal`, never floating point.
- Create a package, class, interface or folder only when it has content and a current use.

## Benchmark workload

`docs/workloads.md` is the authority for numbers and verdicts. In `core`, `ParkingBenchmark` holds the operations and official
numbers, and `Workloads` plans with them.

- Official requirements are fixed: a race of 1,000 users for 80 spaces, a sustained load of 1,500 operations/s for 180 s with at least
  70% reservations, USD 10 per reservation, spaces numbered 1 to 80. Never relax a rule to make a local run pass.
- Keep requirements, recommended settings and runner limits apart. Never average executions or rank runs with different settings.
- Only business correctness decides the verdict. Missing evidence is never a PASS, and never a proven violation. Inferred or
  ambiguous matches are labelled as such. A check of an operation outside the mix is `NOT_APPLICABLE`, never `PASS`.
- Limits that the mentor has not approved stay proposals: results that use them are `provisional`, and they never fail an application
  (decisions 103, 105). First come, first served is always reported as not verified.
- A dropped iteration is our failure to deliver, not the participant's. An operation index is never reused.
- The cleanup never changes a verdict, and nothing removes kept test data without consent (decision 100).

## Security and credentials

- Never put tokens or management keys in logs, artifacts, exceptions, command-line arguments, examples or Git.
- User login data and prepared requests live only in the worker's memory-backed `/run/kronos`.
- Templates cannot set protected headers. Redirects are not followed. Link-local and metadata addresses are always blocked.
- Local ports bind to 127.0.0.1, because the local portal has no login.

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

`runner` is the worker in `watch` mode, for the portal. Which example needs which other mock is in `README.md`. Rebuild the images
after a change; the containers do not see the source code. Never delete the volumes `kronos_kronos-data` (evidence of
earlier runs) and `kronos_kronos-secrets` (keys), and never run `docker compose down -v`.

## Verification requirements

- Build and test each step before the next one. Run the real thing, not only unit tests. Every rule that can fail needs a test in which it does fail.
- Report actual results, including failures. State what was not tested; never claim an untested platform works.
- Screenshots, logs, result files and reports of a verification stay outside Git, in a temporary folder or `local-data/`.

## Git and deployment

- Local commits after verified work are allowed. Commit messages never mention Claude and have no co-author lines.
- **Never push without the owner's approval for exactly these commits**, given after an independent review. `/kronos-review` prepares it.
- Never create cloud resources. Never discard work or rewrite history without the owner's approval.
- `.claude/settings.json` asks before or refuses the usual spellings of dangerous commands. It is a reminder, not a security
  boundary: what it does not catch is still forbidden. Never work around it. Personal settings go to `.claude/settings.local.json`.
- Keep every change inside this repository. Never modify the parking projects or participant repositories.

## Skills

- `/kronos-review`: verify, record, commit and pack finished work. Only the owner starts it.
- `webapp-testing`: browser checks. Imported, never edit it; source and setup: `.claude/skills/ANTHROPIC-SKILLS-SOURCE.md`.
- Where any other skill, also a personal one, differs from this file or `.claude/rules/`, the project wins.

## Documents

- Update them in the same commit as the behaviour, command or decision they describe. No history, results, commit hashes or push state.
- `docs/status.md` holds only open work, untested things and current limitations (decision 109). Update it before you stop with
  substantial unfinished work, and remove an item when it is done. It must be enough for someone without this conversation.
- `docs/decisions.md` holds decisions in force, as rule and reason. A number that is cited anywhere never changes or disappears.
- Keep this file under 200 lines; put detail in `docs/` or `.claude/rules/`.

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
