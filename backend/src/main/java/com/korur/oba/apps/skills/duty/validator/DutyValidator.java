package com.korur.oba.apps.skills.duty.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.duty.constant.DutyExceptionLogConstant;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.repository.DutyRepository;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.repository.validator.RepositoryValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Holds the checks of the duty domain: the duty exists in the organization, a change is based on its stored version,
 * and its agent, named person and repository can be used.
 *
 * Bigger picture:
 * Called by the duty services as one step each, so every read and write refuses alike. The database does not check that
 * a reference belongs to the organization, so these checks keep out what another organization owns.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-28
 */
@Component
@RequiredArgsConstructor
public class DutyValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyValidator.class);

    private final DutyRepository dutyRepository;
    private final UserQueryService userQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AgentValidator agentValidator;
    private final AppAccessValidator appAccessValidator;
    private final RepositoryQueryService repositoryQueryService;
    private final RepositoryValidator repositoryValidator;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the duty of the organization with this id, or refuses with 404.
     *
     * Bigger picture:
     * Another organization's duty is refused exactly like an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @return the duty
     * @throws NotFoundException if the organization has no duty with this id
     */
    public Duty ensureDutyExists(UUID organizationId, UUID dutyId) {
        Optional<Duty> duty = dutyRepository.findByIdAndOrganizationId(dutyId, organizationId);
        // Another organization's duty reads as missing, so its existence does not leak.
        if (duty.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyExceptionLogConstant.DUTY_NOT_FOUND, dutyId);
            throw new NotFoundException(ExceptionDomainSkillsError.NOT_DUTY_FOUND);
        }
        return duty.get();
    }

    /**
     * Purpose:
     * Returns the duty of the organization with this id, locked until the transaction ends, or refuses with 404.
     *
     * Bigger picture:
     * The caller waits for a change of the duty that is being saved and then decides on the newest state. This must be
     * the first read of the duty in the transaction: a duty that is already loaded is not refreshed, and when it was
     * changed since, the read fails with an optimistic lock failure. Another organization's duty is refused exactly
     * like an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @return the locked duty
     * @throws NotFoundException if the organization has no duty with this id
     */
    public Duty ensureDutyExistsForUpdate(UUID organizationId, UUID dutyId) {
        Optional<Duty> duty = dutyRepository.findByIdAndOrganizationIdForUpdate(dutyId, organizationId);
        // Another organization's duty reads as missing, so its existence does not leak.
        if (duty.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyExceptionLogConstant.DUTY_NOT_FOUND, dutyId);
            throw new NotFoundException(ExceptionDomainSkillsError.NOT_DUTY_FOUND);
        }
        return duty.get();
    }

    /**
     * Purpose:
     * Refuses a change that is based on another version of the duty than the stored one.
     *
     * Bigger picture:
     * Without it, a client that read the duty before someone else changed it would overwrite that change unseen.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param duty    the stored duty
     * @param version the version the client read
     * @throws ConflictException if the versions differ
     */
    public void ensureVersion(Duty duty, long version) {
        // Any other version, older or newer, means the client did not see what it is about to replace.
        if (duty.getVersion() != version) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyExceptionLogConstant.DUTY_VERSION_OUTDATED,
                    duty.getId(), duty.getVersion(), version);
            throw new ConflictException(ExceptionDomainSkillsError.STA_DUTY_VERSION_OUTDATED);
        }
    }

    /**
     * Purpose:
     * Refuses an agent that is not active in the organization or has no access to Skills.
     *
     * Bigger picture:
     * An unknown id, a person and an agent of another organization are refused alike, so the answer does not tell
     * whether the id exists elsewhere. The agent reads its run from Skills, so it needs access to it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the duty
     * @param agentUserId    the user id of the agent
     * @throws ValidationException if the agent is not active or has no access to Skills
     */
    public void ensureAgentUsable(UUID organizationId, UUID agentUserId) {
        Optional<User> agent = userQueryService.findAgent(organizationId, agentUserId);
        // The lookup also finds a disabled agent, so its status is checked here.
        if (agent.isEmpty() || agent.get().getStatus() != UserStatus.ACTIVE) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyExceptionLogConstant.DUTY_AGENT_NOT_ACTIVE, agentUserId);
            throw new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_AGENT_NOT_ACTIVE);
        }
        // An agent without access to Skills could not read the run it has to do.
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.SKILLS, List.of(agentUserId));
    }

    /**
     * Purpose:
     * Refuses a named person who is not an active person of the organization or has no access to Skills.
     *
     * Bigger picture:
     * The named person is told in Skills when the duty needs attention, so an agent or someone who left cannot be named.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the duty
     * @param namedUserId    the user id of the named person
     * @throws ValidationException if the person is not active or has no access to Skills
     */
    public void ensureNamedUserUsable(UUID organizationId, UUID namedUserId) {
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, namedUserId);
        // Someone who is no member is refused like a member who is an agent or not active.
        if (!agentValidator.isActivePersonMember(member.orElse(null))) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyExceptionLogConstant.DUTY_NAMED_USER_NOT_ACTIVE_PERSON, namedUserId);
            throw new ValidationException(ExceptionDomainSkillsError.VAL_DUTY_NAMED_USER_NOT_ACTIVE_PERSON);
        }
        // A person without access to Skills would never see that the duty needs attention.
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.SKILLS, List.of(namedUserId));
    }

    /**
     * Purpose:
     * Refuses a repository that the organization does not have or that is archived.
     *
     * Bigger picture:
     * The foreign key of the duty does not look at the organization, so only this check keeps out the repository of
     * another one.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the duty
     * @param repositoryId   the repository the runs work in
     * @throws NotFoundException   if the organization has no such repository
     * @throws ValidationException if the repository is archived
     */
    public void ensureRepositoryUsable(UUID organizationId, UUID repositoryId) {
        // The lookup refuses an unknown repository and one of another organization alike.
        Repository repository = repositoryQueryService.getEntityById(organizationId, repositoryId);
        // An archived repository takes no new work.
        repositoryValidator.ensureRepositoryNotArchived(organizationId, repository);
    }

    /**
     * Purpose:
     * Refuses a change that gives the duty a new agent, named person or repository it cannot use.
     *
     * Bigger picture:
     * A reference that stays the same is not checked, so an agent that is now disabled, a person who left or an archived
     * repository does not block an unrelated correction.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param duty    the stored duty, not yet changed
     * @param request the requested new state
     * @throws NotFoundException   if the organization does not have the new repository
     * @throws ValidationException if the new agent, named person or repository cannot be used
     */
    public void ensureChangedReferencesUsable(Duty duty, DutyUpdateRequest request) {
        // A new agent must be able to do the runs.
        ensureNewAgentUsable(duty, request.agentUserId());
        // A new named person must be able to act when the duty needs attention.
        ensureNewNamedUserUsable(duty, request.namedUserId());
        // A new repository must be open for work.
        ensureNewRepositoryUsable(duty, request.repositoryId());
    }

    private void ensureNewAgentUsable(Duty duty, UUID requestedAgentUserId) {
        // The agent the duty already has is left alone.
        if (!duty.getAgentUserId().equals(requestedAgentUserId)) {
            ensureAgentUsable(duty.getOrganizationId(), requestedAgentUserId);
        }
    }

    private void ensureNewNamedUserUsable(Duty duty, UUID requestedNamedUserId) {
        // The person the duty already names is left alone.
        if (!duty.getNamedUserId().equals(requestedNamedUserId)) {
            ensureNamedUserUsable(duty.getOrganizationId(), requestedNamedUserId);
        }
    }

    private void ensureNewRepositoryUsable(Duty duty, UUID requestedRepositoryId) {
        // The repository the duty already works in is left alone.
        if (!duty.getRepositoryId().equals(requestedRepositoryId)) {
            ensureRepositoryUsable(duty.getOrganizationId(), requestedRepositoryId);
        }
    }
}
