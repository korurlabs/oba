package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;

/**
 * Purpose:
 * Pins that the texts of a journal entry are never printed with the brief that serves them.
 *
 * Bigger picture:
 * A record prints all its values by default, and the texts may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("A journal entry in a brief")
class AgentRunJournalEntryRefUnitTest {

    @Nested
    @DisplayName("Describing the entry for a log")
    class ToString {

        @Test
        @DisplayName("The description holds none of the three texts")
        void description_leavesOutTheTexts() {
            // Arrange: an entry with an observation, an action and a reason.
            AgentRunJournalEntryRef entry = new AgentRunJournalEntryRef(UUID.randomUUID(),
                    Instant.parse("2026-12-01T07:00:00Z"), DutyJournalFixture.OBSERVATION, DutyJournalFixture.ACTION,
                    DutyJournalFixture.REASON);

            // Act: the entry is described as a log line would print it.
            String description = entry.toString();

            // Assert: the description names the type, and no text is in it.
            assertThat(description)
                    .contains("AgentRunJournalEntryRef")
                    .doesNotContain(DutyJournalFixture.OBSERVATION, DutyJournalFixture.ACTION,
                            DutyJournalFixture.REASON);
        }
    }
}
