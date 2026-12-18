# When the application lacks something

Most applications have the three business APIs, but not yet everything that Kronos needs around them. This page says how
to report each gap. The rule is always the same: **describe what exists, report what is missing, invent nothing.** Kronos
can import an unfinished configuration and shows what is missing at the step where it belongs.

Building a missing part is the team's work in their own application, after this task. The contract for it is in
[docs/integration-guide.md](docs/integration-guide.md) and [contract/](contract/README.md).

| Missing or different | Effect | Write into the configuration | What the team can do |
|---|---|---|---|
| **Seed, Audit or Cleanup** missing | No trial can start | Everything else. Leave out `managementAuth`, and `managementPaths` unless the team has chosen paths. The file then misses one required field, which Kronos shows at the import | Build them as described in the guide, sections 2, 4, 5 and 6, with a key check |
| **Audit or Cleanup in another format** | Kronos cannot read them; their format is fixed | Their paths, if they exist | Change them to the contract |
| **Seed in another format** | None, if all information is there | A `seed` mapping | Nothing, or add the missing fields |
| **Seed lacks information**: no login per user although the business APIs need one, no 80 spaces numbered 1 to 80, no booking date or price, no balance | No trial can start | The mapping of what exists | Add the missing fields |
| **No management key check** | Allowed only in an isolated environment | `"managementAuth": {"type": "NONE"}` only when Seed, Audit and Cleanup exist and the code checks no key | Add a key check, or protect the three APIs another way (guide, section 3) |
| **Business API missing**: no reservation, list of spaces or deposit | No trial can start | The other operations. An operation without method, path and outcomes cannot be written | Build it, or explain why the application has none |
| **No error for "space taken"** that can be told apart from other errors | Every refusal counts as a technical error | `reserve` without the rule; Kronos reports it as missing | Return a distinct status or code |
| **Accepts first, finishes later, but returns no ID** | Accepted requests cannot be matched with Audit | The operation without `PENDING` and without `correlation` | Return an ID, or accept one from the request (`{{operation.uuid}}`) |
| **List of spaces in several pages**, or not all 80 in one answer | Not supported yet; Kronos stops before the load | `spaces` as it is, with `board` | Offer one answer with all spaces |
| **Login that must be renewed** during the test, cookies, client certificates, signed requests | Not supported yet | What exists | Offer a login header that stays valid until `credentialsValidUntil` |
| **XML or form bodies** | Not supported yet | Nothing for that operation | Offer a JSON variant of the API |
| **No single charges stored** | Allowed; financial checks use what exists | Nothing; Audit reports `evidence.charges` `AGGREGATE` or `UNAVAILABLE` | Nothing, or store charges |
| **No balances that Audit can read** | Without any evidence about money, the result cannot be a pass | Nothing; Audit reports `evidence.balances` `UNAVAILABLE` | Make balances readable |
| **Amounts in floating point** | Rounding can break the financial checks | `money` as the API sends it | Store whole cents or decimal numbers |

## How to report a gap

In `kronos-findings.md`, under "Missing capabilities", one row per gap:

- what is missing, with the place in the code where it would belong or where the different behaviour is;
- its effect on Kronos, from the table above;
- the section of the guide that describes what is needed.

Also set "Ready for an integration trial" to "no" when a gap blocks the trial. Never add an endpoint, field, status code or
error code to the configuration because the application *should* have it.
