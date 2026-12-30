package com.korur.oba.apps.skills.duty.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

// 4. Internal
import com.korur.oba.apps.skills.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyStartRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.skills.duty.dto.response.embedded.DutyReferenceResponse;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.repository.DutyRepository;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves creating, changing, starting and stopping a duty against the real schema: what is stored and answered, that an
 * agent does none of it, that no change is overwritten and in which order simultaneous writes take effect. Proves also
 * which duties of all organizations are due by a day, that a day is settled once without disturbing a change, and that
 * the clear of the checked days changes nothing else.
 *
 * Bigger picture:
 * The id, the times and the version of a duty come from the real write, so no mock can show them. The duties that exist
 * before a test acts are stored with plain SQL, which skips the checks of the create. The list of due duties also holds
 * those other tests left behind, so its tests check only their own duties. The clear of checked days changes the duties
 * of every organization, so its test runs it in a transaction that is rolled back. Every other test reads only the rows
 * of the organizations it made.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-30
 */
@DisplayName("Creating, changing, starting, stopping, listing and settling duties, against the database")
class DutyServiceIT extends AbstractAgentIT {

    @Autowired
    private DutyService dutyService;

    @Autowired
    private DutyQueryService dutyQueryService;

    @Autowired
    private DutyRepository dutyRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Clock clock;

    private Tenant tenant;
    private UUID organizationId;
    private User admin;
    private User person;
    private UUID agentUserId;
    private UUID dutyId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        admin = tenant.admin().getUser();
        // The fixture makes this person the named person and the approver.
        person = tenant.member().getUser();
        agentUserId = anAgentWithSkills(tenant, uniqueAgentName());
        dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, person.getId());
    }

    private UUID anAgentWithSkills(Tenant organization, String name) {
        return UUID.fromString(createAgent(organization, name, AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "SKILLS"));
    }

    // A change of only the name, based on the version the duty is stored with first.
    private DutyUpdateRequest aChangeOfTheNameTo(String name) {
        UUID repositoryId = jdbcTemplate.queryForObject("SELECT repository_id FROM skills.duties WHERE id = ?",
                UUID.class, dutyId);
        return new DutyUpdateRequest(name, "Sample goal", DutyFixture.WORKFLOW_NAME, DutyFixture.MAX_RUNS_PER_DAY,
                0, agentUserId, person.getId(), repositoryId, "06:30", 0);
    }

    // What another person's save leaves behind: a new name and the next version.
    private void saveAnotherChange() {
        jdbcTemplate.update("UPDATE skills.duties SET name = 'First change', version = version + 1 WHERE id = ?", dutyId);
    }

    // Every column of the stored duty as one text, so any changed value shows.
    private String storedRowOf(UUID id) {
        return jdbcTemplate.queryForObject("SELECT d::text FROM skills.duties d WHERE d.id = ?", String.class, id);
    }

    private void storeStatus(String status) {
        jdbcTemplate.update("UPDATE skills.duties SET status = ?::skills_duty_status_enum WHERE id = ?", status, dutyId);
    }

    // The name, status, version and approver of the duty as they are stored.
    private void assertStoredDuty(String name, String status, long version, User approver) {
        assertThat(jdbcTemplate.queryForMap("SELECT name, status::text AS status, version, approver_user_id "
                + "FROM skills.duties WHERE id = ?", dutyId).values())
                .containsExactly(name, status, version, approver.getId());
    }

    // The agent of the duty, its membership raised to admin, so only its being an agent speaks against it.
    private User agentHoldingAdmin() {
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = "
                + "'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);
        return userRepository.findById(agentUserId).orElseThrow();
    }

    private void assertRefusedAsAgent(ThrowingCallable call) {
        String storedRow = storedRowOf(dutyId);
        assertThatThrownBy(call).isInstanceOf(ForbiddenException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AGT_SEC_002")
                .hasFieldOrPropertyWithValue("errorValues",
                        Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_SKILLS_DUTY_MANAGE));
        assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
    }

    // Runs the first work in a transaction of its own and keeps it open until the second call, on another thread,
    // waits for it; then commits. Answers the second call once it has ended.
    private Future<DutyDetailResponse> callWhileUncommitted(Runnable firstWork,
            Callable<DutyDetailResponse> secondCall) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch worked = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        AtomicInteger holderPid = new AtomicInteger();
        try {
            Future<?> holder = pool.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult((TransactionStatus transaction) -> {
                        try {
                            firstWork.run();
                            // Stays zero when the work fails.
                            holderPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
                        } finally {
                            worked.countDown();
                        }
                        awaitOrFail(commit);
                    }));
            assertThat(worked.await(30, TimeUnit.SECONDS)).as("the first transaction did its work").isTrue();
            if (holderPid.get() == 0) {
                // Fails the test with the cause of the failed work.
                holder.get(30, TimeUnit.SECONDS);
            }
            Future<DutyDetailResponse> waiter = pool.submit(secondCall);
            awaitBlockedBy(holderPid.get(), waiter);
            commit.countDown();
            holder.get(60, TimeUnit.SECONDS);
            pool.shutdown();
            assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).as("the second call ended").isTrue();
            return waiter;
        } finally {
            pool.shutdownNow();
        }
    }

    // Only PostgreSQL can tell that the second call reached the lock the first transaction holds.
    private void awaitBlockedBy(int holderPid, Future<?> waiter) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (count("SELECT count(*) FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid))", holderPid) == 0) {
            assertThat(waiter.isDone()).as("the second call ended without waiting for the first one").isFalse();
            assertThat(System.nanoTime()).as("waiting for the second call to be blocked").isLessThan(deadline);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    // A test that fails before the release must not leave a transaction holding the duty.
    private static void awaitOrFail(CountDownLatch latch) {
        try {
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the test never released its transaction");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Nested
    @DisplayName("Creating a duty of the organization")
    class CreateDuty {

        // A valid new duty of the given agent, naming the member, in the given repository.
        private DutyCreateRequest aNewDutyFor(UUID dutyAgentUserId, UUID repositoryId) {
            return new DutyCreateRequest("New duty", "New goal", "new-workflow", 3, 4, dutyAgentUserId,
                    person.getId(), repositoryId, "23:45");
        }

        @Test
        @DisplayName("A new duty is stored stopped at version 0, approved by its creator, and answered as stored")
        void validRequest_isStoredStoppedAndAnsweredAsStored() {
            // Arrange: the organization has an agent with a known name and a repository for the new duty.
            String dutyAgentName = uniqueAgentName();
            UUID dutyAgentUserId = anAgentWithSkills(tenant, dutyAgentName);
            UUID repositoryId = DutyFixture.insertRepository(jdbcTemplate, organizationId);
            DutyCreateRequest request = aNewDutyFor(dutyAgentUserId, repositoryId);

            // Act: the admin creates the duty.
            DutyDetailResponse dutyDetail = dutyService.createDuty(admin, organizationId, request);

            // Assert
            // The answer holds the chosen values, version 0, the status STOPPED and the admin as approver.
            assertThat(dutyDetail).usingRecursiveComparison().ignoringFields("id", "createdAt", "updatedAt")
                    .isEqualTo(DutyDetailResponse.builder().name("New duty").goal("New goal")
                            .workflowName("new-workflow").maxRunsPerDay(3).maxTicketStartsPerWeek(4).version(0)
                            .status(DutyStatus.STOPPED)
                            .agent(new DutyReferenceResponse(dutyAgentUserId, dutyAgentName))
                            .namedUser(new DutyReferenceResponse(person.getId(), person.getEmail()))
                            .approver(new DutyReferenceResponse(admin.getId(), admin.getEmail()))
                            .repository(new DutyReferenceResponse(repositoryId, "repository"))
                            .startTime(LocalTime.of(23, 45)).build());
            // The row of the answered id belongs to the organization of the request and holds the same values.
            Map<String, Object> storedDuty = jdbcTemplate.queryForMap("""
                    SELECT name, goal, workflow_name, max_runs_per_day, max_ticket_starts_per_week, version,
                           status::text AS status, agent_user_id, named_user_id, approver_user_id,
                           repository_id, start_time::text AS start_time
                    FROM skills.duties WHERE id = ? AND organization_id = ?
                    """, dutyDetail.id(), organizationId);
            assertThat(storedDuty.values()).containsExactly("New duty", "New goal", "new-workflow", 3, 4, 0L,
                    "STOPPED", dutyAgentUserId, person.getId(), admin.getId(), repositoryId, "23:45:00");
            // The answered times are the stored ones; the database keeps moments to the microsecond.
            assertThat(dutyDetail.createdAt()).isCloseTo(jdbcTemplate.queryForObject(
                    "SELECT created_at FROM skills.duties WHERE id = ?", Timestamp.class, dutyDetail.id()).toInstant(),
                    within(1, ChronoUnit.MICROS));
            assertThat(dutyDetail.updatedAt()).isCloseTo(jdbcTemplate.queryForObject(
                    "SELECT updated_at FROM skills.duties WHERE id = ?", Timestamp.class, dutyDetail.id()).toInstant(),
                    within(1, ChronoUnit.MICROS));
        }

        @Test
        @DisplayName("An agent creates no duty, even with an admin membership")
        void agentHoldingAdmin_isRefusedAndAddsNoRow() {
            // Arrange
            // The agent's membership is raised to admin, so only its being an agent speaks against it.
            jdbcTemplate.update("UPDATE shrine.organization_members SET role = "
                    + "'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);
            User agent = userRepository.findById(agentUserId).orElseThrow();
            // The request itself is valid.
            DutyCreateRequest request = aNewDutyFor(agentUserId,
                    DutyFixture.insertRepository(jdbcTemplate, organizationId));
            long dutiesBefore = count("SELECT count(*) FROM skills.duties WHERE organization_id = ?", organizationId);

            // Act and Assert: the agent is refused the action of managing duties.
            assertThatThrownBy(() -> dutyService.createDuty(agent, organizationId, request))
                    .isInstanceOf(ForbiddenException.class).hasFieldOrPropertyWithValue("errorCode", "AGT_SEC_002")
                    .hasFieldOrPropertyWithValue("errorValues",
                            Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_SKILLS_DUTY_MANAGE));
            // The organization has the duties it had before.
            assertThat(count("SELECT count(*) FROM skills.duties WHERE organization_id = ?", organizationId))
                    .isEqualTo(dutiesBefore);
        }
    }

    @Nested
    @DisplayName("Changing one duty of the organization")
    class UpdateDuty {

        @Test
        @DisplayName("An admin changes every field; the answer has the next version and agrees with the stored row")
        void changeOfEveryField_isStoredAndAnsweredWithTheNextVersion() {
            // Arrange
            // The duty is active, which the change must keep.
            jdbcTemplate.update("UPDATE skills.duties SET status = 'ACTIVE'::skills_duty_status_enum WHERE id = ?", dutyId);
            // The organization has another agent, person and repository to change to.
            String newAgentName = uniqueAgentName();
            UUID newAgentUserId = anAgentWithSkills(tenant, newAgentName);
            User newPerson = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.MEMBER)
                    .getUser();
            UUID newRepositoryId = DutyFixture.insertRepository(jdbcTemplate, organizationId);
            DutyUpdateRequest change = new DutyUpdateRequest(" Changed duty ", "Changed\ngoal", "changed-workflow", 7,
                    5, newAgentUserId, newPerson.getId(), newRepositoryId, "23:45", 0);

            // Act: the admin changes the duty.
            DutyDetailResponse dutyDetail = dutyService.updateDuty(admin, organizationId, dutyId, change);

            // Assert
            // The answer holds the new values, the next version, the admin as approver and the old status.
            assertThat(dutyDetail).usingRecursiveComparison().ignoringFields("createdAt", "updatedAt")
                    .isEqualTo(DutyDetailResponse.builder().id(dutyId).name("Changed duty").goal("Changed\ngoal")
                            .workflowName("changed-workflow").maxRunsPerDay(7).maxTicketStartsPerWeek(5).version(1)
                            .status(DutyStatus.ACTIVE)
                            .agent(new DutyReferenceResponse(newAgentUserId, newAgentName))
                            .namedUser(new DutyReferenceResponse(newPerson.getId(), newPerson.getEmail()))
                            .approver(new DutyReferenceResponse(admin.getId(), admin.getEmail()))
                            .repository(new DutyReferenceResponse(newRepositoryId, "repository"))
                            .startTime(LocalTime.of(23, 45)).build());
            // The stored row holds the same values.
            Map<String, Object> storedDuty = jdbcTemplate.queryForMap("""
                    SELECT name, goal, workflow_name, max_runs_per_day, max_ticket_starts_per_week, version,
                           status::text AS status, agent_user_id, named_user_id, approver_user_id,
                           repository_id, start_time::text AS start_time
                    FROM skills.duties WHERE id = ? AND organization_id = ?
                    """, dutyId, organizationId);
            assertThat(storedDuty.values()).containsExactly("Changed duty", "Changed\ngoal", "changed-workflow", 7, 5,
                    1L, "ACTIVE", newAgentUserId, newPerson.getId(), admin.getId(), newRepositoryId, "23:45:00");
            // The answered time of the change is the stored one; the database keeps moments to the microsecond.
            assertThat(dutyDetail.updatedAt()).isCloseTo(jdbcTemplate.queryForObject(
                    "SELECT updated_at FROM skills.duties WHERE id = ?", Timestamp.class, dutyId).toInstant(),
                    within(1, ChronoUnit.MICROS));
        }

        @Test
        @DisplayName("A change based on an older version is refused and leaves the duty as it was")
        void olderVersion_isRefusedAndLeavesTheRow() {
            // Arrange: someone saved the duty after this admin read it.
            DutyUpdateRequest change = aChangeOfTheNameTo("Second change");
            saveAnotherChange();
            String storedRow = storedRowOf(dutyId);

            // Act and Assert: the change is refused, and no column of the duty changed.
            assertThatThrownBy(() -> dutyService.updateDuty(admin, organizationId, dutyId, change))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "SKL_DTY_002");
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }

        @Test
        @DisplayName("A duty of another organization is not found and stays as it was")
        void dutyOfAnotherOrganization_isNotFoundAndLeavesTheRow() {
            // Arrange: another organization has a duty.
            Tenant other = newTenant();
            UUID foreignDutyId = DutyFixture.insertDuty(jdbcTemplate, other.organization().getId(),
                    anAgentWithSkills(other, uniqueAgentName()), other.member().getUser().getId());
            String storedRow = storedRowOf(foreignDutyId);
            DutyUpdateRequest change = aChangeOfTheNameTo("Changed duty");

            // Act and Assert: an admin of this organization is refused, and no column of that duty changed.
            assertThatThrownBy(() -> dutyService.updateDuty(admin, organizationId, foreignDutyId, change))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode", "SKL_DTY_001");
            assertThat(storedRowOf(foreignDutyId)).isEqualTo(storedRow);
        }

        @Test
        @DisplayName("Of two simultaneous changes the second one saved fails, and the first one stays")
        void changeSavedBetweenReadAndWrite_failsAndKeepsTheFirstChange() {
            // Arrange: a transaction for this change, and an independent one for the change that is saved first.
            DutyUpdateRequest change = aChangeOfTheNameTo("Second change");
            TransactionTemplate ownTransaction = new TransactionTemplate(transactionManager);
            TransactionTemplate otherTransaction = new TransactionTemplate(transactionManager);
            otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            // Act and Assert: the duty read first is still held at version 0 when the service runs, so its version
            // check passes and only the write finds the row changed.
            assertThatThrownBy(() -> ownTransaction.executeWithoutResult((TransactionStatus own) -> {
                assertThat(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).isPresent();
                otherTransaction.executeWithoutResult((TransactionStatus other) -> saveAnotherChange());
                dutyService.updateDuty(admin, organizationId, dutyId, change);
            })).isInstanceOf(OptimisticLockingFailureException.class);
            // The first change is stored, with the approver it had.
            assertThat(jdbcTemplate.queryForMap("SELECT name, version, approver_user_id FROM skills.duties WHERE id = ?",
                    dutyId).values()).containsExactly("First change", 1L, person.getId());
        }

        @Test
        @DisplayName("A change that read the active duty before it was stopped fails, and the duty stays stopped")
        void stopCommittedBetweenReadAndWrite_failsAndKeepsTheDutyStopped() {
            // Arrange: an active duty, and an independent transaction for the stop.
            storeStatus("ACTIVE");
            DutyUpdateRequest change = aChangeOfTheNameTo("Changed duty");
            TransactionTemplate ownTransaction = new TransactionTemplate(transactionManager);
            TransactionTemplate otherTransaction = new TransactionTemplate(transactionManager);
            otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            // Act and Assert: the duty read first is still held as active at version 0 when the change is written.
            assertThatThrownBy(() -> ownTransaction.executeWithoutResult((TransactionStatus own) -> {
                assertThat(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).isPresent();
                otherTransaction.executeWithoutResult(
                        (TransactionStatus other) -> dutyService.stopDuty(admin, organizationId, dutyId));
                dutyService.updateDuty(admin, organizationId, dutyId, change);
            })).isInstanceOf(OptimisticLockingFailureException.class);
            assertStoredDuty("Sample duty", "STOPPED", 1L, person);
        }

        @Test
        @DisplayName("A save that changes nothing by the person who is already the approver keeps the version")
        void unchangedSaveByTheApprover_keepsTheRow() {
            // Arrange: the change repeats what is stored.
            DutyUpdateRequest change = aChangeOfTheNameTo("Sample duty");
            String storedRow = storedRowOf(dutyId);

            // Act: the approver saves it.
            DutyDetailResponse dutyDetail = dutyService.updateDuty(person, organizationId, dutyId, change);

            // Assert: the version is the old one, and no column changed, the time of the last change included.
            assertThat(dutyDetail.version()).isZero();
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }
    }

    @Nested
    @DisplayName("Starting one duty of the organization")
    class StartDuty {

        private Callable<DutyDetailResponse> aStartOfVersionZero() {
            return () -> dutyService.startDuty(admin, organizationId, dutyId, new DutyStartRequest(0));
        }

        private void assertRefusedAsOutdated(Future<DutyDetailResponse> start) {
            assertThatThrownBy(() -> start.get(60, TimeUnit.SECONDS)).cause()
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "SKL_DTY_002");
        }

        // The day a duty with the fixture's start time is first due when it starts now, in UTC.
        private LocalDate firstDueDayNow() {
            OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);
            if (now.toLocalTime().isAfter(DutyFixture.START_TIME)) {
                return now.toLocalDate().plusDays(1);
            }
            return now.toLocalDate();
        }

        private LocalDate storedDueDay() {
            return jdbcTemplate.queryForObject("SELECT due_from FROM skills.duties WHERE id = ?", LocalDate.class,
                    dutyId);
        }

        // What a start a week ago left behind on the duty.
        private void storeDueDayOfAWeekAgo() {
            jdbcTemplate.update("UPDATE skills.duties SET due_from = ? WHERE id = ?",
                    clock.instant().atOffset(ZoneOffset.UTC).toLocalDate().minusWeeks(1), dutyId);
        }

        @Test
        @DisplayName("A start of a duty that was stopped for a week stores a new first due day, not the old one")
        void dutyStoppedForAWeek_isDueFromTheStart() {
            // Arrange: the stopped duty still holds the day of its start a week ago.
            storeDueDayOfAWeekAgo();
            // The day is worked out before and after the call, because the start may cross the start time.
            LocalDate dayBeforeTheCall = firstDueDayNow();

            // Act: the admin starts the duty.
            dutyService.startDuty(admin, organizationId, dutyId, new DutyStartRequest(0));

            // Assert: the stored day is that of this start.
            LocalDate dayAfterTheCall = firstDueDayNow();
            assertThat(storedDueDay()).isIn(dayBeforeTheCall, dayAfterTheCall);
        }

        @Test
        @DisplayName("A repeated start of an active duty changes no column, its first due day included")
        void activeDuty_keepsItsRow() {
            // Arrange: the duty was started, and its first due day now lies a week back.
            DutyDetailResponse started = dutyService.startDuty(admin, organizationId, dutyId, new DutyStartRequest(0));
            storeDueDayOfAWeekAgo();
            String storedRow = storedRowOf(dutyId);

            // Act: the duty is started again.
            dutyService.startDuty(admin, organizationId, dutyId, new DutyStartRequest(started.version()));

            // Assert: the whole row is as it was.
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }

        @Test
        @DisplayName("An agent starts no duty, even with an admin membership")
        void agentHoldingAdmin_isRefused() {
            // Arrange: an agent whose membership is raised to admin.
            User agent = agentHoldingAdmin();

            // Act and Assert: the agent is refused the action of managing duties, and no column changed.
            assertRefusedAsAgent(() -> dutyService.startDuty(agent, organizationId, dutyId, new DutyStartRequest(0)));
        }

        @Test
        @DisplayName("A start waits for an uncommitted change and is then refused as outdated")
        void uncommittedChange_isWaitedForAndRefusesTheStart() throws Exception {
            // Arrange: an admin has a change of the duty's name ready.
            DutyUpdateRequest change = aChangeOfTheNameTo("Changed duty");

            // Act: the start is sent while the change is not committed.
            Future<DutyDetailResponse> start = callWhileUncommitted(
                    () -> dutyService.updateDuty(admin, organizationId, dutyId, change), aStartOfVersionZero());

            // Assert: the refusal is that of the version, and only the change is stored.
            assertRefusedAsOutdated(start);
            assertStoredDuty("Changed duty", "STOPPED", 1L, admin);
        }

        @Test
        @DisplayName("A start that waits for a stop of a stopped duty takes effect after it")
        void uncommittedStopOfAStoppedDuty_isWaitedForAndTheDutyStarts() throws Exception {
            // Act: the start is sent while a stop, which changes nothing, holds the duty.
            Future<DutyDetailResponse> start = callWhileUncommitted(
                    () -> dutyService.stopDuty(admin, organizationId, dutyId), aStartOfVersionZero());

            // Assert: the duty is started, one version further, with the admin as approver.
            assertThat(start.get(60, TimeUnit.SECONDS).status()).isEqualTo(DutyStatus.ACTIVE);
            assertStoredDuty("Sample duty", "ACTIVE", 1L, admin);
        }

        @Test
        @DisplayName("A start that waits for a stop of a paused duty is refused, and the duty stays stopped")
        void uncommittedStopOfAPausedDuty_isWaitedForAndRefusesTheStart() throws Exception {
            // Arrange: the duty is paused.
            storeStatus("PAUSED");

            // Act: the start names the version from before the stop.
            Future<DutyDetailResponse> start = callWhileUncommitted(
                    () -> dutyService.stopDuty(admin, organizationId, dutyId), aStartOfVersionZero());

            // Assert: the start is refused as outdated, and the duty stays stopped with its old approver.
            assertRefusedAsOutdated(start);
            assertStoredDuty("Sample duty", "STOPPED", 1L, person);
        }
    }

    @Nested
    @DisplayName("Stopping one duty of the organization")
    class StopDuty {

        @Test
        @DisplayName("An agent stops no duty, even with an admin membership")
        void agentHoldingAdmin_isRefused() {
            // Arrange: an active duty, which a stop would change.
            storeStatus("ACTIVE");
            User agent = agentHoldingAdmin();

            // Act and Assert: the agent is refused the action of managing duties, and no column changed.
            assertRefusedAsAgent(() -> dutyService.stopDuty(agent, organizationId, dutyId));
        }

        @Test
        @DisplayName("A stop waits for an uncommitted change, then stops the newest version and keeps the change")
        void uncommittedChange_isWaitedForAndKept() throws Exception {
            // Arrange: an active duty, and a change of its name.
            storeStatus("ACTIVE");
            DutyUpdateRequest change = aChangeOfTheNameTo("Changed duty");

            // Act: the stop is sent while the change is not committed.
            Future<DutyDetailResponse> stop = callWhileUncommitted(
                    () -> dutyService.updateDuty(admin, organizationId, dutyId, change),
                    () -> dutyService.stopDuty(admin, organizationId, dutyId));

            // Assert: the stop is answered and stored on top of the change, with the admin as approver.
            DutyDetailResponse stoppedDuty = stop.get(60, TimeUnit.SECONDS);
            assertThat(stoppedDuty.status()).isEqualTo(DutyStatus.STOPPED);
            assertThat(stoppedDuty.name()).isEqualTo("Changed duty");
            assertThat(stoppedDuty.version()).isEqualTo(2);
            assertStoredDuty("Changed duty", "STOPPED", 2L, admin);
        }

        @Test
        @DisplayName("A stop waits for an uncommitted start and leaves the duty stopped")
        void uncommittedStart_isWaitedForAndTheDutyStops() throws Exception {
            // Act: the stop is sent while the start is not committed.
            Future<DutyDetailResponse> stop = callWhileUncommitted(
                    () -> dutyService.startDuty(admin, organizationId, dutyId, new DutyStartRequest(0)),
                    () -> dutyService.stopDuty(admin, organizationId, dutyId));

            // Assert: the stop applies to the started duty and keeps who started it.
            assertThat(stop.get(60, TimeUnit.SECONDS).status()).isEqualTo(DutyStatus.STOPPED);
            assertStoredDuty("Sample duty", "STOPPED", 2L, admin);
        }
    }

    @Nested
    @DisplayName("Listing the due duties of all organizations")
    class ListActiveDutiesDueBy {

        private static final LocalDate DAY = LocalDate.parse("2026-11-30");

        // A duty of this organization in the status, due from the day, or without a first due day when it is null.
        private UUID aDuty(DutyStatus status, LocalDate dueFrom) {
            return aDutyOf(tenant, agentUserId, status, dueFrom);
        }

        private UUID aDutyOf(Tenant owner, UUID dutyAgentUserId, DutyStatus status, LocalDate dueFrom) {
            UUID ownerId = owner.organization().getId();
            UUID storedDutyId = DutyFixture.insertDuty(jdbcTemplate, ownerId, dutyAgentUserId,
                    owner.member().getUser().getId(), status, DutyFixture.insertRepository(jdbcTemplate, ownerId));
            jdbcTemplate.update("UPDATE skills.duties SET due_from = ? WHERE id = ?", dueFrom, storedDutyId);
            return storedDutyId;
        }

        @Test
        @DisplayName("An active duty due before the day or on it is listed, whatever its organization")
        void activeDutiesDueByTheDay_areListedForEveryOrganization() {
            // Arrange
            // This organization has a duty due since the day before and one due from the day itself.
            UUID dueBefore = aDuty(DutyStatus.ACTIVE, DAY.minusDays(1));
            UUID dueOnTheDay = aDuty(DutyStatus.ACTIVE, DAY);
            // A second organization has a duty due from the day.
            Tenant other = newTenant();
            UUID dueElsewhere = aDutyOf(other, anAgentWithSkills(other, uniqueAgentName()), DutyStatus.ACTIVE, DAY);

            // Act: the due duties are listed.
            List<Duty> dueDuties = dutyQueryService.listActiveDutiesDueBy(DAY);

            // Assert: all three are on the list.
            assertThat(dueDuties).extracting(Duty::getId).contains(dueBefore, dueOnTheDay, dueElsewhere);
        }

        @Test
        @DisplayName("A stopped or paused duty, one due later and one without a first due day are not listed")
        void dutiesThatAreNotDue_areNotListed() {
            // Arrange: each duty misses one condition of the list.
            UUID stopped = aDuty(DutyStatus.STOPPED, DAY);
            UUID paused = aDuty(DutyStatus.PAUSED, DAY);
            UUID dueLater = aDuty(DutyStatus.ACTIVE, DAY.plusDays(1));
            UUID withoutDueDay = aDuty(DutyStatus.ACTIVE, null);

            // Act: the due duties are listed.
            List<Duty> dueDuties = dutyQueryService.listActiveDutiesDueBy(DAY);

            // Assert: none of them is on the list.
            assertThat(dueDuties).extracting(Duty::getId).doesNotContain(stopped, paused, dueLater, withoutDueDay);
        }
    }

    @Nested
    @DisplayName("Settling the daily start of a duty for a day")
    class SettleRunDay {

        private static final LocalDate DAY = LocalDate.parse("2026-11-30");

        // Settles the day in a transaction of its own, which is committed before this returns.
        private boolean settleInOwnTransaction(UUID ownerId) {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return transaction.execute((TransactionStatus status) -> dutyService.settleRunDay(ownerId, dutyId, DAY));
        }

        private LocalDate storedRunDay() {
            return jdbcTemplate.queryForObject("SELECT last_run_day FROM skills.duties WHERE id = ?", LocalDate.class,
                    dutyId);
        }

        // Every column of the stored duty except the settled day, so the version and the time of the change show.
        private String storedRowWithoutTheRunDay() {
            return jdbcTemplate.queryForObject("SELECT (to_jsonb(d) - 'last_run_day')::text FROM skills.duties d "
                    + "WHERE d.id = ?", String.class, dutyId);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "2026-11-29")
        @DisplayName("A day is settled when none or an earlier one was, and no other column changes")
        void noOrEarlierSettledDay_isReplacedAndNothingElse(LocalDate settledBefore) {
            // Arrange: the duty holds no settled day or the day before.
            DutyFixture.updateLastRunDay(jdbcTemplate, dutyId, settledBefore);
            String otherColumns = storedRowWithoutTheRunDay();

            // Act: the day is settled.
            boolean settled = settleInOwnTransaction(organizationId);

            // Assert: the day is stored, and the version and the time of the last change are as they were.
            assertThat(settled).isTrue();
            assertThat(storedRunDay()).isEqualTo(DAY);
            assertThat(storedRowWithoutTheRunDay()).isEqualTo(otherColumns);
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-30", "2026-12-01"})
        @DisplayName("A day that is settled already, or lies before the settled one, changes nothing")
        void sameOrLaterSettledDay_staysAndAnswersFalse(LocalDate settledBefore) {
            // Arrange: the duty holds the same day or the day after.
            DutyFixture.updateLastRunDay(jdbcTemplate, dutyId, settledBefore);
            String storedRow = storedRowOf(dutyId);

            // Act: the day is settled.
            boolean settled = settleInOwnTransaction(organizationId);

            // Assert: the caller did not settle it, and no column changed.
            assertThat(settled).isFalse();
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }

        @Test
        @DisplayName("A person's change that read the duty before the day was settled is saved and keeps the day")
        void changeThatReadTheDutyBefore_isSavedAndKeepsTheDay() {
            // Arrange: an admin has a change of the duty's name ready.
            DutyUpdateRequest change = aChangeOfTheNameTo("Changed duty");
            TransactionTemplate ownTransaction = new TransactionTemplate(transactionManager);

            // Act: the day is settled and committed between the read and the write of the change.
            ownTransaction.executeWithoutResult((TransactionStatus own) -> {
                assertThat(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).isPresent();
                assertThat(settleInOwnTransaction(organizationId)).isTrue();
                dutyService.updateDuty(admin, organizationId, dutyId, change);
            });

            // Assert: the change is stored as the next version, and the settled day is still there.
            assertStoredDuty("Changed duty", "STOPPED", 1L, admin);
            assertThat(storedRunDay()).isEqualTo(DAY);
        }

        @Test
        @DisplayName("Settling outside a transaction is refused, because it belongs to what the caller does")
        void noTransaction_isRefused() {
            // Arrange: no transaction is open, and no day is settled.

            // Act and Assert: the call is refused, and still no day is settled.
            assertThatThrownBy(() -> dutyService.settleRunDay(organizationId, dutyId, DAY))
                    .isInstanceOf(IllegalTransactionStateException.class);
            assertThat(storedRunDay()).isNull();
        }

        @Test
        @DisplayName("Another organization cannot settle a day of the duty")
        void anotherOrganization_changesNothing() {
            // Arrange: a second organization.
            UUID otherOrganizationId = newTenant().organization().getId();
            String storedRow = storedRowOf(dutyId);

            // Act: the day is settled under the id of that organization.
            boolean settled = settleInOwnTransaction(otherOrganizationId);

            // Assert: nothing was settled, and no column changed.
            assertThat(settled).isFalse();
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }
    }

    @Nested
    @DisplayName("Settling the check of a duty for a day without a run")
    class SettleCheckedDay {

        private static final LocalDate DAY = LocalDate.parse("2026-11-30");

        // Settles the checked day in a transaction of its own, which is committed before this returns.
        private boolean settleInOwnTransaction(UUID ownerId) {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return transaction.execute(
                    (TransactionStatus status) -> dutyService.settleCheckedDay(ownerId, dutyId, DAY));
        }

        private LocalDate storedCheckedDay() {
            return jdbcTemplate.queryForObject("SELECT last_checked_day FROM skills.duties WHERE id = ?",
                    LocalDate.class, dutyId);
        }

        // Every column of the stored duty except the checked day, so the run day, the version and the time of the last
        // change show.
        private String storedRowWithoutTheCheckedDay() {
            return jdbcTemplate.queryForObject("SELECT (to_jsonb(d) - 'last_checked_day')::text FROM skills.duties d "
                    + "WHERE d.id = ?", String.class, dutyId);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "2026-11-29")
        @DisplayName("A checked day is settled when none or an earlier one was, and no other column changes")
        void noOrEarlierCheckedDay_isReplacedAndNothingElse(LocalDate checkedBefore) {
            // Arrange: the duty holds no checked day or the day before.
            DutyFixture.updateLastCheckedDay(jdbcTemplate, dutyId, checkedBefore);
            String otherColumns = storedRowWithoutTheCheckedDay();

            // Act: the checked day is settled.
            boolean settled = settleInOwnTransaction(organizationId);

            // Assert: the day is stored, and the run day, the version and the time of the last change are as they were.
            assertThat(settled).isTrue();
            assertThat(storedCheckedDay()).isEqualTo(DAY);
            assertThat(storedRowWithoutTheCheckedDay()).isEqualTo(otherColumns);
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-30", "2026-12-01"})
        @DisplayName("A checked day that is settled already, or lies before the settled one, changes nothing")
        void sameOrLaterCheckedDay_staysAndAnswersFalse(LocalDate checkedBefore) {
            // Arrange: the duty holds the same day or the day after.
            DutyFixture.updateLastCheckedDay(jdbcTemplate, dutyId, checkedBefore);
            String storedRow = storedRowOf(dutyId);

            // Act: the checked day is settled.
            boolean settled = settleInOwnTransaction(organizationId);

            // Assert: the caller did not settle it, and no column changed.
            assertThat(settled).isFalse();
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }

        @Test
        @DisplayName("A person's change that read the duty before the check was settled is saved and keeps the day")
        void changeThatReadTheDutyBefore_isSavedAndKeepsTheCheckedDay() {
            // Arrange: an admin has a change of the duty's name ready.
            DutyUpdateRequest change = aChangeOfTheNameTo("Changed duty");
            TransactionTemplate ownTransaction = new TransactionTemplate(transactionManager);

            // Act: the checked day is settled and committed between the read and the write of the change.
            ownTransaction.executeWithoutResult((TransactionStatus own) -> {
                assertThat(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).isPresent();
                assertThat(settleInOwnTransaction(organizationId)).isTrue();
                dutyService.updateDuty(admin, organizationId, dutyId, change);
            });

            // Assert: the change is stored as the next version, and the checked day is still there.
            assertStoredDuty("Changed duty", "STOPPED", 1L, admin);
            assertThat(storedCheckedDay()).isEqualTo(DAY);
        }

        @Test
        @DisplayName("A duty read before the check was settled in the same transaction keeps the earlier checked day")
        void dutyReadBefore_keepsTheEarlierCheckedDay() {
            // Arrange: the duty was checked the day before.
            LocalDate dayBefore = DAY.minusDays(1);
            DutyFixture.updateLastCheckedDay(jdbcTemplate, dutyId, dayBefore);
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act and Assert: the duty is read, the check is settled, and the read duty still holds the day before.
            transaction.executeWithoutResult((TransactionStatus status) -> {
                Duty readBefore = dutyRepository.findByIdAndOrganizationId(dutyId, organizationId).orElseThrow();
                assertThat(dutyService.settleCheckedDay(organizationId, dutyId, DAY)).isTrue();
                assertThat(readBefore.getLastCheckedDay()).isEqualTo(dayBefore);
            });

            // Assert: the committed row holds the settled day.
            assertThat(storedCheckedDay()).isEqualTo(DAY);
        }

        @Test
        @DisplayName("Settling a check outside a transaction is refused, because it belongs to what the caller does")
        void noTransaction_isRefused() {
            // Arrange: no transaction is open, and no checked day is settled.

            // Act and Assert: the call is refused, and still no checked day is settled.
            assertThatThrownBy(() -> dutyService.settleCheckedDay(organizationId, dutyId, DAY))
                    .isInstanceOf(IllegalTransactionStateException.class);
            assertThat(storedCheckedDay()).isNull();
        }

        @Test
        @DisplayName("Another organization cannot settle a checked day of the duty")
        void anotherOrganization_changesNothing() {
            // Arrange: a second organization.
            UUID otherOrganizationId = newTenant().organization().getId();
            String storedRow = storedRowOf(dutyId);

            // Act: the checked day is settled under the id of that organization.
            boolean settled = settleInOwnTransaction(otherOrganizationId);

            // Assert: nothing was settled, and no column changed.
            assertThat(settled).isFalse();
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }
    }

    @Nested
    @DisplayName("Clearing the checked days of the duties of all organizations")
    class ClearCheckedDays {

        private static final LocalDate DAY = LocalDate.parse("2026-11-30");

        // Every column of the three stored duties except the checked day, in a fixed order.
        private List<String> storedRowsWithoutTheCheckedDay(UUID first, UUID second, UUID third) {
            return jdbcTemplate.queryForList("SELECT (to_jsonb(d) - 'last_checked_day')::text FROM skills.duties d "
                    + "WHERE d.id IN (?, ?, ?) ORDER BY d.id", String.class, first, second, third);
        }

        @Test
        @DisplayName("The clear removes the checked day of every organization's duties and changes no other column")
        void everyCheckedDay_isClearedAndNothingElse() {
            // Arrange
            // This organization and a second one each have a duty with a checked day.
            Tenant other = newTenant();
            UUID otherDutyId = DutyFixture.insertDuty(jdbcTemplate, other.organization().getId(),
                    anAgentWithSkills(other, uniqueAgentName()), other.member().getUser().getId());
            DutyFixture.updateLastCheckedDay(jdbcTemplate, dutyId, DAY);
            DutyFixture.updateLastCheckedDay(jdbcTemplate, otherDutyId, DAY.minusDays(1));
            // A third duty was never checked.
            UUID uncheckedDutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, person.getId());
            List<String> otherColumns = storedRowsWithoutTheCheckedDay(dutyId, otherDutyId, uncheckedDutyId);

            // Act and Assert: the clear runs in a transaction that is rolled back, so no other duty stays changed.
            new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) -> {
                transaction.setRollbackOnly();
                long checkedDuties = count("SELECT count(*) FROM skills.duties WHERE last_checked_day IS NOT NULL");

                int clearedDuties = dutyService.clearCheckedDays();

                // The answer is the number of duties that had a checked day.
                assertThat((long) clearedDuties).isEqualTo(checkedDuties);
                // None of the three duties has a checked day, and their other columns are as they were.
                assertThat(jdbcTemplate.queryForList("SELECT last_checked_day FROM skills.duties WHERE id IN (?, ?, ?)",
                        LocalDate.class, dutyId, otherDutyId, uncheckedDutyId)).containsExactly(null, null, null);
                assertThat(storedRowsWithoutTheCheckedDay(dutyId, otherDutyId, uncheckedDutyId))
                        .isEqualTo(otherColumns);
            });
        }
    }
}
