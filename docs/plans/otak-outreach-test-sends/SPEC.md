# Spec: Test sends of an outreach in Otak

## 1. Summary

Feature `otak-outreach-test-sends`. Roles: admins and owners send tests (web and oba CLI, where agents send most of them); members read them. A DRAFT or FAILED MAIL outreach can be sent as a test to an internal address: the mail as it is now (subject, body, signature, attachments) goes out from a chosen mail sender, the outreach stays as it is, and a test send record with a snapshot is kept under the outreach. This replaces the REAL/TEST purpose enum (PRs #360-#363, merged, not in any `v*` tag or `oba-cli/v*` tag), which labelled about 20 rehearsal outreaches ("Test v1..v11", "Kopie: ...") that cluttered the list. Success: rehearsals no longer create outreaches; the outreach detail shows every test with what it looked like.

In scope: removing the purpose enum in every layer; the `outreach_test_sends` table; send-test and list-test-sends endpoints; web dialog, row action and detail tab; CLI `test` and `test-sends`; an optional conversion of the old rehearsal outreaches into test sends (PRs 10, 11). Out of scope: tests of WHATSAPP and CALL outreaches, tests after the outreach is SENT, a web UI for the conversion, rate limits.

## 2. User stories and acceptance criteria

US-1 As an admin, I want to send the current mail of a draft outreach to myself, so that I see what the contact will get without creating another outreach.
- [ ] A DRAFT or FAILED MAIL row has a "Send test" icon button (admins only); its dialog takes a recipient (prefilled with my own address), a mail sender, and sends. Success: toast "Test sent to {address}", the outreach keeps its status, title, contact and mail.
- [ ] The mail is built exactly as a real send builds it (same renderer, signature, attachments, size limit) and goes only to the recipient.
- [ ] A recipient that is not the address of an active member of the organization or of one of its mail senders is refused with 422 `OTK_VAL_020`; nothing is sent and nothing is stored.
- [ ] SENT answers 409 `OTK_STA_011`; WHATSAPP or CALL answers 422 `OTK_VAL_014`; an unknown outreach or sender 404 `OTK_NOT_005` / `OTK_NOT_006`; attachments over 3 MB 422 `OTK_VAL_008`; a Graph failure 502 `NTF_UPS_001` with no record stored and the outreach unchanged.

US-2 As a member, I want to see the tests of an outreach, so that I know what was tried and what version 3 looked like.
- [ ] The outreach dialog of a MAIL outreach has a "Test sends" tab: newest first, each with time, recipient, sender address, subject, attachment names, and the body on expand. Empty state "No test sends yet".
- [ ] Test sends never appear in the outreach list, the relation card or any count.
- [ ] Deleting a DRAFT outreach deletes its test sends.

US-3 As a CLI user or agent, I want to send and list tests, so that I can rehearse an outreach from the terminal.
- [ ] `oba otak outreach test <outreachId> --to <address> --sender <id|address>` sends without a prompt (the recipient is internal by rule) and prints `Sent test of outreach <id> (<title>) to <address> from <sender>`.
- [ ] `oba otak outreach test-sends <outreachId>` prints SENT AT, TO, FROM, SUBJECT, ATTACHMENTS; `--json` gives the array.

US-4 As an admin, I want the purpose label gone, so that there is one way to handle tests.
- [ ] No `purpose` column, type, filter, response field, `PUT /otak/outreaches/{id}/purpose`, web filter, badge, mark button or "This is a test" checkbox, and no CLI `--purpose`, `create --test` or `mark`. `list --search` stays.

US-5 (optional) As an admin, I want to turn an old rehearsal outreach into a test send of the real outreach, so that the list shows only real reach-outs.
- [ ] `oba otak outreach convert-test <outreachId>... --into <targetOutreachId>` moves each source's snapshot into a test send of the target and deletes the source with its mail and attachments; a source whose `sentTo` is not internal (same rule as US-1) is refused with 422 `OTK_VAL_020`.

Access for every story: GUEST 403 everywhere; MEMBER 403 on send and convert, 200 on list.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| Purpose: enum, entity field, DTO fields, filter, mark endpoint, repo update, validator, service | existing, removed | `outreach/enums/OutreachPurpose.java:10`, `entity/Outreach.java:185`, `dto/request/OutreachCreateRequest.java:109`, `OutreachQueryRequest.java:62`, `OutreachPurposeRequest.java:28`, `dto/response/OutreachListResponse.java:60`, `OutreachDetailResponse.java:69`, `mapper/OutreachMapper.java:64`, `:93`, `specification/OutreachSpecification.java:126`, `:260`, `repository/OutreachRepository.java:200`, `validator/OutreachValidator.java:394`, `service/OutreachService.java:232`, `service/impl/OutreachServiceImpl.java:600`, `controller/OutreachController.java:432`, constants `OutreachConstant.java:34`, `:200` (all under `backend/src/main/java/com/korur/oba/apps/otak/`) |
| `V1_2_213__Otak_Add_Outreach_Purpose.sql` | existing, kept | `backend/src/main/resources/db/migration/` |
| `V1_2_214__Otak_Drop_Outreach_Purpose.sql`, `V1_2_215__Otak_Create_Outreach_Test_Sends.sql` | new | modelled on `V1_2_113__Otak_Drop_Mail_Sender_Display_Name.sql`, `V1_2_139__Otak_Create_Campaigns.sql:101` |
| `OutreachServiceImpl.send` step 3, `mailAttachments`, `senderId` | existing, moved | `service/impl/OutreachServiceImpl.java:479`, `:742`, `:784` |
| `OutreachMailComposer` (helper), `ComposedOutreachMailInternal` | new | `outreach/helper/MailHtmlRenderer.java:63`, `dto/internal/RenderedMailBodyInternal.java:26` |
| `OutreachTestSend` entity, `OutreachTestSendRepository` | new | `campaign/entity/CampaignContent.java:52`, jsonb list as `apps/skills/session/entity/Session.java:129` |
| `OutreachTestSendController`, `...Service(Impl)`, `...QueryService(Impl)` | new | `campaign/controller/CampaignContentController.java:66`, `campaign/service/CampaignContentService.java` |
| `OutreachTestSendMapper` (hand-written `@Component`) | new | `shrine/document/mapper/folder/DocumentFolderMapper.java:46` |
| `OutreachTestSendRequest`, `OutreachTestSendResponse`, `OutreachTestSendConversionRequest` | new | `dto/request/OutreachSendRequest.java`, `mailsender/dto/request/MailSenderCreateRequest.java:52` (`@Email`) |
| Validators reused | existing | `OutreachValidator.java:79`, `:113`, `:225`, `:344`; `mailsender/validator/MailSenderValidator.java:56`, `:145` |
| Internal addresses | existing | `shrine/organization/service/OrganizationMemberQueryService.java:109`; `mailsender/service/MailSenderQueryService.java:48` |
| Graph send and failure mapping | existing | `connect/notification/client/MsGraphClient.java:100`, `:256` |
| Mail read, delete | existing | `mail/service/MailQueryService.java:38`, `mail/service/MailService.java:105`; `shrine/storage/service/attachment/AttachmentQueryService.java:78` |
| Error codes (next free `OTK_VAL_020`) | existing | `apps/otak/exception/ExceptionDomainOtakError.java:69` |
| Web purpose code | existing, removed | `frontend/apps/otak/features/outreaches/`: `schemas/index.ts:33`, `:86`, `:109`, `:126`, `:206`; `lib/outreach-filters.ts:22`; `components/outreaches-view.tsx:119`; `hooks/use-outreach-columns.tsx:41`, `:98`, `:251`; `components/outreach-row-actions.tsx:42`; `hooks/use-outreaches.ts:140`; `api/index.ts:75`; `lib/reach-out.ts:77`; `components/reach-out-dialog.tsx:379`; `lib/api-routes.ts:51`; `locales/{en,nl,tr}.json` |
| Web models | existing | `components/send-outreach-dialog.tsx:37`, `components/outreach-view-dialog.tsx:55`, `hooks/query-keys.ts:9`, `lib/outreach-error.ts:6`, `schemas/index.ts:272`; `frontend/packages/shared/src/features/users/hooks/use-get-me.ts:38` |
| `send-test-outreach-dialog.tsx`, `outreach-test-sends.tsx` | new | `send-outreach-dialog.tsx`, `outreach-view-dialog.tsx:88` |
| CLI purpose code | existing, removed | `cli/oba/cmd/apps/otak/outreach/mark.go`, `mark_test.go`, `outreach.go:76`, `:95`, `:126`; `internal/apps/otak/outreach/mark.go`, `list.go:36`, `:50`, `create.go:52`; `internal/dojo/client/outreach.go:15`, `:33`, `:79`, `:124` |
| CLI models | existing | `cmd/apps/otak/outreach/send.go:34`, `internal/apps/otak/outreach/send.go:16`, `internal/dojo/client/outreach.go:147`, `mailsender.go:72`, `client.go:187`, `:192` |
| `cmd/.../test.go`, `internal/.../test.go`, `cmd/.../convert.go` | new | `send.go` (both) |

## 4. Technical design

### 4.1 Domain

`apps/otak/outreach`, as a second aggregate in the package, as `CampaignContent` sits beside `Campaign`. Reads mail senders and organization members through their query services; sends through `MsGraphClient`.

### 4.2 Data model

`OutreachTestSend extends BaseEntity`, every column `updatable = false` (a record of what was sent): `UUID outreachId` (not null), `UUID mailSenderId` (nullable, cleared when the sender is deleted), `String mailSenderAddress` (254, nullable only for a converted outreach whose sender is gone; kept after the sender is deleted), `String sentTo` (254, not null), `Instant sentAt` (not null), `String subject` (255, not null, as `Mail.subject`), `String body` (TEXT, not null, the plain-text body), `List<String> attachmentNames` (`@JdbcTypeCode(SqlTypes.JSON)`, jsonb, not null, upload order, inline signature pictures excluded). No `organizationId`: every read and write goes through an outreach already checked in the organization.

Attachments: names only. A test shows which files went with which version; copying the bytes would double blob storage for rehearsals and the files stay on the mail until it is sent. The signature is not snapshotted (assumption 6).

### 4.3 Migrations

1. `V1_2_214__Otak_Drop_Outreach_Purpose.sql` (PR 4): drop column `otak.outreaches.purpose`, then type `otak_outreach_purpose_enum`. V1_2_213 stays untouched: no `v*` tag contains it and nothing deploys from main (only `release.yml` on `v*` tags), but local and devstack databases have run it, so editing or deleting it would fail Flyway validation there.
2. `V1_2_215__Otak_Create_Outreach_Test_Sends.sql` (PR 6): table `otak.outreach_test_sends` with the columns of 4.2 plus `id UUID DEFAULT gen_random_uuid()`, `created_at`, `updated_at`; `outreach_test_sends_pk`; `outreach_test_sends_outreach_id_fk` to `otak.outreaches(id)` ON DELETE CASCADE; `outreach_test_sends_mail_sender_id_fk` to `otak.mail_senders(id)` ON DELETE SET NULL; `attachment_names JSONB NOT NULL DEFAULT '[]'`; indexes `outreach_test_sends_outreach_id_sent_at_idx (outreach_id, sent_at DESC)` and `outreach_test_sends_mail_sender_id_idx`.

Re-check the highest version on main before each merge (no remote branch uses 214+ on 2026-12-19).

### 4.4 API contract

`POST /otak/outreaches/{outreachId}/test-sends`, ADMIN, handler `sendOutreachTest`, 201 via `ResponseUtil.created`:
```java
record OutreachTestSendRequest(@NotNull UUID mailSenderId,
        @NotBlank @Email @Size(max = 254) String recipient) {}
```
Errors: 400 header, 403, 404 `OTK_NOT_005`/`OTK_NOT_006`, 409 `OTK_STA_011`, 422 `GEN_VAL_001`, `OTK_VAL_014`, `OTK_VAL_020`, `OTK_VAL_004`, `OTK_VAL_008`, `OTK_VAL_018`, 500 `AZR_UPS_002`, 502 `NTF_UPS_001` and the Graph permission codes, all as on send (`controller/OutreachController.java:321`).

`GET /otak/outreaches/{outreachId}/test-sends`, MEMBER, handler `listOutreachTests`: unpaged, `sent_at DESC, id`; 404 `OTK_NOT_005`.

`OutreachTestSendResponse` (`@Builder`): `UUID id, UUID outreachId, String sentTo, Instant sentAt, UUID mailSenderId (nullable), String mailSenderAddress (nullable), String subject, String body, List<String> attachmentNames`.

Optional (PR 10): `POST /otak/outreaches/{outreachId}/test-send-conversion`, ADMIN, body `OutreachTestSendConversionRequest(@NotNull UUID targetOutreachId)`, 201 with the new test send; 404 for either outreach; 409 `OTK_STA_011` unless the source is SENT; 422 `OTK_VAL_014` unless both are MAIL, `GEN_VAL_001` when target equals source, `OTK_VAL_020` when the source's `sentTo` is not internal.

Removed: `PUT /otak/outreaches/{outreachId}/purpose`, `purpose` on create, query and both responses.

### 4.5 Service layer

```java
// OutreachMailComposer (@Component, outreach/helper)
String senderId(UUID organizationId, MailSender mailSender);
ComposedOutreachMailInternal compose(Outreach outreach, String senderId, String recipient);
// record ComposedOutreachMailInternal(Mail message, List<String> attachmentNames)
// OutreachTestSendService / Impl
OutreachTestSendResponse send(UUID organizationId, User user, UUID outreachId, OutreachTestSendRequest request);
OutreachTestSendResponse convert(UUID organizationId, User user, UUID outreachId, OutreachTestSendConversionRequest request);
// OutreachTestSendQueryService / Impl, @Transactional(readOnly = true)
List<OutreachTestSendResponse> list(UUID organizationId, UUID outreachId);
// OutreachValidator
String ensureInternalRecipient(UUID organizationId, String recipient);
```

PR 5 moves step 3 of `send` (mail read, signature, render, attachments, size check) and `senderId` into `OutreachMailComposer`, unchanged in behavior; `send` keeps the claim and `markFailed` around `compose`.

`send` (test), `Propagation.NOT_SUPPORTED` like the real send, no claim and no write to the outreach: `ensureOutreachExists`, `ensureEditable`, `ensureType(MAIL)`, `ensureMailSenderExists`, `ensureInternalRecipient` (trimmed, compared with `Locale.ROOT` lower case against the emails of `listActiveMemberSummaries(organizationId, now)` and the addresses of `MailSenderQueryService.list`; returns the trimmed address, else `ValidationException VAL_TEST_RECIPIENT_NOT_INTERNAL`), `composer.senderId`, `composer.compose`, `msGraphClient.sendEmail` (a failure is logged with `OUTREACH_TEST_SEND_FAILED` and rethrown as `MsGraphClient.sendFailure(e)`), then the row is saved in `transactionTemplate` and mapped there. A save failing after Graph sent is logged as error (`OUTREACH_TEST_SEND_RECORD_FAILED`, with the recipient) and rethrown: the mail went out but the caller gets a 500 and the log is the trace. Log `OUTREACH_TEST_SENT` (outreachId, organizationId, mailSenderId, user id); never the body.

`convert`, `@Transactional`: lock source (`findByIdAndOrganizationIdForUpdate`), require SENT, MAIL and an internal `sentTo`; target exists, MAIL, not the source; save a test send on the target from the source's mail (subject, body, attachment file names from `AttachmentQueryService.listAttachmentsByEntity`), `sentTo`, `sentAt`, `mailSenderId` and that sender's current address (null when the sender was deleted); delete the source and flush, then `mailService.delete`.

### 4.6 Client

Web, `frontend/apps/otak/features/outreaches/`:
- Removal (PR 1): every purpose item of section 3, their tests and locale keys `purposes`, `filters.purposeLabel`, `testBadge`, `markTest`, `markReal`, `form.isTest`, `form.isTestHint`, `toast.purposeChanged`, `toast.purposeError`.
- `schemas/index.ts`: `outreachTestSendSchema`, `outreachTestSendRequestSchema` (`mailSenderId: z.string().uuid()`, `recipient: z.string().trim().email().max(254)`, as the server). `api-routes.ts`: `outreaches.testSends(id)`. `api/index.ts`: `sendOutreachTest`, `listOutreachTestSends`. `query-keys.ts`: `testSends(organizationId, outreachId)` under `all`. `use-outreaches.ts`: `useOutreachTestSends(id, {enabled})`, `useSendOutreachTest()` (success toast `toast.testSent`, invalidates `testSends`; errors shown in the dialog). `outreach-error.ts`: `OTK_VAL_020: "errors.testRecipientNotInternal"`.
- `components/send-test-outreach-dialog.tsx`: as `send-outreach-dialog.tsx`, plus an email input above the sender radios, prefilled from `useGetMe()`, hint "Only addresses of organization members or mail senders".
- `use-outreach-columns.tsx`: `onSendTest` (null for members), shown when `canSendOutreach(outreach)`, `FlaskConical` icon, aria-label `sendTest` with the title; `outreach-row-actions.tsx` opens the dialog.
- `outreach-view-dialog.tsx`: third tab `detailTabs.testSends` for MAIL, rendering `outreach-test-sends.tsx` (list with `formatDateTime`, `<details>` for the body, `LoadError` and `TableLoading` states).
- Locales en, nl, tr: `sendTest`, `testDialog.*`, `testSends.*`, `toast.testSent`, `errors.testRecipientNotInternal`.

CLI (`cli/oba`): removal (PR 2) of `mark`, `--purpose`, `create --test`, PURPOSE column, `Purpose` fields and constants, README lines. Then client `OutreachTestSend` struct, `SendOutreachTest(id, mailSenderID, recipient)` via `c.Post`, `ListOutreachTestSends(id)` via `c.Get`; commands `test <outreachId>` (`--to`, `--sender` required, `cobra.ExactArgs(1)`, sender resolved by `FindMailSender`, MAIL and not SENT checked client side as `SendTarget` does) and `test-sends <outreachId>`; optional `convert-test <outreachId>... --into <id>` stopping at the first error.

## 5. Access control

Send test and convert: `@RequiredUserAccess(OrganizationMemberRole.ADMIN)`, as send; the web hides the button when `useIsOrganizationAdmin()` is false. List: MEMBER. Tenant separation: the outreach is read with `organizationId` before any test send is read or written; the mail sender through `ensureMailSenderExists(organizationId, ...)`; the recipient rule uses only this organization's members and senders. `RequiredUserAccessCoverageUnitTest` covers the new handlers.

## 6. Integration points

Microsoft Graph send (same app permission as send). Mail senders and organization members read through their query services. Blob storage read for attachments. No change to campaigns, battlefield or relation counts.

## 7. Implementation units

| # | Role | Scope | Unit | Needs | Est. lines | PR |
|---|---|---|---|---|---|---|
| 1 | coding-engineer | frontend | Remove purpose (code, tests, locales) + this spec | none | 330 + 190 | 1 |
| 2 | coding-engineer | CLI | Remove purpose and `mark` (code, tests, README) | none | 420 | 2 |
| 3 | coding-engineer | backend | Remove mark endpoint, request, repo update, validator, service, constants, tests | none | 360 | 3 |
| 4 | database-migration-engineer + coding-engineer | backend | V1_2_214; remove enum, field, DTO fields, filter, mapper lines, tests | 1, 2, 3 | 330 | 4 |
| 5 | coding-engineer + full-stack-test-engineer | backend | Extract `OutreachMailComposer`, unit tests, send tests still green | none | 330 | 5 |
| 6 | database-migration-engineer + coding-engineer | backend | V1_2_215, entity, repository, mapper, response, query service, GET, tests | 4, 5 | 520 | 6 |
| 7 | coding-engineer + full-stack-test-engineer | backend | Request, `OTK_VAL_020`, `ensureInternalRecipient`, service `send`, POST, constants, tests | 6 | 560 | 7 |
| 8 | coding-engineer + full-stack-test-engineer | frontend | Schemas, API, hooks, dialog, tab, row action, locales, tests | 7 | 540 | 8 |
| 9 | coding-engineer + full-stack-test-engineer | CLI | Client, `test`, `test-sends`, tests, README | 7 | 400 | 9 |
| 10 | coding-engineer + full-stack-test-engineer | backend | Optional: `convert` service and endpoint, tests | 7 | 450 | 10 |
| 11 | coding-engineer + full-stack-test-engineer | CLI | Optional: `convert-test`, tests | 10 | 220 | 11 |

Order: clients drop `purpose` (PRs 1, 2) before the backend stops returning it (PR 4), because the web schema requires the field. PRs 1, 2, 3 and 5 can be reviewed in parallel; 8 and 9 in parallel.

## 8. Testing

Backend unit: `OutreachMailComposer` (body, signature, attachments in order, names exclude inline pictures, size limit, shared mailbox lookup); `ensureInternalRecipient` (member, sender, case and spaces, outsider refused); `OutreachTestSendServiceImpl.send` (happy path saves snapshot and never touches the outreach repository's writes; SENT, CALL, unknown sender, outsider refused before Graph; Graph failure stores nothing and maps the error; save failure logged and rethrown); mapper fills every field; controller delegates. IT: POST then GET as ADMIN with Graph mocked; MEMBER 403 on POST, 200 on GET; another organization 404; deleting a DRAFT removes its test sends; migration IT: `purpose` column and type gone, table and constraints present. Removal: existing outreach ITs pass without purpose. Web: schema parse, request schema matches server rules, error mapping. CLI: request path and body, flag validation, list output and `--json`, removed commands answer unknown command.

Manual: admin sends a test to self from a personal and a shared sender, opens the tab and sees it; tries the contact's address and gets the refusal; member sees the tab but no button.

## 9. Non-functional requirements

Security: the internal-recipient rule keeps the endpoint from being a mail relay for any address and from reaching the real contact by mistake. The body is never logged. One indexed query per list. The new button has an aria-label with the title.

## 10. Open questions and risks

Assumptions to confirm (spec written on the option taken):
1. Recipients limited to active members' emails and the organization's mail sender addresses. Any address would also allow the "Korur info" contact if it is not a mail sender, but makes the endpoint a relay and allows mailing the real contact.
2. Sender: chosen per test from the organization's mail senders, as a real send. Forcing the sender the real send will use is impossible: the outreach stores none before it is sent.
3. ADMIN only, as send. MEMBER would let anyone mail from a company mailbox.
4. No rate or count limit: admin-only and internal recipients bound the harm. A limit (for example 20 per outreach per hour, 429) adds an error path.
5. Only DRAFT and FAILED MAIL outreaches; no tests for WHATSAPP or CALL (nothing to send) or for SENT (its mail is frozen).
6. Snapshot is subject, plain-text body and attachment names; no signature and no file bytes. Storing the rendered HTML would also capture signature changes at the cost of larger rows.
7. Subject sent unchanged (no "[TEST]" prefix), so the test shows exactly what the contact gets.
8. Old rehearsal outreaches: converted with PRs 10 and 11 once the user names the list and the target outreach of each; without them they stay as SENT outreaches. Allowing a SENT outreach to be deleted would lose the history and weaken the record rule.
9. Failed Graph attempts leave no row; the error reaches the caller and the log. A FAILED-status row would add a status column.
10. The superseded `docs/plans/otak-outreach-purpose/SPEC.md` gets a Revisions note in PR 1.

Risks: the conversion deletes data (sources and their mail files); it runs one id at a time and the CLI prints each. Another branch may take V1_2_214 or V1_2_215 first.

## Revisions

None.
