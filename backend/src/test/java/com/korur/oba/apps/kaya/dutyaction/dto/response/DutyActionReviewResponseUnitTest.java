package com.korur.oba.apps.kaya.dutyaction.dto.response;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewDutyResponse;
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewVerdictResponse;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;

/**
 * Purpose:
 * Proves that the description of a proposed action served for review holds nothing of the proposal or its verdict, and
 * that an action without a verdict says so in JSON.
 *
 * Bigger picture:
 * The web framework can print an answer to its debug log, and the texts may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@DisplayName("A proposed action as its reviewer reads it")
class DutyActionReviewResponseUnitTest {

    @Nested
    @DisplayName("Describing the answer as text")
    class ToString {

        @Test
        @DisplayName("The description names the type and holds no content of the proposal or its verdict")
        void filledAnswer_isDescribedByItsTypeOnly() {
            // Arrange: an answer whose texts, duty and verdict are filled.
            DutyActionReviewResponse proposalForReview = DutyActionReviewResponse.builder()
                    .proposalId(UUID.randomUUID())
                    .values(Map.of("campaign", "sample-campaign"))
                    .reason(DutyActionProposalFixture.REASON)
                    .expectation(DutyActionProposalFixture.EXPECTATION)
                    .duty(DutyActionReviewDutyResponse.builder().name("Sample duty").goal("Sample goal").build())
                    .verdict(DutyActionReviewVerdictResponse.builder()
                            .decision(DutyActionDecision.APPROVED)
                            .reason(DutyActionVerdictFixture.REASON)
                            .decidedAt(Instant.parse("2026-12-31T09:30:00Z"))
                            .build())
                    .build();

            // Act: the answer is described.
            String description = proposalForReview.toString();

            // Assert: only the type is named.
            assertThat(description).isEqualTo("DutyActionReviewResponse");
        }
    }

    @Nested
    @DisplayName("Writing the answer as JSON")
    class Json {

        @Test
        @DisplayName("An action without a verdict is written with a verdict of null")
        void answerWithoutVerdict_isWrittenWithNull() {
            // Arrange: an answer for an action that is not judged.
            DutyActionReviewResponse proposalForReview = DutyActionReviewResponse.builder()
                    .proposalId(UUID.randomUUID())
                    .build();

            // Act: the answer is written as JSON.
            JsonNode json = JsonMapper.builder().build().valueToTree(proposalForReview);

            // Assert: the verdict is there and is null.
            assertThat(json.has("verdict")).isTrue();
            assertThat(json.get("verdict").isNull()).isTrue();
        }
    }
}
