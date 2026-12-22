package com.korur.oba.apps.kalkan.permission.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.permission.dto.projection.KalkanRootLevelProjection;
import com.korur.oba.apps.kalkan.permission.entity.KalkanPagePermission;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Repository of {@link KalkanPagePermission}. Derived queries see live grants only, through the
 * soft-delete filter; the native queries carry their own deleted condition.
 */
@Repository
public interface KalkanPagePermissionRepository extends SoftDeleteRepository<KalkanPagePermission, UUID> {

    /**
     * Lists the live grants of a root page, oldest first.
     *
     * @param pageId the root page
     * @return the live grants; empty when the root has none
     */
    List<KalkanPagePermission> findByPage_IdOrderByCreatedAtAsc(UUID pageId);

    /**
     * Reads the level of a member's live grant on a root page. Native, because the soft-delete
     * filter of the page would hide the grants of a deleted root, and a restore must still see them.
     *
     * @param rootId the root page
     * @param userId the member
     * @return the level; empty when the member holds no live grant there
     */
    @Query(value = """
            SELECT CAST(p.level AS TEXT) FROM kalkan.page_permissions p
            WHERE p.page_id = :rootId AND p.user_id = :userId AND p.deleted = FALSE
            """, nativeQuery = true)
    Optional<KalkanLevel> findLevel(@Param("rootId") UUID rootId, @Param("userId") UUID userId);

    /**
     * Reads the levels of a member's live grants on several root pages in one query. Native for
     * the same reason as {@link #findLevel(UUID, UUID)}.
     *
     * @param rootIds the root pages
     * @param userId  the member
     * @return one row per root on which the member holds a live grant
     */
    @Query(value = """
            SELECT p.page_id AS rootId, CAST(p.level AS TEXT) AS level FROM kalkan.page_permissions p
            WHERE p.page_id IN (:rootIds) AND p.user_id = :userId AND p.deleted = FALSE
            """, nativeQuery = true)
    List<KalkanRootLevelProjection> findLevels(@Param("rootIds") Collection<UUID> rootIds,
                                               @Param("userId") UUID userId);

    /**
     * Finds which of the given users hold a live grant on a live root page of the organization
     * through a live, ACTIVE membership of that same organization and a live, ACTIVE user account.
     * Native, because the member and user tables lie outside Kalkan's entities; the status columns
     * are compared as text.
     *
     * @param organizationId the organization of the root page
     * @param rootId         the root page
     * @param userIds        the candidate users, not empty
     * @return the ids of the candidates who meet every condition, in no particular order
     */
    @Query(value = """
            SELECT pp.user_id
            FROM kalkan.page_permissions pp
            JOIN kalkan.pages p ON p.id = pp.page_id
            JOIN shrine.organization_members om
                 ON om.user_id = pp.user_id
                AND om.organization_id = p.organization_id
            JOIN shrine.users u ON u.id = pp.user_id
            WHERE pp.page_id = :rootId
              AND p.organization_id = :organizationId
              AND pp.user_id IN (:userIds)
              AND pp.deleted = FALSE
              AND p.deleted = FALSE
              AND om.deleted = false
              AND om.status = 'ACTIVE'
              AND u.deleted = false
              AND u.status = 'ACTIVE'
            """, nativeQuery = true)
    List<UUID> findActiveGranteeIds(@Param("organizationId") UUID organizationId,
                                    @Param("rootId") UUID rootId,
                                    @Param("userIds") Collection<UUID> userIds);

    /**
     * Soft-deletes live grants and records who revoked them and when. The soft delete of
     * {@code delete()} sets only the deleted column, which would lose the revoker.
     *
     * @param ids    the grants
     * @param userId the revoking user
     * @param now    the revocation time
     * @return the number of grants revoked
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE kalkan.page_permissions
            SET deleted = TRUE, updated_at = :now, updated_by_id = :userId
            WHERE id IN (:ids) AND deleted = FALSE
            """, nativeQuery = true)
    int softDeleteByIds(@Param("ids") Collection<UUID> ids, @Param("userId") UUID userId,
                        @Param("now") Instant now);
}
