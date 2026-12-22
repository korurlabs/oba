package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Ticket tokens in chat against the real schema and the whole request chain. Both forms of the token must
 * store the same reference and refuse the same authors, and a forward must not hand a ticket to a reader
 * who is not on its board. The owner is on the ticket's board; the member is not.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class ChatTicketTokenIT extends AbstractTenantIT {

    private Tenant tenant;
    private RequestPostProcessor owner;
    private RequestPostProcessor member;
    private String ticketId;
    private String ticketKey;
    private String channelId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        owner = jwtOf(tenant.owner().getUser());
        member = jwtOf(tenant.member().getUser());
        String prefix = "K" + uniqueSuffix().substring(0, 8).toUpperCase();
        String boardId = createAsOwner("/kazan/boards", "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}");
        String sprintId = createAsOwner("/kazan/boards/" + boardId + "/sprints", "{\"name\":\"Sprint\"}");
        ticketId = createAsOwner("/kazan/boards/" + boardId + "/tickets", "{\"title\":\"Ticket\",\"type\":\"FEATURE\","
                + "\"priority\":\"MEDIUM\",\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"}");
        // The first ticket of a board carries number 1.
        ticketKey = prefix + "-1";
        channelId = createAsOwner("/kazan/chat/channels", "{\"name\":\"general" + uniqueSuffix()
                + "\",\"visibility\":\"PUBLIC\",\"purpose\":\"GENERAL\"}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
    @DisplayName("A ticket token in either form stores one reference and leaves the mentioned member one notification")
    void ticketBesideAMention_storesOneReferenceAndNotifiesTheMember(String tokenForm) throws Exception {
        // Act: the owner names the member and the ticket.
        String messageId = read(send(owner, "<@" + tenant.member().getUser().getId() + "> see "
                + tokenForm.formatted(ticketId)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.ticketRefs[*].ticketId").value(contains(ticketId))).andReturn(), "$.data.id");

        // Assert: the reference is stored once, and the member has one unread mention.
        assertEquals(1L, ticketReferences(messageId));
        mockMvc.perform(in(tenant, get("/kazan/chat/unread"), member, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.channels[?(@.id == '" + channelId + "')].mentionCount").value(contains(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
    @DisplayName("A ticket the author cannot open is refused in either form, and no message is stored")
    void ticketOfAnotherBoard_answers404AndStoresNothing(String tokenForm) throws Exception {
        // Act and assert: the member, who is not on the board, is told that the ticket does not exist.
        send(member, tokenForm.formatted(ticketId)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_004"));
        assertEquals(0L, count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ?::uuid", channelId));
    }

    @Test
    @DisplayName("A token of another entity type is kept as written and stores no ticket reference")
    void kalkanPageToken_isKeptWithoutAReference() throws Exception {
        // Arrange
        String content = "Read <#kalkan_page:" + UUID.randomUUID() + ">";

        // Act and assert
        String messageId = read(send(owner, content).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.content").value(content)).andReturn(), "$.data.id");
        assertEquals(0L, ticketReferences(messageId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
    @DisplayName("A forward keeps the ticket for a forwarder on its board and writes the key for one who is not")
    void forwardedTicket_staysLiveOnlyForAForwarderOnTheBoard(String tokenForm) throws Exception {
        // Arrange: the owner's message refers to the ticket.
        String content = "See " + tokenForm.formatted(ticketId);
        String sourceId = read(send(owner, content).andExpect(status().isCreated()).andReturn(), "$.data.id");

        // Act and assert: the member's copy names the key alone; the owner's copy keeps the token and its reference.
        assertEquals(0L, ticketReferences(forward(member, sourceId, "See " + ticketKey)));
        assertEquals(1L, ticketReferences(forward(owner, sourceId, content)));
    }

    private String createAsOwner(String path, String body) throws Exception {
        return read(mockMvc.perform(in(tenant, post(path), owner, body)).andExpect(status().isCreated()).andReturn(),
                "$.data.id");
    }

    private ResultActions send(RequestPostProcessor author, String content) throws Exception {
        String body = "{\"content\":\"" + content + "\",\"channelId\":\"" + channelId + "\",\"clientNonce\":\""
                + UUID.randomUUID() + "\"}";
        return mockMvc.perform(in(tenant, multipart("/kazan/chat/messages").file(new MockMultipartFile("message", "",
                MediaType.APPLICATION_JSON_VALUE, body.getBytes())), author, null));
    }

    /** Forwards the message into the same channel, checks the text of the copy and returns its id. */
    private String forward(RequestPostProcessor forwarder, String sourceId, String expectedContent) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/messages/" + sourceId + "/forward"), forwarder,
                        "{\"channelIds\":[\"" + channelId + "\"]}")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].content").value(expectedContent)).andReturn(), "$.data[0].id");
    }

    private long ticketReferences(String messageId) {
        return count("SELECT count(*) FROM kazan.chat_message_ticket_refs WHERE message_id = ?::uuid", messageId);
    }
}
