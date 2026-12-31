# Kronos documentation for participants

Everything that a team needs to connect its parking application to Kronos, for reading offline or for a coding agent such as
Claude or ChatGPT. Nothing has to be installed.

The files belong to the Kronos that you downloaded them from: benchmark definition version {{benchmarkDefinition}}. After an
update of Kronos, download them again. All examples use invented data.

| Read in this order | It says |
|---|---|
| [`docs/integration-guide.md`](docs/integration-guide.md) | What your application needs, every message, the configuration, the first trial, and how to log and find a failed request |
| [`docs/troubleshooting.md`](docs/troubleshooting.md) | What Kronos shows and what only your logs show, what an HTTP status says, and every message with its likely cause |
| [`docs/workloads.md`](docs/workloads.md) | The benchmarks, their requirements, and how a result is judged |
| [`contract/README.md`](contract/README.md) | Which example is complete, and which one is shortened for reading |
| [`contract/openapi/management-api.yaml`](contract/openapi/management-api.yaml) | Seed, Audit and Cleanup, exactly (OpenAPI 3.1) |
| [`contract/schemas/`](contract/schemas) | JSON Schemas of these messages and of a Kronos configuration |
| [`contract/examples/`](contract/examples) | Messages and complete configurations |

## For a coding agent

- Read `docs/integration-guide.md` completely before you write code. For names, types and required fields, the files in `contract/`
  decide.
- Add only Seed, Audit and Cleanup to the application. Its business APIs, tables and field names stay as they are.
- Audit reports what is stored in the database. Never calculate or invent a record to satisfy a check.
- These three APIs create and remove data. Offer them only in an isolated test environment, and refuse every call without the
  right management key, unless the team has chosen another protection.
- Write the configuration after `contract/schemas/participant-configuration.schema.json`, beginning with an example. It never
  contains a key, a token or a login.
- Ask the team when the application lacks something that Kronos needs. Do not guess what a field or an answer means.
- Only Kronos can say whether a configuration works: import it in the portal under "My App", then run an integration trial.
