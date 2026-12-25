package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceGroupService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.validator.ChatSpaceValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of chat space group writes. Each write publishes a space
 * change after commit, so the space's readers reload its groups and channels.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
public class ChatSpaceGroupServiceImpl implements ChatSpaceGroupService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceGroupServiceImpl.class);

    private final ChatSpaceGroupRepository chatSpaceGroupRepository;
    private final ChatSpaceRepository chatSpaceRepository;
    private final ChatChannelRepository chatChannelRepository;
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final ChatSpaceAccessHelper chatSpaceAccessHelper;
    private final ChatSpaceMapper chatSpaceMapper;
    private final ChatSpaceValidator chatSpaceValidator;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ChatSpaceResponse createGroup(User user, UUID organizationId, UUID spaceId,
                                         ChatSpaceGroupCreateRequest request) {
        // Record which space gets a group; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_CREATING, spaceId);

        // The space row is locked first, so a concurrent create counts the groups only after this one commits.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // The space's live groups, counted under the space-row lock taken above.
        long liveGroups = chatSpaceGroupRepository.countBySpaceId(spaceId);
        // A space carries at most 50 live groups.
        chatSpaceValidator.ensureSpaceGroupLimitNotReached(spaceId, liveGroups);
        // The new group goes after the space's last group.
        int position = chatSpaceGroupRepository.findLastPosition(spaceId) + 1;
        // The group takes its name from the request.
        ChatSpaceGroup group = chatSpaceMapper.toGroupEntity(organizationId, request);
        // It belongs to the space, at its place in the order, with the caller as its creator.
        group.setSpaceId(spaceId);
        group.setPosition(position);
        group.setCreatedBy(user.getId());
        // The group is stored.
        ChatSpaceGroup createdGroup = chatSpaceGroupRepository.save(group);
        // The space's readers and the online owners and admins see the new group.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.GROUP_CREATED,
                organizationId, spaceId, List.of()));

        // An owner or admin reads every space, which the response tells the client.
        boolean callerIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)
                .contains(user.getId());
        // The caller gets the space with its new group as the space list shows it.
        ChatSpaceResponse spaceWithTheGroup = chatSpaceMapper.toResponse(user.getId(), callerIsOwnerOrAdmin, space);
        // Record the new group and its place in the order, the business event of this create.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_CREATED,
                createdGroup.getId(), spaceId, createdGroup.getPosition());
        return spaceWithTheGroup;
    }

    @Override
    @Transactional
    public ChatSpaceResponse updateGroup(User user, UUID organizationId, UUID spaceGroupId,
                                         ChatSpaceGroupUpdateRequest request) {
        // Record which group is renamed; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_UPDATING,
                spaceGroupId);

        // The group must be a live group of one of the organization's spaces.
        ChatSpaceGroup group = chatSpaceQueryService.getGroupEntityById(organizationId, spaceGroupId);
        // A rename based on an older version would overwrite another admin's newer name.
        chatSpaceValidator.ensureSpaceGroupVersionCurrent(group, request.version());
        // The group takes the new name.
        chatSpaceMapper.updateGroupEntity(group, request);
        // The new name is stored and the version raised, so the space read below lists both.
        chatSpaceGroupRepository.saveAndFlush(group);
        // The space's readers and the online owners and admins see the new name.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.GROUP_UPDATED,
                organizationId, group.getSpaceId(), List.of()));
        // The group's space, which the caller gets back.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, group.getSpaceId());

        // An owner or admin reads every space, which the response tells the client.
        boolean callerIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)
                .contains(user.getId());
        // The caller gets the space with the renamed group as the space list shows it.
        ChatSpaceResponse spaceWithTheGroup = chatSpaceMapper.toResponse(user.getId(), callerIsOwnerOrAdmin, space);
        // Record the rename, the business event of this update.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_UPDATED,
                spaceGroupId);
        return spaceWithTheGroup;
    }

    @Override
    @Transactional
    public void deleteGroup(UUID organizationId, UUID spaceGroupId) {
        // Record which group is deleted; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_DELETING,
                spaceGroupId);

        // The group must be a live group of one of the organization's spaces; it names the space to lock.
        ChatSpaceGroup group = chatSpaceQueryService.getGroupEntityById(organizationId, spaceGroupId);
        // The space row is locked before any channel moves, so a concurrent write to the space's layout or
        // readers runs before or after this delete and never places a channel at a position read here.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(group.getSpaceId(), organizationId);
        // The group's channels, in the order they have in it.
        List<ChatChannel> channels = chatChannelRepository.findBySpaceGroupIdOrderByPositionAscIdAsc(spaceGroupId);
        // The place of the space's last channel that is in no group, which the moved channels follow.
        int lastUngroupedPosition = chatChannelRepository.findLastUngroupedPosition(group.getSpaceId());
        // The channels leave the group and join the end of the space's ungrouped channels, keeping their order.
        chatChannelRepository.saveAll(buildChannelsPlacedOutsideTheGroup(channels, lastUngroupedPosition));
        // The group itself is deleted.
        chatSpaceGroupRepository.delete(group);
        // The space's readers and the online owners and admins see the group gone and its channels moved.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.GROUP_DELETED,
                organizationId, group.getSpaceId(), List.of()));

        // Record the delete and how many channels moved out of the group, the business event of this delete.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_DELETED,
                spaceGroupId, group.getSpaceId(), channels.size());
    }

    /**
     * The channels of a deleted group, taken out of it and placed one after
     * the other behind the space's last channel that is in no group, so they
     * keep the order they had in the group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param channels              the group's channels, in their order in the group
     * @param lastUngroupedPosition the position of the space's last channel that is in no group
     * @return the same channels, in no group and at their new positions
     */
    private List<ChatChannel> buildChannelsPlacedOutsideTheGroup(List<ChatChannel> channels,
                                                                 int lastUngroupedPosition) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_CHANNELS_BUILDING,
                channels.size(), lastUngroupedPosition);
        // The first moved channel takes the place right after the last ungrouped one.
        int position = lastUngroupedPosition;
        // Every channel of the group is placed in its order, each one place after the one before.
        for (ChatChannel channel : channels) {
            position = position + 1;
            channel.setSpaceGroupId(null);
            channel.setPosition(position);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_CHANNELS_BUILT,
                channels.size());
        return channels;
    }
}
