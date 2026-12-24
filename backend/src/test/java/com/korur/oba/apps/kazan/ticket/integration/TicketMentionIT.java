package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import org.awaitility.Awaitility;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.support.TicketFullPutBody;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.support.AbstractTenantIT;

import static com.korur.oba.shrine.mention.mock_data.MentionMocks.entityToken;
import static com.korur.oba.shrine.mention.mock_data.MentionMocks.userToken;

/**
 * Purpose:
 * Saves ticket descriptions through the endpoints of the real application and reads what their mentions became: the
 * stored rows, the "Mentioned in" list of each target and the inbox of a named user.
 *
 * Bigger picture:
 * Only the real stack shows that a save, a delete and a restore of a ticket keep its mentions and their read rules
 * together. Each test makes its own organization, so a database shared with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Mentions in ticket descriptions")
class TicketMentionIT extends AbstractTenantIT {

    private Tenant tenant;
    // A signed-in MEMBER who creates the board and so is the only person on it.
    private Person author;
    private String boardId;
    private String sprintId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        author = signIn(tenant, "author");
        boardId = createBoard(author);
        sprintId = createSprint(author, boardId);
    }

    @Test
    @DisplayName("A description that mentions a policy is listed under that policy after create")
    void mentionOnCreate_isListedUnderThePolicy() throws Exception {
        // Arrange: a policy the author can read.
        UUID policy = createPolicy();

        // Act: the author creates a ticket that mentions it.
        String ticket = createTicket("See " + entityToken(MentionEntityType.COMPLIANCE_POLICY, policy));

        // Assert: the policy lists the ticket.
        mentionedInPolicy(policy).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].source.id").value(ticket));
    }

    @Test
    @DisplayName("A mention added by an update is listed under the policy")
    void mentionAddedByAnUpdate_isListedUnderThePolicy() throws Exception {
        // Arrange: a policy and a ticket that does not mention it.
        UUID policy = createPolicy();
        String ticket = createTicket("No mention");

        // Act: the author adds the mention to the description.
        putDescription(ticket, "\"See " + entityToken(MentionEntityType.COMPLIANCE_POLICY, policy) + "\"");

        // Assert: the policy lists the ticket.
        mentionedInPolicy(policy).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].source.id").value(ticket));
    }

    @Test
    @DisplayName("A deleted ticket is hidden under its target and its mention rows stay")
    void deletedTicket_isHiddenAndKeepsItsRows() throws Exception {
        // Arrange: a ticket that is listed under a policy.
        UUID policy = createPolicy();
        String ticket = createTicket(entityToken(MentionEntityType.COMPLIANCE_POLICY, policy));
        mentionedInPolicy(policy).andExpect(jsonPath("$.data.length()").value(1));
        List<String> rowsBefore = storedRowIds(ticket);

        // Act: the author deletes the ticket.
        deleteTicket(ticket);

        // Assert: the policy no longer lists the ticket, and its one mention row is unchanged.
        mentionedInPolicy(policy).andExpect(jsonPath("$.data.length()").value(0));
        assertThat(rowsBefore).hasSize(1);
        assertThat(storedRowIds(ticket)).isEqualTo(rowsBefore);
    }

    @Test
    @DisplayName("A restored ticket is listed again with the same rows, without a save")
    void restoredTicket_isListedAgain() throws Exception {
        // Arrange: a deleted ticket that mentioned a policy.
        UUID policy = createPolicy();
        String ticket = createTicket(entityToken(MentionEntityType.COMPLIANCE_POLICY, policy));
        List<String> rowsBefore = storedRowIds(ticket);
        deleteTicket(ticket);
        mentionedInPolicy(policy).andExpect(jsonPath("$.data.length()").value(0));

        // Act: the author restores the ticket.
        mockMvc.perform(in(tenant, post(ticketPath(ticket) + "/restore"), author.jwt(), null))
                .andExpect(status().isOk());

        // Assert: the policy lists the ticket again, from the same mention row.
        mentionedInPolicy(policy).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].source.id").value(ticket));
        assertThat(rowsBefore).hasSize(1);
        assertThat(storedRowIds(ticket)).isEqualTo(rowsBefore);
    }

    @Test
    @DisplayName("A board member named in a description is told once, and saving the same text again tells nobody")
    void namedBoardMember_isToldOnce() throws Exception {
        // Arrange: the member joins the board.
        UUID member = tenant.member().getUser().getId();
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), author.jwt(),
                        "{\"userId\":\"" + member + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().is2xxSuccessful());

        // Act: the author names the member in a new ticket.
        String ticket = createTicket("Ask " + userToken(member));

        // Assert: one notification arrives, and two seconds after the second save it is still the only one.
        Awaitility.await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(mentionNotices(member)).isEqualTo(1));
        putDescription(ticket, "\"Ask " + userToken(member) + "\"");
        Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(mentionNotices(member)).isEqualTo(1));
    }

    @Test
    @DisplayName("A ticket the author cannot read is dropped, the save succeeds and a readable target is stored")
    void unreadableTicket_isDroppedAndTheRestIsStored() throws Exception {
        // Arrange: a colleague's ticket on a board the author is not on.
        Person colleague = signIn(tenant, "colleague");
        String foreignBoard = createBoard(colleague);
        String foreignTicket = createTicket(colleague, foreignBoard, createSprint(colleague, foreignBoard), "Hidden");
        UUID policy = createPolicy();

        // Act: the create, which answers 2xx, names both.
        String ticket = createTicket(entityToken(MentionEntityType.TICKET, UUID.fromString(foreignTicket)) + " "
                + entityToken(MentionEntityType.COMPLIANCE_POLICY, policy));

        // Assert: only the mention of the policy is stored.
        assertThat(storedTargets(ticket)).containsExactly("COMPLIANCE_POLICY:" + policy);
    }

    @Test
    @DisplayName("Clearing the description removes the mention rows of the ticket")
    void clearedDescription_removesTheRows() throws Exception {
        // Arrange: a ticket with a stored mention of a policy.
        UUID policy = createPolicy();
        String ticket = createTicket(entityToken(MentionEntityType.COMPLIANCE_POLICY, policy));
        assertThat(storedTargets(ticket)).containsExactly("COMPLIANCE_POLICY:" + policy);

        // Act: the author clears the description.
        putDescription(ticket, "null");

        // Assert: the ticket has no stored mentions left.
        assertThat(storedTargets(ticket)).isEmpty();
    }

    // A board with a prefix no other test uses; its creator is its only member.
    private String createBoard(Person creator) throws Exception {
        String prefix = "N" + uniqueSuffix().substring(0, 8).toUpperCase(Locale.ROOT);
        MvcResult board = mockMvc.perform(in(tenant, post("/kazan/boards"), creator.jwt(),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        return read(board, "$.data.id");
    }

    private String createSprint(Person creator, String board) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + board + "/sprints"), creator.jwt(),
                        "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private String createTicket(String description) throws Exception {
        return createTicket(author, boardId, sprintId, description);
    }

    private String createTicket(Person creator, String board, String sprint, String description) throws Exception {
        String body = "{\"title\":\"Mentions\",\"description\":\"" + description + "\",\"type\":\"FEATURE\","
                + "\"priority\":\"MEDIUM\",\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprint + "\"}";
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + board + "/tickets"), creator.jwt(), body))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    // A policy the tenant's admin writes, which every member may read.
    private UUID createPolicy() throws Exception {
        String body = "{\"title\":\"Access control\",\"ownerId\":\"" + tenant.admin().getUser().getId()
                + "\",\"body\":\"Protect information.\",\"controlIds\":[]}";
        MvcResult policy = mockMvc.perform(in(tenant, post("/kazan/compliance/policies"),
                        jwtOf(tenant.admin().getUser()), body))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(read(policy, "$.data.id"));
    }

    private String ticketPath(String ticketId) {
        return "/kazan/boards/" + boardId + "/tickets/" + ticketId;
    }

    // The full update a client sends after reading the ticket, with the description replaced by the given JSON value.
    private void putDescription(String ticketId, String descriptionJson) throws Exception {
        String detail = mockMvc.perform(in(tenant, get(ticketPath(ticketId)), author.jwt(), null))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mockMvc.perform(in(tenant, put(ticketPath(ticketId)), author.jwt(),
                        TicketFullPutBody.of(detail, "{\"description\":" + descriptionJson + "}")))
                .andExpect(status().isOk());
    }

    private void deleteTicket(String ticketId) throws Exception {
        mockMvc.perform(in(tenant, delete(ticketPath(ticketId)), author.jwt(), null)).andExpect(status().isOk());
    }

    // What the author sees under "Mentioned in" of the policy.
    private ResultActions mentionedInPolicy(UUID policyId) throws Exception {
        return mockMvc.perform(in(tenant, get("/mentions/mentioned-in?type=COMPLIANCE_POLICY&id=" + policyId),
                author.jwt(), null)).andExpect(status().isOk());
    }

    // The stored targets of a ticket, each as TYPE:id.
    private List<String> storedTargets(String ticketId) {
        return jdbcTemplate.queryForList("SELECT target_type || ':' || target_id FROM shrine.entity_mentions "
                        + "WHERE organization_id = ? AND source_type = 'TICKET' AND source_id = ?::uuid",
                String.class, tenant.organization().getId(), ticketId);
    }

    private List<String> storedRowIds(String ticketId) {
        return jdbcTemplate.queryForList("SELECT id::text FROM shrine.entity_mentions "
                        + "WHERE organization_id = ? AND source_type = 'TICKET' AND source_id = ?::uuid ORDER BY id",
                String.class, tenant.organization().getId(), ticketId);
    }

    // How many notifications about a mention the user has.
    private long mentionNotices(UUID recipientId) {
        return count("SELECT count(*) FROM shrine.inbox_notifications WHERE organization_id = ? "
                + "AND recipient_id = ? AND kind::text = 'MENTIONED'", tenant.organization().getId(), recipientId);
    }
}
