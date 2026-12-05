package com.korur.oba.shrine.organization.validator;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.constant.OrganizationConstant;
import com.korur.oba.shrine.organization.constant.exception.OrganizationExceptionLogConstant;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.repository.OrganizationRepository;

/**
 * Validator for organization and membership lookups.
 */
@Component
@RequiredArgsConstructor
public class OrganizationValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationValidator.class);

    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository organizationMemberRepository;
    private final LoggingService loggingService;

    /**
     * Ensures the organization exists and returns it.
     */
    public Organization ensureOrganizationExists(UUID organizationId) {
        // Fetch the organization or raise a domain-specific not-found error.
        return organizationRepository.findById(organizationId)
                .orElseThrow(() -> {
                    // Log for observability before throwing the exception.
                    loggingService.warn(
                            LOG_PREFIX,
                            LogLayer.VALIDATOR,
                            OrganizationExceptionLogConstant.ORG_NOT_FOUND,
                            organizationId);
                    // Propagate a NotFoundException with field context.
                    return new NotFoundException(
                            ExceptionDomainOrganizationError.NOT_ORGANIZATION_FOUND,
                            Map.of(OrganizationConstant.FIELD_ORGANIZATION_ID, organizationId));
                });
    }

    /**
     * Ensures the membership exists and returns it.
     */
    public OrganizationMember ensureMemberExists(UUID organizationId, UUID userId) {
        // Fetch membership for an organization and user pair.
        return organizationMemberRepository.findByOrganization_IdAndUser_Id(organizationId, userId)
                .orElseThrow(() -> {
                    // Log for debugging missing membership cases.
                    loggingService.warn(
                            LOG_PREFIX,
                            LogLayer.VALIDATOR,
                            OrganizationExceptionLogConstant.ORG_MEMBER_NOT_FOUND,
                            organizationId,
                            userId);
                    // Propagate a NotFoundException with field context.
                    return new NotFoundException(
                            ExceptionDomainOrganizationError.NOT_ORGANIZATION_MEMBER_FOUND,
                            Map.of(
                                    OrganizationConstant.FIELD_ORGANIZATION_ID, organizationId,
                                    OrganizationConstant.FIELD_ORGANIZATION_USER_ID, userId));
                });
    }

    /**
     * Ensures the user's membership holds at least the given role and returns it. For a handler whose
     * access rule admits a lower role, so that a refusal checked before the role answers first; the access
     * rule has already checked the membership, its status and the organization, so only the role is read.
     *
     * @param organizationId the organization ID
     * @param userId         the user ID
     * @param minimumRole    the lowest role allowed
     * @return the membership
     * @throws NotFoundException  if the membership does not exist
     * @throws ForbiddenException GEN_SEC_003 if the role is below the minimum
     */
    public OrganizationMember ensureMemberRoleAtLeast(UUID organizationId, UUID userId,
            OrganizationMemberRole minimumRole) {
        OrganizationMember member = ensureMemberExists(organizationId, userId);
        if (!member.getRole().isAtLeast(minimumRole)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, OrganizationExceptionLogConstant.MEMBER_ROLE_BELOW_REQUIRED,
                    organizationId, userId, member.getRole(), minimumRole);
            throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                    Map.of(OrganizationConstant.FIELD_REQUIRED_ROLE, minimumRole.name(),
                            OrganizationConstant.FIELD_ACTUAL_ROLE, member.getRole().name()));
        }
        return member;
    }

    /**
     * Ensures only an OWNER grants the OWNER role. An ADMIN still changes the other roles, so the
     * endpoint admits an ADMIN and this check refuses the OWNER role to anyone below OWNER.
     *
     * @param actorRole     the role of the requesting actor in this organization
     * @param requestedRole the role being granted
     * @throws ForbiddenException ORG_SEC_007 if the role is OWNER and the actor is not an OWNER
     */
    public void ensureOnlyOwnerGrantsOwner(OrganizationMemberRole actorRole, OrganizationMemberRole requestedRole) {
        if (requestedRole == OrganizationMemberRole.OWNER && actorRole != OrganizationMemberRole.OWNER) {
            // Log the rejected OWNER grant.
            loggingService.warn(
                    LOG_PREFIX,
                    LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.ORG_OWNER_ROLE_GRANT_REFUSED,
                    actorRole);
            // Propagate a ForbiddenException with field context.
            throw new ForbiddenException(
                    ExceptionDomainOrganizationError.SEC_ONLY_OWNER_CAN_GRANT_OWNER,
                    Map.of(
                            OrganizationConstant.FIELD_REQUIRED_ROLE, OrganizationMemberRole.OWNER.name(),
                            OrganizationConstant.FIELD_ACTUAL_ROLE, actorRole.name()));
        }
    }

    /**
     * Ensures the requesting user is not updating their own role.
     */
    public void ensureNotSelfRoleUpdate(UUID requestingUserId, UUID targetUserId) {
        if (requestingUserId.equals(targetUserId)) {
            // Log the rejected self-update attempt.
            loggingService.error(
                    LOG_PREFIX,
                    LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.ORG_CANNOT_UPDATE_OWN_ROLE,
                    requestingUserId);
            // Propagate a ForbiddenException with field context.
            throw new ForbiddenException(
                    ExceptionDomainOrganizationError.SEC_CANNOT_UPDATE_OWN_ROLE,
                    Map.of(OrganizationConstant.FIELD_ORGANIZATION_USER_ID, requestingUserId));
        }
    }

    /**
     * Ensures the organization is active (not disabled).
     * Used before disabling to guard against double-disable.
     *
     * @param organization the organization to validate
     * @throws ConflictException if the organization is already disabled
     */
    public void ensureOrganizationIsActive(Organization organization) {
        if (organization.getStatus() == OrganizationStatus.DISABLED) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.ORG_ALREADY_DISABLED,
                    organization.getId());
            throw new ConflictException(
                    ExceptionDomainOrganizationError.STA_ORG_ALREADY_DISABLED,
                    Map.of(OrganizationConstant.FIELD_ORGANIZATION_ID, organization.getId()));
        }
    }

    /**
     * Ensures the organization is disabled.
     * Used before enabling to guard against enabling an already-active organization.
     *
     * @param organization the organization to validate
     * @throws ConflictException if the organization is not disabled
     */
    public void ensureOrganizationIsDisabled(Organization organization) {
        if (organization.getStatus() != OrganizationStatus.DISABLED) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.ORG_NOT_DISABLED,
                    organization.getId());
            throw new ConflictException(
                    ExceptionDomainOrganizationError.STA_ORG_NOT_DISABLED,
                    Map.of(OrganizationConstant.FIELD_ORGANIZATION_ID, organization.getId()));
        }
    }

    /**
     * Ensures the organization member is active (not disabled).
     * Used before disabling to guard against double-disable.
     *
     * @param member the organization member to validate
     * @throws ConflictException if the member is already disabled
     */
    public void ensureMemberIsActive(OrganizationMember member) {
        if (member.getStatus() == OrganizationMemberStatus.DISABLED) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.MEMBER_ALREADY_DISABLED,
                    member.getId());
            throw new ConflictException(
                    ExceptionDomainOrganizationError.STA_MEMBER_ALREADY_DISABLED,
                    Map.of(OrganizationConstant.FIELD_ORGANIZATION_MEMBER_ID, member.getId()));
        }
    }

    /**
     * Ensures the organization member is disabled.
     * Used before enabling to guard against enabling an already-active member.
     *
     * @param member the organization member to validate
     * @throws ConflictException if the member is not disabled
     */
    public void ensureMemberIsDisabled(OrganizationMember member) {
        if (member.getStatus() != OrganizationMemberStatus.DISABLED) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.MEMBER_NOT_DISABLED,
                    member.getId());
            throw new ConflictException(
                    ExceptionDomainOrganizationError.STA_MEMBER_NOT_DISABLED,
                    Map.of(OrganizationConstant.FIELD_ORGANIZATION_MEMBER_ID, member.getId()));
        }
    }

    /**
     * Ensures the user is an owner of the organization.
     * Used by lifecycle operations that bypass OrganizationAccessService.
     *
     * @param organizationId the organization ID
     * @param userId         the user ID
     * @throws NotFoundException if the membership does not exist
     * @throws ForbiddenException if the member is not an owner
     */
    public void ensureUserIsOwner(UUID organizationId, UUID userId) {
        OrganizationMember member = ensureMemberExists(organizationId, userId);
        if (member.getRole() != OrganizationMemberRole.OWNER) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.ORG_INSUFFICIENT_PERMISSIONS,
                    organizationId, userId);
            throw new ForbiddenException(
                    ExceptionDomainOrganizationError.SEC_INSUFFICIENT_PERMISSIONS,
                    Map.of(
                            OrganizationConstant.FIELD_ORGANIZATION_ID, organizationId,
                            OrganizationConstant.FIELD_ORGANIZATION_USER_ID, userId));
        }
    }

    /**
     * Ensures an admin actor cannot modify an OWNER-role member.
     * Only OWNER actors may take action (role change, removal, status change, restore)
     * on another OWNER's membership.
     *
     * @param actorRole    the role of the requesting actor in this organization
     * @param targetMember the membership being acted upon
     * @throws ForbiddenException if the target is an OWNER and the actor is not an OWNER
     */
    public void ensureAdminCannotModifyOwner(OrganizationMemberRole actorRole, OrganizationMember targetMember) {
        if (targetMember.getRole() == OrganizationMemberRole.OWNER && actorRole != OrganizationMemberRole.OWNER) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.ADMIN_CANNOT_MODIFY_OWNER,
                    targetMember.getId());
            throw new ForbiddenException(
                    ExceptionDomainOrganizationError.SEC_ADMIN_CANNOT_MODIFY_OWNER,
                    Map.of(
                            OrganizationConstant.FIELD_ORGANIZATION_MEMBER_ID, targetMember.getId().toString(),
                            OrganizationConstant.FIELD_ORGANIZATION_ROLE, targetMember.getRole().toString()));
        }
    }

    /**
     * Ensures the member is not the sole owner of the organization.
     * Used before leave/remove to prevent orphaning an organization.
     *
     * @param organizationId the organization ID
     * @param member         the member attempting to leave
     * @throws ConflictException if the member is the sole owner
     */
    public void ensureNotSoleOwner(UUID organizationId, OrganizationMember member) {
        if (member.getRole() == OrganizationMemberRole.OWNER) {
            long ownerCount = organizationMemberRepository.countActiveOwners(organizationId);
            if (ownerCount <= 1) {
                loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                        OrganizationExceptionLogConstant.MEMBER_SOLE_OWNER,
                        organizationId, member.getId());
                throw new ConflictException(
                        ExceptionDomainOrganizationError.STA_SOLE_OWNER_CANNOT_LEAVE,
                        Map.of(OrganizationConstant.FIELD_ORGANIZATION_ID, organizationId));
            }
        }
    }

    /**
     * Ensures an action that takes an active OWNER out of that role (a demotion or a removal) leaves the
     * organization at least one other active OWNER. It locks the organization row first, so two owners
     * demoting or removing each other at the same moment are serialized and the second one is refused.
     * A target that is not an active OWNER does not change the count and passes.
     *
     * @param organizationId the organization ID
     * @param member         the membership being demoted or removed
     * @throws ConflictException ORG_STA_008 if the member is the last active owner
     */
    public void ensureNotLastOwner(UUID organizationId, OrganizationMember member) {
        if (member.getRole() != OrganizationMemberRole.OWNER || member.getStatus() != OrganizationMemberStatus.ACTIVE) {
            return;
        }
        organizationRepository.lockById(organizationId);
        long ownerCount = organizationMemberRepository.countActiveOwners(organizationId);
        if (ownerCount <= 1) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.MEMBER_LAST_OWNER,
                    organizationId, member.getId());
            throw new ConflictException(
                    ExceptionDomainOrganizationError.STA_LAST_OWNER_CANNOT_BE_DEMOTED,
                    Map.of(OrganizationConstant.FIELD_ORGANIZATION_ID, organizationId));
        }
    }

    /**
     * Ensures that no other live member of the organization holds the GitHub login, ignoring case as the
     * unique index does. The member being changed may keep its own login, and members of other
     * organizations are not looked at, so the answer tells nothing about another tenant.
     *
     * @param organizationId the organization ID
     * @param githubLogin    the login to set
     * @param memberId       the membership being changed
     * @throws ConflictException ORG_STA_007 if another live member of the organization holds the login
     */
    public void ensureGithubLoginFree(UUID organizationId, String githubLogin, UUID memberId) {
        boolean takenByOther = organizationMemberRepository.findByOrganizationIdAndGithubLogin(organizationId, githubLogin)
                .filter(holder -> !holder.getId().equals(memberId))
                .isPresent();
        if (takenByOther) {
            throw githubLoginTaken(organizationId, githubLogin, memberId);
        }
    }

    /**
     * Refuses a write that failed on the GitHub login index. A parallel request can take the login after
     * {@link #ensureGithubLoginFree} passed, so the index gives the same 409; the caller passes any other
     * integrity failure on.
     *
     * @param exception      the failure of the write
     * @param organizationId the organization ID
     * @param githubLogin    the login that was set
     * @param memberId       the membership being changed
     * @throws ConflictException ORG_STA_007 when the violated constraint is the GitHub login index
     */
    public void ensureNoGithubLoginConflict(DataIntegrityViolationException exception, UUID organizationId,
            String githubLogin, UUID memberId) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                if (OrganizationConstant.GITHUB_LOGIN_UNIQUE_INDEX.equalsIgnoreCase(violation.getConstraintName())) {
                    throw githubLoginTaken(organizationId, githubLogin, memberId);
                }
                return;
            }
            cause = cause.getCause();
        }
    }

    private ConflictException githubLoginTaken(UUID organizationId, String githubLogin, UUID memberId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, OrganizationExceptionLogConstant.MEMBER_GITHUB_LOGIN_TAKEN,
                organizationId, githubLogin, memberId);
        return new ConflictException(ExceptionDomainOrganizationError.STA_GITHUB_LOGIN_TAKEN,
                Map.of(OrganizationConstant.FIELD_GITHUB_LOGIN, githubLogin));
    }
}
