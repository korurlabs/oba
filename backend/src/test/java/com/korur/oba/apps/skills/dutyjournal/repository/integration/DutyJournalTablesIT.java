package com.korur.oba.apps.skills.dutyjournal.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.apps.skills.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.repository.DutyJournalEntryRepository;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves that the journal entry entity maps onto the migrated PostgreSQL schema, that a stored entry is never changed,
 * and that the database refuses an entry that breaks its rules and a delete that would erase a journal.
 *
 * Bigger picture:
 * Every step commits, so a read comes from the database and not from the persistence context that wrote it. The
 * refusals use plain SQL, so no application code can hide a gap in the schema.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
class DutyJournalTablesIT extends ObaIntegrationTest {

    private static final Instant ENTRY_TIME = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private DutyJournalEntryRepository dutyJournalEntryRepository;

    private TransactionTemplate transaction;
    private UUID organizationId;
    private UUID agentUserId;
    private UUID personId;
    private UUID dutyId;
    private UUID runId;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        organizationId = createOrganization().getId();
        agentUserId = createUser().getId();
        personId = createUser().getId();
        dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
        runId = aRunOf(dutyId);
    }

    // A stored run of the given duty.
    private UUID aRunOf(UUID dutyOfTheRun) {
        return DutyFixture.insertRun(jdbcTemplate, organizationId, dutyOfTheRun, agentUserId, personId,
                AgentRunState.QUEUED);
    }

    // Stores an entry with sample texts, except for the named text, which gets the given value.
    private void insertEntryWithText(String textColumn, String text) {
        String observation = DutyJournalFixture.OBSERVATION;
        String action = DutyJournalFixture.ACTION;
        String reason = DutyJournalFixture.REASON;
        switch (textColumn) {
            case "observation" -> observation = text;
            case "action" -> action = text;
            case "reason" -> reason = text;
            default -> throw new IllegalArgumentException("Unknown text column: " + textColumn);
        }
        DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, runId, observation, action, reason);
    }

    private void assertRefused(ThrowingCallable write, String expectedMessagePart) {
        assertThatThrownBy(write)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(expectedMessagePart);
    }

    @Nested
    @DisplayName("Storing a journal entry")
    class Storing {

        @Test
        @DisplayName("An entry with texts of the greatest length reads back as it was stored, with its time")
        void entryWithLongestTexts_readsBackAsStoredWithItsTime() {
            // Arrange: an entry whose three texts differ and have the greatest length
            DutyJournalEntry entry = DutyJournalEntry.builder()
                    .organizationId(organizationId)
                    .dutyId(dutyId)
                    .runId(runId)
                    .observation("o".repeat(DutyJournalConstant.TEXT_MAX_LENGTH))
                    .action("a".repeat(DutyJournalConstant.TEXT_MAX_LENGTH))
                    .reason("r".repeat(DutyJournalConstant.TEXT_MAX_LENGTH))
                    .build();

            // Act: the entry is stored
            dutyJournalEntryRepository.saveAndFlush(entry);

            // Assert: a later transaction reads the same entry, and it has a time
            transaction.executeWithoutResult(status -> {
                DutyJournalEntry stored = entityManager.find(DutyJournalEntry.class, entry.getId());
                assertThat(stored).isNotSameAs(entry);
                assertThat(stored.getCreatedAt()).isNotNull();
                assertThat(stored.getUpdatedAt()).isNotNull();
                assertThat(stored).usingRecursiveComparison()
                        .ignoringFields("createdAt", "updatedAt")
                        .isEqualTo(entry);
            });
        }
    }

    @Nested
    @DisplayName("Changing a stored journal entry")
    class Changing {

        @Test
        @DisplayName("A change to a loaded entry never reaches the database")
        void changedText_leavesTheRowAsItWas() {
            // Arrange: a stored entry, and its row as it is now
            UUID entryId = DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, runId, ENTRY_TIME);
            Map<String, Object> rowBefore = jdbcTemplate.queryForMap(
                    "SELECT * FROM skills.duty_journal_entries WHERE id = ?", entryId);

            // Act: a text of the loaded entry is changed past the missing setter, and the transaction commits
            transaction.executeWithoutResult(status -> {
                DutyJournalEntry loaded = entityManager.find(DutyJournalEntry.class, entryId);
                ReflectionTestUtils.setField(loaded, "observation", "Changed observation");
            });

            // Assert: every column still holds what it held, the time of the last change included
            Map<String, Object> rowAfter = jdbcTemplate.queryForMap(
                    "SELECT * FROM skills.duty_journal_entries WHERE id = ?", entryId);
            assertThat(rowAfter).isEqualTo(rowBefore);
        }
    }

    @Nested
    @DisplayName("Refusing a journal entry that breaks a rule")
    class Refusing {

        @ParameterizedTest
        @ValueSource(strings = {"observation", "action", "reason"})
        @DisplayName("No text of an entry is longer than 2000 characters")
        void textOf2001Characters_isRefused(String textColumn) {
            // Arrange: a text that is one character too long
            String tooLongText = "x".repeat(DutyJournalConstant.TEXT_MAX_LENGTH + 1);

            // Act and Assert: the entry is refused by the length of its column, the only one with a long text
            assertRefused(() -> insertEntryWithText(textColumn, tooLongText),
                    "value too long for type character varying(2000)");
        }

        @ParameterizedTest
        @ValueSource(strings = {"observation", "action", "reason"})
        @DisplayName("An entry cannot be stored without one of its texts")
        void missingText_isRefused(String textColumn) {
            // Act and Assert: the entry is refused because that text is missing
            assertRefused(() -> insertEntryWithText(textColumn, null), "null value in column \"" + textColumn + "\"");
        }

        @Test
        @DisplayName("An entry cannot name a run that does not exist")
        void unknownRun_isRefused() {
            // Act and Assert: the entry is refused by its key to the run
            assertRefused(() -> DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId,
                    UUID.randomUUID(), ENTRY_TIME), "duty_journal_entries_run_id_fk");
        }

        @Test
        @DisplayName("An entry cannot name a duty that does not exist")
        void unknownDuty_isRefused() {
            // Act and Assert: the entry is refused by its key to the duty
            assertRefused(() -> DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, UUID.randomUUID(),
                    runId, ENTRY_TIME), "duty_journal_entries_duty_id_fk");
        }
    }

    @Nested
    @DisplayName("Deleting what a journal entry belongs to")
    class Deleting {

        @Test
        @DisplayName("A run that has a journal entry cannot be deleted")
        void runWithAnEntry_isNotDeleted() {
            // Arrange: the run wrote an entry
            DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, runId, ENTRY_TIME);

            // Act and Assert: the delete is refused by the key from the entry to the run
            assertRefused(() -> jdbcTemplate.update("DELETE FROM skills.agent_runs WHERE id = ?", runId),
                    "duty_journal_entries_run_id_fk");
        }

        @Test
        @DisplayName("A duty that has a journal entry cannot be deleted")
        void dutyWithAnEntry_isNotDeleted() {
            // Arrange: a duty without a run of its own, because a run would already refuse the delete of its duty
            UUID dutyWithoutRun = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
            // The duty has an entry that names the run of the other duty.
            DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyWithoutRun, runId, ENTRY_TIME);

            // Act and Assert: the delete is refused by the key from the entry to the duty
            assertRefused(() -> jdbcTemplate.update("DELETE FROM skills.duties WHERE id = ?", dutyWithoutRun),
                    "duty_journal_entries_duty_id_fk");
        }

        @Test
        @DisplayName("Deleting the organization deletes its duties, runs and journal entries")
        void deletedOrganization_takesItsDutyRunAndEntryAlong() {
            // Arrange: the run wrote an entry
            UUID entryId = DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, runId, ENTRY_TIME);

            // Act: the row of the organization is deleted
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);

            // Assert: the duty, the run and the entry are gone
            assertThat(count("SELECT count(*) FROM skills.duties WHERE id = ?", dutyId)).isZero();
            assertThat(count("SELECT count(*) FROM skills.agent_runs WHERE id = ?", runId)).isZero();
            assertThat(count("SELECT count(*) FROM skills.duty_journal_entries WHERE id = ?", entryId)).isZero();
        }
    }
}
