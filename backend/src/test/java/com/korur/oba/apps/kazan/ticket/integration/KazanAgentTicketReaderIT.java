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
        UUID playbook = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.playbooks (id, organization_id, number, key, title, steps) "
                + "VALUES (?, ?, 1, 'KPBK-01', 'Backup restore', '[{\"title\":\"Restore\"}]'::jsonb)",
                playbook, ticketOrganization);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, description, key, type, status, mission_rank, board_id,
                                           created_by_id, deleted, drill_type, drill_playbook_id)
                VALUES (?, 'Restore the backup', 'Drill', ?, 'DRILL'::kazan_ticket_type_enum,
                        'TODO'::kazan_ticket_status_enum, 'M'::kazan_mission_rank_enum, ?, ?, FALSE,
                        'BACKUP_RESTORE'::kazan_ticket_drill_type_enum, ?)
                """, id, "KEY-" + id, ticketBoard, creator, playbook);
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
     * The agent ticket query selects the type column: a DRILL ticket reads with the drill flag set and a FEATURE
     * ticket with it clear, in the single and the batch read.
     */
    @Test
    void findLive_drillTicket_setsTheDrillFlag() {
        UUID drill = drillTicket(board, organization);
        UUID feature = ticket(board, "TODO", false);

        assertThat(agentTicketReader.findLive(organization, drill)).get().extracting(AgentTicketView::drill)
                .isEqualTo(true);
        assertThat(agentTicketReader.findLive(organization, feature)).get().extracting(AgentTicketView::drill)
                .isEqualTo(false);
        Map<UUID, AgentTicketView> found = agentTicketReader.findAllByIds(organization, List.of(drill, feature));
        assertThat(found.get(drill).drill()).isTrue();
        assertThat(found.get(feature).drill()).isFalse();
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
