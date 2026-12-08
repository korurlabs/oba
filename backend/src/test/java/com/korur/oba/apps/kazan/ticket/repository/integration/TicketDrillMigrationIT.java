package com.korur.oba.apps.kazan.ticket.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Proves the constraints of V1_2_190 and V1_2_191 (playbooks and the drill fields of a ticket) on the schema the
 * application runs on: the DRILL ticket check, the drill field checks, the one live successor per ticket, the
 * ticket risk and control join tables, and the playbook foreign keys.
 */
class TicketDrillMigrationIT extends ObaIntegrationTest {

    private static final String STEPS = "[{\"title\":\"t\",\"instructions\":\"i\",\"expectedOutcome\":\"e\"}]";

    private UUID organizationId;
    private UUID userId;
    private UUID playbookId;
    private UUID boardId;

    @BeforeEach
    void seed() {
        organizationId = insertOrganization();
        userId = insertUser();
        playbookId = insertPlaybook(organizationId, 1, STEPS);
        boardId = insertBoard(organizationId);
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
    void drillHasNoTableNoAgentRunKindAndNoKeySequenceKind() {
        Integer tables = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'kazan' AND table_name = 'drills'",
                Integer.class);
        Integer runKinds = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'kaya_agent_run_kind_enum' AND e.enumlabel = 'DRILL'",
                Integer.class);
        Integer keyKinds = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'shrine_key_sequence_kind_enum' AND e.enumlabel = 'DRILL'",
                Integer.class);
        Integer drillIdColumns = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'kazan' AND table_name = 'tickets' AND column_name = 'drill_id'",
                Integer.class);

        assertEquals(0, tables);
        assertEquals(0, runKinds);
        assertEquals(0, keyKinds);
        assertEquals(0, drillIdColumns);
    }

    @Test
    void playbookWithoutStepsIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> insertPlaybook(organizationId, 2, "[]"));
    }

    @Test
    void drillTicketNeedsItsDrillTypeAndPlaybook() {
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", null, null, null, null, false));
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", "BACKUP_RESTORE", null, null, null, false));
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", null, playbookId, null, null, false));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", "BACKUP_RESTORE", playbookId, null, null, false));
        insertTicket("DRILL", "BACKUP_RESTORE", playbookId, null, null, false);
        insertTicket("FEATURE", null, null, null, null, false);
    }

    @Test
    void intervalAndPreviousTicketBelongToDrillTicketsOnly() {
        UUID previousId = insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, null, false);

        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("FEATURE", null, null, 3, null, false));
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("FEATURE", null, null, null, previousId, false));
    }

    @Test
    void drillIntervalOutsideOneToThirtySixMonthsIsRefused() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 0, null, false));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 37, null, false));
        insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 1, null, false);
        insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 36, null, false);
    }

    @Test
    void secondLiveSuccessorOfOneTicketIsRefused() {
        UUID previousId = insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, null, false);
        insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, previousId, false);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, previousId, false));
    }

    @Test
    void deletedSuccessorAllowsANewOne() {
        UUID previousId = insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, null, false);
        insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, previousId, true);

        insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, previousId, false);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.tickets WHERE drill_previous_ticket_id = ?", Integer.class, previousId);
        assertEquals(2, count);
    }

    @Test
    void hardDeletingAPreviousTicketClearsTheLinkOfItsSuccessor() {
        UUID previousId = insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, null, false);
        UUID successorId = insertTicket("DRILL", "BACKUP_RESTORE", playbookId, 3, previousId, false);

        jdbcTemplate.update("DELETE FROM kazan.tickets WHERE id = ?", previousId);

        UUID link = jdbcTemplate.queryForObject(
                "SELECT drill_previous_ticket_id FROM kazan.tickets WHERE id = ?", UUID.class, successorId);
        assertNull(link);
    }

    @Test
    void playbookUsedByADrillTicketCannotBeHardDeleted() {
        insertTicket("DRILL", "BACKUP_RESTORE", playbookId, null, null, false);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "DELETE FROM kazan.playbooks WHERE id = ?", playbookId));
    }

    @Test
    void ticketRiskLinksAreUniqueAndGoWithTheTicket() {
        UUID ticketId = insertTicket("DRILL", "BACKUP_RESTORE", playbookId, null, null, false);
        UUID riskId = insertRisk(organizationId, 1);
        jdbcTemplate.update("INSERT INTO kazan.ticket_risks (ticket_id, risk_id) VALUES (?, ?)", ticketId, riskId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.ticket_risks (ticket_id, risk_id) VALUES (?, ?)", ticketId, riskId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.ticket_risks (ticket_id, risk_id) VALUES (?, ?)", ticketId, UUID.randomUUID()));

        jdbcTemplate.update("DELETE FROM kazan.tickets WHERE id = ?", ticketId);
        Integer links = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.ticket_risks WHERE risk_id = ?", Integer.class, riskId);
        assertEquals(0, links);
    }

    @Test
    void ticketControlLinksAreUniqueAndGoWithTheControl() {
        UUID ticketId = insertTicket("DRILL", "BACKUP_RESTORE", playbookId, null, null, false);
        UUID controlId = insertControl(organizationId, 1);
        jdbcTemplate.update("INSERT INTO kazan.ticket_controls (ticket_id, control_id) VALUES (?, ?)", ticketId, controlId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.ticket_controls (ticket_id, control_id) VALUES (?, ?)", ticketId, controlId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.ticket_controls (ticket_id, control_id) VALUES (?, ?)", UUID.randomUUID(), controlId));

        jdbcTemplate.update("DELETE FROM kazan.compliance_controls WHERE id = ?", controlId);
        Integer links = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.ticket_controls WHERE ticket_id = ?", Integer.class, ticketId);
        assertEquals(0, links);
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
    void playbookUsedByAVulnerabilityCannotBeHardDeleted() {
        jdbcTemplate.update("""
                INSERT INTO kazan.vulnerabilities (id, organization_id, number, key, title, impact_score, playbook_id)
                VALUES (?, ?, 1, 'KVLN-01', 't', 1.0, ?)
                """, UUID.randomUUID(), organizationId, playbookId);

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

    private UUID insertControl(UUID organization, int number) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.compliance_controls (id, organization_id, number, key, name, expected, weight)
                VALUES (?, ?, ?, ?, 'control', 'expected', 5)
                """, id, organization, number, "KCTL-" + number);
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

    private UUID insertBoard(UUID organization) {
        UUID id = UUID.randomUUID();
        String prefix = "T" + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "board " + prefix, prefix, "board-" + id, organization);
        return id;
    }

    private UUID insertTicket(String type, String drillType, UUID drillPlaybookId, Integer intervalMonths,
                              UUID previousTicketId, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted,
                                           drill_type, drill_playbook_id, drill_interval_months, drill_previous_ticket_id)
                VALUES (?, 'ticket', ?, ?::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, ?, ?::kazan_ticket_drill_type_enum, ?, ?, ?)
                """, id, "KEY-" + id, type, boardId, userId, deleted, drillType, drillPlaybookId, intervalMonths,
                previousTicketId);
        return id;
    }
}
