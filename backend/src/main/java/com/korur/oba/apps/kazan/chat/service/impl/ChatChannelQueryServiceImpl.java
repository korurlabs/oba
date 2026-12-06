package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.kazan.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.kazan.chat.dto.projection.ChatChannelMemberCountProjection;
import com.korur.oba.apps.kazan.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.entity.ChatMessage;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.kazan.chat.mapper.ChatChannelMapper;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Implementation of chat channel reads and of the channel access check.
 *
 * The channel list costs a fixed number of queries whatever the number of
 * channels: the channels, the reader's private memberships, the private
 * member counts and the organization's member count, the last three only
 * when there is something to count. An organization has few enough channels
 * that the list is filtered in memory.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatChannelQueryServiceImpl implements ChatChannelQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatChannelQueryServiceImpl.class);

    private final ChatChannelRepository chatChannelRepository;
    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatChannelMapper chatChannelMapper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final LoggingService loggingService;

    @Override
    public List<ChatChannelResponse> listChannels(User user, UUID organizationId) {
        // Record who asks for the list and where, so a slow or surprising list can be traced to its request.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNELS_LISTING, user.getId(), organizationId);
        // Owners and admins may see every private channel, so the user's role is checked first.
        boolean userIsOwnerOrAdmin = isOwnerOrAdminOfTheOrganization(organizationId, user.getId());
        // Read the organization's channels, oldest first; direct messages have their own list and are left out.
        List<ChatChannel> organizationChannels = chatChannelRepository.findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId, ChatChannelVisibility.DIRECT);
        // Only a private channel has a member list, so only private channels need the next two lookups.
        List<UUID> privateChannels = selectPrivateChannels(organizationChannels);
        // A person who joined a private channel may see it and counts as being in it.
        Set<UUID> channelsTheUserHasJoined = findChannelsTheUserHasJoined(user.getId(), privateChannels);
        // The list shows next to each channel how many people are in it.
        Map<UUID, Integer> peopleInEachChannel = countPeopleInEachChannel(organizationId, organizationChannels, privateChannels);
        // Hide the private channels the user has no right to see.
        List<ChatChannel> channelsTheUserMaySee = selectChannelsTheUserMaySee(organizationChannels, userIsOwnerOrAdmin, channelsTheUserHasJoined);
        // Put together what the screen shows per channel: the channel, whether the user is in it, and its head count.
        List<ChatChannelResponse> channelList = buildChannelListForTheUser(channelsTheUserMaySee, channelsTheUserHasJoined, peopleInEachChannel);
        // Record how many channels the user got, to explain a list that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNELS_LISTED, user.getId(), organizationId, channelList.size());
        return channelList;
    }

    @Override
    public ChatChannel verifyChannelAccess(UUID organizationId, UUID userId, UUID channelId) {
        Optional<ChatChannel> channel = channelId == null
                ? Optional.empty()
                : chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId);
        // A private channel the user is not on is reported exactly like a
        // missing one, so its existence is not revealed.
        return channel
                .filter(found -> found.getVisibility() == ChatChannelVisibility.PUBLIC
                        || chatChannelMemberRepository.existsByChannelIdAndUserId(found.getId(), userId))
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_CHANNEL_NOT_FOUND,
                            channelId, organizationId, userId);
                    Map<String, Object> values = new HashMap<>();
                    values.put(ChatConstant.FIELD_CHANNEL_ID, channelId);
                    return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND, values);
                });
    }

    @Override
    public boolean canRead(UUID organizationId, UUID userId, UUID channelId) {
        return chatChannelRepository.existsReadableChannel(organizationId, userId, channelId);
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

    /** Picks the private channels out of the organization's channels; only they have a member list to look up. */
    private List<UUID> selectPrivateChannels(List<ChatChannel> organizationChannels) {
        List<UUID> privateChannels = new ArrayList<>();
        // Look at every channel of the organization.
        for (ChatChannel channel : organizationChannels) {
            // Note a private channel; a public one is open to everyone and needs no lookup.
            if (channel.getVisibility() == ChatChannelVisibility.PRIVATE) {
                privateChannels.add(channel.getId());
            }
        }
        return privateChannels;
    }

    /** Which private channels the user has joined. */
    private Set<UUID> findChannelsTheUserHasJoined(UUID userId, List<UUID> privateChannels) {
        // Without a private channel the user has joined none, so the database is not asked.
        if (privateChannels.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(chatChannelMemberRepository.findChannelIdsByUserIdAndChannelIds(userId, privateChannels));
    }

    /** How many people are in each channel: a private channel counts its member list, a public one everyone in the organization. */
    private Map<UUID, Integer> countPeopleInEachChannel(UUID organizationId, List<ChatChannel> organizationChannels, List<UUID> privateChannels) {
        Map<UUID, Integer> peopleInEachChannel = new HashMap<>(countPeopleInEachPrivateChannel(privateChannels));
        // When every channel is private, no channel needs the organization's head count, so it is not read.
        if (privateChannels.size() == organizationChannels.size()) {
            return peopleInEachChannel;
        }
        int peopleInTheOrganization = (int) organizationMemberQueryService.countActiveMembers(organizationId);
        // Look at every channel of the organization.
        for (ChatChannel channel : organizationChannels) {
            // A public channel is open to everyone, so everyone active in the organization counts as in it.
            if (channel.getVisibility() == ChatChannelVisibility.PUBLIC) {
                peopleInEachChannel.put(channel.getId(), peopleInTheOrganization);
            }
        }
        return peopleInEachChannel;
    }

    /** The channels the user may see: every public channel; a private one only for owners, admins and its members. */
    private List<ChatChannel> selectChannelsTheUserMaySee(List<ChatChannel> organizationChannels, boolean userIsOwnerOrAdmin, Set<UUID> channelsTheUserHasJoined) {
        List<ChatChannel> channelsTheUserMaySee = new ArrayList<>();
        // Look at every channel in creation order, so the list keeps that order.
        for (ChatChannel channel : organizationChannels) {
            // Show a public channel, any channel to an owner or admin, and a private channel the user joined; hide the rest.
            if (channel.getVisibility() == ChatChannelVisibility.PUBLIC || userIsOwnerOrAdmin || channelsTheUserHasJoined.contains(channel.getId())) {
                channelsTheUserMaySee.add(channel);
            }
        }
        return channelsTheUserMaySee;
    }

    /** What the channel list shows for each channel: the channel, whether the user is in it, and how many people are. */
    private List<ChatChannelResponse> buildChannelListForTheUser(List<ChatChannel> channelsTheUserMaySee, Set<UUID> channelsTheUserHasJoined, Map<UUID, Integer> peopleInEachChannel) {
        List<ChatChannelResponse> channelList = new ArrayList<>();
        // Describe every channel the user may see, in the same order.
        for (ChatChannel channel : channelsTheUserMaySee) {
            // Everyone is in a public channel; in a private one only the people who joined it, so an owner or admin may see a channel without being in it.
            boolean userIsInTheChannel = channel.getVisibility() == ChatChannelVisibility.PUBLIC || channelsTheUserHasJoined.contains(channel.getId());
            channelList.add(chatChannelMapper.toResponse(channel, userIsInTheChannel, peopleInEachChannel.getOrDefault(channel.getId(), 0)));
        }
        return channelList;
    }

    /**
     * Tells whether the user owns or administers the organization; those see
     * every private channel in the list, without reading its content.
     */
    private boolean isOwnerOrAdminOfTheOrganization(UUID organizationId, UUID userId) {
        OrganizationMember member = organizationMemberQueryService.findMember(organizationId, userId).orElse(null);
        // Someone outside the organization runs nothing in it.
        if (member == null) {
            return false;
        }
        return member.getRole() == OrganizationMemberRole.OWNER || member.getRole() == OrganizationMemberRole.ADMIN;
    }

    /**
     * The member list sizes of the private channels; a channel without
     * members is absent and counts 0.
     */
    private Map<UUID, Integer> countPeopleInEachPrivateChannel(List<UUID> privateChannels) {
        // Without a private channel there is no member list to count, so the database is not asked.
        if (privateChannels.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> peopleInEachPrivateChannel = new HashMap<>();
        // Note the head count of every private channel that has members.
        for (ChatChannelMemberCountProjection row : chatChannelMemberRepository.countMembersByChannelIds(privateChannels)) {
            int peopleInTheChannel = 0;
            // Take the stored count when there is one; a count the database leaves empty means nobody is in the channel.
            if (row.getMemberCount() != null) {
                peopleInTheChannel = row.getMemberCount();
            }
            peopleInEachPrivateChannel.put(row.getChannelId(), peopleInTheChannel);
        }
        return peopleInEachPrivateChannel;
    }
}
