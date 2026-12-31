package com.korur.oba.apps.kaya.dutyaction.entity;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

// 4. Internal

/**
 * Purpose:
 * Pins that the values of a proposed action can be read but not changed through the proposal, and when the time for a
 * verdict on it is over.
 *
 * Bigger picture:
 * An action must be judged and run exactly as the agent proposed it, so no reader may alter its values on the way. A
 * proposal that nobody judged in time counts as refused, so the limit of 12 hours must be exact.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@DisplayName("A proposed duty action")
class DutyActionProposalUnitTest {

    @Nested
    @DisplayName("Reading the values of the action")
    class GetActionValues {

        @Test
        @DisplayName("P8: A reader cannot add a value to the proposal")
        void addingAValue_isRefusedAndKeepsTheValues() {
            // Arrange: a proposal for one campaign.
            DutyActionProposal proposal = aProposalForTheCampaign("sample-campaign");

            // Act and Assert: adding a budget to the values that were read is refused.
            assertThatThrownBy(() -> proposal.getActionValues().put("budget", "sample-budget"))
                    .isInstanceOf(UnsupportedOperationException.class);

            // Assert: the proposal still holds only the campaign.
            assertThat(proposal.getActionValues()).isEqualTo(Map.of("campaign", "sample-campaign"));
        }

        @Test
        @DisplayName("P8: A reader cannot remove a value from the proposal")
        void removingAValue_isRefusedAndKeepsTheValues() {
            // Arrange: a proposal for one campaign.
            DutyActionProposal proposal = aProposalForTheCampaign("sample-campaign");

            // Act and Assert: removing the campaign from the values that were read is refused.
            assertThatThrownBy(() -> proposal.getActionValues().remove("campaign"))
                    .isInstanceOf(UnsupportedOperationException.class);

            // Assert: the proposal still holds the campaign.
            assertThat(proposal.getActionValues()).isEqualTo(Map.of("campaign", "sample-campaign"));
        }

        @Test
        @DisplayName("A proposal without values gives none")
        void missingValues_givesNull() {
            // Arrange: a proposal that has no values yet.
            DutyActionProposal proposal = new DutyActionProposal();

            // Act: the values are read.
            Map<String, String> actionValues = proposal.getActionValues();

            // Assert: there are none, and reading them does not fail.
            assertThat(actionValues).isNull();
        }

        @Test
        @DisplayName("A name that is stored without a value is given as it is")
        void nameWithoutAValue_isGivenAsItIs() {
            // Arrange: a proposal whose campaign has no value, as a row written with plain SQL can hold it.
            DutyActionProposal proposal = aProposalForTheCampaign(null);

            // Act: the values are read.
            Map<String, String> actionValues = proposal.getActionValues();

            // Assert: the campaign is there, still without a value.
            assertThat(actionValues).hasSize(1).containsEntry("campaign", null);
        }
    }

    @Nested
    @DisplayName("Telling when the time for a verdict ends")
    class GetVerdictWindowEnd {

        @Test
        @DisplayName("The time for a verdict ends exactly 12 hours after the action was proposed")
        void storedProposal_endsTwelveHoursAfterItsCreation() {
            // Arrange: a stored proposal.
            DutyActionProposal proposal = DutyActionProposal.builder()
                    .createdAt(Instant.parse("2026-12-31T08:00:00Z")).build();

            // Act: the end of the window is asked for.
            Instant windowEnd = proposal.getVerdictWindowEnd();

            // Assert: it is 12 hours later, to the second.
            assertThat(windowEnd).isEqualTo(Instant.parse("2026-12-31T20:00:00Z"));
        }
    }

    @Nested
    @DisplayName("Telling whether the time for a verdict is over")
    class IsVerdictWindowOver {

        private final Instant proposedAt = Instant.parse("2026-12-31T08:00:00Z");

        @Test
        @DisplayName("One millisecond before 12 hours a verdict can still be given")
        void justBeforeTheLimit_isNotOver() {
            // Arrange: a stored proposal.
            DutyActionProposal proposal = aProposalMadeAt(proposedAt);

            // Act: the window is asked for just before its end.
            boolean over = proposal.isVerdictWindowOver(proposedAt.plus(Duration.ofHours(12)).minusMillis(1));

            // Assert: it is still open.
            assertThat(over).isFalse();
        }

        @ParameterizedTest(name = "{0} ms after 12 hours")
        @ValueSource(longs = {0L, 1L})
        @DisplayName("At 12 hours and later no verdict can be given")
        void atOrAfterTheLimit_isOver(long millisAfterTheLimit) {
            // Arrange: a stored proposal.
            DutyActionProposal proposal = aProposalMadeAt(proposedAt);
            Instant now = proposedAt.plus(Duration.ofHours(12)).plusMillis(millisAfterTheLimit);

            // Act: the window is asked for.
            boolean over = proposal.isVerdictWindowOver(now);

            // Assert: it is over.
            assertThat(over).isTrue();
        }

        // A stored proposal, created at the given time.
        private DutyActionProposal aProposalMadeAt(Instant createdAt) {
            return DutyActionProposal.builder().createdAt(createdAt).build();
        }
    }

    // A proposal whose only value is the given campaign, in a map that could itself be changed.
    private static DutyActionProposal aProposalForTheCampaign(String campaign) {
        Map<String, String> actionValues = new HashMap<>();
        actionValues.put("campaign", campaign);
        return DutyActionProposal.builder().actionValues(actionValues).build();
    }
}
