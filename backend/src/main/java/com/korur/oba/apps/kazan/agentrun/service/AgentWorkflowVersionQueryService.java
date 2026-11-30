package com.korur.oba.apps.kazan.agentrun.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kazan.agentrun.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read operations on the published versions of the loop workflows.
 */
public interface AgentWorkflowVersionQueryService {

    /**
     * Lists the active version of each workflow of the organization, without the text, ordered by name. A
     * workflow that was never published is not listed.
     *
     * @param user           the reading person; never an agent
     * @param organizationId the organization
     * @return the active versions with their publishers
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 for an agent
     */
    List<AgentWorkflowVersionResponse> listActive(User user, UUID organizationId);

    /**
     * Finds the version a run of the kind is served: the organization's active version of the workflow that
     * kind follows.
     *
     * @param organizationId the organization of the run
     * @param kind           the kind of the run
     * @return the active version with its text, or empty when that workflow has no published version
     */
    Optional<AgentWorkflowVersion> findActive(UUID organizationId, AgentRunKind kind);

    /**
     * Finds a version of the organization by its id, active or not: the version a started run was served
     * and recorded, which its brief keeps serving after a later publish.
     *
     * @param organizationId the organization of the run
     * @param id             the version id the run recorded
     * @return the version with its text, or empty when the organization has no such version
     */
    Optional<AgentWorkflowVersion> findById(UUID organizationId, UUID id);
}
