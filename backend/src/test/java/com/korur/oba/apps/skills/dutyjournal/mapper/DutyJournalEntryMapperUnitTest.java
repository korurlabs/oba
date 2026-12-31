package com.korur.oba.apps.skills.dutyjournal.mapper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.dto.response.DutyJournalEntryListResponse;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;

/**
 * Purpose:
 * Proves that a row of a duty's journal shows its entry completely, each text in its own place, and that a character
 * the reader could not see is shown as a marker.
 *
 * Bigger picture:
 * The texts are untrusted output of an agent. The reader must see what is hidden in them, while the stored entry stays
 * as the run sent it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("Showing the entries of a duty's journal")
class DutyJournalEntryMapperUnitTest {

    private final DutyJournalEntryMapper dutyJournalEntryMapper = new DutyJournalEntryMapper();

    // An entry of a journal with the given texts.
    private DutyJournalEntry anEntry(String observation, String action, String reason) {
        return DutyJournalEntry.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .dutyId(UUID.randomUUID())
                .runId(UUID.randomUUID())
                .observation(observation)
                .action(action)
                .reason(reason)
                .createdAt(Instant.parse("2026-12-01T09:00:00Z"))
                .build();
    }

    @Nested
    @DisplayName("Turning the entries of a page into rows")
    class ToListResponses {

        @Test
        @DisplayName("A row shows the id, the run, the time and each of the three texts of its entry")
        void entry_isShownWithEveryField() {
            // Arrange: an entry with three different texts
            DutyJournalEntry entry = anEntry(DutyJournalFixture.OBSERVATION, DutyJournalFixture.ACTION,
                    DutyJournalFixture.REASON);

            // Act: the entry is turned into a row
            List<DutyJournalEntryListResponse> rows = dutyJournalEntryMapper.toListResponses(List.of(entry));

            // Assert
            // There is one row, for this entry, its run and its time.
            assertThat(rows).hasSize(1);
            DutyJournalEntryListResponse row = rows.getFirst();
            assertThat(row.id()).isEqualTo(entry.getId());
            assertThat(row.runId()).isEqualTo(entry.getRunId());
            assertThat(row.createdAt()).isEqualTo(Instant.parse("2026-12-01T09:00:00Z"));
            // Each text is in its own field.
            assertThat(row.observation()).isEqualTo(DutyJournalFixture.OBSERVATION);
            assertThat(row.action()).isEqualTo(DutyJournalFixture.ACTION);
            assertThat(row.reason()).isEqualTo(DutyJournalFixture.REASON);
        }

        @Test
        @DisplayName("A hidden character in any of the texts is shown as a marker, and the entry keeps its own texts")
        void hiddenCharacters_areShownAsMarkersWhileTheEntryKeepsItsTexts() {
            // Arrange: each text holds another character that a reader does not see
            DutyJournalEntry entry = anEntry("Saw\u202E it", "Did\u200B it", "Because\u2066 of it");

            // Act: the entry is turned into a row
            List<DutyJournalEntryListResponse> rows = dutyJournalEntryMapper.toListResponses(List.of(entry));

            // Assert
            // The reader sees which character was hidden, and where.
            DutyJournalEntryListResponse row = rows.getFirst();
            assertThat(row.observation()).isEqualTo("Saw\u27E8U+202E\u27E9 it");
            assertThat(row.action()).isEqualTo("Did\u27E8U+200B\u27E9 it");
            assertThat(row.reason()).isEqualTo("Because\u27E8U+2066\u27E9 of it");
            // The entry still holds what the run sent.
            assertThat(entry.getObservation()).isEqualTo("Saw\u202E it");
            assertThat(entry.getAction()).isEqualTo("Did\u200B it");
            assertThat(entry.getReason()).isEqualTo("Because\u2066 of it");
        }

        @Test
        @DisplayName("The rows keep the order of the entries")
        void twoEntries_keepTheirOrder() {
            // Arrange: two entries in the order the reader must see them
            DutyJournalEntry firstEntry = anEntry("First observation", "First action", "First reason");
            DutyJournalEntry secondEntry = anEntry("Second observation", "Second action", "Second reason");

            // Act: the entries are turned into rows
            List<DutyJournalEntryListResponse> rows = dutyJournalEntryMapper.toListResponses(
                    List.of(firstEntry, secondEntry));

            // Assert: the rows are in the same order
            assertThat(rows).extracting(DutyJournalEntryListResponse::id)
                    .containsExactly(firstEntry.getId(), secondEntry.getId());
        }

        @Test
        @DisplayName("A page without entries has no rows")
        void noEntries_giveNoRows() {
            // Arrange: a page without entries
            List<DutyJournalEntry> noEntries = List.of();

            // Act: the page is turned into rows
            List<DutyJournalEntryListResponse> rows = dutyJournalEntryMapper.toListResponses(noEntries);

            // Assert: there is no row
            assertThat(rows).isEmpty();
        }
    }
}
