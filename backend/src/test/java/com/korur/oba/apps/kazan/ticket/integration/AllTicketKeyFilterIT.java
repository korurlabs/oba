package com.korur.oba.apps.kazan.ticket.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.Collections;
import java.util.List;
import java.util.Locale;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The exact key filters of the cross-board ticket list, which replace the by-key lookups: key and
 * keys match whole keys with case ignored, list sub-tickets as well, stay within the caller's
 * boards of the request's organization and combine with the other filters; search stays partial
 * and takes the LIKE wildcards literally.
 */
class AllTicketKeyFilterIT extends AbstractTenantIT {

    private static final String TICKETS = "/kazan/tickets";

    private Tenant tenant;
    private Tenant otherTenant;
    private Person owner;
    private Person outsider;
    private String prefix;
    private String boardId;
    private String otherBoardId;
    private String sprintId;
    private String percentKey;
    private String plainKey;
    private String subKey;
    private String otherBoardKey;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        otherTenant = newTenant();
        owner = signIn(tenant, "owner");
        outsider = signIn(tenant, "outsider");
        // The owner sits in a second organization too, so a header of it must not reach the tickets.
        createMember(otherTenant.organization(), owner.user(), OrganizationMemberRole.MEMBER,
                OrganizationMemberStatus.ACTIVE);

        prefix = "K" + uniqueSuffix().substring(0, 6).toUpperCase(Locale.ROOT);
        boardId = createBoard(prefix);
        otherBoardId = createBoard("O" + uniqueSuffix().substring(0, 6).toUpperCase(Locale.ROOT));
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), owner.jwt(),
                        "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        String otherSprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + otherBoardId + "/sprints"),
                        owner.jwt(), "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");

        percentKey = createTicket(boardId, sprintId, "Rollout 100% done", "TODO", null);
        plainKey = createTicket(boardId, sprintId, "Rollout 1000 nodes", "DONE", null);
        subKey = createTicket(boardId, sprintId, "Sub task", "TODO", idOf(percentKey));
        otherBoardKey = createTicket(otherBoardId, otherSprintId, "Elsewhere", "TODO", null);
    }

    @Test
    void keyFilter_inAnyCaseAndPadded_listsOnlyThatTicket() throws Exception {
        assertThat(keys("key", "  " + percentKey.toLowerCase(Locale.ROOT) + " ")).containsExactly(percentKey);
        assertThat(keys("key", plainKey)).containsExactly(plainKey);
    }

    @Test
    void keyFilter_isExactSoNoPartOfAKeyMatches() throws Exception {
        assertThat(keys("key", prefix)).isEmpty();
        assertThat(keys("key", prefix + "-")).isEmpty();
        assertThat(keys("key", prefix + "-%")).as("a wildcard is no wildcard").isEmpty();
        assertThat(keys("key", prefix + "-_")).as("an underscore is no wildcard").isEmpty();
        assertThat(keys("key", "NOPE-1")).isEmpty();
        assertThat(keys("key", "  ")).as("a blank key is no filter").contains(percentKey, plainKey, otherBoardKey);
    }

    @Test
    void searchFilter_staysPartial() throws Exception {
        assertThat(keys("search", prefix.toLowerCase(Locale.ROOT) + "-"))
                .containsExactlyInAnyOrder(percentKey, plainKey);
    }

    @Test
    void keyFilter_listsASubTicketThatTheUnfilteredListNestsUnderItsParent() throws Exception {
        assertThat(keys("boardIds", boardId)).containsExactlyInAnyOrder(percentKey, plainKey);
        assertThat(keys("key", subKey)).containsExactly(subKey);
        assertThat(keys("keys", subKey + "," + percentKey)).containsExactlyInAnyOrder(subKey, percentKey);
    }

    @Test
    void keysFilter_matchesEachKeyExactlyInAnyCaseAndLeavesOutTheUnknown() throws Exception {
        assertThat(keys("keys", plainKey.toLowerCase(Locale.ROOT) + ",NOPE-1," + otherBoardKey + "," + plainKey
                + "," + prefix)).containsExactlyInAnyOrder(plainKey, otherBoardKey);
    }

    @Test
    void keysFilter_moreThanAHundredKeys_answers422() throws Exception {
        String hundredAndOne = String.join(",", Collections.nCopies(101, percentKey));
        mockMvc.perform(in(tenant, get(TICKETS).param("keys", hundredAndOne), owner.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    void keyFilter_longerThanAStoredKey_answers422() throws Exception {
        mockMvc.perform(in(tenant, get(TICKETS).param("key", "K".repeat(51)), owner.jwt(), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    void keyFilters_ofAnotherOrganizationOrABoardTheCallerIsNotOn_listNothing() throws Exception {
        // The same user with the header of the other organization.
        MvcResult other = mockMvc.perform(in(otherTenant, get(TICKETS).param("key", percentKey), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(keysOf(other)).isEmpty();
        MvcResult otherKeys = mockMvc.perform(in(otherTenant, get(TICKETS).param("keys", percentKey + "," + subKey),
                        owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        assertThat(keysOf(otherKeys)).isEmpty();

        // A member of the organization who is on none of the boards.
        MvcResult notOnTheBoard = mockMvc.perform(in(tenant, get(TICKETS).param("key", percentKey), outsider.jwt(),
                        null))
                .andExpect(status().isOk()).andReturn();
        assertThat(keysOf(notOnTheBoard)).isEmpty();
    }

    @Test
    void keyFilters_combineWithTheOtherFiltersWithAnd() throws Exception {
        assertThat(keys(get(TICKETS).param("key", plainKey).param("statuses", "DONE"))).containsExactly(plainKey);
        assertThat(keys(get(TICKETS).param("key", plainKey).param("statuses", "TODO"))).isEmpty();
        assertThat(keys(get(TICKETS).param("key", plainKey).param("boardIds", otherBoardId))).isEmpty();
        assertThat(keys(get(TICKETS).param("keys", percentKey + "," + plainKey).param("search", "100%")))
                .containsExactly(percentKey);
        assertThat(keys(get(TICKETS).param("key", percentKey).param("keys", plainKey)))
                .as("key and keys both apply").isEmpty();
    }

    @Test
    void searchFilter_takesLikeWildcardsLiterally() throws Exception {
        assertThat(keys("search", "100%")).containsExactly(percentKey);
        assertThat(keys("search", "%")).as("a lone percent sign matches only a literal one")
                .containsExactly(percentKey);
        assertThat(keys("search", "rollout_1")).as("an underscore is not a single-character wildcard").isEmpty();
        assertThat(keys("search", "ROLLOUT 10")).as("case ignored").containsExactlyInAnyOrder(percentKey, plainKey);
    }

    private List<String> keys(String param, String value) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(TICKETS).param(param, value), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        return keysOf(result);
    }

    private List<String> keys(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, request, owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        return keysOf(result);
    }

    private static List<String> keysOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
    }

    private String idOf(String key) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(TICKETS).param("key", key), owner.jwt(), null))
                .andExpect(status().isOk()).andReturn();
        List<String> ids = JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].id");
        assertThat(ids).hasSize(1);
        return ids.get(0);
    }

    private String createBoard(String boardPrefix) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/boards"), owner.jwt(),
                        "{\"name\":\"Keys " + boardPrefix + "\",\"prefix\":\"" + boardPrefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    private String createTicket(String board, String sprint, String title, String ticketStatus, String parentId)
            throws Exception {
        String parent = parentId == null ? "" : ",\"parentTicketId\":\"" + parentId + "\"";
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + board + "/tickets"), owner.jwt(),
                        "{\"title\":\"" + title + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\""
                                + ticketStatus + "\",\"missionRank\":\"M\",\"sprintId\":\"" + sprint + "\"" + parent
                                + "}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.key");
    }
}
