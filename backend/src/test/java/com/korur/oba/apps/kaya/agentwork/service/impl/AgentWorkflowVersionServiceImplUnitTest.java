package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentWorkflowPublishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentWorkflowVersionMapperImpl;
import com.korur.oba.apps.kaya.agentwork.repository.AgentWorkflowVersionRepository;
import com.korur.oba.apps.kaya.agentwork.validator.AgentWorkflowVersionValidator;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentWorkflowVersionServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String CONTENT = "Follow the plan loop.";
    private static final String SOURCE_COMMIT = "0123456789abcdef0123456789abcdef01234567";

    @Mock
    private AgentWorkflowVersionRepository agentWorkflowVersionRepository;
    @Mock
    private AgentWorkflowVersionValidator agentWorkflowVersionValidator;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;

    private AgentWorkflowVersionServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final AgentWorkflowPublishRequest request =
            new AgentWorkflowPublishRequest(AgentWorkflowConstant.WORKFLOW_PLAN, CONTENT, SOURCE_COMMIT);

    @BeforeEach
    void setUp() {
        service = new AgentWorkflowVersionServiceImpl(agentWorkflowVersionRepository,
                new AgentWorkflowVersionMapperImpl(), agentWorkflowVersionValidator,
                new AgentValidator(userQueryService, loggingService), Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private static User person() {
        return User.builder()
                .id(UUID.randomUUID())
                .kind(UserKind.HUMAN)
                .profile(UserProfile.builder().firstName("Ada").lastName("Admin").build())
                .build();
    }

    @Test
    void publish_admin_storesTheNextNumberActiveWithItsDigestAfterTheLockAndTheDeactivation() {
        User admin = person();
        String lockKey = AgentWorkflowConstant.PUBLISH_LOCK_KEY_PREFIX + organizationId
                + AgentWorkflowConstant.LOCK_KEY_SEPARATOR + AgentWorkflowConstant.WORKFLOW_PLAN;
        when(agentWorkflowVersionRepository.findMaxVersionNumber(organizationId, AgentWorkflowConstant.WORKFLOW_PLAN))
                .thenReturn(2);
        when(agentWorkflowVersionRepository.saveAndFlush(any(AgentWorkflowVersion.class)))
                .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

        AgentWorkflowVersionResponse response = service.publish(admin, organizationId, request);

        InOrder order = inOrder(agentWorkflowVersionValidator, agentWorkflowVersionRepository);
        order.verify(agentWorkflowVersionValidator).ensurePublisherIsAdmin(organizationId, admin);
        order.verify(agentWorkflowVersionRepository).lockPublishes(lockKey);
        order.verify(agentWorkflowVersionRepository)
                .findMaxVersionNumber(organizationId, AgentWorkflowConstant.WORKFLOW_PLAN);
        order.verify(agentWorkflowVersionRepository)
                .deactivate(organizationId, AgentWorkflowConstant.WORKFLOW_PLAN, NOW);
        ArgumentCaptor<AgentWorkflowVersion> stored = ArgumentCaptor.forClass(AgentWorkflowVersion.class);
        order.verify(agentWorkflowVersionRepository).saveAndFlush(stored.capture());

        String sha256 = DigestUtils.sha256Hex(CONTENT.getBytes(StandardCharsets.UTF_8));
        AgentWorkflowVersion version = stored.getValue();
        assertThat(version.getOrganizationId()).isEqualTo(organizationId);
        assertThat(version.getName()).isEqualTo(AgentWorkflowConstant.WORKFLOW_PLAN);
        assertThat(version.getVersionNumber()).isEqualTo(3);
        assertThat(version.getContent()).isEqualTo(CONTENT);
        assertThat(version.getContentSha256()).isEqualTo(sha256);
        assertThat(version.getSourceCommit()).isEqualTo(SOURCE_COMMIT);
        assertThat(version.isActive()).isTrue();
        assertThat(version.getPublishedByUserId()).isEqualTo(admin.getId());
        assertThat(version.getPublishedAt()).isEqualTo(NOW);
        assertThat(response.versionNumber()).isEqualTo(3);
        assertThat(response.sha256()).isEqualTo(sha256);
        assertThat(response.publishedByFirstName()).isEqualTo("Ada");
    }

    @Test
    void publish_firstVersion_takesNumberOne() {
        when(agentWorkflowVersionRepository.findMaxVersionNumber(organizationId, AgentWorkflowConstant.WORKFLOW_PLAN))
                .thenReturn(0);
        when(agentWorkflowVersionRepository.saveAndFlush(any(AgentWorkflowVersion.class)))
                .thenAnswer((InvocationOnMock invocation) -> invocation.getArgument(0));

        assertThat(service.publish(person(), organizationId, request).versionNumber()).isEqualTo(1);
    }

    @Test
    void publish_agent_throws403BeforeTheRoleCheckAndStoresNothing() {
        User agent = User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT).build();

        assertThatThrownBy(() -> service.publish(agent, organizationId, request))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
                    assertThat(exception.getErrorValues()).containsEntry("action", "AGENT_WORKFLOW_PUBLISH");
                });
        verifyNoInteractions(agentWorkflowVersionValidator, agentWorkflowVersionRepository);
    }

    @Test
    void publish_callerBelowAdmin_throwsTheRoleRefusalAndStoresNothing() {
        User member = person();
        doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE, Map.of("requiredRole", "ADMIN")))
                .when(agentWorkflowVersionValidator).ensurePublisherIsAdmin(organizationId, member);

        assertThatThrownBy(() -> service.publish(member, organizationId, request))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(agentWorkflowVersionRepository);
    }
}
