package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.support.TicketFullPutBody;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;

/**
 * Expiration tickets over HTTP on the real application and database: an expiration created and read back with its
 * asset, the type rules on create and update, the tenant check on the asset, the full replacement an update makes
 * of the expiration details, the list columns, the cross-board list sorted by expiry, the asset name hidden
 * from a guest, and the reminders read.
 */
class TicketExpirationIT extends AbstractAgentIT {

    private static final String EXPIRES_AT = "2027-03-31T21:59:59Z";

    /** An expiry so far ahead that no reminder step has fallen due on the day the test runs. */
    private static final String FAR_EXPIRES_AT = "2099-03-31T21:59:59Z";

    private Tenant tenant;
    private String boardId;
    private String sprintId;
    private String assetId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "E" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), ownerJwt(tenant),
                "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        assetId = createAsset(tenant, "Wildcard certificate " + uniqueSuffix());
    }

    private String createAsset(Tenant owner, String name) throws Exception {
        return read(mockMvc.perform(in(owner, post("/kazan/compliance/assets"), jwtOf(owner.admin().getUser()),
                        ("{\"name\":\"%s\",\"category\":\"INFRASTRUCTURE\",\"ownerId\":\"%s\","
                                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"LOW\"}")
                                .formatted(name, owner.owner().getUser().getId())))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static String certificate(String asset) {
        return certificate(asset, EXPIRES_AT);
    }

    private static String certificate(String asset, String expiresAt) {
        String assetField = "";
        if (asset != null) {
            assetField = ",\"assetId\":\"" + asset + "\"";
        }
        return "{\"type\":\"CERTIFICATE\",\"expiresAt\":\"" + expiresAt + "\",\"firstReminderDays\":90,"
                + "\"renewalMonths\":12" + assetField + "}";
    }

    private String ticketBody(String type, String expiration) {
        return "{\"title\":\"Renew the wildcard certificate\",\"type\":\"" + type + "\",\"priority\":\"MEDIUM\","
                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\",\"expiration\":"
                + expiration + "}";
    }

    private String assignedExpirationTicketBody(String assigneeId, String expiration) {
        return "{\"title\":\"Renew the wildcard certificate\",\"type\":\"EXPIRATION\",\"priority\":\"MEDIUM\","
                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\",\"assigneeIds\":[\""
                + assigneeId + "\"],\"expiration\":" + expiration + "}";
    }

    private ResultActions postTicket(String body) throws Exception {
        return mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant), body));
    }

    private String createdExpirationTicket() throws Exception {
        return read(postTicket(ticketBody("EXPIRATION", certificate(assetId)))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    /** Reads the ticket, sends every field back with the given request fields replaced, and answers the update. */
    private ResultActions putTicket(String ticketId, String changes) throws Exception {
        String path = "/kazan/boards/" + boardId + "/tickets/" + ticketId;
        String stored = mockMvc.perform(in(tenant, get(path), ownerJwt(tenant), null))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return mockMvc.perform(in(tenant, put(path), ownerJwt(tenant), TicketFullPutBody.of(stored, changes)));
    }

    private String createdExpirationTicketKey(String expiresAt) throws Exception {
        return read(postTicket(ticketBody("EXPIRATION", certificate(null, expiresAt)))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.key");
    }

    private long ticketsOnBoard() {
        return count("SELECT count(*) FROM kazan.tickets WHERE board_id = ?::uuid", boardId);
    }

    @Test
    @DisplayName("An expiration ticket is created and read back with its details and its asset's key and name")
    void createAndGet_returnsTheExpirationWithItsAsset() throws Exception {
        // Arrange and Act
        String ticketId = createdExpirationTicket();

        // Assert
        mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("EXPIRATION"))
                .andExpect(jsonPath("$.data.expiration.type").value("CERTIFICATE"))
                .andExpect(jsonPath("$.data.expiration.expiresAt").value(EXPIRES_AT))
                .andExpect(jsonPath("$.data.expiration.firstReminderDays").value(90))
                .andExpect(jsonPath("$.data.expiration.renewalMonths").value(12))
                .andExpect(jsonPath("$.data.expiration.assetId").value(assetId))
                .andExpect(jsonPath("$.data.expiration.assetKey").isNotEmpty())
                .andExpect(jsonPath("$.data.expiration.assetName").isNotEmpty())
                .andExpect(jsonPath("$.data.expiration.previousTicketId").doesNotExist());
    }

    @Test
    @DisplayName("The board list shows the expiration type and expiry of an expiration ticket")
    void listTickets_showsExpirationTypeAndExpiry() throws Exception {
        // Arrange
        createdExpirationTicket();

        // Act and Assert
        mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets").param("sprintId", sprintId),
                        ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].expirationType").value("CERTIFICATE"))
                .andExpect(jsonPath("$.data[0].expiresAt").value(EXPIRES_AT));
    }

    @Test
    @DisplayName("The cross-board list sorted by expiry ascending shows the soonest expiry first")
    void listAllSortedByExpiry_returnsTheSoonestExpiryFirst() throws Exception {
        // Arrange: created in an order that neither the default newest-first order nor its reverse matches
        String soonest = createdExpirationTicketKey("2027-01-15T00:00:00Z");
        String latest = createdExpirationTicketKey("2027-09-30T00:00:00Z");
        String middle = createdExpirationTicketKey("2027-05-01T00:00:00Z");

        // Act
        MvcResult result = mockMvc.perform(in(tenant, get("/kazan/tickets").param("boardIds", boardId)
                                .param("types", "EXPIRATION").param("sortBy", "expiration.expiresAt")
                                .param("sortDirection", "asc"), ownerJwt(tenant), null))
                .andExpect(status().isOk()).andReturn();

        // Assert
        List<String> keys = JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
        assertThat(keys).containsExactly(soonest, middle, latest);
    }

    @Test
    @DisplayName("An EXPIRATION ticket without expiration details is refused with KAZ_VAL_116 and creates nothing")
    void createWithoutDetails_answers116() throws Exception {
        // Act and Assert
        postTicket(ticketBody("EXPIRATION", "null"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_116"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("Expiration details on a bug are refused with KAZ_VAL_117 and create nothing")
    void createBugWithDetails_answers117() throws Exception {
        // Act and Assert
        postTicket(ticketBody("BUG", certificate(null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_117"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("An asset of another organization is refused with KAZ_VAL_118 and creates nothing")
    void createWithForeignAsset_answers118() throws Exception {
        // Arrange: an asset of another tenant.
        String foreignAsset = createAsset(newTenant(), "Foreign certificate " + uniqueSuffix());

        // Act and Assert
        postTicket(ticketBody("EXPIRATION", certificate(foreignAsset)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_118"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("A first reminder outside 1 to 365 days is refused by the request's validation")
    void createWithFirstReminderOutOfRange_answers422() throws Exception {
        // Act and Assert
        postTicket(ticketBody("EXPIRATION", certificate(null).replace("\"firstReminderDays\":90",
                "\"firstReminderDays\":0")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        assertThat(ticketsOnBoard()).isZero();
    }

    @Test
    @DisplayName("An update replaces the expiration details whole: a null interval and asset are cleared")
    void update_replacesTheExpirationWhole() throws Exception {
        // Arrange
        String ticketId = createdExpirationTicket();

        // Act
        putTicket(ticketId, "{\"expiration\":{\"type\":\"SUBSCRIPTION\",\"expiresAt\":\"2028-01-15T22:59:59Z\","
                + "\"firstReminderDays\":30}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiration.type").value("SUBSCRIPTION"))
                .andExpect(jsonPath("$.data.expiration.renewalMonths").doesNotExist())
                .andExpect(jsonPath("$.data.expiration.assetId").doesNotExist());

        // Assert: the stored row holds the new details and no interval or asset.
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid "
                + "AND expiration_type::text = 'SUBSCRIPTION' AND expires_at = '2028-01-15T22:59:59Z'::timestamptz "
                + "AND expiration_first_reminder_days = 30 AND expiration_renewal_months IS NULL "
                + "AND expiration_asset_id IS NULL", ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A resend keeps the asset without checking it again")
    void resend_keepsTheAsset() throws Exception {
        // Arrange
        String ticketId = createdExpirationTicket();

        // Act and Assert
        putTicket(ticketId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiration.assetId").value(assetId));
    }

    @Test
    @DisplayName("An update without expiration details on an expiration ticket is refused with KAZ_VAL_116")
    void updateWithoutDetails_answers116() throws Exception {
        // Arrange
        String ticketId = createdExpirationTicket();

        // Act and Assert
        putTicket(ticketId, "{\"expiration\":null}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_116"));
    }

    @Test
    @DisplayName("An update that turns an expiration into a bug is refused with KAZ_VAL_115 and keeps it")
    void updateExpirationToBug_answers115() throws Exception {
        // Arrange
        String ticketId = createdExpirationTicket();

        // Act and Assert
        putTicket(ticketId, "{\"type\":\"BUG\",\"expiration\":null}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_115"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND type::text = 'EXPIRATION'",
                ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that turns a feature into an expiration is refused with KAZ_VAL_115 and keeps it")
    void updateFeatureToExpiration_answers115() throws Exception {
        // Arrange
        String ticketId = read(postTicket(ticketBody("FEATURE", "null"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act and Assert
        putTicket(ticketId, "{\"type\":\"EXPIRATION\",\"expiration\":" + certificate(null) + "}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_115"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND type::text = 'FEATURE' "
                + "AND expires_at IS NULL", ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An update that turns a drill into an expiration is refused with KAZ_VAL_115 and keeps the drill")
    void updateDrillToExpiration_answers115() throws Exception {
        // Arrange: a chaos experiment on the same board.
        String drill = "{\"type\":\"CHAOS_EXPERIMENT\",\"hypothesis\":\"Checkout stays up\","
                + "\"scope\":\"API pods in staging\",\"allowedFaults\":\"Kill one pod\","
                + "\"abortConditions\":\"Error rate above 5%\",\"rollback\":\"Scale back to three pods\"}";
        String body = ticketBody("DRILL", "null").replace("\"expiration\":null", "\"drill\":" + drill);
        String ticketId = read(postTicket(body).andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act and Assert
        putTicket(ticketId, "{\"type\":\"EXPIRATION\",\"drill\":null,\"expiration\":" + certificate(null) + "}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_115"));
        assertThat(count("SELECT count(*) FROM kazan.tickets WHERE id = ?::uuid AND type::text = 'DRILL' "
                + "AND drill_type::text = 'CHAOS_EXPERIMENT' AND expires_at IS NULL", ticketId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A guest reads the expiration with the asset id but without its key and name")
    void getAsGuest_hidesTheAssetKeyAndName() throws Exception {
        // Arrange: a board member whose organization role is GUEST.
        String ticketId = createdExpirationTicket();
        String guestUserId = tenant.member().getUser().getId().toString();
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + guestUserId + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().is2xxSuccessful());
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = 'GUEST' WHERE user_id = ?::uuid",
                guestUserId);

        // Act and Assert
        mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiration.assetId").value(assetId))
                .andExpect(jsonPath("$.data.expiration.assetKey").doesNotExist())
                .andExpect(jsonPath("$.data.expiration.assetName").doesNotExist());
    }

    @Test
    @DisplayName("A guest assigned to an expiration ticket reads its reminders: none sent, and the first reminder "
            + "and every fixed step closer to the expiry planned for the guest")
    void getRemindersAsGuest_answersSentAndPlanned() throws Exception {
        // Arrange: the member, an ACTIVE person whom the Everyone group gives Kazan, joins the board.
        String guestUserId = tenant.member().getUser().getId().toString();
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + guestUserId + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().is2xxSuccessful());
        // Arrange: a ticket assigned to the member expires far enough ahead that no step has fallen due yet.
        String ticketId = read(postTicket(assignedExpirationTicketBody(guestUserId,
                        certificate(assetId, FAR_EXPIRES_AT)))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        // Arrange: the member's organization role drops to GUEST, which still reaches Kazan.
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = 'GUEST' WHERE user_id = ?::uuid",
                guestUserId);

        // Act and Assert: nothing is sent yet; the 90-day first reminder and the fixed 30, 7, 1 and 0-day steps
        // are planned, soonest due first, each for the assigned guest only and named without an email address.
        mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/expiration-reminders"),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sent").isEmpty())
                .andExpect(jsonPath("$.data.planned.length()").value(5))
                .andExpect(jsonPath("$.data.planned[0].leadDays").value(90))
                .andExpect(jsonPath("$.data.planned[1].leadDays").value(30))
                .andExpect(jsonPath("$.data.planned[2].leadDays").value(7))
                .andExpect(jsonPath("$.data.planned[3].leadDays").value(1))
                .andExpect(jsonPath("$.data.planned[4].leadDays").value(0))
                .andExpect(jsonPath("$.data.planned[0].recipients.length()").value(1))
                .andExpect(jsonPath("$.data.planned[0].recipients[0].userId").value(guestUserId))
                .andExpect(jsonPath("$.data.planned[4].recipients[0].userId").value(guestUserId))
                .andExpect(jsonPath("$.data.planned[0].recipients[0].email").doesNotExist());
    }

    @Test
    @DisplayName("The reminders of a bug are refused with KAZ_VAL_119")
    void getRemindersOfABug_answers119() throws Exception {
        // Arrange: the ticket is a bug, which has no expiry.
        String ticketId = read(postTicket(ticketBody("BUG", "null")).andExpect(status().is2xxSuccessful())
                .andReturn(), "$.data.id");

        // Act and Assert: the owner asks for its reminders and is refused because it is not an expiration ticket.
        mockMvc.perform(in(tenant, get("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/expiration-reminders"),
                        ownerJwt(tenant), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_119"));
    }

    @Test
    @DisplayName("The reminders asked through a board of another organization answer 404")
    void getRemindersThroughAnotherOrganizationsBoard_answers404() throws Exception {
        // Arrange: an expiration ticket on this organization's board, and a board of another organization.
        String ticketId = createdExpirationTicket();
        Tenant other = newTenant();
        String otherBoardId = read(mockMvc.perform(in(other, post("/kazan/boards"), ownerJwt(other),
                        "{\"name\":\"Other board\",\"prefix\":\"O" + uniqueSuffix().substring(0, 8).toUpperCase()
                                + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        // Act and Assert: the ticket asked through the other organization's board is not found, as if missing.
        mockMvc.perform(in(tenant, get("/kazan/boards/" + otherBoardId + "/tickets/" + ticketId
                        + "/expiration-reminders"), ownerJwt(tenant), null))
                .andExpect(status().isNotFound());
    }
}
