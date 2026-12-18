# Validating a Kronos configuration

The goal is a configuration that the Kronos portal imports **unchanged**. A configuration passes through seven levels.
Each level is decided by Kronos's own code. Passing one level says nothing about the next.

| Level | Decided by | Shows |
|---|---|---|
| 1. Structure | The JSON Schema [participant-configuration.schema.json](contract/schemas/participant-configuration.schema.json) | Missing, unknown or wrongly typed fields, invalid names and paths |
| 2. Meaning | The rules below, which Kronos checks after the schema | Rules that the schema cannot express |
| 3. Import | The portal's **Import a configuration** | Whether the file opens in the setup pages |
| 4. Save | The portal's **Save** | Whether Kronos stores it, finished or unfinished |
| 5. Ready for a run | The portal, when a run starts | Whether a trial or benchmark may start |
| 6. Integration trial | A trial run against the running application | Whether the configuration really fits the application |
| 7. Official benchmark | The official presets | The official requirements in [docs/workloads.md](docs/workloads.md) |

Passing levels 1 to 5 means that Kronos accepts the file. It does not prove that the paths, fields and answers are those
of the application. Only reading the code carefully, and then level 6, show that.

## The plugin's check

The plugin's automatic check of levels 1 to 5 by the Kronos portal is built in a later step of the plugin's development.
Until then no validation result arrives: check levels 1 and 2 by reading, and say so in the findings. Levels 3 to 5 are
checked by the import.

## Level 1: structure

Compare `kronos-configuration.json` with the schema, property by property. Its `$id` is a name, not a download address.
When Seed, Audit and Cleanup do not exist yet, the one expected finding is the missing `managementAuth` (the skill's
step 5). Every other finding must be corrected.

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

## Level 3: import

Nothing is sent to the application at this level or the next two.

- **My App**, then **Import a configuration**, and choose the file. The portal opens it exactly as it is, and stores
  nothing until somebody saves.
- The visual editor needs a JSON object without numbers so long that a browser would round them. Otherwise only the
  JSON editor can show the file.
- If an application with the same `application.id` is saved already, the portal asks before it replaces it.

## Level 4: save

Kronos stores the configuration byte for byte. It saves an **unfinished** configuration, whose only structural findings
are missing parts, for example the missing `managementAuth` before Seed, Audit and Cleanup exist. It refuses a file with
any other structural finding, or with a login header among the headers of an operation.

## Level 5: ready for a run

A run starts only when the configuration has no finding at level 1 or 2 at all, and when the management key for this
address is entered in step **Connection**, unless `managementAuth` is `NONE`. The address itself is checked when the run
starts.

## Level 6: integration trial

After saving the configuration and the management key, start the integration trial on the page of the application. It
calls Seed, sends 300 requests, reads Audit and runs Cleanup, and then shows for each step what worked. Its rules are in
[docs/workloads.md](docs/workloads.md) and the guide, section 8.

## Level 7: official benchmark

Only for official benchmarks (a trial accepts any money settings): `money.currency` is `USD` and `money.decimals` is
`2`, and Seed returns a price of USD 10. Kronos checks this when an official run starts.
