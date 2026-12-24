package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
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
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceLayoutRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrderRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrganizationGroupsRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.event.OrganizationGroupMembersChangedEvent;
import com.korur.oba.shrine.access.service.OrganizationGroupQueryService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

/**
 * Implementation of chat space writes.
 *
 * The default space is built as the V1_2_300 backfill builds it for older
 * organizations, so an organization reads the same whether it was created
 * before or after spaces existed. No agent is named on it: a new
 * organization has none yet.
 *
 * Every other write publishes a space change after commit, which tells the
 * space's readers, the users it concerns and the online owners and admins.
 * A group write names as concerned the users whose reading it changed,
 * found by comparing the space's readers before and after it, so a user who
 * still reads the space by name or through another group does not lose it.
 * A change of an assigned group's members is applied after it committed, in
 * a transaction of its own, so a failure in Chat never undoes the group
 * change; a user who left the group then leaves the space's voice calls.
 *
 * The space order and a space's layout are shared by everyone, so a write
 * must name every live item it arranges; one built from an old list is
 * refused before anything moves.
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
    private final ChatSpaceGroupRepository chatSpaceGroupRepository;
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
        // The requested organization groups, each a live group of the organization, at most 50.
        List<UUID> groupIds = selectRequestedGroups(request);
        ensureGroupsOfOrganization(organizationId, groupIds);
        assignGroups(space.getId(), groupIds, user.getId());
        chatValidator.ensureSpaceOrganizationGroupLimitNotExceeded(space.getId(),
                chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(space.getId()));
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

    @Override
    @Transactional
    public ChatSpaceResponse addOrganizationGroups(User user, UUID organizationId, UUID spaceId,
                                                   ChatSpaceOrganizationGroupsRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_ADDING,
                spaceId, request.groupIds().size());

        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // Every group must be a live group of the same organization.
        ensureGroupsOfOrganization(organizationId, request.groupIds());
        // Who reads the space before the groups reach anyone.
        List<UUID> readersBefore = chatSpaceQueryService.findMemberIds(spaceId);
        // Groups assigned already stay as they are.
        int assigned = assignGroups(spaceId, request.groupIds(), user.getId());
        // A space carries at most 50 live groups, the new ones included.
        chatValidator.ensureSpaceOrganizationGroupLimitNotExceeded(spaceId,
                chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(spaceId));
        // The users the groups brought in hear of the space, with its readers.
        List<UUID> gained = selectUsersMissingFrom(chatSpaceQueryService.findMemberIds(spaceId), readersBefore);
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                ChatSpaceChangedEvent.Type.ORGANIZATION_GROUPS_ADDED, organizationId, spaceId, gained));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_ADDED,
                spaceId, assigned, gained.size());
        return chatSpaceMapper.toResponse(user.getId(), chatSpaceQueryService.readsEverySpace(organizationId,
                user.getId()), space);
    }

    @Override
    @Transactional
    public void removeOrganizationGroup(UUID organizationId, UUID spaceId, UUID groupId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_REMOVING,
                spaceId, groupId);

        // The space must be a live space of the organization.
        chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // Who reads the space while the group still reaches its members.
        List<UUID> readersBefore = chatSpaceQueryService.findMemberIds(spaceId);
        // Only a group assigned to the space can be taken off it.
        int removed = chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(spaceId, groupId);
        chatValidator.ensureSpaceOrganizationGroupAssigned(spaceId, groupId, removed > 0);
        // Members who read the space by no other path lose it.
        List<UUID> lost = selectUsersMissingFrom(readersBefore, chatSpaceQueryService.findMemberIds(spaceId));
        // A user who no longer reads the space leaves its voice calls.
        List<ChatChannel> voiceChannels = chatChannelRepository.findBySpaceIdAndType(spaceId, ChatChannelType.VOICE);
        removeLostVoiceReaders(organizationId, voiceChannels);
        // The readers and the users who lost the space hear of it; their open subscriptions are checked again.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_REMOVED, organizationId, spaceId, lost));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_REMOVED,
                spaceId, groupId, lost.size(), voiceChannels.size());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void applyOrganizationGroupMembersChange(OrganizationGroupMembersChangedEvent event) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGE_APPLYING,
                event.organizationId(), event.groupId(), event.addedUserIds().size(), event.removedUserIds().size());

        // The live spaces the group is assigned to.
        List<UUID> spaceIds = chatSpaceQueryService.findSpaceIdsByOrganizationGroup(event.organizationId(),
                event.groupId());
        // In each, who lost it leaves its voice calls, and who gained or lost it hears of it.
        int voiceChannelsChecked = applyGroupMembersChange(event, spaceIds);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGE_APPLIED,
                event.groupId(), spaceIds.size(), voiceChannelsChecked);
    }

    @Override
    @Transactional
    public List<ChatSpaceResponse> orderSpaces(User user, UUID organizationId, ChatSpaceOrderRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_ORDERING,
                organizationId, request.spaceIds().size());

        // The order names every live space of the organization exactly once.
        List<ChatSpace> spaces = chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId);
        chatValidator.ensureLayoutCurrent(organizationId, selectIds(spaces), request.spaceIds());
        // Each space takes the place the order gives it.
        placeSpaces(spaces, request.spaceIds());
        // The readers of every space reload the space list.
        publishSpaceChanges(ChatSpaceChangedEvent.Type.ORDER_CHANGED, organizationId, spaces);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_ORDERED,
                organizationId, spaces.size());
        return chatSpaceQueryService.listSpaces(user, organizationId);
    }

    @Override
    @Transactional
    public ChatSpaceResponse updateLayout(User user, UUID organizationId, UUID spaceId,
                                          ChatSpaceLayoutRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_LAYOUT_UPDATING,
                spaceId, request.channelIds().size(), request.groups().size());

        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // The layout names every live group of the space exactly once.
        List<ChatSpaceGroup> groups = chatSpaceGroupRepository.findBySpaceIdOrderByPositionAscIdAsc(spaceId);
        List<UUID> groupOrder = selectLayoutGroupIds(request);
        chatValidator.ensureLayoutCurrent(spaceId, selectIds(groups), groupOrder);
        // It names every live channel of the space exactly once, on top or in a group.
        List<ChatChannel> channels = chatChannelRepository.findBySpaceId(spaceId);
        chatValidator.ensureLayoutCurrent(spaceId, selectIds(channels), selectLayoutChannelIds(request));
        // Groups and channels take the places the layout gives them.
        placeGroups(groups, groupOrder);
        placeChannels(channels, request);
        // The space's readers reload its groups and channels.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.LAYOUT_CHANGED,
                organizationId, spaceId, List.of()));

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_LAYOUT_UPDATED,
                spaceId, channels.size());
        return chatSpaceMapper.toResponse(user.getId(), chatSpaceQueryService.readsEverySpace(organizationId,
                user.getId()), space);
    }

    /** The IDs of the given spaces, groups or channels, in their order. */
    private static List<UUID> selectIds(List<? extends SoftDeleteBaseEntity> entities) {
        List<UUID> ids = new ArrayList<>();
        for (SoftDeleteBaseEntity entity : entities) {
            ids.add(entity.getId());
        }
        return ids;
    }

    /** The groups a layout names, in its order. */
    private static List<UUID> selectLayoutGroupIds(ChatSpaceLayoutRequest request) {
        List<UUID> groupIds = new ArrayList<>();
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            groupIds.add(group.spaceGroupId());
        }
        return groupIds;
    }

    /** Every channel a layout names, the ungrouped ones first. */
    private static List<UUID> selectLayoutChannelIds(ChatSpaceLayoutRequest request) {
        List<UUID> channelIds = new ArrayList<>(request.channelIds());
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            channelIds.addAll(group.channelIds());
        }
        return channelIds;
    }

    /** Gives each space its index in the order as its position. */
    private void placeSpaces(List<ChatSpace> spaces, List<UUID> orderedIds) {
        for (ChatSpace space : spaces) {
            space.setPosition(orderedIds.indexOf(space.getId()));
        }
        chatSpaceRepository.saveAllAndFlush(spaces);
    }

    /** Gives each group its index in the layout as its position. */
    private void placeGroups(List<ChatSpaceGroup> groups, List<UUID> orderedIds) {
        for (ChatSpaceGroup group : groups) {
            group.setPosition(orderedIds.indexOf(group.getId()));
        }
        chatSpaceGroupRepository.saveAll(groups);
    }

    /** Puts each channel in the group the layout lists it under, or none, at its index there. */
    private void placeChannels(List<ChatChannel> channels, ChatSpaceLayoutRequest request) {
        Map<UUID, ChatChannel> channelsById = new HashMap<>();
        for (ChatChannel channel : channels) {
            channelsById.put(channel.getId(), channel);
        }
        for (int index = 0; index < request.channelIds().size(); index++) {
            ChatChannel channel = channelsById.get(request.channelIds().get(index));
            channel.setSpaceGroupId(null);
            channel.setPosition(index);
        }
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            for (int index = 0; index < group.channelIds().size(); index++) {
                ChatChannel channel = channelsById.get(group.channelIds().get(index));
                channel.setSpaceGroupId(group.spaceGroupId());
                channel.setPosition(index);
            }
        }
        chatChannelRepository.saveAll(channels);
    }

    /** Publishes one change per space, so the readers of each hear of it. */
    private void publishSpaceChanges(ChatSpaceChangedEvent.Type type, UUID organizationId, List<ChatSpace> spaces) {
        for (ChatSpace space : spaces) {
            applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(type, organizationId, space.getId(),
                    List.of()));
        }
    }

    /** The groups a create request assigns; none when it names no groups. */
    private static List<UUID> selectRequestedGroups(ChatSpaceCreateRequest request) {
        if (request.groupIds() == null) {
            return List.of();
        }
        return request.groupIds();
    }

    /**
     * For each space, compares the users who joined or left the group with the
     * space's readers now: a joined user who reads it gained it, a user who
     * left and reads it by no other path lost it. Lost readers leave the
     * space's voice calls; a space where nobody gained or lost tells nobody.
     * Returns how many voice channels were checked.
     */
    private int applyGroupMembersChange(OrganizationGroupMembersChangedEvent event, List<UUID> spaceIds) {
        int voiceChannelsChecked = 0;
        for (UUID spaceId : spaceIds) {
            Set<UUID> readers = new HashSet<>(chatSpaceQueryService.findMemberIds(spaceId));
            List<UUID> concerned = new ArrayList<>();
            for (UUID userId : event.addedUserIds()) {
                if (readers.contains(userId)) {
                    concerned.add(userId);
                }
            }
            int gained = concerned.size();
            for (UUID userId : event.removedUserIds()) {
                if (!readers.contains(userId)) {
                    concerned.add(userId);
                }
            }
            if (concerned.size() > gained) {
                List<ChatChannel> voiceChannels =
                        chatChannelRepository.findBySpaceIdAndType(spaceId, ChatChannelType.VOICE);
                for (ChatChannel voiceChannel : voiceChannels) {
                    chatVoiceService.removeLostReaders(event.organizationId(), voiceChannel.getId());
                }
                voiceChannelsChecked = voiceChannelsChecked + voiceChannels.size();
            }
            if (!concerned.isEmpty()) {
                applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                        ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_MEMBERS_CHANGED, event.organizationId(),
                        spaceId, concerned));
            }
        }
        return voiceChannelsChecked;
    }

    /** Loads each group, which refuses one that is missing, deleted or of another organization. */
    private void ensureGroupsOfOrganization(UUID organizationId, List<UUID> groupIds) {
        for (UUID groupId : groupIds) {
            organizationGroupQueryService.getGroupEntity(organizationId, groupId);
        }
    }

    /** Assigns each group to the space unless assigned already; returns how many were newly assigned. */
    private int assignGroups(UUID spaceId, List<UUID> groupIds, UUID assignedById) {
        int assigned = 0;
        for (UUID groupId : new LinkedHashSet<>(groupIds)) {
            assigned = assigned + chatSpaceOrganizationGroupRepository.insertIfAbsent(spaceId, groupId, assignedById);
        }
        return assigned;
    }

    /** The users of one reader list who are not on the other, in the first list's order. */
    private static List<UUID> selectUsersMissingFrom(List<UUID> readers, List<UUID> otherReaders) {
        Set<UUID> others = new HashSet<>(otherReaders);
        List<UUID> missing = new ArrayList<>();
        for (UUID readerId : readers) {
            if (!others.contains(readerId)) {
                missing.add(readerId);
            }
        }
        return missing;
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
