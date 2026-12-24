package com.korur.oba.apps.kazan.access.integration;

// 1. Framework-level
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * The reads that answer for many boards, tickets or channels in one request, so a client no
 * longer sends one request per item: the active sprint of every board, tickets by key, and the
 * newest message of every channel. Each answers only what the reader may read.
 */
class KazanBatchReadsIT extends AbstractTenantIT {

    private Tenant tenant;
    private Person owner;
    private Person reader;
    private String boardWithSprintId;
    private String boardWithoutSprintId;
    private String sprintId;
    private String plannedSprintId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        owner = signIn(tenant, "owner");
        reader = signIn(tenant, "reader");
        boardWithSprintId = createBoard("A");
        boardWithoutSprintId = createBoard("B");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardWithSprintId + "/sprints"),
                        owner.jwt(), "{\"name\":\"Running\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        jdbcTemplate.update("UPDATE kazan.sprints SET status = 'ACTIVE'::kazan_sprint_status_enum WHERE id = ?::uuid",
                sprintId);
        // A planned sprint is not running, so its board lists no active sprint.
        plannedSprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardWithoutSprintId + "/sprints"),
                        owner.jwt(), "{\"name\":\"Planned\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    @Test
    void activeSprints_listTheRunningSprintOfEachMemberBoardOnly() throws Exception {
        // Owner: member of both boards; only the board with a running sprint is listed.
        MvcResult asOwner = mockMvc.perform(in(tenant, get("/kazan/sprints/active"), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(ids(asOwner, "$.data[*].boardId")).containsExactly(boardWithSprintId);
        assertThat(ids(asOwner, "$.data[*].sprint.id")).containsExactly(sprintId);
        assertThat(ids(asOwner, "$.data[*].sprint.status")).containsExactly("ACTIVE");

        // A reader who is on no board sees none.
        MvcResult asReader = mockMvc.perform(in(tenant, get("/kazan/sprints/active"), reader.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(ids(asReader, "$.data[*].boardId")).isEmpty();
    }

    @Test
    void ticketListKeysFilter_returnsOnlyTheReadableTicketsOfTheKeys() throws Exception {
        String first = createTicket(boardWithSprintId, sprintId, "First");
        String second = createTicket(boardWithoutSprintId, plannedSprintId, "Second");

        MvcResult result = mockMvc.perform(in(tenant,
                        get("/kazan/tickets").param("keys", second + ",NOPE-1," + first + "," + second),
                        owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(ids(result, "$.data[*].key")).containsExactlyInAnyOrder(second, first);

        // Not on the boards: the keys resolve to nothing instead of failing.
        MvcResult asReader = mockMvc.perform(in(tenant,
                        get("/kazan/tickets").param("keys", first + "," + second), reader.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(ids(asReader, "$.data[*].key")).isEmpty();
    }

    @Test
    void ticketListKeysFilter_refusesMoreThanAHundredKeys() throws Exception {
        String keys = IntStream.rangeClosed(1, 101).mapToObj(n -> "K-" + n).collect(Collectors.joining(","));
        mockMvc.perform(in(tenant, get("/kazan/tickets").param("keys", keys), owner.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("The latest messages list every readable channel with its newest message, and none for a quiet channel")
    void channelLatestMessages_giveTheNewestMessageOfEachReadableChannel() throws Exception {
        // Arrange
        // Two public channels; the busy one has two messages, the quiet one none.
        RequestPostProcessor admin = jwtOf(tenant.owner().getUser());
        String busy = createChannel(admin, "busy", "PUBLIC");
        String quiet = createChannel(admin, "quiet", "PUBLIC");
        send(admin, busy, "older");
        String newest = send(admin, busy, "newer");

        // Act: the owner asks for the latest messages.
        MvcResult result = mockMvc.perform(in(tenant, get("/kazan/chat/channels/latest-messages"), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        String body = result.getResponse().getContentAsString();

        // Assert: both channels are listed; the busy one with its newer message, the quiet one with none.
        assertThat(ids(result, "$.data[*].channelId")).contains(busy, quiet);
        assertThat((List<String>) JsonPath.read(body, "$.data[?(@.channelId == '" + busy + "')].message.id"))
                .containsExactly(newest);
        assertThat((List<Object>) JsonPath.read(body, "$.data[?(@.channelId == '" + quiet + "')].message"))
                .containsExactly((Object) null);
    }

    private String createBoard(String name) throws Exception {
        String prefix = name + uniqueSuffix().substring(0, 6).toUpperCase();
        return read(mockMvc.perform(in(tenant, post("/kazan/boards"), owner.jwt(),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private String createTicket(String boardId, String ticketSprintId, String title) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), owner.jwt(),
                        "{\"title\":\"" + title + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\"TODO\","
                                + "\"missionRank\":\"M\",\"sprintId\":\"" + ticketSprintId + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.key");
    }

    private String createChannel(RequestPostProcessor admin,
                                 String name, String visibility) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), admin,
                        "{\"name\":\"" + name + uniqueSuffix().substring(0, 6) + "\",\"visibility\":\"" + visibility
                                + "\",\"purpose\":\"GENERAL\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private String send(RequestPostProcessor author,
                        String channelId, String content) throws Exception {
        MockMultipartFile message = new MockMultipartFile("message", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"content\":\"" + content + "\",\"channelId\":\"" + channelId
                        + "\",\"clientNonce\":\"" + UUID.randomUUID() + "\"}").getBytes());
        return read(mockMvc.perform(multipart("/kazan/chat/messages").file(message)
                        .with(author).header("X-Organization-ID", tenant.id()))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private static List<String> ids(MvcResult result, String path) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), path);
    }
}
