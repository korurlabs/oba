package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal

/**
 * Read operations for the readers of chat spaces.
 *
 * A reader of a live space is an ACTIVE member of its organization who is
 * named on the space or reached by an organization group assigned to it. The
 * role does not count here: the channel read rule lets owners and admins
 * read every space on top of these readers.
 */
public interface ChatSpaceQueryService {

    /**
     * Checks whether a user reads a live space, by name or through an
     * assigned organization group.
     *
     * @param spaceId ID of the space
     * @param userId  ID of the user
     * @return true when the user is a reader of the space
     */
    boolean isMember(UUID spaceId, UUID userId);

    /**
     * Finds the live spaces of an organization that a user reads.
     *
     * @param organizationId ID of the organization
     * @param userId         ID of the user
     * @return the space IDs, in the organization's order
     */
    Set<UUID> findSpaceIdsByUser(UUID organizationId, UUID userId);

    /**
     * Finds the readers of a live space, each user once.
     *
     * @param spaceId ID of the space
     * @return the user IDs; empty for a deleted or unknown space
     */
    List<UUID> findMemberIds(UUID spaceId);

    /**
     * Finds the live spaces of an organization that a live organization
     * group of the same organization is assigned to.
     *
     * @param organizationId ID of the organization
     * @param groupId        ID of the organization group
     * @return the space IDs, in the organization's order
     */
    List<UUID> findSpaceIdsByOrganizationGroup(UUID organizationId, UUID groupId);
}
