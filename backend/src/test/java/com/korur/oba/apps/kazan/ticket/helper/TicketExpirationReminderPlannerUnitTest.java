package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketExpirationPlannedReminderInternal;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Pins the reminder steps of an expiration ticket, the one step due at a moment and the steps still planned.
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

    @Nested
    @DisplayName("Planning the reminder steps still ahead and the people each has not reached")
    class Planned {

        private final User assignee = User.builder().id(UUID.randomUUID()).build();
        private final User reviewer = User.builder().id(UUID.randomUUID()).build();

        private Ticket ticket(TicketStatus status, Duration remaining) {
            return Ticket.builder()
                    .type(TicketType.EXPIRATION)
                    .status(status)
                    .expiration(expiringIn(remaining, 90))
                    .build();
        }

        private TicketExpirationReminder sent(User recipient, Instant expiresAt, int leadDays) {
            return TicketExpirationReminder.builder()
                    .recipientId(recipient.getId())
                    .expiresAt(expiresAt)
                    .leadDays(leadDays)
                    .build();
        }

        private List<Integer> leadDaysOf(List<TicketExpirationPlannedReminderInternal> planned) {
            List<Integer> leadDays = new ArrayList<>();
            for (TicketExpirationPlannedReminderInternal step : planned) {
                leadDays.add(step.leadDays());
            }
            return leadDays;
        }

        @Test
        @DisplayName("Before the first reminder every step is planned for every recipient, due the step before the expiry")
        void beforeFirstReminder_plansEveryStep() {
            // Arrange
            Ticket ticket = ticket(TicketStatus.TODO, Duration.ofDays(200));
            Instant expiresAt = ticket.getExpiration().getExpiresAt();

            // Act
            List<TicketExpirationPlannedReminderInternal> planned = planner.planned(ticket, NOW,
                    List.of(assignee, reviewer), List.of());

            // Assert
            assertThat(leadDaysOf(planned)).containsExactly(90, 30, 7, 1, 0);
            assertThat(planned.get(0).dueAt()).isEqualTo(expiresAt.minus(Duration.ofDays(90)));
            assertThat(planned.get(4).dueAt()).isEqualTo(expiresAt);
            assertThat(planned.get(0).recipients()).containsExactly(assignee, reviewer);
        }

        @Test
        @DisplayName("Once the 30-day step is due, the 90-day step the job skipped is not planned")
        void dueStep30_dropsTheSkippedFurtherStep() {
            // Arrange: 20 days ahead with a 90-day first reminder is the 30-day step
            Ticket ticket = ticket(TicketStatus.IN_PROGRESS, Duration.ofDays(20));

            // Act
            List<TicketExpirationPlannedReminderInternal> planned = planner.planned(ticket, NOW,
                    List.of(assignee), List.of());

            // Assert: the due step, its due moment already passed, stays for the next run
            assertThat(leadDaysOf(planned)).containsExactly(30, 7, 1, 0);
            assertThat(planned.get(0).dueAt()).isBefore(NOW);
        }

        @Test
        @DisplayName("A recipient added after the due step was sent is planned for that step alone")
        void newRecipientOnASentStep_isPlannedForThatStep() {
            // Arrange: the assignee got the 30-day step, the reviewer joined later
            Ticket ticket = ticket(TicketStatus.TODO, Duration.ofDays(20));
            Instant expiresAt = ticket.getExpiration().getExpiresAt();
            List<TicketExpirationReminder> sentReminders = List.of(sent(assignee, expiresAt, 30));

            // Act
            List<TicketExpirationPlannedReminderInternal> planned = planner.planned(ticket, NOW,
                    List.of(assignee, reviewer), sentReminders);

            // Assert
            assertThat(leadDaysOf(planned)).containsExactly(30, 7, 1, 0);
            assertThat(planned.get(0).recipients()).containsExactly(reviewer);
            assertThat(planned.get(1).recipients()).containsExactly(assignee, reviewer);
        }

        @Test
        @DisplayName("A step that reached every recipient is no longer planned")
        void stepSentToEveryone_isNotPlanned() {
            // Arrange
            Ticket ticket = ticket(TicketStatus.TODO, Duration.ofDays(20));
            Instant expiresAt = ticket.getExpiration().getExpiresAt();
            List<TicketExpirationReminder> sentReminders = List.of(sent(assignee, expiresAt, 30),
                    sent(reviewer, expiresAt, 30));

            // Act
            List<TicketExpirationPlannedReminderInternal> planned = planner.planned(ticket, NOW,
                    List.of(assignee, reviewer), sentReminders);

            // Assert
            assertThat(leadDaysOf(planned)).containsExactly(7, 1, 0);
        }

        @Test
        @DisplayName("A reminder about an earlier expiry does not count for the moved expiry")
        void reminderOfAnEarlierExpiry_doesNotCount() {
            // Arrange
            Ticket ticket = ticket(TicketStatus.TODO, Duration.ofDays(20));
            Instant earlierExpiry = ticket.getExpiration().getExpiresAt().minus(Duration.ofDays(10));
            List<TicketExpirationReminder> sentReminders = List.of(sent(assignee, earlierExpiry, 30));

            // Act
            List<TicketExpirationPlannedReminderInternal> planned = planner.planned(ticket, NOW,
                    List.of(assignee), sentReminders);

            // Assert
            assertThat(leadDaysOf(planned)).containsExactly(30, 7, 1, 0);
        }

        @Test
        @DisplayName("After the expiry only the expired step remains")
        void afterExpiry_plansOnlyTheExpiredStep() {
            // Arrange
            Ticket ticket = ticket(TicketStatus.TODO, Duration.ofDays(-3));

            // Act
            List<TicketExpirationPlannedReminderInternal> planned = planner.planned(ticket, NOW,
                    List.of(assignee), List.of());

            // Assert
            assertThat(leadDaysOf(planned)).containsExactly(0);
        }

        @Test
        @DisplayName("A DONE ticket has nothing planned")
        void doneTicket_plansNothing() {
            // Arrange
            Ticket ticket = ticket(TicketStatus.DONE, Duration.ofDays(20));

            // Act
            List<TicketExpirationPlannedReminderInternal> planned = planner.planned(ticket, NOW,
                    List.of(assignee), List.of());

            // Assert
            assertThat(planned).isEmpty();
        }
    }
}
