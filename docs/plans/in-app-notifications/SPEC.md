# Spec: In-app notifications and cross-app mentions

## 1. Summary

Feature `in-app-notifications` (with `cross-app-mentions`). Roles: every organization member (GUEST and up) in every web app (Kazan, Kaya, Kalkan, Otak, Ulak, Account). Today oba has email (`connect/notification`), mobile push (`connect/push`) and a realtime transport (`connect/realtime`), but no in-app inbox, and objects of different apps cannot point at each other: link tables are fixed pairs per app (`compliance_risk_controls`, `playbook_runbooks`, ...), the only cross-app link is `kazan.compliance_assets.supplier_id` to `otak.relations`, and mentions exist only in Kazan chat. This spec adds, in three phases:

| Phase | What | Needs |
|---|---|---|
| 1 Inbox | `shrine.inbox_notifications`, list, unread count, mark read, live badge, bell in every shell, three Kazan producers | none |
| 2 Mention core | `shrine.entity_mentions` (source type+id, target type+id, organization), a type registry with one provider per type, cross-app search, a read-only "Mentioned in" panel on ticket, policy, Kalkan page, relation and document | none |
| 3 Mentions everywhere | one token grammar and one parser for all of oba; `@` user and `#` any-entity chips in the shared Markdown editor; chat messages, ticket descriptions, comments, policy bodies and Kalkan pages parsed on save into the mention table; mentions notify through the inbox | 1 and 2 |

A mention in text is the only way to relate two objects: there are no manual links and no tags. Phases 1 and 2 can run in parallel. Success: a member assigned a ticket or mentioned in a Kalkan page sees the badge change and opens the item in one click; a ticket description that mentions a policy, a Kalkan page, a relation or a document makes the ticket appear under "Mentioned in" on each of them. Out of scope: the later layers in 4.7 (preferences, email and push fan-out, retention, shared realtime provider) and mobile editors other than chat.

Unit dependency graph (each node is one PR and one Kazan sub-ticket; details in section 7):

```text
P1-U1 -> P1-U2 -> P1-U3 -> P1-U5 -> P1-U6        P1-U1 -> P1-U4
P2-U1 -> P2-U2 ; P2-U1 -> P2-U3 ; P2-U1 -> P2-U4 ; P2-U2 + P2-U3 -> P2-U5 ; P2-U4 + P2-U5 -> P2-U6
P1-U1 + P2-U2 -> P3-U1 -> P3-U2 (+P2-U3), P3-U3 (+P2-U4), P3-U6 -> P3-U7 (+P2-U3)
P2-U5 -> P3-U4 ; P3-U4 + P3-U6 -> P3-U8 ; P3-U2 + P3-U3 + P3-U4 -> P3-U5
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
- [ ] An object I cannot read answers 404 `MEN_NOT_001`; a source I cannot read or that is deleted is omitted, not counted and not shown as broken.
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
| Display name batch lookup | existing | `shrine/document/mapper/document/DocumentMapperHelper.java:228` |
| `BaseEntity`, `QueryRequest`, `SortResolver`, `ResponseUtil.ok/created` | existing | `dojo/entity/BaseEntity.java:34`, `dojo/dto/QueryRequest.java:29`, `dojo/dto/SortResolver.java:29`, `dojo/util/ResponseUtil.java:24`, `:28`, `:45` |
| Connect module model: entity, controller, error enum (code format `PSH_NOT_001`), executor | existing | `connect/push/entity/PushPreference.java:36`, `connect/push/controller/PushController.java:57`, `connect/push/exception/ExceptionDomainPushError.java:19`, `connect/push/config/PushConfig.java:90` |
| `shrine.notifications` is taken by email | existing | `connect/notification/entity/EmailNotification.java:33` |
| Migration model; last number in this branch `V1_2_218` | existing | `backend/src/main/resources/db/migration/V1_2_101__Shrine_Create_Push_Devices_And_Preferences.sql`, `V1_2_218__Kazan_Replace_Compliance_Policy_Owner_Role.sql` |
| Ticket lookups with board access: `getAccessibleTickets`, `getAccessibleTicketsByKeys` | existing | `apps/kazan/ticket/service/TicketQueryService.java:167`, `:185` |
| Kalkan level: `resolveLevels`, `verifyLevel` | existing | `apps/kalkan/permission/service/KalkanAccessQueryService.java:99`, `:58` |
| `KalkanPageQueryService.getEntityById`, `RelationQueryService.getNames`, `DocumentQueryService.getEntity`, `CompliancePolicyQueryService.getPolicy` | existing | `apps/kalkan/page/service/KalkanPageQueryService.java:57`, `apps/otak/relation/service/RelationQueryService.java:90`, `shrine/document/service/document/DocumentQueryService.java:130`, `apps/kazan/compliance/service/CompliancePolicyQueryService.java:70` |
| Label fields: `Ticket.title/description/key`, `CompliancePolicy.key/title/body`, `KalkanPageTranslation.title/body`, `Relation.name`, `Document.title` | existing | `Ticket.java:74`, `CompliancePolicy.java:84`, `KalkanPageTranslation.java:47`, `Relation.java:52`, `Document.java:116` |
| Save points: `TicketServiceImpl.createTicket/updateTicket`, `CommentServiceImpl.createComment/createAgentComment/updateComment`, `CompliancePolicyService.createPolicy/updatePolicy`, `KalkanPageServiceImpl.createPage/updatePage/upsertByPath` | existing | `TicketServiceImpl.java:161`, `:339`; `apps/kazan/comment/service/impl/CommentServiceImpl.java:48`, `:73`, `:86`; `apps/kazan/compliance/service/CompliancePolicyService.java:52`, `:74`; `apps/kalkan/page/service/impl/KalkanPageServiceImpl.java:90`, `:117`, `:282` |
| Chat tokens `USER_TOKEN_PATTERN`, `TICKET_TOKEN_PATTERN`, `TICKET_KEY_PATTERN`, `MAX_TICKET_REFS`; `ChatTokenParser.parse`, `extractTicketKeys`, `renderPlain`, `renderUsersPlain`, `truncate`, code masking (replaced in P3-U6) | existing | `apps/kazan/chat/constant/ChatConstant.java:651`, `:657`, `:670`, `:193`; `apps/kazan/chat/helper/ChatTokenParser.java:67`, `:98`, `:132`, `:159`, `:183`, `:203`; test `backend/src/test/java/com/korur/oba/apps/kazan/chat/helper/ChatTokenParserUnitTest.java` |
| Parser callers | existing | `apps/kazan/chat/service/impl/ChatMessageServiceImpl.java:231`, `:330`, `:367`, `:403`, `:674`; `apps/kazan/chat/mapper/ChatMessageMapperHelper.java:341`, `:352`, `:1005`; `apps/kazan/chat/mapper/ChatThreadMapperHelper.java:265`; `apps/kazan/chat/validator/ChatValidator.java:175` |
| Chat save points: `postMessage`, `forwardMessage`, `editMessage`, `deleteMessage`; relations `setCreateRelations`, `setUpdateRelations`, `applyMentions`, `applyTicketRefs` | existing | `ChatMessageServiceImpl.java:161`, `:315`, `:390`, `:437`; `ChatMessageMapperHelper.java:123`, `:152`, `:924`, `:957` |
| Chat tables: `ChatMessageMention` (`user_id`, `via_here`), `ChatMessageTicketRef` (`ticket_id` nullable, `ticket_key`, `ticket_title`, `position`), created in `V1_2_76__Kaizen_Add_Chat.sql` | existing | `apps/kazan/chat/entity/ChatMessageMention.java:39`, `:52`; `apps/kazan/chat/entity/ChatMessageTicketRef.java:40`, `:48`, `:57`, `:60`, `:66` |
| Unread counts read `chat_message_mentions` | existing | `apps/kazan/chat/repository/ChatReadStateRepository.java:113`, `ChatMessageRepository.java:977`, `:1022`, `:1079`, `ChatMessageMentionRepository.java:37` |
| `ChatChannelQueryService.canRead(organizationId, userId, channelId)` | existing | `apps/kazan/chat/service/ChatChannelQueryService.java:76` |
| Chat token grammar on the web: patterns, plain text, renderer, composer serializer | existing | `frontend/apps/kazan/features/chat/schemas/index.ts:140`, `:142`; `features/chat/lib/chat-message-text.ts:12`; `features/chat/lib/render-chat-markdown.tsx:74`, `:75`; `features/chat/components/chat-composer.tsx:175` |
| Chat token grammar on mobile | existing | `frontend/apps/kazan-mobile/lib/schemas/chat.ts:99`, `:101`; `components/chat/chatMentions.ts:224`; `components/chat/chatTicketRefs.ts:26` (both with `__tests__`) |
| `apps/kazan/chat/helper/ChatTextHelper` (key extraction, plain rendering, truncate), `apps/kazan/chat/helper/ChatMessageMentionProvider`, `packages/shared/src/lib/mention-tokens.ts`, migration `V1_2_221__Shrine_Backfill_Chat_Mentions.sql` | new | `ChatTokenParser.java`, `ChatRealtimeDestinationAuthorizer.java:49`, `packages/shared/package.json:79` (`./lib/*` export) |
| Only search endpoint: `GET /kazan/chat/search` (ILIKE) | existing | `apps/kazan/chat/controller/rest/ChatController.java:445`, `apps/kazan/chat/repository/ChatMessageRepository.java:824` |
| `com.korur.oba.connect.inbox` | new | layout of `connect/push`; `connect/notification` is email delivery and `connect/realtime` transport only |
| `com.korur.oba.shrine.mention` (enums, entity, repository, provider, registry, parser, service, controller, listener) | new | layout of `shrine/access`; registry modelled on `RealtimeDestinationAuthorizerRegistry` |
| Providers `TicketMentionProvider`, `CompliancePolicyMentionProvider`, `TicketCommentMentionProvider` (`apps/kazan/*/helper/`), `KalkanPageMentionProvider` (`apps/kalkan/page/helper/`), `RelationMentionProvider` (`apps/otak/relation/helper/`), `DocumentMentionProvider` (`shrine/document/helper/`), `UserMentionProvider` (`shrine/organization/helper/`) | new | `ChatRealtimeDestinationAuthorizer.java:49` (an app's implementation of a cross-app interface) |
| Migrations `V1_2_219__Shrine_Create_Inbox_Notifications.sql`, `V1_2_220__Shrine_Create_Entity_Mentions.sql` | new | `V1_2_101`; renumber at merge if taken |
| Frontend models: shared feature, client, exports | existing | `packages/shared/src/features/attachments/` (`constants/api-routes.ts:8`, `hooks/use-attachments.ts:9`), `packages/shared/src/api/client.ts:10`, `packages/shared/package.json:92` |
| `appUrl(id)`; `Command`, `Popover` | existing | `packages/shared/src/constants/apps.ts:27`; `packages/ui/src/components/command.tsx`, `popover.tsx` |
| Kazan realtime hooks | existing | `apps/kazan/features/chat/hooks/use-chat-realtime.ts:149`, `apps/kazan/features/realtime/hooks/use-realtime-subscription.ts` |
| Shell header actions (six shells) | existing | `apps/kazan/components/layout/kazan-app-shell.tsx:103`, `:120`; same `actions` in `apps/{account,kalkan,kaya,otak,ulak}/components/layout/*shell.tsx` |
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

Mentions: `shrine/mention` owns the table, the `MentionEntityType` enum, the parser and the registry. Each type has exactly one `MentionProvider` bean in the app that owns the entity, which applies that app's read rules (board membership, Kalkan level, Otak and Kazan app access). The registry refuses to start when a constant has no provider or two. `MentionQueryService` first keeps only types whose app the caller can open (`hasAppAccess`), then asks the providers. Mentions are written only by `MentionService.syncMentions`, which an app calls inside its own save transaction; nothing else creates or deletes a row. `MentionInboxListener` turns new user mentions into inbox notifications. There is one token grammar and one parser (`MentionParser`) for all of oba, chat included; chat keeps only what is chat-specific: `@here` and `@everyone`, its unread mention counts and push, and its ticket snapshots.

### 4.2 Data model

`InboxNotification` extends `BaseEntity`, table `shrine.inbox_notifications`, plain UUID columns: `organizationId`, `recipientId` not null; `actorId` nullable; `app` (`App`, `VARCHAR(16)`); `kind` (`InboxNotificationKind`: `TICKET_ASSIGNED`, `CHAT_MENTION`, `REVIEW_REQUESTED`, `MENTIONED`, the last used from Phase 3); `subject` 1 to 300 (snapshot, "KZN-311 Title"); `path` 1 to 500, starts with `/`, not `//`; `readAt` nullable.

`EntityMention` extends `BaseEntity`, table `shrine.entity_mentions`: `organizationId`; `sourceType`, `targetType` (`MentionEntityType`, `VARCHAR(32)`, no database check so a type needs no migration); `sourceId`, `targetId` UUID; `createdById` nullable (the author of the save that added it). Every row is a mention, so there is no kind or origin column. Rows are deleted, not soft deleted: a mention is derived from text and is no record.

`MentionEntityType` constants, each with `Optional<App>` (`findApp()`, as `StorageEntityType.findResourceAccessType`) and one flag `tokenTarget` (may appear in a `<#type:uuid>` token). `USER` is a target only through `<@uuid>`. `CHAT_MESSAGE` sync never publishes `MentionsAddedEvent`, because chat notifies its own mentions (P1-U4).

| Constant | App | Role in a mention | Added in |
|---|---|---|---|
| `USER` | none | target (`<@uuid>`) | P2-U1 |
| `TICKET`, `COMPLIANCE_POLICY` | KAZAN | source and `#` target | P2-U3 |
| `KALKAN_PAGE` | KALKAN | source and `#` target | P2-U4 |
| `RELATION`, `DOCUMENT` | OTAK | `#` target | P2-U4 |
| `TICKET_COMMENT` | KAZAN | source | P3-U2 |
| `CHAT_MESSAGE` | KAZAN | source, never notifies | P3-U7 |

### 4.3 Migrations

1. `V1_2_219__Shrine_Create_Inbox_Notifications.sql`: the columns above (`TIMESTAMP WITH TIME ZONE` for times); FKs `organization_id` to `shrine.organizations` and `recipient_id` to `shrine.users` ON DELETE CASCADE, `actor_id` ON DELETE SET NULL; checks on `app`, `kind`, `path ~ '^/[^/]'`; indexes `(recipient_id, organization_id, created_at DESC, id)`, partial `(recipient_id, organization_id) WHERE read_at IS NULL`, `organization_id`, `actor_id`.
2. `V1_2_220__Shrine_Create_Entity_Mentions.sql`: FK `organization_id` CASCADE, `created_by_id` SET NULL; check not (`source_type = target_type AND source_id = target_id`); unique `entity_mentions_uk (organization_id, source_type, source_id, target_type, target_id)`; index `entity_mentions_target_idx (organization_id, target_type, target_id)`.
3. `V1_2_221__Shrine_Backfill_Chat_Mentions.sql` (P3-U7): inserts rows with source `CHAT_MESSAGE` for every live message's `chat_message_mentions` row with `via_here = false` (skipping pull request share entries, whose rows are reviewers, not text mentions) and every `chat_message_ticket_refs` row with a `ticket_id`; `ON CONFLICT DO NOTHING` on `entity_mentions_uk`. Data only, no schema change; the chat tables stay.

### 4.4 API contract

All endpoints need `X-Organization-ID`, take `@GetUser User user` and answer `CustomResponse` via `ResponseUtil`.

Inbox, `@Tag(name = "Inbox | Notification Management")`, GUEST: `GET /inbox/notifications` (`InboxNotificationQueryRequest extends QueryRequest`: `unread` Boolean, `app` App; sort `createdAt` desc then `id`), `GET /inbox/notifications/unread-count`, `PUT /inbox/notifications/{notificationId}/read` (404 `INB_NOT_001`), `PUT /inbox/notifications/read-all`.

```java
record InboxNotificationResponse(UUID id, App app, InboxNotificationKind kind, String subject, String path,
        InboxActorResponse actor /* nullable */, Instant createdAt, Instant readAt /* nullable */) {}
record InboxUnreadCountResponse(int unreadCount) {}
record InboxUnreadSignal(String type /* INBOX_UNREAD_CHANGED */, int unreadCount) implements RealtimeSignal {}
```

Mentions, `@Tag(name = "Mention | Mention Management")`, all GUEST and read-only (writes happen through the source's own save endpoint and its role):

| Method and path | Request | Response and errors |
|---|---|---|
| `GET /mentions/search` | `q` 2 to 100, `types` (list, default all searchable), `limit` 1 to 20 per type, default 10 | `List<MentionTargetResponse>`; 422 on `q` or `limit` |
| `POST /mentions/resolve` | `MentionResolveRequest(List<MentionKeyRequest> items)`, 1 to 100 items | `List<MentionTargetResponse>` of the readable ones only |
| `GET /mentions/mentioned-in` | `type`, `id` | `List<MentionSourceResponse>`, newest first; 404 `MEN_NOT_001` |

```java
record MentionKeyRequest(@NotNull MentionEntityType type, @NotNull UUID id) {}
record MentionTargetResponse(MentionEntityType type, UUID id, String label, App app /* nullable */, String path) {}
record MentionSourceResponse(MentionTargetResponse source, Instant mentionedAt) {}
```

### 4.5 Service layer

```java
interface InboxService { void notify(InboxNotifyCommand c); InboxNotificationResponse markRead(UUID orgId, UUID userId, UUID id);
                         InboxUnreadCountResponse markAllRead(UUID orgId, UUID userId); }
interface InboxQueryService { Page<InboxNotificationResponse> list(UUID orgId, UUID userId, InboxNotificationQueryRequest r);
                              int countUnread(UUID orgId, UUID userId); }
interface MentionProvider { MentionEntityType type();
    List<MentionTargetSummary> search(User user, UUID orgId, String query, int limit);
    Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids);
    Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds); }
interface MentionService { void syncMentions(MentionSyncCommand c); void deleteAllForSource(UUID orgId, MentionEntityType t, UUID id); }
record ParsedMentions(List<UUID> userIds, boolean mentionsEveryone, boolean mentionsHere, List<MentionToken> entities) {}
record MentionToken(MentionEntityType type, UUID id) {}
```

Inbox rules: `notify` drops the actor, duplicates and agents, validates subject and path (`IllegalArgumentException` on a programming error); `markRead` sets `readAt` from the injected `Clock` only when null; `markAllRead` is one bulk update; `list` and `countUnread` keep apps the user can open now.

Mention rules: `MentionProviderRegistry` maps each constant to its provider and throws `IllegalStateException` at startup on a missing or duplicate provider. Providers search by case-insensitive substring of label (and exact key for tickets and policies), skip deleted rows, return only readable entities, and build `path` relative to the app (`/ticket/{key}`, `/compliance/policies/{key}`, `/pages/{id}`, `/relations/{id}`, `/documents/{id}`). `GET /mentions/mentioned-in` first resolves the object itself as the caller (absent is 404), loads incoming rows in one query, groups source ids by type, resolves each group once as the caller, and drops what is not returned.

`syncMentions(MentionSyncCommand(organizationId, sourceType, sourceId, actorId, String text))` runs in the caller's transaction: `MentionParser` reads tokens outside code (`<@uuid>` user; `<@everyone>` and `<@here>` as flags that only chat reads; `<#type:uuid>` with `type` the lowercase name of a `tokenTarget` constant; legacy `<#uuid>` read as `<#ticket:uuid>`; any other form is plain text) and also offers the code masking and a token replacement walk that chat uses for plain rendering; sync drops a token for the source itself, keeps targets the actor can read, deletes rows of the source not in the text and inserts the new ones, and publishes `MentionsAddedEvent(organizationId, sourceType, sourceId, actorId, List<UUID> newUserIds)` when users were added. `deleteAllForSource` runs when a source is deleted; mentions of a deleted target are hidden by the providers and cleaned up by L-U3. `MentionInboxListener` (after commit, async on the inbox executor, catch and log) resolves the source as the actor, keeps recipients with the source's app (`findUserIdsWithAppAccess`) and `filterReaders`, and calls `notify` with kind `MENTIONED`.

### 4.6 Client

Phase 1, `packages/shared/src/features/inbox/` (export `@oba/shared/features/inbox`): zod schemas, `INBOX_ROUTES`, api, `INBOX_KEYS = { all, list(orgId, filters), unreadCount(orgId) }`, `useInboxUnreadCount` (`refetchInterval: 60_000`, `refetchOnWindowFocus`), `useInboxNotifications`, `useMarkInboxRead`, `useMarkAllInboxRead` (invalidate `INBOX_KEYS.all`, error toast), `lib/app-path-url.ts` (`appPathUrl(app, path) = appUrl(app.toLowerCase()) + path`, reused by mentions), `components/inbox-bell.tsx`, `components/inbox-item.tsx` (`t("inbox.kinds.<KIND>", { actor, subject })`). `<InboxBell />` before `<AppSwitcher />` in six shells; Kazan `features/inbox/components/inbox-realtime-sync.tsx` beside `<ChatUnreadTitle />` writes `/user/queue/inbox` signals into the count cache; Account `notifications/page.tsx` renders `features/inbox/components/inbox-page.tsx`.

Phase 2, `packages/shared/src/features/mentions/` (export `@oba/shared/features/mentions`): schemas, `MENTION_ROUTES`, api, `MENTION_KEYS = { all, mentionedIn(orgId, type, id), search(orgId, q, types), resolve(orgId, keys) }`, `useMentionedIn`, `useMentionSearch` (enabled at 2 characters, 250 ms debounce; used by the editor in Phase 3), `useResolveMentions`; `components/mentioned-in-panel.tsx` (props `type`, `id`; one read-only section "Mentioned in", with empty, loading and error states; no actions). Strings under `mentions` in shared locales (en, nl, tr).

Phase 3: `packages/shared/src/components/markdown-editor-mention.ts` (new): an `EntityMention` node (`@tiptap/extension-mention`, already a dependency of Kazan; add to `@oba/shared`) with two suggestions (`@` users via `USER` search, `#` other types, both through `useMentionSearch` in a `Command` list), Markdown serialize to the token (tickets as `<#ticket:uuid>`), Markdown parse of tokens back to nodes (legacy `<#uuid>` included), using the grammar in `packages/shared/src/lib/mention-tokens.ts` (patterns and a tokenizer that skips code), which web and mobile chat also import from P3-U8; labels come from one `useResolveMentions` call; an unresolved token renders "Restricted item". `MarkdownEditor` gains an opt-in `mentions?: boolean` prop. Ticket comments keep `renderChatMarkdown`, which learns typed tokens in P3-U8.

### 4.7 Later layers (not in phases 1 to 3)

L-U1 preferences per user and kind (`shrine.inbox_preferences`) on Account `/notifications`. L-U2 the inbox fans out to email and push per preference, replacing producer-side push listeners. L-U3 retention: delete read notifications older than 90 days, and mentions whose source or target is hard deleted. L-U4 move `RealtimeProvider` into `@oba/shared` so every app gets the live badge.

## 5. Access control

Every endpoint: JWT, `X-Organization-ID` membership, role via `@RequiredUserAccess` (GUEST for every inbox and mention endpoint), checked by `RequiredUserAccessInterceptor`; `RequiredUserAccessCoverageUnitTest` must keep passing. Inbox rows are filtered by `recipientId = user.id` and the header organization, so foreign rows are 404; rows of a lost app are hidden, not deleted. The inbox realtime authorizer (consumer `inbox`) claims only `/user/queue/inbox`; the signal carries only a count.

Mentions: there is no mention write endpoint; a mention is stored only when its source is saved through that source's own endpoint and role. Every read goes through the caller's app access and the owning app's provider, so the panel never reveals the label of a source the caller cannot read; a hidden source is omitted, not counted. Mention sync drops tokens the author cannot read, and a mention notification reaches only users who can read the source. Rows carry the organization and every query filters by it.

## 6. Integration points

Phase 1: `TicketAssigneesAddedEvent` gains `String ticketTitle` after `ticketKey` (set at `TicketServiceImpl.java:1014`, test helper `TicketAgentRoutineListenerUnitTest.java:178`); `ChatInboxListener` keeps `ChatPushRequestedEvent` recipients of kind `MENTION` and `REVIEW`, path `/chats?channelId={channelId}&jump={messageId}` plus `&thread={threadId}`. Phase 2: providers call only their app's query services (rule: another domain only through its service); new search methods are added to those services. Phase 3: Kazan, Kalkan and chat services call `MentionService.syncMentions` after their save (chat in `postMessage`, `forwardMessage`, `editMessage`) and `deleteAllForSource` on delete; chat still fills its own tables from the same `ParsedMentions`, so its unread queries, push and snapshots do not change; a Kalkan page passes all its translations' bodies joined, so a mention in one locale survives a save of another. No external service.

## 7. Implementation units

Every unit below is one PR and one Kazan sub-ticket, in merge order inside its phase. Each carries its own tests. Backend commands run in `backend/`, frontend commands in `frontend/`. Unit-level conventions: load the skills `backend-new-feature-checklist`, `backend-persistence`, `backend-service-cqrs`, `backend-controller-dto`, `backend-access-control`, `backend-testing` for backend units and `frontend-new-feature-checklist`, `frontend-data` for frontend units.

### Phase 1: inbox

#### P1-U1 Inbox table, entity and notify
- **Goal:** producers can store notifications with `InboxService.notify`.
- **Scope:** oba, backend. Migration `V1_2_219`; `connect/inbox/{entity,enums,repository,constant,exception,config,helper/InboxNotificationValidator,service/InboxService(+impl),event/InboxChangedEvent}` (4.2, 4.5). Out: endpoints, realtime, producers.
- **Depends on:** none.
- **Acceptance criteria:** migration applies on an empty and a current database; `notify` saves one row per recipient minus actor, duplicates and agents; empty recipients saves nothing and publishes nothing; otherwise publishes `InboxChangedEvent` with the saved recipients; subject over 300 or path `//x` or `x` throws `IllegalArgumentException`; executor bean core 2, max 4, queue 500.
- **Verification:** `./mvnw test -Dtest='Inbox*UnitTest'` green; `./mvnw verify -Dit.test='InboxMigrationIT'` green.
- **Size estimate:** 560 counted lines.

#### P1-U2 Inbox list and unread count endpoints
- **Goal:** a member reads the inbox and its unread count.
- **Scope:** oba, backend. `connect/inbox/{dto,specification,mapper/InboxMapperHelper,service/InboxQueryService(+impl),controller/InboxController}`: `GET /inbox/notifications`, `GET /inbox/notifications/unread-count`. Out: writes.
- **Depends on:** P1-U1.
- **Acceptance criteria:** list paged, newest first, `unread` and `app` filters work, `amount` over 50 is 400; an app the user cannot open is excluded from list and count; another organization's rows never appear; actor names resolved in one batch; missing header 400; coverage test passes.
- **Verification:** `./mvnw test -Dtest='Inbox*UnitTest,RequiredUserAccessCoverageUnitTest'`; `./mvnw verify -Dit.test='InboxQueryIT'` green.
- **Size estimate:** 560.

#### P1-U3 Mark read and live badge signal
- **Goal:** read state changes and the unread count reaches the user's open sessions.
- **Scope:** oba, backend. `markRead`, `markAllRead`, the two `PUT` endpoints, `InboxRealtimeListener`, `InboxUnreadSignal`, `InboxRealtimeDestinationAuthorizer`. Out: frontend.
- **Depends on:** P1-U2.
- **Acceptance criteria:** `PUT .../{id}/read` 200 and idempotent, 404 `INB_NOT_001` for a foreign row; `PUT .../read-all` returns 0; each change publishes one signal per affected user to `/queue/inbox`; a bus failure is logged, not thrown; the authorizer claims only `/user/queue/inbox`.
- **Verification:** `./mvnw test -Dtest='Inbox*UnitTest'`; `./mvnw verify -Dit.test='InboxCommandIT'` green.
- **Size estimate:** 520.

#### P1-U4 Kazan producers
- **Goal:** ticket assignment, chat mentions and review requests create notifications.
- **Scope:** oba, backend. `ticketTitle` on `TicketAssigneesAddedEvent`; new `apps/kazan/ticket/listener/TicketInboxListener.java`, `apps/kazan/chat/listener/ChatInboxListener.java` (section 6). Out: comment mentions (Phase 3).
- **Depends on:** P1-U1.
- **Acceptance criteria:** US-4; subject `"{key} {title}"` or the conversation name; recipients filtered by Kazan access; an inbox exception is logged at error and never reaches the producer.
- **Verification:** `./mvnw test -Dtest='TicketInboxListenerUnitTest,ChatInboxListenerUnitTest,TicketAgentRoutineListenerUnitTest'` green.
- **Size estimate:** 420.

#### P1-U5 Shared inbox feature
- **Goal:** every app can render the bell and its popover.
- **Scope:** oba, frontend. `packages/shared/src/features/inbox/**`, export in `packages/shared/package.json`, `inbox` strings in shared locales (4.6). Out: shell wiring.
- **Depends on:** P1-U2, P1-U3.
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
- **Verification:** `./mvnw test -Dtest='Mention*UnitTest,UserMentionProviderUnitTest'`; `./mvnw verify -Dit.test='EntityMentionMigrationIT'` green.
- **Size estimate:** 450.

#### P2-U2 Mentioned-in and resolve endpoints
- **Goal:** members read where an object is mentioned and resolve token labels.
- **Scope:** oba, backend. `shrine/mention/{service/MentionQueryService(+impl),mapper,dto/request,dto/response,controller/MentionController}`: `GET /mentions/mentioned-in`, `POST /mentions/resolve`. Out: search, sync (no write endpoint exists).
- **Depends on:** P2-U1.
- **Acceptance criteria:** US-5 with the codes of 4.4, tested with the `USER` type plus a test-only provider and rows inserted through the repository; resolve returns only readable items, at most 100 in; another organization's rows never appear; coverage test passes.
- **Verification:** `./mvnw test -Dtest='Mention*UnitTest,RequiredUserAccessCoverageUnitTest'`; `./mvnw verify -Dit.test='MentionControllerIT'` green.
- **Size estimate:** 400.

#### P2-U3 Cross-app search and Kazan providers
- **Goal:** one endpoint finds tickets, policies and members for autocomplete.
- **Scope:** oba, backend. `GET /mentions/search` in `MentionController`; constants `TICKET`, `COMPLIANCE_POLICY`; `apps/kazan/ticket/helper/TicketMentionProvider`, `apps/kazan/compliance/helper/CompliancePolicyMentionProvider`, search methods on `TicketQueryService` (board-member tickets, key exact or title ILIKE) and `CompliancePolicyQueryService`. Out: other apps.
- **Depends on:** P2-U1.
- **Acceptance criteria:** results grouped by type, at most `limit` per type; a ticket on a board the user is not a member of never appears; a user without Kazan access gets no Kazan types; `q` of 1 or 101 characters is 422; `filterReaders` keeps board members only.
- **Verification:** `./mvnw test -Dtest='TicketMentionProviderUnitTest,CompliancePolicyMentionProviderUnitTest'`; `./mvnw verify -Dit.test='MentionSearchIT'` green.
- **Size estimate:** 540.

#### P2-U4 Kalkan and Otak providers
- **Goal:** Kalkan pages, relations and documents can be searched and mentioned.
- **Scope:** oba, backend. Constants `KALKAN_PAGE`, `RELATION`, `DOCUMENT`; `apps/kalkan/page/helper/KalkanPageMentionProvider` (level VIEW via `resolveLevels`, label = title in the page's first translation), `apps/otak/relation/helper/RelationMentionProvider`, `shrine/document/helper/DocumentMentionProvider`; search methods on their query services.
- **Depends on:** P2-U1.
- **Acceptance criteria:** a page below VIEW is never returned; a GUEST gets no Otak types; deleted rows are skipped; paths as in 4.5.
- **Verification:** `./mvnw test -Dtest='*MentionProviderUnitTest'`; `./mvnw verify -Dit.test='MentionSearchIT'` green.
- **Size estimate:** 520.

#### P2-U5 Shared mentions feature
- **Goal:** any app can show where an object is mentioned and search mention targets.
- **Scope:** oba, frontend. `packages/shared/src/features/mentions/**` (4.6), export, shared locales. Out: mounting.
- **Depends on:** P2-U2, P2-U3.
- **Acceptance criteria:** panel lists sources with icon, label and `appPathUrl` link; empty, loading and error states; no add or remove control; search hook stays disabled below 2 characters and debounces.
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

#### P3-U1 Mention parser, sync and mention notifications
- **Goal:** any app can sync the mentions of a text and notify new mentions.
- **Scope:** oba, backend. `shrine/mention/helper/MentionParser`, `ParsedMentions`, `MentionToken`, `service/MentionService(+impl)` (`syncMentions`, `deleteAllForSource`), `MentionsAddedEvent`, `shrine/mention/listener/MentionInboxListener`. Out: app wiring.
- **Depends on:** P1-U1, P2-U2.
- **Acceptance criteria:** parser reads `<@uuid>`, `<@everyone>`, `<@here>`, `<#type:uuid>` and legacy `<#uuid>` (as `TICKET`), treats an unknown or non-token type as plain text, masks code exactly as `ChatTokenParser` does (its unit cases ported), counts a repeat once; sync adds and removes only rows of that source, drops a self mention and unreadable targets; event lists only newly added users; listener notifies readers of the source except the actor, logs and swallows failures.
- **Verification:** `./mvnw test -Dtest='MentionParserUnitTest,MentionService*UnitTest,MentionInboxListenerUnitTest'` green.
- **Size estimate:** 560.

#### P3-U2 Kazan sources: descriptions, comments, policies
- **Goal:** saving a ticket, comment or policy updates its mentions.
- **Scope:** oba, backend. Calls in `TicketServiceImpl.createTicket/updateTicket`, `CommentServiceImpl` (three methods and delete), `CompliancePolicyService` impl; constant `TICKET_COMMENT` with `apps/kazan/comment/helper/TicketCommentMentionProvider` (label "{ticketKey} comment", path of the ticket).
- **Depends on:** P3-U1, P2-U3.
- **Acceptance criteria:** US-6 for these sources; agent comments sync too; deleting a comment removes its mentions; a mention in a description is listed under the target's "Mentioned in".
- **Verification:** `./mvnw test -Dtest='TicketServiceImplUnitTest,CommentServiceImplUnitTest,TicketCommentMentionProviderUnitTest'`; `./mvnw verify -Dit.test='TicketMentionIT'` green.
- **Size estimate:** 420.

#### P3-U3 Kalkan pages as mention sources
- **Goal:** saving a Kalkan page updates its mentions.
- **Scope:** oba, backend. Calls in `KalkanPageServiceImpl.createPage/updatePage/upsertByPath` with all translation bodies joined; delete removes its mentions.
- **Depends on:** P3-U1, P2-U4.
- **Acceptance criteria:** a mention only in the Dutch body survives a save of the English body; a user without VIEW on the page is not notified.
- **Verification:** `./mvnw test -Dtest='KalkanPageServiceImplUnitTest'`; `./mvnw verify -Dit.test='KalkanPageMentionIT'` green.
- **Size estimate:** 260.

#### P3-U4 Mention node in the shared Markdown editor
- **Goal:** the shared editor writes and shows `@` and `#` chips.
- **Scope:** oba, frontend. New `packages/shared/src/lib/mention-tokens.ts` (grammar and tokenizer, 4.6), new `packages/shared/src/components/markdown-editor-mention.ts`, `mentions` prop and extension in `markdown-editor.tsx`, `@tiptap/extension-mention` in `packages/shared/package.json`, locales. Out: enabling it in apps.
- **Depends on:** P2-U5.
- **Acceptance criteria:** chip round trip Markdown to editor to Markdown is lossless; tickets serialize as `<#ticket:uuid>` and legacy `<#uuid>` parses to the same chip; the tokenizer skips code as the backend parser does; unresolved tokens render "Restricted item"; without `mentions` the editor behaves as today.
- **Verification:** `cd packages/shared && bun test` (including `markdown-editor.test.ts`) green.
- **Size estimate:** 580.

#### P3-U5 Enable mentions in apps
- **Goal:** users mention in ticket descriptions and Kalkan pages and see chips in policies (comments get typed chips in P3-U8).
- **Scope:** oba, frontend. `mentions` on `ticket-form-fields.tsx:1069`, `page-form.tsx:190`, `compliance-detail-layout.tsx:152`.
- **Depends on:** P3-U2, P3-U3, P3-U4.
- **Acceptance criteria:** US-6 end to end for descriptions, pages and policies.
- **Verification:** `bun test` and `npm run typecheck` in `apps/kazan`, `apps/kalkan`.
- **Size estimate:** 300.

#### P3-U6 Chat on the shared parser
- **Goal:** chat reads its tokens with `MentionParser`, and `ChatTokenParser` is gone.
- **Scope:** oba, backend. Delete `apps/kazan/chat/helper/ChatTokenParser.java` and move its test cases; new `apps/kazan/chat/helper/ChatTextHelper` keeps the chat-only parts (`extractTicketKeys`, `normalizeTicketKey`, `renderPlain`, `renderUsersPlain`, `truncate`) on top of the shared masking and token walk; callers in section 3 switch from `ChatTokens` to `ParsedMentions` (chat's ticket ids are the `TICKET` tokens, other types are ignored here); `USER_TOKEN_PATTERN` and `TICKET_TOKEN_PATTERN` leave `ChatConstant`; `forwardedContent` replaces both ticket token forms. `MAX_TICKET_REFS` counts every entity token of a message. Out: the mention table.
- **Depends on:** P3-U1.
- **Acceptance criteria:** every existing chat unit and integration test passes unchanged apart from imports; a message with `<#ticket:uuid>` stores the same `chat_message_ticket_refs` row, push and unread mention as one with `<#uuid>`; plain rendering (search snippets, push body, forward) gives the same text for both forms; an inaccessible ticket in either form is still refused with the existing error; `<#kalkan_page:uuid>` in chat is accepted and kept as written.
- **Verification:** `./mvnw test -Dtest='ChatTextHelperUnitTest,MentionParserUnitTest,Chat*UnitTest'`; `./mvnw verify -Dit.test='Chat*IT'` green; `grep -rn ChatTokenParser backend/src` empty.
- **Size estimate:** 480 counted lines (most of the parser body moves, not grows).

#### P3-U7 Chat messages in the mention store
- **Goal:** every chat mention is in `shrine.entity_mentions`, so a message appears under its targets' "Mentioned in" and a user's mentions have one source.
- **Scope:** oba, backend. Constant `CHAT_MESSAGE` in `MentionEntityType`; `MentionsAddedEvent` skipped for `CHAT_MESSAGE`; new `apps/kazan/chat/helper/ChatMessageMentionProvider` (no search; `resolveReadable` and `filterReaders` via `ChatChannelQueryService.canRead` once per distinct channel; label = channel or direct conversation name; path `/chats?channelId={channelId}&jump={messageId}`, plus `&thread={threadId}`); `syncMentions` in `postMessage`, each forwarded copy, `editMessage`; `deleteAllForSource` in `deleteMessage` and when a daily update or pull request share entry is removed; migration `V1_2_221` (4.3). Chat tables and their writes stay as they are (assumption 8).
- **Depends on:** P3-U6, P2-U3.
- **Acceptance criteria:** US-7; editing a message removes mentions it no longer has; a deleted message leaves no row; the backfill makes old messages appear under their tickets and is idempotent on a second run; `@here`, `@everyone` and reviewer rows never reach the mention table; a user without channel access sees neither the message in "Mentioned in" nor its label; no MENTIONED notification for a chat message.
- **Verification:** `./mvnw test -Dtest='ChatMessageMentionProviderUnitTest,ChatMessageServiceImplUnitTest,MentionService*UnitTest'`; `./mvnw verify -Dit.test='ChatMentionStoreIT,ChatMentionBackfillIT'` green.
- **Size estimate:** 470.

#### P3-U8 One token grammar in web and mobile chat
- **Goal:** web chat, ticket comments and the mobile app read the shared grammar, so no client shows a raw typed token.
- **Scope:** oba, frontend. Web: `features/chat/schemas/index.ts:140,142`, `lib/chat-message-text.ts`, `lib/render-chat-markdown.tsx` and `components/chat-composer.tsx` use `@oba/shared/lib/mention-tokens`; ticket tokens in either form use the `ticketRefs` snapshot as today; other types render as `#label` chips with labels from one `useResolveMentions` call, "Restricted item" when unresolved. Mobile: `lib/schemas/chat.ts:99,101`, `components/chat/chatMentions.ts`, `components/chat/chatTicketRefs.ts` use the same module; other types render as plain text "Linked item" without a link. The chat composers keep writing `<#uuid>` for tickets (assumption 11). Out: chat `#` suggestions for other types.
- **Depends on:** P3-U4, P3-U6.
- **Acceptance criteria:** existing chat tests on web and mobile pass; `<#ticket:uuid>` and `<#uuid>` give the same chip with key and title; a comment from the CLI with `<#kalkan_page:uuid>` renders a link on the web; editing an old message round-trips its tokens unchanged; tokens inside code stay literal.
- **Verification:** `bun test` and `npm run typecheck` in `apps/kazan` and `apps/kazan-mobile`; `npx eslint` on changed paths clean.
- **Size estimate:** 520.

### Later layers (one unit each, specced when picked up)

L-U1 inbox preferences (backend and Account UI, about 500). L-U2 email and push fan-out from `notify` (about 450). L-U3 retention scheduler for read notifications and orphaned mentions (about 250). L-U4 `RealtimeProvider` moved into `@oba/shared` (about 400 moved lines). Each depends on Phase 1.

## 8. Testing

Backend unit (Mockito, per section 7) and integration (`*IT`, Testcontainers, model `backend/src/test/java/com/korur/oba/apps/kazan/backup/integration/AbstractBackupSourceIT.java`): migrations apply; organization isolation for inbox and mentions (404 and empty lists across organizations); access filtering per provider; mention sync add and remove; chat parity (both ticket forms give the same snapshot, push and unread mention) and the backfill; coverage test. Frontend: `bun test` per package for schemas, badge rules, link building, panel states and the editor round trip.

Manual: as MEMBER assign a colleague, see the badge rise live in Kazan and within 60 s in Otak; mention a policy in a ticket description and see the ticket under "Mentioned in" on the policy; as a GUEST of Kalkan without Otak, a mention of a relation shows as "Restricted item" and the relation's panel is unreachable; mention a colleague in a Kalkan page and open the notification; remove Kazan access and see Kazan items disappear.

## 9. Non-functional requirements

Inbox list and count use the two indexes; writes run on their own executor. "Mentioned in" uses `entity_mentions_target_idx`; resolution is one batch per type, never per row. Search caps work at 20 rows per type and 100 characters. The bell is a button with `aria-label` and the count in text; popover and suggestion lists are keyboard-navigable. Times are UTC instants on the wire. No message text is stored in a notification or mention row.

## 10. Open questions and risks

Assumptions to confirm (the spec is written on the first option):
1. Inbox package `connect/inbox`, table `shrine.inbox_notifications`. Alternative `shrine/inbox` changes only paths.
2. Organization-scoped inbox. Alternative: one inbox across organizations, exempt path like `/push/**`, which needs an organization in every response.
3. Live badge only in Kazan, polling elsewhere. Alternative: L-U4 first, about 400 lines more before Phase 1 ends.
4. Phase 1 producers: assignment, chat mention, review request. Alternative: add incident opened (about 80 lines).
5. Producers pass a relative `path`; text is rendered per kind on the client.
6. Mention access by one provider per type in the owning app (model `RealtimeDestinationAuthorizer`). Alternative: an exhaustive switch in shrine like `ResourceAccessQueryServiceImpl`, which gives a compile-time check but makes shrine import every app's search code.
7. `MentionEntityType` is a new enum beside `ResourceAccessType`, not new `ResourceAccessType` constants, because policies, documents and users have no attachment rules there. Alternative: extend `ResourceAccessType` and reuse `verifyResourceAccess` for single reads; search still needs providers.
8. (User decision 2026-12-19.) One grammar, one parser, one store; on that basis the spec keeps `kazan.chat_message_mentions` and `kazan.chat_message_ticket_refs` as chat-owned projections filled from the same `ParsedMentions` in the same transaction, and drops neither. Reason: the mentions table also holds `@here` rows (`via_here`) and pull request reviewer rows that are no text mentions, and three unread-count queries read it by `user_id`; the ticket refs table holds key and title snapshots that survive a deleted ticket, which the mention table must not store (no text in mention rows, section 9). Alternative: a later unit (about 500 lines) points the unread queries at `entity_mentions` plus a new chat-only table for here and reviewer recipients, moves snapshots elsewhere and drops both tables; it risks unread-count performance and changes no user-visible behaviour.
9. Mention sync runs in the source's transaction, so a mention failure rolls back the save. Alternative: after-commit sync, which can lose mentions silently.
10. Chat messages are a mention source only: they never notify through `MENTIONED` (chat already gives push and CHAT_MENTION) and are not searchable in `#`.
11. The chat composers (web and mobile) keep writing `<#uuid>` for tickets, while the shared editor and the CLI write `<#ticket:uuid>`; both forms are read everywhere. Reason: mobile builds already installed read only `<#uuid>`. Alternative: switch the chat composers to `<#ticket:uuid>` in P3-U8; old mobile builds would then show those tokens raw until updated.
12. Other entity types in a chat message are accepted when typed or pasted, stored as mentions and rendered as chips on the web and as "Linked item" on mobile; the chat `#` picker stays ticket-only and the 10-token limit covers every entity token. Alternative: refuse non-ticket types in chat (no mention value from chat beyond tickets).
13. The "Mentioned in" panel ships in Phase 2 and shows its empty state until Phase 3 writes mentions (P3-U2 for descriptions, P3-U7 for chat history). Alternative: move P2-U5 and P2-U6 after P3-U2 so users never see an empty panel; Phase 2 is then backend only.
14. The panel lists only incoming mentions ("Mentioned in"); outgoing mentions are visible as chips in the text itself, so no "Mentions" list is shown. Alternative: add an outgoing list to `GET /mentions/mentioned-in` (about 60 lines).
15. The chat provider is named `ChatMessageMentionProvider`, next to the existing chat entity `ChatMessageMention`; they differ by suffix and package (`helper` versus `entity`). Alternative: `ChatMessageMentionSourceProvider`, longer but impossible to confuse.

Risks: migration numbers may collide with parallel branches (renumber at merge). Kalkan pushes pages to Git (`KalkanPage.pushedVersion`) and the mobile ticket views show raw tokens: tokens appear as `<#type:uuid>` there until those renderers learn them (mobile chat learns them in P3-U8). The chat backfill (P3-U7) runs inside a Flyway migration over all chat messages; on a large chat history it lengthens the deploy. Mention notifications duplicate chat's unread badge until preferences (L-U1).

## Revisions

2026-12-19: Added phases 2 to 4 (reference core, mentions, tags), the phase overview and dependency graph, ticket-ready units with stable ids, the `MENTIONED` kind in the Phase 1 enum, and `bun test` (not vitest) as the frontend runner. The Phase 1 design is unchanged.

2026-12-19 (run 3): The earlier analysis kept two mention systems: chat with its own `<@uuid>`/`<#uuid>` grammar, `ChatTokenParser` and tables, and the rest of oba on `<#type:uuid>` in a separate store, with chat moving there only later. The user replaced this with one grammar, one parser and one store for all of oba. Added US-7 (then US-9), the `CHAT_MESSAGE` type, `deleteAllForSource`, the chat backfill migration, units P3-U6 to P3-U8, the shared token grammar module, and the chat assumptions; assumption 8 records the decision to keep the chat tables as projections.

2026-12-19 (run 4): User decisions. (a) Tags dropped: Phase 4 (P4-U1, P4-U2), `shrine/tag`, `V1_2_221__Shrine_Create_Tags.sql`, the `TAG` type, the Account tags page, US-8 and the tag admin assumption are gone. (b) Manual links dropped: a mention in text is the only relation; `POST /references` and `DELETE /references/{id}`, the `MANUAL`/`MENTION`/`TAG` origin column, the manual source and target flags, US-5 (link objects), the "Add link" combobox, the link panel's remove action and the assumptions on link access and the Phase 2 link panel are gone; the panel is the read-only "Mentioned in". (c) "Reference" is renamed "mention" throughout: `shrine/reference` to `shrine/mention`, `shrine.entity_references` to `shrine.entity_mentions`, `ReferenceEntityType` to `MentionEntityType`, `ReferenceTokenParser` to `MentionParser`, `ReferenceKey` to `MentionToken`, `ReferenceTokens` to `ParsedMentions`, `{Type}ReferenceProvider` to `{Type}MentionProvider`, `/references` to `/mentions`, `REF_*` codes to `MEN_NOT_001`, `reference-tokens.ts` to `mention-tokens.ts`, the `mentionTarget` flag to `tokenTarget`. `deleteAllForTarget` is dropped (deleted targets are hidden, L-U3 cleans up). Migrations are now `V1_2_219` inbox, `V1_2_220` entity mentions, `V1_2_221` chat backfill. User stories renumbered US-1 to US-7; assumptions renumbered 1 to 15, with 13 to 15 new.
