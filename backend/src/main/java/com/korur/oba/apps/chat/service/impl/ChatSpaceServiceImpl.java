package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.service.OrganizationGroupQueryService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

/**
 * Implementation of chat space writes.
 *
 * The default space is built as the V1_2_300 backfill builds it for older
 * organizations, so an organization reads the same whether it was created
 * before or after spaces existed. No agent is named on it: a new
 * organization has none yet.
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
