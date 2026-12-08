package com.korur.oba.apps.kazan.drill.repository.integration;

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
 * Proves the constraints of V1_2_186 and V1_2_187 (playbooks, drills and drill tickets) on the schema the
 * application runs on: the checks on the JSONB lists, the organization scope of the composite foreign keys
 * (risk, playbook, board), the DRILL ticket type check and the one open ticket per drill.
 */
class DrillMigrationIT extends ObaIntegrationTest {

    private static final String STEPS = "[{\"title\":\"t\",\"instructions\":\"i\",\"expectedOutcome\":\"e\"}]";
    private static final String OBJECTIVES = "[{\"description\":\"d\"}]";

    private UUID organizationId;
    private UUID userId;
    private UUID riskId;
    private UUID playbookId;
    private UUID boardId;
    private UUID drillId;

    @BeforeEach
    void seed() {
        organizationId = insertOrganization();
        userId = insertUser();
        riskId = insertRisk(organizationId, 1);
        playbookId = insertPlaybook(organizationId, 1, STEPS);
        boardId = insertBoard(organizationId);
        drillId = insertDrill(organizationId, riskId, playbookId);
    }

    @Test
    void playbookKeySequenceRowCanBeStored() {
        jdbcTemplate.update(
                "INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter) VALUES (?, 'PLAYBOOK'::shrine_key_sequence_kind_enum, 'KPBK', 1)",
                organizationId);

        String prefix = jdbcTemplate.queryForObject(
                "SELECT prefix FROM shrine.key_sequences WHERE organization_id = ? AND kind = 'PLAYBOOK'::shrine_key_sequence_kind_enum",
                String.class, organizationId);

        assertEquals("KPBK", prefix);
    }

    @Test
    void drillHasNoKeyColumnsAndNoKeySequenceKind() {
        Integer columns = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'kazan' AND table_name = 'drills' AND column_name IN ('number', 'key')",
                Integer.class);
        Integer kinds = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'shrine_key_sequence_kind_enum' AND e.enumlabel = 'DRILL'",
                Integer.class);

        assertEquals(0, columns);
        assertEquals(0, kinds);
    }

    @Test
    void playbookWithoutStepsIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> insertPlaybook(organizationId, 2, "[]"));
    }

    @Test
    void drillWithoutObjectivesIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(drillSql(),
                UUID.randomUUID(), organizationId, riskId, playbookId, "[]", userId, userId, boardId));
    }

    @Test
    void drillIntervalOutsideOneToThirtySixMonthsIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "UPDATE kazan.drills SET interval_months = 37 WHERE id = ?", drillId));
    }

    @Test
    void drillOfAnotherOrganizationsRiskIsRefused() {
        UUID otherOrganizationId = insertOrganization();
        UUID otherRiskId = insertRisk(otherOrganizationId, 1);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(drillSql(),
                UUID.randomUUID(), organizationId, otherRiskId, playbookId, OBJECTIVES, userId, userId, boardId));
    }

    @Test
    void drillOfAnotherOrganizationsBoardIsRefused() {
        UUID otherBoardId = insertBoard(insertOrganization());

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "UPDATE kazan.drills SET board_id = ? WHERE id = ?", otherBoardId, drillId));
    }

    @Test
    void drillTicketNeedsItsDrill() {
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", null, false, "TODO"));
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("FEATURE", drillId, false, "TODO"));
        insertTicket("DRILL", drillId, false, "TODO");
    }

    @Test
    void secondOpenTicketOfOneDrillIsRefused() {
        insertTicket("DRILL", drillId, false, "TODO");

        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", drillId, false, "IN_PROGRESS"));
    }

    @Test
    void doneOrDeletedTicketAllowsANewOpenTicket() {
        insertTicket("DRILL", drillId, false, "DONE");
        insertTicket("DRILL", drillId, true, "TODO");

        insertTicket("DRILL", drillId, false, "TODO");

        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.tickets WHERE drill_id = ?", Integer.class, drillId);
        assertEquals(3, count);
    }

    @Test
    void drillWithTicketsCannotBeHardDeleted() {
        insertTicket("DRILL", drillId, false, "DONE");

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "DELETE FROM kazan.drills WHERE id = ?", drillId));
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
                "DELETE FROM kazan.playbooks WHERE id = ?", playbookId));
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
                INSERT INTO kazan.playbooks (id, organization_id, number, key, title, steps)
                VALUES (?, ?, ?, ?, 'playbook', ?::jsonb)
                """, id, organization, number, "KPBK-" + number, steps);
        return id;
    }

    private String drillSql() {
        return """
                INSERT INTO kazan.drills (id, organization_id, title, type, scenario, risk_id,
                                                     playbook_id, objectives, assignee_id, reviewer_id, board_id)
                VALUES (?, ?, 'drill', 'BACKUP_RESTORE'::kazan_drill_type_enum, 'scenario', ?, ?,
                        ?::jsonb, ?, ?, ?)
                """;
    }

    private UUID insertDrill(UUID organization, UUID risk, UUID playbook) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(drillSql(), id, organization, risk, playbook, OBJECTIVES, userId, userId, boardId);
        return id;
    }

    private UUID insertBoard(UUID organization) {
        UUID id = UUID.randomUUID();
        String prefix = "T" + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "board " + prefix, prefix, "board-" + id, organization);
        return id;
    }

    private void insertTicket(String type, UUID ticketDrillId, boolean deleted, String status) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted, drill_id)
                VALUES (?, 'ticket', ?, ?::kazan_ticket_type_enum, ?::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, ?, ?)
                """, id, "KEY-" + id, type, status, boardId, userId, deleted, ticketDrillId);
    }
}
