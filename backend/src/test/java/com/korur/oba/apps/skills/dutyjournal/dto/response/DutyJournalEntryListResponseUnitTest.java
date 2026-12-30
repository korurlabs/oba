package com.korur.oba.apps.skills.dutyjournal.dto.response;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;

/**
 * Purpose:
 * Pins that the texts of a journal entry are never printed with the row that serves them.
 *
 * Bigger picture:
 * A record prints all its values by default, and the texts may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("A row of a duty's journal")
class DutyJournalEntryListResponseUnitTest {

    @Nested
    @DisplayName("Describing the row for a log")
    class ToString {

        @Test
        @DisplayName("The description holds none of the three texts")
        void description_leavesOutTheTexts() {
            // Arrange: a row with an observation, an action and a reason.
            DutyJournalEntryListResponse row = DutyJournalEntryListResponse.builder()
                    .id(UUID.randomUUID())
                    .runId(UUID.randomUUID())
                    .createdAt(Instant.parse("2026-12-01T07:00:00Z"))
                    .observation(DutyJournalFixture.OBSERVATION)
                    .action(DutyJournalFixture.ACTION)
                    .reason(DutyJournalFixture.REASON)
                    .build();

            // Act: the row is described as a log line would print it.
            String description = row.toString();

            // Assert: the description names the type, and no text is in it.
            assertThat(description)
                    .contains("DutyJournalEntryListResponse")
                    .doesNotContain(DutyJournalFixture.OBSERVATION, DutyJournalFixture.ACTION,
                            DutyJournalFixture.REASON);
        }
    }
}
