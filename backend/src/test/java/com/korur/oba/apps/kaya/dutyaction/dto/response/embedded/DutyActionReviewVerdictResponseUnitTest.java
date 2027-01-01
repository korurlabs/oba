package com.korur.oba.apps.kaya.dutyaction.dto.response.embedded;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;

/**
 * Purpose:
 * Proves that the description of a verdict served for review holds nothing of the verdict.
 *
 * Bigger picture:
 * The web framework can print an answer to its debug log, and the reason may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@DisplayName("A verdict as the reviewer reads it back")
class DutyActionReviewVerdictResponseUnitTest {

    @Nested
    @DisplayName("Describing the verdict as text")
    class ToString {

        @Test
        @DisplayName("The description names the type and holds no part of the verdict")
        void filledVerdict_isDescribedByItsTypeOnly() {
            // Arrange: a verdict with every field filled.
            DutyActionReviewVerdictResponse verdict = DutyActionReviewVerdictResponse.builder()
                    .decision(DutyActionDecision.APPROVED)
                    .reason(DutyActionVerdictFixture.REASON)
                    .decidedAt(Instant.parse("2026-12-31T09:30:00Z"))
                    .build();

            // Act: the verdict is described.
            String description = verdict.toString();

            // Assert: only the type is named.
            assertThat(description).isEqualTo("DutyActionReviewVerdictResponse");
        }
    }
}
