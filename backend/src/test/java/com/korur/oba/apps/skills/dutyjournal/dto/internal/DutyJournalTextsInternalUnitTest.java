package com.korur.oba.apps.skills.dutyjournal.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;

/**
 * Purpose:
 * Pins that the texts of a journal entry are never printed with the record that carries them.
 *
 * Bigger picture:
 * A record prints all its values by default, and the texts may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("The texts of a new journal entry")
class DutyJournalTextsInternalUnitTest {

    @Nested
    @DisplayName("Describing the texts for a log")
    class ToString {

        @Test
        @DisplayName("The description holds none of the three texts")
        void description_leavesOutTheTexts() {
            // Arrange: an entry with an observation, an action and a reason.
            DutyJournalTextsInternal texts = new DutyJournalTextsInternal(DutyJournalFixture.OBSERVATION,
                    DutyJournalFixture.ACTION, DutyJournalFixture.REASON);

            // Act: the texts are described as a log line would print them.
            String description = texts.toString();

            // Assert: the description names the type, and no text is in it.
            assertThat(description)
                    .contains("DutyJournalTextsInternal")
                    .doesNotContain(DutyJournalFixture.OBSERVATION, DutyJournalFixture.ACTION,
                            DutyJournalFixture.REASON);
        }
    }
}
