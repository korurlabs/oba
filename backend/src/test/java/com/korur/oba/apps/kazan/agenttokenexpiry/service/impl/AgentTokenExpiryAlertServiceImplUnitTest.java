package com.korur.oba.apps.kazan.agenttokenexpiry.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agenttokenexpiry.constant.AgentTokenExpiryAlertConstant;
import com.korur.oba.apps.kazan.agenttokenexpiry.mock_data.AgentTokenExpiryAlertMocks;
import com.korur.oba.apps.kazan.agenttokenexpiry.repository.AgentTokenExpiryAlertRepository;
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentTokenExpiryAlertServiceImplUnitTest {

    private static final Instant ENDS_AT = Instant.parse("2027-01-15T08:30:00Z");

    @Mock
    private AgentTokenExpiryAlertRepository agentTokenExpiryAlertRepository;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private ObaIncidentReporter obaIncidentReporter;

    private final UUID organizationId = UUID.randomUUID();

    private User owner;
    private User agent;
    private AgentTokenExpiryAlertServiceImpl service;

    @BeforeEach
    void setUp() {
        owner = AgentTokenExpiryAlertMocks.person("Ada", "Lovelace");
        agent = AgentTokenExpiryAlertMocks.agent("Triage bot", organizationId, owner.getId());
        service = new AgentTokenExpiryAlertServiceImpl(agentTokenExpiryAlertRepository, userQueryService,
                obaIncidentReporter, new LoggingService());
    }

    private void agentAndOwnerExist() {
        when(userQueryService.getUserEntityById(agent.getId())).thenReturn(agent);
        when(userQueryService.getUserEntitiesByIds(List.of(owner.getId()))).thenReturn(List.of(owner));
    }

    private void reportsCreate() {
        when(obaIncidentReporter.report(eq(organizationId), eq(AgentTokenExpiryAlertConstant.INCIDENT_SYSTEM),
                any(IncidentReport.class))).thenReturn(IncidentOutcome.CREATED);
    }

    /**
     * Records like the unique token in the database: the first record of a token is written,
     * every later one writes nothing.
     */
    private void recordLikeTheDatabase() {
        Set<UUID> recorded = new HashSet<>();
        when(agentTokenExpiryAlertRepository.insertIfAbsent(any(UUID.class), eq(organizationId)))
                .thenAnswer((InvocationOnMock invocation) -> recorded.add(invocation.getArgument(0)) ? 1 : 0);
    }

    private IncidentReport reported() {
        ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
        verify(obaIncidentReporter).report(eq(organizationId), eq(AgentTokenExpiryAlertConstant.INCIDENT_SYSTEM),
                report.capture());
        return report.getValue();
    }

    @Test
    void raiseAlert_agentTokenNotAlertedBefore_reportsOneIncidentNamingTheAgentItsOwnerAndTheEnd() {
        // Arrange
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(agent, ENDS_AT);
        recordLikeTheDatabase();
        agentAndOwnerExist();
        reportsCreate();

        // Act
        boolean raised = service.raiseAlert(token);

        // Assert
        assertThat(raised).isTrue();
        IncidentReport report = reported();
        assertThat(report.key()).isEqualTo(AgentTokenExpiryAlertConstant.INCIDENT_KEY_PREFIX + token.getId());
        assertThat(report.key()).hasSizeLessThanOrEqualTo(64);
        assertThat(report.title()).isEqualTo("Token of agent Triage bot ends on 2027-01-15");
        assertThat(report.description())
                .startsWith(AgentTokenExpiryAlertConstant.DESCRIPTION_TOKEN_INTRO)
                .contains("Agent: Triage bot")
                .contains("Owner: Ada Lovelace")
                .contains("Token: " + AgentTokenExpiryAlertMocks.TOKEN_PREFIX + "...")
                .contains("Ends at: 2027-01-15T08:30:00Z")
                .endsWith(AgentTokenExpiryAlertConstant.DESCRIPTION_TOKEN_ACTION);
    }

    @Test
    void raiseAlert_cloudKey_reportsTheIncidentAsTheAgentsCloudKey() {
        // Arrange
        ApiToken cloudKey = AgentTokenExpiryAlertMocks.cloudKey(agent, ENDS_AT);
        recordLikeTheDatabase();
        agentAndOwnerExist();
        reportsCreate();

        // Act
        boolean raised = service.raiseAlert(cloudKey);

        // Assert
        assertThat(raised).isTrue();
        IncidentReport report = reported();
        assertThat(report.key()).isEqualTo(AgentTokenExpiryAlertConstant.INCIDENT_KEY_PREFIX + cloudKey.getId());
        assertThat(report.title()).isEqualTo("Cloud key of agent Triage bot ends on 2027-01-15");
        assertThat(report.description())
                .startsWith(AgentTokenExpiryAlertConstant.DESCRIPTION_CLOUD_KEY_INTRO)
                .contains("Token: " + AgentTokenExpiryAlertMocks.CLOUD_KEY_PREFIX + "...")
                .endsWith(AgentTokenExpiryAlertConstant.DESCRIPTION_CLOUD_KEY_ACTION);
    }

    @Test
    void raiseAlert_sameTokenOnTheNextDailyRun_reportsNothingMore() {
        // Arrange
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(agent, ENDS_AT);
        recordLikeTheDatabase();
        agentAndOwnerExist();
        reportsCreate();

        // Act
        boolean first = service.raiseAlert(token);
        boolean second = service.raiseAlert(token);

        // Assert
        assertThat(first).isTrue();
        assertThat(second).isFalse();
        verify(obaIncidentReporter, times(1)).report(eq(organizationId),
                eq(AgentTokenExpiryAlertConstant.INCIDENT_SYSTEM), any(IncidentReport.class));
    }

    @Test
    void raiseAlert_tokenRecordedBefore_readsNoUserAndReportsNothing() {
        // Arrange
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(agent, ENDS_AT);
        when(agentTokenExpiryAlertRepository.insertIfAbsent(token.getId(), organizationId)).thenReturn(0);

        // Act
        boolean raised = service.raiseAlert(token);

        // Assert
        assertThat(raised).isFalse();
        verifyNoInteractions(userQueryService, obaIncidentReporter);
    }

    @Test
    void raiseAlert_agentWithoutOwner_namesNoOwner() {
        // Arrange
        User unowned = AgentTokenExpiryAlertMocks.agent("Legacy bot", organizationId, null);
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(unowned, ENDS_AT);
        recordLikeTheDatabase();
        when(userQueryService.getUserEntityById(unowned.getId())).thenReturn(unowned);
        reportsCreate();

        // Act
        service.raiseAlert(token);

        // Assert
        assertThat(reported().description()).contains("Owner: " + AgentTokenExpiryAlertConstant.NO_OWNER);
    }

    @Test
    void raiseAlert_ownerNoLongerAUser_namesNoOwner() {
        // Arrange
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(agent, ENDS_AT);
        recordLikeTheDatabase();
        when(userQueryService.getUserEntityById(agent.getId())).thenReturn(agent);
        when(userQueryService.getUserEntitiesByIds(List.of(owner.getId()))).thenReturn(List.of());
        reportsCreate();

        // Act
        service.raiseAlert(token);

        // Assert
        assertThat(reported().description()).contains("Owner: " + AgentTokenExpiryAlertConstant.NO_OWNER);
    }

    @Test
    void raiseAlert_reportFails_throwsTheFailureToTheCaller() {
        // Arrange
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(agent, ENDS_AT);
        recordLikeTheDatabase();
        agentAndOwnerExist();
        NotFoundException failure = new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND);
        when(obaIncidentReporter.report(eq(organizationId), eq(AgentTokenExpiryAlertConstant.INCIDENT_SYSTEM),
                any(IncidentReport.class))).thenThrow(failure);

        // Act
        Throwable thrown = catchThrowable(() -> service.raiseAlert(token));

        // Assert
        assertThat(thrown).isSameAs(failure);
    }
}
