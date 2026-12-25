package com.korur.oba.apps.chat.constant;

/**
 * Log message constants for chat domain exceptions.
 */
public final class ChatExceptionLogConstant {

    private ChatExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for when a message is absent, deleted or of another organization.
     */
    public static final String CHAT_MESSAGE_NOT_FOUND = "Chat message not found: messageId={}, organizationId={}";

    /**
     * Log message for when a thread is absent or of another organization.
     */
    public static final String CHAT_THREAD_NOT_FOUND = "Chat thread not found: threadId={}, organizationId={}";

    /**
     * Log message for when a message has neither text nor files.
     */
    public static final String CHAT_MESSAGE_EMPTY = "Chat message has no text and no attachment: userId={}";

    /**
     * Log message for when a message breaks a size or count limit.
     */
    public static final String CHAT_MESSAGE_LIMIT_EXCEEDED = "Chat message exceeds a limit: field={}, limit={}, actual={}";

    /**
     * Log message for when a page of messages, pins or threads asks for a size outside the allowed range.
     */
    public static final String CHAT_PAGE_SIZE_OUT_OF_RANGE = "Chat page size out of range: limit={}, min={}, max={}";

    /**
     * Log message for when a message mentions a user who is not an active member.
     */
    public static final String CHAT_MENTION_NOT_MEMBER = "Chat message mentions a non-member: userId={}, organizationId={}";

    /**
     * Log message for when a referenced ticket is missing or not on the author's boards.
     */
    public static final String CHAT_TICKET_REFS_NOT_ACCESSIBLE = "Chat ticket references not found or not accessible: {}";

    /**
     * Log message for when a reply targets a message of another channel or thread.
     */
    public static final String CHAT_REPLY_OUTSIDE_CONVERSATION = "Chat reply target is outside the conversation: replyToMessageId={}, threadId={}";

    /**
     * Log message for when a user edits another user's message.
     */
    public static final String CHAT_MESSAGE_NOT_AUTHOR = "User is not the author of chat message: messageId={}, userId={}";

    /**
     * Log message for when a user who is neither author nor owner or admin deletes a message.
     */
    public static final String CHAT_DELETE_NOT_ALLOWED = "User may not delete chat message: messageId={}, userId={}, role={}";

    /**
     * Log message for when a daily update message is edited or deleted through the chat endpoints.
     */
    public static final String CHAT_DAILY_UPDATE_MESSAGE_READ_ONLY = "Chat message is a daily update and read-only here: messageId={}";

    /**
     * Log message for when an emoji is not exactly one grapheme or is too long.
     */
    public static final String CHAT_REACTION_INVALID_EMOJI = "Chat reaction emoji is invalid: messageId={}, length={}";

    /**
     * Log message for when a message already holds the most distinct emoji.
     */
    public static final String CHAT_REACTION_LIMIT_REACHED = "Chat message has reached the reaction limit: messageId={}, limit={}";

    /**
     * Log message for when a concurrent insert of the same reaction hit the unique constraint.
     */
    public static final String CHAT_REACTION_ALREADY_EXISTS = "Chat reaction already exists, read as reacted: messageId={}, userId={}, emoji={}";

    /**
     * Log message for when a user who is neither author nor owner or admin pins a message.
     */
    public static final String CHAT_PIN_NOT_ALLOWED = "User may not pin or unpin chat message: messageId={}, userId={}";

    /**
     * Log message for when the channel already holds the most pins.
     */
    public static final String CHAT_PIN_LIMIT_REACHED = "Chat channel has reached the pin limit: channelId={}, limit={}";

    /**
     * Log message for when the cursor of a pin page is no longer pinned, so it has no place in the pin list.
     */
    public static final String CHAT_PIN_CURSOR_NOT_PINNED = "Chat pin page cursor is not pinned: messageId={}, organizationId={}";

    /**
     * Log message for when a page request names more than one cursor.
     */
    public static final String CHAT_CURSOR_CONFLICT = "Chat page request names more than one cursor: before={}, after={}, around={}";

    /**
     * Log message for when a thread is started on a thread message or a deleted message.
     */
    public static final String CHAT_THREAD_ROOT_INVALID = "Chat thread root is not a live channel message: rootMessageId={}";

    /**
     * Log message for when an auto-archive window is not one of the allowed options.
     */
    public static final String CHAT_THREAD_AUTO_ARCHIVE_INVALID = "Chat thread auto-archive window is invalid: threadId={}, minutes={}";

    /**
     * Log message for when a second thread is started on the same message.
     */
    public static final String CHAT_THREAD_EXISTS = "Chat message already has a thread: rootMessageId={}, threadId={}";

    /**
     * Log message for when a user who is neither creator nor owner or admin changes a thread.
     */
    public static final String CHAT_THREAD_MANAGE_NOT_ALLOWED = "User may not change chat thread: threadId={}, userId={}";

    /**
     * Log message for when a reply or an edit is refused because its thread is closed.
     */
    public static final String CHAT_THREAD_CLOSED = "Chat thread is closed: threadId={}";

    /**
     * Log message for when a closed thread is to be archived without being reopened first.
     */
    public static final String CHAT_THREAD_CLOSED_NOT_ARCHIVABLE = "Closed chat thread cannot be archived: threadId={}";

    /**
     * Log message for when a user sends faster than the send rate allows.
     */
    public static final String CHAT_SEND_RATE_EXCEEDED = "Chat send rate exceeded: userId={}";

    /**
     * Log message for when a signal could not be published after commit.
     */
    public static final String CHAT_SIGNAL_PUBLISH_FAILED = "Chat signal publish failed: type={}, organizationId={}, id={}";

    /**
     * Log message for when the reader-neutral copy of a new or edited message, or its version, could not be read for its signal.
     */
    public static final String CHAT_SIGNAL_PAYLOAD_FAILED = "Chat signal payload build failed: type={}, organizationId={}, messageId={}";

    /**
     * Log message for when a signal to one user's queue could not be published after commit.
     */
    public static final String CHAT_USER_SIGNAL_PUBLISH_FAILED = "Chat user signal publish failed: type={}, userId={}, organizationId={}, id={}";

    /**
     * Log message for when the unread counts of a fan-out could not be read after commit.
     */
    public static final String CHAT_UNREAD_FANOUT_FAILED = "Chat unread fan-out failed: organizationId={}, threadId={}, id={}";

    /**
     * Log message for when the badge counts of a chat push could not be read; the push goes without badges.
     */
    public static final String CHAT_PUSH_BADGES_FAILED = "Chat push badge counts failed, sending without badges: organizationId={}, messageId={}";

    /**
     * Log message for when the push of a new chat message could not be dispatched after commit.
     */
    public static final String CHAT_PUSH_DISPATCH_FAILED = "Chat push dispatch failed: organizationId={}, channelId={}, threadId={}, messageId={}";

    /**
     * Purpose:
     * Log message for when the inbox notifications of a new chat message could not be created after commit.
     *
     * Bigger picture:
     * One line covers the mentioned people and the reviewers. The organization is in the logging context.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public static final String CHAT_INBOX_NOTIFY_FAILED = "Chat inbox notification failed: channelId={}, threadId={}, messageId={}";

    /**
     * Log message for when the read push that withdraws a conversation's notifications could not be dispatched.
     */
    public static final String CHAT_READ_PUSH_DISPATCH_FAILED = "Chat read push dispatch failed: organizationId={}, userId={}, channelId={}, threadId={}";

    /**
     * Log message for when a channel is absent, deleted, of another organization or private without the user on its member list.
     */
    public static final String CHAT_CHANNEL_NOT_FOUND = "Chat channel not found or not readable: channelId={}, organizationId={}, userId={}";

    /**
     * Logged when a channel or thread operation names a direct message or
     * group chat, or a channel asks to become one.
     */
    public static final String CHAT_DIRECT_NOT_ALLOWED = "Chat operation refused on a direct conversation: channelId={}";

    /**
     * Logged when an edit, deletion, reaction, pin, reply or thread targets a
     * system message of a group chat.
     */
    public static final String CHAT_SYSTEM_MESSAGE_READ_ONLY = "Chat system message is read-only: messageId={}";

    /**
     * Logged when a direct message or group request names people it may not
     * hold: the caller alone, too few or too many, or someone who is no
     * active person of the organization with Chat.
     */
    public static final String CHAT_DIRECT_INVALID = "Chat direct conversation request refused: organizationId={}, userIds={}, reason={}";

    /**
     * Logged when a member who does not own a group tries to change it.
     */
    public static final String CHAT_GROUP_NOT_OWNER = "Chat group change refused, not the owner: channelId={}, userId={}";

    /**
     * Log message for when a voice channel asks for a purpose other than GENERAL.
     */
    public static final String CHAT_VOICE_CHANNEL_PURPOSE = "Chat voice channel cannot take purpose {}: channelId={}";

    /**
     * Log message for when a channel names a space it cannot go into: a space
     * that is deleted, unknown or of another organization, or any space for a
     * purpose channel.
     */
    public static final String CHAT_CHANNEL_SPACE_MISMATCH = "Chat channel with purpose {} cannot go into space {}: organizationId={}";

    /**
     * Log message for when an update would move a channel between GENERAL,
     * which lives in a space, and another purpose, which has none.
     */
    public static final String CHAT_CHANNEL_PURPOSE_SPACE_MISMATCH = "Chat channel cannot change purpose from {} to {}: channelId={}";

    /**
     * Log message for when a message, thread, reaction, pin or typing signal targets a channel that is not a text channel.
     */
    public static final String CHAT_CHANNEL_NOT_TEXT = "Chat text operation refused on a {} channel: channelId={}";

    /**
     * Log message for when a voice token is asked for a channel that is not a voice channel.
     */
    public static final String CHAT_CHANNEL_NOT_VOICE = "Chat voice token refused on a {} channel: channelId={}";

    /**
     * Log message for when a voice token is asked while the LiveKit integration is not configured.
     */
    public static final String CHAT_VOICE_NOT_CONFIGURED = "Chat voice token refused: LiveKit is not configured, channelId={}";

    /**
     * Log message for when a channel asks for a purpose that another live channel holds.
     */
    public static final String CHAT_CHANNEL_PURPOSE_TAKEN = "Chat channel purpose {} is held by another channel: channelId={}, holderId={}, organizationId={}";

    /**
     * Log message for when the unique purpose index refuses a channel write that lost a race for a purpose.
     */
    public static final String CHAT_CHANNEL_PURPOSE_RACE_LOST = "Chat channel purpose {} taken by a concurrent write: channelId={}, organizationId={}, cause={}";

    /**
     * Log message for when the unique slug index refuses a channel write that lost a race for a slug.
     */
    public static final String CHAT_CHANNEL_SLUG_RACE_LOST = "Chat channel slug {} taken by a concurrent write: channelId={}, organizationId={}, cause={}";

    /**
     * Log message for when a thread named with a channel belongs to another channel.
     */
    public static final String CHAT_THREAD_OUTSIDE_CHANNEL = "Chat thread is not in the channel: threadId={}, channelId={}";

    /**
     * Log message for when a daily update entry is posted outside the daily updates channel.
     */
    public static final String CHAT_DAILY_UPDATE_CHANNEL_INVALID = "Chat daily update posted outside the daily updates channel: dailyUpdateId={}, channelId={}, organizationId={}";

    /**
     * Log message for when a user posts the entry of another user's daily update.
     */
    public static final String CHAT_DAILY_UPDATE_NOT_AUTHOR = "User is not the author of the daily update: dailyUpdateId={}, userId={}";

    /**
     * Log message for when a daily update already has its chat entry.
     */
    public static final String CHAT_DAILY_UPDATE_ALREADY_POSTED = "Chat daily update already has an entry: dailyUpdateId={}";

    /**
     * Log message for when a daily update entry names an update that is absent, deleted or of another organization.
     */
    public static final String CHAT_DAILY_UPDATE_NOT_FOUND = "Chat daily update not found in the organization: dailyUpdateId={}, organizationId={}";

    /**
     * Log message for when a daily update entry is sent into a thread, where it cannot stand.
     */
    public static final String CHAT_DAILY_UPDATE_IN_THREAD = "Chat daily update entry sent into a thread: dailyUpdateId={}, threadId={}";

    /**
     * Log message for when a channel signal could not be sent after commit.
     */
    public static final String CHAT_CHANNEL_SIGNAL_PUBLISH_FAILED = "Chat channel signal publish failed: type={}, channelId={}";

    /**
     * Log message for when the subscriptions of users who may have lost a channel could not be checked again.
     */
    public static final String CHAT_CHANNEL_REVALIDATION_FAILED = "Chat channel subscription revalidation failed: organizationId={}, channelId={}, users={}";

    /**
     * Log message for when a pull request share entry names a share that is absent, deleted or of another organization.
     */
    public static final String CHAT_PULL_REQUEST_SHARE_NOT_FOUND = "Chat pull request share not found in the organization: pullRequestShareId={}, organizationId={}";

    /**
     * Log message for when a user posts the entry of another user's pull request share.
     */
    public static final String CHAT_PULL_REQUEST_SHARE_NOT_AUTHOR = "User is not the author of the pull request share: pullRequestShareId={}, userId={}";

    /**
     * Log message for when a pull request share entry is posted outside the pull requests channel.
     */
    public static final String CHAT_PULL_REQUEST_SHARE_CHANNEL_INVALID = "Chat pull request share posted outside the pull requests channel: pullRequestShareId={}, channelId={}, organizationId={}";

    /**
     * Log message for when a pull request share already has its chat entry.
     */
    public static final String CHAT_PULL_REQUEST_SHARE_ALREADY_POSTED = "Chat pull request share already has an entry: pullRequestShareId={}";

    /**
     * Log message for when a pull request share entry is sent into a thread, with files or with a daily update.
     */
    public static final String CHAT_PULL_REQUEST_SHARE_NOT_ALONE = "Chat pull request share entry sent with a {}: pullRequestShareId={}";

    /**
     * Log message for when a chat edit or delete targets a pull request share entry.
     */
    public static final String CHAT_PULL_REQUEST_SHARE_MESSAGE_READ_ONLY = "Chat message is a pull request share entry and read-only here: messageId={}, pullRequestShareId={}";

    /**
     * Log message for when a voice channel's state signal could not be sent after commit.
     */
    public static final String CHAT_VOICE_SIGNAL_PUBLISH_FAILED = "Chat voice state signal publish failed: channelId={}";

    /**
     * Log message for when LiveKit could not disconnect the users who lost access to a voice channel, or close
     * the room of a deleted one.
     */
    public static final String CHAT_VOICE_DISCONNECT_FAILED = "Chat voice disconnect failed: channelId={}, userIds={}, roomClosed={}";

    /**
     * Log message for when Chat could not apply a committed change of an organization group's members.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    public static final String CHAT_SPACE_GROUP_MEMBERS_CHANGE_FAILED =
            "Applying the member change of organization group {} to chat spaces failed: added={}, removed={}";

    /**
     * Log message for when one voice channel could not be reconciled against LiveKit.
     */
    public static final String CHAT_VOICE_RECONCILE_FAILED = "Chat voice reconciliation failed: channelId={}";

    /**
     * Logged when the reconciliation round cannot list LiveKit's open rooms; that round checks only the occupied
     * channels.
     */
    public static final String CHAT_VOICE_ROOMS_LIST_FAILED = "Chat voice reconciliation could not list the LiveKit rooms";

    // ── Spaces ───────────────────────────────────────────────────────────────
    public static final String CHAT_SPACE_NOT_FOUND = "Chat space not found: spaceId={}, organizationId={}";
    public static final String CHAT_SPACE_NOT_READ = "Chat space not read by user: spaceId={}, userId={}";
    public static final String CHAT_SPACE_LIMIT_REACHED = "Chat space limit reached: spaces={}";
    public static final String CHAT_SPACE_NOT_EMPTY = "Chat space still holds channels: spaceId={}";
    public static final String CHAT_SPACE_VERSION_OUTDATED = "Chat space update based on an outdated version: spaceId={}, version={}, storedVersion={}";
    public static final String CHAT_SPACE_GROUP_VERSION_OUTDATED = "Chat space group update based on an outdated version: groupId={}, version={}, storedVersion={}";
    public static final String CHAT_CHANNEL_VERSION_OUTDATED = "Chat channel update based on an outdated version: channelId={}, version={}, storedVersion={}";
    public static final String CHAT_ARRANGED_ITEM_VERSION_OUTDATED = "Chat arrangement based on an outdated version: itemId={}, version={}, storedVersion={}";
    public static final String CHAT_SPACE_MEMBER_NOT_ACTIVE = "Chat space member is no active member of the organization: userId={}";
    public static final String CHAT_SPACE_MEMBER_REMOVE_REFUSED = "Chat space member removal refused: spaceId={}, userId={}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED = "Chat space organization group limit reached: spaceId={}, groups={}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUP_NOT_FOUND = "Chat space organization group is no live group of the organization: groupId={}";
    public static final String CHAT_SPACE_ORGANIZATION_GROUP_NOT_ASSIGNED = "Chat space organization group not assigned: spaceId={}, groupId={}";
    public static final String CHAT_SPACE_REVALIDATION_FAILED = "Chat space subscription revalidation failed: spaceId={}, users={}";
    public static final String CHAT_SPACE_SIGNAL_PUBLISH_FAILED = "Chat space signal publish failed: type={}, spaceId={}";
    public static final String CHAT_CHANNEL_SPACE_GROUP_MISMATCH = "Chat space group {} is not in space {}";
    public static final String CHAT_CHANNEL_SPACE_MISSING = "Chat channel update with purpose {} names no space";
    public static final String CHAT_SPACE_GROUP_NOT_FOUND = "Chat space group not found: spaceGroupId={}";
    public static final String CHAT_SPACE_LAYOUT_STALE = "Chat space layout stale: live={}, requested={}";
    public static final String CHAT_SPACE_GROUP_LIMIT_REACHED = "Chat space group limit reached: spaceId={}, groups={}";
}
