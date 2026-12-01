package com.korur.oba.apps.kaya.agentwork.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowExceptionLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.constant.OrganizationConstant;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Validation for the loop workflows: who may publish a version, and the refusal of a run whose workflow has
 * no published version.
 */
@Component
@RequiredArgsConstructor
public class AgentWorkflowVersionValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentWorkflowVersionValidator.class);

    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures the caller is an ADMIN or the OWNER of the organization. A published version becomes the text
     * every run of the organization follows, so publishing one is an administrator's decision; a MEMBER only
     * reads which versions are active.
     *
     * @param organizationId the organization the version is published in
     * @param user           the caller
     * @throws ForbiddenException GEN_SEC_003 when the caller's role is below ADMIN
     */
    public void ensurePublisherIsAdmin(UUID organizationId, User user) {
        OrganizationMemberRole role = organizationMemberQueryService.findMember(organizationId, user.getId())
                .map(OrganizationMember::getRole)
                .orElse(null);
        if (role != null && role.isAtLeast(OrganizationMemberRole.ADMIN)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentWorkflowExceptionLogConstant.PUBLISHER_NOT_ADMIN,
                organizationId, user.getId(), role);
        throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                Map.of(OrganizationConstant.FIELD_REQUIRED_ROLE, OrganizationMemberRole.ADMIN.name()));
    }

    /**
     * Returns the refusal of a run's start when its workflow has no published version. The caller ends the run
     * as FAILED first; the refusal tells the session to stop instead of following a workflow of its checkout.
     *
     * @param run          the run whose workflow is missing
     * @param workflowName the name of that workflow
     * @return a ConflictException with STA_AGENT_WORKFLOW_NOT_PUBLISHED
     */
    public ConflictException workflowNotPublished(AgentRun run, String workflowName) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentWorkflowExceptionLogConstant.WORKFLOW_NOT_PUBLISHED,
                run.getId(), run.getOrganizationId(), workflowName);
        return new ConflictException(ExceptionDomainKayaError.AGW_WORKFLOW_NOT_PUBLISHED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentWorkflowConstant.FIELD_WORKFLOW, workflowName));
    }
}
