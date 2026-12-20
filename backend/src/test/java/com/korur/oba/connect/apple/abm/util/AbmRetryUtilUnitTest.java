package com.korur.oba.connect.apple.abm.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;

/**
 * Pins how long the ABM client waits before retrying a throttled call, and when it gives up instead.
 */
@DisplayName("Deciding the wait before an ABM retry")
class AbmRetryUtilUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    @Nested
    @DisplayName("Finding the wait")
    class FindWait {

        @Test
        @DisplayName("A Retry-After in seconds within the bound is honoured")
        void secondsWithinBound_areHonoured() {
            // Act
            Duration wait = AbmRetryUtil.findWait("4", 1, NOW);

            // Assert
            assertThat(wait).isEqualTo(Duration.ofSeconds(4));
        }

        @Test
        @DisplayName("A Retry-After date is honoured as the time left until it")
        void date_isHonouredAsTimeLeft() {
            // Act
            Duration wait = AbmRetryUtil.findWait("Sun, 20 Dec 2026 12:00:07 GMT", 1, NOW);

            // Assert
            assertThat(wait).isEqualTo(Duration.ofSeconds(7));
        }

        @Test
        @DisplayName("A Retry-After date in the past means retry at once")
        void pastDate_meansNoWait() {
            // Act
            Duration wait = AbmRetryUtil.findWait("Sun, 20 Dec 2026 11:59:00 GMT", 1, NOW);

            // Assert
            assertThat(wait).isEqualTo(Duration.ZERO);
        }

        @Test
        @DisplayName("A wait beyond the bound is not taken, so the call fails instead")
        void waitBeyondBound_isNotTaken() {
            // Act
            Duration wait = AbmRetryUtil.findWait("120", 1, NOW);

            // Assert
            assertThat(wait).isNull();
        }

        @Test
        @DisplayName("Without a usable Retry-After the wait doubles per attempt")
        void withoutRetryAfter_backoffDoubles() {
            // Act
            Duration first = AbmRetryUtil.findWait(null, 1, NOW);
            Duration second = AbmRetryUtil.findWait("soon", 2, NOW);

            // Assert
            assertThat(first).isEqualTo(Duration.ofSeconds(1));
            assertThat(second).isEqualTo(Duration.ofSeconds(2));
        }
    }
}
