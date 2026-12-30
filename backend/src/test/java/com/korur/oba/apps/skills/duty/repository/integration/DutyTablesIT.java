package com.korur.oba.apps.skills.duty.repository.integration;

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
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.repository.DutyRepository;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves that the duty entity maps onto the migrated PostgreSQL schema and that the database refuses a duty that
 * breaks its rules, and that a duty is found only within its own organization.
 *
 * Bigger picture:
 * The round trip commits, so the read comes from the database and not from the persistence context that wrote it.
 * The refusals use plain SQL, so no application code can hide a gap in the schema.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
class DutyTablesIT extends ObaIntegrationTest {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private DutyRepository dutyRepository;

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
        return aDutyBuilder().build();
    }

    private Duty.DutyBuilder<?, ?> aDutyBuilder() {
        return Duty.builder()
                .organizationId(organizationId)
                .name("Sample duty")
                .goal("Sample goal")
                .workflowName(DutyFixture.WORKFLOW_NAME)
                .maxRunsPerDay(3)
                .startTime(DutyFixture.START_TIME)
                .agentUserId(agentUserId)
                .namedUserId(personId)
                .approverUserId(personId)
                .repositoryId(DutyFixture.insertRepository(jdbcTemplate, organizationId));
    }

    private void assertRefused(ThrowingCallable write, String constraint) {
        assertThatThrownBy(write)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    @Nested
    @DisplayName("Storing a duty")
    class Storing {

        @Test
        @DisplayName("A duty reads back as it was stored, and is STOPPED by default")
        void dutyWithoutStatus_readsBackAsStoredAndStopped() {
            // Arrange: a duty that leaves its status to the default
            Duty duty = aDuty();

            // Act: the duty is stored
            transaction.executeWithoutResult(status -> entityManager.persist(duty));

            // Assert: a later transaction reads the same duty
            transaction.executeWithoutResult(status -> {
                Duty stored = entityManager.find(Duty.class, duty.getId());
                assertThat(stored).isNotSameAs(duty);
                assertThat(stored.getStatus()).isEqualTo(DutyStatus.STOPPED);
                assertThat(stored).usingRecursiveComparison()
                        .ignoringFields("createdAt", "updatedAt")
                        .isEqualTo(duty);
            });
        }

        @Test
        @DisplayName("A duty stored without a status is STOPPED in the database too")
        void dutyInsertedWithoutStatus_isStopped() {
            // Arrange and Act: a duty is stored by SQL that names no status
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Assert: the column default made it STOPPED
            assertThat(jdbcTemplate.queryForObject("SELECT status::text FROM skills.duties WHERE id = ?", String.class,
                    dutyId)).isEqualTo(DutyStatus.STOPPED.name());
        }

        @Test
        @DisplayName("A duty stored without a ticket start limit may start no ticket")
        void dutyInsertedWithoutTicketStartLimit_hasLimitZero() {
            // Arrange and Act: a duty is stored by SQL that names no ticket start limit
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Assert: the column default made the limit 0
            assertThat(jdbcTemplate.queryForObject("SELECT max_ticket_starts_per_week FROM skills.duties WHERE id = ?",
                    Integer.class, dutyId)).isZero();
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 20})
        @DisplayName("A duty allows 0 and 20 ticket starts a week")
        void ticketStartsPerWeekAtABound_isStored(int maxTicketStartsPerWeek) {
            // Arrange: a stored duty
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Act: its ticket start limit is set
            DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, maxTicketStartsPerWeek);

            // Assert: the column and the entity both hold that limit
            assertThat(jdbcTemplate.queryForObject("SELECT max_ticket_starts_per_week FROM skills.duties WHERE id = ?",
                    Integer.class, dutyId)).isEqualTo(maxTicketStartsPerWeek);
            transaction.executeWithoutResult(status -> assertThat(
                    entityManager.find(Duty.class, dutyId).getMaxTicketStartsPerWeek())
                    .isEqualTo(maxTicketStartsPerWeek));
        }

        @Test
        @DisplayName("A start time is stored as the time of day it is, without a zone conversion")
        void startTime_readsBackAndIsStoredUnchanged() {
            // Arrange: a duty that is due at a given time
            Duty duty = aDuty();

            // Act: the duty is stored
            transaction.executeWithoutResult(status -> entityManager.persist(duty));

            // Assert: the entity and the column both hold that time
            transaction.executeWithoutResult(status -> assertThat(
                    entityManager.find(Duty.class, duty.getId()).getStartTime()).isEqualTo(DutyFixture.START_TIME));
            assertThat(jdbcTemplate.queryForObject("SELECT start_time::text FROM skills.duties WHERE id = ?",
                    String.class, duty.getId())).isEqualTo("06:30:00");
        }

        @Test
        @DisplayName("A new duty has version 0")
        void newDuty_hasVersionZero() {
            // Arrange: a duty that is not stored yet
            Duty duty = aDuty();

            // Act: the duty is stored
            transaction.executeWithoutResult(status -> entityManager.persist(duty));

            // Assert: the stored version is 0
            assertThat(jdbcTemplate.queryForObject("SELECT version FROM skills.duties WHERE id = ?", Long.class,
                    duty.getId())).isZero();
        }

        @Test
        @DisplayName("Changing a duty raises its version by one")
        void changedField_raisesTheVersionByOne() {
            // Arrange: a stored duty
            Duty duty = aDuty();
            transaction.executeWithoutResult(status -> entityManager.persist(duty));

            // Act: its name is changed
            transaction.executeWithoutResult(
                    status -> entityManager.find(Duty.class, duty.getId()).setName("Changed duty"));

            // Assert: the stored version went from 0 to 1
            assertThat(jdbcTemplate.queryForObject("SELECT version FROM skills.duties WHERE id = ?", Long.class,
                    duty.getId())).isEqualTo(1L);
        }

        @Test
        @DisplayName("A new duty has no settled day, and storing it through the entity writes none")
        void newDutyWithASettledDay_storesNoDay() {
            // Arrange: a duty that is not stored yet but already holds a day
            Duty duty = aDutyBuilder().lastRunDay(LocalDate.of(2027, 1, 15)).build();

            // Act: the duty is stored
            transaction.executeWithoutResult(status -> entityManager.persist(duty));

            // Assert: the column is empty
            assertThat(jdbcTemplate.queryForObject("SELECT last_run_day FROM skills.duties WHERE id = ?",
                    LocalDate.class, duty.getId())).isNull();
        }

        @Test
        @DisplayName("Changing a duty through the entity leaves its settled day as it is")
        void changedDutyWithAnOlderCopy_keepsTheSettledDay() {
            // Arrange: a stored duty without a settled day
            Duty duty = aDuty();
            transaction.executeWithoutResult(status -> entityManager.persist(duty));
            LocalDate settledDay = LocalDate.of(2027, 1, 15);

            // Act: the day is settled after the duty was read, and then the older copy is changed
            transaction.executeWithoutResult(status -> {
                Duty olderCopy = entityManager.find(Duty.class, duty.getId());
                DutyFixture.updateLastRunDay(jdbcTemplate, duty.getId(), settledDay);
                olderCopy.setName("Changed duty");
            });

            // Assert: the change is stored, and the entity reads the settled day
            transaction.executeWithoutResult(status -> {
                Duty stored = entityManager.find(Duty.class, duty.getId());
                assertThat(stored.getName()).isEqualTo("Changed duty");
                assertThat(stored.getLastRunDay()).isEqualTo(settledDay);
            });
        }

        @Test
        @DisplayName("A new duty has no checked day, and storing it through the entity writes none")
        void newDutyWithACheckedDay_storesNoDay() {
            // Arrange: a duty that is not stored yet but already holds a checked day
            Duty duty = aDutyBuilder().lastCheckedDay(LocalDate.of(2027, 1, 15)).build();

            // Act: the duty is stored
            transaction.executeWithoutResult(status -> entityManager.persist(duty));

            // Assert: the column is empty
            assertThat(jdbcTemplate.queryForObject("SELECT last_checked_day FROM skills.duties WHERE id = ?",
                    LocalDate.class, duty.getId())).isNull();
        }

        @Test
        @DisplayName("Changing a duty through the entity leaves its checked day as it is")
        void changedDutyWithAnOlderCopy_keepsTheCheckedDay() {
            // Arrange: a stored duty without a checked day
            Duty duty = aDuty();
            transaction.executeWithoutResult(status -> entityManager.persist(duty));
            LocalDate checkedDay = LocalDate.of(2027, 1, 15);

            // Act: the checked day is stored after the duty was read, and then the older copy is changed
            transaction.executeWithoutResult(status -> {
                Duty olderCopy = entityManager.find(Duty.class, duty.getId());
                DutyFixture.updateLastCheckedDay(jdbcTemplate, duty.getId(), checkedDay);
                olderCopy.setName("Changed duty");
            });

            // Assert: the change is stored, and the entity reads the checked day
            transaction.executeWithoutResult(status -> {
                Duty stored = entityManager.find(Duty.class, duty.getId());
                assertThat(stored.getName()).isEqualTo("Changed duty");
                assertThat(stored.getLastCheckedDay()).isEqualTo(checkedDay);
            });
        }
    }

    @Nested
    @DisplayName("Refusing a duty that breaks a rule")
    class Refusing {

        @ParameterizedTest
        @ValueSource(ints = {0, 11})
        @DisplayName("A duty allows at least 1 and at most 10 runs a day")
        void runsPerDayOutsideOneToTen_isRefused(int maxRunsPerDay) {
            // Act and Assert: the duty is refused by the rule on its daily limit
            assertRefused(() -> DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId,
                    DutyFixture.WORKFLOW_NAME, maxRunsPerDay), "duties_max_runs_per_day_ck");
        }

        @ParameterizedTest
        @ValueSource(ints = {-1, 21})
        @DisplayName("A duty allows at least 0 and at most 20 ticket starts a week")
        void ticketStartsPerWeekOutsideZeroToTwenty_isRefused(int maxTicketStartsPerWeek) {
            // Arrange: a stored duty
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Act and Assert: the limit is refused by the rule on the ticket starts
            assertRefused(() -> DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId,
                    maxTicketStartsPerWeek), "duties_max_ticket_starts_per_week_ck");
        }

        @ParameterizedTest
        @ValueSource(strings = {"folder/sample-workflow", "..", "sample..workflow"})
        @DisplayName("A workflow name is a plain name, never a path")
        void workflowNameThatIsAPath_isRefused(String workflowName) {
            // Act and Assert: the duty is refused by the rule on its workflow name
            assertRefused(() -> DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId,
                    workflowName, DutyFixture.MAX_RUNS_PER_DAY), "duties_workflow_name_ck");
        }

        @Test
        @DisplayName("A duty cannot be stored without a start time")
        void missingStartTime_isRefused() {
            // Arrange: a repository for the duty
            UUID repositoryId = DutyFixture.insertRepository(jdbcTemplate, organizationId);

            // Act and Assert: an insert that names no start time is refused, so the column has no default either
            assertRefused(() -> jdbcTemplate.update("""
                    INSERT INTO skills.duties (organization_id, name, goal, workflow_name, max_runs_per_day,
                                             agent_user_id, named_user_id, approver_user_id, repository_id)
                    VALUES (?, 'Sample duty', 'Sample goal', 'sample-workflow', 1, ?, ?, ?, ?)
                    """, organizationId, agentUserId, personId, personId, repositoryId), "start_time");
        }
    }

    @Nested
    @DisplayName("Finding a duty of the organization")
    class FindByIdAndOrganizationId {

        @Test
        @DisplayName("A duty is found within its own organization")
        void dutyOfTheOrganization_isFound() {
            // Arrange: the organization has two duties
            UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
            DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Act: the organization looks one of them up
            Optional<Duty> foundDuty = dutyRepository.findByIdAndOrganizationId(dutyId, organizationId);

            // Assert: that duty is found
            assertThat(foundDuty).isPresent();
            assertThat(foundDuty.get().getId()).isEqualTo(dutyId);
            assertThat(foundDuty.get().getOrganizationId()).isEqualTo(organizationId);
        }

        @Test
        @DisplayName("Another organization's duty is not found")
        void otherOrganizationsDuty_isNotFound() {
            // Arrange: another organization has a duty
            UUID otherOrganizationId = createOrganization().getId();
            UUID otherDutyId = DutyFixture.insertDuty(jdbcTemplate, otherOrganizationId, agentUserId, personId);

            // Act: the organization looks that duty up by its id
            Optional<Duty> foundDuty = dutyRepository.findByIdAndOrganizationId(otherDutyId, organizationId);

            // Assert: nothing is found
            assertThat(foundDuty).isEmpty();
        }
    }
}
