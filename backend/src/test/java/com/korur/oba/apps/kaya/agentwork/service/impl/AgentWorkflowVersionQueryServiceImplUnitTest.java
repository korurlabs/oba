package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentWorkflowVersionMapperImpl;
import com.korur.oba.apps.kaya.agentwork.repository.AgentWorkflowVersionRepository;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentWorkflowVersionQueryServiceImplUnitTest {

    @Mock
    private AgentWorkflowVersionRepository agentWorkflowVersionRepository;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;

    private AgentWorkflowVersionQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AgentWorkflowVersionQueryServiceImpl(agentWorkflowVersionRepository,
                new AgentWorkflowVersionMapperImpl(), new AgentValidator(userQueryService, loggingService),
                userQueryService);
    }

    private AgentWorkflowVersion version(String name, UUID publishedByUserId) {
        return AgentWorkflowVersion.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .name(name)
                .versionNumber(2)
                .content("Follow the loop.")
                .contentSha256("a".repeat(64))
                .publishedByUserId(publishedByUserId)
                .active(true)
                .build();
    }

    // A publisher whose account is gone still leaves the version listed, without a name.
    @Test
    void listActive_person_listsEachActiveVersionWithItsPublisherName() {
        User publisher = User.builder()
                .id(UUID.randomUUID())
                .profile(UserProfile.builder().firstName("Ada").lastName("Admin").build())
                .build();
        UUID removedPublisherId = UUID.randomUUID();
        AgentWorkflowVersion build = version(AgentWorkflowConstant.WORKFLOW_BUILD, removedPublisherId);
        AgentWorkflowVersion plan = version(AgentWorkflowConstant.WORKFLOW_PLAN, publisher.getId());
        when(agentWorkflowVersionRepository.findAllByOrganizationIdAndActiveTrueOrderByNameAsc(organizationId))
                .thenReturn(List.of(build, plan));
        when(userQueryService.getUserEntitiesByIds(List.of(removedPublisherId, publisher.getId())))
                .thenReturn(List.of(publisher));

        List<AgentWorkflowVersionResponse> listed =
                service.listActive(User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build(), organizationId);

        assertThat(listed).extracting(AgentWorkflowVersionResponse::name)
                .containsExactly(AgentWorkflowConstant.WORKFLOW_BUILD, AgentWorkflowConstant.WORKFLOW_PLAN);
        assertThat(listed.get(0).publishedById()).isEqualTo(removedPublisherId);
        assertThat(listed.get(0).publishedByFirstName()).isNull();
        assertThat(listed.get(1).publishedByFirstName()).isEqualTo("Ada");
        assertThat(listed.get(1).publishedByLastName()).isEqualTo("Admin");
    }

    @Test
    void listActive_agent_throws403AndReadsNothing() {
        User agent = User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT).build();

        assertThatThrownBy(() -> service.listActive(agent, organizationId))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
                    assertThat(exception.getErrorValues()).containsEntry("action", "AGENT_WORKFLOW_LIST");
                });
        verifyNoInteractions(agentWorkflowVersionRepository);
    }

    @ParameterizedTest
    @CsvSource({"PLAN, agent-run-plan", "BUILD, agent-run-build", "FIX, agent-run-fix", "CI_FIX, agent-run-fix"})
    void findActive_eachRunKind_readsTheActiveVersionOfItsWorkflow(AgentRunKind kind, String workflow) {
        AgentWorkflowVersion active = version(workflow, UUID.randomUUID());
        when(agentWorkflowVersionRepository.findByOrganizationIdAndNameAndActiveTrue(organizationId, workflow))
                .thenReturn(Optional.of(active));

        assertThat(service.findActive(organizationId, kind)).contains(active);
    }

    @Test
    void findById_versionOfAnotherOrganization_isEmpty() {
        UUID versionId = UUID.randomUUID();
        when(agentWorkflowVersionRepository.findByIdAndOrganizationId(versionId, organizationId))
                .thenReturn(Optional.empty());

        assertThat(service.findById(organizationId, versionId)).isEmpty();
    }
}
