# Kronos Integration Kit

Kronos benchmarks parking applications over HTTP with JSON. To test yours, it needs one configuration file that says how to
reach your application and what its answers mean. This kit lets Claude Code read your application's source code and write
that file for you, with a report of what it found and what is missing.

Nothing from Kronos is installed in your application. Claude Code only reads your code and writes two files.

## What you need

- Claude Code, opened in a folder from which it can read your application's source code.
- This folder, unpacked next to your project or inside it.
- The address at which Kronos will reach your application. On the same computer as Kronos it is
  `http://host.docker.internal:<port>`, not `localhost`.
- Somebody with access to Kronos, for the import and the integration trial. That can be you.

## Run it

1. Optional, recommended: keep Claude Code away from secrets. Add these rules to `.claude/settings.local.json` of the folder
   where you start Claude Code:

   ```json
   {
     "permissions": {
       "deny": ["Read(**/.env)", "Read(**/.env.*)", "Read(**/*.pem)", "Read(**/*.key)", "Read(**/*.p12)", "Read(**/*.jks)"]
     }
   }
   ```

   They are a safeguard, not a guarantee. The kit also tells Claude never to read or copy secrets.
2. Start a new Claude Code session and paste, with your own values:

   ```text
   Read kronos-integration-kit/CLAUDE.md and follow it for the parking application in <folder of the source code>.
   Kronos will reach the application at <base URL>. Use the configuration profile <profile, or "the default profile">.
   Write kronos-configuration.json and kronos-findings.md to <output folder>.
   ```

   Change `kronos-integration-kit/CLAUDE.md` if the kit is in another place.
3. Claude reads the kit and your code, writes the two files and checks the configuration. It does not change your code.

## After Claude has finished

1. **Read `kronos-findings.md`.** Check every line marked "inferred" or "assumed". Anything under "Missing capabilities"
   has to be built by your team before a trial can work: usually Seed, Audit or Cleanup, described in
   [docs/integration-guide.md](docs/integration-guide.md).
2. **Import** the configuration in the Kronos portal: **My App**, then **Import a configuration**, and choose
   `kronos-configuration.json`. Kronos checks it and shows every problem at the step where it belongs. Nothing is saved
   until you save it.
3. **Enter the management key** in step **Connection**, if your configuration uses one. It never belongs in the file.
4. **Review** the request previews, then **save**.
5. **Run the integration trial** from the same page. It shows whether the setup fits, step by step, and is no proof of
   performance. Fix what it reports, in the application or by asking Claude again, and repeat.

When the trial passes, the application is ready for the benchmarks in [docs/workloads.md](docs/workloads.md).

## Contents

| File | For |
|---|---|
| [CLAUDE.md](CLAUDE.md) | Instructions for Claude Code |
| [VALIDATION.md](VALIDATION.md) | How the configuration is checked, before and in Kronos |
| [MISSING-CAPABILITIES.md](MISSING-CAPABILITIES.md) | What Kronos needs that an application may not have yet |
| [docs/integration-guide.md](docs/integration-guide.md) | What your application needs: the complete participant guide |
| [docs/workloads.md](docs/workloads.md) | The official benchmarks and their requirements |
| [contract/](contract/README.md) | JSON Schemas, the management API and examples |
| `VERSION` | Which version of Kronos this kit belongs to |

If you have a newer kit, use it: the configuration must match the Kronos that you test with.
