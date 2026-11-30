package com.korur.oba.apps.kazan.agentrun.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.request.AgentWorkflowPublishRequest;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations on the published versions of the loop workflows.
 */
public interface AgentWorkflowVersionService {

    /**
     * Publishes a new version of a workflow and makes it the active one: every run started from now on is
     * served its text. The version before it stays stored, and the runs it was served to keep pointing at it.
     *
     * @param user           the publishing person, an ADMIN or the OWNER; never an agent
     * @param organizationId the organization the version belongs to
     * @param request        the workflow name, text and source commit
     * @return the new version with its number and the SHA-256 of its text
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 for an agent, or
     *         GEN_SEC_003 for a caller below ADMIN
     */
    AgentWorkflowVersionResponse publish(User user, UUID organizationId, AgentWorkflowPublishRequest request);
}
