package com.korur.oba.apps.kaya.duty.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Tests over HTTP who reads one duty of an organization, what the answer holds and how every other request is refused.
 *
 * Bigger picture:
 * Covers what only the real access checks, the stored row and the JSON of the answer can show. The duties are stored
 * with plain SQL, because no endpoint creates one.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
class DutyControllerIT extends AbstractAgentIT {

    private static final String DUTY_PATH = "/kaya/duties/{id}";

    private Tenant tenant;
    private RequestPostProcessor admin;
    private String agentName;
    private UUID agentUserId;
    private User person;
    private UUID dutyId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        admin = jwtOf(tenant.admin().getUser());
        agentName = uniqueAgentName();
        agentUserId = anAgentWithKaya(tenant, agentName);
        person = tenant.member().getUser();
        dutyId = DutyFixture.insertDuty(jdbcTemplate, tenant.organization().getId(), agentUserId, person.getId());
    }

    private UUID anAgentWithKaya(Tenant organization, String name) {
        return UUID.fromString(createAgent(organization, name, AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAYA"));
    }

    private RequestPostProcessor tokenOf(UUID agentId) throws Exception {
        String token = issueToken(tenant, agentId.toString());
        return (MockHttpServletRequest request) -> {
            request.addHeader("Authorization", "Bearer " + token);
            return request;
        };
    }

    private ResultActions readDuty(Tenant organization, UUID id, RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(in(organization, get(DUTY_PATH, id), caller, null));
    }

    private Instant storedInstant(String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM kaya.duties WHERE id = ?", Timestamp.class,
                dutyId).toInstant();
    }

    private static Map<String, Object> errorOf(ResultActions answer) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.error");
    }

    @Nested
    @DisplayName("Reading one duty of the organization")
    class GetDuty {

        @Test
        @DisplayName("An admin reads every field of a duty, with its agent, people and repository by name")
        void asAdmin_answersEveryStoredField() throws Exception {
            // Arrange: the repository the duty was stored with.
            UUID repositoryId = jdbcTemplate.queryForObject("SELECT repository_id FROM kaya.duties WHERE id = ?",
                    UUID.class, dutyId);

            // Act: an admin reads the duty.
            ResultActions answer = readDuty(tenant, dutyId, admin);

            // Assert: the stored values are answered. A person without a profile name is shown by email.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.id").value(dutyId.toString()))
                    .andExpect(jsonPath("$.data.name").value("Sample duty"))
                    .andExpect(jsonPath("$.data.goal").value("Sample goal"))
                    .andExpect(jsonPath("$.data.workflowName").value(DutyFixture.WORKFLOW_NAME))
                    .andExpect(jsonPath("$.data.maxRunsPerDay").value(DutyFixture.MAX_RUNS_PER_DAY))
                    .andExpect(jsonPath("$.data.version").value(0))
                    .andExpect(jsonPath("$.data.status").value("STOPPED"))
                    .andExpect(jsonPath("$.data.agent.id").value(agentUserId.toString()))
                    .andExpect(jsonPath("$.data.agent.name").value(agentName))
                    .andExpect(jsonPath("$.data.namedUser.id").value(person.getId().toString()))
                    .andExpect(jsonPath("$.data.namedUser.name").value(person.getEmail()))
                    .andExpect(jsonPath("$.data.approver.id").value(person.getId().toString()))
                    .andExpect(jsonPath("$.data.approver.name").value(person.getEmail()))
                    .andExpect(jsonPath("$.data.repository.id").value(repositoryId.toString()))
                    .andExpect(jsonPath("$.data.repository.name").value("repository"))
                    .andExpect(jsonPath("$.data.startTime").value("06:30"));
            String body = answer.andReturn().getResponse().getContentAsString();
            String createdAt = JsonPath.read(body, "$.data.createdAt");
            String updatedAt = JsonPath.read(body, "$.data.updatedAt");
            assertEquals(storedInstant("created_at"), Instant.parse(createdAt));
            assertEquals(storedInstant("updated_at"), Instant.parse(updatedAt));
        }

        @Test
        @DisplayName("An owner reads a duty as an admin does")
        void asOwner_answersDuty() throws Exception {
            // Act: the owner reads the duty.
            ResultActions answer = readDuty(tenant, dutyId, ownerJwt(tenant));

            // Assert: the duty is answered.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(dutyId.toString()));
        }

        @Test
        @DisplayName("The start time is sent as hours and minutes")
        void startTime_isSentAsHoursAndMinutes() throws Exception {
            // Act: an admin reads the duty.
            ResultActions answer = readDuty(tenant, dutyId, admin);

            // Assert: the raw JSON holds the time of day without seconds.
            answer.andExpect(status().isOk())
                    .andExpect(content().string(containsString("\"startTime\":\"06:30\"")));
        }

        @Test
        @DisplayName("A member may not read a duty")
        void asMember_isRefusedForTheRole() throws Exception {
            // Act: a member reads the duty.
            ResultActions answer = readDuty(tenant, dutyId, jwtOf(tenant.member().getUser()));

            // Assert: the member is refused for the role and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An admin without Kaya access may not read a duty")
        void adminWithoutKayaAccess_isRefused() throws Exception {
            // Arrange: an organization that grants its members no app has a duty. An owner would open every app.
            Tenant ungranted = newTenantWithoutGrants();
            UUID ungrantedDutyId = DutyFixture.insertDuty(jdbcTemplate, ungranted.organization().getId(),
                    anAgentWithKaya(ungranted, uniqueAgentName()), ungranted.member().getUser().getId());

            // Act: its admin reads the duty.
            ResultActions answer = readDuty(ungranted, ungrantedDutyId, jwtOf(ungranted.admin().getUser()));

            // Assert: the admin is refused for the app and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("APP_SEC_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A person who is no member of the organization may not read its duty")
        void personOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: an admin of another organization.
            RequestPostProcessor outsider = jwtOf(newTenant().admin().getUser());

            // Act: that person reads the duty and names this organization in the header.
            ResultActions answer = readDuty(tenant, dutyId, outsider);

            // Assert: the person is refused as no member and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A duty of another organization is refused exactly like an unknown id")
        void foreignAndUnknownId_answerTheSame404() throws Exception {
            // Arrange: another organization has a duty.
            Tenant other = newTenant();
            UUID foreignDutyId = DutyFixture.insertDuty(jdbcTemplate, other.organization().getId(),
                    anAgentWithKaya(other, uniqueAgentName()), other.member().getUser().getId());

            // Act: an admin asks in their own organization for that duty and for an id that does not exist.
            ResultActions foreignAnswer = readDuty(tenant, foreignDutyId, admin);
            ResultActions unknownAnswer = readDuty(tenant, UUID.randomUUID(), admin);

            // Assert: both are not found with the same error, and neither answer holds a duty.
            foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAY_DTY_001"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist())
                    .andExpect(jsonPath("$.data").doesNotExist());
            unknownAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAY_DTY_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(errorOf(unknownAnswer), errorOf(foreignAnswer));
        }

        @Test
        @DisplayName("An agent may not read a duty, even when its membership holds the admin role")
        void agentHoldingAdmin_isRefused() throws Exception {
            // Arrange: an agent with Kaya access was made admin in the database, which no endpoint allows.
            RequestPostProcessor agent = tokenOf(agentUserId);
            jdbcTemplate.update("UPDATE shrine.organization_members"
                    + " SET role = 'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);

            // Act: the agent reads its own duty.
            ResultActions answer = readDuty(tenant, dutyId, agent);

            // Assert: it is refused at the token for reaching Kaya and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("KAYA_ACCESS"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A request without the organization header is refused")
        void missingHeader_answers400() throws Exception {
            // Act: an admin reads the duty without naming an organization.
            ResultActions answer = mockMvc.perform(get(DUTY_PATH, dutyId).with(admin));

            // Assert: the header is reported as missing and no duty is answered.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_007"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A request with an organization header that is no id is refused")
        void malformedHeader_answers400() throws Exception {
            // Act: an admin reads the duty with a header that is no UUID.
            ResultActions answer = mockMvc.perform(get(DUTY_PATH, dutyId).with(admin)
                    .header("X-Organization-ID", "nope"));

            // Assert: the header is refused and no duty is answered.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("ORG_API_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A duty id that is no id is refused")
        void malformedId_answers400() throws Exception {
            // Act: an admin asks for a duty by a value that is no UUID.
            ResultActions answer = mockMvc.perform(in(tenant, get(DUTY_PATH, "nope"), admin, null));

            // Assert: the request is refused as malformed.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A request without a token is refused")
        void withoutJwt_answers401() throws Exception {
            // Act: an existing duty is read with a valid header and no token.
            ResultActions answer = mockMvc.perform(get(DUTY_PATH, dutyId).header("X-Organization-ID", tenant.id()));

            // Assert: the caller is not authenticated and gets no duty.
            answer.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
    }
}
