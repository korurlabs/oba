package com.korur.oba.apps.chat.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.projection.ChatSpaceOrganizationGroupProjection;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.entity.ChatSpaceMember;
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.OrganizationGroupType;

/**
 * Purpose:
 * Maps chat spaces to responses for one reader: whether the reader reads a
 * space, and whether the reader may see its organization group names and its
 * named members, which are admin data.
 *
 * Bigger picture:
 * The space rail and the space settings both read these responses. Lookups
 * go to the chat repositories once per list, because the chat space query
 * service maps through this class.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class ChatSpaceMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceMapper.class);

    private final ChatSpaceMemberRepository chatSpaceMemberRepository;
    private final ChatSpaceGroupRepository chatSpaceGroupRepository;
    private final ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;
    private final LoggingService loggingService;

    /**
     * Maps a create request to a new space of an organization, without its
     * position and creator, which the space service sets.
     *
     * @param organizationId the organization of the space
     * @param request        the create request
     * @return the new space
     */
    public ChatSpace toEntity(UUID organizationId, ChatSpaceCreateRequest request) {
        return ChatSpace.builder()
                // Names are stored trimmed, so names that differ only in surrounding spaces read the same.
                .name(request.name().trim())
                .organizationId(organizationId)
                .build();
    }

    /**
     * Applies a full update of a space: its name, stored trimmed as on create.
     *
     * @param space   the stored space
     * @param request the update request
     */
    public void updateEntity(ChatSpace space, ChatSpaceUpdateRequest request) {
        space.setName(request.name().trim());
    }

    /**
     * Maps a request to a new group of an organization's space, without its
     * position and creator, which the group service sets.
     *
     * @param organizationId the organization of the space
     * @param spaceId        the space the group goes into
     * @param request        the create request
     * @return the new group
     */
    public ChatSpaceGroup toGroupEntity(UUID organizationId, UUID spaceId, ChatSpaceGroupRequest request) {
        return ChatSpaceGroup.builder()
                // Stored trimmed, as space names.
                .name(request.name().trim())
                .spaceId(spaceId)
                .organizationId(organizationId)
                .build();
    }

    /**
     * Applies a full update of a group: its name, stored trimmed as on create.
     *
     * @param group   the stored group
     * @param request the update request
     */
    public void updateGroupEntity(ChatSpaceGroup group, ChatSpaceGroupRequest request) {
        group.setName(request.name().trim());
    }

    /**
     * Maps one space for a reader, as a write answers it.
     *
     * @param readerId     the reader
     * @param ownerOrAdmin true when the reader owns or administers the organization
     * @param space        the space
     * @return the response
     */
    public ChatSpaceResponse toResponse(UUID readerId, boolean ownerOrAdmin, ChatSpace space) {
        return toListResponses(readerId, ownerOrAdmin, List.of(space)).getFirst();
    }

    /**
     * Maps the spaces of one organization for a reader, in the given order.
     *
     * @param readerId     the reader
     * @param ownerOrAdmin true when the reader owns or administers the organization
     * @param spaces       the spaces, all of one organization
     * @return one response per space
     */
    public List<ChatSpaceResponse> toListResponses(UUID readerId, boolean ownerOrAdmin, List<ChatSpace> spaces) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACES_MAPPING, spaces.size());

        // The spaces, to read their groups in one lookup each.
        List<UUID> spaceIds = selectSpaceIds(spaces);
        // The spaces the reader reads by name or through an organization group.
        Set<UUID> readSpaceIds = findReadSpaceIds(readerId, spaces);
        // The readers of each space, each counted once.
        Map<UUID, Integer> readerCounts = countReaders(spaceIds);
        // The space groups of each space, in their order.
        Map<UUID, List<ChatSpaceResponse.Group>> spaceGroups = findSpaceGroups(spaceIds);
        // The organization groups of each space; their names are shown to owners and admins only.
        Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> organizationGroups =
                findOrganizationGroups(ownerOrAdmin, spaceIds);
        // The users named on each space; shown to owners and admins only, like the group names.
        Map<UUID, List<UUID>> namedMemberIds = findNamedMemberIds(ownerOrAdmin, spaceIds);
        // One response per space.
        List<ChatSpaceResponse> responses = buildResponses(spaces, readSpaceIds, readerCounts, spaceGroups,
                organizationGroups, namedMemberIds);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACES_MAPPED, responses.size());
        return responses;
    }

    private static List<UUID> selectSpaceIds(List<ChatSpace> spaces) {
        List<UUID> spaceIds = new ArrayList<>();
        for (ChatSpace space : spaces) {
            spaceIds.add(space.getId());
        }
        return spaceIds;
    }

    /** Finds the listed organization's spaces the reader reads; an empty list has no organization. */
    private Set<UUID> findReadSpaceIds(UUID readerId, List<ChatSpace> spaces) {
        if (spaces.isEmpty()) {
            return Set.of();
        }
        UUID organizationId = spaces.getFirst().getOrganizationId();
        return new HashSet<>(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId));
    }

    /** Counts the readers of each space, one query per space: an organization has few spaces. */
    private Map<UUID, Integer> countReaders(List<UUID> spaceIds) {
        Map<UUID, Integer> readerCounts = new HashMap<>();
        for (UUID spaceId : spaceIds) {
            readerCounts.put(spaceId, chatSpaceMemberRepository.findReaderIds(spaceId).size());
        }
        return readerCounts;
    }

    private Map<UUID, List<ChatSpaceResponse.Group>> findSpaceGroups(List<UUID> spaceIds) {
        Map<UUID, List<ChatSpaceResponse.Group>> spaceGroups = new HashMap<>();
        if (spaceIds.isEmpty()) {
            return spaceGroups;
        }
        for (ChatSpaceGroup group : chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(spaceIds)) {
            List<ChatSpaceResponse.Group> groups = spaceGroups.get(group.getSpaceId());
            if (groups == null) {
                groups = new ArrayList<>();
                spaceGroups.put(group.getSpaceId(), groups);
            }
            groups.add(ChatSpaceResponse.Group.builder()
                    .id(group.getId())
                    .name(group.getName())
                    .position(group.getPosition())
                    .build());
        }
        return spaceGroups;
    }

    /**
     * Finds the live organization groups assigned to each space. A reader
     * who is not an owner or admin gets none, because group names are admin
     * data.
     */
    private Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> findOrganizationGroups(boolean ownerOrAdmin,
                                                                                         List<UUID> spaceIds) {
        Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> organizationGroups = new HashMap<>();
        if (!ownerOrAdmin || spaceIds.isEmpty()) {
            return organizationGroups;
        }
        for (ChatSpaceOrganizationGroupProjection row
                : chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(spaceIds)) {
            List<ChatSpaceResponse.OrganizationGroup> groups = organizationGroups.get(row.getSpaceId());
            if (groups == null) {
                groups = new ArrayList<>();
                organizationGroups.put(row.getSpaceId(), groups);
            }
            groups.add(ChatSpaceResponse.OrganizationGroup.builder()
                    .id(row.getGroupId())
                    .name(row.getName())
                    .type(OrganizationGroupType.valueOf(row.getType()))
                    .build());
        }
        return organizationGroups;
    }

    /**
     * Purpose:
     * Finds the users named on each space, apart from the users an
     * organization group reaches.
     *
     * Bigger picture:
     * The space settings list the named members so an owner or admin can take
     * one off; a reader through a group is managed on the group. Another
     * reader gets none, because who is named is admin data, as group names are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param ownerOrAdmin true when the reader owns or administers the organization
     * @param spaceIds     the spaces
     * @return the named user IDs of each space, ordered by ID; no entry for a space without names
     */
    private Map<UUID, List<UUID>> findNamedMemberIds(boolean ownerOrAdmin, List<UUID> spaceIds) {
        Map<UUID, List<UUID>> namedMemberIds = new HashMap<>();
        if (!ownerOrAdmin || spaceIds.isEmpty()) {
            return namedMemberIds;
        }
        for (ChatSpaceMember member : chatSpaceMemberRepository.findBySpaceIdInOrderBySpaceIdAscUserIdAsc(spaceIds)) {
            List<UUID> userIds = namedMemberIds.get(member.getSpaceId());
            if (userIds == null) {
                userIds = new ArrayList<>();
                namedMemberIds.put(member.getSpaceId(), userIds);
            }
            userIds.add(member.getUserId());
        }
        return namedMemberIds;
    }

    private static List<ChatSpaceResponse> buildResponses(
            List<ChatSpace> spaces, Set<UUID> readSpaceIds, Map<UUID, Integer> readerCounts,
            Map<UUID, List<ChatSpaceResponse.Group>> spaceGroups,
            Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> organizationGroups,
            Map<UUID, List<UUID>> namedMemberIds) {
        List<ChatSpaceResponse> responses = new ArrayList<>();
        for (ChatSpace space : spaces) {
            responses.add(ChatSpaceResponse.builder()
                    .id(space.getId())
                    .name(space.getName())
                    .position(space.getPosition())
                    .member(readSpaceIds.contains(space.getId()))
                    .memberCount(readerCounts.get(space.getId()))
                    .groups(spaceGroups.getOrDefault(space.getId(), List.of()))
                    .organizationGroups(organizationGroups.getOrDefault(space.getId(), List.of()))
                    .memberIds(namedMemberIds.getOrDefault(space.getId(), List.of()))
                    .createdAt(space.getCreatedAt())
                    .build());
        }
        return responses;
    }
}
