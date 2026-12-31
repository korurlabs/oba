package com.korur.oba.apps.kaya.dutyaction.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party

// 3. Java SDK
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;

/**
 * Purpose:
 * Stores verdicts on proposed duty actions with plain SQL for the integration tests of the duty action domain.
 *
 * Bigger picture:
 * Plain SQL reaches the constraints of the database with values that application code would refuse first, such as a
 * missing column or a decision that is not on the list. A sample verdict is therefore given by column name, so that a
 * test replaces exactly the value whose rule it checks.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public final class DutyActionVerdictFixture {

    public static final String REASON = "Sample verdict reason";

    private DutyActionVerdictFixture() {
    }

    // The columns of a sample approval that the reviewer gives for the proposal, by column name. The map may be
    // changed.
    public static Map<String, Object> sampleColumns(UUID organizationId, UUID proposalId, UUID reviewerAgentUserId) {
        Map<String, Object> columns = new HashMap<>();
        columns.put("organization_id", organizationId);
        columns.put("proposal_id", proposalId);
        columns.put("reviewer_agent_user_id", reviewerAgentUserId);
        columns.put("reason", REASON);
        columns.put("decision", DutyActionDecision.APPROVED.name());
        return columns;
    }

    // Stores a verdict with the given columns, which the database may refuse, and returns its id. A column that the
    // map does not hold is stored as missing.
    public static UUID insertVerdict(JdbcTemplate jdbc, Map<String, Object> columns) {
        return jdbc.queryForObject("""
                INSERT INTO kaya.duty_action_verdicts (organization_id, proposal_id, reviewer_agent_user_id, reason,
                                                       decision)
                VALUES (?, ?, ?, ?, ?::kaya_duty_action_decision_enum)
                RETURNING id
                """, UUID.class, columns.get("organization_id"), columns.get("proposal_id"),
                columns.get("reviewer_agent_user_id"), columns.get("reason"), columns.get("decision"));
    }
}
