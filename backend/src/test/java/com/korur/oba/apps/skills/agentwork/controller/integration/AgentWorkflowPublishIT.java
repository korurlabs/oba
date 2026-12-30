package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.mock_data.RepositoryMocks;
import com.korur.oba.apps.skills.repository.repository.RepositoryRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The path a loop workflow takes from a person to a run: the three workflow files are saved into a draft of
 * the organization's required pack through the pack endpoints, an ADMIN approves the version, which releases
 * every active repository, and the next run starts because the newest release of the repository delivers its
 * workflow. Nothing is written to the pack or release tables directly, so the test fails when the pack
 * endpoints and the gate of a run's start no longer agree on where a workflow lives.
 *
 * A pack mounted in a repository folder may only hold files in its own namespace, and the workflow folder is
 * not in it. Workflows saved into a child pack mounted that way are therefore refused when the change is
 * submitted, and the start of a run still fails with 409 SKL_AGW_026.
 */
class AgentWorkflowPublishIT extends AbstractAgentRunIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String WORKFLOW_NOT_PUBLISHED = "SKL_AGW_026";
    private static final String REASON = "Add the loop workflows of the agent runs";
    private static final String MOUNT_FOLDER = "projects/agents";

    @Autowired
    private RepositoryRepository repositoryRepository;

    private RequestPostProcessor proposerJwt;
    private RequestPostProcessor adminJwt;
    private String agentId;
    private String machineToken;
    private String runId;

    @BeforeEach
    void setUpRun() throws Exception {
        proposerJwt = jwtOf(tenant.member().getUser());
        adminJwt = jwtOf(tenant.admin().getUser());
        agentId = fireableAgent();
        machineToken = issueMachineToken(agentId);
        runId = runIdOf(createTicket(agentId), agentId);
        awaitFired(runId);
        // The base releases its own workflows, which the fire of a run needs; from here on this test must rely
        // only on the releases the endpoints make.
        unpublishAgentWorkflows();
    }

    private static String body(Object... keysAndValues) throws Exception {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index + 1 < keysAndValues.length; index += 2) {
            map.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }
        return JSON.writeValueAsString(map);
    }

    private static String textOf(String name) {
        return "Follow the " + name + " loop from the pack.";
    }

    private String createPack(String name, String parentPackId) throws Exception {
        String request = parentPackId == null ? body("name", name) : body("name", name, "parentPackId", parentPackId);
        return read(mockMvc.perform(in(tenant, post("/skills/packs"), ownerJwt(tenant), request))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private void markRequired(String packId) throws Exception {
        mockMvc.perform(in(tenant, put("/skills/packs/" + packId + "/required"), ownerJwt(tenant),
                "{\"required\":true}")).andExpect(status().isOk());
    }

    /** A member drafts the three loop workflows into the pack; returns the draft's id. */
    private String draftWorkflows(String packId) throws Exception {
        String draftId = read(mockMvc.perform(in(tenant, post("/skills/drafts"), proposerJwt, body("packId", packId)))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        for (String name : new String[] {AgentWorkflowConstant.WORKFLOW_PLAN, AgentWorkflowConstant.WORKFLOW_BUILD,
                AgentWorkflowConstant.WORKFLOW_FIX}) {
            mockMvc.perform(in(tenant, put("/skills/drafts/" + draftId + "/files"), proposerJwt,
                            body("path", ".agents/workflows/" + name + ".md", "content", textOf(name))))
                    .andExpect(status().isOk());
        }
        return draftId;
    }

    private ResultActions submit(String draftId) throws Exception {
        return mockMvc.perform(in(tenant, post("/skills/changes/" + draftId + "/submit"), proposerJwt,
                body("reason", REASON)));
    }

    private String submitWorkflows(String packId) throws Exception {
        String draftId = draftWorkflows(packId);
        submit(draftId).andExpect(status().isOk());
        return draftId;
    }

    private void approve(String versionId) throws Exception {
        mockMvc.perform(in(tenant, post("/skills/changes/" + versionId + "/reviews"), adminJwt,
                        body("decision", "APPROVE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version.status").value("APPROVED"));
    }

    private String startAsAgentBody() throws Exception {
        return body("sessionId", "session-pack");
    }

    /** The workflow paths the newest release of the tenant's plan repository delivers. */
    private List<String> releasedWorkflowPaths() {
        return jdbcTemplate.queryForList("""
                SELECT e->>'path' FROM skills.releases r
                JOIN skills.repositories p ON p.id = r.repository_id
                CROSS JOIN jsonb_array_elements(r.manifest) e
                WHERE p.organization_id = ?::uuid AND p.remote_url = ?
                  AND r.number = (SELECT max(number) FROM skills.releases WHERE repository_id = r.repository_id)
                  AND e->>'path' LIKE '.agents/workflows/%'
                ORDER BY 1
                """, String.class, tenant.id(), "github.com/" + APPROVAL_REPOSITORY);
    }

    /**
     * Workflows submitted into the required pack are not released while their version is in review, so the start of a
     * run fails with 409 SKL_AGW_026 and the run is FAILED. Once an ADMIN approves the version, the newest release
     * delivers the three workflow files, and the start of the next run succeeds with the plan workflow's path and
     * without its text, which leaves that run RUNNING.
     */
    @Test
    void start_workflowsApprovedInTheRequiredPackThroughTheEndpoints_areReleasedAndTheRunStarts() throws Exception {
        String packId = createPack("team-agents", null);
        markRequired(packId);
        String versionId = submitWorkflows(packId);

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"), startAsAgentBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(WORKFLOW_NOT_PUBLISHED));
        assertEquals("FAILED", run(runId).get("state"), "a version in review is not released");

        approve(versionId);
        assertEquals(List.of(".agents/workflows/agent-run-build.md", ".agents/workflows/agent-run-fix.md",
                ".agents/workflows/agent-run-plan.md"), releasedWorkflowPaths());
        // A run is fired only while its workflow is released, so the next run is created after the approval.
        String secondRunId = runIdOf(createTicket(agentId), agentId);
        awaitFired(secondRunId);

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + secondRunId + "/start"), startAsAgentBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workflowPath").value(".agents/workflows/agent-run-plan.md"))
                .andExpect(jsonPath("$.data.workflow").doesNotExist());
        assertEquals("RUNNING", run(secondRunId).get("state"));
    }

    /**
     * Workflows drafted into a child pack that a repository mounts in a folder are refused at submit with
     * MOUNT_PATH_OUTSIDE_NAMESPACE, because the workflow folder is outside that pack's namespace. The start of a run
     * then fails with 409 SKL_AGW_026 naming the plan workflow, the run is FAILED, and the newest release of the plan
     * repository delivers no workflow file.
     */
    @Test
    void start_workflowsInAChildPackMountedInAFolder_areRefusedAtSubmitAndNotServed() throws Exception {
        String requiredPackId = createPack("team-agents", null);
        markRequired(requiredPackId);
        String childPackId = createPack("team-agents-child", requiredPackId);
        Repository repository = RepositoryMocks.repository(tenant.organization().getId(),
                "github.com/o" + uniqueSuffix() + "/r", RepositoryStatus.ACTIVE);
        repository.setId(null);
        repository = repositoryRepository.saveAndFlush(repository);
        mockMvc.perform(in(tenant, put("/skills/repositories/" + repository.getId() + "/packs"), ownerJwt(tenant),
                        "{\"packs\":[{\"packId\":\"" + requiredPackId + "\"},{\"packId\":\"" + childPackId
                                + "\",\"rootPath\":\"" + MOUNT_FOLDER + "\"}]}"))
                .andExpect(status().isOk());
        submit(draftWorkflows(childPackId))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(containsString("MOUNT_PATH_OUTSIDE_NAMESPACE")));

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"), startAsAgentBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(WORKFLOW_NOT_PUBLISHED))
                .andExpect(jsonPath("$.error.errorValues.workflow").value(AgentWorkflowConstant.WORKFLOW_PLAN));

        assertEquals("FAILED", run(runId).get("state"));
        assertEquals(List.of(), releasedWorkflowPaths());
    }
}
