---
paths:
  - "contract/**"
  - "docs/integration-guide.md"
  - "core/src/main/java/**/model/{configuration,evidence,seed}/**"
  - "core/src/main/java/**/{builder,resolver,validator}/**"
  - "mock-app/src/main/java/**/dto/**"
  - "portal/backend/src/main/java/**/{ContractArchive,Example,IntegrationExample}Service.java"
  - "portal/frontend/src/app/**/guide-*/**"
  - "portal/frontend/src/app/**/guide-*"
  - "portal/frontend/src/app/**/endpoint-*/**"
  - "portal/frontend/src/app/**/step-intro/**"
  - "portal/frontend/src/app/**/management-fields*"
---
# Contract rules

Participants in any language read the contract and the guide, so write for someone who has never seen our Java code.

A contract change is complete only when all of these agree:
1. `contract/schemas/*.json` (JSON Schema 2020-12) and `contract/openapi/management-api.yaml` (OpenAPI 3.1)
2. Examples in `contract/examples/`, standard and custom, plus a broken example that must fail at the expected field
3. The models and validator in `core`, what the worker sends and accepts, and the mock's own request and response classes
4. `docs/integration-guide.md`, `contract/README.md`, the guide in the portal (`guide-*` components, `management-fields.ts`),
   the instructions in the setup (`step-intro`, `endpoint-instructions`) and the file list in `ContractArchiveService`

- Never add or tighten a requirement because a page or a document would be simpler with it. Contract changes need the owner.
- `managementAuth` and `applicationAuth` are independent, and each may be `NONE`. Say for every key or login rule when it applies.
- A shortened example says that it is shortened. A complete one passes the schema **and** the checks of the worker, for
  example 50 users and the spaces 1 to 80. The schema alone does not prove that Kronos accepts it.
- Audit amounts are integer minor units. Configuration amounts follow `money.unit`.
- Field selection uses JSON Pointer. Placeholders are `{{user.data.vehicleId}}`. No expressions or scripts.
- 429 and 5xx can never mean SUCCESS, REJECTED or PENDING.
- Receivers ignore unknown fields in management responses, so adding an optional field is not a breaking change.
