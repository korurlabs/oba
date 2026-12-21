package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.support.TicketFullPutBody;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.AbstractTenantIT;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The version of a ticket and its status endpoint, through the real application and database: a full update
 * that names an outdated version is refused with 409 KAZ_STA_043 and stores nothing, one without a percentage
 * or with one outside 0 to 100 is refused with 422 and stores nothing, the answers of a status
 * change, a full update, a move and an order change carry the version raised by their own write, a move to DONE
 * publishes the done event, a GUEST is refused on the status endpoint and a MEMBER of the board may change a
 * status.
 */
@RecordApplicationEvents
class TicketVersionAndStatusIT extends AbstractTenantIT {

    private static final String OUTDATED_VERSION_CODE = "KAZ_STA_043";

    @Autowired
    private ApplicationEvents applicationEvents;

    private Tenant tenant;
    private Person owner;
    private String boardId;
    private String sprintId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        owner = signIn(tenant, "owner");
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), owner.jwt(),
                        "{\"name\":\"Versions\",\"prefix\":\"V" + uniqueSuffix().substring(0, 6).toUpperCase(Locale.ROOT)
                                + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), owner.jwt(),
                        "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    @Test
    @DisplayName("A full update that names an outdated version answers 409 KAZ_STA_043 and stores nothing")
    void updateTicket_staleVersion_answers409AndStoresNothing() throws Exception {
        // Arrange: another save moves the version after the client read it.
        String ticketId = createTicket("Original");
        String readByClient = readTicket(ticketId);
        putFrom(ticketId, readByClient, "{\"title\":\"First writer\"}").andExpect(status().isOk());

        // Act: the client saves with the version it read.
        ResultActions answer = putFrom(ticketId, readByClient, "{\"title\":\"Second writer\"}");

        // Assert
        answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value(OUTDATED_VERSION_CODE));
        assertThat(storedTitle(ticketId)).isEqualTo("First writer");
    }

    @Test
    @DisplayName("A full update that names the stored version is stored and answers the version plus one")
    void updateTicket_currentVersion_answersTheReadVersionPlusOne() throws Exception {
        // Arrange
        String ticketId = createTicket("Original");
        long readVersion = versionOf(readTicket(ticketId));

        // Act
        ResultActions answer = putFrom(ticketId, readTicket(ticketId), "{\"title\":\"Renamed\"}");

        // Assert
        answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(readVersion + 1));
        assertThat(versionOf(readTicket(ticketId))).isEqualTo(readVersion + 1);
    }

    @Test
    @DisplayName("A full update without a percentage answers 422 and stores nothing")
    void updateTicket_nullPercentage_answers422AndStoresNothing() throws Exception {
        // Arrange
        String ticketId = createTicket("Original");

        // Act: the client sends the percentage as null.
        ResultActions answer = putFrom(ticketId, readTicket(ticketId), "{\"title\":\"Renamed\",\"percentage\":null}");

        // Assert
        answer.andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.errorValues.percentage").exists());
        assertThat(storedTitle(ticketId)).isEqualTo("Original");
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 101})
    @DisplayName("A full update with a percentage below 0 or above 100 answers 422 and stores nothing")
    void updateTicket_percentageOutOfRange_answers422AndStoresNothing(int percentage) throws Exception {
        // Arrange
        String ticketId = createTicket("Original");

        // Act
        ResultActions answer = putFrom(ticketId, readTicket(ticketId),
                "{\"title\":\"Renamed\",\"percentage\":" + percentage + "}");

        // Assert
        answer.andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.errorValues.percentage").exists());
        assertThat(storedTitle(ticketId)).isEqualTo("Original");
    }

    @Test
    @DisplayName("A status change answers the version plus one and needs no version in its body")
    void updateTicketStatus_answersTheReadVersionPlusOne() throws Exception {
        // Arrange
        String ticketId = createTicket("Original");
        long readVersion = versionOf(readTicket(ticketId));

        // Act
        ResultActions answer = putStatus(ticketId, "IN_PROGRESS", owner.jwt());

        // Assert
        answer.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.version").value(readVersion + 1));
        assertThat(versionOf(readTicket(ticketId))).isEqualTo(readVersion + 1);
    }

    @Test
    @DisplayName("A move to another sprint answers the version plus one, so the client can save from the answer")
    void moveTicket_toOtherSprint_answersTheReadVersionPlusOne() throws Exception {
        // Arrange
        String ticketId = createTicket("Original");
        long readVersion = versionOf(readTicket(ticketId));
        String otherSprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"),
                        owner.jwt(), "{\"name\":\"Next sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act
        ResultActions answer = mockMvc.perform(in(tenant, post(boardTickets(ticketId) + "/move"), owner.jwt(),
                "{\"sprintId\":\"" + otherSprintId + "\"}"));

        // Assert
        answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(readVersion + 1));
        assertThat(versionOf(readTicket(ticketId))).isEqualTo(readVersion + 1);
    }

    @Test
    @DisplayName("A status change after a read keeps working and makes the old read outdated")
    void updateTicketStatus_thenFullUpdateFromTheOldRead_answers409() throws Exception {
        // Arrange
        String ticketId = createTicket("Original");
        String readByClient = readTicket(ticketId);
        putStatus(ticketId, "IN_PROGRESS", owner.jwt()).andExpect(status().isOk());

        // Act
        ResultActions answer = putFrom(ticketId, readByClient, "{\"title\":\"Late save\"}");

        // Assert
        answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value(OUTDATED_VERSION_CODE));
    }

    @Test
    @DisplayName("An order change answers the version plus one")
    void updateOrder_answersTheReadVersionPlusOne() throws Exception {
        // Arrange: two tickets, the second dropped on the slot of the first.
        String firstId = createTicket("First");
        String secondId = createTicket("Second");
        int firstOrder = displayOrderOf(readTicket(firstId));
        long readVersion = versionOf(readTicket(secondId));

        // Act
        ResultActions answer = mockMvc.perform(in(tenant, put(boardTickets(secondId) + "/order"), owner.jwt(),
                "{\"order\":" + firstOrder + "}"));

        // Assert
        answer.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayOrder").value(firstOrder))
                .andExpect(jsonPath("$.data.version").value(readVersion + 1));
        assertThat(versionOf(readTicket(secondId))).isEqualTo(readVersion + 1);
    }

    @Test
    @DisplayName("A move to DONE through the status endpoint publishes the done event of the ticket")
    void updateTicketStatus_toDone_publishesTheDoneEvent() throws Exception {
        // Arrange
        String ticketId = createTicket("Finish me");

        // Act
        putStatus(ticketId, "DONE", owner.jwt()).andExpect(status().isOk());

        // Assert
        List<TicketMovedToDoneEvent> events = applicationEvents.stream(TicketMovedToDoneEvent.class).toList();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).ticketId().toString()).isEqualTo(ticketId);
        assertThat(events.get(0).organizationId()).isEqualTo(tenant.organization().getId());
    }

    @Test
    @DisplayName("A move that is not to DONE publishes no done event")
    void updateTicketStatus_toInProgress_publishesNoDoneEvent() throws Exception {
        // Arrange
        String ticketId = createTicket("Start me");

        // Act
        putStatus(ticketId, "IN_PROGRESS", owner.jwt()).andExpect(status().isOk());

        // Assert
        assertThat(applicationEvents.stream(TicketMovedToDoneEvent.class).count()).isZero();
    }

    @Test
    @DisplayName("A GUEST is refused with 403 on the status endpoint and the status stays")
    void updateTicketStatus_asGuest_answers403() throws Exception {
        // Arrange: a board member whose organization role is GUEST.
        String ticketId = createTicket("Guarded");
        OrganizationMember guest = createActiveMember(tenant.organization(), tenant.domain(),
                OrganizationMemberRole.MEMBER);
        addBoardMember(guest.getUser().getId().toString());
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = 'GUEST' WHERE user_id = ?::uuid",
                guest.getUser().getId());

        // Act
        ResultActions answer = putStatus(ticketId, "IN_PROGRESS", jwtOf(guest.getUser()));

        // Assert
        answer.andExpect(status().isForbidden());
        assertThat(storedStatus(ticketId)).isEqualTo("TODO");
    }

    @Test
    @DisplayName("A MEMBER of the board may change a ticket's status")
    void updateTicketStatus_asBoardMember_changesTheStatus() throws Exception {
        // Arrange
        String ticketId = createTicket("Shared work");
        OrganizationMember member = createActiveMember(tenant.organization(), tenant.domain(),
                OrganizationMemberRole.MEMBER);
        addBoardMember(member.getUser().getId().toString());

        // Act
        ResultActions answer = putStatus(ticketId, "IN_PROGRESS", jwtOf(member.getUser()));

        // Assert
        answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
        assertThat(storedStatus(ticketId)).isEqualTo("IN_PROGRESS");
    }

    private void addBoardMember(String userId) throws Exception {
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), owner.jwt(),
                        "{\"userId\":\"" + userId + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    private String boardTickets(String ticketId) {
        return "/kazan/boards/" + boardId + "/tickets/" + ticketId;
    }

    private String createTicket(String title) throws Exception {
        String body = "{\"title\":\"" + title + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\","
                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"}";
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), owner.jwt(), body))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private String readTicket(String ticketId) throws Exception {
        return mockMvc.perform(in(tenant, get(boardTickets(ticketId)), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions putFrom(String ticketId, String detailAnswer, String changes) throws Exception {
        return mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(),
                TicketFullPutBody.of(detailAnswer, changes)));
    }

    private ResultActions putStatus(String ticketId, String ticketStatus, RequestPostProcessor jwt) throws Exception {
        return mockMvc.perform(in(tenant, put(boardTickets(ticketId) + "/status"), jwt,
                "{\"status\":\"" + ticketStatus + "\"}"));
    }

    private long versionOf(String detailAnswer) {
        Number version = JsonPath.read(detailAnswer, "$.data.version");
        return version.longValue();
    }

    private int displayOrderOf(String detailAnswer) {
        Number displayOrder = JsonPath.read(detailAnswer, "$.data.displayOrder");
        return displayOrder.intValue();
    }

    private String storedTitle(String ticketId) {
        return jdbcTemplate.queryForObject("SELECT title FROM kazan.tickets WHERE id = ?::uuid", String.class,
                ticketId);
    }

    private String storedStatus(String ticketId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM kazan.tickets WHERE id = ?::uuid",
                String.class, ticketId);
    }
}
