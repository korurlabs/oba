package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Proves over HTTP and on PostgreSQL that the session of a duty run writes only into the journal of its own duty, and
 * that the brief of a later run serves the latest entries of that duty as data.
 *
 * Bigger picture:
 * A session starts without memory, so the journal is all it knows of earlier runs. An entry in the wrong journal, or
 * one written after a person stopped the duty, would mislead every later run. Each refusal is therefore followed by a
 * look at the stored rows. A test that is not about the start of a run stores the RUNNING run directly.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("The journal of a duty over HTTP")
class AgentRunJournalIT extends AbstractAgentRunIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant ENTRY_TIME = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private DutyService dutyService;

    private String agentId;
    private String machineToken;
    private UUID organizationId;
    private UUID dutyId;

    @BeforeEach
    void setUpDuty() throws Exception {
        agentId = fireableAgent();
        machineToken = issueMachineToken(agentId);
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
    }

    // The three texts of a valid entry, by the name of their field.
    private static Map<String, String> validTexts() {
        Map<String, String> texts = new HashMap<>();
        texts.put("observation", DutyJournalFixture.OBSERVATION);
        texts.put("action", DutyJournalFixture.ACTION);
        texts.put("reason", DutyJournalFixture.REASON);
        return texts;
    }

    // Asks to add an entry as a session does, with the given machine token.
    private ResultActions addEntry(String token, String runId, Map<String, String> texts) throws Exception {
        return mockMvc.perform(asAgent(token, post(AGENT_RUNS + runId + "/journal"), JSON.writeValueAsString(texts)));
    }

    // Asks to start the run as a session of the duty's agent does.
    private ResultActions startRun(String runId) throws Exception {
        return mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"),
                "{\"sessionId\":\"session-duty\"}"));
    }

    // The number of stored entries in the journal of the duty.
    private long entriesOfDuty(UUID journalDutyId) {
        return count("SELECT count(*) FROM skills.duty_journal_entries WHERE duty_id = ?", journalDutyId);
    }

    // The number of stored entries that the run wrote, whatever duty they name.
    private long entriesOfRun(String runId) {
        return count("SELECT count(*) FROM skills.duty_journal_entries WHERE run_id = ?::uuid", runId);
    }

    // Every column of the only entry that the run wrote.
    private Map<String, Object> onlyEntryOfRun(String runId) {
        return jdbcTemplate.queryForMap("SELECT * FROM skills.duty_journal_entries WHERE run_id = ?::uuid", runId);
    }

    @Nested
    @DisplayName("Adding an entry to the journal of the duty of a run")
    class AddJournalEntry {

        @Test
        @DisplayName("A running duty run adds an entry: 201 without data, stored for its duty with the texts as sent")
        void runningDutyRun_storesTheTextsAsSentForItsDuty() throws Exception {
            // Arrange
            // The agent's duty run is running.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            // One text has spaces around it, a line break, quotes and an accent, which nothing may change.
            Map<String, String> texts = validTexts();
            String observation = "  Sample \"observation\"\nwith an \u00E9 ";
            texts.put("observation", observation);

            // Act: the session adds the entry.
            ResultActions answer = addEntry(machineToken, runId, texts);

            // Assert
            // The session is told that the entry was added, and gets nothing back.
            answer.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").doesNotExist());
            // The row names the organization, duty and run of the run and holds the three texts as sent.
            assertThat(onlyEntryOfRun(runId))
                    .containsEntry("organization_id", organizationId)
                    .containsEntry("duty_id", dutyId)
                    .containsEntry("run_id", UUID.fromString(runId))
                    .containsEntry("observation", observation)
                    .containsEntry("action", DutyJournalFixture.ACTION)
                    .containsEntry("reason", DutyJournalFixture.REASON);
        }

        @Test
        @DisplayName("After a person stopped the duty, its run adds nothing: 409 SKL_AGW_019")
        void dutyStoppedByAPerson_isRefusedAndStoresNothing() throws Exception {
            // Arrange: an admin stops the duty while its run is running, which cancels the run.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            dutyService.stopDuty(tenant.admin().getUser(), organizationId, dutyId);

            // Act: the session, which still works, adds an entry.
            ResultActions answer = addEntry(machineToken, runId, validTexts());

            // Assert: the session is told that its run is not running, and nothing is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_AGW_019"));
            assertThat(entriesOfDuty(dutyId)).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"STOPPED", "PAUSED"})
        @DisplayName("A run that still runs adds nothing for a duty that is not active: 409 SKL_AGW_054")
        void dutyNotActiveWhileItsRunRuns_isRefusedAndStoresNothing(String dutyStatus) throws Exception {
            // Arrange: only the stored status of the duty changes, so its run keeps running.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            jdbcTemplate.update("UPDATE skills.duties SET status = ?::skills_duty_status_enum WHERE id = ?", dutyStatus,
                    dutyId);

            // Act: the session adds an entry.
            ResultActions answer = addEntry(machineToken, runId, validTexts());

            // Assert: the session is told that the duty takes no more writes, and nothing is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_AGW_054"));
            assertThat(entriesOfDuty(dutyId)).isZero();
        }

        @Test
        @DisplayName("Another agent cannot write through the run: 403 SKL_AGW_001, and neither duty gets an entry")
        void runOfAnotherAgent_isForbiddenAndStoresNothingInEitherDuty() throws Exception {
            // Arrange
            // The duty run of the first agent is running.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            // A second agent of the organization has a duty and a running run of its own.
            String otherAgentId = fireableAgent();
            UUID otherDutyId = insertActiveDuty(otherAgentId);
            insertDutyRun(otherDutyId, otherAgentId, AgentRunState.RUNNING);
            String otherMachineToken = issueMachineToken(otherAgentId);

            // Act: the session of the second agent names the run of the first.
            ResultActions answer = addEntry(otherMachineToken, runId, validTexts());

            // Assert: the call is forbidden, and nothing is stored in the journal of either duty.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("SKL_AGW_001"));
            assertThat(entriesOfDuty(dutyId)).isZero();
            assertThat(entriesOfDuty(otherDutyId)).isZero();
        }

        @Test
        @DisplayName("A run on a ticket has no journal to write: 409 SKL_AGW_053")
        void runOnATicket_isRefusedAndStoresNothing() throws Exception {
            // Arrange: the agent has a build run on a ticket.
            String runId = queuedBuildRun(agentId).runId();

            // Act: the session adds an entry for that run.
            ResultActions answer = addEntry(machineToken, runId, validTexts());

            // Assert: the session is told that this is no duty run, and nothing is stored.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_AGW_053"));
            assertThat(entriesOfRun(runId)).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "observation, SKL_DTY_005",
                "action, SKL_DTY_006",
                "reason, SKL_DTY_007"
        })
        @DisplayName("An entry without one of its texts is refused with 422 and the code of that text")
        void missingText_isRefusedWithItsOwnCode(String missingText, String errorCode) throws Exception {
            // Arrange: the duty run is running, and one text is left out of the entry.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            Map<String, String> texts = validTexts();
            texts.remove(missingText);

            // Act: the session adds the entry.
            ResultActions answer = addEntry(machineToken, runId, texts);

            // Assert: the code names the missing text, and nothing is stored.
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value(errorCode));
            assertThat(entriesOfDuty(dutyId)).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "observation, SKL_DTY_005",
                "action, SKL_DTY_006",
                "reason, SKL_DTY_007"
        })
        @DisplayName("An entry with a text of 2001 characters is refused with 422 and the code of that text")
        void tooLongText_isRefusedWithItsOwnCode(String tooLongText, String errorCode) throws Exception {
            // Arrange: the duty run is running, and one text is a character longer than allowed.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            Map<String, String> texts = validTexts();
            texts.put(tooLongText, "a".repeat(2001));

            // Act: the session adds the entry.
            ResultActions answer = addEntry(machineToken, runId, texts);

            // Assert: the code names the text that is too long, and nothing is stored.
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value(errorCode));
            assertThat(entriesOfDuty(dutyId)).isZero();
        }

        @Test
        @DisplayName("A run adds its 20th entry, and the 21st is refused: 409 SKL_DTY_008")
        void twentyFirstEntry_isRefused() throws Exception {
            // Arrange
            // The running run already has 19 entries.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            for (int entryNumber = 1; entryNumber <= 19; entryNumber++) {
                DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, UUID.fromString(runId),
                        ENTRY_TIME.plusSeconds(entryNumber));
            }
            // It adds the last one it may.
            addEntry(machineToken, runId, validTexts()).andExpect(status().isCreated());

            // Act: the session adds one more.
            ResultActions answer = addEntry(machineToken, runId, validTexts());

            // Assert: the session is told that the run is full, and the journal keeps its 20 entries.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_DTY_008"));
            assertThat(entriesOfDuty(dutyId)).isEqualTo(20);
        }
    }

    @Nested
    @DisplayName("Serving the journal of a duty in the brief of its run")
    class StartRun {

        @Test
        @DisplayName("The brief of a duty without entries holds the notice and an empty list")
        void dutyWithoutEntries_servesTheNoticeAndAnEmptyList() throws Exception {
            // Arrange: a run of the duty waits, and no run wrote an entry yet.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);

            // Act: the session starts the run.
            ResultActions answer = startRun(runId);

            // Assert: the journal is there, with its notice and without an entry.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.journal.notice").value(AgentRunConstant.JOURNAL_NOTICE))
                    .andExpect(jsonPath("$.data.journal.entries").isArray())
                    .andExpect(jsonPath("$.data.journal.entries").isEmpty());
        }

        @Test
        @DisplayName("Of 51 entries the brief serves the newest 50, newest first, without the oldest")
        void fiftyOneEntries_servesTheNewestFiftyNewestFirst() throws Exception {
            // Arrange
            // An earlier run of the duty has ended and wrote the oldest entry.
            UUID earlierRunId = UUID.fromString(insertDutyRun(dutyId, agentId, AgentRunState.SUCCEEDED));
            DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, earlierRunId, ENTRY_TIME);
            // It wrote fifty more, each a minute after the one before; their times are kept with the newest first.
            List<Instant> newestFiftyTimes = new ArrayList<>();
            for (int minutesLater = 1; minutesLater <= 50; minutesLater++) {
                Instant entryTime = ENTRY_TIME.plusSeconds(60L * minutesLater);
                DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, earlierRunId, entryTime);
                newestFiftyTimes.addFirst(entryTime);
            }
            // The next run of the duty waits.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);

            // Act: the session starts the next run.
            ResultActions answer = startRun(runId);

            // Assert: exactly the fifty later entries are served, newest first.
            answer.andExpect(status().isOk());
            String brief = answer.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            List<String> servedTimes = JsonPath.read(brief, "$.data.journal.entries[*].createdAt");
            List<Instant> servedInstants = new ArrayList<>();
            for (String servedTime : servedTimes) {
                servedInstants.add(Instant.parse(servedTime));
            }
            assertThat(servedInstants).containsExactlyElementsOf(newestFiftyTimes);
        }

        @Test
        @DisplayName("Of an agent's two duties only that of the run gets the entry, and the other brief is without it")
        void entryOfOneDuty_isNotServedForTheOtherDutyOfTheAgent() throws Exception {
            // Arrange
            // The agent has a second duty, whose run waits while the run of the first one is running.
            UUID otherDutyId = insertActiveDuty(agentId);
            String otherRunId = insertDutyRun(otherDutyId, agentId, AgentRunState.QUEUED);
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            // The session of the first duty adds an entry.
            addEntry(machineToken, runId, validTexts()).andExpect(status().isCreated());

            // Act: a session starts the run of the second duty.
            ResultActions answer = startRun(otherRunId);

            // Assert
            // The entry is only in the journal of the first duty.
            assertThat(entriesOfDuty(dutyId)).isEqualTo(1);
            assertThat(entriesOfDuty(otherDutyId)).isZero();
            // The brief of the second duty does not show it.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.journal.entries").isArray())
                    .andExpect(jsonPath("$.data.journal.entries").isEmpty());
        }

        @Test
        @DisplayName("Hidden characters are stored as sent and served as markers to the next run")
        void hiddenCharacters_areStoredAsSentAndServedAsMarkers() throws Exception {
            // Arrange
            // The texts hold a character that turns the direction, one without a width and an invisible tag letter.
            Map<String, String> texts = new HashMap<>();
            texts.put("observation", "Sample\u202Eobservation");
            texts.put("action", "Sample\u200Baction");
            texts.put("reason", "Sample\uDB40\uDC41reason");
            // A running run of the duty adds them and ends.
            String earlierRunId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
            addEntry(machineToken, earlierRunId, texts).andExpect(status().isCreated());
            jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                    + "finished_at = now() WHERE id = ?::uuid", earlierRunId);
            // The next run of the duty waits.
            String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);

            // Act: the session starts the next run.
            ResultActions answer = startRun(runId);

            // Assert
            // The journal keeps the texts as they were sent.
            assertThat(onlyEntryOfRun(earlierRunId))
                    .containsEntry("observation", texts.get("observation"))
                    .containsEntry("action", texts.get("action"))
                    .containsEntry("reason", texts.get("reason"));
            // The next session reads who wrote the entry and when, with a marker for each hidden character.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.journal.entries.length()").value(1))
                    .andExpect(jsonPath("$.data.journal.entries[0].runId").value(earlierRunId))
                    .andExpect(jsonPath("$.data.journal.entries[0].createdAt").isNotEmpty())
                    .andExpect(jsonPath("$.data.journal.entries[0].observation")
                            .value("Sample\u27E8U+202E\u27E9observation"))
                    .andExpect(jsonPath("$.data.journal.entries[0].action").value("Sample\u27E8U+200B\u27E9action"))
                    .andExpect(jsonPath("$.data.journal.entries[0].reason").value("Sample\u27E8U+E0041\u27E9reason"));
        }
    }
}
