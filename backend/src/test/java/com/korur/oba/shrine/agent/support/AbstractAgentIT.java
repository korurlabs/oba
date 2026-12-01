package com.korur.oba.shrine.agent.support;

// 1. Framework-level
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AgentWorkflowFixture;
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
     * Puts every loop workflow into the tenant's required pack as its OWNER proposed it, so its agent runs
     * are fired and started; a run whose workflow no required pack delivers fails instead.
     */
    protected void publishAgentWorkflows(Tenant tenant) {
        AgentWorkflowFixture.publishAll(jdbcTemplate, UUID.fromString(tenant.id()),
                UUID.fromString(ownerUserId(tenant)));
    }

    protected static String uniqueAgentName() {
        return "agent " + uniqueSuffix();
    }
}
