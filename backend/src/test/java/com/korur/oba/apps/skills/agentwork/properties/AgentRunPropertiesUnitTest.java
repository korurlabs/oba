package com.korur.oba.apps.skills.agentwork.properties;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;

/**
 * Purpose:
 * Proves how long a run of each kind may run before it counts as stalled, and that the server starts no duty unless an
 * environment turns the daily duty runs on.
 *
 * Bigger picture:
 * The sweep ends a run that passed its deadline, so a wrong limit would stop work that is still going on or leave a
 * stalled run open. Each daily duty run spends a session of a person, so it must be off by default.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
class AgentRunPropertiesUnitTest {

    @Nested
    @DisplayName("Finding the deadline of a run")
    class DeadlineOf {

        @ParameterizedTest(name = "{0}: {1} hours")
        @CsvSource({"PLAN, 2", "BUILD, 8", "FIX, 3", "CI_FIX, 3", "DUTY, 2"})
        @DisplayName("An environment that sets nothing gets the default deadline of each run kind")
        void nothingConfigured_givesTheDefaultOfTheKind(AgentRunKind kind, long hours) {
            // Arrange: an environment that sets no limit
            AgentRunProperties properties = new AgentRunProperties();

            // Act: the deadline of the kind is read
            Duration deadline = properties.deadlineOf(kind);

            // Assert: it is the default of that kind
            assertThat(deadline).isEqualTo(Duration.ofHours(hours));
        }

        @ParameterizedTest
        @EnumSource(AgentRunKind.class)
        @DisplayName("Every run kind has a deadline")
        void everyRunKind_hasADeadline(AgentRunKind kind) {
            // Arrange: an environment that sets no limit
            AgentRunProperties properties = new AgentRunProperties();

            // Act: the deadline of the kind is read
            Duration deadline = properties.deadlineOf(kind);

            // Assert: the run may run for some time
            assertThat(deadline).isPositive();
        }

        @ParameterizedTest(name = "{0}: {1} minutes")
        @CsvSource({"PLAN, 10", "BUILD, 20", "FIX, 30", "CI_FIX, 30", "DUTY, 40"})
        @DisplayName("A configured deadline applies to its own run kind only")
        void configuredDeadline_appliesToItsKind(AgentRunKind kind, long minutes) {
            // Arrange: an environment that sets a different limit for each deadline
            AgentRunProperties properties = new AgentRunProperties();
            properties.setPlanDeadline(Duration.ofMinutes(10));
            properties.setBuildDeadline(Duration.ofMinutes(20));
            properties.setFixDeadline(Duration.ofMinutes(30));
            properties.setDutyDeadline(Duration.ofMinutes(40));

            // Act: the deadline of the kind is read
            Duration deadline = properties.deadlineOf(kind);

            // Assert: it is the limit set for that kind
            assertThat(deadline).isEqualTo(Duration.ofMinutes(minutes));
        }
    }

    @Nested
    @DisplayName("Asking whether the server queues the daily duty runs")
    class IsDailyDutyRunsEnabled {

        @Test
        @DisplayName("An environment that sets nothing starts no duty")
        void nothingConfigured_dailyDutyRunsAreOff() {
            // Arrange: an environment that sets nothing
            AgentRunProperties properties = new AgentRunProperties();

            // Act: the switch is read
            boolean enabled = properties.isDailyDutyRunsEnabled();

            // Assert: the daily duty runs are off
            assertThat(enabled).isFalse();
        }
    }
}
