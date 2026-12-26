package com.korur.oba.shrine.identity.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.AgentRole;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

public interface UserService {

    /**
     * Activates a user after onboarding completion.
     * Transitions status from PENDING_ONBOARDING to ACTIVE.
     */
    User activateUser(UUID userId);

    /**
     * Sets the default organization for a user.
     */
    void setDefaultOrganization(UUID userId, UUID organizationId);

    /**
     * Prepares a user for the deletion of one of their organizations.
     * When that organization is the user's default, the default moves to another organization
     * with an active membership, or to none. An active user left without any other membership
     * goes back to {@link UserStatus#PENDING_ONBOARDING}; a disabled one stays disabled.
     * The change is made on the managed user, so the caller's transaction never flushes a user
     * that still references the organization it deletes.
     */
    void applyOrganizationDeletion(UUID userId, UUID organizationId);

    /**
     * Gives a person whose membership came back what its loss took away, so they can open the apps again without
     * onboarding a second time: the status goes from {@link UserStatus#PENDING_ONBOARDING} back to
     * {@link UserStatus#ACTIVE}, and the organization becomes their default when they have none.
     * A person who never finished onboarding still has to do it, and an account with any other status keeps it.
     *
     * @param userId           the person
     * @param organizationId   the organization they are a member of again
     * @param membershipStatus the status of that membership; only an active one gives a default organization
     */
    void applyMembershipReturn(UUID userId, UUID organizationId, OrganizationMemberStatus membershipStatus);

    /**
     * Creates the ACTIVE user of an agent: kind AGENT, no Keycloak account, the agent's organization as
     * its default organization, and the name as its first name. The row is flushed, so a name another
     * live agent of the organization holds fails here on the unique index.
     *
     * @param email       a unique address no person can own, under which the agent is stored
     * @param name        the agent name
     * @param agentDetail role, flow, provider, organization and creator of the agent
     * @return the saved agent user
     * @throws org.springframework.dao.DataIntegrityViolationException when the name is taken
     */
    User createAgentUser(String email, String name, UserAgentDetail agentDetail);

    /**
     * Changes the name, role or status of an agent user; a null argument leaves that value unchanged.
     * Flow, provider and organization never change. The row is flushed, so a taken name fails here.
     *
     * @param agent  the agent user
     * @param name   the new name, or null
     * @param role   the new role, or null
     * @param status the new status, ACTIVE or DISABLED, or null
     * @return the saved agent user
     * @throws org.springframework.dao.DataIntegrityViolationException when the name is taken
     */
    User updateAgentUser(User agent, String name, AgentRole role, UserStatus status);

    /**
     * Sets or clears the owner of an agent user, the person the agent works for. The row is flushed.
     *
     * @param agent       the agent user
     * @param ownerUserId the owner's user id, or null for none
     * @return the saved agent user
     */
    User updateAgentOwner(User agent, UUID ownerUserId);

    /**
     * Soft-deletes an agent user, and with it its memberships.
     *
     * @param agent the agent user
     */
    void deleteAgentUser(User agent);
}
