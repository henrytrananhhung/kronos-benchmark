# Validating a Kronos configuration

A configuration is checked at four levels. Levels 1 and 2 need only this kit. Levels 3 and 4 need Kronos.

| Level | Needs | Finds |
|---|---|---|
| 1. JSON Schema | A JSON Schema validator for draft 2020-12 | Wrong form: missing, unknown or wrongly typed fields, invalid names and paths |
| 2. Rules of meaning | This page | Rules that the schema cannot express |
| 3. Kronos | The Kronos portal or worker | Levels 1 and 2 by the program, and the request previews |
| 4. Integration trial | Kronos, the running application and its key | Whether the configuration really fits the application |

Passing levels 1 and 2 means that Kronos will accept the file. It does not prove that the paths, fields and answers are
those of the application. Only reading the code carefully, and then level 4, show that.

## Level 1: JSON Schema

Validate `kronos-configuration.json` against
[contract/schemas/participant-configuration.schema.json](contract/schemas/participant-configuration.schema.json) from this
kit. Its `$id` is a name, not a download address: give the validator the local file.

- Use a validator that is already installed, for example the Python package `jsonschema` (`Draft202012Validator`) or the
  Node package `ajv` (`ajv/dist/2020`).
- When Seed, Audit and Cleanup do not exist yet, the one expected error is the missing `managementAuth`
  ([CLAUDE.md](CLAUDE.md), step 5). Every other error must be corrected.
- Do not install anything without the team's permission. Without a validator, compare the file with the schema by reading
  it, property by property, and say in the findings that level 1 was checked by reading only.

## Level 2: rules of meaning

Check each rule. Each refers to the field where Kronos reports it.

**Management**

- [ ] `managementAuth` `API_KEY`: the header is not a technical header (`Host`, `Connection`, `Cookie`, `Forwarded`,
      `Content-*`, `Proxy-*`, `X-Forwarded-*`, `X-Kronos-*` and similar).
- [ ] `managementPaths`: each path is plain: no placeholders, no `.` or `..` parts, only letters, digits, `-`, `.`, `_`, `~`
      and `/`, or percent-encoded characters. Seed, Audit and Cleanup have three different paths, also with the defaults
      `/api/seed`, `/api/audit` and `/api/cleanup`.

**Seed with its own format**

- [ ] `seed.request.body` uses `{{batch.id}}`, `{{seed.offset}}` and `{{seed.count}}`, and only these variables:
      `batch.id`, `batch.runId`, `seed.offset`, `seed.count`, `seed.totalUsers`, `seed.requiredSpaces`,
      `seed.initialBalance`, `seed.initialBalanceMinor`, `seed.credentialsValidUntil`, `money.currency`.
- [ ] With a login (no `applicationAuth`, or `LOGIN_HEADERS`): `seed.response.users.headers` and
      `seed.response.credentialsExpireAt` are mapped.
- [ ] With `applicationAuth` `NONE`: `seed.response.users.headers` is empty or missing.
- [ ] No mapped login header is a technical header.
- [ ] Every `{{user.data.X}}` and `{{space.data.X}}` used by an operation is mapped under `seed.response.users.data` or
      `seed.response.spaces.data`. With the standard format this is checked only when Kronos reads the Seed answer.

**Every operation**

- [ ] Placeholders are written `{{name}}` with a known name: `user.userId`, `user.data.*`, `booking.date`, `operation.uuid`,
      `batch.id`, `batch.runId`, `money.currency`; in `reserve` also `space.spaceId`, `space.number` and `space.data.*`; in
      `deposit` also `deposit.amount`, `deposit.amountMinor` and `deposit.amountText`.
- [ ] A `GET` request has no `body`. Its parameters go into `query`.
- [ ] `headers` set neither `Authorization`, nor the management header, nor a mapped login header, nor a technical header.
      Kronos adds the login headers itself.
- [ ] `correlation` with `"from": "request"`: the request uses `{{operation.uuid}}` in a header or the body.
- [ ] An outcome with `"as": "PENDING"` exists only together with `correlation`.
- [ ] Without a `PENDING` outcome, at least one outcome is `SUCCESS`.
- [ ] Status 429 and every status from 500 can only be `CAPACITY_ERROR`.

**Per operation**

- [ ] `reserve` uses a `space.*` value in path, query or body.
- [ ] `reserve` without `PENDING` has a `REJECTED` rule with `SPACE_TAKEN`. A rule for `ALREADY_HAS_SPACE` is strongly
      recommended: Kronos warns without it, because users reserve repeatedly under load.
- [ ] `deposit` uses a `deposit.*` value.
- [ ] `spaces` has only `SUCCESS` and `CAPACITY_ERROR` outcomes, and a `board`.

**Official benchmarks only** (a trial accepts any money settings)

- [ ] `money.currency` is `USD` and `money.decimals` is `2`. Seed must return a price of USD 10.

## Level 3: in Kronos

Nothing is sent to the application at this level.

- **Portal:** **My App**, **Import a configuration**. Kronos shows each problem at its step, with a hint. The step
  **Review** shows every request as it will be sent, with a sample Seed answer that you can paste.
- **Worker**, for those who run Kronos: put the file into the folder that `KRONOS_CONFIG_DIR` names, then
  `docker compose run --rm worker validate --config /configs/kronos-configuration.json`. It prints every problem and ends
  with "The configuration of <name> is valid". In Git Bash on Windows, set `MSYS_NO_PATHCONV=1` first.

## Level 4: integration trial

After saving the configuration and the management key, start the integration trial on the page of the application. It
calls Seed, sends 300 requests, reads Audit and runs Cleanup, and then shows for each step what worked. Its rules are in
[docs/workloads.md](docs/workloads.md) and the guide, section 8.
