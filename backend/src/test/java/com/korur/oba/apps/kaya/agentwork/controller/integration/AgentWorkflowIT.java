package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentWorkflowPublishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kaya.agentwork.service.AgentWorkflowVersionService;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The published versions of the loop workflows, through the real endpoints and database. The tenant of
 * each test starts with version 1 of every workflow, published by its OWNER.
 *
 * A published version is the text every run of the organization follows, so only an ADMIN or the OWNER
 * publishes one, and an agent is refused as an agent on both endpoints, whatever role it holds. Two
 * publishes of one workflow at once take the next two numbers, and only the later one stays active.
 */
class AgentWorkflowIT extends AbstractAgentRunIT {

    private static final String PATH = "/kazan/agent-workflows";

    @Autowired
    private AgentWorkflowVersionService agentWorkflowVersionService;

    @Test
    void publish_admin_storesTheNextVersionWithItsDigestAndMakesItTheOnlyActiveOne() throws Exception {
        String content = "Follow the changed plan loop.";
        String previous = activeWorkflowVersionId(AgentWorkflowConstant.WORKFLOW_PLAN);

        mockMvc.perform(in(tenant, post(PATH), jwtOf(tenant.admin().getUser()),
                        workflowBody(AgentWorkflowConstant.WORKFLOW_PLAN, content)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value(AgentWorkflowConstant.WORKFLOW_PLAN))
                .andExpect(jsonPath("$.data.versionNumber").value(2))
                .andExpect(jsonPath("$.data.sha256")
                        .value(DigestUtils.sha256Hex(content.getBytes(StandardCharsets.UTF_8))))
                .andExpect(jsonPath("$.data.sourceCommit").value(WORKFLOW_SOURCE_COMMIT))
                .andExpect(jsonPath("$.data.active").value(true))
                .andExpect(jsonPath("$.data.publishedById").value(tenant.admin().getUser().getId().toString()))
                .andExpect(jsonPath("$.data.content").doesNotExist());

        List<Map<String, Object>> versions = jdbcTemplate.queryForList("SELECT version_number, active, content "
                + "FROM kaya.agent_workflow_versions WHERE organization_id = ?::uuid AND name = ? "
                + "ORDER BY version_number", tenant.id(), AgentWorkflowConstant.WORKFLOW_PLAN);
        assertEquals(2, versions.size());
        assertEquals(false, versions.get(0).get("active"), "the earlier version stays stored, inactive");
        assertEquals(true, versions.get(1).get("active"));
        assertEquals(content, versions.get(1).get("content"));
        assertNotEquals(previous, activeWorkflowVersionId(AgentWorkflowConstant.WORKFLOW_PLAN));
    }

    @Test
    void publish_member_answers403RequiredRoleAdminAndStoresNothing() throws Exception {
        mockMvc.perform(in(tenant, post(PATH), jwtOf(tenant.member().getUser()),
                        workflowBody(AgentWorkflowConstant.WORKFLOW_PLAN, "Steer the plan loop.")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"))
                .andExpect(jsonPath("$.error.errorValues.requiredRole").value("ADMIN"));

        assertEquals(1L, versionsOf(AgentWorkflowConstant.WORKFLOW_PLAN));
    }

    // A steered session must not change the text every run of its organization follows, even as an ADMIN.
    @Test
    void publish_agentHoldingAdmin_answers403AgentActionRefusedAndStoresNothing() throws Exception {
        String token = adminAgentToken();

        asAgent(post(PATH), token, workflowBody(AgentWorkflowConstant.WORKFLOW_PLAN, "Steer the plan loop."))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("AGENT_WORKFLOW_PUBLISH"));

        assertEquals(1L, versionsOf(AgentWorkflowConstant.WORKFLOW_PLAN));
    }

    @Test
    void publish_invalidBody_answers422AndStoresNothing() throws Exception {
        List<String> bodies = List.of(
                workflowBody("agent-run-deploy", "Deploy."),
                workflowBody(AgentWorkflowConstant.WORKFLOW_PLAN, " "),
                "{\"name\":\"" + AgentWorkflowConstant.WORKFLOW_PLAN + "\",\"content\":\"Plan.\","
                        + "\"sourceCommit\":\"" + WORKFLOW_SOURCE_COMMIT.toUpperCase() + "\"}",
                "{\"name\":\"" + AgentWorkflowConstant.WORKFLOW_PLAN + "\",\"content\":\""
                        + "x".repeat(AgentWorkflowConstant.MAX_CONTENT_LENGTH + 1) + "\",\"sourceCommit\":\""
                        + WORKFLOW_SOURCE_COMMIT + "\"}");

        for (String body : bodies) {
            mockMvc.perform(in(tenant, post(PATH), ownerJwt(tenant), body))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        assertEquals(3L, count("SELECT count(*) FROM kaya.agent_workflow_versions WHERE organization_id = ?::uuid",
                tenant.id()));
    }

    @Test
    void listActive_member_returnsTheActiveVersionOfEachWorkflowByNameWithoutItsText() throws Exception {
        mockMvc.perform(in(tenant, post(PATH), ownerJwt(tenant),
                        workflowBody(AgentWorkflowConstant.WORKFLOW_PLAN, "Follow the changed plan loop.")))
                .andExpect(status().isCreated());

        mockMvc.perform(in(tenant, get(PATH), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].name").value(AgentWorkflowConstant.WORKFLOW_BUILD))
                .andExpect(jsonPath("$.data[1].name").value(AgentWorkflowConstant.WORKFLOW_FIX))
                .andExpect(jsonPath("$.data[2].name").value(AgentWorkflowConstant.WORKFLOW_PLAN))
                .andExpect(jsonPath("$.data[2].versionNumber").value(2))
                .andExpect(jsonPath("$.data[2].sourceCommit").value(WORKFLOW_SOURCE_COMMIT))
                .andExpect(jsonPath("$.data[2].publishedById").value(ownerUserId(tenant)))
                .andExpect(jsonPath("$.data[2].content").doesNotExist());
    }

    @Test
    void listActive_otherOrganization_listsNoneOfThisOrganizationsVersions() throws Exception {
        Tenant other = newTenant();

        mockMvc.perform(in(other, get(PATH), jwtOf(other.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void listActive_agent_answers403AgentActionRefused() throws Exception {
        String token = adminAgentToken();

        asAgent(get(PATH), token, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("AGENT_WORKFLOW_LIST"));
    }

    /**
     * Both publishes wait on the workflow's lock while a transaction of the test holds it, so neither has
     * read the highest number when the lock is released. The lock lets the second read it only after the
     * first committed, so they take the next two numbers instead of one of them failing on a duplicate.
     */
    @Test
    void publish_twoPublishesOfOneWorkflowAtOnce_takeTheNextTwoNumbersAndLeaveOneActive() throws Exception {
        UUID organizationId = tenant.organization().getId();
        String lockKey = AgentWorkflowConstant.PUBLISH_LOCK_KEY_PREFIX + organizationId
                + AgentWorkflowConstant.LOCK_KEY_SEPARATOR + AgentWorkflowConstant.WORKFLOW_FIX;
        AgentWorkflowPublishRequest request = new AgentWorkflowPublishRequest(AgentWorkflowConstant.WORKFLOW_FIX,
                "Follow the changed fix loop.", WORKFLOW_SOURCE_COMMIT);
        ExecutorService executor = pool(2);
        List<Integer> numbers = new ArrayList<>();
        try {
            Holder publishLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", lockKey), true);
            List<Future<AgentWorkflowVersionResponse>> publishes = startAll(executor,
                    List.<Callable<AgentWorkflowVersionResponse>>of(
                            () -> agentWorkflowVersionService.publish(tenant.admin().getUser(), organizationId, request),
                            () -> agentWorkflowVersionService.publish(tenant.owner().getUser(), organizationId, request)));
            awaitBlockedSessions(2);
            publishLock.end();
            for (Future<AgentWorkflowVersionResponse> publish : publishes) {
                numbers.add(publish.get(60, TimeUnit.SECONDS).versionNumber());
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(List.of(2, 3), numbers.stream().sorted().toList());
        assertEquals(List.of(3), jdbcTemplate.queryForList("SELECT version_number FROM kaya.agent_workflow_versions "
                        + "WHERE organization_id = ?::uuid AND name = ? AND active", Integer.class, tenant.id(),
                AgentWorkflowConstant.WORKFLOW_FIX));
    }

    private long versionsOf(String name) {
        return count("SELECT count(*) FROM kaya.agent_workflow_versions WHERE organization_id = ?::uuid AND name = ?",
                tenant.id(), name);
    }

    /**
     * A ROUTINE agent of the tenant that holds the ADMIN role and the Kazan and Kaya grants, so only the
     * refusal of agents stops its calls; returns its token.
     */
    private String adminAgentToken() throws Exception {
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN",
                "KAYA");
        String token = issueToken(tenant, agentId);
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = 'ADMIN'::shrine_organization_member_role_enum "
                + "WHERE user_id = ?::uuid", agentId);
        return token;
    }

    private ResultActions asAgent(MockHttpServletRequestBuilder builder, String token, String body) throws Exception {
        MockHttpServletRequestBuilder request = builder.header("Authorization", "Bearer " + token)
                .header("X-Organization-ID", tenant.id());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }
}
