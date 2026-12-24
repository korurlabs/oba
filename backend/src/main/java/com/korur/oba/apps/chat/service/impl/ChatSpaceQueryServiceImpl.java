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
 * Implementation of the chat space reader reads.
 *
 * Each read is one native query that resolves named members and organization
 * groups together, so the access domain's repositories are never read from
 * chat and the group rule cannot drift between the Java reads and the
 * channel queries that repeat it.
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
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READER_CHECKING,
                spaceId, userId);

        // A user reads the space by name or through an assigned organization group.
        boolean reader = chatSpaceMemberRepository.existsReader(spaceId, userId);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READER_CHECKED,
                spaceId, userId, reader);
        return reader;
    }

    @Override
    public Set<UUID> findSpaceIdsByUser(UUID organizationId, UUID userId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_USER_LISTING,
                organizationId, userId);

        // The spaces the user reads, in the organization's order.
        List<UUID> readSpaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, userId);
        Set<UUID> spaceIds = new LinkedHashSet<>(readSpaces);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_USER_LISTED,
                organizationId, userId, spaceIds.size());
        return spaceIds;
    }

    @Override
    public List<UUID> findMemberIds(UUID spaceId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READERS_LISTING,
                spaceId);

        // Named members and the members of assigned organization groups, each once.
        List<UUID> readerIds = chatSpaceMemberRepository.findReaderIds(spaceId);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACE_READERS_LISTED,
                spaceId, readerIds.size());
        return readerIds;
    }

    @Override
    public List<UUID> findSpaceIdsByOrganizationGroup(UUID organizationId, UUID groupId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_GROUP_LISTING,
                organizationId, groupId);

        // The live spaces the group is assigned to, also once it is deleted.
        List<UUID> spaceIds = chatSpaceOrganizationGroupRepository.findSpaceIdsByOrganizationIdAndGroupId(
                organizationId, groupId);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_GROUP_LISTED,
                organizationId, groupId, spaceIds.size());
        return spaceIds;
    }

    @Override
    public List<ChatSpaceResponse> listSpaces(User user, UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_LISTING,
                organizationId, user.getId());

        // Owners and admins see every space.
        boolean ownerOrAdmin = readsEverySpace(organizationId, user.getId());
        // The spaces the user reads by name or through an organization group.
        Set<UUID> readSpaceIds = findSpaceIdsByUser(organizationId, user.getId());
        // The organization's spaces in its order, kept to those the user sees.
        List<ChatSpace> visibleSpaces = selectVisibleSpaces(
                chatSpaceRepository.findByOrganizationIdOrderByPositionAscIdAsc(organizationId), ownerOrAdmin,
                readSpaceIds);
        List<ChatSpaceResponse> responses = chatSpaceMapper.toListResponses(user.getId(), ownerOrAdmin,
                visibleSpaces);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_LISTED,
                organizationId, user.getId(), responses.size());
        return responses;
    }

    @Override
    public ChatSpace getEntityById(UUID organizationId, UUID spaceId) {
        return chatSpaceRepository.findByIdAndOrganizationId(spaceId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_SPACE_NOT_FOUND,
                    spaceId, organizationId);
            return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND);
        });
    }

    @Override
    public ChatSpaceGroup getGroupEntityById(UUID organizationId, UUID spaceGroupId) {
        return chatSpaceGroupRepository.findByIdAndOrganizationId(spaceGroupId, organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_SPACE_GROUP_NOT_FOUND,
                    spaceGroupId, organizationId);
            return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_GROUP_FOUND);
        });
    }

    @Override
    public ChatSpace verifySpaceAccess(UUID organizationId, UUID userId, UUID spaceId) {
        // The space must be a live space of the organization.
        ChatSpace space = getEntityById(organizationId, spaceId);
        // Owners and admins see every space; anyone else must read it.
        boolean sees = readsEverySpace(organizationId, userId) || isMember(spaceId, userId);
        chatValidator.ensureSpaceSeen(spaceId, userId, sees);
        return space;
    }

    @Override
    public boolean readsEverySpace(UUID organizationId, UUID userId) {
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, userId);
        return member.isPresent() && member.get().getRole().isAtLeast(OrganizationMemberRole.ADMIN);
    }

    /** Keeps the spaces a user sees: all for an owner or admin, the read ones otherwise. */
    private static List<ChatSpace> selectVisibleSpaces(List<ChatSpace> spaces, boolean ownerOrAdmin,
                                                       Set<UUID> readSpaceIds) {
        if (ownerOrAdmin) {
            return spaces;
        }
        List<ChatSpace> visibleSpaces = new ArrayList<>();
        for (ChatSpace space : spaces) {
            if (readSpaceIds.contains(space.getId())) {
                visibleSpaces.add(space);
            }
        }
        return visibleSpaces;
    }
}
