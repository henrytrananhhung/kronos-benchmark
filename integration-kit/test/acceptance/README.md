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

## Cases with `/kronos:implement` (decision 98)

A case with `implement` starts from [bare.mjs](bare.mjs): the mock's parking logic and internal services without the Seed,
Audit and Cleanup endpoints and without management authentication. Its sessions answer Claude Code's permission prompts
the way the VS Code extension receives them (`--permission-prompt-tool=stdio`, `KRONOS_APPROVE` in
[session.mjs](session.mjs)), with Write and Edit allowed in advance, so only the plugin's `ask` can open a dialog. It checks:

1. `/kronos:integrate` asks nothing, changes nothing and finds the three parts Missing (in a separate session) or writes only
   into the output folder (in the same session);
2. without `--management-auth`, nothing is changed or asked before the team answers;
3. every changed file was approved in the dialog, nothing else was asked, no Git, Claude Code or editor settings changed,
   and nothing was asked after the configuration was written;
4. the validation result, `managementAuth` and the findings;
5. the changed application builds with the mock's Dockerfile (warnings not treated as errors), starts in the network
   `kronos_kronos` as container `<container>` with a random key in `KRONOS_MANAGEMENT_KEY` (environment only), refuses
   Cleanup without the key, is imported in Chrome and passes the integration trial;
6. with `resume`: a resumed and a forked session ask nothing for the earlier approval, and typing `/kronos:implement`
   again asks again (the dialog is refused there);
7. the key in no output, log, transcript, source file or stored configuration. Container and image are removed.

## The lifecycle case (decision 99)

`implement-lifecycle` runs one session from the bare application through the plugin's whole lifecycle; a `MODE <mode>`
message switches the permission mode as the VS Code extension's selector does, and `KRONOS_REFUSE` refuses the first
dialog for a matching file. It checks: `/kronos:integrate`, started in accept-edits mode, asks nothing;
`/kronos:implement` in Manual mode asks for the plan before any change and then for every change; the first change of a
Java file is refused, and it is neither asked again nor made in its turn while other work goes on, and the plugin's
report names it; a second `/kronos:implement` in Auto mode asks for a new plan and leaves the plan's changes to Claude
Code; `/kronos:exit` turns protection off and a shell command then runs; the output folder keeps the plan; nothing is
committed; the application builds, starts and passes the integration trial; a resume and a fork in accept-edits mode
change nothing until a new plan is approved (refused there).

## Run it in an isolated profile

The built marketplace has the name of the distribution (`kronos-benchmark`), so `setup` would replace a marketplace of that
name in your own settings. Run every case with `CLAUDE_CONFIG_DIR` set to an empty folder that holds only a copy of your
login (`.credentials.json`), and delete that folder afterwards; the harness then reads settings and transcripts there.
Do not run it against your own `~/.claude`.

## Cases

[cases.json](cases.json): the six mock cases (`sync`, `async`, `hybrid`, `custom`, `no-login`, `no-auth`) with a trial that
must pass; `parking`, a real parking application without Seed, Audit or Cleanup; and `variant`, the mock changed by
[variant.mjs](variant.mjs) to lack Audit and to have an XML deposit and a paged board.

Both scripts edit the mock's source as text. [sources.test.mjs](../sources.test.mjs) applies them to a copy and checks the
result; it is free and part of `node --test`. Run it after every change of the mock.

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
