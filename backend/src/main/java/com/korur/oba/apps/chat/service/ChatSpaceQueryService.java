package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Read operations for the readers of chat spaces.
 *
 * Bigger picture:
 * A reader of a live space is an ACTIVE member of its organization who is
 * named on the space or reached by an organization group assigned to it. The
 * organization role does not count: an owner or admin who is neither named
 * nor reached by a group is not a reader here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public interface ChatSpaceQueryService {

    /**
     * Checks whether a user reads a live space, by name or through an
     * assigned organization group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @param userId  ID of the user
     * @return true when the user is a reader of the space
     */
    boolean isMember(UUID spaceId, UUID userId);

    /**
     * Finds the live spaces of an organization that a user reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param userId         ID of the user
     * @return the space IDs, in the organization's order
     */
    Set<UUID> findSpaceIdsByUser(UUID organizationId, UUID userId);

    /**
     * Finds the readers of a live space, each user once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @return the user IDs; empty for a deleted or unknown space
     */
    List<UUID> findMemberIds(UUID spaceId);

    /**
     * Finds the live spaces of an organization that a live organization
     * group of the same organization is assigned to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param groupId        ID of the organization group
     * @return the space IDs, in the organization's order
     */
    List<UUID> findSpaceIdsByOrganizationGroup(UUID organizationId, UUID groupId);

    /**
     * Lists the spaces a user sees in the space rail, in the organization's
     * order: all for an owner or admin, the ones the user reads otherwise.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the reader
     * @param organizationId the request's organization
     * @return the spaces, organization group names only for an owner or admin
     */
    List<ChatSpaceResponse> listSpaces(User user, UUID organizationId);

    /**
     * Finds a live space of an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @return the space
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_CHAT_SPACE_FOUND when the
     *         space is deleted, unknown or of another organization
     */
    ChatSpace getEntityById(UUID organizationId, UUID spaceId);

    /**
     * Finds a live group (section) of one of an organization's spaces.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param organizationId the request's organization
     * @param spaceGroupId   ID of the group
     * @return the group
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_CHAT_SPACE_GROUP_FOUND when
     *         the group is deleted, unknown or of another organization
     */
    ChatSpaceGroup getGroupEntityById(UUID organizationId, UUID spaceGroupId);

    /**
     * Finds a live space of an organization that a user reads or sees as an
     * owner or admin; any other space is reported like a missing one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the request's organization
     * @param userId         the reader
     * @param spaceId        ID of the space
     * @return the space
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_CHAT_SPACE_FOUND when the
     *         space is missing or not read by the user
     */
    ChatSpace verifySpaceAccess(UUID organizationId, UUID userId, UUID spaceId);

    /**
     * Checks whether a user owns or administers the organization, and so
     * sees and manages every space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization
     * @param userId         the user
     * @return true for an OWNER or ADMIN
     */
    boolean readsEverySpace(UUID organizationId, UUID userId);
}
