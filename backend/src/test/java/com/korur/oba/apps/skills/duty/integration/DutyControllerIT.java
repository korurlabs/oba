package com.korur.oba.apps.skills.duty.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.duty.constant.DutyConstant;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.apps.skills.dutyjournal.support.DutyJournalFixture;
import com.korur.oba.dojo.exception.constant.ExceptionConstant;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.RequestStatements;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Tests the endpoints of the duties of an organization over HTTP: GET /skills/duties, GET /skills/duties/{id},
 * GET /skills/duties/{id}/journal, POST /skills/duties, PUT /skills/duties/{id} and POST /skills/duties/{id}/start and /stop.
 * Shows who may list, read, create, change, start and stop them and who may read their journal, what each answer holds
 * and how every other request is refused.
 *
 * Bigger picture:
 * Covers what only the real access checks, the stored row and the JSON of the request and the answer can show. The
 * duties that exist before a test acts are stored with plain SQL, which skips the checks of the create.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
class DutyControllerIT extends AbstractAgentIT {

    private static final String DUTIES_PATH = "/skills/duties";
    private static final String DUTY_PATH = "/skills/duties/{id}";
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
        agentUserId = anAgentWithSkills(tenant, agentName);
        person = tenant.member().getUser();
        dutyId = DutyFixture.insertDuty(jdbcTemplate, tenant.organization().getId(), agentUserId, person.getId());
    }

    private UUID anAgentWithSkills(Tenant organization, String name) {
        return UUID.fromString(createAgent(organization, name, AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "SKILLS"));
    }

    private RequestPostProcessor tokenOf(UUID agentId) throws Exception {
        return bearerOf(issueToken(tenant, agentId.toString()));
    }

    private static RequestPostProcessor bearerOf(String token) {
        return (MockHttpServletRequest request) -> {
            request.addHeader("Authorization", "Bearer " + token);
            return request;
        };
    }

    private ResultActions readDuty(Tenant organization, UUID id, RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(in(organization, get(DUTY_PATH, id), caller, null));
    }

    private Instant storedInstant(String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM skills.duties WHERE id = ?", Timestamp.class,
                dutyId).toInstant();
    }

    private static Map<String, Object> errorOf(ResultActions answer) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.error");
    }

    private static Map<String, Object> dutyOf(ResultActions answer) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.data");
    }

    // The token of the agent after it was made admin in the database, which no endpoint allows.
    private RequestPostProcessor agentHoldingAdminRole() throws Exception {
        RequestPostProcessor agent = tokenOf(agentUserId);
        jdbcTemplate.update("UPDATE shrine.organization_members"
                + " SET role = 'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);
        return agent;
    }

    // Stores a duty of an organization of its own and returns the duty id.
    private UUID aDutyOfAnotherOrganization() {
        Tenant other = newTenant();
        return DutyFixture.insertDuty(jdbcTemplate, other.organization().getId(),
                anAgentWithSkills(other, uniqueAgentName()), other.member().getUser().getId());
    }

    private UUID storedRepositoryId() {
        return jdbcTemplate.queryForObject("SELECT repository_id FROM skills.duties WHERE id = ?", UUID.class, dutyId);
    }

    // Every column of the stored duty as one text, so any changed value shows; no entry for an unknown id.
    private List<String> storedRowOf(UUID id) {
        return jdbcTemplate.queryForList("SELECT d::text FROM skills.duties d WHERE d.id = ?", String.class, id);
    }

    private void storeStatus(UUID id, String status) {
        jdbcTemplate.update("UPDATE skills.duties SET status = ?::skills_duty_status_enum WHERE id = ?", status, id);
    }

    // Why a duty cannot be started now.
    private enum Obstacle {
        AGENT_DISABLED, NAMED_PERSON_DISABLED, AGENT_WITHOUT_SKILLS, NAMED_PERSON_WITHOUT_SKILLS, REPOSITORY_ARCHIVED
    }

    private void putInTheWay(Obstacle obstacle) {
        String disableUser = "UPDATE shrine.users SET status = 'DISABLED'::shrine_identity_user_status_enum "
                + "WHERE id = ?";
        switch (obstacle) {
            case AGENT_DISABLED -> jdbcTemplate.update(disableUser, agentUserId);
            case NAMED_PERSON_DISABLED -> jdbcTemplate.update(disableUser, person.getId());
            case AGENT_WITHOUT_SKILLS -> jdbcTemplate.update(
                    "DELETE FROM shrine.organization_app_grants WHERE user_id = ?", agentUserId);
            // People hold Skills through their group here, so only the owner keeps it; the agent has its own grant.
            case NAMED_PERSON_WITHOUT_SKILLS -> jdbcTemplate.update("DELETE FROM shrine.organization_app_grants "
                    + "WHERE organization_id = ? AND app = 'SKILLS'::shrine_app_grant_app_enum AND group_id IS NOT NULL",
                    tenant.organization().getId());
            case REPOSITORY_ARCHIVED -> jdbcTemplate.update("UPDATE skills.repositories "
                    + "SET status = 'ARCHIVED'::repository_repository_status_enum WHERE id = ?", storedRepositoryId());
        }
    }

    private ResultActions start(RequestPostProcessor caller, String body) throws Exception {
        return mockMvc.perform(in(tenant, post(DUTY_PATH + "/start", dutyId), caller, body));
    }

    private ResultActions stop(RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(in(tenant, post(DUTY_PATH + "/stop", dutyId), caller, null));
    }

    @Nested
    @DisplayName("Reading one duty of the organization")
    class GetDuty {

        @Test
        @DisplayName("An admin reads every field of a duty, with its agent, people and repository by name")
        void asAdmin_answersEveryStoredField() throws Exception {
            // Arrange: a person raised the weekly limit of ticket starts, and the duty has a repository.
            DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, 6);
            UUID repositoryId = jdbcTemplate.queryForObject("SELECT repository_id FROM skills.duties WHERE id = ?",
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
                    .andExpect(jsonPath("$.data.maxTicketStartsPerWeek").value(6))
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
        @DisplayName("An admin without Skills access may not read a duty")
        void adminWithoutSkillsAccess_isRefused() throws Exception {
            // Arrange: an organization that grants its members no app has a duty. An owner would open every app.
            Tenant ungranted = newTenantWithoutGrants();
            UUID ungrantedDutyId = DutyFixture.insertDuty(jdbcTemplate, ungranted.organization().getId(),
                    anAgentWithSkills(ungranted, uniqueAgentName()), ungranted.member().getUser().getId());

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
                    anAgentWithSkills(other, uniqueAgentName()), other.member().getUser().getId());

            // Act: an admin asks in their own organization for that duty and for an id that does not exist.
            ResultActions foreignAnswer = readDuty(tenant, foreignDutyId, admin);
            ResultActions unknownAnswer = readDuty(tenant, UUID.randomUUID(), admin);

            // Assert: both are not found with the same error, and neither answer holds a duty.
            foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_001"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist())
                    .andExpect(jsonPath("$.data").doesNotExist());
            unknownAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(errorOf(unknownAnswer), errorOf(foreignAnswer));
        }

        @Test
        @DisplayName("An agent may not read a duty, even when its membership holds the admin role")
        void agentHoldingAdmin_isRefused() throws Exception {
            // Arrange: an agent with Skills access was made admin in the database, which no endpoint allows.
            RequestPostProcessor agent = tokenOf(agentUserId);
            jdbcTemplate.update("UPDATE shrine.organization_members"
                    + " SET role = 'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);

            // Act: the agent reads its own duty.
            ResultActions answer = readDuty(tenant, dutyId, agent);

            // Assert: it is refused at the token for reaching Skills and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"))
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
            body.put("maxTicketStartsPerWeek", 4);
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
            return count("SELECT count(*) FROM skills.duties WHERE organization_id = ?", tenant.organization().getId());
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
                    .andExpect(jsonPath("$.data.maxTicketStartsPerWeek").value(4))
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
                    "SELECT organization_id FROM skills.duties WHERE id = ?", UUID.class, createdId));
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
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_003"));
        }

        @Test
        @DisplayName("An agent of another organization is refused exactly like an unknown id")
        void foreignAndUnknownAgent_answerTheSame422() throws Exception {
            // Arrange: another organization has an active agent.
            Tenant other = newTenant();
            Map<String, Object> foreignBody = aNewDuty();
            foreignBody.put("agentUserId", anAgentWithSkills(other, uniqueAgentName()));
            Map<String, Object> unknownBody = aNewDuty();
            unknownBody.put("agentUserId", UUID.randomUUID());

            // Act: an admin creates a duty for that agent and for an id that does not exist.
            ResultActions foreignAnswer = createRefused(admin, foreignBody);
            ResultActions unknownAnswer = createRefused(admin, unknownBody);

            // Assert: both are refused with the same error.
            foreignAnswer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_003"));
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
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_004"));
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
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"))
                    .andExpect(jsonPath("$.error.errorValues.repositoryId").value(foreignRepositoryId.toString()));
            unknownAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"))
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

        // 0 is a valid limit, so a missing one must be refused and never be taken as 0.
        @ParameterizedTest(name = "sent as null: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("A weekly limit of ticket starts left out or sent as null is refused and named")
        void missingOrNullWeeklyLimit_answers422NamingTheLimit(boolean sentAsNull) throws Exception {
            // Arrange: the body holds no number for the limit.
            Map<String, Object> body = aNewDuty();
            if (sentAsNull) {
                body.put("maxTicketStartsPerWeek", null);
            } else {
                body.remove("maxTicketStartsPerWeek");
            }

            // Act: an admin creates the duty.
            ResultActions answer = createRefused(admin, body);

            // Assert: the limit is reported as required.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.maxTicketStartsPerWeek")
                            .value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        @ParameterizedTest
        @ValueSource(ints = {-1, 21})
        @DisplayName("A weekly limit of ticket starts below 0 or above 20 is refused and named")
        void weeklyLimitOutOfRange_answers422NamingTheLimit(int maxTicketStartsPerWeek) throws Exception {
            // Arrange: the limit is outside its range.
            Map<String, Object> body = aNewDuty();
            body.put("maxTicketStartsPerWeek", maxTicketStartsPerWeek);

            // Act: an admin creates the duty.
            ResultActions answer = createRefused(admin, body);

            // Assert: the range of the limit is reported, and nothing is stored.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.maxTicketStartsPerWeek")
                            .value(DutyConstant.TICKET_STARTS_PER_WEEK_MESSAGE));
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
            // Arrange: an agent with Skills access was made admin in the database, which no endpoint allows.
            RequestPostProcessor agent = tokenOf(agentUserId);
            jdbcTemplate.update("UPDATE shrine.organization_members"
                    + " SET role = 'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);

            // Act: the agent creates a duty for itself.
            ResultActions answer = createRefused(agent, aNewDuty());

            // Assert: it is refused at the token for reaching Skills.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"));
        }
    }

    @Nested
    @DisplayName("Changing one duty of the organization")
    class UpdateDuty {

        // A valid change based on version 0 that keeps the agent, the person and the repository. A test breaks one.
        private Map<String, Object> aChange() {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", "Changed duty");
            body.put("goal", "Changed goal");
            body.put("workflowName", "changed-workflow");
            body.put("maxRunsPerDay", 7);
            body.put("maxTicketStartsPerWeek", 5);
            body.put("agentUserId", agentUserId);
            body.put("namedUserId", person.getId());
            body.put("repositoryId", storedRepositoryId());
            body.put("startTime", "23:45");
            body.put("version", 0);
            return body;
        }

        private ResultActions update(RequestPostProcessor caller, UUID id, String body) throws Exception {
            return mockMvc.perform(in(tenant, put(DUTY_PATH, id), caller, body));
        }

        private ResultActions update(RequestPostProcessor caller, UUID id, Map<String, Object> body) throws Exception {
            return update(caller, id, JSON.writeValueAsString(body));
        }

        // Sends a change that must be refused and checks that the duty of this id is stored as before.
        private ResultActions updateRefused(RequestPostProcessor caller, UUID id, String body) throws Exception {
            List<String> rowBefore = storedRowOf(id);
            ResultActions answer = update(caller, id, body);
            answer.andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(rowBefore, storedRowOf(id));
            return answer;
        }

        private ResultActions updateRefused(RequestPostProcessor caller, UUID id, Map<String, Object> body)
                throws Exception {
            return updateRefused(caller, id, JSON.writeValueAsString(body));
        }

        @Test
        @DisplayName("An admin changes every field, becomes the approver and keeps the status, as a later read shows")
        void changeOfEveryField_answersTheNewValuesAsTheReadDoes() throws Exception {
            // Arrange
            // The duty is active, which the change must keep.
            jdbcTemplate.update("UPDATE skills.duties SET status = 'ACTIVE'::skills_duty_status_enum WHERE id = ?", dutyId);
            // The organization has another agent, person and repository to change to.
            String newAgentName = uniqueAgentName();
            UUID newAgentUserId = anAgentWithSkills(tenant, newAgentName);
            User newPerson = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.MEMBER)
                    .getUser();
            UUID newRepositoryId = DutyFixture.insertRepository(jdbcTemplate, tenant.organization().getId());
            Map<String, Object> body = aChange();
            body.put("agentUserId", newAgentUserId);
            body.put("namedUserId", newPerson.getId());
            body.put("repositoryId", newRepositoryId);

            // Act: an admin changes the duty and then reads it.
            ResultActions answer = update(admin, dutyId, body);
            ResultActions readAnswer = readDuty(tenant, dutyId, admin);

            // Assert: the new values are answered with the next version, the admin as approver and the old status.
            User changer = tenant.admin().getUser();
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Duty updated successfully"))
                    .andExpect(jsonPath("$.data.id").value(dutyId.toString()))
                    .andExpect(jsonPath("$.data.name").value("Changed duty"))
                    .andExpect(jsonPath("$.data.goal").value("Changed goal"))
                    .andExpect(jsonPath("$.data.workflowName").value("changed-workflow"))
                    .andExpect(jsonPath("$.data.maxRunsPerDay").value(7))
                    .andExpect(jsonPath("$.data.maxTicketStartsPerWeek").value(5))
                    .andExpect(jsonPath("$.data.version").value(1))
                    .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.agent.id").value(newAgentUserId.toString()))
                    .andExpect(jsonPath("$.data.agent.name").value(newAgentName))
                    .andExpect(jsonPath("$.data.namedUser.id").value(newPerson.getId().toString()))
                    .andExpect(jsonPath("$.data.namedUser.name").value(newPerson.getEmail()))
                    .andExpect(jsonPath("$.data.approver.id").value(changer.getId().toString()))
                    .andExpect(jsonPath("$.data.approver.name").value(changer.getEmail()))
                    .andExpect(jsonPath("$.data.repository.id").value(newRepositoryId.toString()))
                    .andExpect(jsonPath("$.data.repository.name").value("repository"))
                    .andExpect(jsonPath("$.data.startTime").value("23:45"));
            // The read answers the same values. The database keeps the times to the microsecond only.
            readAnswer.andExpect(status().isOk());
            Map<String, Object> changedDuty = dutyOf(answer);
            Map<String, Object> readValues = dutyOf(readAnswer);
            for (String time : new String[] {"createdAt", "updatedAt"}) {
                assertThat(Instant.parse((String) readValues.remove(time))).isCloseTo(
                        Instant.parse((String) changedDuty.remove(time)), within(1, ChronoUnit.MICROS));
            }
            assertEquals(changedDuty, readValues);
        }

        @Test
        @DisplayName("An owner changes a duty as an admin does")
        void asOwner_changesDuty() throws Exception {
            // Act: the owner changes the duty.
            ResultActions answer = update(ownerJwt(tenant), dutyId, aChange());

            // Assert: the duty is changed, approved by the owner.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.name").value("Changed duty"))
                    .andExpect(jsonPath("$.data.approver.id").value(ownerUserId(tenant)));
        }

        @Test
        @DisplayName("The status, approver, organization and id of a duty are not taken from the body")
        void valuesTheClientMayNotChoose_haveNoEffect() throws Exception {
            // Arrange: the body also names all four, with another organization and another approver.
            Tenant other = newTenant();
            UUID sentId = UUID.randomUUID();
            Map<String, Object> body = aChange();
            body.put("status", "ACTIVE");
            body.put("approverUserId", person.getId());
            body.put("organizationId", other.id());
            body.put("id", sentId);

            // Act: an admin changes the duty.
            ResultActions answer = update(admin, dutyId, body);

            // Assert: the duty keeps its id and status, and the admin approves it.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(dutyId.toString()))
                    .andExpect(jsonPath("$.data.status").value("STOPPED"))
                    .andExpect(jsonPath("$.data.approver.id").value(tenant.admin().getUser().getId().toString()));
            // The stored duty stays in its organization, and none has the sent id.
            assertEquals(tenant.organization().getId(), jdbcTemplate.queryForObject(
                    "SELECT organization_id FROM skills.duties WHERE id = ?", UUID.class, dutyId));
            assertEquals(0L, count("SELECT count(*) FROM skills.duties WHERE id = ?", sentId));
        }

        @Test
        @DisplayName("A second change based on the version before the first one is refused")
        void outdatedVersion_answers409() throws Exception {
            // Arrange: the duty was changed once, based on version 0.
            update(admin, dutyId, aChange()).andExpect(status().isOk());
            Map<String, Object> secondChange = aChange();
            secondChange.put("name", "Second change");

            // Act: an admin sends another change based on version 0.
            ResultActions answer = updateRefused(admin, dutyId, secondChange);

            // Assert: the change is refused as outdated.
            answer.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_002"));
        }

        @Test
        @DisplayName("A blank name is refused and named")
        void blankName_answers422NamingTheName() throws Exception {
            // Arrange: the name is only spaces.
            Map<String, Object> body = aChange();
            body.put("name", "   ");

            // Act: an admin changes the duty.
            ResultActions answer = updateRefused(admin, dutyId, body);

            // Assert: the name is reported as required.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.name").value(DutyConstant.NAME_REQUIRED_MESSAGE));
        }

        @ParameterizedTest(name = "sent as null: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("A version left out or sent as null is refused and named")
        void missingOrNullVersion_answers422NamingTheVersion(boolean sentAsNull) throws Exception {
            // Arrange: the body holds no number for the version.
            Map<String, Object> body = aChange();
            if (sentAsNull) {
                body.put("version", null);
            } else {
                body.remove("version");
            }

            // Act: an admin changes the duty.
            ResultActions answer = updateRefused(admin, dutyId, body);

            // Assert: the version is reported as required.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        // 0 is a valid limit, so a missing one must be refused and never be taken as 0.
        @ParameterizedTest(name = "sent as null: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("A weekly limit of ticket starts left out or sent as null is refused and named")
        void missingOrNullWeeklyLimit_answers422NamingTheLimit(boolean sentAsNull) throws Exception {
            // Arrange: the body holds no number for the limit.
            Map<String, Object> body = aChange();
            if (sentAsNull) {
                body.put("maxTicketStartsPerWeek", null);
            } else {
                body.remove("maxTicketStartsPerWeek");
            }

            // Act: an admin changes the duty.
            ResultActions answer = updateRefused(admin, dutyId, body);

            // Assert: the limit is reported as required.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.maxTicketStartsPerWeek")
                            .value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        @ParameterizedTest
        @ValueSource(ints = {-1, 21})
        @DisplayName("A weekly limit of ticket starts below 0 or above 20 is refused and named")
        void weeklyLimitOutOfRange_answers422NamingTheLimit(int maxTicketStartsPerWeek) throws Exception {
            // Arrange: the limit is outside its range.
            Map<String, Object> body = aChange();
            body.put("maxTicketStartsPerWeek", maxTicketStartsPerWeek);

            // Act: an admin changes the duty.
            ResultActions answer = updateRefused(admin, dutyId, body);

            // Assert: the range of the limit is reported, and nothing is changed.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.maxTicketStartsPerWeek")
                            .value(DutyConstant.TICKET_STARTS_PER_WEEK_MESSAGE));
        }

        @Test
        @DisplayName("A body that is no JSON is refused as a bad request")
        void malformedJson_answers400() throws Exception {
            // Act: an admin sends a body that breaks off.
            ResultActions answer = updateRefused(admin, dutyId, "{\"name\":");

            // Assert: the body is refused as malformed.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        }

        @Test
        @DisplayName("A duty of another organization is refused exactly like an unknown id and stays as it was")
        void foreignAndUnknownId_answerTheSame404() throws Exception {
            // Arrange: another organization has a duty.
            UUID foreignDutyId = aDutyOfAnotherOrganization();

            // Act: an admin changes that duty and an id that does not exist.
            ResultActions foreignAnswer = updateRefused(admin, foreignDutyId, aChange());
            ResultActions unknownAnswer = updateRefused(admin, UUID.randomUUID(), aChange());

            // Assert: both are not found with the same error.
            foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_001"));
            unknownAnswer.andExpect(status().isNotFound());
            assertEquals(errorOf(unknownAnswer), errorOf(foreignAnswer));
        }

        @Test
        @DisplayName("An agent of another organization is refused exactly like an unknown id")
        void foreignAndUnknownAgent_answerTheSame422() throws Exception {
            // Arrange: another organization has an active agent.
            Map<String, Object> foreignBody = aChange();
            foreignBody.put("agentUserId", anAgentWithSkills(newTenant(), uniqueAgentName()));
            Map<String, Object> unknownBody = aChange();
            unknownBody.put("agentUserId", UUID.randomUUID());

            // Act: an admin gives the duty to that agent and to an id that does not exist.
            ResultActions foreignAnswer = updateRefused(admin, dutyId, foreignBody);
            ResultActions unknownAnswer = updateRefused(admin, dutyId, unknownBody);

            // Assert: both are refused with the same error.
            foreignAnswer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_003"));
            unknownAnswer.andExpect(status().isUnprocessableEntity());
            assertEquals(errorOf(unknownAnswer), errorOf(foreignAnswer));
        }

        @Test
        @DisplayName("A person of another organization cannot be named")
        void namedPersonOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: the new named person is a member of another organization only.
            Map<String, Object> body = aChange();
            body.put("namedUserId", newTenant().member().getUser().getId());

            // Act: an admin changes the duty.
            ResultActions answer = updateRefused(admin, dutyId, body);

            // Assert: the person is refused as the named person.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_004"));
        }

        @Test
        @DisplayName("A repository of another organization is not found")
        void repositoryOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: another organization has a repository.
            Map<String, Object> body = aChange();
            body.put("repositoryId",
                    DutyFixture.insertRepository(jdbcTemplate, newTenant().organization().getId()));

            // Act: an admin moves the duty to that repository.
            ResultActions answer = updateRefused(admin, dutyId, body);

            // Assert: the repository is not found.
            answer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_NF_001"));
        }

        @Test
        @DisplayName("A member may not change a duty")
        void asMember_isRefusedForTheRole() throws Exception {
            // Act: a member changes the duty.
            ResultActions answer = updateRefused(jwtOf(tenant.member().getUser()), dutyId, aChange());

            // Assert: the member is refused for the role.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        }

        @Test
        @DisplayName("An agent may not change a duty, even when its membership holds the admin role")
        void agentHoldingAdmin_isRefused() throws Exception {
            // Arrange: an agent with the admin role.
            RequestPostProcessor agent = agentHoldingAdminRole();

            // Act: the agent changes its own duty.
            ResultActions answer = updateRefused(agent, dutyId, aChange());

            // Assert: it is refused at the token for reaching Skills.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"));
        }
    }

    @Nested
    @DisplayName("Listing the duties of the organization")
    class GetDuties {

        // The list of the organization; a test adds the query parameters to the path.
        private ResultActions list(Tenant organization, RequestPostProcessor caller, String query) throws Exception {
            return mockMvc.perform(in(organization, get(DUTIES_PATH + query), caller, null));
        }

        private UUID anotherDuty() {
            return DutyFixture.insertDuty(jdbcTemplate, tenant.organization().getId(), agentUserId, person.getId());
        }

        private void createdAt(UUID id, String moment) {
            jdbcTemplate.update("UPDATE skills.duties SET created_at = ?::timestamptz WHERE id = ?", moment, id);
        }

        private List<String> idsOf(ResultActions answer) throws Exception {
            return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.data[*].id");
        }

        // Lists a full page of the given size and counts the SQL statements of that request alone.
        private long statementsOfListing(int amount) throws Exception {
            return RequestStatements.ranBy(() -> list(tenant, admin, "?amount=" + amount)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(amount))).size();
        }

        @Test
        @DisplayName("An admin gets every field of a row, with names and without the goal and the version")
        void asAdmin_answersEveryFieldOfTheRow() throws Exception {
            // Arrange: the approver differs from the named person, and the weekly limit of ticket starts was raised.
            User approver = tenant.admin().getUser();
            jdbcTemplate.update("UPDATE skills.duties SET approver_user_id = ? WHERE id = ?", approver.getId(), dutyId);
            DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, dutyId, 6);
            UUID repositoryId = storedRepositoryId();

            // Act: an admin lists the duties.
            ResultActions answer = list(tenant, admin, "");

            // Assert: the one row holds the stored values. A person without a profile name is shown by email.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Duties retrieved successfully"))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(dutyId.toString()))
                    .andExpect(jsonPath("$.data[0].name").value("Sample duty"))
                    .andExpect(jsonPath("$.data[0].workflowName").value(DutyFixture.WORKFLOW_NAME))
                    .andExpect(jsonPath("$.data[0].maxRunsPerDay").value(DutyFixture.MAX_RUNS_PER_DAY))
                    .andExpect(jsonPath("$.data[0].maxTicketStartsPerWeek").value(6))
                    .andExpect(jsonPath("$.data[0].status").value("STOPPED"))
                    .andExpect(jsonPath("$.data[0].agent.id").value(agentUserId.toString()))
                    .andExpect(jsonPath("$.data[0].agent.name").value(agentName))
                    .andExpect(jsonPath("$.data[0].namedUser.id").value(person.getId().toString()))
                    .andExpect(jsonPath("$.data[0].namedUser.name").value(person.getEmail()))
                    .andExpect(jsonPath("$.data[0].approver.id").value(approver.getId().toString()))
                    .andExpect(jsonPath("$.data[0].approver.name").value(approver.getEmail()))
                    .andExpect(jsonPath("$.data[0].repository.id").value(repositoryId.toString()))
                    .andExpect(jsonPath("$.data[0].repository.name").value("repository"))
                    .andExpect(jsonPath("$.data[0].startTime").value("06:30"))
                    .andExpect(jsonPath("$.data[0].goal").doesNotExist())
                    .andExpect(jsonPath("$.data[0].version").doesNotExist());
            String body = answer.andReturn().getResponse().getContentAsString();
            String creation = JsonPath.read(body, "$.data[0].createdAt");
            String lastUpdate = JsonPath.read(body, "$.data[0].updatedAt");
            assertEquals(storedInstant("created_at"), Instant.parse(creation));
            assertEquals(storedInstant("updated_at"), Instant.parse(lastUpdate));
        }

        @Test
        @DisplayName("An owner lists the duties as an admin does")
        void asOwner_answersTheDuties() throws Exception {
            // Act: the owner lists the duties.
            ResultActions answer = list(tenant, ownerJwt(tenant), "");

            // Assert: the duty is listed.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].id").value(dutyId.toString()));
        }

        @Test
        @DisplayName("The newest duty comes first, also when the caller asks for the oldest first")
        void threeDuties_comeNewestFirstWhateverTheSortAsked() throws Exception {
            // Arrange: the order of the creation times differs from the order in which the duties were stored.
            UUID newest = anotherDuty();
            UUID oldest = anotherDuty();
            createdAt(oldest, "2026-12-01T08:00:00Z");
            createdAt(dutyId, "2026-12-02T08:00:00Z");
            createdAt(newest, "2026-12-03T08:00:00Z");

            // Act: an admin lists the duties without a sort and with an ascending one.
            ResultActions unsorted = list(tenant, admin, "");
            ResultActions ascending = list(tenant, admin, "?sortBy=createdAt&sortDirection=asc");

            // Assert: both lists come newest first.
            List<String> newestFirst = List.of(newest.toString(), dutyId.toString(), oldest.toString());
            unsorted.andExpect(status().isOk());
            assertEquals(newestFirst, idsOf(unsorted));
            ascending.andExpect(status().isOk());
            assertEquals(newestFirst, idsOf(ascending));
        }

        @Test
        @DisplayName("Duties created at the same moment come by id, highest first")
        void sameCreationTime_comesByIdDescending() throws Exception {
            // Arrange: two duties with one creation time.
            UUID secondDutyId = anotherDuty();
            createdAt(dutyId, "2026-12-01T08:00:00Z");
            createdAt(secondDutyId, "2026-12-01T08:00:00Z");
            // The ids are ordered as text, which agrees with the database; UUID.compareTo does not.
            List<String> highestFirst = new ArrayList<>(List.of(dutyId.toString(), secondDutyId.toString()));
            highestFirst.sort(Collections.reverseOrder());

            // Act: an admin lists the duties.
            ResultActions answer = list(tenant, admin, "");

            // Assert: the higher id comes first.
            answer.andExpect(status().isOk());
            assertEquals(highestFirst, idsOf(answer));
        }

        @Test
        @DisplayName("Three duties make two pages of an amount of two")
        void amountOfTwo_splitsThreeDutiesIntoTwoPages() throws Exception {
            // Arrange: the organization has three duties.
            anotherDuty();
            anotherDuty();

            // Act: an admin lists both pages.
            ResultActions firstPage = list(tenant, admin, "?amount=2");
            ResultActions secondPage = list(tenant, admin, "?amount=2&page=2");

            // Assert: two rows and then one, each page naming the total and its place.
            firstPage.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.pagination.totalPages").value(2))
                    .andExpect(jsonPath("$.pagination.currentPage").value(1))
                    .andExpect(jsonPath("$.pagination.last").value(false));
            secondPage.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.pagination.totalPages").value(2))
                    .andExpect(jsonPath("$.pagination.currentPage").value(2))
                    .andExpect(jsonPath("$.pagination.last").value(true));
        }

        @ParameterizedTest(name = "query \"{0}\" gives a page size of {1}")
        @CsvSource({"'', 25", "?amount=50, 50"})
        @DisplayName("A page holds 25 rows by default and may hold 50")
        void defaultAndLargestAmount_areAccepted(String query, int pageSize) throws Exception {
            // Act: an admin lists the duties.
            ResultActions answer = list(tenant, admin, query);

            // Assert: the page has the expected size.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.pageSize").value(pageSize));
        }

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"amount, 51", "amount, 0", "page, 0"})
        @DisplayName("An amount outside 1 to 50 and a page below 1 are refused and named")
        void pagingOutOfRange_answers422NamingTheParameter(String parameter, int value) throws Exception {
            // Act: an admin lists the duties with the value.
            ResultActions answer = list(tenant, admin, "?" + parameter + "=" + value);

            // Assert: the parameter is reported as invalid and no rows are answered.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues." + parameter).exists())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An organization without duties gets an empty list")
        void organizationWithoutDuties_answersAnEmptyList() throws Exception {
            // Arrange: another organization without a duty.
            Tenant empty = newTenant();

            // Act: its admin lists the duties.
            ResultActions answer = list(empty, jwtOf(empty.admin().getUser()), "");

            // Assert: the list is empty.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(jsonPath("$.pagination.totalElements").value(0));
        }

        @Test
        @DisplayName("A duty of another organization is neither listed nor counted")
        void dutyOfAnotherOrganization_isAbsentAndNotCounted() throws Exception {
            // Arrange: another organization has a duty.
            aDutyOfAnotherOrganization();

            // Act: an admin lists the duties.
            ResultActions answer = list(tenant, admin, "");

            // Assert: only the own duty is listed and counted.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(1));
            assertEquals(List.of(dutyId.toString()), idsOf(answer));
        }

        @Test
        @DisplayName("An admin of another organization may not list the duties of this one")
        void adminOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: an admin of another organization.
            RequestPostProcessor outsider = jwtOf(newTenant().admin().getUser());

            // Act: that person lists the duties and names this organization in the header.
            ResultActions answer = list(tenant, outsider, "");

            // Assert: the person is refused as no member and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A member may not list the duties")
        void asMember_isRefusedForTheRole() throws Exception {
            // Act: a member lists the duties.
            ResultActions answer = list(tenant, jwtOf(tenant.member().getUser()), "");

            // Assert: the member is refused for the role and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An agent may not list the duties, even when its membership holds the admin role")
        void agentHoldingAdmin_isRefused() throws Exception {
            // Arrange: an agent with the admin role.
            RequestPostProcessor agent = agentHoldingAdminRole();

            // Act: the agent lists the duties.
            ResultActions answer = list(tenant, agent, "");

            // Assert: it is refused at the token for reaching Skills and gets no duty.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A page of 2 and a page of 5 duties run the same number of statements")
        void pageOfTwoAndPageOfFive_runTheSameNumberOfStatements() throws Exception {
            // Arrange: five duties, alternating between two agents and two people.
            UUID secondAgentUserId = anAgentWithSkills(tenant, uniqueAgentName());
            UUID secondPersonId = tenant.owner().getUser().getId();
            for (int index = 0; index < 4; index++) {
                if (index % 2 == 0) {
                    DutyFixture.insertDuty(jdbcTemplate, tenant.organization().getId(), secondAgentUserId,
                            secondPersonId);
                } else {
                    anotherDuty();
                }
            }
            // The first call warms the plan caches and the connection pool, as a running server has.
            statementsOfListing(2);

            // Act: an admin lists a page of 2 and a page of 5 duties.
            long statementsForTwo = statementsOfListing(2);
            long statementsForFive = statementsOfListing(5);

            // Assert: the larger page runs no more statements.
            assertEquals(statementsForTwo, statementsForFive);
        }
    }

    @Nested
    @DisplayName("Reading the journal of a duty")
    class GetDutyJournal {

        private static final String JOURNAL_PATH = DUTY_PATH + "/journal";
        private static final Instant ENTRY_TIME = Instant.parse("2026-12-01T08:00:00Z");

        private UUID runId;

        @BeforeEach
        void storeRun() {
            runId = aRunOf(tenant, dutyId, agentUserId);
        }

        // A finished run of the duty, which the schedulers of the application leave alone.
        private UUID aRunOf(Tenant organization, UUID dutyOfTheRun, UUID agentOfTheRun) {
            return DutyFixture.insertRun(jdbcTemplate, organization.organization().getId(), dutyOfTheRun,
                    agentOfTheRun, organization.member().getUser().getId(), AgentRunState.SUCCEEDED);
        }

        // An entry of the duty that was written at the given time.
        private UUID anEntryWrittenAt(Instant writtenAt) {
            return DutyJournalFixture.insertEntry(jdbcTemplate, tenant.organization().getId(), dutyId, runId,
                    writtenAt);
        }

        // Another duty of this organization, whose own run wrote one entry.
        private void anotherDutyWithAnEntry() {
            UUID otherDutyId = DutyFixture.insertDuty(jdbcTemplate, tenant.organization().getId(), agentUserId,
                    person.getId());
            DutyJournalFixture.insertEntry(jdbcTemplate, tenant.organization().getId(), otherDutyId,
                    aRunOf(tenant, otherDutyId, agentUserId), ENTRY_TIME);
        }

        // A duty with one entry in the given organization; returns the duty id.
        private UUID aDutyWithAnEntryIn(Tenant organization) {
            UUID agentOfTheDuty = anAgentWithSkills(organization, uniqueAgentName());
            UUID storedDutyId = DutyFixture.insertDuty(jdbcTemplate, organization.organization().getId(),
                    agentOfTheDuty, organization.member().getUser().getId());
            DutyJournalFixture.insertEntry(jdbcTemplate, organization.organization().getId(), storedDutyId,
                    aRunOf(organization, storedDutyId, agentOfTheDuty), ENTRY_TIME);
            return storedDutyId;
        }

        // The journal of a duty; a test adds the query parameters to the path.
        private ResultActions readJournal(Tenant organization, UUID id, RequestPostProcessor caller, String query)
                throws Exception {
            return mockMvc.perform(in(organization, get(JOURNAL_PATH + query, id), caller, null));
        }

        private List<String> idsOf(ResultActions answer) throws Exception {
            return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.data[*].id");
        }

        // Every column of the stored entry as one text, so any changed value shows; no element for a deleted entry.
        private List<String> storedEntryOf(UUID entryId) {
            return jdbcTemplate.queryForList("SELECT e::text FROM skills.duty_journal_entries e WHERE e.id = ?",
                    String.class, entryId);
        }

        @Test
        @DisplayName("An admin gets every field of an entry")
        void asAdmin_answersEveryFieldOfTheEntry() throws Exception {
            // Arrange: a run of the duty wrote one entry.
            UUID entryId = anEntryWrittenAt(ENTRY_TIME);

            // Act: an admin reads the journal.
            ResultActions answer = readJournal(tenant, dutyId, admin, "");

            // Assert: the one row holds the stored values, each text in its own field.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Duty journal retrieved successfully"))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(entryId.toString()))
                    .andExpect(jsonPath("$.data[0].runId").value(runId.toString()))
                    .andExpect(jsonPath("$.data[0].observation").value(DutyJournalFixture.OBSERVATION))
                    .andExpect(jsonPath("$.data[0].action").value(DutyJournalFixture.ACTION))
                    .andExpect(jsonPath("$.data[0].reason").value(DutyJournalFixture.REASON));
            String writtenAt = JsonPath.read(answer.andReturn().getResponse().getContentAsString(),
                    "$.data[0].createdAt");
            assertEquals(ENTRY_TIME, Instant.parse(writtenAt));
        }

        @Test
        @DisplayName("An owner reads the journal as an admin does")
        void asOwner_answersTheEntry() throws Exception {
            // Arrange: the journal has one entry.
            UUID entryId = anEntryWrittenAt(ENTRY_TIME);

            // Act: the owner reads the journal.
            ResultActions answer = readJournal(tenant, dutyId, ownerJwt(tenant), "");

            // Assert: the entry is listed.
            answer.andExpect(status().isOk());
            assertEquals(List.of(entryId.toString()), idsOf(answer));
        }

        @ParameterizedTest(name = "query \"{0}\"")
        @ValueSource(strings = {"", "?sortBy=createdAt&sortDirection=asc"})
        @DisplayName("The newest entry comes first, also when the caller asks for the oldest first")
        void threeEntries_comeNewestFirstWhateverTheSortAsked(String query) throws Exception {
            // Arrange: the entries are stored in another order than they were written.
            UUID middle = anEntryWrittenAt(ENTRY_TIME.plusSeconds(60));
            UUID newest = anEntryWrittenAt(ENTRY_TIME.plusSeconds(120));
            UUID oldest = anEntryWrittenAt(ENTRY_TIME);

            // Act: an admin reads the journal.
            ResultActions answer = readJournal(tenant, dutyId, admin, query);

            // Assert: the entries come newest first.
            answer.andExpect(status().isOk());
            assertEquals(List.of(newest.toString(), middle.toString(), oldest.toString()), idsOf(answer));
        }

        @Test
        @DisplayName("Entries written at the same moment come by id, highest first")
        void sameMoment_comesByIdDescending() throws Exception {
            // Arrange: three entries of one moment.
            List<String> highestFirst = new ArrayList<>();
            for (int index = 0; index < 3; index++) {
                highestFirst.add(anEntryWrittenAt(ENTRY_TIME).toString());
            }
            // The ids are ordered as text, which agrees with the database; UUID.compareTo does not.
            highestFirst.sort(Collections.reverseOrder());

            // Act: an admin reads the journal.
            ResultActions answer = readJournal(tenant, dutyId, admin, "");

            // Assert: the highest id comes first.
            answer.andExpect(status().isOk());
            assertEquals(highestFirst, idsOf(answer));
        }

        @Test
        @DisplayName("Three entries make two pages of an amount of two, and no entry is on both")
        void amountOfTwo_splitsThreeEntriesIntoTwoPages() throws Exception {
            // Arrange: the journal has three entries.
            UUID oldest = anEntryWrittenAt(ENTRY_TIME);
            UUID middle = anEntryWrittenAt(ENTRY_TIME.plusSeconds(60));
            UUID newest = anEntryWrittenAt(ENTRY_TIME.plusSeconds(120));

            // Act: an admin reads both pages.
            ResultActions firstPage = readJournal(tenant, dutyId, admin, "?amount=2");
            ResultActions secondPage = readJournal(tenant, dutyId, admin, "?amount=2&page=2");

            // Assert: the two newest entries and then the oldest, each page naming the total and its place.
            firstPage.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.pagination.totalPages").value(2))
                    .andExpect(jsonPath("$.pagination.currentPage").value(1))
                    .andExpect(jsonPath("$.pagination.last").value(false));
            assertEquals(List.of(newest.toString(), middle.toString()), idsOf(firstPage));
            secondPage.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(3))
                    .andExpect(jsonPath("$.pagination.totalPages").value(2))
                    .andExpect(jsonPath("$.pagination.currentPage").value(2))
                    .andExpect(jsonPath("$.pagination.last").value(true));
            assertEquals(List.of(oldest.toString()), idsOf(secondPage));
        }

        @Test
        @DisplayName("A duty without entries has an empty journal, also when another duty has an entry")
        void dutyWithoutEntries_answersAnEmptyList() throws Exception {
            // Arrange: only another duty of the organization has an entry.
            anotherDutyWithAnEntry();

            // Act: an admin reads the journal of the duty without entries.
            ResultActions answer = readJournal(tenant, dutyId, admin, "");

            // Assert: no entry is listed or counted.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(jsonPath("$.pagination.totalElements").value(0));
        }

        @Test
        @DisplayName("An entry of another duty of the organization is neither listed nor counted")
        void entryOfAnotherDuty_isAbsentAndNotCounted() throws Exception {
            // Arrange: this duty and another one have an entry each.
            UUID entryId = anEntryWrittenAt(ENTRY_TIME);
            anotherDutyWithAnEntry();

            // Act: an admin reads the journal of this duty.
            ResultActions answer = readJournal(tenant, dutyId, admin, "");

            // Assert: only its own entry is listed and counted.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.pagination.totalElements").value(1));
            assertEquals(List.of(entryId.toString()), idsOf(answer));
        }

        // The values are texts, because one of them is larger than an int.
        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"page, 10001", "page, 2147483647", "page, 99999999999", "page, 0", "amount, 51", "amount, 0"})
        @DisplayName("A page outside 1 to 10000 and an amount outside 1 to 50 are refused and named")
        void pagingOutOfRange_answers422NamingTheParameter(String parameter, String value) throws Exception {
            // Arrange: the journal has an entry that could be answered.
            anEntryWrittenAt(ENTRY_TIME);

            // Act: an admin reads the journal with the value.
            ResultActions answer = readJournal(tenant, dutyId, admin, "?" + parameter + "=" + value);

            // Assert: the parameter is reported as invalid and no entry is answered.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues." + parameter).exists())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("The last page a reader may ask for is accepted and is empty in a short journal")
        void lastAllowedPage_answersNoRows() throws Exception {
            // Arrange: the journal has one entry, which is on the first page.
            anEntryWrittenAt(ENTRY_TIME);

            // Act: an admin reads page 10000.
            ResultActions answer = readJournal(tenant, dutyId, admin, "?page=10000");

            // Assert: the page is accepted and holds no entry.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("A duty of another organization is refused exactly like an unknown id")
        void foreignAndUnknownId_answerTheSame404() throws Exception {
            // Arrange: a duty of another organization has an entry.
            UUID foreignDutyId = aDutyWithAnEntryIn(newTenant());

            // Act: an admin asks in their own organization for that journal and for one of an unknown duty.
            ResultActions foreignAnswer = readJournal(tenant, foreignDutyId, admin, "");
            ResultActions unknownAnswer = readJournal(tenant, UUID.randomUUID(), admin, "");

            // Assert: both are not found with the same error, and neither answer holds an entry.
            foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
            unknownAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(errorOf(unknownAnswer), errorOf(foreignAnswer));
        }

        @Test
        @DisplayName("A member may not read the journal")
        void asMember_isRefusedForTheRole() throws Exception {
            // Arrange: the journal has an entry.
            anEntryWrittenAt(ENTRY_TIME);

            // Act: a member reads the journal.
            ResultActions answer = readJournal(tenant, dutyId, jwtOf(tenant.member().getUser()), "");

            // Assert: the member is refused for the role and gets no entry.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An admin of another organization may not read the journal of a duty of this one")
        void adminOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: the journal has an entry, and a person is admin of another organization.
            anEntryWrittenAt(ENTRY_TIME);
            RequestPostProcessor outsider = jwtOf(newTenant().admin().getUser());

            // Act: that person reads the journal and names this organization in the header.
            ResultActions answer = readJournal(tenant, dutyId, outsider, "");

            // Assert: the person is refused as no member and gets no entry.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An admin without Skills access may not read the journal")
        void adminWithoutSkillsAccess_isRefused() throws Exception {
            // Arrange: an organization that grants its members no app has a duty with an entry.
            Tenant ungranted = newTenantWithoutGrants();
            UUID ungrantedDutyId = aDutyWithAnEntryIn(ungranted);

            // Act: its admin reads the journal.
            ResultActions answer = readJournal(ungranted, ungrantedDutyId, jwtOf(ungranted.admin().getUser()), "");

            // Assert: the admin is refused for the app and gets no entry.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("APP_SEC_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("An agent may not read its own journal, even when its membership holds the admin role")
        void agentHoldingAdmin_isRefused() throws Exception {
            // Arrange: the journal has an entry, and the agent of the duty holds the admin role.
            anEntryWrittenAt(ENTRY_TIME);
            RequestPostProcessor agent = agentHoldingAdminRole();

            // Act: the agent reads the journal of its duty.
            ResultActions answer = readJournal(tenant, dutyId, agent, "");

            // Assert: it is refused at the token for reaching Skills and gets no entry.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("The machine token of an agent does not open the journal")
        void machineTokenOfTheAgent_answers401() throws Exception {
            // Arrange: the journal has an entry, and the owner registered a machine for the agent of the duty.
            anEntryWrittenAt(ENTRY_TIME);
            ResultActions registration = mockMvc.perform(in(tenant, post("/skills/machines"), ownerJwt(tenant),
                    "{\"machineName\":\"cloud\",\"userId\":\"" + agentUserId + "\"}"));
            registration.andExpect(status().isCreated());
            String machineToken = read(registration.andReturn(), "$.data.token");

            // Act: the journal is read with the token of that machine.
            ResultActions answer = readJournal(tenant, dutyId, bearerOf(machineToken), "");

            // Assert: the token is refused outside the machine paths and no entry is answered.
            answer.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("SKL_SEC_003"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
        @DisplayName("Nobody can write to the journal of a duty over HTTP")
        void writeToTheJournal_answers405AndKeepsTheEntry(String method) throws Exception {
            // Arrange: the journal has one entry.
            UUID entryId = anEntryWrittenAt(ENTRY_TIME);
            List<String> entryBefore = storedEntryOf(entryId);

            // Act: an admin sends a writing request to the journal.
            ResultActions answer = mockMvc.perform(in(tenant,
                    request(HttpMethod.valueOf(method), JOURNAL_PATH, dutyId), admin, null));

            // Assert: the method is not supported, and the stored entry is unchanged and still the only one.
            answer.andExpect(status().isMethodNotAllowed());
            assertEquals(entryBefore, storedEntryOf(entryId));
            readJournal(tenant, dutyId, admin, "").andExpect(jsonPath("$.pagination.totalElements").value(1));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
        @DisplayName("Nobody can change or delete one entry of the journal over HTTP")
        void writeToOneEntry_isRefusedAndKeepsTheEntry(String method) throws Exception {
            // Arrange: the journal has one entry.
            UUID entryId = anEntryWrittenAt(ENTRY_TIME);
            List<String> entryBefore = storedEntryOf(entryId);

            // Act: an admin sends a writing request to the entry.
            ResultActions answer = mockMvc.perform(in(tenant,
                    request(HttpMethod.valueOf(method), JOURNAL_PATH + "/{entryId}", dutyId, entryId), admin, null));

            // Assert: the request is refused, and the stored entry is unchanged.
            answer.andExpect(status().is4xxClientError());
            assertEquals(entryBefore, storedEntryOf(entryId));
        }

        @Test
        @DisplayName("A request without the organization header is refused")
        void missingHeader_answers400() throws Exception {
            // Act: an admin reads the journal without naming an organization.
            ResultActions answer = mockMvc.perform(get(JOURNAL_PATH, dutyId).with(admin));

            // Assert: the header is reported as missing and no journal is answered.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_007"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A duty id that is no id is refused")
        void malformedId_answers400() throws Exception {
            // Act: an admin asks for the journal of a duty by a value that is no UUID.
            ResultActions answer = mockMvc.perform(in(tenant, get(JOURNAL_PATH, "nope"), admin, null));

            // Assert: the request is refused as malformed.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("A request without a token is refused")
        void withoutJwt_answers401() throws Exception {
            // Act: the journal is read with a valid header and no token.
            ResultActions answer = mockMvc.perform(get(JOURNAL_PATH, dutyId)
                    .header("X-Organization-ID", tenant.id()));

            // Assert: the caller is not authenticated and gets no journal.
            answer.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
    }

    // What starting and stopping have in common: who may do it and what a success answers.
    abstract class StartOrStop {

        // Sends the request of the nested class; a start is based on version 0.
        abstract ResultActions send(Tenant organization, UUID id, RequestPostProcessor caller) throws Exception;

        // Gives a duty the status from which the request of the nested class would change it.
        abstract void makeChangeable(UUID id);

        abstract String statusAfter();

        abstract String message();

        abstract UUID approverAfter(User caller);

        // Sends a request that must be refused and checks that no column of the duty of this id changed.
        private ResultActions sendRefused(Tenant organization, UUID id, RequestPostProcessor caller)
                throws Exception {
            List<String> rowBefore = storedRowOf(id);
            ResultActions answer = send(organization, id, caller);
            answer.andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(rowBefore, storedRowOf(id));
            return answer;
        }

        @ParameterizedTest(name = "as owner: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("An admin and an owner succeed, and a later read answers the same duty")
        void asAdminOrOwner_answersTheDutyAsALaterReadDoes(boolean asOwner) throws Exception {
            // Arrange: the duty is approved by the named person.
            makeChangeable(dutyId);
            User caller = tenant.admin().getUser();
            if (asOwner) {
                caller = tenant.owner().getUser();
            }

            // Act: the caller sends the request and then reads the duty.
            ResultActions answer = send(tenant, dutyId, jwtOf(caller));
            ResultActions readAnswer = readDuty(tenant, dutyId, admin);

            // Assert: the new status, the next version and the expected approver are answered.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value(message()))
                    .andExpect(jsonPath("$.data.status").value(statusAfter()))
                    .andExpect(jsonPath("$.data.version").value(1))
                    .andExpect(jsonPath("$.data.approver.id").value(approverAfter(caller).toString()));
            // The read answers the same values. The database keeps the times to the microsecond only.
            readAnswer.andExpect(status().isOk());
            Map<String, Object> answeredDuty = dutyOf(answer);
            Map<String, Object> readValues = dutyOf(readAnswer);
            for (String time : new String[] {"createdAt", "updatedAt"}) {
                assertThat(Instant.parse((String) readValues.remove(time))).isCloseTo(
                        Instant.parse((String) answeredDuty.remove(time)), within(1, ChronoUnit.MICROS));
            }
            assertEquals(answeredDuty, readValues);
        }

        @Test
        @DisplayName("A member is refused and the duty stays as it was")
        void asMember_isRefusedForTheRole() throws Exception {
            // Arrange: the duty has a status that the request would change.
            makeChangeable(dutyId);

            // Act: a member sends the request.
            ResultActions answer = sendRefused(tenant, dutyId, jwtOf(tenant.member().getUser()));

            // Assert: the member is refused for the role.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        }

        @Test
        @DisplayName("An agent is refused, even when its membership holds the admin role")
        void agentHoldingAdmin_isRefused() throws Exception {
            // Arrange: the request would change the duty, and an agent holds the admin role.
            makeChangeable(dutyId);
            RequestPostProcessor agent = agentHoldingAdminRole();

            // Act: the agent sends the request.
            ResultActions answer = sendRefused(tenant, dutyId, agent);

            // Assert: it is refused at the token for reaching Skills.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                    .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"));
        }

        @Test
        @DisplayName("An admin without Skills access is refused and the duty stays as it was")
        void adminWithoutSkillsAccess_isRefused() throws Exception {
            // Arrange: an organization that grants its members no app has a duty.
            Tenant ungranted = newTenantWithoutGrants();
            UUID ungrantedDutyId = DutyFixture.insertDuty(jdbcTemplate, ungranted.organization().getId(),
                    anAgentWithSkills(ungranted, uniqueAgentName()), ungranted.member().getUser().getId());
            makeChangeable(ungrantedDutyId);

            // Act: its admin sends the request.
            ResultActions answer = sendRefused(ungranted, ungrantedDutyId, jwtOf(ungranted.admin().getUser()));

            // Assert: the admin is refused for the app.
            answer.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("APP_SEC_001"));
        }

        @Test
        @DisplayName("A duty of another organization is refused exactly like an unknown id and stays as it was")
        void foreignAndUnknownId_answerTheSame404() throws Exception {
            // Arrange: another organization has a duty.
            UUID foreignDutyId = aDutyOfAnotherOrganization();
            makeChangeable(foreignDutyId);

            // Act: an admin sends the request for that duty and for an id that does not exist.
            ResultActions foreignAnswer = sendRefused(tenant, foreignDutyId, admin);
            ResultActions unknownAnswer = sendRefused(tenant, UUID.randomUUID(), admin);

            // Assert: both are not found with the same error.
            foreignAnswer.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_001"));
            unknownAnswer.andExpect(status().isNotFound());
            assertEquals(errorOf(unknownAnswer), errorOf(foreignAnswer));
        }
    }

    @Nested
    @DisplayName("Starting one duty of the organization")
    class StartDuty extends StartOrStop {

        private static final String FIRST_VERSION = "{\"version\":0}";

        @Override
        ResultActions send(Tenant organization, UUID id, RequestPostProcessor caller) throws Exception {
            return mockMvc.perform(in(organization, post(DUTY_PATH + "/start", id), caller, FIRST_VERSION));
        }

        // The duty is stored STOPPED, from which a start changes it.
        @Override
        void makeChangeable(UUID id) {
            storeStatus(id, "STOPPED");
        }

        @Override
        String statusAfter() {
            return "ACTIVE";
        }

        @Override
        String message() {
            return "Duty started successfully";
        }

        @Override
        UUID approverAfter(User caller) {
            return caller.getId();
        }

        // Sends a start that must be refused and checks that no column of the duty changed.
        private ResultActions startRefused(RequestPostProcessor caller, String body) throws Exception {
            List<String> rowBefore = storedRowOf(dutyId);
            ResultActions answer = start(caller, body);
            answer.andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(rowBefore, storedRowOf(dutyId));
            return answer;
        }

        @ParameterizedTest(name = "duty is {0}")
        @ValueSource(strings = {"STOPPED", "ACTIVE"})
        @DisplayName("A start based on an outdated version is refused, also for an active duty")
        void outdatedVersion_answers409(String storedStatus) throws Exception {
            // Arrange: the duty was saved again after the person read version 0.
            storeStatus(dutyId, storedStatus);
            jdbcTemplate.update("UPDATE skills.duties SET version = 1 WHERE id = ?", dutyId);

            // Act: the admin starts the duty with the outdated version.
            ResultActions answer = startRefused(admin, FIRST_VERSION);

            // Assert: the start is refused as based on an outdated version.
            answer.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_002"));
        }

        @ParameterizedTest(name = "body {0}")
        @ValueSource(strings = {"{}", "{\"version\":null}"})
        @DisplayName("A version left out or sent as null is refused and named")
        void missingOrNullVersion_answers422NamingTheVersion(String body) throws Exception {
            // Act: the admin starts the duty without a version value.
            ResultActions answer = startRefused(admin, body);

            // Assert: the version is reported as required.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                    .andExpect(jsonPath("$.error.errorValues.version").value(ExceptionConstant.MSG_REQUIRED_VALUE));
        }

        @Test
        @DisplayName("A body that is no JSON is refused as a bad request")
        void malformedJson_answers400() throws Exception {
            // Act: the admin sends a body that breaks off after the name of the version.
            ResultActions answer = startRefused(admin, "{\"version\":");

            // Assert: the body is refused as a bad request.
            answer.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        }

        @ParameterizedTest(name = "{0} gives {1}")
        @CsvSource({"AGENT_DISABLED, SKL_DTY_003", "NAMED_PERSON_DISABLED, SKL_DTY_004",
                "AGENT_WITHOUT_SKILLS, APP_VAL_002", "NAMED_PERSON_WITHOUT_SKILLS, APP_VAL_002",
                "REPOSITORY_ARCHIVED, SKL_VAL_002"})
        @DisplayName("An agent, named person or repository that is not usable now refuses the start")
        void unusableReference_answers422(Obstacle obstacle, String errorCode) throws Exception {
            // Arrange: the duty's agent, named person or repository is not usable now.
            putInTheWay(obstacle);

            // Act: the owner starts the duty, who opens every app without a grant.
            ResultActions answer = startRefused(ownerJwt(tenant), FIRST_VERSION);

            // Assert: the start is refused with the error of what is not usable.
            answer.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value(errorCode));
        }

        @Test
        @DisplayName("Another person who starts an active duty again changes nothing, the approver included")
        void repeatWithTheCurrentVersion_changesNoColumn() throws Exception {
            // Arrange: the admin started the duty.
            start(admin, FIRST_VERSION).andExpect(status().isOk());
            List<String> rowBefore = storedRowOf(dutyId);

            // Act: the owner starts it with the version it has now.
            ResultActions answer = start(ownerJwt(tenant), "{\"version\":1}");

            // Assert: the answer and the stored row are those of the admin's start.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.version").value(1))
                    .andExpect(jsonPath("$.data.approver.id").value(tenant.admin().getUser().getId().toString()));
            assertEquals(rowBefore, storedRowOf(dutyId));
        }

        @Test
        @DisplayName("A repeated start with the first version is refused and the duty stays active")
        void repeatWithTheFirstVersion_answers409AndStaysActive() throws Exception {
            // Arrange: the admin started the duty, which gave it the next version.
            start(admin, FIRST_VERSION).andExpect(status().isOk());

            // Act: the admin starts it again with the first version.
            ResultActions answer = startRefused(admin, FIRST_VERSION);

            // Assert: the start is refused as outdated, and the duty is still active.
            answer.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("SKL_DTY_002"));
            assertEquals("ACTIVE", jdbcTemplate.queryForObject(
                    "SELECT status::text FROM skills.duties WHERE id = ?", String.class, dutyId));
        }
    }

    @Nested
    @DisplayName("Stopping one duty of the organization")
    class StopDuty extends StartOrStop {

        @Override
        ResultActions send(Tenant organization, UUID id, RequestPostProcessor caller) throws Exception {
            return mockMvc.perform(in(organization, post(DUTY_PATH + "/stop", id), caller, null));
        }

        // Only a duty that is not stopped shows whether a stop wrote it.
        @Override
        void makeChangeable(UUID id) {
            storeStatus(id, "ACTIVE");
        }

        @Override
        String statusAfter() {
            return "STOPPED";
        }

        @Override
        String message() {
            return "Duty stopped successfully";
        }

        // A stop keeps the approver the duty was stored with.
        @Override
        UUID approverAfter(User caller) {
            return person.getId();
        }

        @Test
        @DisplayName("Stopping a stopped duty again changes nothing")
        void repeat_changesNoColumn() throws Exception {
            // Arrange: the active duty was stopped.
            makeChangeable(dutyId);
            stop(admin).andExpect(status().isOk());
            List<String> rowBefore = storedRowOf(dutyId);

            // Act: the owner stops the duty again.
            ResultActions answer = stop(ownerJwt(tenant));

            // Assert: the duty is answered as stopped at the same version, and no column changed.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("STOPPED"))
                    .andExpect(jsonPath("$.data.version").value(1));
            assertEquals(rowBefore, storedRowOf(dutyId));
        }

        @ParameterizedTest
        @EnumSource(value = Obstacle.class, names = {"AGENT_DISABLED", "NAMED_PERSON_DISABLED", "REPOSITORY_ARCHIVED"})
        @DisplayName("A duty is stopped also when it could not be started now")
        void unusableReference_stillStops(Obstacle obstacle) throws Exception {
            // Arrange: an active duty whose agent, named person or repository is not usable now.
            makeChangeable(dutyId);
            putInTheWay(obstacle);

            // Act: the admin stops the duty.
            ResultActions answer = stop(admin);

            // Assert: the duty is stopped and keeps its approver.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("STOPPED"))
                    .andExpect(jsonPath("$.data.approver.id").value(person.getId().toString()));
        }
    }
}
