package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentRunQueryServiceImplUnitTest {

    private static final String TITLE = "Add export";
    private static final String DESCRIPTION = "Export the board as CSV.";

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentPlanReader agentPlanReader;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentRunMapper agentRunMapper;
    @Mock
    private AgentTicketQueryService agentTicketQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;
    @Mock
    private AgentRunSessionLinker agentRunSessionLinker;

    private AgentRunQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AgentRunQueryServiceImpl(agentRunRepository, agentTicketQueryService,
                agentPlanVersionRepository, agentPlanReader, agentPullRequestRepository,
                agentRunMapper, userQueryService, new AgentRunValidator(loggingService), agentRunSessionLinker);
    }

    private void planMadeFrom(String title, String description) {
        AgentPlanVersion plan = AgentPlanVersion.builder()
                .id(planId)
                .organizationId(organizationId)
                .ticketId(ticketId)
                .ticketSha256(AgentRunTicketText.sha256(title, description))
                .build();
        when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(plan));
    }

    private void ticketReads(String title, String description) {
        when(agentTicketQueryService.findLive(ticketId))
                .thenReturn(Optional.of(AgentTicket.builder().id(ticketId).title(title).description(description).build()));
    }

    @Test
    void isTicketChangedSincePlan_ticketUnchanged_returnsFalse() {
        planMadeFrom(TITLE, DESCRIPTION);
        ticketReads(TITLE, DESCRIPTION);

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isFalse();
    }

    @Test
    void isTicketChangedSincePlan_descriptionEditedAfterThePlan_returnsTrue() {
        planMadeFrom(TITLE, DESCRIPTION);
        ticketReads(TITLE, DESCRIPTION + " Also Excel.");

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isTrue();
    }

    @Test
    void isTicketChangedSincePlan_ticketDeleted_returnsTrue() {
        planMadeFrom(TITLE, DESCRIPTION);
        when(agentTicketQueryService.findLive(ticketId)).thenReturn(Optional.empty());

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isTrue();
    }

    @Test
    void isTicketChangedSincePlan_planOfAnotherOrganization_throws404() {
        when(agentPlanVersionRepository.findById(planId)).thenReturn(Optional.of(AgentPlanVersion.builder()
                .id(planId).organizationId(UUID.randomUUID()).ticketId(ticketId).build()));

        assertThatThrownBy(() -> service.isTicketChangedSincePlan(organizationId, planId))
                .isInstanceOf(NotFoundException.class);
    }

    // A caller that loaded the run earlier in its transaction must see an end committed since.
    @Test
    void getStoredState_runEndedSinceItWasLoaded_returnsTheStoredState() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .state(AgentRunState.RUNNING).build();
        when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.of(AgentRunState.CANCELLED));

        assertThat(service.getStoredState(run)).isEqualTo(AgentRunState.CANCELLED);
    }

    @Test
    void getStoredState_runGone_throwsNotFound() {
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .state(AgentRunState.RUNNING).build();
        when(agentRunRepository.findStateById(run.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getStoredState(run))
                .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAY_AGW_012"));
    }

    // The next run is read among the caller's own runs, so the caller is the run's agent and is not looked up.
    @Test
    void findNext_queuedRun_mapsItWithTheCallersName() {
        UUID agentId = UUID.randomUUID();
        User agent = User.builder().id(agentId).kind(UserKind.AGENT)
                .profile(UserProfile.builder().firstName("Builder").build())
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
        AgentRun run = AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(ticketId)
                .agentUserId(agentId).kind(AgentRunKind.PLAN).state(AgentRunState.QUEUED).build();
        when(agentRunRepository
                .findFirstByOrganizationIdAndAgentUserIdAndStateAndWaitingForTicketIdIsNullOrderByCreatedAtAsc(
                        organizationId, agentId, AgentRunState.QUEUED))
                .thenReturn(Optional.of(run));
        AgentRunResponse response = new AgentRunResponse(run.getId(), ticketId, agentId, "Builder", AgentRunKind.PLAN,
                AgentRunState.QUEUED, null, null, null, false, null, null, null, null, null, null, null);
        when(agentRunMapper.toResponse(run, "Builder", null)).thenReturn(response);

        assertThat(service.findNext(agent)).contains(response);
        verifyNoInteractions(userQueryService);
    }
}
