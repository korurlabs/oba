package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A comment an agent writes on a ticket reaches the agent's owner as a direct message from the agent, sent once
 * the comment has committed, on the routine executor. The message leads with the ticket's key. A comment a person
 * writes sends nobody a message.
 */
class AgentTicketNoticeIT extends AbstractAgentIT {

    private Tenant tenant;
    private String boardId;
    private String ticketId;
    private String ticketKey;
    private String agentId;
    private String agentToken;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "N" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        String sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"),
                ownerJwt(tenant), "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(),
                "$.data.id");
        agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        giveAgentToTenantOwner(tenant, agentId);
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + agentId + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated());
        agentToken = issueToken(tenant, agentId);
        MvcResult created = mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        "{\"title\":\"Ticket\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\"TODO\","
                                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn();
        ticketId = read(created, "$.data.id");
        ticketKey = read(created, "$.data.key");
    }

    /** A comment on the ticket, sent with this bearer token. */
    private MockHttpServletRequestBuilder aCommentRequestAs(String token) {
        return post("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/comments")
                .header("Authorization", "Bearer " + token).header("X-Organization-ID", tenant.id())
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Plan is ready for review\"}");
    }

    /** How many chat messages, in any conversation, start with the ticket's key. */
    private long countMessagesLeadingWithTheTicketKey() {
        return count("SELECT count(*) FROM kazan.chat_messages WHERE content LIKE ?", ticketKey + ": %");
    }

    @Nested
    @DisplayName("Writing a comment on a ticket")
    class CreateComment {

        /**
         * After an agent's comment commits, the newest direct message in the inbox of the agent's owner is written
         * by the agent and starts with the ticket's key followed by the comment text.
         */
        @Test
        @DisplayName("An agent's comment reaches the agent's owner as a direct message from the agent, led by the ticket's key")
        void agentComment_reachesTheOwnerAsADirectMessageFromTheAgentWithTheTicketKey() throws Exception {
            // Arrange: the ticket, and an agent of the owner that is a member of its board, exist from the set-up.

            // Act: the agent comments on the ticket.
            mockMvc.perform(aCommentRequestAs(agentToken)).andExpect(status().is2xxSuccessful());

            // Assert: within ten seconds the owner's newest direct message is the agent's, led by the ticket's key.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                MvcResult inbox = mockMvc.perform(in(tenant, get("/kazan/chat/direct"), ownerJwt(tenant), null))
                        .andExpect(status().isOk()).andReturn();
                String content = read(inbox, "$.data[0].lastMessage.content");
                assertEquals(true, content.startsWith(ticketKey + ": Plan is ready for review"), content);
                assertEquals(agentId, read(inbox, "$.data[0].lastMessage.author.userId"));
            });
        }

        /**
         * A comment the owner, a person, writes sends no direct message: for two seconds after the comment, no chat
         * message that starts with the ticket's key exists.
         */
        @Test
        @DisplayName("A person's comment sends nobody a direct message")
        void personComment_sendsNoDirectMessage() throws Exception {
            // Arrange: the ticket and its owner exist from the set-up.

            // Act: the owner comments on the ticket.
            mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/comments"),
                            ownerJwt(tenant), "{\"content\":\"A person's comment\"}"))
                    .andExpect(status().is2xxSuccessful());

            // Assert: for two seconds, no message that starts with the ticket's key appears.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertEquals(0L, countMessagesLeadingWithTheTicketKey()));
        }
    }
}
