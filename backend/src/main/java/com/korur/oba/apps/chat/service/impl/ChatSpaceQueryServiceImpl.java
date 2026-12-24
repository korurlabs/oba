package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.mapper.ChatSpaceMapper;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.validator.ChatValidator;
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
 * Purpose:
 * Implementation of {@link ChatSpaceQueryService}.
 *
 * Bigger picture:
 * Each read is one native query that resolves named members and organization
 * groups together, so chat never reads the access domain's repositories and
 * the group rule is written only in the queries of the chat space
 * repositories.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatSpaceQueryServiceImpl implements ChatSpaceQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceQueryServiceImpl.class);

    private final ChatSpaceRepository chatSpaceRepository;
    private final ChatSpaceGroupRepository chatSpaceGroupRepository;
    private final ChatSpaceMemberRepository chatSpaceMemberRepository;
    private final ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    private final ChatSpaceMapper chatSpaceMapper;
    private final ChatValidator chatValidator;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final LoggingService loggingService;

    @Override
    public boolean isMember(UUID spaceId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READER_CHECKING,
                spaceId, userId);

        // A user reads the space by name or through an assigned organization group.
        boolean reader = chatSpaceMemberRepository.existsReader(spaceId, userId);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READER_CHECKED,
                spaceId, userId, reader);
        return reader;
    }

    @Override
    public Set<UUID> findSpaceIdsByUser(UUID organizationId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_USER_LISTING,
                organizationId, userId);

        // The spaces the user reads, in the organization's order.
        List<UUID> spacesInOrder = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, userId);
        // A set lets a caller ask whether a space is among them; its insertion order keeps the organization's order.
        Set<UUID> spacesTheUserReads = new LinkedHashSet<>(spacesInOrder);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_USER_LISTED,
                organizationId, userId, spacesTheUserReads.size());
        return spacesTheUserReads;
    }

    @Override
    public List<UUID> findMemberIds(UUID spaceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READERS_LISTING,
                spaceId);

        // Named members and the members of assigned organization groups, each once.
        List<UUID> readersOfTheSpace = chatSpaceMemberRepository.findReaderIds(spaceId);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READERS_LISTED,
                spaceId, readersOfTheSpace.size());
        return readersOfTheSpace;
    }

    @Override
    public List<UUID> findSpaceIdsByOrganizationGroup(UUID organizationId, UUID groupId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_GROUP_LISTING,
                organizationId, groupId);

        // The live spaces the live group is assigned to.
        List<UUID> spacesOfTheGroup = chatSpaceOrganizationGroupRepository.findSpaceIdsByOrganizationIdAndGroupId(
                organizationId, groupId);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_GROUP_LISTED,
                organizationId, groupId, spacesOfTheGroup.size());
        return spacesOfTheGroup;
    }

    @Override
    public List<ChatSpaceResponse> listSpaces(User user, UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_LISTING,
                organizationId, user.getId());

        // Owners and admins see every space.
        boolean ownerOrAdmin = readsEverySpace(organizationId, user.getId());
        // The spaces the user reads by name or through an organization group.
        Set<UUID> readSpaceIds = findSpaceIdsByUser(organizationId, user.getId());
        // The organization's spaces in its order, kept to those the user sees.
        List<ChatSpace> visibleSpaces = selectVisibleSpaces(
                chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId), ownerOrAdmin,
                readSpaceIds);
        // One response per space, organization group names only for an owner or admin.
        List<ChatSpaceResponse> responses = chatSpaceMapper.toListResponses(user.getId(), ownerOrAdmin,
                visibleSpaces);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_LISTED,
                organizationId, user.getId(), responses.size());
        return responses;
    }

    @Override
    public ChatSpace getEntityById(UUID organizationId, UUID spaceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_FINDING,
                organizationId, spaceId);

        // A deleted or unknown space, or one of another organization, is reported as missing.
        ChatSpace space = chatSpaceRepository.findByIdAndOrganizationId(spaceId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_SPACE_NOT_FOUND,
                    spaceId, organizationId);
            return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND);
        });

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_FOUND,
                organizationId, spaceId);
        return space;
    }

    @Override
    public ChatSpaceGroup getGroupEntityById(UUID organizationId, UUID spaceGroupId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_FINDING,
                organizationId, spaceGroupId);

        // A deleted or unknown group, or one of another organization, is reported as missing.
        ChatSpaceGroup group = chatSpaceGroupRepository.findByIdAndOrganizationId(spaceGroupId, organizationId)
                .orElseThrow(() -> {
                    loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                            ChatExceptionLogConstant.CHAT_SPACE_GROUP_NOT_FOUND, spaceGroupId, organizationId);
                    return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND);
                });

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_GROUP_FOUND,
                organizationId, spaceGroupId, group.getSpaceId());
        return group;
    }

    @Override
    public ChatSpace verifySpaceAccess(UUID organizationId, UUID userId, UUID spaceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ACCESS_VERIFYING,
                organizationId, userId, spaceId);

        // The space must be a live space of the organization.
        ChatSpace space = getEntityById(organizationId, spaceId);
        // Owners and admins see every space; anyone else must read it.
        boolean sees = readsEverySpace(organizationId, userId) || isMember(spaceId, userId);
        chatValidator.ensureSpaceSeen(spaceId, userId, sees);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_ACCESS_VERIFIED,
                organizationId, userId, spaceId);
        return space;
    }

    @Override
    public boolean readsEverySpace(UUID organizationId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_WIDE_READER_CHECKING,
                organizationId, userId);

        // Only an OWNER or ADMIN of the organization sees every space.
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, userId);
        boolean ownerOrAdmin = member.isPresent() && member.get().getRole().isAtLeast(OrganizationMemberRole.ADMIN);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_WIDE_READER_CHECKED,
                organizationId, userId, ownerOrAdmin);
        return ownerOrAdmin;
    }

    /**
     * Keeps the spaces a user sees: all for an owner or admin, the read ones
     * otherwise, in the order given.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<ChatSpace> selectVisibleSpaces(List<ChatSpace> spaces, boolean ownerOrAdmin,
                                                Set<UUID> readSpaceIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VISIBLE_SPACES_SELECTING,
                spaces.size(), ownerOrAdmin);
        List<ChatSpace> visibleSpaces = new ArrayList<>();
        // Each space is kept when the user sees every space or reads this one.
        for (ChatSpace space : spaces) {
            // Kept for an owner or admin, or for a reader of the space.
            if (ownerOrAdmin || readSpaceIds.contains(space.getId())) {
                visibleSpaces.add(space);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VISIBLE_SPACES_SELECTED,
                spaces.size(), visibleSpaces.size());
        return visibleSpaces;
    }
}
