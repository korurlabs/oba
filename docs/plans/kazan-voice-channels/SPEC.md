# Kazan voice channels

Status: approved, in delivery (K1 merged), 2026-12-19. Branch `feat/kazan-voice-channels`.

## 1. Summary

Discord-style voice channels in Kazan chat (`kazan-voice-channels`). A voice channel is a chat channel of the new type `VOICE`. It sits in the sidebar with the text channels and shows, live, the avatars of the people in it. A click joins without ringing; a connected bar with mute, deafen, camera, screen share and leave stays on screen while the user moves around Kazan. Audio, camera video and screen share work from day one. Media runs through a self-hosted LiveKit server in the cluster.

- Roles: OWNER and ADMIN create, rename and delete voice channels. Every member who can read a channel (all ACTIVE members for a public one, its member list for a private one) sees who is in it and may join it.
- Value: quick talks without a calendar invite or a third-party meeting link. Success: a team member joins a voice channel in two clicks, and the sidebar shows a join or leave to every reader within 2 seconds.
- In scope: the `VOICE` type, LiveKit tokens, webhook-driven participant state with reconciliation, sidebar presence, connected bar, a stage view with video tiles and screen share, the LiveKit public IP, NSG rules and DNS record in kara Terraform, the LiveKit deployment in village.
- Out of scope: text chat inside a voice channel, kazan-mobile, recording, ringing or calls in direct messages, noise suppression beyond the browser's default.

## 2. User stories and acceptance criteria

US1. As an owner or admin, I want to create a voice channel, so that the team has a place to talk.
- [ ] The create dialog offers Text or Voice; Voice with PUBLIC or PRIVATE visibility and purpose GENERAL creates a channel with `type: VOICE`.
- [ ] Voice with a purpose other than GENERAL is refused with `KAZ_VAL_112` (422); the dialog hides the purpose choice for Voice.
- [ ] A MEMBER or GUEST gets 403 on create; the client hides the create button for them, as today (`useCanManageChatChannels`).
- [ ] The type cannot change after creation; rename, visibility change, member changes and delete work as for a text channel.

US2. As a member, I want to see who is in each voice channel in the sidebar, so that I know where my colleagues are talking.
- [ ] Under each voice channel row the sidebar lists the avatars and names of its participants, in join order.
- [ ] A join or leave appears for every reader of the channel without a reload, within 2 seconds of LiveKit's webhook.
- [ ] After a socket reconnect or a page load the state comes from `GET /kazan/chat/voice/participants`.
- [ ] A private voice channel's participants are sent only to users on its member list; an owner or admin who only sees it listed (`member: false`) sees no participants.

US3. As a member, I want to join a voice channel with one click and leave it again, so that talking is as easy as on Discord.
- [ ] Clicking a voice channel row asks the browser for the microphone once, joins the room and opens the stage view; no one is rung.
- [ ] Clicking another voice channel while connected leaves the first and joins the second.
- [ ] Joining in a second tab or browser moves the user there; the first tab shows "Connected elsewhere" and drops to disconnected.
- [ ] A denied microphone still joins, muted, with a toast that explains how to allow it.
- [ ] A member who cannot read the channel gets 404 (`KAZ_NOT_015`) on the token request.
- [ ] While LiveKit is not configured the token endpoint answers 503 (`KAZ_UPS_003`) and the client toasts it.

US4. As a connected user, I want a bar with mute, deafen, camera, screen share and leave that survives navigation, so that I can keep working while I talk.
- [ ] The bar sits at the bottom of the sidebar menu and shows the channel name and the connection quality.
- [ ] Mute toggles the microphone; deafen mutes every remote audio track and the microphone; undeafen restores the microphone state from before.
- [ ] Camera and screen share publish and unpublish their tracks; screen share is hidden where `getDisplayMedia` is missing.
- [ ] Navigating anywhere inside Kazan keeps the call; leaving or closing the tab disconnects.
- [ ] A speaking participant's avatar gets a ring in the sidebar and on the stage, from LiveKit's active speaker events, client side.

US5. As a connected user, I want to see cameras and shared screens, so that we can look at the same thing.
- [ ] The voice channel's page shows one tile per participant (video or avatar) and a large tile for a shared screen.
- [ ] Opening the page of a voice channel one is not in shows the participants and a Join button.

US6. As an operator, I want stale state cleared, so that the sidebar never shows ghosts.
- [ ] A participant whose `participant_left` webhook was lost is removed by the reconciliation within 2 minutes.
- [ ] After a LiveKit restart every participant row whose room is gone is removed; while LiveKit is unreachable no row is removed and an error is logged.
- [ ] Deleting a voice channel removes its rows and closes its LiveKit room, which disconnects the people in it.

## 3. Code references

| Item | Kind | Where |
|---|---|---|
| `ChatChannelType` (only `TEXT`) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/enums/ChatChannelType.java:7` |
| `ChatChannel.type` (not updatable) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/entity/ChatChannel.java:92` |
| `ChatChannelCreateRequest` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/dto/request/ChatChannelCreateRequest.java:36` |
| `ChatChannelResponse.type` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/dto/response/ChatChannelResponse.java:35` |
| `POST /kazan/chat/channels`, `@RequiredUserAccess(ADMIN)` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/controller/rest/ChatChannelController.java:150` |
| `ChatChannelServiceImpl.createChannel`, `deleteChannel` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/service/impl/ChatChannelServiceImpl.java:104`, `:189` |
| `ChatChannelMapper.toEntity` (MapStruct, ignores `type` at `:46`) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/mapper/ChatChannelMapper.java:51` |
| `ChatChannelQueryService.verifyChannelAccess`, `canRead` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/service/ChatChannelQueryService.java:63`, `:76` |
| Message create path (`storeMessage`) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/service/impl/ChatMessageServiceImpl.java:224` |
| `ChatValidator.ensureNotDirect` (validator pattern) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/validator/ChatValidator.java:620` |
| `ChatRealtimeListener.onChannelChanged`, `privateChannelAudience` | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/listener/ChatRealtimeListener.java:227`, `:419` |
| `ChatPresenceSignal` (signal record pattern) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/chat/dto/signal/ChatPresenceSignal.java:1` |
| `RealtimeSignalBus` (in-memory simple broker) | existing | `backend/src/main/java/com/korur/oba/connect/realtime/service/RealtimeSignalBus.java:48` |
| `ExceptionDomainKazanError` (last `KAZ_VAL_111`, `KAZ_NOT_015` channel, `KAZ_UPS_002`) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/exception/ExceptionDomainKazanError.java:207`, `:224`, `:322` |
| Integration chains `INTEGRATION_CHAIN_PATHS` | existing | `backend/src/main/java/com/korur/oba/dojo/security/constant/SecurityConstant.java:105`; authority constants such as `AUTHORITY_INTEGRATION_GITHUB` at `:79` |
| `GithubWebhookSignatureFilter` (buffered body), `EuroOfficeSecurityConfig`, `EuroOfficeJwtHelper` (Nimbus HS256) | existing | `backend/src/main/java/com/korur/oba/dojo/security/filter/GithubWebhookSignatureFilter.java:48`, `backend/src/main/java/com/korur/oba/dojo/security/config/EuroOfficeSecurityConfig.java`, `backend/src/main/java/com/korur/oba/connect/eurooffice/helper/EuroOfficeJwtHelper.java:38` |
| `EuroOfficeProperties`, `EuroOfficeConfig`, `EuroOfficeClient` | existing | `backend/src/main/java/com/korur/oba/connect/eurooffice/` |
| `PullRequestApprovalCheckScheduler` (reconciliation pattern) | existing | `backend/src/main/java/com/korur/oba/apps/kazan/pullrequestapproval/scheduler/PullRequestApprovalCheckScheduler.java:47` |
| `chat_channels_purpose_ck` (non-GENERAL needs TEXT and PUBLIC) | existing | `backend/src/main/resources/db/migration/V1_2_76__Kaizen_Add_Chat.sql:44` |
| Sidebar chat rows | existing | `frontend/apps/kazan/components/layout/sidebar-chat-nav.tsx:141` |
| `ChatChannelList`, `useCanManageChatChannels`, `ChatChannelDialog` | existing | `frontend/apps/kazan/features/chat/components/chat-channel-list.tsx:86`, `chat-channel-dialog.tsx:85`, `:134` |
| `ChatChannelTypeSchema`, `chatChannelCreateRequestSchema`, `chatSignalSchema`, `chatUserSignalSchema` | existing | `frontend/apps/kazan/features/chat/schemas/index.ts:189`, `:377`, `:810`, `:847` |
| `useChatChannelListRealtime` | existing | `frontend/apps/kazan/features/chat/hooks/use-chat-realtime.ts:149` |
| API routes `chat` block | existing | `frontend/apps/kazan/lib/api-routes.ts:166` |
| `RealtimeProvider` mount, `KazanAppShell` | existing | `frontend/apps/kazan/app/[locale]/(dashboard)/layout.tsx:80`, `components/layout/kazan-app-shell.tsx:64` |
| `ChatRoutePage` | existing | `frontend/apps/kazan/features/chat/components/chat-route-page.tsx:139` |
| Village oba-korur chart, toggled third-party server: `euroOffice` values block, `with .Values.euroOffice` template, Deployment with a `secretKeyRef`, `euro-office-service` | existing | village `gitops/apps/stormcloud/oba/korur/values.yaml:48`, `templates/euro-office.yaml:1`, `:114`, `:178` |
| Village Secret-mode `KagiSecret` `kagi-euro-office-jwt`, its network policies (`euro-office-ingress-traefik`, `euro-office-oba-api`, `oba-api-euro-office`), Traefik LB | existing | village `gitops/apps/stormcloud/oba/korur/templates/kagi-secrets.yaml:69`, `networkpolicies.yaml:196`, `:226`, `:261`, `gitops/platform/stormcloud/traefik/values.yaml:3` (all at village `origin/main`) |
| oba-api env from a Kagi-filled Secret, `optional: true` | existing | village `gitops/apps/stormcloud/oba/values.yaml:47` (`KAZAN_APPROVALS_GITHUB_PRIVATE_KEY`) |
| `V1_2_219__Kazan_Add_Voice_Channels.sql` (latest applied is `V1_2_218`) | new | `V1_2_155__Kazan_Add_Direct_Messages.sql` |
| `ChatVoiceParticipant` entity (`extends BaseEntity`), repository | new | `backend/src/main/java/com/korur/oba/apps/kazan/chat/entity/ChatChannelMember.java:37`, `repository/ChatChannelMemberRepository.java` |
| `ChatVoiceParticipantMapper` (hand-written `@Component`) | new | `backend-mapper` skill; no hand-written mapper exists in `apps/kazan/chat` yet, so its model is the skill's reference, not `ChatChannelMapper` (MapStruct) |
| `ChatVoiceController` (`/kazan/chat/voice`) | new | `ChatChannelController` |
| `ChatVoiceService`/`Impl`, `ChatVoiceQueryService`/`Impl` | new | `ChatChannelService`, `ChatChannelQueryService` |
| `ChatVoiceStateSignal`, `ChatVoiceChangedEvent` | new | `apps/kazan/chat/dto/signal/ChatChannelSignal.java`, `apps/kazan/chat/event/ChatChannelChangedEvent.java` |
| `ChatVoiceReconcileScheduler` | new | `PullRequestApprovalCheckScheduler` |
| `connect/livekit/` (properties, config, `LiveKitTokenHelper`, `LiveKitRoomClient`, dto, exception) | new | `connect/eurooffice/` |
| `LiveKitWebhookSecurityConfig`, `LiveKitWebhookFilter`, `LiveKitWebhookController` | new | `EuroOfficeSecurityConfig`, `GithubWebhookSignatureFilter`, `connect/github/controller/GithubWebhookController.java` |
| `connected bar` mount point `KazanMenu` | existing | `frontend/apps/kazan/components/layout/kazan-menu.tsx` |
| `frontend/apps/kazan/features/voice/` | new | `features/chat/` (hooks, api, schemas, components) |
| village `gitops/apps/stormcloud/oba/korur/templates/livekit.yaml` | new | `templates/euro-office.yaml` above |

Home considered: voice classes live in `apps/kazan/chat` because the channel, its access check and its signals are chat's; a separate `apps/kazan/voice` domain would reach every one of them through `ChatChannelQueryService` and add a second realtime listener (see section 10, A2).

## 4. Technical design

### 4.1 Domain

Backend: `apps/kazan/chat` gains the voice classes; `connect/livekit` holds the provider glue (token signing, webhook verification, the RoomService client) and knows nothing of channels. LiveKit is the source of truth for who is connected; the backend keeps a copy fed by webhooks, corrected by reconciliation, and only that copy reaches clients. Media never passes through the backend. Frontend: a new `features/voice` owns the LiveKit session; `features/chat` and the sidebar read it.

### 4.2 Data model

`ChatChannelType` gains `VOICE` ("A channel people talk in by voice, camera and screen share; it holds no messages"). `ChatChannel` is unchanged.

New entity `ChatVoiceParticipant` (`kazan.chat_voice_participants`), `extends BaseEntity` with `@SuperBuilder` and explicit `nullable` on every column, as `ChatChannelMember`. Rows are hard-deleted: a row mirrors a live connection and carries no audit value, so the soft-delete rule does not apply. The channel is referenced by UUID column with a database FK, no `@ManyToOne`.

| Field | Type | Rule |
|---|---|---|
| `channelId` | UUID, not null | FK `chat_channels(id)` ON DELETE CASCADE (fires only on a hard delete; `ChatChannel` is a `SoftDeleteBaseEntity`) |
| `organizationId` | UUID, not null | copied from the channel, for the reconciliation and the REST list |
| `userId` | UUID, not null | LiveKit identity; unique with `channelId` |
| `participantSid` | varchar(64), not null | LiveKit participant SID of the latest join |
| `joinedAt` | Instant, not null | from the webhook's `participant.joinedAt`, UTC |

### 4.3 Migrations

`V1_2_219__Kazan_Add_Voice_Channels.sql`:
1. Add the value `VOICE` to the enum type `kazan_chat_channel_type_enum` (renamed in `V1_2_127__Kazan_Rename_Kaizen_Schema_Types_And_Values.sql:49`; the migration engineer confirms its schema there).
2. Table `kazan.chat_voice_participants`: `id` UUID PK, `channel_id` UUID NOT NULL, `organization_id` UUID NOT NULL, `user_id` UUID NOT NULL, `participant_sid` VARCHAR(64) NOT NULL, `joined_at` TIMESTAMPTZ NOT NULL, audit timestamps as in the base entity; `chat_voice_participants_channel_fk` (ON DELETE CASCADE), `chat_voice_participants_channel_user_uk (channel_id, user_id)`, index `chat_voice_participants_organization_idx (organization_id)`.
`chat_channels_purpose_ck` already refuses a VOICE channel with a non-GENERAL purpose; no change.

### 4.4 API contract

All under the main JWT chain, header `X-Organization-ID` required.

`POST /kazan/chat/channels` (existing, ADMIN): request gains `type` (`TEXT` | `VOICE`), optional: null means `TEXT` (`ChatChannelServiceImpl.selectChannelType`), so existing clients keep working. `ChatChannelMapper` ignores `type`, so `createChannel` sets it from the request; the MapStruct mapper is not migrated in this feature. Errors: 422 `KAZ_VAL_112 VAL_CHAT_VOICE_PURPOSE` when `type = VOICE` and `purpose != GENERAL`.

`POST /kazan/chat/voice/channels/{channelId}/token`, `@RequiredUserAccess(GUEST)` (any reader, as reading a channel). No body. 200:
```text
ChatVoiceTokenResponse(String serverUrl, String roomName, String token, Instant expiresAt)
```
Errors: 404 `KAZ_NOT_015` (missing, deleted, other organization, private without the caller); 422 `KAZ_VAL_114 VAL_CHAT_CHANNEL_NOT_VOICE` (new); 503 `KAZ_UPS_003 UPS_VOICE_UNAVAILABLE` while LiveKit is not configured.

`GET /kazan/chat/voice/participants`, `@RequiredUserAccess(GUEST)`: the participants of every voice channel the caller can read (public, or private with the caller on the list), no paging (bounded by organization size).
```text
List<ChatVoiceChannelStateResponse(UUID channelId, List<ChatVoiceParticipantResponse> participants)>
ChatVoiceParticipantResponse(UUID userId, String firstName, String lastName, Instant joinedAt)
```
`ChatVoiceParticipantMapper.toChannelStateResponses(List<ChatVoiceParticipant>)` groups by channel and looks people up in one batch through `UserQueryService.getUserEntitiesByIds` (no avatar url: the backend holds no avatars); it is called only inside the `@Transactional(readOnly = true)` query method.

`POST /kazan/integrations/livekit/webhook` (new integration chain, no JWT): body `application/webhook+json`, max 64 KiB. `LiveKitWebhookFilter` buffers the body and refuses above 64 KiB; `LiveKitTokenHelper.isWebhookTrusted` verifies `Authorization` (bare JWT, `Bearer ` accepted): an HS256 JWT signed with the LiveKit API secret, `iss` equal to the API key, not expired, and claim `sha256` equal to base64(SHA-256(raw body)); otherwise 401. Handled events: `participant_joined`, `participant_left`, `participant_connection_aborted`, `room_finished`; others answer 200 and are ignored. Rooms whose name lacks the `kazan-voice-` prefix are ignored. Answers 200 `{}` after commit.

Realtime: signal `VOICE_STATE` `{type, channelId, participants: [{userId, joinedAt}]}`, the full list of one channel after each change. Public channel: organization chat topic. Private channel: the user queue `/queue/chat` of each member on its list.

### 4.5 Service layer

```text
ChatVoiceService.issueToken(User user, UUID organizationId, UUID channelId): ChatVoiceTokenResponse
ChatVoiceService.receiveWebhook(LiveKitWebhookEvent event): void ; recordJoined(String roomName, String participantSid, String identity, Instant joinedAt): void
ChatVoiceService.recordLeft(String roomName, String participantSid): void ; clearRoom(String roomName): void
ChatVoiceService.endChannel(UUID channelId) ; removeLostReaders(UUID organizationId, UUID channelId) ; reconcileChannel(UUID channelId) ; listOpenRoomChannelIds(): List<UUID>
ChatVoiceQueryService.listParticipants(User user, UUID organizationId): List<ChatVoiceChannelStateResponse>
ChatVoiceQueryService.listChannelParticipantIds(UUID channelId): List<ChatVoiceParticipantRefProjection> ; listOccupiedChannelIds(): List<UUID>
LiveKitTokenHelper.signJoinToken(String identity, String name, String room, Duration lifetime): LiveKitToken ; signRoomServiceToken(String room): String ; isWebhookTrusted(String token, byte[] body): boolean
LiveKitRoomClient.listParticipants(String room) ; removeParticipant(String room, String identity) ; deleteRoom(String room) ; listRooms()
```
Rules:
- Room name: `kazan-voice-` + channel UUID; one persistent room per channel. LiveKit creates it on first join (`empty_timeout` default), so nothing is pre-created.
- Token: identity = user UUID, name = display name, TTL 10 minutes (only for joining; an active connection is kept by LiveKit). Grant `roomJoin`, `room`, `canSubscribe`, `canPublish`, `canPublishData: false`, `canPublishSources: [microphone, camera, screen_share, screen_share_audio]`. One identity per room means a second tab replaces the first (LiveKit `DUPLICATE_IDENTITY`).
- `recordJoined` checks again that the identity is an ACTIVE member who can read the channel (`canRead`); otherwise it removes the participant from the room through `LiveKitRoomClient` and records nothing. Upserts on `(channel_id, user_id)` with the new SID.
- `recordLeft` deletes only the row whose SID matches, so a late `left` of an old session never removes a re-join.
- Each change publishes `ChatVoiceChangedEvent(channelId)` (PR 7 adds `disconnectedUserIds`, `roomClosed`, acted on by `ChatVoiceRoomListener` after commit); `ChatRealtimeListener.onVoiceChanged` (AFTER_COMMIT, async) reads the channel's rows through `ChatVoiceQueryService.listChannelParticipantIds(channelId)` (ids and `joinedAt` only, no mapper, since a mapper never runs in an after-commit listener) and publishes `VOICE_STATE` with the audience rule of 4.4.
- `deleteChannel` of a VOICE channel deletes the channel's participant rows explicitly in the same transaction and calls `LiveKitRoomClient.deleteRoom` after commit. `deleteChannel` soft-deletes (`ChatChannelServiceImpl.java:194`), so the FK cascade never runs there; it covers only a hard delete. A visibility change or member removal on a voice channel removes the participant rows of users who lost access and their LiveKit connections.
- Text paths refuse a VOICE channel: `ChatValidator.ensureTextChannel(ChatChannel)` (`ChatValidator.java:699`, 422 `KAZ_VAL_113 VAL_CHAT_CHANNEL_NOT_TEXT`) in message create, forward target, thread create and pin; message lists return empty.
- `ChatVoiceReconcileScheduler` (fixed delay 60 s, initial 30 s) calls `reconcileChannel` for each occupied channel and each open `kazan-voice-` room (`listRooms`): rows whose SID LiveKit no longer lists are dropped, users who lost read access are removed from rows and room, and the room of a deleted or non-VOICE channel is deleted (decision 2026-12-19). A room-not-found clears the channel. Any client failure logs at error and changes nothing (no silent failures, no ghost removal on an outage). Runs on every replica; it is idempotent.
- Transactions: `@Transactional` per webhook event and per reconciled channel; LiveKit calls happen outside the transaction.

### 4.6 Client

Library: `livekit-client` (browser SDK only; no `@livekit/components-react`, the UI is drawn with `@oba/ui` primitives). Files in `frontend/apps/kazan/features/voice/`:
- `schemas/index.ts`: zod `chatVoiceTokenResponseSchema`, `chatVoiceChannelStateSchema`, `chatVoiceStateSignalSchema`; `ChatChannelTypeSchema` becomes `z.enum(["TEXT", "VOICE"])` and `chatChannelCreateRequestSchema` gains `type`.
- `api/index.ts` and `lib/api-routes.ts` `chat.voiceToken(channelId)`, `chat.voiceParticipants`.
- `hooks/use-voice-participants.ts`: React Query `VOICE_KEYS.participants(orgId)`; patched by `VOICE_STATE` (the signal carries ids only; names and avatars come from the organization members the chat feature already loads, see `chat-members-popover.tsx`, and an unknown id triggers a refetch of the REST list) in `useChatChannelListRealtime` (both org topic and user queue); refetched on `useRealtimeResync`.
- `voice-session-provider.tsx`: mounted in `layout.tsx` inside `RealtimeProvider`, so the `Room` survives navigation. Holds `room`, `channelId`, `state` (`idle | connecting | connected | reconnecting | elsewhere | error`), `micMuted`, `deafened`, `cameraOn`, `screenSharing`, `activeSpeakerIds`; actions `join(channel)`, `leave()`, `toggleMic()`, `toggleDeafen()`, `toggleCamera()`, `toggleScreenShare()`. Leaves on organization switch and on `pagehide`. Every failed action toasts and logs (rule 10).
- `components/voice-channel-row.tsx`: in `ChatChannelList`, a `Volume2` icon row; click joins and navigates to the channel path; under it `voice-participant-list.tsx` with avatar, name and a speaking ring; hidden in the collapsed rail, where the row shows a count.
- `components/voice-connected-bar.tsx`: sticky at the bottom of `KazanMenu`; channel name, quality dot, the five buttons with `aria-pressed` and tooltips.
- `components/voice-stage.tsx`: rendered by the channel page when `type === "VOICE"` instead of the message view; tile grid, screen share large, Join button when not connected.
- `ChatChannelDialog`: a Text or Voice radio on create only; Voice hides the purpose field.
- i18n: `voice.*` keys in `locales/en.json`, `nl.json`, `tr.json` (join, leave, mute, unmute, deafen, camera, shareScreen, stopSharing, connectedElsewhere, micDenied, unavailable, connecting).

## 5. Access control

| Operation | Roles | Backend | Client |
|---|---|---|---|
| Create, rename, delete voice channel | OWNER, ADMIN | existing `@RequiredUserAccess(ADMIN)` on the channel endpoints | create button hidden by `useCanManageChatChannels` |
| Get token (join) | any reader | `@RequiredUserAccess(GUEST)` + `verifyChannelAccess` + `ensureVoiceChannel` | row only listed for readers |
| List participants | any reader | `@RequiredUserAccess(GUEST)`, filtered by readable channels | |
| Webhook | LiveKit only | own chain, HS256 signature + body hash, authority `INTEGRATION_LIVEKIT`, path added to `INTEGRATION_CHAIN_PATHS` | n/a |

Tenant separation: the token names a room of one channel, the channel is checked against the header organization, and `recordJoined` re-checks the identity against the channel's organization, so a token cannot be replayed across organizations. The LiveKit API secret never leaves the backend and the pod.

## 6. Integration points

- LiveKit server (new, village): signaling WSS through Cloudflare, media direct; webhooks to `http://oba-api-service.sensey.svc.cluster.local/kazan/integrations/livekit/webhook`; RoomService (`/twirp/livekit.RoomService/ListParticipants`, `DeleteRoom`, `RemoveParticipant`) from oba-api at `http://livekit-service.sensey.svc.cluster.local:7880`. Both run in namespace `sensey`.
- Properties `oba.integrations.livekit.{public-url,internal-url,api-key,api-secret}` from env `LIVEKIT_PUBLIC_URL`, `LIVEKIT_INTERNAL_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`, empty by default so the app starts without LiveKit (`isConfigured()`, secret at least 32 bytes). Local dev: the `local` environment of the developer's Kagi app holds no LiveKit keys and none is added, so locally the token endpoint answers 503 (`KAZ_UPS_003`) and the webhook chain refuses every call; nothing else changes.
- Realtime: `ChatRealtimeListener` and the existing STOMP destinations; no new destination.

### Infrastructure (kara, lands first)

Done: merged as korurlabs/kara#250. V1 still waits for the `main` apply of both Terraform workflows.

Azure and Cloudflare resources are Terraform in kara (`korurlabs/kara`): a pull request runs `terraform plan` with the read identity, and the merge to `main` plans again and applies with the write identity (`.github/workflows/terraform-azure.yml:8`, `terraform-cloudflare.yml`; kara `README.md:25`). Nothing in Azure or Cloudflare is created by hand.

1. `azure/modules/networking/az-public-ips.tf`: new `azurerm_public_ip` `livekit-public-ip`, name `${var.company}-${var.environment}-public-ip-livekit` (renders `sensey-prod-public-ip-livekit`, NAMING.md `<org>-<env>-<component>-<qualifier>`), Static, Standard, in `var.resource-group`, no `domain_name_label`; shaped like `sensey-public-ip` at `:1`. Output `livekit-public-ip` in `networking/output.tf` (like `:13`).
2. `azure/modules/security/az-network-security-groups.tf`: two `security_rule` blocks on `sensey-aks-nsg` (`:4`), priorities 102 and 103 (`:12` holds 101): `AllowLiveKitUdp7882Inbound` (Udp 7882) and `AllowLiveKitTcp7881Inbound` (Tcp 7881), source `*` (callers are any network), destination `var.livekit-public-ip.ip_address`. AKS load-balancer rules use floating IP, so packets reach the node addressed to the public IP, which is also what the AKS-managed node NSG rules name. Each block carries `#trivy:ignore:AZU-0047` with the reason (media ports must be reachable from any client), as `:3` does for AZU-0051. New variable `livekit-public-ip` in `security/variables.tf`, passed in `azure/production/main.tf:117`.
3. `azure/modules/locks/az-locks.tf`: lock `sensey-prod-public-ip-livekit-lock`, like `sensey-prod-public-ip-lock` at `:41`.
4. `cloudflare/production/records-korur.com.tf`: `livekit.korur.com/CNAME` to `prod.korur.com`, `proxied = true`, `ttl = 1`, like `api.korur.com` at `:5`. Signaling then reaches the public Traefik like the API (A12). No DNS-only record at launch: clients learn the media address from ICE candidates (`node_ip`), not from DNS. `turn.korur.com` (DNS-only A record to the LiveKit IP) and the NSG rule for TCP 443 come with TURN (A6).
5. No role change: the cluster identity already holds Network Contributor on `sensey-prod-rg` (`azure/modules/role_assignments/az-roles-assignments.tf:15`, reason at `:1` to `:13`), which the cloud provider needs to attach a static IP named by `azure-pip-name` in that group.

After the K1 apply, the main agent reads the IP address from the `main` run's job summary (or `az network public-ip show -g sensey-prod-rg -n sensey-prod-public-ip-livekit`) for V1.

### Deployment (village, after K1)

LiveKit serves Oba only, so it runs inside the oba-korur chart in namespace `sensey` beside oba-api, exactly like Euro Office: one `livekit` values block, and every LiveKit object renders only while it is set (A13). No separate chart, no `livekit` namespace, no Argo CD application of its own; the existing oba-korur application syncs it.

Keys: LiveKit reads its keys only as YAML `<key>: <secret>`, from `--key-file` or env `LIVEKIT_KEYS` (livekit `cmd/server/main.go:58`, `:62` at `v1.14.1`). The pod composes `LIVEKIT_KEYS` with Kubernetes env expansion from the two keys of one Secret, so one Kagi app feeds LiveKit and oba-api and the secret is stored once.

1. oba-korur `values.yaml`: a `livekit` block after `euroOffice` (`:48`), commented like it: `image` `livekit/livekit-server:v1.14.1@sha256:<digest>` (pinned by tag and digest; V1 reads the digest), `nodeIp` (the K1 address), `apiKey: kazan-prod` (the key name, not a secret; it names the webhook signer), `appId` (V1 looks up the id of `/oba/livekit`) and `folderPath: /oba/livekit`. `Chart.yaml` description gains LiveKit.
2. `templates/livekit.yaml` (new), wrapped in `{{- with .Values.livekit }}` as `euro-office.yaml:1`, with a header comment naming where its secret, route and policies live:
   - ConfigMap `livekit-config`: `config.yaml` with `port: 7880`, `rtc.tcp_port: 7881`, `rtc.udp_port: 7882` (single-port mux), `rtc.use_external_ip: false`, `rtc.node_ip`, `webhook.api_key` and `webhook.urls` (`http://oba-api-service.sensey.svc.cluster.local/kazan/integrations/livekit/webhook`); no keys in it.
   - Deployment `livekit`, label `app: livekit`: one replica (single node, no Redis), `strategy: Recreate`, `priorityClassName: best-effort`, `automountServiceAccountToken: false`, `enableServiceLinks: false` (as `euro-office.yaml:54`, so no `*_SERVICE_*` variable of a sensey Service reaches the server), no `hostNetwork` or `hostPort`, ports `http` 7880, `rtc-tcp` 7881, `rtc-udp` 7882/UDP, readiness on `/` port 7880, `terminationGracePeriodSeconds: 600`, requests 500m/512Mi, memory limit 2Gi. Env: `LIVEKIT_CONFIG` by `configMapKeyRef`; `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET` by `secretKeyRef` to `oba-livekit`, as `euro-office.yaml:114`; then `LIVEKIT_KEYS` with value `"$(LIVEKIT_API_KEY): $(LIVEKIT_API_SECRET)"`, which the kubelet expands at start, so the pod spec holds no secret. A pod annotation carries a checksum of the ConfigMap only.
   - Service `livekit-service`: ClusterIP port 7880 (signaling, RoomService), named like `euro-office-service`.
   - Service `livekit-media`: type LoadBalancer, annotations `service.beta.kubernetes.io/azure-load-balancer-resource-group: sensey-prod-rg` and `azure-pip-name: sensey-prod-public-ip-livekit`, `externalTrafficPolicy: Local`; ports UDP 7882 and TCP 7881 (TCP 443 to TURN/TLS 5349 once TURN is on, A6).
   - IngressRoute `livekit-ingressroute`: `livekit.korur.com` on entry point `websecure` with `tls.secretName: korur-com-origin-tls` to `livekit-service` port 7880, like `api-routes.yaml:19`. It lives here, not in `web-routes.yaml` (tunnel-only routes on `websecure-internal`) or `api-routes.yaml` (oba-api's hosts).
3. `templates/kagi-secrets.yaml`: Secret-mode `KagiSecret` `kagi-oba-livekit` in `kagi-operator-system`, `appId`, `environment: production`, `folderPath: /oba/livekit`, `managedSecret` `oba-livekit` in `sensey`, no rollout, in `{{- with .Values.livekit }}` and with a comment shaped like `kagi-euro-office-jwt` (`:69`). The keys never go into `/oba/api`, where an injected value of the same name would win over the `secretKeyRef`.
4. `templates/networkpolicies.yaml`, in `{{- with .Values.livekit }}` after the Euro Office policies, since `sensey-default-deny` (`:9`) drops everything else: `livekit-ingress-traefik` (TCP 7880 from Traefik, as `:196`); `livekit-ingress-media` (UDP 7882 and TCP 7881 from `ipBlock 0.0.0.0/0`, callers are any network); `livekit-oba-api` (ingress TCP 7880 from `app: oba-api`, egress TCP 8080 to it, for webhooks) and `oba-api-livekit` (the same traffic on oba-api's side), shaped like `:226` and `:261`.
5. oba `values.yaml` api env, after `EURO_OFFICE_BACKEND_URL` (`:75`) and in the shape of the Euro Office entries: `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET` by `secretKeyRef` to `oba-livekit`, `optional: true` (until the Secret exists oba-api starts and the token endpoint answers 503); `LIVEKIT_PUBLIC_URL=wss://livekit.korur.com`, `LIVEKIT_INTERNAL_URL=http://livekit-service.sensey.svc.cluster.local:7880`.
6. User step, done 2026-12-19: Kagi app `/oba/livekit`, environment `production`, keys `LIVEKIT_API_KEY` (`kazan-prod`) and `LIVEKIT_API_SECRET` (48 random bytes, base64). If the `KagiSecret` status reports an access error, the operator's workload binding lacks the scope `/oba/livekit:production`; adding it is the user's step.

Rotation: set a new secret in `/oba/livekit`, wait for the Last Sync of `kagi-oba-livekit`, then restart `livekit` and oba-api together; tokens and webhooks signed with the old secret are refused in the gap.

## 7. Implementation units

| # | Role | Scope | Unit | Files or modules | Needs unit | Est. lines | PR |
|---|---|---|---|---|---|---|---|
| 1 | coding-engineer | kara | LiveKit public IP and output, NSG rules, delete lock, `livekit.korur.com` record | kara paths in 6 | none | 60 | K1 |
| 2 | coding-engineer | village | oba-korur `livekit` values block, `templates/livekit.yaml` (ConfigMap, Deployment, Services, IngressRoute), `KagiSecret` `kagi-oba-livekit`, network policies, oba api env | village paths in 6 | 1 applied | 300 | V1 |
| 3 | database-migration-engineer | schema | enum value, participants table | `V1_2_219__Kazan_Add_Voice_Channels.sql` | none | 40 | 1 |
| 4 | coding-engineer | backend | `VOICE` type, create request `type`, purpose rule, `ensureTextChannel` on text paths, error codes, tests | enum, request, validator, services, `ExceptionDomainKazanError` | 3 | 280 | 1 |
| 5 | coding-engineer | backend | `connect/livekit`: properties, config, token helper, room client, dto, exception, tests | `connect/livekit/**`, `application.properties` | none | 420 | 2 |
| 6 | coding-engineer | backend | token endpoint, `ChatVoiceService.issueToken`, tests | `ChatVoiceController`, service | 4, 5 | 334 | 3 |
| 7 | coding-engineer | backend | webhook chain, filter, controller, `recordJoined/Left`, `clearRoom`, entity, repository, tests | `dojo/security/**`, `apps/kazan/chat/**` | 3, 5 | 905 | 4, 5 |
| 8 | coding-engineer | backend | `VOICE_STATE` signal and listener, `GET participants`, delete and access-loss cleanup, reconcile scheduler, tests | listener, query service, scheduler | 7 | 1100 | 6, 7 |
| 9 | coding-engineer | frontend | schemas, API, participants hook and realtime patch, create dialog type, voice rows with participants, tests | `features/voice`, `features/chat`, `sidebar-chat-nav.tsx`, locales | 1-8 merged | 520 | FE1 |
| 10 | coding-engineer | frontend | `livekit-client`, session provider, connected bar (mic, deafen, leave, speaking), tests | `features/voice`, `layout.tsx`, `kazan-menu.tsx` | 9 | 520 | FE2 |
| 11 | coding-engineer | frontend | camera, screen share, stage view on the channel page, tests | `features/voice/components`, `chat-route-page.tsx` | 10 | 480 | FE3 |

Merge order and the review loop: see Delivery. K1 (kara, merged as korurlabs/kara#250) applied, then V1 (village; the Kagi step is done), then oba PR 1 to 7 and FE1 to FE3. Backend PRs 1 to 7 can be released before the frontend; with LiveKit unconfigured the token endpoint answers 503.

## 8. Testing

Backend unit (Mockito): token claims and TTL; webhook verifier accepts a valid token and refuses a wrong secret, wrong issuer, expired token, altered body and missing header; `recordLeft` with an old SID keeps the row; `recordJoined` for a non-reader removes the participant; reconcile removes ghosts and changes nothing when the client throws; create VOICE with DAILY_UPDATES refused; message create in a VOICE channel refused.
Backend integration (Postgres): migration applies; create VOICE channel; token 404 for a private channel without membership, 403 for no membership, 503 unconfigured; webhook 401 unsigned, 200 signed and row stored; `GET participants` hides private channels; channel delete removes the participant rows.
Frontend (Vitest, Testing Library): create dialog sends `type`; sidebar row renders participants and patches on a `VOICE_STATE`; connected bar buttons call the session actions and reflect `aria-pressed`; provider leaves on organization change; error toasts on a failed token and on a denied microphone.
Manual: two browsers, admin creates public and private voice channels; member joins, the other sees the avatar; mute, deafen, camera, screen share; navigate across boards and keep the call; second tab takes over; kill the LiveKit pod and see ghosts cleared within 2 minutes; a GUEST joins a public channel; a member not on a private channel sees neither the channel nor its participants; a phone hotspot and a UDP-blocked network connect (TCP 7881).

## 9. Non-functional requirements

- Capacity: one SFU on the single node; plan for 4 rooms of 8 people with camera. LiveKit's CPU is the limit; requests 500m, no CPU limit, best measured after launch.
- Latency: sidebar update under 2 s after a webhook; join under 3 s on a good network.
- Security: tokens short-lived and room-scoped; webhook verified before the body is parsed; the media ports carry only DTLS-SRTP; no secret in values or env files.
- Accessibility: every control a labelled button with `aria-pressed`; speaking shown by ring and by `aria-live` only on join and leave.
- Browsers: current Chrome, Edge, Firefox, Safari desktop; screen share hidden where unsupported. Mobile browsers join audio only as best effort; kazan-mobile is out of scope.
- Multi-replica: the simple broker reaches only sessions on the same replica (`RealtimeSignalBus.java:38`); during the Sunday two-replica window a signal can miss clients on the other replica, which the REST resync on reconnect repairs, as for every chat signal today.

## 10. Open questions and risks

Assumptions to confirm (the spec is written on the first option):
- A1. Room per channel, identity = user UUID, so a second tab takes over the first. Alternative: identity per tab lets one user appear twice and needs dedupe in the sidebar.
- A2. Voice code in `apps/kazan/chat` and `features/voice`. Alternative: a backend domain `apps/kazan/voice` with its own listener; cleaner package, more cross-domain calls.
- A3. Participant state in Postgres, not in memory. Alternative: an in-memory map per replica is simpler but is lost on restart and splits across replicas.
- A4. Private voice channels show participants only to listed members, not to admins who see the channel with `member: false`. Alternative: include online admins, as channel-change signals do.
- A5. The public IP, NSG rules, delete lock and DNS record are a kara Terraform PR (K1) that is merged and applied before V1. LiveKit gets its own static IP rather than sharing `sensey-prod-public-ip` with Traefik: media ports and their rules stay apart from the ingress IP that every proxied hostname points at, and a later move or removal of LiveKit does not touch ingress. Alternative: share the Traefik IP (the cloud provider allows several Services on one IP with distinct ports), which saves one Standard IP's monthly cost but couples the media Service to the Traefik Service's load-balancer frontend.
- A6. TURN/TLS on 443 is off at launch (UDP 7882 plus ICE/TCP 7881 cover most networks). It turns on when a publicly trusted certificate for `turn.korur.com` is in Kagi; the Cloudflare origin certificate is not trusted by browsers. Alternative: block launch on the certificate and serve networks that allow only 443.
- A7. Connected bar placed at the bottom of `KazanMenu`. Alternative: a new footer slot in `packages/ui/sky/app-shell.tsx`, shared by every app.
- A8. Media path: a LoadBalancer Service on the K1 static IP, not `hostNetwork`, because AKS nodes have no public IP.
- A9. `VOICE_STATE` carries user ids and `joinedAt` only; the client takes names and avatars from the members it already caches. Alternative: send names in the signal, which needs a person lookup in the after-commit listener.
- A10. `ChatChannelMapper` stays MapStruct; `createChannel` sets `type` itself. Alternative: migrate the chat channel mapper to a hand-written one first, one more PR before PR 1.
- A11. Join is open to GUEST members who can read the channel, as reading a channel is today (`ChatChannelController.java:77`). Alternative: MEMBER and above only.
- A12. Signaling `livekit.korur.com` is a proxied CNAME to `prod.korur.com` on the public `websecure` entry point, like the API, not a tunnel route: every tunnel route gets a Cloudflare Access application (kara `cloudflare/production/variables-tunnel.tf:7`), and a browser WebSocket to a second Access hostname has no Access cookie and cannot follow the login redirect. Alternative: a tunnel route with Access, which needs the Access session shared across hostnames first.

- A13. LiveKit runs in the oba-korur chart in `sensey`, toggled by a `livekit` values key exactly like Euro Office, from image `livekit/livekit-server` `v1.14.1`, with one Secret-mode `KagiSecret` (`oba-livekit`) read by both pods through `secretKeyRef` and `LIVEKIT_KEYS` composed by env expansion (user decision, 2026-12-19). The published upstream chart (1.9.0 at most on `https://helm.livekit.io`) lags the server, has no extra env, always sets `hostPort` on 7881 and 7882, and reads keys only from a `keys.yaml` file, which would need a duplicate Kagi key holding `kazan-prod: <secret>`. Alternative: a separate templates-only chart in a `livekit` namespace with its own Argo CD application; it isolates LiveKit but adds a namespace, a second `KagiSecret` and cross-namespace policies for a server only Oba uses.
Risks: LiveKit CPU on the single node competes with Oba; Azure LB UDP health probes do not exist, so the LB probes TCP 7881; `ALTER TYPE ... ADD VALUE` cannot run inside a transaction with a use of the new value in the same migration (keep the table creation free of it); lost webhooks are repaired only by the reconciliation interval.

## Delivery

Strictly one pull request at a time: the next one starts only after the previous one is merged. Kara first, then village, then oba in the order below. K1 counts as done only when the `main` run of both Terraform workflows has applied it. Each oba PR is branched from current `main` in its own worktree.

| PR | Repo | Contents | Units | Est. counted lines |
|---|---|---|---|---|
| K1 | kara | `sensey-prod-public-ip-livekit` and its output, NSG rules UDP 7882 and TCP 7881, delete lock, `livekit.korur.com` record (merged: korurlabs/kara#250) | 1 | 60 |
| V1 | village | oba-korur `livekit` values block, `templates/livekit.yaml` (ConfigMap, Deployment with `LIVEKIT_KEYS`, Services, IngressRoute), `KagiSecret` `oba-livekit`, network policies, oba api env | 2 | 300 |
| 1 | oba | migration, `VOICE` type, create `type`, purpose rule, `ensureTextChannel`, error codes, tests (merged: oba#407) | 3, 4 | 320 |
| 2 | oba | `connect/livekit`: properties, config, `signJoinToken`, `signRoomServiceToken`, `listParticipants`, tests (oba#409) | 5 | 600 |
| 3 | oba | token endpoint `POST /kazan/chat/voice/channels/{channelId}/token`, `KAZ_VAL_114` (422), `KAZ_UPS_003` (503), tests | 6 | 334 |
| 4 | oba | `ChatVoiceParticipant` entity and repository, `receiveWebhook`, `recordJoined/Left`, `clearRoom`, `removeParticipant`, tests | 7 | 484 |
| 5 | oba | webhook chain: `LiveKitWebhookFilter` (64 KiB), `LiveKitWebhookSecurityConfig`, `POST /kazan/integrations/livekit/webhook`, `isWebhookTrusted`, tests | 7 | 421 |
| 6 | oba | `ChatVoiceChangedEvent`, `VOICE_STATE` signal and listener, `GET /kazan/chat/voice/participants`, mapper, tests | 8 | 519 |
| 7 | oba | channel delete and access-loss cleanup, `deleteRoom`, `listRooms`, reconcile scheduler (ghosts, lost readers, orphan rooms), tests | 8 | under 600 |
| FE1 | oba | frontend schemas, API, participants hook, realtime patch, create dialog type, sidebar voice rows, locales, tests | 9 | 520 |
| FE2 | oba | `livekit-client`, session provider, connected bar, speaking ring, tests | 10 | 520 |
| FE3 | oba | camera, screen share, stage view, tests | 11 | 480 |

The Kagi step (section 6, Deployment step 6) was the user's and is done (2026-12-19); it is no PR. Measured counts split the backend into PRs 1 to 7 above. Never `size/override`.

Feedback loop per pull request:
1. A `coding-engineer` subagent implements the PR's units in the worktree, runs compilation, lint and tests, and measures the count with the `pr-size-limit` command. The main agent pushes and opens the PR with `gh` under the default account (Merthan Tukus).
2. The main agent switches `gh` to the devskorur account (`gh auth switch --user kadir-kara-korur`). A fresh reviewer subagent (`feature-code-reviewer`, loading `code-review-convention` and the skills of the changed layers) reads the diff and posts inline review comments with `gh api` as a review of event `COMMENT`, never `APPROVE`. It covers conventions correctly applied, code quality and security (`secure-coding`), each comment with file, line and reason.
3. The main agent switches `gh` back to Merthan and judges every comment. A valid one goes to a new `coding-engineer` subagent with the comment as its brief, is fixed in a new commit and answered with the commit; an invalid one is answered with the reason. Each thread is then resolved under the Merthan account.
4. When no thread is open and every required check of the repository is green (oba: CI, `pr-size-limit`, CodeQL; kara: the Terraform plan of each touched root, Trivy, gitleaks), the main agent switches to devskorur and submits an `APPROVE` review. A new push after approval needs a new review round from step 2.
5. The main agent switches back to Merthan and merges with the repository's merge method (the merge queue where it is on). It asks whether to share the PR in Kazan's PR channel, then starts the next PR from step 1.

No AI tool is credited in commits, PR text or review comments. K1 and V1 follow the same loop in their repositories. The K1 reviewer also reads the plan in each `plan` job summary and checks that it only adds resources (no replace or destroy).

## Revisions

- 2026-12-19: LiveKit keys come from the Kagi app `/oba/livekit` (production, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`, created by the user) instead of a root `/livekit` app plus copies in `/oba/api`. V1 has two Secret-mode `KagiSecret` objects: `livekit-keys` in `livekit` and `oba-livekit` in `sensey`, which the api env reads by `secretKeyRef`. The upstream chart is dropped for own templates (A13), since it is not published past 1.9.0, cannot take `LIVEKIT_KEYS` and mounts `key_file` as `subPath`. Kagi step marked done; K1 merged as korurlabs/kara#250; local dev without keys answers 503.
- 2026-12-19 (later): LiveKit moves into the oba-korur chart in `sensey` beside oba-api, like Euro Office (`templates/livekit.yaml`, `livekit` values key), with one `KagiSecret` `oba-livekit` read by both pods. The separate chart, the `livekit` namespace, the Argo CD application and the `livekit-keys` Secret are dropped; RoomService URL is `livekit-service.sensey`; network policies follow the Euro Office pairs. A13 rewritten, V1 estimate 300.
- 2026-12-19 (PR 1 review, korurlabs/oba#407): `KAZ_VAL_113` is `VAL_CHAT_CHANNEL_NOT_TEXT` (`ensureTextChannel`); the token endpoint's not-a-voice-channel error is the new `KAZ_VAL_114 VAL_CHAT_CHANNEL_NOT_VOICE`; VAL codes answer 422, not 400; `type` on create is optional with default `TEXT`. `ChatChannel` is soft-deleted, so `deleteChannel` deletes the voice participant rows explicitly and the FK cascade covers only hard deletes.
- 2026-12-19 (as built): Delivery and section 7 follow the measured split: PR 2 `connect/livekit` (oba#409), PR 3 token endpoint, PR 4 participants, PR 5 webhook chain, PR 6 `VOICE_STATE` and `GET participants`, PR 7 cleanup and reconcile (which also disconnects lost readers and deletes rooms of deleted channels), then FE1 to FE3. Sections 4.4 and 4.5 carry the built names: participants have `firstName` and `lastName`, no avatar url; `signJoinToken`, `signRoomServiceToken`, `isWebhookTrusted`, `receiveWebhook`, `reconcileChannel`.
