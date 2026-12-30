# Spec: Kazan expirations, a ticket type for upcoming expiries

## 1. Summary

Feature `kazan-expirations`. Roles: organization members who own renewals (MEMBER and up create and work them; GUEST reads, as for every ticket). Today a certificate, domain or subscription that runs out is noticed when it breaks, and then becomes an INCIDENT. This adds ticket type `EXPIRATION`: a planned renewal with its expiry date, kind and reminder lead, worked through the standard ticket flow (assignees, reviewers, status, comments, agent plan and review). Assignees and reviewers get reminder emails before the expiry, each one recorded so the ticket shows who was told and when. An Expirations page below Vulnerabilities reuses the cross-board list and kanban exactly as Incidents and Drills do; its list asks the server for the soonest expiry first through the request's `sortBy`, never a stored ordering field.

Boundary: an INCIDENT is an acute failure that needs fixing now (a certificate that has expired in production). An EXPIRATION is a reminder ahead of time (a certificate that expires in three months). The enum Javadoc states this, and a lapsed EXPIRATION never turns into an incident by itself.

The oba CLI (`cli/oba`, Go) works EXPIRATION tickets too. First, `oba kazan ticket create` and `update` move to the CLI's stdin convention (one JSON object in the API request shape, `drill` and `expiration` nested) as a hard change: the old field flags are removed. Then the expiration CLI adds the `expiration` object, prints it in `get`, lists expiries soonest first and reads one ticket's sent and planned reminders (`oba kazan ticket reminders`) from a new endpoint the web detail uses as well.

Before any expiration work, `PUT .../tickets/{ticketId}` becomes a full replacement, as `PackUpdateRequest` already is: every field is sent, null clears an optional field, the `clear*` switches go, and the ticket gains a `version` checked on every update. A status change from the kanban, list or a toggle gets its own `PUT .../{ticketId}/status`, as move and order already have. The web app, the mobile app and the CLI then send the whole ticket (4.9).

Success: every open EXPIRATION ticket's assignees and reviewers receive exactly one email per reminder step, visible with the steps still to come in the ticket detail and the CLI, and the Expirations list opens on the soonest expiry. Out of scope (later layers, 4.7): in-app inbox reminders, supplier link, server-side expiration type filter, opening an INCIDENT on lapse, moving the agent token expiry alert to this type.

## 2. User stories and acceptance criteria

US-1 Create. As a member, I want to record an upcoming expiry as a ticket, so that its renewal is owned and planned.
- [ ] The Expirations page's Create opens the ticket form of kind `expiration`: board, title, expiration type, expiry date, first reminder (days, default 90), renewal interval (months, empty for one-off), optional asset, assignees, reviewers, priority.
- [ ] The server stores type `EXPIRATION` with its `TicketExpiration`; an EXPIRATION without the `expiration` object is refused (422 `KAZ_VAL_116`); an `expiration` without `type`, `expiresAt` or `firstReminderDays`, or with a value out of range, is refused by bean validation (422 `GEN_VAL_001`, with the field in `errorValues`); expiration details on any other type are refused (422 `KAZ_VAL_117`); an update that changes the type into or out of EXPIRATION is refused with the existing 422 `KAZ_VAL_115`, as a change into or out of DRILL or INCIDENT is today.
- [ ] An asset that is not a compliance asset of the organization is refused (422). A GUEST cannot create (403).

US-2 List. As a member, I want the Expirations page to show open expiries soonest first, so that what runs out next is on top.
- [ ] The page lists only EXPIRATION tickets of every board the user belongs to, starting on the open statuses, in list or kanban.
- [ ] Without a chosen sort the request carries `sortBy=expiration.expiresAt&sortDirection=asc`; a past expiry of an open ticket shows first. A `sortBy` already in the URL still wins (the cross-board list has no header sorting today, and this adds none).
- [ ] The list shows Expiration type and Expires columns; the sidebar shows Expirations directly below Vulnerabilities.

US-3 Reminders. As an assignee or reviewer, I want an email before the expiry, so that I renew in time.
- [ ] A daily job emails each human assignee and reviewer of an open EXPIRATION ticket when it reaches a step: the first reminder lead, then 30, 7 and 1 days before, and once it has expired (only steps below the first lead). The expired email says to open an INCIDENT if production is affected.
- [ ] Each step goes out once per recipient and expiry date, also after a restart or with two instances; a changed expiry date starts the steps again.
- [ ] Only assignees and reviewers who can still open Kazan are emailed (an ACTIVE, not deleted membership of an ACTIVE organization with Kazan access); a removed or suspended member, or one whose Kazan access was taken away, gets no email and is not listed as planned.
- [ ] A ticket with no such assignee or reviewer emails the organization's active human OWNERs and ADMINs instead. A DONE or deleted ticket gets no email.

US-4 Who was told and who will be. As a member, I want to see in the ticket who was reminded and who is reminded next, so that the renewal is not silently missed.
- [ ] The detail of an EXPIRATION ticket shows "Sent" (person, step, expiry it was about, sent at, newest first) and "Planned" (each remaining step with its due moment and the people it would go to now), both from `GET .../tickets/{ticketId}/expiration-reminders`.
- [ ] Planned is computed on every read and never stored: changing assignees, reviewers or the expiry changes it at once; a DONE or deleted ticket has none.
- [ ] The endpoint answers 422 for a ticket that is not EXPIRATION and 404 for a ticket the caller's board access does not reach.

US-5 Renewal. As a member, I want a recurring expiry to open its next ticket when I finish the renewal, so that next year's renewal is not forgotten.
- [ ] Moving an EXPIRATION ticket with a renewal interval to DONE opens the next EXPIRATION ticket in the board's backlog: same title, description, expiration type, asset, first reminder, interval, assignees and reviewers; expiry date = previous expiry + interval; previous ticket set.
- [ ] A one-off EXPIRATION (no interval) opens nothing. The detail links the previous and next ticket.

US-6 Tickets from stdin. As an agent or script author, I want `oba kazan ticket create` and `update` to take the ticket as one JSON object on stdin, so that they work like every newer oba command and new fields need no new flags.
- [ ] `create` reads one object whose keys are `TicketCreateRequest`'s, `drill` keys `TicketDrillRequest`'s and `expiration` keys `TicketExpirationRequest`'s, from the live API; an unknown key, also nested, is refused with "Did you mean" before any call. `--help` lists the fields from the live API.
- [ ] `update <ticket>` reads the ticket, lays the given keys over it (nested `drill` and `expiration` keys over the stored objects) and sends every field with the version it read, like `control update`; a key set to null clears it; when nothing differs nothing is sent and it prints `Nothing to update.`; a 409 says the ticket changed meanwhile and to run the command again.
- [ ] Every removed field flag (4.8.1) is unknown to cobra; the kept link flags work and each refuses its JSON key beside it. Type checks (required keys, enums, drill rules, playbook placement) still fail before any call.

US-8 Full-replacement update. As a client author, I want a ticket update to carry the whole ticket, so that a null means "clear" and no one overwrites a change they never saw.
- [ ] `PUT .../{ticketId}` needs every required field (title, type, status, priority, missionRank, percentage 0 to 100, the three id lists, version) and answers 422 (bean validation, `GEN_VAL_001`) without one or with a percentage out of range; a null optional field clears it (description, links, parent, project, milestone, due date, weight, rca, lessons learned); a blank optional string is 422 (`@NullOrNotBlank`); `clearMilestone`, `clearControl`, `clearVulnerability`, `clearPlaybook` and `clearParent` are unknown.
- [ ] A `version` other than the stored one answers 409 `KAZ_STA_043` and writes nothing; every successful write raises it, and the detail returns it.
- [ ] `PUT .../{ticketId}/status` with `{ "status": ... }` (MEMBER) changes only the status with the same rules and events as before (DONE publishes `TicketMovedToDoneEvent`), no version needed.
- [ ] Web and mobile: every edit (form save, description after an upload, sub-ticket title, incident close, assignee, label and description sheets) sends the full ticket built from the detail it shows; kanban, list and sub-ticket status toggles call the status endpoint; a 409 shows "This ticket was changed meanwhile" and reloads the detail.

US-7 Expirations in the CLI. As a member working in a terminal, I want to create, read, list and follow EXPIRATION tickets, so that I do not need the web app for renewals.
- [ ] `create` with `"type": "EXPIRATION"` needs an `expiration` object with `type`, `expiresAt` and `firstReminderDays`; `expiration` or `--asset` on another type, or a type change into or out of EXPIRATION, is refused before any call. `--asset` takes an asset key or id resolved to exactly one asset.
- [ ] `get` prints Expiration Type, Expires, First Reminder, Renewal, Asset and the previous and next ticket.
- [ ] `list`, `all` and `mine` with `--type EXPIRATION` alone and no `--sort-by` send `sortBy=expiration.expiresAt&sortDirection=ASC` and show an EXPIRES column; a given `--sort-by` wins.
- [ ] `oba kazan ticket reminders <ticket>` prints the Sent and Planned tables of US-4; `--json` prints the endpoint's data.

## 3. Code references

Paths: `J/` = `backend/src/main/java/com/korur/oba/`, `T/` = `J/apps/kazan/ticket/`, `M/` = `backend/src/main/resources/db/migration/`, `F/` = `frontend/apps/kazan/`, `P/` = `cli/oba/`.

| Item | Kind | Where |
|---|---|---|
| `TicketType` (DRILL value with its Javadoc) | existing | `T/enums/TicketType.java:34` |
| `Ticket` embedded `incident`, `drill` | existing | `T/entity/Ticket.java:154-163` |
| `TicketDrill` embeddable | existing | `T/entity/embedded/TicketDrill.java:85` |
| `TicketDrillRequest`, `TicketDrillResponse` | existing | `T/dto/request/TicketDrillRequest.java:39`, `T/dto/response/TicketDrillResponse.java:135` |
| `drill` on create, update, detail, all-ticket list | existing | `TicketCreateRequest.java:131`, `TicketUpdateRequest.java:144`, `TicketDetailResponse.java:170`, `AllTicketListResponse.java:124` |
| `TicketMapper` drill mappings (MapStruct) | existing | `T/mapper/TicketMapper.java:141,229,237,245` |
| Mapper convention while MapStruct and hand-written mappers coexist (rewrite on a new parameter or lookup) | existing | `.agents/skills/backend-mapper/references/mapper-migration.md` ("While both styles exist"), `SKILL.md` core rules |
| `AppAccessQueryService.findUserIdsWithAppAccess` (ACTIVE membership of an ACTIVE organization, role or grant) | existing | `J/shrine/access/service/impl/AppAccessQueryServiceImpl.java:107`, query `J/shrine/access/repository/AppGrantRepository.java:157-191` |
| `KazanWebProperties` (`kazan.web-url`, env `KAZAN_WEB_URL`, default `https://kazan.korur.com`) | new | built on feat/kazan-expiration-scheduler (commit 3785bdf5b), modelled on Skills' `skills.delivery.web-url`; documented in `charts/oba/README.md` |
| Drill checks in `createTicket` | existing | `T/service/impl/TicketServiceImpl.java:172-181` |
| `TicketMovedToDoneEvent` published | existing | `T/service/impl/TicketServiceImpl.java:545,650` |
| `TicketDrillValidator.ensureDrillDetailsMatchType` | existing | `T/validator/TicketDrillValidator.java:66` |
| Type change refusal: `TicketValidator.ensureTicketKindUnchanged`, `isKindChange`, called from `updateTicket`; `VAL_TICKET_KIND_FIXED` (`KAZ_VAL_115`); its integration tests | existing | `T/validator/TicketValidator.java:215,302`, `T/service/impl/TicketServiceImpl.java:382`, `J/apps/kazan/exception/ExceptionDomainKazanError.java:215`, `T/controller/TicketController.java:213`, `backend/src/test/java/com/korur/oba/apps/kazan/ticket/integration/TicketDrillIT.java:398,416` |
| `TicketDrillService.completeDrillTicket`, `openNextDrillTicket` | existing | `T/service/TicketDrillService.java:50,77` |
| `TicketDrillListener.onTicketMovedToDone` | existing | `T/listener/TicketDrillListener.java:66` |
| `TicketLinkValidator.ensureVulnerabilityLinkable` | existing | `T/validator/TicketLinkValidator.java:114` |
| Guest skips compliance lookups | existing | `T/helper/TicketComplianceLinkReader.java:176` |
| `ComplianceAssetQueryService.getLinkableEntitiesByIds`, `getEntitiesByIds` | existing | `J/apps/kazan/compliance/service/ComplianceAssetQueryService.java:176,194` |
| Error codes (last on main `KAZ_VAL_115`; the expiration branches add `KAZ_VAL_116` to `KAZ_VAL_119`) | existing | `J/apps/kazan/exception/ExceptionDomainKazanError.java` |
| `QuerySortRequest.toSort`, `toEntityPath` (embedded paths allowed) | existing | `J/dojo/dto/QuerySortRequest.java:100,154` |
| `TicketQueryRequest.getSortEntityClass` | existing | `T/dto/request/TicketQueryRequest.java:167` |
| Cross-board list sorted by request | existing | `T/service/impl/TicketQueryServiceImpl.java:288,330` |
| `AgentTokenExpiryAlertScheduler.alertEndingTokens` (daily cron, per-item try) | existing | `J/apps/kazan/agenttokenexpiry/scheduler/AgentTokenExpiryAlertScheduler.java:53` |
| `BusinessCalendar.SCHEDULER_ZONE_ID` | existing | `J/dojo/time/BusinessCalendar.java:60` |
| `AppleCredentialWarningServiceImpl.warnAdmins` (record then outbox) | existing | `J/shrine/device/service/impl/AppleCredentialWarningServiceImpl.java:66` |
| `AppleCredentialWarningRepository.insertIfAbsent` (ON CONFLICT) | existing | `J/shrine/device/repository/AppleCredentialWarningRepository.java:58` |
| `AppleCredentialWarning` entity, `AppleCredentialWarningMapper.toWarningEmail` | existing | `J/shrine/device/entity/AppleCredentialWarning.java:46`, `J/shrine/device/mapper/AppleCredentialWarningMapper.java:47` |
| `OrganizationMemberQueryService.findActiveHumanUserIdsByRoles` | existing | `J/shrine/organization/service/OrganizationMemberQueryService.java:181` |
| `OutboxEventType.ULAK_APPLE_CREDENTIAL_EMAIL`, `EmailTemplateType.APPLE_CREDENTIAL_ENDING` | existing | `J/connect/outbox/enums/OutboxEventType.java:39`, `J/connect/notification/enums/EmailTemplateType.java:34` |
| Email template | existing | `backend/src/main/resources/templates/apple-credential-ending.html` |
| Migrations: enum value alone, columns and checks, warning table | existing | `M/V1_2_195__Kazan_Add_Drill_Enum_Values.sql`, `M/V1_2_196__Kazan_Create_Runbooks_And_Ticket_Drills.sql`, `M/V1_2_234__Shrine_Create_Apple_Credential_Warnings.sql` |
| `AllTicketsVariant`, `PINNED_TICKET_TYPE`, `PREFERENCES_KEY`, baseline, default sort | existing | `F/features/all-tickets/hooks/use-all-tickets-page.ts:47,50,65,114,182` |
| Variant empty state and column toggles | existing | `F/features/all-tickets/components/all-tickets-view.tsx:26,37,61` |
| Create label per variant | existing | `F/features/all-tickets/components/all-tickets-toolbar.tsx:23` |
| Incidents page | existing | `F/app/[locale]/(dashboard)/incidents/page.tsx` |
| Sidebar operations rows (Vulnerabilities) | existing | `F/components/layout/kazan-nav-items.tsx:74-87` |
| `TICKET_KINDS`, `ticketKindOf`, `TICKET_KIND_FIELDS`, `ticketHoldsField` | existing | `F/features/tickets/lib/ticket-kind.ts:17,39,81,117` |
| `TicketDrillSection`, drill form mapping | existing | `F/features/tickets/components/ticket-drill-section.tsx:107`, `F/features/tickets/lib/ticket-drill-form.ts` |
| Drill type column | existing | `F/features/tickets/hooks/use-ticket-columns.tsx:88` |
| Ticket schemas (type list, `drill` on create and update) | existing | `F/features/tickets/schemas/index.ts:30,187,227` |
| Sidebar labels | existing | `F/locales/en.json:1113` (and `nl.json`, `tr.json`) |
| `TicketExpirationType` enum, `TicketExpiration` embeddable | new | modelled on `TicketDrillType`, `TicketDrill` |
| `TicketExpirationRequest`, `TicketExpirationResponse`, `TicketExpirationReminderResponse` | new | modelled on `TicketDrillRequest`, `TicketDrillResponse` |
| `TicketExpirationValidator` | new | modelled on `TicketDrillValidator` |
| `TicketExpirationService` + impl, `TicketExpirationListener` | new | modelled on `TicketDrillService`, `TicketDrillListener` |
| `T/scheduler/TicketExpirationReminderScheduler` | new | modelled on `AgentTokenExpiryAlertScheduler`; the ticket domain has no scheduler package yet, and the agent token package is a different domain |
| `T/entity/TicketExpirationReminder`, its repository and hand-written mapper | new | modelled on `AppleCredentialWarning`, its repository and mapper |
| `TicketExpirationConstant`, `TicketExpirationServiceLogConstant`, scheduler log constant | new | modelled on `TicketDrillServiceLogConstant`, `AgentTokenExpiryAlertConstant` |
| `templates/ticket-expiration-reminder.html` | new | modelled on `apple-credential-ending.html` |
| `F/app/[locale]/(dashboard)/expirations/page.tsx` | new | modelled on the Incidents page |
| `F/features/tickets/components/ticket-expiration-section.tsx`, `ticket-expiration-reminders.tsx`, `expiration-type-badge.tsx`; `F/features/tickets/lib/ticket-expiration-form.ts` | new | modelled on `ticket-drill-section.tsx`, `drill-type-badge.tsx`, `ticket-drill-form.ts` |
| `TicketController.getTicket` (GUEST), `TicketQueryServiceImpl.getTicket` (board VIEWER check) | existing | `T/controller/TicketController.java:156`, `T/service/impl/TicketQueryServiceImpl.java:146` |
| `TICKET_KEYS.comments`, `getTicketComments`, `useTicketComments`, route | existing | `F/features/tickets/hooks/query-keys.ts:25`, `F/features/tickets/api/index.ts:57`, `F/features/tickets/hooks/use-tickets.ts:186`, `F/lib/api-routes.ts:25` |
| `TicketExpirationRemindersResponse`, `TicketExpirationPlannedReminderResponse`, `TicketExpirationRecipientResponse`, `TicketExpirationReminderPlanner` | new | modelled on the comment list endpoint and `TicketDrillService` |
| CLI stdin convention | existing | `P/README.md:137` |
| `jsonStdin`, `readCreateObject`, `readUpdateObject`, `fieldHelp` | existing | `P/cmd/apps/kazan/compliance/record_input.go:18,28,46,64` |
| `newControlCreateCmd`, `newControlUpdateCmd` (stdin model) | existing | `P/cmd/apps/kazan/compliance/control_create.go:31`, `control_update.go:113` |
| Link flags that exclude their JSON key (`check`, `resolve`) | existing | `P/cmd/apps/kazan/runbook/links.go:60,96` |
| `apidocs.CheckKeys`, `Doc.Fields` | existing | `P/internal/dojo/apidocs/fields.go:14`, `schema.go:86` |
| `newCreateCmd`, `runCreate` (flag-only) | existing | `P/cmd/apps/kazan/ticket/create.go:57,99` |
| `newUpdateCmd`, `runUpdate` (flag-only) | existing | `P/cmd/apps/kazan/ticket/update.go:34,109` |
| `drillFlags`, `addDrillFlags`, `changed`, `changedInt` | existing | `P/cmd/apps/kazan/ticket/ticket.go:100,108,75,83` |
| `newGetCmd`; `newListCmd`, `newAllCmd`, `newMineCmd`, `addFilterFlags` | existing | `P/cmd/apps/kazan/ticket/get.go:9`; `list.go:27,71,104,145` |
| `NewCmd` (subcommand list) | existing | `P/cmd/apps/kazan/ticket/ticket.go:29` |
| `CreateInput`, `PrepareCreate`, `Create` | existing | `P/internal/apps/kazan/ticket/create.go:21,72,140` |
| `UpdateInput`, `PrepareUpdate`, `updatePlaybook`, `storedType`, `Update` | existing | `P/internal/apps/kazan/ticket/update.go:20,103,242,274,287` |
| `errDrillOnly`, `checkCreateDrill`, `mergeDrill` | existing | `P/internal/apps/kazan/ticket/drill.go:54,317,423` |
| `PrintDetails`, `printDrill` | existing | `P/internal/apps/kazan/ticket/get.go:26,117` |
| `Filters.localQuery` (sortBy, sortDirection), `PrintTable` | existing | `P/internal/apps/kazan/ticket/filter_build.go:38`, `table_print.go:18` |
| `compliance.ResolveAsset` (exact key filter or id) | existing | `P/internal/apps/kazan/compliance/asset.go:40` |
| `client.Ticket`, `TicketDetail`, `TicketDrillRequest`, `TicketCreateRequest`, `TicketUpdateRequest`; `GetTicket` | existing | `P/internal/dojo/client/ticket_models.go:45,90,139,154,187`; `ticket.go:84` |
| CLI tests with flags | existing | `P/cmd/apps/kazan/ticket/{ticket,drill,playbook,vulnerability,control}_test.go`, helpers `helpers_test.go:51,59` |
| Release notes from `git log` of `cli/oba` | existing | `.github/workflows/cli-oba-release.yml:204-248` |
| `P/internal/apps/kazan/ticket/input.go`, `expiration.go`, `reminders.go`; `P/cmd/apps/kazan/ticket/reminders.go` | new | modelled on `record_input.go`, `drill.go`, `get.go` |
| Full PUT, oba: `PackUpdateRequest` (`@NotBlank` name, `@NullOrNotBlank` description, null removes) | existing | `J/apps/skills/pack/dto/request/PackUpdateRequest.java:22-35`, `J/dojo/annotation/NullOrNotBlank.java:26`, `J/apps/skills/pack/mapper/PackMapper.java:51` |
| Ticket mappers in the mapper convention (lists `@NotNull`, `@Version` plus request version, named actions for small edits) | existing | `.agents/skills/backend-mapper/SKILL.md:19-20`, `references/mapper-migration.md:17,23` |
| `TicketUpdateRequest` (partial, `clear*` at :60,70,81,91,99) | existing | `T/dto/request/TicketUpdateRequest.java:29-145` |
| `TicketMapper.updateEntity` with `@BeanMapping(IGNORE)` | existing | `T/mapper/TicketMapper.java:281` |
| `TicketServiceImpl.updateTicket` (`!= null` branches, clear wins, status :522, DONE :355), playbook :930-958, links :1206-1244 | existing | `T/service/impl/TicketServiceImpl.java:339-560` |
| `TicketController` update, move, order | existing | `T/controller/TicketController.java:196,284,326` |
| Version precedent: `@Version`, request `long version`, `ensureVersion`, `KAZ_STA_041` (last `KAZ_STA_042`) | existing | `J/apps/kazan/compliance/entity/ComplianceControl.java:111`, `.../dto/request/ComplianceControlUpdateRequest.java:129-132`, `.../validator/ComplianceControlValidator.java:109`, `ExceptionDomainKazanError.java:323,326` |
| Status endpoint precedent | existing | `J/apps/kazan/compliance/controller/ComplianceControlController.java:362` |
| `TicketDetailResponse` (no version; ids and summaries the payload is built from) | existing | `T/dto/response/TicketDetailResponse.java:96,118,122,126,130,136,142,150,158` |
| Tests that build `TicketUpdateRequest` | existing | `backend/src/test/.../ticket/service/impl/TicketServiceImplUnitTest.java`, `...UnitAgentTest.java`, `...UnitIncidentPushTest.java` |
| Web update callers | existing | `F/features/tickets/hooks/use-ticket-form.ts:1406,1717,1777,1925`, `use-incident-close-guard.ts:50-51,77,94`, `useUpdateTicket` `use-tickets.ts:234` |
| Mobile update callers | existing | `frontend/apps/kazan-mobile/hooks/queries/ticketActions.ts:80`, `ticketMoves.ts:84,91,106,208`, `components/ticket/NewTicketScreen.tsx:173` |
| CLI read, lay over, send all | existing | `P/cmd/apps/kazan/compliance/control_update.go:12-23`, `P/internal/apps/kazan/compliance/control_update.go:25` |
| Ticket version migration and status endpoint (merged, commit 15cb088ec) | existing | `M/V1_2_237__Kazan_Add_Ticket_Version.sql` on origin/main |
| `TicketStatusUpdateRequest`, `F/features/tickets/lib/ticket-update-payload.ts`, mobile `lib/ticketUpdatePayload.ts` | new | the request modelled on the control status request (`ComplianceControlController.java:362`); oba has no payload builder yet, so the builders follow the rule in 4.9 |
| `T/mapper/TicketMapper.java` as a hand-written `@Component` (PR 2r) | new | replaces the MapStruct interface and `T/mapper/TicketEmbeddedMapper.java`, modelled on the explicit mapper reference of `backend-mapper` |

## 4. Technical design

### 4.1 Domain

Kazan ticket domain (`apps/kazan/ticket`). EXPIRATION is a `TicketType` value with an `@Embeddable TicketExpiration` on `Ticket`, and its logic lives in ticket classes named after the type, not in a package of its own (lessons in `handoffs/drills/`). The reminder record is a child table of the ticket, like `TicketAssignee`. It reads assets through `ComplianceAssetQueryService`, admins through `OrganizationMemberQueryService` and users through `UserQueryService`, and sends emails as outbox events (`OutboxEventService`).

### 4.2 Data model

`TicketType.EXPIRATION`, Javadoc: "A reminder ahead of an expiry that needs a renewal: a certificate, domain, credential, subscription, licence, contract or warranty. A failure that has already happened, such as a certificate that has expired in production, is an INCIDENT." The INCIDENT Javadoc gains the mirror sentence.

`TicketExpirationType` (new PostgreSQL enum `kazan_ticket_expiration_type_enum`), each value with a one-line Javadoc:

| Value | Covers | Why its own value |
|---|---|---|
| CERTIFICATE | TLS, code signing, Apple push, client certificates | the most common outage cause; renewal is technical |
| DOMAIN | domain registrations | a lapse takes down mail and web; registrar renewal |
| CREDENTIAL | API keys, client secrets, tokens, service passwords, SSH keys | rotation work, ISO 27001 A.8.24 key management |
| SUBSCRIPTION | SaaS and cloud plans billed per term | a commercial renewal with a supplier |
| LICENSE | software licences and support or maintenance terms | ends support or use rights, not a bill cycle |
| CONTRACT | supplier agreements, SLAs, insurance, certifications held | notice periods; ISO 27001 A.5.19-A.5.22 |
| WARRANTY | hardware warranty and vendor support end | drives a hardware replacement, not a renewal |
| OTHER | anything else with an end date | no type is forced on an odd case |

`TicketExpiration` (`@Embeddable`, all columns nullable, null on every non-EXPIRATION ticket):

| Field | Column | Type | Rule |
|---|---|---|---|
| type | `expiration_type` | enum above | required on EXPIRATION |
| expiresAt | `expires_at` | `Instant` / TIMESTAMPTZ | required on EXPIRATION; a picked day is the end of that day in the viewer's zone (date-time convention) |
| firstReminderDays | `expiration_first_reminder_days` | Integer | required on EXPIRATION, 1 to 365 |
| renewalMonths | `expiration_renewal_months` | Integer | null for one-off, else 1 to 120 |
| assetId | `expiration_asset_id` | UUID, plain id | optional; a compliance asset of the organization |
| previousTicketId | `expiration_previous_ticket_id` | UUID, `updatable = false` | set only when renewal opens the next ticket |

Reminder steps (constant `TicketExpirationConstant.REMINDER_STEP_DAYS = {0, 1, 7, 30}` plus the ticket's first reminder): the steps are `{firstReminderDays} ∪ {d in {30, 7, 1, 0} : d < firstReminderDays}`. The step due today is the smallest step `d` with `expiresAt <= now + d days`; only that step is sent, so a ticket created 10 days before expiry starts at the 30-day step and never back-fills 90.

`TicketExpirationReminder` (new entity, `kazan.ticket_expiration_reminders`, extends `BaseEntity`): `organizationId` UUID, `ticketId` UUID, `recipientId` UUID, `expiresAt` Instant (the expiry the email was about), `leadDays` int, `createdAt` as the sent moment. No JPA relation to `Ticket`; read by ticket id.

### 4.3 Migrations

1. `V1_2_240__Kazan_Add_Expiration_Enum_Values.sql`, alone in its file as V1_2_195 is: `kazan_ticket_type_enum` ADD VALUE `EXPIRATION`; `shrine_outbox_event_type_enum` ADD VALUE `KAZAN_TICKET_EXPIRATION_EMAIL`; `shrine_notification_email_template_type_enum` ADD VALUE `TICKET_EXPIRATION_REMINDER`.
2. `V1_2_241__Kazan_Create_Ticket_Expirations.sql`: create `kazan_ticket_expiration_type_enum` (8 values); on `kazan.tickets` add the six columns of 4.2 plus FK `expiration_asset_id` to `kazan.compliance_assets(id)` ON DELETE SET NULL and FK `expiration_previous_ticket_id` to `kazan.tickets(id)` ON DELETE SET NULL; checks: `tickets_expiration_type_ck` (type = EXPIRATION iff `expiration_type`, `expires_at` and `expiration_first_reminder_days` are all set), `tickets_expiration_first_reminder_days_ck` (1..365), `tickets_expiration_renewal_months_ck` (1..120), asset and previous ticket only on EXPIRATION; partial index `tickets_expiration_expires_at_idx` on `(expires_at) WHERE type = 'EXPIRATION' AND deleted = false AND status <> 'DONE'` for the daily job. Create `kazan.ticket_expiration_reminders`: `id` UUID PK, `organization_id` UUID NOT NULL FK organizations CASCADE, `ticket_id` UUID NOT NULL FK tickets CASCADE, `recipient_id` UUID NOT NULL FK users CASCADE, `expires_at` TIMESTAMPTZ NOT NULL, `lead_days` INTEGER NOT NULL CHECK >= 0, `created_at`, `updated_at`; unique `ticket_expiration_reminders_uk (ticket_id, expires_at, lead_days, recipient_id)`; indexes on `organization_id` and `recipient_id`.

Numbers checked against origin/main at `bc34a392e` (2026-12-21): the highest there is `V1_2_239__Shrine_Create_Entity_Mentions.sql`, after `V1_2_237__Kazan_Add_Ticket_Version.sql` and `V1_2_238__Skills_Add_Agent_Pull_Request_Review_Asks.sql`. The expiration branches still carry `V1_2_238__Kazan_Add_Expiration_Enum_Values.sql` and `V1_2_239__Kazan_Create_Ticket_Expirations.sql`, which collide with main and must be renamed to V1_2_240 and V1_2_241 (content unchanged) before PR 1 merges. Right before the merge, the migration engineer runs `git ls-tree --name-only origin/main backend/src/main/resources/db/migration/` again, renumbers if main moved on, and confirms how the drill check on `kazan.tickets` is phrased in V1_2_196, and phrases the expiration check the same way.

### 4.4 API contract

The existing ticket endpoints carry the new fields (create MEMBER, read GUEST, as today); one read endpoint is new, for the reminders.

`POST /kazan/boards/{boardId}/tickets` and `PUT .../{ticketId}` gain `TicketExpirationRequest expiration` (required for EXPIRATION and refused otherwise, on create and on the full-replacement update of 4.9 alike; an update replaces the stored expiration as a whole, and the same now holds for `drill`):

```java
record TicketExpirationRequest(
    @NotNull TicketExpirationType type,
    @NotNull Instant expiresAt,
    @NotNull @Min(1) @Max(365) Integer firstReminderDays,
    @Min(1) @Max(120) Integer renewalMonths,   // null: one-off
    UUID assetId) {}
```

Errors (422, `KAZ_VAL_116` to `KAZ_VAL_119` in this order): `VAL_TICKET_EXPIRATION_REQUIRED` (EXPIRATION without the `expiration` object), `VAL_TICKET_EXPIRATION_NOT_ALLOWED` (expiration details on another type, nothing else; message "Only an Expiration ticket takes expiration details."), `VAL_TICKET_EXPIRATION_ASSET_NOT_FOUND` (asset not in the organization), `VAL_TICKET_NOT_EXPIRATION` (reminders asked of another type). A type change into or out of EXPIRATION is no new code: `TicketValidator.ensureTicketKindUnchanged` (`TicketValidator.java:215`) extends `isKindChange` (:302) to EXPIRATION and answers the existing 422 `KAZ_VAL_115` (`VAL_TICKET_KIND_FIXED`), whose message becomes "A Drill, Incident or Expiration ticket keeps its type, and no other ticket becomes one. Create a new ticket of that type instead.", so every client handles one code for one refusal. The web and mobile apps show the server message of a 422 (no locale key exists for `KAZ_VAL_115`), so the message change is the only translation; the 422 description at `TicketController.java:213` names EXPIRATION. Bean validation failures answer 422 `GEN_VAL_001` as for every request (`GlobalExceptionHandler#handleMethodArgumentNotValidException`), with the field in `errorValues`: an `expiration` object that lacks `type`, `expiresAt` or `firstReminderDays`, or holds a value out of range, is 422 `GEN_VAL_001`, which tells it apart from the missing object (`KAZ_VAL_116`). Only a body Jackson cannot read (malformed JSON, a value of the wrong type such as a bare date for an instant) answers 400.

`GET .../{ticketId}` (`TicketDetailResponse`) gains `TicketExpirationResponse expiration`, null unless EXPIRATION: `type`, `expiresAt`, `firstReminderDays`, `renewalMonths`, `assetId`, `assetKey` and `assetName` (both null for a guest or a deleted asset; the key is what the CLI prints), `previousTicketId`, `previousTicketKey`, `nextTicketId`, `nextTicketKey`. The reminders are not in the detail.

`GET /kazan/boards/{boardId}/tickets/{ticketId}/expiration-reminders` (new, `TicketController`, `@RequiredUserAccess(GUEST)`, board VIEWER as `getTicket`): 200 with

```java
record TicketExpirationRemindersResponse(
    List<TicketExpirationReminderResponse> sent,          // recipientId, recipientName, leadDays, expiresAt, sentAt; newest first
    List<TicketExpirationPlannedReminderResponse> planned) {}
record TicketExpirationPlannedReminderResponse(
    int leadDays, Instant dueAt, List<TicketExpirationRecipientResponse> recipients) {} // soonest first; recipient: userId, firstName, lastName
```

`sent` holds every record of the ticket, also for an earlier expiry date (its `expiresAt` says which); `sentAt` is when the email was queued in the outbox. `planned` follows 4.2: with S the ticket's steps and c the step due now (none before the first lead), the candidates are S when there is no c, else the steps `d <= c`; each candidate with at least one current recipient (4.5) who has no record for (current `expiresAt`, d) is planned, with those recipients; `dueAt = expiresAt - d days`, and a `dueAt` in the past means the next daily run. A DONE or deleted ticket has `planned: []`. Errors: 404 `KAZ_NOT_001/002/004` as `getTicket`, 422 `VAL_TICKET_NOT_EXPIRATION`. The recipient record carries no email, so a guest reading it learns no address.

`GET /kazan/tickets` (`AllTicketListResponse`) and board lists (`TicketListResponse`) gain `expirationType` and `expiresAt`, null on other types. Sorting needs no change: `sortBy=expiration.expiresAt` resolves through `QuerySortRequest.toEntityPath` on `Ticket`, and the id tie-break keeps the order stable.

### 4.5 Service layer

- `TicketExpirationValidator` (`@Component`): `ensureExpirationDetailsMatchType(TicketType type, TicketExpirationRequest expiration, TicketExpiration stored)`, `ensureAssetUsable(UUID organizationId, TicketExpirationRequest expiration)` via `ComplianceAssetQueryService.getLinkableEntitiesByIds`. Called from `TicketServiceImpl.createTicket` and `updateTicket` beside the drill checks. It holds no type-change check: that stays in `TicketValidator.ensureTicketKindUnchanged`, called first in `updateTicket` (`TicketServiceImpl.java:382`), so a stored EXPIRATION or a requested EXPIRATION is refused there with `KAZ_VAL_115` before the expiration checks run.
- `TicketMapper`: the expiration response adds a lookup (asset, previous and next ticket) and a parameter to the detail mapping, so by the mapper convention (`mapper-migration.md`, "While both styles exist") `TicketMapper` is first rewritten in the explicit style, in PR 2r before PR 2 (assumption A15). The rewritten `TicketMapper` is a `@Component` class that absorbs `TicketEmbeddedMapper`, sets every response field by name through the records' `@Builder`, and reads what a response names itself: compliance, vulnerability and asset summaries through `TicketComplianceLinkReader.readLinks` (one batch, guest gate unchanged), agent runs through `AgentTicketRunReader`, the playbook and runbook through their query services, and the neighbouring drill and expiration tickets through read methods of `TicketDrillService` and `TicketExpirationService` (never `TicketRepository`; the implementer checks that no constructor cycle with `TicketQueryServiceImpl` arises). Public methods: `toDetailResponse(Ticket ticket, UUID readerId)` (the reader id is request context, as `toEntity` takes the organization id), `toListResponses`, `toAllTicketListResponses`, `toEntity`, `updateEntity`, and in PR 2 `toExpiration(TicketExpirationRequest)`, `updateExpiration(TicketExpiration, TicketExpirationRequest)` and a private `toExpirationResponse(Ticket, TicketComplianceLinksInternal)`; `expiration.type`/`expiration.expiresAt` onto both list responses. The services stop passing drill, expiration, playbook, agent runs and links in. As built, PR 2 instead adds a parameter to MapStruct `toDetailResponse` and a `default toExpirationResponse(TicketExpiration, Ticket, Ticket, TicketComplianceLinksInternal)`, which this replaces.
- `TicketExpirationService`:

```java
List<UUID> findTicketIdsDueForReminder(Instant now);           // @Transactional(readOnly = true)
int remindTicket(UUID ticketId, Instant now);                   // @Transactional, returns emails written
void completeExpirationTicket(UUID organizationId, UUID ticketId, UUID actorId); // @Transactional
TicketExpirationRemindersResponse getReminders(User user, UUID organizationId, UUID boardId, UUID ticketId); // readOnly
```

- `TicketExpirationReminderPlanner` (`@Component`, no I/O): `steps(TicketExpiration)`, `dueStep(TicketExpiration, Instant now)` and `planned(TicketExpiration, Instant now, recipients, sent records)`, so the job and the read share one rule. Recipients come from one private `resolveRecipients(Ticket)` in the service, used by the job and by `getReminders` alike: the human assignees and reviewers (agents and deleted users skipped, each person once, assignees first), kept only when `AppAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, ids)` returns them, which needs an ACTIVE, not deleted membership of an ACTIVE organization plus Kazan access. A removed member keeps the assignee row (`removeMember` leaves it), so this filter is what stops their emails. When none remains, the fallback is `OrganizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId, {OWNER, ADMIN})`.
- `getReminders`: board access as `TicketQueryServiceImpl.getTicket`, ticket exists, type EXPIRATION else `VAL_TICKET_NOT_EXPIRATION`; reads the records by ticket id and names the people through `UserQueryService` in one batch; planned from the planner. Nothing is written.
- `remindTicket`: reload the ticket; return 0 if it is DONE, deleted or no longer EXPIRATION; select today's step (4.2), return 0 if none; recipients from `resolveRecipients`; per recipient `insertIfAbsent(organizationId, ticketId, recipientId, expiresAt, leadDays)` and, only when a row was inserted, one outbox email (`KAZAN_TICKET_EXPIRATION_EMAIL`, template `TICKET_EXPIRATION_REMINDER`: ticket key and title, expiration type, expiry in UTC with the date, days left, link to the ticket page `{kazan.web-url}/board/{boardSlug}/ticket/{key}`, where `kazan.web-url` comes from `KazanWebProperties`, bound from the `KAZAN_WEB_URL` environment value of each deployment with `https://kazan.korur.com` as the default, a trailing slash dropped). Row and email commit together, so a failed outbox write is retried the next day.
- `TicketExpirationReminderScheduler.remindDueTickets()`: `@Scheduled(cron = TicketExpirationConstant.RUN_CRON = "0 0 7 * * *", zone = BusinessCalendar.SCHEDULER_ZONE_ID)`; reads ids, calls `remindTicket` per ticket in its own transaction, catches `RuntimeException` per ticket with `rule-10-no-op -- reason:` and an error log, as `AgentTokenExpiryAlertScheduler` does; logs counts at the end.
- `TicketExpirationListener.onTicketMovedToDone(TicketMovedToDoneEvent)`: `@EventListener`, same transaction, hands to `completeExpirationTicket`, which returns at once for another type or a one-off and otherwise opens the next ticket as US-5 says, through the same creation path `TicketDrillService.openNextDrillTicket` uses.
- Logging through `LoggingService` with log constants; ids and counts only, never email addresses.

### 4.6 Client

Kazan web only (`F/`). No bespoke view: the Expirations page is the cross-board list and kanban pinned to EXPIRATION.

- `use-all-tickets-page.ts`: `AllTicketsVariant` adds `"expirations"`; `PINNED_TICKET_TYPE.expirations = TicketType.EXPIRATION`; `PREFERENCES_KEY.expirations = "expirations"`; baseline without a saved set `{ statuses: OPEN_STATUSES }`; `ticketParams.sortBy` falls back to `"expiration.expiresAt"` and `sortDirection` to `"asc"` for this variant (a `DEFAULT_SORT` record per variant replaces the inline `"createdAt"`/`"desc"`), so a sort the user picks in the URL still wins. Filter panel: type hidden, reporter shown, as for Drills.
- `app/[locale]/(dashboard)/expirations/page.tsx`: copy of the Incidents page with `variant="expirations"`, metadata from `sidebar.expirations`. No access gate (assumption A5).
- `kazan-nav-items.tsx`: row `expirations` right after the `vulnerabilities` row, `href="/expirations"`, icon `CalendarClock` from `lucide-react`, shown to every member as Incidents is.
- `all-tickets-view.tsx` and `all-tickets-toolbar.tsx`: empty state and Create label for the variant (`expirationsPage.emptyTitle`, `.emptyDescription`, `.create`); column toggles get `showExpiration`.
- `use-ticket-columns.tsx`: with `showExpiration`, columns `expirationType` (badge) and `expiresAt` (the date in the viewer's zone, "expired" in red once past) after Type, modelled on the drill type column.
- `ticket-kind.ts`: kind `expiration` with `TICKET_KIND_TYPE.expiration = EXPIRATION`; fields create `["board", "assignees", "reviewers", "expiration", "priority"]`, editAdds `["status", "placement", "labels", "control"]`; `ticketHoldsField("expiration")` is `!!ticket.expiration`. `GENERIC_TICKET_TYPES` then excludes EXPIRATION by itself.
- `schemas/index.ts`: `EXPIRATION` in the type list; `TicketExpirationTypeSchema`; `ticketExpirationRequestSchema` and response schema mirroring 4.4; form fields `expirationType` (required), `expirationExpiresOn` (picked day, required), `expirationFirstReminderDays` (int 1 to 365, default 90), `expirationRenewalMonths` (empty or int 1 to 120), `expirationAssetId` (optional). Limits as exported constants equal to the server's.
- `ticket-expiration-form.ts`: form values to and from `TicketExpirationRequest`; the picked day becomes the end of that day in the viewer's zone as a UTC ISO instant.
- `ticket-expiration-section.tsx`: the form section (type select, date picker, two number inputs, asset select through `F/features/compliance/hooks/use-asset-picker.ts`); `ticket-expiration-reminders.tsx`: in the detail, "Sent" (name, "90 days before" style step, sent date, or "No reminders sent yet") and "Planned" (step, due date in the viewer's zone, recipient names, or "Nothing planned"), from `useTicketExpirationReminders(boardId, ticketId)` over `getTicketExpirationReminders` and `API_ROUTES.tickets.expirationReminders`, key `TICKET_KEYS.expirationReminders(boardId, ticketId)` under `TICKET_KEYS.all`, modelled on the comments query; previous and next ticket links.
- Cache: every ticket mutation ends in `invalidateRelatedQueries`, which sweeps `["tickets"]` (`F/hooks/invalidate-related-queries.ts:31`) and so covers the new reminders key, so planned recipients follow an assignee change; nothing else new.
- i18n in `en.json`, `nl.json`, `tr.json`: `sidebar.expirations`, `expirationsPage.*`, `ticket.expiration.*` (field labels, the eight type names, errors for the three new codes), `ticket.table.expirationType`, `ticket.table.expiresAt`.

### 4.7 Later layers

- L1 In-app reminder: once `shrine.inbox_notifications` exists (spec `docs/plans/in-app-notifications/SPEC.md`), `remindTicket` also writes an inbox item per recipient.
- L2 Supplier link: `expiration_supplier_id` to `otak.relations` for a subscription or contract without an asset.
- L3 Server filter on expiration type (`expirationTypes` on `TicketQueryRequest`) and an "expires within" filter.
- L4 Lapse to incident: on the expired step, offer (not force) opening an INCIDENT linked to the ticket.
- L5 Agent token expiry: `AgentTokenExpiryAlertScheduler` opens an INCIDENT 30 days ahead; by the boundary above it should open an EXPIRATION ticket instead.

### 4.8 CLI

Go, `P/`. Pull requests C1a (shared input), C1b (`ticket create`) and C2 (`ticket update`) move to the stdin convention (`P/README.md:137`) with no expiration in them; C3a and C3b add expirations and reminders. C1a to C2 ship in the same `oba-cli/v*` release (4.8.5).

#### 4.8.1 Ticket create and update from stdin (C1a, C1b, C2)

The object's keys are the API's: `TicketCreateRequest` or `TicketUpdateRequest`, nested `drill` (`TicketDrillRequest`) and, from C3a, `expiration` (`TicketExpirationRequest`), all read with `Doc.Fields` and checked with `apidocs.CheckKeys` at both levels. `--help` appends the live fields of the three schemas through a `fieldHelp` like `record_input.go:64`. Agents pass a quoted heredoc, people a file, as the control help says.

Flags kept, each a README "link to another record" resolved before the call, excluding its JSON key in the same run ("give the control either as --control or as controlId, not both") and refusing an empty value:

| Flag | Becomes | Why a flag |
|---|---|---|
| `--assignee`, `--reviewer` | `assigneeIds`, `reviewerIds` | people by email or agent name, resolved |
| `--milestone` | `milestoneId` | milestone by name on the board |
| `--control`, `--vulnerability` | `controlId`, `vulnerabilityId` | record by key, exact filter |
| `--playbook` | `playbookId` (INCIDENT) or `drill.playbookId` (DRILL) | key, and the ticket type picks the target |
| `--runbook` | `drill.runbookId` | runbook by key |
| `--parent` | `parentTicketId` | ticket by key, which also picks the board |
| `--sprint` (create) | `sprintId` | sprint by name, or `sprint` for the running one |
| `--attach` (create) | files after the create | a local file, README `--file` class |
| `--asset` (C3a) | `expiration.assetId` | asset by key, as `runbook --asset` |

Removed (cobra then answers `unknown flag`): `--title`, `--type`, `--priority`, `--status`, `--mission-rank` (`missionRank`), `--description`, `--label` (`labelIds`), `--project` (`projectId`), `--backlog` on create (`backlogId`), `--story-points` (`weight`), `--percentage`, `--due-date` (`dueDate`), `--rca`, `--lessons-learned` (`lessonsLearned`), `--drill-type` (`drill.type`), `--interval-months` (`drill.intervalMonths`, null for one-off), `--hypothesis`, `--chaos-scope` (`drill.scope`), `--allowed-faults`, `--abort-conditions`, `--rollback`, `--clear-control`, `--clear-vulnerability`, `--clear-playbook` and the `--milestone ""` and `--parent ""` detaches (the API drops its `clear*` keys in 4.9; `"controlId": null` and the like clear). The hidden `--sprint` and `--backlog` of `update` stay as the pointer to `ticket move`. Values are sent as read: `dueDate` and `expiresAt` are RFC 3339 instants, a bare `YYYY-MM-DD` is the API's 400.

Checks before any call, kept from today with messages that name keys: create needs `title`, `type`, `priority`, `status`, `missionRank`; `type`, `priority`, `status`, `missionRank` match the existing lists exactly (`TASK` refused with "TASK is now FEATURE"); `sprintId` or `--sprint` with a parent is `ErrParentPlacement`; the drill rules of `checkCreateDrill` and `DrillInput.check` run on the object's `drill`; the playbook target follows `updatePlaybook` (by `type`, else a `drill` key, else the stored type). `update` reads the detail (`GetTicket`), builds the full `TicketUpdateRequest` from it (ids from the summaries, `version`), lays the top-level keys over it and the `drill` keys over the stored drill through `mergeDrill`, resolves the link flags into it and sends every field, as `control update` does (`P/cmd/apps/kazan/compliance/control_update.go:12-23`); a null key clears; when the merged request equals the read one nothing is sent and it prints `terminal.ErrNothingToUpdate`; a 409 prints that the ticket changed meanwhile and to run the command again. The help says this in the control help's words. Output and `--json` stay as they are.

Code: new `P/internal/apps/kazan/ticket/input.go` (read, key check at both levels, link flag exclusion, typed decode for the checks, and `fullUpdateRequest(client.TicketDetail) client.TicketUpdateRequest` with `client.TicketUpdateRequest` rewritten to the full shape without `omitempty` on clearable fields); `CreateInput` and `UpdateInput` shrink to the link flags plus the object; `drill.go` messages name keys; `cmd/apps/kazan/ticket/ticket.go` loses `drillFlags`, `addDrillFlags` and `changedInt` and gains `linkFlags` like `runbook/links.go`.

#### 4.8.2 Expirations (C3a)

- Create with `"type": "EXPIRATION"` needs `expiration` with `type` (eight values), `expiresAt` (RFC 3339 with `Z` or an offset) and `firstReminderDays` (1 to 365); `renewalMonths` is absent, null or 1 to 120. Limits are constants equal to the server's. `expiration` or `--asset` on another type, and on update a `type` into or out of EXPIRATION, is refused before any call (type from the object, else `storedType`).
- Update lays `expiration` keys over the stored expiration (new `mergeExpiration`, on the detail C2 already reads) inside the full request; `renewalMonths: null` makes it one-off, `assetId: null` unlinks.
- `--asset <key|id>` resolves through `compliance.ResolveAsset` (exact key filter, exit 2 when none), go-convention.
- `client`: `TicketExpirationRequest`, `TicketExpiration` on `TicketDetail`, `ExpirationType` and `ExpiresAt` on `Ticket`.
- `get`: `printExpiration` after `printDrill`: `Expiration Type`, `Expires` (local time with offset, ` (expired)` once past), `First Reminder` (`90 days before`), `Renewal` (`every 12 months` or `one-off`), `Asset` (key and name, else the id), `Previous Expiration`, `Next Expiration`.
- `list`, `all`, `mine`: in `Filters.localQuery`, types exactly `[EXPIRATION]` and no `--sort-by` sets `sortBy=expiration.expiresAt` and `sortDirection=ASC` (a given `--sort-dir` wins); `PrintTable` adds `EXPIRES` (local date, `expired`) for that filter. The sort is the request's, no entity field.

#### 4.8.3 Reminders (C3b)

`oba kazan ticket reminders <ticket>`: new `P/cmd/apps/kazan/ticket/reminders.go`, `P/internal/apps/kazan/ticket/reminders.go`, `client.GetTicketExpirationReminders(boardID, ticketID)`, added in `NewCmd`. Placement: under `ticket` beside `get`, because an expiration is a ticket type, the drill commands live under `ticket` and no per-type group exists. A key lookup that shows another type is refused before the call (`ticket OPS-42 is a BUG; only an EXPIRATION ticket has reminders`); an id goes to the API, whose 422 is explained. Prints `Sent` (`SENT AT  STEP  RECIPIENT  FOR EXPIRY`) and `Planned` (`DUE  STEP  RECIPIENTS`, `next run` for a past due moment), local zone, cells through `cell`, or `No reminders sent yet.` and `Nothing planned.`; `--json` prints the endpoint's data.

#### 4.8.4 Callers changed in the same pull request

C1b and C2: help texts (`create.go:17`, `update.go:12`); `P/README.md` sections "Kazan incident playbooks" (1086) and "Kazan drill tickets" (1099) as heredocs, plus a short "Kazan tickets" section on the kept flags; the five test files; `F/app/[locale]/(dashboard)/(account)/settings/cli/page.tsx:24,26`. C3a and C3b: README section "Kazan expiration tickets". No script or doc elsewhere calls these commands. Recorded commands in `P/internal/apps/skills/capture/testdata/` and `frontend/apps/skills/fixtures/runs/*/events.jsonl` are data and stay.

Skills-delivered, not editable in place: `.agents/skills/kazan/SKILL.md` (delivered as `.skills/versions/14/.agents/skills/kazan/SKILL.md`, lines 86-87, 163-172, 266, 274-302) needs an `oba skills propose` change that lands with the release; no other delivered file names these flags.

#### 4.8.5 Release note

The next tag after `oba-cli/v0.29.0` carries C1a to C2 together; no tag is cut between them. Notes come from the commit subjects under `cli/oba`, so C1b and C2 use `feat(oba)!:` with a `BREAKING CHANGE:` body, and the release body opens with: "Breaking: `oba kazan ticket create` and `update` take the ticket as one JSON object on stdin. The field flags are removed; `--assignee`, `--reviewer`, `--milestone`, `--control`, `--vulnerability`, `--playbook`, `--runbook`, `--parent`, `--sprint` and `--attach` stay. Dates are RFC 3339 instants. `update` now reads the ticket and sends it whole with its version; older CLI versions can no longer update tickets."

### 4.9 Ticket update as a full replacement (PRs 0a to 0d)

Pattern: `PackUpdateRequest.java:22-35` (required fields `@NotBlank`, optional ones `@NullOrNotBlank` from `J/dojo/annotation/NullOrNotBlank.java:26`, null removes the value); the update request mirrors the create request. The mapper convention already names tickets for this move (`backend-mapper/references/mapper-migration.md:17,23`). Breaking for every client, so backend, web and mobile land in PRs 0a to 0d with no release tag between them, before PR 2.

`TicketUpdateRequest` (rewritten): `title` `@NotBlank @Size(255)`; `type`, `status`, `priority`, `missionRank` `@NotNull`; `description`, `rca`, `lessonsLearned` `@NullOrNotBlank @Size(10000)`; `percentage` `@NotNull @Min(0) @Max(100) Integer` (the column is `int NOT NULL`, so it has no empty state; clients copy it from the detail); `projectId`, `milestoneId`, `controlId`, `vulnerabilityId`, `playbookId`, `parentTicketId`, `weight`, `dueDate` nullable, null clears; `assigneeIds`, `reviewerIds`, `labelIds` `@NotNull List<UUID>`, `[]` clears; `@Valid TicketDrillRequest drill` and, from PR 2, `@Valid TicketExpirationRequest expiration`, each required for its type and refused on any other (422, existing drill codes and 4.4); `long version` (missing or null is 422 `GEN_VAL_001`, as `ComplianceControlUpdateRequest.java:129-132`). Removed: `clearMilestone`, `clearControl`, `clearVulnerability`, `clearPlaybook`, `clearParent`. Sprint and backlog stay on `move`.

```java
record TicketStatusUpdateRequest(@NotNull TicketStatus status) {}   // new, PUT .../{ticketId}/status
```

Data: `Ticket` gains `@Version private long version` (column `version BIGINT NOT NULL DEFAULT 0`, migration `V1_2_237__Kazan_Add_Ticket_Version.sql`, merged on main). `TicketDetailResponse` gains `long version`. New error `STA_TICKET_VERSION_OUTDATED("KAZ_STA_043", "The ticket was changed meanwhile; reload it and apply your change again.")`, 409, as `KAZ_STA_041`.

Service, `TicketServiceImpl`:
- `updateTicket`: load, `TicketValidator.ensureVersion(ticket, request.version())` (new, as `ComplianceControlValidator.java:109`), then every field is written as given: `TicketMapper.updateEntity` loses its `@BeanMapping(IGNORE)` (`TicketMapper.java:281`), `updateEntity` maps `percentage` as given with no `defaultValue` (as built on PR #542 it maps null to 0 through `@Mapping(source = "percentage", target = "percentage", defaultValue = "0")`, which this replaces), the `!= null` and `clear*` branches of :408-520 and :931-958 and the link helpers of :1206-1244 set or clear the relation from the id, and assignee, reviewer and label sets are synced to the lists. Status goes through one private `applyStatusChange(ticket, target, actor)` that holds today's status and DONE logic (:355, :522).
- Checks fire only on change, since every save resends unchanged values (oba has no change-only check to copy, so this is the rule): a control, vulnerability, playbook, milestone or parent is validated only when its id differs from the stored one; notifications and the activity text (`changesText` :991) only for real differences, so a resend of the same ticket writes nothing but the version.
- `updateTicketStatus(user, organizationId, boardId, ticketId, TicketStatusUpdateRequest)` (new, `@Transactional`): board MEMBER access as `updateTicket`, then `applyStatusChange`; no version, like move and order, because a status drag must not fail on an unrelated edit. `TicketController` gains `@PutMapping("/{ticketId}/status")`, `@RequiredUserAccess(MEMBER)`, as `ComplianceControlController.java:362`.

Web (`F/`): new `lib/ticket-update-payload.ts` `toTicketUpdateRequest(detail: TicketDetail, changes: Partial<TicketUpdateRequest>): TicketUpdateRequest`, seeded from every field of the detail (ids from its summaries, `version` included) and then overridden by the caller's fields, where a field the caller sets to null stays null (oba has no such builder yet, so this is the rule); `updateTicketSchema` mirrors the request (no `clear*`, `version`). Callers: `use-ticket-form.ts:1717` form save and `:1406` description after upload and `:1925` sub-ticket title send the full payload; `:1777` status after a move and `use-incident-close-guard.ts:77` (kanban, list, sub-ticket toggle) call new `updateTicketStatus` (`API_ROUTES.tickets.status`, hook `useUpdateTicketStatus` beside `useUpdateTicket` `use-tickets.ts:234`, same optimistic rollback and toast); `:94` incident close sends the full payload from the detail its dialog loads. `useUpdateTicket` maps 409 to the toast `ticket.errors.versionOutdated` and invalidates the detail.

Mobile (`frontend/apps/kazan-mobile`): same helper in `lib/ticketUpdatePayload.ts`; `ticketActions.ts:80` and `NewTicketScreen.tsx:173` send the full payload; the status writes in `ticketMoves.ts:84,91,106,208` use the status route when they change only the status, else the full payload; the assignee, label and description sheets go through `ticketActions`. 409 shows an alert and refetches.

CLI: `ticket update` (C2) reads the detail, builds the full request, lays the object's keys over it and sends it with the read version (4.8.1). An installed CLI older than that release fails on update with 422 (`GEN_VAL_001`, the required fields and `version` it does not send) until upgraded, which the release note says.

## 5. Access control

| Operation | Roles | Backend | Client |
|---|---|---|---|
| Create, update, move, delete an EXPIRATION ticket | MEMBER, ADMIN, OWNER | existing `@RequiredUserAccess(MEMBER)` on `TicketController` | Create button and form as for other tickets |
| Change only a ticket's status (`PUT .../{ticketId}/status`) | MEMBER, ADMIN, OWNER | new handler with `@RequiredUserAccess(MEMBER)` and board access as `updateTicket`; added to the access coverage test | kanban, list and toggles |
| Read list, detail, reminders | GUEST and up | existing `@RequiredUserAccess(GUEST)` on list and detail | page and sidebar row open to all, as Incidents |
| Read the linked asset's name | MEMBER and up | `assetName` left null for a guest, as `TicketComplianceLinkReader` does for controls | asset field hidden when null |
| Link an asset | MEMBER and up | `TicketExpirationValidator.ensureAssetUsable` in the caller's organization | asset picker |
| Read one ticket's sent and planned reminders | GUEST and up, board VIEWER | new endpoint, `@RequiredUserAccess(GUEST)` plus `verifyBoardAccess(..., VIEWER)` as `getTicket`; recipients carry no email | detail panel; `oba kazan ticket reminders` |
| Send reminders | system job | no endpoint; scheduler only | none |
| CLI create, update, list, get, reminders | as the endpoints they call | no CLI-side role check; the API decides | the CLI only checks shape and type before the call |

Tenancy: every query is scoped by organization (`X-Organization-ID` on endpoints, the organization of the ticket's board in the job); the asset must belong to the ticket's organization; reminders carry `organization_id`, and the reminders endpoint reads only the records of a ticket the caller's board access reaches.

## 6. Integration points

Compliance assets (read through `ComplianceAssetQueryService`, FK with SET NULL on delete); organization members and users (recipients); the outbox and Microsoft Graph mail (`connect/outbox`, `connect/notification`) for email delivery, with its existing retry; Kazan agent flow unchanged (an EXPIRATION ticket runs the standard plan, build and review); the oba CLI calls the same ticket endpoints and the reminders endpoint, and the Skills `kazan` skill documents it. No external service is added.

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| B1 | database-migration-engineer | backend | `V1_2_237__Kazan_Add_Ticket_Version.sql` (merged) | `M/` | - | 15 | 0a |
| B2 | coding-engineer | backend | `Ticket.version`, full `TicketUpdateRequest`, `TicketStatusUpdateRequest`, `ensureVersion`, `KAZ_STA_043`, mapper without IGNORE, `updateTicket` rewrite with change-only checks, `applyStatusChange`, `updateTicketStatus`, controller handler, detail `version`, log constants | `T/entity`, `T/dto`, `T/validator`, `T/mapper`, `TicketServiceImpl`, `TicketController`, `ExceptionDomainKazanError` | B1 | 400 | 0a |
| B3 | full-stack-test-engineer | backend | Convert the three unit test files to the full request | `TicketServiceImplUnit*Test.java` | B2 | 150 | 0a |
| B4 | full-stack-test-engineer | backend | Null clears each optional field, `[]` clears lists, missing required 422, stale version 409, resend writes nothing but the version, status endpoint (DONE event, MEMBER, GUEST 403), access coverage | mirrored test folders | B2 | 300 | 0b |
| B5 | coding-engineer | frontend | `ticket-update-payload.ts`, `updateTicketSchema`, status route, API function and hook, the six web callers, 409 toast, i18n | `F/features/tickets`, `F/lib/api-routes.ts`, `F/locales` | B2 | 280 | 0c |
| B6 | full-stack-test-engineer | frontend | Payload builder (every field from the detail, overrides, nulls), status hook rollback, 409 toast | `*.test.ts(x)` beside the files | B5 | 180 | 0c |
| B7 | coding-engineer | mobile | `ticketUpdatePayload.ts`, `apiRoutes.ts` status route, `ticketActions.ts`, `ticketMoves.ts`, `NewTicketScreen.tsx`, 409 alert | `frontend/apps/kazan-mobile/lib`, `hooks/queries`, `components/ticket` | B2 | 230 | 0d |
| B8 | full-stack-test-engineer | mobile | Payload builder and status route tests | beside the files | B7 | 120 | 0d |
| 1 | database-migration-engineer | backend | Two migrations of 4.3 | `M/V1_2_240__…`, `M/V1_2_241__…` | - | 120 | 1 |
| 2 | coding-engineer | backend | `TicketType.EXPIRATION`, `TicketExpirationType`, `TicketExpiration`, field on `Ticket`, constants | `T/enums`, `T/entity`, `T/constant` | 1 | 150 | 1 |
| 3 | full-stack-test-engineer | backend | Repository IT: checks accept a valid EXPIRATION row, refuse partial details and details on another type | `T/repository` IT | 2 | 120 | 1 |
| 4r | coding-engineer | backend | Explicit `TicketMapper` (`@Component`, absorbs `TicketEmbeddedMapper`), `@Builder` on the ticket response records, services call `toDetailResponse(ticket, readerId)` and the list methods without passed-in lookups; no behaviour change | `T/mapper`, `T/dto/response`, `TicketServiceImpl`, `TicketQueryServiceImpl` | B2 | 450 | 2r |
| 4r-t | full-stack-test-engineer | backend | Mapper unit tests filling and asserting every field (detail, list, all-ticket list, create, update, guest without summaries), list query count test | mirrored test folders | 4r | 400 | 2r |
| 4 | coding-engineer | backend | Request and response DTOs (with `assetKey`), list fields, `TicketExpirationValidator`, error codes, mapper methods, create and update wiring; `TicketValidator.isKindChange` covers EXPIRATION and the `KAZ_VAL_115` message and 422 description name it | `T/dto`, `T/validator` (incl. `TicketValidator.java`), `T/mapper`, `TicketServiceImpl`, `TicketController`, `ExceptionDomainKazanError` | 2 | 310 | 2 |
| 5 | full-stack-test-engineer | backend | Validator and mapper unit tests, create and update controller tests, `KAZ_VAL_115` tests for EXPIRATION to BUG, FEATURE to EXPIRATION and DRILL to EXPIRATION beside `TicketDrillIT.java:398,416` | mirrored test folders | 4 | 220 | 2 |
| 6 | coding-engineer | backend | `TicketExpirationReminder` entity, repository with `insertIfAbsent`, hand-written mapper, `TicketExpirationReminderPlanner` (steps, due step), `resolveRecipients`, `remindTicket`, outbox and template enum values | `T/entity`, `T/repository`, `T/mapper`, `T/service`, outbox and email enums | 4 | 340 | 3 |
| 7 | full-stack-test-engineer | backend | Planner step tests, `remindTicket` unit tests (recipients, an assignee without Kazan access or with a removed membership gets no email, fallback when none remains, once only, changed expiry), repository IT for the unique key | mirrored test folders | 6 | 250 | 3 |
| 8 | coding-engineer | backend | Scheduler, email template | `T/scheduler`, `templates/` | 6 | 130 | 4 |
| 9 | coding-engineer | backend | `TicketExpirationListener`, `completeExpirationTicket`, previous and next in the detail | `T/listener`, `T/service` | 4 | 150 | 4 |
| 10 | full-stack-test-engineer | backend | Scheduler test (one failure does not stop the rest), renewal tests, detail mapper test | mirrored test folders | 8, 9 | 240 | 4 |
| 11 | coding-engineer | backend | Reminders endpoint: controller method, `getReminders`, `planned` in the planner, three response records, log and response constants | `TicketController`, `T/service`, `T/dto/response` | 6 | 230 | 4b |
| 12 | full-stack-test-engineer | backend | Planner `planned` tests (skipped steps, new recipient on a sent step, a removed assignee not planned, DONE), `getReminders` unit tests, controller test (GUEST 200, other type 422, other board 404), access coverage | mirrored test folders | 11 | 260 | 4b |
| 13 | coding-engineer | frontend | Schemas, `ticket-kind.ts`, `ticket-expiration-form.ts`, `ticket-expiration-section.tsx`, form wiring, form i18n | `F/features/tickets`, `F/locales` | 4 | 380 | 5 |
| 14 | full-stack-test-engineer | frontend | Form mapping tests (end of day in zone, empty interval), kind field profile tests, section test | `*.test.ts(x)` beside the files | 13 | 160 | 5 |
| 15 | coding-engineer | frontend | Variant `expirations` with default sort, page, sidebar row, view and toolbar, columns, badge, reminders route, API function, key, hook, Sent and Planned panel, page i18n | `F/features/all-tickets`, `F/app/.../expirations`, `F/components/layout`, `F/features/tickets`, `F/lib/api-routes.ts` | 11, 13 | 330 | 6 |
| 16 | full-stack-test-engineer | frontend | Variant default sort and URL override, nav order, reminders panel (empty, sent, planned), columns | `use-all-tickets-page.test.ts`, `kazan-menu.test.tsx`, component tests | 15 | 200 | 6 |
| 17 | coding-engineer | cli | `input.go`: stdin read, key check at both levels from the live schemas, `linkFlags` with key exclusion, typed decode for the checks; `fieldHelp` for tickets | `P/internal/apps/kazan/ticket/input.go`, `P/cmd/apps/kazan/ticket/ticket.go`, `P/internal/dojo/client/ticket_models.go` | - | 230 | C1a |
| 18 | full-stack-test-engineer | cli | `input.go` unit tests (unknown nested key with suggestion, link flag beside key, empty flag, terminal stdin, `fullUpdateRequest` from a detail) | `P/internal/apps/kazan/ticket/input_test.go` | 17 | 180 | C1a |
| 19 | coding-engineer | cli | `ticket create` on `input.go`: remove the field flags, drill messages by key, create help, README tickets section and create examples, settings page create example | `P/cmd/apps/kazan/ticket/create.go`, `P/internal/apps/kazan/ticket/create.go`, `drill.go`, `P/README.md`, `F/.../settings/cli/page.tsx` | 17 | 320 | C1b |
| 20 | full-stack-test-engineer | cli | Create cases on stdin in the five test files: removed flag unknown, required and enum refusals, drill refusals before any call, `--help` fields | `P/cmd/apps/kazan/ticket/*_test.go` | 19 | 240 | C1b |
| 21 | coding-engineer | cli | `ticket update` on `input.go`: read the detail, lay keys over the full request, send with version, 409 message, remove the field and clear flags, playbook routing, drill merge, update help, README update examples, settings page update example | `P/cmd/apps/kazan/ticket/update.go`, `P/internal/apps/kazan/ticket/update.go`, `drill.go`, `ticket.go`, `P/README.md` | 19, B2 | 300 | C2 |
| 22 | full-stack-test-engineer | cli | Update cases on stdin: full body sent with read version, null clears, nothing changed sends nothing, 409 message, drill merge, playbook by stored type, removed flags | `P/cmd/apps/kazan/ticket/*_test.go` | 21 | 260 | C2 |
| 23 | coding-engineer | cli | `expiration` checks and merge, `--asset`, client types, `printExpiration`, list default sort and EXPIRES column, README expiration section | `P/internal/apps/kazan/ticket`, `P/internal/dojo/client`, `P/cmd/apps/kazan/ticket`, `P/README.md` | 4, 21 | 280 | C3a |
| 24 | full-stack-test-engineer | cli | Expiration refusals before any call, asset exit 2, merge on update, `get` lines, list query and column | `P/cmd/apps/kazan/ticket/expiration_test.go` | 23 | 240 | C3a |
| 25 | coding-engineer | cli | `ticket reminders`: client call, command, tables, other-type refusal, README lines | `P/cmd/apps/kazan/ticket/reminders.go`, `P/internal/apps/kazan/ticket/reminders.go`, `P/internal/dojo/client/ticket.go`, `P/README.md` | 11, 23 | 160 | C3b |
| 26 | full-stack-test-engineer | cli | Reminders tables (empty, sent, planned, past due), refusal by key lookup, API 422 explained, `--json` | `P/cmd/apps/kazan/ticket/reminders_test.go` | 25 | 140 | C3b |

PR totals (counted lines include the removed flag code and every converted test line; the pr-size-limit action excludes `src/test`, so 2r counts its main code only): 2r about 450 (fallback when it passes 600: 2r-a the response side, 2r-b the entity side), 0a about 565, 0b about 300, 0c about 460, 0d about 350, 1 about 390, 2 about 530, 3 about 590, 4 about 520, 4b about 490, 5 about 540, 6 about 530, C1a about 410, C1b about 560, C2 about 560, C3a about 520, C3b about 300. Merge order: 0a, 0b, 0c, 0d first, one after the other with no release tag between them (the API change breaks every client until its callers land); then 1, 2r, 2, 3, 4, 4b (2r merges before 2, and PR 2's mapper commit is rebased onto it); 5 after 2; 6 after 4b and 5; C1a and C1b at any time, C2 after C1b and 0a; C3a after 2 and C2; C3b after 4b and C3a. PRs 0a, 3, C1b and C2 are close to the limit (0a's fallback: the status endpoint, its request and `updateTicketStatus`, about 90 lines, move to 0b, which then holds about 390; the converted tests must stay in 0a so that it compiles): the implementer measures before the push (pr-size-limit skill) and, when one passes 600, moves its help text and README changes into a docs pull request merged right after it, before any tag. No override.

## 8. Testing

Backend unit: `TicketExpirationValidator` (EXPIRATION without details, details on BUG, asset of another organization); `TicketValidator.ensureTicketKindUnchanged` refuses EXPIRATION to BUG, FEATURE to EXPIRATION and DRILL to EXPIRATION with `KAZ_VAL_115` and lets EXPIRATION to EXPIRATION pass; step selection (first 90: at 100, 90, 45, 10, 1 days and after expiry; first 20 skips 30; first 1 gives 1 and 0); `remindTicket` (DONE, deleted and retyped tickets skipped; agents skipped; an assignee or reviewer without Kazan access or with a removed or suspended membership skipped; owner and admin fallback when none remains; no email when `insertIfAbsent` returns 0; changed `expiresAt` sends again); scheduler continues after one ticket throws; renewal (one-off opens nothing; interval adds months to the previous expiry; people, asset and previous id copied). Integration (Postgres): migration checks, the reminder unique key under a repeated insert, `sortBy=expiration.expiresAt` on `GET /kazan/tickets` returns ascending expiry.

Full-replacement update (0a to 0d): each optional field cleared by null, lists cleared by `[]`, a missing required field, a null or out-of-range `percentage` and a blank `description` answer 422 `GEN_VAL_001`, a `clear*` key is unknown, a stale `version` answers 409 and writes nothing, a resend of the read ticket changes nothing but the version and sends no notification, a stale linked control is not revalidated when unchanged; the status endpoint publishes `TicketMovedToDoneEvent` on DONE and refuses a GUEST. Web and mobile: the payload builder copies every field of the detail and applies overrides and nulls; toggles call the status route; 409 shows the message and refetches.

Reminders read: planned shows the steps still ahead with their recipients, leaves out an assignee who lost Kazan access, drops steps the job skipped, keeps the current step for a recipient added after it was sent, and is empty for DONE; a GUEST reads it; another type answers 422.

Frontend unit: variant default sort and URL override, open-status baseline, nav row order, form mapping of the picked day to the end of that day in the viewer's zone, kind field profile, reminders panel empty, sent and planned.

CLI (Go tests against the mock API, every call listed): create and update read only stdin, refuse a terminal, refuse unknown top and nested keys with the suggestion, refuse a removed flag as unknown, refuse a link flag beside its key, keep every type check before any call; update sends the full request built from the detail with the given keys laid over it, `drill` and `expiration` keys over the stored ones; expiration refusals on other types; `--asset` resolves exactly or exits 2; `get` prints the expiration lines; `--type EXPIRATION` sends the expiry sort unless `--sort-by` is given; `ticket reminders` prints both tables and `--json` holds the API data.

Manual: as MEMBER create a CERTIFICATE expiring in 20 days with an assignee and a reviewer, run the job (or wait for 07:00 UTC), see two emails and two rows in Sent and the 7-day step under Planned; run again and see none; change the expiry, run, see new rows; finish a yearly SUBSCRIPTION and find the next ticket in the backlog one year later. As GUEST open the page and the detail: no Create, no asset name. In a terminal: create the same ticket with a heredoc and `--asset`, run `oba kazan ticket reminders <key>` before and after the job, and `oba kazan ticket all --type EXPIRATION`.

## 9. Non-functional requirements

The daily job reads ids through the partial index and handles tickets one transaction each, so one bad ticket or a slow mail server delays no other. Emails carry no secret value and the logs carry ids and counts only. The page reuses the list and kanban, so accessibility and browser support are unchanged; the "expired" marker is text, not only colour.

## 10. Open questions and risks

No open questions. Assumptions to confirm:

- A1 Types: the eight values of 4.2. Alternative: only the three the user named plus OTHER, which pushes keys, licences, contracts and warranties into OTHER and loses filtering by them.
- A2 Reminder steps: the ticket's first lead (default 90 days) then fixed 30, 7, 1 and expired. Alternative: a free list of lead days per ticket, which needs an array column or a child table and a more complex form.
- A3 Recipients: human assignees and reviewers who can still open Kazan, else active human OWNERs and ADMINs. Alternative: no fallback, so an unassigned expiry warns nobody.
- A4 Renewal: DONE with an interval opens the next ticket at previous expiry + interval. Alternative: ask the new expiry date on DONE, which needs a close dialog like the incident one.
- A5 The page has no guest gate, as Incidents. Alternative: gate like Drills, which hides the row and page from guests.
- A6 Asset link only in the must-have; supplier link is L2.
- A7 The expiry is an instant (the end of the picked day in the viewer's zone), per the date-time convention for expiries. Alternative: a date-only column, which reads more naturally for subscriptions but cannot hold a certificate's exact end.
- A8 Links by key stay flags (4.8.1 table) and exclude their id key in the object, as `runbook create` does. Alternative: keys inside the object (`"control": "KCTL-01"`), which breaks "values go to the API unchanged" and needs a CLI-only schema.
- A9 (superseded 2026-12-20, kept as written then, reconstructed from the planning handoff because the run-5 wording was not committed) CLI `update` sends only the keys given in the object, a partial request as the API took then; nested `drill` and `expiration` keys are merged over the stored objects so that a one-key change does not resend the whole drill. Alternative: a given nested object replaces the stored one whole.
- A9 (replaced) CLI `update` reads the ticket, lays the given keys over it, nested `drill` and `expiration` keys over the stored objects, and sends the full request with the read version, as `control update`. Alternative: a given nested object replaces the stored one whole, which is simpler but makes a one-key change resend every drill field by hand.
- A13 Concurrency: `Ticket` gains `@Version` and the update carries `version` (409 `KAZ_STA_043`), as the mapper convention asks for tickets and `ComplianceControl` does. Alternative: last write wins, as the other oba update endpoints without a version do, which needs no migration but lets a stale form silently undo an agent's or a colleague's change, now that every save resends every field.
- A14 Narrow edits: only the status gets a dedicated endpoint (`PUT .../{ticketId}/status`, no version), because kanban drags and toggles change it often and must not fail on an unrelated edit; description, title, assignee and label edits send the full ticket. The mobile app is in scope, since its partial PUTs would break. Alternative: more named actions (assignees, labels), which shrinks the client change but adds endpoints the convention keeps for real business actions.
- A15 Mapper: `TicketMapper` is rewritten in the explicit style in its own PR 2r before PR 2, as the mapper convention requires when a change adds a parameter or a lookup to a MapStruct mapper; the full PUT (0a to 0d) already did step 4 of the migration for tickets, so nothing blocks it. Alternative: keep the built MapStruct `default toExpirationResponse` with the looked-up tickets passed in, as the drill code does, and record the deviation; that saves about 850 lines (2r) but adds a second breach the later rewrite must undo.
- A10 Values are sent as read: `dueDate` loses the `YYYY-MM-DD` shortcut, `TASK` is no longer mapped to FEATURE, and enum values must be in the API's spelling. Alternative: keep converting them, which means rewriting the object before sending.
- A11 Reminders: their own endpoint, no longer in the detail response; recipients are named without email; GUEST may read, as the detail. Alternative: keep them in the detail, which makes every detail read compute planned steps and does not give the CLI a separate command.
- A12 `oba kazan ticket reminders` under `ticket`. Alternative: an `oba kazan expiration` group, which would be the only per-type group.

A1 to A8 and A10 to A12 are unchanged by the full-PUT revision, and A1 to A7 by the CLI revision; the reminders moved from the detail into the new endpoint (A11), and the detail gained `assetKey`.

Risks: PR 2r rewrites a mapper every ticket read goes through; its unit tests must assert every field and the guest case, and a list query count test guards against N+1, so a missed field shows in tests and not in production. The migration numbers V1_2_240 and V1_2_241 may be taken by a parallel branch before merge; renumber then (4.3). PRs 0a, 3, C1b and C2 are near 600 lines. The full PUT breaks every client at once: installed mobile builds and CLI versions older than the release fail on ticket edits with 422 (`GEN_VAL_001`) until updated, so 0a to 0d ship in one backend release, the mobile build is published with it and the CLI release follows at once. A member whose detail does not show a linked record (a deleted control) would clear it on the next save; that matches the stored state the API already returns. The CLI change is breaking for every script and agent that calls `ticket create` or `update` with flags; the Skills `kazan` skill proposal must land with the release or agents keep using removed flags.

## Revisions

- 2026-12-20, CLI: added US-6 and US-7, section 4.8, the reminders endpoint (sent and planned, used by web and CLI) replacing the reminders in the detail, `assetKey`, units 11, 12 and 17 to 26, PRs 4b and C1a to C3b, assumptions A8 to A12. `ticket create` and `update` move to stdin as a hard change with no compatibility period.
- 2026-12-20, full PUT: ticket update becomes a full replacement with `version` (US-8, section 4.9, PRs 0a to 0d before PR 2, units B1 to B8, new status endpoint, mobile in scope); CLI `update` reads, lays keys over and sends all (A9 replaced); A13 and A14 added; ticket version migration takes V1_2_235, expiration migrations move to V1_2_236 and V1_2_237; C1a and C2 re-measured.
- 2026-12-21, review of PR #538: US-1 and 4.4 say that a missing `expiration` object is 422 (`KAZ_VAL_116`) and a missing or out-of-range field inside it is 400 (bean validation); `percentage` on the full update is required, 0 to 100, no longer cleared by null (US-8, 4.9), because the column is `int NOT NULL`; reminder recipients are only assignees and reviewers who can still open Kazan (active membership, Kazan access), with the OWNER and ADMIN fallback when none remains, in the job and in planned (US-3, 4.5, A3, units 7 and 12); `TicketMapper` is rewritten in the explicit style in a new PR 2r before PR 2 (4.5, units 4r and 4r-t, A15), replacing "TicketMapper (MapStruct, as it is today): toExpiration, updateExpiration, toExpirationResponse(TicketExpiration, ComplianceAsset, Ticket previous, Ticket next)" and the risk note that kept the MapStruct mapper; the expiration migrations move to V1_2_240 and V1_2_241 after a check against origin/main `bc34a392e` (V1_2_237 is the merged ticket version migration, V1_2_238 and V1_2_239 belong to other features); the reminder link's base URL is `kazan.web-url` from `KAZAN_WEB_URL`; error codes named `KAZ_VAL_116` to `KAZ_VAL_119`; the superseded A9 text is back in section 10. Superseded design kept here: before the CLI revision, the reminders were part of the detail response (`TicketExpirationResponse` carried the sent records and the planned steps), so every detail read computed them; A11 moved them to their own endpoint.
- 2026-12-21, second review of PR #538: a type change into or out of EXPIRATION is refused by the existing `TicketValidator.ensureTicketKindUnchanged` with `KAZ_VAL_115`, whose message now names expirations (US-1, 4.4, 4.5, units 4 and 5, tests); `KAZ_VAL_117` covers only expiration details on another type. Replaced: "`VAL_TICKET_EXPIRATION_NOT_ALLOWED` (details on another type, or a type change into or out of EXPIRATION, as the drill validator refuses for DRILL)". The references to another repository are gone from the summary, section 3, 4.9 and A13; 4.9 cites oba's `PackUpdateRequest`, `NullOrNotBlank`, `ComplianceControlValidator.ensureVersion` and the `ComplianceControlController` status endpoint (all checked on origin/main `bc34a392e`) and states the change-only check and the payload builder rule directly, since oba has no precedent for them.
- 2026-12-21, status of a bean-validation failure: a request field that is missing, out of range or blank against `@NullOrNotBlank`, and a missing `long version`, answer 422 `GEN_VAL_001` (`GlobalExceptionHandler#handleMethodArgumentNotValidException` and its required-primitive branch map them to UNPROCESSABLE_ENTITY), not 400 as US-1, US-8, 4.4, 4.9, unit B4, section 8 and the risks said; the entry above (review of PR #538) recorded the 400 that this entry corrects. Replaced: "is refused by bean validation (400)" (US-1), "answers 400 without one or with a percentage out of range" (US-8), "holds a value out of range, is 400, not 422." (4.4), "An installed CLI older than that release fails on update with 400" (4.9). A missing `expiration` object stays 422 `KAZ_VAL_116`. A body Jackson cannot read (malformed JSON, a bare `YYYY-MM-DD` for an instant) stays 400.
