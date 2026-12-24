package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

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

    private final ChatSpaceMemberRepository chatSpaceMemberRepository;
    private final ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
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

        // The live spaces the live group is assigned to.
        List<UUID> spaceIds = chatSpaceOrganizationGroupRepository.findSpaceIdsByOrganizationIdAndGroupId(
                organizationId, groupId);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_SPACES_OF_GROUP_LISTED,
                organizationId, groupId, spaceIds.size());
        return spaceIds;
    }
}
