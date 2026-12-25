package com.korur.oba.apps.chat.constant.service;

/**
 * Purpose:
 * Log message constants for chat service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * Bigger picture:
 * The chat services log through LoggingService with these messages. A constant ending in ING
 * marks the start of a step and its twin ending in ED the outcome, so the log of one request
 * reads as its steps.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
public final class ChatServiceLogConstant {

    private ChatServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CHAT_MESSAGE_CREATED = "Chat message created: {}. Organization: {}, thread: {}, mentions: {}, ticket refs: {}, files: {}";
    public static final String CHAT_MESSAGE_SEND_REPEATED = "Chat message send repeated: {} answered for client nonce {}, deleted: {}";
    public static final String CHAT_MESSAGE_SEND_RACE_LOST = "Chat message send lost the race for client nonce {} of author {}; answering with the stored message";
    public static final String CHAT_MESSAGE_EDITED = "Chat message edited: {}. Mentions: {}, ticket refs: {}";
    public static final String CHAT_MESSAGE_DELETED = "Chat message deleted: {}";
    public static final String CHAT_MESSAGE_PINNED = "Chat message pinned: {} by {}";
    public static final String CHAT_MESSAGE_UNPINNED = "Chat message unpinned: {} by {}";
    public static final String CHAT_MESSAGE_PIN_UNCHANGED = "Chat message pin unchanged, already in the requested state: {}, pinned: {}, by {}";
    public static final String CHAT_DAILY_UPDATE_MESSAGE_POSTED = "Chat daily update message posted: {} for daily update {} in organization {}";
    public static final String CHAT_DAILY_UPDATE_MESSAGE_TOUCHED = "Chat daily update message touched: {} for daily update {}";
    public static final String CHAT_DAILY_UPDATE_MESSAGE_REMOVED = "Chat daily update message removed: {} for daily update {}";
    public static final String CHAT_DAILY_UPDATE_MESSAGE_ABSENT = "Chat daily update message absent for daily update {}; nothing to change";
    public static final String CHAT_PULL_REQUEST_SHARE_MESSAGE_POSTED = "Chat pull request share message posted: {} for share {} in organization {}";
    public static final String CHAT_PULL_REQUEST_SHARE_MESSAGE_TOUCHED = "Chat pull request share message touched: {} for share {}, edited: {}";
    public static final String CHAT_PULL_REQUEST_SHARE_MESSAGE_REMOVED = "Chat pull request share message removed: {} for share {}";
    public static final String CHAT_PULL_REQUEST_SHARE_MESSAGE_ABSENT = "Chat pull request share message absent for share {}; nothing to change";
    public static final String CHAT_REACTION_ADDED = "Chat reaction added: message {}, user {}, emoji {}";
    public static final String CHAT_REACTION_REMOVED = "Chat reaction removed: message {}, user {}, emoji {}";
    public static final String CHAT_THREAD_CREATED = "Chat thread created: {} on message {}";
    public static final String CHAT_THREAD_REPLYING = "Chat thread reply requested under message {} by {}";
    public static final String CHAT_THREAD_REPLIED = "Chat thread reply posted: {} in thread {}";
    public static final String CHAT_THREAD_UPDATED = "Chat thread updated: {}. Auto-archive minutes: {}";
    public static final String CHAT_THREAD_STATUS_CHANGED = "Chat thread status changed: {} from {} to {} by {}";
    public static final String CHAT_THREAD_STATUS_UNCHANGED = "Chat thread status already {}: {}";
    public static final String CHAT_THREAD_REVIVED = "Chat thread {} made active by a reply from {}";
    public static final String CHAT_THREAD_JOINED = "Chat thread joined: {} by {}";
    public static final String CHAT_THREAD_LEFT = "Chat thread left: {} by {}";
    public static final String CHAT_THREAD_MEMBERS_ADDED = "Chat thread {} gained members: {}";
    public static final String CHAT_PUSH_REQUESTED = "Chat message {} requests pushes for {} users";
    public static final String CHAT_NOTIFICATIONS_CHANGED ="Chat message {} changed notifications: users {}, everyone toggled: {}";
    public static final String CHAT_READ_STATE_ADVANCED = "Chat read state advanced: user {}, organization {}, thread {}, message {}";
    public static final String CHAT_READ_STATE_SKIPPED_NOT_MEMBER = "Chat read state not stored, user is no member of the thread: user {}, organization {}, thread {}";
    public static final String CHAT_TYPING_PUBLISHED = "Chat typing signal published: user {}, organization {}, channel {}, thread {}";

    public static final String CHAT_CHANNEL_CREATING = "Chat channel creating: type {}, purpose {}";
    public static final String CHAT_CHANNEL_CREATED = "Chat channel created: {}. Type: {}, visibility: {}, purpose: {}";
    public static final String CHAT_CHANNEL_UPDATING = "Chat channel updating: {}, purpose {}";
    public static final String CHAT_CHANNEL_UPDATED = "Chat channel updated: {}. Visibility: {}, purpose: {}";
    public static final String CHAT_CHANNEL_DELETED = "Chat channel deleted: {} by {}";
    public static final String CHAT_CHANNELS_LISTING = "Chat channels listing for user {} in organization {}";
    public static final String CHAT_CHANNELS_LISTED = "Chat channels listed for user {} in organization {}: {}";
    public static final String CHAT_CHANNEL_READERS_LISTING = "Chat channel readers requested: channel {}";
    public static final String CHAT_CHANNEL_READERS_LISTED = "Chat channel readers listed: channel {}, readers: {}";
    public static final String CHAT_CHANNEL_RESPONSES_BUILDING = "Chat channel responses building: channels={}";
    public static final String CHAT_CHANNEL_RESPONSES_BUILT = "Chat channel responses built: responses={}";
    public static final String CHAT_CHANNEL_RESPONSE_BUILDING = "Chat channel response building: channelId={}, spaceId={}";
    public static final String CHAT_CHANNEL_RESPONSE_BUILT = "Chat channel response built: channelId={}, member={}, memberCount={}";
    public static final String CHAT_SPACE_CHANNELS_SELECTING = "Chat space channels selecting: channels={}, ownerOrAdmin={}";
    public static final String CHAT_SPACE_CHANNELS_SELECTED = "Chat space channels selected: channels={}, readable={}";
    public static final String CHAT_READABLE_CHANNEL_FINDING = "Chat readable channel finding: channelId={}, userId={}";
    public static final String CHAT_READABLE_CHANNEL_FOUND = "Chat readable channel found: channelId={}, userId={}, readable={}";
    public static final String CHAT_CHANNEL_PLACE_READERS_FINDING = "Chat channel place readers finding: channelId={}";
    public static final String CHAT_CHANNEL_PLACE_READERS_FOUND = "Chat channel place readers found: channelId={}, readers={}";
    public static final String CHAT_READABLE_CHANNELS_FINDING = "Chat readable channels finding: userId={}";
    public static final String CHAT_READABLE_CHANNELS_FOUND = "Chat readable channels found: userId={}, channels={}, kazan={}, chat={}";
    public static final String CHAT_READER_APP_FINDING = "Chat reader app finding: channelId={}";
    public static final String CHAT_READER_APP_FOUND = "Chat reader app found: channelId={}, app={}";
    public static final String CHAT_READER_APP_SELECTING = "Chat reader app selecting: purpose={}";
    public static final String CHAT_READER_APP_SELECTED = "Chat reader app selected: purpose={}, app={}";
    public static final String CHAT_MEMBER_READER_APP_SELECTING = "Chat member list reader app selecting: channelId={}";
    public static final String CHAT_MEMBER_READER_APP_SELECTED = "Chat member list reader app selected: channelId={}, app={}";
    public static final String CHAT_MEMBERS_LISTING = "Chat members listing: userId={}, channelId={}, spaceId={}";
    public static final String CHAT_MEMBERS_LISTED = "Chat members listed: userId={}, channelId={}, spaceId={}, members={}";
    public static final String CHAT_MEMBERS_SELECTING = "Chat members selecting: narrowed={}, includeAgents={}";
    public static final String CHAT_MEMBERS_SELECTED = "Chat members selected: members={}";
    public static final String CHAT_MEMBER_RESPONSES_BUILDING = "Chat member responses building: members={}";
    public static final String CHAT_MEMBER_RESPONSES_BUILT = "Chat member responses built: responses={}";
    public static final String CHAT_CHANNEL_MEMBERS_SELECTING = "Chat channel member list selecting: channelId={}, authorsOnly={}";
    public static final String CHAT_CHANNEL_MEMBERS_SELECTED = "Chat channel member list selected: channelId={}, narrowed={}";
    public static final String CHAT_MEMBERS_SPACE_READERS_FINDING = "Chat member list space readers finding: spaceId={}, userId={}";
    public static final String CHAT_MEMBERS_SPACE_READERS_FOUND = "Chat member list space readers found: spaceId={}, userId={}, narrowed={}";
    public static final String CHAT_CHANNEL_PURPOSE_FINDING = "Chat channel purpose finding: channelId={}";
    public static final String CHAT_CHANNEL_PURPOSE_FOUND = "Chat channel purpose found: channelId={}, purpose={}";
    public static final String CHAT_READER_APP_CHANNEL_MISSING = "Chat channel {} not found: its readers count as Chat readers";
    public static final String CHAT_UNREAD_COUNTING = "Chat unread counting";
    public static final String CHAT_UNREAD_COUNTED = "Chat unread counted: rowsRead={}, rowsKept={}, total={}";
    public static final String CHAT_UNREAD_BY_USERS_COUNTING = "Chat unread by users counting: users={}";
    public static final String CHAT_UNREAD_BY_USERS_COUNTED = "Chat unread by users counted: users={}, rowsRead={}, rowsKept={}";
    public static final String CHAT_UNREAD_ROWS_SELECTING = "Chat unread rows of open apps selecting: rows={}";
    public static final String CHAT_UNREAD_ROWS_SELECTED = "Chat unread rows of open apps selected: rowsRead={}, rowsKept={}";
    public static final String CHAT_INITIAL_CHANNELS_CREATED = "Chat initial channels created for organization {}: {}";
    public static final String CHAT_DAILY_UPDATE_CHANNEL_ABSENT = "Chat daily update card skipped: organization {} has no daily updates channel, daily update {}";

    // ── Spaces ───────────────────────────────────────────────────────────────
    public static final String CHAT_SPACE_READER_CHECKING = "Chat space reader check: space {}, user {}";
    public static final String CHAT_SPACE_READER_CHECKED = "Chat space reader checked: space {}, user {}, reader: {}";
    public static final String CHAT_SPACE_READERS_LISTING = "Chat space readers requested: space {}";
    public static final String CHAT_SPACE_READERS_LISTED = "Chat space readers listed: space {}, readers: {}";
    public static final String CHAT_SPACES_OF_USER_LISTING = "Chat spaces of user requested: organization {}, user {}";
    public static final String CHAT_SPACES_OF_USER_LISTED = "Chat spaces of user listed: organization {}, user {}, spaces: {}";
    public static final String CHAT_SPACES_OF_GROUP_LISTING = "Chat spaces of organization group requested: organization {}, group {}";
    public static final String CHAT_SPACES_OF_GROUP_LISTED = "Chat spaces of organization group listed: organization {}, group {}, spaces: {}";
    public static final String CHAT_DEFAULT_SPACE_FINDING = "Chat default space requested: organization {}";
    public static final String CHAT_DEFAULT_SPACE_FOUND = "Chat default space found: organization {}, space {}";
    public static final String CHAT_DEFAULT_SPACE_SELECTING = "Chat default space selecting: organization {}, live space found: {}";
    public static final String CHAT_DEFAULT_SPACE_CREATED = "Chat default space created: organization {}, space {}, everyone group assigned: {}";
    public static final String CHAT_SPACES_LISTING = "Chat spaces requested";
    public static final String CHAT_SPACES_LISTED = "Chat spaces listed: {}";
    public static final String CHAT_SPACES_MAPPING = "Mapping chat spaces: {}";
    public static final String CHAT_SPACES_MAPPED = "Mapped chat spaces: {}";
    public static final String CHAT_SPACE_CREATING = "Chat space create requested: named members: {}";
    public static final String CHAT_SPACE_CREATED = "Chat space created: space {}, position {}";
    public static final String CHAT_SPACE_UPDATING = "Chat space rename requested: space {}";
    public static final String CHAT_SPACE_UPDATED = "Chat space renamed: space {}";
    public static final String CHAT_SPACE_DELETING = "Chat space delete requested: space {}";
    public static final String CHAT_SPACE_DELETED = "Chat space deleted: space {}, readers told: {}";
    public static final String CHAT_SPACE_MEMBERS_ADDING = "Chat space members add requested: space {}, users: {}";
    public static final String CHAT_SPACE_MEMBERS_ADDED = "Chat space members added: space {}, newly named: {}";
    public static final String CHAT_SPACE_MEMBER_REMOVING = "Chat space member removal requested: space {}, user {}";
    public static final String CHAT_SPACE_MEMBER_REMOVED = "Chat space member removed: space {}, user {}, rows: {}";
    public static final String CHAT_SPACE_POSITION_SELECTING = "Chat space position selecting: live spaces {}";
    public static final String CHAT_SPACE_POSITION_SELECTED = "Chat space position selected: {}";
    public static final String CHAT_SPACE_PEOPLE_BUILDING = "Chat space people to name building: requested {}";
    public static final String CHAT_SPACE_PEOPLE_BUILT = "Chat space people to name built: {}";
    public static final String CHAT_SPACE_MEMBERS_BUILDING = "Chat space member rows building: space {}, people {}";
    public static final String CHAT_SPACE_MEMBERS_BUILT = "Chat space member rows built: space {}, rows {}";
    public static final String CHAT_LISTED_SPACES_SELECTING = "Chat listed spaces selecting: spaces {}";
    public static final String CHAT_LISTED_SPACES_SELECTED = "Chat listed spaces selected: {}";
    public static final String CHAT_SPACES_READ_BY_READER_FINDING = "Chat spaces read by user finding: user {}, listed spaces {}";
    public static final String CHAT_SPACES_READ_BY_READER_FOUND = "Chat spaces read by user found: user {}, read spaces {}";
    public static final String CHAT_SPACE_READERS_COUNTING = "Chat space readers counting: spaces {}";
    public static final String CHAT_SPACE_READERS_COUNTED = "Chat space readers counted: spaces {}";
    public static final String CHAT_SPACE_GROUPS_FINDING = "Chat space groups finding: spaces {}";
    public static final String CHAT_SPACE_GROUPS_FOUND = "Chat space groups found: spaces {}, groups {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUPS_FINDING = "Chat space organization groups finding: spaces {}, ownerOrAdmin {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUPS_FOUND = "Chat space organization groups found: spaces {}, assignments {}";
    public static final String CHAT_SPACE_NAMED_MEMBERS_FINDING = "Chat space named members finding: spaces {}, owner or admin {}";
    public static final String CHAT_SPACE_NAMED_MEMBERS_FOUND = "Chat space named members found: spaces {}, rows {}";
    public static final String CHAT_SPACE_NAMED_USERS_FINDING = "Chat space named users finding: spaces with names {}";
    public static final String CHAT_SPACE_NAMED_USERS_FOUND = "Chat space named users found: users {}";
    public static final String CHAT_SPACE_ACTIVE_MEMBERS_FINDING = "Chat space active members finding: named users {}";
    public static final String CHAT_SPACE_ACTIVE_MEMBERS_FOUND = "Chat space active members found: members {}";
    public static final String CHAT_SPACE_OTHER_ACCOUNTS_FINDING = "Chat space other accounts finding: named users {}, active members {}";
    public static final String CHAT_SPACE_OTHER_ACCOUNTS_FOUND = "Chat space other accounts found: others {}, accounts {}";
    public static final String CHAT_SPACE_NAMED_USERS_BUILDING = "Chat space named users building: users {}";
    public static final String CHAT_SPACE_NAMED_USERS_BUILT = "Chat space named users built: users {}";
    public static final String CHAT_SPACE_USERS_BUILDING = "Chat space users of each space building: spaces {}";
    public static final String CHAT_SPACE_USERS_BUILT = "Chat space users of each space built: spaces {}";
    public static final String CHAT_SPACE_RESPONSES_BUILDING = "Chat space responses building: spaces {}";
    public static final String CHAT_SPACE_RESPONSES_BUILT = "Chat space responses built: {}";
    public static final String CHAT_VISIBLE_SPACES_SELECTING = "Chat visible spaces selecting: spaces {}, ownerOrAdmin {}";
    public static final String CHAT_VISIBLE_SPACES_SELECTED = "Chat visible spaces selected: spaces {}, visible {}";
    public static final String CHAT_SPACE_FINDING = "Chat space requested: organization {}, space {}";
    public static final String CHAT_SPACE_FOUND = "Chat space found: organization {}, space {}";
    public static final String CHAT_SPACE_ACCESS_VERIFYING = "Chat space access check: organization {}, user {}, space {}";
    public static final String CHAT_SPACE_ACCESS_VERIFIED = "Chat space access granted: organization {}, user {}, space {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUPS_ADDING = "Chat space organization groups assign requested: space {}, groups: {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUPS_ADDED = "Chat space organization groups assigned: space {}, assigned: {}, readers gained: {}";
    public static final String CHAT_SPACE_GROUP_MEMBERS_CHANGE_APPLYING = "Chat spaces of organization group updating for changed members: group {}, joined: {}, left: {}";
    public static final String CHAT_SPACE_GROUP_MEMBERS_CHANGE_APPLIED = "Chat spaces of organization group updated for changed members: group {}, spaces: {}, spaces told: {}";
    public static final String CHAT_SPACE_GROUP_SPACES_LOCKING = "Chat spaces of organization group locking: spaces {}";
    public static final String CHAT_SPACE_GROUP_SPACES_LOCKED = "Chat spaces of organization group locked: spaces {}";
    public static final String CHAT_SPACE_GROUP_MEMBERS_CHANGES_PUBLISHING = "Chat space group member changes publishing: group {}, spaces {}";
    public static final String CHAT_SPACE_GROUP_MEMBERS_CHANGES_PUBLISHED = "Chat space group member changes published: group {}, spaces told {}";
    public static final String CHAT_SPACE_REQUESTED_GROUPS_ASSIGNING = "Chat space requested groups assigning: space {}, groups {}";
    public static final String CHAT_SPACE_REQUESTED_GROUPS_ASSIGNED = "Chat space requested groups assigned: space {}, assigned {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUP_REMOVING = "Chat space organization group unassign requested: space {}, group {}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUP_REMOVED = "Chat space organization group unassigned: space {}, group {}, readers lost: {}";
    public static final String CHAT_SPACE_READER_CHANGES_SELECTING = "Chat space reader changes selecting: readers {}, other readers {}";
    public static final String CHAT_SPACE_READER_CHANGES_SELECTED = "Chat space reader changes selected: {}";
    public static final String CHAT_CHANNEL_SPACE_SELECTING = "Chat channel space requested: purpose {}, space {}";
    public static final String CHAT_CHANNEL_SPACE_SELECTED = "Chat channel space selected: purpose {}, space {}";
    public static final String CHAT_CHANNEL_SPACES_LOCKING = "Chat channel spaces lock requested: current {}, named {}";
    public static final String CHAT_CHANNEL_SPACES_LOCKED = "Chat channel spaces locked: live {}";
    public static final String CHAT_CHANNEL_UPDATE_KIND_SELECTING = "Chat channel update kind requested: version {}";
    public static final String CHAT_CHANNEL_UPDATE_KIND_SELECTED = "Chat channel update kind selected: full {}";
    public static final String CHAT_CHANNEL_TOPIC_SELECTING = "Chat channel topic requested: channel {}, full update {}";
    public static final String CHAT_CHANNEL_TOPIC_SELECTED = "Chat channel topic selected: channel {}, has topic {}";
    public static final String CHAT_SPACES_ORDERING = "Chat spaces order requested: spaces: {}";
    public static final String CHAT_SPACES_ORDERED = "Chat spaces ordered: spaces: {}";
    public static final String CHAT_SPACE_LAYOUT_UPDATING = "Chat space layout requested: space {}, ungrouped channels: {}, groups: {}";
    public static final String CHAT_SPACE_LAYOUT_UPDATED = "Chat space layout saved: space {}, channels placed: {}";
    public static final String CHAT_CHANNEL_GROUP_SELECTING = "Chat channel group requested: channel {}, space {}, group {}";
    public static final String CHAT_CHANNEL_GROUP_SELECTED = "Chat channel group selected: channel {}, space {}, group {}";
    public static final String CHAT_CHANNEL_PLACE_SELECTING = "Chat channel place requested: channel {}, space {}, group {}";
    public static final String CHAT_CHANNEL_PLACE_SELECTED = "Chat channel place selected: channel {}, space {}, group {}, position {}";
    public static final String CHAT_CHANNEL_PURPOSE_CHECKING = "Chat channel purpose check requested: channel {}, purpose {}";
    public static final String CHAT_CHANNEL_PURPOSE_CHECKED = "Chat channel purpose checked: channel {}, purpose {}";
    public static final String CHAT_CHANNEL_MOVED = "Chat channel moved: channel {}, from space {} to space {}, earlier readers told: {}";
    public static final String CHAT_CHANNEL_UPDATE_PUBLISHING = "Chat channel update publishing: channel {}, from space {} to space {}";
    public static final String CHAT_CHANNEL_UPDATE_PUBLISHED = "Chat channel update published: channel {}, earlier readers told: {}";
    public static final String CHAT_CHANNEL_SLUG_SELECTING = "Chat channel slug requested for a rename: channel {}";
    public static final String CHAT_CHANNEL_SLUG_SELECTED = "Chat channel slug selected: channel {}, slug kept {}";
    public static final String CHAT_ARRANGED_ITEMS_SELECTING = "Chat arranged items selecting: items {}";
    public static final String CHAT_ARRANGED_ITEMS_SELECTED = "Chat arranged items selected: {}";
    public static final String CHAT_ORDER_SPACES_SELECTING = "Chat order spaces selecting: spaces {}";
    public static final String CHAT_ORDER_SPACES_SELECTED = "Chat order spaces selected: {}";
    public static final String CHAT_ARRANGED_VERSIONS_CHECKING = "Chat arranged versions checking: items {}";
    public static final String CHAT_ARRANGED_VERSIONS_CHECKED = "Chat arranged versions checked: items {}";
    public static final String CHAT_LAYOUT_RESPONSE_BUILDING = "Chat layout response building: channels {}";
    public static final String CHAT_LAYOUT_RESPONSE_BUILT = "Chat layout response built: channels {}";
    public static final String CHAT_LAYOUT_GROUPS_SELECTING = "Chat layout groups selecting: groups {}";
    public static final String CHAT_LAYOUT_GROUPS_SELECTED = "Chat layout groups selected: {}";
    public static final String CHAT_LAYOUT_CHANNELS_SELECTING = "Chat layout channels selecting: ungrouped {}, groups {}";
    public static final String CHAT_LAYOUT_CHANNELS_SELECTED = "Chat layout channels selected: {}";
    public static final String CHAT_SPACES_IN_ORDER_BUILDING = "Chat spaces placing in order: spaces {}";
    public static final String CHAT_SPACES_IN_ORDER_BUILT = "Chat spaces placed in order: spaces {}";
    public static final String CHAT_LAYOUT_GROUPS_BUILDING = "Chat layout groups placing: groups {}";
    public static final String CHAT_LAYOUT_GROUPS_BUILT = "Chat layout groups placed: groups {}";
    public static final String CHAT_LAYOUT_CHANNELS_BUILDING = "Chat layout channels placing: channels {}, groups {}";
    public static final String CHAT_LAYOUT_CHANNELS_BUILT = "Chat layout channels placed: channels {}";
    public static final String CHAT_SPACES_ORDER_PUBLISHING = "Chat space order change publishing: spaces {}";
    public static final String CHAT_SPACES_ORDER_PUBLISHED = "Chat space order change published: spaces {}";
    public static final String CHAT_SPACE_GROUP_CREATING = "Chat space group create requested: space {}";
    public static final String CHAT_SPACE_GROUP_CREATED = "Chat space group created: group {}, space {}, position {}";
    public static final String CHAT_SPACE_GROUP_UPDATING = "Chat space group rename requested: group {}";
    public static final String CHAT_SPACE_GROUP_UPDATED = "Chat space group renamed: group {}";
    public static final String CHAT_SPACE_GROUP_DELETING = "Chat space group delete requested: group {}";
    public static final String CHAT_SPACE_GROUP_DELETED = "Chat space group deleted: group {}, space {}, channels moved out of it: {}";
    public static final String CHAT_SPACE_GROUP_FINDING = "Chat space group requested: group {}";
    public static final String CHAT_SPACE_GROUP_FOUND = "Chat space group found: group {}, space {}";
    public static final String CHAT_SPACE_GROUP_CHANNELS_BUILDING = "Chat space group channels placing: channels {}, after position {}";
    public static final String CHAT_SPACE_GROUP_CHANNELS_BUILT = "Chat space group channels placed: channels {}";

    // ── Direct messages ──────────────────────────────────────────────────────
    public static final String CHAT_DIRECT_OPENED = "Chat direct message opened: channelId={}, organizationId={}, created={}";
    public static final String CHAT_GROUP_CREATED = "Chat group created: channelId={}, organizationId={}, memberCount={}";
    public static final String CHAT_GROUP_RENAMED = "Chat group renamed: channelId={}, userId={}";
    public static final String CHAT_GROUP_MEMBERS_ADDED = "Chat group members added: channelId={}, added={}";
    public static final String CHAT_GROUP_MEMBER_REMOVED = "Chat group member removed: channelId={}, userId={}, removedBy={}";
    public static final String CHAT_GROUP_LEFT = "Chat group left: channelId={}, userId={}, newOwnerId={}";
    public static final String CHAT_GROUP_DELETED = "Chat group deleted: channelId={}, userId={}";
    public static final String CHAT_MESSAGE_FORWARDED = "Chat message forwarded: messageId={}, userId={}, targets={}, files={}";
    public static final String CHAT_FORWARD_TICKET_TEXTS_BUILDING = "Chat forward ticket texts building: messageId={}, mentionedTickets={}, storedReferences={}";
    public static final String CHAT_FORWARD_TICKET_TEXTS_BUILT = "Chat forward ticket texts built: messageId={}, ticketsAsked={}, ticketsReplaced={}";
    public static final String CHAT_FORWARD_CONTENT_WRITING = "Chat forward content writing: messageId={}, mentionedUsers={}, ticketsReplaced={}";
    public static final String CHAT_FORWARD_CONTENT_WRITTEN = "Chat forward content written: messageId={}, length={}, foreignTicketsRemoved={}";
    public static final String CHAT_DIRECT_CONVERSATIONS_LISTED = "Chat direct conversations listed: userId={}, organizationId={}, count={}";
    public static final String CHAT_VOICE_TOKEN_ISSUING = "Chat voice token requested: channelId={}";
    public static final String CHAT_VOICE_TOKEN_ISSUED = "Chat voice token issued: channelId={}, userId={}, expiresAt={}";
    public static final String CHAT_VOICE_EVENT_RECEIVING = "Chat voice event received: eventId={}, event={}";
    public static final String CHAT_VOICE_EVENT_IGNORED = "Chat voice event ignored: eventId={}, event={}";
    public static final String CHAT_VOICE_EVENT_APPLIED = "Chat voice event applied: eventId={}, event={}";
    public static final String CHAT_VOICE_JOIN_RECORDING = "Chat voice join reported: room={}, participantSid={}";
    public static final String CHAT_VOICE_JOIN_RECORDED = "Chat voice join recorded: channelId={}, userId={}, participantSid={}";
    public static final String CHAT_VOICE_JOIN_IGNORED = "Chat voice join ignored: room {} is no live voice channel";
    public static final String CHAT_VOICE_JOIN_REFUSED = "Chat voice participant removed: identity {} cannot read channel {}";
    public static final String CHAT_VOICE_LEAVE_RECORDING = "Chat voice leave reported: room={}, participantSid={}";
    public static final String CHAT_VOICE_LEAVE_RECORDED = "Chat voice leave recorded: room={}, participantSid={}, removed={}";
    public static final String CHAT_VOICE_ROOM_CLEARING = "Chat voice room finished: room={}";
    public static final String CHAT_VOICE_ROOM_CLEARED = "Chat voice room cleared: room={}, removed={}";
    public static final String CHAT_VOICE_CHANNEL_ENDING = "Chat voice channel ending: channelId={}";
    public static final String CHAT_VOICE_CHANNEL_ENDED = "Chat voice channel ended: channelId={}, removed={}";
    public static final String CHAT_VOICE_RECONCILING = "Chat voice channel reconciling: channelId={}";
    public static final String CHAT_VOICE_RECONCILED = "Chat voice channel reconciled: channelId={}, recorded={}, connected={}, removed={}, lostReaders={}";
    public static final String CHAT_VOICE_ROOMS_LISTING = "Chat voice open rooms listing";
    public static final String CHAT_VOICE_ROOMS_LISTED = "Chat voice open rooms listed: rooms={}, channels={}";
    public static final String CHAT_VOICE_ROOM_ORPHANED = "Chat voice room of a deleted or non-voice channel closing: channelId={}";
    public static final String CHAT_VOICE_ACCESS_LOST = "Chat voice participant {} disconnected from room {}: no longer a reader";
    public static final String CHAT_VOICE_PARTICIPANTS_LISTING = "Chat voice participants requested";
    public static final String CHAT_VOICE_PARTICIPANTS_LISTED = "Chat voice participants listed: channels={}, participants={}";
}
