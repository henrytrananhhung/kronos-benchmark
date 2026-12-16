# Integration guide for participants

Kronos tests your parking application from outside, over HTTP with JSON. You can use any language, framework, database
or message queue. You do not install or import anything from Kronos.

## What you provide

1. **Three endpoints** in your own application: seed, audit and cleanup.
2. **One configuration file** that describes your existing business APIs.
3. **The address** of an isolated benchmark environment, and a **management key** for the three endpoints.

Your business APIs stay as they are.

| What | Address | Format |
|---|---|---|
| Seed | `POST /api/seed`, or your own path | Request and answer are configurable |
| Audit | `POST /api/audit`, or your own path | **Fixed** |
| Cleanup | `POST /api/cleanup`, or your own path | **Fixed** |
| Business APIs | Configurable | Configurable |

All paths are below `application.baseUrl`. With the base URL `https://parking.example.com/bench`, Kronos calls
`https://parking.example.com/bench/api/seed`.

**Other paths for seed, audit and cleanup?** Name only those that differ:

```json
"managementPaths": { "seed": "/internal/benchmark/prepare", "cleanup": "/internal/benchmark/reset" }
```

The method is always `POST`. A path starts with `/`, has no host, query or placeholder, and all three are different.

| File | Use |
|---|---|
| [`contract/openapi/management-api.yaml`](../contract/openapi/management-api.yaml) | Exact definition of the three endpoints |
| [`contract/schemas/`](../contract/schemas) | JSON Schemas for checking your messages and your configuration |
| [`contract/examples/`](../contract/examples) | Complete configurations to start from |

## Rules for all three endpoints

- `POST`, JSON, only in the benchmark environment.
- Check the management key on every call. Answer 401 if it is wrong.
- Every call may arrive more than once. Repeating it must not change the result.
- Answer within 60 seconds. Errors look like `{"code": "SPACES_NOT_FREE", "message": "..."}`.
- A **batch** is the test data of one run. Everything you create belongs to its `batchId`.

## 1. Seed: create test users

Kronos asks for users page by page:

```http
POST /api/seed
Authorization: Bearer <management key>
X-Kronos-Contract-Version: 1
Content-Type: application/json

{
  "runId": "20261216-101500-a1b2c3",
  "batchId": "20261216-101500-a1b2c3-trial",
  "offset": 0,
  "count": 50,
  "totalUsers": 50,
  "initialBalance": 100,
  "currency": "USD",
  "requiredSpaces": 80,
  "credentialsValidUntil": "2026-12-16T11:15:00Z"
}
```

```json
{
  "batchId": "20261216-101500-a1b2c3-trial",
  "credentialsExpireAt": "2026-12-16T12:00:00Z",
  "booking": { "open": true, "date": "2026-12-17", "price": 10 },
  "spaces": [{ "spaceId": 12, "number": 12 }],
  "users": [
    {
      "userId": "1001",
      "headers": { "Authorization": "Bearer example-token" },
      "data": { "vehicleId": 2001, "initialBalance": 100 }
    }
  ]
}
```

(A real answer lists all 80 spaces and every user of the page.)

- Each user has their own vehicle, a funded wallet and login data that works until `credentialsValidUntil`.
- The same `batchId` and `offset` return the same users.
- `headers` are complete: Kronos sends them unchanged with every request of that user. JWT, opaque tokens, Basic
  authentication, API keys and several headers together all work.
- **Your business APIs need no login?** Set `"applicationAuth": { "type": "NONE" }` in the configuration. Then leave out
  `headers` and `credentialsExpireAt`; Kronos sends no login header. If a request has to name its user, put
  `{{user.userId}}` or `{{user.data.*}}` into a header or the body of that request, as in
  [`no-login.json`](../contract/examples/no-login.json). Seed, Audit and Cleanup still need the management key: it is
  never switched off. Without `applicationAuth`, or with `"type": "LOGIN_HEADERS"`, every user needs `headers` and the
  answer needs `credentialsExpireAt`, as before. Example answer:
  [`seed-responses/no-login.json`](../contract/examples/seed-responses/no-login.json).
- `data` is yours. Add whatever your business requests need.
- Every page lists the same 80 spaces. `spaceId` is your own ID, any text or number. `number` is the logical number:
  1 to 80, each exactly once.
- The official presets need a price of **USD 10**. Kronos checks it before any load. A trial accepts any price and currency.
- All spaces must be free on the booking date, and booking must be open for this batch at any time of day.
- Never delete data of another batch. Answer 409 `SPACES_NOT_FREE` instead.

**Your format is different?** Describe it instead of changing it. This maps `/id`, `/car_id`, `/accessToken` and
`/balance` of your answer to Kronos names:

```json
"seed": {
  "request": { "body": { "batch": "{{batch.id}}", "page": { "from": "{{seed.offset}}", "size": "{{seed.count}}" } } },
  "response": {
    "credentialsExpireAt": "/loginValidUntil",
    "booking": { "open": "/window/isOpen", "date": "/window/day", "price": "/window/fee" },
    "spaces": { "items": "/slots", "spaceId": "/ref", "number": "/label" },
    "users": {
      "items": "/accounts",
      "userId": "/id",
      "headers": { "Authorization": { "path": "/accessToken", "prefix": "Bearer " } },
      "data": { "vehicleId": "/car_id", "initialBalance": "/balance" }
    }
  }
}
```

## 2. Audit: report what is stored

Kronos first asks for `"section": "status"` until `settled` is `true`. Then it reads `reservations`, `charges`,
`accounts` and, if needed, `operations`, page by page with `cursor`.

```json
{
  "batchId": "20261216-101500-a1b2c3-trial",
  "section": "status",
  "settled": true,
  "outstanding": 0,
  "snapshotAt": "2026-12-16T10:17:02Z",
  "serverTime": "2026-12-16T10:17:02Z",
  "source": "postgresql",
  "targetDate": "2026-12-17",
  "priceMinor": 1000,
  "currency": "USD",
  "totals": { "reservations": 44, "charges": 44, "accounts": 50, "operations": 0 },
  "otherReservationsOnTargetDate": 0,
  "evidence": { "charges": "TRANSACTIONS", "balances": "AVAILABLE" }
}
```

```json
{
  "batchId": "20261216-101500-a1b2c3-trial",
  "section": "accounts",
  "items": [
    {
      "userId": "1001", "vehicleRef": 2001,
      "openingMinor": 10000, "depositCount": 1, "depositMinor": 2500, "chargedMinor": 1000, "closingMinor": 11500
    }
  ],
  "nextCursor": null
}
```

- Report facts, not a verdict. Read them from your database, never from a cache.
- Audit amounts are always whole minor units: 1000 means 10.00 USD.
- `settled: true` is a promise: no work of this batch is waiting, running or planned, so the facts no longer change.
- **You do not store something?** Say so in `evidence`. Never invent records. The result then shows what could not be
  checked; it cannot be a PASS if the money could not be checked at all.
- Asynchronous applications also list, under `operations`, the final outcome of every operation they accepted.
- For an unknown or cleaned batch, answer `settled: true` with all totals 0.

## 3. Cleanup: remove the batch

```json
{ "batchId": "20261216-101500-a1b2c3-trial", "status": "CLEAN",
  "remaining": { "users": 0, "reservations": 0, "pendingOperations": 0 } }
```

- Remove only this batch: data, cache entries, queued messages, retries and memory of every instance.
- After `CLEAN`, nothing of this batch may ever change anything again. A late message must do nothing.
- Still stopping work? Answer `IN_PROGRESS`; Kronos asks again.
- An unknown batch is also `CLEAN`. Never reset the whole database or flush a shared cache.

## 4. Describe your business APIs

Start from [`standard-seed.json`](../contract/examples/standard-seed.json). An application with other paths, names, types,
login header and refusals inside HTTP 200 is in [`custom-api.json`](../contract/examples/custom-api.json). Example:

```json
"reserve": {
  "method": "POST",
  "path": "/api/reservations",
  "body": { "vehicleId": "{{user.data.vehicleId}}", "spaceId": "{{space.spaceId}}" },
  "outcomes": [
    { "as": "SUCCESS", "status": [201] },
    { "as": "REJECTED", "reason": "SPACE_TAKEN", "status": [409], "where": { "/code": "SPACE_ALREADY_RESERVED" } },
    { "as": "CAPACITY_ERROR", "status": [429, 503] }
  ]
}
```

**Variables**

| Variable | Meaning |
|---|---|
| `user.userId`, `user.data.*` | The user that sends the request |
| `space.spaceId`, `space.number`, `space.data.*` | The space to reserve. Only for `reserve` |
| `deposit.amount`, `deposit.amountMinor`, `deposit.amountText` | 25, 2500 or "25.00". Only for `deposit` |
| `booking.date` | Booking date from your seed answer |
| `operation.uuid` | A new ID for every operation, for example for an idempotency key |
| `batch.id`, `batch.runId`, `money.currency` | Run information |
| `seed.offset`, `seed.count`, `seed.totalUsers`, `seed.requiredSpaces`, `seed.initialBalance`, `seed.initialBalanceMinor`, `seed.credentialsValidUntil` | Only in `seed.request.body` |

- A value that is only a placeholder keeps its type: `"{{space.spaceId}}"` becomes the number `12`. Inside longer text it
  becomes text. Values in `path` and `query` are encoded for you.
- Kronos adds the user's login headers itself. Templates cannot set them. With `applicationAuth` `NONE` there are no
  login headers, and your own headers, such as `X-User-Id: {{user.userId}}`, are sent as written.

**Response rules**

| Class | Use it for |
|---|---|
| `SUCCESS` | Done and stored |
| `REJECTED` + `reason` | A correct business "no": `SPACE_TAKEN`, `ALREADY_HAS_SPACE`, `INSUFFICIENT_BALANCE`, `BOOKING_CLOSED`, `OTHER` |
| `PENDING` | Accepted, not finished. Needs `correlation`, so that the audit can be matched |
| `CAPACITY_ERROR` | Overloaded |

- The first matching rule decides. An answer without a rule is a technical error.
- 429 and 5xx can only be `CAPACITY_ERROR`.
- `correlation` is optional for synchronous applications, but it makes the result more exact: point it at the
  reservation ID in your answer.

## Checklist

- [ ] The same seed page returns the same users twice
- [ ] Every user has a different login (unless your business APIs need none) and vehicle
- [ ] A wrong management key gets 401
- [ ] The audit totals equal the number of records in the pages
- [ ] Cleanup can be repeated, and the audit then shows only zeros
- [ ] Other data in the environment is untouched

## Not supported yet

Signed requests, login or token refresh during a run, cookies, mTLS, XML or form bodies, space lists that need several
pages, and Cloud Run services protected by IAM (planned for the cloud phase: see `docs/cloud-requirements.md`).
