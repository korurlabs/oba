package com.korur.oba.apps.kaya.dutyaction.dto.response;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewDutyResponse;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;

/**
 * Purpose:
 * Proves that the description of a proposed action served for review holds nothing of the proposal.
 *
 * Bigger picture:
 * The web framework can print an answer to its debug log, and the texts may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@DisplayName("A proposed action as its reviewer reads it")
class DutyActionReviewResponseUnitTest {

    @Nested
    @DisplayName("Describing the answer as text")
    class ToString {

        @Test
        @DisplayName("The description names the type and holds no content of the proposal")
        void filledAnswer_isDescribedByItsTypeOnly() {
            // Arrange: an answer whose texts and duty are filled.
            DutyActionReviewResponse proposalForReview = DutyActionReviewResponse.builder()
                    .proposalId(UUID.randomUUID())
                    .values(Map.of("campaign", "sample-campaign"))
                    .reason(DutyActionProposalFixture.REASON)
                    .expectation(DutyActionProposalFixture.EXPECTATION)
                    .duty(DutyActionReviewDutyResponse.builder().name("Sample duty").goal("Sample goal").build())
                    .build();

            // Act: the answer is described.
            String description = proposalForReview.toString();

            // Assert: only the type is named.
            assertThat(description).isEqualTo("DutyActionReviewResponse");
        }
    }
}
