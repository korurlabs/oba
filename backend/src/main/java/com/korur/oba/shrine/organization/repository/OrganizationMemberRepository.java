package com.korur.oba.shrine.organization.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.EntityGraph;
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
import com.korur.oba.dojo.repository.SoftDeleteRepository;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberPositionProjection;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberStatusProjection;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Repository for organization membership persistence and lookup.
 * Extends SoftDeleteRepository for soft-delete support.
 */
@Repository
public interface OrganizationMemberRepository extends SoftDeleteRepository<OrganizationMember, UUID> {

    /**
     * Retrieves all active (non-deleted) memberships for a given user.
     */
    List<OrganizationMember> findByUser_Id(UUID userId);

    /**
     * Retrieves memberships for a given user filtered by membership status.
     * Used by the personal dashboard to fetch only ACTIVE memberships across all of the user's organizations.
     */
    List<OrganizationMember> findByUser_IdAndStatus(UUID userId, OrganizationMemberStatus status);

    /**
     * Retrieves all active (non-deleted) memberships for a given organization.
     * The entity graph loads each member's user, with that user's default
     * organization, in the same query: the to-one associations are
     * {@link jakarta.persistence.FetchType#EAGER}, and
     * without the graph Hibernate loads every member's user with its own select.
     */
    @EntityGraph(attributePaths = {"organization", "user", "user.defaultOrganization"})
    List<OrganizationMember> findByOrganization_Id(UUID organizationId);

    /**
     * Retrieves memberships for a given organization filtered by status.
     */
    List<OrganizationMember> findByOrganization_IdAndStatus(UUID organizationId, OrganizationMemberStatus status);

    /**
     * Finds an active (non-deleted) membership entry for a specific user in an organization.
     */
    Optional<OrganizationMember> findByOrganization_IdAndUser_Id(UUID organizationId, UUID userId);

    /**
     * Finds a soft-deleted membership for a specific user in an organization.
     * Bypasses the Hibernate soft-delete filter via native query.
     */
    @Query(value = """
            SELECT * FROM shrine.organization_members
            WHERE organization_id = :orgId AND user_id = :userId AND deleted = true
            LIMIT 1
            """, nativeQuery = true)
    Optional<OrganizationMember> findDeletedByOrgIdAndUserId(@Param("orgId") UUID orgId, @Param("userId") UUID userId);

    /**
     * Finds a membership regardless of soft-delete status.
     * Bypasses the Hibernate soft-delete filter via native query.
     */
    @Query(value = """
            SELECT * FROM shrine.organization_members
            WHERE organization_id = :orgId AND user_id = :userId
            LIMIT 1
            """, nativeQuery = true)
    Optional<OrganizationMember> findByOrgIdAndUserIdIncludingDeleted(@Param("orgId") UUID orgId, @Param("userId") UUID userId);

    /**
     * Finds the live member of an organization who holds the GitHub login, ignoring case with the same
     * lower(github_login) expression as the unique index, so at most one membership matches. A removed
     * member has released the login and is not found.
     *
     * @param organizationId the organization identifier
     * @param githubLogin    the login, in any case
     * @return the membership, of any status, or empty when no live member of the organization holds the login
     */
    @Query("""
            SELECT m FROM OrganizationMember m
            WHERE m.organization.id = :organizationId
              AND lower(m.githubLogin) = lower(:githubLogin)
            """)
    Optional<OrganizationMember> findByOrganizationIdAndGithubLogin(@Param("organizationId") UUID organizationId,
                                                                    @Param("githubLogin") String githubLogin);

    /**
     * Finds the positions the given users hold in an organization, in one statement. Only live memberships count, of
     * any status, so a disabled member still shows the positions the administrator set.
     *
     * The query is JPQL on purpose: a native query makes Hibernate flush every pending change first, so a risk
     * write that checks its owner's positions before it is saved would be flushed twice and its version raised
     * twice. JPQL flushes only when the membership or position tables hold pending changes.
     *
     * @param organizationId the organization identifier
     * @param userIds        the users; must not be empty
     * @return one row per user and position; users without a position are absent
     */
    @Query("""
            SELECT om.user.id AS userId, heldPosition AS position
            FROM OrganizationMember om
            JOIN om.positions heldPosition
            WHERE om.organization.id = :organizationId
              AND om.user.id IN :userIds
            """)
    List<OrganizationMemberPositionProjection> findPositionsByUserIds(@Param("organizationId") UUID organizationId,
                                                                     @Param("userIds") Collection<UUID> userIds);

    /**
     * Purpose:
     * Finds the membership status of the given users in an organization, in one statement.
     *
     * Bigger picture:
     * Backs {@link com.korur.oba.shrine.organization.service.OrganizationMemberQueryService#findStatusesByUserIds}.
     * Only live memberships count; a removed member has no row. JPQL for the same flush reason as
     * {@link #findPositionsByUserIds}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization identifier
     * @param userIds        the users; must not be empty
     * @return one row per member; users without a membership are absent
     */
    @Query("""
            SELECT om.user.id AS userId, om.status AS status
            FROM OrganizationMember om
            WHERE om.organization.id = :organizationId
              AND om.user.id IN :userIds
            """)
    List<OrganizationMemberStatusProjection> findStatusesByUserIds(@Param("organizationId") UUID organizationId,
                                                                  @Param("userIds") Collection<UUID> userIds);

    /**
     * Restores a soft-deleted membership without its GitHub login, in one statement. The removed member
     * released the login, so another member may hold it by now; the returning member starts without one
     * until an administrator sets it again, as it starts without app access.
     *
     * @param id the membership identifier
     */
    @Modifying
    @Query(value = """
            UPDATE shrine.organization_members SET deleted = false, github_login = NULL
            WHERE id = :id
            """, nativeQuery = true)
    void restoreByIdWithoutGithubLogin(@Param("id") UUID id);

    /**
     * Counts active owners in an organization (for sole-owner protection).
     *
     * @param orgId the organization identifier
     * @return the number of non-deleted memberships with role OWNER and status ACTIVE
     */
    default long countActiveOwners(UUID orgId) {
        return countByRoleAndStatus(orgId, OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);
    }

    /**
     * Counts the memberships of an organization with the given role and status.
     * The role and status columns are PostgreSQL enums: an enum literal in JPQL
     * is cast to a type named after the Java enum, which does not exist in the
     * database, while a bound parameter takes the column's own type.
     *
     * @param orgId  the organization identifier
     * @param role   the membership role to count
     * @param status the membership status to count
     * @return the number of matching non-deleted memberships
     */
    @Query("""
            SELECT COUNT(m) FROM OrganizationMember m
            WHERE m.organization.id = :orgId
              AND m.role = :role
              AND m.status = :status
            """)
    long countByRoleAndStatus(@Param("orgId") UUID orgId,
                              @Param("role") OrganizationMemberRole role,
                              @Param("status") OrganizationMemberStatus status);

    /**
     * Finds the users with a live membership of the given status in an organization, whatever the status of their
     * user account.
     *
     * @param organizationId the organization identifier
     * @param status         the membership status
     * @return the user IDs, in no particular order
     */
    @Query("""
            SELECT m.user.id FROM OrganizationMember m
            WHERE m.organization.id = :organizationId
              AND m.status = :status
            """)
    List<UUID> findUserIdsByStatus(@Param("organizationId") UUID organizationId,
                                   @Param("status") OrganizationMemberStatus status);

    /**
     * Lists the ACTIVE, non-deleted members of an organization whose user account is
     * ACTIVE and not deleted, and whose membership was created before the given instant.
     * Reads only the columns of {@link OrganizationMemberKindSummaryProjection}, so no member's
     * {@link com.korur.oba.shrine.identity.entity.User} entity is loaded. Agents are included; the
     * kind column tells them apart.
     *
     * @param organizationId the organization identifier
     * @param joinedBefore   memberships created at or after this instant are left out
     * @return one row per member, in no particular order
     */
    @Query(value = """
            SELECT u.id AS userId,
                   u.email AS email,
                   u.first_name AS firstName,
                   u.last_name AS lastName,
                   CAST(om.role AS VARCHAR) AS role,
                   CAST(u.kind AS VARCHAR) AS kind,
                   CAST(u.agent_role AS VARCHAR) AS agentRole,
                   CAST(u.agent_flow AS VARCHAR) AS agentFlow,
                   CAST(u.agent_provider AS VARCHAR) AS agentProvider
            FROM shrine.organization_members om
            JOIN shrine.users u ON u.id = om.user_id
            WHERE om.organization_id = :organizationId
              AND om.deleted = false
              AND om.status = 'ACTIVE'
              AND om.created_at < :joinedBefore
              AND u.deleted = false
              AND u.status = 'ACTIVE'
            """, nativeQuery = true)
    List<OrganizationMemberKindSummaryProjection> findActiveMemberSummaries(@Param("organizationId") UUID organizationId,
                                                                        @Param("joinedBefore") Instant joinedBefore);

    /**
     * Finds the organization a user's organization-less content belongs to: the user's
     * default organization when the membership there is
     * {@link OrganizationMemberStatus#ACTIVE} and the organization is
     * {@link com.korur.oba.shrine.organization.enums.OrganizationStatus#ACTIVE}, otherwise the active
     * organization of the user's earliest active membership (ties by organization ID). Deleted memberships and organizations never count.
     *
     * The rule is the one the daily update backfill applied to existing updates, so an
     * update posted later lands in the same channel as the author's older ones.
     *
     * @param userId the user identifier
     * @return the organization ID, or empty when the user has no active membership of an
     *         active organization
     */
    @Query(value = """
            SELECT COALESCE(
                       (SELECT o.id
                          FROM shrine.organization_members m
                          JOIN shrine.organizations o ON o.id = m.organization_id
                          JOIN shrine.users u ON u.id = m.user_id
                         WHERE m.user_id = :userId
                           AND m.organization_id = u.default_organization_id
                           AND m.status = 'ACTIVE' AND m.deleted = false
                           AND o.status = 'ACTIVE' AND o.deleted = false),
                       (SELECT o.id
                          FROM shrine.organization_members m
                          JOIN shrine.organizations o ON o.id = m.organization_id
                         WHERE m.user_id = :userId
                           AND m.status = 'ACTIVE' AND m.deleted = false
                           AND o.status = 'ACTIVE' AND o.deleted = false
                         ORDER BY m.created_at ASC, o.id ASC
                         LIMIT 1))
            """, nativeQuery = true)
    Optional<UUID> findPrimaryActiveOrganizationId(@Param("userId") UUID userId);

    /**
     * Counts the {@link OrganizationMemberStatus#ACTIVE}, non-deleted members of an organization whose
     * user account is {@link com.korur.oba.shrine.identity.enums.UserStatus#ACTIVE} and not deleted: the people who can take part in the organization now.
     *
     * @param organizationId the organization identifier
     * @return the number of such members
     */
    @Query(value = """
            SELECT COUNT(*)
            FROM shrine.organization_members om
            JOIN shrine.users u ON u.id = om.user_id
            WHERE om.organization_id = :organizationId
              AND om.deleted = false
              AND om.status = 'ACTIVE'
              AND u.deleted = false
              AND u.status = 'ACTIVE'
            """, nativeQuery = true)
    long countActiveMembers(@Param("organizationId") UUID organizationId);

    /**
     * Finds the users holding one of the given roles through an
     * {@link OrganizationMemberStatus#ACTIVE}, non-deleted membership of an organization, with an
     * {@link com.korur.oba.shrine.identity.enums.UserStatus#ACTIVE}, non-deleted user account. The
     * roles are passed by name, because the role column is a PostgreSQL enum that a
     * native query compares as text.
     *
     * @param organizationId the organization identifier
     * @param roles          the role names, not empty
     * @return the user IDs, in no particular order
     */
    @Query(value = """
            SELECT om.user_id
            FROM shrine.organization_members om
            JOIN shrine.users u ON u.id = om.user_id
            WHERE om.organization_id = :organizationId
              AND om.deleted = false
              AND om.status = 'ACTIVE'
              AND CAST(om.role AS VARCHAR) IN (:roles)
              AND u.deleted = false
              AND u.status = 'ACTIVE'
            """, nativeQuery = true)
    List<UUID> findActiveUserIdsByRoles(@Param("organizationId") UUID organizationId,
                                        @Param("roles") Collection<String> roles);

    /**
     * Finds the users of kind HUMAN holding one of the given roles through an
     * {@link OrganizationMemberStatus#ACTIVE}, non-deleted membership of an organization, with an
     * {@link com.korur.oba.shrine.identity.enums.UserStatus#ACTIVE}, non-deleted user account. The same
     * rule as {@link #findActiveUserIdsByRoles} without agents, who are never members of the Everyone
     * group. The roles are passed by name, because the role column is a PostgreSQL enum that a native
     * query compares as text.
     *
     * @param organizationId the organization identifier
     * @param roles          the role names, not empty
     * @return the user IDs, in no particular order
     */
    @Query(value = """
            SELECT om.user_id
            FROM shrine.organization_members om
            JOIN shrine.users u ON u.id = om.user_id
            WHERE om.organization_id = :organizationId
              AND om.deleted = false
              AND om.status = 'ACTIVE'
              AND CAST(om.role AS VARCHAR) IN (:roles)
              AND u.deleted = false
              AND u.status = 'ACTIVE'
              AND u.kind = 'HUMAN'
            """, nativeQuery = true)
    List<UUID> findActiveHumanUserIdsByRoles(@Param("organizationId") UUID organizationId,
                                             @Param("roles") Collection<String> roles);

}
