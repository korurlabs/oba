package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.kazan.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.kazan.chat.dto.projection.ChatChannelMemberProjection;
import com.korur.oba.apps.kazan.chat.dto.projection.ChatDirectConversationProjection;
import com.korur.oba.apps.kazan.chat.dto.response.ChatDirectConversationResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatUserResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.entity.ChatMessage;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.kazan.chat.mapper.ChatDirectMapper;
import com.korur.oba.apps.kazan.chat.mapper.ChatMessageMapperHelper;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatDirectQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of the direct message reads.
 *
 * The inbox costs a fixed number of queries whatever the number of
 * conversations: the conversations with their newest message IDs, the
 * channels, their members, the newest messages (built for the reader in the
 * message mapper's batch) and the users. A conversation is a channel, so the
 * access check is the channel one: a member list holds the reader, and a
 * channel that is no direct conversation is reported as not found.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatDirectQueryServiceImpl implements ChatDirectQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatDirectQueryServiceImpl.class);

    private final ChatChannelRepository chatChannelRepository;
    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatMessageMapperHelper chatMessageMapperHelper;
    private final ChatDirectMapper chatDirectMapper;
    private final LoggingService loggingService;

    @Override
    public List<ChatDirectConversationResponse> listConversations(User user, UUID organizationId) {
        List<ChatDirectConversationResponse> conversations = build(user, organizationId,
                chatChannelRepository.findDirectConversations(organizationId, user.getId(), null,
                        ChatConstant.MAX_DIRECT_CONVERSATIONS));
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DIRECT_CONVERSATIONS_LISTED,
                user.getId(), organizationId, conversations.size());
        return conversations;
    }

    @Override
    public ChatDirectConversationResponse getConversation(User user, UUID organizationId, UUID channelId) {
        requireConversation(organizationId, user.getId(), channelId);
        List<ChatDirectConversationResponse> found = build(user, organizationId,
                chatChannelRepository.findDirectConversations(organizationId, user.getId(), channelId, 1));
        if (found.isEmpty()) {
            throw notFound(organizationId, user.getId(), channelId);
        }
        return found.getFirst();
    }

    @Override
    public ChatChannel requireConversation(UUID organizationId, UUID userId, UUID channelId) {
        ChatChannel channel = chatChannelQueryService.verifyChannelAccess(organizationId, userId, channelId);
        if (channel.getVisibility() != ChatChannelVisibility.DIRECT) {
            throw notFound(organizationId, userId, channelId);
        }
        return channel;
    }

    /**
     * Builds the inbox entries of the given rows, keeping their order.
     */
    private List<ChatDirectConversationResponse> build(User user, UUID organizationId,
                                                       List<ChatDirectConversationProjection> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<UUID> channelIds = rows.stream().map(ChatDirectConversationProjection::getChannelId).toList();
        Map<UUID, ChatChannel> channels = chatChannelRepository.findAllById(channelIds).stream()
                .collect(Collectors.toMap(ChatChannel::getId, Function.identity()));

        Map<UUID, List<UUID>> membersByChannel = new LinkedHashMap<>();
        Set<UUID> userIds = new LinkedHashSet<>();
        for (ChatChannelMemberProjection member : chatChannelMemberRepository.findMembersByChannelIds(channelIds)) {
            membersByChannel.computeIfAbsent(member.getChannelId(), id -> new ArrayList<>()).add(member.getUserId());
            userIds.add(member.getUserId());
        }

        List<UUID> lastMessageIds = rows.stream()
                .map(ChatDirectConversationProjection::getLastMessageId)
                .filter(id -> id != null)
                .toList();
        Map<UUID, ChatMessageResponse> lastMessages = new HashMap<>();
        if (!lastMessageIds.isEmpty()) {
            List<ChatMessage> messages = chatMessageRepository.findAllById(lastMessageIds);
            for (ChatMessageResponse response : chatMessageMapperHelper.toResponses(messages, user, organizationId)) {
                lastMessages.put(response.id(), response);
            }
        }
        Map<UUID, ChatUserResponse> memberUsers = chatMessageMapperHelper.resolveUsers(organizationId, userIds);

        List<ChatDirectConversationResponse> responses = new ArrayList<>();
        for (ChatDirectConversationProjection row : rows) {
            ChatChannel channel = channels.get(row.getChannelId());
            if (channel == null) {
                continue;
            }
            List<UUID> memberIds = membersByChannel.getOrDefault(channel.getId(), List.of());
            ChatMessageResponse lastMessage = row.getLastMessageId() == null
                    ? null
                    : lastMessages.get(row.getLastMessageId());
            Map<UUID, ChatUserResponse> users = new LinkedHashMap<>();
            for (UUID memberId : memberIds) {
                ChatUserResponse memberUser = memberUsers.get(memberId);
                if (memberUser != null) {
                    users.put(memberId, memberUser);
                }
            }
            if (lastMessage != null) {
                lastMessage.users().forEach(users::putIfAbsent);
            }
            responses.add(chatDirectMapper.toResponse(channel, memberIds, users, lastMessage,
                    row.getLastActivityAt()));
        }
        return responses;
    }

    private NotFoundException notFound(UUID organizationId, UUID userId, UUID channelId) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_CHANNEL_NOT_FOUND,
                channelId, organizationId, userId);
        Map<String, Object> values = new HashMap<>();
        values.put(ChatConstant.FIELD_CHANNEL_ID, channelId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND, values);
    }
}
