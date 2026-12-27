package com.korur.oba.apps.kaya.duty.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

// 3. Java SDK
import java.time.LocalTime;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.entity.DutySchedule;
import com.korur.oba.apps.kaya.duty.enums.DutyScheduleType;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves that the duty entities map onto the migrated PostgreSQL schema and that the database refuses a duty or a
 * schedule that breaks its rules.
 *
 * Bigger picture:
 * The round trips commit, so every read comes from the database and not from the persistence context that wrote it.
 * The refusals use plain SQL, so no application code can hide a gap in the schema.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class DutyTablesIT extends ObaIntegrationTest {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    private TransactionTemplate transaction;
    private UUID organizationId;
    private UUID agentUserId;
    private UUID personId;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        organizationId = createOrganization().getId();
        agentUserId = createUser().getId();
        personId = createUser().getId();
    }

    // A duty that is not stored yet and leaves its status to the default.
    private Duty aDuty() {
        return Duty.builder()
                .organizationId(organizationId)
                .name("Sample duty")
                .goal("Sample goal")
                .workflowName(DutyFixture.WORKFLOW_NAME)
                .maxRunsPerDay(3)
                .agentUserId(agentUserId)
                .namedUserId(personId)
                .approverUserId(personId)
                .repositoryId(DutyFixture.insertRepository(jdbcTemplate, organizationId))
                .build();
    }

    private void addSchedule(Duty duty, DutyScheduleType type, LocalTime localTime, Integer weekday,
            Integer dayOfMonth) {
        duty.getSchedules().add(DutySchedule.builder()
                .duty(duty)
                .type(type)
                .localTime(localTime)
                .weekday(weekday)
                .dayOfMonth(dayOfMonth)
                .build());
    }

    private void assertRefused(ThrowingCallable write, String constraint) {
        assertThatThrownBy(write)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    @Nested
    @DisplayName("Storing a duty with its schedules")
    class Storing {

        @Test
        @DisplayName("A duty with a schedule of each type reads back as it was stored, and is STOPPED by default")
        void dutyWithOneScheduleOfEachType_readsBackStoppedWithItsSchedules() {
            // Arrange: a duty that is due daily, on Fridays and on the last possible day of the month
            Duty duty = aDuty();
            addSchedule(duty, DutyScheduleType.DAILY, LocalTime.of(7, 30), null, null);
            addSchedule(duty, DutyScheduleType.WEEKLY, LocalTime.of(9, 0), 5, null);
            addSchedule(duty, DutyScheduleType.MONTHLY, LocalTime.of(23, 59), null, 31);

            // Act: the duty is stored with its schedules
            transaction.executeWithoutResult(status -> entityManager.persist(duty));

            // Assert: a later transaction reads the same duty and the same three schedules
            transaction.executeWithoutResult(status -> {
                Duty stored = entityManager.find(Duty.class, duty.getId());
                assertThat(stored).isNotSameAs(duty);
                assertThat(stored.getStatus()).isEqualTo(DutyStatus.STOPPED);
                assertThat(stored).usingRecursiveComparison()
                        .ignoringFields("schedules", "createdAt", "updatedAt")
                        .isEqualTo(duty);
                assertThat(stored.getSchedules())
                        .extracting(DutySchedule::getType, DutySchedule::getLocalTime, DutySchedule::getWeekday,
                                DutySchedule::getDayOfMonth)
                        .containsExactlyInAnyOrder(
                                tuple(DutyScheduleType.DAILY, LocalTime.of(7, 30), null, null),
                                tuple(DutyScheduleType.WEEKLY, LocalTime.of(9, 0), 5, null),
                                tuple(DutyScheduleType.MONTHLY, LocalTime.of(23, 59), null, 31));
            });
        }

        @Test
        @DisplayName("A duty stored without a status is STOPPED in the database too")
        void dutyInsertedWithoutStatus_isStopped() {
            // Arrange and Act: a duty is stored by SQL that names no status
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Assert: the column default made it STOPPED
            assertThat(jdbcTemplate.queryForObject("SELECT status::text FROM kaya.duties WHERE id = ?", String.class,
                    dutyId)).isEqualTo(DutyStatus.STOPPED.name());
        }

        @Test
        @DisplayName("A schedule removed from its duty is deleted, and the other schedule stays")
        void scheduleRemovedFromTheDuty_isDeleted() {
            // Arrange: a stored duty with a daily and a weekly schedule
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
            UUID dailyId = DutyFixture.insertSchedule(jdbcTemplate, dutyId, DutyScheduleType.DAILY, null, null);
            UUID weeklyId = DutyFixture.insertSchedule(jdbcTemplate, dutyId, DutyScheduleType.WEEKLY, 1, null);

            // Act: the daily schedule is taken off the duty
            transaction.executeWithoutResult(status -> {
                Duty stored = entityManager.find(Duty.class, dutyId);
                stored.getSchedules().remove(entityManager.find(DutySchedule.class, dailyId));
            });

            // Assert: only the weekly schedule is left
            assertThat(jdbcTemplate.queryForList("SELECT id FROM kaya.duty_schedules WHERE duty_id = ?", UUID.class,
                    dutyId)).containsExactly(weeklyId);
        }
    }

    @Nested
    @DisplayName("Refusing a duty or schedule that breaks a rule")
    class Refusing {

        @ParameterizedTest(name = "{0}, weekday {1}, day of month {2}")
        @CsvSource({
                "WEEKLY, , , duty_schedules_weekday_ck",
                "DAILY, 1, , duty_schedules_weekday_ck",
                "MONTHLY, , 32, duty_schedules_day_of_month_ck"})
        @DisplayName("A schedule has exactly the day its type needs, and that day exists")
        void scheduleWithADayThatDoesNotFitItsType_isRefused(DutyScheduleType type, Integer weekday,
                Integer dayOfMonth, String constraint) {
            // Arrange: a stored duty
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Act and Assert: the schedule is refused by the rule on its day
            assertRefused(() -> DutyFixture.insertSchedule(jdbcTemplate, dutyId, type, weekday, dayOfMonth),
                    constraint);
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 11})
        @DisplayName("A duty allows at least 1 and at most 10 runs a day")
        void runsPerDayOutsideOneToTen_isRefused(int maxRunsPerDay) {
            // Act and Assert: the duty is refused by the rule on its daily limit
            assertRefused(() -> DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId,
                    DutyFixture.WORKFLOW_NAME, maxRunsPerDay), "duties_max_runs_per_day_ck");
        }

        @ParameterizedTest
        @ValueSource(strings = {"folder/sample-workflow", "..", "sample..workflow"})
        @DisplayName("A workflow name is a plain name, never a path")
        void workflowNameThatIsAPath_isRefused(String workflowName) {
            // Act and Assert: the duty is refused by the rule on its workflow name
            assertRefused(() -> DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId,
                    workflowName, DutyFixture.MAX_RUNS_PER_DAY), "duties_workflow_name_ck");
        }
    }
}
