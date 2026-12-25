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
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceLayoutRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrderRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrganizationGroupsRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceLayoutResponse;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.entity.ChatSpaceMember;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.apps.chat.validator.ChatSpaceValidator;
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
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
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
 * Creating a space locks the organization row before it counts the
 * spaces, so two creates at the limit never both pass. Deleting a space
 * locks the space row before it checks for channels, the lock a channel
 * create into the space takes too, so no channel is left in a deleted
 * space. Every write other than the default space publishes a space change
 * after commit, which tells the space's readers, the users it concerns and
 * the online owners and admins.
 * Every write that changes who reads a space takes the space-row lock
 * first, as the repository's lock explains. A group write names only the
 * users whose reading it changed, not one who still reads it another way.
 * A change of an assigned group's members is applied after it committed, in
 * a transaction of its own, so a failure in Chat never undoes the group
 * change.
 *
 * The space order and a space's layout are shared by everyone, so a write must name every live item it
 * arranges, each with the version the client read; one built from an old list or an old copy of an item
 * is refused. Such writes wait on a row lock, so each checks the last.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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
    private final ChatSpaceAccessHelper chatSpaceAccessHelper;
    private final ChatSpaceMapper chatSpaceMapper;
    private final ChatSpaceValidator chatSpaceValidator;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessValidator appAccessValidator;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public UUID findOrCreateDefaultSpace(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DEFAULT_SPACE_FINDING,
                organizationId);

        // An organization that has a live space keeps using its first one.
        Optional<ChatSpace> firstSpace =
                chatSpaceRepository.findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(organizationId);

        // Otherwise it gets the space every organization starts with.
        UUID spaceId = selectOrCreateDefaultSpace(organizationId, firstSpace);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DEFAULT_SPACE_FOUND,
                organizationId, spaceId);
        return spaceId;
    }

    @Override
    @Transactional
    public ChatSpaceResponse createSpace(User user, UUID organizationId, ChatSpaceCreateRequest request) {
        // Record the start with how many people were asked for; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_CREATING,
                request.memberIds().size());

        // The organization is locked first, so two creates count its spaces one after the other.
        organizationQueryService.lockOrganization(organizationId);
        // The organization's live spaces, in its order.
        List<ChatSpace> spaces = chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId);
        // An organization stays within its space limit.
        chatSpaceValidator.ensureSpaceLimitNotReached(spaces.size());
        // The membership status of each requested user who belongs to the organization.
        Map<UUID, OrganizationMemberStatus> memberStatuses = organizationMemberQueryService.findStatusesByUserIds(
                organizationId, request.memberIds());
        // Every requested user is an active member of the organization.
        chatSpaceValidator.ensureSpaceMembersActive(request.memberIds(), memberStatuses);
        // Every requested user may open Chat.
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.CHAT, request.memberIds());
        // The new space goes last in the organization's order.
        int position = selectPositionAfterTheLastSpace(spaces);
        // The space is mapped from the request, then placed last and credited to the caller.
        ChatSpace newSpace = chatSpaceMapper.toEntity(organizationId, request);
        newSpace.setPosition(position);
        newSpace.setCreatedBy(user.getId());
        ChatSpace space = chatSpaceRepository.save(newSpace);
        // The creator is always named, then the requested users, each once.
        List<UUID> peopleToName = buildPeopleToName(user.getId(), request.memberIds());
        // The named people read the new space from now on.
        chatSpaceMemberRepository.saveAllAndFlush(buildSpaceMembers(space.getId(), peopleToName));
        // The requested organization groups, each a live group of the organization, at most 50.
        assignRequestedGroups(organizationId, space.getId(), user.getId(), request.groupIds());
        // The new space's readers and the online owners and admins hear of it.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.CREATED,
                organizationId, space.getId(), peopleToName));

        // An owner or admin reads every space, which the response tells the client.
        boolean creatorIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)
                .contains(user.getId());
        // The creator gets the new space as the space list shows it.
        ChatSpaceResponse createdSpace = chatSpaceMapper.toResponse(user.getId(), creatorIsOwnerOrAdmin, space);
        // Record the new space and its place in the order, the business event of this create.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_CREATED,
                space.getId(), space.getPosition());
        return createdSpace;
    }

    @Override
    @Transactional
    public ChatSpaceResponse updateSpace(User user, UUID organizationId, UUID spaceId,
                                         ChatSpaceUpdateRequest request) {
        // Record which space is renamed; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_UPDATING, spaceId);

        // The space row is locked first, so a second update based on the same version waits and then sees the raised
        // version.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // An update based on an older version would overwrite another admin's newer name.
        chatSpaceValidator.ensureSpaceVersionCurrent(space, request.version());
        // The space takes the new name.
        chatSpaceMapper.updateEntity(space, request);
        // The new name is stored and the version raised, so the response carries the version for the next update.
        ChatSpace renamedSpace = chatSpaceRepository.saveAndFlush(space);
        // Its readers see the new name.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.UPDATED,
                organizationId, spaceId, List.of()));
        // An owner or admin reads every space, which the response tells the client.
        boolean callerIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)
                .contains(user.getId());
        // The caller gets the renamed space as the space list shows it.
        ChatSpaceResponse updatedSpace = chatSpaceMapper.toResponse(user.getId(), callerIsOwnerOrAdmin,
                renamedSpace);

        // Record the rename, the business event of this update.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_UPDATED, spaceId);
        return updatedSpace;
    }

    @Override
    @Transactional
    public void deleteSpace(UUID organizationId, UUID spaceId) {
        // Record which space is deleted; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_DELETING, spaceId);

        // The space row is locked first, so a channel create into it waits or is seen by the check below.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // Whether a live channel is still in the space.
        boolean spaceHoldsChannels = chatChannelRepository.existsBySpaceId(spaceId);
        // A space with live channels would hide them from everyone but owners and admins.
        chatSpaceValidator.ensureSpaceEmpty(spaceId, spaceHoldsChannels);
        // A deleted space has no readers, so the ones it has now are noted before it goes.
        List<UUID> readersOfTheSpace = chatSpaceQueryService.findMemberIds(spaceId);
        // The space is deleted.
        chatSpaceRepository.delete(space);
        // The readers it had and the online owners and admins drop it from their space list.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.DELETED,
                organizationId, spaceId, readersOfTheSpace));

        // Record the delete and how many readers lost the space, the business event of this delete.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_DELETED, spaceId,
                readersOfTheSpace.size());
    }

    @Override
    @Transactional
    public ChatSpaceResponse addMembers(User user, UUID organizationId, UUID spaceId,
                                        ChatSpaceMembersRequest request) {
        // Record which space gets members and how many users were asked for; the log context says who asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBERS_ADDING,
                spaceId, request.userIds().size());

        // The space row is locked first, so a concurrent removal compares the readers only after this one commits.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // The membership status of each requested user who belongs to the organization.
        Map<UUID, OrganizationMemberStatus> memberStatuses = organizationMemberQueryService.findStatusesByUserIds(
                organizationId, request.userIds());
        // Every requested user is an active member of the organization, agents included.
        chatSpaceValidator.ensureSpaceMembersActive(request.userIds(), memberStatuses);
        // Every requested user may open Chat.
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.CHAT, request.userIds());
        // The users are named in one statement; users named already stay as they are and are not counted.
        int newlyNamed = chatSpaceMemberRepository.insertMembersIfAbsent(spaceId, request.userIds());
        // The space's readers, the requested users among them, and the online owners and admins hear of it.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.MEMBERS_ADDED,
                organizationId, spaceId, request.userIds()));
        // An owner or admin reads every space, which the response tells the client.
        boolean callerIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)
                .contains(user.getId());
        // The caller gets the space as the space list shows it.
        ChatSpaceResponse spaceWithItsMembers = chatSpaceMapper.toResponse(user.getId(), callerIsOwnerOrAdmin,
                space);

        // Record how many users were newly named, the business event of this write.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBERS_ADDED,
                spaceId, newlyNamed);
        return spaceWithItsMembers;
    }

    @Override
    @Transactional
    public void removeMember(User user, UUID organizationId, UUID spaceId, UUID userId) {
        // Record which user is taken off which space; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBER_REMOVING,
                spaceId, userId);

        // The space row is locked first, so a concurrent group removal sees this removal and this one sees it.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // A space the caller does not see is reported as missing, before any permission check.
        chatSpaceQueryService.verifySpaceAccess(organizationId, user.getId(), spaceId);
        // An owner or admin decides who reads a space.
        boolean callerIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)
                .contains(user.getId());
        // Owners and admins take anyone off the list, everyone else only themselves.
        chatSpaceValidator.ensureCanRemoveSpaceMember(spaceId, user.getId(), callerIsOwnerOrAdmin, userId);
        // The user is taken off the list; a user reached through an organization group keeps reading the space.
        int removedRows = chatSpaceMemberRepository.deleteBySpaceIdAndUserId(spaceId, userId);
        // The readers and the removed user hear of it; the removed user's open subscriptions are checked again.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                ChatSpaceChangedEvent.Type.MEMBERS_REMOVED, organizationId, spaceId, List.of(userId)));

        // Record the removal and whether the user was on the list, the business event of this write.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBER_REMOVED,
                spaceId, userId, removedRows);
    }

    @Override
    @Transactional
    public ChatSpaceResponse addOrganizationGroups(User user, UUID organizationId, UUID spaceId,
                                                   ChatSpaceOrganizationGroupsRequest request) {
        // Record which space gets groups and how many were asked for; the log context says who asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_ADDING, spaceId, request.groupIds().size());

        // The space row is locked first, so a concurrent assign counts the groups only after this one commits.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // The requested groups that are live groups of the same organization.
        List<UUID> liveGroups = organizationGroupQueryService.findLiveGroupIds(organizationId, request.groupIds());
        // Every requested group must be one of them.
        chatSpaceValidator.ensureSpaceOrganizationGroupsLive(request.groupIds(), liveGroups);
        // Who reads the space before the groups reach anyone.
        List<UUID> readersBefore = chatSpaceQueryService.findMemberIds(spaceId);
        // The groups are assigned in one statement; groups assigned already stay as they are.
        int newlyAssigned = chatSpaceOrganizationGroupRepository.insertGroupsIfAbsent(spaceId, request.groupIds(),
                user.getId());
        // The space's live groups, the new ones included, counted under the space-row lock taken above.
        int groupsOnTheSpace = chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(spaceId);
        // A space carries at most 50 live groups; a refusal rolls the assignment back.
        chatSpaceValidator.ensureSpaceOrganizationGroupLimitNotExceeded(spaceId, groupsOnTheSpace);
        // Who reads the space now that the groups reach their members.
        List<UUID> readersAfter = chatSpaceQueryService.findMemberIds(spaceId);
        // The users the groups brought in are the readers now who did not read the space before.
        List<UUID> usersWhoGainedTheSpace = selectReadersMissingFrom(readersAfter, readersBefore);
        // They hear of the space, with its readers and the online owners and admins.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                ChatSpaceChangedEvent.Type.ORGANIZATION_GROUPS_ADDED, organizationId, spaceId,
                usersWhoGainedTheSpace));
        // An owner or admin reads every space, which the response tells the client.
        boolean callerIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId)
                .contains(user.getId());
        // The caller gets the space as the space list shows it.
        ChatSpaceResponse spaceWithItsGroups = chatSpaceMapper.toResponse(user.getId(), callerIsOwnerOrAdmin,
                space);

        // Record how many groups were newly assigned and how many users gained the space, the business event.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_ADDED,
                spaceId, newlyAssigned, usersWhoGainedTheSpace.size());
        return spaceWithItsGroups;
    }

    @Override
    @Transactional
    public void removeOrganizationGroup(UUID organizationId, UUID spaceId, UUID groupId) {
        // Record which group is taken off which space; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_REMOVING, spaceId, groupId);

        // The space row is locked first, so the readers below already reflect any removal that committed before.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // The space must be a live space of the organization.
        chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // Who reads the space while the group still reaches its members.
        List<UUID> readersBefore = chatSpaceQueryService.findMemberIds(spaceId);
        // The group is taken off the space.
        int removedAssignments = chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(spaceId, groupId);
        // Only a group assigned to the space can be taken off it.
        chatSpaceValidator.ensureSpaceOrganizationGroupAssigned(spaceId, groupId, removedAssignments);
        // Who reads the space now that the group no longer reaches its members.
        List<UUID> readersAfter = chatSpaceQueryService.findMemberIds(spaceId);
        // Members who read the space by no other path lose it; their voice seats go at the next reconciliation.
        List<UUID> usersWhoLostTheSpace = selectReadersMissingFrom(readersBefore, readersAfter);
        // The readers and the users who lost the space hear of it; their open subscriptions are checked again.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_REMOVED, organizationId, spaceId,
                usersWhoLostTheSpace));

        // Record the unassignment and how many users lost the space, the business event of this write.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_REMOVED,
                spaceId, groupId, usersWhoLostTheSpace.size());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void applyOrganizationGroupMembersChange(OrganizationGroupMembersChangedEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGE_APPLYING, event.groupId(),
                event.addedUserIds().size(), event.removedUserIds().size());

        // The live spaces the group is assigned to, also once it is deleted.
        List<UUID> spacesOfTheGroup = chatSpaceQueryService.findSpaceIdsByOrganizationGroup(event.organizationId(),
                event.groupId());
        // Their rows are locked before the readers are read, so a member write in a space runs before or after
        // this comparison and the user who lost the space is told by one of them.
        lockSpacesOfTheGroup(event.organizationId(), spacesOfTheGroup);
        // In each, who gained or lost the space hears of it.
        int spacesTold = publishGroupMembersChanges(event, spacesOfTheGroup);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGE_APPLIED, event.groupId(),
                spacesOfTheGroup.size(), spacesTold);
    }

    /**
     * Locks the rows of the spaces a group is assigned to, in one statement,
     * so a member write in one of them waits for the reader comparison.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param organizationId   ID of the organization
     * @param spacesOfTheGroup the live spaces the group is assigned to, possibly none
     */
    private void lockSpacesOfTheGroup(UUID organizationId, List<UUID> spacesOfTheGroup) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_SPACES_LOCKING,
                spacesOfTheGroup.size());
        // A group assigned to no space locks nothing.
        if (!spacesOfTheGroup.isEmpty()) {
            chatSpaceRepository.findByIdInAndOrganizationIdForUpdate(spacesOfTheGroup, organizationId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_SPACES_LOCKED,
                spacesOfTheGroup.size());
    }

    @Override
    @Transactional
    public List<ChatSpaceResponse> orderSpaces(User user, UUID organizationId, ChatSpaceOrderRequest request) {
        // Record how many spaces the order names; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_ORDERING,
                request.spaces().size());

        // Orders of one organization wait for each other here, so each one checks the order the one before left.
        List<ChatSpace> spaces = chatSpaceRepository.findByOrganizationIdForUpdate(organizationId);
        // The spaces the order names, in its order.
        List<UUID> spaceOrder = selectSpacesInTheOrder(request);
        // The order names every live space of the organization exactly once.
        chatSpaceValidator.ensureLayoutCurrent(selectArrangedItems(spaces), spaceOrder);
        // Each space is named with its stored version, so no newer change of a space is overwritten.
        ensureSpaceVersionsCurrent(spaces, request);
        // Each space takes the place the order gives it; the flush raises the versions the answer carries.
        chatSpaceRepository.saveAllAndFlush(buildSpacesInOrder(spaces, spaceOrder));
        // The readers of every space reload the space list.
        publishOrderChanged(organizationId, spaces);
        // The answer is the organization's space list as the caller sees it, in the new order.
        List<ChatSpaceResponse> spaceList = chatSpaceQueryService.listSpaces(user, organizationId);

        // Record the new order, the business event of this write.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_ORDERED, spaces.size());
        return spaceList;
    }

    @Override
    @Transactional
    public ChatSpaceLayoutResponse updateLayout(User user, UUID organizationId, UUID spaceId,
                                                ChatSpaceLayoutRequest request) {
        // Record which space is arranged; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_LAYOUT_UPDATING,
                spaceId, request.channels().size(), request.groups().size());

        // The space row is locked first, so layout saves and group creates in it see what the last one left.
        // The lock leaves the space's version alone: a layout does not change the space itself.
        chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId, organizationId);
        // The space must be a live space of the organization.
        ChatSpace space = chatSpaceQueryService.getEntityById(organizationId, spaceId);
        // The space's live groups and channels as they stand now.
        List<ChatSpaceGroup> groups = chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(List.of(spaceId));
        List<ChatChannel> channels = chatChannelRepository.findBySpaceId(spaceId);
        // The groups the layout names, in its order.
        List<UUID> groupOrder = selectGroupsInTheLayout(request);
        // The layout names every live group of the space exactly once.
        chatSpaceValidator.ensureLayoutCurrent(selectArrangedItems(groups), groupOrder);
        // It names every live channel of the space exactly once, on top or in a group.
        chatSpaceValidator.ensureLayoutCurrent(selectArrangedItems(channels), selectChannelsInTheLayout(request));
        // Each group is named with its stored version, so no newer change of one is overwritten.
        ensureGroupVersionsCurrent(groups, request);
        // So is each channel.
        ensureChannelVersionsCurrent(channels, request);
        // Groups take the places the layout gives them; the flush raises the versions the answer carries.
        chatSpaceGroupRepository.saveAllAndFlush(buildGroupsInOrder(groups, groupOrder));
        // Channels take theirs, on top or in a group, and the flush raises their versions too.
        chatChannelRepository.saveAllAndFlush(buildChannelsInTheLayout(channels, request));
        // The space's readers reload its groups and channels.
        applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.LAYOUT_CHANGED,
                organizationId, spaceId, List.of()));
        // An owner or admin reads every space, which the response tells the client.
        boolean callerIsOwnerOrAdmin = chatSpaceAccessHelper.findOwnersAndAdmins(organizationId).contains(user.getId());
        // The caller gets the space as the space list shows it, with the new versions of its groups and channels.
        ChatSpaceLayoutResponse arrangedSpace = chatSpaceMapper.toLayoutResponse(
                chatSpaceMapper.toResponse(user.getId(), callerIsOwnerOrAdmin, space), channels);

        // Record the saved layout, the business event of this write.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_LAYOUT_UPDATED,
                spaceId, channels.size());
        return arrangedSpace;
    }

    /**
     * The live spaces, groups or channels, for the check that an arrangement names each once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     */
    private List<UUID> selectArrangedItems(List<? extends SoftDeleteBaseEntity> items) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_ITEMS_SELECTING,
                items.size());
        List<UUID> arrangedItems = new ArrayList<>();
        // Every item is noted in its stored order.
        for (SoftDeleteBaseEntity item : items) {
            arrangedItems.add(item.getId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_ITEMS_SELECTED,
                arrangedItems.size());
        return arrangedItems;
    }

    /**
     * The groups a layout names, in the order it gives them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     */
    private List<UUID> selectGroupsInTheLayout(ChatSpaceLayoutRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_GROUPS_SELECTING,
                request.groups().size());
        List<UUID> groupOrder = new ArrayList<>();
        // Every group of the layout is noted in its order.
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            groupOrder.add(group.spaceGroupId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_GROUPS_SELECTED,
                groupOrder.size());
        return groupOrder;
    }

    /**
     * Every channel a layout names: the ungrouped ones first, then those of each group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     */
    private List<UUID> selectChannelsInTheLayout(ChatSpaceLayoutRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_CHANNELS_SELECTING,
                request.channels().size(), request.groups().size());
        List<UUID> channelsInTheLayout = new ArrayList<>();
        // The ungrouped channels come first.
        for (ChatSpaceLayoutRequest.Channel channel : request.channels()) {
            channelsInTheLayout.add(channel.channelId());
        }
        // The channels of every group follow, group by group.
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            // Every channel of the group is noted in its order.
            for (ChatSpaceLayoutRequest.Channel channel : group.channels()) {
                channelsInTheLayout.add(channel.channelId());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_CHANNELS_SELECTED,
                channelsInTheLayout.size());
        return channelsInTheLayout;
    }

    /**
     * The spaces an order names, in the order it gives them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private List<UUID> selectSpacesInTheOrder(ChatSpaceOrderRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ORDER_SPACES_SELECTING,
                request.spaces().size());
        List<UUID> spaceOrder = new ArrayList<>();
        // Every space of the order is noted in its order.
        for (ChatSpaceOrderRequest.Space space : request.spaces()) {
            spaceOrder.add(space.spaceId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ORDER_SPACES_SELECTED,
                spaceOrder.size());
        return spaceOrder;
    }

    /**
     * Refuses an order that names a space with a version other than its stored one. The order names
     * every live space by then, so each stored space has a version in it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private void ensureSpaceVersionsCurrent(List<ChatSpace> spaces, ChatSpaceOrderRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_VERSIONS_CHECKING,
                spaces.size());
        Map<UUID, Long> readVersions = new HashMap<>();
        // Every space of the order is found by its ID.
        for (ChatSpaceOrderRequest.Space space : request.spaces()) {
            readVersions.put(space.spaceId(), space.version());
        }
        // Every stored space is checked against the version the order names.
        for (ChatSpace space : spaces) {
            chatSpaceValidator.ensureArrangedVersionCurrent(space.getId(), space.getVersion(),
                    readVersions.get(space.getId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_VERSIONS_CHECKED,
                spaces.size());
    }

    /**
     * Refuses a layout that names a group with a version other than its stored one. The layout names
     * every live group by then, so each stored group has a version in it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private void ensureGroupVersionsCurrent(List<ChatSpaceGroup> groups, ChatSpaceLayoutRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_VERSIONS_CHECKING,
                groups.size());
        Map<UUID, Long> readVersions = new HashMap<>();
        // Every group of the layout is found by its ID.
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            readVersions.put(group.spaceGroupId(), group.version());
        }
        // Every stored group is checked against the version the layout names.
        for (ChatSpaceGroup group : groups) {
            chatSpaceValidator.ensureArrangedVersionCurrent(group.getId(), group.getVersion(),
                    readVersions.get(group.getId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_VERSIONS_CHECKED,
                groups.size());
    }

    /**
     * Refuses a layout that names a channel, on top or in a group, with a version other than its stored
     * one. The layout names every live channel by then, so each stored channel has a version in it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private void ensureChannelVersionsCurrent(List<ChatChannel> channels, ChatSpaceLayoutRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_VERSIONS_CHECKING,
                channels.size());
        Map<UUID, Long> readVersions = new HashMap<>();
        // Every ungrouped channel of the layout is found by its ID.
        for (ChatSpaceLayoutRequest.Channel channel : request.channels()) {
            readVersions.put(channel.channelId(), channel.version());
        }
        // So is every channel of every group.
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            // Every channel of the group is found by its ID.
            for (ChatSpaceLayoutRequest.Channel channel : group.channels()) {
                readVersions.put(channel.channelId(), channel.version());
            }
        }
        // Every stored channel is checked against the version the layout names.
        for (ChatChannel channel : channels) {
            chatSpaceValidator.ensureArrangedVersionCurrent(channel.getId(), channel.getVersion(),
                    readVersions.get(channel.getId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_ARRANGED_VERSIONS_CHECKED,
                channels.size());
    }

    /**
     * The spaces, each with its index in the new order as its position.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     */
    private List<ChatSpace> buildSpacesInOrder(List<ChatSpace> spaces, List<UUID> spaceOrder) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_IN_ORDER_BUILDING,
                spaces.size());
        // Every space takes the index the order gives it.
        for (ChatSpace space : spaces) {
            space.setPosition(spaceOrder.indexOf(space.getId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_IN_ORDER_BUILT,
                spaces.size());
        return spaces;
    }

    /**
     * The groups of a space, each with its index in the layout as its position.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     */
    private List<ChatSpaceGroup> buildGroupsInOrder(List<ChatSpaceGroup> groups, List<UUID> groupOrder) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_GROUPS_BUILDING,
                groups.size());
        // Every group takes the index the layout gives it.
        for (ChatSpaceGroup group : groups) {
            group.setPosition(groupOrder.indexOf(group.getId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_GROUPS_BUILT,
                groups.size());
        return groups;
    }

    /**
     * The channels of a space, each in the group the layout lists it under, or none, at its index there.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     */
    private List<ChatChannel> buildChannelsInTheLayout(List<ChatChannel> channels, ChatSpaceLayoutRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_CHANNELS_BUILDING,
                channels.size(), request.groups().size());
        Map<UUID, ChatChannel> channelsOfTheSpace = new HashMap<>();
        // Every channel of the space can be found by its ID.
        for (ChatChannel channel : channels) {
            channelsOfTheSpace.put(channel.getId(), channel);
        }
        // Every ungrouped channel leaves its group and takes its index among the ungrouped ones.
        for (int index = 0; index < request.channels().size(); index++) {
            ChatChannel channel = channelsOfTheSpace.get(request.channels().get(index).channelId());
            channel.setSpaceGroupId(null);
            channel.setPosition(index);
        }
        // Every group of the layout is gone through in its order.
        for (ChatSpaceLayoutRequest.Group group : request.groups()) {
            // Every channel listed under the group joins it and takes its index there.
            for (int index = 0; index < group.channels().size(); index++) {
                ChatChannel channel = channelsOfTheSpace.get(group.channels().get(index).channelId());
                channel.setSpaceGroupId(group.spaceGroupId());
                channel.setPosition(index);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_LAYOUT_CHANNELS_BUILT,
                channels.size());
        return channels;
    }

    /**
     * Tells the readers of every space that the order changed, one change per space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     */
    private void publishOrderChanged(UUID organizationId, List<ChatSpace> spaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_ORDER_PUBLISHING,
                spaces.size());
        // Every space gets its own change, so its readers hear of it.
        for (ChatSpace space : spaces) {
            applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.ORDER_CHANGED,
                    organizationId, space.getId(), List.of()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_ORDER_PUBLISHED,
                spaces.size());
    }

    /**
     * Assigns the organization groups a create request names to the new
     * space. Each must be a live group of the same organization, and the
     * space carries at most 50. The space is not committed yet, so no other
     * request can assign groups to it and the count needs no lock. A request
     * that names no groups assigns none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APP_NOT_001 for a group that is
     *         missing, deleted or of another organization
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED for more than 50 groups
     */
    private void assignRequestedGroups(UUID organizationId, UUID spaceId, UUID creatorId, List<UUID> groupIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_REQUESTED_GROUPS_ASSIGNING, spaceId, groupIds);
        // No groups requested: the space is read by its named people only, and nothing is assigned.
        if (groupIds.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    ChatServiceLogConstant.CHAT_SPACE_REQUESTED_GROUPS_ASSIGNED, spaceId, 0);
            return;
        }
        chatSpaceValidator.ensureSpaceOrganizationGroupsLive(groupIds,
                organizationGroupQueryService.findLiveGroupIds(organizationId, groupIds));
        int assigned = chatSpaceOrganizationGroupRepository.insertGroupsIfAbsent(spaceId, groupIds, creatorId);
        chatSpaceValidator.ensureSpaceOrganizationGroupLimitNotExceeded(spaceId,
                chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(spaceId));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_REQUESTED_GROUPS_ASSIGNED, spaceId, assigned);
    }

    /**
     * Tells each space of a group whose members changed who gained or lost
     * it, compared with the space's readers now: a user who joined the group
     * and reads the space gained it, a user who left and reads it by no other
     * path lost it. A space where nobody gained or lost tells nobody. A lost
     * reader still in a voice call is disconnected by the next voice
     * reconciliation round.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return how many spaces were told
     */
    private int publishGroupMembersChanges(OrganizationGroupMembersChangedEvent event, List<UUID> spaceIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGES_PUBLISHING, event.groupId(), spaceIds.size());
        int spacesTold = 0;
        // Every space of the group compares the changed users with its readers now.
        for (UUID spaceId : spaceIds) {
            Set<UUID> readers = new HashSet<>(chatSpaceQueryService.findMemberIds(spaceId));
            List<UUID> concerned = new ArrayList<>();
            // A user who joined the group and reads the space gained it.
            for (UUID userId : event.addedUserIds()) {
                // Only a joined user who reads the space now is told.
                if (readers.contains(userId)) {
                    concerned.add(userId);
                }
            }
            // A user who left the group and reads the space by no other path lost it.
            for (UUID userId : event.removedUserIds()) {
                // Only a user who left and no longer reads the space is told.
                if (!readers.contains(userId)) {
                    concerned.add(userId);
                }
            }
            // Somebody gained or lost the space, so its readers are told; a space where nobody did tells nobody.
            if (!concerned.isEmpty()) {
                applicationEventPublisher.publishEvent(new ChatSpaceChangedEvent(
                        ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_MEMBERS_CHANGED, event.organizationId(),
                        spaceId, concerned));
                spacesTold = spacesTold + 1;
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                ChatServiceLogConstant.CHAT_SPACE_GROUP_MEMBERS_CHANGES_PUBLISHED, event.groupId(), spacesTold);
        return spacesTold;
    }

    /**
     * The readers of one list who are not on the other, in the first list's
     * order: the users a group change brought in or cut off, so a user who
     * still reads the space by name or through another group is left out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<UUID> selectReadersMissingFrom(List<UUID> readers, List<UUID> otherReaders) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READER_CHANGES_SELECTING,
                readers.size(), otherReaders.size());
        Set<UUID> readersOnTheOtherList = new HashSet<>(otherReaders);
        List<UUID> missing = new ArrayList<>();
        // Every reader of the first list is looked at, in its order.
        for (UUID readerId : readers) {
            // A reader the other list does not hold changed sides.
            if (!readersOnTheOtherList.contains(readerId)) {
                missing.add(readerId);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READER_CHANGES_SELECTED,
                missing.size());
        return missing;
    }

    /**
     * The position after the last live space, or the top for an organization
     * without one, so a new space goes last in the order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private int selectPositionAfterTheLastSpace(List<ChatSpace> spaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_POSITION_SELECTING,
                spaces.size());
        // Without a live space the new one takes the top position.
        int position = 0;
        // The spaces come in their order, so the last one holds the highest position.
        if (!spaces.isEmpty()) {
            position = spaces.getLast().getPosition() + 1;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_POSITION_SELECTED,
                position);
        return position;
    }

    /**
     * The people named on a new space: the creator first, then the requested
     * users, each once even when the creator is among them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<UUID> buildPeopleToName(UUID creatorId, List<UUID> requestedMembers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_PEOPLE_BUILDING,
                requestedMembers.size());
        // A set in insertion order keeps the creator first and drops a second mention of anyone.
        Set<UUID> peopleToName = new LinkedHashSet<>();
        // The creator is always named, so they never lose sight of the space they made.
        peopleToName.add(creatorId);
        // Then the requested users, in the order asked.
        peopleToName.addAll(requestedMembers);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_PEOPLE_BUILT,
                peopleToName.size());
        return new ArrayList<>(peopleToName);
    }

    /**
     * One member row per person named on a new space; the space is new, so
     * nobody is named on it yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private List<ChatSpaceMember> buildSpaceMembers(UUID spaceId, List<UUID> peopleToName) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBERS_BUILDING,
                spaceId, peopleToName.size());
        List<ChatSpaceMember> members = new ArrayList<>();
        // Every person to name gets a member row of the space.
        for (UUID userId : peopleToName) {
            members.add(ChatSpaceMember.builder()
                    .spaceId(spaceId)
                    .userId(userId)
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBERS_BUILT,
                spaceId, members.size());
        return members;
    }

    /**
     * Picks the organization's first live space, or creates the default one:
     * the organization's name cut to the longest space name, at the top of
     * the order, created by nobody, with the Everyone group assigned when the
     * organization has one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private UUID selectOrCreateDefaultSpace(UUID organizationId, Optional<ChatSpace> firstSpace) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_DEFAULT_SPACE_SELECTING,
                organizationId, firstSpace.isPresent());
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
