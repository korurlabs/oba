package com.korur.oba.shrine.agent.support;

// 1. Framework-level
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.support.AbstractTenantIT;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base of the agent integration tests: an organization per test, agents created through the real
 * endpoints as the OWNER or through {@link AbstractTenantIT#createAgent}, and their tokens issued through
 * the token endpoint.
 */
public abstract class AbstractAgentIT extends AbstractTenantIT {

    protected static final String ROUTINE_ID = "trig_01AbCdEfGh";
    protected static final String WORKFLOW_SOURCE_COMMIT = "0123456789abcdef0123456789abcdef01234567";

    protected RequestPostProcessor ownerJwt(Tenant tenant) {
        return jwtOf(tenant.owner().getUser());
    }

    protected static String createBody(String name, String flow, String provider, String apps) {
        return "{\"name\":\"" + name + "\",\"flow\":\"" + flow + "\",\"provider\":\"" + provider
                + "\",\"role\":\"CYBERSECURITY_ENGINEER\",\"apps\":[" + apps + "]}";
    }

    /** A create body that names the person the agent works for. */
    protected static String createBody(String name, String flow, String provider, String apps, String ownerUserId) {
        return "{\"name\":\"" + name + "\",\"flow\":\"" + flow + "\",\"provider\":\"" + provider
                + "\",\"role\":\"CYBERSECURITY_ENGINEER\",\"apps\":[" + apps + "],\"ownerUserId\":\"" + ownerUserId
                + "\"}";
    }

    /** The user id of the tenant's OWNER, an ACTIVE person who may own the tenant's agents. */
    protected static String ownerUserId(Tenant tenant) {
        return tenant.owner().getUser().getId().toString();
    }

    /**
     * Makes the tenant's OWNER, an ACTIVE person and an ACTIVE member, the owner of the agent. A routine
     * fires only for an agent with such an owner.
     */
    protected void giveAgentToTenantOwner(Tenant tenant, String agentId) {
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                ownerUserId(tenant), agentId);
    }

    /** Issues the token of an agent as the OWNER and returns the plaintext, shown once. */
    protected String issueToken(Tenant tenant, String agentId) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/organizations/" + tenant.id() + "/agents/" + agentId + "/token"),
                        ownerJwt(tenant), null))
                .andExpect(status().isCreated()).andReturn(), "$.data.token");
    }

    /**
     * Publishes a version of every loop workflow in the tenant's organization as its OWNER, so its agent
     * runs are fired and started; a run whose workflow has no published version fails instead.
     */
    protected void publishAgentWorkflows(Tenant tenant) throws Exception {
        for (String name : List.of(AgentWorkflowConstant.WORKFLOW_PLAN, AgentWorkflowConstant.WORKFLOW_BUILD,
                AgentWorkflowConstant.WORKFLOW_FIX)) {
            mockMvc.perform(in(tenant, post("/kazan/agent-workflows"), ownerJwt(tenant),
                            workflowBody(name, "Follow the " + name + " loop.")))
                    .andExpect(status().isCreated());
        }
    }

    /** A publish body for the workflow with the given text. */
    protected static String workflowBody(String name, String content) {
        return "{\"name\":\"" + name + "\",\"content\":\"" + content + "\",\"sourceCommit\":\""
                + WORKFLOW_SOURCE_COMMIT + "\"}";
    }

    protected static String uniqueAgentName() {
        return "agent " + uniqueSuffix();
    }
}
