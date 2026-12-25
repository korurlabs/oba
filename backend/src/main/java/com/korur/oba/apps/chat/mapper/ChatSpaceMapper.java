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
import com.korur.oba.apps.chat.dto.projection.ChatSpaceReaderCountProjection;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupUpdateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceLayoutResponse;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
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
 * Maps chat spaces to responses for one reader: whether the reader reads a
 * space, and whether the reader may see its organization group names and
 * its named members, which are admin data. The read spaces, the reader
 * counts, the space groups, the organization groups and the named members
 * are each read once per list, so a longer list runs no more statements.
 * The lookups go to the chat repositories, because the chat space query
 * service maps through this class.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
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
     * Maps a create request to a new space of an organization. The service
     * sets its position and its creator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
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
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param space   the stored space
     * @param request the update request
     */
    public void updateEntity(ChatSpace space, ChatSpaceUpdateRequest request) {
        // Names are stored trimmed, so names that differ only in surrounding spaces read the same.
        space.setName(request.name().trim());
    }

    /**
     * Maps a request to a new group (section) of an organization's space. The
     * service sets the space, the position and the creator, which the request
     * does not carry.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param organizationId the organization of the space
     * @param request        the create request
     * @return the new group, without its space, position and creator
     */
    public ChatSpaceGroup toGroupEntity(UUID organizationId, ChatSpaceGroupCreateRequest request) {
        return ChatSpaceGroup.builder()
                // Names are stored trimmed, as space names are.
                .name(request.name().trim())
                .organizationId(organizationId)
                .build();
    }

    /**
     * Applies a full update of a group: its name, stored trimmed as on create.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-25
     * @param group   the stored group
     * @param request the update request
     */
    public void updateGroupEntity(ChatSpaceGroup group, ChatSpaceGroupUpdateRequest request) {
        group.setName(request.name().trim());
    }

    /**
     * Maps one space for a reader, as a write answers it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param readerId     the reader
     * @param ownerOrAdmin true when the reader owns or administers the organization
     * @param space        the space
     * @return the response
     */
    public ChatSpaceResponse toResponse(UUID readerId, boolean ownerOrAdmin, ChatSpace space) {
        return toListResponses(readerId, ownerOrAdmin, List.of(space)).getFirst();
    }

    /**
     * Maps a space after a layout save, with the versions its channels have now.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param space    the space, already mapped for the reader
     * @param channels the live channels of the space, flushed
     * @return the response
     */
    public ChatSpaceLayoutResponse toLayoutResponse(ChatSpaceResponse space, List<ChatChannel> channels) {
        // The space as mapped, and each channel with the place and version the save gave it.
        return ChatSpaceLayoutResponse.builder()
                .space(space)
                .channels(buildLayoutChannels(channels))
                .build();
    }

    /**
     * Maps the spaces of one organization for a reader, in the given order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param readerId     the reader
     * @param ownerOrAdmin true when the reader owns or administers the organization
     * @param spaces       the spaces, all of one organization
     * @return one response per space
     */
    public List<ChatSpaceResponse> toListResponses(UUID readerId, boolean ownerOrAdmin, List<ChatSpace> spaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACES_MAPPING,
                spaces.size());

        // The spaces, to read their groups in one lookup each.
        List<UUID> listedSpaces = selectListedSpaces(spaces);
        // The spaces the reader reads by name or through an organization group.
        Set<UUID> spacesTheReaderReads = findSpacesTheReaderReads(readerId, spaces);
        // The readers of each space, each counted once.
        Map<UUID, Integer> readerCounts = countReaders(listedSpaces);
        // The space groups of each space, in their order.
        Map<UUID, List<ChatSpaceResponse.Group>> spaceGroups = findSpaceGroups(listedSpaces);
        // The organization groups of each space; their names are shown to owners and admins only.
        Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> organizationGroups =
                findOrganizationGroups(ownerOrAdmin, listedSpaces);
        // The users named on each space; shown to owners and admins only, like the group names.
        Map<UUID, List<UUID>> namedMembers = findNamedMembers(ownerOrAdmin, listedSpaces);
        // One response per space.
        List<ChatSpaceResponse> responses = buildResponses(spaces, spacesTheReaderReads, readerCounts, spaceGroups,
                organizationGroups, namedMembers);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACES_MAPPED,
                responses.size());
        return responses;
    }

    /**
     * The ID and version of each channel of a space, for the next layout save.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private List<ChatSpaceLayoutResponse.Channel> buildLayoutChannels(List<ChatChannel> channels) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_LAYOUT_RESPONSE_BUILDING,
                channels.size());
        List<ChatSpaceLayoutResponse.Channel> layoutChannels = new ArrayList<>();
        // Every channel is answered with the version it has now.
        for (ChatChannel channel : channels) {
            layoutChannels.add(ChatSpaceLayoutResponse.Channel.builder()
                    .id(channel.getId())
                    .version(channel.getVersion())
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_LAYOUT_RESPONSE_BUILT,
                layoutChannels.size());
        return layoutChannels;
    }

    /**
     * Collects the IDs of the spaces, in their order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<UUID> selectListedSpaces(List<ChatSpace> spaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_LISTED_SPACES_SELECTING,
                spaces.size());
        List<UUID> listedSpaces = new ArrayList<>();
        // The ID of each space.
        for (ChatSpace space : spaces) {
            listedSpaces.add(space.getId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_LISTED_SPACES_SELECTED,
                listedSpaces.size());
        return listedSpaces;
    }

    /**
     * Finds the spaces of the listed organization that the reader reads. An
     * empty list names no organization, so nothing is read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> findSpacesTheReaderReads(UUID readerId, List<ChatSpace> spaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACES_READ_BY_READER_FINDING,
                readerId, spaces.size());
        Set<UUID> spacesTheReaderReads = new HashSet<>();
        // The organization of the first space is the organization of every listed space.
        if (!spaces.isEmpty()) {
            UUID organizationId = spaces.getFirst().getOrganizationId();
            spacesTheReaderReads.addAll(chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, readerId));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACES_READ_BY_READER_FOUND,
                readerId, spacesTheReaderReads.size());
        return spacesTheReaderReads;
    }

    /**
     * Counts the readers of each space, by name and through organization
     * groups, each once, in one lookup. A space without readers has no row
     * and counts zero when its response is built. No spaces need no lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Map<UUID, Integer> countReaders(List<UUID> listedSpaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_READERS_COUNTING,
                listedSpaces.size());
        Map<UUID, Integer> readerCounts = new HashMap<>();
        List<ChatSpaceReaderCountProjection> rows = List.of();
        // An empty list of spaces is not sent to the database as an empty IN list.
        if (!listedSpaces.isEmpty()) {
            rows = chatSpaceMemberRepository.countReadersBySpaces(listedSpaces);
        }
        // The count of each space with readers; a count fits an int, because it counts members of one organization.
        for (ChatSpaceReaderCountProjection row : rows) {
            readerCounts.put(row.getSpaceId(), Math.toIntExact(row.getReaderCount()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_READERS_COUNTED,
                readerCounts.size());
        return readerCounts;
    }

    /**
     * Finds the live space groups of each space, lowest position first, in
     * one lookup. No spaces need no lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     */
    private Map<UUID, List<ChatSpaceResponse.Group>> findSpaceGroups(List<UUID> listedSpaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_GROUPS_FINDING,
                listedSpaces.size());
        Map<UUID, List<ChatSpaceResponse.Group>> spaceGroups = new HashMap<>();
        List<ChatSpaceGroup> groups = List.of();
        // An empty list of spaces is not sent to the database as an empty IN list.
        if (!listedSpaces.isEmpty()) {
            groups = chatSpaceGroupRepository.findBySpaceIdInOrderByPositionAscIdAsc(listedSpaces);
        }
        // Each group goes under its space, keeping the order of the lookup.
        for (ChatSpaceGroup group : groups) {
            List<ChatSpaceResponse.Group> groupsOfTheSpace = spaceGroups.get(group.getSpaceId());
            // The first group of a space opens its list.
            if (groupsOfTheSpace == null) {
                groupsOfTheSpace = new ArrayList<>();
                spaceGroups.put(group.getSpaceId(), groupsOfTheSpace);
            }
            groupsOfTheSpace.add(ChatSpaceResponse.Group.builder()
                    .id(group.getId())
                    .name(group.getName())
                    .position(group.getPosition())
                    .version(group.getVersion())
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_GROUPS_FOUND,
                listedSpaces.size(), groups.size());
        return spaceGroups;
    }

    /**
     * Finds the live organization groups assigned to each space, by name, in
     * one lookup. A reader who is not an owner or admin gets none, because
     * group names are admin data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> findOrganizationGroups(boolean ownerOrAdmin,
                                                                                         List<UUID> listedSpaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_FINDING, listedSpaces.size(), ownerOrAdmin);
        Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> organizationGroups = new HashMap<>();
        List<ChatSpaceOrganizationGroupProjection> rows = List.of();
        // Only an owner or admin reads the group names, and only for at least one space.
        if (ownerOrAdmin && !listedSpaces.isEmpty()) {
            rows = chatSpaceOrganizationGroupRepository.findOrganizationGroupsBySpaceIds(listedSpaces);
        }
        // Each assigned group goes under its space, keeping the order by name.
        for (ChatSpaceOrganizationGroupProjection row : rows) {
            List<ChatSpaceResponse.OrganizationGroup> groupsOfTheSpace = organizationGroups.get(row.getSpaceId());
            // The first assigned group of a space opens its list.
            if (groupsOfTheSpace == null) {
                groupsOfTheSpace = new ArrayList<>();
                organizationGroups.put(row.getSpaceId(), groupsOfTheSpace);
            }
            groupsOfTheSpace.add(ChatSpaceResponse.OrganizationGroup.builder()
                    .id(row.getGroupId())
                    .name(row.getName())
                    .type(OrganizationGroupType.valueOf(row.getType()))
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ChatServiceLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_FOUND, listedSpaces.size(), rows.size());
        return organizationGroups;
    }

    /**
     * Finds the users named on each space in one lookup, apart from the
     * users an organization group reaches. The space settings list them so
     * an owner or admin can take one off; a reader through a group is managed
     * on the group. Another reader gets none, because who is named is admin
     * data, as group names are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private Map<UUID, List<UUID>> findNamedMembers(boolean ownerOrAdmin, List<UUID> listedSpaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_NAMED_MEMBERS_FINDING,
                listedSpaces.size(), ownerOrAdmin);
        Map<UUID, List<UUID>> namedMembers = new HashMap<>();
        List<ChatSpaceMember> rows = List.of();
        // Only an owner or admin reads the named members, and only for at least one space.
        if (ownerOrAdmin && !listedSpaces.isEmpty()) {
            rows = chatSpaceMemberRepository.findBySpaceIdInOrderBySpaceIdAscUserIdAsc(listedSpaces);
        }
        // Each named user goes under its space, keeping the order by user.
        for (ChatSpaceMember row : rows) {
            List<UUID> namedOnTheSpace = namedMembers.get(row.getSpaceId());
            // The first named user of a space opens its list.
            if (namedOnTheSpace == null) {
                namedOnTheSpace = new ArrayList<>();
                namedMembers.put(row.getSpaceId(), namedOnTheSpace);
            }
            namedOnTheSpace.add(row.getUserId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_NAMED_MEMBERS_FOUND,
                listedSpaces.size(), rows.size());
        return namedMembers;
    }

    /**
     * Builds one response per space from the values read for the whole
     * list. A space without groups gets empty group lists, a space without
     * readers a count of zero.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<ChatSpaceResponse> buildResponses(
            List<ChatSpace> spaces, Set<UUID> spacesTheReaderReads, Map<UUID, Integer> readerCounts,
            Map<UUID, List<ChatSpaceResponse.Group>> spaceGroups,
            Map<UUID, List<ChatSpaceResponse.OrganizationGroup>> organizationGroups,
            Map<UUID, List<UUID>> namedMembers) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_RESPONSES_BUILDING,
                spaces.size());
        List<ChatSpaceResponse> responses = new ArrayList<>();
        // One response per space, member meaning the reader reads it.
        for (ChatSpace space : spaces) {
            responses.add(ChatSpaceResponse.builder()
                    .id(space.getId())
                    .name(space.getName())
                    .position(space.getPosition())
                    .member(spacesTheReaderReads.contains(space.getId()))
                    .memberCount(readerCounts.getOrDefault(space.getId(), 0))
                    .groups(spaceGroups.getOrDefault(space.getId(), List.of()))
                    .organizationGroups(organizationGroups.getOrDefault(space.getId(), List.of()))
                    .memberIds(namedMembers.getOrDefault(space.getId(), List.of()))
                    .createdAt(space.getCreatedAt())
                    .version(space.getVersion())
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatServiceLogConstant.CHAT_SPACE_RESPONSES_BUILT,
                responses.size());
        return responses;
    }
}
