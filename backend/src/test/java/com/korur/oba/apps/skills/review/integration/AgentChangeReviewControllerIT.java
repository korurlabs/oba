package com.korur.oba.apps.skills.review.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.render.dto.embedded.SourceFile;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.render.service.RenderService;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.mock_data.RepositoryMocks;
import com.korur.oba.apps.skills.repository.repository.RepositoryRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The reviewer agent reads a config change and approves or rejects it over HTTP with its machine token, in the
 * place of an admin. It may decide only a change that runs no code and that an active ADMIN or OWNER proposed;
 * every other change waits for a person. Every refusal is checked to leave the change in review.
 */
class AgentChangeReviewControllerIT extends AbstractAgentRunIT {

    private static final String AGENT_CHANGE_REVIEWS = "/skills/delivery/agent-change-reviews";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String REASON = "Tighten the agent instructions";

    @Autowired
    private AgentReviewProperties agentReviewProperties;
    @Autowired
    private RepositoryRepository repositoryRepository;
    @Autowired
    private RenderService renderService;

    private UUID configuredAgentUserId;
    private String reviewerAgentId;
    private String machineToken;
    private UUID packId;

    @BeforeEach
    void setUpReviewer() throws Exception {
        reviewerAgentId = fireableAgent();
        machineToken = issueMachineToken(reviewerAgentId);
        configuredAgentUserId = agentReviewProperties.getAgentUserId();
        agentReviewProperties.setAgentUserId(UUID.fromString(reviewerAgentId));

        // A pack the repository composes, with an approved version 1 to change.
        Repository repository = RepositoryMocks.repository(tenant.organization().getId(),
                "github.com/o" + uniqueSuffix() + "/r", RepositoryStatus.ACTIVE);
        repository.setId(null);
        repository = repositoryRepository.saveAndFlush(repository);
        packId = jdbcTemplate.queryForObject("INSERT INTO skills.packs (organization_id, name) VALUES (?, ?) RETURNING id",
                UUID.class, tenant.organization().getId(), "ws-" + uniqueSuffix().substring(0, 8));
        jdbcTemplate.update("INSERT INTO skills.repository_packs (repository_id, pack_id, position) VALUES (?, ?, 0)",
                repository.getId(), packId);
        UUID v1 = jdbcTemplate.queryForObject("INSERT INTO skills.versions (organization_id, pack_id, number, status, "
                + "proposed_by, source, reason) VALUES (?, ?, 1, 'APPROVED'::version_version_status_enum, ?, "
                + "'SEED'::version_version_source_enum, 'Seed') RETURNING id", UUID.class,
                tenant.organization().getId(), packId, tenant.owner().getUser().getId());
        jdbcTemplate.update("UPDATE skills.packs SET current_version_id = ? WHERE id = ?", v1, packId);
        renderService.parseOne(tenant.organization().getId(), v1,
                SourceFile.of("AGENTS.md", FileMode.FILE, "# Agents\n".getBytes(StandardCharsets.UTF_8)));
    }

    @AfterEach
    void restoreReviewer() {
        agentReviewProperties.setAgentUserId(configuredAgentUserId);
    }

    private static String body(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index + 1 < keysAndValues.length; index += 2) {
            map.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }
        return JSON.writeValueAsString(map);
    }

    /** A draft of the person on the current version, with one file saved, submitted for review. */
    private UUID inReview(RequestPostProcessor jwt, String path, String content) throws Exception {
        MvcResult draft = mockMvc.perform(in(tenant, post("/skills/drafts"), jwt, body("packId", packId)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID draftId = UUID.fromString(read(draft, "$.data.id"));
        mockMvc.perform(in(tenant, put("/skills/drafts/" + draftId + "/files"), jwt,
                        body("path", path, "content", content)))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, post("/skills/changes/" + draftId + "/submit"), jwt, body("reason", REASON)))
                .andExpect(status().isOk());
        return draftId;
    }

    private UUID adminChange() throws Exception {
        return inReview(jwtOf(tenant.admin().getUser()), "AGENTS.md", "# Agents v2\n");
    }

    private ResultActions decide(String token, UUID versionId, String submittedAt, String decision, String comment)
            throws Exception {
        return mockMvc.perform(asAgent(token, post(AGENT_CHANGE_REVIEWS),
                body("versionId", versionId, "submittedAt", submittedAt, "decision", decision, "comment", comment)));
    }

    /** The version's submit time as stored, which the agent's read of the change returns. */
    private String submittedAtOf(UUID versionId) {
        return jdbcTemplate.queryForObject("SELECT submitted_at FROM skills.versions WHERE id = ?", Timestamp.class,
                versionId).toInstant().toString();
    }

    private String statusOf(UUID versionId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM skills.versions WHERE id = ?", String.class,
                versionId);
    }

    private long reviewsOf(UUID versionId) {
        return count("SELECT count(*) FROM skills.reviews WHERE version_id = ?", versionId);
    }

    private void assertStillInReview(UUID versionId) {
        assertEquals("IN_REVIEW", statusOf(versionId));
        assertEquals(0, reviewsOf(versionId));
    }

    @Test
    @DisplayName("An ADMIN's submit fires the reviewer agent with the change review text of that version")
    void submit_adminChange_firesTheReviewerAgent() throws Exception {
        // Act: an ADMIN submits a change.
        UUID versionId = adminChange();

        // Assert: the reviewer's routine is fired with the change review text naming the version.
        verify(anthropicRoutineClient, timeout(10_000)).fire(eq(ROUTINE_ID), eq(SECRET),
                contains("\"kind\":\"CHANGE_REVIEW\",\"versionId\":\"" + versionId + "\""));
    }

    @Test
    @DisplayName("A MEMBER's submit does not fire the reviewer agent, so the change waits for an admin")
    void submit_memberChange_firesNothing() throws Exception {
        // Act: a MEMBER submits a change.
        inReview(jwtOf(tenant.member().getUser()), "AGENTS.md", "# Agents v2\n");

        // Assert: the reviewer's routine is not fired with a change review text.
        verify(anthropicRoutineClient, after(1500).never()).fire(anyString(), anyString(), contains("CHANGE_REVIEW"));
    }

    @Test
    @DisplayName("The reviewer agent reads an ADMIN's change with its pack name and file diffs")
    void get_adminChange_answers200() throws Exception {
        // Arrange: an ADMIN's change in review.
        UUID versionId = adminChange();

        // Act and Assert: the reviewer agent reads the change and gets 200 with the version, the pack name, the violations and the file diffs.
        mockMvc.perform(asAgent(machineToken, get(AGENT_CHANGE_REVIEWS + "/" + versionId), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version.id").value(versionId.toString()))
                .andExpect(jsonPath("$.data.version.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.data.version.executableChange").value(false))
                .andExpect(jsonPath("$.data.packName").isNotEmpty())
                .andExpect(jsonPath("$.data.violations").isArray())
                .andExpect(jsonPath("$.data.files[0].path").value("AGENTS.md"));
    }

    @Test
    @DisplayName("A MEMBER's change is not served to the reviewer agent: 403 SKL_CFG_004 PROPOSER_ROLE")
    void get_memberChange_answers403() throws Exception {
        // Arrange: a MEMBER's change in review.
        UUID versionId = inReview(jwtOf(tenant.member().getUser()), "AGENTS.md", "# Agents v2\n");

        // Act and Assert: the reviewer agent reads the change and gets 403 with the PROPOSER_ROLE reason.
        mockMvc.perform(asAgent(machineToken, get(AGENT_CHANGE_REVIEWS + "/" + versionId), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_004"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("PROPOSER_ROLE"));
    }

    @Test
    @DisplayName("A version that is no longer in review answers 409 SKL_CFG_017")
    void get_approvedVersion_answers409() throws Exception {
        // Arrange: the approved version 1 of the pack.
        UUID versionId = jdbcTemplate.queryForObject("SELECT current_version_id FROM skills.packs WHERE id = ?",
                UUID.class, packId);

        // Act and Assert: the reviewer agent reads the approved version and gets 409.
        mockMvc.perform(asAgent(machineToken, get(AGENT_CHANGE_REVIEWS + "/" + versionId), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_017"));
    }

    @Test
    @DisplayName("A person's machine token may not read the change: 403 SKL_AGW_045")
    void get_person_answers403() throws Exception {
        // Arrange: an ADMIN's change in review and a machine token of a person.
        UUID versionId = adminChange();
        String personToken = issueMachineToken(personId());

        // Act and Assert: the person reads the change and gets 403.
        mockMvc.perform(asAgent(personToken, get(AGENT_CHANGE_REVIEWS + "/" + versionId), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_045"));
    }

    @Test
    @DisplayName("The reviewer agent's approval with an empty comment answers 201, approves the change in its "
            + "name and stores no comment")
    void post_approveWithEmptyComment_answers201AndApproves() throws Exception {
        // Arrange: an ADMIN's change in review.
        UUID versionId = adminChange();

        // Act and Assert: the reviewer agent approves with an empty comment, gets 201, and the version is approved by the agent with no comment stored.
        decide(machineToken, versionId, submittedAtOf(versionId), "APPROVE", "")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.versionId").value(versionId.toString()))
                .andExpect(jsonPath("$.data.decision").value("APPROVE"))
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.reviewId").isNotEmpty());
        assertEquals("APPROVED", statusOf(versionId));
        Map<String, Object> review = jdbcTemplate.queryForMap(
                "SELECT reviewer_id::text AS reviewer, comment FROM skills.reviews WHERE version_id = ?", versionId);
        assertEquals(reviewerAgentId, review.get("reviewer"));
        assertNull(review.get("comment"));
    }

    @Test
    @DisplayName("The reviewer agent's rejection with a reason answers 201 and sends the change back as a draft")
    void post_rejectWithComment_answers201AndSendsBack() throws Exception {
        // Arrange: an ADMIN's change in review.
        UUID versionId = adminChange();

        // Act and Assert: the reviewer agent rejects with a reason, gets 201, and the version is a draft again.
        decide(machineToken, versionId, submittedAtOf(versionId), "REJECT", "Keep the logging rule")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.decision").value("REJECT"))
                .andExpect(jsonPath("$.data.status").value("DRAFT"));
        assertEquals("DRAFT", statusOf(versionId));
    }

    @Test
    @DisplayName("A decision on the submit the agent read answers 409 SKL_CFG_017 once the change was rejected, edited "
            + "and submitted again under the same id, and the new submit stays in review")
    void post_submitReadBeforeRejectAndResubmit_answers409() throws Exception {
        // Arrange: the reviewer agent reads an ADMIN's change and keeps the submit time the read returns.
        RequestPostProcessor adminJwt = jwtOf(tenant.admin().getUser());
        UUID versionId = inReview(adminJwt, "AGENTS.md", "# Agents v2\n");
        String submittedAtRead = read(mockMvc.perform(asAgent(machineToken, get(AGENT_CHANGE_REVIEWS + "/" + versionId),
                null)).andExpect(status().isOk()).andReturn(), "$.data.version.submittedAt");
        // Arrange: meanwhile the OWNER rejects the change, and the ADMIN edits it and submits it again.
        mockMvc.perform(in(tenant, post("/skills/changes/" + versionId + "/reviews"), ownerJwt(tenant),
                        body("decision", "REJECT", "comment", "Not yet")))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, put("/skills/drafts/" + versionId + "/files"), adminJwt,
                        body("path", "AGENTS.md", "content", "# Agents v3\n")))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, post("/skills/changes/" + versionId + "/submit"), adminJwt, body("reason", REASON)))
                .andExpect(status().isOk());

        // Act: the reviewer agent approves the submit it read.
        ResultActions decision = decide(machineToken, versionId, submittedAtRead, "APPROVE", null);

        // Assert: the decision is refused, the new content waits in review, and only the OWNER's rejection is recorded.
        decision.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_017"));
        assertEquals("IN_REVIEW", statusOf(versionId));
        assertEquals(1, reviewsOf(versionId));
    }

    @Test
    @DisplayName("An executable change answers 403 SKL_CFG_004 EXECUTABLE and stays in review")
    void post_executableChange_answers403() throws Exception {
        // Arrange: an OWNER's change that adds a hook script.
        UUID versionId = inReview(ownerJwt(tenant), ".agents/hooks/check.sh", "#!/bin/sh\nexit 0\n");

        // Act and Assert: the reviewer agent approves it and gets 403 with the EXECUTABLE reason; the change stays in review.
        decide(machineToken, versionId, submittedAtOf(versionId), "APPROVE", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_004"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("EXECUTABLE"));
        assertStillInReview(versionId);
    }

    @Test
    @DisplayName("A change in the reviewer agent's own name answers 403 SKL_CFG_004 AGENT_PROPOSER")
    void post_ownChange_answers403() throws Exception {
        // Arrange: an ADMIN's change recorded as proposed by the reviewer agent.
        UUID versionId = adminChange();
        jdbcTemplate.update("UPDATE skills.versions SET proposed_by = ?::uuid WHERE id = ?", reviewerAgentId, versionId);

        // Act and Assert: the reviewer agent approves it and gets 403 with the AGENT_PROPOSER reason; the change stays in review.
        decide(machineToken, versionId, submittedAtOf(versionId), "APPROVE", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_CFG_004"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("AGENT_PROPOSER"));
        assertStillInReview(versionId);
    }

    @Test
    @DisplayName("A comment answers 422 GEN_VAL_001 and the change stays in review")
    void post_comment_answers422() throws Exception {
        // Arrange: an ADMIN's change in review.
        UUID versionId = adminChange();

        // Act and Assert: the reviewer agent sends a COMMENT and gets 422; the change stays in review.
        decide(machineToken, versionId, submittedAtOf(versionId), "COMMENT", "Looks fine")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        assertStillInReview(versionId);
    }

    @Test
    @DisplayName("A rejection without a reason answers 422 GEN_VAL_001 and the change stays in review")
    void post_rejectWithoutComment_answers422() throws Exception {
        // Arrange: an ADMIN's change in review.
        UUID versionId = adminChange();

        // Act and Assert: the reviewer agent rejects with an empty reason and gets 422; the change stays in review.
        decide(machineToken, versionId, submittedAtOf(versionId), "REJECT", "")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        assertStillInReview(versionId);
    }

    @Test
    @DisplayName("Another agent's machine token is refused with 403 SKL_AGW_045 and the change stays in review")
    void post_anotherAgent_answers403() throws Exception {
        // Arrange: an ADMIN's change in review and the machine token of another agent.
        UUID versionId = adminChange();
        String otherToken = issueMachineToken(fireableAgent());

        // Act and Assert: the other agent approves and gets 403; the change stays in review.
        decide(otherToken, versionId, submittedAtOf(versionId), "APPROVE", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_045"));
        assertStillInReview(versionId);
    }
}
