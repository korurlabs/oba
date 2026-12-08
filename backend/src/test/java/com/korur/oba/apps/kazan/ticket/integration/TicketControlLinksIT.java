package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.AbstractTenantIT;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The control a ticket implements, against the Flyway-migrated database: the id round trips on create and
 * update, the update is partial (null keeps the link, clearControl removes it and wins over an id), a foreign or
 * unknown control is refused with 422 KAZ_VAL_090, the detail and the board list (with sub-tickets) carry the
 * control summary, a guest gets no control, the controlId filter of the board list and the all-tickets list puts
 * sub-tickets on their own rows, the all-tickets list and the backlog carry no control, and a control deleted
 * after linking unlinks its tickets.
 */
class TicketControlLinksIT extends AbstractTenantIT {

    private static final String TICKETS = "/kazan/tickets";

    private Tenant tenant;
    private Tenant otherTenant;
    private Person owner;
    private String boardId;
    private String sprintId;
    private String controlId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        owner = signIn(tenant, "owner");
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), owner.jwt(),
                        "{\"name\":\"Links\",\"prefix\":\"L" + uniqueSuffix().substring(0, 6).toUpperCase(Locale.ROOT)
                                + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), owner.jwt(),
                        "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        controlId = createControl(tenant, "Backups are tested");
    }

    @Test
    void createTicket_withControl_answersTheSummaryOnReadAndList() throws Exception {
        String ticketId = createTicket(boardId, "Test restore", controlId, null);

        mockMvc.perform(in(tenant, get(boardTickets(ticketId)), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.control.id").value(controlId))
                .andExpect(jsonPath("$.data.control.key").value("KCTL-01"))
                .andExpect(jsonPath("$.data.control.name").value("Backups are tested"));
        MvcResult list = mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets")
                        .param("sprintId", sprintId), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        String listJson = list.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(listJson, "$.data[0].control.id")).isEqualTo(controlId);
        assertThat(storedControl(ticketId)).isEqualTo(controlId);
    }

    @Test
    void createTicket_withoutControl_answersNullControl() throws Exception {
        String ticketId = createTicket(boardId, "Plain", null, null);

        mockMvc.perform(in(tenant, get(boardTickets(ticketId)), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.control").doesNotExist());
    }

    @Test
    void updateTicket_controlId_replacesTheStoredControl() throws Exception {
        String otherControl = createControl(tenant, "Patches are applied");
        String ticketId = createTicket(boardId, "Fix", controlId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(otherControl, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.control.id").value(otherControl));

        assertThat(storedControl(ticketId)).isEqualTo(otherControl);
    }

    @Test
    void updateTicket_nullControlId_keepsTheControl() throws Exception {
        String ticketId = createTicket(boardId, "Fix", controlId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(null, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.control.id").value(controlId));

        assertThat(storedControl(ticketId)).isEqualTo(controlId);
    }

    @Test
    void updateTicket_bodyWithoutTheControlFields_keepsTheControl() throws Exception {
        String ticketId = createTicket(boardId, "Fix", controlId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), "{\"title\":\"Renamed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Renamed"));

        assertThat(storedControl(ticketId)).isEqualTo(controlId);
    }

    @Test
    void updateTicket_clearControl_removesTheControl() throws Exception {
        String ticketId = createTicket(boardId, "Fix", controlId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(null, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.control").doesNotExist());

        assertThat(storedControl(ticketId)).isNull();
    }

    @Test
    void updateTicket_clearControlWithId_clearWinsAndTheIdIsNotChecked() throws Exception {
        String ticketId = createTicket(boardId, "Fix", controlId, null);

        // An unknown id would be refused with 422, so a 200 proves the clear flag wins before any check.
        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(),
                        updateBody(UUID.randomUUID().toString(), true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.control").doesNotExist());

        assertThat(storedControl(ticketId)).isNull();
    }

    @Test
    void createTicket_unknownControl_answers422() throws Exception {
        String unknown = UUID.randomUUID().toString();

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), owner.jwt(),
                        createBody("Bad", unknown, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_090"))
                .andExpect(jsonPath("$.error.errorValues.controlId").value(unknown));
    }

    @Test
    void createAndUpdateTicket_controlOfAnotherOrganization_answers422AndKeepsTheControl() throws Exception {
        String foreignControl = createControl(otherTenant, "Foreign control");
        String ticketId = createTicket(boardId, "Fix", controlId, null);

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), owner.jwt(),
                        createBody("Bad", foreignControl, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_090"));
        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(foreignControl, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_090"));

        assertThat(storedControl(ticketId)).isEqualTo(controlId);
    }

    @Test
    void listTickets_subTicketWithControl_carriesTheControlInTheNestedRow() throws Exception {
        String parentId = createTicket(boardId, "Parent", null, null);
        createTicket(boardId, "Child", controlId, parentId);

        MvcResult list = mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets")
                        .param("sprintId", sprintId), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();

        String listJson = list.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(listJson, "$.data[0].subTickets[0].control.id")).isEqualTo(controlId);
    }

    @Test
    void getTicket_asGuest_answersNullControlWhileTheIdStaysStored() throws Exception {
        String ticketId = createTicket(boardId, "Fix", controlId, null);
        OrganizationMember guest = createActiveMember(tenant.organization(), tenant.domain(),
                OrganizationMemberRole.MEMBER);
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), owner.jwt(),
                        "{\"userId\":\"" + guest.getUser().getId() + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().is2xxSuccessful());
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = 'GUEST' WHERE user_id = ?::uuid",
                guest.getUser().getId());

        mockMvc.perform(in(tenant, get(boardTickets(ticketId)), jwtOf(guest.getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(ticketId))
                .andExpect(jsonPath("$.data.control").doesNotExist());
        assertThat(storedControl(ticketId)).isEqualTo(controlId);
    }

    @Test
    void listTickets_controlIdFilter_listsSubTicketsOnTheirOwnRows() throws Exception {
        String parentId = createTicket(boardId, "Parent", controlId, null);
        createTicket(boardId, "Child", controlId, parentId);
        createTicket(boardId, "Unrelated", null, null);
        String otherControl = createControl(tenant, "Other control");
        createTicket(boardId, "Elsewhere", otherControl, null);

        MvcResult list = mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets")
                        .param("sprintId", sprintId).param("controlId", controlId), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();

        List<String> titles = JsonPath.read(list.getResponse().getContentAsString(), "$.data[*].title");
        assertThat(titles).containsExactlyInAnyOrder("Parent", "Child");
    }

    @Test
    void listAllTickets_controlIdFilter_listsSubTicketsOnTheirOwnRowsAndCarriesNoControl() throws Exception {
        String parentId = createTicket(boardId, "Parent", null, null);
        createTicket(boardId, "Child", controlId, parentId);
        createTicket(boardId, "Unrelated", null, null);

        MvcResult list = mockMvc.perform(in(tenant, get(TICKETS).param("controlId", controlId), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();

        String listJson = list.getResponse().getContentAsString();
        List<String> titles = JsonPath.read(listJson, "$.data[*].title");
        // The sub-ticket sits on its own row although its parent has no control.
        assertThat(titles).containsExactly("Child");
        // The all-tickets row has no control summary, only the filter.
        mockMvc.perform(in(tenant, get(TICKETS).param("controlId", controlId), owner.jwt(), null))
                .andExpect(jsonPath("$.data[0].control").doesNotExist());
    }

    @Test
    void listAllTickets_withoutFilter_carriesNoControl() throws Exception {
        createTicket(boardId, "Linked", controlId, null);

        mockMvc.perform(in(tenant, get(TICKETS), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].control").doesNotExist());
    }

    @Test
    void getBacklog_ticketWithControl_carriesNoControl() throws Exception {
        String backlogId = read(mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/backlog"),
                        owner.jwt(), null))
                .andExpect(status().isOk()).andReturn(), "$.data.id");
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), owner.jwt(),
                        "{\"title\":\"Backlog item\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\","
                                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"backlogId\":\"" + backlogId
                                + "\",\"controlId\":\"" + controlId + "\"}"))
                .andExpect(status().is2xxSuccessful());

        mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/backlog"), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tickets[0].title").value("Backlog item"))
                .andExpect(jsonPath("$.data.tickets[0].control").doesNotExist());
    }

    @Test
    void deleteControl_afterLinking_unlinksTheTicketAndReadsAsNoControl() throws Exception {
        String ticketId = createTicket(boardId, "Fix", controlId, null);

        mockMvc.perform(in(tenant, delete("/kazan/compliance/controls/" + controlId),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().is2xxSuccessful());

        assertThat(storedControl(ticketId)).isNull();
        mockMvc.perform(in(tenant, get(boardTickets(ticketId)), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.control").doesNotExist());
    }

    // ---- helpers ----

    private String boardTickets(String ticketId) {
        return "/kazan/boards/" + boardId + "/tickets/" + ticketId;
    }

    private static String idField(String name, String id) {
        if (id == null) {
            return "\"" + name + "\":null";
        }
        return "\"" + name + "\":\"" + id + "\"";
    }

    private String createBody(String title, String control, String parentId) {
        String parent = "";
        if (parentId != null) {
            parent = ",\"parentTicketId\":\"" + parentId + "\"";
        }
        return "{\"title\":\"" + title + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\"TODO\","
                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"" + parent + ","
                + idField("controlId", control) + "}";
    }

    private String updateBody(String control, Boolean clearControl) {
        return "{" + idField("controlId", control) + ",\"clearControl\":" + clearControl + "}";
    }

    private String createTicket(String board, String title, String control, String parentId) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + board + "/tickets"), owner.jwt(),
                        createBody(title, control, parentId)))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private String createControl(Tenant inTenant, String name) throws Exception {
        return read(mockMvc.perform(in(inTenant, post("/kazan/compliance/controls"),
                        jwtOf(inTenant.admin().getUser()),
                        "{\"name\":\"" + name + "\",\"expected\":\"It holds\",\"weight\":5}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    // The stored control id of the ticket, read from the table so a hidden or unlinked control shows.
    private String storedControl(String ticketId) {
        return jdbcTemplate.queryForObject("SELECT control_id::text FROM kazan.tickets WHERE id = ?::uuid",
                String.class, ticketId);
    }
}
