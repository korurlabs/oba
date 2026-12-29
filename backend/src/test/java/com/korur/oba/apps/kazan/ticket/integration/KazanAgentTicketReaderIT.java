package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.dto.AgentTicketOrigin;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the ticket reads of agent work against Kazan's tables on the Flyway-migrated database, through the bean
 * agent work gets, {@link com.korur.oba.apps.kazan.ticket.helper.KazanAgentTicketReader}.
 *
 * Every read is scoped by organization, so a ticket of another organization reads as unknown; only the batch read
 * still names a deleted ticket, and the agents of a ticket leave out people and agents of another organization.
 * Each test creates its own organizations, users, boards and tickets with random ids and removes them in the cleanup.
 */
class KazanAgentTicketReaderIT extends ObaIntegrationTest {

    @Autowired
    private AgentTicketReader agentTicketReader;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> boardIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    private UUID organization;
    private UUID otherOrganization;
    private UUID board;
    private UUID creator;

    @BeforeEach
    void setUp() {
        organization = organization();
        otherOrganization = organization();
        board = board(organization);
        creator = person();
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : boardIds) {
            jdbc.update("DELETE FROM kazan.ticket_assignees WHERE ticket_id IN "
                    + "(SELECT id FROM kazan.tickets WHERE board_id = ?)", id);
            jdbc.update("DELETE FROM kazan.tickets WHERE board_id = ?", id);
            jdbc.update("DELETE FROM kazan.boards WHERE id = ?", id);
        }
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", id);
        }
        for (UUID id : organizationIds) {
            // A playbook holds its runbooks, so the join rows go before the organization takes its runbooks.
            jdbc.update("DELETE FROM kazan.playbook_runbooks WHERE playbook_id IN "
                    + "(SELECT id FROM kazan.playbooks WHERE organization_id = ?)", id);
            jdbc.update("DELETE FROM kazan.playbooks WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
    }

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) "
                + "VALUES (?, 'itest organization', 'ACTIVE'::shrine_organization_status_enum)", id);
        organizationIds.add(id);
        return id;
    }

    private UUID board(UUID boardOrganization) {
        UUID id = UUID.randomUUID();
        String prefix = "T" + id.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                id, "board " + prefix, prefix, "board-" + id, boardOrganization);
        boardIds.add(id);
        return id;
    }

    private UUID person() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        userIds.add(id);
        return id;
    }

    private UUID agent(UUID agentOrganization) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id)
                VALUES (?, ?, ?, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?)
                """, id, id + "@example.test", "agent " + id, agentOrganization);
        userIds.add(id);
        return id;
    }

    private UUID ticket(UUID ticketBoard, String status, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, description, key, type, status, mission_rank, board_id,
                                           created_by_id, deleted)
                VALUES (?, 'Export the invoices', 'As CSV', ?, 'FEATURE'::kazan_ticket_type_enum,
                        ?::kazan_ticket_status_enum, 'M'::kazan_mission_rank_enum, ?, ?, ?)
                """, id, "KEY-" + id, status, ticketBoard, creator, deleted);
        return id;
    }

    private UUID drillTicket(UUID ticketBoard, UUID ticketOrganization) {
        UUID runbook = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.runbooks (id, organization_id, number, key, title) "
                + "VALUES (?, ?, 1, 'KRBK-01', 'Backup restore')", runbook, ticketOrganization);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, description, key, type, status, mission_rank, board_id,
                                           created_by_id, deleted, drill_type, drill_runbook_id)
                VALUES (?, 'Restore the backup', 'Drill', ?, 'DRILL'::kazan_ticket_type_enum,
                        'TODO'::kazan_ticket_status_enum, 'M'::kazan_mission_rank_enum, ?, ?, FALSE,
                        'PROCEDURE_TEST'::kazan_ticket_drill_type_enum, ?)
                """, id, "KEY-" + id, ticketBoard, creator, runbook);
        return id;
    }

    private UUID runbook(UUID runbookOrganization, int number, String key, String title) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.runbooks (id, organization_id, number, key, title) VALUES (?, ?, ?, ?, ?)",
                id, runbookOrganization, number, key, title);
        return id;
    }

    private UUID playbook(UUID playbookOrganization, String key, String title) {
        UUID id = UUID.randomUUID();
        int number = Integer.parseInt(key.substring(key.indexOf('-') + 1));
        jdbc.update("INSERT INTO kazan.playbooks (id, organization_id, number, key, title) VALUES (?, ?, ?, ?, ?)",
                id, playbookOrganization, number, key, title);
        return id;
    }

    private void playbookRunbook(UUID playbookId, UUID runbookId) {
        jdbc.update("INSERT INTO kazan.playbook_runbooks (playbook_id, runbook_id) VALUES (?, ?)", playbookId, runbookId);
    }

    private UUID incidentTicket(UUID ticketBoard, UUID playbookId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, description, key, type, status, mission_rank, board_id,
                                           created_by_id, deleted, incident_key, incident_playbook_id)
                VALUES (?, 'Database down', 'Alert', ?, 'INCIDENT'::kazan_ticket_type_enum,
                        'TODO'::kazan_ticket_status_enum, 'M'::kazan_mission_rank_enum, ?, ?, FALSE, ?, ?)
                """, id, "KEY-" + id, ticketBoard, creator, "alert-" + id, playbookId);
        return id;
    }

    private UUID responseExercise(UUID ticketBoard, UUID playbookId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, description, key, type, status, mission_rank, board_id,
                                           created_by_id, deleted, drill_type, drill_playbook_id)
                VALUES (?, 'Rehearse ransomware', 'Drill', ?, 'DRILL'::kazan_ticket_type_enum,
                        'TODO'::kazan_ticket_status_enum, 'M'::kazan_mission_rank_enum, ?, ?, FALSE,
                        'RESPONSE_EXERCISE'::kazan_ticket_drill_type_enum, ?)
                """, id, "KEY-" + id, ticketBoard, creator, playbookId);
        return id;
    }

    private void assign(UUID ticketId, UUID userId) {
        jdbc.update("INSERT INTO kazan.ticket_assignees (id, ticket_id, user_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), ticketId, userId);
    }

    private boolean lockLiveInTransaction(UUID lockOrganization, UUID ticketId) {
        return Boolean.TRUE.equals(transactionTemplate.execute((TransactionStatus status) ->
                agentTicketReader.lockLive(lockOrganization, ticketId)));
    }

    /**
     * A live ticket reads with its key, title, description, stage, board and organization in its own organization,
     * and as unknown in another organization; a deleted ticket and a null id read as unknown.
     */
    @Test
    void findLive_scopedByOrganizationAndLeavesDeletedOut() {
        UUID live = ticket(board, "IN_REVIEW", false);
        UUID deleted = ticket(board, "TODO", true);

        assertThat(agentTicketReader.findLive(organization, live)).contains(new AgentTicketView(live, "KEY-" + live,
                "Export the invoices", "As CSV", AgentTicketStage.IN_REVIEW, false, board, organization, false));
        assertThat(agentTicketReader.findLive(otherOrganization, live)).isEmpty();
        assertThat(agentTicketReader.findLive(organization, deleted)).isEmpty();
        assertThat(agentTicketReader.findLive(organization, null)).isEmpty();
    }

    /**
     * The agent ticket query selects the type column: a DRILL ticket reads as worked without a pull request and a
     * FEATURE ticket not, in the single and the batch read.
     */
    @Test
    void findLive_drillTicket_isWorkedWithoutPullRequest() {
        // Arrange: a procedure test drill and a feature.
        UUID drill = drillTicket(board, organization);
        UUID feature = ticket(board, "TODO", false);

        // Act: read both one by one and in one batch.
        AgentTicketView drillView = agentTicketReader.findLive(organization, drill).orElseThrow();
        AgentTicketView featureView = agentTicketReader.findLive(organization, feature).orElseThrow();
        Map<UUID, AgentTicketView> found = agentTicketReader.findAllByIds(organization, List.of(drill, feature));

        // Assert: only the drill skips the pull request.
        assertThat(drillView.withoutPullRequest()).isTrue();
        assertThat(featureView.withoutPullRequest()).isFalse();
        assertThat(found.get(drill).withoutPullRequest()).isTrue();
        assertThat(found.get(feature).withoutPullRequest()).isFalse();
    }

    /**
     * A drill's scenario and success criteria reach the agent below the description; a drill without them reads
     * as its description alone.
     */
    @Test
    void findLive_drillWithScenario_readsItBelowTheDescription() {
        // Arrange: a drill without the two texts.
        UUID drill = drillTicket(board, organization);
        String before = agentTicketReader.findLive(organization, drill).orElseThrow().description();

        // Act: a person writes them.
        jdbc.update("UPDATE kazan.tickets SET drill_scenario = 'Server deleted', "
                + "drill_success_criteria = 'All rows are back' WHERE id = ?", drill);
        String after = agentTicketReader.findLive(organization, drill).orElseThrow().description();

        // Assert
        assertThat(before).isEqualTo("Drill");
        assertThat(after).isEqualTo("Drill\n\n## Scenario\n\nServer deleted\n\n"
                + "## Success criteria\n\nAll rows are back");
    }

    /**
     * An incident worked by a playbook reads as worked without a pull request, in the single and the batch read.
     */
    @Test
    void findLive_incidentWithPlaybook_skipsThePullRequest() {
        // Arrange: a playbook with one runbook, and an incident worked by it.
        UUID restart = runbook(organization, 3, "KRBK-03", "Restart the pods");
        UUID playbook = playbook(organization, "KPBK-01", "Database outage");
        playbookRunbook(playbook, restart);
        UUID incident = incidentTicket(board, playbook);

        // Act: read the incident one by one and in a batch.
        AgentTicketView single = agentTicketReader.findLive(organization, incident).orElseThrow();
        AgentTicketView batched = agentTicketReader.findAllByIds(organization, List.of(incident)).get(incident);

        // Assert: the incident skips the pull request in both reads.
        assertThat(single.withoutPullRequest()).isTrue();
        assertThat(batched).isEqualTo(single);
    }

    /**
     * An incident without a playbook changes code like any ticket: it needs a pull request.
     */
    @Test
    void findLive_incidentWithoutPlaybook_needsAPullRequest() {
        // Arrange: an incident opened without a playbook.
        UUID incident = incidentTicket(board, null);

        // Act: read the incident.
        AgentTicketView view = agentTicketReader.findLive(organization, incident).orElseThrow();

        // Assert: it needs a pull request.
        assertThat(view.withoutPullRequest()).isFalse();
    }

    /**
     * A response exercise is a drill, so its build may finish without a pull request.
     */
    @Test
    void findLive_responseExercise_skipsThePullRequest() {
        // Arrange: a playbook with one runbook and a response exercise of it.
        UUID restart = runbook(organization, 4, "KRBK-04", "Restart the pods");
        UUID playbook = playbook(organization, "KPBK-02", "Ransomware");
        playbookRunbook(playbook, restart);
        UUID drill = responseExercise(board, playbook);

        // Act: read the drill.
        AgentTicketView view = agentTicketReader.findLive(organization, drill).orElseThrow();

        // Assert: it skips the pull request.
        assertThat(view.withoutPullRequest()).isTrue();
    }

    /**
     * The batch read names a deleted ticket too, so a run of a deleted ticket keeps its key, and leaves out a ticket
     * of another organization.
     */
    @Test
    void findAllByIds_includesDeletedAndLeavesOtherOrganizationsOut() {
        UUID live = ticket(board, "TODO", false);
        UUID deleted = ticket(board, "DONE", true);
        UUID foreign = ticket(board(otherOrganization), "TODO", false);

        Map<UUID, AgentTicketView> found = agentTicketReader.findAllByIds(organization,
                List.of(live, deleted, foreign));

        assertThat(found).containsOnlyKeys(live, deleted);
        assertThat(found.get(deleted).deleted()).isTrue();
        assertThat(found.get(deleted).stage()).isEqualTo(AgentTicketStage.DONE);
        assertThat(agentTicketReader.findAllByIds(organization, List.of())).isEmpty();
    }

    /**
     * Of a ticket's assignees only the agent of the ticket's organization is returned: a person and an agent of
     * another organization are left out, and the ticket reads without agents in another organization.
     */
    @Test
    void findAssignedAgentIds_onlyAgentsOfTheTicketsOrganization() {
        UUID ticketId = ticket(board, "TODO", false);
        UUID ownAgent = agent(organization);
        assign(ticketId, ownAgent);
        assign(ticketId, person());
        assign(ticketId, agent(otherOrganization));

        assertThat(agentTicketReader.findAssignedAgentIds(organization, ticketId)).containsExactly(ownAgent);
        assertThat(agentTicketReader.isAgentAssigned(organization, ticketId, ownAgent)).isTrue();
        assertThat(agentTicketReader.findAssignedAgentIds(otherOrganization, ticketId)).isEmpty();
    }

    /**
     * Inside a transaction the lock answers true for a live ticket of the organization and false for a deleted ticket
     * or a ticket of another organization.
     */
    @Test
    void lockLive_insideATransaction_answersWhetherTheTicketIsLiveInTheOrganization() {
        UUID live = ticket(board, "TODO", false);
        UUID deleted = ticket(board, "TODO", true);

        assertThat(lockLiveInTransaction(organization, live)).isTrue();
        assertThat(lockLiveInTransaction(otherOrganization, live)).isFalse();
        assertThat(lockLiveInTransaction(organization, deleted)).isFalse();
    }

    /**
     * Outside a transaction the lock is refused, because a row lock without one would end at once.
     */
    @Test
    void lockLive_outsideATransaction_isRefused() {
        UUID live = ticket(board, "TODO", false);

        assertThatThrownBy(() -> agentTicketReader.lockLive(organization, live))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Nested
    @DisplayName("Reading where a ticket comes from and whether it is free")
    class FindOrigin {

        // An expiration ticket, which the database accepts only with its expiry fields.
        private UUID expirationTicket() {
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO kazan.tickets (id, title, description, key, type, status, mission_rank, board_id,
                                               created_by_id, deleted, expiration_type, expires_at,
                                               expiration_first_reminder_days)
                    VALUES (?, 'Renew the certificate', 'Expiry', ?, 'EXPIRATION'::kazan_ticket_type_enum,
                            'TODO'::kazan_ticket_status_enum, 'M'::kazan_mission_rank_enum, ?, ?, FALSE,
                            'CERTIFICATE'::kazan_ticket_expiration_type_enum, '2027-06-01T00:00:00Z'::timestamptz, 30)
                    """, id, "KEY-" + id, board, creator);
            return id;
        }

        @Test
        @DisplayName("A new ticket reads with its creator and created time, free and following nothing")
        void liveTicket_readsItsCreatorAndCreatedTime() {
            // Arrange: a ticket made at a known time.
            UUID ticketId = ticket(board, "TODO", false);
            jdbc.update("UPDATE kazan.tickets SET created_at = '2026-03-04T05:06:07Z'::timestamptz WHERE id = ?",
                    ticketId);

            // Act: read its origin.
            AgentTicketOrigin origin = agentTicketReader.findOrigin(organization, ticketId).orElseThrow();

            // Assert: every fact matches the row.
            assertThat(origin).isEqualTo(
                    new AgentTicketOrigin(creator, Instant.parse("2026-03-04T05:06:07Z"), false, false));
        }

        @Test
        @DisplayName("A ticket a system actor made has no creator")
        void systemActorTicket_hasNoCreator() {
            // Arrange: oba itself made the ticket.
            UUID ticketId = ticket(board, "TODO", false);
            jdbc.update("UPDATE kazan.tickets SET created_by_id = NULL, created_by_system_actor_id = "
                    + "(SELECT id FROM kazan.system_actors WHERE type = 'OBA') WHERE id = ?", ticketId);

            // Act: read its origin.
            AgentTicketOrigin origin = agentTicketReader.findOrigin(organization, ticketId).orElseThrow();

            // Assert: no user is named.
            assertThat(origin.createdByUserId()).isNull();
        }

        @Test
        @DisplayName("A person or an agent on the ticket makes it assigned")
        void personOrAgentAssignee_readsAsAssigned() {
            // Arrange: one ticket with a person on it and one with an agent.
            UUID personsTicket = ticket(board, "TODO", false);
            assign(personsTicket, person());
            UUID agentsTicket = ticket(board, "TODO", false);
            assign(agentsTicket, agent(organization));

            // Act: read both origins.
            AgentTicketOrigin personsOrigin = agentTicketReader.findOrigin(organization, personsTicket).orElseThrow();
            AgentTicketOrigin agentsOrigin = agentTicketReader.findOrigin(organization, agentsTicket).orElseThrow();

            // Assert: both are taken.
            assertThat(personsOrigin.everAssigned()).isTrue();
            assertThat(agentsOrigin.everAssigned()).isTrue();
        }

        @Test
        @DisplayName("A removed assignee still counts, so the ticket reads as assigned before")
        void removedAssignee_readsAsEverAssigned() {
            // Arrange: a person was on the ticket and was removed.
            UUID ticketId = ticket(board, "TODO", false);
            assign(ticketId, person());
            jdbc.update("UPDATE kazan.ticket_assignees SET deleted = TRUE WHERE ticket_id = ?", ticketId);

            // Act: read its origin.
            AgentTicketOrigin origin = agentTicketReader.findOrigin(organization, ticketId).orElseThrow();

            // Assert: it was assigned once.
            assertThat(origin.everAssigned()).isTrue();
        }

        @Test
        @DisplayName("Only a drill or expiration ticket that follows an earlier one is a successor")
        void earlierDrillOrExpirationTicket_readsAsSuccessor() {
            // Arrange: a first drill and a first expiration ticket, then one of each that follows an earlier ticket.
            UUID earlier = ticket(board, "DONE", false);
            UUID firstDrill = drillTicket(board, organization);
            UUID firstExpiration = expirationTicket();
            boolean firstDrillFollows = agentTicketReader.findOrigin(organization, firstDrill)
                    .orElseThrow().successor();
            boolean firstExpirationFollows = agentTicketReader.findOrigin(organization, firstExpiration)
                    .orElseThrow().successor();
            jdbc.update("UPDATE kazan.tickets SET drill_previous_ticket_id = ? WHERE id = ?", earlier, firstDrill);
            jdbc.update("UPDATE kazan.tickets SET expiration_previous_ticket_id = ? WHERE id = ?", earlier,
                    firstExpiration);

            // Act: read the two again once they follow the earlier ticket.
            boolean drillFollows = agentTicketReader.findOrigin(organization, firstDrill).orElseThrow().successor();
            boolean expirationFollows = agentTicketReader.findOrigin(organization, firstExpiration)
                    .orElseThrow().successor();

            // Assert: they are successors only with an earlier ticket.
            assertThat(firstDrillFollows).isFalse();
            assertThat(firstExpirationFollows).isFalse();
            assertThat(drillFollows).isTrue();
            assertThat(expirationFollows).isTrue();
        }

        @Test
        @DisplayName("A deleted ticket, another organization's ticket and a null id have no origin")
        void deletedForeignOrNullTicket_hasNoOrigin() {
            // Arrange: a live and a deleted ticket.
            UUID live = ticket(board, "TODO", false);
            UUID deleted = ticket(board, "TODO", true);

            // Act and Assert: none of the three reads has an origin.
            assertThat(agentTicketReader.findOrigin(organization, deleted)).isEmpty();
            assertThat(agentTicketReader.findOrigin(otherOrganization, live)).isEmpty();
            assertThat(agentTicketReader.findOrigin(organization, null)).isEmpty();
        }
    }
}
