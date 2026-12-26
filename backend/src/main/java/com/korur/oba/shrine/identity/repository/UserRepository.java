package com.korur.oba.shrine.identity.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.repository.SoftDeleteRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;

/**
 * Repository for User entity database operations.
 * <p>
 * Extends SoftDeleteRepository for soft-delete support and
 * JpaSpecificationExecutor for dynamic query building via specifications.
 * Provides lookup methods by email and Keycloak ID for authentication and identity resolution.
 */
@Repository
public interface UserRepository extends SoftDeleteRepository<User, UUID>, JpaSpecificationExecutor<User> {

    /**
     * Finds a user by their email address using case-insensitive matching.
     *
     * @param email the email address to search for
     * @return optional containing the user if found
     */
    Optional<User> findByEmailIgnoreCase(String email);

    /**
     * Finds a user by their Keycloak ID, with the default organization loaded in the same query.
     *
     * This method uses an {@link EntityGraph} to fetch the user's default organization
     * in the same query. The organizationMemberships collection is
     * {@link jakarta.persistence.FetchType#LAZY} and is not loaded by this query.
     *
     * This is primarily used by the {@link com.korur.oba.dojo.security.annotation.GetUser}
     * annotation resolver to efficiently load authenticated user data.
     *
     * @param keycloakId the Keycloak user ID from JWT "sub" claim
     * @return an Optional containing the user if found, or empty if not found
     * @see com.korur.oba.dojo.security.annotation.GetUser
     */
    @EntityGraph(attributePaths = {"defaultOrganization"})
    Optional<User> findByKeycloakId(String keycloakId);

    /**
     * Replaces the default organization with the next available one for a user.
     * If no other active memberships exist, sets to NULL.
     * Uses a native UPDATE so the {@link User} entity and its associations are not loaded.
     */
    @Modifying
    @Query(value = """
            UPDATE shrine.users SET default_organization_id = (
                SELECT om.organization_id FROM shrine.organization_members om
                WHERE om.user_id = :userId AND om.organization_id != :organizationId AND om.deleted = false AND om.status = 'ACTIVE'
                LIMIT 1
            ) WHERE id = :userId AND default_organization_id = :organizationId
            """, nativeQuery = true)
    void reassignDefaultOrganization(@Param("userId") UUID userId, @Param("organizationId") UUID organizationId);

    /**
     * Checks whether a soft-deleted user carries the given Keycloak ID.
     *
     * Deleting a user keeps its Keycloak account and its keycloakId, so the same
     * subject can still log in. The @SoftDelete filter hides the deleted row from
     * every derived query, which is why this check reads the table natively.
     *
     * @param keycloakId the Keycloak user ID from the JWT "sub" claim
     * @return true if a soft-deleted user has this Keycloak ID
     */
    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM shrine.users u
                WHERE u.keycloak_id = :keycloakId AND u.deleted = true
            )
            """, nativeQuery = true)
    boolean existsDeletedByKeycloakId(@Param("keycloakId") String keycloakId);

    /**
     * Purpose:
     * Finds the users with the given ids that belong to the organization, whether or not they are
     * deleted, so a person who left keeps the name they had on the rows they made there.
     *
     * Bigger picture:
     * A person belongs to the organization through a membership row, an agent through its own
     * agent_organization_id. Neither the user nor the membership is filtered on its deleted flag: a
     * person who left the platform, or was removed from the organization, still made those rows. An id
     * of a user who never belonged to the organization finds nothing, so a caller cannot read the
     * names of another organization's people. The @SoftDelete filter hides a deleted user from every
     * derived query, findAllById included, which is why this lookup reads the tables natively, as
     * {@link com.korur.oba.shrine.organization.repository.OrganizationMemberRepository#findByOrgIdAndUserIdIncludingDeleted}
     * does for a membership. Its only caller,
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIdsIncludingDeleted},
     * skips it for an empty list.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization the users belong to, as members or as agents
     * @param ids            the user ids, not empty
     * @return the users of the organization found, deleted ones included, in no particular order
     */
    @Query(value = """
            SELECT u.* FROM shrine.users u
            WHERE u.id IN (:ids)
              AND (u.agent_organization_id = :organizationId
                   OR EXISTS (
                       SELECT 1 FROM shrine.organization_members m
                       WHERE m.user_id = u.id AND m.organization_id = :organizationId
                   ))
            """, nativeQuery = true)
    List<User> findAllByIdInOrganizationIncludingDeleted(@Param("organizationId") UUID organizationId,
                                                         @Param("ids") Collection<UUID> ids);

    /**
     * Gives a user without a default organization one, and leaves the choice of any other user alone.
     * Uses a native UPDATE so the {@link User} entity and its associations are not loaded.
     *
     * @param userId         the user
     * @param organizationId an organization the user can open
     */
    @Modifying
    @Query(value = """
            UPDATE shrine.users SET default_organization_id = :organizationId
            WHERE id = :userId AND default_organization_id IS NULL
            """, nativeQuery = true)
    void setDefaultOrganizationIfMissing(@Param("userId") UUID userId, @Param("organizationId") UUID organizationId);

    /**
     * Changes the status of a user who has the expected one, without loading the entity. A user with any other
     * status keeps it, so an account that was disabled is never opened or reset this way.
     *
     * @param userId   the user
     * @param expected the status the user must have
     * @param status   the new status
     */
    @Modifying
    @Query("UPDATE User u SET u.status = :status WHERE u.id = :userId AND u.status = :expected")
    void changeUserStatus(@Param("userId") UUID userId, @Param("expected") UserStatus expected,
                          @Param("status") UserStatus status);

    /**
     * Loads a user and locks its row until the caller's transaction ends, so that writes an app
     * makes on one person cannot interleave.
     *
     * @param id the user identifier
     * @return the locked user, or empty when no user has the id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Takes FOR KEY SHARE on a user row until the caller's transaction ends: the lock that PostgreSQL's
     * foreign key check takes on the user when a row that references it is inserted. It conflicts only
     * with FOR UPDATE, which a delete of the user or a change of one of its unique columns also takes, so
     * ordinary updates of the user go through.
     *
     * @param id the user identifier
     * @return the user id, or empty when no user has the id
     */
    @Query(value = """
            SELECT id FROM shrine.users
            WHERE id = :id
            FOR KEY SHARE
            """, nativeQuery = true)
    Optional<UUID> lockForKeyShare(@Param("id") UUID id);

    /**
     * Lists the users of one kind that belong to an organization as agents.
     *
     * @param kind           the kind, {@link UserKind#AGENT} for agents
     * @param organizationId the organization of the agents
     * @return the live agents of the organization
     */
    List<User> findAllByKindAndAgentDetailOrganizationId(UserKind kind, UUID organizationId);

    /**
     * Finds a user of one kind by id within the organization it belongs to as an agent, so an id of a
     * person or of another organization's agent finds nothing.
     *
     * @param id             the user id
     * @param kind           the kind, {@link UserKind#AGENT} for agents
     * @param organizationId the organization of the agent
     * @return the agent, or empty
     */
    Optional<User> findByIdAndKindAndAgentDetailOrganizationId(UUID id, UserKind kind, UUID organizationId);

    /**
     * Checks whether a live agent of the organization already has the name, ignoring case, as the
     * unique index on the users table does.
     *
     * @param organizationId the organization of the agents
     * @param name           the name to check
     * @param excludeUserId  the agent being renamed, which may keep its own name; null on create
     * @return true if another live agent has the name
     */
    default boolean existsAgentName(UUID organizationId, String name, UUID excludeUserId) {
        return existsNameOfKind(UserKind.AGENT, organizationId, name, excludeUserId);
    }

    /**
     * Checks whether another live user of one kind in the organization has the name, ignoring case.
     *
     * The kind is bound as a parameter, not written as a literal: Hibernate renders an enum literal
     * as a cast to the Java type name, which names no PostgreSQL type.
     *
     * @param kind           the kind, {@link UserKind#AGENT} for agents
     * @param organizationId the organization of the agents
     * @param name           the name to check
     * @param excludeUserId  the user being renamed, which may keep its own name; null on create
     * @return true if another live user of the kind has the name
     */
    @Query("""
            SELECT COUNT(u) > 0 FROM User u
            WHERE u.kind = :kind
              AND u.agentDetail.organizationId = :organizationId
              AND lower(u.profile.firstName) = lower(:name)
              AND (:excludeUserId IS NULL OR u.id <> :excludeUserId)
            """)
    boolean existsNameOfKind(@Param("kind") UserKind kind, @Param("organizationId") UUID organizationId,
            @Param("name") String name, @Param("excludeUserId") UUID excludeUserId);
}
