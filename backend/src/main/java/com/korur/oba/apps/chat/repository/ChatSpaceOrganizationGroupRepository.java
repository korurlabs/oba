package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;

/**
 * Purpose:
 * Database access for {@link ChatSpaceOrganizationGroup}.
 *
 * Bigger picture:
 * An assignment row is a link without soft delete, so unassigning deletes it.
 * A link counts only while its group is live and of the space's organization,
 * so a deleted group stops reaching a space without its links being removed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceOrganizationGroupRepository extends JpaRepository<ChatSpaceOrganizationGroup, UUID> {

    /**
     * Finds the live spaces of an organization that a live group of the same
     * organization is assigned to, for the spaces whose readers change when
     * the group's members change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param groupId        ID of the organization group
     * @return the space IDs in the organization's order, the ID breaking ties
     */
    @Query(value = """
            SELECT s.id
            FROM kazan.chat_space_organization_groups sog
            JOIN kazan.chat_spaces s
              ON s.id = sog.space_id
             AND s.deleted = false
            JOIN shrine.organization_groups g
              ON g.id = sog.group_id
             AND g.organization_id = s.organization_id
             AND g.deleted = false
            WHERE s.organization_id = :organizationId
              AND sog.group_id = :groupId
            ORDER BY s.position, s.id
            """, nativeQuery = true)
    List<UUID> findSpaceIdsByOrganizationIdAndGroupId(@Param("organizationId") UUID organizationId,
                                                      @Param("groupId") UUID groupId);
}
