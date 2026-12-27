package com.korur.oba.apps.kaya.duty.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.duty.enums.DutyScheduleType;

/**
 * Purpose:
 * Stores duties, their schedules and their runs with plain SQL for the integration tests of the duty and agent run
 * domains.
 *
 * Bigger picture:
 * No service creates a duty, and plain SQL also reaches the constraints of the database with values that application
 * code would refuse first.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class DutyFixture {

    public static final String WORKFLOW_NAME = "sample-workflow";
    public static final int MAX_RUNS_PER_DAY = 1;

    private DutyFixture() {
    }

    // Stores a repository of the organization that no other test uses and returns its id.
    public static UUID insertRepository(JdbcTemplate jdbc, UUID organizationId) {
        return jdbc.queryForObject("""
                INSERT INTO kaya.repositories (organization_id, name, remote_url) VALUES (?, 'repository', ?)
                RETURNING id
                """, UUID.class, organizationId, "github.com/example/" + UUID.randomUUID());
    }

    // Stores a STOPPED duty of the agent without a schedule; the person is its named person and its approver.
    public static UUID insertDuty(JdbcTemplate jdbc, UUID organizationId, UUID agentUserId, UUID personId) {
        return insertDuty(jdbc, organizationId, agentUserId, personId, WORKFLOW_NAME, MAX_RUNS_PER_DAY);
    }

    // Stores the same duty with the given workflow name and daily limit, which the database may refuse.
    public static UUID insertDuty(JdbcTemplate jdbc, UUID organizationId, UUID agentUserId, UUID personId,
            String workflowName, int maxRunsPerDay) {
        UUID repositoryId = insertRepository(jdbc, organizationId);
        return jdbc.queryForObject("""
                INSERT INTO kaya.duties (organization_id, name, goal, workflow_name, max_runs_per_day, agent_user_id,
                                         named_user_id, approver_user_id, repository_id)
                VALUES (?, 'Sample duty', 'Sample goal', ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, organizationId, workflowName, maxRunsPerDay, agentUserId, personId, personId,
                repositoryId);
    }

    // Stores a schedule of the duty at 09:00; a null day field stays empty.
    public static UUID insertSchedule(JdbcTemplate jdbc, UUID dutyId, DutyScheduleType type, Integer weekday,
            Integer dayOfMonth) {
        return jdbc.queryForObject("""
                INSERT INTO kaya.duty_schedules (duty_id, type, local_time, weekday, day_of_month)
                VALUES (?, ?::kaya_duty_schedule_type_enum, TIME '09:00', ?, ?)
                RETURNING id
                """, UUID.class, dutyId, type.name(), weekday, dayOfMonth);
    }

    // Stores an unfired run of the duty in the given state, without a ticket, a session or a deadline.
    public static UUID insertRun(JdbcTemplate jdbc, UUID organizationId, UUID dutyId, UUID agentUserId,
            UUID agentOwnerUserId, AgentRunState state) {
        return jdbc.queryForObject("""
                INSERT INTO kaya.agent_runs (organization_id, duty_id, agent_user_id, agent_owner_user_id, kind, state)
                VALUES (?, ?, ?, ?, 'DUTY'::kaya_agent_run_kind_enum, ?::kaya_agent_run_state_enum)
                RETURNING id
                """, UUID.class, organizationId, dutyId, agentUserId, agentOwnerUserId, state.name());
    }
}
