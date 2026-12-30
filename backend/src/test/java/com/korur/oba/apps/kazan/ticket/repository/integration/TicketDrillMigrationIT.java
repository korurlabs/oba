package com.korur.oba.apps.kazan.ticket.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Proves the constraints of V1_2_195 and V1_2_196 (runbooks, their steps and the drill fields of a ticket) on the
 * schema the application runs on: the runbook step table, the DRILL ticket check, the per-type runbook check, the
 * chaos experiment columns and checks, the drill type values, the absence of the drill join tables, the one live
 * successor per ticket, and the runbook foreign keys.
 */
class TicketDrillMigrationIT extends ObaIntegrationTest {

    /** Hypothesis, scope, allowed faults, abort conditions and rollback of a valid chaos experiment. */
    private static final String[] EXPERIMENT = {"hypothesis", "scope", "faults", "abort", "rollback"};

    private UUID organizationId;
    private UUID userId;
    private UUID runbookId;
    private UUID boardId;

    @BeforeEach
    void seed() {
        organizationId = insertOrganization();
        userId = insertUser();
        runbookId = insertRunbook(organizationId, 1);
        boardId = insertBoard(organizationId);
    }

    @Test
    void runbookKeySequenceRowCanBeStored() {
        jdbcTemplate.update(
                "INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter) VALUES (?, 'RUNBOOK'::shrine_key_sequence_kind_enum, 'KRBK', 1)",
                organizationId);

        String prefix = jdbcTemplate.queryForObject(
                "SELECT prefix FROM shrine.key_sequences WHERE organization_id = ? AND kind = 'RUNBOOK'::shrine_key_sequence_kind_enum",
                String.class, organizationId);

        assertEquals("KRBK", prefix);
    }

    @Test
    void drillHasNoTableNoAgentRunKindAndNoKeySequenceKind() {
        Integer tables = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'kazan' AND table_name = 'drills'",
                Integer.class);
        Integer runKinds = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'skills_agent_run_kind_enum' AND e.enumlabel = 'DRILL'",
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
    void runbookStepsAreRowsNotAColumn() {
        Integer stepsColumns = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'kazan' AND table_name = 'runbooks' AND column_name = 'steps'",
                Integer.class);
        insertStep(runbookId, 0, "first", null);
        insertStep(runbookId, 1, "second", "echo ok");

        Integer steps = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.runbook_steps WHERE runbook_id = ?", Integer.class, runbookId);

        assertEquals(0, stepsColumns);
        assertEquals(2, steps);
    }

    @Test
    void secondStepAtTheSamePositionOfARunbookIsRefused() {
        UUID otherRunbookId = insertRunbook(organizationId, 2);
        insertStep(runbookId, 0, "first", null);
        insertStep(otherRunbookId, 0, "first", null);

        assertThrows(DataIntegrityViolationException.class, () -> insertStep(runbookId, 0, "again", null));
    }

    @Test
    void stepPositionsAreCheckedAtCommitSoStepsCanTradePlaces() {
        insertStep(runbookId, 0, "first", null);
        insertStep(runbookId, 1, "second", null);

        jdbcTemplate.update("UPDATE kazan.runbook_steps SET position = 1 - position WHERE runbook_id = ?", runbookId);

        String firstTitle = jdbcTemplate.queryForObject(
                "SELECT title FROM kazan.runbook_steps WHERE runbook_id = ? AND position = 0", String.class, runbookId);
        assertEquals("second", firstTitle);
    }

    @Test
    void stepWithABlankTextOrANegativePositionIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> insertStep(runbookId, 0, "  ", null));
        assertThrows(DataIntegrityViolationException.class, () -> insertStep(runbookId, 0, "title", "  "));
        assertThrows(DataIntegrityViolationException.class, () -> insertStep(runbookId, -1, "title", null));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.runbook_steps (runbook_id, position, title, instructions, expected_outcome) VALUES (?, 0, 'title', ' ', 'expected')",
                runbookId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO kazan.runbook_steps (runbook_id, position, title, instructions, expected_outcome) VALUES (?, 0, 'title', 'instructions', '')",
                runbookId));
    }

    @Test
    void hardDeletingARunbookDeletesItsSteps() {
        UUID unusedRunbookId = insertRunbook(organizationId, 2);
        insertStep(unusedRunbookId, 0, "first", null);

        jdbcTemplate.update("DELETE FROM kazan.runbooks WHERE id = ?", unusedRunbookId);

        Integer steps = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.runbook_steps WHERE runbook_id = ?", Integer.class, unusedRunbookId);
        assertEquals(0, steps);
    }

    @Test
    void drillTicketNeedsItsDrillTypeAndRunbook() {
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", null, null, null, null, false));
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", "PROCEDURE_TEST", null, null, null, false));
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("DRILL", null, runbookId, null, null, false));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", "PROCEDURE_TEST", runbookId, null, null, false));
        insertTicket("DRILL", "PROCEDURE_TEST", runbookId, null, null, false);
        insertTicket("FEATURE", null, null, null, null, false);
    }

    @Test
    void intervalAndPreviousTicketBelongToDrillTicketsOnly() {
        UUID previousId = insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, null, false);

        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("FEATURE", null, null, 3, null, false));
        assertThrows(DataIntegrityViolationException.class, () -> insertTicket("FEATURE", null, null, null, previousId, false));
    }

    @Test
    void drillIntervalOutsideOneToThirtySixMonthsIsRefused() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 0, null, false));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 37, null, false));
        insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 1, null, false);
        insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 36, null, false);
    }

    @Test
    void secondLiveSuccessorOfOneTicketIsRefused() {
        UUID previousId = insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, null, false);
        insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, previousId, false);

        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, previousId, false));
    }

    @Test
    void deletedSuccessorAllowsANewOne() {
        UUID previousId = insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, null, false);
        insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, previousId, true);

        insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, previousId, false);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.tickets WHERE drill_previous_ticket_id = ?", Integer.class, previousId);
        assertEquals(2, count);
    }

    @Test
    void hardDeletingAPreviousTicketClearsTheLinkOfItsSuccessor() {
        UUID previousId = insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, null, false);
        UUID successorId = insertTicket("DRILL", "PROCEDURE_TEST", runbookId, 3, previousId, false);

        jdbcTemplate.update("DELETE FROM kazan.tickets WHERE id = ?", previousId);

        UUID link = jdbcTemplate.queryForObject(
                "SELECT drill_previous_ticket_id FROM kazan.tickets WHERE id = ?", UUID.class, successorId);
        assertNull(link);
    }

    @Test
    void runbookUsedByADrillTicketCannotBeHardDeleted() {
        insertTicket("DRILL", "PROCEDURE_TEST", runbookId, null, null, false);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "DELETE FROM kazan.runbooks WHERE id = ?", runbookId));
    }

    @Test
    void drillJoinTablesDoNotExistAndTheTicketControlColumnServesDrills() {
        Integer joinTables = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'kazan' AND table_name IN ('ticket_risks', 'ticket_controls')",
                Integer.class);
        Integer controlColumns = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'kazan' AND table_name = 'tickets' AND column_name = 'control_id'",
                Integer.class);

        assertEquals(0, joinTables);
        assertEquals(1, controlColumns);
    }

    @Test
    void drillTypeEnumHoldsExactlyProcedureTestChaosExperimentAndResponseExercise() {
        List<String> labels = jdbcTemplate.queryForList(
                "SELECT e.enumlabel FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'kazan_ticket_drill_type_enum' ORDER BY e.enumsortorder",
                String.class);

        assertEquals(List.of("PROCEDURE_TEST", "CHAOS_EXPERIMENT", "RESPONSE_EXERCISE"), labels);
    }

    @Test
    void oldDrillTypeValuesAreRefused() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "BACKUP_RESTORE", null, null, null, false));
    }

    @Test
    void runbookCheckRefusesAProcedureTestWithoutARunbookAndAChaosRowWithOne() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("DRILL", "PROCEDURE_TEST", null, null, null, false));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertExperimentTicket("DRILL", "CHAOS_EXPERIMENT", runbookId, EXPERIMENT));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertTicket("FEATURE", null, runbookId, null, null, false));
    }

    @Test
    void chaosExperimentNeedsAllFiveFieldsAndStoresThem() {
        UUID id = insertExperimentTicket("DRILL", "CHAOS_EXPERIMENT", null, EXPERIMENT);

        String hypothesis = jdbcTemplate.queryForObject(
                "SELECT drill_hypothesis FROM kazan.tickets WHERE id = ?", String.class, id);
        assertEquals("hypothesis", hypothesis);
        for (int missing = 0; missing < EXPERIMENT.length; missing++) {
            String[] fields = EXPERIMENT.clone();
            fields[missing] = null;
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertExperimentTicket("DRILL", "CHAOS_EXPERIMENT", null, fields),
                    "a chaos row with field " + missing + " null must be refused");
        }
    }

    @Test
    void experimentFieldsAreRefusedOnProcedureTestAndOnOtherTickets() {
        for (int set = 0; set < EXPERIMENT.length; set++) {
            String[] fields = new String[EXPERIMENT.length];
            fields[set] = "value";
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertExperimentTicket("DRILL", "PROCEDURE_TEST", runbookId, fields),
                    "a PROCEDURE_TEST row with field " + set + " set must be refused");
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertExperimentTicket("FEATURE", null, null, fields),
                    "a FEATURE row with field " + set + " set must be refused");
        }
    }

    @Test
    void everyExperimentFieldRefusesABlankValue() {
        for (int blank = 0; blank < EXPERIMENT.length; blank++) {
            String[] fields = EXPERIMENT.clone();
            fields[blank] = "  ";
            assertThrows(DataIntegrityViolationException.class,
                    () -> insertExperimentTicket("DRILL", "CHAOS_EXPERIMENT", null, fields),
                    "a blank field " + blank + " must be refused");
        }
    }

    @Test
    void experimentFieldLengthsFollowTheColumns() {
        String[] atLimit = {"h".repeat(2000), "s".repeat(5000), "f".repeat(2000), "a".repeat(2000), "r".repeat(5000)};
        insertExperimentTicket("DRILL", "CHAOS_EXPERIMENT", null, atLimit);

        String[] overLimit = atLimit.clone();
        overLimit[1] = "s".repeat(5001);
        assertThrows(DataIntegrityViolationException.class,
                () -> insertExperimentTicket("DRILL", "CHAOS_EXPERIMENT", null, overLimit));
    }

    @Test
    void outcomeFieldsAreStoredOnADrillAndRefusedOnAnotherTicket() {
        UUID drillId = insertExperimentTicket("DRILL", "CHAOS_EXPERIMENT", null,
                new String[]{"h", "s", "f", "a", "r"});
        String write = "UPDATE kazan.tickets SET drill_scenario = ?, drill_success_criteria = ?, "
                + "drill_outcome = ?::kazan_ticket_drill_outcome_enum WHERE id = ?";
        assertEquals(1, jdbcTemplate.update(write, "Server deleted", "All rows are back", "PARTIALLY_PASSED", drillId));

        UUID bugId = insertTicket("BUG", null, null, null, null, false);
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(write, "x", null, null, bugId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(write, null, "x", null, bugId));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(write, null, null, "FAILED", bugId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(write, " ", null, null, drillId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(write, null, " ", null, drillId));
    }

    @Test
    void vulnerabilityRunbookOfAnotherOrganizationIsRefused() {
        UUID otherOrganizationId = insertOrganization();
        UUID otherRunbookId = insertRunbook(otherOrganizationId, 1);
        UUID vulnerabilityId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.vulnerabilities (id, organization_id, number, key, title, impact_score)
                VALUES (?, ?, 1, 'KVLN-01', 't', 1.0)
                """, vulnerabilityId, organizationId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "UPDATE kazan.vulnerabilities SET runbook_id = ? WHERE id = ?", otherRunbookId, vulnerabilityId));
        jdbcTemplate.update("UPDATE kazan.vulnerabilities SET runbook_id = ? WHERE id = ?", runbookId, vulnerabilityId);
    }

    @Test
    void runbookUsedByAVulnerabilityCannotBeHardDeleted() {
        jdbcTemplate.update("""
                INSERT INTO kazan.vulnerabilities (id, organization_id, number, key, title, impact_score, runbook_id)
                VALUES (?, ?, 1, 'KVLN-01', 't', 1.0, ?)
                """, UUID.randomUUID(), organizationId, runbookId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "DELETE FROM kazan.runbooks WHERE id = ?", runbookId));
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

    private UUID insertRunbook(UUID organization, int number) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.runbooks (id, organization_id, number, key, title)
                VALUES (?, ?, ?, ?, 'runbook')
                """, id, organization, number, "KRBK-" + number);
        return id;
    }

    private void insertStep(UUID runbook, int position, String title, String command) {
        jdbcTemplate.update("""
                INSERT INTO kazan.runbook_steps (runbook_id, position, title, instructions, command, expected_outcome)
                VALUES (?, ?, ?, 'instructions', ?, 'expected')
                """, runbook, position, title, command);
    }

    private UUID insertBoard(UUID organization) {
        UUID id = UUID.randomUUID();
        String prefix = "T" + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "board " + prefix, prefix, "board-" + id, organization);
        return id;
    }

    private UUID insertTicket(String type, String drillType, UUID drillRunbookId, Integer intervalMonths,
                              UUID previousTicketId, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted,
                                           drill_type, drill_runbook_id, drill_interval_months, drill_previous_ticket_id)
                VALUES (?, 'ticket', ?, ?::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, ?, ?::kazan_ticket_drill_type_enum, ?, ?, ?)
                """, id, "KEY-" + id, type, boardId, userId, deleted, drillType, drillRunbookId, intervalMonths,
                previousTicketId);
        return id;
    }

    private UUID insertExperimentTicket(String type, String drillType, UUID drillRunbookId, String[] experiment) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id, deleted,
                                           drill_type, drill_runbook_id, drill_hypothesis, drill_scope,
                                           drill_allowed_faults, drill_abort_conditions, drill_rollback)
                VALUES (?, 'ticket', ?, ?::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?, FALSE, ?::kazan_ticket_drill_type_enum, ?, ?, ?, ?, ?, ?)
                """, id, "KEY-" + id, type, boardId, userId, drillType, drillRunbookId,
                experiment[0], experiment[1], experiment[2], experiment[3], experiment[4]);
        return id;
    }
}
