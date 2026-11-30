package com.korur.oba.apps.kazan.agentrun.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class AgentWorkflowVersionValidatorUnitTest {

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private LoggingService loggingService;

    private AgentWorkflowVersionValidator validator;

    private final UUID organizationId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();

    @BeforeEach
    void setUp() {
        validator = new AgentWorkflowVersionValidator(organizationMemberQueryService, loggingService);
    }

    private void memberWithRole(OrganizationMemberRole role) {
        when(organizationMemberQueryService.findMember(organizationId, user.getId()))
                .thenReturn(Optional.of(OrganizationMember.builder().role(role).build()));
    }

    @ParameterizedTest
    @EnumSource(value = OrganizationMemberRole.class, names = {"OWNER", "ADMIN"})
    void ensurePublisherIsAdmin_adminOrOwner_passes(OrganizationMemberRole role) {
        memberWithRole(role);

        assertThatCode(() -> validator.ensurePublisherIsAdmin(organizationId, user)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = OrganizationMemberRole.class, names = {"OWNER", "ADMIN"}, mode = EnumSource.Mode.EXCLUDE)
    void ensurePublisherIsAdmin_belowAdmin_throws403RequiredRoleAdmin(OrganizationMemberRole role) {
        memberWithRole(role);

        assertThatThrownBy(() -> validator.ensurePublisherIsAdmin(organizationId, user))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("GEN_SEC_003");
                    assertThat(exception.getErrorValues()).containsEntry("requiredRole", "ADMIN");
                });
    }

    @Test
    void ensurePublisherIsAdmin_notAMember_throws403() {
        when(organizationMemberQueryService.findMember(organizationId, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> validator.ensurePublisherIsAdmin(organizationId, user))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("GEN_SEC_003"));
    }

    @Test
    void workflowNotPublished_namesTheRunAndTheWorkflow() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).build();

        ConflictException exception = validator.workflowNotPublished(run, AgentWorkflowConstant.WORKFLOW_BUILD);

        assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_031");
        assertThat(exception.getErrorValues())
                .containsEntry("runId", run.getId().toString())
                .containsEntry(AgentWorkflowConstant.FIELD_WORKFLOW, AgentWorkflowConstant.WORKFLOW_BUILD);
    }
}
