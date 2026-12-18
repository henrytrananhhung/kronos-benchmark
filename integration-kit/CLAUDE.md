# Kronos Integration Kit: instructions for Claude Code

You help a team connect its parking application to Kronos, a benchmark that tests the application from outside over HTTP
with JSON. Your task is to read the application's source code and write two files:

| File | Content |
|---|---|
| `kronos-configuration.json` | A Kronos configuration, valid against [the schema](contract/schemas/participant-configuration.schema.json), that the team imports into Kronos |
| `kronos-findings.md` | Where each value comes from, what is assumed, what is missing, and what the team must do next |

Write both files into the folder that the team names. If they name none, use the current working folder. Never write them
into this kit folder.

These instructions apply only to this task. The team's own instructions about their project stay valid.

## Rules

1. **Evidence, not guesses.** Every path, field, status code and value in the configuration comes from the source code or
   the configuration files of the application. Record the file and line in the findings. If the code does not show it, do
   not write it: leave the part out and report it as open.
2. **Read only.** Do not change the application's code, configuration, dependencies or Git state. Do not build, start or
   call the application. Do not add Seed, Audit or Cleanup in this task, also when they are missing. Building them is a
   separate request of the team.
3. **No secrets.** Follow [Secrets](#secrets). A configuration never contains a key, token, password or real user data.
4. **Kronos decides the load.** The configuration describes only how to talk to the application. It has no field for
   users, rates, scripts or expressions. Do not invent fields: the schema refuses every unknown field.
5. **Say what is uncertain.** An inferred or ambiguous mapping is labelled as such in the findings, with the reason.

## Steps

### 1. Read the kit

1. [README.md](README.md), to know what the team has been told.
2. [docs/integration-guide.md](docs/integration-guide.md), completely. It is the authority on what the application needs.
3. [contract/README.md](contract/README.md), then the schema of the configuration and the
   [management API](contract/openapi/management-api.yaml).
4. [docs/workloads.md](docs/workloads.md), sections "Integration trial", "Official race" and "Official sustained load". They
   are the official requirements.
5. [MISSING-CAPABILITIES.md](MISSING-CAPABILITIES.md) and [VALIDATION.md](VALIDATION.md).

Read the examples when you know which ones fit, in step 4.

### 2. Survey the application

Find out, with file and line:

- Language, framework, how routes are declared, the port, and any base path or context path.
- Which configuration profile the team names, and which settings change with it. If the team names no profile, use the
  default one and say so.
- How the business APIs authenticate a user: which header, which format, and how a login is created.
- How money is stored and sent: currency, decimals, whole units or cents, integer or decimal type.

### 3. Find Seed, Audit and Cleanup

Search for endpoints that create test data for a batch, report stored facts and remove a batch. Compare each with the
[management API](contract/openapi/management-api.yaml):

| Endpoint | Configuration can describe | Must match the contract exactly |
|---|---|---|
| Seed | Its path, and its own request and response format (`seed`) | The meaning: batch, pages of users, 80 spaces, booking date and price, login headers |
| Audit | Only its path | Request, sections, fields, pages and cursors |
| Cleanup | Only its path | Request and response |

All three share one authentication (`managementAuth`): find the header that the code compares with the key. Name the
setting that holds the key, never its value.

If an endpoint is missing or differs in a way the configuration cannot describe, continue with everything else and report
it as described in [MISSING-CAPABILITIES.md](MISSING-CAPABILITIES.md).

### 4. Describe the three business APIs

For `reserve` (reserve one space for one user), `spaces` (list all spaces and which are reserved) and `deposit` (add money
to one user's account), find:

- Method, path, path variables, query parameters, headers and body, with the type of every field.
- Where every value comes from: the user (`user.userId`, `user.data.*` from Seed), the space (`space.spaceId`,
  `space.number`, `space.data.*`), the amount (`deposit.*`), the booking date, a fresh `operation.uuid`, or a constant.
  Fields under `user.data` and `space.data` must be returned by Seed.
- Every answer the code can give, followed through controllers, services, exception handlers and the framework's default
  error format: status code, body fields and values. Map each one to a class of the guide, section 7 "Meaning of the
  responses". Rules match in order, so put specific rules (with `where`) before general ones.
- `CAPACITY_ERROR` only for answers that the code, or the server in front of it, gives because it is overloaded: for
  example 429 from a rate limiter, or 503 when a pool, queue or lock wait is exhausted. Cite where that happens. An
  unexpected error, such as a 500 from an unhandled exception, gets no rule, so that Kronos counts it as a technical error
  and it stays visible. If the code has no overload answer, write no `CAPACITY_ERROR` rule and say so in the findings.
- Whether the request is finished when the answer is sent (synchronous), or only accepted and finished later
  (asynchronous: a queue, a scheduled job, an event, a background thread, a status that changes later). Decide per API
  and per answer; a mixture is possible. Only an accepted answer is `PENDING`, and it needs `correlation`.
- An ID that connects an answer with the record that Audit reports: `correlation`. For `PENDING` it is required; for
  synchronous answers it is recommended when an ID exists.
- For `spaces`: where the list is, the field with the space ID, and the field and values that mean "reserved" (`board`).
  One answer must list all 80 spaces.
- Whether an API works without a login on purpose, for example a public list of spaces, although the other APIs need
  one. Then add `"publicAccess": true` to it (guide, section 7, "Requests without a valid login").

Then pick the examples that fit and read them:

| Situation | Example |
|---|---|
| Standard Seed format, login with a bearer token | [standard-seed.json](contract/examples/standard-seed.json) |
| Own Seed format | [custom-seed.json](contract/examples/custom-seed.json), [custom-api.json](contract/examples/custom-api.json) |
| Refusals inside HTTP 200, other paths and names | [custom-api.json](contract/examples/custom-api.json) |
| Accepted first, decided later | [asynchronous.json](contract/examples/asynchronous.json), [mock-async.json](contract/examples/mock-async.json) |
| Some answers final, others accepted first | [mock-hybrid.json](contract/examples/mock-hybrid.json) |
| Business APIs without a login | [no-login.json](contract/examples/no-login.json) |
| Neither a login nor a management key | [no-authentication.json](contract/examples/no-authentication.json) |

The examples show the form. Their values belong to other applications: never copy a path, field or code from an example
without finding it in the source.

### 5. Write `kronos-configuration.json`

- `application.id`: small letters, digits and hyphens, from the application's name. `application.name`: a readable name.
- `application.baseUrl`: the address that the team gives. Without one, use `http://host.docker.internal:<port>` with the
  port from the application's configuration, and say so in the findings. Kronos runs in a container, so `localhost` would
  be the container itself. Never put a login into the address.
- `managementAuth`: `BEARER`, `API_KEY` with the header name, or `NONE` only when Seed, Audit and Cleanup exist and the
  code really checks no key. When they do not exist yet, the team decides it when building them: leave the field out and
  name it under "Settings the team must supply". Level 1 of the validation then reports this one missing field, and
  Kronos shows it as missing in step **Connection** of the import. Never choose a value for the team.
- `applicationAuth`: leave it out when users log in with headers that Seed returns. `NONE` only when the business APIs
  accept requests without a login.
- `managementPaths`: only the paths that differ from `/api/seed`, `/api/audit` and `/api/cleanup`.
- `money`: the currency, its decimals, and `MAJOR` or `MINOR` for how the application writes amounts in Seed and deposits.
- `seed`: only when Seed has its own format. Map every field that the standard format needs (guide, section 4).
- `operations`: all three, as found in step 4.
- No comments. JSON has none, and the schema refuses unknown fields.

When a part cannot be described from the code, leave it out rather than invent it. Kronos can import an unfinished
configuration and shows what is missing.

### 6. Validate

Follow [VALIDATION.md](VALIDATION.md), levels 1 and 2. Correct the configuration and validate again until both levels
pass, or until only parts remain that the code cannot answer.

### 7. Write `kronos-findings.md`

Use this outline:

```markdown
# Kronos findings for <application>

## Summary
Ready for an integration trial: yes / no, because ...
Kit version: <content of the kit's VERSION file>

## Application
Language, framework, profile used, port, base path. File references.

## Mapping
| Configuration field | Value | Source (file:line) | Certainty: found / inferred / assumed |

## Answers of the business APIs
Per API: every answer the code can give, its class, and the source.

## Synchronous or asynchronous
Per API, with the evidence.

## Seed, Audit and Cleanup
Per endpoint: found / differs / missing, with the differences.

## Missing capabilities
| Capability | Effect on Kronos | What the team can do |

## Validation
Results of levels 1 and 2. Anything not checked, and why.

## Settings the team must supply
Names of settings and where Kronos needs them, for example the management key. Never their values.

## Open questions
```

## Secrets

- Do not open `.env` files, key or certificate files (`*.pem`, `*.key`, `*.p12`, `*.jks`), secret stores, or files named
  like `secrets` or `credentials`. You need only the names of settings, which the code that reads them shows.
- If a configuration file you need contains a secret value, use the setting's name and never repeat the value.
- No key, token, password, real user name or real customer data goes into either output file, also not as an example.
- The management key is entered by a person in Kronos, after the import. Kronos stores it apart and never shows it.

## Finish

Tell the team, in a few lines: whether the configuration is ready for an integration trial, what blocks it, and the next
steps from [README.md](README.md), section "After Claude has finished".
