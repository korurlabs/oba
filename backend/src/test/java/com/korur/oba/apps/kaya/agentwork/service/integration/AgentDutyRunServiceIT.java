package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.service.AgentDutyRunService;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Proves on the real database that a due duty gets one run a day: the settled day and the run are stored together or
 * not at all, also when two servers ask at the same moment.
 *
 * Bigger picture:
 * Every test begins with its own active duty that starts at 00:00 UTC and is due since yesterday, so no test depends on
 * the time of day. The tests call the service for that duty and never the job, because the database is shared and the
 * job would start the duties of other tests.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@DisplayName("Queueing the daily run of a duty")
class AgentDutyRunServiceIT extends AbstractAgentRunIT {

    @Autowired
    private AgentDutyRunService agentDutyRunService;

    @Autowired
    private AgentRunProperties agentRunProperties;

    @Autowired
    private Clock clock;

    private String agentId;
    private UUID organizationId;
    private UUID dutyId;
    private LocalDate today;

    @BeforeEach
    void setUpDueDuty() throws Exception {
        agentId = fireableAgent();
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
        today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        DutyFixture.updateDailyStart(jdbcTemplate, dutyId, today.minusDays(1), LocalTime.MIDNIGHT);
    }

    @Test
    @DisplayName("A due duty gets one queued duty run for the agent's owner, which is fired")
    void dueDuty_getsOneQueuedRunThatIsFired() {
        // Arrange: the duty is due and has no run.

        // Act: queue its run of the day.
        boolean queued = queueDailyRun();

        // Assert: the duty has one queued run of the agent, without a ticket or a plan, and today is settled.
        assertTrue(queued);
        Map<String, Object> storedRun = jdbcTemplate.queryForMap("SELECT id::text AS id, kind::text AS kind, "
                + "state::text AS state, organization_id, agent_user_id, agent_owner_user_id, ticket_id, plan_id "
                + "FROM kaya.agent_runs WHERE duty_id = ?", dutyId);
        assertEquals("DUTY", storedRun.get("kind"));
        assertEquals("QUEUED", storedRun.get("state"));
        assertEquals(organizationId, storedRun.get("organization_id"));
        assertEquals(UUID.fromString(agentId), storedRun.get("agent_user_id"));
        assertEquals(UUID.fromString(ownerUserId(tenant)), storedRun.get("agent_owner_user_id"));
        assertNull(storedRun.get("ticket_id"));
        assertNull(storedRun.get("plan_id"));
        assertEquals(today, lastRunDay());
        // The agent is fired once the run is stored.
        awaitFired((String) storedRun.get("id"));
    }

    @Test
    @DisplayName("Of two calls at the same moment one queues the run and settles the day")
    void twoCallsAtTheSameMoment_queueOneRun() throws Exception {
        // Arrange: the duty may have three runs a day, so only its settled day and open run can stop the second call.
        allowThreeRunsPerDay();
        ExecutorService executor = pool(2);

        // Act: both calls wait for the duty, whose row a transaction of the test holds, then run.
        boolean firstQueued;
        boolean secondQueued;
        try {
            Holder dutyLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kaya.duties WHERE id = ? FOR UPDATE", dutyId), true);
            List<Future<Boolean>> calls = startAll(executor,
                    List.<Callable<Boolean>>of(this::queueDailyRun, this::queueDailyRun));
            awaitBlockedSessions(2);
            dutyLock.end();
            firstQueued = calls.getFirst().get(60, TimeUnit.SECONDS);
            secondQueued = calls.getLast().get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        // Assert: exactly one call queued, and the duty has one run.
        assertTrue(firstQueued ^ secondQueued, "one call queues the run");
        assertEquals(1, runsOfDuty());
        assertEquals(today, lastRunDay());
    }

    @Test
    @DisplayName("A start missed for several days is caught up with one run, for today only")
    void missedStart_isCaughtUpOnce() {
        // Arrange: the last settled day is three days ago.
        allowThreeRunsPerDay();
        DutyFixture.updateDailyStart(jdbcTemplate, dutyId, today.minusDays(5), LocalTime.MIDNIGHT);
        DutyFixture.updateLastRunDay(jdbcTemplate, dutyId, today.minusDays(3));

        // Act: the duty is asked for, its run ends, and it is asked for again.
        boolean first = queueDailyRun();
        endRuns();
        boolean second = queueDailyRun();

        // Assert: the missed days give one run in total.
        assertTrue(first);
        assertFalse(second);
        assertEquals(1, runsOfDuty());
        assertEquals(today, lastRunDay());
    }

    @Test
    @DisplayName("A settled day gets no second run, also after its run has ended")
    void secondCallOnTheSameDay_queuesNothing() {
        // Arrange: the duty may have three runs a day, has its run of today, and that run has ended.
        allowThreeRunsPerDay();
        assertTrue(queueDailyRun());
        endRuns();

        // Act: the duty is asked for again.
        boolean queued = queueDailyRun();

        // Assert: it has no second run.
        assertFalse(queued);
        assertEquals(1, runsOfDuty());
    }

    @Test
    @DisplayName("An open run holds the start back without settling the day, and after its end the duty gets its run")
    void openRun_holdsTheStartBackUntilItEnds() {
        // Arrange: the duty has a queued run, and a daily maximum that still has room.
        allowThreeRunsPerDay();
        insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);

        // Act: the duty is asked for while the run is open.
        boolean whileOpen = queueDailyRun();

        // Assert: nothing is added and today stays open.
        assertFalse(whileOpen);
        assertEquals(1, runsOfDuty());
        assertNull(lastRunDay());

        // Act: the run ends, and the duty is asked for again.
        endRuns();
        boolean afterTheEnd = queueDailyRun();

        // Assert: the duty gets its run of the day.
        assertTrue(afterTheEnd);
        assertEquals(2, runsOfDuty());
        assertEquals(today, lastRunDay());
    }

    @Test
    @DisplayName("A duty that used its daily maximum since 00:00 UTC gets no run")
    void dailyMaximumUsed_queuesNothing() {
        // Arrange: the one run of the day was created at the first moment of today.
        insertEndedRunCreatedAt("date_trunc('day', now(), 'UTC')");

        // Act: the duty is asked for.
        boolean queued = queueDailyRun();

        // Assert: nothing is added and today stays open.
        assertFalse(queued);
        assertEquals(1, runsOfDuty());
        assertNull(lastRunDay());
    }

    @Test
    @DisplayName("A run of yesterday does not count towards the daily maximum of today")
    void runOfYesterday_doesNotCount() {
        // Arrange: a run was created in the last second of yesterday.
        insertEndedRunCreatedAt("date_trunc('day', now(), 'UTC') - interval '1 second'");

        // Act: the duty is asked for.
        boolean queued = queueDailyRun();

        // Assert: it gets its run of today.
        assertTrue(queued);
        assertEquals(2, runsOfDuty());
    }

    @ParameterizedTest
    @EnumSource(value = DutyStatus.class, names = {"STOPPED", "PAUSED"})
    @DisplayName("A stopped or paused duty gets no run")
    void stoppedOrPausedDuty_queuesNothing(DutyStatus status) {
        // Arrange: the duty is not active.
        jdbcTemplate.update("UPDATE kaya.duties SET status = ?::kaya_duty_status_enum WHERE id = ?", status.name(),
                dutyId);

        // Act: the duty is asked for.
        boolean queued = queueDailyRun();

        // Assert: it has no run and no settled day.
        assertFalse(queued);
        assertEquals(0, runsOfDuty());
        assertNull(lastRunDay());
    }

    @Test
    @DisplayName("A duty of a disabled organization gets no run")
    void disabledOrganization_queuesNothing() {
        // Arrange: the organization is disabled.
        jdbcTemplate.update("UPDATE shrine.organizations SET status = 'DISABLED'::shrine_organization_status_enum "
                + "WHERE id = ?", organizationId);

        // Act: the duty is asked for.
        boolean queued = queueDailyRun();

        // Assert: it has no run and no settled day.
        assertFalse(queued);
        assertEquals(0, runsOfDuty());
        assertNull(lastRunDay());
    }

    @Test
    @DisplayName("A call that is rolled back leaves neither the run nor the settled day")
    void rolledBackCall_leavesNeitherRunNorSettledDay() {
        // Arrange: the duty is due.

        // Act: the transaction around the call is rolled back after the call has done its work.
        new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) -> {
            assertTrue(queueDailyRun());
            assertEquals(1, runsOfDuty());
            assertEquals(today, lastRunDay());
            transaction.setRollbackOnly();
        });

        // Assert: neither is left, so a later call can try again.
        assertEquals(0, runsOfDuty());
        assertNull(lastRunDay());
    }

    @Test
    @DisplayName("An application that is given no setting starts no duty")
    void settingNotGiven_isOffInTheApplication() {
        // Arrange: the test environment sets nothing for the daily duty runs.

        // Act: the bound setting is read.
        boolean enabled = agentRunProperties.isDailyDutyRunsEnabled();

        // Assert: it is off.
        assertFalse(enabled);
    }

    private boolean queueDailyRun() {
        return agentDutyRunService.queueDailyRun(organizationId, dutyId);
    }

    private void allowThreeRunsPerDay() {
        jdbcTemplate.update("UPDATE kaya.duties SET max_runs_per_day = 3 WHERE id = ?", dutyId);
    }

    // Ends every run of the duty, after the fire that a queued run asked for has been handled.
    private void endRuns() {
        awaitFireRoundsDone();
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'SUCCEEDED'::kaya_agent_run_state_enum, "
                + "finished_at = now() WHERE duty_id = ?", dutyId);
    }

    // Stores an ended run of the duty that was created at the given SQL moment.
    private void insertEndedRunCreatedAt(String createdAt) {
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.SUCCEEDED);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET created_at = " + createdAt + " WHERE id = ?::uuid", runId);
    }

    private long runsOfDuty() {
        return count("SELECT count(*) FROM kaya.agent_runs WHERE duty_id = ?", dutyId);
    }

    private LocalDate lastRunDay() {
        return jdbcTemplate.queryForObject("SELECT last_run_day FROM kaya.duties WHERE id = ?", LocalDate.class,
                dutyId);
    }
}
