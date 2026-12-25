package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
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
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceMember;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.apps.chat.validator.ChatSpaceValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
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
                                        ChatChannelMembersRequest request) {
        // Record which space gets members and how many users were asked for; the log context says who asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_MEMBERS_ADDING,
                spaceId, request.userIds().size());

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
