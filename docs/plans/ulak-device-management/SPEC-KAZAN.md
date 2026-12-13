# Spec: Ulak device management, Kazan integration

## 1. Summary

Feature `ulak-device-management`, Kazan part: Kazan discovers every Mac that Ulak manages as a compliance asset, checks it against the device baseline of SPEC.md D1, records the result as evidence on the DEVICES controls and opens a P1 ticket per failed rule; everything else is in SPEC.md.

## 2. User stories and acceptance criteria

See SPEC.md section 2; the Kazan outcomes are the acceptance points of D10 below.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| `ComplianceAssetSource` (MANUAL, AZURE, GITHUB) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceAssetSource.java:15` |
| `ComplianceAssetResourceType.GITHUB_ORGANIZATION`, constructor (source, Resource Graph type, default category) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceAssetResourceType.java:42`, `:57` |
| `ComplianceAssetCategory.HARDWARE` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceAssetCategory.java:37` |
| `ComplianceControlCategory.DEVICES` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceControlCategory.java:40` |
| `ComplianceEvidenceType` (PULL_REQUEST, TICKET, DRILL, BACKUP_RUN, FILE) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceEvidenceType.java:18` |
| `ComplianceDiscoveryCollector` (`source()`, `isAvailable`, `collect`) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/collector/ComplianceDiscoveryCollector.java:28` |
| `GithubDiscoveryCollector`, model for the Ulak collector | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/collector/GithubDiscoveryCollector.java:48` |
| `ComplianceDiscoveryScheduler` (injects every collector as a `List`) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/scheduler/ComplianceDiscoveryScheduler.java:43` |
| `ComplianceEvidence`; source column `pull_request_id`, model for `device_posture_snapshot_id` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/entity/ComplianceEvidence.java:81`, `:120` |
| `ComplianceControlService.setControlOutcome(User, ...)`: outcomes are set by hand only | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/service/ComplianceControlService.java:118` |
| `ComplianceAssetMissingRule`, model for a pure rule helper | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/helper/ComplianceAssetMissingRule.java:33` |
| `CompliancePolicy` (`kazan.compliance_policies`, the KPOL), unchanged | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/entity/CompliancePolicy.java:64`, `:70` |
| `ObaIncidentReporter.report(UUID, String, IncidentReport)` (P1 INCIDENT, one open ticket per key) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/alertroute/helper/ObaIncidentReporter.java:65` |
| `IncidentReport(key, title, description)` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/ticket/dto/command/IncidentReport.java:12` |
| `VulnerabilityService.createVulnerability(User, ...)`; `Vulnerability.createdBy` nullable | existing | `backend/src/main/java/com/korur/oba/apps/kazan/vulnerability/service/VulnerabilityService.java:33`; `backend/src/main/java/com/korur/oba/apps/kazan/vulnerability/entity/Vulnerability.java:117` |
| Enum values alone in their file; evidence check constraint | existing | `backend/src/main/resources/db/migration/V1_2_195__Kazan_Add_Drill_Enum_Values.sql:21`; `backend/src/main/resources/db/migration/V1_2_196__Kazan_Create_Runbooks_And_Ticket_Drills.sql:181` |
| `UlakDeviceDiscoveryCollector` | new | `GithubDiscoveryCollector.java` |
| `DeviceComplianceRule` (helper) | new | `ComplianceAssetMissingRule.java` |
| `ComplianceDevicePostureService` and impl | new | `ComplianceControlService.java` |
| `V1_2_213__Kazan_Add_Ulak_Enum_Values.sql`, `V1_2_214__Kazan_Add_Device_Posture_Evidence.sql` | new | V1_2_195, V1_2_196 |

## 4. Technical design

Domain, data model and migrations of Ulak itself: see SPEC.md D1. This file adds one decision.

### D10. Kazan integration

**Decision.** Kazan treats each Mac as a discovered asset and checks it with a rule, not by hand:

- Asset source: new `ComplianceAssetSource.ULAK` (enum at `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceAssetSource.java:15`) and `ComplianceAssetResourceType.ULAK_DEVICE(ComplianceAssetSource.ULAK, null, ComplianceAssetCategory.HARDWARE)` (constructor at `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceAssetResourceType.java:57`, category at `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceAssetCategory.java:37`). The external id is the serial number; the asset name is the device name.
- Collector: `UlakDeviceDiscoveryCollector implements ComplianceDiscoveryCollector` (`backend/src/main/java/com/korur/oba/apps/kazan/compliance/collector/ComplianceDiscoveryCollector.java:28`, model `backend/src/main/java/com/korur/oba/apps/kazan/compliance/collector/GithubDiscoveryCollector.java:48`), a `@Component` that `ComplianceDiscoveryScheduler` (`backend/src/main/java/com/korur/oba/apps/kazan/compliance/scheduler/ComplianceDiscoveryScheduler.java:43`) picks up through its collector list. It reads only through `DeviceQueryService` (SPEC.md 4.5), never a shrine repository; `isAvailable` is true when the organization has at least one non-deleted device.
- Device rule: new `DeviceComplianceRule` in `apps/kazan/compliance/helper`, a pure helper like `ComplianceAssetMissingRule`, evaluated per Mac after each successful ULAK sync by the new `ComplianceDevicePostureService`, which `ComplianceDiscoverySyncService.sync` calls when a ULAK sync succeeds. It is a new rule model, stated plainly: today control outcomes are set only by hand (`backend/src/main/java/com/korur/oba/apps/kazan/compliance/service/ComplianceControlService.java:118`), and this rule writes evidence, never an outcome. Rules and their keys:

| Rule key | Passes when |
|---|---|
| `FILEVAULT` | FileVault is on; always checked, even when the baseline's `filevault_required` is false |
| `FIREWALL` | The application firewall is on; always checked, even when `firewall_enabled` is false |
| `OS_UPDATE` | The Mac runs the latest Apple security release of its major version, or that release is younger than the baseline's `update_deadline_days` (release from `AppleSecurityReleaseClient`, SPEC.md D6) |
| `OS_MINIMUM` | `os_version` is not below the baseline's `minimum_macos_version` |
| `SIP` | System Integrity Protection is on |
| `GATEKEEPER` | Gatekeeper is on |
| `CHECK_IN` | `last_check_in_at` is within the last 7 days |

- Baseline link: the KPOL and the baseline are linked through controls. The KPOL states the rule, the baseline enforces it on the Macs (SPEC.md D1), and `DeviceComplianceRule` checks each Mac and attaches the result as evidence to every control of `ComplianceControlCategory.DEVICES` (`backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceControlCategory.java:40`). The update window and minimum version are read from the effective baseline through `DeviceQueryService`, never fixed values. A baseline boolean set to false stops enforcement on the Mac, never the FileVault or firewall check. Nothing is added to `CompliancePolicy` (`backend/src/main/java/com/korur/oba/apps/kazan/compliance/entity/CompliancePolicy.java:70`).
- Evidence: new `ComplianceEvidenceType.DEVICE_POSTURE` (enum at `backend/src/main/java/com/korur/oba/apps/kazan/compliance/enums/ComplianceEvidenceType.java:18`) with its own source column `device_posture_snapshot_id` (model `pull_request_id` at `backend/src/main/java/com/korur/oba/apps/kazan/compliance/entity/ComplianceEvidence.java:120`). Each snapshot records the observed values, the outcome per rule and the six baseline values the Mac was checked against, so a reviewer sees a weakened baseline in the evidence itself.
- Findings: each failed rule opens a P1 ticket through `ObaIncidentReporter.report` (`backend/src/main/java/com/korur/oba/apps/kazan/alertroute/helper/ObaIncidentReporter.java:65`) with system `ulak` and `IncidentReport` key `ulak-device:{serial}:{rule}` (for example `ulak-device:C02XK1ABJG5H:FILEVAULT`), so a Mac failing daily keeps one open ticket per rule. A report failure (`NOT_BOARD_FOUND`) is logged at ERROR and never rolls back the snapshot. When `AppleSecurityReleaseClient` fails, `OS_UPDATE` is recorded as unknown, logged and reports nothing.

```text
kazan.compliance_device_posture_snapshots: organization_id NOT NULL, device_id UUID NOT NULL (plain id, no
  cross-schema FK), serial_number, checked_at, results jsonb (rule, outcome, observed), baseline jsonb (six values);
  UNIQUE (id, organization_id)
compliance_evidence.device_posture_snapshot_id UUID NULL,
  FK (device_posture_snapshot_id, organization_id) REFERENCES kazan.compliance_device_posture_snapshots (id, organization_id)
check: OR (type = 'DEVICE_POSTURE' AND device_posture_snapshot_id IS NOT NULL AND the other source columns NULL),
  and every existing branch adds device_posture_snapshot_id IS NULL
```

**Migrations.** `V1_2_213__Kazan_Add_Ulak_Enum_Values.sql`: `ALTER TYPE ... ADD VALUE IF NOT EXISTS` for `kazan_compliance_asset_source_enum` 'ULAK', `kazan_compliance_asset_resource_type_enum` 'ULAK_DEVICE' and `kazan_compliance_evidence_type_enum` 'DEVICE_POSTURE', alone in their file because a new value cannot be used in the transaction that adds it (`backend/src/main/resources/db/migration/V1_2_195__Kazan_Add_Drill_Enum_Values.sql:21`). `V1_2_214__Kazan_Add_Device_Posture_Evidence.sql`: the snapshot table, the column and the rebuilt `compliance_evidence_type_ck` (as in `backend/src/main/resources/db/migration/V1_2_196__Kazan_Create_Runbooks_And_Ticket_Drills.sql:181`). Both run after SPEC.md D1's V1_2_206 to V1_2_212; the build takes the next free numbers in the same order.

**Reason.** Discovery already has a collector per source and a scheduler, so a Mac becomes an asset with no new sync path. Reading through `DeviceQueryService` keeps the shrine device domain the only writer of device data (skill `backend-service-cqrs`). Tickets go through `ObaIncidentReporter` because `VulnerabilityService.createVulnerability` requires a `User` (`backend/src/main/java/com/korur/oba/apps/kazan/vulnerability/service/VulnerabilityService.java:33`) and nothing creates KVEs automatically. Checking FileVault and firewall whatever the baseline says, and recording the baseline in each snapshot, stops a compromised OWNER from making the evidence certify a weakened fleet (SPEC.md D12).

**Alternative.** Findings as KVEs through a new system-actor path in `VulnerabilityService`, possible because `Vulnerability.createdBy` is nullable (`backend/src/main/java/com/korur/oba/apps/kazan/vulnerability/entity/Vulnerability.java:117`). It would keep device findings in the KVE register with its review flow, but needs a new service method and a dedupe rule the register does not have. A second alternative, a device type on `CompliancePolicy` holding the baseline, would put one setting in two places and was rejected by the ticket (SPEC.md D1).

## 5. Access control

See SPEC.md D9; Kazan's existing compliance roles cover the new assets, evidence and tickets.

## 6. Integration points

D10 above holds the integration. Dependencies on SPEC.md: `DeviceQueryService` exposes, per organization, each device's serial, name, OS version, last check-in and the FileVault, firewall, SIP and Gatekeeper state from inventory, plus the effective baseline (row or defaults, SPEC.md D1); `AppleSecurityReleaseClient` (SPEC.md D6) returns the latest security release and its date per major macOS version. The alert map needs a `ulak` system entry or a default board, else reports are refused and logged.

## 7. Implementation units

One backend unit (migrations V1_2_213 and V1_2_214, enums, collector, rule, posture service, evidence mapping) plus its tests, after SPEC.md D1's units; see SPEC.md section 7.

## 8. Testing

Unit tests per rule key (FileVault off fails with `filevault_required` false and the snapshot records false; `OS_UPDATE` inside and past the deadline; client failure gives unknown and no report) and an IT that one failing Mac opens one ticket per rule across two runs; see SPEC.md D11.

## 9. Non-functional requirements

See SPEC.md D12; one sync of 100 Macs reads one page of devices and writes at most one snapshot per Mac.

## 10. Open questions and risks

- The snapshot table is the source row of `DEVICE_POSTURE` evidence (option taken). Alternative: point the column at `shrine.device_inventory`, which saves a table but loses the baseline values a check used once the baseline changes.
- All three enum values sit in V1_2_213, and V1_2_214 only uses them: adding `DEVICE_POSTURE` in V1_2_214 would fail, because its check constraint would use the value in the transaction that adds it.
- See SPEC.md section 10 for the rest.

## Revisions

- 2026-12-13: first version, split from SPEC.md to keep each pull request within the size limit.
