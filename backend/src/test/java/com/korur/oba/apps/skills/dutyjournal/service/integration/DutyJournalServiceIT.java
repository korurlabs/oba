package com.korur.oba.apps.skills.dutyjournal.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.dutyjournal.dto.internal.DutyJournalTextsInternal;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.service.DutyJournalService;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

/**
 * Purpose:
 * Proves on PostgreSQL which agent run may add an entry to the journal of a duty, what is stored of it and how many
 * entries one run may add.
 *
 * Bigger picture:
 * The number of entries has no constraint in the database. It holds only because every add waits for the lock on the
 * duty before it counts, which only real transactions can prove. The entries that fill a run are stored by plain SQL,
 * so a test does not depend on the add it is about.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("Writing the journal of a duty on PostgreSQL")
class DutyJournalServiceIT extends AbstractAgentRunIT {

    // One emoji is one character of the column, but two of a Java string.
    private static final String EMOJI = "\uD83D\uDE00";

    private final DutyJournalTextsInternal texts = new DutyJournalTextsInternal(DutyJournalFixture.OBSERVATION,
            DutyJournalFixture.ACTION, DutyJournalFixture.REASON);

    @Autowired
    private DutyJournalService dutyJournalService;

    private String agentId;
    private User agent;
    private UUID organizationId;
    private UUID dutyId;

    @BeforeEach
    void setUpDuty() throws Exception {
        agentId = fireableAgent();
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
    }

    // A stored run of the duty of the agent in the given state.
    private UUID aRunInState(AgentRunState state) {
        return UUID.fromString(insertDutyRun(dutyId, agentId, state));
    }

    // Stores the given number of entries of the run.
    private void storeEntries(UUID runId, int numberOfEntries) {
        for (int entryNumber = 1; entryNumber <= numberOfEntries; entryNumber++) {
            DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, runId, DutyJournalFixture.OBSERVATION,
                    DutyJournalFixture.ACTION, DutyJournalFixture.REASON);
        }
    }

    // The number of stored entries that the run wrote.
    private long entriesOfRun(UUID runId) {
        return count("SELECT count(*) FROM skills.duty_journal_entries WHERE run_id = ?", runId);
    }

    // Every column of every stored entry of the run, in a fixed order.
    private List<Map<String, Object>> rowsOfRun(UUID runId) {
        return jdbcTemplate.queryForList("SELECT * FROM skills.duty_journal_entries WHERE run_id = ? ORDER BY id",
                runId);
    }

    // The stored row of one entry.
    private Map<String, Object> rowOfEntry(UUID entryId) {
        return jdbcTemplate.queryForMap("SELECT * FROM skills.duty_journal_entries WHERE id = ?", entryId);
    }

    @Nested
    @DisplayName("Adding an entry to the journal of the agent's duty")
    class AddEntry {

        @Test
        @DisplayName("A valid entry reads back with the organization, duty and run of the run, its texts and a time")
        void validEntry_readsBackWithTheIdsOfTheRunItsTextsAndATime() {
            // Arrange: the agent's duty run is running.
            UUID runId = aRunInState(AgentRunState.RUNNING);

            // Act: the agent adds an entry.
            DutyJournalEntry addedEntry = dutyJournalService.addEntry(agent, runId, texts);

            // Assert
            // The stored row belongs to the organization, duty and run of the run.
            Map<String, Object> row = rowOfEntry(addedEntry.getId());
            assertThat(row)
                    .containsEntry("organization_id", organizationId)
                    .containsEntry("duty_id", dutyId)
                    .containsEntry("run_id", runId);
            // It holds the three texts and the time it was written.
            assertThat(row)
                    .containsEntry("observation", DutyJournalFixture.OBSERVATION)
                    .containsEntry("action", DutyJournalFixture.ACTION)
                    .containsEntry("reason", DutyJournalFixture.REASON);
            assertThat(row.get("created_at")).isNotNull();
            assertThat(addedEntry.getCreatedAt()).isNotNull();
        }

        @Test
        @DisplayName("Texts of 2000 emoji are stored as written")
        void textsOf2000Emoji_areStoredAsWritten() {
            // Arrange: a running run, and texts as long as the columns allow, counted in characters.
            UUID runId = aRunInState(AgentRunState.RUNNING);
            String longestText = EMOJI.repeat(2000);

            // Act: the agent adds the entry.
            DutyJournalEntry addedEntry = dutyJournalService.addEntry(agent, runId,
                    new DutyJournalTextsInternal(longestText, longestText, longestText));

            // Assert: the database holds every character of the three texts.
            assertThat(rowOfEntry(addedEntry.getId()))
                    .containsEntry("observation", longestText)
                    .containsEntry("action", longestText)
                    .containsEntry("reason", longestText);
        }

        @Test
        @DisplayName("A run that has ended cannot add an entry")
        void endedRun_isRefused() {
            // Arrange: the duty run has succeeded.
            UUID runId = aRunInState(AgentRunState.SUCCEEDED);

            // Act and Assert: the entry is refused, because the run is not running.
            assertThatThrownBy(() -> dutyJournalService.addEntry(agent, runId, texts))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_019"));

            // Assert: nothing was stored.
            assertThat(entriesOfRun(runId)).isZero();
        }

        @Test
        @DisplayName("A run on a ticket cannot add an entry")
        void runOnATicket_isRefused() throws Exception {
            // Arrange: the agent has a build run on a ticket.
            UUID runId = UUID.fromString(queuedBuildRun(agentId).runId());

            // Act and Assert: the entry is refused, because the run has no duty.
            assertThatThrownBy(() -> dutyJournalService.addEntry(agent, runId, texts))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_053"));

            // Assert: nothing was stored.
            assertThat(entriesOfRun(runId)).isZero();
        }

        @Test
        @DisplayName("Another agent of the organization cannot add an entry for the run")
        void runOfAnotherAgent_isForbidden() throws Exception {
            // Arrange: the duty run is running, and there is a second agent.
            UUID runId = aRunInState(AgentRunState.RUNNING);
            User otherAgent = userRepository.findById(UUID.fromString(fireableAgent())).orElseThrow();

            // Act and Assert: the second agent is refused.
            assertThatThrownBy(() -> dutyJournalService.addEntry(otherAgent, runId, texts))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_001"));

            // Assert: nothing was stored.
            assertThat(entriesOfRun(runId)).isZero();
        }

        @Test
        @DisplayName("An agent of another organization does not find the run")
        void agentOfAnotherOrganization_doesNotFindTheRun() {
            // Arrange: the duty run is running, and a second organization has an agent of its own.
            UUID runId = aRunInState(AgentRunState.RUNNING);
            String otherAgentId = createAgent(newTenant(), uniqueAgentName(), AgentFlow.ROUTINE,
                    AgentProvider.ANTHROPIC, "SKILLS");
            User otherAgent = userRepository.findById(UUID.fromString(otherAgentId)).orElseThrow();

            // Act and Assert: for that agent the run does not exist.
            assertThatThrownBy(() -> dutyJournalService.addEntry(otherAgent, runId, texts))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_012"));

            // Assert: nothing was stored.
            assertThat(entriesOfRun(runId)).isZero();
        }

        @Test
        @DisplayName("A run whose duty is stopped cannot add an entry")
        void stoppedDuty_isRefused() {
            // Arrange: a person stopped the duty while its run was running.
            UUID runId = aRunInState(AgentRunState.RUNNING);
            jdbcTemplate.update("UPDATE skills.duties SET status = 'STOPPED'::skills_duty_status_enum WHERE id = ?",
                    dutyId);

            // Act and Assert: the entry is refused, because the duty takes no more writes.
            assertThatThrownBy(() -> dutyJournalService.addEntry(agent, runId, texts))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_054"));

            // Assert: nothing was stored.
            assertThat(entriesOfRun(runId)).isZero();
        }

        @Test
        @DisplayName("A run adds its 20th entry, and the next one is refused without changing the 20")
        void twentyFirstEntry_isRefusedAndTheTwentyStayAsTheyWere() {
            // Arrange
            // The running run has 19 entries and adds the last one it may.
            UUID runId = aRunInState(AgentRunState.RUNNING);
            storeEntries(runId, 19);
            dutyJournalService.addEntry(agent, runId, texts);
            // The 20 rows as they are now.
            List<Map<String, Object>> rowsBefore = rowsOfRun(runId);

            // Act and Assert: the next entry is refused, because the run is full.
            assertThatThrownBy(() -> dutyJournalService.addEntry(agent, runId, texts))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_008"));

            // Assert: there are still 20 entries, each as it was.
            assertThat(rowsOfRun(runId)).hasSize(20).isEqualTo(rowsBefore);
        }

        @Test
        @DisplayName("The entries of an earlier run of the duty do not count for the running run")
        void fullEarlierRunOfTheDuty_leavesRoomForTheRunningRun() {
            // Arrange
            // An earlier run of the duty added 20 entries and has ended.
            UUID earlierRunId = aRunInState(AgentRunState.SUCCEEDED);
            storeEntries(earlierRunId, 20);
            // A later run of the same duty is running.
            UUID runId = aRunInState(AgentRunState.RUNNING);

            // Act: the running run adds an entry.
            dutyJournalService.addEntry(agent, runId, texts);

            // Assert: the entry is stored for the running run.
            assertThat(entriesOfRun(runId)).isEqualTo(1);
        }

        @Test
        @DisplayName("Of two entries added at the same moment with one place left, one is stored")
        void twoAddsAtOnceWithOnePlaceLeft_storeOneEntry() throws Exception {
            // Arrange: the running run has 19 entries.
            UUID runId = aRunInState(AgentRunState.RUNNING);
            storeEntries(runId, 19);
            ExecutorService executor = pool(2);
            List<DutyJournalEntry> storedEntries = new ArrayList<>();
            List<Throwable> refusals = new ArrayList<>();

            // Act: both adds wait for the duty, whose row a transaction of the test holds, then run.
            try {
                Holder dutyLock = hold(executor, () -> jdbcTemplate.queryForList(
                        "SELECT id FROM skills.duties WHERE id = ? FOR UPDATE", dutyId), true);
                Callable<DutyJournalEntry> add = () -> dutyJournalService.addEntry(agent, runId, texts);
                List<Future<DutyJournalEntry>> adds = startAll(executor, List.of(add, add));
                awaitBlockedSessions(2);
                dutyLock.end();
                for (Future<DutyJournalEntry> pendingAdd : adds) {
                    try {
                        storedEntries.add(pendingAdd.get(60, TimeUnit.SECONDS));
                    } catch (ExecutionException failure) {
                        refusals.add(failure.getCause());
                    }
                }
            } finally {
                executor.shutdownNow();
            }

            // Assert
            // One add stored its entry, and the other was told that the run is full.
            assertThat(storedEntries).hasSize(1);
            assertThat(refusals).singleElement()
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_008"));
            // The run has as many entries as one run may add.
            assertThat(entriesOfRun(runId)).isEqualTo(20);
        }
    }
}
