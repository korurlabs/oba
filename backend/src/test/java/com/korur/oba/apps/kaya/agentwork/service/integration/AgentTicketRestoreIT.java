package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A person restores a deleted ticket of an agent, on the real database, alone or with its board: Kaya's copy
 * of the ticket and of its sub-tickets is live again, so agent work serves the ticket again. A ticket without an
 * agent among its assignees gets no copy.
 */
class AgentTicketRestoreIT extends AbstractAgentRunIT {

    private String agentId;

    @BeforeEach
    void setUpAgent() throws Exception {
        agentId = fireableAgent();
    }

    @Test
    void restoreTicket_agentsDeletedTicketWithSubTicket_makesBothCopiesLiveAgain() throws Exception {
        String subTicketAgentId = fireableAgent();
        String parentId = createTicket(agentId);
        String subTicketId = createSubTicket(parentId, subTicketAgentId);
        awaitFired(runIdOf(parentId, agentId));
        awaitFired(runIdOf(subTicketId, subTicketAgentId));
        mockMvc.perform(in(tenant, delete("/kazan/boards/" + boardId + "/tickets/" + parentId), ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());
        assertTrue(agentTicketDeleted(parentId));
        assertTrue(agentTicketDeleted(subTicketId));

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets/" + parentId + "/restore"),
                        ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());

        assertFalse(agentTicketDeleted(parentId));
        assertFalse(agentTicketDeleted(subTicketId));
    }

    @Test
    void restoreBoard_agentsTicketDeletedWithTheBoard_makesTheCopyLiveAgain() throws Exception {
        String ticketId = createTicket(agentId);
        awaitFired(runIdOf(ticketId, agentId));
        mockMvc.perform(in(tenant, delete("/kazan/boards/" + boardId).param("ticketAction", "DELETE"),
                        ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());
        assertTrue(agentTicketDeleted(ticketId));

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/restore"), ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());

        assertFalse(agentTicketDeleted(ticketId));
    }

    @Test
    void restoreTicket_ticketOfPeopleOnly_leavesKayaWithoutACopy() throws Exception {
        String ticketId = createTicket(personId());
        mockMvc.perform(in(tenant, delete("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/restore"),
                        ownerJwt(tenant), null))
                .andExpect(status().is2xxSuccessful());

        assertEquals(0L, count("SELECT count(*) FROM kaya.agent_tickets WHERE ticket_id = ?::uuid", ticketId));
    }
}
