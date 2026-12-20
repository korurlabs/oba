package com.korur.oba.apps.kaya.identity.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Kaya's reads of platform users: the user of a JWT, a user by id, and the users of an
 * organization. It reads them through the platform's query services and adds the organization
 * scope every Kaya caller needs.
 */
public interface KayaUserQueryService {

    /**
     * Returns the platform user of a Keycloak subject.
     *
     * @param keycloakId the sub claim of the JWT
     * @return the user
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when no user is
     *         linked to the subject yet
     */
    User getEntityByKeycloakId(String keycloakId);

    /**
     * Looks up the platform user of a Keycloak subject.
     *
     * @param keycloakId the sub claim of the JWT
     * @return the user, or empty when no user is linked to the subject yet
     */
    Optional<User> findEntityByKeycloakId(String keycloakId);

    /**
     * Returns a user by id, for a caller that knows the user through another record, such as the
     * user a machine token belongs to, and must run the tenant check on it.
     *
     * @param userId the user's id
     * @return the user
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when no user has the id
     */
    User getEntityById(UUID userId);

    /**
     * Resolves a user that is a member of the organization, with a membership of any status, so a
     * user disabled there still resolves for the rows it owns.
     *
     * @param organizationId the organization of the request
     * @param userId         the user
     * @return the user
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         user is not a member of the organization; a user of another organization answers the
     *         same as an unknown id
     */
    User requireMemberUser(UUID organizationId, UUID userId);

    /**
     * Resolves a member of the organization as {@link #requireMemberUser} does and locks the user
     * row until the caller's transaction ends. Writes on one person that must not interleave, such
     * as registering a machine and linking an account, take it first.
     *
     * @param organizationId the organization of the request
     * @param userId         the user
     * @return the locked user
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         user is not a member of the organization
     * @throws org.springframework.transaction.IllegalTransactionStateException without a caller transaction
     */
    User getMemberEntityForUpdate(UUID organizationId, UUID userId);

    /**
     * Locks the user row as a foreign key check does (FOR KEY SHARE) until the caller's transaction ends,
     * for a write that inserts a row referencing the user and one of the user's machines. Retiring a
     * user's machines locks the user before the machines, and taking this first keeps the write in the
     * same order. Ordinary updates of the user are not blocked.
     *
     * @param userId the user, already known to the caller through an authenticated token
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when no user has the id
     * @throws org.springframework.transaction.IllegalTransactionStateException without a caller transaction
     */
    void lockUserForKeyShare(UUID userId);

    /**
     * Resolves the display names of users, for lists of another domain that show who a row of the
     * organization belongs to.
     *
     * @param organizationId the organization of the rows
     * @param userIds        the users; may be empty
     * @return the display name per user id; an unknown id has no entry
     */
    Map<UUID, String> getDisplayNames(UUID organizationId, Collection<UUID> userIds);

    /**
     * Purpose:
     * Resolves the display names of the people and agents of the organization, deleted users included,
     * for history that keeps naming the person who made a row after that person left.
     *
     * Bigger picture:
     * The versions, reviews, releases and packs pages name the people behind each change. A person who
     * left still proposed that version or gave that review, so the name stays readable there. The lookup
     * is limited to the members of the organization, removed members included, and to its agents, so an
     * id of a user who never belonged to the organization has no entry and another organization's people
     * are never named. {@link #getDisplayNames} keeps leaving deleted users out for its other callers and
     * does not filter on the organization. Both read the users through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService} in one query.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the rows, whose members and agents are named
     * @param userIds        the users; may be empty
     * @return the display name per user id, deleted users included; an unknown id, or an id of a user
     *         outside the organization, has no entry
     */
    Map<UUID, String> getDisplayNamesIncludingDeleted(UUID organizationId, Collection<UUID> userIds);

    /**
     * Resolves the users among the ids that are people, of kind HUMAN, in one query. An agent, and an
     * id with no live user, has no entry, so a caller that serves only people's text leaves both out
     * rather than serving text it cannot tell is a person's.
     *
     * @param userIds the users; may be empty
     * @return the user per id of a person
     */
    Map<UUID, User> getHumanEntitiesByIds(Collection<UUID> userIds);

    /**
     * Purpose:
     * Resolves whether each user is a person or an agent, as a {@link UserKind}, in one query, deleted users included.
     *
     * Bigger picture:
     * A list of another domain, such as the session wall, the plans, the lessons or the agent runs, marks the agents
     * among the users it names next to {@link #getDisplayNamesIncludingDeleted}, so a reader tells agents' work from
     * people's. Those rows are history: a person or an agent that was deleted still made them, so it keeps its kind
     * there as it keeps its name. The lookup is limited to the members of the organization, removed members included,
     * and to its agents, so an id of a user who never belonged to the organization has no entry and another
     * organization's people are never described. The users are read through
     * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIdsIncludingDeleted}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the rows, whose members and agents are described
     * @param userIds        the users; may be empty
     * @return the kind per user id, deleted users included; an unknown id, or an id of a user outside the
     *         organization, has no entry
     */
    Map<UUID, UserKind> getKinds(UUID organizationId, Collection<UUID> userIds);

    /**
     * Purpose:
     * Resolves the {@link OrganizationMemberStatus} each user has in the organization, in one query.
     *
     * Bigger picture:
     * A response such as the machine list shows whether the person behind a row is still a member here. It reads the
     * membership of this organization only, never the user's platform-wide status, which would tell members about the
     * user's other organizations.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param userIds        the users; may be empty
     * @return the status per user id; a user who is no longer a member has no entry
     */
    Map<UUID, OrganizationMemberStatus> getMemberStatuses(UUID organizationId, Collection<UUID> userIds);
}
