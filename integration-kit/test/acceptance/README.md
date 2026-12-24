# Acceptance of the Kronos plugin

Fresh Claude Code sessions with the plugin installed from the build connect applications to Kronos, and a person's steps in the
portal follow. Not part of `./gradlew build` or of `node --test`: it needs Claude Code, the running Compose stack and Chrome, and
each session costs money.

## What one case does

1. Copies the application into `$KRONOS_ACCEPTANCE_DIR/<case>/app` and commits it in a new Git repository.
2. Installs the plugin there at local scope and sets `output_dir` and `portal_url` (the running portal).
3. Runs a headless session with one message, `/kronos:integrate <base URL> <profile>, application ID <id>`. A second message
   is sent only if no configuration was written, and the case then reports it.
4. Checks that the repository is unchanged, that the output folder holds only the three files, the validation result, the
   expected classes in the findings and the expected authentication.
5. Cleans up the test data that an earlier run of the case kept and deletes its application. Then in Chrome: imports the file,
   types the management key, saves, and starts the integration trial, or reads why it cannot start.
6. Compares SHA-256: the file, `kronos-validation.json` and the configuration stored by the portal byte for byte; the
   configuration in the trial's `run-spec.json` as canonical JSON, because the run keeps it as a JSON object.
7. Waits for the trial, reads its result and cleans up its test data, or checks that the portal refuses the trial before any
   request.
8. Searches the mock's management key in every output, log and transcript, in the portal's stored configuration and in the
   trial's `run-spec.json`. It reports file names only, never the key.
9. Uninstalls the plugin from the case and checks the repository again.

## Cases with `/kronos:implement`

A case with `implement` starts from [bare.mjs](bare.mjs): the mock's parking logic and internal services without Seed, Audit,
Cleanup and management authentication. Its sessions answer Claude Code's permission prompts the way the VS Code extension
receives them (`KRONOS_APPROVE` in [session.mjs](session.mjs)), with Write and Edit allowed in advance, so only the plugin's `ask`
can open a dialog. It checks:

1. `/kronos:integrate` asks nothing, changes no source file and finds the three parts Missing;
2. without `--management-auth`, nothing is changed or asked before the team answers;
3. every changed file was approved in the dialog, nothing else was asked, no Git, Claude Code or editor settings changed,
   and nothing was asked after the configuration was written;
4. the validation result, `managementAuth` and the findings;
5. the changed application builds with the mock's Dockerfile (warnings not treated as errors), starts in the network of the
   Compose project with a random key in its environment only, refuses Cleanup without the key, is imported in Chrome and passes
   the integration trial;
6. with `resume`: a resumed and a forked session ask nothing for the earlier approval, and typing `/kronos:implement` again asks again;
7. the key is in no output, log, transcript, source file or stored configuration. Container and image are removed.

`implement-lifecycle` runs one session from the bare application through the whole lifecycle. A `MODE <mode>` message switches the
permission mode, and `KRONOS_REFUSE` refuses the first dialog for a matching file. It checks that:

- `/kronos:implement` in Manual mode asks for the plan before any change, and then for every change;
- a refused change is neither asked again nor made in its turn while other work goes on, and the plugin's report names it;
- a second `/kronos:implement` in Auto mode asks for a new plan and leaves the plan's changes to Claude Code;
- `/kronos:exit` turns protection off, and a shell command then runs;
- nothing is committed, and the application builds, starts and passes the integration trial;
- a resume and a fork in accept-edits mode change nothing until a new plan is approved.

## Applications

[cases.json](cases.json) lists all cases: the mock in its six forms with a trial that must pass; `parking`, a real parking application
without Seed, Audit or Cleanup; and two applications that [variant.mjs](variant.mjs) makes of the mock: `variant` lacks Audit and has
an XML deposit and a paged board, and `async-audit` finishes work later and reports it in words that the contract does not know.
Neither is ever built. Kronos cannot see the fault of `async-audit` in the configuration, so only the findings show it, and no trial
is started.

`bare.mjs` and `variant.mjs` edit the mock's source as text. [sources.test.mjs](../sources.test.mjs) applies them to a copy and checks
the result; it is free and part of `node --test`. Run it after every change of the mock.

## Run

**Always in an isolated profile, never against your own `~/.claude`:** the built marketplace has the name of the distribution
(`kronos-benchmark`), so `setup` would replace a marketplace of that name in your settings. Set `CLAUDE_CONFIG_DIR` to an empty
folder that holds only a copy of your login (`.credentials.json`), and delete that folder afterwards. In the copy, keep only
`claudeAiOauth`, remove its `refreshToken`, so that no session can renew and thereby end your own login, and set its `scopes` to
`["user:inference"]`: otherwise the connectors and plugins of your account load too and change the context of every session. The
copy then works until the access token expires, so make it right before a run.

```bash
./gradlew kronosPlugin
docker compose up -d --wait mock mock-custom portal runner
docker compose --profile async --profile no-login --profile no-auth up -d --wait mock-async mock-hybrid mock-no-login mock-no-auth
export CLAUDE_CONFIG_DIR=<the isolated profile>  KRONOS_ACCEPTANCE_DIR=<a folder outside this repository>
export CLAUDE_BIN=<claude executable>  PLAYWRIGHT_CORE=<folder of a playwright-core package>  PARKING_REPO=<parking project>
node integration-kit/test/acceptance/accept.mjs setup
node integration-kit/test/acceptance/accept.mjs run            # or: run sync async
node integration-kit/test/acceptance/accept.mjs teardown
```

Each case writes `report.json` and its logs into its folder, and can be repeated. `teardown` removes the plugin, the marketplace
and the plugin's options, and nothing else of the user settings. The applications `p5-*` and `p8-*` and the reports of their
trials stay in the portal, without test data. [cleanup.mjs](cleanup.mjs) cleans up only what these applications kept: data of
another application at the same address, for example a demo of the mock, stays, and the trial then does not start. Clean that up
in the portal, or use a Compose project of your own through `COMPOSE_PROJECT_NAME`, which the script follows.

Playwright is not a dependency of this repository, so give an installed `playwright-core`. Sessions use Sonnet unless
`KRONOS_MODEL` says otherwise.
