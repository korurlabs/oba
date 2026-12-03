package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A person ends an agent's work on a ticket, on the real database: removing the agent, moving the ticket to
 * DONE and deleting the ticket, its sub-tickets included, alone or with its sprint or board, each end the open
 * run as CANCELLED with its reason in the transaction of the change. A cancelled run that held one of its agent's two session slots frees it,
 * so the agent's next queued run is fired after the commit.
 */
class AgentRunCancelIT extends AbstractAgentRunIT {

    private String agentId;

    @BeforeEach
    void setUpAgent() throws Exception {
        agentId = fireableAgent();
    }

    /**
     * Replacing the assignees of a ticket so that only the person remains removes the agent, and the agent's fired run
     * ends CANCELLED with the reason AGENT_UNASSIGNED and a finish time.
     */
    @Test
    void assign_agentRemovedFromItsTicket_cancelsTheFiredRunAsAgentUnassigned() throws Exception {
        String ticketId = createTicket(personId(), agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);

        assertEquals(200, assign(ticketId, personId()).getResponse().getStatus());

        assertCancelled(runId, "AGENT_UNASSIGNED");
    }

    /**
     * Moving a ticket with a fired run to DONE succeeds, the ticket reads DONE, and the run ends CANCELLED with the
     * reason TICKET_DONE and a finish time.
     */
    @Test
    void updateTicket_movedToDone_cancelsTheFiredRunAsTicketDone() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);

        assertEquals(200, updateTicket(ticketId, "{\"status\":\"DONE\"}").getResponse().getStatus());

        assertCancelled(runId, "TICKET_DONE");
        assertEquals("DONE", ticketStatus(ticketId));
    }

    /**
     * Deleting a parent ticket whose sub-ticket is assigned to another agent cancels the fired runs of both tickets
     * with the reason TICKET_DELETED, because the delete takes the sub-ticket with it.
     */
    @Test
    void deleteTicket_parentAndSubTicketWithOpenRuns_cancelsBothRunsAsTicketDeleted() throws Exception {
        String subTicketAgentId = fireableAgent();
        String parentId = createTicket(agentId);
        String subTicketId = createSubTicket(parentId, subTicketAgentId);
        String parentRunId = runIdOf(parentId, agentId);
        String subTicketRunId = runIdOf(subTicketId, subTicketAgentId);
        awaitFired(parentRunId);
        awaitFired(subTicketRunId);

        mockMvc.perform(in(tenant, delete("/kazan/boards/" + boardId + "/tickets/" + parentId), ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());

        assertCancelled(parentRunId, "TICKET_DELETED");
        assertCancelled(subTicketRunId, "TICKET_DELETED");
    }

    // Deleting a sprint with its tickets ends the agents' work on them as a single ticket delete does.
    /**
     * Deleting a sprint together with its tickets cancels the fired run of its ticket with the reason TICKET_DELETED
     * and soft-deletes Kaya's copy of the ticket: the row stays and its deleted_at is set.
     */
    @Test
    void deleteSprint_withItsTickets_cancelsTheRunAsTicketDeletedAndSoftDeletesKayasCopy() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);

        mockMvc.perform(in(tenant, delete("/kazan/boards/" + boardId + "/sprints/" + sprintId)
                        .param("ticketAction", "DELETE"), ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());

        assertCancelled(runId, "TICKET_DELETED");
        assertTrue(agentTicketDeleted(ticketId));
    }

    /**
     * Deleting a board together with its tickets cancels the fired runs of a parent ticket and of its sub-ticket, each
     * assigned to its own agent, with the reason TICKET_DELETED, and marks Kaya's copies of both tickets deleted.
     */
    @Test
    void deleteBoard_withItsTicketsAndSubTickets_cancelsEveryRunAsTicketDeleted() throws Exception {
        String subTicketAgentId = fireableAgent();
        String parentId = createTicket(agentId);
        String subTicketId = createSubTicket(parentId, subTicketAgentId);
        String parentRunId = runIdOf(parentId, agentId);
        String subTicketRunId = runIdOf(subTicketId, subTicketAgentId);
        awaitFired(parentRunId);
        awaitFired(subTicketRunId);

        mockMvc.perform(in(tenant, delete("/kazan/boards/" + boardId).param("ticketAction", "DELETE"),
                        ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());

        assertCancelled(parentRunId, "TICKET_DELETED");
        assertCancelled(subTicketRunId, "TICKET_DELETED");
        assertTrue(agentTicketDeleted(parentId));
        assertTrue(agentTicketDeleted(subTicketId));
    }

    /**
     * Three tickets for one agent: the first two runs are fired and hold the agent's two slots, the third
     * waits unfired. Removing the agent from the first ticket cancels its run, which frees a slot, and the
     * third run is fired.
     */
    @Test
    void assign_firedRunOfABusyAgentCancelled_firesTheAgentsNextQueuedRun() throws Exception {
        String firstTicketId = createTicket(personId(), agentId);
        String firstRunId = runIdOf(firstTicketId, agentId);
        awaitFired(firstRunId);
        String secondRunId = runIdOf(createTicket(agentId), agentId);
        awaitFired(secondRunId);
        String waitingTicketId = createTicket(agentId);
        String waitingRunId = runIdOf(waitingTicketId, agentId);
        verify(anthropicRoutineClient, after(1500).times(2)).fire(anyString(), anyString(), anyString());
        assertNull(run(waitingRunId).get("fired_at"), "a third run waits while the agent holds two");

        assertEquals(200, assign(firstTicketId, personId()).getResponse().getStatus());

        assertCancelled(firstRunId, "AGENT_UNASSIGNED");
        awaitFired(waitingRunId);
        ArgumentCaptor<String> texts = ArgumentCaptor.forClass(String.class);
        verify(anthropicRoutineClient, times(3)).fire(anyString(), anyString(), texts.capture());
        List<String> firedRunIds = texts.getAllValues().stream()
                .map((String text) -> JsonPath.<String>read(text, "$.runId")).toList();
        assertEquals(List.of(firstRunId, secondRunId, waitingRunId), firedRunIds);
        assertEquals("QUEUED", run(waitingRunId).get("state"), "a fired run waits QUEUED for its session");
    }

    private void assertCancelled(String runId, String reason) {
        Map<String, Object> stored = run(runId);
        assertEquals("CANCELLED", stored.get("state"));
        assertEquals(reason, stored.get("failure_reason"));
        assertNotNull(stored.get("finished_at"));
    }
}
