package com.korur.oba.apps.kaya.duty.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.constant.DutyConstant;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Tests over HTTP who reads and who creates a duty of an organization, what the answer holds and how every other
 * request is refused.
 *
 * Bigger picture:
 * Covers what only the real access checks, the stored row and the JSON of the request and the answer can show. The
 * duties that exist before a test acts are stored with plain SQL, which skips the checks of the create.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
class DutyControllerIT extends AbstractAgentIT {

    private static final String DUTIES_PATH = "/kaya/duties";
    private static final String DUTY_PATH = "/kaya/duties/{id}";
    private static final JsonMapper JSON = JsonMapper.builder().build();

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

    @Nested
    @DisplayName("Creating a duty of the organization")
    class CreateDuty {

        private UUID repositoryId;

        @BeforeEach
        void storeRepository() {
            repositoryId = DutyFixture.insertRepository(jdbcTemplate, tenant.organization().getId());
        }

        // A valid new duty of the agent, naming the member, as the fields of the JSON body. A test breaks one of them.
        private Map<String, Object> aNewDuty() {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", "New duty");
            body.put("goal", "New goal");
            body.put("workflowName", "new-workflow");
            body.put("maxRunsPerDay", 3);
            body.put("agentUserId", agentUserId);
            body.put("namedUserId", person.getId());
            body.put("repositoryId", repositoryId);
            body.put("startTime", "23:45");
            return body;
        }

        private ResultActions create(RequestPostProcessor caller, String body) throws Exception {
            return mockMvc.perform(in(tenant, post(DUTIES_PATH), caller, body));
        }

        private ResultActions create(RequestPostProcessor caller, Map<String, Object> body) throws Exception {
            return create(caller, JSON.writeValueAsString(body));
        }

        private long dutiesOfTheOrganization() {
            return count("SELECT count(*) FROM kaya.duties WHERE organization_id = ?", tenant.organization().getId());
        }

        private Map<String, Object> dutyOf(ResultActions answer) throws Exception {
            return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.data");
        }

        // Sends a new duty that must be refused and checks that the organization has the duties it had before.
        private ResultActions createRefused(RequestPostProcessor caller, String body) throws Exception {
            long dutiesBefore = dutiesOfTheOrganization();
            ResultActions answer = create(caller, body);
            answer.andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(dutiesBefore, dutiesOfTheOrganization());
            return answer;
        }

        private ResultActions createRefused(RequestPostProcessor caller, Map<String, Object> body) throws Exception {
            return createRefused(caller, JSON.writeValueAsString(body));
        }

        @Test
        @DisplayName("An admin creates a duty and is answered every field, as a later read of its id answers them")
        void asAdmin_answersEveryFieldAsTheReadDoes() throws Exception {
            // Act: an admin creates the duty and then reads the id of the answer.
            ResultActions answer = create(admin, aNewDuty());
            Map<String, Object> createdDuty = dutyOf(answer);
            ResultActions readAnswer = readDuty(tenant, UUID.fromString((String) createdDuty.get("id")), admin);

            // Assert: the duty is created stopped at version 0, approved by the admin, with the chosen values.
            User creator = tenant.admin().getUser();
            answer.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Duty created successfully"))
                    .andExpect(jsonPath("$.data.id").isNotEmpty())
                    .andExpect(jsonPath("$.data.name").value("New duty"))
                    .andExpect(jsonPath("$.data.goal").value("New goal"))
                    .andExpect(jsonPath("$.data.workflowName").value("new-workflow"))
                    .andExpect(jsonPath("$.data.maxRunsPerDay").value(3))
                    .andExpect(jsonPath("$.data.version").value(0))
                    .andExpect(jsonPath("$.data.status").value("STOPPED"))
                    .andExpect(jsonPath("$.data.agent.id").value(agentUserId.toString()))
                    .andExpect(jsonPath("$.data.agent.name").value(agentName))
                    .andExpect(jsonPath("$.data.namedUser.id").value(person.getId().toString()))
                    .andExpect(jsonPath("$.data.namedUser.name").value(person.getEmail()))
                    .andExpect(jsonPath("$.data.approver.id").value(creator.getId().toString()))
                    .andExpect(jsonPath("$.data.approver.name").value(creator.getEmail()))
                    .andExpect(jsonPath("$.data.repository.id").value(repositoryId.toString()))
                    .andExpect(jsonPath("$.data.repository.name").value("repository"))
                    .andExpect(jsonPath("$.data.startTime").value("23:45"));
            // The read answers the same values. The database keeps the times to the microsecond only.
            readAnswer.andExpect(status().isOk());
            Map<String, Object> readValues = dutyOf(readAnswer);
            for (String time : new String[] {"createdAt", "updatedAt"}) {
                assertThat(Instant.parse((String) readValues.remove(time))).isCloseTo(
                        Instant.parse((String) createdDuty.remove(time)), within(1, ChronoUnit.MICROS));
            }
            assertEquals(createdDuty, readValues);
        }

        @Test
        @DisplayName("An owner creates a duty as an admin does")
        void asOwner_createsDuty() throws Exception {
            // Act: the owner creates the duty.
            ResultActions answer = create(ownerJwt(tenant), aNewDuty());

            // Assert: the duty is created, approved by the owner.
            answer.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.approver.id").value(ownerUserId(tenant)));
        }

        @Test
        @DisplayName("The status, approver, organization, version and id of a new duty are not taken from the body")
        void valuesTheClientMayNotChoose_haveNoEffect() throws Exception {
            // Arrange: the body also names all five, with another organization and another approver.
            Tenant other = newTenant();
            UUID sentId = UUID.randomUUID();
            Map<String, Object> body = aNewDuty();
            body.put("status", "ACTIVE");
            body.put("approverUserId", person.getId());
            body.put("organizationId", other.id());
            body.put("version", 7);
            body.put("id", sentId);

            // Act: an admin creates the duty.
            ResultActions answer = create(admin, body);

            // Assert: the duty is stopped at version 0, approved by the admin, under an id of its own.
            answer.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.status").value("STOPPED"))
                    .andExpect(jsonPath("$.data.approver.id").value(tenant.admin().getUser().getId().toString()))
                    .andExpect(jsonPath("$.data.version").value(0));
            UUID createdId = UUID.fromString((String) dutyOf(answer).get("id"));
            assertNotEquals(sentId, createdId);
            // The stored duty belongs to the organization of the request.
            assertEquals(tenant.organization().getId(), jdbcTemplate.queryForObject(
                    "SELECT organization_id FROM kaya.duties WHERE id = ?", UUID.class, createdId));
        }

        @Test
        @DisplayName("A disabled agent gets no duty")
        void disabledAgent_isRefused() throws Exception {
            // Arrange: the agent was disabled.
            jdbcTemplate.update("UPDATE shrine.users SET status = 'DISABLED'::shrine_identity_user_status_enum "
                    + "WHERE id = ?", agentUserId);

            // Act: an admin creates a duty for it.
            ResultActions answer = createRefused(admin, aNewDuty());

            // Assert: the disabled agent is refused.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAY_DTY_003"));
        }

        @Test
        @DisplayName("An agent of another organization is refused exactly like an unknown id")
        void foreignAndUnknownAgent_answerTheSame422() throws Exception {
            // Arrange: another organization has an active agent.
            Tenant other = newTenant();
            Map<String, Object> foreignBody = aNewDuty();
            foreignBody.put("agentUserId", anAgentWithKaya(other, uniqueAgentName()));
            Map<String, Object> unknownBody = aNewDuty();
            unknownBody.put("agentUserId", UUID.randomUUID());

            // Act: an admin creates a duty for that agent and for an id that does not exist.
            ResultActions foreignAnswer = createRefused(admin, foreignBody);
            ResultActions unknownAnswer = createRefused(admin, unknownBody);

            // Assert: both are refused with the same error.
            foreignAnswer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAY_DTY_003"));
            unknownAnswer.andExpect(status().isUnprocessableEntity());
            assertEquals(errorOf(unknownAnswer), errorOf(foreignAnswer));
        }

        @Test
        @DisplayName("A person of another organization cannot be named")
        void namedPersonOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: the named person is a member of another organization only.
            Map<String, Object> body = aNewDuty();
            body.put("namedUserId", newTenant().member().getUser().getId());

            // Act: an admin creates the duty.
            ResultActions answer = createRefused(admin, body);

            // Assert: the person is refused as the named person.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAY_DTY_004"));
        }

        @Test
        @DisplayName("A repository of another organization is not found, like an unknown id")
        void foreignAndUnknownRepository_answerTheSame404Code() throws Exception {
            // Arrange: another organization has a repository.
            UUID foreignRepositoryId = DutyFixture.insertRepository(jdbcTemplate, newTenant().organization().getId());
            UUID unknownRepositoryId = UUID.randomUUID();
            Map<String, Object> foreignBody = aNewDuty();
            foreignBody.put("repositoryId", foreignRepositoryId);
            Map<String, Object> unknownBody = aNewDuty();
            unknownBody.put("repositoryId", unknownRepositoryId);

            // Act: an admin creates a duty in that repository and in one that does not exist.
            ResultActions foreignAnswer = createRefused(admin, foreignBody);
            ResultActions unknownAnswer = createRefused(admin, unknownBody);

            // Assert: both are not found with one code, and each answer repeats only the id that was sent.
            foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAY_NF_001"))
                    .andExpect(jsonPath("$.error.errorValues.repositoryId").value(foreignRepositoryId.toString()));
            unknownAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAY_NF_001"))
                    .andExpect(jsonPath("$.error.errorValues.repositoryId").value(unknownRepositoryId.toString()));
        }

        @Test
        @DisplayName("A blank name is refused and named")
        void blankName_answers422NamingTheName() throws Exception {
            // Arrange: the name is only spaces.
            Map<String, Object> body = aNewDuty();
            body.put("name", "   ");

            // Act: an admin creates the duty.
            ResultActions answer = createRefused(admin, body);

            // Assert: the name is reported as required.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.name").value(DutyConstant.NAME_REQUIRED_MESSAGE));
        }

        @ParameterizedTest(name = "sent as null: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("A daily limit left out or sent as null is refused and named")
        void missingOrNullDailyLimit_answers422NamingTheLimit(boolean sentAsNull) throws Exception {
            // Arrange: the body holds no number for the limit.
            Map<String, Object> body = aNewDuty();
            if (sentAsNull) {
                body.put("maxRunsPerDay", null);
            } else {
                body.remove("maxRunsPerDay");
            }

            // Act: an admin creates the duty.
            ResultActions answer = createRefused(admin, body);

            // Assert: the limit is reported as required.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.maxRunsPerDay")
                            .value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        @Test
        @DisplayName("A body that is no JSON is refused as a bad request")
        void malformedJson_answers400() throws Exception {
            // Act: an admin sends a body that breaks off.
            ResultActions answer = createRefused(admin, "{\"name\":");

            // Assert: the body is refused as malformed.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        }

        @Test
        @DisplayName("An id that is no UUID is refused as a bad request and named")
        void malformedAgentId_answers400NamingTheField() throws Exception {
            // Arrange: the agent is named by a value that is no UUID.
            Map<String, Object> body = aNewDuty();
            body.put("agentUserId", "not-a-uuid");

            // Act: an admin creates the duty.
            ResultActions answer = createRefused(admin, body);

            // Assert: the agent field is reported as invalid.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"))
                    .andExpect(jsonPath("$.error.errorValues.agentUserId").value(ExceptionConstant.MSG_INVALID_VALUE));
        }

        @Test
        @DisplayName("A member may not create a duty")
        void asMember_isRefusedForTheRole() throws Exception {
            // Act: a member creates a duty.
            ResultActions answer = createRefused(jwtOf(tenant.member().getUser()), aNewDuty());

            // Assert: the member is refused for the role.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        }

        @Test
        @DisplayName("An agent may not create a duty, even when its membership holds the admin role")
        void agentHoldingAdmin_isRefused() throws Exception {
            // Arrange: an agent with Kaya access was made admin in the database, which no endpoint allows.
            RequestPostProcessor agent = tokenOf(agentUserId);
            jdbcTemplate.update("UPDATE shrine.organization_members"
                    + " SET role = 'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);

            // Act: the agent creates a duty for itself.
            ResultActions answer = createRefused(agent, aNewDuty());

            // Assert: it is refused at the token for reaching Kaya.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("KAYA_ACCESS"));
        }
    }
}
