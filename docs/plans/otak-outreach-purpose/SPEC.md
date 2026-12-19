# Spec: Real and test outreaches in Otak

## 1. Summary

Feature `otak-outreach-purpose`. Roles: organization members (MEMBER views and filters) and admins (ADMIN and OWNER mark) in the Otak web app and the oba CLI. Every outreach gets a purpose, `REAL` or `TEST`, so the many test mails sent while building outreach ("Test v1..v11", "Kopie: sözleşme ...") can be told apart from real reach-outs and filtered out. Success: the list shows only real outreaches with one filter choice, and every test outreach carries a visible "Test" badge.

In scope: the column and enum, purpose on create, a "mark" action allowed in every status, a list filter, the badge, CLI flags and a `mark` command. Out of scope: any title-based backfill in the migration, restricting where a TEST outreach may be sent, excluding TEST from counts, a purpose on mails or campaigns.

## 2. User stories and acceptance criteria

```text
US-1 As a member, I want to filter the outreach list on Real or Test, so that I see real reach-outs without the test mails.
```
- [ ] The Filter popover of `/outreaches` has a "Purpose" category with "Real" and "Test"; none chosen shows all (the default). The choice lives in the URL as `?purpose=REAL|TEST`, resets the page to 1, combines with every other filter, and "Clear" removes it.
- [ ] A TEST outreach shows a "Test" badge after its title in the organization list and in the relation's outreaches card.
- [ ] An unknown `purpose` in the URL is ignored (nuqs enum parser); the API answers 422 `GEN_VAL_001` to an unknown value.

```text
US-2 As an admin, I want to mark an outreach as test or real, so that the many test mails already sent are labelled.
```
- [ ] Each row has a "Mark as test" or "Mark as real" icon button, in every status, DRAFT, SENT and FAILED alike; a click changes the purpose, shows a toast and refreshes lists and detail.
- [ ] Marking changes only `purpose` and `updatedAt`: a SENT outreach keeps its title, contact, campaign, mail and send columns.
- [ ] Marking to the value the outreach already has succeeds and changes nothing but `updatedAt`.
- [ ] An outreach of another organization or an unknown id answers 404 `OTK_NOT_005`.

```text
US-3 As an admin, I want to mark a new outreach as a test when I create it, so that I do not have to relabel it afterwards.
```
- [ ] The save step of the reach-out dialog has a checkbox "This is a test", unchecked by default; checked sends `purpose: TEST`.
- [ ] A create request without `purpose` stores `REAL`, so older CLI builds keep working.

```text
US-4 As a CLI user, I want purpose flags, so that I can label and find test outreaches from the terminal.
```
- [ ] `oba otak outreach create ... --test` stores TEST; without it REAL.
- [ ] `oba otak outreach list --purpose real|test` filters (case ignored; any other value is refused before the call); `--search <text>` passes the API's `search`; the table gains a PURPOSE column.
- [ ] `oba otak outreach mark <outreachId>... --test|--real` marks each id in turn, prints one line per outreach, and stops at the first error; exactly one of `--test` and `--real` is required.

Access for every story: GUEST gets 403 on every endpoint; a MEMBER gets 403 on create and mark and sees no mark button or checkbox.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| `Outreach` entity, `type`/`status` enum columns (`updatable = false`) | existing | `backend/src/main/java/com/korur/oba/apps/otak/outreach/entity/Outreach.java:71`, `:159`, `:172` |
| `OutreachType`, `OutreachStatus` enums | existing | `.../outreach/enums/OutreachType.java:9`, `OutreachStatus.java:7` |
| `OutreachPurpose` enum | new | modelled on `OutreachType.java` |
| `otak_outreach_status_enum` and its column DDL | existing | `backend/src/main/resources/db/migration/V1_2_119__Otak_Documents_And_Outreach_Reach_Outs.sql:73`, `:148` |
| `V1_2_213__Otak_Add_Outreach_Purpose.sql` | new | modelled on `V1_2_123__Otak_Add_Whatsapp_And_Call_Outreaches.sql` |
| `OutreachController` (base `/otak/outreaches`, `updateOutreach`, `completeOutreach`) | existing | `.../outreach/controller/OutreachController.java:78`, `:255`, `:386` |
| `OutreachCreateRequest`, `OutreachQueryRequest`, `OutreachListResponse`, `OutreachDetailResponse` | existing | `.../dto/request/OutreachCreateRequest.java:60`, `OutreachQueryRequest.java:42`, `dto/response/OutreachListResponse.java:43`, `OutreachDetailResponse.java:52` |
| `OutreachPurposeRequest` | new | modelled on `dto/request/OutreachSendRequest.java` |
| `OutreachMapper` (MapStruct `toEntity`, `updateEntity`) | existing | `.../mapper/OutreachMapper.java:62`, `:89` |
| `OutreachSpecification.filterBy`, `channelSpecification` | existing | `.../specification/OutreachSpecification.java:241`, `:138` |
| `OutreachRepository.claimForSending`, `markSendFailed` (native conditional updates) | existing | `.../repository/OutreachRepository.java:121`, `:158` |
| `OutreachService.update`, `OutreachServiceImpl.update` | existing | `.../service/OutreachService.java:122`, `service/impl/OutreachServiceImpl.java:343` |
| `OutreachValidator.ensureEditable`, `ensureOutreachExists` | existing | `.../validator/OutreachValidator.java:113`, `:79` |
| `OutreachConstant.FIELD_STATUS`, log and response constants | existing | `.../constant/OutreachConstant.java:33`, `constant/service/OutreachServiceLogConstant.java:15`, `constant/controller/OutreachControllerLogConstant.java:22`, `OutreachControllerResponseConstant.java:16` |
| Web schemas, API, routes, hooks | existing | `frontend/apps/otak/features/outreaches/schemas/index.ts:24`, `:62`, `:103`, `:184`; `api/index.ts:63`; `frontend/apps/otak/lib/api-routes.ts:46`; `hooks/use-outreaches.ts:117` |
| URL filters, Filter popover categories | existing | `features/outreaches/lib/outreach-filters.ts:16`, `components/outreaches-view.tsx:100` |
| Columns (title cell, actions column), row actions hook | existing | `features/outreaches/hooks/use-outreach-columns.tsx:59`, `:165`; `components/outreach-row-actions.tsx:20` |
| Relation outreaches card (same columns) | existing | `features/outreaches/components/outreaches-card.tsx:29` |
| Reach-out selection and request builder, save step | existing | `features/outreaches/lib/reach-out.ts:63`, `:241`; `components/reach-out-dialog.tsx:332` |
| Badge, Checkbox | existing | `frontend/packages/ui/sky/badge.tsx:10`, `frontend/packages/ui/src/components/checkbox.tsx` |
| Locales (`outreaches` namespace) | existing | `frontend/apps/otak/locales/en.json:1005` (and `nl.json`, `tr.json`) |
| CLI command wiring, list and create | existing | `cli/oba/cmd/apps/otak/outreach/outreach.go:61`, `internal/apps/otak/outreach/list.go:15`, `create.go:22` |
| CLI client `Outreach`, `NewOutreach`, `CompleteOutreach`, `Put` | existing | `cli/oba/internal/dojo/client/outreach.go:21`, `:60`, `:105`; `client.go:197` |
| `cmd/apps/otak/outreach/mark.go`, `internal/apps/otak/outreach/mark.go` | new | modelled on `cmd/.../send.go` and `internal/.../complete.go` |

## 4. Technical design

### 4.1 Domain

`apps/otak/outreach` only. No other domain reads `purpose`: no backend query counts outreaches (campaigns link to `/outreaches?campaign=`, `campaign-detail-view.tsx:138`), and the battlefield toolbar's draft count (`features/relations/components/battlefield-toolbar.tsx:16`) stays as is.

### 4.2 Data model

`OutreachPurpose { REAL, TEST }`, Javadoc per value: REAL reached a relation for business; TEST was sent to try a template, a signature or the send path and is no business contact. `Outreach.purpose`: `@Enumerated(EnumType.STRING)`, `@JdbcType(PostgreSQLEnumJdbcType.class)`, `@Column(name = "purpose", nullable = false, updatable = false)`, in the Enums group after `status`. Not updatable through the entity, as `status`: only `OutreachRepository.updatePurpose` changes it, so an entity save never writes a stale purpose and a purpose change never rewrites the other columns of a SENT outreach. No field initializer; the mapper sets it on create.

### 4.3 Migrations

`V1_2_213__Otak_Add_Outreach_Purpose.sql` (V1_2_211 is taken by the open branch `feat/kazan-playbook-control-links`; re-check the highest number just before merge): create type `otak_outreach_purpose_enum` (`'REAL'`, `'TEST'`); add `otak.outreaches.purpose otak_outreach_purpose_enum NOT NULL DEFAULT 'REAL'`, so every existing row becomes REAL. No index: the filter always runs with `organization_id` and two values are not selective. No data update.

### 4.4 API contract

- `POST /otak/outreaches` (ADMIN): `OutreachCreateRequest` gains `OutreachPurpose purpose`, nullable, `@Schema(nullable = true, example = "TEST")`; null means REAL.
- `GET /otak/outreaches` (MEMBER): `OutreachQueryRequest` gains `OutreachPurpose purpose`, null for every purpose; unknown value 422 `GEN_VAL_001`.
- `OutreachListResponse` and `OutreachDetailResponse` gain `OutreachPurpose purpose`, after `status`, never null.
- `PUT /otak/outreaches/{outreachId}/purpose` (new, `@RequiredUserAccess(OrganizationMemberRole.ADMIN)`), handler `changeOutreachPurpose`: body `OutreachPurposeRequest(@NotNull(message = OutreachConstant.PURPOSE_REQUIRED_MESSAGE) OutreachPurpose purpose)`; 200 with `OutreachDetailResponse` via `ResponseUtil.ok(RESPONSE_OUTREACH_PURPOSE_CHANGED, ...)`; 400 missing header, 403 not admin, 404 `OTK_NOT_005`, 422 `GEN_VAL_001`. Allowed in every status: no 409.

### 4.5 Service layer

```java
// OutreachRepository, native, @Modifying(clearAutomatically = true)
int updatePurpose(UUID outreachId, UUID organizationId, String purpose, Instant changedAt);
// SET purpose = CAST(:purpose AS otak_outreach_purpose_enum), updated_at = :changedAt
// WHERE id = :outreachId AND organization_id = :organizationId (no status condition)

// OutreachService / OutreachServiceImpl, @Transactional
OutreachDetailResponse changePurpose(UUID organizationId, UUID outreachId, OutreachPurposeRequest request);
```

`changePurpose`: run `updatePurpose` with `Instant.now(clock)`; 0 rows means no such outreach in the organization, so call `outreachValidator.ensureOutreachExists`, which throws `NOT_OUTREACH_FOUND`; log `OUTREACH_PURPOSE_CHANGED` (id, organizationId, purpose); return `outreachQueryService.get`. No `ensureEditable`: the purpose is a label about the outreach, not part of what the contact received. No row lock: the single conditional UPDATE takes the row lock itself and touches no column a send or an edit writes.

Mapper (MapStruct stays: adding a plain field is not a rewrite trigger in `backend-mapper` `mapper-migration.md`): `toEntity` gets `@Mapping(target = "purpose", defaultValue = "REAL")`; `updateEntity` gets `@Mapping(target = "purpose", ignore = true)`; both responses map `purpose` by name. Specification: `purposeSpecification(OutreachPurpose)` null-guarded with `noOp()`, ANDed in `filterBy`, on new `OutreachConstant.FIELD_PURPOSE = "purpose"`.

### 4.6 Client

Web (`frontend/apps/otak/features/outreaches/`):
- `schemas/index.ts`: `OutreachPurposeSchema = z.enum(["REAL", "TEST"])` with type and `.enum`; `purpose` on `outreachListItemSchema` (detail inherits), on `outreachRequestSchema` (always sent), optional on `outreachQueryRequestSchema`; `outreachPurposeRequestSchema`.
- `lib/api-routes.ts`: `outreaches.purpose(id)`; `api/index.ts`: `changeOutreachPurpose(outreachId, data)` (PUT); `hooks/use-outreaches.ts`: `useChangeOutreachPurpose()` as `useCompleteOutreach` (toasts `toast.purposeChanged`, `toast.purposeError`, invalidate all).
- `lib/outreach-filters.ts`: `purpose: parseAsStringEnum(OutreachPurposeSchema.options)`, in both CLEARED objects, `toOutreachQuery` and `hasActiveOutreachFilter`. `outreaches-view.tsx`: a "purpose" filter category as the status one.
- `use-outreach-columns.tsx`: title cell renders `<Badge variant="warning">` "Test" after the title when TEST; `OutreachRowActions.onChangePurpose` (null for members) adds one icon button in every status (`FlaskConical` for "Mark as test", `FlaskConicalOff` for "Mark as real"; aria-label with the title) and counts in `actionCount`. `outreach-row-actions.tsx` wires it to the mutation without a confirm (the action is reversible).
- `lib/reach-out.ts`: `ReachOutSelection.purpose`, initial `REAL`, passed by `toReachOutRequest`. `reach-out-dialog.tsx` save step: `Checkbox` from `@oba/ui/components/checkbox` with label "This is a test" and hint "Test outreaches can be filtered out of the list".
- Locales en, nl, tr under `outreaches`: `purposes.REAL|TEST`, `filters.purposeLabel`, `testBadge`, `markTest`, `markReal`, `form.isTest`, `form.isTestHint`, `toast.purposeChanged`, `toast.purposeError`.

CLI (`cli/oba`): client `Outreach.Purpose string json:"purpose"`, `NewOutreach.Purpose string json:"purpose,omitempty"`, `ChangeOutreachPurpose(id, purpose)` via `c.Put`; `List` gains `purpose` and `search` (purpose upper-cased, `REAL` or `TEST` only); `PrintList` adds PURPOSE after STATUS; `create --test`; `mark <outreachId>... --test|--real` (`cobra.MinimumNArgs(1)`, flags mutually exclusive and one required), printing `Marked outreach <id> (<title>) as TEST`.

## 5. Access control

Create and mark: ADMIN and OWNER by `@RequiredUserAccess(OrganizationMemberRole.ADMIN)`; the web hides the checkbox and the button when `useIsOrganizationAdmin()` is false. List and get: MEMBER. Tenant separation: `updatePurpose` filters on `organization_id`, list on `belongsToOrganization`; another organization's id answers 404. `RequiredUserAccessCoverageUnitTest` covers the new handler.

## 6. Integration points

None external. The relation card (`outreaches-card.tsx:29`) and the organization list share the columns, so both get the badge and button. Campaign and battlefield views are unchanged (assumption 3).

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs unit | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| 1 | database-migration-engineer | backend | Migration | `V1_2_213__Otak_Add_Outreach_Purpose.sql` | none | 30 | 1 |
| 2 | coding-engineer | backend | Enum, entity, DTOs, mapper, specification, repository, service, controller, constants | outreach package | 1 | 230 | 1 |
| 3 | full-stack-test-engineer | backend | Unit and IT cases (section 8) | outreach tests | 2 | 220 | 1 |
| 4 | coding-engineer | frontend | Schemas, API, hooks, filters, view, columns, row actions, reach-out, locales | `features/outreaches/`, `lib/api-routes.ts`, `locales/*.json` | 2 | 200 | 2 |
| 5 | full-stack-test-engineer | frontend | `outreach-filters.test.ts`, `reach-out.test.ts`, `schemas.test.ts` cases | same folder | 4 | 60 | 2 |
| 6 | coding-engineer | CLI | Client, list, create, mark | `cli/oba` outreach files | 2 | 110 | 3 |
| 7 | full-stack-test-engineer | CLI | `outreach_test.go`, client test, new `mark_test.go` | `cli/oba` | 6 | 90 | 3 |

PR 1 about 480, PR 2 about 260 plus this spec (about 190) = 450, PR 3 about 200. PR 2 and PR 3 depend only on PR 1 and can be reviewed in parallel.

## 8. Testing

Backend unit: mapper (`toEntity` null to REAL, TEST kept; responses carry purpose); `changePurpose` (updates and returns detail; 0 rows throws NOT_FOUND; no `ensureEditable` call); controller handler delegates; `OutreachCreateRequestValidationUnitTest` accepts null purpose. IT: `OutreachListFilterIT` purpose REAL, TEST, null; new IT case marks a SENT outreach TEST and asserts title, contact, sent columns unchanged; `OutreachAccessIT` MEMBER 403 and ADMIN 200 on PUT purpose; `OutreachOrganizationIsolationIT` 404 for another organization; migration IT: an existing row reads REAL. Web: filters parse, clear and map `purpose`; `toReachOutRequest` sends purpose; schemas parse it. CLI: `--purpose` validation and query, `--search`, `create --test` body, `mark` path, body, flag rules and stop on first error.

Manual: admin creates with the checkbox, marks a SENT row test and back, filters Real and Test, sees the badge on a relation page; member sees badge and filter, no button.

## 9. Non-functional requirements

The filter adds one equality predicate to an organization-scoped query: no index. The icon button has an aria-label naming the title and the action.

## 10. Open questions and risks

Assumptions to confirm (spec written on the option taken):
1. Enum, not boolean: `OutreachPurpose { REAL, TEST }` as asked; it matches the PostgreSQL enum columns already used. A boolean `isTest` would be slightly smaller but cannot grow (for example a DEMO value).
2. Default list view All, with the filter one click away and the badge visible. Hiding TEST by default would need a third URL state ("all") and would hide data silently.
3. Nothing counted excludes TEST: no backend stat counts outreaches; the battlefield draft count still counts test drafts, since they also wait to be sent or deleted. Excluding them adds `purpose=REAL` to `DRAFT_COUNT_QUERY`.
4. No send restriction for TEST outreaches. Restricting them to internal contacts would need a notion of internal contact that Otak does not have.
5. Marking is ADMIN, as every other outreach write. MEMBER would let anyone relabel.
6. Existing test rows are marked after the migration with `oba otak outreach list --search test` and `oba otak outreach mark <ids> --test`, once the user confirms the list; no title-based backfill.

Risk: another branch may take V1_2_213 first; renumber before merge.

## Revisions

- 2026-12-19: Superseded by `docs/plans/otak-outreach-test-sends/SPEC.md`. The user rejected the REAL/TEST label: a rehearsal still created an outreach that cluttered the list. A test is now a test send recorded under the real outreach, and the purpose is removed in every layer: the web filter, Test badge, mark button and "This is a test" option, the CLI `mark`, `--purpose` and `create --test`, the `PUT /otak/outreaches/{outreachId}/purpose` endpoint, and the `purpose` column and type (dropped by a new migration; V1_2_213 stays). Every story, design item and unit of this spec is withdrawn.
