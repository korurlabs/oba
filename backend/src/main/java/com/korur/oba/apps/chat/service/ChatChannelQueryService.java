package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Read operations for chat channels and the one access check every chat
 * operation on a channel, message or thread goes through.
 *
 * Bigger picture:
 * A channel the user cannot read is reported as not found, never as
 * forbidden, so a channel ID reveals nothing about group chats or other
 * organizations.
 *
 * Reading a channel also needs the app it belongs to: the daily updates and
 * pull requests channels are part of Kazan and need KAZAN, every other
 * channel and every direct conversation is part of Chat and needs CHAT. So a
 * member who may open only Kazan reads those two channels and nothing else,
 * and a member who may open only Chat never reads them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
public interface ChatChannelQueryService {

    /**
     * Lists the non-direct channels the reader may read, in the layout order,
     * among those of the apps the reader may open: every channel without a
     * space, and the channels of the spaces the reader reads; owners and
     * admins read every space, with member false where they are no reader.
     * memberCount is the organization's active member count without a space,
     * the space's reader count in one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the reader; any ACTIVE member of an ACTIVE organization
     * @param organizationId the request's organization
     * @return the channels without a space first, then by space, ungrouped before groups, then by position
     */
    List<ChatChannelResponse> listChannels(User user, UUID organizationId);

    /**
     * Ensures the user may act in a channel and returns it: the channel is
     * live, of the organization, of an app the user may open, and has the user
     * on its member list for a direct message or group chat; any other channel
     * has no space, or the user owns or administers the organization or reads its space.
     *
     * This checks the channel only, not the user's organization role. The
     * caller checks the role once beforehand: {@link com.korur.oba.dojo.security.annotation.RequiredUserAccess}
     * on a REST handler, or a call to
     * {@link com.korur.oba.shrine.organization.service.OrganizationAccessService#verifyOrganizationAccess}
     * on an entry point the HTTP interceptor does not reach.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the request's organization
     * @param userId         the user
     * @param channelId      the channel; null is reported as not found
     * @return the channel
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         NOT_CHAT_CHANNEL_FOUND (KAZ_NOT_015) when the channel is absent, deleted, of another
     *         organization, a direct message or group chat without the user on its list, a space channel
     *         whose space the user neither reads nor administers, or of an app the user may not open
     */
    ChatChannel verifyChannelAccess(UUID organizationId, UUID userId, UUID channelId);

    /**
     * Tells whether the user can read a channel, with one exists query and no
     * exception, for the realtime subscription check and its revalidation,
     * and for a user added to a thread without asking, such as the root's
     * author on a new thread.
     *
     * @param organizationId the organization of the subscription
     * @param userId         the user
     * @param channelId      the channel
     * @return true when the user is an ACTIVE member of the organization, may open the channel's app and
     *         can read the channel
     */
    boolean canRead(UUID organizationId, UUID userId, UUID channelId);

    /**
     * Finds the IDs of the live non-direct channels the user can read, with
     * the app rule applied, as the scope of a search across channels.
     *
     * @param organizationId the organization
     * @param userId         the user
     * @return the readable channel IDs, in no particular order
     */
    List<UUID> findReadableChannelIds(UUID organizationId, UUID userId);

    /**
     * Finds the users who read a channel and may open its app: every active
     * member without a space; the space's readers plus the active owners and
     * admins in a space; the active members on the list of a direct conversation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param channel the channel
     * @return the reader IDs
     */
    Set<UUID> findReaderIds(ChatChannel channel);

    /**
     * Tells which app a reader of the channel must be allowed to open:
     * {@link App#KAZAN} for a channel with a purpose other than GENERAL,
     * {@link App#CHAT} otherwise.
     *
     * @param channel the channel
     * @return the app its readers need
     */
    App findReaderApp(ChatChannel channel);

    /**
     * Tells which app a reader of the channel must be allowed to open, as
     * {@link #findReaderApp(ChatChannel)}, for a caller that holds only the
     * channel's ID, such as a listener after the commit.
     *
     * @param channelId the channel; a channel no longer found counts as a Chat channel
     * @return the app its readers need
     */
    App findReaderApp(UUID channelId);

    /**
     * Finds the live channel that receives the organization's daily updates.
     *
     * @param organizationId the organization
     * @return the channel ID, empty when no channel has the DAILY_UPDATES purpose
     */
    Optional<UUID> findDailyUpdateChannelId(UUID organizationId);

    /**
     * Finds the live channel that receives the organization's pull request shares.
     *
     * @param organizationId the organization
     * @return the channel ID, empty when no channel has the PULL_REQUESTS purpose
     */
    Optional<UUID> findPullRequestChannelId(UUID organizationId);

    /**
     * Finds the live chat entries of pull request shares, in one query, so a
     * share can link to its card. Performs no access check: the caller has
     * already checked that the reader may read the shares.
     *
     * @param shareIds IDs of the shares; null or empty returns an empty map
     * @return the live entries keyed by share ID; a share whose entry is deleted or missing is absent
     */
    Map<UUID, ChatMessage> findPullRequestShareMessages(Collection<UUID> shareIds);

    /**
     * Loads a live chat message by id, from any channel of any organization.
     *
     * Performs no access check and no organization filter: the caller reads the organization
     * and the channel from the message and checks the user's access itself, through
     * {@link #verifyChannelAccess} among others.
     *
     * @param messageId the message
     * @return the message
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         NOT_CHAT_MESSAGE_FOUND when no live message has the id
     */
    ChatMessage getMessageEntityById(UUID messageId);
}
