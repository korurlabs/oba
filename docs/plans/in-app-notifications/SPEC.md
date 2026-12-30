# Spec: In-app notifications and cross-app mentions

## 1. Summary

Feature `in-app-notifications` (with `cross-app-mentions`). Roles: every organization member (GUEST and up) in every web app (Kazan, Skills, Kalkan, Otak, Ulak, Account). Today oba has email (`connect/notification`), mobile push (`connect/push`) and a realtime transport (`connect/realtime`), but no in-app inbox, and objects of different apps cannot point at each other: link tables are fixed pairs per app (`compliance_risk_controls`, `playbook_runbooks`, ...), the only cross-app link is `kazan.compliance_assets.supplier_id` to `otak.relations`, and mentions exist only in Kazan chat. This spec adds, in three phases:

| Phase | What | Needs |
|---|---|---|
| 1 Inbox | `shrine.inbox_notifications`, list, unread count, mark read, live badge, bell in every shell, three Kazan producers | none |
| 2 Mention core | `shrine.entity_mentions` (source type+id, target type+id, organization), a type registry with one provider per type, cross-app search, a read-only "Mentioned in" panel on ticket, policy, Kalkan page, relation and document | none |
| 3 Mentions everywhere | one token grammar and one parser for all of oba; `@` user and `#` any-entity chips in the shared Markdown editor; chat messages, ticket descriptions, comments, policy bodies and Kalkan pages parsed on save into the mention table; chat's own mention tables moved into it and dropped; mentions notify through the inbox | 1 and 2 |

A mention in text is the only way to relate two objects: there are no manual links and no tags. Phases 1 and 2 can run in parallel. Success: a member assigned a ticket or mentioned in a Kalkan page sees the badge change and opens the item in one click; a ticket description that mentions a policy, a Kalkan page, a relation or a document makes the ticket appear under "Mentioned in" on each of them. Out of scope: the later layers in 4.7 (preferences, email and push fan-out, retention, shared realtime provider) and mobile editors other than chat.

Unit dependency graph (each node is one PR and one Kazan sub-ticket; details in section 7):

```text
P1-U1 -> P1-U1b ; P1-U1 -> P1-U2 ; P1-U1b + P1-U2 -> P1-U3 -> P1-U3b ; P1-U3 + P1-U3b -> P1-U5 -> P1-U6 ; P1-U1b -> P1-U4
P2-U1 -> P2-U2 ; P2-U1 -> P2-U3 ; P2-U1 -> P2-U4 ; P2-U2 + P2-U3 -> P2-U5 ; P2-U4 + P2-U5 -> P2-U6
P2-U1 -> P3-U1 -> P3-U7 ; P3-U1 + P2-U2 -> P3-U2 -> P3-U2b ; P3-U2b + P1-U1b -> P3-U2c -> P3-U3 (+P2-U3), P3-U4 (+P2-U4)
P3-U7 + P3-U2c + P2-U3 -> P3-U8 -> P3-U9 -> P3-U10 -> P3-U11 -> (next release) P3-U12
P2-U5 -> P3-U5 ; P3-U3 + P3-U4 + P3-U5 -> P3-U6 ; P3-U5 + P3-U7 -> P3-U13
later layers L-U1..L-U4 after Phase 1
```

## 2. User stories and acceptance criteria

US-1 to US-4 are Phase 1, US-5 Phase 2, US-6 and US-7 Phase 3.

```text
US-1 As a member, I want to see how many unread notifications I have in the current organization, so that I notice new work.
```
- [ ] The header shows a bell before the app switcher; its badge shows the unread count of the selected organization, "99+" above 99, nothing at 0.
- [ ] In Kazan the badge updates within seconds (realtime); in other apps it refetches every 60 s and on window focus.
- [ ] Without a selected organization the bell is hidden. A failed count fetch hides the badge and logs to the console; the bell stays usable.

```text
US-2 As a member, I want to open my notifications and go to what they are about, so that I can act on them.
```
- [ ] The bell opens a popover with the newest 10: actor name, text by kind, relative time, unread dot; "View all" links to Account `/notifications`.
- [ ] Clicking an item marks it read and opens `appUrl(app) + path` in the same tab.
- [ ] Account `/notifications` lists all, 25 per page, "All / Unread" filter in the URL; empty, loading and error states as other Account pages.
- [ ] Only notifications of apps the user can open now in this organization are listed and counted.

```text
US-3 As a member, I want to mark one or all notifications as read, so that the badge reflects what is left.
```
- [ ] "Mark all as read" marks every unread notification of the user in the organization; the badge goes to 0 in every open Kazan tab.
- [ ] Marking a read notification again answers 200 and changes nothing. Another user's or organization's notification answers 404 `INB_NOT_001`.

```text
US-4 As a Kazan member, I want to be notified of work meant for me, so that I need not watch every board and channel.
```
- [ ] TICKET_ASSIGNED for each person added as assignee, except the actor and agents; CHAT_MENTION for each user a chat message mentions directly (`PushKind.MENTION`); REVIEW_REQUESTED for each reviewer of a pull request share (`PushKind.REVIEW`); never to the author.
- [ ] Recipients without Kazan access get nothing. A rolled-back change notifies nobody; an inbox failure never fails the producing request.

```text
US-5 As a member, I want to see where the object I am looking at is mentioned, so that I see its context.
```
- [ ] On a ticket, policy, Kalkan page, relation or document, the "Mentioned in" panel lists every source whose text mentions the object and that I can read now, with type icon, label and link, newest first. The panel has no add or remove action.
- [ ] An object I cannot read answers 404 `MEN_NOT_001`; a source I cannot read or that is deleted is omitted, not counted and not shown as broken. A source restored from the trash is listed again without being saved again.
- [ ] With no mentions the panel shows an empty state (always the case until Phase 3 writes mentions).

```text
US-6 As a member, I want to mention people and objects while writing, so that they are connected and people are told.
```
- [ ] In a ticket description and a Kalkan page body, `@` suggests members and `#` suggests objects of every readable type; a chosen item becomes a chip and is saved as a token.
- [ ] Saving a ticket, comment, policy or Kalkan page replaces its stored mentions with the tokens in its text; a token to an object the author cannot read, or to the source itself, is dropped silently.
- [ ] A newly mentioned user who can read the source gets one MENTIONED notification; a re-save without new mentions notifies nobody; the author never.
- [ ] A chip of an object the reader cannot read renders as plain "Restricted item" text without a link.

```text
US-7 As a member, I want chat to mention people and objects the same way as the rest of oba, so that a chat message shows up wherever it points.
```
- [ ] A chat message that mentions a ticket (`<#uuid>` or `<#ticket:uuid>`) or any other type is listed under that object's "Mentioned in", for readers of the channel only.
- [ ] Messages written before this change, with `<@uuid>` and `<#uuid>`, render and count exactly as before; no stored message is rewritten.
- [ ] Chat behaviour is unchanged for users: push and the CHAT_MENTION inbox item on a direct mention, unread mention counts (`@here`, `@everyone`, review requests included), ticket chips with their key and title snapshot, forwarding, and refusal of a ticket the author cannot open.
- [ ] A chat mention creates no MENTIONED notification, so nobody is told twice.
- [ ] Chat has no mention table of its own: its user mentions, `@here` recipients, review requests and ticket snapshots are rows of `shrine.entity_mentions`, old messages included, and a ticket chip keeps its key and title after the ticket is deleted.

## 3. Code references

Paths are under `backend/src/main/java/com/korur/oba/` or `frontend/` unless absolute.

| Item | Kind | Where |
|---|---|---|
| `RealtimeSignalBus.publishToUser(userId, organizationId, userQueue, signal)` | existing | `connect/realtime/service/RealtimeSignalBus.java:86` |
| `RealtimeSignal`, `RealtimeDestinationAuthorizer` (`consumer()` per app) | existing | `connect/realtime/dto/RealtimeSignal.java:22`, `connect/realtime/service/RealtimeDestinationAuthorizer.java:44` |
| Provider registry with duplicate check at startup | existing | `connect/realtime/helper/RealtimeDestinationAuthorizerRegistry.java:66` |
| `RealtimeConstant.SESSION_APPS`, `EXECUTOR_BEAN_NAME` | existing | `connect/realtime/constant/RealtimeConstant.java:91`, `:102` |
| Models: user-queue authorizer, unread signal, after-commit realtime listener | existing | `apps/kazan/chat/helper/ChatRealtimeDestinationAuthorizer.java:49`, `apps/kazan/chat/dto/signal/ChatUnreadSignal.java`, `apps/kazan/chat/listener/ChatRealtimeListener.java:91` |
| Model: after-commit producer listener with access filter | existing | `apps/kazan/ticket/listener/IncidentPushListener.java:49` |
| `TicketAssigneesAddedEvent`, `TicketServiceImpl.publishAssigneesAdded` | existing | `apps/kazan/ticket/event/TicketAssigneesAddedEvent.java:34`, `apps/kazan/ticket/service/impl/TicketServiceImpl.java:999`, `:1014` |
| `ChatPushRequestedEvent`, `ChatMessageServiceImpl.publishPushRequest` | existing | `apps/kazan/chat/event/ChatPushRequestedEvent.java:47`, `apps/kazan/chat/service/impl/ChatMessageServiceImpl.java:806`, `:866` |
| `AppAccessQueryService.hasAppAccess`, `findUserIdsWithAppAccess`; `App` | existing | `shrine/access/service/AppAccessQueryService.java:58`, `:71`; `shrine/access/enums/App.java:25` |
| `ResourceAccessType` (type to app and roles), `ResourceAccessQueryServiceImpl.verifyResourceAccess`, `ResourceAccessValidator` | existing | `shrine/access/enums/ResourceAccessType.java:24`, `shrine/access/service/impl/ResourceAccessQueryServiceImpl.java:91`, `shrine/access/validator/ResourceAccessValidator.java:51` |
| `StorageEntityType` (type enum pointing at `ResourceAccessType`) | existing | `shrine/storage/enums/common/StorageEntityType.java:31` |
| `AgentValidator.isAgent`, `UserQueryService.getUserEntitiesByIds`, `OrganizationMemberQueryService.listOrganizationMembers` | existing | `shrine/agent/validator/AgentValidator.java:66`, `shrine/identity/service/UserQueryService.java:48`, `shrine/organization/service/OrganizationMemberQueryService.java:42` |
| Model: hand-written `@Component` mapper with one batch user lookup | existing | `shrine/document/mapper/folder/DocumentFolderMapper.java:46`, `:164` |
| Model: validator in a connect module's `validator` package | existing | `connect/azure/validator/AzureConnectionValidator.java:44` |
| Model: query request with its own page size (`amount` overridden) | existing | `apps/skills/lesson/dto/request/LessonQueryRequest.java:36`, `:68` |
| Bean validation answers 422 `GEN_VAL_001`, missing `X-Organization-ID` 400 | existing | `dojo/exception/handler/mvc_layer/GlobalExceptionHandler.java:378`, `:410`, `:440`; tests `AgentRunListIT.java:198`, `VulnerabilityAccessIT.java:316` |
| `BaseEntity`, `QueryRequest`, `SortResolver`, `ResponseUtil.ok/created` | existing | `dojo/entity/BaseEntity.java:34`, `dojo/dto/QueryRequest.java:29`, `dojo/dto/SortResolver.java:29`, `dojo/util/ResponseUtil.java:24`, `:28`, `:45` |
| Connect module model: entity, controller, error enum (code format `PSH_NOT_001`), executor | existing | `connect/push/entity/PushPreference.java:36`, `connect/push/controller/PushController.java:57`, `connect/push/exception/ExceptionDomainPushError.java:19`, `connect/push/config/PushConfig.java:90` |
| `shrine.notifications` is taken by email | existing | `connect/notification/entity/EmailNotification.java:33` |
| Migration model; last number in this branch `V1_2_218` | existing | `backend/src/main/resources/db/migration/V1_2_101__Shrine_Create_Push_Devices_And_Preferences.sql`, `V1_2_218__Kazan_Replace_Compliance_Policy_Owner_Role.sql` |
| Ticket lookups with board access: `getAccessibleTickets`, `getAccessibleTicketsByKeys` | existing | `apps/kazan/ticket/service/TicketQueryService.java:167`, `:185` |
| Kalkan level: `resolveLevels`, `verifyLevel` | existing | `apps/kalkan/permission/service/KalkanAccessQueryService.java:99`, `:58` |
| `KalkanPageQueryService.getEntity(organizationId, pageId)` (org-scoped; `getEntityById` at `:57` is not, and is not used), `RelationQueryService.getNames`, `DocumentQueryService.getEntity`, `CompliancePolicyQueryService.getPolicy` | existing | `apps/kalkan/page/service/KalkanPageQueryService.java:44`, `apps/otak/relation/service/RelationQueryService.java:90`, `shrine/document/service/document/DocumentQueryService.java:130`, `apps/kazan/compliance/service/CompliancePolicyQueryService.java:70` |
| `KalkanPageQueryService.getEntities(UUID organizationId, Collection<UUID> pageIds)` (live pages of that organization, one query) | new | `KalkanPageQueryService.java:44` |
| Policy reads need MEMBER: `CompliancePolicyController` list and detail; `OrganizationMemberQueryService.findMember`, `findActiveUserIdsByRoles`; `OrganizationMemberRole.isAtLeast` | existing | `apps/kazan/compliance/controller/CompliancePolicyController.java:105`, `:151`; `OrganizationMemberQueryService.java:52`, `:169`; `shrine/organization/enums/OrganizationMemberRole.java:38` |
| Search predicates reused by the providers (escaped LIKE) | existing | `apps/kazan/ticket/specification/TicketSpecification.java:227`, `apps/kazan/compliance/specification/CompliancePolicySpecification.java:138`, `apps/otak/relation/specification/RelationSpecification.java:96`, `shrine/document/specification/document/DocumentSpecification.java:125` |
| Every mention source is soft-deleted (`SoftDeleteBaseEntity`); deletes and restores | existing | `KalkanPageServiceImpl.java:215` (`deletePage`), `:229` (`restorePage`); `TicketService.java:141` (`restoreTicket`); `CommentServiceImpl.java:110` (`deleteComment`); `apps/kazan/compliance/service/impl/CompliancePolicyServiceImpl.java:255`; `ChatMessageServiceImpl.java:1016` (`softDelete`) |
| Label fields: `Ticket.title/description/key`, `CompliancePolicy.key/title/body`, `KalkanPageTranslation.title/body`, `Relation.name`, `Document.title` | existing | `Ticket.java:74`, `CompliancePolicy.java:84`, `KalkanPageTranslation.java:47`, `Relation.java:52`, `Document.java:116` |
| Save points: `TicketServiceImpl.createTicket/updateTicket`, `CommentServiceImpl.createComment/createAgentComment/updateComment`, `CompliancePolicyService.createPolicy/updatePolicy`, `KalkanPageServiceImpl.createPage/updatePage/upsertByPath` | existing | `TicketServiceImpl.java:161`, `:339`; `apps/kazan/comment/service/impl/CommentServiceImpl.java:48`, `:73`, `:86`; `apps/kazan/compliance/service/CompliancePolicyService.java:52`, `:74`; `apps/kalkan/page/service/impl/KalkanPageServiceImpl.java:90`, `:117`, `:282` |
| Chat tokens `USER_TOKEN_PATTERN`, `TICKET_TOKEN_PATTERN`, `TICKET_KEY_PATTERN`, `MAX_TICKET_REFS`; `ChatTokenParser.parse`, `extractTicketKeys`, `renderPlain`, `renderUsersPlain`, `truncate`, code masking (replaced in P3-U7) | existing | `apps/kazan/chat/constant/ChatConstant.java:651`, `:657`, `:670`, `:193`; `apps/kazan/chat/helper/ChatTokenParser.java:67`, `:98`, `:132`, `:159`, `:183`, `:203`; test `backend/src/test/java/com/korur/oba/apps/kazan/chat/helper/ChatTokenParserUnitTest.java` |
| Parser callers | existing | `apps/kazan/chat/service/impl/ChatMessageServiceImpl.java:231`, `:330`, `:367`, `:403`, `:674`; `apps/kazan/chat/mapper/ChatMessageMapperHelper.java:341`, `:352`, `:1005`; `apps/kazan/chat/mapper/ChatThreadMapperHelper.java:265`; `apps/kazan/chat/validator/ChatValidator.java:175` |
| Chat save points: `postMessage`, `forwardMessage`, `editMessage`, `deleteMessage`; relations `setCreateRelations`, `setUpdateRelations`, `applyMentions`, `applyTicketRefs` | existing | `ChatMessageServiceImpl.java:161`, `:315`, `:390`, `:437`; `ChatMessageMapperHelper.java:123`, `:152`, `:924`, `:957` |
| Chat tables: `ChatMessageMention` (`user_id`, `via_here`), `ChatMessageTicketRef` (`ticket_id` nullable, `ticket_key`, `ticket_title`, `position`), created in `V1_2_76__Kaizen_Add_Chat.sql`; collections `ChatMessage.mentions`, `ticketRefs` (moved in P3-U8 to P3-U10, removed in P3-U11, dropped in P3-U12) | existing | `apps/kazan/chat/entity/ChatMessageMention.java:39`, `:52`; `apps/kazan/chat/entity/ChatMessageTicketRef.java:40`, `:48`, `:57`, `:60`, `:66` |
| Unread counts and here lookup read `chat_message_mentions` | existing | `apps/kazan/chat/repository/ChatReadStateRepository.java:113` (`touchChannelReadStateForShareMentions` `:123`, called at `service/impl/ChatReadStateServiceImpl.java:97`), `ChatMessageRepository.java:977`, `:1022`, `:1079` (`findUnreadCountsByUsers` `:1095`), `ChatMessageMentionRepository.java:41` |
| Chat code on the mention rows: `setPullRequestShareMentions`, `toTicketRefResponses`, `loadOpenableTicketIds`, `loadHereMentionsOfReader`, `dependsOnReader`; share calls, `forwardedContent`, push here recipients, `ticketRefsByTicketId`, `mentionedUserIds`, `directMentionIds`; `renderTitleText`; entity mapping | existing | `ChatMessageMapperHelper.java:182`, `:561`, `:629`, `:734`, `:1000`; `ChatMessageServiceImpl.java:270`, `:552`, `:366`, `:839`, `:925`, `:950`, `:958`; `ChatThreadMapperHelper.java:264`; `ChatMessageMapper.java:156`, `:171`, `:186`, `:281`; `ChatMessage.java:213`, `:227` |
| `ChatTicketRefResponse` (`boardId` required by the web and mobile schemas) | existing | `apps/kazan/chat/dto/response/ChatTicketRefResponse.java:19`; `frontend/apps/kazan/features/chat/schemas/index.ts:484`, `frontend/apps/kazan-mobile/lib/schemas/chat.ts:319` |
| `TicketQueryService.findEntitiesByIds` (live only); `findBoardIdsIncludingDeleted` | existing; new | `apps/kazan/ticket/service/TicketQueryService.java:89`; Ticket and Board are soft-deleted (`Ticket.java:69`) |
| `ChatChannelQueryService.canRead(organizationId, userId, channelId)` | existing | `apps/kazan/chat/service/ChatChannelQueryService.java:76` |
| Chat token grammar on the web: patterns, plain text, renderer, composer serializer | existing | `frontend/apps/kazan/features/chat/schemas/index.ts:140`, `:142`; `features/chat/lib/chat-message-text.ts:12`; `features/chat/lib/render-chat-markdown.tsx:74`, `:75`; `features/chat/components/chat-composer.tsx:175` |
| Chat token grammar on mobile | existing | `frontend/apps/kazan-mobile/lib/schemas/chat.ts:99`, `:101`; `components/chat/chatMentions.ts:224`; `components/chat/chatTicketRefs.ts:26` (both with `__tests__`) |
| `apps/kazan/chat/helper/ChatTextHelper` (key extraction, plain rendering, truncate), `apps/kazan/chat/helper/ChatMessageMentionProvider`, `packages/shared/src/lib/mention-tokens.ts`, migrations `V1_2_271__Shrine_Add_Entity_Mention_Snapshot_Columns.sql`, `V1_2_222__Shrine_Backfill_Chat_Mentions.sql`, `V1_2_223__Kazan_Drop_Chat_Mention_Tables.sql` | new | `ChatTokenParser.java`, `ChatRealtimeDestinationAuthorizer.java:49`, `packages/shared/package.json:79` (`./lib/*` export) |
| Only search endpoint: `GET /kazan/chat/search` (ILIKE) | existing | `apps/kazan/chat/controller/rest/ChatController.java:445`, `apps/kazan/chat/repository/ChatMessageRepository.java:824` |
| `com.korur.oba.connect.inbox` | new | layout of `connect/push`; `connect/notification` is email delivery and `connect/realtime` transport only |
| `com.korur.oba.shrine.mention` (enums, entity, repository, provider, registry, parser, service, mapper `EntityMentionMapper`, controller, listener) | new | layout of `shrine/access`; registry modelled on `RealtimeDestinationAuthorizerRegistry` |
| Providers `TicketMentionProvider`, `CompliancePolicyMentionProvider`, `TicketCommentMentionProvider` (`apps/kazan/*/helper/`), `KalkanPageMentionProvider` (`apps/kalkan/page/helper/`), `RelationMentionProvider` (`apps/otak/relation/helper/`), `DocumentMentionProvider` (`shrine/document/helper/`), `UserMentionProvider` (`shrine/organization/helper/`) | new | `ChatRealtimeDestinationAuthorizer.java:49` (an app's implementation of a cross-app interface) |
| Migrations `V1_2_219__Shrine_Create_Inbox_Notifications.sql`, `V1_2_220__Shrine_Create_Entity_Mentions.sql` | new | `V1_2_101`; renumber at merge if taken |
| Frontend models: shared feature, client, exports | existing | `packages/shared/src/features/attachments/` (`constants/api-routes.ts:8`, `hooks/use-attachments.ts:9`), `packages/shared/src/api/client.ts:10`, `packages/shared/package.json:92` |
| `appUrl(id)`; `Command`, `Popover` | existing | `packages/shared/src/constants/apps.ts:27`; `packages/ui/src/components/command.tsx`, `popover.tsx` |
| Kazan realtime hooks | existing | `apps/kazan/features/chat/hooks/use-chat-realtime.ts:149`, `apps/kazan/features/realtime/hooks/use-realtime-subscription.ts` |
| Shell header actions (six shells) | existing | `apps/kazan/components/layout/kazan-app-shell.tsx:103`, `:120`; same `actions` in `apps/{account,kalkan,skills,otak,ulak}/components/layout/*shell.tsx` |
| Account notifications placeholder, menu entry | existing | `apps/account/app/[locale]/(dashboard)/notifications/page.tsx:20`, `apps/account/components/layout/account-shell.tsx:45` |
| Chat deep link | existing | `apps/kazan/features/chat/lib/chat-route.ts:32` |
| Shared Markdown editor (`tiptap-markdown`, extensions list), chat mention node with token serializer | existing | `packages/shared/src/components/markdown-editor.tsx:56`, `:961`; `apps/kazan/features/chat/components/chat-composer.tsx:171`, `:431` |
| Editor users: ticket description, Kalkan page form, policy body (read-only) | existing | `apps/kazan/features/tickets/components/ticket-form-fields.tsx:1069`, `apps/kalkan/features/pages/components/page-form.tsx:190`, `apps/kazan/features/compliance/components/detail/compliance-detail-layout.tsx:152` |
| Comment rendering `renderChatMarkdown`; comments mount | existing | `apps/kazan/features/chat/lib/render-chat-markdown.tsx:529`, `ticket-form-fields.tsx:1129` |
| Detail pages for the panel | existing | `apps/kazan/app/[locale]/(dashboard)/compliance/policies/[ref]/page.tsx:28`, `apps/kalkan/app/[locale]/(dashboard)/pages/[pageId]/page.tsx:23`, `apps/otak/app/[locale]/(dashboard)/relations/[id]/page.tsx:29`, `apps/otak/app/[locale]/(dashboard)/documents/[id]/page.tsx:24` |
| `packages/shared/src/features/{inbox,mentions}/` | new | `features/attachments/` |

## 4. Technical design

### 4.1 Domain

Inbox: `connect/inbox` is a sibling of `notification`, `push` and `realtime`; it knows no producing domain. A producer listener in the producing app (`@Async(InboxConstant.EXECUTOR_BEAN_NAME)`, `@TransactionalEventListener(AFTER_COMMIT)`, catch, log at error, no re-throw, as `IncidentPushListener`) filters recipients and calls `InboxService.notify`; `notify` saves rows and publishes `InboxChangedEvent(organizationId, userIds)`; `InboxRealtimeListener` (`@Async(RealtimeConstant.EXECUTOR_BEAN_NAME)`, after commit) reads each user's unread count and calls `publishToUser(userId, organizationId, "/queue/inbox", InboxUnreadSignal)`. Mark read publishes the same event.

Mentions: `shrine/mention` owns the table, the `MentionEntityType` enum, the parser and the registry. Each type has exactly one `MentionProvider` bean in the app that owns the entity, which applies that app's read rules (board membership for tickets, organization role MEMBER for policies as on `CompliancePolicyController`, Kalkan level on pages of the request's organization, Otak and Kazan app access). The registry refuses to start when a constant has no provider or two. `MentionQueryService` first keeps only types whose app the caller can open (`hasAppAccess`), then asks the providers. Mentions are written only by `MentionService.syncMentions`, which an app calls inside its own save transaction; nothing else creates or deletes a row. A soft delete of a source keeps its rows (4.5). `MentionInboxListener` turns new user mentions into inbox notifications. There is one token grammar and one parser (`MentionParser`) for all of oba, chat included, and one mention table: chat's user mentions, `@here` recipients (`viaBroadcast`), pull request reviewers and ticket snapshots (`targetLabel`) are rows with source `CHAT_MESSAGE`. Chat keeps only its behaviour: `@everyone` as the message flag `mentions_everyone`, unread mention counts (its native queries read `shrine.entity_mentions`, as they already join `shrine.organization_members`), push and the ticket chips.

### 4.2 Data model

`InboxNotification` extends `BaseEntity`, table `shrine.inbox_notifications`, plain UUID columns: `organizationId`, `recipientId` not null; `actorId` nullable; `app` (`App`, `VARCHAR(16)`); `kind` (`InboxNotificationKind`: `TICKET_ASSIGNED`, `CHAT_MENTION`, `REVIEW_REQUESTED`, `MENTIONED`, the last used from Phase 3); `subject` 1 to 300 (snapshot, "KZN-311 Title"); `path` 1 to 500, starts with `/`, not `//`; `readAt` nullable.

`EntityMention` extends `BaseEntity`, table `shrine.entity_mentions`: `organizationId`; `sourceType`, `targetType` (`MentionEntityType`, `VARCHAR(32)`, no database check so a type needs no migration); `sourceId`, `targetId` UUID; `createdById` nullable (the author of the save that added it). Every row is a mention, so there is no kind or origin column. Rows are deleted, not soft deleted: a mention is derived from text and is no record. From P3-U2: `viaBroadcast` boolean not null default false (a user reached by chat's `@here` without being named); `targetLabel` nullable `VARCHAR(600)` (the target's label at the last save, `{key} {title}` for a ticket, the display name for a user; only the source's own app may show it, also when the target is deleted, and to every reader of the source only where the author alone can edit the source, as with a chat message; any other source resolves labels for the current reader with `resolveReadable`, and the mention endpoints never return it); `position` integer not null default 0 (zero-based order among the source's targets of the same type: text order, then extra users, then broadcast users).

`MentionEntityType` constants, each with `Optional<App>` (`findApp()`, as `StorageEntityType.findResourceAccessType`) and one flag `tokenTarget` (may appear in a `<#type:uuid>` token). `USER` is a target only through `<@uuid>`. `CHAT_MESSAGE` sync never publishes `MentionsAddedEvent`, because chat notifies its own mentions (P1-U4).

| Constant | App | Role in a mention | Added in |
|---|---|---|---|
| `USER` | none | target (`<@uuid>`) | P2-U1 |
| `TICKET`, `COMPLIANCE_POLICY` | KAZAN | source and `#` target | P2-U3 |
| `KALKAN_PAGE` | KALKAN | source and `#` target | P2-U4 |
| `RELATION`, `DOCUMENT` | OTAK | `#` target | P2-U4 |
| `TICKET_COMMENT` | KAZAN | source | P3-U3 |
| `CHAT_MESSAGE` | KAZAN | source, never notifies | P3-U8 |

### 4.3 Migrations

1. `V1_2_219__Shrine_Create_Inbox_Notifications.sql`: the columns above (`TIMESTAMP WITH TIME ZONE` for times); every constraint named as in `V1_2_101`: `inbox_notifications_pk`; FKs `inbox_notifications_organization_id_fk` (to `shrine.organizations`) and `inbox_notifications_recipient_id_fk` (to `shrine.users`) ON DELETE CASCADE, `inbox_notifications_actor_id_fk` ON DELETE SET NULL; checks `inbox_notifications_app_ck`, `inbox_notifications_kind_ck`, `inbox_notifications_path_ck` (`path ~ '^/[^/]'`); indexes, one per FK: `inbox_notifications_recipient_list_idx (recipient_id, organization_id, created_at DESC, id)` (covers `recipient_id`), partial `inbox_notifications_unread_idx (recipient_id, organization_id) WHERE read_at IS NULL`, `inbox_notifications_organization_id_idx`, `inbox_notifications_actor_id_idx`.
2. `V1_2_220__Shrine_Create_Entity_Mentions.sql`: `entity_mentions_pk`; FKs `entity_mentions_organization_id_fk` CASCADE and `entity_mentions_created_by_id_fk` (to `shrine.users`) SET NULL; check `entity_mentions_not_self_ck` not (`source_type = target_type AND source_id = target_id`); unique `entity_mentions_uk (organization_id, source_type, source_id, target_type, target_id)` (covers `organization_id`); indexes `entity_mentions_target_idx (organization_id, target_type, target_id)` and `entity_mentions_created_by_id_idx (created_by_id)`, so a user delete does not scan the table.
3. `V1_2_271__Shrine_Add_Entity_Mention_Snapshot_Columns.sql` (P3-U2): adds `via_broadcast BOOLEAN NOT NULL DEFAULT FALSE`, `target_label VARCHAR(600) NULL`, `position INTEGER NOT NULL DEFAULT 0`, check `entity_mentions_position_ck` (`position >= 0`). No new FK. Chat's lookups use `entity_mentions_uk` (one message and user) and `entity_mentions_target_idx` (a user's share mentions).
4. `V1_2_222__Shrine_Backfill_Chat_Mentions.sql` (P3-U9), for every message, soft-deleted ones included (the store keeps rows of soft-deleted sources, 4.5, and chat's tables hold them too), organization from the message, `created_by_id` the author, source `CHAT_MESSAGE`: every `chat_message_mentions` row as target `USER` `user_id`, `via_broadcast = via_here`, `position` = row number per message ordered by `via_here`, `created_at`, `id`, minus 1 (reviewer rows of share entries included); every `chat_message_ticket_refs` row with a `ticket_id` as target `TICKET`, `target_label = ticket_key || ' ' || ticket_title`, `position` copied. `created_at` is copied, because the share unread rule compares it with the read state. `ON CONFLICT ON CONSTRAINT entity_mentions_uk DO NOTHING`.
5. `V1_2_223__Kazan_Drop_Chat_Mention_Tables.sql` (P3-U12): `DROP TABLE kazan.chat_message_mentions` and `kazan.chat_message_ticket_refs` with their indexes. It copies nothing again: once P3-U11 is live the store is the only truth, and a copy would bring back mentions removed by later edits.

### 4.4 API contract

All endpoints need `X-Organization-ID`, take `@GetUser User user` and answer `CustomResponse` via `ResponseUtil`.

Inbox, `@Tag(name = "Inbox | Notification Management")`, GUEST: `GET /inbox/notifications` (`InboxNotificationQueryRequest extends QueryRequest`: `unread` Boolean, `app` App; sort `createdAt` desc then `id`), `GET /inbox/notifications/unread-count`, `PUT /inbox/notifications/{notificationId}/read` (404 `INB_NOT_001`), `PUT /inbox/notifications/read-all`. Both `PUT` endpoints answer `InboxUnreadCountResponse`, the count after the change.

```java
record InboxNotificationResponse(UUID id, App app, InboxNotificationKind kind, String subject, String path,
        InboxActorResponse actor /* nullable */, Instant createdAt, Instant readAt /* nullable */) {}
record InboxUnreadCountResponse(int unreadCount) {}
record InboxUnreadSignal(String type /* INBOX_UNREAD_CHANGED */, int unreadCount) implements RealtimeSignal {}
```

Mentions, `@Tag(name = "Mention | Mention Management")`, all GUEST and read-only (writes happen through the source's own save endpoint and its role):

| Method and path | Request | Response and errors |
|---|---|---|
| `GET /mentions/targets` (the list of mention targets) | `MentionTargetQueryRequest extends QueryRequest`, bound with `@Valid @ModelAttribute @ParameterObject`: `search` `@NotBlank`, 2 to 100; `types` (`List<MentionEntityType>`, null = every searchable type); `amount` overridden as in `LessonQueryRequest`, 1 to 20 per type, default 10; `page`, `sortBy`, `sortDirection` ignored (first page per type, ordered by label) | `List<MentionTargetResponse>`, grouped by type; 422 `GEN_VAL_001` on `search`, `types` or `amount` |
| `POST /mentions/resolve` | `MentionResolveRequest(List<MentionKeyRequest> items)`, `@NotNull @Size(min = 1, max = 100)` | `List<MentionTargetResponse>` of the readable ones only; 422 `GEN_VAL_001` on 0 or 101 items; 400 on an unknown type (unreadable body) |
| `GET /mentions/mentioned-in` | `MentionedInQueryRequest` (`type`, `id`, both `@NotNull`), bound with `@Valid @ModelAttribute @ParameterObject` | `List<MentionSourceResponse>`, newest first; 404 `MEN_NOT_001`; 422 `GEN_VAL_001` on a missing or unknown `type` or `id`, as `AgentRunListIT` asserts for an unknown filter value |

```java
record MentionKeyRequest(@NotNull MentionEntityType type, @NotNull UUID id) {}
record MentionTargetResponse(MentionEntityType type, UUID id, String label, App app /* nullable */, String path) {}
record MentionSourceResponse(MentionTargetResponse source, Instant mentionedAt) {}
```

### 4.5 Service layer

```java
interface InboxService { void notify(InboxNotifyCommand c); InboxUnreadCountResponse markRead(UUID orgId, UUID userId, UUID id);
                         InboxUnreadCountResponse markAllRead(UUID orgId, UUID userId); }
interface InboxQueryService { Page<InboxNotificationResponse> list(UUID orgId, UUID userId, InboxNotificationQueryRequest r);
                              int countUnread(UUID orgId, UUID userId); }
interface MentionProvider { MentionEntityType type();
    List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount);
    Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids);
    Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds); }
interface MentionService { void syncMentions(MentionSyncCommand c); }
record MentionSyncCommand(UUID organizationId, MentionEntityType sourceType, UUID sourceId, UUID actorId, String text,
        List<UUID> extraUserIds, Set<UUID> broadcastUserIds) {}
record MentionRow(MentionEntityType targetType, UUID targetId, String targetLabel, int position, boolean viaBroadcast, Instant createdAt) {}
// MentionQueryService, internal (no endpoint), one query: rows by source id, in position order
Map<UUID, List<MentionRow>> listBySources(UUID orgId, MentionEntityType sourceType, Collection<UUID> sourceIds);
record ParsedMentions(List<UUID> userIds, boolean mentionsEveryone, boolean mentionsHere, List<MentionToken> entities) {}
record MentionToken(MentionEntityType type, UUID id) {}
```

Inbox rules: `notify` drops the actor, duplicates and agents, validates subject and path (`IllegalArgumentException` on a programming error); `markRead` sets `readAt` from the injected `Clock` only when null; `markAllRead` is one bulk update; `list` and `countUnread` keep apps the user can open now.

Mention rules: `MentionProviderRegistry` maps each constant to its provider and throws `IllegalStateException` at startup on a missing or duplicate provider. Providers search through the owning app's query service, which reuses that entity's `Specification` search predicate (section 3: escaped LIKE, case ignored, on key and title or name; a new organization-scoped repository query for Kalkan page titles, which have no `Specification`), skip deleted rows, return only readable entities, and build `path` relative to the app (`/ticket/{key}`, `/compliance/policies/{key}`, `/pages/{id}`, `/relations/{id}`, `/documents/{id}`). `GET /mentions/mentioned-in` first resolves the object itself as the caller (absent is 404), loads incoming rows in one query, groups source ids by type, resolves each group once as the caller, and drops what is not returned.

`syncMentions` runs in the caller's transaction (`Propagation.MANDATORY`: a call without one is refused, so a sync never commits apart from the source's save) and takes an advisory lock per source before it reads the existing rows, so two saves of one source queue up: `MentionParser` reads tokens outside code (`<@uuid>` user; `<@everyone>` and `<@here>` as flags that only chat reads; `<#type:uuid>` with `type` the lowercase name of a `tokenTarget` constant; legacy `<#uuid>` read as `<#ticket:uuid>`; any other form is plain text) and also offers the code masking and a token replacement walk that chat uses for plain rendering; sync drops a token for the source itself, keeps at most 500 targets from the text (users first, then entities, each in text order; the number left out is logged), keeps targets the actor can read (labels from the same `resolveReadable` call), adds `extraUserIds` (chat's pull request reviewers, which have no text) as direct user mentions and `broadcastUserIds` (chat's `@here` recipients) with `viaBroadcast` true unless also named (neither list is capped), keeps a row whose target stays (its `createdAt` too, which chat's share unread rule reads) with the new label, position and `viaBroadcast`, deletes the rows no longer present and inserts the new ones; every non-chat caller passes both lists empty. It publishes `MentionsAddedEvent(organizationId, sourceType, sourceId, actorId, List<UUID> newUserIds)` when direct users were added. Deletion rule, the same for every source (tickets, comments, policies, Kalkan pages, chat messages; all are soft-deleted): a soft delete keeps the source's rows and calls nothing; every provider's `resolveReadable` skips deleted rows, so a deleted source is hidden from "Mentioned in" and a deleted target renders as "Restricted item"; a restore (a Kalkan page with the subpages its delete took, a ticket) shows them again with no re-sync, because the rows never changed. No code path hard-deletes a source, so there is no delete method on `MentionService`; L-U3 removes rows whose source no longer exists if a purge is ever added. `MentionInboxListener` (after commit, async on the inbox executor, catch and log) resolves the source as the actor, keeps recipients with the source's app (`findUserIdsWithAppAccess`) and `filterReaders`, and calls `notify` with kind `MENTIONED`.

### 4.6 Client

Phase 1, `packages/shared/src/features/inbox/` (export `@oba/shared/features/inbox`): zod schemas, `INBOX_ROUTES`, api, `INBOX_KEYS = { all, list(orgId, filters), unreadCount(orgId) }`, `useInboxUnreadCount` (`refetchInterval: 60_000`, `refetchOnWindowFocus`), `useInboxNotifications`, `useMarkInboxRead`, `useMarkAllInboxRead` (invalidate `INBOX_KEYS.all`, error toast), `lib/app-path-url.ts` (`appPathUrl(app, path) = appUrl(app.toLowerCase()) + path`, reused by mentions), `components/inbox-bell.tsx`, `components/inbox-item.tsx` (`t("inbox.kinds.<KIND>", { actor, subject })`). `<InboxBell />` before `<AppSwitcher />` in six shells; Kazan `features/inbox/components/inbox-realtime-sync.tsx` beside `<ChatUnreadTitle />` writes `/user/queue/inbox` signals into the count cache; Account `notifications/page.tsx` renders `features/inbox/components/inbox-page.tsx`.

Phase 2, `packages/shared/src/features/mentions/` (export `@oba/shared/features/mentions`): schemas, `MENTION_ROUTES` (`TARGETS = "/mentions/targets"`, `RESOLVE`, `MENTIONED_IN`), api, `MENTION_KEYS = { all, mentionedIn(orgId, type, id), targets(orgId, filters), resolve(orgId, keys) }`, `useMentionedIn`, `useMentionTargets` (`{ search, types, amount }` as query parameters; enabled at 2 characters, 250 ms debounce; used by the editor in Phase 3), `useResolveMentions`; `components/mentioned-in-panel.tsx` (props `type`, `id`; one read-only section "Mentioned in", with empty, loading and error states; no actions). Strings under `mentions` in shared locales (en, nl, tr).

Phase 3: `packages/shared/src/components/markdown-editor-mention.ts` (new): an `EntityMention` node (`@tiptap/extension-mention`, already a dependency of Kazan; add to `@oba/shared`) with two suggestions (`@` users via `types=USER`, `#` other types, both through `useMentionTargets` in a `Command` list), Markdown serialize to the token (tickets as `<#ticket:uuid>`), Markdown parse of tokens back to nodes (legacy `<#uuid>` included), using the grammar in `packages/shared/src/lib/mention-tokens.ts` (patterns and a tokenizer that skips code), which web and mobile chat also import from P3-U13; labels come from one `useResolveMentions` call; an unresolved token renders "Restricted item". `MarkdownEditor` gains an opt-in `mentions?: boolean` prop. Ticket comments keep `renderChatMarkdown`, which learns typed tokens in P3-U13.

### 4.7 Later layers (not in phases 1 to 3)

L-U1 preferences per user and kind (`shrine.inbox_preferences`) on Account `/notifications`. L-U2 the inbox fans out to email and push per preference, replacing producer-side push listeners. L-U3 retention: delete read notifications older than 90 days, and mentions whose source no longer exists (none today: every source is soft-deleted, 4.5); a mention of a deleted target stays, because its source shows the `targetLabel` snapshot. L-U4 move `RealtimeProvider` into `@oba/shared` so every app gets the live badge.

## 5. Access control

Every endpoint: JWT, `X-Organization-ID` membership, role via `@RequiredUserAccess` (GUEST for every inbox and mention endpoint), checked by `RequiredUserAccessInterceptor`; `RequiredUserAccessCoverageUnitTest` must keep passing. Inbox rows are filtered by `recipientId = user.id` and the header organization, so foreign rows are 404; rows of a lost app are hidden, not deleted. The inbox realtime authorizer (consumer `inbox`) claims only `/user/queue/inbox`; the signal carries only a count.

Mentions: there is no mention write endpoint; a mention is stored only when its source is saved through that source's own endpoint and role. Every read goes through the caller's app access and the owning app's provider (policies also need role MEMBER, so a GUEST never sees a policy title through targets, resolve, "Mentioned in" or a MENTIONED notification; a Kalkan page id of another organization is never loaded, because the provider loads pages through the organization-scoped `getEntities` before `resolveLevels`), so the panel never reveals the label of a source the caller cannot read; a hidden source is omitted, not counted. Mention sync drops tokens the author cannot read, and a mention notification reaches only users who can read the source. Rows carry the organization and every query filters by it. A `targetLabel` is taken only for a target the author could read and is shown only by the source's own app, and to every reader of the source only where the author alone can edit it (chat shows the ticket key and title to every channel reader, as today); `/mentions/*` never returns it.

## 6. Integration points

Phase 1: `TicketAssigneesAddedEvent` gains `String ticketTitle` after `ticketKey` (set at `TicketServiceImpl.java:1014`, test helper `TicketAgentRoutineListenerUnitTest.java:178`); `ChatInboxListener` keeps `ChatPushRequestedEvent` recipients of kind `MENTION` and `REVIEW`, path `/chats?channelId={channelId}&jump={messageId}` plus `&thread={threadId}`. Phase 2: providers call only their app's query services (rule: another domain only through its service); new search methods, built on the existing `Specification` search predicates, and `KalkanPageQueryService.getEntities` are added to those services. Phase 3: Kazan, Kalkan and chat services call `MentionService.syncMentions` after their save (chat in `postMessage`, `forwardMessage`, `editMessage`); their deletes and restores call nothing (4.5); chat moves into the store in five steps that keep its behaviour (P3-U8 writes both stores, P3-U9 copies history, P3-U10 reads the store, P3-U11 stops writing its tables, P3-U12 drops them a release later); the ticket chip takes key and title from `targetLabel` and `boardId` from the ticket through `TicketQueryService.findBoardIdsIncludingDeleted` (new), as chat may not read the ticket repository; a Kalkan page passes all its translations' bodies joined, so a mention in one locale survives a save of another. No external service.

## 7. Implementation units

Every unit below is one PR and one Kazan sub-ticket, in merge order inside its phase. Each carries its own tests. Backend commands run in `backend/`, frontend commands in `frontend/`. Unit-level conventions: load the skills `backend-new-feature-checklist`, `backend-persistence`, `backend-service-cqrs`, `backend-controller-dto`, `backend-access-control`, `backend-testing` for backend units and `frontend-new-feature-checklist`, `frontend-data` for frontend units.

### Phase 1: inbox

#### P1-U1 Inbox table and entity
- **Goal:** the inbox table, its entity and the inbox executor exist.
- **Scope:** oba, backend. Migration `V1_2_219` (4.3); `connect/inbox/{entity/InboxNotification,enums/InboxNotificationKind,repository/InboxNotificationRepository,constant/InboxConstant,exception/ExceptionDomainInboxError,config/InboxConfig}` (4.2). Out: `notify`, endpoints, realtime, producers.
- **Depends on:** none.
- **Acceptance criteria:** migration applies on an empty and a current database; the named checks refuse an unknown `app` or `kind` and a path `//x` or `x`; deleting a recipient deletes its rows and deleting an actor sets `actor_id` null; the entity maps every column; executor bean core 2, max 4, queue 500.
- **Verification:** `mvn test -Dtest='InboxConfigUnitTest'`; `mvn verify -Dit.test='InboxMigrationIT'` green.
- **Size estimate:** 500 counted lines, tests included (about 330 production: migration 45, entity 85, enum 35, repository 30, constant 70, error enum 45, config 70; migration IT 120, config test 50).

#### P1-U1b Inbox notify
- **Goal:** producers can store notifications with `InboxService.notify`.
- **Scope:** oba, backend. `connect/inbox/{validator/InboxNotificationValidator,service/InboxService(+impl),event/InboxChangedEvent,constant/InboxServiceLogConstant}` (4.5, `notify` only). Out: endpoints, realtime, producers.
- **Depends on:** P1-U1.
- **Acceptance criteria:** `notify` saves one row per recipient minus actor, duplicates and agents; empty recipients saves nothing and publishes nothing; otherwise publishes `InboxChangedEvent` with the saved recipients; subject over 300 or path `//x` or `x` throws `IllegalArgumentException` from the validator before anything is saved.
- **Verification:** `mvn test -Dtest='InboxServiceImplUnitTest,InboxNotificationValidatorUnitTest'` green.
- **Size estimate:** 540 counted lines, tests included (about 290 production: validator 60, service interface 35, impl 120, event 30, log constants 45; unit tests 250).

#### P1-U2 Inbox list and unread count endpoints
- **Goal:** a member reads the inbox and its unread count.
- **Scope:** oba, backend. `connect/inbox/{dto,specification,mapper/InboxNotificationMapper,service/InboxQueryService(+impl),controller/InboxController}`: `GET /inbox/notifications`, `GET /inbox/notifications/unread-count`. `InboxNotificationMapper` is one hand-written `@Component` (`backend-mapper`, model `DocumentFolderMapper.java:46`) that looks actors up in one `UserQueryService.getUserEntitiesByIds` call per page. Out: writes.
- **Depends on:** P1-U1.
- **Acceptance criteria:** list paged, newest first, `unread` and `app` filters work, `amount` over 50 is 422 `GEN_VAL_001`; an app the user cannot open is excluded from list and count; another organization's rows never appear; actor names resolved in one batch; missing `X-Organization-ID` is 400; the mapper's unit test fills and asserts every field; coverage test passes.
- **Verification:** `mvn test -Dtest='Inbox*UnitTest,RequiredUserAccessCoverageUnitTest'`; `mvn verify -Dit.test='InboxQueryIT'` green.
- **Size estimate:** 560.

#### P1-U3 Mark read
- **Goal:** a member marks one or all notifications as read, and each change is announced inside the backend.
- **Scope:** oba, backend. `markRead`, `markAllRead`, the two `PUT` endpoints, one `InboxChangedEvent` per change, published inside its transaction. Out: the live signal (P1-U3b), frontend.
- **Depends on:** P1-U1b, P1-U2.
- **Acceptance criteria:** `PUT .../{id}/read` 200 and idempotent, a repeated read keeps the first read time; 404 `INB_NOT_001` for a foreign row or an app the user cannot open now; `PUT .../read-all` returns the count after the change, 0 unless a notification arrives at that moment, and leaves rows of closed apps unread; each change publishes one `InboxChangedEvent` that names the affected user, and a request that changes nothing publishes none.
- **Verification:** `mvn test -Dtest='Inbox*UnitTest'`; `mvn verify -Dit.test='InboxCommandIT'` green.
- **Size estimate:** 365 counted lines, tests not counted.

#### P1-U3b Live badge signal
- **Goal:** every inbox change sends the new unread count to the affected users' open realtime sessions.
- **Scope:** oba, backend. `InboxUnreadSignal`, `InboxRealtimeListener` with its log constants, `InboxRealtimeDestinationAuthorizer`, the queue and signal names in `InboxConstant`; `RealtimeSignalBus` as a spy in `ObaIntegrationTest`, signal assertions in `InboxCommandIT`. Out: frontend, producers, the notification list.
- **Depends on:** P1-U3.
- **Acceptance criteria:** each change publishes one signal per affected user to `/queue/inbox`, with that user's own count, read at send time and published for the organization of the event, so a session in another organization receives nothing; the payload holds only `type` and `unreadCount`; a failure for one user is logged, not thrown, the next user is still signalled and the endpoint still answers 200; the authorizer claims only `/user/queue/inbox` and its Javadoc says why no app check is needed; the listener's log lines carry a request id and the organization, and no logging context is left behind, also after a failure.
- **Verification:** `mvn test -Dtest='Inbox*UnitTest'`; `mvn verify -Dit.test='InboxCommandIT'` green.
- **Size estimate:** 220 counted lines, tests not counted.

#### P1-U4 Kazan producers
- **Goal:** ticket assignment, chat mentions and review requests create notifications.
- **Scope:** oba, backend. `ticketTitle` on `TicketAssigneesAddedEvent`; new `apps/kazan/ticket/listener/TicketInboxListener.java`, `apps/kazan/chat/listener/ChatInboxListener.java` (section 6). Out: comment mentions (Phase 3).
- **Depends on:** P1-U1b.
- **Acceptance criteria:** US-4; subject `"{key} {title}"` or the conversation name; recipients filtered by Kazan access; an inbox exception is logged at error and never reaches the producer.
- **Verification:** `mvn test -Dtest='TicketInboxListenerUnitTest,ChatInboxListenerUnitTest,TicketAgentRoutineListenerUnitTest'` green.
- **Size estimate:** 420.

#### P1-U5 Shared inbox feature
- **Goal:** every app can render the bell and its popover.
- **Scope:** oba, frontend. `packages/shared/src/features/inbox/**`, export in `packages/shared/package.json`, `inbox` strings in shared locales (4.6). Out: shell wiring.
- **Depends on:** P1-U2, P1-U3, P1-U3b.
- **Acceptance criteria:** US-1 badge rules; popover shows 10 items; click marks read and navigates to `appPathUrl`; mark all invalidates the count; errors show a toast.
- **Verification:** `cd packages/shared && bun test` green; `npx eslint packages/shared/src/features/inbox` clean.
- **Size estimate:** 560.

#### P1-U6 Bell in shells, Kazan live sync, Account page
- **Goal:** the bell appears in six apps and the full list on Account.
- **Scope:** oba, frontend. Six `*shell.tsx`, `apps/kazan/features/inbox/**`, `apps/account/features/inbox/**`, Account `notifications/page.tsx`, app locales.
- **Depends on:** P1-U5.
- **Acceptance criteria:** US-1 to US-3; Kazan sync writes a valid signal into the cache, ignores an invalid one and refetches on resync; Account list paged with `unread` in the URL (nuqs).
- **Verification:** `bun test` in `apps/kazan` and `apps/account`; `npm run typecheck` in both; `npx eslint` on changed paths clean.
- **Size estimate:** 450.

### Phase 2: mention core

#### P2-U1 Mention table, type registry and user provider
- **Goal:** the mention store and a registry that refuses a type without its provider exist.
- **Scope:** oba, backend. Migration `V1_2_220`; `shrine/mention/{enums/MentionEntityType,entity/EntityMention,repository,provider/MentionProvider,dto/internal/MentionTargetSummary,helper/MentionProviderRegistry,constant,exception/ExceptionDomainMentionError}`; `shrine/organization/helper/UserMentionProvider` (search members by display name). Enum holds `USER` only. Out: endpoints.
- **Depends on:** none.
- **Acceptance criteria:** migration applies, constraints of 4.3 hold (duplicate insert and self mention fail); the application starts with one provider per constant and fails with `IllegalStateException` naming the type when one is missing or doubled; `UserMentionProvider` returns active members only, label = display name, path empty.
- **Verification:** `mvn test -Dtest='Mention*UnitTest,UserMentionProviderUnitTest'`; `mvn verify -Dit.test='EntityMentionMigrationIT'` green.
- **Size estimate:** 450.

#### P2-U2 Mentioned-in and resolve endpoints
- **Goal:** members read where an object is mentioned and resolve token labels.
- **Scope:** oba, backend. `shrine/mention/{service/MentionQueryService(+impl),mapper/EntityMentionMapper,dto/request,dto/response,controller/MentionController}`: `GET /mentions/mentioned-in`, `POST /mentions/resolve`. `EntityMentionMapper` is one hand-written `@Component` (`backend-mapper`) that builds `MentionTargetResponse` and `MentionSourceResponse` from provider summaries; no `*MapperHelper`. Out: the targets list, sync (no write endpoint exists).
- **Depends on:** P2-U1.
- **Acceptance criteria:** US-5 with the codes of 4.4, tested with the `USER` type plus a test-only provider and rows inserted through the repository; resolve returns only readable items; 0 or 101 items is 422; a soft-deleted source is omitted and listed again once restored; another organization's rows never appear; coverage test passes.
- **Verification:** `mvn test -Dtest='Mention*UnitTest,RequiredUserAccessCoverageUnitTest'`; `mvn verify -Dit.test='MentionControllerIT'` green.
- **Size estimate:** 400.

#### P2-U3 Mention targets list and Kazan providers
- **Goal:** one list endpoint finds tickets, policies and members for autocomplete.
- **Scope:** oba, backend. `GET /mentions/targets` with `MentionTargetQueryRequest` (4.4) in `MentionController`; constants `TICKET`, `COMPLIANCE_POLICY`; `apps/kazan/ticket/helper/TicketMentionProvider`, `apps/kazan/compliance/helper/CompliancePolicyMentionProvider` (caller needs role MEMBER via `OrganizationMemberQueryService.findMember` and `OrganizationMemberRole.isAtLeast` in `search` and `resolveReadable`; `filterReaders` keeps `findActiveUserIdsByRoles(MEMBER, ADMIN, OWNER)`); search methods on `TicketQueryService` (board-member tickets, `TicketSpecification` search predicate) and `CompliancePolicyQueryService` (`CompliancePolicySpecification.bySearch`). Out: other apps.
- **Depends on:** P2-U1.
- **Acceptance criteria:** results grouped by type, at most `amount` per type; a ticket on a board the user is not a member of never appears; a user without Kazan access gets no Kazan types; a GUEST gets no `COMPLIANCE_POLICY` result from targets or resolve, and `filterReaders` drops GUESTs, so no MENTIONED notification from a policy reaches them; a ticket's label is `{key} {title}`; `search` blank, of 1 or of 101 characters, or `amount` 0 or 21 is 422 `GEN_VAL_001`; LIKE wildcards in `search` match literally; ticket `filterReaders` keeps board members only; `RequiredUserAccessCoverageUnitTest` passes.
- **Verification:** `mvn test -Dtest='TicketMentionProviderUnitTest,CompliancePolicyMentionProviderUnitTest,RequiredUserAccessCoverageUnitTest'`; `mvn verify -Dit.test='MentionTargetListIT'` green.
- **Size estimate:** 570.

#### P2-U4 Kalkan and Otak providers
- **Goal:** Kalkan pages, relations and documents can be searched and mentioned.
- **Scope:** oba, backend. Constants `KALKAN_PAGE`, `RELATION`, `DOCUMENT`; `apps/kalkan/page/helper/KalkanPageMentionProvider` (loads pages only through new `KalkanPageQueryService.getEntities(organizationId, pageIds)`, one query, then level VIEW via `resolveLevels` on their roots; never `getEntityById`; label = title in the page's first translation), `apps/otak/relation/helper/RelationMentionProvider`, `shrine/document/helper/DocumentMentionProvider`; search methods on their query services (Relation and Document `Specification` search predicates; an organization-scoped title query for Kalkan pages).
- **Depends on:** P2-U1.
- **Acceptance criteria:** a page below VIEW is never returned; a page id of another organization is never returned by targets, resolve or "Mentioned in", and `filterReaders` returns no reader for it, also for an OWNER; a GUEST gets no Otak types; deleted rows are skipped; paths as in 4.5.
- **Verification:** `mvn test -Dtest='*MentionProviderUnitTest'`; `mvn verify -Dit.test='MentionTargetListIT'` green.
- **Size estimate:** 560.

#### P2-U5 Shared mentions feature
- **Goal:** any app can show where an object is mentioned and search mention targets.
- **Scope:** oba, frontend. `packages/shared/src/features/mentions/**` (4.6), export, shared locales. Out: mounting.
- **Depends on:** P2-U2, P2-U3.
- **Acceptance criteria:** panel lists sources with icon, label and `appPathUrl` link; empty, loading and error states; no add or remove control; `useMentionTargets` calls `GET /mentions/targets` with `search`, `types` and `amount`, stays disabled below 2 characters and debounces.
- **Verification:** `cd packages/shared && bun test` green; eslint clean.
- **Size estimate:** 380.

#### P2-U6 Panel on five detail pages
- **Goal:** tickets, policies, Kalkan pages, relations and documents show "Mentioned in".
- **Scope:** oba, frontend. `ticket-form-fields.tsx` (below comments), `policy-detail-view.tsx`, Kalkan `page-view.tsx`, `relation-detail-view.tsx`, `document-detail-view.tsx`.
- **Depends on:** P2-U4, P2-U5.
- **Acceptance criteria:** each page renders the panel for its object; the empty state shows until Phase 3 (assumption 13).
- **Verification:** `bun test` and `npm run typecheck` in `apps/kazan`, `apps/kalkan`, `apps/otak`.
- **Size estimate:** 220.

### Phase 3: mentions everywhere

#### P3-U1 Mention parser
- **Goal:** one parser reads every mention token of oba.
- **Scope:** oba, backend. `shrine/mention/helper/MentionParser`, `ParsedMentions`, `MentionToken`, the code masking and the token replacement walk (4.5). Out: sync, app wiring.
- **Depends on:** P2-U1.
- **Acceptance criteria:** parser reads `<@uuid>`, `<@everyone>`, `<@here>`, `<#type:uuid>` and legacy `<#uuid>` (as `TICKET`), treats an unknown or non-token type as plain text, masks code exactly as `ChatTokenParser` does (its unit cases ported), counts a repeat once and keeps text order.
- **Verification:** `mvn test -Dtest='MentionParserUnitTest'` green.
- **Size estimate:** 380.

#### P3-U2 Mention snapshot storage
- **Goal:** `shrine.entity_mentions` can hold what a mention sync stores: label snapshot, position and broadcast flag.
- **Scope:** oba, backend. Migration `V1_2_271` (4.3); `EntityMention` fields `viaBroadcast`, `targetLabel`, `position`; `MentionSyncCommand`; `EntityMentionMapper.toEntity(command, target)`; `EntityMentionRepository` methods `findByOrganizationIdAndSourceTypeAndSourceId` and `lockSource`; constants. Out: sync, event, listener, reading by source, app wiring.
- **Depends on:** P3-U1, P2-U2.
- **Acceptance criteria:** a row written without the new columns gets their defaults; a negative position and a label over 600 characters are refused; `toEntity` copies every field of the command and the target; the command copies its collections in order and its `toString` leaves out the text; the source read returns only rows of that organization, source type and source id.
- **Verification:** `mvn test -Dtest='MentionSyncCommandUnitTest,EntityMentionMapperUnitTest,MentionQueryService*UnitTest'`; `mvn verify -Dit.test='EntityMentionMigrationIT,EntityMentionRepositoryIT,MentionControllerIT'` green.
- **Size estimate:** 270 counted lines, tests not counted.

#### P3-U2b Mention sync
- **Goal:** any app can store the mentions of a saved text with `MentionService.syncMentions`, so "Mentioned in" always equals the text.
- **Scope:** oba, backend. `shrine/mention/{service/MentionService(+impl),constant/service/MentionServiceLogConstant}` (4.5). Out: event, listener, `MentionRow`, `listBySources`, app wiring.
- **Depends on:** P3-U2.
- **Acceptance criteria:** sync adds and removes only rows of that source and organization, drops a self mention, unreadable targets and targets in an app closed to the actor; a kept row keeps its id, `createdAt` and `createdById` and takes the new label, position and `viaBroadcast`; an identical sync changes no row; a ticket label is `{key} {title}`; `extraUserIds` are stored as direct rows, `broadcastUserIds` with `viaBroadcast` true unless also named; empty text removes every row that came from the text; a call outside a transaction is refused and a failed save leaves no mention change; two saves of one source at the same time both succeed; no log line holds a label or the text.
- **Verification:** `mvn test -Dtest='MentionService*UnitTest,EntityMentionMapperUnitTest,MentionQueryService*UnitTest'`; `mvn verify -Dit.test='MentionServiceIT,EntityMentionRepositoryIT,MentionControllerIT'` green.
- **Size estimate:** 290 counted lines, tests not counted.

#### P3-U2c Mention notifications and reading by source
- **Goal:** new mentions notify, and an app can read the mentions of its sources.
- **Scope:** oba, backend. `MentionsAddedEvent`, published by `syncMentions`; `shrine/mention/listener/MentionInboxListener`; `MentionRow`; `MentionQueryService.listBySources`; the ticket key encoded as one path segment in `TicketMentionProvider`. Out: app wiring.
- **Depends on:** P3-U2b, P1-U1b.
- **Acceptance criteria:** the event is published only when direct users were added and lists only those; `listBySources` returns rows of one organization in position order, in one query; `MentionRow.toString` leaves out the label; the listener notifies readers of the source except the actor, logs and swallows failures; a ticket key with `/`, `..` or a space gives a path to that ticket only.
- **Verification:** `mvn test -Dtest='MentionService*UnitTest,MentionQueryService*UnitTest,MentionInboxListenerUnitTest'` and an integration test for `listBySources` green.
- **Size estimate:** 350 to 400 counted lines, tests not counted.

#### P3-U3 Kazan sources: descriptions, comments, policies
- **Goal:** saving a ticket, comment or policy updates its mentions.
- **Scope:** oba, backend. Calls in `TicketServiceImpl.createTicket/updateTicket`, `CommentServiceImpl` (three methods), `CompliancePolicyService` impl (create, update); deletes and restores unchanged (4.5); constant `TICKET_COMMENT` with `apps/kazan/comment/helper/TicketCommentMentionProvider` (label "{ticketKey} comment", path of the ticket).
- **Depends on:** P3-U2c, P2-U3.
- **Acceptance criteria:** US-6 for these sources; agent comments sync too; a deleted ticket, comment or policy keeps its rows and is hidden under its targets' "Mentioned in"; a restored ticket is listed again without a save; a mention in a description is listed under the target's "Mentioned in".
- **Verification:** `mvn test -Dtest='TicketServiceImplUnitTest,CommentServiceImplUnitTest,TicketCommentMentionProviderUnitTest'`; `mvn verify -Dit.test='TicketMentionIT'` green.
- **Size estimate:** 420.

#### P3-U4 Kalkan pages as mention sources
- **Goal:** saving a Kalkan page updates its mentions.
- **Scope:** oba, backend. Calls in `KalkanPageServiceImpl.createPage/updatePage/upsertByPath` with all translation bodies joined; `deletePage` and `restorePage` unchanged (4.5).
- **Depends on:** P3-U2c, P2-U4.
- **Acceptance criteria:** a mention only in the Dutch body survives a save of the English body; a user without VIEW on the page is not notified; a deleted page and the subpages its delete took are hidden under their targets' "Mentioned in", and `restorePage` brings them all back with their mentions, without a save.
- **Verification:** `mvn test -Dtest='KalkanPageServiceImplUnitTest'`; `mvn verify -Dit.test='KalkanPageMentionIT'` green.
- **Size estimate:** 260.

#### P3-U5 Mention node in the shared Markdown editor
- **Goal:** the shared editor writes and shows `@` and `#` chips.
- **Scope:** oba, frontend. New `packages/shared/src/lib/mention-tokens.ts` (grammar and tokenizer, 4.6), new `packages/shared/src/components/markdown-editor-mention.ts`, `mentions` prop and extension in `markdown-editor.tsx`, `@tiptap/extension-mention` in `packages/shared/package.json`, locales. Out: enabling it in apps.
- **Depends on:** P2-U5.
- **Acceptance criteria:** chip round trip Markdown to editor to Markdown is lossless; tickets serialize as `<#ticket:uuid>` and legacy `<#uuid>` parses to the same chip; the tokenizer skips code as the backend parser does; unresolved tokens render "Restricted item"; without `mentions` the editor behaves as today.
- **Verification:** `cd packages/shared && bun test` (including `markdown-editor.test.ts`) green.
- **Size estimate:** 580.

#### P3-U6 Enable mentions in apps
- **Goal:** users mention in ticket descriptions and Kalkan pages and see chips in policies (comments get typed chips in P3-U13).
- **Scope:** oba, frontend. `mentions` on `ticket-form-fields.tsx:1069`, `page-form.tsx:190`, `compliance-detail-layout.tsx:152`.
- **Depends on:** P3-U3, P3-U4, P3-U5.
- **Acceptance criteria:** US-6 end to end for descriptions, pages and policies.
- **Verification:** `bun test` and `npm run typecheck` in `apps/kazan`, `apps/kalkan`.
- **Size estimate:** 300.

#### P3-U7 Chat on the shared parser
- **Goal:** chat reads its tokens with `MentionParser`, and `ChatTokenParser` is gone.
- **Scope:** oba, backend. Delete `apps/kazan/chat/helper/ChatTokenParser.java` and move its test cases; new `apps/kazan/chat/helper/ChatTextHelper` keeps the chat-only parts (`extractTicketKeys`, `normalizeTicketKey`, `renderPlain`, `renderUsersPlain`, `truncate`) on top of the shared masking and token walk, `renderPlain` taking ticket labels as `Map<UUID, String>`; callers in section 3 switch from `ChatTokens` to `ParsedMentions` (chat's ticket ids are the `TICKET` tokens, other types are ignored here); `USER_TOKEN_PATTERN` and `TICKET_TOKEN_PATTERN` leave `ChatConstant`; `forwardedContent` replaces both ticket token forms. `MAX_TICKET_REFS` counts every entity token of a message. Out: the mention table.
- **Depends on:** P3-U1.
- **Acceptance criteria:** every existing chat unit and integration test passes unchanged apart from imports; a message with `<#ticket:uuid>` stores the same ticket reference, push and unread mention as one with `<#uuid>`; plain rendering (search snippets, push body, forward) gives the same text for both forms; an inaccessible ticket in either form is still refused with the existing error; `<#kalkan_page:uuid>` in chat is accepted and kept as written.
- **Verification:** `mvn test -Dtest='ChatTextHelperUnitTest,MentionParserUnitTest,Chat*UnitTest'`; `mvn verify -Dit.test='Chat*IT'` green; `grep -rn ChatTokenParser backend/src` empty.
- **Size estimate:** 480 counted lines (most of the parser body moves, not grows).

#### P3-U8 Chat writes the mention store
- **Goal:** every chat save also writes its mentions to `shrine.entity_mentions`, so the store is complete before chat reads it.
- **Scope:** oba, backend. Constant `CHAT_MESSAGE`; `MentionsAddedEvent` skipped for it; new `apps/kazan/chat/helper/ChatMessageMentionProvider` (no search; `resolveReadable` skips deleted messages; `resolveReadable` and `filterReaders` via `ChatChannelQueryService.canRead` once per distinct channel; label = channel or direct conversation name; path `/chats?channelId={channelId}&jump={messageId}`, plus `&thread={threadId}`); `syncMentions` in `postMessage`, each forwarded copy and `editMessage` with `broadcastUserIds` = the here users that `setCreateRelations`/`setUpdateRelations` (`ChatMessageMapperHelper.java:123`, `:152`) compute today; at both `setPullRequestShareMentions` calls (`ChatMessageServiceImpl.java:270`, `:552`) with empty text and `extraUserIds` = the reviewers. `deleteMessage` and the removal of a daily update or pull request share entry are soft deletes and call nothing (4.5), as chat keeps its own rows today. Chat's tables and reads are unchanged.
- **Depends on:** P3-U7, P3-U2c, P2-U3.
- **Acceptance criteria:** after every post, forward, edit, share change and delete, the store's `CHAT_MESSAGE` rows equal the chat tables' rows (a deleted message keeps both, and is not listed under "Mentioned in") (user, `viaBroadcast` = `via_here`, ticket, label = key and title, position); a message is listed under its tickets' "Mentioned in" for channel readers only; no MENTIONED notification for a chat message.
- **Verification:** `mvn test -Dtest='ChatMessageMentionProviderUnitTest,ChatMessageServiceImplUnit*Test'`; `mvn verify -Dit.test='ChatMentionStoreIT'` green.
- **Size estimate:** 480.

#### P3-U9 Chat mention backfill
- **Goal:** messages written before P3-U8 have their rows in the store.
- **Scope:** oba, backend. Migration `V1_2_222` (4.3) and its integration test. Released after P3-U8 is live, so messages written by old pods during P3-U8's rollout are copied as well (assumption 17).
- **Depends on:** P3-U8.
- **Acceptance criteria:** every message's mention and ticket rows, soft-deleted messages included, are copied with `viaBroadcast`, label, position and `createdAt`; reviewer rows arrive as direct USER rows; refs with `ticket_id` NULL are skipped; rows P3-U8 already wrote are untouched; a second run changes nothing.
- **Verification:** `mvn verify -Dit.test='ChatMentionBackfillIT'` green.
- **Size estimate:** 220.

#### P3-U10 Chat reads mentions from the store
- **Goal:** unread mention counts, here mentions, push and ticket chips read `shrine.entity_mentions`; nothing changes for users.
- **Scope:** oba, backend. The native queries `ChatMessageRepository.findUnreadCountsByUsers` (`:977`, `:1022`, `:1079`) and `ChatReadStateRepository.touchChannelReadStateForShareMentions` (`:113`) read `shrine.entity_mentions` (`organization_id`, `source_type = 'CHAT_MESSAGE'`, `target_type = 'USER'`); `ChatMessageMapperHelper` loads one `listBySources` per page for `loadHereMentionsOfReader` (`:734`), `toTicketRefResponses` (`:561`), `loadOpenableTicketIds` (`:629`) and `dependsOnReader` (`:1000`); `ChatTicketRefResponse` from TICKET rows (key and title split at the first space of `targetLabel`, `boardId` from new `TicketQueryService.findBoardIdsIncludingDeleted`); push here recipients (`ChatMessageServiceImpl.java:839`), `mentionedUserIds` (`:950`), `directMentionIds` (`:958`), `forwardedContent` (`:366`), plain rendering (`:925`, `ChatThreadMapperHelper.java:264`) from the rows. Chat still writes both stores.
- **Depends on:** P3-U9.
- **Acceptance criteria:** every existing chat test passes with unchanged assertions; unread mention counts are equal before and after for direct, here, everyone, reply and a reviewer added by an edit (the `createdAt` rule); a ticket chip keeps key and title after its ticket is deleted, with `canOpen` false; `boardId` is never null; a page of messages runs one mention query.
- **Verification:** `mvn test -Dtest='Chat*UnitTest'`; `mvn verify -Dit.test='Chat*IT,ChatUnreadMentionStoreIT'` green.
- **Size estimate:** 560.

#### P3-U11 Chat stops writing its mention tables
- **Goal:** no code reads or writes `kazan.chat_message_mentions` or `kazan.chat_message_ticket_refs`.
- **Scope:** oba, backend. Remove `ChatMessage.mentions` (`:213`) and `ticketRefs` (`:227`), the entities `ChatMessageMention` and `ChatMessageTicketRef`, `ChatMessageMentionRepository`, `ChatMessageMapper.toMentionEntity/toTicketRefEntity/updateTicketRefEntity/toTicketRefResponse` and `applyMentions`, `applyTicketRefs`, `keepOrCreateMention`; `setUpdateRelations` reads the kept here users from the message's broadcast rows; tests and `ChatMocks` follow. The tables stay.
- **Depends on:** P3-U10.
- **Acceptance criteria:** `grep -rnE "ChatMessageMention\b|ChatMessageTicketRef|chat_message_mentions|chat_message_ticket_refs" backend/src` lists only migrations; an edit that keeps `@here` keeps the users it first reached; every chat test passes.
- **Verification:** `mvn test -Dtest='Chat*UnitTest'`; `mvn verify -Dit.test='Chat*IT'` green.
- **Size estimate:** 400 (removed files count 0).

#### P3-U12 Drop the chat mention tables
- **Goal:** oba has one mention table.
- **Scope:** oba, backend. `V1_2_223` (4.3). Merged only after the release with P3-U11 is live everywhere (assumption 17).
- **Depends on:** P3-U11, deployed.
- **Acceptance criteria:** the migration applies on a database at P3-U11 and on an empty one; it copies nothing; the application starts and the chat tests pass.
- **Verification:** `mvn verify -Dit.test='Chat*IT,EntityMentionMigrationIT'` green.
- **Size estimate:** 40.

#### P3-U13 One token grammar in web and mobile chat
- **Goal:** web chat, ticket comments and the mobile app read the shared grammar, so no client shows a raw typed token.
- **Scope:** oba, frontend. Web: `features/chat/schemas/index.ts:140,142`, `lib/chat-message-text.ts`, `lib/render-chat-markdown.tsx` and `components/chat-composer.tsx` use `@oba/shared/lib/mention-tokens`; ticket tokens in either form use the `ticketRefs` snapshot as today; other types render as `#label` chips with labels from one `useResolveMentions` call, "Restricted item" when unresolved. Mobile: `lib/schemas/chat.ts:99,101`, `components/chat/chatMentions.ts`, `components/chat/chatTicketRefs.ts` use the same module; other types render as plain text "Linked item" without a link. The chat composers keep writing `<#uuid>` for tickets (assumption 11). Out: chat `#` suggestions for other types.
- **Depends on:** P3-U5, P3-U7.
- **Acceptance criteria:** existing chat tests on web and mobile pass; `<#ticket:uuid>` and `<#uuid>` give the same chip with key and title; a comment from the CLI with `<#kalkan_page:uuid>` renders a link on the web; editing an old message round-trips its tokens unchanged; tokens inside code stay literal.
- **Verification:** `bun test` and `npm run typecheck` in `apps/kazan` and `apps/kazan-mobile`; `npx eslint` on changed paths clean.
- **Size estimate:** 520.

### Later layers (one unit each, specced when picked up)

L-U1 inbox preferences (backend and Account UI, about 500). L-U2 email and push fan-out from `notify` (about 450). L-U3 retention scheduler for read notifications and orphaned mentions (about 250). L-U4 `RealtimeProvider` moved into `@oba/shared` (about 400 moved lines). Each depends on Phase 1.

## 8. Testing

Backend unit (Mockito, per section 7) and integration (`*IT`, Testcontainers, model `backend/src/test/java/com/korur/oba/apps/kazan/backup/integration/AbstractBackupSourceIT.java`): migrations apply; organization isolation for inbox and mentions (404 and empty lists across organizations, a Kalkan page id of another organization); access filtering per provider (GUEST and policies); soft delete hides and restore shows a source again; mention sync add and remove; chat parity (both ticket forms give the same snapshot, push and unread mention), dual-write parity, the backfill, unread counts equal before and after the read switch, and the drop migration; coverage test. Frontend: `bun test` per package for schemas, badge rules, link building, panel states and the editor round trip.

Manual: as MEMBER assign a colleague, see the badge rise live in Kazan and within 60 s in Otak; mention a policy in a ticket description and see the ticket under "Mentioned in" on the policy; as a GUEST of Kalkan without Otak, a mention of a relation shows as "Restricted item" and the relation's panel is unreachable; as a GUEST of Kazan, `#` suggests no policy; delete and restore a Kalkan page and see it leave and return under "Mentioned in"; mention a colleague in a Kalkan page and open the notification; remove Kazan access and see Kazan items disappear.

## 9. Non-functional requirements

Inbox list and count use the two indexes; writes run on their own executor. "Mentioned in" and chat's share mentions use `entity_mentions_target_idx`, chat's per-message mention probe `entity_mentions_uk`; resolution is one batch per type, never per row. The targets list caps work at 20 rows per type and 100 characters. The bell is a button with `aria-label` and the count in text; popover and suggestion lists are keyboard-navigable. Times are UTC instants on the wire. No source text is stored in a notification or mention row; a mention row holds only the target's label snapshot.

## 10. Open questions and risks

Assumptions to confirm (the spec is written on the first option):
1. Inbox package `connect/inbox`, table `shrine.inbox_notifications`. Alternative `shrine/inbox` changes only paths.
2. Organization-scoped inbox. Alternative: one inbox across organizations, exempt path like `/push/**`, which needs an organization in every response.
3. Live badge only in Kazan, polling elsewhere. Alternative: L-U4 first, about 400 lines more before Phase 1 ends.
4. Phase 1 producers: assignment, chat mention, review request. Alternative: add incident opened (about 80 lines).
5. Producers pass a relative `path`; text is rendered per kind on the client.
6. Mention access by one provider per type in the owning app (model `RealtimeDestinationAuthorizer`). Alternative: an exhaustive switch in shrine like `ResourceAccessQueryServiceImpl`, which gives a compile-time check but makes shrine import every app's search code.
7. `MentionEntityType` is a new enum beside `ResourceAccessType`, not new `ResourceAccessType` constants, because policies, documents and users have no attachment rules there. Alternative: extend `ResourceAccessType` and reuse `verifyResourceAccess` for single reads; search still needs providers.
8. (User decision 2026-12-19, run 5.) One grammar, one parser, one store: `kazan.chat_message_mentions` and `kazan.chat_message_ticket_refs` move into `shrine.entity_mentions` and are dropped. `user_id` becomes a `USER` target, `via_here` becomes `viaBroadcast`, `ticket_id` a `TICKET` target, `ticket_key` and `ticket_title` the `targetLabel` `{key} {title}`, `position` stays `position`; the board is read from the ticket, so the response shows the ticket's current board, not the board at send time (no client reads it beyond its schema).
9. Mention sync runs in the source's transaction, so a mention failure rolls back the save. Alternative: after-commit sync, which can lose mentions silently.
10. Chat messages are a mention source only: they never notify through `MENTIONED` (chat already gives push and CHAT_MENTION) and are not searchable in `#`.
11. The chat composers (web and mobile) keep writing `<#uuid>` for tickets, while the shared editor and the CLI write `<#ticket:uuid>`; both forms are read everywhere. Reason: mobile builds already installed read only `<#uuid>`. Alternative: switch the chat composers to `<#ticket:uuid>` in P3-U13; old mobile builds would then show those tokens raw until updated.
12. Other entity types in a chat message are accepted when typed or pasted, stored as mentions and rendered as chips on the web and as "Linked item" on mobile; the chat `#` picker stays ticket-only and the 10-token limit covers every entity token. Alternative: refuse non-ticket types in chat (no mention value from chat beyond tickets).
13. The "Mentioned in" panel ships in Phase 2 and shows its empty state until Phase 3 writes mentions (P3-U3 for descriptions, P3-U8 and P3-U9 for chat). Alternative: move P2-U5 and P2-U6 after P3-U2c so users never see an empty panel; Phase 2 is then backend only.
14. The panel lists only incoming mentions ("Mentioned in"); outgoing mentions are visible as chips in the text itself, so no "Mentions" list is shown. Alternative: add an outgoing list to `GET /mentions/mentioned-in` (about 60 lines).
15. The chat provider is named `ChatMessageMentionProvider`; the entity `ChatMessageMention` it could be confused with exists only until P3-U11 removes it. Alternative: `ChatMessageMentionSourceProvider`.
16. The three new columns land in a Phase 3 migration (`V1_2_271`, P3-U2), so P2-U1 and `V1_2_220` stay as ticketed. Alternative: create them in `V1_2_220` (one table definition, about 30 lines more in P2-U1, its ticket updated).
17. Zero-downtime order: P3-U9 ships in a release after P3-U8, and P3-U12 in a release after P3-U11 is live everywhere. During a rolling deploy old pods keep writing the chat tables, so dropping them in the same release would fail chat posts on old pods and make a rollback lose chat's mentions; a backfill in the same release as the dual write would miss messages old pods write during the rollout. Alternative: P3-U8 to P3-U12 in one release, one deploy instead of three, accepting those gaps.
18. Refs with `ticket_id` NULL are not copied: only a hard ticket delete sets it, and no code path hard-deletes a ticket (tickets and boards are soft-deleted). Such a chip would show the unknown-ticket text. Alternative: a nullable `target_id` for label-only rows, a P2-U1 schema change and a null case in every reader.
19. A ticket's key and title share `targetLabel` as `{key} {title}`, split by chat at the first space (keys hold no space); this fixes P2-U3's ticket label format. Alternative: a separate `target_key` column, used only by tickets and policies.
20. Pull request reviewers are direct USER rows (`viaBroadcast` false), passed as `extraUserIds`, because chat counts a review request as a mention today. Alternative: an enum `DIRECT`, `BROADCAST`, `REVIEW` instead of the boolean, if reviewers must be told apart later.
21. Only `@here` is expanded into broadcast rows; `@everyone` stays the message flag `mentions_everyone` without rows, as in the code today (the brief named both). Alternative: a row per channel reader for `@everyone`, many rows per message for no change in behaviour.
22. Chat's unread queries read `shrine.entity_mentions` in native SQL, as they read `shrine.organization_members`, not through `MentionQueryService`, so each count stays one statement. Alternative: a service call per user and channel, which would multiply the queries of the unread count.
23. (PR #408 review.) A soft delete keeps the source's mention rows for every source type, and providers hide deleted sources, so a restore (Kalkan pages with their subpages, tickets) needs no re-sync and `MentionService` has no delete method. Alternative: delete rows on soft delete and call `syncMentions` again in every restore path (`restorePage` for each restored page, `restoreTicket` for the ticket and its comments), more code and a gap if a future restore path forgets it.
24. (PR #408 review.) Autocomplete is the list endpoint `GET /mentions/targets` with `MentionTargetQueryRequest extends QueryRequest`, where `amount` is the maximum per type (1 to 20) and `page` and sort are ignored, because a cross-type result has no single order to page through. Alternative: true paging over a merged, label-sorted list, which needs every provider to count and offset its matches.
25. P1-U1 is split into P1-U1 (table, entity, executor) and P1-U1b (`notify`), because with tests counted, as `pr-size-limit` counts them, the unit came to about 1,000 lines against the earlier 560. The existing ticket of P1-U1 keeps the table part; P1-U1b needs a new ticket. Alternative: none under 600 lines.
26. P1-U3 is split into P1-U3 (mark read and its event) and P1-U3b (signal, listener and authorizer), because the whole unit is about 1,870 changed lines with tests, above the 1,500 up to which an agent pull request merges automatically. OBA-188 keeps the first part; P1-U3b needs a new ticket. Until P1-U3b is merged nothing listens to the event, and the badge changes only when the client asks for the count again. Alternative: one pull request, which a person must merge.
27. P3-U2 is split into P3-U2 (columns, command, mapper and repository methods), P3-U2b (`syncMentions`) and P3-U2c (event, listener and `listBySources`), because the whole unit is about 900 counted lines, above the limit of 600, and two parts would leave a first one of about 1,800 changed lines with tests, above the 1,500 up to which an agent pull request merges automatically. OBA-199 keeps the first part; P3-U2b and P3-U2c need new tickets. Until P3-U2b is merged nothing writes a mention; until P3-U2c is merged nobody is notified of one and no app can read the mentions of its sources. Alternative: fewer parts, which a person must merge.

Risks: migration numbers may collide with parallel branches (renumber at merge). Kalkan pushes pages to Git (`KalkanPage.pushedVersion`) and the mobile ticket views show raw tokens: tokens appear as `<#type:uuid>` there until those renderers learn them (mobile chat learns them in P3-U13). The chat backfill (P3-U9) runs inside a Flyway migration over all chat messages; on a large chat history it lengthens the deploy. Mention notifications duplicate chat's unread badge until preferences (L-U1).

## Revisions

2026-12-19: Added phases 2 to 4 (reference core, mentions, tags), the phase overview and dependency graph, ticket-ready units with stable ids, the `MENTIONED` kind in the Phase 1 enum, and `bun test` (not vitest) as the frontend runner. The Phase 1 design is unchanged.

2026-12-19 (run 3): The earlier analysis kept two mention systems: chat with its own `<@uuid>`/`<#uuid>` grammar, `ChatTokenParser` and tables, and the rest of oba on `<#type:uuid>` in a separate store, with chat moving there only later. The user replaced this with one grammar, one parser and one store for all of oba. Added US-7 (then US-9), the `CHAT_MESSAGE` type, `deleteAllForSource`, the chat backfill migration, units P3-U6 to P3-U8, the shared token grammar module, and the chat assumptions; assumption 8 records the decision to keep the chat tables as projections.

2026-12-19 (run 4): User decisions. (a) Tags dropped: Phase 4 (P4-U1, P4-U2), `shrine/tag`, `V1_2_221__Shrine_Create_Tags.sql`, the `TAG` type, the Account tags page, US-8 and the tag admin assumption are gone. (b) Manual links dropped: a mention in text is the only relation; `POST /references` and `DELETE /references/{id}`, the `MANUAL`/`MENTION`/`TAG` origin column, the manual source and target flags, US-5 (link objects), the "Add link" combobox, the link panel's remove action and the assumptions on link access and the Phase 2 link panel are gone; the panel is the read-only "Mentioned in". (c) "Reference" is renamed "mention" throughout: `shrine/reference` to `shrine/mention`, `shrine.entity_references` to `shrine.entity_mentions`, `ReferenceEntityType` to `MentionEntityType`, `ReferenceTokenParser` to `MentionParser`, `ReferenceKey` to `MentionToken`, `ReferenceTokens` to `ParsedMentions`, `{Type}ReferenceProvider` to `{Type}MentionProvider`, `/references` to `/mentions`, `REF_*` codes to `MEN_NOT_001`, `reference-tokens.ts` to `mention-tokens.ts`, the `mentionTarget` flag to `tokenTarget`. `deleteAllForTarget` is dropped (deleted targets are hidden, L-U3 cleans up). Migrations are now `V1_2_219` inbox, `V1_2_220` entity mentions, `V1_2_221` chat backfill. User stories renumbered US-1 to US-7; assumptions renumbered 1 to 15, with 13 to 15 new.

2026-12-19 (run 5): User decision supersedes assumption 8 of runs 3 and 4, which kept `chat_message_mentions` and `chat_message_ticket_refs` as chat-owned projections because they held `@here` rows, reviewer rows and ticket snapshots that the mention table did not store. The mention table now stores them (`viaBroadcast`, `targetLabel`, `position`, added in `V1_2_221` in Phase 3), chat moves in through dual write, backfill (`V1_2_222`), read switch and removal, and `V1_2_223` drops both tables a release later. Phase 3 re-ided to P3-U1 to P3-U13 (old U1 split into parser U1 and sync U2; old U2 to U8 became U3 to U7 and U13; U8 to U12 are new). P2-U3 gains the ticket label format `{key} {title}`; no other Phase 1 or 2 unit changed. Assumptions 16 to 22 are new.

2026-12-19 (run 6): PR #408 review fixes. (1) `CompliancePolicyMentionProvider` requires role MEMBER, as the policy read endpoints do. (2) `KalkanPageMentionProvider` loads pages through the new organization-scoped `KalkanPageQueryService.getEntities` before `resolveLevels`; `getEntityById` is no longer cited. (3) One deletion rule for every source: a soft delete keeps the mention rows, providers hide deleted sources, a restore needs no re-sync; `deleteAllForSource` is removed and the chat backfill copies soft-deleted messages too. (4) `GET /mentions/search` became the list endpoint `GET /mentions/targets` with `MentionTargetQueryRequest` (`search`, `types`, `amount`); the client hook is `useMentionTargets`. (5) `InboxMapperHelper` became the `@Component` `InboxNotificationMapper`, and the mention mapper is named `EntityMentionMapper`. (6) `InboxNotificationValidator` moved to `connect/inbox/validator/`. (7) Invalid paging answers 422 `GEN_VAL_001`; every status code in the criteria was checked against `GlobalExceptionHandler`. (8) Every constraint in the new tables is named and every foreign key has an index (`entity_mentions_created_by_id_idx` added). P1-U1 was split into P1-U1 and P1-U1b (assumption 25); P1-U3, P1-U4 and P3-U2 now depend on P1-U1b. Size estimates of P2-U3 (570) and P2-U4 (560) were raised for the new criteria. Verification commands use `mvn`, not `./mvnw`. Assumptions 23 to 25 are new.

2026-12-21 (run 7): P1-U3 was split into P1-U3 (mark read) and P1-U3b (live badge signal) (assumption 26); P1-U3b depends on P1-U3, and P1-U5 now depends on both. `markRead` answers `InboxUnreadCountResponse` instead of `InboxNotificationResponse`, as `markAllRead` does, because the client only needs the new count and refetches the list. The P1-U3 criteria now name the event, the app access rule and the request that changes nothing. Assumption 26 is new.

2026-12-22 (run 8): P3-U2 was split into P3-U2 (snapshot storage), P3-U2b (mention sync) and P3-U2c (notifications and reading by source) (assumption 27); P1-U1b is now a dependency of P3-U2c only, and P3-U3, P3-U4 and P3-U8 depend on P3-U2c. The snapshot columns migration is `V1_2_271`, because `V1_2_221` and `V1_2_265` are taken. `syncMentions` requires the caller's transaction, locks per source and keeps at most 500 targets from the text (4.5). The rule for `targetLabel` (4.2 and 5) now says who may show the label: only the source's own app, and to every reader only where the author alone can edit the source; any other source resolves labels for the current reader. Assumption 27 is new.
