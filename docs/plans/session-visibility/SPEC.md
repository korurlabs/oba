# Spec: Skills sessions visible by organization role

## 1. Summary

Feature `session-visibility`. Today every MEMBER of an organization reads every Skills session of it, on the sessions pages and through other Skills pages that show a session's id, title, handoffs or counts. After this change an OWNER or ADMIN still reads every session, and anyone below ADMIN reads only the sessions they recorded plus those of the agents they own now (the "ADMIN or self" rule of `UserAccessHelper`, an agent's owner standing in for the agent). One rule, `SessionQueryService.getReader`, decides it everywhere. Success: no Skills page, endpoint or stream shows a MEMBER any part of another member's session, and an ADMIN sees no change.

In scope: `SessionController`, `SessionStreamController`, the sessions wall and page, and the session parts of plans, lessons, machines and ticket agent work (section 4.7). Out of scope: retention, ingest, and the plans, lessons and agent plans themselves, which stay team-visible (A6).

## 2. User stories and acceptance criteria

```text
As a MEMBER, I want the wall to show only my own sessions and those of my agents.
- [ ] GET /skills/sessions returns only sessions whose userId is mine or an agent I own; totals count only those.
- [ ] A userId filter for another member returns an empty page.
- [ ] GET /skills/sessions/filters lists only users, machines, models and subscriptions of readable sessions.
- [ ] The wall says "your sessions"; the user filter is hidden unless I own an agent with sessions.
As a MEMBER, I must not open another member's session by its id.
- [ ] GET /{sessionId}, /events, /handoffs, POST /links, DELETE /links/{id}, DELETE /{sessionId} answer 404 SKL_NF_001 and change nothing.
- [ ] The session page's not-found text does not claim the session is absent from the organization.
As a MEMBER with the stream open, I get session-updated only for readable sessions; heartbeats continue.
As a MEMBER, other Skills pages never show me another member's session.
- [ ] Every place in section 4.7 behaves as its "after" column says; the plan, lesson, machine and run themselves stay listed.
As an OWNER or ADMIN, everything behaves as today, on every page in section 4.7 too.
```

## 3. Code references

Backend paths below `backend/src/main/java/com/korur/oba/apps/skills/`; frontend below `frontend/apps/skills/`.

| Item | Kind | Where |
|---|---|---|
| Session handlers list, filters, detail, events, handoffs, links, delete | existing | `session/controller/SessionController.java:79,105,128,153,181,206,237,264` |
| Stream handler | existing | `session/controller/SessionStreamController.java:65` |
| `SessionQueryService` listSessions, getFilters, getSession, getEvents, getHandoffs, getEntityBySessionId, findFeatureHandoffs | existing | `session/service/SessionQueryService.java:38,47,58,70,81,91,163` |
| Same in `SessionQueryServiceImpl`; not-found throw | existing | `session/service/impl/SessionQueryServiceImpl.java:83,109,137,159,166,172,219`; `:175` |
| `SessionServiceImpl` addLink, removeLink, deleteSession, `requireAdminOrSelf` | existing | `session/service/impl/SessionServiceImpl.java:64,87,129,133` |
| `SessionUpdatedEvent`, publishers | existing | `session/event/SessionUpdatedEvent.java:24`; `SessionIngestServiceImpl.java:149`; `SessionServiceImpl.java:140,186` |
| `SessionLiveServiceImpl` map, subscribe, onSessionUpdated | existing | `session/service/impl/SessionLiveServiceImpl.java:47,62,88` |
| `SessionSpecification` filterBy, featureHandoffSnapshots | existing | `session/specification/SessionSpecification.java:112,127` |
| `SessionRepository` four filter-option queries | existing | `session/repository/SessionRepository.java:185,189,196,209` |
| `UserAccessHelper.findOwnedAgentIds`; admin check by role | existing | `identity/helper/UserAccessHelper.java:135`; `lesson/service/impl/LessonQueryServiceImpl.java:476` |
| Readable-list pattern; "any" switch in native SQL | existing | `agentwork/service/impl/AgentWorkQueryServiceImpl.java:142`, `agentwork/specification/AgentRunSpecification.java:81`; `apps/kazan/chat/repository/ChatMessageRepository.java:223` |
| Plans: list filter, getPlan sessions, version ids, feedback, feature handoffs | existing | `plan/service/impl/PlanQueryServiceImpl.java:127,176,192,529,551` |
| Lessons: list sessions, detail session, evidence, sessionOf; session filter | existing | `lesson/service/impl/LessonQueryServiceImpl.java:117,132,192,209,463,472`; `lesson/specification/LessonSpecification.java:67` |
| Lesson session ids in responses | existing | `LessonListResponse.java:37`, `LessonDetailResponse.java:39`, `embedded/LessonEvidenceResponse.java:39,46` |
| Machines: list and detail counts; mapper; response; handlers; create | existing | `machine/service/impl/MachineQueryServiceImpl.java:94,117`; `machine/mapper/MachineMapper.java:55,58`; `MachineResponse.java:55`; `MachineController.java:83,107`; `MachineServiceImpl.java:144` |
| Ticket agent work: runs and their sessions; mapper | existing | `agentwork/service/impl/AgentWorkQueryServiceImpl.java:110,114`; `agentwork/mapper/AgentRunMapper.java:77,91` |
| `SessionReaderInternal` | new | `session/dto/internal/SessionReaderInternal.java`, modelled on `SessionSkillUseInternal.java:21` |
| `SessionSpecification.readableBy` | new | modelled on `AgentRunSpecification.readableBy` |
| Wall, filters, view, not-found check, role check | existing | `features/sessions/components/session-wall.tsx:50`, `session-filters.ts:39`, `session-view.tsx:80`; `hooks/use-session-detail.ts:77`; `lib/identity/identity-context.tsx:77` |
| Plan page: session link, latest session, outline, planning panel; version origin | existing | `features/plans/components/plan-detail.tsx:51,386,307,430`; `plan-detail-data.ts:46` |
| Lesson session link; machine counts | existing | `features/lessons/components/lesson-parts.tsx:16`; `features/machines/components/machines-table.tsx:129`, `machine-detail.tsx:118`; `features/machines/schemas/index.ts:104` |
| Texts | existing | `locales/en.json:775,787,811,909,916,918,995` |

## 4. Technical design

### 4.1 Domain

Skills `session` owns the rule. Plans, lessons, machines and agent work call `SessionQueryService.getReader` and the reader-aware session methods; none reads a session repository or repeats the rule (`backend-service-cqrs`). Identity is read through `OrganizationAccessQueryService` and `UserAccessHelper`.

### 4.2 Data model

No entity change. `Session.userId` (`session/entity/Session.java:61`) is the owner checked; `identityConflictUserId` grants nothing (A4). `userIds` below holds the caller's id plus the agents they own now, so it is never empty.

```java
// session/dto/internal/SessionReaderInternal.java (new)
public record SessionReaderInternal(boolean readsEverySession, Set<UUID> userIds) {
    public boolean canRead(UUID sessionUserId) // readsEverySession or userIds contains it
}
```

### 4.3 Migrations

Not applicable.

### 4.4 API contract

No path or request change. Response changes: `MachineResponse.sessionCount` becomes nullable `Long`. Fields already nullable (`latestSession`, version `sessionId`, `deliveredSessionId`, lesson `session`, `claudeSessionId`, run `skillsSessionId`, `sessionUrl`) are null where 4.7 says so; their `@Schema` descriptions add "null when the session is not yours to read".

- Session list and filters: limited to readable sessions. Detail, events, handoffs, links, delete: 404 `SKL_NF_001` with `{sessionId}` for an unreadable session, before the ADMIN-or-self delete check, whose 403 remains for an agent owner deleting the agent's session.
- `GET /skills/stream`: `session-updated` only for readable sessions.
- Read handlers of `SessionController` and `MachineController.getMachines`, `getMachine` gain `@Parameter(hidden = true) @GetUser User user` (as at `SessionController.java:222`). `@RequiredUserAccess(MEMBER)` stays on all.

### 4.5 Service layer

```java
SessionReaderInternal getReader(User user, UUID organizationId);                                   // new
Session getReadableEntityBySessionId(User user, UUID organizationId, String sessionId);            // new
List<SessionHandoffResponse> getHandoffs(User user, UUID organizationId, String sessionId);        // new overload
List<SessionHandoffResponse> findFeatureHandoffs(SessionReaderInternal reader, UUID organizationId,
        UUID repositoryId, String feature);                                                        // reader added
// listSessions, getFilters, getSession, getEvents gain a leading User user
```

- `getReader`: `readsEverySession` is `verifyTenantAccess(user, org).getRole().isAtLeast(ADMIN)`; `userIds` is `{user.getId()}` plus `findOwnedAgentIds` when not ADMIN.
- `getReadableEntityBySessionId`: `getEntityBySessionId`, then `canRead`; otherwise warns `SESSION_NOT_READABLE` (new constant) and throws the same `NotFoundException`.
- `listSessions`: `readableBy(org, reader).and(filterBy(...))`; `readableBy` adds `user_id IN userIds` unless `readsEverySession`. `getFilters`: the four queries add `AND (:readsEverySession OR c.user_id IN (:readableUserIds))`.
- `findFeatureHandoffs`: `featureHandoffSnapshots` takes the reader and adds the same clause on the joined session, so the newest readable snapshot per path wins.
- `getSession`, `getEvents`, new `getHandoffs`, `addLink`, `removeLink`, `deleteSession` use `getReadableEntityBySessionId`. Unscoped methods stay for system callers (ingest, `PlanIngestServiceImpl.java:275`, agent run linking); their Javadoc says they apply no reader rule and must not feed a member's response unchecked.
- Stream: `SessionUpdatedEvent` gains `UUID userId`; publishers pass `session.getUserId()`. The live map becomes organization to emitter to reader, taken at subscribe; `onSessionUpdated` sends only where `canRead(event.userId())`.
- Plans, lessons, machines, agent work: each read takes one reader per request and applies section 4.7.

### 4.6 Client

- Sessions: `session-wall.tsx` picks new `*Own` texts when `!useIdentity().can("ADMIN")` ("Your Claude Code sessions and those of your agents, newest activity first.", "Your sessions appear here once one of your machines records one.", "None of your sessions matches the search and filters."); `sessionFilterCategories` takes `readsEverySession` and drops `userId` for a non-admin with fewer than two users. `en.json:995`: "No session with the id <code>{id}</code> exists or you may not open it."
- Plans: `en.json:775` `sessionDeleted` becomes "Not available" and `:787` `versionSessionDeleted` "session not available" (deleted or not yours, told apart nowhere). A non-admin sees one line above the outline: "Only handoffs written in your own sessions or your agents' are shown." (new key under `plans.outline`).
- Machines: schema `sessionCount: z.number().nullable()`; table and detail show "-" without the wall link when null.
- Lessons and agent runs: no change; they already render a null session as no link.

### 4.7 Session data in other domains

What a MEMBER sees today of another member's session outside the sessions pages, and after. ADMIN and OWNER see today's data everywhere. "Readable" means `reader.canRead(userId)`. Not session history, unchanged: plan text, versions and diffs; lesson title and body; agent plan content; machine `lastSeenAt` and subscription usage.

| # | Where (endpoint, code) | Today | After (recommended) |
|---|---|---|---|
| 1 | `GET /skills/plans?sessionId=`, `PlanQueryServiceImpl.java:127` (session page plans panel) | plans of any session by id | `getReadableEntityBySessionId`: 404 `SKL_NF_001`, as an unknown id |
| 2 | Plan detail `latestSession`, `:176`; `plan-detail.tsx:386` | id, title, branch, running state, link | null unless readable; "Not available" |
| 3 | Plan detail version `sessionId`, `:192`; `plan-detail-data.ts:46` | session id per version | null unless that session is readable; "session not available" |
| 4 | Plan feedback `deliveredSessionId`, `:529` (plan detail) | id of the session it reached, link | null unless the plan's user is readable (delivery only reaches the plan user's sessions, `PlanQueryService.java:209`); "Delivered to a session at {time}" |
| 5 | Plan detail `handoffs`, `planningHandoffPath`, `:551`; outline and planning panel | full markdown of every feature handoff, any session | only snapshots from readable sessions; units without one read "No handoff yet"; the planning panel shows only if readable; note line from 4.6 |
| 6 | Lesson list and detail `session`, `claudeSessionId`, `LessonQueryServiceImpl.java:132,192`; `lesson-parts.tsx:16` | id, title, link | null unless the known session is readable, or, for a session Skills does not know, the lesson's user is readable |
| 7 | Lesson evidence, `:209` | each item's `claudeSessionId`; `HUMAN_CORRECTION` excerpt quotes the session | `claudeSessionId` null unless `evidence.userId` is readable; `HUMAN_CORRECTION` items of an unreadable user left out (A8) |
| 8 | `GET /skills/lessons?sessionId=`, `LessonSpecification.java:67` (session page lessons panel) | lessons of any session by id | for a non-admin, an unknown or unreadable session gives an empty page |
| 9 | Machines list and detail `sessionCount`, `MachineQueryServiceImpl.java:94,117`; `machines-table.tsx:129` | count of a colleague's machine sessions | null unless the machine's user is readable; "-" (A7) |
| 10 | Ticket agent work runs, `AgentWorkQueryServiceImpl.java:114` | `skillsSessionId`, `waiting`, `sessionUrl` of every run on the ticket, also of an agent the caller does not own | runs of an unreadable agent mapped with `toNextResponse(run, name, null)` (`AgentRunMapper.java:91`): no session, no URL |
| 11 | Agent runs list, `AgentWorkQueryServiceImpl.java:142` | already ADMIN or owned agents only | no change |
| 12 | Links to `/sessions/{id}` from these pages | open the session | links are gone; a typed URL gets the not-found state |
| 13 | Reviewer agent's plan read, `getFeedback` via `agentwork/helper/AgentPlanReader.java:66` | `deliveredSessionId` of the reviewed agent's feedback | no change (A9) |

## 5. Access control

| Operation | OWNER, ADMIN | MEMBER (agents are MEMBERs) | Enforcement |
|---|---|---|---|
| Session list, filters | all | own and owned agents' | `readableBy`, native clause |
| Session detail, events, handoffs, links | any | readable, else 404 | `getReadableEntityBySessionId` |
| Session delete | any | own; else 404, or 403 for an owned agent's | readable check, then `requireAdminOrSelf` |
| Stream | every event | readable sessions' | reader per emitter |
| Session parts of plans, lessons, machines, agent work | all | readable only | `getReader` per request, section 4.7 |

Tenant predicates are unchanged. The client hides nothing it could reveal; the backend is the boundary.

## 6. Integration points

`AgentRunSessionListener` reads `SessionUpdatedEvent`; its unit test (`AgentRunSessionListenerUnitTest.java:64,137`) builds the record. Unit tests that mock `SessionQueryService` (`PlanQueryServiceImplUnitTest`, `LessonQueryServiceImplUnitTest`, `MachineQueryServiceImplUnitTest`, `AgentWorkQueryServiceImplUnitTest`) stub `getReader`.

## 7. Implementation units

| # | Role | Scope | Unit | Files | Needs | Est. | PR |
|---|---|---|---|---|---|---|---|
| 1 | coding-engineer | backend | Reader, specification, scoped session reads, links, delete | `SessionReaderInternal`, `SessionQueryService(Impl)`, `SessionSpecification`, `SessionRepository`, `SessionController`, `SessionServiceImpl`, log constants | none | 200 | 1 |
| 2 | full-stack-test-engineer | backend | Tests for 1 | `SessionControllerIT`, `SessionLinkAndDeleteIT`, `SessionQueryServiceImplUnitTest`, `SessionServiceImplUnitTest` | 1 | 220 | 1 |
| 3 | coding-engineer | backend | Event userId, filtered stream | `SessionUpdatedEvent`, publishers, `SessionLiveService(Impl)` | 1 | 70 | 2 |
| 4 | full-stack-test-engineer | backend | Stream tests | `SessionStreamIT`, `SessionServiceImplUnitTest`, `AgentRunSessionListenerUnitTest` | 3 | 90 | 2 |
| 5 | coding-engineer | backend | Plans, places 1 to 5; `findFeatureHandoffs` reader | `PlanQueryServiceImpl`, `SessionQueryService(Impl)`, `SessionSpecification`, plan response docs | 1 | 70 | 3 |
| 6 | full-stack-test-engineer | backend | Plan tests | `PlanControllerIT`, `PlanQueryServiceImplUnitTest` | 5 | 140 | 3 |
| 7 | coding-engineer | backend | Lessons, places 6 to 8 | `LessonQueryServiceImpl`, lesson response docs | 1 | 50 | 4 |
| 8 | full-stack-test-engineer | backend | Lesson tests | `LessonControllerIT`, `LessonQueryServiceImplUnitTest` | 7 | 120 | 4 |
| 9 | coding-engineer | backend | Machines and agent work, places 9 and 10 | `MachineController`, `MachineQueryService(Impl)`, `MachineMapper`, `MachineResponse`, `MachineServiceImpl`, `AgentWorkQueryServiceImpl` | 1 | 60 | 5 |
| 10 | full-stack-test-engineer | backend | Machine and agent work tests | `MachineControllerIT`, `MachineQueryServiceImplUnitTest`, `TicketAgentWorkAccessIT`, `AgentWorkQueryServiceImplUnitTest` | 9 | 120 | 5 |
| 11 | coding-engineer | frontend | Wall texts, user filter, not-found, plan texts and note, machine count | `session-wall.tsx`, `session-filters.ts`, `plan-detail.tsx`, machines schema, table, detail, `en.json` | 1 | 90 | 6 |
| 12 | full-stack-test-engineer | frontend | Frontend tests | `session-wall.test.ts`, `plan-detail.test.tsx`, new `machines-table.test.tsx` | 11 | 90 | 6 |

PRs in merge order, counted lines: PR 1 about 420, PR 2 160, PR 3 210, PR 4 170, PR 5 180, PR 6 180. PRs 3 to 5 each need only PR 1. PRs 1 to 5 ship in one release (R1).

## 8. Testing

Integration (`AbstractTenantIT`: `signIn` is a MEMBER; `tenant.admin()`, `tenant.owner()`):
- Existing team-wide session list and filter tests switch to `tenant.admin()`. MEMBER: own sessions only, another's `userId` gives an empty page, totals match; owned agent's sessions included until the agent is handed over; filters scoped; ADMIN and OWNER see all.
- MEMBER on another's session: detail, events, handoffs, links, delete give 404 `SKL_NF_001`, nothing changes. Stream: no event for another's batch, one for own; ADMIN gets both.
- Plans: MEMBER reading a colleague's plan gets null `latestSession`, version and delivered session ids, and only own feature handoffs; `?sessionId=` of a colleague's session gives 404; ADMIN gets all.
- Lessons: colleague's lesson has null `session` and `claudeSessionId`; evidence session ids null, `HUMAN_CORRECTION` items of the colleague absent; `?sessionId=` gives an empty page.
- Machines: colleague's machine has `sessionCount` null, own has the number. Ticket agent work: a run of an agent the MEMBER does not own has no `skillsSessionId` or `sessionUrl`.

Unit: `getReader` per role, with and without agents; `getReadableEntityBySessionId` readable, unreadable, unknown; `canRead`. Frontend: user category and `*Own` texts; plan page "Not available" and the note for a MEMBER only; machine "-". Manual: as MEMBER open the wall, a colleague's session URL, a colleague's plan and lesson, the machines page and a shared ticket's agent work; repeat as ADMIN.

## 9. Non-functional requirements

`getReader` costs one membership read per request plus one agent list read for a non-admin, as `listRuns` pays today. No index change at today's volume. An unreadable session answers the same 404 body as an unknown one.

## 10. Open questions and risks

Assumptions to confirm:
- A1. A MEMBER also reads sessions of agents they own now, on every page of 4.7. Alternative: own sessions only; an agent owner then sees runs and agent plans without their sessions.
- A2. Another member's session answers 404, not 403, everywhere, delete and the plan `sessionId` filter included. Alternative 403 reveals that the id exists.
- A4. A conflicting git identity (`identityConflictUserId`) grants no reading. Alternative: add it to `canRead`.
- A5. GUEST callers keep the 403 of `@RequiredUserAccess(MEMBER)`.
- A6. Plans, lessons and agent plans stay visible to every member as today; only their session parts (4.7) are hidden. Alternative: hide another member's plans entirely, which ends team plan review.
- A7. A colleague's machine shows no session count. Alternative: keep the count, an aggregate without content.
- A8. `HUMAN_CORRECTION` evidence of another member is left out, since its excerpt quotes their session; PR review and CI evidence stay without the session id. Alternative: keep the item with the excerpt blanked, which needs a schema change.
- A9. The reviewer agent an ADMIN configures keeps reading agent plan feedback with its session ids, a system read with no user. Alternative: pass a reader to `getFeedback`, which then serves the reviewer only its own agent's sessions.

Risks:
- R1. Until PRs 1 to 5 are all released, some page still shows other members' session data; release them together.
- R2. A stream keeps the reader from subscribe for up to an hour (`skills.session.stream.timeout`); REST reads are always current.
- R3. A system caller of an unscoped session method could later feed a member's response; the Javadoc of each says so, and review checks it.

## Revisions

- Rev 2 (2026-12-15): A3 superseded. It kept the session data shown by plans, lessons, machines and agent work under their own rules; the user rejected it, so section 4.7 now scopes those places with the same `getReader`. Added A6 to A8, R3, PRs 3 to 5, and plan and machine client changes. A1, A2, A4, A5 unchanged; A1 and A2 now also apply to those places.
