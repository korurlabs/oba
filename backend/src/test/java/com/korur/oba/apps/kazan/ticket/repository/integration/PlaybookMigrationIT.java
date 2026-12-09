package com.korur.oba.apps.kazan.ticket.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Proves the constraints of V1_2_197 and V1_2_198 (playbooks, their runbook entries and the playbook links of
 * tickets and alert routes) on the schema the application runs on: the key sequence kind, the drill type value, the
 * entry table limits and keys, the per-type playbook check, the incident playbook check, the organization-scoped alert
 * route link and the delete rules.
 */
class PlaybookMigrationIT extends ObaIntegrationTest {

    /** Hypothesis, scope, allowed faults, abort conditions and rollback of a valid chaos experiment. */
    private static final String[] EXPERIMENT = {"hypothesis", "scope", "faults", "abort", "rollback"};
    private static final String[] NO_EXPERIMENT = new String[5];

    private UUID organizationId;
    private UUID userId;
    private UUID boardId;
    private UUID runbookId;
    private UUID playbookId;

    @BeforeEach
    void seed() {
        organizationId = insertOrganization();
        userId = insertUser();
        boardId = insertBoard(organizationId);
        runbookId = insertRunbook(organizationId, 1);
        playbookId = insertPlaybook(organizationId, 1);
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
    void drillTypeEnumGainsResponseExercise() {
        List<String> labels = jdbcTemplate.queryForList(
                "SELECT e.enumlabel FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'kazan_ticket_drill_type_enum' ORDER BY e.enumsortorder",
                String.class);

        assertEquals(List.of("PROCEDURE_TEST", "CHAOS_EXPERIMENT", "RESPONSE_EXERCISE"), labels);
    }

    @Test
    void playbookRunbookEntriesStoreAndReadInOrder() {
        UUID secondRunbookId = insertRunbook(organizationId, 2);
        insertEntry(playbookId, secondRunbookId, 1, "second");
        insertEntry(playbookId, runbookId, 0, "first");

        List<String> conditions = jdbcTemplate.queryForList(
                "SELECT condition FROM kazan.playbook_runbooks WHERE playbook_id = ? ORDER BY position",
                String.class, playbookId);

        assertEquals(List.of("first", "second"), conditions);
    }

    @Test
    void sameRunbookTwiceInOnePlaybookIsRefusedButAnotherPlaybookMayUseIt() {
        insertEntry(playbookId, runbookId, 0, "first");

        assertThrows(DataIntegrityViolationException.class, () -> insertEntry(playbookId, runbookId, 1, "again"));
        insertEntry(insertPlaybook(organizationId, 2), runbookId, 0, "elsewhere");
    }

    @Test
    void secondEntryAtTheSamePositionIsRefusedButPositionsAreCheckedAtCommit() {
        UUID secondRunbookId = insertRunbook(organizationId, 2);
        insertEntry(playbookId, runbookId, 0, "first");
        insertEntry(playbookId, secondRunbookId, 1, "second");

        assertThrows(DataIntegrityViolationException.class,
                () -> insertEntry(playbookId, insertRunbook(organizationId, 3), 0, "clash"));
        jdbcTemplate.update("UPDATE kazan.playbook_runbooks SET position = 1 - position WHERE playbook_id = ?", playbookId);

        String firstCondition = jdbcTemplate.queryForObject(
                "SELECT condition FROM kazan.playbook_runbooks WHERE playbook_id = ? AND position = 0",
                String.class, playbookId);
        assertEquals("second", firstCondition);
    }

    @Test
    void entryWithABlankOrTooLongConditionOrANegativePositionIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> insertEntry(playbookId, runbookId, 0, "  "));
        assertThrows(DataIntegrityViolationException.class, () -> insertEntry(playbookId, runbookId, -1, "when"));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertEntry(playbookId, runbookId, 0, "c".repeat(2001)));
        insertEntry(playbookId, runbookId, 0, "c".repeat(2000));
    }

    @Test
    void hardDeletingAPlaybookDeletesItsEntriesAndLeavesTheRunbook() {
        insertEntry(playbookId, runbookId, 0, "first");

        jdbcTemplate.update("DELETE FROM kazan.playbooks WHERE id = ?", playbookId);

        Integer entries = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.playbook_runbooks WHERE playbook_id = ?", Integer.class, playbookId);
        Integer runbooks = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.runbooks WHERE id = ?", Integer.class, runbookId);
        assertEquals(0, entries);
        assertEquals(1, runbooks);
    }

    @Test
    void runbookListedByAPlaybookCannotBeHardDeleted() {
        insertEntry(playbookId, runbookId, 0, "first");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update("DELETE FROM kazan.runbooks WHERE id = ?", runbookId));
    }

    @Test
    void playbookNumberAndKeyAreUniquePerOrganizationAndTitleIsNotBlank() {
        assertThrows(DataIntegrityViolationException.class, () -> insertPlaybook(organizationId, 1));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.playbooks (organization_id, number, key, title) VALUES (?, 5, 'KPBK-5', ' ')",
                organizationId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.playbooks (organization_id, number, key, title) VALUES (?, 0, 'KPBK-0', 'title')",
                organizationId));
        insertPlaybook(insertOrganization(), 1);
    }

    @Test
    void responseExerciseNeedsAPlaybookAndForbidsARunbook() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertDrill("RESPONSE_EXERCISE", null, null, NO_EXPERIMENT));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertDrill("RESPONSE_EXERCISE", runbookId, null, NO_EXPERIMENT));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertDrill("RESPONSE_EXERCISE", runbookId, playbookId, NO_EXPERIMENT));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertDrill("RESPONSE_EXERCISE", null, playbookId, EXPERIMENT));
        insertDrill("RESPONSE_EXERCISE", null, playbookId, NO_EXPERIMENT);
    }

    @Test
    void chaosExperimentTakesAPlaybookOptionallyAndNoRunbook() {
        insertDrill("CHAOS_EXPERIMENT", null, null, EXPERIMENT);
        insertDrill("CHAOS_EXPERIMENT", null, playbookId, EXPERIMENT);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertDrill("CHAOS_EXPERIMENT", runbookId, playbookId, EXPERIMENT));
    }

    @Test
    void procedureTestForbidsAPlaybook() {
        insertDrill("PROCEDURE_TEST", runbookId, null, NO_EXPERIMENT);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertDrill("PROCEDURE_TEST", runbookId, playbookId, NO_EXPERIMENT));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertDrill("PROCEDURE_TEST", null, playbookId, NO_EXPERIMENT));
    }

    @Test
    void playbookIsRefusedOnATicketWithoutADrillType() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted, drill_playbook_id)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, FALSE, ?)
                """, UUID.randomUUID(), "KEY-" + UUID.randomUUID(), boardId, userId, playbookId));
    }

    @Test
    void incidentPlaybookIsAllowedOnAnIncidentOnly() {
        insertTicketWithIncidentPlaybook("INCIDENT", playbookId);
        insertTicketWithIncidentPlaybook("INCIDENT", null);
        insertTicketWithIncidentPlaybook("FEATURE", null);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicketWithIncidentPlaybook("FEATURE", playbookId));
    }

    @Test
    void playbookUsedByATicketCannotBeHardDeleted() {
        insertDrill("RESPONSE_EXERCISE", null, playbookId, NO_EXPERIMENT);
        UUID incidentPlaybookId = insertPlaybook(organizationId, 2);
        insertTicketWithIncidentPlaybook("INCIDENT", incidentPlaybookId);

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update("DELETE FROM kazan.playbooks WHERE id = ?", playbookId));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update("DELETE FROM kazan.playbooks WHERE id = ?", incidentPlaybookId));
    }

    @Test
    void alertRoutePlaybookMustBelongToTheRoutesOrganization() {
        UUID otherOrganizationId = insertOrganization();
        UUID otherPlaybookId = insertPlaybook(otherOrganizationId, 1);
        UUID routeId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.alert_routes (id, system_key, board_id, organization_id)
                VALUES (?, 'route', ?, ?)
                """, routeId, boardId, organizationId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "UPDATE kazan.alert_routes SET playbook_id = ? WHERE id = ?", otherPlaybookId, routeId));
        jdbcTemplate.update("UPDATE kazan.alert_routes SET playbook_id = ? WHERE id = ?", playbookId, routeId);
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update("DELETE FROM kazan.playbooks WHERE id = ?", playbookId));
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

    private UUID insertBoard(UUID organization) {
        UUID id = UUID.randomUUID();
        String prefix = "T" + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "board " + prefix, prefix, "board-" + id, organization);
        return id;
    }

    private UUID insertRunbook(UUID organization, int number) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.runbooks (id, organization_id, number, key, title)
                VALUES (?, ?, ?, ?, 'runbook')
                """, id, organization, number, "KRBK-" + number);
        return id;
    }

    private UUID insertPlaybook(UUID organization, int number) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.playbooks (id, organization_id, number, key, title)
                VALUES (?, ?, ?, ?, 'playbook')
                """, id, organization, number, "KPBK-" + number);
        return id;
    }

    private void insertEntry(UUID playbook, UUID runbook, int position, String condition) {
        jdbcTemplate.update("""
                INSERT INTO kazan.playbook_runbooks (playbook_id, runbook_id, position, condition)
                VALUES (?, ?, ?, ?)
                """, playbook, runbook, position, condition);
    }

    private UUID insertDrill(String drillType, UUID drillRunbookId, UUID drillPlaybookId, String[] experiment) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted,
                                           drill_type, drill_runbook_id, drill_playbook_id, drill_hypothesis, drill_scope,
                                           drill_allowed_faults, drill_abort_conditions, drill_rollback)
                VALUES (?, 'ticket', ?, 'DRILL'::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, FALSE, ?::kazan_ticket_drill_type_enum, ?, ?, ?, ?, ?, ?, ?)
                """, id, "KEY-" + id, boardId, userId, drillType, drillRunbookId, drillPlaybookId,
                experiment[0], experiment[1], experiment[2], experiment[3], experiment[4]);
        return id;
    }

    private UUID insertTicketWithIncidentPlaybook(String type, UUID incidentPlaybookId) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted, incident_playbook_id)
                VALUES (?, 'ticket', ?, ?::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, FALSE, ?)
                """, id, "KEY-" + id, type, boardId, userId, incidentPlaybookId);
        return id;
    }
}
