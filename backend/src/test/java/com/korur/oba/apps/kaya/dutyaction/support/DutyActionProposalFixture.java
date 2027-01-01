package com.korur.oba.apps.kaya.dutyaction.support;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party

// 3. Java SDK
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;

/**
 * Purpose:
 * Stores proposed duty actions with plain SQL for the integration tests of the duty action domain, and gives its unit
 * tests sample values of an action.
 *
 * Bigger picture:
 * Plain SQL reaches the constraints of the database with values that application code would refuse first, such as a
 * missing column or a kind that is not on the list. A sample proposal is therefore given by column name, so that a test
 * replaces exactly the value whose rule it checks.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public final class DutyActionProposalFixture {

    public static final String ACTION_VALUES = "{\"campaign\": \"sample-campaign\"}";
    public static final String REASON = "Sample reason";
    public static final String EXPECTATION = "Sample expectation";
    public static final String FINGERPRINT = "sample-fingerprint";

    private DutyActionProposalFixture() {
    }

    // The values of a sample campaign pause, as a text for each name. The map may be changed.
    public static Map<String, String> sampleValues() {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("campaign", "sample-campaign");
        return values;
    }

    // The values of a sample social media post, as a text for each name, network first. The map may be changed.
    public static Map<String, String> samplePostValues() {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("network", "sample-network");
        values.put("text", "Sample post");
        return values;
    }

    // The columns of a sample proposal that the run makes for the duty, by column name. The map may be changed.
    public static Map<String, Object> sampleColumns(UUID organizationId, UUID dutyId, UUID runId) {
        Map<String, Object> columns = new HashMap<>();
        columns.put("organization_id", organizationId);
        columns.put("duty_id", dutyId);
        columns.put("run_id", runId);
        columns.put("action_values", ACTION_VALUES);
        columns.put("reason", REASON);
        columns.put("expectation", EXPECTATION);
        columns.put("fingerprint", FINGERPRINT);
        columns.put("kind", DutyActionKind.ADS_CAMPAIGN_PAUSE.name());
        return columns;
    }

    // Stores a proposal with the given columns, which the database may refuse, and returns its id. A column that the
    // map does not hold is stored as missing.
    public static UUID insertProposal(JdbcTemplate jdbc, Map<String, Object> columns) {
        return jdbc.queryForObject("""
                INSERT INTO kaya.duty_action_proposals (organization_id, duty_id, run_id, action_values, reason,
                                                        expectation, fingerprint, kind)
                VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?::kaya_duty_action_kind_enum)
                RETURNING id
                """, UUID.class, columns.get("organization_id"), columns.get("duty_id"), columns.get("run_id"),
                columns.get("action_values"), columns.get("reason"), columns.get("expectation"),
                columns.get("fingerprint"), columns.get("kind"));
    }

    // Like insertProposal, but names the attempt too, so that a test can store a later or a missing one.
    public static UUID insertAttempt(JdbcTemplate jdbc, Map<String, Object> columns, Integer attempt) {
        return jdbc.queryForObject("""
                INSERT INTO kaya.duty_action_proposals (organization_id, duty_id, run_id, action_values, reason,
                                                        expectation, fingerprint, kind, attempt)
                VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?::kaya_duty_action_kind_enum, ?)
                RETURNING id
                """, UUID.class, columns.get("organization_id"), columns.get("duty_id"), columns.get("run_id"),
                columns.get("action_values"), columns.get("reason"), columns.get("expectation"),
                columns.get("fingerprint"), columns.get("kind"), attempt);
    }
}
