package com.korur.oba.shrine.organization.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberGithubLoginUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberRoleUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationMemberResponse;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Write operations for organization membership management.
 */
public interface OrganizationMemberService {

    /**
     * Removes a member from an organization (soft delete).
     * The membership record becomes invisible to all queries.
     * Requires ADMIN or OWNER role; only an OWNER removes an OWNER, and the last active OWNER is never removed.
     */
    void removeMember(User actor, UUID organizationId, UUID userId);

    /**
     * Restores a previously soft-deleted membership. A person whose last membership it was is active again and gets
     * the organization as their default when they have none, unless they never finished onboarding.
     * Requires ADMIN or OWNER role.
     */
    void restoreMember(User actor, UUID organizationId, UUID userId);

    /**
     * Brings back a removed membership without the GitHub login it held. The removed member released the
     * login, so another member may hold it by now; an administrator states it again after the person returns.
     * When the membership held a login, its clearing is audited as a login change by the actor. Checks no
     * access: the restore endpoint and an accepted invitation call it after their own checks.
     */
    void restoreMemberWithoutGithubLogin(User actor, UUID organizationId, OrganizationMember deletedMember);

    /**
     * Updates a member's lifecycle status (enable/disable).
     * DISABLED: suspends the member's access.
     * ACTIVE: reactivates a disabled member, who gets the organization as their default when they have none.
     * Requires ADMIN or OWNER role.
     */
    void updateMemberStatus(User actor, UUID organizationId, UUID userId, OrganizationMemberStatus newStatus);

    /**
     * Allows a user to leave an organization voluntarily.
     * Fails if the user is the sole OWNER.
     */
    void leaveOrganization(User user, UUID organizationId);

    /**
     * Changes a member's role in an organization.
     * Requires ADMIN or OWNER role. Only an OWNER grants OWNER or changes another OWNER's role, the last
     * active OWNER is never demoted, nobody changes their own role, and an agent is never a target.
     */
    OrganizationMemberResponse changeMemberRole(User user, UUID organizationId, UUID userId,
            OrganizationMemberRoleUpdateRequest request);

    /**
     * Sets or clears the GitHub login of a person's membership of the organization; a null login clears it.
     * Only that membership changes, so the login counts in this organization only. The caller is a person,
     * never an agent, and holds ADMIN or OWNER here, and only a person holds a login.
     *
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the actor
     *         is an agent, checked first; GEN_SEC_003 when the actor holds neither ADMIN nor OWNER
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException AGT_VAL_001 when the
     *         member is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException ORG_STA_007 when another
     *         live member of the organization holds the login, ignoring case
     */
    OrganizationMemberResponse updateMemberGithubLogin(User actor, UUID organizationId, UUID userId,
            OrganizationMemberGithubLoginUpdateRequest request);

    /**
     * Updates a person's membership of the organization as a full update: the positions the person holds, such as
     * CISO, are replaced by the given ones, and an empty list clears them. Kazan shows them next to the owner of a
     * compliance risk and refuses an INTERNAL_AUDITOR as owner or approver, so only a person with ADMIN or OWNER of
     * this organization updates a membership, and an agent neither updates one nor has its own updated.
     *
     * @param actor          the caller
     * @param organizationId the organization
     * @param userId         the person whose membership changes
     * @param request        the membership as it is from now on
     * @return the updated member
     */
    OrganizationMemberResponse updateMember(User actor, UUID organizationId, UUID userId,
            OrganizationMemberUpdateRequest request);

    /**
     * Persists an organization member entity.
     * Used by other domains that manage membership without full access control checks.
     */
    OrganizationMember saveMember(OrganizationMember member);
}
