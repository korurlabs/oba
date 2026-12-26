package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.service.AppAccessRevocationService;
import com.korur.oba.shrine.access.service.AppAccessService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.constant.UserConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.exception.ExceptionDomainIdentityError;
import com.korur.oba.shrine.identity.repository.UserRepository;
import com.korur.oba.shrine.organization.constant.service.OrganizationMemberServiceLogConstant;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberGithubLoginUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberRoleUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationMemberResponse;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.event.AccessGrantedEvent;
import com.korur.oba.shrine.organization.event.AccessRevokedEvent;
import com.korur.oba.shrine.organization.event.MemberRoleChangedEvent;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.mapper.OrganizationMemberMapper;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.service.OrganizationMemberService;
import com.korur.oba.shrine.organization.validator.OrganizationEmailPolicyValidator;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

/**
 * Implements write operations for organization membership management.
 *
 * Every change that ends a user's access to an organization (removal, leaving, disabling)
 * publishes {@link AccessRevokedEvent}, so state built on that access, such as open
 * realtime sessions, is torn down once the change commits. A role change keeps the organization
 * but can take apps away, through the app's minimum role or the owner's grant-free access, so it
 * publishes {@link com.korur.oba.shrine.access.event.AppAccessRevokedEvent} for each app the member lost.
 *
 * An agent's membership is managed on the Agents page, so remove, restore, status and role refuse an
 * agent target, and an agent cannot leave on its own; see {@link AgentValidator}.
 *
 * A GitHub login belongs to one membership: an administrator sets it for their own organization only, a
 * removed member releases it, and a restored membership comes back without it.
 */
@Service
@RequiredArgsConstructor
public class OrganizationMemberServiceImpl implements OrganizationMemberService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationMemberServiceImpl.class);

    private final OrganizationMemberRepository organizationMemberRepository;
    private final UserRepository userRepository;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final OrganizationValidator organizationValidator;
    private final OrganizationEmailPolicyValidator organizationEmailPolicyValidator;
    private final AppAccessService appAccessService;
    private final AppAccessQueryService appAccessQueryService;
    private final AppAccessRevocationService appAccessRevocationService;
    private final AuditLogMapper auditLogMapper;
    private final AuditService auditService;
    private final AgentValidator agentValidator;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void removeMember(User actor, UUID organizationId, UUID userId) {
        OrganizationMember member = organizationValidator.ensureMemberExists(organizationId, userId);
        agentValidator.ensureTargetIsNotAgent(member.getUser(), AgentConstant.ACTION_MEMBER_REMOVE);
        OrganizationMember actorMember = organizationValidator.ensureMemberExists(organizationId, actor.getId());
        organizationValidator.ensureAdminCannotModifyOwner(actorMember.getRole(), member);
        organizationValidator.ensureNotLastOwner(organizationId, member);

        Map<String, Object> oldValues = Map.of(
                "role", member.getRole().name(),
                "status", member.getStatus().name());

        // Soft delete the membership.
        organizationMemberRepository.delete(member);

        // Clear default organization if needed.
        clearDefaultOrganizationIfNeeded(userId, organizationId);

        // Drop the user's group rows and direct grants, so a later rejoin starts with no app access.
        appAccessService.removeMemberAccess(actor, organizationId, userId);

        publishAccessRevoked(userId, organizationId);

        auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(),
                OrganizationMemberServiceLogConstant.AUDIT_ACTION_MEMBER_REMOVED,
                OrganizationMemberServiceLogConstant.AUDIT_ENTITY_TYPE, member.getId(), oldValues,
                Map.of("softDeleted", true)));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OrganizationMemberServiceLogConstant.ORG_MEMBER_REMOVED,
                organizationId, member.getId());
    }

    @Override
    @Transactional
    public void restoreMember(User actor, UUID organizationId, UUID userId) {
        OrganizationMember deletedMember = organizationMemberRepository
                .findDeletedByOrgIdAndUserId(organizationId, userId)
                .orElseThrow(() -> new NotFoundException(
                        ExceptionDomainOrganizationError.NOT_DELETED_MEMBER_FOUND,
                        Map.of("organizationId", organizationId, "userId", userId)));
        // The user of a deleted agent is deleted with it and loads as null. Without a user the agent
        // check cannot see the agent, and the membership would come back active for no one.
        User memberUser = deletedMember.getUser();
        if (memberUser == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                    OrganizationMemberServiceLogConstant.ORG_MEMBER_RESTORE_USER_MISSING,
                    organizationId, userId);
            throw new NotFoundException(ExceptionDomainIdentityError.NOT_USER_FOUND,
                    Map.of(UserConstant.FIELD_USER_DATABASE_ID, userId));
        }
        agentValidator.ensureTargetIsNotAgent(memberUser, AgentConstant.ACTION_MEMBER_RESTORE);

        OrganizationMember actorMember = organizationValidator.ensureMemberExists(organizationId, actor.getId());
        organizationValidator.ensureAdminCannotModifyOwner(actorMember.getRole(), deletedMember);
        // The membership comes back with its stored role, so the e-mail policy in force now must admit it.
        organizationEmailPolicyValidator.ensureEmailAllowedForRole(organizationId, memberUser.getEmail(),
                deletedMember.getRole());

        restoreMemberWithoutGithubLogin(actor, organizationId, deletedMember);
        // Losing the last membership had sent the person back to onboarding, without a default organization.
        returnToOrganization(memberUser, organizationId, deletedMember.getStatus());

        auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(),
                OrganizationMemberServiceLogConstant.AUDIT_ACTION_MEMBER_RESTORED,
                OrganizationMemberServiceLogConstant.AUDIT_ENTITY_TYPE, deletedMember.getId(),
                Map.of("softDeleted", true),
                Map.of("softDeleted", false)));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OrganizationMemberServiceLogConstant.ORG_MEMBER_RESTORED,
                organizationId, deletedMember.getId());
    }

    @Override
    @Transactional
    public void restoreMemberWithoutGithubLogin(User actor, UUID organizationId, OrganizationMember deletedMember) {
        // Read before the restore: the statement clears the column, not the loaded entity.
        String clearedLogin = deletedMember.getGithubLogin();
        organizationMemberRepository.restoreByIdWithoutGithubLogin(deletedMember.getId());
        if (clearedLogin != null) {
            auditGithubLoginChange(actor, organizationId, deletedMember.getId(), clearedLogin, null);
        }
        // The restored member can use the apps again
        publishAccessGranted(deletedMember.getUser().getId(), organizationId);
    }

    @Override
    @Transactional
    public void updateMemberStatus(User actor, UUID organizationId, UUID userId, OrganizationMemberStatus newStatus) {
        OrganizationMember member = organizationValidator.ensureMemberExists(organizationId, userId);
        agentValidator.ensureTargetIsNotAgent(member.getUser(), AgentConstant.ACTION_MEMBER_STATUS);
        OrganizationMember actorMember = organizationValidator.ensureMemberExists(organizationId, actor.getId());
        organizationValidator.ensureAdminCannotModifyOwner(actorMember.getRole(), member);

        Map<String, Object> oldValues = Map.of("status", member.getStatus().name());

        if (newStatus == OrganizationMemberStatus.DISABLED) {
            organizationValidator.ensureMemberIsActive(member);
            organizationValidator.ensureNotLastOwner(organizationId, member);

            member.setStatus(OrganizationMemberStatus.DISABLED);
            organizationMemberRepository.save(member);

            clearDefaultOrganizationIfNeeded(userId, organizationId);

            publishAccessRevoked(userId, organizationId);

            auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(),
                    OrganizationMemberServiceLogConstant.AUDIT_ACTION_MEMBER_DISABLED,
                    OrganizationMemberServiceLogConstant.AUDIT_ENTITY_TYPE, member.getId(), oldValues,
                    Map.of("status", OrganizationMemberStatus.DISABLED.name())));

            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    OrganizationMemberServiceLogConstant.ORG_MEMBER_DISABLED,
                    organizationId, member.getId());

        } else if (newStatus == OrganizationMemberStatus.ACTIVE) {
            organizationValidator.ensureMemberIsDisabled(member);

            member.setStatus(OrganizationMemberStatus.ACTIVE);
            organizationMemberRepository.save(member);

            // Disabling had taken the organization away as their default.
            returnToOrganization(member.getUser(), organizationId, OrganizationMemberStatus.ACTIVE);

            // The member can use the apps again
            publishAccessGranted(userId, organizationId);

            auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(),
                    OrganizationMemberServiceLogConstant.AUDIT_ACTION_MEMBER_ENABLED,
                    OrganizationMemberServiceLogConstant.AUDIT_ENTITY_TYPE, member.getId(), oldValues,
                    Map.of("status", OrganizationMemberStatus.ACTIVE.name())));

            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    OrganizationMemberServiceLogConstant.ORG_MEMBER_ENABLED,
                    organizationId, member.getId());

        } else {
            throw new ValidationException(ExceptionDomainOrganizationError.VAL_INVALID_MEMBER_STATUS,
                    Map.of("status", newStatus.name()));
        }
    }

    @Override
    @Transactional
    public void leaveOrganization(User user, UUID organizationId) {
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_ORGANIZATION_LEAVE);
        OrganizationMember member = organizationValidator.ensureMemberExists(organizationId, user.getId());

        // Prevent sole owner from leaving.
        organizationValidator.ensureNotSoleOwner(organizationId, member);

        Map<String, Object> oldValues = Map.of(
                "role", member.getRole().name(),
                "status", member.getStatus().name());

        // Soft delete the membership.
        organizationMemberRepository.delete(member);

        // Clear default organization if needed.
        clearDefaultOrganizationIfNeeded(user.getId(), organizationId);

        // Drop the user's group rows and direct grants, so a later rejoin starts with no app access.
        appAccessService.removeMemberAccess(user, organizationId, user.getId());

        publishAccessRevoked(user.getId(), organizationId);

        auditService.log(auditLogMapper.toRequest(organizationId, user.getId(),
                OrganizationMemberServiceLogConstant.AUDIT_ACTION_MEMBER_LEFT,
                OrganizationMemberServiceLogConstant.AUDIT_ENTITY_TYPE, member.getId(), oldValues,
                Map.of("softDeleted", true)));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OrganizationMemberServiceLogConstant.ORG_MEMBER_LEFT,
                organizationId, member.getId());
    }

    @Override
    @Transactional
    public OrganizationMemberResponse changeMemberRole(User user, UUID organizationId, UUID userId,
            OrganizationMemberRoleUpdateRequest request) {
        organizationValidator.ensureNotSelfRoleUpdate(user.getId(), userId);

        OrganizationMember member = organizationValidator.ensureMemberExists(organizationId, userId);
        agentValidator.ensureTargetIsNotAgent(member.getUser(), AgentConstant.ACTION_MEMBER_ROLE);
        OrganizationMember actorMember = organizationValidator.ensureMemberExists(organizationId, user.getId());
        // Only an owner changes an owner's role or grants the OWNER role.
        organizationValidator.ensureAdminCannotModifyOwner(actorMember.getRole(), member);
        organizationValidator.ensureOnlyOwnerGrantsOwner(actorMember.getRole(), request.role());
        // A demotion of an owner leaves at least one other active owner.
        if (request.role() != OrganizationMemberRole.OWNER) {
            organizationValidator.ensureNotLastOwner(organizationId, member);
        }
        // A raise must be admitted by the e-mail policy; a lowering always passes.
        organizationEmailPolicyValidator.ensureRoleRaiseAllowed(organizationId, member, request.role());

        Map<App, Set<UUID>> holdersBefore = appAccessQueryService.findAppHolders(
                organizationId, EnumSet.allOf(App.class), Set.of(userId));

        member.setRole(request.role());
        member = organizationMemberRepository.save(member);

        appAccessRevocationService.publishLostAppAccess(organizationId, holdersBefore);
        // Something may be open to the new role only, or no longer
        applicationEventPublisher.publishEvent(new MemberRoleChangedEvent(userId, organizationId));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OrganizationMemberServiceLogConstant.ORG_MEMBER_ROLE_CHANGED,
                organizationId, member.getId(), request.role());

        return organizationMemberMapper.toResponse(member);
    }

    @Override
    @Transactional
    public OrganizationMember saveMember(OrganizationMember member) {
        OrganizationMember saved = organizationMemberRepository.save(member);
        // A new or restored member can use the apps from now on
        publishAccessGrantedIfActive(saved);
        return saved;
    }

    @Override
    @Transactional
    public OrganizationMemberResponse updateMemberGithubLogin(User actor, UUID organizationId, UUID userId,
            OrganizationMemberGithubLoginUpdateRequest request) {
        // Before the role check, so an agent is refused as an agent whatever role its membership holds.
        agentValidator.ensureCallerIsNotAgent(actor, AgentConstant.ACTION_MEMBER_GITHUB_LOGIN);
        organizationValidator.ensureMemberRoleAtLeast(organizationId, actor.getId(), OrganizationMemberRole.ADMIN);
        OrganizationMember member = organizationValidator.ensureMemberExists(organizationId, userId);
        agentValidator.ensureTargetIsNotAgent(member.getUser(), AgentConstant.ACTION_MEMBER_GITHUB_LOGIN);

        String githubLogin = request.githubLogin();
        if (githubLogin != null) {
            organizationValidator.ensureGithubLoginFree(organizationId, githubLogin, member.getId());
        }
        String oldLogin = member.getGithubLogin();
        member.setGithubLogin(githubLogin);
        OrganizationMember saved;
        try {
            // Flushed, so a parallel request that took the login after the check fails on the index here.
            saved = organizationMemberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException exception) {
            organizationValidator.ensureNoGithubLoginConflict(exception, organizationId, githubLogin, member.getId());
            throw exception;
        }

        auditGithubLoginChange(actor, organizationId, saved.getId(), oldLogin, githubLogin);

        return organizationMemberMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public OrganizationMemberResponse updateMember(User actor, UUID organizationId, UUID userId,
            OrganizationMemberUpdateRequest request) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OrganizationMemberServiceLogConstant.ORG_MEMBER_UPDATING,
                organizationId, userId, actor.getId());

        // Refuse an agent caller before the role check, so it is refused as an agent whatever role it holds.
        agentValidator.ensureCallerIsNotAgent(actor, AgentConstant.ACTION_MEMBER_UPDATE);
        // Only an administrator updates a membership.
        organizationValidator.ensureMemberRoleAtLeast(organizationId, actor.getId(), OrganizationMemberRole.ADMIN);
        // The person must be a member of this organization.
        OrganizationMember member = organizationValidator.ensureMemberExists(organizationId, userId);
        // Only a person holds a position, since only a person owns a risk.
        agentValidator.ensureTargetIsNotAgent(member.getUser(), AgentConstant.ACTION_MEMBER_UPDATE);

        // Keep the old positions for the audit entry, in the order of the position list.
        List<OrganizationMemberPosition> oldPositions = organizationMemberMapper.toPositionsInOrder(member.getPositions());
        // Apply the full update: the request names every position the person holds, and an empty list clears them.
        organizationMemberMapper.updateEntity(member, request);
        OrganizationMember saved = organizationMemberRepository.save(member);
        // The new positions in the order of the position list, for the audit entry.
        List<OrganizationMemberPosition> newPositions = organizationMemberMapper.toPositionsInOrder(saved.getPositions());

        // Audit the change, so every position shown next to a risk owner names who set it.
        auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(),
                OrganizationMemberServiceLogConstant.AUDIT_ACTION_MEMBER_UPDATED,
                OrganizationMemberServiceLogConstant.AUDIT_ENTITY_TYPE, saved.getId(),
                positionValues(oldPositions), positionValues(newPositions)));
        // Log the outcome.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OrganizationMemberServiceLogConstant.ORG_MEMBER_UPDATED,
                organizationId, saved.getId(), newPositions.size());

        return organizationMemberMapper.toResponse(saved);
    }

    /**
     * The audit values of a member's positions: the positions by name, an empty list when none is held, so the entry
     * shows cleared positions as well as set ones.
     */
    private static Map<String, Object> positionValues(List<OrganizationMemberPosition> positions) {
        List<String> positionNames = new ArrayList<>();
        // Store each position by its name, the value the position list and the API use.
        for (OrganizationMemberPosition position : positions) {
            positionNames.add(position.name());
        }
        Map<String, Object> values = new HashMap<>();
        values.put(OrganizationMemberServiceLogConstant.AUDIT_FIELD_POSITIONS, positionNames);
        return values;
    }

    /**
     * Audits and logs a change of a membership's GitHub login, whether an administrator set or cleared it or
     * a restore cleared it, so every change of the login an approval trusts names who made it.
     */
    private void auditGithubLoginChange(User actor, UUID organizationId, UUID memberId, String oldLogin,
            String newLogin) {
        auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(),
                OrganizationMemberServiceLogConstant.AUDIT_ACTION_MEMBER_GITHUB_LOGIN_CHANGED,
                OrganizationMemberServiceLogConstant.AUDIT_ENTITY_TYPE, memberId,
                githubLoginValues(oldLogin), githubLoginValues(newLogin)));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OrganizationMemberServiceLogConstant.ORG_MEMBER_GITHUB_LOGIN_CHANGED,
                organizationId, memberId, newLogin != null);
    }

    /**
     * The audit values of a GitHub login: the login itself, kept as a null value when unset, so the entry
     * shows a cleared login as well as a set one.
     */
    private static Map<String, Object> githubLoginValues(String githubLogin) {
        Map<String, Object> values = new HashMap<>();
        values.put(OrganizationMemberServiceLogConstant.AUDIT_FIELD_GITHUB_LOGIN, githubLogin);
        return values;
    }

    private void publishAccessGranted(UUID userId, UUID organizationId) {
        applicationEventPublisher.publishEvent(AccessGrantedEvent.member(userId, organizationId));
    }

    private void publishAccessGrantedIfActive(OrganizationMember member) {
        // A disabled membership gives no access
        if (member.getStatus() == OrganizationMemberStatus.ACTIVE) {
            applicationEventPublisher.publishEvent(AccessGrantedEvent.member(member.getUser().getId(),
                    member.getOrganization().getId()));
        }
    }

    private void publishAccessRevoked(UUID userId, UUID organizationId) {
        applicationEventPublisher.publishEvent(AccessRevokedEvent.member(userId, organizationId));
    }

    private void clearDefaultOrganizationIfNeeded(UUID userId, UUID organizationId) {
        // Reassign default org to next available membership, or NULL if none exist.
        // Uses native query to avoid EAGER collection merge issues after soft-delete.
        userRepository.reassignDefaultOrganization(userId, organizationId);

        // The membership was already soft-deleted, so findByUser_Id auto-filters it.
        // If no remaining active memberships, revert user to pending onboarding.
        if (organizationMemberRepository.findByUser_Id(userId).isEmpty()) {
            userRepository.changeUserStatus(userId, UserStatus.ACTIVE, UserStatus.PENDING_ONBOARDING);
        }
    }

    /**
     * Undoes {@link #clearDefaultOrganizationIfNeeded} for a person whose membership came back, so they can open
     * the apps again without onboarding a second time.
     */
    private void returnToOrganization(User user, UUID organizationId, OrganizationMemberStatus memberStatus) {
        // Somebody who never finished onboarding still has to do it.
        if (!hasFinishedOnboarding(user)) {
            return;
        }
        userRepository.changeUserStatus(user.getId(), UserStatus.PENDING_ONBOARDING, UserStatus.ACTIVE);
        // Only an active membership may become the default; a disabled one would block every request.
        if (memberStatus == OrganizationMemberStatus.ACTIVE) {
            userRepository.setDefaultOrganizationIfMissing(user.getId(), organizationId);
        }
    }

    /**
     * Whether a person ever finished onboarding. It is the only way from pending to active and it requires both
     * names, which stay with the person when the status goes back.
     */
    private static boolean hasFinishedOnboarding(User user) {
        UserProfile profile = user.getProfile();
        // A person without any profile value is loaded without a profile.
        return profile != null && StringUtils.hasText(profile.getFirstName())
                && StringUtils.hasText(profile.getLastName());
    }
}
