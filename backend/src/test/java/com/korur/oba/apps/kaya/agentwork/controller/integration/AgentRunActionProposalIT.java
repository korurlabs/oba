package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

// 2. Third-party
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.duty.service.DutyService;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.dojo.security.constant.SecurityConstant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Proves over HTTP and on PostgreSQL that the session of a duty run proposes actions only for its own active duty,
 * an action again only when its refusal or expiry allows it and at most 20 per run, and that refused input leaves no
 * trace.
 *
 * Bigger picture:
 * What an agent sends may repeat what a customer wrote, so a refusal must not bring it into a log line or an answer.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@DisplayName("The proposed actions of a duty over HTTP")
class AgentRunActionProposalIT extends AbstractAgentRunIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    // A word and a number that stand for what a customer wrote, and that nothing else writes.
    private static final String MARKER = "zeester";
    private static final String NUMBER_MARKER = "730915264813";

    @Autowired
    private DutyService dutyService;

    private String agentId;
    private String machineToken;
    private UUID organizationId;
    private UUID dutyId;
    private String runId;

    @BeforeEach
    void setUpRunningDutyRun() throws Exception {
        agentId = fireableAgent();
        machineToken = issueMachineToken(agentId);
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
        runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
    }

    // The parts of a valid proposal, by the name of their field. The map may be changed.
    private static Map<String, Object> validProposal() {
        Map<String, Object> proposal = new HashMap<>();
        proposal.put("kind", DutyActionKind.ADS_CAMPAIGN_PAUSE.name());
        proposal.put("values", DutyActionProposalFixture.sampleValues());
        proposal.put("reason", DutyActionProposalFixture.REASON);
        proposal.put("expectation", DutyActionProposalFixture.EXPECTATION);
        return proposal;
    }

    // The parts of a valid proposal to publish a post, whose kind takes two values. The map may be changed.
    private static Map<String, Object> validPostProposal() {
        Map<String, Object> proposal = validProposal();
        proposal.put("kind", DutyActionKind.SOCIAL_POST_PUBLISH.name());
        proposal.put("values", DutyActionProposalFixture.samplePostValues());
        return proposal;
    }

    // A campaign pause with the given JSON as its values and a marker as its reason and its expectation.
    private static String markedBody(String valuesJson) {
        return "{\"kind\":\"ADS_CAMPAIGN_PAUSE\",\"values\":" + valuesJson + ",\"reason\":\"" + MARKER
                + "\",\"expectation\":\"" + MARKER + "\"}";
    }

    // Proposes an action as a session does, with the given machine token and exactly the given body.
    private ResultActions propose(String token, String runId, String body) throws Exception {
        return mockMvc.perform(asAgent(token, post(AGENT_RUNS + runId + "/action-proposals"), body));
    }

    // Proposes an action as the session of the duty's agent does.
    private ResultActions propose(String runId, Map<String, Object> proposal) throws Exception {
        return propose(machineToken, runId, JSON.writeValueAsString(proposal));
    }

    // Proposes with the given body while the log shows far more than the WARN and ERROR lines of a test run.
    private ResultActions proposeWithDetailedLog(String body) throws Exception {
        Logger rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        Logger applicationLogger = (Logger) LoggerFactory.getLogger("com.korur.oba");
        Level rootLevel = rootLogger.getLevel();
        Level applicationLevel = applicationLogger.getLevel();
        try {
            rootLogger.setLevel(Level.INFO);
            applicationLogger.setLevel(Level.TRACE);
            return propose(machineToken, runId, body);
        } finally {
            rootLogger.setLevel(rootLevel);
            applicationLogger.setLevel(applicationLevel);
        }
    }

    // The refusal is in the log, but no marker is in the log or in the answer, and nothing is stored.
    private void assertNoTrace(ResultActions answer, CapturedOutput output, String refusalLine) throws Exception {
        assertThat(output.getAll()).contains(refusalLine).doesNotContain(MARKER, NUMBER_MARKER);
        assertThat(answer.andReturn().getResponse().getContentAsString()).doesNotContain(MARKER, NUMBER_MARKER);
        assertThat(storedProposals()).isZero();
    }

    // The number of proposals of the test, whose organization is its own, whatever duty and run they name.
    private long storedProposals() {
        return count("SELECT count(*) FROM kaya.duty_action_proposals WHERE organization_id = ?", organizationId);
    }

    // Stores the given number of different proposals of the run for the duty.
    private void insertProposals(String runId, int proposals) {
        for (int proposalNumber = 1; proposalNumber <= proposals; proposalNumber++) {
            Map<String, Object> columns = DutyActionProposalFixture.sampleColumns(organizationId, dutyId,
                    UUID.fromString(runId));
            columns.put("fingerprint", runId + "-" + proposalNumber);
            DutyActionProposalFixture.insertProposal(jdbcTemplate, columns);
        }
    }

    // Ends the running run and starts the next run of the duty, which the following calls name.
    private void startTheNextRun() {
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'SUCCEEDED'::kaya_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", runId);
        runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
    }

    // The id of the only stored proposal of the test.
    private UUID storedProposalId() {
        return jdbcTemplate.queryForObject("SELECT id FROM kaya.duty_action_proposals WHERE organization_id = ?",
                UUID.class, organizationId);
    }

    // Moves the only proposal back past the 12 hours in which it can get a verdict.
    private void expireTheProposal() {
        jdbcTemplate.update("UPDATE kaya.duty_action_proposals SET created_at = created_at - interval '13 hours' "
                + "WHERE organization_id = ?", organizationId);
    }

    // Stores a verdict on the only proposal, with the given decision and reason.
    private void judgeTheProposal(DutyActionDecision decision, String reason) {
        Map<String, Object> columns = DutyActionVerdictFixture.sampleColumns(organizationId, storedProposalId(),
                UUID.fromString(ownerUserId(tenant)));
        columns.put("decision", decision.name());
        columns.put("reason", reason);
        DutyActionVerdictFixture.insertVerdict(jdbcTemplate, columns);
    }

    // Sends the same proposal twice while a transaction of the test holds the duty, so both wait and then go on;
    // returns the status and error code of each answer.
    private List<String> outcomesOfTwoProposalsAtOnce() throws Exception {
        Callable<ResultActions> proposal = () -> propose(runId, validProposal());
        List<String> outcomes = new ArrayList<>();
        ExecutorService executor = pool(2);
        try {
            Holder dutyLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kaya.duties WHERE id = ? FOR UPDATE", dutyId), true);
            List<Future<ResultActions>> answers = startAll(executor, List.of(proposal, proposal));
            awaitBlockedSessions(2);
            dutyLock.end();
            for (Future<ResultActions> answer : answers) {
                MockHttpServletResponse received = answer.get(60, TimeUnit.SECONDS).andReturn().getResponse();
                outcomes.add(received.getStatus() + " " + JSON.readTree(received.getContentAsString())
                        .at("/error/code").asString("without an error"));
            }
        } finally {
            executor.shutdownNow();
        }
        return outcomes;
    }

    @Nested
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("Proposing an action for the duty of a run")
    class ProposeAction {

        @Test
        @DisplayName("A running duty run proposes an action: 201 without data, stored for its duty as sent")
        void runningDutyRun_storesTheProposalForItsDuty() throws Exception {
            // Arrange: the text of a post has spaces around it, a line break, quotes and an accent, which nothing may
            // change.
            Map<String, String> values = DutyActionProposalFixture.samplePostValues();
            values.put("text", "  Sample \"post\"\nwith an \u00E9 ");
            Map<String, Object> proposal = validPostProposal();
            proposal.put("values", values);

            // Act: the session proposes the action.
            ResultActions answer = propose(runId, proposal);

            // Assert: the session gets no data back, and the only row names its run and duty and the content as sent.
            answer.andExpect(status().isCreated()).andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").doesNotExist());
            Map<String, Object> stored = jdbcTemplate.queryForMap("SELECT *, kind::text AS kind_name, "
                    + "action_values::text AS values_json FROM kaya.duty_action_proposals WHERE organization_id = ?",
                    organizationId);
            assertThat(stored).containsAllEntriesOf(Map.of("organization_id", organizationId, "duty_id", dutyId,
                    "run_id", UUID.fromString(runId), "kind_name", "SOCIAL_POST_PUBLISH",
                    "reason", DutyActionProposalFixture.REASON, "expectation", DutyActionProposalFixture.EXPECTATION));
            assertThat(JSON.readTree((String) stored.get("values_json"))).isEqualTo(JSON.valueToTree(values));
        }

        @Test
        @DisplayName("A kind that is not on the list is refused: 422 KAY_DTY_013")
        void unknownKind_isRefusedAndStoresNothing() throws Exception {
            // Arrange: the proposal names a kind that nobody allowed.
            Map<String, Object> proposal = validProposal();
            proposal.put("kind", "ADS_CAMPAIGN_DELETE");

            // Act: the session proposes the action.
            ResultActions answer = propose(runId, proposal);

            // Assert: the code names the kind, and nothing is stored.
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("KAY_DTY_013"));
            assertThat(storedProposals()).isZero();
        }

        @Test
        @DisplayName("The same action with another reason and order of values is refused: 409 KAY_DTY_017")
        void sameActionAgain_isRefused() throws Exception {
            // Arrange: the run proposed a post, and the repeat has its two values in the opposite order.
            propose(runId, validPostProposal()).andExpect(status().isCreated());
            Map<String, Object> repeat = validPostProposal();
            repeat.put("values", new TreeMap<>(DutyActionProposalFixture.samplePostValues()).descendingMap());
            repeat.put("reason", "Another sample reason");

            // Act: the session proposes the action again.
            ResultActions answer = propose(runId, repeat);

            // Assert: the session is told that the duty has the action, and only the first proposal is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_DTY_017"));
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("A later run of the duty cannot propose the same action again: 409 KAY_DTY_017")
        void sameActionFromALaterRun_isRefused() throws Exception {
            // Arrange: the run proposed an action and ended, and the next run of the duty is running.
            propose(runId, validProposal()).andExpect(status().isCreated());
            startTheNextRun();

            // Act: the later run proposes the same action.
            ResultActions answer = propose(runId, validProposal());

            // Assert: the session is told that the duty has the action, and gets no error values.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_DTY_017"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist());
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("A later run of the duty proposes an expired action again: 201, stored as attempt 2")
        void expiredActionFromALaterRun_isStoredAsTheSecondAttempt() throws Exception {
            // Arrange: the proposal of an earlier run got no verdict in time.
            propose(runId, validProposal()).andExpect(status().isCreated());
            expireTheProposal();
            startTheNextRun();

            // Act: the later run proposes the same action.
            ResultActions answer = propose(runId, validProposal());

            // Assert: it is accepted as the second attempt, made by the later run.
            answer.andExpect(status().isCreated());
            assertThat(jdbcTemplate.queryForObject("SELECT attempt FROM kaya.duty_action_proposals "
                    + "WHERE run_id = ?::uuid", Integer.class, runId)).isEqualTo(2);
            assertThat(storedProposals()).isEqualTo(2);
        }

        @Test
        @DisplayName("The run of an expired action cannot propose it again: 409 KAY_DTY_029")
        void expiredActionFromTheSameRun_isRefused() throws Exception {
            // Arrange: the running run's own proposal got no verdict in time.
            propose(runId, validProposal()).andExpect(status().isCreated());
            expireTheProposal();

            // Act: the same run proposes the action again.
            ResultActions answer = propose(runId, validProposal());

            // Assert: the session is told that only a later run may, and nothing more is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_DTY_029"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist());
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("A recently refused action is refused with 409 KAY_DTY_028, and no text of it reaches the log "
                + "or the answer")
        void recentlyRefusedAction_isRefusedWithoutContent(CapturedOutput output) throws Exception {
            // Arrange: the reviewer refused the proposal of an earlier run, and every text holds the marker.
            String body = markedBody("{\"campaign\":\"" + MARKER + "\"}");
            propose(machineToken, runId, body).andExpect(status().isCreated());
            judgeTheProposal(DutyActionDecision.REFUSED, MARKER);
            startTheNextRun();

            // Act: the later run proposes the same action.
            ResultActions answer = proposeWithDetailedLog(body);

            // Assert: the session is told why without error values, and no content is repeated.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_DTY_028"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist());
            assertThat(answer.andReturn().getResponse().getContentAsString()).doesNotContain(MARKER);
            assertThat(output.getAll()).doesNotContain(MARKER);
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("An approved action is never proposed again: 409 KAY_DTY_027")
        void approvedActionFromALaterRun_isRefused() throws Exception {
            // Arrange: the reviewer approved the proposal of an earlier run.
            propose(runId, validProposal()).andExpect(status().isCreated());
            judgeTheProposal(DutyActionDecision.APPROVED, DutyActionVerdictFixture.REASON);
            startTheNextRun();

            // Act: the later run proposes the same action.
            ResultActions answer = propose(runId, validProposal());

            // Assert: the session is told that the action is approved, and nothing more is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_DTY_027"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist());
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("Of two equal proposals at the same moment one is stored, the other gets 409 KAY_DTY_017")
        void sameActionTwiceAtOnce_storesOneProposal() throws Exception {
            // Act: the session sends the same proposal twice at once.
            List<String> outcomes = outcomesOfTwoProposalsAtOnce();

            // Assert: one is stored, and the other is told that the duty has the action.
            assertThat(outcomes).containsExactlyInAnyOrder("201 without an error", "409 KAY_DTY_017");
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("Of two equal repeats of an expired action at the same moment one is stored")
        void expiredActionTwiceAtOnce_storesOneNewAttempt() throws Exception {
            // Arrange: the proposal of an earlier run expired.
            propose(runId, validProposal()).andExpect(status().isCreated());
            expireTheProposal();
            startTheNextRun();

            // Act: the later run sends the action twice at once.
            List<String> outcomes = outcomesOfTwoProposalsAtOnce();

            // Assert: one new attempt is stored, and the other call is told that the action waits for a verdict.
            assertThat(outcomes).containsExactlyInAnyOrder("201 without an error", "409 KAY_DTY_017");
            assertThat(storedProposals()).isEqualTo(2);
        }

        @Test
        @DisplayName("After a person stopped the duty, its run proposes nothing: 409 KAY_AGW_019")
        void dutyStoppedByAPerson_isRefused() throws Exception {
            // Arrange: an admin stops the duty while its run is running, which cancels the run.
            dutyService.stopDuty(tenant.admin().getUser(), organizationId, dutyId);

            // Act: the session, which still works, proposes an action.
            ResultActions answer = propose(runId, validProposal());

            // Assert: the session is told that its run is not running, and nothing is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_AGW_019"));
            assertThat(storedProposals()).isZero();
        }

        static List<Arguments> inactiveStatuses() {
            return List.of(Arguments.of(Named.of("paused", "PAUSED")), Arguments.of(Named.of("stopped", "STOPPED")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("inactiveStatuses")
        @DisplayName("A run that still runs proposes nothing for a duty that is not active: 409 KAY_AGW_054")
        void dutyNotActiveWhileItsRunRuns_isRefused(String dutyStatus) throws Exception {
            // Arrange: only the stored status of the duty changes, so its run keeps running.
            jdbcTemplate.update("UPDATE kaya.duties SET status = ?::kaya_duty_status_enum WHERE id = ?", dutyStatus,
                    dutyId);

            // Act: the session proposes an action.
            ResultActions answer = propose(runId, validProposal());

            // Assert: the session is told that the duty takes no more writes, and nothing is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_AGW_054"));
            assertThat(storedProposals()).isZero();
        }

        @Test
        @DisplayName("Another agent cannot propose through the run: 403 KAY_AGW_001, and neither duty gets a proposal")
        void runOfAnotherAgent_isForbidden() throws Exception {
            // Arrange: a second agent of the organization has a duty and a running run of its own.
            String otherAgentId = fireableAgent();
            insertDutyRun(insertActiveDuty(otherAgentId), otherAgentId, AgentRunState.RUNNING);
            String otherMachineToken = issueMachineToken(otherAgentId);

            // Act: the session of the second agent names the run of the first.
            ResultActions answer = propose(otherMachineToken, runId, JSON.writeValueAsString(validProposal()));

            // Assert: the call is forbidden, and nothing is stored for either duty.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("KAY_AGW_001"));
            assertThat(storedProposals()).isZero();
        }

        @Test
        @DisplayName("A run on a ticket has no duty to propose for: 409 KAY_AGW_053")
        void runOnATicket_isRefused() throws Exception {
            // Arrange: the agent has a build run on a ticket.
            String ticketRunId = queuedBuildRun(agentId).runId();

            // Act: the session proposes an action for that run.
            ResultActions answer = propose(ticketRunId, validProposal());

            // Assert: the session is told that this is no duty run, and nothing is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_AGW_053"));
            assertThat(storedProposals()).isZero();
        }

        @Test
        @DisplayName("A refused proposal leaves the run running, so the corrected one is accepted")
        void refusedProposal_leavesTheRunRunningForACorrectedOne() throws Exception {
            // Arrange: the session sends a proposal without values, which is refused and stores nothing.
            Map<String, Object> proposal = validProposal();
            proposal.remove("values");
            propose(runId, proposal).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAY_DTY_014"));
            assertThat(storedProposals()).isZero();
            assertThat(run(runId)).containsEntry("state", "RUNNING");

            // Act: the session sends the corrected proposal.
            ResultActions answer = propose(runId, validProposal());

            // Assert: it is accepted and stored.
            answer.andExpect(status().isCreated());
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("After wrong value names the run is still running, so the corrected proposal is accepted")
        void wrongValueNames_leaveTheRunRunningForACorrectedProposal() throws Exception {
            // Arrange: the session misspells the name of the campaign, which is refused and stores nothing.
            Map<String, Object> proposal = validProposal();
            proposal.put("values", Map.of("campain", "sample-campaign"));
            propose(runId, proposal).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAY_DTY_019"));
            assertThat(storedProposals()).isZero();
            assertThat(run(runId)).containsEntry("state", "RUNNING");

            // Act: the session sends the proposal with the right name.
            ResultActions answer = propose(runId, validProposal());

            // Assert: it is accepted and stored.
            answer.andExpect(status().isCreated());
            assertThat(storedProposals()).isEqualTo(1);
        }

        @Test
        @DisplayName("A run proposes its 20th action, and the 21st is refused: 409 KAY_DTY_018")
        void twentyFirstAction_isRefused() throws Exception {
            // Arrange
            // An earlier run of the duty proposed 20 actions, which do not count for the next run.
            insertProposals(insertDutyRun(dutyId, agentId, AgentRunState.SUCCEEDED), 20);
            // The running run already has 19 and proposes the last one it may.
            insertProposals(runId, 19);
            propose(runId, validProposal()).andExpect(status().isCreated());
            Map<String, Object> newAction = validProposal();
            newAction.put("kind", DutyActionKind.TAGS_TAG_PAUSE.name());
            newAction.put("values", Map.of("tag", "sample-tag"));

            // Act: the session proposes one more action, of another kind.
            ResultActions answer = propose(runId, newAction);

            // Assert: the session is told that the run is full, and both runs keep their 20 proposals.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_DTY_018"));
            assertThat(storedProposals()).isEqualTo(40);
        }

        @Test
        @DisplayName("A full run that repeats an action is told that the duty has it: 409 KAY_DTY_017")
        void repeatInAFullRun_isToldAlreadyProposed() throws Exception {
            // Arrange: the run has 19 proposals and proposes the last one it may.
            insertProposals(runId, 19);
            propose(runId, validProposal()).andExpect(status().isCreated());

            // Act: the session repeats that last proposal.
            ResultActions answer = propose(runId, validProposal());

            // Assert: the session learns that the action is on record, not that the run is full.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KAY_DTY_017"));
            assertThat(storedProposals()).isEqualTo(20);
        }

        static List<Arguments> requiredTexts() {
            return List.of(Arguments.of(Named.of("without a reason", "reason"), "KAY_DTY_015"),
                    Arguments.of(Named.of("without an expectation", "expectation"), "KAY_DTY_016"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("requiredTexts")
        @DisplayName("A proposal without one of its texts is refused with 422 and the code of that text")
        void missingText_isRefusedWithItsOwnCode(String missingText, String errorCode) throws Exception {
            // Arrange: one text is left out of the proposal.
            Map<String, Object> proposal = validProposal();
            proposal.remove(missingText);

            // Act: the session proposes the action.
            ResultActions answer = propose(runId, proposal);

            // Assert: the code names the missing text, and nothing is stored.
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value(errorCode));
            assertThat(storedProposals()).isZero();
        }

        static List<Arguments> valuesOfTheWrongShape() {
            String member = "{\"" + MARKER + "\":";
            return List.of(Arguments.of(Named.of("a text", "\"" + MARKER + "\"")),
                    Arguments.of(Named.of("a list", "[\"" + MARKER + "\"]")),
                    Arguments.of(Named.of("a number", NUMBER_MARKER)),
                    Arguments.of(Named.of("an object with an object", member + member + "\"" + MARKER + "\"}}")),
                    Arguments.of(Named.of("an object with a number", member + NUMBER_MARKER + "}")),
                    Arguments.of(Named.of("an object with a null", member + "null}")),
                    Arguments.of(Named.of("an object with a boolean", member + "true}")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("valuesOfTheWrongShape")
        @DisplayName("Values that are not an object of texts get 422 KAY_DTY_014 and are in no log line or answer")
        void valuesOfTheWrongShape_leaveNoTrace(String valuesJson, CapturedOutput output) throws Exception {
            // Act: the session proposes an action with values of another shape.
            ResultActions answer = proposeWithDetailedLog(markedBody(valuesJson));

            // Assert: the code names the values, and the log only says which run was refused with that code.
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("KAY_DTY_014"));
            assertNoTrace(answer, output, "Proposed action of agent run " + runId + " is refused with KAY_DTY_014");
        }

        static List<Arguments> valuesThatBreakARuleOfTheKind() {
            String campaign = "{\"campaign\":\"" + MARKER;
            // The zero-width space is sent as a JSON escape, which the server reads as the character itself.
            return List.of(
                    Arguments.of(Named.of("an extra name", campaign + "\",\"" + MARKER + "\":\"" + MARKER + "\"}"),
                            "KAY_DTY_019"),
                    Arguments.of(Named.of("a hidden character", campaign + "\\u200B\"}"), "KAY_DTY_020"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("valuesThatBreakARuleOfTheKind")
        @DisplayName("Values that break a rule of their kind get 422 with its code and are in no log line or answer")
        void valuesThatBreakARuleOfTheKind_leaveNoTrace(String valuesJson, String errorCode, CapturedOutput output)
                throws Exception {
            // Act: the session proposes a campaign pause with these values.
            ResultActions answer = proposeWithDetailedLog(markedBody(valuesJson));

            // Assert: the code names the broken rule, and the log only says which run was refused with that code.
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value(errorCode));
            assertNoTrace(answer, output, "Proposed action of agent run " + runId + " is refused with " + errorCode);
        }

        static List<Arguments> unreadableBodies() {
            // The JSON breaks at a word without quotes, which the parser repeats in its message.
            return List.of(Arguments.of(Named.of("broken JSON", markedBody("{\"" + MARKER + "\":" + MARKER + "}"))),
                    Arguments.of(Named.of("a text instead of an object", "\"" + MARKER + "\"")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unreadableBodies")
        @DisplayName("A body that cannot be read gets 400 and is in no log line or answer")
        void unreadableBody_leavesNoTrace(String body, CapturedOutput output) throws Exception {
            // Act: the session sends the body.
            ResultActions answer = proposeWithDetailedLog(body);

            // Assert: the session is told that its request is bad, and the log only names the kind of failure.
            answer.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("GEN_API_001"));
            assertNoTrace(answer, output, "Request body could not be read: ");
        }

        @Test
        @DisplayName("A body of one byte above 8 MiB gets 413 KAY_VAL_012 and is in no log line or answer")
        void bodyAboveTheLimit_isRefused(CapturedOutput output) throws Exception {
            // Arrange: the proposal is valid, and spaces after it make the body one byte too large.
            String marked = markedBody("{\"campaign\":\"" + MARKER + "\"}");
            String body = marked + " ".repeat(SecurityConstant.KAYA_MACHINE_TOKEN_MAX_BODY_BYTES + 1 - marked.length());

            // Act: the session sends the body.
            ResultActions answer = proposeWithDetailedLog(body);

            // Assert: only the size is the reason, and the log only names the call and the limit.
            answer.andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.error.code").value("KAY_VAL_012"));
            assertNoTrace(answer, output, "Body of POST " + AGENT_RUNS + runId + "/action-proposals");
        }
    }
}
