# Spec: Ulak device management (Apple MDM for Macs)

## 1. Summary

Feature `ulak-device-management`. Roles: organization OWNER (destructive actions, key and PIN reveals, the device baseline), organization ADMIN (reads, owner assignment, inventory refresh), the managed Mac itself (enrollment, check-in, commands) and Kazan, which reads device posture as compliance evidence.

Ulak gets its own Apple MDM for the organization's Macs: Automated Device Enrollment through Apple Business Manager (ABM), a hardware-bound device identity, a signed command channel, FileVault key escrow, lock and erase, one device baseline per organization and Platform SSO with Entra ID. Device data lives in the backend (`backend/`), the admin screens in `frontend/apps/ulak`, the credentials in the chart `charts/oba`, and the compliance link in Kazan (SPEC-KAZAN.md).

Success: every OBA-95 sub-ticket cites one decision id (D1 to D13) and builds from it without a new question; an enrolled Mac checks in, receives the baseline, escrows its FileVault key and can be locked or erased by an OWNER; Kazan shows its posture as evidence.

In scope: data model, protocol scope, device authentication, device identity, profile signing, Apple credentials, FileVault custody, Platform SSO, access control, tests, threat model. Out of scope: Intel Macs (SCEP, D13), iOS and iPadOS, device groups, more than one organization per Apple configuration, a command cancel, a user channel.

Decision ids. Each ticket section is a level-3 heading with a stable id inside the template section it belongs to, so a sub-ticket cites `SPEC.md D3` and the id survives a renumbering of template sections.

| Ticket section | Id | Place |
|---|---|---|
| Data model | D1 | 4.2 (tables) and 4.3 (migrations) |
| Protocol scope, device authentication | D2, D3 | 4.4 |
| Device identity, FileVault key custody | D4, D7 | 4.5 |
| Access control | D9 | 5 |
| Profile signing, Apple credentials, Platform SSO | D5, D6, D8 | 6 |
| Kazan integration | D10 | SPEC-KAZAN.md D10 |
| Test strategy, threat model, open questions | D11, D12, D13 | 8, 9, 10 |

## 2. User stories and acceptance criteria

```text
US-1 As an ADMIN, I want a list of the organization's Macs, so that I see which devices are managed and healthy.
```
- [ ] `GET /devices` lists devices of the organization in `X-Organization-ID` only, with QueryRequest filters (status, owner, serial, last check-in) and server paging.
- [ ] Each row shows serial number, name, model, macOS version, owner (or the suggested owner), status (PENDING, ENROLLED, UNENROLLED, or unenrolling) and last check-in.
- [ ] A MEMBER or GUEST gets 403; a soft-deleted device is not listed.

```text
US-2 As an ADMIN, I want a device page, so that I see one Mac's inventory, commands and owner and can act on it.
```
- [ ] `GET /devices/{deviceId}` returns the device, its ACTIVE enrollment state and certificate expiry, its inventory allowlist fields and a below-minimum macOS flag (D1 baseline).
- [ ] `GET /devices/{deviceId}/commands` returns request type, status, timestamps, requester and `ErrorChain` codes, never a plist; `GET /devices/{deviceId}/installed-apps` returns the last InstalledApplicationList.
- [ ] `PUT /devices/{deviceId}/owner` accepts only a user with an ACTIVE membership of the device's organization, else 404 `DEV_NOT_001`; the device-reported owner is offered as a suggestion, never set automatically.
- [ ] `POST /devices/{deviceId}/commands/refresh` queues DeviceInformation, SecurityInfo and InstalledApplicationList.
- [ ] A device id of another organization answers 404 `DEV_NOT_001` on every endpoint.

```text
US-3 As an OWNER, I want to lock or erase a lost Mac, so that its data cannot be read.
```
- [ ] `POST /devices/{deviceId}/lock` and `POST /devices/{deviceId}/erase` require the serial number typed back in the body; a mismatch answers 400 and queues nothing.
- [ ] Lock generates a six-digit PIN server-side; the command is queued for the ACTIVE enrollment and pushed after commit; no ACTIVE enrollment answers 409 `DEV_STA_001`.
- [ ] A fourth lock or erase within one hour in one organization answers 429; the unenroll budget is separate.
- [ ] A lock or erase not acknowledged within 7 days raises one incident ticket and stays queued until the Mac runs it.
- [ ] Each queued lock, erase and unenroll (`DELETE /devices/{deviceId}`) writes one audit row (serial and command uuid, never the PIN) and emails every OWNER; a refused request (400, 409, 429) writes neither.
- [ ] An ADMIN gets 403.

```text
US-4 As an OWNER, I want to reveal a Mac's FileVault recovery key or lock PIN, so that its user can unlock it.
```
- [ ] `POST /devices/{deviceId}/filevault-key/reveal` and `POST /devices/{deviceId}/lock-pin/reveal` require a reason and answer with `Cache-Control: no-store`.
- [ ] Each reveal writes one audit row (reason and serial, never the secret) and emails every OWNER; a FileVault reveal queues RotateFileVaultKey and supersedes the old key row.
- [ ] A sixth reveal (FileVault key and lock PIN together) within one hour in one organization answers 429 and returns no secret.
- [ ] An ADMIN gets 403; a device without an escrowed key answers 404.

```text
US-5 As an OWNER, I want to set the organization's device baseline on the Policy tab, so that every Mac enforces it.
```
- [ ] `GET /device-baseline` (ADMIN, so OWNER and ADMIN read) returns the six fields: FileVault required, firewall enabled, screen lock seconds, minimum password length, update deadline days, minimum macOS version; with no row it returns the defaults and writes nothing.
- [ ] `PUT /device-baseline` (OWNER) replaces all six fields; a missing field answers 422 (booleans, numbers) or 400 (version); a value outside the bounds answers 400; an ADMIN gets 403.
- [ ] A PUT that changes a payload regenerates the baseline profiles and the update declaration, bumps the changed declaration's `server_token`, queues the commands on every ACTIVE enrollment and creates one push per ACTIVE enrollment; INACTIVE and PENDING enrollments get nothing.
- [ ] A PUT with no changed payload queues nothing; every changing PUT writes an audit row and emails every OWNER; another organization's baseline never changes.

```text
US-6 As a new employee, I want my Mac to enroll during Setup Assistant, so that it is managed from the first boot.
```
- [ ] A Mac on the organization's ABM list gets the enrollment profile, obtains a Secure Enclave certificate through ACME `device-attest-01` and appears as ENROLLED after its first TokenUpdate.
- [ ] Setup Assistant waits for Company Portal and Platform SSO (DeviceConfigured), then the Mac receives the baseline profiles and declaration.
- [ ] A serial not on the ABM list, a failed attestation or an unsigned check-in is refused with 401 and changes nothing.
- [ ] A Mac wiped and re-enrolled gets a new enrollment; the old one becomes INACTIVE (REPLACED) and its history stays.

## 3. Code references

Every item checked in the checkout. Kazan items live in SPEC-KAZAN.md section 3.

| Item | Kind | Where |
|---|---|---|
| `LegalEntity` (`@Table(schema = "shrine")`, `organization_id updatable = false`) | existing | `backend/src/main/java/com/korur/oba/shrine/legalentity/entity/LegalEntity.java:41`, `:55` |
| `LegalEntityRepository.findByIdAndOrganizationId` | existing | `backend/src/main/java/com/korur/oba/shrine/legalentity/repository/LegalEntityRepository.java:41` |
| `LegalEntityController` (`/legal-entities`, `@RequiredUserAccess`, `HEADER_ORGANIZATION_ID`) | existing | `backend/src/main/java/com/korur/oba/shrine/legalentity/controller/LegalEntityController.java:60`, `:77`, `:88` |
| `LegalEntityValidator`; `LGE_NOT_001`; `ExceptionCategory.STA` (409) | existing | `backend/src/main/java/com/korur/oba/shrine/legalentity/validator/LegalEntityValidator.java:41`; `backend/src/main/java/com/korur/oba/shrine/legalentity/exception/ExceptionDomainLegalEntityError.java:25`; `backend/src/main/java/com/korur/oba/dojo/exception/enums/ExceptionCategory.java:44` |
| `LegalEntityService`, `LegalEntityQueryService` | existing | `backend/src/main/java/com/korur/oba/shrine/legalentity/service/` |
| `BaseEntity`, `SoftDeleteBaseEntity` | existing | `backend/src/main/java/com/korur/oba/dojo/entity/BaseEntity.java:34`; `backend/src/main/java/com/korur/oba/dojo/entity/SoftDeleteBaseEntity.java:38` |
| `AzureConnection` (shrine table, PG enum column) | existing | `backend/src/main/java/com/korur/oba/connect/azure/entity/AzureConnection.java:43`, `:96` |
| `User` (`shrine.users`) | existing | `backend/src/main/java/com/korur/oba/shrine/identity/entity/User.java:43` |
| Hand-written mapper `AlertmanagerIncidentMapper`; `LegalEntityMapper` is MapStruct and not the model | existing | `backend/src/main/java/com/korur/oba/apps/kazan/alertroute/mapper/AlertmanagerIncidentMapper.java:30`; `backend/src/main/java/com/korur/oba/shrine/legalentity/mapper/LegalEntityMapper.java:26` |
| List filter `@ModelAttribute ComplianceAssetQueryRequest` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/controller/ComplianceAssetController.java:128` |
| `GithubConfig`, `GithubProperties.isConfigured()`, organization binding | existing | `backend/src/main/java/com/korur/oba/connect/github/config/GithubConfig.java:55`, `:67`; `backend/src/main/java/com/korur/oba/connect/github/properties/GithubProperties.java:47`, `:61` |
| `GithubClient`, `GithubErrorTranslator`, `GithubAppTokenProvider.privateKey()` | existing | `backend/src/main/java/com/korur/oba/connect/github/client/GithubClient.java:96`; `backend/src/main/java/com/korur/oba/connect/github/helper/GithubErrorTranslator.java:30`; `backend/src/main/java/com/korur/oba/connect/github/client/GithubAppTokenProvider.java:191` |
| `oba.integrations.github.private-key=${KAZAN_GITHUB_PRIVATE_KEY:}` | existing | `backend/src/main/resources/application.properties:116` |
| `SecurityConstant` `PUBLIC_PATHS`, `ORGANIZATION_EXEMPT_PATHS`, `GITHUB_WEBHOOK_PATH_PATTERN`, `AUTHORITY_INTEGRATION_GITHUB`, `GITHUB_WEBHOOK_MAX_BODY_BYTES`, `INTEGRATION_CHAIN_PATHS` | existing | `backend/src/main/java/com/korur/oba/dojo/security/constant/SecurityConstant.java:34`, `:49`, `:77`, `:79`, `:83`, `:88` |
| `GithubWebhookSecurityConfig` (`@Order(1)`, `securityMatcher`, filter before `AuthorizationFilter`, `hasAuthority`) | existing | `backend/src/main/java/com/korur/oba/dojo/security/config/GithubWebhookSecurityConfig.java:39`, `:53`, `:59`, `:66`, `:71` |
| `GithubWebhookSignatureFilter` (bounded read, `CachedBodyRequest`), `GithubWebhookPrincipal` | existing | `backend/src/main/java/com/korur/oba/dojo/security/filter/GithubWebhookSignatureFilter.java:48`, `:88`, `:114`; `backend/src/main/java/com/korur/oba/dojo/security/filter/CachedBodyRequest.java:25`; `backend/src/main/java/com/korur/oba/connect/github/dto/GithubWebhookPrincipal.java:19` |
| `GithubWebhookController`, `GithubWebhookSignatureValidator` | existing | `backend/src/main/java/com/korur/oba/connect/github/controller/GithubWebhookController.java:47`; `backend/src/main/java/com/korur/oba/connect/github/validator/GithubWebhookSignatureValidator.java:33` |
| `RequiredUserAccessInterceptor` (anonymous: `PUBLIC_PATHS`; chain principal: `INTEGRATION_CHAIN_PATHS`) | existing | `backend/src/main/java/com/korur/oba/dojo/security/interceptor/RequiredUserAccessInterceptor.java:84`, `:129` |
| `RequiredUserAccessCoverageUnitTest.isIntegration`, `RequiredUserAccessMatrixIT` | existing | `backend/src/test/java/com/korur/oba/dojo/security/interceptor/RequiredUserAccessCoverageUnitTest.java:48`, `:232`; `backend/src/test/java/com/korur/oba/dojo/security/interceptor/RequiredUserAccessMatrixIT.java:64` |
| `GithubWebhookSignatureFilterUnitTest`, `AbstractTenantIT.newTenant()` | existing | `backend/src/test/java/com/korur/oba/dojo/security/filter/GithubWebhookSignatureFilterUnitTest.java`; `backend/src/test/java/com/korur/oba/support/AbstractTenantIT.java:40`, `:63` |
| `ApiTokenBodyLimit` (413 with a field limit) | existing | `backend/src/main/java/com/korur/oba/dojo/security/token/dto/ApiTokenBodyLimit.java:19` |
| `AESEncryptionService.encrypt`, `decrypt`; caller `AgentRoutineServiceImpl` | existing | `backend/src/main/java/com/korur/oba/dojo/security/service/AESEncryptionService.java:52`, `:88`; `backend/src/main/java/com/korur/oba/shrine/agent/routine/service/impl/AgentRoutineServiceImpl.java:112` |
| `AuditService.log` (`REQUIRES_NEW`: a second pooled connection, never used by this spec), `AuditLogMapper.toRequest`; pool of 10 | existing | `backend/src/main/java/com/korur/oba/dojo/audit/service/AuditService.java:17`; `backend/src/main/java/com/korur/oba/dojo/audit/service/impl/AuditServiceImpl.java:36`; `backend/src/main/java/com/korur/oba/dojo/audit/mapper/AuditLogMapper.java:26`; `backend/src/main/resources/application.properties:25` |
| `AuditService.logInCurrentTransaction(AuditLogRequest)`, `@Transactional(propagation = Propagation.MANDATORY)` in `AuditServiceImpl` | new | `AuditServiceImpl.log` (`backend/src/main/java/com/korur/oba/dojo/audit/service/impl/AuditServiceImpl.java:37`); `KeySequenceServiceImpl.nextNumber` (`backend/src/main/java/com/korur/oba/shrine/keysequence/service/impl/KeySequenceServiceImpl.java:87`) |
| `EmailNotificationService.sendEmail`, `EmailTemplateType`, `NotificationOutboxEventHandler`, `InvitationServiceImpl.sendInvitationEmail` | existing | `backend/src/main/java/com/korur/oba/connect/notification/service/EmailNotificationService.java:8`; `backend/src/main/java/com/korur/oba/connect/notification/enums/EmailTemplateType.java:10`; `backend/src/main/java/com/korur/oba/connect/notification/handler/NotificationOutboxEventHandler.java:32`, `:46` (`EmailRequest` payload); `sendEmail` is `@Async` at `backend/src/main/java/com/korur/oba/connect/notification/service/impl/EmailNotificationServiceImpl.java:55`; `backend/src/main/java/com/korur/oba/shrine/invitation/service/impl/InvitationServiceImpl.java:251` |
| `OutboxEventService.create`, `OutboxEventHandler`, `OutboxEventType`, `ConnectOutboxSystem`, `ConnectOutboxPolicy` | existing | `backend/src/main/java/com/korur/oba/connect/outbox/service/OutboxEventService.java:18`; `backend/src/main/java/com/korur/oba/connect/outbox/handler/OutboxEventHandler.java:10`; `backend/src/main/java/com/korur/oba/connect/outbox/enums/OutboxEventType.java:8`; `backend/src/main/java/com/korur/oba/connect/outbox/enums/ConnectOutboxSystem.java:9`; `backend/src/main/java/com/korur/oba/connect/outbox/enums/ConnectOutboxPolicy.java:18` |
| `AzureConnectionCheckScheduler` (`@Scheduled(cron = "${scheduling...}")`) | existing | `backend/src/main/java/com/korur/oba/connect/azure/scheduler/AzureConnectionCheckScheduler.java:45` |
| Advisory lock `DailyUpdateRepository.lockAgentCard` (also Release and Version repositories); key constant `AGENT_CARD_LOCK_KEY` used with `String.format` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/dailyupdate/repository/DailyUpdateRepository.java:81`; `backend/src/main/java/com/korur/oba/apps/kaya/release/repository/ReleaseRepository.java:65`; `backend/src/main/java/com/korur/oba/apps/kaya/version/repository/VersionRepository.java:78`; `backend/src/main/java/com/korur/oba/apps/kazan/dailyupdate/constant/DailyUpdateConstant.java:302`; `backend/src/main/java/com/korur/oba/apps/kazan/dailyupdate/service/impl/DailyUpdateServiceImpl.java:197` |
| Row locks `RunbookRepository.findByIdAndOrganizationIdForUpdate` (`@Lock(PESSIMISTIC_WRITE)`), `OrganizationRepository.lockById` (rejected for D1) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/runbook/repository/RunbookRepository.java:75`; `backend/src/main/java/com/korur/oba/shrine/organization/repository/OrganizationRepository.java:46` |
| Parallel-request IT `twoOwnersDemotingEachOtherAtOnce_leaveOneOwner` | existing | `backend/src/test/java/com/korur/oba/shrine/organization/controller/integration/OrganizationMemberRoleIT.java:161` |
| One row per organization `organization_settings_organization_id_uk`; `ComplianceScoreRepository.findByOrganizationId` returning `Optional` | existing | `backend/src/main/resources/db/migration/V1_0_3__Create_Betik_Accounting_Domain.sql:98`; `backend/src/main/java/com/korur/oba/apps/kazan/compliance/repository/ComplianceScoreRepository.java:59` |
| `CompliancePolicy` (`kazan.compliance_policies`, the KPOL), never changed by the baseline | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/entity/CompliancePolicy.java:64`, `:70` |
| Request bounds: primitive `int` with `@Min`/`@Max`; `@NotBlank` beside `@Pattern`; a null primitive answers 422 in `requiredPrimitiveMissing` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/compliance/dto/request/ComplianceRiskUpdateRequest.java:109`, `:110`, `:111`; `backend/src/main/java/com/korur/oba/connect/push/dto/request/PushDeviceRegisterRequest.java:29`, `:31`; `backend/src/main/java/com/korur/oba/dojo/exception/handler/mvc_layer/GlobalExceptionHandler.java:311` |
| `OrganizationMemberRole` OWNER(4), ADMIN(3) | existing | `backend/src/main/java/com/korur/oba/shrine/organization/enums/OrganizationMemberRole.java:15`, `:18` |
| `ObaIncidentReporter.report` (plain `@Transactional`; throws `InternalServerErrorException`, `NOT_BOARD_FOUND`), `IncidentReport` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/alertroute/helper/ObaIncidentReporter.java:64`, `:65`, `:84`, `:109`; `backend/src/main/java/com/korur/oba/apps/kazan/ticket/dto/command/IncidentReport.java:12` |
| After-commit event: `publishEvent(new IncidentOpenedEvent(...))`; listener `@Async` plus `@TransactionalEventListener(AFTER_COMMIT)` catching `RuntimeException`; `RoutineConstant.EXECUTOR_BEAN_NAME` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/ticket/service/impl/TicketServiceImpl.java:1024`; `backend/src/main/java/com/korur/oba/apps/kazan/ticket/listener/IncidentPushListener.java:63`, `:64`, `:98`; `backend/src/main/java/com/korur/oba/apps/kaya/agentwork/listener/AgentRunFireListener.java:56`; `backend/src/main/java/com/korur/oba/connect/routine/core/constant/RoutineConstant.java:18`; `backend/src/main/java/com/korur/oba/apps/kazan/ticket/event/IncidentOpenedEvent.java` |
| Composite foreign key `(board_id, organization_id) REFERENCES kaizen.boards (id, organization_id)` | existing | `backend/src/main/resources/db/migration/V1_2_97__Kaizen_Scope_Alert_Routes_To_Organizations.sql:56` |
| Migrations: newest `V1_2_205__Kazan_Link_Tickets_To_Vulnerabilities.sql`; models `V1_2_129__Shrine_Create_Legal_Entities.sql`, `V1_2_161__Shrine_Create_Azure_Connections.sql` | existing | `backend/src/main/resources/db/migration/` |
| Ulak as a web app over shrine endpoints | existing | `backend/src/main/java/com/korur/oba/shrine/organization/controller/OrganizationController.java:121` |
| Chart `envFrom` secretRef, api key table | existing | `charts/oba/values.yaml:39`; `charts/oba/templates/deployment.yaml:72`; `charts/oba/README.md:48`, `:62` |
| Ulak sidebar `sections`, Legal entities item; legal entities page; feature folder | existing | `frontend/apps/ulak/components/layout/ulak-shell.tsx:49`, `:56`; `frontend/apps/ulak/app/[locale]/(dashboard)/legal-entities/page.tsx`; `frontend/apps/ulak/features/organizations/`; `frontend/apps/ulak/lib/api-routes.ts` |
| Package `com.korur.oba.shrine.device`: entities `Device`, `DeviceEnrollment`, `DeviceEnrollmentRequest`, `DeviceCommand`, `DeviceProfile`, `DevicePackage`, `DeviceDeclaration`, `DeviceFileVaultKey`, `DeviceSecretReveal`, `DeviceInventory`, `DeviceInstalledApp`, `DeviceBaseline`, their repositories, enums, `DeviceConstant`, `ExceptionDomainDeviceError` (`DEV_NOT_001`, `DEV_STA_001`) | new | `shrine/legalentity` (entity, repository, exception, validator); `AzureConnection` for enum columns |
| `DeviceRepository.findByIdAndOrganizationIdForUpdate`, `DeviceCommandRepository.lockDestructiveActions`, `DeviceSecretRevealRepository.lockReveals`, `DeviceBaselineRepository.lockBaseline`, `findByOrganizationId` | new | `RunbookRepository.findByIdAndOrganizationIdForUpdate`; `DailyUpdateRepository.lockAgentCard`; `ComplianceScoreRepository.findByOrganizationId` (paths above) |
| `DeviceQueryService`, `DeviceService`, `DeviceBaselineService`, `DeviceCommandService`, `DeviceCheckInService` with impls | new | `LegalEntityService`, `LegalEntityQueryService` |
| `DeviceController` (`/devices`), `DeviceBaselineController` (`/device-baseline`), request and response records, hand-written `DeviceMapper` | new | `LegalEntityController`; `AlertmanagerIncidentMapper` |
| `UlakDeviceCommandExpiredEvent` (`shrine/device/event`), `UlakDeviceCommandExpiredListener` (`shrine/device/listener`), `UlakDeviceInventoryScheduler`, `DeviceListenerLogConstant` | new | `IncidentOpenedEvent`, `IncidentPushListener`, `AzureConnectionCheckScheduler` |
| Security configs, filters and principals of D3 in `dojo.security.config` and `dojo.security.filter`; new `SecurityConstant` paths, authorities and limits | new | `GithubWebhookSecurityConfig`, `GithubWebhookSignatureFilter`, `GithubWebhookPrincipal` |
| Package `com.korur.oba.connect.apple`: `AppleConfig`, `AppleProperties`, `ApnsClient`, `AbmClient`, `AppleSecurityReleaseClient`, `AppleErrorTranslator` (`APL_UPS_nnn`), ACME and MDM controllers, outbox handler | new | `connect/github` (config, properties, client, helper, controller) |
| `OutboxEventType.ULAK_DEVICE_PUSH`, `ULAK_DEVICE_OWNER_EMAIL`, `ConnectOutboxSystem.APPLE`; `EmailTemplateType.DEVICE_FILEVAULT_KEY_REVEALED`, `DEVICE_LOCK_PIN_REVEALED`, `DEVICE_BASELINE_CHANGED`, `DEVICE_LOCK_REQUESTED`, `DEVICE_ERASE_REQUESTED`, `DEVICE_UNENROLL_REQUESTED`, `DEVICE_FORCE_DEACTIVATED` | new values | the enums above |
| Migrations `V1_2_206` to `V1_2_212` (4.3) | new | `V1_2_129`, `V1_2_161` |
| `frontend/apps/ulak/features/devices/`, pages `app/[locale]/(dashboard)/devices/` and `devices/[deviceId]` | new | `features/organizations/`, `legal-entities/page.tsx` |
| Test fixtures `backend/src/test/resources/ulak/` | new convention | none; reason in D11 |

## 4. Technical design

### 4.1 Domain

Device data lives in shrine (`com.korur.oba.shrine.device`, layout of `shrine/legalentity`) because Kazan reads it as well as Ulak; Kazan reaches it only through `DeviceQueryService`, never a shrine repository. The Apple clients and the device-facing controllers live in `com.korur.oba.connect.apple` (layout of `connect/github`). Home considered and rejected: `apps/ulak` does not exist, and Ulak today is only a web app over shrine endpoints (`backend/src/main/java/com/korur/oba/shrine/organization/controller/OrganizationController.java:121`). Shared services: `AESEncryptionService`, `AuditService`, `EmailNotificationService`, `OutboxEventService`, `ObaIncidentReporter`.

### 4.2 Data model

The data model is decision D1.

### D1. Data model

**Tables.** Schema `shrine`. Entities extend `BaseEntity` (`devices` extends `SoftDeleteBaseEntity`); every table has `organization_id NOT NULL` (`updatable = false`), a composite unique `(id, organization_id)` and repository methods `...AndOrganizationId` (model `backend/src/main/java/com/korur/oba/shrine/legalentity/entity/LegalEntity.java:55`, `backend/src/main/java/com/korur/oba/shrine/legalentity/repository/LegalEntityRepository.java:41`). Enum columns use `@Enumerated(EnumType.STRING) @JdbcType(PostgreSQLEnumJdbcType.class)` (`backend/src/main/java/com/korur/oba/connect/azure/entity/AzureConnection.java:96`).

```text
devices: serial_number, udid, model, os_version, os_build, name, owner_user_id FK shrine.users NULL, suggested_owner_email NULL,
  status (PENDING, ENROLLED, UNENROLLED), last_check_in_at; UNIQUE (organization_id, serial_number) WHERE deleted = FALSE
device_enrollments: device_id, status (PENDING, AUTHENTICATED, ACTIVE, INACTIVE), identity_certificate_sha256 UNIQUE,
  identity_certificate_not_after, attested_serial_number, attested_udid, push_topic, push_token, push_magic,
  bootstrap_token_encrypted, awaiting_configuration, renews_enrollment_id NULL FK device_enrollments, enrolled_at,
  deactivated_at, deactivation_reason (CHECKED_OUT, REMOVED, ERASED, REPLACED, RENEWED, EXPIRED, FORCED, VOIDED);
  UNIQUE (id, device_id, organization_id); UNIQUE (device_id) WHERE status = 'ACTIVE'
device_enrollment_requests: client_identifier_sha256 UNIQUE, serial_number, renews_enrollment_id NULL FK, expires_at, used_at
device_commands: device_id, enrollment_id NOT NULL, command_uuid UNIQUE, request_type, payload_plist_encrypted, status (QUEUED,
  SENT, ACKNOWLEDGED, ERROR, COMMAND_FORMAT_ERROR, NOT_NOW, CANCELED, EXPIRED), result_plist_encrypted, error_chain,
  lock_pin_encrypted NULL, requested_by_user_id NULL, profile_identifier NULL, deadline_at NULL, overdue_reported_at NULL,
  sent_at, completed_at; FK (enrollment_id, device_id, organization_id) REFERENCES shrine.device_enrollments (id, device_id, organization_id)
device_profiles (identifier, payload_plist, payload_sha256), device_packages, device_declarations (identifier, type, payload jsonb,
  server_token); UNIQUE (organization_id, identifier) on device_profiles and on device_declarations
device_filevault_keys (device_id, recovery_key_cms_encrypted, escrowed_at, superseded_at)
device_secret_reveals (device_id, kind (FILEVAULT_KEY, LOCK_PIN), revealed_by_user_id FK shrine.users, revealed_at)
device_inventory (device_id, kind, data jsonb, collected_at); device_installed_apps (device_id, bundle_id, name, version, collected_at)
device_baselines: filevault_required, firewall_enabled, screen_lock_seconds, minimum_password_length, update_deadline_days,
  minimum_macos_version (all six NOT NULL), updated_by_user_id NULL FK shrine.users; CONSTRAINT device_baselines_organization_id_uk UNIQUE (organization_id)
```

Reason: enrollments are separate from devices because a wiped Mac re-enrolls with a new identity and the history stays. Every command belongs to one enrollment: the three-column foreign key onto `UNIQUE (id, device_id, organization_id)` (model `backend/src/main/resources/db/migration/V1_2_97__Kaizen_Scope_Alert_Routes_To_Organizations.sql:56`) means a command can never point at another organization's enrollment or at an enrollment of another device, and the connect rule of D3, renewal reassignment and deactivation cancellation all work on `enrollment_id`. A new command, from an admin action or a scheduler, is queued for the device's ACTIVE enrollment, read in the inserting transaction after the device-row lock; with no ACTIVE enrollment the admin endpoint answers 409 `DEV_STA_001` (category `STA`, `backend/src/main/java/com/korur/oba/dojo/exception/enums/ExceptionCategory.java:44`) and a scheduler skips the device. `device_enrollment_requests` is the ClientIdentifier store of D4: only the hash is kept, so a database read cannot replay a live value, and a renewal request records the ACTIVE enrollment it renews. Ownership is `devices.owner_user_id`, set only by an ADMIN, who may confirm `suggested_owner_email` (D8); only a user with an ACTIVE membership of the device's organization is accepted. `device_inventory.data` stores an allowlist of named fields per `kind`, never the raw result. The SecurityInfo allowlist keeps `FDE_Enabled` (FileVault), `FirewallSettings.FirewallEnabled`, `SystemIntegrityProtectionEnabled` and the Gatekeeper state, which Kazan's device rule needs; `FDE_PersonalRecoveryKeyCMS`, `BootstrapToken`, `PushMagic`, `Token`, `UnlockToken` and every field not on the list are dropped before the insert; the allowlist lives in a constant class with a reason comment. `device_installed_apps` is replaced per InstalledApplicationList.

**Secret plists.** A RotateFileVaultKey payload carries the current recovery key, a SecurityInfo result carries `FDE_PersonalRecoveryKeyCMS`, a DeviceLock payload carries the unlock PIN. Therefore: (a) secret values move out before storage, the escrowed key to `device_filevault_keys` (D7) and the PIN to `lock_pin_encrypted`; (b) the remaining payload and result plists are stored only AES-wrapped through `AESEncryptionService.encrypt` (`backend/src/main/java/com/korur/oba/dojo/security/service/AESEncryptionService.java:52`), kept for audit and re-parsing; (c) no response returns a plist. The PIN is six digits from `SecureRandom`, never chosen by a user, and read only through the audited OWNER endpoint of D9. Alternative: strip secret keys and store the rest in clear; readable in a database console, but every new command type needs its own strip list and one omission leaks.

**Enrollment state machine.** PENDING (written by the ACME server at issuance, D4), AUTHENTICATED (Authenticate accepted), ACTIVE (first TokenUpdate), INACTIVE. A renewal row (`renews_enrollment_id` set) may also go from PENDING or AUTHENTICATED straight to ACTIVE on the first validly signed check-in or connect of any kind (D3), because macOS may switch to the new certificate without sending Authenticate. Older enrollments become INACTIVE when a newer one becomes ACTIVE, not at AUTHENTICATED (reason REPLACED for re-enrollment, RENEWED for renewal), so the old certificate keeps working until the new one is proven in use. An INACTIVE enrollment never changes state again, and `devices.status` follows the newest ACTIVE enrollment.

Every transition of a device (ACME issuance writing a PENDING row, Authenticate, promotion with REPLACED, renewal promotion, CheckOut, the RemoveProfile and EraseDevice acknowledgements, OWNER force-deactivate, the daily EXPIRED scheduler) runs in one transaction that first locks the `devices` row with new `DeviceRepository.findByIdAndOrganizationIdForUpdate` (model `backend/src/main/java/com/korur/oba/apps/kazan/runbook/repository/RunbookRepository.java:75`) and then re-reads the enrollment rows, so no two transitions of one Mac interleave. Lock order: a path that takes the per-organization destructive-action advisory lock (force-deactivate, unenroll, lock, erase) takes it before the device-row lock. The baseline advisory lock also comes before the device-row lock and is never held with the destructive-action lock: the baseline PUT takes it, and a TokenUpdate whose principal enrollment is PENDING or AUTHENTICATED takes `lockBaseline` before the device-row lock, because it may promote the enrollment and queue its baseline payloads. The reveal advisory lock of D9 likewise comes before the device-row lock (a FileVault reveal queues RotateFileVaultKey) and is never held with the other two. Neither order can deadlock (40P01).

Renewal promotion re-reads the new row under the lock and answers 401 if it is INACTIVE by then, re-checks that the renewed row is ACTIVE, sets it INACTIVE (RENEWED) and the new row ACTIVE; when the promoting message is not a TokenUpdate, push topic, token, magic and bootstrap token are copied from the renewed row. The same transaction moves to the new row every QUEUED, SENT and NOT_NOW command of the renewed row, and every EXPIRED one with `sent_at IS NOT NULL` (a sent unenroll RemoveProfile whose late ack must still count), so an acknowledgement on the promoting connect is not lost and the old certificate can never report on them.

Every deactivation (CHECKED_OUT, REMOVED, ERASED, FORCED) sets every PENDING and AUTHENTICATED row of the device INACTIVE with reason VOIDED (never its own reason, so a force-deactivate during a renewal writes exactly one FORCED row) and voids open `device_enrollment_requests`, so nothing promotes afterwards. It also sets CANCELED every QUEUED, SENT and NOT_NOW command whose `enrollment_id` is the deactivated enrollment's, never by `device_id`, so a replacing enrollment's commands stay. On REPLACED the old enrollment's open DeviceLock and EraseDevice move to the new `enrollment_id` with `deadline_at` and `overdue_reported_at` kept, because a stolen Mac restored and re-enrolled through ADE must still be locked or wiped; its other open commands are CANCELED. These deactivations and the acknowledgement are the only end of an open lock or erase; v1 has no cancel. The partial unique index is the backstop if a path ever skips the lock. INACTIVE causes besides promotion: CheckOut (`CheckOutWhenRemoved` true); the acknowledged unenroll RemoveProfile (D9); the acknowledged EraseDevice; the daily scheduler setting EXPIRED on a renewal row still PENDING or AUTHENTICATED 7 days after issuance or whose renewed enrollment became INACTIVE otherwise; and OWNER force-deactivate (D9) for a Mac that never acknowledges, which sets FORCED, soft-deletes the device and is audited and emailed like a lock (D9). Alternative: promote only on Authenticate; simpler, but a Mac that skips it on reinstall drops out of management.

**Command queue and rate limits.** The push is an outbox event (`OutboxEventType.ULAK_DEVICE_PUSH`, `ConnectOutboxSystem.APPLE`, handler in `connect/apple/handler`) created in the transaction that inserts the command (`backend/src/main/java/com/korur/oba/connect/outbox/service/OutboxEventService.java:18`), so a push leaves only for a committed command and is retried with dead events. `UlakDeviceInventoryScheduler` (model `backend/src/main/java/com/korur/oba/connect/azure/scheduler/AzureConnectionCheckScheduler.java:45`) queues the daily DeviceInformation, SecurityInfo and InstalledApplicationList and re-pushes devices with commands SENT for over one hour. Two destructive budgets of 3 per organization per hour, so a fleet retirement never blocks the lock of a lost Mac: budget one counts DeviceLock and EraseDevice commands created in the last hour; budget two counts unenroll RemoveProfile commands (those with `deadline_at` set) plus `device_enrollments` rows with reason FORCED deactivated in the last hour (VOIDED never counts). Both count in the transaction that writes, so they hold across pods. Because READ COMMITTED lets parallel transactions all count fewer than 3, lock, erase, unenroll and force-deactivate first take `pg_advisory_xact_lock(hashtextextended(:lockKey, 0))` through new `DeviceCommandRepository.lockDestructiveActions(String lockKey)` (query of `backend/src/main/java/com/korur/oba/apps/kazan/dailyupdate/repository/DailyUpdateRepository.java:81`), then the device-row lock, then count, then write. The key is built in Java: `String.format(DeviceConstant.DESTRUCTIVE_ACTION_LOCK_KEY, organizationId)` with `"ulak-destructive:%s"` (model `backend/src/main/java/com/korur/oba/apps/kazan/dailyupdate/constant/DailyUpdateConstant.java:302`, used at `backend/src/main/java/com/korur/oba/apps/kazan/dailyupdate/service/impl/DailyUpdateServiceImpl.java:197`). Above a budget the endpoint answers 429. Chosen over `OrganizationRepository.lockById` (`backend/src/main/java/com/korur/oba/shrine/organization/repository/OrganizationRepository.java:46`), which also serialises owner changes and would couple the device domain to the organization repository. Alternative: a push scheduler polling QUEUED rows; no outbox coupling, but duplicated retry and dead-letter handling and up to one interval of latency.

**Command deadline.** DeviceLock, EraseDevice and the unenroll RemoveProfile get `deadline_at` = insert time plus 7 days; other commands keep it null. For lock and erase the deadline is a report, not a cancellation: when one in QUEUED, SENT or NOT_NOW passes it with `overdue_reported_at` null, `overdue_reported_at` is set and one `UlakDeviceCommandExpiredEvent` is published; the command keeps its status and is offered at Idle until acknowledged or ended by a deactivation. The unenroll RemoveProfile instead becomes EXPIRED and publishes the same event, because its ticket leads an OWNER to force-deactivate. Both are checked at every Idle before the next command is chosen and by the hourly scheduler, each as a conditional update by id, so the event fires once per command and an acknowledgement and an expiry never both win. The event record `UlakDeviceCommandExpiredEvent(organizationId, deviceId, serialNumber, commandUuid, requestType)` (model `IncidentOpenedEvent`) is published inside the transaction (model `backend/src/main/java/com/korur/oba/apps/kazan/ticket/service/impl/TicketServiceImpl.java:1024`). New `UlakDeviceCommandExpiredListener` uses `@Async(RoutineConstant.EXECUTOR_BEAN_NAME)` and `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` (models `backend/src/main/java/com/korur/oba/apps/kazan/ticket/listener/IncidentPushListener.java:63`, `backend/src/main/java/com/korur/oba/apps/kaya/agentwork/listener/AgentRunFireListener.java:56`) and calls `ObaIncidentReporter.report(organizationId, DeviceConstant.INCIDENT_SYSTEM, report)` with key `ulak-command-expired:{commandUuid}`. `report` is never called inside the Idle or scheduler transaction, so a failed report cannot roll back a check-in and a rolled-back transaction raises no ticket. The executor thread matters: `report` is plain `@Transactional` (`backend/src/main/java/com/korur/oba/apps/kazan/alertroute/helper/ObaIncidentReporter.java:64`) and on the committing thread would join the finished transaction and never write its ticket. The listener catches `RuntimeException` (`NOT_BOARD_FOUND` at `:109`, `InternalServerErrorException` at `:84`) and logs it with `loggingService.error(LOG_PREFIX, LogLayer.HANDLER, DeviceListenerLogConstant.COMMAND_EXPIRED_REPORT_FAILED, failure, ...)` (model `backend/src/main/java/com/korur/oba/apps/kazan/ticket/listener/IncidentPushListener.java:98`). The backend has no error tracker today, so the ERROR log is the rule 10 route until one exists. A status arriving for an EXPIRED RemoveProfile already SENT to that enrollment is still recorded. Alternative: cancel lock and erase at the deadline; a Mac that returns later is never locked.

**Device baseline.** The Policy tab edits exactly one `device_baselines` row per organization: new entity `DeviceBaseline` (extends `BaseEntity`), `UNIQUE (organization_id)` (model `backend/src/main/resources/db/migration/V1_0_3__Create_Betik_Accounting_Domain.sql:98`), repository `Optional<DeviceBaseline> findByOrganizationId(UUID organizationId)` (model `backend/src/main/java/com/korur/oba/apps/kazan/compliance/repository/ComplianceScoreRepository.java:59`). It is separate from Kazan's `CompliancePolicy` (`backend/src/main/java/com/korur/oba/apps/kazan/compliance/entity/CompliancePolicy.java:70`): the baseline is never stored on a KPOL, no type enum is added to it, and v1 has no device groups, so one baseline covers every Mac; SPEC-KAZAN.md D10 links the two through controls. The effective baseline is the row, or the defaults when there is none, and every baseline payload is built from it, at enrollment and at a PUT alike. Defaults: FileVault required true, firewall enabled true, screen lock 300 seconds, password length 12, update deadline 14 days, minimum macOS `14.0`; `GET /device-baseline` returns them without writing. `PUT /device-baseline` is a full replacement: booleans and numbers are primitives, so a missing or null value answers 422 (`backend/src/main/java/com/korur/oba/dojo/exception/handler/mvc_layer/GlobalExceptionHandler.java:311`), the version carries `@NotBlank` beside `@Pattern` (`backend/src/main/java/com/korur/oba/connect/push/dto/request/PushDeviceRegisterRequest.java:29`, `:31`), and bounds answer 400 through `@Min` and `@Max` with constant messages (`backend/src/main/java/com/korur/oba/apps/kazan/compliance/dto/request/ComplianceRiskUpdateRequest.java:109`): screen lock 60 to 3600, password 8 to 64, deadline 1 to 30, version `^[0-9]{1,2}(\.[0-9]{1,2}){1,2}$`. The client form schema holds the same bounds. The minimum macOS version is never pushed: it feeds the Kazan rule and a below-minimum flag on the device page, and v1 does not block enrollment on it.

A PUT runs in one transaction. It first takes `pg_advisory_xact_lock` through new `DeviceBaselineRepository.lockBaseline(String lockKey)` with `String.format(DeviceConstant.BASELINE_LOCK_KEY, organizationId)`, `"ulak-baseline:%s"` (same query and key pattern as the destructive lock), which works before any row exists, so a PUT and a promotion serialise and a Mac promoted during a PUT gets the new baseline. It inserts the row when absent (the unique constraint is the backstop) or updates it and `updated_by_user_id`, then regenerates from the effective baseline the FileVault (D7), firewall and passcode profiles in `device_profiles` under fixed identifiers in `DeviceConstant`, and the software update enforcement declaration in `device_declarations` (`TargetLocalDateTime` from the deadline, D2). Rows are read and written by `findByOrganizationIdAndIdentifier`, also by every DDM endpoint, which takes the organization from `UlakDevicePrincipal`. A profile is changed when its new `payload_sha256` differs from the stored row, a declaration when its payload differs, and an absent row counts as changed; the request is never compared with the defaults. Each changed declaration gets a new `server_token`. For every ACTIVE enrollment, read under the device-row lock in device id order, the PUT queues InstallProfile for each changed profile (recording `profile_identifier`) and, when a declaration changed, one DeclarativeManagement command with the new sync tokens, and creates one `ULAK_DEVICE_PUSH` outbox event per enrollment. Queuing a baseline command cancels the same enrollment's command of the same request type and baseline `profile_identifier` in QUEUED or NOT_NOW, never SENT and never a non-baseline identifier (for DeclarativeManagement, the previous open one), so repeated PUTs never build a backlog ahead of a lock or erase. INACTIVE and PENDING enrollments get nothing. A PUT whose payloads all equal the stored rows (no change, or only the minimum macOS version) queues nothing and sends no push. A boolean set to false queues InstallProfile of the profile without its enforcing payload, which ends Ulak's enforcement; no payload that turns FileVault or the firewall off is ever sent, and the escrow payload of D7 sits in its own profile that is never stripped. Every changing PUT writes an audit row (`AuditLogMapper.toRequest`, `AuditService.logInCurrentTransaction`, action `DeviceConstant.AUDIT_ACTION_BASELINE_CHANGED`, old and new values) and the outbox email to every OWNER with `EmailTemplateType.DEVICE_BASELINE_CHANGED`, both in the PUT's transaction under the audit and email rule of D7. Alternative: a policies table with many rows assigned to device groups; more flexible, but it needs group assignment and conflict rules v1 does not have.

Alternative to the whole model: one wide `devices` table with JSON inventory only; simpler, but the Kazan rules and filters of D10 would query JSON and command history would be lost on re-enrollment.

### 4.3 Migrations

One migration per aggregate, in this order (models V1_2_129 and V1_2_161, both `Shrine_Create_*`). V1_2_205 is the newest today; the sub-ticket takes the next free numbers in the same order.

1. `V1_2_206__Shrine_Create_Devices.sql`: `devices` and its enums, partial unique serial index.
2. `V1_2_207__Shrine_Create_Device_Enrollments.sql`: `device_enrollments` and `device_enrollment_requests`, `UNIQUE (id, device_id, organization_id)`, partial unique ACTIVE index.
3. `V1_2_208__Shrine_Create_Device_Commands.sql`: `device_commands` with the three-column foreign key (after enrollments).
4. `V1_2_209__Shrine_Create_Device_Profiles.sql`: `device_profiles`, `device_packages`, `device_declarations` with `UNIQUE (organization_id, identifier)`.
5. `V1_2_210__Shrine_Create_Device_FileVault_Keys.sql`: `device_filevault_keys`, `device_secret_reveals`.
6. `V1_2_211__Shrine_Create_Device_Inventory.sql`: `device_inventory`, `device_installed_apps`.
7. `V1_2_212__Shrine_Create_Device_Baselines.sql`: `device_baselines` (after profiles and declarations, which it feeds).

Kazan migrations V1_2_213 and V1_2_214 are specified in SPEC-KAZAN.md D10.

### 4.4 API contract

Admin endpoints and roles are listed in D9; each answers `CustomResponse` through `ResponseUtil`, errors `DEV_NOT_001` (404), `DEV_STA_001` (409), 400 validation, 429 rate limit. The baseline request:

```java
public record DeviceBaselineUpdateRequest(
        boolean filevaultRequired,
        boolean firewallEnabled,
        @Min(value = DeviceConstant.SCREEN_LOCK_MIN, message = DeviceConstant.SCREEN_LOCK_RANGE_MESSAGE)
        @Max(value = DeviceConstant.SCREEN_LOCK_MAX, message = DeviceConstant.SCREEN_LOCK_RANGE_MESSAGE) int screenLockSeconds,
        @Min(value = DeviceConstant.PASSWORD_MIN, message = DeviceConstant.PASSWORD_RANGE_MESSAGE)
        @Max(value = DeviceConstant.PASSWORD_MAX, message = DeviceConstant.PASSWORD_RANGE_MESSAGE) int minimumPasswordLength,
        @Min(value = DeviceConstant.DEADLINE_MIN, message = DeviceConstant.DEADLINE_RANGE_MESSAGE)
        @Max(value = DeviceConstant.DEADLINE_MAX, message = DeviceConstant.DEADLINE_RANGE_MESSAGE) int updateDeadlineDays,
        @NotBlank(message = DeviceConstant.MACOS_VERSION_REQUIRED_MESSAGE)
        @Pattern(regexp = DeviceConstant.MACOS_VERSION_REGEX, message = DeviceConstant.MACOS_VERSION_FORMAT_MESSAGE) String minimumMacosVersion) {
}
```

`GET /device-baseline` returns the same six fields plus `updatedAt` and `updatedBy` (null for defaults).

### D2. Protocol scope

**Decision.** Check-in (`PUT`, plist): Authenticate, TokenUpdate (including `AwaitingConfiguration`), CheckOut, DeclarativeManagement, SetBootstrapToken, GetBootstrapToken; UserAuthenticate answers 410 (no user channel in v1). Connect (`PUT`, plist): Idle returns the oldest QUEUED command or an empty 200; Acknowledged stores the result; Error and CommandFormatError store `ErrorChain`; NotNow sets NOT_NOW and the command is offered again at the next Idle. Commands: the ticket's nine plus DeviceConfigured (releases Setup Assistant when `awaiting_configuration` is set, D8), DeclarativeManagement (activates DDM, sends sync tokens) and RotateFileVaultKey (D7). Declarations: `com.apple.configuration.softwareupdate.enforcement.specific` (TargetOSVersion, TargetLocalDateTime, DetailsURL) referenced by a `com.apple.activation.simple`, served through the DDM endpoints `tokens`, `declaration-items` and `declaration/{type}/{identifier}`; the `status` report (OS version, update install state) is stored in `device_inventory`.

**Reason.** This is the smallest set that enrolls, enforces and reports. **Model.** None in the codebase; Apple's MDM and DDM protocol references. **Alternative.** Legacy ScheduleOSUpdate commands; Apple deprecated them for DDM enforcement on macOS 14 and later.

### D3. Device authentication

**Decision.** Cloudflare terminates TLS, so the enrollment profile's MDM payload sets `SignMessage` true and every check-in and connect carries `Mdm-Signature`: base64 of a detached CMS SignedData over the exact body. Four security configs, each `@Order(1)` in `com.korur.oba.dojo.security.config` with its own `securityMatcher`, filter, principal and authority (model `backend/src/main/java/com/korur/oba/dojo/security/config/GithubWebhookSecurityConfig.java:39`, filter before `AuthorizationFilter` `:66`, `hasAuthority` `:71`). No chain uses `permitAll` and no path enters `PUBLIC_PATHS`, because `RequiredUserAccessInterceptor` lets an anonymous caller reach only `PUBLIC_PATHS` and a chain principal reach only `INTEGRATION_CHAIN_PATHS` (`backend/src/main/java/com/korur/oba/dojo/security/interceptor/RequiredUserAccessInterceptor.java:129`).

| Config, path (new SecurityConstant) | Filter: proof | Principal, authority | Body limit |
|---|---|---|---|
| `UlakMdmSecurityConfig`, `PUT /ulak/mdm/checkin`, `PUT /ulak/mdm/connect` | `UlakMdmSignatureFilter`: Mdm-Signature, rules below | `UlakDevicePrincipal(organizationId, deviceId, enrollmentId)`, `AUTHORITY_INTEGRATION_ULAK_DEVICE` | 1 MB checkin, 4 MB connect |
| `UlakEnrollSecurityConfig`, `POST /ulak/mdm/enroll` | `UlakEnrollFilter`: CMS with attached MachineInfo, signer chains to the bundled Apple device root only, serial is an ABM device of `ULAK_ORGANIZATION_ID` | `UlakEnrollPrincipal(organizationId, serialNumber)`, `AUTHORITY_INTEGRATION_ULAK_ENROLL` | 64 KB |
| `UlakAcmeDirectorySecurityConfig`, `GET /ulak/acme/directory`, `HEAD,GET /ulak/acme/new-nonce` | `UlakAcmeDirectoryFilter`: method and exact path only, no body read | `UlakAcmeDirectoryPrincipal`, `AUTHORITY_INTEGRATION_ULAK_ACME_DIRECTORY` | 0 |
| `UlakAcmeSecurityConfig`, exactly `POST /ulak/acme/{new-account,new-order,order/*,authz/*,chall/*,finalize/*,cert/*}` | `UlakAcmeJwsFilter`: JWS per RFC 8555 (Nimbus JOSE), `jwk` on new-account and `kid` elsewhere, `url` check, single-use nonce (D4) | `UlakAcmePrincipal(organizationId, accountId)`, `AUTHORITY_INTEGRATION_ULAK_ACME` | 64 KB |

Each principal is a new record (model `backend/src/main/java/com/korur/oba/connect/github/dto/GithubWebhookPrincipal.java:19`); each authority opens only its own chain. Each filter reads at most the limit plus one byte (`backend/src/main/java/com/korur/oba/dojo/security/filter/GithubWebhookSignatureFilter.java:114`), answers 413 above it, passes `CachedBodyRequest` (`:88`), and on failure continues unauthenticated so the chain answers 401. Limits are constants like `GITHUB_WEBHOOK_MAX_BODY_BYTES` (`backend/src/main/java/com/korur/oba/dojo/security/constant/SecurityConstant.java:83`) with a reason comment; `Mdm-Signature` is capped at 16 KB.

**ACME rules.** The two ACME matchers are disjoint path lists (no `/**`), so order does not decide which runs; a unit test asserts each ACME path resolves to its intended chain and no path matches both (D11). The JWS `url` is compared with `ULAK_ACME_BASE_URL` (D6) plus the request path, never with `getRequestURL()` or `Host`, because behind Cloudflare the backend sees an internal URL. Every order, authorization, challenge, finalize and certificate resource is looked up by id and the `kid` account together; another account's resource answers 404.

**`UlakMdmSignatureFilter` rules.** Exactly one SignerInfo; the signer is the certificate its SID names, never another in the bag; it chains to the Ulak device CA as the only trust anchor (never the profile signer or escrow certificate, D5), is valid and has digitalSignature key usage; its fingerprint selects the enrollment. Authenticate requires a PENDING enrollment with body `SerialNumber` and `UDID` equal to the attested values. For a non-renewal row, TokenUpdate requires AUTHENTICATED or ACTIVE and every other message requires ACTIVE. A renewal row in PENDING or AUTHENTICATED accepts Authenticate under the same checks and, for any other message, is promoted first (D1) and the message is handled under the ACTIVE rules, provided the renewed row is ACTIVE and of the same device and organization and the new row's attested serial and UDID equal the renewed row's and the device's serial. Promotion re-reads the row under the device-row lock and answers 401 if it became INACTIVE meanwhile. 401 with no state change for: renewed row not ACTIVE; serial or UDID mismatch; renewal row INACTIVE; the old certificate after promotion; a certificate of an INACTIVE enrollment or with no enrollment row (minted with a stolen CA key but never issued through ACME). Two parallel first messages promote once: the second waits on the lock, then sees its row ACTIVE. Authenticate and TokenUpdate require `Topic` equal to `ULAK_APNS_TOPIC`. A TokenUpdate carrying `UserID` or `UserShortName` answers 410 with no state change, like UserAuthenticate. BouncyCastle is used by provider instance, never registered at JCA position 1.

**Replay.** A connect status is accepted only when its `CommandUUID` matches a `device_commands` row whose `enrollment_id` equals the principal's `enrollmentId` and whose status is SENT (or EXPIRED after being sent, D1); anything else answers 401 with no state change, and a replayed Idle returns only the next command of the same enrollment. This holds across renewal because promotion moves the open commands before the status is handled.

**Wiring.** New patterns go to `INTEGRATION_CHAIN_PATHS` (`backend/src/main/java/com/korur/oba/dojo/security/constant/SecurityConstant.java:88`), never `ORGANIZATION_EXEMPT_PATHS` (those need a logged-in user; a Mac's organization comes from its enrollment). Controllers are unannotated and read `@AuthenticationPrincipal` and `@RequestBody byte[]` (`backend/src/main/java/com/korur/oba/connect/github/controller/GithubWebhookController.java:47`), so `RequiredUserAccessCoverageUnitTest` passes through `isIntegration` (`backend/src/test/java/com/korur/oba/dojo/security/interceptor/RequiredUserAccessCoverageUnitTest.java:232`), and its `SECURITY_PACKAGE` check (`:51`) keeps the configs in `dojo.security`. Never logged: bodies, `Mdm-Signature`, push tokens, `PushMagic`, the bootstrap token, JWS payloads, ABM OAuth secrets; serials only at debug. Gaps recorded: no global JSON body limit; Cloudflare in front of `api.korur.com` must pass `Mdm-Signature` and the body unchanged (no transform or compression rewrite, WAF exception for `application/pkcs7-signature` on `/ulak/mdm/enroll`).

**Alternative.** Paths under `/kazan/integrations/**` (wrong app) or `/devices/**` (collides with the admin API); mutual TLS (impossible, Cloudflare terminates TLS).

### 4.5 Service layer

New in `shrine/device/service` with impls (skill `backend-service-cqrs`, models `LegalEntityService`, `LegalEntityQueryService`): `DeviceQueryService` (reads, used by Kazan and for the baseline; per organization it exposes each device's serial, name, OS version, last check-in, its FileVault, firewall, SIP and Gatekeeper state from inventory, and the effective baseline, the row or the defaults), `DeviceService` (owner, unenroll, force-deactivate, reveals), `DeviceBaselineService` (the PUT of D1), `DeviceCommandService` (queue, rate limits, deadline), `DeviceCheckInService` (check-in, connect, state machine). Every transition is one transaction under the locks of D1; errors use `ExceptionDomainDeviceError`.

### D4. Device identity

**Decision.** ACME with `device-attest-01` (`com.apple.security.acme`, `HardwareBound` and `Attest` true): the key is generated in the Secure Enclave and never leaves the Mac, and attestation proves serial and UDID, so the server issues only to a real Mac of the ABM list. Issuer: an Ulak device CA (Kagi, D6), validity 1 year.

**Issuance checks**, all required: the attestation chain verifies against the bundled Apple Enterprise Attestation Root only; the CSR public key equals the attestation leaf key; freshness extension `1.2.840.113635.100.8.11.1` equals the SHA-256 of the challenge token; an order holds one `permanent-identifier`, the serial, and the serial recorded for the order's `ClientIdentifier` at enroll, the order identifier and the attested serial `1.2.840.113635.100.8.9.1` must all be equal; the attested UDID `1.2.840.113635.100.8.9.2` is recorded and copied into the certificate, not compared. The `ClientIdentifier` is random, bound to one serial and valid 24 hours; a new enroll for a serial with a live unused value returns that same value, and every live value of the serial is voided only at issuance, so a replayed MachineInfo blob cannot cancel an enrollment in progress. Every `Replay-Nonce` is stored and accepted once, with a short expiry. Binding: the certificate carries the attested serial and UDID (subject serialNumber and SAN `permanent-identifier`), and issuance writes the PENDING `device_enrollments` row with fingerprint, `not_after`, serial and UDID, which D3 then requires; the fingerprint is never first learned at Authenticate.

**Renewal.** An identity change on macOS is a new enrollment, so 30 days before `identity_certificate_not_after` the daily scheduler writes a renewal request bound to the ACTIVE enrollment (`renews_enrollment_id`) and queues InstallProfile of a fresh enrollment profile with that `ClientIdentifier`; the Mac runs ACME again and issuance copies `renews_enrollment_id` onto the new PENDING row. An enrollment has at most one live renewal request, valid 7 days (matching EXPIRED in D1); a new one voids the previous. `/ulak/mdm/enroll` never returns a request with `renews_enrollment_id` set. Renewal completes on the first signed message from the new certificate, with or without Authenticate (D1, D3). When a renewal request expires unused (the Mac was offline), the daily run writes a new one, cancels the open InstallProfile and queues a fresh one. The same run reports every ACTIVE enrollment within 14 days of expiry with no newer enrollment as a ticket through `ObaIncidentReporter.report` (key `ulak-cert-expiry:{serial}`). The test-Mac check in the D4 sub-ticket confirms which path macOS takes; the design does not depend on it.

**Reason and model.** A hardware-bound, attested key is the strongest identity Apple offers; the JWS and nonce handling follow RFC 8555; nothing similar exists in the codebase. Assumption: every managed Mac is Apple silicon on macOS 14 or later. **Alternatives.** SCEP (works on Intel and older macOS, but the key is not hardware-bound and the challenge is a shared secret in the profile); PKCS#12 in the enrollment profile (simplest, but the server generates every private key, so a backend or log leak impersonates every Mac). If Intel Macs must be managed, SCEP is added for them only.

### D7. FileVault key custody

**Decision.** The payloads `com.apple.MCX.FileVault2` and `com.apple.security.FDERecoveryKeyEscrow` make the Mac encrypt its personal recovery key to an Ulak escrow certificate; the key arrives in the SecurityInfo result as CMS, is stored as received in `recovery_key_cms_encrypted` and wrapped again by `AESEncryptionService.encrypt` (pattern `backend/src/main/java/com/korur/oba/shrine/agent/routine/service/impl/AgentRoutineServiceImpl.java:112`). Limit stated plainly: `ENCRYPTION_SECRET` and `ULAK_FILEVAULT_ESCROW_KEY` are different keys in the same `oba-api` environment and process, so the two layers protect against a database dump or backup leak only, not a compromised api.

**Reveal.** `POST /devices/{deviceId}/filevault-key/reveal` with a required reason, OWNER only, `Cache-Control: no-store`; it writes an audit row through `AuditLogMapper.toRequest` (`backend/src/main/java/com/korur/oba/dojo/audit/mapper/AuditLogMapper.java:26`) and new `AuditService.logInCurrentTransaction` (4.1) with `DeviceConstant.AUDIT_ACTION_FILEVAULT_KEY_REVEALED` and `AUDIT_ENTITY_TYPE` (reason and serial, never the key), emails every OWNER through `OutboxEventService.create` (`backend/src/main/java/com/korur/oba/connect/outbox/service/OutboxEventService.java:18`) with `OutboxEventType.ULAK_DEVICE_OWNER_EMAIL`, `ConnectOutboxSystem.NOTIFICATION` and an `EmailRequest` payload (read at `backend/src/main/java/com/korur/oba/connect/notification/handler/NotificationOutboxEventHandler.java:46`) with `EmailTemplateType.DEVICE_FILEVAULT_KEY_REVEALED` (revealer, device and reason, never the key), and queues RotateFileVaultKey, which the Mac runs once unlocked; the old row gets `superseded_at`. RotateFileVaultKey always sets `ReplyEncryptionCertificate` to the escrow certificate, so the new key returns as CMS, never in plaintext; its payload holds the current key and is stored only AES-wrapped (D1). The lock PIN reveal follows the same audit, email and `no-store` rules with `AUDIT_ACTION_LOCK_PIN_REVEALED`. Both reveals share the reveal budget of D9.

**Audit and email rule.** Every audited path of this spec (both reveals, lock, erase, unenroll, force-deactivate, the baseline PUT) runs under an advisory lock, so its audit row and outbox email join the outer transaction: they commit or roll back with the command, reveal or baseline row, a rolled-back request audits and emails nobody, and the email leaves only after commit. These paths never call `AuditService.log` or `EmailNotificationService.sendEmail`: `log` is `REQUIRES_NEW` and `sendEmail` is `@Async` and saves its row on another thread, so each needs a second pooled connection while the lock is held; with 10 requests waiting on the lock (pool of 10) the holder waits 30 s for one, answers 500 and stalls the api.

**Alternative.** Keep the escrow private key off the api and reveal only through the oba CLI by an operator; stronger against a compromised backend, but no reveal in the UI. Recorded in D12 as an option.

### 4.6 Client

Web app `frontend/apps/ulak`. One sidebar item Devices in the `sections` list (`frontend/apps/ulak/components/layout/ulak-shell.tsx:49`, beside the Legal entities item at `:56`) with labels in `frontend/apps/ulak/locales/{en,tr,nl}.json` namespace `sidebar`. A feature folder `frontend/apps/ulak/features/devices/` (api, components, hooks, lib, schemas, as in `features/organizations/`), routes in `lib/api-routes.ts`. Pages under `app/[locale]/(dashboard)/devices/` (modelled on `legal-entities/page.tsx`): the Devices tab (list of US-1) and the Policy tab, its label kept as "Policy", over the device baseline of D1, its form schema holding the D1 bounds and the save shown to OWNER only; and `devices/[deviceId]` (US-2 to US-4), with lock, erase, reveals, unenroll and force-deactivate shown to OWNER only and confirmed by typing the serial.

## 5. Access control

### D9. Access control

**Decision.** Admin endpoints under `/devices` and `/device-baseline` (shrine pattern of `/legal-entities`, `backend/src/main/java/com/korur/oba/shrine/legalentity/controller/LegalEntityController.java:60`), every handler `@RequiredUserAccess`, organization from `X-Organization-ID`, every lookup `...AndOrganizationId`, so another organization's id answers 404 `DEV_NOT_001` (model `LGE_NOT_001`). ADMIN is the minimum for reads because device data names people and machine locations.

| Method and path | Role |
|---|---|
| `GET /devices` (QueryRequest filters), `GET /devices/{deviceId}`, `GET /devices/{deviceId}/commands`, `GET /devices/{deviceId}/installed-apps`, `GET /device-baseline` | ADMIN |
| `PUT /devices/{deviceId}/owner`, `POST /devices/{deviceId}/commands/refresh` | ADMIN |
| `POST /devices/{deviceId}/lock`, `POST /devices/{deviceId}/erase`, `POST /devices/{deviceId}/filevault-key/reveal`, `POST /devices/{deviceId}/lock-pin/reveal`, `DELETE /devices/{deviceId}` (unenroll), `POST /devices/{deviceId}/force-deactivate`, `PUT /device-baseline` | OWNER |

**Rules.** `RequiredUserAccessMatrixIT` (`backend/src/test/java/com/korur/oba/dojo/security/interceptor/RequiredUserAccessMatrixIT.java:64`) covers them unchanged, as it reads every handler's annotation. Lock and erase require the serial typed back and an ACTIVE enrollment (409 otherwise). Lock and erase share one budget, unenroll and force-deactivate the other (429 above 3 per organization per hour each, D1), so no OWNER can unmanage or wipe the fleet at once and a retirement never blocks a lost-Mac lock. Lock, erase, unenroll and force-deactivate each write an audit row through `AuditLogMapper.toRequest` and `AuditService.logInCurrentTransaction` with `DeviceConstant.AUDIT_ACTION_DEVICE_LOCKED`, `AUDIT_ACTION_DEVICE_ERASED`, `AUDIT_ACTION_DEVICE_UNENROLLED` or `AUDIT_ACTION_DEVICE_FORCE_DEACTIVATED` and `AUDIT_ENTITY_TYPE` (serial and command uuid or enrollment id, never the PIN), and email every OWNER through the outbox event of D7 with `EmailTemplateType.DEVICE_LOCK_REQUESTED`, `DEVICE_ERASE_REQUESTED`, `DEVICE_UNENROLL_REQUESTED` or `DEVICE_FORCE_DEACTIVATED` (requester, device and serial, never the PIN). Both run in the action's transaction after the count and the command insert or FORCED row, under the audit and email rule of D7, so a refused or rolled-back request writes neither. Reason: with no cancel, this warning is the other OWNERs' only defence against a queued wipe. There is no cancel endpoint. `PUT /devices/{deviceId}/owner` accepts only a user with an ACTIVE membership of the device's organization, else 404 with the device code, so a foreign id reveals nothing. The commands endpoint returns no plist. OWNER and ADMIN read the baseline and only an OWNER writes it, per the ticket, because a baseline change reaches every Mac at once. Unenroll queues RemoveProfile for the enrollment profile and keeps the enrollment ACTIVE so the Mac can fetch it; the acknowledgement or a CheckOut sets INACTIVE and soft-deletes the device; meanwhile the device shows as unenrolling, and after 7 days the RemoveProfile expires and raises a ticket (D1) so an OWNER can force-deactivate. Lock and erase never expire: past 7 days they raise the same ticket once and stay queued. The web app hides OWNER actions from an ADMIN; the backend enforces regardless.

**Reveal budget.** Both reveals share a third budget of 5 per organization per hour, enough for a few locked-out users in one hour; it slows a stolen OWNER session to 5 secrets per hour (120 per day) but does not stop it, and the reveal email is the response (D12). A reveal first takes `pg_advisory_xact_lock` through new `DeviceSecretRevealRepository.lockReveals(String lockKey)` with `String.format(DeviceConstant.REVEAL_LOCK_KEY, organizationId)`, `"ulak-reveal:%s"` (same query and key pattern as `DESTRUCTIVE_ACTION_LOCK_KEY`, D1), then, for a FileVault reveal, the device-row lock, then counts `device_secret_reveals` rows of the organization from the last hour, then writes its row, the audit row and the outbox email in that transaction (rule of D7). Above the budget it answers 429, returns no secret and writes nothing. The reveal lock is never held with the destructive-action or baseline lock (lock order of D1).

**Alternative.** ADMIN for lock; a faster response to a lost Mac, but it doubles who can lock every Mac.

## 6. Integration points

Kazan reads devices through `DeviceQueryService` and the baseline for its device rule (SPEC-KAZAN.md D10). Email, audit, outbox and incident reporting are the shared services of 4.1. External: Apple ABM (`mdmenrollment.apple.com`), APNs, `gdmf.apple.com`, Microsoft Entra ID through Company Portal, and Cloudflare in front of the api.

### D5. Profile signing and dependencies

**Decision.** No profile installs a trusted root: a `com.apple.security.root` payload for a CA whose key sits in the api environment would let anyone holding that key intercept TLS on every Mac. Macs never need to trust the device CA (the server verifies device certificates), and api TLS uses Cloudflare's public certificate. Profiles are signed as CMS SignedData by a dedicated self-issued profile signing key that issues nothing; System Settings shows them as unverified, which is cosmetic for MDM-delivered profiles. Three key pairs, never reused across roles: device CA (issues only), profile signer (signs only), FileVault escrow (decrypts only).

**Dependencies.** Pinned exactly in `backend/pom.xml`: `org.bouncycastle:bcpkix-jdk18on` and `bcprov-jdk18on` at one version, the latest release with no open CVE on the day the sub-ticket builds (checked against the GitHub advisory database and NVD and named in its pull request), never a range, because older bcprov releases have CMS and ASN.1 parsing CVEs and Ulak parses untrusted CMS; and `com.googlecode.plist:dd-plist`. Plist hardening: a body starting with `bplist00` answers 400 (the MDM client sends XML); XML is parsed by an own `DocumentBuilderFactory` with `disallow-doctype-decl` true, external entities and XInclude off, then `XMLPropertyListParser.parse(Document)`; a nesting cap of 32 and the D3 body limits bound the rest. APNs uses the JDK `java.net.http.HttpClient` over HTTP/2 with the push certificate as client certificate, payload `{"mdm": "<PushMagic>"}`, no new dependency (MDM pushes accept certificate authentication only).

**Model.** None for CMS in the codebase; the client layout follows `connect/github`. **Alternative.** A publicly trusted signing certificate under a chain Macs already have; profiles show as verified, but it is paid and renewed yearly by hand.

### D6. Apple credentials

**Decision.** Kagi keys injected as env strings through `envFrom` secretRef `oba-api` (`charts/oba/values.yaml:39`, `charts/oba/templates/deployment.yaml:72`), raw PEM or base64 of PEM as parsed in `backend/src/main/java/com/korur/oba/connect/github/client/GithubAppTokenProvider.java:191`, bound as `oba.integrations.apple.*=${ENV:}` (pattern `backend/src/main/resources/application.properties:116`), gate `AppleProperties.isConfigured()` (model `backend/src/main/java/com/korur/oba/connect/github/properties/GithubProperties.java:47`), one organization `ULAK_ORGANIZATION_ID` (model `backend/src/main/java/com/korur/oba/connect/github/properties/GithubProperties.java:61`), rows added to the api table of `charts/oba/README.md:48` (row model `:62`). Keys: `ULAK_ORGANIZATION_ID`, `ULAK_ACME_BASE_URL` (public, not a secret), `ULAK_APNS_CERTIFICATE`, `ULAK_APNS_PRIVATE_KEY`, `ULAK_APNS_TOPIC`, `ULAK_ABM_SERVER_TOKEN` (base64 of the S/MIME `.p7m` from ABM), `ULAK_ABM_TOKEN_KEY` (decrypts it at start with BouncyCastle, OAuth 1.0a session to `mdmenrollment.apple.com`), `ULAK_PROFILE_SIGNING_CERTIFICATE`, `ULAK_PROFILE_SIGNING_KEY`, `ULAK_DEVICE_CA_CERTIFICATE`, `ULAK_DEVICE_CA_KEY`, `ULAK_FILEVAULT_ESCROW_CERTIFICATE`, `ULAK_FILEVAULT_ESCROW_KEY`. `ULAK_MDM_VENDOR_CERTIFICATE` and `ULAK_MDM_VENDOR_KEY` stay in Kagi and are never mapped to the api: they sign the APNs CSR once a year, an operator step. No file mounts (the chart has none).

Clients in `connect/apple/client`: `ApnsClient`, `AbmClient` (RestClient, model `backend/src/main/java/com/korur/oba/connect/github/client/GithubClient.java:96`), `AppleSecurityReleaseClient` (reads `https://gdmf.apple.com/v2/pmv` and returns the latest security release and its date for each major macOS version); errors through `AppleErrorTranslator` to `BadGatewayException` with `APL_UPS_nnn` (model `backend/src/main/java/com/korur/oba/connect/github/helper/GithubErrorTranslator.java:30`). Properties classes have no `toString` that prints a key.

**Reason.** Kagi and `envFrom` are how every other api secret arrives. **Alternative.** An Azure Key Vault reference per key; stronger custody of the CA key, but a new integration.

### D8. Platform SSO

**Decision.** A profile with `com.apple.extensiblesso` for `com.microsoft.CompanyPortalMac.ssoextension`, team `UBF8T346G9`, Platform SSO with a Secure Enclave key; Company Portal is delivered by InstallEnterpriseApplication before DeviceConfigured. On macOS 26 the ABM profile enables Platform SSO during Setup Assistant and the account is created from the Entra sign-in. Fallback for macOS 14 and 15: Setup Assistant creates a local account, then Company Portal prompts Platform SSO registration at first login.

**Owner source.** The Entra user reaches the server only as a value the Mac reports (the console user's Platform SSO login in DeviceInformation or the DDM status), which the device controls, so it is stored as `devices.suggested_owner_email` and never sets `owner_user_id`; an ADMIN confirms it through `PUT /devices/{deviceId}/owner` under the ACTIVE membership rule of D1.

**Reason and model.** Accounts tied to Entra from the first boot, with no unmanaged local password; no model in the codebase. Assumption: Entra ID licensing allows Platform SSO (D13); the macOS 26 handshake is verified by the sub-ticket. **Alternatives.** Read the Entra device owner through Microsoft Graph, a server-side source that could set the owner directly, but the backend has no Graph client and the key matching an Entra device to a serial is unverified; no account in Setup Assistant on any version, simpler but every Mac starts with an unmanaged local password.

Kazan integration (ticket section 10) is SPEC-KAZAN.md D10.

## 7. Implementation units

OBA-95 sub-tickets in order; each cites its D-ids and re-measures with skill `pr-size-limit`.

| # | Role | Scope | Unit | D-ids | Files or modules | Needs unit | Est. lines | PR |
|---|---|---|---|---|---|---|---|---|
| 1 | database-migration-engineer | schema | Migrations V1_2_206 to V1_2_212 | D1 | `backend/src/main/resources/db/migration/` | none | 300 | 1 |
| 2 | coding-engineer | backend | Entities, repositories, enums, errors, `DeviceConstant` | D1 | `shrine/device` | 1 | 550 | 2 |
| 3 | coding-engineer | backend | Apple config, properties, clients, chart README rows, dependencies | D5, D6 | `connect/apple`, `application.properties`, `pom.xml`, `charts/oba/README.md` | none | 450 | 3 |
| 4 | coding-engineer | backend | Security chains, filters, principals, plist parsing | D3 | `dojo/security`, `connect/apple` | 2, 3 | 550 | 4 |
| 5 | coding-engineer | backend | ACME server, enroll, issuance, renewal scheduler | D4 | `connect/apple`, `shrine/device` | 4 | 550 | 5 |
| 6 | coding-engineer | backend | Check-in, connect, state machine, DDM endpoints, push outbox | D1, D2 | `shrine/device/service`, `connect/apple` | 4 | 550 | 6 |
| 7 | coding-engineer | backend | Admin API, commands, rate limits, deadline listener, reveals | D1, D7, D9 | `shrine/device` | 6 | 550 | 7 |
| 8 | coding-engineer | backend | Device baseline, payload generation, Platform SSO profile | D1, D8, D9 | `shrine/device` | 6 | 450 | 8 |
| 9 | full-stack-test-engineer | backend | Tests of units 4 to 8 | D11 | mirrored test folders, `backend/src/test/resources/ulak/` | 4 to 8 | 550 per PR | with each |
| 10 | coding-engineer | frontend | Devices list, device page, Policy tab | D9 | `frontend/apps/ulak` | 7, 8 | 550 | 9 |
| 11 | coding-engineer | backend | Kazan collector, device rule, evidence | D10 | SPEC-KAZAN.md | 7, 8 | see SPEC-KAZAN.md | 10 |

Merge order follows the PR column. Unit 3 can run in parallel with units 1 and 2. Unit 9 ships its tests in the pull request of the unit it covers when they fit, else directly after it.

## 8. Testing

### D11. Test strategy

**Decision and reason.** Recorded plist and CMS fixtures under `backend/src/test/resources/ulak/`, a new convention, because device bodies are large signed binaries that inline `*Mocks.java` strings cannot hold faithfully (recorded once from a test Mac, serials replaced); signature fixtures generated at test time by a test CA with BouncyCastle; APNs behind a stub `HttpClient`, ABM with MockRestServiceServer. ITs extend `AbstractTenantIT` (`backend/src/test/java/com/korur/oba/support/AbstractTenantIT.java:63`); concurrency cases release requests together with a `CountDownLatch` on an `ExecutorService` (model `backend/src/test/java/com/korur/oba/shrine/organization/controller/integration/OrganizationMemberRoleIT.java:161`). Alternative: build every body in code; faithful to the spec, not to what macOS really sends.

Filter unit tests (model `GithubWebhookSignatureFilterUnitTest`):
- Missing header, bad chain, two SignerInfos, signer taken from the bag, wrong fingerprint, INACTIVE enrollment, wrong Topic, body over limit, binary plist, DOCTYPE.
- Renewal refused on serial or UDID mismatch, renewed row INACTIVE, EXPIRED renewal row, old certificate after promotion, new row found INACTIVE when re-read under the lock; an ack of a command SENT to the renewed row, arriving on the promoting connect, is accepted; enroll never returns a renewal ClientIdentifier.
- Each ACME path resolves to its intended chain and no path matches both ACME chains (D3); ACME issuance tests for each check of D4.

Integration tests:
- Connect flow, every enrollment transition, cross-tenant 404, owner rule, commands response without plists, role matrix, inventory allowlist (no `FDE_PersonalRecoveryKeyCMS` stored), ACME `url` and account ownership, TokenUpdate with `UserID` answering 410, repeated enroll returning the same `ClientIdentifier`.
- Renewal: without Authenticate (a TokenUpdate from the new certificate promotes, the old one then gets 401); promoted by an Idle connect (push token and magic copied); with Authenticate (same result); a non-renewal PENDING TokenUpdate answers 401; two parallel first messages promote once; a promotion racing a force-deactivate (no ACTIVE row) or a re-enrollment (exactly one ACTIVE row); force-deactivate and erase of one device in parallel finish without deadlock; old-enrollment commands CANCELED on every deactivation except RENEWED.
- `enrollment_id`: after promotion, an old-certificate replay of a status for a reassigned command answers 401 and the command stays SENT under the new enrollment; REPLACED cancels only the old enrollment's non-destructive open commands, leaves the new enrollment's QUEUED commands, and moves an open DeviceLock with `deadline_at` and `overdue_reported_at` unchanged so it is returned at the first Idle; lock with no ACTIVE enrollment answers 409; a command whose `device_id` differs from its enrollment's is refused by the foreign key.
- Rate limit: ten parallel erases of one organization create exactly 3 commands and seven 429s, a second organization unaffected; a mix of four force-deactivate, three unenroll, four lock and three erase gives at most 3 per budget, 429 for the rest, no deadlock; with the unenroll budget full a lock still succeeds; one force-deactivate during an open renewal writes one FORCED and one VOIDED row and counts once; ten parallel reveals of one organization (FileVault key and lock PIN mixed) create exactly 5 reveal rows and 5 audit rows and five 429s that return no secret, a second organization unaffected; a FileVault reveal and a lock of one device in parallel finish without deadlock.
- Connection pool: with `maximum-pool-size` at 10, pool size plus 5 parallel requests per lock key (15 erases, then 15 reveals, then 15 baseline PUTs alternating two values) answer no 500 and log no connection timeout; the erases create exactly 3 commands and twelve 429s, the reveals 5 reveal rows and ten 429s, the PUTs 15 changes; each accepted request writes one audit row and one `ULAK_DEVICE_OWNER_EMAIL` event.
- Destructive audit: each accepted lock, erase, unenroll and force-deactivate writes one audit row with its action (no PIN in it) and one `ULAK_DEVICE_OWNER_EMAIL` event addressed to every OWNER with its template; a serial mismatch (400), no ACTIVE enrollment (409) or a full budget (429) writes neither; a request rolled back after the audit write leaves no audit row and no event, so nobody is emailed.
- Deadline: a DeviceLock past 7 days is still returned at Idle on day 8, gets `overdue_reported_at` once and publishes exactly one event; an unenroll RemoveProfile past 7 days becomes EXPIRED with one event; a SENT RemoveProfile expired before a promotion is reassigned and its late ack accepted; with the report failing (`NOT_BOARD_FOUND`) the Idle still answers 200 and the failure is logged at ERROR; a rolled-back transaction raises no report (listener unit test, `report` never called); a status for an EXPIRED RemoveProfile already SENT is recorded.
- Baseline: `PUT /device-baseline` by an ADMIN answers 403; a PUT changing deadline and screen lock bumps the changed declaration's `server_token`, queues InstallProfile of the passcode profile, creates exactly one `ULAK_DEVICE_PUSH` per ACTIVE enrollment and none for INACTIVE or PENDING, one audit row and one email per OWNER; a PUT with no change queues nothing and keeps every token; organization A's PUT never touches B; out-of-bounds values (screen lock 59 and 3601, password 7 and 65, deadline 0 and 31, version `14.x`) answer 400 and write nothing; GET with no row returns the defaults and writes nothing.
- Baseline hardening: a Mac enrolling with no baseline row receives the FileVault, escrow, firewall and passcode profiles and the declaration from the defaults; a first PUT equal to the defaults with no profile rows creates them and pushes; a null in each field answers 422 or 400 and writes nothing; FileVault or firewall set to false queues only the stripped profile, never a disabling payload, and leaves the escrow profile; a PUT racing a first TokenUpdate leaves the new profiles queued and finishes with no deadlock (the check-in took `lockBaseline` first); two changing PUTs leave one QUEUED InstallProfile per changed profile per enrollment; a later PUT cancels a QUEUED or NOT_NOW baseline InstallProfile, never a SENT one or a non-baseline one (Company Portal, renewal profile); two organizations each serve only their own declaration.

Manual, by people on real Macs: ADE enrollment, Platform SSO on macOS 26 and 15, lock, erase, FileVault escrow and reveal, baseline change reaching an enrolled Mac.

## 9. Non-functional requirements

### D12. Threat model

**Assets.** Lock and erase of every Mac, every FileVault key, the device CA and the ABM token.

**Threats and mitigations.**
- Compromised OWNER or ADMIN: OWNER only for destructive actions and reveals, serial confirmation, two budgets of 3 per organization per hour under the advisory lock of D1 (lock and erase; unenroll and FORCED deactivations, never VOIDED), so 50 parallel requests of any mix yield at most 3 actions per budget and a retirement cannot block a lost-Mac lock; a reveal budget of 5 per organization per hour across FileVault key and lock PIN under its own advisory lock (D9), which slows a stolen session to 120 secrets per day but does not stop it: the reveal email lets an OWNER revoke the session and rotate each revealed key (RotateFileVaultKey, D7); no cancel endpoint, so a lock or erase cannot be silently undone; audit and email to every OWNER for lock, erase, unenroll, force-deactivate and both reveals, written in the action's transaction (D7, D9); ADMIN never sees a plist.
- Compromised OWNER weakening the baseline fleet-wide: PUT OWNER only, audit with old and new values, email to every OWNER with `DEVICE_BASELINE_CHANGED`, and the Kazan rule always checks FileVault and firewall and records the baseline values it checked against, so a weakened baseline cannot make evidence self-certify.
- Compromised backend, stated honestly: every key is in the api environment, so the AES wrap and escrow key protect a database dump only; with no trusted root on any Mac the worst case is fleet lock, erase and key reveal, not TLS interception. Open options: offline reveal, a two-person rule for erase, step-up re-authentication before a reveal.
- Device impersonation: hardware-bound ACME key with the D4 checks, a signature on every request, the fingerprint bound to an enrollment row at issuance, so a certificate minted with a stolen CA key alone is refused.
- Revoked or replaced devices: every transition under the device-row lock, at most one ACTIVE row per device, 401 for INACTIVE, the old certificate refused after promotion, pending rows voided at every deactivation.
- Replay of signed check-ins: connect status matched on `command_uuid` and the principal's `enrollment_id` (D3). A replayed TokenUpdate resetting an older push token has low impact: pushes fail until the next TokenUpdate or the hourly re-push, and no command leaves the queue without a signed connect.
- Replay of the enroll MachineInfo blob, which has no nonce: it returns the same live `ClientIdentifier` and is harmless only while the enrollment profile holds no secret and attestation gates issuance, so no later change may put a secret in that profile or weaken D4.
- A lost Mac that does not run a lock, erase or unenroll within 7 days: one ticket after commit (D1); lock and erase stay queued, only the unenroll RemoveProfile expires; a failed report never rolls back the check-in.
- A device-reported owner: suggestion only (D8). Certificate expiry: renewal and daily alert (D4). APNs certificate expiry: daily check, ticket 30 days ahead.
- ABM token or APNs key theft: Kagi only, properties without `toString`. Secrets in logs: the never-log list of D3. Hostile plist or CMS: D3, D5.

**Performance.** One check-in under 200 ms at the database; 100 Macs need no queue tuning. **Accessibility.** The device screens follow the existing Ulak table and form components.

## 10. Open questions and risks

### D13. Open questions

- OBA-98: does Entra ID Free allow Platform SSO (D8)?
- OBA-99: Apple's MDM vendor signing of the APNs CSR; without it no push works (D6).
- OBA-141: the format of Cloudflare's custom device posture API.
- Must Intel Macs be managed (adds SCEP, D4)?
- Does erase need a second OWNER (D12)?
- Should a reveal also require step-up re-authentication, a fresh login just before it, beyond the reveal budget (D9, D12)?

Risks:
- The macOS 26 Platform SSO enrollment handshake is recent and may differ from this spec (verified in the D8 sub-ticket).
- The `gdmf.apple.com` TLS chain may need Apple's root in a dedicated trust store.
- Cloudflare altering bodies or headers on `/ulak/mdm/**` breaks every signature.
- Device CA, profile signer, escrow key and `ENCRYPTION_SECRET` all sit in the api environment, so a compromised api reveals keys and can lock or erase Macs; offline reveal stays the open mitigation.
- A Mac that never fetches RemoveProfile stays ACTIVE until it checks out or an OWNER force-deactivates it.
- Renewal assumes macOS re-runs ACME when a fresh enrollment profile is installed; the D4 sub-ticket confirms it on a test Mac. A renewal never completed expires after 7 days and the expiry alert raises a ticket.
- A BouncyCastle CVE published after the pin needs a version bump (Dependabot or the sub-ticket's check).
- Profiles show as unverified on Macs (D5).
- The device-attest OIDs and the `permanent-identifier` format follow Apple's and the ACME draft's current documents and are re-checked by the D4 sub-ticket.

Assumptions to confirm (option taken; what the alternative changes):
1. Push through the outbox; a dedicated scheduler duplicates retries and adds latency.
2. Three extra commands (DeviceConfigured, DeclarativeManagement, RotateFileVaultKey) and the bootstrap token check-ins; without them Setup Assistant cannot wait for Platform SSO and keys cannot be rotated.
3. ACME device-attest-01, Apple silicon, macOS 14 or later; SCEP would cover Intel at the cost of software keys.
4. Device paths `/ulak/mdm/{checkin,connect,enroll}` and `/ulak/acme/**` with limits 1 MB, 4 MB, 64 KB, 64 KB; admin API at `/devices` and `/device-baseline`.
5. One organization per Apple configuration (`ULAK_ORGANIZATION_ID`); multi-tenant MDM needs per-organization credentials in the database.
6. FileVault CMS plus AES wrap, reveal OWNER only with rotation; offline reveal is safer but removes the UI.
7. Profile signing by a dedicated self-issued key, no root payload; a public certificate shows profiles verified but costs money.
8. ADMIN reads (no plists); OWNER for lock, erase, both reveals, unenroll, force-deactivate and the baseline PUT.
9. Findings as tickets, not KVEs (SPEC-KAZAN.md D10).
10. Enrollment states PENDING, AUTHENTICATED, ACTIVE, INACTIVE: Apple sends TokenUpdate before the enrollment is complete, so TokenUpdate accepts AUTHENTICATED; a stricter state refuses a valid enrollment.
11. ACME directory and new-nonce get their own chain with a principal that proves nothing; `PUBLIC_PATHS` would hand them to the JWT chain and the anonymous rule.
12. Plists stored AES-wrapped with secrets in dedicated columns; stripping needs a key list per command type.
13. Rate limit serialised by `pg_advisory_xact_lock` per organization; a row lock on the organization would block owner changes too.
14. The owner is never set automatically; a Microsoft Graph source would allow it but needs a new integration.
15. Renewal by reinstalling a fresh enrollment profile, completed on the first signed message from the new certificate; renewing in place would change the fingerprint without a new row and the Mac would get 401.
16. Every enrollment transition locks the device row, not the organization row, so only one Mac's transitions serialise.
17. A 7-day deadline for lock, erase and unenroll; shorter raises tickets for Macs off over a weekend, longer leaves a lost Mac unreported.
18. No error tracker exists, so the ERROR log of the expiry listener is its rule 10 route until one does.
19. Migration numbers V1_2_206 to V1_2_212 are free today; the sub-tickets take the next free numbers in the same order.
20. No command cancel in v1, because a delivered command cannot be recalled and a cancel of a SENT erase would leave a wiped Mac ACTIVE; a later ticket may add a cancel of QUEUED or NOT_NOW commands, audited and emailed.
21. Baseline defaults returned by GET without a write and enforced before any PUT; writing a row on first GET would make a read change data.
22. Baseline bounds as in D1; wider bounds allow a baseline that protects nothing, narrower ones refuse settings some teams use.
23. The minimum macOS version only feeds Kazan and the device page flag; blocking enrollment needs a refusal path and a way to update a Mac that cannot enroll.
24. A boolean set to false installs the profile without its enforcing payload and never sends a disable; disables would let one PUT turn protection off fleet-wide.

## Revisions

None yet: this is the first approved version.
