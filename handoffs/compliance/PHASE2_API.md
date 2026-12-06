# Phase 2 v1 API: frameworks, requirements, applicability, control links

Status: final for backend PR 1 (v1 scope of PHASE2_SPEC.md section 0) · 2026-12-06

All paths are under `/kazan/compliance`. Every call needs the JWT and the `X-Organization-ID` header, like
the score and control endpoints. Members (and admins, owners) read; admins and owners write; guests get
403 `ORG_SEC_003`, and a member without access to Kazan gets 403 `APP_SEC_001`. Every answer uses the usual envelope:

```json
{ "success": true, "message": "...", "data": <payload>, "pagination": null }
```

Errors: `{ "success": false, "message": "...", "error": { "code": "KAZ_...", "message": "...", "errorValues": { ... } } }`.

No list is paged. There is no by-key or by-id read: look a framework up with `GET /frameworks?key=` and
a requirement with `GET /requirements?key=` (exact, case ignored; 0 or 1 row).

## Enums

| Enum | Values |
|---|---|
| `ComplianceRequirementTheme` | `ORGANIZATIONAL`, `PEOPLE`, `PHYSICAL`, `TECHNOLOGICAL` (A.5, A.6, A.7, A.8); may be `null` for a future framework without themes |
| `ComplianceRequirementStatus` | `IMPLEMENTED`, `PARTIALLY_IMPLEMENTED`, `NOT_IMPLEMENTED`, `NOT_APPLICABLE` (the four values of an ISO Statement of Applicability) |
| `ComplianceControlOutcome` (existing) | `TODO`, `PASS`, `PARTIAL`, `FAIL`, `NO_LICENSE`, `NOT_APPLICABLE` |

## Seed

One framework: key `ISO27001:2022`, name `ISO/IEC 27001`, version `2022`, publisher `ISO/IEC`.
93 requirements: the Annex A controls `A.5.1` … `A.8.34`, flat (no hierarchy, no clauses 4–10). Each has
`key` = `ISO27001:2022/<code>` (e.g. `ISO27001:2022/A.8.13`), `code`, short English `title`, `theme`,
`sortOrder` 1–93 in document order, a `description` (what the control asks, 1–2 sentences) and a
`guidance` (how organizations typically meet it, 1–3 sentences). Description and guidance are our own
wording, never text of the standard, and neutral to any product, cloud, office or industry. Read-only: no endpoint writes frameworks or requirements.

## Derived values (computed on every read, never stored)

**Status of a requirement** for the organization. Counted controls = its linked controls whose outcome
is not `NOT_APPLICABLE` (a control's workflow `status` never counts). First matching rule wins:

1. `NOT_APPLICABLE`: the organization set the requirement as not applicable.
2. `NOT_IMPLEMENTED`: no counted control (nothing linked, or only controls with outcome `NOT_APPLICABLE`).
3. `NOT_IMPLEMENTED`: any counted control is `FAIL` or `NO_LICENSE`.
4. `IMPLEMENTED`: every counted control is `PASS`.
5. `PARTIALLY_IMPLEMENTED`: any counted control is `PASS` or `PARTIAL`.
6. `NOT_IMPLEMENTED`: every counted control is `TODO`.

**Readiness** of a framework, over all its requirements (filters never change it):

```
applicableCount     = requirementCount − notApplicableCount
readinessPercentage = 0                                                            if applicableCount = 0
                    = round((2·implementedCount + partiallyImplementedCount) · 100 / (2·applicableCount))  otherwise (half up)
```

IMPLEMENTED counts 2, PARTIALLY_IMPLEMENTED 1, NOT_IMPLEMENTED 0; NOT_APPLICABLE leaves both sides.
Show "–" instead of 0 % when `applicableCount` is 0. Gaps are the rows with `status = NOT_IMPLEMENTED`
and an empty `controls` array (filter on the client).

## GET /frameworks (MEMBER)

Query parameters (all optional, combined):

| Param | Meaning |
|---|---|
| `key` | exact, case ignored (`iso27001:2022` finds it, `ISO27001` does not); 0 or 1 row |
| `search` | key or name, partial, case ignored; `%` and `_` are literal; max 255 |
| `sortBy` | `key` or `name`; default `name`; anything else falls back to the default |
| `sortDirection` | `asc` (default) or `desc`; anything else 422 `GEN_VAL_001` |

Response `data`: array of

```json
{
  "id": "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f",
  "key": "ISO27001:2022",
  "name": "ISO/IEC 27001",
  "version": "2022",
  "publisher": "ISO/IEC",
  "description": "Information security management systems: requirements and the Annex A reference controls.",
  "readiness": {
    "requirementCount": 93,
    "applicableCount": 88,
    "notApplicableCount": 5,
    "implementedCount": 40,
    "partiallyImplementedCount": 12,
    "notImplementedCount": 36,
    "readinessPercentage": 52
  }
}
```

`description` may be null; every readiness field is an integer, never null.

## GET /requirements (MEMBER)

The rows of the Statement of Applicability. Query parameters (all optional, combined):

| Param | Meaning |
|---|---|
| `frameworkKey` | exact, case ignored; without it, the requirements of every framework |
| `key` | requirement key, exact, case ignored (`iso27001:2022/a.8.13` finds it, `A.8.13` does not); 0 or 1 row |
| `search` | key, code, title or description, partial, case ignored; `%` and `_` are literal; max 255 |
| `applicable` | `true`: applies (no decision, or set applicable); `false`: set not applicable |
| `sortBy` | `sortOrder` or `title`; default framework key then `sortOrder`; anything else falls back |
| `sortDirection` | `asc` (default) or `desc` |

Response `data`: array of `ComplianceRequirementResponse`:

```json
{
  "id": "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e",
  "key": "ISO27001:2022/A.8.13",
  "frameworkKey": "ISO27001:2022",
  "code": "A.8.13",
  "title": "Information backup",
  "description": "Backups of information, software and systems are made, kept safe and tested by restoring them.",
  "guidance": "Automated backups on a defined schedule, copies kept in a separate location and protected from deletion or alteration, and regular test restores.",
  "theme": "TECHNOLOGICAL",
  "sortOrder": 72,
  "applicable": true,
  "justification": null,
  "applicabilityUpdatedAt": null,
  "applicabilityUpdatedById": null,
  "applicabilityUpdatedByFirstName": null,
  "applicabilityUpdatedByLastName": null,
  "status": "PARTIALLY_IMPLEMENTED",
  "controls": [
    { "id": "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c", "key": "KCTL-51", "name": "Immutable database backups", "outcome": "PASS" },
    { "id": "7a8b9c0d-1e2f-4a3b-9c4d-5e6f7a8b9c0d", "key": "KCTL-52", "name": "Restore drill", "outcome": "TODO" }
  ]
}
```

| Field | Note |
|---|---|
| `description`, `guidance` | never null; our own wording |
| `theme` | nullable |
| `applicable` | boolean, never null; `true` without a decision |
| `justification` | nullable |
| `applicabilityUpdatedAt` | ISO-8601 instant; null without a decision |
| `applicabilityUpdatedById/FirstName/LastName` | who last set the applicability; null without a decision or once that user is deleted |
| `status` | never null |
| `controls` | the organization's linked controls, by control number; empty array when none |

A control's current links in a framework are the rows whose `controls` contain it (the CLI mapping import
reads them this way, from one `GET /requirements?frameworkKey=` call).

## PUT /requirements/{requirementId}/applicability (ADMIN)

Body:

```json
{ "applicable": false, "justification": "No physical premises; all staff work remotely." }
```

| Field | Rule |
|---|---|
| `applicable` | boolean, required (a missing field is 422, never read as false) |
| `justification` | string, max 2000, optional; stripped, blank becomes null; required only when `applicable` is false |

Answer 200 with the recomputed `ComplianceRequirementResponse` of that row. The first save creates the
decision; setting `applicable: true` later keeps it (so `applicabilityUpdatedBy*` show who decided) and
replaces the justification with the one sent (null when none). The compliance score is not touched.

| Case | Answer |
|---|---|
| unknown requirement | 404 `KAZ_NOT_024` |
| `applicable` missing, justification over 2000 | 422 `GEN_VAL_001` |
| `applicable: false` without a justification (or blank) | 422 `KAZ_VAL_067` |

## PUT /controls/{controlId}/requirements (ADMIN)

Replaces the control's links to the requirements of one framework. Links to other frameworks stay.

Body:

```json
{ "frameworkKey": "ISO27001:2022", "requirementIds": ["2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e"] }
```

| Field | Rule |
|---|---|
| `frameworkKey` | required, not blank, max 32, case ignored |
| `requirementIds` | required array, max 200, no null entries; may be empty (unlinks the framework); duplicates collapse |

Answer 200 with the control's requirements in that framework, in `sortOrder`:

```json
[ { "id": "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e", "key": "ISO27001:2022/A.8.13", "code": "A.8.13", "title": "Information backup" } ]
```

Sending the same set again changes nothing. Two replaces of the same control run one after the other.
The compliance score is not touched.

| Case | Answer |
|---|---|
| control unknown or of another organization | 404 `KAZ_NOT_020` |
| unknown framework | 404 `KAZ_NOT_025` (`errorValues.frameworkKey`) |
| an id that is no requirement of that framework | 422 `KAZ_VAL_068`; `errorValues.requirementIds` lists the offending ids, `errorValues.frameworkKey` the framework; nothing is written |
| missing `frameworkKey` / `requirementIds`, over 200 ids | 422 `GEN_VAL_001` |

## Unchanged

`GET /kazan/compliance`, `/trend`, `/controls` (and its writes) and `/settings` are unchanged. The control
list has no `requirementId` filter in v1; a requirement's controls are the `controls` of its row.

## Error codes added

| Code | HTTP | Meaning |
|---|---|---|
| `KAZ_NOT_024` | 404 | Compliance requirement not found |
| `KAZ_NOT_025` | 404 | Compliance framework not found |
| `KAZ_VAL_067` | 422 | A requirement that does not apply needs a justification |
| `KAZ_VAL_068` | 422 | Every requirement must belong to the framework named in the request |
