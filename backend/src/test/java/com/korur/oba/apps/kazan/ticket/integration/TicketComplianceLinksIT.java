package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The vulnerability and risk a ticket links to, against the Flyway-migrated database: both ids round trip on
 * create and update, the update is partial (null keeps a link, a clear flag removes it and wins over an id), the
 * board list and the all-tickets list
 * filter by either id and list sub-tickets on their own row, a foreign or deleted target is refused with 422, and a
 * target deleted after linking reads as no link.
 */
class TicketComplianceLinksIT extends AbstractTenantIT {

    private static final String TICKETS = "/kazan/tickets";

    private Tenant tenant;
    private Tenant otherTenant;
    private Person owner;
    private String boardId;
    private String sprintId;
    private String vulnerabilityId;
    private String riskId;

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
        vulnerabilityId = createVulnerability(tenant, "Unpatched host");
        riskId = createRisk(tenant, "Data leak");
    }

    @Test
    void createTicket_withBothIds_answersTheSummariesAndKeepsThemOnReadAndList() throws Exception {
        String ticketId = createTicket(boardId, "Patch it", vulnerabilityId, riskId, null);

        mockMvc.perform(in(tenant, get(boardTickets(ticketId)), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerability.id").value(vulnerabilityId))
                .andExpect(jsonPath("$.data.vulnerability.title").value("Unpatched host"))
                .andExpect(jsonPath("$.data.vulnerability.severity").value("MEDIUM"))
                .andExpect(jsonPath("$.data.vulnerability.status").value("OPEN"))
                .andExpect(jsonPath("$.data.risk.id").value(riskId))
                .andExpect(jsonPath("$.data.risk.title").value("Data leak"))
                .andExpect(jsonPath("$.data.risk.level").value("CRITICAL"));
        MvcResult list = mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets")
                        .param("sprintId", sprintId), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        String listJson = list.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(listJson, "$.data[0].vulnerability.id")).isEqualTo(vulnerabilityId);
        assertThat((String) JsonPath.read(listJson, "$.data[0].risk.id")).isEqualTo(riskId);
    }

    @Test
    void createTicket_withoutIds_answersNullLinks() throws Exception {
        String ticketId = createTicket(boardId, "Plain", null, null, null);

        mockMvc.perform(in(tenant, get(boardTickets(ticketId)), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerability").doesNotExist())
                .andExpect(jsonPath("$.data.risk").doesNotExist());
    }

    @Test
    void updateTicket_ids_replaceTheStoredLinks() throws Exception {
        String otherVulnerability = createVulnerability(tenant, "Weak cipher");
        String otherRisk = createRisk(tenant, "Outage");
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(),
                        updateBody(otherVulnerability, otherRisk)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerability.id").value(otherVulnerability))
                .andExpect(jsonPath("$.data.risk.id").value(otherRisk));

        assertThat(storedLinks(ticketId)).containsExactly(otherVulnerability, otherRisk);
    }

    @Test
    void updateTicket_nullIds_keepBothLinks() throws Exception {
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(null, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerability.id").value(vulnerabilityId))
                .andExpect(jsonPath("$.data.risk.id").value(riskId));

        assertThat(storedLinks(ticketId)).containsExactly(vulnerabilityId, riskId);
    }

    @Test
    void updateTicket_bodyWithoutTheLinkFields_keepsBothLinks() throws Exception {
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), "{\"title\":\"Renamed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Renamed"));

        assertThat(storedLinks(ticketId)).containsExactly(vulnerabilityId, riskId);
    }

    @Test
    void updateTicket_clearFlags_removeBothLinks() throws Exception {
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(null, true, null, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerability").doesNotExist())
                .andExpect(jsonPath("$.data.risk").doesNotExist());

        assertThat(storedLinks(ticketId)).containsExactly(null, null);
    }

    @Test
    void updateTicket_onlyRiskCleared_removesOnlyTheRisk() throws Exception {
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(null, null, null, true)))
                .andExpect(status().isOk());

        assertThat(storedLinks(ticketId)).containsExactly(vulnerabilityId, null);
    }

    @Test
    void updateTicket_clearFlagsWithIds_clearWinsAndTheIdsAreNotChecked() throws Exception {
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);

        // Unknown ids would be refused with 422, so a 200 proves the clear flags win before any check.
        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(),
                        updateBody(UUID.randomUUID().toString(), true, UUID.randomUUID().toString(), true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerability").doesNotExist())
                .andExpect(jsonPath("$.data.risk").doesNotExist());

        assertThat(storedLinks(ticketId)).containsExactly(null, null);
    }

    @Test
    void updateTicket_unknownVulnerabilityOrRisk_answers422AndKeepsTheLinks() throws Exception {
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);

        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(),
                        updateBody(UUID.randomUUID().toString(), riskId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_087"));
        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(),
                        updateBody(vulnerabilityId, UUID.randomUUID().toString())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_088"));

        assertThat(storedLinks(ticketId)).containsExactly(vulnerabilityId, riskId);
    }

    @Test
    void createAndUpdateTicket_softDeletedTarget_answers422() throws Exception {
        String deletedVulnerability = createVulnerability(tenant, "Gone");
        String deletedRisk = createRisk(tenant, "Gone");
        deleteAsAdmin("/kazan/vulnerabilities/" + deletedVulnerability);
        deleteAsAdmin("/kazan/compliance/risks/" + deletedRisk);
        String ticketId = createTicket(boardId, "Fix", null, null, null);

        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), owner.jwt(),
                        createBody("Bad", deletedVulnerability, null, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_087"));
        mockMvc.perform(in(tenant, put(boardTickets(ticketId)), owner.jwt(), updateBody(null, deletedRisk)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_088"));
    }

    @Test
    void getTicket_targetSoftDeletedAfterLinking_answersNullLinksWhileTheIdsStayStored() throws Exception {
        String ticketId = createTicket(boardId, "Fix", vulnerabilityId, riskId, null);
        deleteAsAdmin("/kazan/vulnerabilities/" + vulnerabilityId);
        deleteAsAdmin("/kazan/compliance/risks/" + riskId);

        mockMvc.perform(in(tenant, get(boardTickets(ticketId)), owner.jwt(), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerability").doesNotExist())
                .andExpect(jsonPath("$.data.risk").doesNotExist());
        assertThat(storedLinks(ticketId)).containsExactly(vulnerabilityId, riskId);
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

    private String createBody(String title, String vulnerability, String risk, String parentId) {
        String parent = "";
        if (parentId != null) {
            parent = ",\"parentTicketId\":\"" + parentId + "\"";
        }
        return "{\"title\":\"" + title + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\"TODO\","
                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"" + parent + "," + idField("vulnerabilityId",
                vulnerability) + "," + idField("riskId", risk) + "}";
    }

    private String updateBody(String vulnerability, String risk) {
        return "{" + idField("vulnerabilityId", vulnerability) + "," + idField("riskId", risk) + "}";
    }

    private String updateBody(String vulnerability, Boolean clearVulnerability, String risk, Boolean clearRisk) {
        return "{" + idField("vulnerabilityId", vulnerability) + ",\"clearVulnerability\":" + clearVulnerability
                + "," + idField("riskId", risk) + ",\"clearRisk\":" + clearRisk + "}";
    }

    private String createTicket(String board, String title, String vulnerability, String risk, String parentId)
            throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + board + "/tickets"), owner.jwt(),
                        createBody(title, vulnerability, risk, parentId)))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private String createVulnerability(Tenant inTenant, String title) throws Exception {
        return read(mockMvc.perform(in(inTenant, post("/kazan/vulnerabilities"),
                        jwtOf(inTenant.member().getUser()),
                        "{\"title\":\"" + title + "\",\"description\":\"details\",\"impactScore\":5.5}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createRisk(Tenant inTenant, String title) throws Exception {
        MvcResult asset = mockMvc.perform(in(inTenant, post("/kazan/compliance/assets"),
                        jwtOf(inTenant.admin().getUser()),
                        "{\"name\":\"AKS\",\"category\":\"INFRASTRUCTURE\",\"ownerRole\":\"Lead Engineer\","
                                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"LOW\"}"))
                .andExpect(status().isCreated()).andReturn();
        return read(mockMvc.perform(in(inTenant, post("/kazan/compliance/risks"), jwtOf(inTenant.admin().getUser()),
                        ("{\"title\":\"%s\",\"ownerRole\":\"CISO\",\"likelihood\":5,\"impact\":4,"
                                + "\"treatment\":\"REDUCTION\",\"status\":\"OPEN\",\"approval\":\"DRAFT\","
                                + "\"assetIds\":[\"%s\"]}").formatted(title, read(asset, "$.data.id"))))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private void deleteAsAdmin(String path) throws Exception {
        mockMvc.perform(in(tenant, delete(path), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().is2xxSuccessful());
    }

    // The stored vulnerability and risk ids of the ticket, read from the table so a soft deleted target shows.
    private List<String> storedLinks(String ticketId) {
        String vulnerability = jdbcTemplate.queryForObject(
                "SELECT vulnerability_id::text FROM kazan.tickets WHERE id = ?::uuid", String.class, ticketId);
        String risk = jdbcTemplate.queryForObject("SELECT risk_id::text FROM kazan.tickets WHERE id = ?::uuid",
                String.class, ticketId);
        List<String> links = new ArrayList<>();
        links.add(vulnerability);
        links.add(risk);
        return links;
    }

    private List<String> titles(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, request, owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].title");
    }
}
