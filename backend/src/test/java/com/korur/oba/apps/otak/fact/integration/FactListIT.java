package com.korur.oba.apps.otak.fact.integration;

// 1. Framework-level
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.support.RequestStatements;

/**
 * Purpose:
 * Tests over HTTP which facts and versions an administrator gets in the list, how they are split over pages, and who
 * is refused.
 *
 * Bigger picture:
 * Covers what only the real access checks, paging and stored versions can show about the list. The keys differ only in
 * their last letter, so the expected order is the same under every collation of the database.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactListIT extends AbstractAgentIT {

    private static final String KEY_A = "SAMPLE-KEY-A";
    private static final String KEY_B = "SAMPLE-KEY-B";
    private static final String KEY_C = "SAMPLE-KEY-C";
    private static final String KEY_D = "SAMPLE-KEY-D";
    private static final String KEY_E = "SAMPLE-KEY-E";
    private static final String APPROVE = "approve";
    private static final String RETIRE = "retire";
    private static final ObjectMapper JSON = new ObjectMapper();

    private Tenant tenant;
    private RequestPostProcessor admin;
    private LocalDate endDate;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        admin = jwtOf(tenant.admin().getUser());
        endDate = LocalDate.now(ZoneOffset.UTC).plusDays(30);
    }

    // A key that the organization already has gets its next version.
    private UUID aProposal(Tenant organization, String key) throws Exception {
        String body = JSON.writeValueAsString(Map.of("key", key, "text", "Sample text", "source", "Sample source",
                "endDate", endDate.toString(), "visibility", "INTERNAL", "ownerUserId", ownerUserId(organization)));
        MvcResult proposal = mockMvc.perform(in(organization, post("/otak/facts"), ownerJwt(organization), body))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(read(proposal, "$.data.id"));
    }

    private void decide(UUID versionId, String decision) throws Exception {
        mockMvc.perform(in(tenant, post("/otak/facts/versions/" + versionId + "/" + decision), ownerJwt(tenant), null))
                .andExpect(status().isOk());
    }

    private UUID anApprovedVersion(String key) throws Exception {
        UUID versionId = aProposal(tenant, key);
        decide(versionId, APPROVE);
        return versionId;
    }

    private String anAgentWithOtak() {
        return createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "OTAK");
    }

    private RequestPostProcessor tokenOf(String agentId) throws Exception {
        String token = issueToken(tenant, agentId);
        return (MockHttpServletRequest request) -> {
            request.addHeader("Authorization", "Bearer " + token);
            return request;
        };
    }

    // The query is empty or starts with a question mark.
    private ResultActions listFacts(String query, RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(in(tenant, get("/otak/facts" + query), caller, null));
    }

    // Only the statements of this request count, not those of a scheduled job that runs beside it.
    private int countStatementsOfAPageOf(int amount) throws Exception {
        return RequestStatements.ranBy(() -> listFacts("?amount=" + amount, admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(amount))).size();
    }

    @Nested
    @DisplayName("Splitting the facts of an organization over pages")
    class PagesOfFacts {

        @Test
        @DisplayName("Three facts with two per page are split over two pages in the order of their keys")
        void threeFactsTwoPerPage_areSplitInKeyOrder() throws Exception {
            // Arrange: three facts, proposed in another order than that of their keys.
            aProposal(tenant, KEY_C);
            aProposal(tenant, KEY_A);
            aProposal(tenant, KEY_B);

            // Act: an admin opens both pages.
            ResultActions firstPage = listFacts("?page=1&amount=2", admin);
            ResultActions secondPage = listFacts("?page=2&amount=2", admin);

            // Assert: the first page holds the first two keys, and the second page the last one.
            firstPage.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].key", contains(KEY_A, KEY_B)))
                    .andExpect(jsonPath("$.pagination.currentPage").value(1))
                    .andExpect(jsonPath("$.pagination.pageSize").value(2))
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.pagination.totalPages").value(2))
                    .andExpect(jsonPath("$.pagination.last").value(false));
            secondPage.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].key", contains(KEY_C)))
                    .andExpect(jsonPath("$.pagination.currentPage").value(2))
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.pagination.totalPages").value(2))
                    .andExpect(jsonPath("$.pagination.last").value(true));
        }

        @Test
        @DisplayName("A page after the last one is empty and still tells how many facts there are")
        void pageAfterTheLast_isEmpty() throws Exception {
            // Arrange: three facts, which fill two pages of two.
            aProposal(tenant, KEY_A);
            aProposal(tenant, KEY_B);
            aProposal(tenant, KEY_C);

            // Act: an admin opens the third page.
            ResultActions answer = listFacts("?page=3&amount=2", admin);

            // Assert: the page holds no fact, and the totals are those of all facts.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(jsonPath("$.pagination.empty").value(true))
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.pagination.totalPages").value(2));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"?page=0", "?amount=0", "?amount=51"})
        @DisplayName("A page below 1 or an amount outside 1 to 50 is refused as invalid input")
        void pagingOutOfRange_isRefusedAsInvalid(String query) throws Exception {
            // Act: an admin asks for a page that cannot exist, or for too few or too many facts.
            ResultActions answer = listFacts(query, admin);

            // Assert: the request is refused as invalid.
            answer.andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @Test
        @DisplayName("A larger page of facts asks the database no more questions than a small one")
        void pageOfTwoAndPageOfFive_runTheSameNumberOfStatements() throws Exception {
            // Arrange: five facts with a version each.
            for (String key : List.of(KEY_A, KEY_B, KEY_C, KEY_D, KEY_E)) {
                aProposal(tenant, key);
            }
            // The first request fills the caches, as on a running server.
            countStatementsOfAPageOf(2);

            // Act: an admin opens a page of two facts, and one of five.
            int statementsForTwo = countStatementsOfAPageOf(2);
            int statementsForFive = countStatementsOfAPageOf(5);

            // Assert: both pages took the same number of statements.
            assertThat(statementsForFive).as("statements for 5 vs 2 facts").isEqualTo(statementsForTwo);
        }
    }

    @Nested
    @DisplayName("Showing every version of the organization's own facts")
    class VersionsOfFacts {

        @Test
        @DisplayName("A fact shows its proposed, approved and retired versions together, newest first")
        void factWithEveryStatus_showsAllVersionsNewestFirst() throws Exception {
            // Arrange: version 2 was approved after version 1, which retired version 1, and version 3 is proposed.
            UUID retiredId = anApprovedVersion(KEY_A);
            UUID approvedId = anApprovedVersion(KEY_A);
            UUID proposedId = aProposal(tenant, KEY_A);

            // Act: an admin lists the facts.
            ResultActions answer = listFacts("", admin);

            // Assert: the one fact holds its three versions, and counts once in the total.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(1))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").isNotEmpty())
                    .andExpect(jsonPath("$.data[0].key").value(KEY_A))
                    .andExpect(jsonPath("$.data[0].versions[*].id",
                            contains(proposedId.toString(), approvedId.toString(), retiredId.toString())))
                    .andExpect(jsonPath("$.data[0].versions[*].versionNumber", contains(3, 2, 1)))
                    .andExpect(jsonPath("$.data[0].versions[*].status", contains("PROPOSED", "APPROVED", "RETIRED")));
            // A version in the list has the same fields as a version that is read by its key.
            answer.andExpect(jsonPath("$.data[0].versions[0].key").value(KEY_A))
                    .andExpect(jsonPath("$.data[0].versions[0].text").value("Sample text"))
                    .andExpect(jsonPath("$.data[0].versions[0].source").value("Sample source"))
                    .andExpect(jsonPath("$.data[0].versions[0].endDate").value(endDate.toString()))
                    .andExpect(jsonPath("$.data[0].versions[0].visibility").value("INTERNAL"))
                    .andExpect(jsonPath("$.data[0].versions[0].createdAt").isNotEmpty());
        }

        @Test
        @DisplayName("A fact that has only a proposed or only a retired version is listed too")
        void factWithoutApprovedVersion_isListed() throws Exception {
            // Arrange: one fact was only proposed, and the proposal of another one was declined.
            aProposal(tenant, KEY_A);
            decide(aProposal(tenant, KEY_B), RETIRE);

            // Act: an admin lists the facts.
            ResultActions answer = listFacts("", admin);

            // Assert: both facts are listed, each with its only version.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].key", contains(KEY_A, KEY_B)))
                    .andExpect(jsonPath("$.data[0].versions[*].status", contains("PROPOSED")))
                    .andExpect(jsonPath("$.data[1].versions[*].status", contains("RETIRED")));
        }

        @Test
        @DisplayName("An approved version that has ended is still listed, with the day it ended")
        void endedVersion_isListedWithItsEndDate() throws Exception {
            // Arrange: an approved version ended. It is ended in the database, as no past end date can be proposed.
            UUID versionId = anApprovedVersion(KEY_A);
            jdbcTemplate.update("UPDATE otak.fact_versions SET end_date = DATE '2020-01-01' WHERE id = ?", versionId);

            // Act: an admin lists the facts.
            ResultActions answer = listFacts("", admin);

            // Assert: the version is listed as approved, with its past end date.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].versions[*].id", contains(versionId.toString())))
                    .andExpect(jsonPath("$.data[0].versions[0].status").value("APPROVED"))
                    .andExpect(jsonPath("$.data[0].versions[0].endDate").value("2020-01-01"));
        }

        @Test
        @DisplayName("Facts of another organization are neither listed nor counted, even when they have the same key")
        void factsOfAnotherOrganization_areNotListed() throws Exception {
            // Arrange: two organizations have a fact with the same key, and the other one has a second fact.
            UUID ownVersionId = aProposal(tenant, KEY_A);
            Tenant other = newTenant();
            aProposal(other, KEY_A);
            aProposal(other, KEY_B);

            // Act: an admin of the first organization lists the facts.
            ResultActions answer = listFacts("", admin);

            // Assert: only the organization's own fact is listed and counted, with only its own version.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(1))
                    .andExpect(jsonPath("$.data[*].key", contains(KEY_A)))
                    .andExpect(jsonPath("$.data[0].versions[*].id", contains(ownVersionId.toString())));
        }
    }

    @Nested
    @DisplayName("Deciding who may list the facts")
    class CallersOfTheList {

        @Test
        @DisplayName("An admin and an owner both get the list")
        void adminAndOwner_getTheList() throws Exception {
            // Arrange: the organization has one fact.
            aProposal(tenant, KEY_A);

            // Act: an admin and the owner list the facts.
            ResultActions adminAnswer = listFacts("", admin);
            ResultActions ownerAnswer = listFacts("", ownerJwt(tenant));

            // Assert: both get the fact.
            adminAnswer.andExpect(status().isOk()).andExpect(jsonPath("$.data[*].key", contains(KEY_A)));
            ownerAnswer.andExpect(status().isOk()).andExpect(jsonPath("$.data[*].key", contains(KEY_A)));
        }

        @Test
        @DisplayName("A member may not list the facts and gets none of them")
        void member_isRefused() throws Exception {
            // Arrange: the organization has one fact.
            aProposal(tenant, KEY_A);

            // Act: a member lists the facts.
            ResultActions answer = listFacts("", jwtOf(tenant.member().getUser()));

            // Assert: the member is refused for the role, and the answer holds no fact.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An agent with Otak access is refused for its role and gets no fact")
        void agent_isRefusedAtTheRoleGate() throws Exception {
            // Arrange: the organization has one fact, and an agent with Otak access.
            aProposal(tenant, KEY_A);
            RequestPostProcessor agent = tokenOf(anAgentWithOtak());

            // Act: the agent lists the facts.
            ResultActions answer = listFacts("", agent);

            // Assert: the agent is refused for the role, and the answer holds no fact.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An agent is refused even when its membership holds the admin role")
        void agentHoldingAdmin_isRefusedAsAnAgent() throws Exception {
            // Arrange: one fact exists, and an agent was made admin in the database, which no endpoint allows.
            aProposal(tenant, KEY_A);
            String agentId = anAgentWithOtak();
            RequestPostProcessor agent = tokenOf(agentId);
            jdbcTemplate.update("UPDATE shrine.organization_members"
                    + " SET role = 'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?::uuid", agentId);

            // Act: the agent lists the facts.
            ResultActions answer = listFacts("", agent);

            // Assert: it is refused for being an agent, and the answer holds no fact.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("FACT_LIST"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
    }
}
