package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.service.ChatSpaceGroupService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of chat space group writes. Each write publishes a space
 * change after commit, so the space's readers reload its groups and channels.
 */
@Service
@RequiredArgsConstructor
public class ChatSpaceGroupServiceImpl implements ChatSpaceGroupService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceGroupServiceImpl.class);

    private final ChatSpaceGroupRepository chatSpaceGroupRepository;
    private final ChatChannelRepository chatChannelRepository;
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final ChatSpaceMapper chatSpaceMapper;
    private final ChatValidator chatValidator;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ChatSpaceResponse createGroup(User user, UUID organizationId, UUID spaceId,
                                         ChatSpaceGroupRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_CREATING, spaceId);

        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // A space has at most 50 groups.
        List<ChatSpaceGroup> groups = chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(spaceId);
        chatValidator.ensureSpaceGroupLimitNotReached(spaceId, groups.size());
        // The new group goes last in the space, created by the caller.
        ChatSpaceGroup group = chatSpaceMapper.toGroupEntity(organizationId, spaceId, request);
        group.setPosition(findNextGroupPosition(groups));
        group.setCreatedBy(user.getId());
        group = chatSpaceGroupRepository.save(group);
        // The space's readers see the new group.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.GROUP_CREATED,
                organizationId, spaceId, List.of()));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_CREATED,
                group.getId(), spaceId, group.getPosition());
        return chatSpaceMapper.toResponse(user.getId(), chatSpaceQueryService.readsEverySpace(organizationId,
                user.getId()), space);
    }

    @Override
    @Transactional
    public ChatSpaceResponse updateGroup(User user, UUID organizationId, UUID spaceGroupId,
                                         ChatSpaceGroupRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_UPDATING,
                spaceGroupId);

        // The group must be a live group of one of the organization's spaces.
        ChatSpaceGroup group = chatSpaceQueryService.getGroupEntityById(organizationId, spaceGroupId);
        chatSpaceMapper.updateGroupEntity(group, request);
        chatSpaceGroupRepository.saveAndFlush(group);
        // The space's readers see the new name.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.GROUP_UPDATED,
                organizationId, group.getSpaceId(), List.of()));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_UPDATED,
                spaceGroupId);
        return chatSpaceMapper.toResponse(user.getId(), chatSpaceQueryService.readsEverySpace(organizationId,
                user.getId()), chatSpaceQueryService.getEntityById(organizationId, group.getSpaceId()));
    }

    @Override
    @Transactional
    public void deleteGroup(UUID organizationId, UUID spaceGroupId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_DELETING,
                spaceGroupId);

        // The group must be a live group of one of the organization's spaces.
        ChatSpaceGroup group = chatSpaceQueryService.getGroupEntityById(organizationId, spaceGroupId);
        // Its channels go to the top of the space, after the channels already there, keeping their order.
        Optional<ChatChannel> lastUngrouped =
                chatChannelRepository.findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(group.getSpaceId());
        List<ChatChannel> channels = chatChannelRepository.findBySpaceGroupIdOrderByPositionAscIdAsc(spaceGroupId);
        moveChannelsToTop(channels, lastUngrouped);
        chatSpaceGroupRepository.delete(group);
        // The space's readers see the group gone and its channels on top.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.GROUP_DELETED,
                organizationId, group.getSpaceId(), List.of()));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_DELETED,
                spaceGroupId, group.getSpaceId(), channels.size());
    }

    /** The position after the space's last group, or the first one for a space without groups. */
    private static int findNextGroupPosition(List<ChatSpaceGroup> groups) {
        if (groups.isEmpty()) {
            return 0;
        }
        return groups.getLast().getPosition() + 1;
    }

    /** Takes each channel out of its group and places it after the last ungrouped channel, in order. */
    private void moveChannelsToTop(List<ChatChannel> channels, Optional<ChatChannel> lastUngrouped) {
        int position = 0;
        if (lastUngrouped.isPresent()) {
            position = lastUngrouped.get().getPosition() + 1;
        }
        for (ChatChannel channel : channels) {
            channel.setSpaceGroupId(null);
            channel.setPosition(position);
            position = position + 1;
        }
        chatChannelRepository.saveAll(channels);
    }
}
