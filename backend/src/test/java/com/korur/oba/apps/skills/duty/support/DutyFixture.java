package com.korur.oba.apps.skills.duty.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;

/**
 * Purpose:
 * Stores duties and their runs with plain SQL for the integration tests of the duty and agent run domains.
 *
 * Bigger picture:
 * Plain SQL stores a duty without the checks of the create, and it also reaches the constraints of the database with
 * values that application code would refuse first.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
public final class DutyFixture {

    public static final String WORKFLOW_NAME = "sample-workflow";
    public static final int MAX_RUNS_PER_DAY = 1;
    public static final LocalTime START_TIME = LocalTime.of(6, 30);

    private DutyFixture() {
    }

    // Stores a repository of the organization that no other test uses and returns its id.
    public static UUID insertRepository(JdbcTemplate jdbc, UUID organizationId) {
        return jdbc.queryForObject("""
                INSERT INTO skills.repositories (organization_id, name, remote_url) VALUES (?, 'repository', ?)
                RETURNING id
                """, UUID.class, organizationId, "github.com/example/" + UUID.randomUUID());
    }

    // Stores a STOPPED duty of the agent; the person is its named person and its approver.
    public static UUID insertDuty(JdbcTemplate jdbc, UUID organizationId, UUID agentUserId, UUID personId) {
        return insertDuty(jdbc, organizationId, agentUserId, personId, WORKFLOW_NAME, MAX_RUNS_PER_DAY);
    }

    // Stores the same duty with the given workflow name and daily limit, which the database may refuse.
    public static UUID insertDuty(JdbcTemplate jdbc, UUID organizationId, UUID agentUserId, UUID personId,
            String workflowName, int maxRunsPerDay) {
        UUID repositoryId = insertRepository(jdbc, organizationId);
        return jdbc.queryForObject("""
                INSERT INTO skills.duties (organization_id, name, goal, workflow_name, max_runs_per_day, agent_user_id,
                                         named_user_id, approver_user_id, repository_id, start_time)
                VALUES (?, 'Sample duty', 'Sample goal', ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, organizationId, workflowName, maxRunsPerDay, agentUserId, personId, personId,
                repositoryId, START_TIME);
    }

    // Stores a duty of the agent in the given status that works in the given repository.
    public static UUID insertDuty(JdbcTemplate jdbc, UUID organizationId, UUID agentUserId, UUID personId,
            DutyStatus status, UUID repositoryId) {
        return jdbc.queryForObject("""
                INSERT INTO skills.duties (organization_id, name, goal, workflow_name, max_runs_per_day, status,
                                         agent_user_id, named_user_id, approver_user_id, repository_id, start_time)
                VALUES (?, 'Sample duty', 'Sample goal', ?, ?, ?::skills_duty_status_enum, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, organizationId, WORKFLOW_NAME, MAX_RUNS_PER_DAY, status.name(), agentUserId,
                personId, personId, repositoryId, START_TIME);
    }

    // Sets the weekly ticket start limit of a stored duty, which the database may refuse. It is apart from the inserts,
    // so they also work on a schema that does not have the column yet.
    public static void updateMaxTicketStartsPerWeek(JdbcTemplate jdbc, UUID dutyId, int maxTicketStartsPerWeek) {
        jdbc.update("UPDATE skills.duties SET max_ticket_starts_per_week = ? WHERE id = ?", maxTicketStartsPerWeek,
                dutyId);
    }

    // Sets the last settled day of a stored duty, which the entity never writes. It is apart from the inserts, so they
    // also work on a schema that does not have the column yet.
    public static void updateLastRunDay(JdbcTemplate jdbc, UUID dutyId, LocalDate lastRunDay) {
        jdbc.update("UPDATE skills.duties SET last_run_day = ? WHERE id = ?", lastRunDay, dutyId);
    }

    // Sets the last checked day of a stored duty, which the entity never writes. It is apart from the inserts, so they
    // also work on a schema that does not have the column yet.
    public static void updateLastCheckedDay(JdbcTemplate jdbc, UUID dutyId, LocalDate lastCheckedDay) {
        jdbc.update("UPDATE skills.duties SET last_checked_day = ? WHERE id = ?", lastCheckedDay, dutyId);
    }

    // Sets the first due day and the start time of a stored duty, because no insert sets a first due day.
    public static void updateDailyStart(JdbcTemplate jdbc, UUID dutyId, LocalDate dueFrom, LocalTime startTime) {
        jdbc.update("UPDATE skills.duties SET due_from = ?, start_time = ? WHERE id = ?", dueFrom, startTime, dutyId);
    }

    // Stores an unfired run of the duty in the given state, without a ticket, a session or a deadline.
    public static UUID insertRun(JdbcTemplate jdbc, UUID organizationId, UUID dutyId, UUID agentUserId,
            UUID agentOwnerUserId, AgentRunState state) {
        return jdbc.queryForObject("""
                INSERT INTO skills.agent_runs (organization_id, duty_id, agent_user_id, agent_owner_user_id, kind, state)
                VALUES (?, ?, ?, ?, 'DUTY'::skills_agent_run_kind_enum, ?::skills_agent_run_state_enum)
                RETURNING id
                """, UUID.class, organizationId, dutyId, agentUserId, agentOwnerUserId, state.name());
    }
}
