package com.korur.oba.apps.skills.agentwork.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 3. Java SDK
import java.util.UUID;

/**
 * Stores the plan an agent run proposed for a ticket the way the application does: a Skills plan of kind
 * AGENT with one version, the agent data the run adds to that version, and, for a decided plan, the
 * feedback of the person who decided it. The returned id is the one a build run and its pull request name
 * as their plan.
 */
public final class AgentPlanFixture {

    private static final String CONTENT_SHA256 = "a".repeat(64);

    private AgentPlanFixture() {
    }

    /**
     * What a person decided on the plan's only version.
     */
    public enum Decision {
        NONE, APPROVE, REQUEST_CHANGES
    }

    /**
     * A plan and its first version as stored.
     *
     * @param agentPlanVersionId the agent data row, which runs and pull requests name as their plan
     * @param planId             the Skills plan
     * @param planVersionId      the Skills plan version
     */
    public record Stored(UUID agentPlanVersionId, UUID planId, UUID planVersionId) {
    }

    /**
     * Stores version 1 of the ticket's AGENT plan.
     *
     * @param reviewer the person who decided; used only with a decision
     * @param fileScope the files the plan may change, or null for none
     */
    public static Stored insert(JdbcTemplate jdbc, UUID organization, UUID ticket, UUID agent, UUID runId,
            String repositoryFullName, String ticketSha256, Decision decision, UUID reviewer, String[] fileScope) {
        UUID repositoryId = jdbc.queryForObject("""
                INSERT INTO skills.repositories (organization_id, name, remote_url) VALUES (?, ?, ?)
                ON CONFLICT (organization_id, remote_url) DO UPDATE SET name = EXCLUDED.name
                RETURNING id
                """, UUID.class, organization, "repository", "github.com/" + repositoryFullName);
        UUID planId = jdbc.queryForObject("""
                INSERT INTO skills.plans (organization_id, repository_id, kind, ticket_id, title, latest_version_number,
                                        last_changed_at, user_id)
                VALUES (?, ?, 'AGENT'::plan_plan_kind_enum, ?, 'plan', 1, now(), ?)
                RETURNING id
                """, UUID.class, organization, repositoryId, ticket, agent);
        UUID planVersionId = jdbc.queryForObject("""
                INSERT INTO skills.plan_versions (plan_id, number, source, content, content_sha256, line_count,
                                                captured_at)
                VALUES (?, 1, 'AGENT_RUN'::plan_plan_version_source_enum, 'plan', ?, 1, now())
                RETURNING id
                """, UUID.class, planId, CONTENT_SHA256);
        UUID agentPlanVersionId = jdbc.queryForObject("""
                INSERT INTO skills.agent_plan_versions (organization_id, ticket_id, agent_user_id, run_id, plan_id,
                                                      plan_version_id, version_number, repository_full_name,
                                                      ticket_sha256, file_scope)
                VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                RETURNING id
                """, UUID.class, organization, ticket, agent, runId, planId, planVersionId, repositoryFullName,
                ticketSha256, fileScope == null ? new String[0] : fileScope);
        if (decision == Decision.APPROVE) {
            jdbc.update("UPDATE skills.plans SET review_state = 'APPROVED'::plan_plan_review_state_enum WHERE id = ?",
                    planId);
            jdbc.update("""
                    INSERT INTO skills.plan_feedback (plan_id, version_id, reviewer_id, decision)
                    VALUES (?, ?, ?, 'APPROVE'::plan_plan_feedback_decision_enum)
                    """, planId, planVersionId, reviewer);
        } else if (decision == Decision.REQUEST_CHANGES) {
            jdbc.update("UPDATE skills.plans SET review_state = 'CHANGES_REQUESTED'::plan_plan_review_state_enum "
                    + "WHERE id = ?", planId);
            jdbc.update("""
                    INSERT INTO skills.plan_feedback (plan_id, version_id, reviewer_id, decision, comment)
                    VALUES (?, ?, ?, 'REQUEST_CHANGES'::plan_plan_feedback_decision_enum, 'change it')
                    """, planId, planVersionId, reviewer);
        }
        return new Stored(agentPlanVersionId, planId, planVersionId);
    }

    /**
     * Stores a further version of the plan, as a later plan run submits it, and makes it the latest.
     */
    public static Stored addVersion(JdbcTemplate jdbc, UUID organization, UUID ticket, UUID agent, UUID runId,
            UUID planId, int number, String repositoryFullName, String ticketSha256, String[] fileScope) {
        UUID planVersionId = jdbc.queryForObject("""
                INSERT INTO skills.plan_versions (plan_id, number, source, content, content_sha256, line_count,
                                                captured_at)
                VALUES (?, ?, 'AGENT_RUN'::plan_plan_version_source_enum, 'plan', ?, 1, now())
                RETURNING id
                """, UUID.class, planId, number, CONTENT_SHA256);
        UUID agentPlanVersionId = jdbc.queryForObject("""
                INSERT INTO skills.agent_plan_versions (organization_id, ticket_id, agent_user_id, run_id, plan_id,
                                                      plan_version_id, version_number, repository_full_name,
                                                      ticket_sha256, file_scope)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, organization, ticket, agent, runId, planId, planVersionId, number,
                repositoryFullName, ticketSha256, fileScope == null ? new String[0] : fileScope);
        jdbc.update("UPDATE skills.plans SET latest_version_number = ? WHERE id = ?", number, planId);
        return new Stored(agentPlanVersionId, planId, planVersionId);
    }

    /**
     * Stores an APPROVED plan, the one a build run builds.
     */
    public static UUID insertApproved(JdbcTemplate jdbc, UUID organization, UUID ticket, UUID agent, UUID runId,
            String repositoryFullName, String ticketSha256, UUID reviewer) {
        return insert(jdbc, organization, ticket, agent, runId, repositoryFullName, ticketSha256, Decision.APPROVE,
                reviewer, null).agentPlanVersionId();
    }
}
