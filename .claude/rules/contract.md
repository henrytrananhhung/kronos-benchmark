---
paths:
  - "contract/**"
  - "docs/integration-guide.md"
---
# Contract rules

Participants in any language read these files, so write for someone who has never seen our Java code.

A contract change is complete only when all of these agree:
1. `contract/schemas/*.json` (JSON Schema 2020-12) and `contract/openapi/management-api.yaml` (OpenAPI 3.1)
2. Examples in `contract/examples/`, plus a broken example that must fail at the expected field
3. The models and validator in `core`, and the mock's own request and response classes
4. `docs/integration-guide.md`, the guide in the portal (`guide-*` components, `management-fields.ts`) and the file list in
   `ContractArchiveService`

- Audit amounts are integer minor units. Configuration amounts follow `money.unit`.
- Field selection uses JSON Pointer. Placeholders are `{{user.data.vehicleId}}`. No expressions or scripts.
- 429 and 5xx can never mean SUCCESS, REJECTED or PENDING.
- Receivers ignore unknown fields in management responses, so adding an optional field is not a breaking change.
