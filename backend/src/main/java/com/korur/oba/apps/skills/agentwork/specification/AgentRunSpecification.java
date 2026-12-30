package com.korur.oba.apps.skills.agentwork.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;

/**
 * Filters of the agent runs list. Every list is limited to one organization.
 */
public final class AgentRunSpecification {

    private AgentRunSpecification() {
    }

    private static Specification<AgentRun> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    private static Specification<AgentRun> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(AgentRunConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    private static Specification<AgentRun> byAgent(UUID agentUserId) {
        if (agentUserId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(AgentRunConstant.FIELD_AGENT_USER_ID), agentUserId);
    }

    private static Specification<AgentRun> byState(AgentRunState state) {
        if (state == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(AgentRunConstant.FIELD_STATE), state);
    }

    private static Specification<AgentRun> byKind(AgentRunKind kind) {
        if (kind == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(AgentRunConstant.FIELD_KIND), kind);
    }

    /**
     * Leaves out the runs of agents the reader does not own, unless the reader reads every run. A reader
     * who owns no agent and reads not every run is refused before the list, so the ids are never empty here.
     *
     * @param readsEveryRun whether the reader is an ADMIN or OWNER of the organization
     * @param ownedAgentIds the agents the reader owns now
     */
    private static Specification<AgentRun> byAgentOwner(boolean readsEveryRun, Collection<UUID> ownedAgentIds) {
        if (readsEveryRun) {
            return noOp();
        }
        return (root, query, cb) -> root.get(AgentRunConstant.FIELD_AGENT_USER_ID).in(ownedAgentIds);
    }

    /**
     * The runs of the organization the reader may see.
     *
     * @param organizationId the organization of the request
     * @param readsEveryRun  whether the reader is an ADMIN or OWNER of the organization
     * @param ownedAgentIds  the agents the reader owns now
     * @return the specification
     */
    public static Specification<AgentRun> readableBy(UUID organizationId, boolean readsEveryRun,
            Collection<UUID> ownedAgentIds) {
        return byOrganization(organizationId).and(byAgentOwner(readsEveryRun, ownedAgentIds));
    }

    /**
     * The runs that pass every filter of the request. It narrows {@link #readableBy}, which limits the list
     * to one organization and to the runs the reader may see.
     *
     * @param request the filters
     * @return the specification
     */
    public static Specification<AgentRun> filterBy(AgentRunQueryRequest request) {
        return byAgent(request.getAgentUserId())
                .and(byState(request.getState()))
                .and(byKind(request.getKind()));
    }
}
