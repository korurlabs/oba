package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.ResultActions;

// 2. Third-party
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Proves over HTTP and on PostgreSQL that the brief of a duty run serves the refused and the expired actions of its
 * duty as data, under the names its reader expects.
 *
 * Bigger picture:
 * A session starts without memory, so this list is how it learns what was not approved and why. The texts may repeat
 * what a customer wrote: they are served with hidden characters marked and are kept out of the log.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@DisplayName("The unapproved actions of a duty over HTTP")
class AgentRunUnapprovedActionsIT extends AbstractAgentRunIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    // A word that stands for what a customer wrote, and that nothing else writes.
    private static final String MARKER = "zeester";
    private static final String LIST = "$.data.unapprovedActions";
    private static final String FIRST = LIST + ".entries[0]";

    private String agentId;
    private String machineToken;
    private UUID dutyId;
    private UUID earlierRunId;

    @BeforeEach
    void setUpDutyWithAnEarlierRun() throws Exception {
        agentId = fireableAgent();
        machineToken = issueMachineToken(agentId);
        dutyId = insertActiveDuty(agentId);
        earlierRunId = UUID.fromString(insertDutyRun(dutyId, agentId, AgentRunState.SUCCEEDED));
    }

    // The columns of a sample proposal of the earlier run. Its own fingerprint makes it another action than the rest.
    private Map<String, Object> proposalColumns() {
        Map<String, Object> columns = DutyActionProposalFixture.sampleColumns(tenant.organization().getId(), dutyId,
                earlierRunId);
        columns.put("fingerprint", UUID.randomUUID().toString());
        return columns;
    }

    // A stored proposal with these columns that was made at the given time.
    private UUID aProposalMadeAt(Instant proposedAt, Map<String, Object> columns) {
        UUID proposalId = DutyActionProposalFixture.insertProposal(jdbcTemplate, columns);
        jdbcTemplate.update("UPDATE kaya.duty_action_proposals SET created_at = ? WHERE id = ?",
                proposedAt.atOffset(ZoneOffset.UTC), proposalId);
        return proposalId;
    }

    // A stored verdict on the proposal with this decision and reason.
    private UUID aVerdictOn(UUID proposalId, DutyActionDecision decision, String reason) {
        Map<String, Object> columns = DutyActionVerdictFixture.sampleColumns(tenant.organization().getId(), proposalId,
                tenant.owner().getUser().getId());
        columns.put("decision", decision.name());
        columns.put("reason", reason);
        return DutyActionVerdictFixture.insertVerdict(jdbcTemplate, columns);
    }

    // Queues the next run of the duty and starts it as a session of its agent does.
    private ResultActions startNextRun() throws Exception {
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        return mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"), "{\"sessionId\":\"s-duty\"}"));
    }

    // The JSON object at the path of the answer, by field name.
    private static Map<String, Object> objectAt(ResultActions answer, String path) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    @Nested
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("Serving the unapproved actions of a duty in the brief of its run")
    class StartRun {

        @Test
        @DisplayName("The brief lists the refused and the expired action, newest first, and no approved or waiting one")
        void everyKindOfProposal_servesTheRefusedAndTheExpiredOnes() throws Exception {
            // Arrange: the reviewer refused a post that was proposed an hour ago.
            Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
            Instant refusedAt = now.minus(Duration.ofHours(1));
            Map<String, Object> post = proposalColumns();
            post.put("kind", "SOCIAL_POST_PUBLISH");
            post.put("action_values", JSON.writeValueAsString(DutyActionProposalFixture.samplePostValues()));
            UUID refusedId = aProposalMadeAt(refusedAt, post);
            UUID verdictId = aVerdictOn(refusedId, DutyActionDecision.REFUSED, DutyActionVerdictFixture.REASON);
            // Nobody judged a pause proposed 13 hours ago.
            Instant expiredAt = now.minus(Duration.ofHours(13));
            UUID expiredId = aProposalMadeAt(expiredAt, proposalColumns());
            // An approved action is older than the time for a verdict, and another one still waits for its verdict.
            UUID approvedId = aProposalMadeAt(now.minus(Duration.ofHours(14)), proposalColumns());
            aVerdictOn(approvedId, DutyActionDecision.APPROVED, DutyActionVerdictFixture.REASON);
            aProposalMadeAt(now.minus(Duration.ofHours(2)), proposalColumns());

            // Act: a session starts the next run.
            ResultActions answer = startNextRun();

            // Assert: the list holds its notice and two entries, and each entry has exactly the eight fields.
            answer.andExpect(status().isOk()).andExpect(jsonPath(LIST + ".entries.length()").value(2))
                    .andExpect(jsonPath(LIST + ".notice").value(AgentRunConstant.UNAPPROVED_ACTIONS_NOTICE));
            assertThat(objectAt(answer, LIST)).containsOnlyKeys("notice", "entries");
            Map<String, Object> refused = objectAt(answer, FIRST);
            Map<String, Object> expired = objectAt(answer, LIST + ".entries[1]");
            String[] fields = {"proposalId", "proposedAt", "kind", "values", "reason", "outcome", "refusalReason",
                    "decidedAt"};
            assertThat(refused).containsOnlyKeys(fields);
            assertThat(expired).containsOnlyKeys(fields);
            // The newer one is the refused post, with the reason and the time of its verdict.
            assertThat(refused).containsEntry("proposalId", refusedId.toString())
                    .containsEntry("proposedAt", refusedAt.toString()).containsEntry("kind", "SOCIAL_POST_PUBLISH")
                    .containsEntry("values", DutyActionProposalFixture.samplePostValues())
                    .containsEntry("reason", DutyActionProposalFixture.REASON).containsEntry("outcome", "REFUSED")
                    .containsEntry("refusalReason", DutyActionVerdictFixture.REASON);
            OffsetDateTime decidedAt = jdbcTemplate.queryForObject(
                    "SELECT created_at FROM kaya.duty_action_verdicts WHERE id = ?", OffsetDateTime.class, verdictId);
            assertThat(Instant.parse((String) refused.get("decidedAt"))).isEqualTo(decidedAt.toInstant());
            // The older one is the expired pause, which has no verdict to tell of.
            assertThat(expired).containsEntry("proposalId", expiredId.toString())
                    .containsEntry("proposedAt", expiredAt.toString()).containsEntry("kind", "ADS_CAMPAIGN_PAUSE")
                    .containsEntry("values", DutyActionProposalFixture.sampleValues())
                    .containsEntry("reason", DutyActionProposalFixture.REASON).containsEntry("outcome", "EXPIRED")
                    .containsEntry("refusalReason", null).containsEntry("decidedAt", null);
        }

        @Test
        @DisplayName("The brief of a duty without proposals holds the notice and an empty list")
        void dutyWithoutProposals_servesTheNoticeAndAnEmptyList() throws Exception {
            // Arrange: the earlier run of the duty proposed nothing.
            // Act: a session starts the next run.
            ResultActions answer = startNextRun();

            // Assert: the list is there, with its notice and without an entry.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath(LIST + ".notice").value(AgentRunConstant.UNAPPROVED_ACTIONS_NOTICE))
                    .andExpect(jsonPath(LIST + ".entries").isArray()).andExpect(jsonPath(LIST + ".entries").isEmpty());
        }

        @Test
        @DisplayName("Hidden characters are served as markers, while the stored texts stay as they were sent")
        void hiddenCharacters_areServedAsMarkersAndStayStored() throws Exception {
            // Arrange: a value, the reason and the refusal reason each hold a character that a reader cannot see.
            String values = JSON.writeValueAsString(Map.of("campaign", "Sample\u202Evalue"));
            Map<String, Object> columns = proposalColumns();
            columns.put("action_values", values);
            columns.put("reason", "Sample\u200Breason");
            UUID proposalId = aProposalMadeAt(Instant.now(), columns);
            UUID verdictId = aVerdictOn(proposalId, DutyActionDecision.REFUSED, "Sample\uDB40\uDC41refusal");

            // Act: a session starts the next run.
            ResultActions answer = startNextRun();

            // Assert: each hidden character is served as a marker of its code point.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath(FIRST + ".values.campaign").value("Sample\u27E8U+202E\u27E9value"))
                    .andExpect(jsonPath(FIRST + ".reason").value("Sample\u27E8U+200B\u27E9reason"))
                    .andExpect(jsonPath(FIRST + ".refusalReason").value("Sample\u27E8U+E0041\u27E9refusal"));
            // The stored rows keep their texts.
            Map<String, Object> proposal = jdbcTemplate.queryForMap("SELECT action_values::text AS values_json, reason "
                    + "FROM kaya.duty_action_proposals WHERE id = ?", proposalId);
            assertThat(JSON.readTree((String) proposal.get("values_json"))).isEqualTo(JSON.readTree(values));
            assertThat(proposal).containsEntry("reason", "Sample\u200Breason");
            assertThat(jdbcTemplate.queryForObject("SELECT reason FROM kaya.duty_action_verdicts WHERE id = ?",
                    String.class, verdictId)).isEqualTo("Sample\uDB40\uDC41refusal");
        }

        @Test
        @DisplayName("The texts of an unapproved action reach the next session and no log line")
        void textsOfAProposalAndItsRefusal_stayOutOfTheLog(CapturedOutput output) throws Exception {
            // Arrange: a marker stands in every text of the proposal and of its refusal.
            Map<String, Object> columns = proposalColumns();
            columns.put("action_values", JSON.writeValueAsString(Map.of(MARKER + "Name", MARKER)));
            columns.put("reason", MARKER);
            columns.put("expectation", MARKER);
            aVerdictOn(aProposalMadeAt(Instant.now(), columns), DutyActionDecision.REFUSED, MARKER);
            Logger applicationLogger = (Logger) LoggerFactory.getLogger("com.korur.oba");
            Level originalLevel = applicationLogger.getLevel();

            // Act: a session starts the next run while the application logs everything.
            ResultActions answer;
            try {
                applicationLogger.setLevel(Level.TRACE);
                answer = startNextRun();
            } finally {
                applicationLogger.setLevel(originalLevel);
            }

            // Assert: the session gets the texts.
            answer.andExpect(status().isOk()).andExpect(jsonPath(FIRST + ".values." + MARKER + "Name").value(MARKER))
                    .andExpect(jsonPath(FIRST + ".reason").value(MARKER))
                    .andExpect(jsonPath(FIRST + ".refusalReason").value(MARKER));
            // No text of the action or its refusal is in the log.
            assertThat(output.getAll()).doesNotContain(MARKER);
        }
    }
}
