package com.korur.oba.apps.kaya.dutyaction.entity;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * Purpose:
 * Pins when a refused action may be proposed again.
 *
 * Bigger picture:
 * A later run is let through from this moment, and the refusal tells the agent 7 days in words, so
 * the wait must be exact.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@DisplayName("A verdict on a proposed duty action")
class DutyActionVerdictUnitTest {

    @Nested
    @DisplayName("Telling when a refused action may be proposed again")
    class GetProposableAgainFrom {

        @Test
        @DisplayName("A refused action may be proposed again exactly 7 days after the verdict")
        void refusal_isFreeAgainSevenDaysAfterTheVerdict() {
            // Arrange: a verdict given at a known moment.
            DutyActionVerdict refusal = DutyActionVerdict.builder()
                    .createdAt(Instant.parse("2026-12-01T08:15:30.123456Z"))
                    .build();

            // Act: the end of the wait is asked for.
            Instant waitEnd = refusal.getProposableAgainFrom();

            // Assert: it is the same time of day, 7 days later.
            assertThat(waitEnd).isEqualTo(Instant.parse("2026-12-08T08:15:30.123456Z"));
        }
    }
}
