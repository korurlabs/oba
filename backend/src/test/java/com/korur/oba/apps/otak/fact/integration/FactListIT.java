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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.RequestStatements;

/**
 * Purpose:
 * Tests over HTTP which facts and versions a reader gets in the list, how the filters narrow them, whom each version
 * names, how they are split over pages, and who is refused.
 *
 * Bigger picture:
 * Covers what only the real access checks, request binding, paging and stored versions can show about the list. The
 * keys differ only in their last letter, so the expected order is the same under every collation of the database. The
 * exact days of the end date filters are left to the specification test, whose day is fixed, so no test here depends on
 * midnight.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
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
        return aProposalBy(organization, key, ownerJwt(organization));
    }

    private UUID aProposalBy(Tenant organization, String key, RequestPostProcessor proposer) throws Exception {
        String body = JSON.writeValueAsString(Map.of("key", key, "text", "Sample text", "source", "Sample source",
                "endDate", endDate.toString(), "visibility", "INTERNAL", "ownerUserId", ownerUserId(organization)));
        MvcResult proposal = mockMvc.perform(in(organization, post("/otak/facts"), proposer, body))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(read(proposal, "$.data.id"));
    }

    private void decide(UUID versionId, String decision) throws Exception {
        decideBy(versionId, decision, ownerJwt(tenant));
    }

    private void decideBy(UUID versionId, String decision, RequestPostProcessor decider) throws Exception {
        mockMvc.perform(in(tenant, post("/otak/facts/versions/" + versionId + "/" + decision), decider, null))
                .andExpect(status().isOk());
    }

    private void giveName(OrganizationMember person, String lastName) {
        jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Sample', last_name = ? WHERE id = ?", lastName,
                person.getUser().getId());
    }

    private static String idOf(OrganizationMember person) {
        return person.getUser().getId().toString();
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
        @DisplayName("A larger page of facts, which names more people, asks the database no more questions")
        void pageOfTwoAndPageOfFive_runTheSameNumberOfStatements() throws Exception {
            // Arrange: five facts with a version each, every one proposed by another member.
            for (String key : List.of(KEY_A, KEY_B, KEY_C, KEY_D, KEY_E)) {
                OrganizationMember proposer = createActiveMember(tenant.organization(), tenant.domain(),
                        OrganizationMemberRole.MEMBER);
                aProposalBy(tenant, key, jwtOf(proposer.getUser()));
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
    @DisplayName("Narrowing the list with filters")
    class FilteredFacts {

        @Test
        @DisplayName("A fact that matches a filter still shows all its versions, and only matching facts are counted")
        void statusFilter_keepsTheOtherVersionsOfAMatch() throws Exception {
            // Arrange: one fact has an approved version and a proposal, another one only an approved version.
            anApprovedVersion(KEY_A);
            aProposal(tenant, KEY_A);
            anApprovedVersion(KEY_B);

            // Act: an admin asks for the facts with a proposal.
            ResultActions answer = listFacts("?status=PROPOSED", admin);

            // Assert: only the first fact is listed and counted, with both versions.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(1))
                    .andExpect(jsonPath("$.data[*].key", contains(KEY_A)))
                    .andExpect(jsonPath("$.data[0].versions[*].status", contains("PROPOSED", "APPROVED")));
        }

        @Test
        @DisplayName("The end date filters of the query separate ended facts from facts that end soon")
        void endDateFilters_separateEndedFromEndingSoon() throws Exception {
            // Arrange: one approved version has ended and another one ends in about 30 days. The first is ended in the
            // database, as no past end date can be proposed.
            UUID endedId = anApprovedVersion(KEY_A);
            jdbcTemplate.update("UPDATE otak.fact_versions SET end_date = DATE '2020-01-01' WHERE id = ?", endedId);
            anApprovedVersion(KEY_B);

            // Act: an admin asks for ended facts, for facts that end soon, and with ended set to false.
            ResultActions ended = listFacts("?ended=true", admin);
            ResultActions endingSoon = listFacts("?endsWithinDays=30", admin);
            ResultActions notFiltered = listFacts("?ended=false", admin);

            // Assert: each filter finds its own fact, and false filters nothing.
            ended.andExpect(status().isOk()).andExpect(jsonPath("$.data[*].key", contains(KEY_A)));
            endingSoon.andExpect(status().isOk()).andExpect(jsonPath("$.data[*].key", contains(KEY_B)));
            notFiltered.andExpect(status().isOk()).andExpect(jsonPath("$.data[*].key", contains(KEY_A, KEY_B)));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "?status=UNKNOWN, status",
                "?endsWithinDays=soon, endsWithinDays",
                "?endsWithinDays=-1, endsWithinDays",
                "?endsWithinDays=366, endsWithinDays",
                "?ended=maybe, ended"})
        @DisplayName("A filter value that is unknown, of the wrong type or out of bounds is refused as invalid input")
        void badFilterValue_isRefusedAsInvalid(String query, String field) throws Exception {
            // Act: an admin asks with a value that no filter accepts.
            ResultActions answer = listFacts(query, admin);

            // Assert: the request is refused, and the refusal names the field.
            answer.andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues." + field).exists());
        }
    }

    @Nested
    @DisplayName("Naming the people and moments of each version")
    class PeopleOfVersions {

        @Test
        @DisplayName("An approved version names its owner, proposer and approver, and never an email address")
        void approval_namesThePeopleAndTheMoment() throws Exception {
            // Arrange: a member proposes a version that the admin approves, and the owner looks after it.
            giveName(tenant.owner(), "Owner");
            giveName(tenant.admin(), "Admin");
            giveName(tenant.member(), "Member");
            UUID versionId = aProposalBy(tenant, KEY_A, jwtOf(tenant.member().getUser()));
            decideBy(versionId, APPROVE, admin);

            // Act: a member lists the facts.
            ResultActions answer = listFacts("", jwtOf(tenant.member().getUser()));

            // Assert: each person has the right id and name, and nobody retired the version.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].versions[0].owner.id").value(idOf(tenant.owner())))
                    .andExpect(jsonPath("$.data[0].versions[0].owner.name").value("Sample Owner"))
                    .andExpect(jsonPath("$.data[0].versions[0].owner.kind").value("HUMAN"))
                    .andExpect(jsonPath("$.data[0].versions[0].proposedBy.id").value(idOf(tenant.member())))
                    .andExpect(jsonPath("$.data[0].versions[0].proposedBy.name").value("Sample Member"))
                    .andExpect(jsonPath("$.data[0].versions[0].approvedBy.id").value(idOf(tenant.admin())))
                    .andExpect(jsonPath("$.data[0].versions[0].approvedBy.name").value("Sample Admin"))
                    .andExpect(jsonPath("$.data[0].versions[0].approvedAt").isNotEmpty())
                    .andExpect(jsonPath("$.data[0].versions[0].retiredBy").value(nullValue()))
                    .andExpect(jsonPath("$.data[0].versions[0].retiredAt").value(nullValue()))
                    .andExpect(content().string(not(containsString(tenant.domain()))));
        }

        @Test
        @DisplayName("A retired version names who retired it and keeps who approved it, and when")
        void retirement_keepsTheApproval() throws Exception {
            // Arrange: a version is approved by the admin and later retired by the owner.
            UUID versionId = aProposal(tenant, KEY_A);
            decideBy(versionId, APPROVE, admin);
            String approvedAt = read(listFacts("", admin).andExpect(status().isOk()).andReturn(),
                    "$.data[0].versions[0].approvedAt");
            decide(versionId, RETIRE);

            // Act: an admin lists the facts.
            ResultActions answer = listFacts("", admin);

            // Assert: the retirement is added and the approval is unchanged.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].versions[0].status").value("RETIRED"))
                    .andExpect(jsonPath("$.data[0].versions[0].approvedBy.id").value(idOf(tenant.admin())))
                    .andExpect(jsonPath("$.data[0].versions[0].approvedAt").value(approvedAt))
                    .andExpect(jsonPath("$.data[0].versions[0].retiredBy.id").value(idOf(tenant.owner())))
                    .andExpect(jsonPath("$.data[0].versions[0].retiredAt").isNotEmpty());
        }

        @Test
        @DisplayName("A rejected proposal names who rejected it and has no approval")
        void rejection_hasNoApproval() throws Exception {
            // Arrange: a proposal is retired by the admin without an approval.
            UUID versionId = aProposal(tenant, KEY_A);
            decideBy(versionId, RETIRE, admin);

            // Act: an admin lists the facts.
            ResultActions answer = listFacts("", admin);

            // Assert: only the retirement has a person and a moment.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].versions[0].approvedBy").value(nullValue()))
                    .andExpect(jsonPath("$.data[0].versions[0].approvedAt").value(nullValue()))
                    .andExpect(jsonPath("$.data[0].versions[0].retiredBy.id").value(idOf(tenant.admin())))
                    .andExpect(jsonPath("$.data[0].versions[0].retiredAt").isNotEmpty());
        }

        @Test
        @DisplayName("A deleted agent that proposed a version keeps its name and stays marked as an agent")
        void deletedAgentProposer_keepsNameAndKind() throws Exception {
            // Arrange: an agent proposed a version and was then deleted.
            String agentName = uniqueAgentName();
            String agentId = createAgent(tenant, agentName, AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "OTAK");
            aProposalBy(tenant, KEY_A, tokenOf(agentId));
            mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/agents/" + agentId),
                    ownerJwt(tenant), null)).andExpect(status().isOk());

            // Act: an admin lists the facts.
            ResultActions answer = listFacts("", admin);

            // Assert: the proposer is still known.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].versions[0].proposedBy.id").value(agentId))
                    .andExpect(jsonPath("$.data[0].versions[0].proposedBy.name").value(agentName))
                    .andExpect(jsonPath("$.data[0].versions[0].proposedBy.kind").value("AGENT"));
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
        @DisplayName("A member gets the proposed, the approved and the retired versions")
        void member_getsEveryStatus() throws Exception {
            // Arrange: version 2 was approved after version 1, which retired version 1, and version 3 is proposed.
            anApprovedVersion(KEY_A);
            anApprovedVersion(KEY_A);
            aProposal(tenant, KEY_A);

            // Act: a member lists the facts.
            ResultActions answer = listFacts("", jwtOf(tenant.member().getUser()));

            // Assert: the member sees all three.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].key", contains(KEY_A)))
                    .andExpect(jsonPath("$.data[0].versions[*].status", contains("PROPOSED", "APPROVED", "RETIRED")));
        }

        @Test
        @DisplayName("A read-only guest may not list the facts")
        void guest_isRefused() throws Exception {
            // Arrange: the organization has one fact and a guest.
            aProposal(tenant, KEY_A);
            RequestPostProcessor guest = jwtOf(createActiveMember(tenant.organization(), tenant.domain(),
                    OrganizationMemberRole.GUEST).getUser());

            // Act: the guest lists the facts.
            ResultActions answer = listFacts("", guest);

            // Assert: the guest is refused for the role, and the answer holds no fact.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A member without Otak access may not list the facts")
        void memberWithoutOtak_isRefused() throws Exception {
            // Arrange: an organization that granted no app to anyone.
            Tenant withoutGrants = newTenantWithoutGrants();
            RequestPostProcessor memberWithoutOtak = jwtOf(withoutGrants.member().getUser());

            // Act: its member lists the facts.
            ResultActions answer = mockMvc.perform(
                    in(withoutGrants, get("/otak/facts"), memberWithoutOtak, null));

            // Assert: the member is refused for the missing app access.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        }

        @Test
        @DisplayName("An agent with Otak access is refused as an agent and gets no fact")
        void agent_isRefusedAsAnAgent() throws Exception {
            // Arrange: the organization has one fact, and an agent with Otak access.
            aProposal(tenant, KEY_A);
            RequestPostProcessor agent = tokenOf(anAgentWithOtak());

            // Act: the agent lists the facts.
            ResultActions answer = listFacts("", agent);

            // Assert: it is refused for being an agent, and the answer holds no fact.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("FACT_LIST"))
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
