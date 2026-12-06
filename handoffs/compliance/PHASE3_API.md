# Phase 3 API: assets, risks, evidence

Status: final for the backend logic PR (stacked on the scaffold PR) · 2026-12-06

All paths are under `/kazan/compliance`. Every call needs the JWT and the `X-Organization-ID` header.
Members (and admins, owners) read. Admins and owners write. Guests get 403 `ORG_SEC_003`. A member
without access to Kazan gets 403 `APP_SEC_001`. The envelope and error shape are the same as in
PHASE2_API.md.

No list is paged. There is no by-key or by-id read: look an item up with `GET /<list>?key=` (exact,
case ignored, 0 or 1 row). Every list sorts with `sortBy` and `sortDirection` (`ASC`/`DESC`). An
unknown `sortBy` falls back to the default order. Ties always break on the number, then the ID.

## Keys

Every asset, risk and evidence item gets a number, counted per organization, and a key `<PREFIX>-<NN>`
(at least two digits, e.g. `RSK-04`, `BM-117`). Both are issued before the first write and never change.
The prefixes are in the compliance settings:

| Setting field | Default | Used for |
|---|---|---|
| `controlKeyPrefix` | `KCTL` | controls (required on PUT) |
| `riskKeyPrefix` | `RSK` | risks |
| `assetKeyPrefix` | `BM` | assets |
| `evidenceKeyPrefix` | `BW` | evidence |

`GET /settings` returns all four. `PUT /settings` (ADMIN) sets them. A prefix is an upper-case letter
followed by 1–9 upper-case letters or digits. A null risk, asset or evidence prefix keeps the current
one. A new prefix applies only to items created afterwards.

## Enums

| Enum | Values |
|---|---|
| `ComplianceAssetCategory` | `SOFTWARE`, `THIRD_PARTY_SERVICE`, `INFORMATION`, `INFRASTRUCTURE`, `ACCOUNT`, `HARDWARE`, `PHYSICAL` |
| `ComplianceAssetLevel` | `LOW`, `MEDIUM`, `HIGH` |
| `ComplianceAssetStatus` | `ACTIVE`, `RETIRED` |
| `ComplianceRiskLevel` | `LOW` (1–5), `MEDIUM` (6–10), `HIGH` (11–15), `CRITICAL` (16–25) |
| `ComplianceRiskTreatment` | `REDUCTION`, `AVOIDANCE`, `TRANSFER`, `ACCEPTANCE` |
| `ComplianceRiskStatus` | `OPEN`, `IN_TREATMENT`, `CONTROLLED`, `ACCEPTED` |
| `ComplianceRiskApproval` | `DRAFT`, `APPROVED` |
| `ComplianceEvidenceType` | `PULL_REQUEST`, `TICKET`, `BACKUP_RUN`, `FILE` |

## Derived values (computed on every read, never stored)

- **Asset `criticality`**: the median of confidentiality, integrity and availability. It is `null` only
  for a discovered asset whose levels are still unset; discovery (#177) brings those assets. On this
  branch every asset has all three levels, so criticality is never null yet. Show "–" for null.
- **Risk `score`**: likelihood × impact (1–5 each, so 1–25). The database stores it as a generated
  column.
- **Risk `level`**: the band of the score (see the enum).
- **Risk `controls`**: the distinct controls linked to the risk's requirements, in the order the
  requirement links are read. They are read-only; change them through the control–requirement links.

## Assets

| Method | Path | Role | Body | Answer |
|---|---|---|---|---|
| GET | `/assets` | MEMBER | – | `ComplianceAssetResponse[]` |
| POST | `/assets` | ADMIN | `ComplianceAssetRequest` | 201 `ComplianceAssetResponse` |
| PUT | `/assets/{assetId}` | ADMIN | `ComplianceAssetRequest` | `ComplianceAssetResponse` |
| DELETE | `/assets/{assetId}` | ADMIN | – | 200, no data |
| PUT | `/controls/{controlId}/assets` | ADMIN | `{ "assetIds": [] }` | `ComplianceAssetSummaryResponse[]` |

- **List filters**: `search` (key or name; contains, case ignored), `key`, `category`, `status`.
- **Sort**: `key` (by number), `name`, `category`, `status`, `updatedAt`. Default: `number` ascending.
- **Request fields**: `name` (required), `category` (required), `ownerRole` (required), `location`,
  `confidentiality`, `integrity`, `availability` (required on a manual write), `description`, `status`
  (POST: null gives `ACTIVE`; PUT: null keeps the current status), `retirementReason`.
- **Retirement**: `RETIRED` needs a `retirementReason`; `ACTIVE` has none. Otherwise 422 `KAZ_VAL_073`.
- **Delete**: refused with 409 `KAZ_STA_026` while risks link to the asset. `errorValues.riskKeys` lists
  them. Retire the asset instead. The control links go with the row.
- **Response**: every request field, plus `id`, `key`, `criticality`, `risks` (`{id, key, title, level}`,
  each risk that links to the asset), `controls` (`{id, key, name, outcome}`), `updatedById`,
  `updatedByFirstName`, `updatedByLastName`, `createdAt` and `updatedAt`.

## Risks

| Method | Path | Role | Body | Answer |
|---|---|---|---|---|
| GET | `/risks` | MEMBER | – | `ComplianceRiskResponse[]` |
| POST | `/risks` | ADMIN | `ComplianceRiskRequest` | 201 `ComplianceRiskResponse` |
| PUT | `/risks/{riskId}` | ADMIN | `ComplianceRiskRequest` | `ComplianceRiskResponse` |
| DELETE | `/risks/{riskId}` | ADMIN | – | 200, no data |
| PUT | `/risks/{riskId}/assets` | ADMIN | `{ "assetIds": [] }` | `ComplianceRiskResponse` |
| PUT | `/risks/{riskId}/requirements` | ADMIN | `{ "frameworkKey": "ISO27001:2022", "requirementIds": [] }` | `ComplianceRiskResponse` |
| PUT | `/risks/{riskId}/vulnerabilities` | ADMIN | `{ "vulnerabilityIds": [] }` | `ComplianceRiskResponse` |

- **List filters**: `search` (key or title), `key`, `status`, `treatment`, `approval`, `ownerRole` (exact,
  case ignored), `assetId`,
  `requirementId`, `vulnerabilityId`.
- **Sort**: `key` (by number), `title`, `score`, `likelihood`, `impact`, `status`, `treatment`,
  `updatedAt`. Default:
  `score` descending, then `number`.
- **Request fields**: `title`, `category`, `description`, `ownerRole`, `likelihood` (1–5), `impact` (1–5),
  `treatment`, `treatmentPlan`, `residualLevel`, `status`, `approval`, `approvedOn`, `approvedBy`,
  `acceptanceJustification`, `assetIds`. A full write replaces the assets.
- **Approval**: `APPROVED` needs `approvedOn` (not after today, UTC) and `approvedBy`. `DRAFT` has
  neither. Otherwise 422 `KAZ_VAL_069`.
- **Acceptance**: `ACCEPTANCE` needs an `acceptanceJustification`. Otherwise 422 `KAZ_VAL_070`.
- **Link writes**: each replaces one set. Requirements are replaced only within the named framework; the
  links to other frameworks stay. A link write never changes the score. Errors: 422 `KAZ_VAL_072` (asset
  of no or another organization, `errorValues.assetIds`), 404 `KAZ_NOT_025` (no framework with the
  `frameworkKey`, requirements write only), `KAZ_VAL_068` (requirement not in the framework),
  `KAZ_VAL_071` (not a live vulnerability of the organization).
- **Delete**: the risk goes with its three link sets.
- **Response**: every request field (but `assetIds`), plus `id`, `key`, `level`, `assets`
  (`{id, key, name, criticality}`), `requirements` (`{id, key, code, title}`), `controls` (derived),
  `vulnerabilities` (`{id, key, title, severity, status}`), the last editor, `createdAt` and
  `updatedAt`.

## Evidence

| Method | Path | Role | Body | Answer |
|---|---|---|---|---|
| GET | `/evidence` | MEMBER | – | `ComplianceEvidenceResponse[]` |
| POST | `/evidence` | ADMIN | `ComplianceEvidenceRequest` | 201 `ComplianceEvidenceResponse` |
| PUT | `/evidence/{evidenceId}` | ADMIN | `ComplianceEvidenceRequest` | `ComplianceEvidenceResponse` |
| DELETE | `/evidence/{evidenceId}` | ADMIN | – | 200, no data |
| PUT | `/evidence/{evidenceId}/controls` | ADMIN | `{ "controlIds": [] }` | `ComplianceEvidenceResponse` |

- **List filters**: `search` (key or title), `key`, `type`, `controlId`.
- **Sort**: `key` (by number), `title`, `type`, `collectedAt`, `validUntil`, `updatedAt`. Default:
  `collectedAt`
  descending, then `number` descending.
- **Request fields**: `title`, `description`, `type`, `pullRequestId`, `ticketId`, `backupRunId`,
  `collectedAt`, `validUntil`.
- **Source**: exactly the ID of the type is set (`PULL_REQUEST` → `pullRequestId`, the ID of a pull
  request share; `TICKET` → `ticketId`; `BACKUP_RUN` → `backupRunId`). `FILE` has none. A source of
  another organization, or a missing one, gives 422 `KAZ_VAL_074` (`errorValues.type`, plus
  `sourceId` when the lookup failed). An update may change the type; the old source is cleared.
- **Validity**: `validUntil` must not be before `collectedAt`. Otherwise 422 `KAZ_VAL_075`.
- **Controls**: 422 `KAZ_VAL_076` for a control of no or another organization (`errorValues.controlIds`).
- **Files**: a `FILE` item keeps its files as attachments. Upload with
  `POST /storage/attachments`, with `entityType` `EVIDENCE` and the evidence ID as `entityId` in the
  metadata part. The `EVIDENCE` rule lets every member who may open Kazan read the files and only
  admins change them. Deleting the evidence deletes its files. Files can only be uploaded after the item
  exists, so a `FILE` item may have no files yet; the backend does not require one.
- **Collector**: the creator is recorded as `collectedBy` and never changes.
- **Response**: every request field, plus `id`, `key`, the source's display fields (all null unless the
  type matches):
  - `pullRequestTitle`, `pullRequestNumber`, `pullRequestRepository`;
  - `ticketKey`, `ticketTitle`;
  - `backupRunName`, `backupRunCompletedAt`;

  plus `collectedById`, `collectedByFirstName`, `collectedByLastName`, `controls`
  (`{id, key, name, outcome}`), the last editor, `createdAt` and `updatedAt`.
- **Backup sources**: `DELETE /kazan/backup-sources/{sourceId}` is refused with 409 `KAZ_STA_027` while
  evidence refers to one of the source's runs. The runs go with the source, and the database keeps
  `NO ACTION` on the evidence source keys, so the proof is never silently lost.

## Vulnerabilities (changed)

- `GET /kazan/vulnerabilities?riskId=<id>` (still paged) returns only the vulnerabilities linked to that risk. A risk
  of another organization gives an empty list.
- Every `VulnerabilityResponse` carries `risks`: `{id, key, title, level}` for each risk that links to
  the vulnerability, empty when none.

## Error codes

| Code | HTTP | When |
|---|---|---|
| `KAZ_NOT_025` | 404 | No framework with the `frameworkKey` (`PUT /risks/{riskId}/requirements`) |
| `KAZ_NOT_026` | 404 | Risk not found or of another organization |
| `KAZ_NOT_027` | 404 | Asset not found or of another organization |
| `KAZ_NOT_028` | 404 | Evidence not found or of another organization |
| `KAZ_VAL_068` | 422 | A requirement is not in the named framework |
| `KAZ_VAL_069` | 422 | Approval fields do not match the approval |
| `KAZ_VAL_070` | 422 | Acceptance without justification |
| `KAZ_VAL_071` | 422 | A vulnerability is not a live one of the organization |
| `KAZ_VAL_072` | 422 | An asset is not one of the organization |
| `KAZ_VAL_073` | 422 | Retirement reason does not match the status |
| `KAZ_VAL_074` | 422 | Evidence source does not match its type or organization |
| `KAZ_VAL_075` | 422 | `validUntil` before `collectedAt` |
| `KAZ_VAL_076` | 422 | A control is not one of the organization |
| `KAZ_STA_026` | 409 | Asset delete while risks link to it |
| `KAZ_STA_027` | 409 | Backup source delete while evidence refers to its runs |
