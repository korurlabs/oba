package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.kazan.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.kazan.chat.dto.projection.ChatChannelMemberProjection;
import com.korur.oba.apps.kazan.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.kazan.chat.dto.request.ChatDirectOpenRequest;
import com.korur.oba.apps.kazan.chat.dto.request.ChatGroupCreateRequest;
import com.korur.oba.apps.kazan.chat.dto.request.ChatGroupUpdateRequest;
import com.korur.oba.apps.kazan.chat.dto.response.ChatDirectConversationResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.entity.ChatMessage;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.kazan.chat.enums.ChatDirectKind;
import com.korur.oba.apps.kazan.chat.enums.ChatSystemEvent;
import com.korur.oba.apps.kazan.chat.event.ChatChannelChangedEvent;
import com.korur.oba.apps.kazan.chat.event.ChatMessageChangedEvent;
import com.korur.oba.apps.kazan.chat.mapper.ChatDirectMapper;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.kazan.chat.service.ChatDirectQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatDirectService;
import com.korur.oba.apps.kazan.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Implementation of direct message and group chat writes.
 *
 * A conversation is a channel with the DIRECT visibility, so its messages,
 * files, reactions, pins, read positions, unread counts and realtime topic
 * are the channel machinery's, and its member list is chat_channel_members. A
 * direct message is created by one statement that does nothing when the pair
 * already has one, through the unique index chat_channels_direct_key_uk, so
 * two people opening it at once share one conversation.
 *
 * Every change of a group is written as a system message in it, authored by
 * the user who made it, and announced like any message; the channel events
 * reach the member queues (never the owners and admins of the organization,
 * who do not see direct conversations), and a removal or deletion checks the
 * removed users' open subscriptions again. Events are published inside the
 * transaction and consumed after the commit.
 */
@Service
@RequiredArgsConstructor
public class ChatDirectServiceImpl implements ChatDirectService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatDirectServiceImpl.class);

    private final ChatChannelRepository chatChannelRepository;
    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatDirectQueryService chatDirectQueryService;
    private final ChatValidator chatValidator;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessValidator appAccessValidator;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public ChatDirectConversationResponse openDirect(User user, UUID organizationId, ChatDirectOpenRequest request) {
        UUID otherId = request.userId();
        if (otherId.equals(user.getId())) {
            throw invalid(organizationId, List.of(otherId), ChatConstant.REASON_SELF);
        }
        ensureParticipants(organizationId, List.of(otherId));

        String directKey = directKey(user.getId(), otherId);
        ChatChannel existing = chatChannelRepository.findByOrganizationIdAndDirectKey(organizationId, directKey)
                .orElse(null);
        boolean created = false;
        if (existing == null) {
            UUID channelId = UUID.randomUUID();
            created = chatChannelRepository.insertDirectIfAbsent(channelId, organizationId, user.getId(), directKey,
                    slug(channelId)) > 0;
            if (created) {
                chatChannelMemberRepository.insertIfAbsent(channelId, user.getId());
                chatChannelMemberRepository.insertIfAbsent(channelId, otherId);
                applicationEventPublisher.publishEvent(new ChatChannelChangedEvent(
                        ChatChannelChangedEvent.Type.CREATED, organizationId, channelId, ChatChannelVisibility.DIRECT,
                        List.of(user.getId(), otherId)));
            }
            // Read back the stored row: this one, or the one a concurrent open stored first.
            existing = chatChannelRepository.findByOrganizationIdAndDirectKey(organizationId, directKey)
                    .orElseThrow(() -> invalid(organizationId, List.of(otherId), ChatConstant.REASON_VANISHED));
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DIRECT_OPENED,
                existing.getId(), organizationId, created);
        return chatDirectQueryService.getConversation(user, organizationId, existing.getId());
    }

    @Override
    @Transactional
    public ChatDirectConversationResponse createGroup(User user, UUID organizationId,
                                                      ChatGroupCreateRequest request) {
        Set<UUID> others = new LinkedHashSet<>(request.userIds());
        others.remove(user.getId());
        if (others.size() < ChatConstant.MIN_GROUP_OTHERS || others.size() + 1 > ChatConstant.MAX_GROUP_MEMBERS) {
            throw invalid(organizationId, others, ChatConstant.REASON_SIZE);
        }
        ensureParticipants(organizationId, others);

        ChatChannel group = chatChannelRepository.saveAndFlush(ChatChannel.builder()
                .name(trimmedName(request.name()))
                .slug(slug(UUID.randomUUID()))
                .organizationId(organizationId)
                .createdBy(user.getId())
                .visibility(ChatChannelVisibility.DIRECT)
                .directKind(ChatDirectKind.GROUP)
                .build());
        chatChannelMemberRepository.insertIfAbsent(group.getId(), user.getId());
        for (UUID memberId : others) {
            chatChannelMemberRepository.insertIfAbsent(group.getId(), memberId);
        }

        postSystemMessage(user, group, ChatSystemEvent.GROUP_CREATED, ChatConstant.EMPTY_TEXT, others);
        List<UUID> members = new ArrayList<>();
        members.add(user.getId());
        members.addAll(others);
        publishChannelEvent(ChatChannelChangedEvent.Type.CREATED, group, members);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_GROUP_CREATED,
                group.getId(), organizationId, members.size());
        return chatDirectQueryService.getConversation(user, organizationId, group.getId());
    }

    @Override
    @Transactional
    public ChatDirectConversationResponse renameGroup(User user, UUID organizationId, UUID channelId,
                                                      ChatGroupUpdateRequest request) {
        ChatChannel group = requireGroup(organizationId, user, channelId);
        ensureOwner(group, user, memberIds(group));

        String name = trimmedName(request.name());
        if (!name.equals(group.getName())) {
            group.setName(name);
            chatChannelRepository.save(group);
            postSystemMessage(user, group, ChatSystemEvent.GROUP_RENAMED, name, List.of());
            publishChannelEvent(ChatChannelChangedEvent.Type.UPDATED, group, List.of());
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_GROUP_RENAMED,
                    channelId, user.getId());
        }
        return chatDirectQueryService.getConversation(user, organizationId, channelId);
    }

    @Override
    @Transactional
    public ChatDirectConversationResponse addMembers(User user, UUID organizationId, UUID channelId,
                                                     ChatChannelMembersRequest request) {
        ChatChannel group = requireGroup(organizationId, user, channelId);
        List<UUID> current = memberIds(group);
        ensureOwner(group, user, current);

        Set<UUID> toAdd = new LinkedHashSet<>(request.userIds());
        toAdd.removeAll(current);
        if (toAdd.isEmpty()) {
            return chatDirectQueryService.getConversation(user, organizationId, channelId);
        }
        if (current.size() + toAdd.size() > ChatConstant.MAX_GROUP_MEMBERS) {
            throw invalid(organizationId, toAdd, ChatConstant.REASON_SIZE);
        }
        ensureParticipants(organizationId, toAdd);

        List<UUID> added = new ArrayList<>();
        for (UUID memberId : toAdd) {
            if (chatChannelMemberRepository.insertIfAbsent(channelId, memberId) > 0) {
                added.add(memberId);
            }
        }
        if (!added.isEmpty()) {
            postSystemMessage(user, group, ChatSystemEvent.MEMBERS_ADDED, ChatConstant.EMPTY_TEXT, added);
            publishChannelEvent(ChatChannelChangedEvent.Type.MEMBERS_ADDED, group, added);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_GROUP_MEMBERS_ADDED,
                    channelId, added);
        }
        return chatDirectQueryService.getConversation(user, organizationId, channelId);
    }

    @Override
    @Transactional
    public void removeMember(User user, UUID organizationId, UUID channelId, UUID userId) {
        if (user.getId().equals(userId)) {
            leaveGroup(user, organizationId, channelId);
            return;
        }
        ChatChannel group = requireGroup(organizationId, user, channelId);
        ensureOwner(group, user, memberIds(group));

        if (chatChannelMemberRepository.deleteByChannelIdAndUserId(channelId, userId) == 0) {
            return;
        }
        postSystemMessage(user, group, ChatSystemEvent.MEMBER_REMOVED, ChatConstant.EMPTY_TEXT, List.of(userId));
        publishChannelEvent(ChatChannelChangedEvent.Type.MEMBERS_REMOVED, group, List.of(userId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_GROUP_MEMBER_REMOVED,
                channelId, userId, user.getId());
    }

    @Override
    @Transactional
    public void leaveGroup(User user, UUID organizationId, UUID channelId) {
        ChatChannel group = requireGroup(organizationId, user, channelId);
        UUID ownerBefore = ChatDirectMapper.ownerOf(group, memberIds(group));

        chatChannelMemberRepository.deleteByChannelIdAndUserId(channelId, user.getId());
        List<UUID> remaining = memberIds(group);
        if (remaining.isEmpty()) {
            chatChannelRepository.delete(group);
            publishChannelEvent(ChatChannelChangedEvent.Type.DELETED, group, List.of(user.getId()));
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_GROUP_DELETED,
                    channelId, user.getId());
            return;
        }

        postSystemMessage(user, group, ChatSystemEvent.MEMBER_LEFT, ChatConstant.EMPTY_TEXT, List.of(user.getId()));
        UUID newOwnerId = null;
        if (user.getId().equals(ownerBefore)) {
            // The longest-standing member takes the group over.
            newOwnerId = remaining.getFirst();
            group.setCreatedBy(newOwnerId);
            chatChannelRepository.save(group);
            postSystemMessage(user, group, ChatSystemEvent.OWNER_CHANGED, ChatConstant.EMPTY_TEXT,
                    List.of(newOwnerId));
        }
        publishChannelEvent(ChatChannelChangedEvent.Type.MEMBERS_REMOVED, group, List.of(user.getId()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_GROUP_LEFT,
                channelId, user.getId(), newOwnerId);
    }

    @Override
    @Transactional
    public void deleteGroup(User user, UUID organizationId, UUID channelId) {
        ChatChannel group = requireGroup(organizationId, user, channelId);
        List<UUID> members = memberIds(group);
        ensureOwner(group, user, members);

        // Soft delete: messages and member rows stay, hidden with the group,
        // so the realtime layer still finds the members to tell.
        chatChannelRepository.delete(group);
        publishChannelEvent(ChatChannelChangedEvent.Type.DELETED, group, members);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_GROUP_DELETED,
                channelId, user.getId());
    }

    /**
     * Finds a group chat the user is in; a direct message is refused, since
     * it has no members to manage, no name and no way to leave.
     */
    private ChatChannel requireGroup(UUID organizationId, User user, UUID channelId) {
        // The row lock serializes the changes of one group: two members leaving at once
        // each see the other gone, and two adds at once cannot pass the size limit together.
        chatChannelRepository.findByIdAndOrganizationIdForUpdate(channelId, organizationId);
        ChatChannel channel = chatDirectQueryService.requireConversation(organizationId, user.getId(), channelId);
        if (channel.getDirectKind() != ChatDirectKind.GROUP) {
            chatValidator.ensureNotDirect(ChatChannelVisibility.DIRECT, channelId);
        }
        return channel;
    }

    /**
     * Ensures the user owns the group: its creator while on it, else its
     * longest-standing member.
     */
    private void ensureOwner(ChatChannel group, User user, List<UUID> members) {
        if (!user.getId().equals(ChatDirectMapper.ownerOf(group, members))) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_GROUP_NOT_OWNER,
                    group.getId(), user.getId());
            throw new ForbiddenException(ExceptionDomainKazanError.SEC_CHAT_NOT_GROUP_OWNER,
                    Map.of(ChatConstant.FIELD_CHANNEL_ID, group.getId()));
        }
    }

    /**
     * The members of a conversation, longest-standing first.
     */
    private List<UUID> memberIds(ChatChannel channel) {
        return chatChannelMemberRepository.findMembersByChannelIds(List.of(channel.getId())).stream()
                .map(ChatChannelMemberProjection::getUserId)
                .toList();
    }

    /**
     * Ensures every user to put in a direct conversation is an active person
     * of the organization (no agent), of role MEMBER or higher, who may open
     * Kazan there: a guest can read but not write, which a conversation of a
     * few people cannot live with.
     */
    private void ensureParticipants(UUID organizationId, Collection<UUID> userIds) {
        Map<UUID, OrganizationMemberKindSummaryProjection> active = new HashMap<>();
        for (OrganizationMemberKindSummaryProjection member
                : organizationMemberQueryService.listActiveMemberKindSummaries(organizationId, Instant.now(clock))) {
            active.put(member.getUserId(), member);
        }
        for (UUID userId : userIds) {
            OrganizationMemberKindSummaryProjection member = active.get(userId);
            if (member == null || !UserKind.HUMAN.name().equals(member.getKind())
                    || OrganizationMemberRole.GUEST.name().equals(member.getRole())) {
                throw invalid(organizationId, userIds, ChatConstant.REASON_PARTICIPANT);
            }
        }
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.KAZAN, userIds);
    }

    /**
     * Writes a system message of a group and announces it like any message.
     */
    private void postSystemMessage(User author, ChatChannel group, ChatSystemEvent event, String content,
                                   Collection<UUID> userIds) {
        ChatMessage message = chatMessageRepository.saveAndFlush(ChatMessage.builder()
                .organizationId(group.getOrganizationId())
                .channelId(group.getId())
                .author(author)
                .content(content)
                .systemEvent(event)
                .systemUserIds(userIds.toArray(new UUID[0]))
                .build());
        applicationEventPublisher.publishEvent(new ChatMessageChangedEvent(ChatMessageChangedEvent.Type.CREATED,
                message.getOrganizationId(), message.getChannelId(), message.getId(), null, author.getId(),
                message.getCreatedAt(), null));
    }

    private void publishChannelEvent(ChatChannelChangedEvent.Type type, ChatChannel channel,
                                     List<UUID> affectedUserIds) {
        applicationEventPublisher.publishEvent(new ChatChannelChangedEvent(type, channel.getOrganizationId(),
                channel.getId(), channel.getVisibility(), List.copyOf(affectedUserIds)));
    }

    private ValidationException invalid(UUID organizationId, Collection<UUID> userIds, String reason) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_DIRECT_INVALID,
                organizationId, userIds, reason);
        return new ValidationException(ExceptionDomainKazanError.VAL_CHAT_DIRECT_INVALID,
                Map.of(ChatConstant.FIELD_USER_IDS, List.copyOf(userIds)));
    }

    /**
     * The key of a pair: their two user IDs, sorted and joined by a colon.
     */
    static String directKey(UUID a, UUID b) {
        String first = a.toString();
        String second = b.toString();
        return first.compareTo(second) <= 0
                ? first + ChatConstant.DIRECT_KEY_SEPARATOR + second
                : second + ChatConstant.DIRECT_KEY_SEPARATOR + first;
    }

    private static String slug(UUID id) {
        return ChatConstant.DIRECT_SLUG_PREFIX + id;
    }

    private static String trimmedName(String name) {
        return name == null ? ChatConstant.EMPTY_TEXT : name.strip();
    }
}
