package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;

/**
 * Pins the reminder steps of an expiration ticket and the one step due at a moment.
 */
@DisplayName("Planning the reminders of an expiration ticket")
class TicketExpirationReminderPlannerUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T07:00:00Z");

    private final TicketExpirationReminderPlanner planner = new TicketExpirationReminderPlanner();

    private static TicketExpiration expiringIn(Duration remaining, int firstReminderDays) {
        return TicketExpiration.builder()
                .type(TicketExpirationType.CERTIFICATE)
                .expiresAt(NOW.plus(remaining))
                .firstReminderDays(firstReminderDays)
                .build();
    }

    @Nested
    @DisplayName("steps")
    class Steps {

        @Test
        @DisplayName("A 90-day first reminder is followed by the 30, 7, 1 and 0 day steps")
        void firstReminder90_addsEveryFixedStep() {
            // Act
            List<Integer> steps = planner.steps(expiringIn(Duration.ofDays(200), 90));

            // Assert
            assertThat(steps).containsExactly(90, 30, 7, 1, 0);
        }

        @Test
        @DisplayName("A 20-day first reminder skips the 30-day step")
        void firstReminder20_skipsThe30DayStep() {
            // Act
            List<Integer> steps = planner.steps(expiringIn(Duration.ofDays(200), 20));

            // Assert
            assertThat(steps).containsExactly(20, 7, 1, 0);
        }

        @Test
        @DisplayName("A 1-day first reminder is followed only by the expiry itself")
        void firstReminder1_addsOnlyTheExpiry() {
            // Act
            List<Integer> steps = planner.steps(expiringIn(Duration.ofDays(200), 1));

            // Assert
            assertThat(steps).containsExactly(1, 0);
        }

        @Test
        @DisplayName("A first reminder equal to a fixed step names that step once")
        void firstReminderOnAFixedStep_appearsOnce() {
            // Act
            List<Integer> steps = planner.steps(expiringIn(Duration.ofDays(200), 30));

            // Assert
            assertThat(steps).containsExactly(30, 7, 1, 0);
        }
    }

    @Nested
    @DisplayName("dueStep")
    class DueStep {

        @Test
        @DisplayName("With a 90-day first reminder, nothing is due 100 days ahead")
        void hundredDaysAhead_nothingDue() {
            // Act and Assert
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(100), 90), NOW)).isNull();
        }

        @Test
        @DisplayName("With a 90-day first reminder, the 90-day step is due from 90 to 31 days ahead")
        void ninetyAnd45DaysAhead_the90DayStepIsDue() {
            // Act and Assert
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(90), 90), NOW)).isEqualTo(90);
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(45), 90), NOW)).isEqualTo(90);
        }

        @Test
        @DisplayName("A ticket 10 days ahead is at the 30-day step and never back-fills the 90-day one")
        void tenDaysAhead_the30DayStepIsDue() {
            // Act and Assert
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(10), 90), NOW)).isEqualTo(30);
        }

        @Test
        @DisplayName("One day ahead the 1-day step is due, and after the expiry the 0-day step")
        void oneDayAheadAndAfterExpiry_closestStepsAreDue() {
            // Act and Assert
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(1), 90), NOW)).isEqualTo(1);
            assertThat(planner.dueStep(expiringIn(Duration.ofHours(-5), 90), NOW)).isEqualTo(0);
        }

        @Test
        @DisplayName("With a 20-day first reminder, 25 days ahead is too early and 15 days ahead is the 20-day step")
        void firstReminder20_neverUsesThe30DayStep() {
            // Act and Assert
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(25), 20), NOW)).isNull();
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(15), 20), NOW)).isEqualTo(20);
        }

        @Test
        @DisplayName("With a 1-day first reminder, the 1-day step and then the expiry are due")
        void firstReminder1_givesOneAndZero() {
            // Act and Assert
            assertThat(planner.dueStep(expiringIn(Duration.ofDays(2), 1), NOW)).isNull();
            assertThat(planner.dueStep(expiringIn(Duration.ofHours(12), 1), NOW)).isEqualTo(1);
            assertThat(planner.dueStep(expiringIn(Duration.ZERO, 1), NOW)).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("daysLeft")
    class DaysLeft {

        @Test
        @DisplayName("Whole days are counted and a passed expiry has none left")
        void wholeDaysCounted_neverNegative() {
            // Act and Assert
            assertThat(planner.daysLeft(expiringIn(Duration.ofDays(10).plusHours(14), 90), NOW)).isEqualTo(10L);
            assertThat(planner.daysLeft(expiringIn(Duration.ofDays(-3), 90), NOW)).isZero();
        }
    }
}
