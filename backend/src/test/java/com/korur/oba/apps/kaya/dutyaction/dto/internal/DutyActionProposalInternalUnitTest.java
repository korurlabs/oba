package com.korur.oba.apps.kaya.dutyaction.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;

/**
 * Purpose:
 * Pins that no part of a proposed action is ever printed with the record that carries it.
 *
 * Bigger picture:
 * A record prints all its values by default, and what an agent sends may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@DisplayName("The parts of a new proposed action")
class DutyActionProposalInternalUnitTest {

    @Nested
    @DisplayName("Describing the proposal for a log")
    class ToString {

        @Test
        @DisplayName("P6: The description holds no kind, name, value, reason or expectation")
        void description_leavesOutEveryPart() {
            // Arrange: a proposal with a kind, a campaign, a note, a reason and an expectation.
            DutyActionProposalInternal proposal = new DutyActionProposalInternal(
                    DutyActionKind.ADS_CAMPAIGN_PAUSE.name(), DutyActionProposalFixture.sampleValues(),
                    DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION);

            // Act: the proposal is described as a log line would print it.
            String description = proposal.toString();

            // Assert: the description names the type, and no part of the proposal is in it.
            assertThat(description)
                    .contains("DutyActionProposalInternal")
                    .doesNotContain(DutyActionKind.ADS_CAMPAIGN_PAUSE.name(), DutyActionProposalFixture.REASON,
                            DutyActionProposalFixture.EXPECTATION)
                    .doesNotContain(DutyActionProposalFixture.sampleValues().keySet())
                    .doesNotContain(DutyActionProposalFixture.sampleValues().values());
        }
    }
}
