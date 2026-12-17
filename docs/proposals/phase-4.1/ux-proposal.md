# Phase 4.1: a simpler way to connect an application

**Status: approved by the owner, B1 to B5 included, and implemented in Parts 1 to 6. Results and deviations: [`verification-history.md`](../../verification-history.md).**
Clickable mockup: open [`mockup.html`](mockup.html) in a browser. It has 12 screens with invented data.

## 1. The idea

Today, My App shows the parts of the configuration file as forms. The participant has to understand our model first.
The proposal turns this around: **participants paste a request and an answer that they already have, and say what the
values mean.** Kronos writes the configuration from that.

- The three pages stay. My App gets a start page and one guided setup with five steps.
- The configuration format, the Java request builder, the worker and k6 stay as they are.
- Most of the editor components stay. They move into the steps, and the new "paste and decide" screen does the first
  entry that takes the most work today.
- Four small additions to the portal backend are necessary, and one is recommended (section 8).

## 2. What makes it hard today

Checked in the running portal and in the code, as somebody who knows their own API but not Kronos:

| # | Finding | Why it hurts |
|---|---|---|
| 1 | "New" offers only "Kronos mock, standard seed", "… custom seed", "… custom seed and business APIs" | A newcomer has to pick one of our test applications to describe their own |
| 2 | An example nobody has touched says **"Configuration is valid"** | It looks finished, although every API in it belongs to our mock |
| 3 | The custom Seed page has 25 input fields, 11 selection lists and 28 buttons on 3,343 pixels. Reservation has 20, 12 and 41 on 2,458 | Everything has the same weight. Nothing says what is required or where to begin |
| 4 | Request fields are added one at a time: add, name, choose the kind, choose the value | The participant retypes a JSON that they could paste |
| 5 | One missing or empty required field removes **all** previews, also those of finished APIs | The help disappears exactly while somebody is working |
| 6 | A configuration with a missing part cannot be saved, and the management key needs a saved configuration | Nobody can stop halfway and continue later |
| 7 | In a new browser tab the sample answer is gone, and with it the request previews | A finished application looks broken |
| 8 | Response rules begin with status codes and conditions | Participants think in cases: "reserved", "space taken" |
| 9 | "Valid" is the only statement before a benchmark. Whether the application really answers that way is seen only on another page | Valid is easily taken for working |

## 3. Three ways to solve it

| Way | Advantage | Disadvantage |
|---|---|---|
| A. Better texts and layout in the six existing tabs | Little work | Findings 1, 2, 4, 5, 6 and 9 stay |
| B. A separate wizard, and the current editor as "advanced" | The wizard can be very simple | Two systems for one configuration. Your principle 3 excludes it |
| **C. One guided setup around the existing store and editors (recommended)** | One system. First entry by pasting, later changes in the same place | More work than A |

## 4. The journey

```
My App ─┬─ Connect a new application ─► 1 Connection ─► 2 Test data ─► 3 Business APIs ─► 4 Review ─► 5 Integration trial
        ├─ Explore a working demo ────► the same setup, already complete ──────────────► 4 Review        │
        ├─ Import a configuration ────► the same setup, at the first step that is incomplete             ▼
        └─ Open a saved application ──► the same setup, at the first step that is incomplete       Run Benchmark ─► Reports
```

- Every step can be opened at any time. The order is a recommendation, not a lock.
- Each step shows its own state: not started, "4 to confirm", complete, or a problem. Java's validation decides this.
- "Save and continue" saves unfinished work. Closing the browser loses nothing except sample answers.
- JSON editing, export, duplicate and delete are in the menu "More".

### What each screen does

The numbers are those of the mockup.

| Screen | Visible at once | Closed until needed |
|---|---|---|
| **1 Start** | Three ways to begin. A list of saved applications with setup, integration trial, official benchmark and the next sensible action | Duplicate, export, delete |
| **2 Connection** | Name, address, how the key is sent, the key | ID (made from the name). Paths of Seed, Audit and Cleanup, with the standard paths in one line. It opens by itself when paths differ or have an error |
| **3 Seed: format** | The choice "Kronos standard format" or "my own format". For an own format: paste the request, paste the answer, or insert an example | Everything about own formats, as long as the standard is chosen |
| **4 Seed: meaning** | One line for each required value, in three groups: users, spaces, booking and money. Open ones are highlighted | Additional login headers. Other Seed fields need no entry here: they are added when a request uses them |
| **5 Business APIs** | Three cards: reserve, view the spaces, deposit | |
| **6, 8 Request** | Method, address and body to paste. Below, every value with one decision: which Kronos value, or always the same. Preview beside it | URL parameters and headers. They open by themselves when they have content |
| **7 Answers** | One card for each case. Needed cases first. The question about the reservation ID | Rare cases, order of rules, conditions on headers |
| **9 Review** | The four statements of section 7, the way of the data, all requests | Single requests |
| **10 Trial, before** | What will be created, sent and removed, and at which address | Own size, with a link to Run Benchmark |
| **11, 12 Trial, after** | One line for each part, and a button to the place that needs a correction. Also what did **not** occur and is therefore not tested | Full report |

**Audit and Cleanup** have a fixed format. Step 1 explains that and shows a request and an expected answer to copy.

**Run Benchmark** shows the four statements for the chosen application. It advises a trial if none has passed with the
current setup. **Reports** marks trials as "Trial" and the others as "Official". Otherwise both pages stay as they are.

**Opening a saved application changes nothing in it.** On a phone, the steps become one line at the top.

## 5. Example: CityPark connects its own APIs

CityPark has a Seed API with its own format, reservations with `PUT`, and deposits in cents. This is the same setup as
our published example `custom-api.json`, so the result can be checked against it.

**Step 1, Connection.** CityPark enters the name, `http://host.docker.internal:9000`, "own header" `X-Benchmark-Key` and
the key. It opens "Paths" and enters `/internal/benchmark/prepare`, `/facts` and `/reset`. *Save and continue* saves the
unfinished setup and the key.

**Step 2, Test data.** CityPark chooses "my own format" and pastes the request that its Seed API expects:

```json
{ "batch": "demo-1", "page": { "from": 0, "size": 50, "of": 50 },
  "wallet": { "openingCents": 10000, "currency": "USD" }, "slots": 80, "loginUntil": "2026-12-16T11:15:00Z" }
```

| Pasted value | CityPark decides | Saved in the configuration |
|---|---|---|
| `batch` | Test batch ID | `{{batch.id}}` |
| `page.from`, `page.size`, `page.of` | Users to skip, users to create, users in total | `{{seed.offset}}`, `{{seed.count}}`, `{{seed.totalUsers}}` |
| `wallet.openingCents` | Opening balance in cents | `{{seed.initialBalanceMinor}}` |
| `wallet.currency`, `slots`, `loginUntil` | Currency, number of spaces, logins valid until | `{{money.currency}}`, `{{seed.requiredSpaces}}`, `{{seed.credentialsValidUntil}}` |

Then it pastes an answer:

```json
{ "loginValidUntil": "2026-12-16T12:00:00Z", "window": { "isOpen": true, "day": "2026-12-17", "fee": 10.00 },
  "slots": [ { "ref": 12, "label": 12 } ],
  "accounts": [ { "id": 1001, "car_id": 2001, "accessToken": "example-token", "balance": 100 } ] }
```

| Question | What Kronos does | CityPark |
|---|---|---|
| List of users, list of spaces | Finds two lists, asks which is which | `accounts`, `slots` |
| User ID, opening balance | Suggests `id` and `balance` | Confirms |
| Login | Asks for header, text in front, and field | `X-Session-Token` = `accessToken` |
| Space ID and space number | **No suggestion:** `ref` and `label` are both 12 | `ref` is the ID, `label` the number |
| Booking is open, booking date | Suggests the only yes/no value and the only plain date | Confirms |
| Price | Suggests `window.fee`, the only number outside the lists | Confirms |
| What 10 means | **No suggestion** | 10 US dollars |

Kronos then shows what Java made of it: user 1001, space 12 with number 12, price USD 10.00.

**Step 3, Reservation.** CityPark pastes a request that works today:

```
PUT http://host.docker.internal:9000/v2/lots/12/claim
{ "car": { "id": 2001 }, "day": "2026-12-17", "confirmed": true }
```

| Pasted value | What Kronos does | CityPark |
|---|---|---|
| `12` in the path | Asks: space ID and space number are both 12 | Space ID |
| `car.id` = 2001 | Suggests `accounts[].car_id`, the only field with this value | Confirms. Kronos adds the connection in step 2 by itself |
| `day` | Suggests the booking date | Confirms |
| `confirmed` | Asks | Always the same |

*Use this request* is possible when every value is decided. Then the answers:

| Case | Pasted example | Fields that CityPark ticks |
|---|---|---|
| Reserved | 200 `{"result":"OK"}` | `result` is `OK` |
| Space taken (needed) | 200 `{"result":"DENIED","why":"OCCUPIED"}` | `result` and `why` |
| User already has a space (recommended) | 200 `{"result":"DENIED","why":"ONE_PER_CAR"}` | `result` and `why` |
| Too much load | Already set: 429, 503 | |

The reservation ID is in the header `X-Claim-Number`.

**Step 3, View the spaces.** `GET /v2/lots?day=2026-12-17`. The date becomes the booking date. In a pasted answer,
CityPark chooses the list, the space ID, and `state` is `TAKEN` for a reserved space.

**Step 3, Deposit.** `POST /v2/balance/top-ups` with

```json
{ "requestId": "6f1c2c1e-0a53-4c7e-9d0b-6a1f5f0e7b11", "cents": 2000, "note": "Top-up" }
```

| Pasted value | What Kronos does | CityPark |
|---|---|---|
| `requestId` | Suggests "unique request ID", because of its form | Confirms |
| `cents` | **No suggestion.** Offers each amount with its value: dollars 20, cents 2000, text "20.00" | Deposit in cents |
| `note` | Asks | Text with a value: `Batch` + test batch ID |

**Step 4, Review.** Setup complete, 6 of 6 previews can be built. Nothing has been sent so far.

**Step 5, Integration trial.** The page says what will happen, and CityPark presses *Start the trial*. It passes, and
*Choose an official benchmark* leads to Run Benchmark. Had CityPark skipped the recommended case "user already has a
space", about half of the reservations would fit no example. The result would name the API and open the right page.

## 6. Rules for suggestions

A suggestion is only a button. **The configuration contains nothing that was not confirmed.**

| Kronos may suggest | When |
|---|---|
| A Seed field for a request value | Exactly one field of the sample has the same value |
| A field for a required Seed value | Exactly one field fits by type or by the same name |
| Unique request ID | The value has the form of a UUID |

| Kronos never suggests | Reason |
|---|---|
| Whether an amount is in dollars or cents, and which field is the deposit amount | A wrong guess changes every financial result |
| Space ID or space number when both are possible | Both can look right until the race |
| What an answer means | Only the team knows its business rules |
| "Always the same" for a pasted value | A user ID that stays fixed would send all requests as one vehicle |

Two possible fields mean a question, never a ranking. There is no "accept all" button.

## 7. Four statements that are never mixed

| Statement | Means | Does not mean | Source |
|---|---|---|---|
| **Setup** complete, n missing, n errors | Kronos has all it needs | That it is true | Java validation |
| **Request previews** n of 6 can be built | Java builds the request from the sample. Marked differently when example values were used | That the application accepts it | Java request builder. Nothing is sent |
| **Integration trial** passed, not passed, outdated, not run | The application behaved as described in about 50 requests | Performance, or behaviour under load | `result.json` of the last trial with the same setup |
| **Official benchmark** for each preset, with verdict and "provisional" | The result of that workload | Final approval | `result.json` |

- There is no combined "ready" badge, and a step never becomes green because an example was loaded.
- A trial counts as outdated when the setup has changed since. Kronos cannot notice changes inside the application, so
  the time of the trial is always shown.

**Nothing is executed by itself.** Seed, Audit and Cleanup run only after *Start the trial* or *Start benchmark*. The
portal still never contacts an application, so there is no "test connection" button. A wrong address shows in the trial.

## 8. Backend

### Necessary

| # | Change | Why the frontend cannot do it | Size |
|---|---|---|---|
| B1 | **Previews for finished parts of an unfinished setup.** An error in the deposit hides only the deposit preview | Today the portal builds nothing until the whole structure is right. The alternative would be a resolver in Angular | Medium, portal |
| B2 | **Unfinished setups can be saved**, if parts are only missing. Unknown fields, wrong types, or an address with login data are still refused. Such a setup is never valid and cannot start a run | Otherwise work is lost and the key cannot be entered in step 1. Changes decision 27 | Small, portal and one detail in `core` validation |
| B3 | **Last trial and last official results for each application**, and whether the setup is still the same. Compared with the configuration that every run already stores | That file is not available to the browser | Small, portal |
| B4 | **Delete a saved application** and its key. Refused while it has a run or test data that is not removed. Reports stay | There is no such function | Small, portal |

### Recommended, not necessary

| # | Change | Without it |
|---|---|---|
| B5 | **Demo with one click.** Compose gives the portal the mock's key as a secret, and the portal creates or resets the application "Demo". The key never reaches the browser | The demo asks once for the key from `.env` |

### Only frontend

Start page, steps, pasting, finding fields, suggestions, answer cards, texts, trial page (it uses the existing run API
and `result.json`), duplicate, the standard start, and example values.

**Example values:** without a sample answer, the browser fills the connected fields with invented values and sends them
to the existing preview API. Java still builds the request. The preview says "with example values, types may differ".
Real sample answers still stay in the browser tab, because they can contain logins.

### Not changed

Worker behaviour, k6 scripts, configuration schema and its version, `result.json`, locks, recovery, the request builder,
and the protection of keys. Existing configurations stay valid and are not converted.

## 9. Existing components

| Component | Plan |
|---|---|
| `configuration.store`, `json-document`, `answer-fields`, `kronos-values` | **Keep.** The text stays the only state. Small additions |
| `request-preview`, `data-flow`, `json-editor`, `issue-list`, `message`, `status-indicator`, confirmation dialog | **Keep** |
| `template-text`, `pointer-field`, `conditions`, `origin-chip` | **Keep** for details and later changes |
| `field-mapping` | **Keep** as the editor after pasting: nested fields, lists, types, parameters, headers. Columns reordered to match the new screen |
| `run-progress` | **Move** to `shared`, used by Run Benchmark and the trial |
| `connection-section` | **Adapt.** Paths closed by default, money moves to test data, the field with only "None" goes |
| `seed-section`, `seed-mapping` | **Adapt.** Same logic; one line for each value, with suggestion and confirmation |
| `outcome-rules` | **Adapt.** Shown as cases. The current rule list stays under "Other cases" |
| `operation-section` | **Split** into request and answers |
| `review-section` | **Adapt.** With the four statements |
| `application-page` | **Replace** by a start page and a setup page. Opening, saving, import and the questions before losing changes are taken over |
| New | Start page, steps, paste and decide, answer card, the four statements, trial step, and three small helpers: address splitter, suggestions, example values |

### Nothing gets lost

| Ability today | New place |
|---|---|
| Several custom fields, nested JSON, lists, typed values | Found when pasting, changed in `field-mapping` |
| Text that contains values, such as `Batch [Test batch ID]` | "Text with a value" |
| Own login headers, several headers, text in front | Test data |
| Own paths for Seed, Audit and Cleanup | Connection |
| Conditions on fields and headers, order of rules, "result comes later" | Answers, "Other cases" |
| JSON editor, import, export | "More" and start page |
| Fields that the forms do not know | Kept, as today, because only the changed place is written |

Pasting over an existing request asks first. It replaces method, address, parameters and body, never headers or answers.

## 10. Plan

Each part ends with tests and a check in the browser, and a local commit. Nothing is pushed without approval.

| Part | Content | Result |
|---|---|---|
| 1 | B1 to B4 with tests | The current pages still work |
| 2 | Start page, setup with five steps, existing editors inside | Findings 1, 2, 6 and 9 partly solved |
| 3 | Connection and test data, with pasting and suggestions | **I stop here and show it to you** |
| 4 | Business APIs: request and answers | Reservation, spaces and deposit by pasting |
| 5 | Review, trial, four statements, demo (B5 if approved), small changes on the other two pages | The complete journey |
| 6 | Full verification, documents, evidence | **Stop for your review** |

The stop after part 3 is deliberate: "paste and decide" is the core idea. If it does not feel right, only one use of it
has to change.

### Accepted when

1. CityPark from section 5 is connected from an empty start, only by clicking and pasting. All six requests and the
   understood test data equal those of `custom-api.json`. Trial and race pass against the mock.
2. A setup in the standard format needs no entry in the Seed step except the choice, and the values its requests use.
3. An untouched start is never complete. An unconfirmed suggestion is never in the JSON.
4. One broken part leaves the previews of the other parts visible. An unfinished setup survives closing the browser.
5. All four examples and the difficult one from Phase 4 survive import, visual change and export as before.
6. No call reaches the mock before *Start*. Checked in the mock, not only in the browser.
7. Changing one value after a passed trial makes it "outdated". Undoing the change makes it "passed" again.
8. The Phase 4 checks for credentials, phone and tablet widths, and keyboard use are repeated.
9. **One person who does not know Kronos connects an application without help.** Automated tests cannot show this, so it
   needs you or a teammate.

## 11. Limits that stay

- Pasted answers are not tested against the rules before the trial. k6 does that check, and a second version in Java or
  Angular could decide differently.
- A rare answer may not occur in a small trial. The page then says that it was not tested.
- Asynchronous applications can be described, but are verified only in Phase 5. Boards with several pages stay unsupported.
- Pasting a `curl` command, importing OpenAPI or Postman files, and a connection test are not part of this proposal.

## 12. Decisions for you

| # | Question | Recommendation |
|---|---|---|
| 1 | Is the five-step journey with "paste and decide" right? | Yes |
| 2 | May unfinished setups be saved (B2)? This changes decision 27 | Yes, without it the journey does not work |
| 3 | May a saved application be deleted in the portal (B4)? | Yes, reports stay |
| 4 | Should the demo work with one click (B5)? | Yes |
| 5 | Must a trial pass before an official benchmark can start? | No, only a clear hint. A lock would be a new rule |
