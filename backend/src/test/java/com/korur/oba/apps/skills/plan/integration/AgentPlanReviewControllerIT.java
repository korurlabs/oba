package com.korur.oba.apps.skills.plan.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.agentwork.support.AgentPlanFixture;

/**
 * The reviewer agent reads a version of an agent's plan and gives its verdict over HTTP with its machine token,
 * in the place of an admin. A verdict is stored in the reviewer agent's name and queues the agent's next run the
 * way an admin's decision does. Every refusal is checked to leave the plan open and undecided.
 */
class AgentPlanReviewControllerIT extends AbstractAgentRunIT {

    private static final String AGENT_PLAN_REVIEWS = "/skills/delivery/agent-plan-reviews";
    private static final String FOLDER_ENTRY = APPROVAL_REPOSITORY + ":apps/web";

    @Autowired
    private AgentReviewProperties agentReviewProperties;

    private UUID configuredAgentUserId;
    private List<String> configuredRepositories;
    private String reviewerAgentId;
    private String machineToken;
    private String planAgentId;

    @BeforeEach
    void setUpReviewer() throws Exception {
        reviewerAgentId = fireableAgent();
        machineToken = issueMachineToken(reviewerAgentId);
        planAgentId = fireableAgent();

        configuredAgentUserId = agentReviewProperties.getAgentUserId();
        agentReviewProperties.setAgentUserId(UUID.fromString(reviewerAgentId));
        // The reviewer agent decides plans only for the repositories on its review list.
        configuredRepositories = agentReviewProperties.getRepositories();
        agentReviewProperties.setRepositories(List.of(APPROVAL_REPOSITORY));
    }

    @AfterEach
    void restoreReviewer() {
        agentReviewProperties.setAgentUserId(configuredAgentUserId);
        agentReviewProperties.setRepositories(configuredRepositories);
    }

    /**
     * A ticket of the plan agent whose first PLAN run a person cancelled, so the ticket has no open run and a
     * verdict can queue the next one.
     */
    private String ticketWithEndedPlanRun() throws Exception {
        String ticketId = createTicket(planAgentId);
        String runId = runIdOf(ticketId, planAgentId);
        awaitFired(runId);
        mockMvc.perform(in(tenant, post(ticketRunsPath(ticketId) + "/" + runId + "/cancel"), ownerJwt(tenant),
                        null))
                .andExpect(status().isOk());
        return ticketId;
    }

    /** Version 1 of the ticket's AGENT plan, written by the ticket's plan run, decided as asked. */
    private AgentPlanFixture.Stored plan(String ticketId, AgentPlanFixture.Decision decision) {
        return plan(ticketId, decision, null);
    }

    /** The same version 1, with the files the plan expects to change, or null for none. */
    private AgentPlanFixture.Stored plan(String ticketId, AgentPlanFixture.Decision decision, String[] fileScope) {
        UUID run = UUID.fromString(jdbcTemplate.queryForObject("""
                SELECT id::text FROM skills.agent_runs WHERE ticket_id = ?::uuid
                ORDER BY created_at ASC LIMIT 1
                """, String.class, ticketId));
        return AgentPlanFixture.insert(jdbcTemplate, UUID.fromString(tenant.id()), UUID.fromString(ticketId),
                UUID.fromString(planAgentId), run, APPROVAL_REPOSITORY, "b".repeat(64), decision,
                UUID.fromString(ownerUserId(tenant)), fileScope);
    }

    private static String verdict(AgentPlanFixture.Stored stored, String decision, String comment) {
        String commentField = comment == null ? "" : ",\"comment\":\"" + comment + "\"";
        return "{\"planId\":\"" + stored.planId() + "\",\"versionId\":\"" + stored.planVersionId()
                + "\",\"decision\":\"" + decision + "\"" + commentField + "}";
    }

    /** The review state of the plan and the person and words of its newest decision. */
    private Map<String, Object> stored(UUID planId) {
        return jdbcTemplate.queryForMap("""
                SELECT p.review_state::text AS state,
                       (SELECT f.reviewer_id::text FROM skills.plan_feedback f WHERE f.plan_id = p.id
                        AND f.decision <> 'COMMENT'::plan_plan_feedback_decision_enum
                        ORDER BY f.created_at DESC LIMIT 1) AS decided_by,
                       (SELECT f.comment FROM skills.plan_feedback f WHERE f.plan_id = p.id
                        AND f.decision <> 'COMMENT'::plan_plan_feedback_decision_enum
                        ORDER BY f.created_at DESC LIMIT 1) AS decision_comment
                FROM skills.plans p WHERE p.id = ?
                """, planId);
    }

    private void assertStillOpen(UUID planId) {
        Map<String, Object> plan = stored(planId);
        assertEquals("OPEN", plan.get("state"));
        assertNull(plan.get("decided_by"));
    }

    private long runsOfKind(String ticketId, String kind) {
        return count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = ?::skills_agent_run_kind_enum", ticketId, kind);
    }

    private void awaitRunsOfKind(String ticketId, String kind, long expected) {
        Awaitility.await().atMost(Duration.ofSeconds(15)).until(() -> runsOfKind(ticketId, kind) == expected);
    }

    @Test
    @DisplayName("The reviewer agent reads the latest version with its text, the ticket key and the repository")
    void get_reviewerAgentReadsTheLatestVersion_answers200() throws Exception {
        // Arrange: an open plan at version 1.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE);

        // Act and Assert: the reviewer agent reads the version with its machine token.
        mockMvc.perform(asAgent(machineToken,
                        get(AGENT_PLAN_REVIEWS + "/" + plan.planId() + "/versions/" + plan.planVersionId()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.planId").value(plan.planId().toString()))
                .andExpect(jsonPath("$.data.versionId").value(plan.planVersionId().toString()))
                .andExpect(jsonPath("$.data.latest").value(true))
                .andExpect(jsonPath("$.data.reviewState").value("OPEN"))
                .andExpect(jsonPath("$.data.ticket.title").value(TITLE))
                .andExpect(jsonPath("$.data.repository").value(APPROVAL_REPOSITORY))
                .andExpect(jsonPath("$.data.content").value("plan"));
    }

    @Test
    @DisplayName("Another agent may not read the plan: 403 SKL_AGW_045")
    void get_anotherAgent_answers403() throws Exception {
        // Arrange: an open plan, and a machine token of an agent that is not the reviewer.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE);
        String otherToken = issueMachineToken(fireableAgent());

        // Act and Assert: the other agent is refused.
        mockMvc.perform(asAgent(otherToken,
                        get(AGENT_PLAN_REVIEWS + "/" + plan.planId() + "/versions/" + plan.planVersionId()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_045"));
    }

    @Test
    @DisplayName("The reviewer agent's approval with an empty comment answers 201, approves the plan in its name "
            + "and queues the BUILD run")
    void post_reviewerAgentApproves_answers201AndQueuesTheBuild() throws Exception {
        // Arrange: an open plan at version 1.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE);

        // Act: the reviewer agent approves with the empty comment the command line sends.
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS), verdict(plan, "APPROVE", "")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.planId").value(plan.planId().toString()))
                .andExpect(jsonPath("$.data.versionId").value(plan.planVersionId().toString()))
                .andExpect(jsonPath("$.data.decision").value("APPROVE"));

        // Assert: the plan is approved by the reviewer agent without a comment, and one BUILD run is queued.
        Map<String, Object> stored = stored(plan.planId());
        assertEquals("APPROVED", stored.get("state"));
        assertEquals(reviewerAgentId, stored.get("decided_by"));
        assertNull(stored.get("decision_comment"));
        awaitRunsOfKind(ticketId, "BUILD", 1L);
    }

    @Test
    @DisplayName("The reviewer agent's request for changes answers 201, keeps the comment and queues a new PLAN run")
    void post_reviewerAgentRequestsChanges_answers201AndQueuesANewPlanRun() throws Exception {
        // Arrange: an open plan at version 1.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE);

        // Act: the reviewer agent sends the plan back with a comment.
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS),
                        verdict(plan, "REQUEST_CHANGES", "Add the migration first.")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.decision").value("REQUEST_CHANGES"));

        // Assert: the plan is sent back with the comment, and the agent plans again.
        Map<String, Object> stored = stored(plan.planId());
        assertEquals("CHANGES_REQUESTED", stored.get("state"));
        assertEquals("Add the migration first.", stored.get("decision_comment"));
        awaitRunsOfKind(ticketId, "PLAN", 2L);
    }

    @Test
    @DisplayName("Another agent's verdict is refused with 403 SKL_AGW_045 and the plan stays open")
    void post_anotherAgent_answers403AndLeavesThePlanOpen() throws Exception {
        // Arrange: an open plan, and a machine token of an agent that is not the reviewer.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE);
        String otherToken = issueMachineToken(fireableAgent());

        // Act and Assert: the other agent is refused.
        mockMvc.perform(asAgent(otherToken, post(AGENT_PLAN_REVIEWS), verdict(plan, "APPROVE", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_045"));
        assertStillOpen(plan.planId());
    }

    @Test
    @DisplayName("A person's machine token is refused with 403 SKL_AGW_045 and the plan stays open")
    void post_person_answers403AndLeavesThePlanOpen() throws Exception {
        // Arrange: an open plan, and a machine token of a person of the organization.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE);
        String personToken = issueMachineToken(personId());

        // Act and Assert: the person is refused.
        mockMvc.perform(asAgent(personToken, post(AGENT_PLAN_REVIEWS), verdict(plan, "APPROVE", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_045"));
        assertStillOpen(plan.planId());
    }

    @Test
    @DisplayName("A verdict on version 1 after version 2 was proposed answers 409 SKL_PLN_001")
    void post_olderVersion_answers409() throws Exception {
        // Arrange: a plan whose version 2 replaced version 1.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored first = plan(ticketId, AgentPlanFixture.Decision.NONE);
        AgentPlanFixture.addVersion(jdbcTemplate, UUID.fromString(tenant.id()), UUID.fromString(ticketId),
                UUID.fromString(planAgentId), UUID.fromString(runIdOf(ticketId, planAgentId)), first.planId(), 2,
                APPROVAL_REPOSITORY, "b".repeat(64), null);

        // Act and Assert: the verdict on version 1 is refused.
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS), verdict(first, "APPROVE", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_PLN_001"));
        assertStillOpen(first.planId());
    }

    @Test
    @DisplayName("A verdict on a plan an admin already approved answers 409 SKL_PLN_005")
    void post_decidedPlan_answers409() throws Exception {
        // Arrange: a plan the owner already approved.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.APPROVE);

        // Act and Assert: the reviewer agent's verdict is refused, and the owner's approval stands.
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS),
                        verdict(plan, "REQUEST_CHANGES", "Too late.")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_PLN_005"));
        assertEquals(ownerUserId(tenant), stored(plan.planId()).get("decided_by"));
    }

    @Test
    @DisplayName("A request for changes without a comment answers 422 SKL_PLN_002 and the plan stays open")
    void post_requestChangesWithoutComment_answers422() throws Exception {
        // Arrange: an open plan at version 1.
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE);

        // Act and Assert: the request for changes with an empty comment is refused.
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS), verdict(plan, "REQUEST_CHANGES", "")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_PLN_002"));
        assertStillOpen(plan.planId());
    }

    @Test
    @DisplayName("A plan whose whole file scope is inside the listed folder is read and approved by the reviewer "
            + "agent, and the BUILD run is queued")
    void post_folderEntryWithThePlanInside_answers201AndQueuesTheBuild() throws Exception {
        // Arrange: the review list limits the agent to one folder, and the plan names the folder and a file in it.
        agentReviewProperties.setRepositories(List.of(FOLDER_ENTRY));
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE,
                new String[] {"apps/web", "apps/web/src/a.ts"});

        // Act and Assert: the reviewer agent reads the version and approves it.
        mockMvc.perform(asAgent(machineToken,
                        get(AGENT_PLAN_REVIEWS + "/" + plan.planId() + "/versions/" + plan.planVersionId()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.versionId").value(plan.planVersionId().toString()));
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS), verdict(plan, "APPROVE", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.decision").value("APPROVE"));

        // Assert: the plan is approved in the reviewer agent's name, and one BUILD run is queued.
        Map<String, Object> stored = stored(plan.planId());
        assertEquals("APPROVED", stored.get("state"));
        assertEquals(reviewerAgentId, stored.get("decided_by"));
        awaitRunsOfKind(ticketId, "BUILD", 1L);
    }

    @Test
    @DisplayName("A plan with one path outside the listed folder answers 422 SKL_AGW_051 on the read and the "
            + "verdict, and stays open")
    void post_folderEntryWithAPathOutside_answers422AndLeavesThePlanOpen() throws Exception {
        // Arrange: the review list limits the agent to one folder, and the plan names a file in it and one outside.
        agentReviewProperties.setRepositories(List.of(FOLDER_ENTRY));
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored plan = plan(ticketId, AgentPlanFixture.Decision.NONE,
                new String[] {"apps/web/a.ts", "backend/App.java"});

        // Act and Assert: the read and the verdict are refused.
        mockMvc.perform(asAgent(machineToken,
                        get(AGENT_PLAN_REVIEWS + "/" + plan.planId() + "/versions/" + plan.planVersionId()), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_051"));
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS), verdict(plan, "APPROVE", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_051"));

        // Assert: nobody decided the plan.
        assertStillOpen(plan.planId());
    }

    @Test
    @DisplayName("When a new version leaves the listed folder, its verdict answers 422 SKL_AGW_051, the replaced "
            + "version's answers 409 SKL_PLN_001 and the plan stays open")
    void post_folderEntryWithANewVersionOutside_refusesBothVersions() throws Exception {
        // Arrange: version 1 stays inside the listed folder, and version 2, which replaced it, leaves it.
        agentReviewProperties.setRepositories(List.of(FOLDER_ENTRY));
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored first = plan(ticketId, AgentPlanFixture.Decision.NONE,
                new String[] {"apps/web/a.ts"});
        AgentPlanFixture.Stored second = AgentPlanFixture.addVersion(jdbcTemplate, UUID.fromString(tenant.id()),
                UUID.fromString(ticketId), UUID.fromString(planAgentId),
                UUID.fromString(runIdOf(ticketId, planAgentId)), first.planId(), 2, APPROVAL_REPOSITORY,
                "b".repeat(64), new String[] {"backend/App.java"});

        // Act and Assert: the new version is a person's to decide, and the replaced one takes no verdict any more.
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS), verdict(second, "APPROVE", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_051"));
        mockMvc.perform(asAgent(machineToken, post(AGENT_PLAN_REVIEWS), verdict(first, "APPROVE", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_PLN_001"));

        // Assert: nobody decided the plan.
        assertStillOpen(first.planId());
    }
}
