package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.OrganizationGroupQueryService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

/**
 * Implementation of chat space writes.
 *
 * The default space is built as the V1_2_281 backfill builds it for older
 * organizations, so an organization reads the same whether it was created
 * before or after spaces existed. No agent is named on it: a new
 * organization has none yet.
 *
 * Every other write publishes a space change after commit, which tells the
 * space's readers, the users it concerns and the online owners and admins.
 */
@Service
@RequiredArgsConstructor
public class ChatSpaceServiceImpl implements ChatSpaceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceServiceImpl.class);

    private final ChatSpaceRepository chatSpaceRepository;
    private final ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    private final OrganizationQueryService organizationQueryService;
    private final OrganizationGroupQueryService organizationGroupQueryService;
    private final ChatSpaceMemberRepository chatSpaceMemberRepository;
    private final ChatChannelRepository chatChannelRepository;
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final ChatSpaceMapper chatSpaceMapper;
    private final ChatValidator chatValidator;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessValidator appAccessValidator;
    private final ChatVoiceService chatVoiceService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public UUID findOrCreateDefaultSpace(UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DEFAULT_SPACE_FINDING,
                organizationId);

        // An organization that has a live space keeps using its first one.
        Optional<ChatSpace> firstSpace =
                chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId);

        // Otherwise it gets the space every organization starts with.
        UUID spaceId = selectOrCreateDefaultSpace(organizationId, firstSpace);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DEFAULT_SPACE_FOUND,
                organizationId, spaceId);
        return spaceId;
    }

    @Override
    @Transactional
    public ChatSpaceResponse createSpace(User user, UUID organizationId, ChatSpaceCreateRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_CREATING,
                organizationId, request.memberIds().size());

        // The organization's live spaces, in its order.
        List<ChatSpace> spaces = chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId);
        // An organization has at most 50 spaces.
        chatValidator.ensureSpaceLimitNotReached(organizationId, spaces.size());
        // Every requested user is an active member of the organization who may open Chat.
        chatValidator.ensureSpaceMembersActive(organizationId, request.memberIds(),
                organizationMemberQueryService.findStatusesByUserIds(organizationId, request.memberIds()));
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.CHAT, request.memberIds());
        // The new space goes last in the order, created by the caller.
        ChatSpace space = chatSpaceMapper.toEntity(organizationId, request);
        space.setPosition(findNextPosition(spaces));
        space.setCreatedBy(user.getId());
        space = chatSpaceRepository.saveAndFlush(space);
        // The creator is always named, then the requested users.
        Set<UUID> memberIds = new LinkedHashSet<>();
        memberIds.add(user.getId());
        memberIds.addAll(request.memberIds());
        List<UUID> named = nameMembers(space.getId(), memberIds);
        // The new space's readers and the online owners and admins hear of it.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.CREATED,
                organizationId, space.getId(), named));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_CREATED,
                space.getId(), organizationId, space.getPosition());
        return chatSpaceMapper.toResponse(user.getId(), chatSpaceQueryService.readsEverySpace(organizationId,
                user.getId()), space);
    }

    @Override
    @Transactional
    public ChatSpaceResponse updateSpace(User user, UUID organizationId, UUID spaceId,
                                         ChatSpaceUpdateRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_UPDATING, spaceId);

        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        chatSpaceMapper.updateEntity(space, request);
        space = chatSpaceRepository.save(space);
        // Its readers see the new name.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.UPDATED,
                organizationId, spaceId, List.of()));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_UPDATED, spaceId);
        return chatSpaceMapper.toResponse(user.getId(), chatSpaceQueryService.readsEverySpace(organizationId,
                user.getId()), space);
    }

    @Override
    @Transactional
    public void deleteSpace(UUID organizationId, UUID spaceId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_DELETING, spaceId);

        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // A space with live channels would hide them from everyone but owners and admins.
        chatValidator.ensureSpaceEmpty(spaceId, chatChannelRepository.existsBySpaceId(spaceId));
        // A deleted space has no readers, so the ones it has now are told.
        List<UUID> readerIds = chatSpaceQueryService.findMemberIds(spaceId);
        chatSpaceRepository.delete(space);
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.DELETED,
                organizationId, spaceId, readerIds));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_DELETED, spaceId,
                readerIds.size());
    }

    @Override
    @Transactional
    public ChatSpaceResponse addMembers(User user, UUID organizationId, UUID spaceId,
                                        ChatChannelMembersRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBERS_ADDING,
                spaceId, request.userIds().size());

        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // Every user is an active member of the organization who may open Chat.
        chatValidator.ensureSpaceMembersActive(organizationId, request.userIds(),
                organizationMemberQueryService.findStatusesByUserIds(organizationId, request.userIds()));
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.CHAT, request.userIds());
        // Users named already stay as they are.
        List<UUID> named = nameMembers(spaceId, new LinkedHashSet<>(request.userIds()));
        // The readers, the newly named users among them, hear of it.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.MEMBERS_ADDED,
                organizationId, spaceId, named));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBERS_ADDED,
                spaceId, named.size());
        return chatSpaceMapper.toResponse(user.getId(), chatSpaceQueryService.readsEverySpace(organizationId,
                user.getId()), space);
    }

    @Override
    @Transactional
    public void removeMember(User user, UUID organizationId, UUID spaceId, UUID userId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBER_REMOVING,
                spaceId, userId);

        // A space the caller does not see is reported as missing, before any permission check.
        chatSpaceQueryService.verifySpaceAccess(organizationId, user.getId(), spaceId);
        // Owners and admins remove anyone, everyone else only themselves.
        chatValidator.ensureCanRemoveSpaceMember(spaceId, user.getId(),
                chatSpaceQueryService.readsEverySpace(organizationId, user.getId()), userId);
        int removed = chatSpaceMemberRepository.deleteBySpaceIdAndUserId(spaceId, userId);
        // A user who no longer reads the space leaves its voice calls.
        List<ChatChannel> voiceChannels = chatChannelRepository.findBySpaceIdAndType(spaceId, ChatChannelType.VOICE);
        removeLostVoiceReaders(organizationId, voiceChannels);
        // The readers and the removed user hear of it; the removed user's open subscriptions are checked again.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                ChatSpaceChangedEvent.Type.MEMBERS_REMOVED, organizationId, spaceId, List.of(userId)));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBER_REMOVED,
                spaceId, userId, removed, voiceChannels.size());
    }

    /** Removes from each voice channel the participants who can no longer read it. */
    private void removeLostVoiceReaders(UUID organizationId, List<ChatChannel> voiceChannels) {
        for (ChatChannel voiceChannel : voiceChannels) {
            chatVoiceService.removeLostReaders(organizationId, voiceChannel.getId());
        }
    }

    /** The position after the last live space, or the top for an organization without one. */
    private static int findNextPosition(List<ChatSpace> spaces) {
        if (spaces.isEmpty()) {
            return 0;
        }
        return spaces.getLast().getPosition() + 1;
    }

    /** Names each user on the space unless named already; returns the users newly named. */
    private List<UUID> nameMembers(UUID spaceId, Collection<UUID> userIds) {
        List<UUID> named = new ArrayList<>();
        for (UUID userId : userIds) {
            if (chatSpaceMemberRepository.insertIfAbsent(spaceId, userId) > 0) {
                named.add(userId);
            }
        }
        return named;
    }

    /**
     * Picks the organization's first live space, or creates the default one:
     * the organization's name cut to the longest space name, at the top of
     * the order, created by nobody, with the Everyone group assigned when the
     * organization has one.
     */
    private UUID selectOrCreateDefaultSpace(UUID organizationId, Optional<ChatSpace> firstSpace) {
        if (firstSpace.isPresent()) {
            return firstSpace.get().getId();
        }

        // Counted in characters, as the column and the backfill's LEFT count them.
        Organization organization = organizationQueryService.getOrganizationEntityById(organizationId);
        String name = organization.getName();
        if (name.codePointCount(0, name.length()) > ChatConstant.MAX_SPACE_NAME_LENGTH) {
            name = name.substring(0, name.offsetByCodePoints(0, ChatConstant.MAX_SPACE_NAME_LENGTH));
        }
        ChatSpace space = chatSpaceRepository.save(ChatSpace.builder()
                .name(name)
                .position(0)
                .organizationId(organizationId)
                .build());

        Optional<UUID> everyoneGroupId = organizationGroupQueryService.findEveryoneGroupId(organizationId);
        if (everyoneGroupId.isPresent()) {
            chatSpaceOrganizationGroupRepository.save(ChatSpaceOrganizationGroup.builder()
                    .spaceId(space.getId())
                    .groupId(everyoneGroupId.get())
                    .build());
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DEFAULT_SPACE_CREATED,
                organizationId, space.getId(), everyoneGroupId.isPresent());
        return space.getId();
    }
}
