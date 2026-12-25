package com.korur.oba.apps.chat.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.helper.ChatSpaceAccessHelperLogConstant;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Decides who may read a chat space: its readers, by name or through an organization group, and
 * every active owner and admin of the organization.
 *
 * Bigger picture:
 * The channel list, the access check before a channel is opened, the people a channel's
 * messages reach and the member list of a space decide with this helper who may see a space, its
 * channels and its readers. The realtime subscription check, the search scope, the unread counts
 * and the read receipts decide in SQL instead, through
 * {@link com.korur.oba.apps.chat.repository.ChatChannelRepository#existsReadableChannel},
 * {@link com.korur.oba.apps.chat.repository.ChatChannelRepository#findReadableChannelIds},
 * {@link com.korur.oba.apps.chat.repository.ChatMessageRepository#findUnreadCountsByUsers},
 * {@link com.korur.oba.apps.chat.repository.ChatReadStateRepository#findChannelReadReceipts} and
 * {@link com.korur.oba.apps.chat.repository.ChatReadStateRepository#findThreadReadReceipts}, which
 * repeat the owner and admin rule; a change to the rule here must change those queries as well,
 * or a space's channels would reach someone the other reads refuse. The reader rule, by name and
 * through organization groups, is repeated in
 * {@link com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository#existsReader},
 * {@link com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository#findReaderIds},
 * {@link com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository#findSpaceIdsByReader} and
 * {@link com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository#countReadersBySpaces}; a change
 * to it must change all four. It checks no existence: the
 * caller makes sure the space or channel belongs to the organization. It reads the space's
 * readers from the chat space member repository, not through the space query service, so that
 * service can decide a space's access with this helper as well.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class ChatSpaceAccessHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceAccessHelper.class);
    // The roles that read every space of the organization.
    private static final Set<OrganizationMemberRole> SPACE_WIDE_ROLES = Set.of(OrganizationMemberRole.OWNER,
            OrganizationMemberRole.ADMIN);

    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final ChatSpaceMemberRepository chatSpaceMemberRepository;
    private final LoggingService loggingService;

    /**
     * Finds the active owners and admins of the organization, who read every space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization
     * @return the user IDs of its active owners and admins
     */
    public Set<UUID> findOwnersAndAdmins(UUID organizationId) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatSpaceAccessHelperLogConstant.OWNERS_AND_ADMINS_FINDING,
                organizationId);
        // Only an active membership with one of the space-wide roles counts.
        Set<UUID> ownersAndAdmins = organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                SPACE_WIDE_ROLES);
        // Record how many people read every space.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatSpaceAccessHelperLogConstant.OWNERS_AND_ADMINS_FOUND,
                organizationId, ownersAndAdmins.size());
        return ownersAndAdmins;
    }

    /**
     * Tells whether the user may read the space: an active owner or admin, or a reader of the space
     * by name or through an organization group. The role is asked first, so an owner or admin
     * costs no reader lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization the space belongs to
     * @param spaceId        the space
     * @param userId         the user who asks
     * @return true when the user may read the space
     */
    public boolean isAllowedToReadSpace(UUID organizationId, UUID spaceId, UUID userId) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatSpaceAccessHelperLogConstant.SPACE_READ_CHECKING,
                spaceId, userId);
        // Owners and admins read every space, so they are looked up first.
        Set<UUID> ownersAndAdmins = organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                SPACE_WIDE_ROLES);
        // Everyone else reads only the spaces they are a reader of.
        boolean allowed = isOwnerAdminOrReader(ownersAndAdmins, spaceId, userId);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatSpaceAccessHelperLogConstant.SPACE_READ_CHECKED,
                spaceId, userId, allowed);
        return allowed;
    }

    /**
     * Tells whether the user is an owner or admin, or else a reader of the space. The readers are
     * looked up only for someone without a space-wide role.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param ownersAndAdmins the active owners and admins of the organization
     * @param spaceId         the space
     * @param userId          the user who asks
     * @return true when the user is an owner, an admin or a reader of the space
     */
    private boolean isOwnerAdminOrReader(Set<UUID> ownersAndAdmins, UUID spaceId, UUID userId) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ChatSpaceAccessHelperLogConstant.OWNER_ADMIN_OR_READER_CHECKING, spaceId, userId);
        boolean ownerAdminOrReader;
        // An owner or admin reads the space without a reader lookup.
        if (ownersAndAdmins.contains(userId)) {
            ownerAdminOrReader = true;
        } else {
            // Anyone else reads it only by name or through an organization group.
            ownerAdminOrReader = chatSpaceMemberRepository.existsReader(spaceId, userId);
        }
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ChatSpaceAccessHelperLogConstant.OWNER_ADMIN_OR_READER_CHECKED, spaceId, userId, ownerAdminOrReader);
        return ownerAdminOrReader;
    }
}
