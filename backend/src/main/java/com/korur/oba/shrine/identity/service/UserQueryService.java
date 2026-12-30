package com.korur.oba.shrine.identity.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.dto.UserQueryRequest;
import com.korur.oba.shrine.identity.dto.response.UserListResponse;
import com.korur.oba.shrine.identity.entity.User;

public interface UserQueryService {

    /**
     * Lists the users the caller may see: the caller and the users who are ACTIVE
     * members of an ACTIVE organization in which the caller is also an ACTIVE member.
     * The query filters narrow that set and never widen it.
     *
     * @param actorUserId the calling user's ID
     * @param query       the filters and paging
     * @return a page of visible users
     */
    Page<UserListResponse> getAllUsers(UUID actorUserId, UserQueryRequest query);

    /**
     * Retrieves the User entity by ID.
     * Used by other domains that need the entity for relational mappings.
     *
     * @param userId the user ID
     * @return the User entity
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if user not found
     */
    User getUserEntityById(UUID userId);

    /**
     * Retrieves multiple User entities by their IDs.
     * Used by other domains that need bulk entity lookups.
     *
     * @param userIds the list of user IDs
     * @return the list of User entities
     */
    java.util.List<User> getUserEntitiesByIds(java.util.List<UUID> userIds);

    /**
     * Purpose:
     * Retrieves the users with the given ids that belong to the organization, whether or not they are
     * deleted, for a domain that shows who made its rows: a person who left keeps the name they had there.
     *
     * Bigger picture:
     * {@link #getUserEntitiesByIds} leaves deleted users out, which suits a lookup of who may act now.
     * This one serves names on history, such as the people behind Skills' versions and reviews, where
     * the person who made a change stays its author after leaving. The lookup is limited to the members
     * of the organization, removed members included, and to its agents, so an id of another
     * organization's user finds nothing. It reads past the soft delete filter through
     * {@link com.korur.oba.shrine.identity.repository.UserRepository#findAllByIdInOrganizationIncludingDeleted}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization the users belong to, as members or as agents
     * @param userIds        the user ids; may be empty
     * @return the users of the organization found, deleted ones included; an unknown id, or an id of a
     *         user outside the organization, has no user
     */
    List<User> getUserEntitiesByIdsIncludingDeleted(UUID organizationId, Collection<UUID> userIds);

    /**
     * Finds a user by email (case-insensitive).
     * Used by other domains that need to look up users by email.
     *
     * @param email the email address to search for
     * @return an Optional containing the User if found
     */
    java.util.Optional<User> findUserByEmail(String email);

    /**
     * Finds a user by the Keycloak ID that is the subject claim of their access token.
     * Used by code that reads the JWT subject outside the MVC argument resolver, and so cannot
     * use {@link com.korur.oba.dojo.security.annotation.GetUser}.
     *
     * @param keycloakId the Keycloak user ID from the JWT sub claim
     * @return an Optional containing the User if found, empty for an unknown or deleted user
     */
    java.util.Optional<User> findUserByKeycloakId(String keycloakId);

    /**
     * Loads a user and locks its row until the caller's transaction ends, with the state as
     * committed when the lock was granted. An app takes it first when its writes on one person,
     * such as registering an agent for the user, must not interleave.
     *
     * @param userId the user identifier
     * @return the locked user
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when no user has the id
     * @throws org.springframework.transaction.IllegalTransactionStateException without a caller transaction
     */
    User getUserEntityForUpdate(UUID userId);

    /**
     * Takes the lock that a foreign key check takes on the user row (FOR KEY SHARE) and holds it until
     * the caller's transaction ends. An app takes it before an insert that references the user and another
     * locked row, so that its transaction locks the user first, in the order that a writer holding the
     * user FOR UPDATE uses. It does not block ordinary updates of the user.
     *
     * @param userId the user identifier
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when no user has the id
     * @throws org.springframework.transaction.IllegalTransactionStateException without a caller transaction
     */
    void lockUserForKeyShare(UUID userId);

    /**
     * Lists the live agents of an organization, ordered by name ignoring case.
     *
     * @param organizationId the organization
     * @return the agent users of the organization, disabled ones included
     */
    List<User> getAgentsOfOrganization(UUID organizationId);

    /**
     * Finds an agent of an organization. A person's id or the id of another organization's agent finds
     * nothing, so a caller cannot tell them from an unknown id.
     *
     * @param organizationId the organization the agent belongs to
     * @param userId         the agent's user id
     * @return the agent user, or empty
     */
    Optional<User> findAgent(UUID organizationId, UUID userId);

    /**
     * Checks whether another live agent of the organization has the name, ignoring case.
     *
     * @param organizationId the organization
     * @param name           the agent name
     * @param excludeUserId  the agent being renamed, or null on create
     * @return true if the name is taken
     */
    boolean existsAgentName(UUID organizationId, String name, UUID excludeUserId);
}
