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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Tests over HTTP which version of a fact a reader gets, and when both reads refuse one.
 *
 * Bigger picture:
 * Covers what only the real access checks, key validation and stored versions can show about a read. Only the read for
 * members and agents returns the source of a fact. The read for public content leaves it out, because a source can be
 * internal. The last valid day is left to the validator's unit test, whose clock is fixed, so no test here depends on
 * midnight.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactReadIT extends AbstractAgentIT {

    private static final String KEY = "SAMPLE-KEY-A";
    private static final String VALID_READ = "/otak/facts/{key}";
    private static final String PUBLIC_READ = "/otak/facts/{key}/public";
    private static final String APPROVE = "approve";
    private static final String RETIRE = "retire";
    private static final String PUBLIC = "PUBLIC";
    private static final String INTERNAL = "INTERNAL";
    private static final ObjectMapper JSON = new ObjectMapper();

    private Tenant tenant;
    private RequestPostProcessor member;
    private LocalDate endDate;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        member = jwtOf(tenant.member().getUser());
        endDate = LocalDate.now(ZoneOffset.UTC).plusDays(30);
    }

    // Every proposal has the same key, so each one is the next version of the organization's only fact.
    private UUID aProposal(Tenant organization, String visibility) throws Exception {
        String body = JSON.writeValueAsString(Map.of("key", KEY, "text", "Sample text", "source", "Sample source",
                "endDate", endDate.toString(), "visibility", visibility, "ownerUserId", ownerUserId(organization)));
        MvcResult proposal = mockMvc.perform(in(organization, post("/otak/facts"), ownerJwt(organization), body))
                .andExpect(status().isCreated()).andReturn();
        return UUID.fromString(read(proposal, "$.data.id"));
    }

    private void decide(Tenant organization, UUID versionId, String decision) throws Exception {
        mockMvc.perform(in(organization, post("/otak/facts/versions/" + versionId + "/" + decision),
                ownerJwt(organization), null)).andExpect(status().isOk());
    }

    private UUID anApprovedVersion(Tenant organization, String visibility) throws Exception {
        UUID versionId = aProposal(organization, visibility);
        decide(organization, versionId, APPROVE);
        return versionId;
    }

    // Only a routine agent can get a token.
    private RequestPostProcessor anAgentWithAccessTo(String app) throws Exception {
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, app);
        String token = issueToken(tenant, agentId);
        return (MockHttpServletRequest request) -> {
            request.addHeader("Authorization", "Bearer " + token);
            return request;
        };
    }

    private ResultActions readFact(String path, String key, RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(in(tenant, get(path, key), caller, null));
    }

    @Nested
    @DisplayName("Reading the valid version of a fact")
    class ReadValidFact {

        @Test
        @DisplayName("The read for members and agents returns the approved public version with all its fields")
        void approvedPublicFact_isReturnedWithItsSource() throws Exception {
            // Arrange: a public version is approved.
            UUID versionId = anApprovedVersion(tenant, PUBLIC);

            // Act: a member reads the fact.
            ResultActions answer = readFact(VALID_READ, KEY, member);

            // Assert: the answer holds the approved version, source included.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(versionId.toString()))
                    .andExpect(jsonPath("$.data.key").value(KEY))
                    .andExpect(jsonPath("$.data.versionNumber").value(1))
                    .andExpect(jsonPath("$.data.text").value("Sample text"))
                    .andExpect(jsonPath("$.data.source").value("Sample source"))
                    .andExpect(jsonPath("$.data.endDate").value(endDate.toString()))
                    .andExpect(jsonPath("$.data.visibility").value(PUBLIC))
                    .andExpect(jsonPath("$.data.status").value("APPROVED"))
                    .andExpect(jsonPath("$.data.createdAt").isNotEmpty());
        }

        @Test
        @DisplayName("The public read returns the approved public version without its source")
        void approvedPublicFactInThePublicRead_isReturnedWithoutItsSource() throws Exception {
            // Arrange: a public version is approved.
            UUID versionId = anApprovedVersion(tenant, PUBLIC);

            // Act: a member reads the fact for public content.
            ResultActions answer = readFact(PUBLIC_READ, KEY, member);

            // Assert: the answer holds the approved version. The raw body is checked for the source, because a JSON
            // path check for a missing field also passes on a field that is present with null.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(versionId.toString()))
                    .andExpect(jsonPath("$.data.key").value(KEY))
                    .andExpect(jsonPath("$.data.versionNumber").value(1))
                    .andExpect(jsonPath("$.data.text").value("Sample text"))
                    .andExpect(jsonPath("$.data.endDate").value(endDate.toString()))
                    .andExpect(jsonPath("$.data.visibility").value(PUBLIC))
                    .andExpect(jsonPath("$.data.status").value("APPROVED"))
                    .andExpect(jsonPath("$.data.createdAt").isNotEmpty())
                    .andExpect(content().string(not(containsString("\"source\""))))
                    .andExpect(content().string(not(containsString("Sample source"))));
        }

        @Test
        @DisplayName("The read for members and agents returns an approved internal version")
        void approvedInternalFact_isReturnedToMembers() throws Exception {
            // Arrange: an internal version is approved.
            UUID versionId = anApprovedVersion(tenant, INTERNAL);

            // Act: a member reads the fact.
            ResultActions answer = readFact(VALID_READ, KEY, member);

            // Assert: the answer holds the internal version.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(versionId.toString()))
                    .andExpect(jsonPath("$.data.visibility").value(INTERNAL));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("A newer proposal changes nothing for a reader until it is approved")
        void newerProposal_leavesTheApprovedVersionReadable(String path) throws Exception {
            // Arrange: a public version is approved, and an internal one is proposed after it.
            UUID approvedId = anApprovedVersion(tenant, PUBLIC);
            aProposal(tenant, INTERNAL);

            // Act: a member reads the fact.
            ResultActions answer = readFact(path, KEY, member);

            // Assert: the answer holds the approved version, not the proposed one.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(approvedId.toString()))
                    .andExpect(jsonPath("$.data.status").value("APPROVED"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("An agent with its own Otak grant may read a fact")
        void agentWithOtak_mayRead(String path) throws Exception {
            // Arrange: a public version is approved, and an agent has Otak access.
            UUID versionId = anApprovedVersion(tenant, PUBLIC);
            RequestPostProcessor agent = anAgentWithAccessTo("OTAK");

            // Act: the agent reads the fact with its token.
            ResultActions answer = readFact(path, KEY, agent);

            // Assert: the agent gets the approved version.
            answer.andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(versionId.toString()));
        }
    }

    @Nested
    @DisplayName("Refusing to read a fact without a valid version")
    class NoValidVersion {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("An approved version that has ended is no longer returned")
        void endedFact_isRefused(String path) throws Exception {
            // Arrange: an approved version ended. It is ended in the database, as no past end date can be proposed.
            UUID versionId = anApprovedVersion(tenant, PUBLIC);
            jdbcTemplate.update("UPDATE otak.fact_versions SET end_date = DATE '2020-01-01' WHERE id = ?", versionId);

            // Act: a member reads the fact.
            ResultActions answer = readFact(path, KEY, member);

            // Assert: the fact has no valid version.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("OTK_NOT_016"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("A version that nobody approved is not returned")
        void proposedFact_isRefused(String path) throws Exception {
            // Arrange: the only version is proposed.
            aProposal(tenant, PUBLIC);

            // Act: a member reads the fact.
            ResultActions answer = readFact(path, KEY, member);

            // Assert: the fact has no valid version.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("OTK_NOT_016"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("An approved version that was retired is no longer returned")
        void retiredFact_isRefused(String path) throws Exception {
            // Arrange: the only version was approved and then retired.
            decide(tenant, anApprovedVersion(tenant, PUBLIC), RETIRE);

            // Act: a member reads the fact.
            ResultActions answer = readFact(path, KEY, member);

            // Assert: the fact has no valid version.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("OTK_NOT_016"));
        }

        @Test
        @DisplayName("The public read refuses an internal fact exactly like a retired one")
        void internalFactInThePublicRead_isRefusedLikeARetiredOne() throws Exception {
            // Arrange: one organization has an internal fact, and another one a retired public fact.
            anApprovedVersion(tenant, INTERNAL);
            Tenant other = newTenant();
            decide(other, anApprovedVersion(other, PUBLIC), RETIRE);

            // Act: a person of each organization reads its fact for public content.
            ResultActions internalAnswer = readFact(PUBLIC_READ, KEY, member);
            ResultActions retiredAnswer = mockMvc.perform(in(other, get(PUBLIC_READ, KEY), ownerJwt(other), null));

            // Assert: both answers hold the same error, so the internal fact stays hidden.
            MvcResult internal = internalAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("OTK_NOT_016")).andReturn();
            MvcResult retired = retiredAnswer.andExpect(status().isNotFound()).andReturn();
            assertThat(read(internal, "$.error")).isEqualTo(read(retired, "$.error"));
        }

        @Test
        @DisplayName("After an internal version replaced a public one, the public read never returns the older text")
        void internalVersionThatReplacedAPublicOne_isReturnedToMembersOnly() throws Exception {
            // Arrange: a public version is approved, and then an internal one, which retires it.
            anApprovedVersion(tenant, PUBLIC);
            UUID internalId = anApprovedVersion(tenant, INTERNAL);

            // Act: a member reads the fact in both ways.
            ResultActions publicAnswer = readFact(PUBLIC_READ, KEY, member);
            ResultActions memberAnswer = readFact(VALID_READ, KEY, member);

            // Assert: the public read finds no valid version, and the other read returns the internal one.
            publicAnswer.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("OTK_NOT_016"));
            memberAnswer.andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(internalId.toString()));
        }
    }

    @Nested
    @DisplayName("Refusing a key or a caller")
    class RefusedKeyOrCaller {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("A fact of another organization is not found, exactly like an unknown key")
        void factOfAnotherOrganizationOrUnknownKey_isNotFound(String path) throws Exception {
            // Arrange: only another organization has an approved public fact with the key.
            anApprovedVersion(newTenant(), PUBLIC);

            // Act: a member reads that key, and one that no organization of this test has.
            ResultActions foreignAnswer = readFact(path, KEY, member);
            ResultActions unknownAnswer = readFact(path, "SAMPLE-KEY-B", member);

            // Assert: both answers hold the same error.
            MvcResult foreign = foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("OTK_NOT_015")).andReturn();
            MvcResult unknown = unknownAnswer.andExpect(status().isNotFound()).andReturn();
            assertThat(read(foreign, "$.error")).isEqualTo(read(unknown, "$.error"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("A key in lower case or longer than 100 characters is refused as invalid input")
        void malformedKey_isRefusedAsInvalid(String path) throws Exception {
            // Act: a member reads a lower-case key, and one of 101 characters.
            ResultActions lowerCaseAnswer = readFact(path, "sample-key-a", member);
            ResultActions tooLongAnswer = readFact(path, "A".repeat(101), member);

            // Assert: both are refused as invalid, not as unknown.
            lowerCaseAnswer.andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            tooLongAnswer.andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("A read-only guest may not read a fact")
        void guest_isRefused(String path) throws Exception {
            // Arrange: a public version is approved, and the organization has a guest.
            anApprovedVersion(tenant, PUBLIC);
            RequestPostProcessor guest = jwtOf(createActiveMember(tenant.organization(), tenant.domain(),
                    OrganizationMemberRole.GUEST).getUser());

            // Act: the guest reads the fact.
            ResultActions answer = readFact(path, KEY, guest);

            // Assert: the guest is refused for the role, which is below member.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("A member without Otak access may not read a fact")
        void memberWithoutOtak_isRefused(String path) throws Exception {
            // Arrange: an organization that granted no app to anyone.
            Tenant withoutGrants = newTenantWithoutGrants();
            RequestPostProcessor memberWithoutOtak = jwtOf(withoutGrants.member().getUser());

            // Act: its member reads a fact.
            ResultActions answer = mockMvc.perform(in(withoutGrants, get(path, KEY), memberWithoutOtak, null));

            // Assert: the member is refused for the missing app access.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {VALID_READ, PUBLIC_READ})
        @DisplayName("An agent without its own Otak grant may not read a fact, though every person may")
        void agentWithoutOtak_isRefused(String path) throws Exception {
            // Arrange: a public version is approved, and an agent has access to another app only.
            anApprovedVersion(tenant, PUBLIC);
            RequestPostProcessor agent = anAgentWithAccessTo("KAZAN");

            // Act: the agent reads the fact with its token.
            ResultActions answer = readFact(path, KEY, agent);

            // Assert: the agent is refused for the missing app access.
            answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        }
    }
}
