package com.korur.oba.shrine.agent.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

@ExtendWith(MockitoExtension.class)
class AgentValidatorUnitTest {

    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;

    private AgentValidator agentValidator;

    @BeforeEach
    void setUp() {
        agentValidator = new AgentValidator(userQueryService, loggingService);
    }

    @Test
    void ensureCallerIsNotAgent_agentCaller_throwsForbiddenAgentActionRefused() {
        User agent = user(UserKind.AGENT);

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> agentValidator.ensureCallerIsNotAgent(agent, AgentConstant.ACTION_TICKET_DONE));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        assertEquals(AgentConstant.ACTION_TICKET_DONE, exception.getErrorValues().get(AgentConstant.FIELD_ACTION));
    }

    // An agent never decides on agent work: plans, runs, pull request approvals, lessons and the published
    // loop workflows are a person's call, and so is a person's GitHub login.
    @ParameterizedTest
    @ValueSource(strings = {AgentConstant.ACTION_AGENT_PLAN_DECIDE, AgentConstant.ACTION_AGENT_RUN_CONTROL,
            AgentConstant.ACTION_PULL_REQUEST_APPROVE, AgentConstant.ACTION_LESSON_DECIDE,
            AgentConstant.ACTION_AGENT_WORKFLOW_PUBLISH, AgentConstant.ACTION_AGENT_WORKFLOW_LIST,
            AgentConstant.ACTION_MEMBER_GITHUB_LOGIN})
    void ensureCallerIsNotAgent_agentDecidingAgentWork_throwsForbiddenAgentActionRefused(String action) {
        User agent = user(UserKind.AGENT);

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> agentValidator.ensureCallerIsNotAgent(agent, action));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        assertEquals(action, exception.getErrorValues().get(AgentConstant.FIELD_ACTION));
    }

    @ParameterizedTest
    @ValueSource(strings = {AgentConstant.ACTION_AGENT_PLAN_DECIDE, AgentConstant.ACTION_AGENT_RUN_CONTROL,
            AgentConstant.ACTION_PULL_REQUEST_APPROVE, AgentConstant.ACTION_LESSON_DECIDE,
            AgentConstant.ACTION_AGENT_WORKFLOW_PUBLISH, AgentConstant.ACTION_AGENT_WORKFLOW_LIST,
            AgentConstant.ACTION_MEMBER_GITHUB_LOGIN})
    void ensureCallerIsNotAgent_personDecidingAgentWork_passes(String action) {
        assertDoesNotThrow(() -> agentValidator.ensureCallerIsNotAgent(user(UserKind.HUMAN), action));
    }

    @Test
    void ensureCallerIsNotAgent_humanCaller_passes() {
        assertDoesNotThrow(() -> agentValidator.ensureCallerIsNotAgent(user(UserKind.HUMAN),
                AgentConstant.ACTION_TICKET_DONE));
    }

    @Test
    void ensureTargetIsNotAgent_agentTarget_throwsValidationAgentTargetRefused() {
        User agent = user(UserKind.AGENT);

        ValidationException exception = assertThrows(ValidationException.class,
                () -> agentValidator.ensureTargetIsNotAgent(agent, AgentConstant.ACTION_MEMBER_ROLE));

        assertEquals("AGT_VAL_001", exception.getErrorCode());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatusCode());
        assertEquals(agent.getId().toString(), exception.getErrorValues().get(AgentConstant.FIELD_USER_ID));
    }

    @Test
    void ensureTargetIsNotAgent_humanOrMissingTarget_passes() {
        assertDoesNotThrow(() -> agentValidator.ensureTargetIsNotAgent(user(UserKind.HUMAN),
                AgentConstant.ACTION_MEMBER_ROLE));
        assertDoesNotThrow(() -> agentValidator.ensureTargetIsNotAgent(null, AgentConstant.ACTION_MEMBER_ROLE));
    }

    @Test
    void ensureNoAgentAmong_agentAmongUsers_throwsValidationAgentTargetRefused() {
        User person = user(UserKind.HUMAN);
        User agent = user(UserKind.AGENT);
        when(userQueryService.getUserEntitiesByIds(List.of(person.getId(), agent.getId())))
                .thenReturn(List.of(person, agent));

        ValidationException exception = assertThrows(ValidationException.class, () -> agentValidator
                .ensureNoAgentAmong(List.of(person.getId(), agent.getId(), person.getId()),
                        AgentConstant.ACTION_TICKET_REVIEWER));

        assertEquals("AGT_VAL_001", exception.getErrorCode());
        assertEquals(agent.getId().toString(), exception.getErrorValues().get(AgentConstant.FIELD_USER_ID));
    }

    @Test
    void ensureNoAgentAmong_onlyPeople_passes() {
        User person = user(UserKind.HUMAN);
        when(userQueryService.getUserEntitiesByIds(List.of(person.getId()))).thenReturn(List.of(person));

        assertDoesNotThrow(() -> agentValidator.ensureNoAgentAmong(List.of(person.getId()),
                AgentConstant.ACTION_TICKET_REVIEWER));
    }

    @Test
    void ensureNoAgentAmong_noUsers_queriesNothing() {
        agentValidator.ensureNoAgentAmong(List.of(), AgentConstant.ACTION_TICKET_REVIEWER);
        agentValidator.ensureNoAgentAmong(null, AgentConstant.ACTION_TICKET_REVIEWER);

        verify(userQueryService, never()).getUserEntitiesByIds(anyList());
    }

    @Test
    void ensureCallerNamesNoAgent_agentNamingAnAgent_throwsForbiddenAgentActionRefused() {
        User caller = user(UserKind.AGENT);
        User person = user(UserKind.HUMAN);
        User agent = user(UserKind.AGENT);
        when(userQueryService.getUserEntitiesByIds(List.of(person.getId(), agent.getId())))
                .thenReturn(List.of(person, agent));

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> agentValidator
                .ensureCallerNamesNoAgent(caller, List.of(person.getId(), agent.getId(), person.getId()),
                        AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        assertEquals(AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE,
                exception.getErrorValues().get(AgentConstant.FIELD_ACTION));
        assertEquals(agent.getId().toString(), exception.getErrorValues().get(AgentConstant.FIELD_USER_ID));
    }

    @Test
    void ensureCallerNamesNoAgent_agentNamingPeople_passes() {
        User person = user(UserKind.HUMAN);
        when(userQueryService.getUserEntitiesByIds(List.of(person.getId()))).thenReturn(List.of(person));

        assertDoesNotThrow(() -> agentValidator.ensureCallerNamesNoAgent(user(UserKind.AGENT),
                List.of(person.getId()), AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE));
    }

    @Test
    void ensureCallerNamesNoAgent_personCallerOrNoUsers_queriesNothing() {
        agentValidator.ensureCallerNamesNoAgent(user(UserKind.HUMAN), List.of(UUID.randomUUID()),
                AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE);
        agentValidator.ensureCallerNamesNoAgent(user(UserKind.AGENT), List.of(),
                AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE);
        agentValidator.ensureCallerNamesNoAgent(user(UserKind.AGENT), null,
                AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE);

        verify(userQueryService, never()).getUserEntitiesByIds(anyList());
    }

    @Test
    void ensureNameFree_nameTaken_throwsConflictNameTaken() {
        UUID organizationId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        when(userQueryService.existsAgentName(organizationId, "Pentest agent", agentId)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> agentValidator.ensureNameFree(organizationId, "Pentest agent", agentId));

        assertEquals("AGT_STA_001", exception.getErrorCode());
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("Pentest agent", exception.getErrorValues().get(AgentConstant.FIELD_NAME));
    }

    @Test
    void ensureNameFree_nameFree_passes() {
        UUID organizationId = UUID.randomUUID();
        when(userQueryService.existsAgentName(organizationId, "Pentest agent", null)).thenReturn(false);

        assertDoesNotThrow(() -> agentValidator.ensureNameFree(organizationId, "Pentest agent", null));
    }

    @Test
    void ensureNoNameConflict_nameIndexViolation_throwsConflictNameTaken() {
        DataIntegrityViolationException violation = integrityViolation(AgentConstant.AGENT_NAME_UNIQUE_INDEX);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> agentValidator.ensureNoNameConflict(violation, UUID.randomUUID(), null));

        assertEquals("AGT_STA_001", exception.getErrorCode());
    }

    @Test
    void ensureNoNameConflict_otherConstraint_passes() {
        DataIntegrityViolationException violation = integrityViolation("users_email_uk");

        assertDoesNotThrow(() -> agentValidator.ensureNoNameConflict(violation, UUID.randomUUID(), null));
    }

    @Test
    void ensureOwnerAllowed_routineWithoutOwner_throwsValidationOwnerInvalid() {
        ValidationException exception = assertThrows(ValidationException.class,
                () -> agentValidator.ensureOwnerAllowed(UUID.randomUUID(), AgentFlow.ROUTINE, null, null));

        assertEquals("AGT_VAL_004", exception.getErrorCode());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatusCode());
        assertEquals(AgentFlow.ROUTINE.name(), exception.getErrorValues().get(AgentConstant.FIELD_FLOW));
    }

    @Test
    void ensureOwnerAllowed_apiWithoutOwner_passes() {
        assertDoesNotThrow(() -> agentValidator.ensureOwnerAllowed(UUID.randomUUID(), AgentFlow.API, null, null));
    }

    @ParameterizedTest
    @EnumSource(AgentFlow.class)
    void ensureOwnerAllowed_activePersonMember_passes(AgentFlow flow) {
        OrganizationMember owner = member(UserKind.HUMAN, UserStatus.ACTIVE, OrganizationMemberStatus.ACTIVE);

        assertDoesNotThrow(() -> agentValidator.ensureOwnerAllowed(UUID.randomUUID(), flow,
                owner.getUser().getId(), owner));
    }

    @ParameterizedTest
    @EnumSource(AgentFlow.class)
    void ensureOwnerAllowed_ownerNotMemberOfTheOrganization_throwsValidationOwnerInvalid(AgentFlow flow) {
        UUID strangerId = UUID.randomUUID();

        ValidationException exception = assertThrows(ValidationException.class,
                () -> agentValidator.ensureOwnerAllowed(UUID.randomUUID(), flow, strangerId, null));

        assertEquals("AGT_VAL_004", exception.getErrorCode());
        assertEquals(strangerId.toString(), exception.getErrorValues().get(AgentConstant.FIELD_OWNER_USER_ID));
    }

    @Test
    void ensureOwnerAllowed_ownerIsAgent_throwsValidationOwnerInvalid() {
        OrganizationMember owner = member(UserKind.AGENT, UserStatus.ACTIVE, OrganizationMemberStatus.ACTIVE);

        ValidationException exception = assertThrows(ValidationException.class,
                () -> agentValidator.ensureOwnerAllowed(UUID.randomUUID(), AgentFlow.ROUTINE,
                        owner.getUser().getId(), owner));

        assertEquals("AGT_VAL_004", exception.getErrorCode());
    }

    @ParameterizedTest
    @EnumSource(value = OrganizationMemberStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void ensureOwnerAllowed_membershipNotActive_throwsValidationOwnerInvalid(OrganizationMemberStatus status) {
        OrganizationMember owner = member(UserKind.HUMAN, UserStatus.ACTIVE, status);

        ValidationException exception = assertThrows(ValidationException.class,
                () -> agentValidator.ensureOwnerAllowed(UUID.randomUUID(), AgentFlow.ROUTINE,
                        owner.getUser().getId(), owner));

        assertEquals("AGT_VAL_004", exception.getErrorCode());
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void ensureOwnerAllowed_userNotActive_throwsValidationOwnerInvalid(UserStatus status) {
        OrganizationMember owner = member(UserKind.HUMAN, status, OrganizationMemberStatus.ACTIVE);

        ValidationException exception = assertThrows(ValidationException.class,
                () -> agentValidator.ensureOwnerAllowed(UUID.randomUUID(), AgentFlow.ROUTINE,
                        owner.getUser().getId(), owner));

        assertEquals("AGT_VAL_004", exception.getErrorCode());
    }

    private static OrganizationMember member(UserKind kind, UserStatus userStatus,
            OrganizationMemberStatus memberStatus) {
        User user = User.builder().id(UUID.randomUUID()).kind(kind).status(userStatus).build();
        return OrganizationMember.builder().user(user).status(memberStatus).build();
    }

    private static DataIntegrityViolationException integrityViolation(String constraintName) {
        return new DataIntegrityViolationException("violation",
                new ConstraintViolationException("violation", new SQLException("duplicate"), constraintName));
    }

    private static User user(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
