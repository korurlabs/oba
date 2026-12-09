package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.dto.AgentPlaybookRunbookView;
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
            // A playbook entry holds its runbook, so the entries go before the organization takes its runbooks.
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

    private void playbookEntry(UUID playbookId, UUID runbookId, int position, String condition) {
        jdbc.update("INSERT INTO kazan.playbook_runbooks (id, playbook_id, runbook_id, position, condition) "
                + "VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(), playbookId, runbookId, position, condition);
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
                "Export the invoices", "As CSV", AgentTicketStage.IN_REVIEW, false, board, organization, false, null));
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

        // Assert: only the drill skips the pull request, and neither names a playbook.
        assertThat(drillView.withoutPullRequest()).isTrue();
        assertThat(featureView.withoutPullRequest()).isFalse();
        assertThat(found.get(drill).withoutPullRequest()).isTrue();
        assertThat(found.get(feature).withoutPullRequest()).isFalse();
        assertThat(drillView.playbook()).isNull();
        assertThat(featureView.playbook()).isNull();
    }

    /**
     * An incident worked by a playbook reads as worked without a pull request and carries the playbook with its
     * runbooks in the playbook's order, each with its condition, in the single and the batch read.
     */
    @Test
    void findLive_incidentWithPlaybook_carriesThePlaybookInOrderAndSkipsThePullRequest() {
        // Arrange: a playbook that runs KRBK-03 before KRBK-02, and an incident worked by it.
        UUID failover = runbook(organization, 2, "KRBK-02", "Fail over the database");
        UUID restart = runbook(organization, 3, "KRBK-03", "Restart the pods");
        UUID playbook = playbook(organization, "KPBK-01", "Database outage");
        playbookEntry(playbook, restart, 0, "When the pods crash-loop");
        playbookEntry(playbook, failover, 1, "When the primary is unreachable");
        UUID incident = incidentTicket(board, playbook);

        // Act: read the incident one by one and in a batch.
        AgentTicketView single = agentTicketReader.findLive(organization, incident).orElseThrow();
        AgentTicketView batched = agentTicketReader.findAllByIds(organization, List.of(incident)).get(incident);

        // Assert: the incident skips the pull request and names its playbook with both runbooks in order.
        assertThat(single.withoutPullRequest()).isTrue();
        assertThat(single.playbook()).isNotNull();
        assertThat(single.playbook().id()).isEqualTo(playbook);
        assertThat(single.playbook().key()).isEqualTo("KPBK-01");
        assertThat(single.playbook().title()).isEqualTo("Database outage");
        assertThat(single.playbook().runbooks()).extracting(AgentPlaybookRunbookView::runbookKey)
                .containsExactly("KRBK-03", "KRBK-02");
        assertThat(single.playbook().runbooks()).extracting(AgentPlaybookRunbookView::runbookTitle)
                .containsExactly("Restart the pods", "Fail over the database");
        assertThat(single.playbook().runbooks()).extracting(AgentPlaybookRunbookView::condition)
                .containsExactly("When the pods crash-loop", "When the primary is unreachable");
        assertThat(batched).isEqualTo(single);
    }

    /**
     * An incident without a playbook changes code like any ticket: it needs a pull request and names no playbook.
     */
    @Test
    void findLive_incidentWithoutPlaybook_needsAPullRequestAndNamesNoPlaybook() {
        // Arrange: an incident opened without a playbook.
        UUID incident = incidentTicket(board, null);

        // Act: read the incident.
        AgentTicketView view = agentTicketReader.findLive(organization, incident).orElseThrow();

        // Assert: it needs a pull request and names no playbook.
        assertThat(view.withoutPullRequest()).isFalse();
        assertThat(view.playbook()).isNull();
    }

    /**
     * A response exercise carries the playbook it rehearses, so its agent works the playbook as for an incident.
     */
    @Test
    void findLive_responseExercise_carriesTheDrillsPlaybook() {
        // Arrange: a playbook with one runbook and a response exercise of it.
        UUID restart = runbook(organization, 4, "KRBK-04", "Restart the pods");
        UUID playbook = playbook(organization, "KPBK-02", "Ransomware");
        playbookEntry(playbook, restart, 0, "Always");
        UUID drill = responseExercise(board, playbook);

        // Act: read the drill.
        AgentTicketView view = agentTicketReader.findLive(organization, drill).orElseThrow();

        // Assert: it skips the pull request and names the playbook with its runbook.
        assertThat(view.withoutPullRequest()).isTrue();
        assertThat(view.playbook().key()).isEqualTo("KPBK-02");
        assertThat(view.playbook().runbooks()).extracting(AgentPlaybookRunbookView::runbookKey)
                .containsExactly("KRBK-04");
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
}
