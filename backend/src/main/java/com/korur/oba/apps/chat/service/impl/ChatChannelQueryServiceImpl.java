package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Implements chat channel reads and the channel access check. The contract is on
 * {@link ChatChannelQueryService}; this class documents how each read is carried out.
 *
 * Bigger picture:
 * The channel list holds public channels only: direct messages and group chats are left out by the
 * query, and the database refuses any other visibility (chat_channels_visibility_ck). Everyone
 * active in the organization reads a public channel, so every listed channel shares one head count
 * and the list costs a fixed number of queries whatever the number of channels: the channels, the
 * reader's two app grants and, when anything is listed, the organization's member count. An
 * organization has few enough channels that the list is filtered in memory.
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

    private final ChatChannelRepository chatChannelRepository;
    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatChannelMapper chatChannelMapper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final LoggingService loggingService;

    @Override
    public List<ChatChannelResponse> listChannels(User user, UUID organizationId) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNELS_LISTING,
                user.getId(), organizationId);
        // Every channel but the direct messages and group chats is public.
        List<ChatChannel> publicChannels = chatChannelRepository
                .findByOrganizationIdAndVisibilityNotOrderByCreatedAtAscIdAsc(organizationId,
                        ChatChannelVisibility.DIRECT);
        // Only the channels of the apps the reader may open are listed.
        List<ChatChannel> channels = selectChannelsOfOpenApps(organizationId, user.getId(), publicChannels);
        // Everyone active in the organization reads a public channel, so all share one head count.
        List<ChatChannelResponse> responses = mapPublicChannels(organizationId, channels);
        // Record how many channels the reader sees.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNELS_LISTED,
                user.getId(), organizationId, responses.size());
        return responses;
    }

    @Override
    public ChatChannel verifyChannelAccess(UUID organizationId, UUID userId, UUID channelId) {
        Optional<ChatChannel> channel = channelId == null
                ? Optional.empty()
                : chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId);
        // A group chat the user is not on, or a channel of an app the
        // user may not open, is reported exactly like a missing one, so its
        // existence is not revealed.
        return channel
                .filter(found -> (found.getVisibility() == ChatChannelVisibility.PUBLIC
                        || chatChannelMemberRepository.existsByChannelIdAndUserId(found.getId(), userId))
                        && appAccessQueryService.hasAppAccess(organizationId, userId, findReaderApp(found)))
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
     * Maps public channels for a reader, who counts as in each of them. The organization's active
     * members are counted once for the whole list, and not at all when nothing is listed.
     */
    private List<ChatChannelResponse> mapPublicChannels(UUID organizationId, List<ChatChannel> channels) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_PUBLIC_CHANNELS_MAPPING,
                organizationId, channels.size());
        List<ChatChannelResponse> responses = new ArrayList<>();
        // Nothing listed: the member count is not read at all.
        if (channels.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_PUBLIC_CHANNELS_MAPPED,
                    organizationId, 0);
            return responses;
        }
        int organizationCount = (int) organizationMemberQueryService.countActiveMembers(organizationId);
        // Every reader counts as in a public channel, and its member count is the organization's.
        for (ChatChannel channel : channels) {
            responses.add(chatChannelMapper.toResponse(channel, true, organizationCount));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_PUBLIC_CHANNELS_MAPPED,
                organizationId, responses.size());
        return responses;
    }
}
