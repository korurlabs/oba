package com.korur.oba.apps.skills.dutyjournal.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.service.DutyJournalQueryService;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves on PostgreSQL which entries of a duty's journal a read gives, in which order and how many at most.
 *
 * Bigger picture:
 * The order, the bound and the filters live in the name of the repository method, so only a real query can prove them.
 * The entries are stored by plain SQL, because the order needs entries of a chosen time.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
class DutyJournalQueryServiceIT extends ObaIntegrationTest {

    private static final Instant ENTRY_TIME = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private DutyJournalQueryService dutyJournalQueryService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID organizationId;
    private UUID agentUserId;
    private UUID personId;
    private UUID dutyId;
    private UUID runId;

    @BeforeEach
    void setUp() {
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

    // A stored entry of the duty that was written at the given time.
    private UUID anEntryWrittenAt(Instant createdAt) {
        return DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, dutyId, runId, createdAt);
    }

    // Reads the latest entries while the database may not walk an index. The index of the journal ends with the id, so
    // walking it would give entries of the same time in id order even if the read did not ask for that order.
    private List<DutyJournalEntry> findLatestEntriesWithoutIndexOrder() {
        return new TransactionTemplate(transactionManager).execute(status -> {
            jdbcTemplate.execute("SET LOCAL enable_indexscan = off");
            jdbcTemplate.execute("SET LOCAL enable_indexonlyscan = off");
            jdbcTemplate.execute("SET LOCAL enable_bitmapscan = off");
            return dutyJournalQueryService.findLatestEntries(organizationId, dutyId);
        });
    }

    @Nested
    @DisplayName("Finding the latest entries of a duty's journal")
    class FindLatestEntries {

        @Test
        @DisplayName("Entries of different times come back newest first")
        void entriesOfDifferentTimes_comeBackNewestFirst() {
            // Arrange: three entries, stored in another order than they were written
            UUID middleEntry = anEntryWrittenAt(ENTRY_TIME.plusSeconds(60));
            UUID newestEntry = anEntryWrittenAt(ENTRY_TIME.plusSeconds(120));
            UUID oldestEntry = anEntryWrittenAt(ENTRY_TIME);

            // Act: the latest entries of the duty are read
            List<DutyJournalEntry> latestEntries = dutyJournalQueryService.findLatestEntries(organizationId, dutyId);

            // Assert: the entries come back from the newest to the oldest
            assertThat(latestEntries).extracting(DutyJournalEntry::getId)
                    .containsExactly(newestEntry, middleEntry, oldestEntry);
        }

        @Test
        @DisplayName("Entries of the same time come back ordered by id, descending")
        void entriesOfTheSameTime_comeBackByIdDescending() {
            // Arrange
            // Ten entries of the same time, so stored order and id order hardly ever agree by chance.
            List<UUID> entriesByIdDescending = new ArrayList<>();
            for (int entryNumber = 1; entryNumber <= 10; entryNumber++) {
                entriesByIdDescending.add(anEntryWrittenAt(ENTRY_TIME));
            }
            // PostgreSQL orders ids as their text reads, while Java compares them as signed numbers.
            entriesByIdDescending.sort(Comparator.comparing(UUID::toString).reversed());

            // Act: the latest entries of the duty are read, without the help of the index order
            List<DutyJournalEntry> latestEntries = findLatestEntriesWithoutIndexOrder();

            // Assert: the entry with the highest id comes first
            assertThat(latestEntries).extracting(DutyJournalEntry::getId)
                    .containsExactlyElementsOf(entriesByIdDescending);
        }

        @Test
        @DisplayName("Of 51 entries only the newest 50 come back, without the oldest")
        void fiftyOneEntries_giveTheNewestFiftyWithoutTheOldest() {
            // Arrange
            // The oldest entry of the journal.
            anEntryWrittenAt(ENTRY_TIME);
            // Fifty later entries, each a minute newer than the one before, kept with the newest first.
            List<UUID> newestFiftyEntries = new ArrayList<>();
            for (int minutesLater = 1; minutesLater <= 50; minutesLater++) {
                newestFiftyEntries.addFirst(anEntryWrittenAt(ENTRY_TIME.plusSeconds(60L * minutesLater)));
            }

            // Act: the latest entries of the duty are read
            List<DutyJournalEntry> latestEntries = dutyJournalQueryService.findLatestEntries(organizationId, dutyId);

            // Assert: exactly the fifty later entries come back, newest first
            assertThat(latestEntries).extracting(DutyJournalEntry::getId)
                    .containsExactlyElementsOf(newestFiftyEntries);
        }

        @Test
        @DisplayName("Entries of another duty of the same organization are left out")
        void entryOfAnotherDuty_isLeftOut() {
            // Arrange
            // The duty has one entry.
            UUID entryOfTheDuty = anEntryWrittenAt(ENTRY_TIME);
            // Another duty of the organization has a newer entry, written by its own run.
            UUID otherDutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
            DutyJournalFixture.insertEntry(jdbcTemplate, organizationId, otherDutyId, aRunOf(otherDutyId),
                    ENTRY_TIME.plusSeconds(60));

            // Act: the latest entries of the first duty are read
            List<DutyJournalEntry> latestEntries = dutyJournalQueryService.findLatestEntries(organizationId, dutyId);

            // Assert: only the entry of the first duty comes back
            assertThat(latestEntries).extracting(DutyJournalEntry::getId).containsExactly(entryOfTheDuty);
        }

        @Test
        @DisplayName("Another organization gets no entry for the same duty")
        void dutyOfAnotherOrganization_givesNoEntry() {
            // Arrange: the duty has an entry, and there is a second organization
            anEntryWrittenAt(ENTRY_TIME);
            UUID otherOrganizationId = createOrganization().getId();

            // Act: the second organization reads the journal of the same duty
            List<DutyJournalEntry> latestEntries = dutyJournalQueryService.findLatestEntries(otherOrganizationId,
                    dutyId);

            // Assert: it gets nothing
            assertThat(latestEntries).isEmpty();
        }

        @Test
        @DisplayName("An unknown duty gives no entry")
        void unknownDuty_givesNoEntry() {
            // Arrange: the organization has a journal, but not of the duty that is asked for
            anEntryWrittenAt(ENTRY_TIME);

            // Act: the journal of a duty that does not exist is read
            List<DutyJournalEntry> latestEntries = dutyJournalQueryService.findLatestEntries(organizationId,
                    UUID.randomUUID());

            // Assert: nothing comes back, and the read is not refused
            assertThat(latestEntries).isEmpty();
        }

        @Test
        @DisplayName("A duty without entries gives an empty journal")
        void dutyWithoutEntries_givesNoEntry() {
            // Act: the journal of the duty is read before any run wrote an entry
            List<DutyJournalEntry> latestEntries = dutyJournalQueryService.findLatestEntries(organizationId, dutyId);

            // Assert: nothing comes back, and the read is not refused
            assertThat(latestEntries).isEmpty();
        }
    }
}
