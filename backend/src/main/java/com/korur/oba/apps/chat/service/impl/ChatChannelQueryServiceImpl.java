package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.mapper.ChatChannelMapper;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Implements chat channel reads and the channel access check. The contract is on
 * {@link ChatChannelQueryService}; this class documents how each read is carried out.
 *
 * Bigger picture:
 * The channel list holds public channels only: direct messages and group chats are left out by the
 * query, and the database refuses any other visibility (chat_channels_visibility_ck). A channel
 * without a space is read by everyone active in the organization, a space channel by its readers,
 * owners and admins. The list costs a fixed number of queries per space: the channels, the reader's
 * app grants, role and spaces, one reader count per listed space and the organization's member
 * count when a channel has no space. Few enough channels and spaces exist to filter in memory.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatChannelQueryServiceImpl implements ChatChannelQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatChannelQueryServiceImpl.class);
    // The roles that read every space of the organization.
    private static final Set<OrganizationMemberRole> SPACE_WIDE_ROLES = Set.of(OrganizationMemberRole.OWNER,
            OrganizationMemberRole.ADMIN);

    private final ChatChannelRepository chatChannelRepository;
    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatChannelMapper chatChannelMapper;
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final LoggingService loggingService;

    @Override
    public List<ChatChannelResponse> listChannels(User user, UUID organizationId) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNELS_LISTING,
                user.getId(), organizationId);
        // Owners and admins read every space.
        boolean ownerOrAdmin = organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                SPACE_WIDE_ROLES).contains(user.getId());
        // The spaces the reader reads by name or through an organization group.
        Set<UUID> readSpaceIds = chatSpaceQueryService.findSpaceIdsByUser(organizationId, user.getId());
        // Only the channels of the apps the reader may open are listed.
        List<ChatChannel> openChannels = selectChannelsOfOpenApps(organizationId, user.getId(),
                chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId,
                        ChatChannelVisibility.DIRECT));
        // Of those, every channel without a space and the channels of the spaces the reader reads.
        List<ChatChannel> readableChannels = selectChannelsOfReadSpaces(openChannels, ownerOrAdmin, readSpaceIds);
        // One response per channel, member meaning a reader of the channel's space.
        List<ChatChannelResponse> responses = buildChannelResponses(organizationId, readableChannels, readSpaceIds);
        // Record how many channels the reader sees.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNELS_LISTED,
                user.getId(), organizationId, responses.size());
        return responses;
    }

    @Override
    public ChatChannel verifyChannelAccess(UUID organizationId, UUID userId, UUID channelId) {
        // A channel whose place the user does not reach, or of an app the
        // user may not open, is reported exactly like a missing one, so its
        // existence is not revealed.
        Optional<ChatChannel> readableChannel = findReadableChannel(organizationId, userId, channelId);
        return readableChannel.orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_CHANNEL_NOT_FOUND,
                    channelId, organizationId, userId);
            Map<String, Object> values = new HashMap<>();
            values.put(ChatConstant.FIELD_CHANNEL_ID, channelId);
            return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND, values);
        });
    }

    @Override
    public boolean canRead(UUID organizationId, UUID userId, UUID channelId) {
        // The channels with a purpose belong to Kazan.
        boolean includePurpose = appAccessQueryService.hasAppAccess(organizationId, userId, App.KAZAN);
        // Every other channel belongs to Chat.
        boolean includeChat = appAccessQueryService.hasAppAccess(organizationId, userId, App.CHAT);
        return chatChannelRepository.existsReadableChannel(organizationId, userId, channelId, includePurpose,
                includeChat);
    }

    @Override
    public List<UUID> findReadableChannelIds(UUID organizationId, UUID userId) {
        // Record the start; the reader may be someone other than the caller, such as a mention recipient.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READABLE_CHANNELS_FINDING,
                userId);
        // The channels with a purpose belong to Kazan.
        boolean includePurpose = appAccessQueryService.hasAppAccess(organizationId, userId, App.KAZAN);
        // Every other channel belongs to Chat.
        boolean includeChat = appAccessQueryService.hasAppAccess(organizationId, userId, App.CHAT);
        // Find the channels the reader may see among those of the apps the reader may open.
        List<UUID> readableChannelIds = chatChannelRepository.findReadableChannelIds(organizationId, userId,
                includePurpose, includeChat);
        // Record how many channels the reader may search.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READABLE_CHANNELS_FOUND,
                userId, readableChannelIds.size(), includePurpose, includeChat);
        return readableChannelIds;
    }

    @Override
    public Set<UUID> findReaderIds(ChatChannel channel) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_READERS_LISTING,
                channel.getId());
        // The people who reach the channel's place: its space, its member list or the organization.
        Set<UUID> placeReaders = findPlaceReaders(channel);
        // Only those who may open the channel's app read it.
        Set<UUID> appHolders = appAccessQueryService.findUserIdsWithAppAccess(channel.getOrganizationId(),
                findReaderApp(channel), placeReaders);
        Set<UUID> readerIds = new LinkedHashSet<>(placeReaders);
        readerIds.retainAll(appHolders);
        // Record how many people read the channel.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_READERS_LISTED,
                channel.getId(), readerIds.size());
        return readerIds;
    }

    @Override
    public App findReaderApp(ChatChannel channel) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READER_APP_FINDING,
                channel.getId());
        // A channel with a purpose belongs to Kazan, every other channel to Chat.
        App readerApp = selectReaderApp(channel.getPurpose());
        // Record the app its readers need.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READER_APP_FOUND,
                channel.getId(), readerApp);
        return readerApp;
    }

    @Override
    public App findReaderApp(UUID channelId) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READER_APP_FINDING,
                channelId);
        // Find the channel's purpose; a channel no longer found counts as a Chat channel.
        ChatChannelPurpose purpose = findPurposeOrGeneral(channelId);
        // A channel with a purpose belongs to Kazan, every other channel to Chat.
        App readerApp = selectReaderApp(purpose);
        // Record the app its readers need.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READER_APP_FOUND,
                channelId, readerApp);
        return readerApp;
    }

    @Override
    public Optional<UUID> findDailyUpdateChannelId(UUID organizationId) {
        return chatChannelRepository.findDailyUpdateChannelId(organizationId);
    }

    @Override
    public Optional<UUID> findPullRequestChannelId(UUID organizationId) {
        return chatChannelRepository.findPullRequestChannelId(organizationId);
    }

    @Override
    public Map<UUID, ChatMessage> findPullRequestShareMessages(Collection<UUID> shareIds) {
        if (shareIds == null || shareIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ChatMessage> messagesByShareId = new HashMap<>();
        for (ChatMessage message : chatMessageRepository.findAllByPullRequestShareIdIn(shareIds)) {
            messagesByShareId.put(message.getPullRequestShareId(), message);
        }
        return messagesByShareId;
    }

    @Override
    public ChatMessage getMessageEntityById(UUID messageId) {
        return chatMessageRepository.findById(messageId)
                .orElseThrow(() -> {
                    // The organization is unknown until the message loads, so the log names none.
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_MESSAGE_NOT_FOUND,
                            messageId, null);
                    return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_MESSAGE_FOUND,
                            Map.of(ChatConstant.FIELD_MESSAGE_ID, messageId));
                });
    }

    /**
     * The app a reader of a channel with this purpose must be allowed to
     * open: Chat for a general channel, Kazan for the daily updates and pull
     * requests channels.
     */
    private App selectReaderApp(ChatChannelPurpose purpose) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READER_APP_SELECTING,
                purpose);
        App readerApp = App.KAZAN;
        if (purpose == ChatChannelPurpose.GENERAL) {
            readerApp = App.CHAT;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READER_APP_SELECTED,
                purpose, readerApp);
        return readerApp;
    }

    /**
     * The purpose of a channel, or GENERAL when the channel is no longer
     * found (deleted after the event that asks), so that its notifications
     * follow the Chat rule. The fallback is logged because it decides who is
     * notified.
     */
    private ChatChannelPurpose findPurposeOrGeneral(UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PURPOSE_FINDING,
                channelId);
        Optional<ChatChannel> channel = chatChannelRepository.findById(channelId);
        if (channel.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READER_APP_CHANNEL_MISSING,
                    channelId);
            return ChatChannelPurpose.GENERAL;
        }
        ChatChannelPurpose purpose = channel.get().getPurpose();
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PURPOSE_FOUND,
                channelId, purpose);
        return purpose;
    }

    /**
     * Keeps the channels of the apps the user may open: the channels with a
     * purpose when the user may open Kazan, every other channel when the
     * user may open Chat. Each app is read once for the whole list.
     */
    private List<ChatChannel> selectChannelsOfOpenApps(UUID organizationId, UUID userId,
                                                       List<ChatChannel> channels) {
        boolean includePurpose = appAccessQueryService.hasAppAccess(organizationId, userId, App.KAZAN);
        boolean includeChat = appAccessQueryService.hasAppAccess(organizationId, userId, App.CHAT);
        List<ChatChannel> readable = new ArrayList<>();
        for (ChatChannel channel : channels) {
            boolean general = channel.getPurpose() == ChatChannelPurpose.GENERAL;
            if ((general && includeChat) || (!general && includePurpose)) {
                readable.add(channel);
            }
        }
        return readable;
    }

    /**
     * Keeps every channel without a space, and the channels of a space when
     * the reader reads it or owns or administers the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<ChatChannel> selectChannelsOfReadSpaces(List<ChatChannel> channels, boolean ownerOrAdmin,
                                                         Set<UUID> readSpaceIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_CHANNELS_SELECTING,
                channels.size(), ownerOrAdmin);
        List<ChatChannel> readable = new ArrayList<>();
        // Each channel is kept or dropped on its own space.
        for (ChatChannel channel : channels) {
            UUID spaceId = channel.getSpaceId();
            // No space, an owner or admin, or a reader of the space.
            if (spaceId == null || ownerOrAdmin || readSpaceIds.contains(spaceId)) {
                readable.add(channel);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_CHANNELS_SELECTED,
                channels.size(), readable.size());
        return readable;
    }

    /**
     * Builds the response of each channel, counting each place once: a
     * channel without a space counts the organization's active members and
     * has the reader as a member; a space channel counts the space's readers
     * and has the reader as a member when the reader reads the space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<ChatChannelResponse> buildChannelResponses(UUID organizationId, List<ChatChannel> channels,
                                                            Set<UUID> readSpaceIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_RESPONSES_BUILDING,
                channels.size());
        // The reader count of each place, the null key standing for the organization.
        Map<UUID, Integer> placeCounts = new HashMap<>();
        List<ChatChannelResponse> responses = new ArrayList<>();
        // One response per channel, in the list's order.
        for (ChatChannel channel : channels) {
            UUID spaceId = channel.getSpaceId();
            // The organization's active members are counted once, for the first channel without a space.
            if (spaceId == null && !placeCounts.containsKey(null)) {
                placeCounts.put(null, (int) organizationMemberQueryService.countActiveMembers(organizationId));
            }
            // A space's readers are counted once, for its first listed channel.
            if (spaceId != null && !placeCounts.containsKey(spaceId)) {
                placeCounts.put(spaceId, chatSpaceQueryService.findMemberIds(spaceId).size());
            }
            // The reader is in a channel without a space, and in a space channel when reading the space.
            boolean member = spaceId == null || readSpaceIds.contains(spaceId);
            responses.add(chatChannelMapper.toResponse(channel, member, placeCounts.get(spaceId)));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_RESPONSES_BUILT,
                responses.size());
        return responses;
    }

    /**
     * Finds the channel when the user may read it, under the rule of
     * {@link ChatChannelQueryService#verifyChannelAccess}: the user reaches
     * its place (the member list of a direct conversation; else no space, an
     * owner or admin role, or a reading of its space) and may open its app.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Optional<ChatChannel> findReadableChannel(UUID organizationId, UUID userId, UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READABLE_CHANNEL_FINDING,
                channelId, userId);
        Optional<ChatChannel> found = Optional.empty();
        // No ID names no channel.
        if (channelId != null) {
            found = chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId);
        }
        boolean reachesPlace = false;
        // A direct conversation is reached through its member list only.
        if (found.isPresent() && found.get().getVisibility() == ChatChannelVisibility.DIRECT) {
            reachesPlace = chatChannelMemberRepository.existsByChannelIdAndUserId(channelId, userId);
        }
        // Any other channel through no space, an owner or admin role, or a reading of its space.
        if (found.isPresent() && found.get().getVisibility() != ChatChannelVisibility.DIRECT) {
            UUID spaceId = found.get().getSpaceId();
            reachesPlace = spaceId == null || organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    SPACE_WIDE_ROLES).contains(userId) || chatSpaceQueryService.isMember(spaceId, userId);
        }
        Optional<ChatChannel> readable = Optional.empty();
        // A channel whose place the user reaches is read when the user may open its app as well.
        if (reachesPlace && appAccessQueryService.hasAppAccess(organizationId, userId, findReaderApp(found.get()))) {
            readable = found;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_READABLE_CHANNEL_FOUND,
                channelId, userId, readable.isPresent());
        return readable;
    }

    /**
     * Finds the people who reach a channel's place: the readers of its space
     * plus the active owners and admins for a space channel; otherwise the
     * active members of the organization, kept to the member list for a
     * direct conversation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> findPlaceReaders(ChatChannel channel) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PLACE_READERS_FINDING,
                channel.getId());
        UUID organizationId = channel.getOrganizationId();
        Set<UUID> readers = new LinkedHashSet<>();
        // A space channel: the space's readers plus the owners and admins.
        if (channel.getSpaceId() != null) {
            readers.addAll(chatSpaceQueryService.findMemberIds(channel.getSpaceId()));
            readers.addAll(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId, SPACE_WIDE_ROLES));
        } else {
            // Any other channel: every active member of the organization.
            for (OrganizationMemberSummaryProjection member
                    : organizationMemberQueryService.listActiveMemberSummaries(organizationId, Instant.now())) {
                readers.add(member.getUserId());
            }
        }
        // A direct conversation keeps those on its member list.
        if (channel.getVisibility() == ChatChannelVisibility.DIRECT) {
            readers.retainAll(new HashSet<>(chatChannelMemberRepository.findUserIdsByChannelId(channel.getId())));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PLACE_READERS_FOUND,
                channel.getId(), readers.size());
        return readers;
    }
}
