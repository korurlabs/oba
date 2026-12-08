package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Proves the constraints of V1_2_176 and V1_2_177 (playbooks, drills and drill runs) on the schema the
 * application runs on: the checks on the JSONB lists, the one RUNNING run per drill, the organization
 * scope of the composite foreign keys, the evidence type check with DRILL_RUN and the agent run check.
 */
class ComplianceDrillMigrationIT extends ObaIntegrationTest {

    private static final String STEPS = "[{\"title\":\"t\",\"instructions\":\"i\",\"expectedOutcome\":\"e\"}]";
    private static final String OBJECTIVES = "[{\"description\":\"d\"}]";

    private UUID organizationId;
    private UUID userId;
    private UUID riskId;
    private UUID playbookId;
    private UUID drillId;

    @BeforeEach
    void seed() {
        organizationId = insertOrganization();
        userId = insertUser();
        riskId = insertRisk(organizationId, 1);
        playbookId = insertPlaybook(organizationId, 1, STEPS);
        drillId = insertDrill(organizationId, 1, riskId, playbookId);
    }

    @Test
    void settingsGetTheDrillPrefixesAndCounters() {
        jdbcTemplate.update("INSERT INTO kazan.compliance_settings (organization_id) VALUES (?)", organizationId);

        String playbookPrefix = jdbcTemplate.queryForObject(
                "SELECT playbook_key_prefix FROM kazan.compliance_settings WHERE organization_id = ?",
                String.class, organizationId);
        String drillPrefix = jdbcTemplate.queryForObject(
                "SELECT drill_key_prefix FROM kazan.compliance_settings WHERE organization_id = ?",
                String.class, organizationId);

        assertEquals("KPBK", playbookPrefix);
        assertEquals("KDRL", drillPrefix);
    }

    @Test
    void playbookWithoutStepsIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> insertPlaybook(organizationId, 2, "[]"));
    }

    @Test
    void drillWithoutObjectivesIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(drillSql(),
                UUID.randomUUID(), organizationId, 2, "KDRL-02", riskId, playbookId, "[]", userId, userId));
    }

    @Test
    void drillIntervalOutsideOneToThirtySixMonthsIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "UPDATE kazan.compliance_drills SET interval_months = 37 WHERE id = ?", drillId));
    }

    @Test
    void drillOfAnotherOrganizationsRiskIsRefused() {
        UUID otherOrganizationId = insertOrganization();
        UUID otherRiskId = insertRisk(otherOrganizationId, 1);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(drillSql(),
                UUID.randomUUID(), organizationId, 2, "KDRL-02", otherRiskId, playbookId, OBJECTIVES, userId, userId));
    }

    @Test
    void secondRunningRunOfOneDrillIsRefused() {
        insertRunningRun();

        assertThrows(DataIntegrityViolationException.class, this::insertRunningRun);
    }

    @Test
    void finalRunAllowsANewRunningRun() {
        UUID runId = insertRunningRun();
        jdbcTemplate.update("UPDATE kazan.compliance_drill_runs SET status = 'COMPLETED'::kazan_compliance_drill_run_status_enum, "
                + "ended_at = now() + interval '1 minute' WHERE id = ?", runId);

        insertRunningRun();

        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.compliance_drill_runs WHERE drill_id = ?", Integer.class, drillId);
        assertEquals(2, count);
    }

    @Test
    void runningRunWithAnEndTimeIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO kazan.compliance_drill_runs (organization_id, drill_id, status, steps, results, started_at, ended_at)
                VALUES (?, ?, 'RUNNING'::kazan_compliance_drill_run_status_enum, '[]'::jsonb, '[]'::jsonb, now(), now())
                """, organizationId, drillId));
    }

    @Test
    void finalRunWithoutAnEndTimeIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO kazan.compliance_drill_runs (organization_id, drill_id, status, steps, results, started_at)
                VALUES (?, ?, 'FAILED'::kazan_compliance_drill_run_status_enum, '[]'::jsonb, '[]'::jsonb, now())
                """, organizationId, drillId));
    }

    @Test
    void drillRunEvidenceNeedsExactlyItsRun() {
        UUID runId = insertRunningRun();

        assertThrows(DataIntegrityViolationException.class, () -> insertEvidence(3, null));
        insertEvidence(1, runId);
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type, drill_run_id, collected_at)
                VALUES (?, 2, 'KEVD-02', 't', 'FILE'::kazan_compliance_evidence_type_enum, ?, CURRENT_DATE)
                """, organizationId, runId));
    }

    @Test
    void agentRunOfKindDrillMustKeepItsDrillRunWhileLive() {
        UUID runId = insertRunningRun();

        assertThrows(DataIntegrityViolationException.class, () -> insertAgentRun(null));
        insertAgentRun(runId);
        assertThrows(DataIntegrityViolationException.class, () -> insertAgentRun(runId));
    }

    @Test
    void vulnerabilityPlaybookOfAnotherOrganizationIsRefused() {
        UUID otherOrganizationId = insertOrganization();
        UUID otherPlaybookId = insertPlaybook(otherOrganizationId, 1, STEPS);
        UUID vulnerabilityId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.vulnerabilities (id, organization_id, number, key, title, impact_score)
                VALUES (?, ?, 1, 'KVLN-01', 't', 1.0)
                """, vulnerabilityId, organizationId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "UPDATE kazan.vulnerabilities SET playbook_id = ? WHERE id = ?", otherPlaybookId, vulnerabilityId));
        jdbcTemplate.update("UPDATE kazan.vulnerabilities SET playbook_id = ? WHERE id = ?", playbookId, vulnerabilityId);
    }

    @Test
    void referencedPlaybookCannotBeHardDeleted() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "DELETE FROM kazan.compliance_playbooks WHERE id = ?", playbookId));
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        return id;
    }

    private UUID insertRisk(UUID organization, int number) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.compliance_risks (id, organization_id, number, key, title, owner_role, likelihood, impact,
                                                    treatment, status, approval)
                VALUES (?, ?, ?, ?, 'risk', 'CTO', 2, 3,
                        'REDUCTION'::kazan_compliance_risk_treatment_enum,
                        'OPEN'::kazan_compliance_risk_status_enum,
                        'DRAFT'::kazan_compliance_risk_approval_enum)
                """, id, organization, number, "KRSK-" + number);
        return id;
    }

    private UUID insertPlaybook(UUID organization, int number, String steps) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.compliance_playbooks (id, organization_id, number, key, title, steps)
                VALUES (?, ?, ?, ?, 'playbook', ?::jsonb)
                """, id, organization, number, "KPBK-" + number, steps);
        return id;
    }

    private String drillSql() {
        return """
                INSERT INTO kazan.compliance_drills (id, organization_id, number, key, title, type, scenario, risk_id,
                                                     playbook_id, objectives, assignee_id, reviewer_id)
                VALUES (?, ?, ?, ?, 'drill', 'BACKUP_RESTORE'::kazan_compliance_drill_type_enum, 'scenario', ?, ?,
                        ?::jsonb, ?, ?)
                """;
    }

    private UUID insertDrill(UUID organization, int number, UUID risk, UUID playbook) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(drillSql(), id, organization, number, "KDRL-0" + number, risk, playbook, OBJECTIVES, userId, userId);
        return id;
    }

    private UUID insertRunningRun() {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.compliance_drill_runs (id, organization_id, drill_id, assignee_id, reviewer_id, status,
                                                         steps, results, started_at)
                VALUES (?, ?, ?, ?, ?, 'RUNNING'::kazan_compliance_drill_run_status_enum, ?::jsonb, '[]'::jsonb, now())
                """, id, organizationId, drillId, userId, userId, STEPS);
        return id;
    }

    private void insertEvidence(int number, UUID drillRunId) {
        jdbcTemplate.update("""
                INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type, drill_run_id, collected_at)
                VALUES (?, ?, ?, 't', 'DRILL_RUN'::kazan_compliance_evidence_type_enum, ?, CURRENT_DATE)
                """, organizationId, number, "KEVD-0" + number, drillRunId);
    }

    private void insertAgentRun(UUID drillRunId) {
        jdbcTemplate.update("""
                INSERT INTO kaya.agent_runs (kind, state, organization_id, agent_user_id, agent_owner_user_id, drill_run_id)
                VALUES ('DRILL'::kaya_agent_run_kind_enum, 'QUEUED'::kaya_agent_run_state_enum, ?, ?, ?, ?)
                """, organizationId, userId, userId, drillRunId);
    }
}
