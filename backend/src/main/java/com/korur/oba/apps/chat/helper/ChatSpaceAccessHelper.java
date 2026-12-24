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
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * The one rule for who may read a chat space: its readers, by name or through an organization
 * group, and every active owner and admin of the organization.
 *
 * Bigger picture:
 * The channel reads and the member list both decide with this rule who may see a space and its
 * channels, so they cannot drift apart and reveal a space's readers to someone the other refuses.
 * It checks no existence: the caller makes sure the space or channel belongs to the organization.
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
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final LoggingService loggingService;

    /**
     * Finds the active owners and admins of the organization, who read every space.
     *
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
     * @param organizationId the organization the space belongs to
     * @param spaceId        the space
     * @param userId         the user who asks
     * @return true when the user may read the space
     */
    public boolean isAllowedToReadSpace(UUID organizationId, UUID spaceId, UUID userId) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatSpaceAccessHelperLogConstant.SPACE_READ_CHECKING,
                spaceId, userId);
        // Owners and admins read every space, everyone else only the spaces they are a reader of.
        boolean allowed = organizationMemberQueryService.findActiveUserIdsByRoles(organizationId, SPACE_WIDE_ROLES)
                .contains(userId) || chatSpaceQueryService.isMember(spaceId, userId);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ChatSpaceAccessHelperLogConstant.SPACE_READ_CHECKED,
                spaceId, userId, allowed);
        return allowed;
    }
}
