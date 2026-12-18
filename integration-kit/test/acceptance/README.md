# Acceptance of the Kronos plugin

The P5 acceptance of [decision 89](../../../docs/decisions.md): fresh Claude Code sessions with the plugin installed from the
build connect applications to Kronos, and a person's steps in the portal follow. Not part of `./gradlew build` or of
`node --test`: it needs Claude Code, the running Compose stack and Chrome, and each session costs money.

## What one case does

1. Copies the application into `$KRONOS_ACCEPTANCE_DIR/<case>/app` and commits it in a new Git repository.
2. Installs the plugin there at local scope and sets `output_dir` and `portal_url` (the running portal).
3. Runs a headless session with one message, `/kronos:integrate <base URL> <profile>, application ID <id>`. A second message
   is sent only if no configuration was written, and the case then reports it.
4. Checks that the repository is unchanged, that the output folder holds only the three files, the validation result, the
   expected classes in the findings and the expected authentication.
5. In Chrome: imports the file on the start page, types the management key, saves, and starts the integration trial on the
   step "Integration trial", or reads why it cannot start.
6. Compares SHA-256: the file, `kronos-validation.json` and the configuration stored by the portal byte for byte; the
   configuration recorded in the trial's `run-spec.json` as canonical JSON, because the run keeps it as a JSON object.
7. Waits for the trial and reads its result, or checks that the portal refuses the trial before any request.
8. Searches the mock's management key in every output, log and transcript of the session, in the portal's stored
   configuration and in the trial's `run-spec.json`. It reports file names only, never the key.
9. Uninstalls the plugin from the case and checks the repository again.

## Cases

[cases.json](cases.json): the six mock cases (`sync`, `async`, `hybrid`, `custom`, `no-login`, `no-auth`) with a trial that
must pass; `parking`, a real parking application without Seed, Audit or Cleanup; and `variant`, the mock changed by
[variant.mjs](variant.mjs) to lack Audit and to have an XML deposit and a paged board.

## Run

```bash
./gradlew kronosPlugin
docker compose up -d --wait mock mock-custom portal runner
docker compose --profile async --profile no-login --profile no-auth up -d --wait mock-async mock-hybrid mock-no-login mock-no-auth
export KRONOS_ACCEPTANCE_DIR=<a folder outside this repository>
export CLAUDE_BIN=<claude executable>  PLAYWRIGHT_CORE=<folder of a playwright-core package>  PARKING_REPO=<parking project>
node integration-kit/test/acceptance/accept.mjs setup
node integration-kit/test/acceptance/accept.mjs run            # or: run sync async
node integration-kit/test/acceptance/accept.mjs teardown
```

Each case writes `report.json` and its logs into its folder. `teardown` removes the plugin, the marketplace and the plugin's
options, and nothing else of the user settings. The applications `p5-*` and their trials stay in the portal.

Playwright is not a dependency of this repository (planned before Phase 7), so give an installed `playwright-core`.
Sessions use Sonnet unless `KRONOS_MODEL` says otherwise.
